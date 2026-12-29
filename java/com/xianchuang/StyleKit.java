package com.xianchuang;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PathMeasure;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.PorterDuffXfermode;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;

import java.util.ArrayList;
import java.util.HashMap;

/**
 * 图标样式引擎 (舷窗 移植 v85 IconStyle 渲染管线, 零依赖):
 * - 形状 17 式 (v98 移除 瓦当, v64 移除 枕风): 圆盘/月门/圭锥/卷轴/星辰/香菱/珑方/蜂巢/
 *   四瓣/千瓣/云朵/桃符/浮梦/纸鸢/折扇/灯笼/拼图 (包围盒归一满幅居中);
 * - 风格 9 式: 扁平/描边/雕刻/玻璃/霓虹/像素/颗粒/手绘/雾凇
 *   (玻璃 = 玻璃底 + 烟雾涡纹 + 白高光双圈 + 通透蒙版层);
 * - 纹路 12 式: 形状内雕纹 (单元笔路平铺, 由 TextureKit 提供单元);
 * - 入口 transformSquare: 形状蒙形 -> 风格 -> 纹路 -> 形状收边 (零溢出)。
 * - v111: ①风格层字形提取改用 fillSquare 放大后的本体 (修 "风格切换
 *   雕刻/琉璃/霓虹/手绘 前景变小" —— 此前四式从原始 sq 提取字形,
 *   不随蒙形放大, 蒙形后前景恒比扁平小一圈); ②圭锥/星辰 内容锚点
 *   (shapeAnchorDyFrac/anchorDown): 本体与字形按形状面积质心居中
 *   (圭锥 v131 锥形 质心 ≈0.612s / 星辰 ≈0.528s), 顶带以本体首行 clamp 延展
 *   补满不镂空 (修 "形状切换圭锥、星辰 前景往上偏移, 形状中点与
 *   前景中点位置对不上")。
 * - v132: ①圭锥 撤 v129 顶尖圆珠 (纯锥露尖); ②折扇+琉璃 撤外层大
 *   轮廓 (fillSquare 扁宽本体 k<=1 原样返回不再缩放居中下移 +
 *   glassStyle 折扇不画 ⑤/⑤b 折射环 —— 玻璃只在 骨缝/轴心)。
 * - v133: 折扇+琉璃 整链回退 v128 (反馈 "琉璃折扇回退v128版本") ——
 *   v129 玻璃叠前景 / v130 实心扇面裁形+终局蒙形+变体缓存 /
 *   v131 punchFanGlass 反乘挖除 / v132 fillSquare k<=1 + 折扇撤环,
 *   全部撤净恢复 v103~v128 原口径; 圭锥锥形 (v131/v132, 无珠) 不变。
 * - v134: ①圭锥 锥腹改 瓜子样凸收 (v131 收颈在缩图后仍读作顶尖圆珠,
 *   反馈 "扁平、描边、霓虹、像素、颗粒 还有圆珠 (顶部应该全部统一
 *   瓜子样)"), 锚点 0.112 -> 0.091; ②纹路层 裁形/避让 全像素级
 *   (撤 clipPath/DST_OUT —— v133 真机 Matrix/EvenOdd/多子路路径
 *   裁成空: 香菱/桃符/纸鸢/折扇/灯笼 纹路全灭, 常规路径弧缘
 *   Region 近似外扩: 圭锥纹路溢出观感); ③两弹窗果冻入场 /
 *   ④横屏明度属两杆改纵向 / ⑤说明属 点击/长按/划动 栏名改图标
 *   / ⑥字体属字体名按各自字体渲染 (见 SettingsSheet/BaseMapDrawable)。
 */
public final class StyleKit {

    private StyleKit() {
    }

    static final int FALLBACK_TINT = 0xFF5698C3;
    private static final float SOLID_COVER = 0.55f;
    private static final int MAX_DIST2 = 60 * 60;

    /** Launcher3 iconloaderlib 同源常量: getExtraInsetFraction() = 0.25,
     *  LEGACY_ICON_SCALE = 0.7 / (1 + 2 * 0.25) ≈ 0.4667 */
    private static final float EXTRA_INSET = 0.25f;
    private static final float LEGACY_ICON_SCALE =
            0.7f * (1f / (1f + 2f * EXTRA_INSET));

    private static final HashMap<String, Bitmap> CACHE = new HashMap<String, Bitmap>();
    private static final int CACHE_MAX = 96;

    /** 形状/风格/纹路 变更后调: 清缓存全量重绘 */
    public static void purge() {
        synchronized (CACHE) {
            CACHE.clear();
        }
        synchronized (MASK_CACHE) {
            MASK_CACHE.clear();
        }
    }

    /* ---------------- 入口 ---------------- */

    /**
     * 前景底板 (v135): 页色满幅方图走 风格/纹路 全管线 (transformSquare),
     * 返回已按形状裁形并带纹路的底板 —— 供 前景合成链 (shapedForApp 前景
     * 分支 / foregroundDrawable / letterBitmapShaped / webPlateIcon /
     * webBitmap) 垫在字形/图标之下。
     *
     * 反馈 "香菱、桃符、纸鸢、折扇、灯笼纹路不渲染": 前景合成链此前恒画
     * 纯页色底板 (clipPath + drawColor), 纹路管线整段被绕过 —— 与形状无关
     * (五形状只是用户试到的形状), 前景图标全形状无纹路。现底板先走
     * transformSquare (风格 + 纹路 + 像素级裁形), 字形/图标浮在其上: 纹路
     * 只留在底板/留白处, 不压前景 (v97 口径不变)。
     *
     * @return 失败返回 null (调用方回落纯色底板)
     */
    public static Bitmap texturedPlate(int size, int shape, int style,
                                       int pattern, int plateColor,
                                       int gr, int gc, int grows,
                                       int gcols) {
        try {
            Bitmap plate = Bitmap.createBitmap(size, size,
                    Bitmap.Config.ARGB_8888);
            new Canvas(plate).drawColor(plateColor);
            Bitmap out = transformSquare(plate, shape, style, pattern,
                    plateColor, gr, gc, grows, gcols, null);
            return out != null ? out : plate;
        } catch (Throwable t) {
            return null;
        }
    }

    /**
     * 方形图标位图完整重绘 (形状蒙形 + 风格 + 纹路 + 收边)。
     * style=0 且 pattern=0 时仅返回形状蒙形结果 (扁平)。
     */
    public static Bitmap transformSquare(Bitmap sq, int shape, int style,
                                         int pattern) {
        return transformSquare(sq, shape, style, pattern, 0, 0, 0, 0, 0);
    }

    /**
     * 方形图标位图完整重绘 (v24 重载): plate = 底板色 (页色) —— 原图四角
     * 透明的图标 (圆形/圆角原图) 以色板填满形状后再铺原图, 形状切换对
     * 无前景的基础应用同样可见; gr/gc/grows/gcols = 拼图排版坐标。
     */
    public static Bitmap transformSquare(Bitmap sq, int shape, int style,
                                         int pattern, int plate,
                                         int gr, int gc, int grows, int gcols) {
        return transformSquare(sq, shape, style, pattern, plate,
                gr, gc, grows, gcols, sq);
    }

    /**
     * 方形图标位图完整重绘 (v98 重载): fgAvoid = 前景避让蒙版源 —— 纹路
     * 按其 alpha 擦除 (绕过前景); 传 null = 纹路铺满整个形状不擦除。
     * 快捷方式底板链 (页色满幅方图) 传 null: 底板无前景可言, 且真实
     * 前景在调用方后绘在纹路之上 —— 纹路天然被前景盖住 (绕过前景),
     * v97 曾误把满幅不透明底板当前景做 DST_OUT 全图擦除, 纹路全灭
     * (反馈 "纹路现在渲染不生效了")。
     */
    public static Bitmap transformSquare(Bitmap sq, int shape, int style,
                                         int pattern, int plate,
                                         int gr, int gc, int grows, int gcols,
                                         Bitmap fgAvoid) {
        try {
            int s = sq.getWidth();
            int base = Palette.dominantColor(sq);
            Path sp = shapePath(shape, s, gr, gc, grows, gcols);
            // v30: octopi 式本体裁形 —— 图标本体直接裁进目标形状, 不再垫
            // 背景层/不再提取字形 (修 "扁平风格下原图标恒有背景层");
            // 不满幅的本体 (透明角/字形图) 先按不包围盒放大裁满
            Bitmap src = fillSquare(sq);
            // v111: 内容锚点 —— 圭锥/星辰 本体下移至形状质心 (顶带按列内
            // 首不透明像素向上延展, 尖顶/上角不镂空); 其余形状原样
            float dyF = shapeAnchorDyFrac(shape);
            if (dyF > 0f) {
                src = anchorDown(src, dyF);
            }
            // v32: 蒙形/收边全部改像素级 alpha 乘法 —— 部分机型 (HyperOS
            // 等) PorterDuff DST_IN 与 clipPath 对位图合成静默失效, 毛绒/
            // 描边/扁平等无底板风格直接溢出成方盘; drawPath 填充栅格化
            // 恒可用 (雾凇/玻璃底盘恒成形的同源路径), 形状随选择恒成立
            Bitmap out = maskByPixels(src, shape, sp, gr, gc, grows, gcols);
            // v99: 风格/纹路 全部贯通拼图坐标 —— v98 及更早 风格函数与
            // 纹路裁形用 无坐标 散块剪影 (恒 左凹右凸), 与 行首平左/
            // 行末平右 的网格咬合块错位 (行首幻影凹口/行末缺角,
            // 纹路同行首末缺绘)
            // v111: 风格层字形源 = 放大+锚定后的本体 (此前传原始 sq,
            // 字形不随蒙形放大 —— 风格切换雕刻/琉璃/霓虹/手绘 前景变小)
            out = applyStyle(out, style, shape, base, src,
                    gr, gc, grows, gcols);
            // v103: 折扇 + 描边/琉璃 = 风格绕过前景 —— 折扇的扇骨细缝
            // (EVEN_ODD 挖空) 把前景切成扇片, 描边/琉璃的装饰 (描边线/
            // 白霜玻璃体) 又整幅盖在前景上, 前景被盖成白扇 (反馈 "折扇
            // 形状下, 风格切换至描边、琉璃应该绕过前景"); 现风格绘制后把
            // 蒙形前景 (含扇片) 重绘回上层 —— 前景扇片保持可见, 描边线/
            // 玻璃体只留在扇骨细缝、扇钉与外缘 (绕前景而行)
            // v133: 折扇+琉璃 管线回退 v128 (反馈 "琉璃折扇回退v128版本")
            // —— v129 玻璃层叠前景 / v130 实心扇面裁形+终局蒙形 /
            // v131 punchFanGlass 反乘挖除 / v132 fillSquare k<=1 + 折扇
            // 撤折射环, 四轮调整整体撤净, 恢复 v103~v128 原口径:
            // 玻璃层仍按 挖空扇面 裁形, 蒙形前景重绘回上层后 白霜玻璃体
            // 被前景盖住 (扇面观感与扁平无异, 即 v128 真机观感), 无 外层
            // 大轮廓 / 骨缝白膜 / 遮罩层。
            if (shape == 14 && (style == 1 || style == 3)) {
                Bitmap fgFan = maskByPixels(src, shape, sp,
                        gr, gc, grows, gcols);
                if (fgFan != null) {
                    Canvas fc = new Canvas(out);
                    fc.drawBitmap(fgFan, 0f, 0f, null);
                }
            }
            // v111: 避让蒙版源随内容锚点同步下移 (纹路绕前景的擦除位
            // 与锚定后的前景对位)
            Bitmap av = fgAvoid;
            if (av != null && dyF > 0f) {
                av = anchorDown(av, dyF);
            }
            // 终局像素级形状收边 (风格/纹路任何一层都不越界)
            // v133: 折扇+琉璃 终局蒙形同步回退 v128 —— 恒按 挖空扇面
            // 蒙形 (v130 实心扇面变体撤除)
            return maskByPixels(out, shape,
                    shapePath(shape, s, gr, gc, grows, gcols),
                    gr, gc, grows, gcols);
        } catch (Throwable t) {
            return null;
        }
    }

    /** 形状栅格蒙版缓存 (键 = 形状|尺寸|拼图坐标; 上限 24) */
    private static final HashMap<String, Bitmap> MASK_CACHE =
            new HashMap<String, Bitmap>();

    private static Bitmap shapeMask(int s, int shape, Path sp, int gr,
                                    int gc, int grows, int gcols) {
        String key = shape + "|" + s + "|" + gr + "," + gc + ","
                + grows + "," + gcols;
        synchronized (MASK_CACHE) {
            Bitmap hit = MASK_CACHE.get(key);
            if (hit != null && !hit.isRecycled()) {
                return hit;
            }
        }
        Bitmap m = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888);
        Canvas mc = new Canvas(m);
        Paint mp = new Paint(Paint.ANTI_ALIAS_FLAG);
        mp.setStyle(Paint.Style.FILL);
        mp.setColor(0xFFFFFFFF);
        mc.drawPath(sp, mp);
        synchronized (MASK_CACHE) {
            if (MASK_CACHE.size() >= 24) {
                MASK_CACHE.clear();
            }
            MASK_CACHE.put(key, m);
        }
        return m;
    }

    /**
     * 像素级形状蒙形 (v32): 栅格化形状路径为 alpha 蒙版, 逐像素
     * dst.alpha x mask.alpha —— 不依赖 PorterDuff/clipPath (部分机型
     * 合成失效的根因绕开), RGB 原样保留。
     */
    private static Bitmap maskByPixels(Bitmap src, int shape, Path sp,
                                       int gr, int gc, int grows, int gcols) {
        try {
            int s = src.getWidth();
            int n = s * s;
            int[] px = new int[n];
            src.getPixels(px, 0, s, 0, 0, s, s);
            Bitmap mb = shapeMask(s, shape, sp, gr, gc, grows, gcols);
            int[] mx = new int[n];
            mb.getPixels(mx, 0, s, 0, 0, s, s);
            for (int i = 0; i < n; i++) {
                int ma = mx[i] >>> 24;
                if (ma == 0) {
                    px[i] = 0;
                } else if (ma < 255) {
                    int a = ((px[i] >>> 24) * ma / 255) & 0xFF;
                    px[i] = (a << 24) | (px[i] & 0x00FFFFFF);
                }
            }
            Bitmap out = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888);
            out.setPixels(px, 0, s, 0, 0, s, s);
            return out;
        } catch (Throwable t) {
            return maskByPath(src, sp);
        }
    }

    /**
     * 本体裁满 (v30 octopi 式): 原图不透明包围盒不满幅时, 将其放大居中
     * 裁满画布 (crop-to-fill) —— 圆形/留白原图也能填满目标形状; 满幅
     * 本体原样返回 (零开销)。
     * v37: 透明 PNG 守卫 —— 不透明覆盖率 < 50% 的贴片型透明图标
     * (抠图/透明 png, 如深底小图案外圈全透明) 不再被当 "小本体" 放大
     * 2.4 倍裁满: 放大后常裁进渐变光晕内部, 整枚图标退化成一块纯色圆
     * ("添加透明 png 图标显示错误" 的根源); 改按原样绘入形状蒙版,
     * 图案/透明度与系统抽屉观感一致。
     */
    private static Bitmap fillSquare(Bitmap sq) {
        try {
            int s = sq.getWidth();
            int step = Math.max(1, s / 72);
            int minX = s;
            int maxX = -1;
            int minY = s;
            int maxY = -1;
            long opaque = 0;
            long total = 0;
            for (int y = 0; y < s; y += step) {
                for (int x = 0; x < s; x += step) {
                    total++;
                    if ((sq.getPixel(x, y) >>> 24) >= 16) {
                        opaque++;
                        if (x < minX) {
                            minX = x;
                        }
                        if (x > maxX) {
                            maxX = x;
                        }
                        if (y < minY) {
                            minY = y;
                        }
                        if (y > maxY) {
                            maxY = y;
                        }
                    }
                }
            }
            if (maxX < 0) {
                return sq;
            }
            float cov = opaque / (float) Math.max(1, total);
            if (cov < 0.50f) {
                return sq;                        // v37: 透明贴片原样绘入
            }
            float bw = (maxX - minX + step) / (float) s;
            float bh = (maxY - minY + step) / (float) s;
            if (cov >= 0.90f && bw >= 0.96f && bh >= 0.96f) {
                return sq;                            // 满幅本体
            }
            int cw = maxX - minX + step;
            int ch = maxY - minY + step;
            float k;
            if (bw >= 0.96f && bh >= 0.96f) {
                // 包围盒已满幅但覆盖率不足 (圆形/花形本体) -> 适度放大裁角
                k = 1.25f;
            } else {
                // 本体居中偏小 (字形/留白原图) -> 放大包围盒裁满
                k = Math.min(s / (float) Math.max(cw, ch), 2.4f);
            }
            // v133: fillSquare 回退 v128 (折扇琉璃回退链一部分, 反馈
            // "琉璃折扇回退v128版本") —— 撤 v132 的 k<=1 原样返回,
            // 恢复 v103~v128 缩放居中口径 (k<=1 也缩放居中, 底板下移
            // ~0.10s 与 v128 一致; 月门/卷轴/灯笼 等扁宽形状 底板同回
            // v128 观感)
            Bitmap out = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888);
            Canvas cv = new Canvas(out);
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG
                    | Paint.FILTER_BITMAP_FLAG);
            android.graphics.Rect srcR = new android.graphics.Rect(
                    Math.max(0, minX), Math.max(0, minY),
                    Math.min(s, maxX + step), Math.min(s, maxY + step));
            float dw = cw * k;
            float dh = ch * k;
            android.graphics.RectF dstR = new android.graphics.RectF(
                    (s - dw) / 2f, (s - dh) / 2f,
                    (s + dw) / 2f, (s + dh) / 2f);
            cv.drawBitmap(sq, srcR, dstR, p);
            return out;
        } catch (Throwable t) {
            return sq;
        }
    }

    /**
     * v111: 形状内容锚点 —— 本体/前景应居中的纵向偏移 (占边长比例)。
     * 圭锥/星辰 的视觉中心 (面积质心) 在包围盒中心下方: 归一化满幅后
     * 圭锥 质心 y≈0.591s (v134 瓜子样凸锥: 上段凸收比旧收颈锥饱满,
     * 质量上移, 旧 v131 锥形 0.612s), 星辰 (五印, 顶点朝上五边形, 归一
     * 含圆角) 质心 y≈0.528s —— 内容按包围盒居中时视觉偏上 (反馈
     * "形状切换圭锥、星辰 前景往上偏移, 形状中点与前景中点位置对不上")。
     * 返回内容应下移的 dy, 其余形状 0。
     */
    static float shapeAnchorDyFrac(int shape) {
        switch (shape) {
            case 2:                                 // 圭锥 (v134 瓜子样凸锥)
                return 0.091f;
            case 4:                                 // 星辰 (五印)
                return 0.028f;
            default:
                return 0f;
        }
    }

    /**
     * v111: 内容下移锚定 —— 位图内容整体下移 dy (超出底部裁去), 顶带
     * [0,dy) 按 列内首个不透明像素 向上延展补满 (优先取 首个 alpha≥128
     * 的实色像素 避免把圆弧抗锯齿半透边拖成阶梯; 无实色则退首个
     * alpha≥8 —— 半透玻璃体按自身透明度延展)。仅延展 顶带内本就有
     * 内容的列 —— 平色圆牌/满幅底 无缝续色, 尖顶不镂空不呈 "烟囱";
     * 留白列保持透明, 与锚定前观感一致; 满幅照片为逐列顺色延展。
     */
    private static Bitmap anchorDown(Bitmap b, float dyF) {
        try {
            if (b == null || dyF <= 0f) {
                return b;
            }
            int s = b.getWidth();
            int dy = Math.round(s * dyF);
            if (dy <= 0 || dy >= s) {
                return b;
            }
            int[] px = new int[s * s];
            b.getPixels(px, 0, s, 0, 0, s, s);
            int[] out = new int[s * s];
            // 主体先下移 (out[dy..s) = 原 [0, s-dy))
            System.arraycopy(px, 0, out, dy * s, s * (s - dy));
            // 每列: 原图顶带 [0,dy) 内 首个实色 (alpha>=250) / 次选 alpha>=128
            // 作为延展种子; 实色列再把 out 肩部 (下移后暴露的 圆弧抗锯齿
            // 半透浅肩, 原图 [0,肩高) 行) 从 dy 起向下压实为实色 —— 有界
            // s/8, 满幅实色列立即停; 半透玻璃体列无实色种子, 透明度原样
            int walkBound = Math.min(s, dy + s / 8);
            for (int x = 0; x < s; x++) {
                int seed = 0;
                int soft = 0;
                for (int y = 0; y < dy; y++) {
                    int c = px[y * s + x];
                    int a = c >>> 24;
                    if (a >= 250) {
                        seed = c;
                        break;
                    }
                    if (a >= 128 && soft == 0) {
                        soft = c;
                    }
                }
                if (seed == 0) {
                    seed = soft;
                }
                if (seed == 0) {
                    continue;                      // 留白列: 顶带保持透明
                }
                for (int y = 0; y < dy; y++) {
                    out[y * s + x] = seed;
                }
                if ((seed >>> 24) >= 250) {
                    for (int y = dy; y < walkBound; y++) {
                        int c = out[y * s + x];
                        if ((c >>> 24) >= 250) {
                            break;
                        }
                        out[y * s + x] = seed;
                    }
                }
            }
            Bitmap res = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888);
            res.setPixels(out, 0, s, 0, 0, s, s);
            return res;
        } catch (Throwable t) {
            return b;
        }
    }



    /**
     * 带缓存重绘入口 (v80 重载: 贯通拼图行列坐标) —— 前景底板/首字牌
     * 等合成路径此前走无坐标的 transformCached, 拼图被裁成 默认散块
     * (左凹右凸恒定), 与 基础应用 (按行列咬合) 不齐 —— 即 "切拼图后
     * 应用正常、网址异常" 的底板一半根源。键含坐标, 命中直接复用。
     */
    public static Bitmap transformCachedCoords(Bitmap src, int shape,
                                               int style, int pattern,
                                               int gr, int gc,
                                               int grows, int gcols) {
        try {
            if (src == null || src.getWidth() < 8) {
                return null;
            }
            int side = Math.min(src.getWidth(), src.getHeight());
            String key = shape + "|" + style + "|" + pattern + "|"
                    + src.getWidth() + "x" + src.getHeight() + "|"
                    + gr + "," + gc + "," + grows + "," + gcols + "|"
                    + System.identityHashCode(src);
            Bitmap hit;
            synchronized (CACHE) {
                hit = CACHE.get(key);
            }
            if (hit != null && !hit.isRecycled()) {
                return hit;
            }
            Bitmap sq = squareCrop(src, side);
            Bitmap out = transformSquare(sq, shape, style, pattern, 0,
                    gr, gc, grows, gcols);
            if (out == null) {
                return null;
            }
            synchronized (CACHE) {
                if (CACHE.size() >= CACHE_MAX) {
                    CACHE.clear();
                }
                CACHE.put(key, out);
            }
            return out;
        } catch (Throwable t) {
            return null;
        }
    }

    private static Bitmap squareCrop(Bitmap src, int side) {
        int w = src.getWidth();
        int h = src.getHeight();
        if (w == side && h == side) {
            return src;
        }
        Bitmap sq = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888);
        Canvas sc = new Canvas(sq);
        android.graphics.Rect crop = new android.graphics.Rect(
                (w - side) / 2, (h - side) / 2,
                (w - side) / 2 + side, (h - side) / 2 + side);
        sc.drawBitmap(src, crop, new android.graphics.Rect(0, 0, side, side), null);
        return sq;
    }

    /* ---------------- 蒙形 ---------------- */


    private static Bitmap glyphMask(Bitmap sq, int s, int base) {
        int[] px = new int[s * s];
        try {
            sq.getPixels(px, 0, s, 0, 0, s, s);
        } catch (Throwable t) {
            return null;
        }
        int[] gx = new int[s * s];
        for (int i = 0; i < px.length; i++) {
            int c = px[i];
            if ((c >>> 24) >= 8 && dist2(c, base) > MAX_DIST2) {
                gx[i] = 0xFF000000 | (c & 0xFFFFFF);
            }
        }
        Bitmap gl = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888);
        gl.setPixels(gx, 0, s, 0, 0, s, s);
        return gl;
    }

    private static Bitmap maskByPath(Bitmap sq, Path sp) {
        try {
            int s = sq.getWidth();
            Bitmap out = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888);
            Canvas oc = new Canvas(out);
            oc.drawBitmap(sq, 0f, 0f, null);
            Paint mp = new Paint(Paint.ANTI_ALIAS_FLAG);
            mp.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_IN));
            oc.drawPath(sp, mp);
            return out;
        } catch (Throwable t) {
            return sq;
        }
    }

    /**
     * 直接蒙形兑底 (v30 octopi 式): 风格/纹路管线不参与, 只保证形状轮廓
     * —— 图标本体直接裁形 (不满幅本体先裁满), 不再铺底板色。供 AppRepo
     * 兑底 (transformSquare 失败时形状恒可见)。v32: 像素级蒙形。
     */
    public static Bitmap maskShape(Bitmap sq, int shape, int plate,
                                   int gr, int gc, int grows, int gcols) {
        try {
            int s = sq.getWidth();
            Path sp = shapePath(shape, s, gr, gc, grows, gcols);
            // v111: 内容锚点与 transformSquare 同口径 (圭锥/星辰 质心居中)
            Bitmap body = fillSquare(sq);
            float dyF = shapeAnchorDyFrac(shape);
            if (dyF > 0f) {
                body = anchorDown(body, dyF);
            }
            Bitmap out = maskByPixels(body, shape, sp, gr, gc,
                    grows, gcols);
            return out;
        } catch (Throwable t) {
            return null;
        }
    }

    /**
     * 全图标蒙形 (v30 改为 octopi 式): 全部应用恒可换形, 图标本体直接
     * 裁进目标形状, 不再垫底色盘/不再缩到盘心:
     * - 自适应图标 (AdaptiveIconDrawable): 背景层/前景层各按自身语义
     *   铺满 (层内建 108/72 安全区), 画布裁到目标形状 Path;
     * - 非自适应图标: 原图满幅绘入 -> 不满幅本体按不包围盒放大裁满
     *   (fillSquare, crop-to-fill) -> 形状裁切, 无底板无字提取;
     * - 硬件位图机型逐层软绘兑底复用 v27 drawDrawableFallback。
     * 失败返回 null (调用方兑回 maskShape)。
     */
    public static Bitmap launcherShape3(android.content.Context c, Drawable icon,
                                        int shape, int plate,
                                        int gr, int gc, int grows, int gcols) {
        return launcherShape3(c, icon, shape, plate, gr, gc, grows, gcols, true);
    }

    /**
     * 全图标蒙形 (v34 重载): zoomLegacy = false 时不做 fillSquare 放大 ——
     * 供用户自备图片图标 (抠图透明 png / 导入图) 原样蒙形, 不再被当作
     * 遗留小本体图标放大裁切 (修 "添加抠图出来的应用图标显示错误")。
     */
    public static Bitmap launcherShape3(android.content.Context c, Drawable icon,
                                        int shape, int plate,
                                        int gr, int gc, int grows, int gcols,
                                        boolean zoomLegacy) {
        try {
            int size = AppRepo.iconPx(c);
            Bitmap out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
            Canvas oc = new Canvas(out);
            Path mask = shapePath(shape, size, gr, gc, grows, gcols);
            int save = oc.save();
            oc.clipPath(mask);
            Paint ap = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
            Drawable m;
            try {
                m = icon.mutate();
            } catch (Throwable tm) {
                m = icon;
            }
            if (android.os.Build.VERSION.SDK_INT >= 26
                    && m instanceof android.graphics.drawable.AdaptiveIconDrawable) {
                // 自适应: 双层全铺, 同 Launcher3 语义 (背景层自身即本体底)
                android.graphics.drawable.AdaptiveIconDrawable ai =
                        (android.graphics.drawable.AdaptiveIconDrawable) m;
                Drawable[] layers = {ai.getBackground(), ai.getForeground()};
                // v111: 内容锚点 —— 仅前景层下移至形状质心 (背景层恒满幅
                // 托底, 顶部不镂空); 其余形状 dyPx=0 原样
                float dyPx = shapeAnchorDyFrac(shape) * size;
                for (int li = 0; li < layers.length; li++) {
                    Drawable ly = layers[li];
                    if (ly == null) {
                        continue;
                    }
                    Drawable lm;
                    try {
                        lm = ly.mutate();
                    } catch (Throwable tm2) {
                        lm = ly;
                    }
                    if (li == 1 && dyPx > 0.5f) {
                        oc.save();
                        oc.translate(0f, dyPx);
                        lm.setBounds(0, 0, size, size);
                        try {
                            lm.draw(oc);
                        } catch (Throwable t0) {
                            AppRepo.drawDrawableFallback(lm, oc, size);
                        }
                        oc.restore();
                        continue;
                    }
                    lm.setBounds(0, 0, size, size);
                    try {
                        lm.draw(oc);
                    } catch (Throwable t0) {
                        // 硬件位图等不可软绘 -> 逐层回退 (v27 同法)
                        AppRepo.drawDrawableFallback(lm, oc, size);
                    }
                }
            } else {
                // v30: 非自适应 = 本体满幅绘入 (不再底色盘 + 盘心缩放);
                // 不可软绘时逐层拆画兑底后再裁形
                Bitmap raw = Bitmap.createBitmap(size, size,
                        Bitmap.Config.ARGB_8888);
                Canvas rc = new Canvas(raw);
                m.setBounds(0, 0, size, size);
                try {
                    m.draw(rc);
                } catch (Throwable t1) {
                    AppRepo.drawDrawableFallback(m, rc, size);
                }
                // v60: 恢复 v36 的 条件量形 —— zoomLegacy = true (系统
                // 遗留小本体图标主路) 仍 fillSquare 量形裁满; false (用户
                // 自备图片/网页图标/意图书签) = 原图原样绘入蒙形, 不再
                // 一律放大裁切 (v38 的一律 fillSquare 撤销 —— "v36 绘制
                // 的图标跟 v38 后不太一样" 反馈, 回 v36 观感)。
                Bitmap fill = zoomLegacy ? fillSquare(raw) : raw;
                // v111: 内容锚点 (下移 + 顶带逐列延展, 同 transformSquare)
                float dyF3 = shapeAnchorDyFrac(shape);
                if (dyF3 > 0f) {
                    fill = anchorDown(fill, dyF3);
                }
                oc.drawBitmap(fill, 0f, 0f, ap);
            }
            oc.restoreToCount(save);
            // v32: 像素级二次收边 —— clipPath 在部分机型静默失效
            // (云雷纹溢出方盘的同源根因), 无论 clip 是否生效恒按形状收边
            Bitmap res = maskByPixels(out, shape,
                    shapePath(shape, size, gr, gc, grows, gcols),
                    gr, gc, grows, gcols);
            return res;
        } catch (Throwable t) {
            return null;
        }
    }

    /* ---------------- 风格 9 式 ---------------- */

    private static Bitmap applyStyle(Bitmap in, int style, int shape, int base,
                                     Bitmap sq, int gr, int gc, int grows,
                                     int gcols) {
        try {
            int s = in.getWidth();
            switch (style) {
                case 1: {                               // 描边: 剪影外轮廓描边
                    Canvas c = new Canvas(in);
                    Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
                    float sw = Math.max(2f, s * 0.05f);
                    p.setStyle(Paint.Style.STROKE);
                    p.setStrokeWidth(sw);
                    p.setColor(strokeColor(base));
                    Path mid = silhouettePath(shape, s - sw,
                            gr, gc, grows, gcols);
                    Matrix mm = new Matrix();
                    mm.postTranslate(sw / 2f, sw / 2f);
                    Path midT = new Path();
                    mid.transform(mm, midT);
                    c.drawPath(midT, p);
                    return in;
                }
                case 2:                                 // 雕刻: 竖向明暗渐变底 + 底缘暗边
                    return gradStyle(in, shape, base, sq, s,
                            gr, gc, grows, gcols);
                case 3:                                 // 玻璃 (含通透蒙版层)
                    return glassStyle(in, shape, base, sq, s,
                            gr, gc, grows, gcols);
                case 4:                                 // 霓虹
                    return neonStyle(in, shape, base, sq, s,
                            gr, gc, grows, gcols);
                case 5: {                               // 像素
                    int cells = Math.max(4, s / 10);
                    Bitmap small = Bitmap.createScaledBitmap(in, cells, cells, false);
                    return Bitmap.createScaledBitmap(small, s, s, false);
                }
                case 6:                                 // 颗粒
                    return grainStyle(in, shape, base, sq, s,
                            gr, gc, grows, gcols);
                case 7:                                 // 手绘 (歪扭双圈线)
                    return sketchStyle(in, shape, base, sq, s,
                            gr, gc, grows, gcols);
                case 8:                                 // 凝霜 (v20: 冰霜覆盖, 替换晕染)
                    return frostGlazeStyle(in, shape, base, sq, s,
                            gr, gc, grows, gcols);
                case 9:                                 // 雾凇 (冰羽霜晶)
                    return frostStyle(in, shape, base, sq, s,
                            gr, gc, grows, gcols);
                case 10:                                // 毛绒 (柔化 + 绒毛内缘 + 细颗粒)
                    return plushStyle(in, shape, base, s,
                            gr, gc, grows, gcols);
                default:
                    return in;                          // 0 扁平
            }
        } catch (Throwable t) {
            return in;
        }
    }

    /** 雕刻: 竖直渐变底 (上亮下暗) + 底缘暗边 */
    private static Bitmap gradStyle(Bitmap in, int shape, int base, Bitmap sq,
                                    int s, int gr, int gc, int grows,
                                    int gcols) {
        try {
            Bitmap out = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888);
            Canvas oc = new Canvas(out);
            int fill = (base == 0) ? FALLBACK_TINT : base;
            int lite = lighten(fill, 0.35f);
            int dark = darken(fill, 0.35f);
            Paint fp = new Paint(Paint.ANTI_ALIAS_FLAG);
            fp.setShader(new LinearGradient(0, 0, 0, s, lite, dark,
                    Shader.TileMode.CLAMP));
            oc.drawPath(shapePath(shape, s, gr, gc, grows, gcols), fp);
            Bitmap gl = glyphMask(sq, s, fill);
            if (gl != null) {
                oc.drawBitmap(gl, 0f, 0f, null);
            }
            Paint rim = new Paint(Paint.ANTI_ALIAS_FLAG);
            rim.setStyle(Paint.Style.STROKE);
            rim.setStrokeWidth(Math.max(2f, s * 0.035f));
            rim.setColor(darken(fill, 0.28f));
            oc.save();
            oc.clipRect(0, s * 0.62f, s, s);
            oc.drawPath(shapePath(shape, Math.round(s - rim.getStrokeWidth()),
                    gr, gc, grows, gcols), rim);
            oc.restore();
            return out;
        } catch (Throwable t) {
            return in;
        }
    }

    /**
     * 琉璃 (v80 按图示复刻 —— 磨砂玻璃 + 颜色渲染成光晕):
     * 参照 iOS 液态玻璃分层文件夹: 玻璃板 = 半透白霜 (底图穿透),
     * 本体图形 = 白色玻璃浮雕, 本体颜色不再铺实底而是 从图形向外
     * 洇成光晕 (放射 + 轮廓模糊两层)。分层:
     * ① 色光晕 a. 本体色放射 (RadialGradient 中心亮外缘散)
     *           b. 图形轮廓色晕 (图形染本体色, 大圈 blur 0.12s/小圈 0.05s)
     * ② 霜玻璃体: 白雾竖渐变 (透底图, v77 "隐约看到底图" 保留)
     * ③ 白浮雕本体: 图形染白 (按 sq 从底色提取图形; 提取失败回落
     *    原图半透 —— 单色图/纯色盘不至空);
     * ④ 顶部斜向高光带 + 底缘反光 + 左上柔白光斑 (保留; v84 撤除
     *    中间液态涡纹两道白/黑线条);
     * ⑤ 边缘折射环 (外亮白环 + 内渐变环)。
     * (v73-v79 = 原图整体半透玻璃化 + 页色雾 —— 颜色以实底呈现,
     * 按本轮反馈改为 图示式 白浮雕 + 光晕)
     */
    private static Bitmap glassStyle(Bitmap in, int shape, int base, Bitmap sq,
                                     int s, int gr, int gc, int grows,
                                     int gcols) {
        try {
            int fill = (base == 0) ? FALLBACK_TINT : base;
            Bitmap out = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888);
            Canvas oc = new Canvas(out);
            // v133: 玻璃层裁形回退 v128 —— 恒按 Region 剪影 (v130 折扇
            // 实心扇面裁形撤除, 与 终局蒙形 同回 v128 口径)
            Path sil = silhouettePath(shape, s, gr, gc, grows, gcols);
            // 图形提取 (与底色分离 —— 页色底板不入玻璃): 从 sq 抠出
            // 与本体色远离的图形; 覆盖率过低 (单色/纯色盘) 回落原图
            Bitmap art = glyphMask(sq, s, fill);
            boolean hasArt = false;
            if (art != null) {
                int n = s * s;
                int[] ap = new int[n];
                try {
                    art.getPixels(ap, 0, s, 0, 0, s, s);
                    int cnt = 0;
                    for (int i = 0; i < n && !hasArt; i++) {
                        if ((ap[i] >>> 24) >= 8) {
                            cnt++;
                            if (cnt > n / 50) {
                                hasArt = true;
                            }
                        }
                    }
                } catch (Throwable tA) {
                    hasArt = false;
                }
            }
            oc.save();
            oc.clipPath(sil);
            // ①a 本体色放射光晕 (颜色渲染成光晕: 中心聚, 外缘散)
            Paint glowR = new Paint(Paint.ANTI_ALIAS_FLAG);
            glowR.setShader(new RadialGradient(s * 0.5f, s * 0.46f,
                    s * 0.62f, (fill & 0x00FFFFFF) | 0xC0000000,
                    (fill & 0x00FFFFFF), Shader.TileMode.CLAMP));
            oc.drawPaint(glowR);
            // ①b 图形轮廓色晕: 图形染本体色, 两层半透明叠画近似光晕
            // (v317-glass 口径: 去 BlurMaskFilter —— 软掩模在大图上开销大
            // 且部分 ROM 渲染发灰; 改 1.26 / 1.10 两档 4D / 70 透明叠画)
            if (hasArt) {
                Bitmap tint = tintCopy(art, fill);
                Paint g1 = new Paint(Paint.ANTI_ALIAS_FLAG
                        | Paint.FILTER_BITMAP_FLAG);
                g1.setAlpha(0x4D);
                float k1 = s * 1.26f;
                float m1 = (s - k1) / 2f;
                oc.drawBitmap(tint, null,
                        new RectF(m1, m1, m1 + k1, m1 + k1), g1);
                Paint g2 = new Paint(Paint.ANTI_ALIAS_FLAG
                        | Paint.FILTER_BITMAP_FLAG);
                g2.setAlpha(0x70);
                float k2 = s * 1.10f;
                float m2 = (s - k2) / 2f;
                oc.drawBitmap(tint, null,
                        new RectF(m2, m2, m2 + k2, m2 + k2), g2);
                if (tint != art && tint != null) {
                    tint.recycle();
                }
            }
            // ② 霜玻璃体: 白雾竖渐变 (磨砂, 底图穿透可见)
            Paint frost = new Paint(Paint.ANTI_ALIAS_FLAG);
            frost.setShader(new LinearGradient(0, 0, 0, s,
                    0x46FFFFFF, 0x1DFFFFFF, Shader.TileMode.CLAMP));
            oc.drawPaint(frost);
            // ③ 白浮雕本体 (图示的白色玻璃雕): 图形染白浮在霜体上,
            //    下垫一丝暗影让浮雕浮起
            if (hasArt) {
                Paint sh = new Paint(Paint.ANTI_ALIAS_FLAG
                        | Paint.FILTER_BITMAP_FLAG);
                sh.setColorFilter(new PorterDuffColorFilter(0x30000000,
                        PorterDuff.Mode.SRC_IN));
                oc.drawBitmap(art, s * 0.008f, s * 0.014f, sh);
                Bitmap relief = tintCopy(art, 0xFFFFFFFF);
                Paint rp = new Paint(Paint.ANTI_ALIAS_FLAG
                        | Paint.FILTER_BITMAP_FLAG);
                rp.setAlpha(0xD6);
                oc.drawBitmap(relief, 0f, 0f, rp);
            } else {
                // 图形提取失败 (单色图/纯色盘): 原图半透玻璃化 (v73 行为)
                Paint body = new Paint(Paint.ANTI_ALIAS_FLAG);
                body.setAlpha(0x8C);
                body.setColorFilter(
                        new ColorMatrixColorFilter(satMatrix(1.22f)));
                oc.drawBitmap(in, 0f, 0f, body);
            }
            // ④a 液态涡纹: v84 撤除 (中间白/黑两道线条按反馈取消,
            // 玻璃面只留整体的 高光带/反光/柔光斑, 不再有线条)
            // ④b 顶部斜向高光带
            Paint hg = new Paint(Paint.ANTI_ALIAS_FLAG);
            hg.setShader(new LinearGradient(0, 0, s * 0.9f, s * 0.9f,
                    0x59FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP));
            oc.drawPaint(hg);
            // ④c 底缘反光
            Paint hg2 = new Paint(Paint.ANTI_ALIAS_FLAG);
            hg2.setShader(new LinearGradient(0, s * 0.60f, 0, s,
                    0x00FFFFFF, 0x3CFFFFFF, Shader.TileMode.CLAMP));
            oc.drawPaint(hg2);
            // ④d 左上柔白光斑 (玻璃聚光)
            Paint spot = new Paint(Paint.ANTI_ALIAS_FLAG);
            spot.setShader(new RadialGradient(s * 0.32f, s * 0.26f,
                    s * 0.52f, 0x47FFFFFF, 0x00FFFFFF,
                    Shader.TileMode.CLAMP));
            oc.drawPaint(spot);
            oc.restore();
            // ⑤ 边缘折射环: 外亮白环
            // v133: 恒绘 ⑤/⑤b 两环 (回退 v128 —— v132 的 折扇不画环撤除;
            // v103~v128 口径下 前景重绘本就盖住沿扇面外弧的两环, 与 v128
            // 真机观感一致)
            Paint bp = new Paint(Paint.ANTI_ALIAS_FLAG);
            bp.setStyle(Paint.Style.STROKE);
            bp.setStrokeWidth(Math.max(2f, s * 0.032f));
            bp.setColor(0xE9FFFFFF);
            oc.drawPath(sil, bp);
            // ⑤b 内渐变环 (左上亮右下淡, 折射感)
            // v100: 贯通拼图坐标 —— v99 用 无坐标 散块剪影 (恒左凹右凸),
            // 行首格 (平左) 内环画出 幻影凹弧 (左缘内侧半月弧线, 反馈
            // "琉璃背景内左侧图标凸应该取消, 与左缘持平"), 行末格 (平右)
            // 内环画出 幻影凸弧; 现与外环同链按行列咬合, 内外环随平缘
            // 走平线, 左右缘不再有凸出弧线
            Paint bpIn = new Paint(Paint.ANTI_ALIAS_FLAG);
            bpIn.setStyle(Paint.Style.STROKE);
            bpIn.setStrokeWidth(Math.max(1.6f, s * 0.022f));
            bpIn.setShader(new LinearGradient(0, 0, s, s,
                    0xB8FFFFFF, 0x24FFFFFF, Shader.TileMode.CLAMP));
            oc.drawPath(silhouettePath(shape, Math.round(s * 0.94f),
                    gr, gc, grows, gcols), bpIn);
            return out;
        } catch (Throwable t) {
            return in;
        }
    }

    /** 染色副本 (SRC_IN): 图形轮廓整体染单色, 供光晕/白浮雕用 */
    private static Bitmap tintCopy(Bitmap src, int color) {
        try {
            Bitmap b = Bitmap.createBitmap(src.getWidth(), src.getHeight(),
                    Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(b);
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            p.setColorFilter(new PorterDuffColorFilter(color,
                    PorterDuff.Mode.SRC_IN));
            c.drawBitmap(src, 0f, 0f, p);
            return b;
        } catch (Throwable t) {
            return src;
        }
    }

    /** 颗粒: 原样 + 全域噪点层 (内缩 1.5% 收边) */
    private static Bitmap grainStyle(Bitmap in, int shape, int base, Bitmap sq,
                                      int s, int gr, int gc, int grows,
                                      int gcols) {
        try {
            Bitmap out = in.copy(Bitmap.Config.ARGB_8888, true);
            Canvas oc = new Canvas(out);
            int[] noise = new int[s * s];
            java.util.Random rnd = new java.util.Random(s * 17L + 3L);
            for (int i = 0; i < noise.length; i++) {
                int v = rnd.nextInt(255);
                int a = 26 + (v % 22);
                noise[i] = (a << 24) | (v << 16) | (v << 8) | v;
            }
            Bitmap nb = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888);
            nb.setPixels(noise, 0, s, 0, 0, s, s);
            Path inset = shapePath(shape, s, gr, gc, grows, gcols);
            try {
                RectF b = new RectF();
                inset.computeBounds(b, true);
                Matrix m = new Matrix();
                m.setScale(0.985f, 0.985f, b.centerX(), b.centerY());
                Path np = new Path();
                inset.transform(m, np);
                inset = np;
            } catch (Throwable t2) {
                // 用原形状
            }
            Paint mp = new Paint(Paint.ANTI_ALIAS_FLAG);
            mp.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_IN));
            Bitmap clipped = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888);
            Canvas cc = new Canvas(clipped);
            cc.drawBitmap(nb, 0f, 0f, null);
            cc.drawPath(inset, mp);
            oc.drawBitmap(clipped, 0f, 0f, null);
            return out;
        } catch (Throwable t) {
            return in;
        }
    }

    /** 手绘: 页色底形 + 外侧歪扭双圈 + 前景字形 (置顶) */
    private static Bitmap sketchStyle(Bitmap in, int shape, int base, Bitmap sq,
                                      int s, int gr, int gc, int grows,
                                      int gcols) {
        try {
            int fill = (base == 0) ? FALLBACK_TINT : base;
            Bitmap out = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888);
            Canvas oc = new Canvas(out);
            Paint fp = new Paint(Paint.ANTI_ALIAS_FLAG);
            fp.setShader(new LinearGradient(0, 0, 0, s,
                    lighten(fill, 0.16f), darken(fill, 0.22f),
                    Shader.TileMode.CLAMP));
            oc.drawPath(shapePath(shape, s, gr, gc, grows, gcols), fp);
            Path sp0 = shapePath(shape, s, gr, gc, grows, gcols);
            Path outer = new Path();
            try {
                outer.op(sp0, new Path(sp0), Path.Op.UNION);
            } catch (Throwable tU78) {
                outer.set(sp0);
            }
            Paint wob = new Paint(Paint.ANTI_ALIAS_FLAG);
            wob.setStyle(Paint.Style.STROKE);
            wob.setStrokeWidth(Math.max(2f, s * 0.030f));
            wob.setStrokeJoin(Paint.Join.ROUND);
            wob.setColor(darken(fill, 0.50f));
            float[] scales = {1.0f, 1.045f};
            for (int ring = 0; ring < 2; ring++) {
                Path sp = outer;
                if (scales[ring] != 1f) {
                    Matrix gm = new Matrix();
                    gm.postScale(scales[ring], scales[ring], s / 2f, s / 2f);
                    Path sc = new Path();
                    outer.transform(gm, sc);
                    sp = sc;
                }
                Path p = wobblePath(sp, s, s * 7L + 11L + ring * 977L);
                if (p != null) {
                    oc.drawPath(p, wob);
                }
            }
            Bitmap gl = glyphMask(sq, s, fill);
            if (gl != null) {
                drawSketchGlyph(oc, gl, fill, s);
                oc.drawBitmap(gl, 0f, 0f, null);
            }
            return out;
        } catch (Throwable t) {
            return in;
        }
    }

    private static void drawSketchGlyph(Canvas oc, Bitmap gl, int fill, int s) {
        try {
            Paint sk = new Paint(Paint.ANTI_ALIAS_FLAG);
            sk.setStyle(Paint.Style.STROKE);
            sk.setStrokeJoin(Paint.Join.ROUND);
            sk.setStrokeCap(Paint.Cap.ROUND);
            sk.setStrokeWidth(Math.max(2f, s * 0.026f));
            sk.setColor(darken(fill, 0.50f));
            Path ctr = glyphContourPath(gl, s);
            if (ctr != null) {
                float[] scales = {0.994f, 1.012f};
                for (int r = 0; r < 2; r++) {
                    Path seg = ctr;
                    if (scales[r] != 1f) {
                        Matrix gm = new Matrix();
                        gm.postScale(scales[r], scales[r], s / 2f, s / 2f);
                        Path sc = new Path();
                        ctr.transform(gm, sc);
                        seg = sc;
                    }
                    Path w = wobblePath(seg, s, s * 13L + 29L + r * 613L);
                    if (w != null) {
                        oc.drawPath(w, sk);
                    }
                }
                return;
            }
            Paint sh = new Paint(Paint.ANTI_ALIAS_FLAG);
            sh.setColor(0x55000000 | (darken(fill, 0.50f) & 0xFFFFFF));
            float off = Math.max(1.5f, s * 0.015f);
            oc.drawBitmap(gl, off, off * 0.6f, sh);
            oc.drawBitmap(gl, -off * 0.7f, off * 0.8f, sh);
        } catch (Throwable t) {
            // 忽略
        }
    }

    private static Path glyphContourPath(Bitmap gl, int s) {
        try {
            if (gl == null || gl.isRecycled() || gl.getWidth() != s) {
                return null;
            }
            int step = Math.max(2, s / 48);
            int w = gl.getWidth();
            int h = gl.getHeight();
            int[] px = new int[w * h];
            gl.getPixels(px, 0, w, 0, 0, w, h);
            int solid = 0;
            int total = 0;
            for (int y = 0; y < h; y += step) {
                for (int x = 0; x < w; x += step) {
                    total++;
                    if ((px[y * w + x] >>> 24) >= 96) {
                        solid++;
                    }
                }
            }
            if (total <= 0 || solid * 2 >= total) {
                return null;
            }
            Path p = new Path();
            boolean any = false;
            for (int y = 0; y < h; y += step) {
                boolean run = false;
                for (int x = 0; x <= w; x += step) {
                    boolean on = x < w && (px[y * w + x] >>> 24) >= 96;
                    if (on && !run) {
                        p.moveTo(x, y);
                        run = true;
                        any = true;
                    } else if (!on && run) {
                        p.lineTo(x, y);
                        p.lineTo(x, y + step);
                        p.lineTo(x - step, y + step);
                        p.close();
                        run = false;
                    }
                }
                if (run) {
                    p.lineTo(w, y);
                    p.lineTo(w, y + step);
                    p.close();
                }
            }
            return any ? p : null;
        } catch (Throwable t) {
            return null;
        }
    }

    /** 沿路径轮廓法向抖动重描 (手绘歪扭线) */
    private static Path wobblePath(Path src, float s, long seed) {
        try {
            PathMeasure pm = new PathMeasure(src, false);
            if (pm.getLength() <= 0) {
                return null;
            }
            Path out = new Path();
            java.util.Random rnd = new java.util.Random(seed);
            float[] pos = new float[2];
            float[] tan = new float[2];
            do {
                float len = pm.getLength();
                int steps = Math.max(26, Math.min(96, (int) (len / (s * 0.02f))));
                float phase = rnd.nextFloat() * 6.2831853f;
                for (int i = 0; i <= steps; i++) {
                    pm.getPosTan(len * i / steps, pos, tan);
                    float off = (float) Math.sin(i * 0.55 + phase) * s * 0.016f
                            + (rnd.nextFloat() - 0.5f) * s * 0.015f;
                    float nx = -tan[1];
                    float ny = tan[0];
                    if (i == 0) {
                        out.moveTo(pos[0] + nx * off, pos[1] + ny * off);
                    } else {
                        out.lineTo(pos[0] + nx * off, pos[1] + ny * off);
                    }
                }
                out.close();
            } while (pm.nextContour());
            return out;
        } catch (Throwable t) {
            return null;
        }
    }

    /**
     * 毛绒: 整体柔化 (缩放模糊) + 细颗粒 (棉绒质感) + 顶部柔光 + 绒毛内缘
     * (沿轮廓边界向内画随机短绒, 明暗两色交替 -> 毛绒绒边)。
     */
    private static Bitmap plushStyle(Bitmap in, int shape, int base, int s,
                                     int gr, int gc, int grows, int gcols) {
        try {
            int small = Math.max(6, s / 3);
            Bitmap soft = Bitmap.createScaledBitmap(in, small, small, false);
            soft = Bitmap.createScaledBitmap(soft, s, s, true);
            int[] px = new int[s * s];
            soft.getPixels(px, 0, s, 0, 0, s, s);
            int[] a = new int[s * s];
            long seed = 0x9E3779B9L ^ (s * 131L);
            for (int y = 0; y < s; y++) {
                float lit = (1f - y / (float) s) * 0.16f;
                for (int x = 0; x < s; x++) {
                    int i = y * s + x;
                    int al = px[i] >>> 24;
                    a[i] = al;
                    if (al < 8) {
                        continue;
                    }
                    seed = seed * 6364136223846793005L + 1442695040888963407L;
                    int n = (int) ((seed >>> 33) % 29) - 14;          // -14..14 细颗粒
                    int r = clamp8(((px[i] >> 16) & 0xFF) + n);
                    int g = clamp8(((px[i] >> 8) & 0xFF) + n);
                    int b = clamp8((px[i] & 0xFF) + n);
                    r = clamp8(Math.round(r + (255 - r) * lit));
                    g = clamp8(Math.round(g + (255 - g) * lit));
                    b = clamp8(Math.round(b + (255 - b) * lit));
                    px[i] = (al << 24) | (r << 16) | (g << 8) | b;
                }
            }
            Bitmap out = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888);
            out.setPixels(px, 0, s, 0, 0, s, s);
            Canvas oc = new Canvas(out);
            // 外层绒雾: 轮廓放大 2% 的柔光晕 (仍被终局形状收边)
            Paint halo = new Paint(Paint.ANTI_ALIAS_FLAG);
            halo.setStyle(Paint.Style.STROKE);
            halo.setStrokeWidth(Math.max(4f, s * 0.095f));
            halo.setColor((lighten(base == 0 ? FALLBACK_TINT : base, 0.42f)
                    & 0x00FFFFFF) | 0x50000000);
            oc.drawPath(shapePath(shape, s, gr, gc, grows, gcols), halo);
            Paint fp = new Paint(Paint.ANTI_ALIAS_FLAG);
            fp.setStyle(Paint.Style.STROKE);
            fp.setStrokeCap(Paint.Cap.ROUND);
            fp.setStrokeWidth(Math.max(1.8f, s * 0.030f));
            int lite = lighten(base == 0 ? FALLBACK_TINT : base, 0.62f);
            int dark = darken(base == 0 ? FALLBACK_TINT : base, 0.62f);
            // 绒毛内缘: 边界像素向内画短绒 (明暗两色交替 -> 毛绒绒边)
            for (int y = 1; y < s - 1; y++) {
                for (int x = 1; x < s - 1; x++) {
                    int i = y * s + x;
                    if (a[i] < 120) {
                        continue;
                    }
                    boolean edge = a[i - 1] < 40 || a[i + 1] < 40
                            || a[i - s] < 40 || a[i + s] < 40;
                    if (!edge) {
                        continue;
                    }
                    int dx = a[i - 1] - a[i + 1];
                    int dy = a[i - s] - a[i + s];
                    float len = s * (0.090f + 0.110f * ((x * 7 + y * 13) % 7) / 7f);
                    float mag = Math.max(1f, (float) Math.sqrt(dx * dx + dy * dy));
                    float ux = dx / mag;
                    float uy = dy / mag;
                    fp.setColor(((x + y) & 1) == 0 ? lite : dark);
                    oc.drawLine(x, y, x + ux * len, y + uy * len, fp);
                    // 第二层反向短绒, 增强绒感
                    if (((x * 3 + y * 5) & 3) == 0) {
                        fp.setColor(lite);
                        oc.drawLine(x, y, x - ux * len * 0.55f,
                                y - uy * len * 0.55f, fp);
                    }
                }
            }
            // 顶部柔光 (毛绒受光面)
            Paint shine = new Paint(Paint.ANTI_ALIAS_FLAG);
            shine.setShader(new android.graphics.RadialGradient(
                    s * 0.36f, s * 0.26f, s * 0.52f,
                    new int[]{0x3CFFFFFF, 0x00FFFFFF}, new float[]{0f, 1f},
                    android.graphics.Shader.TileMode.CLAMP));
            oc.drawPath(shapePath(shape, s, gr, gc, grows, gcols), shine);
            return out;
        } catch (Throwable t) {
            return in;
        }
    }

    /**
     * 凝霜 (v20 新增, 替代晕染): 冰霜覆盖意境 ——
     * ① 冷色雪覆底 (页色冷化 + 自上而下白霜渐变); ② 冰羽晶 (自外缘向内
     * 分叉的细白羽线, 种子由底色定, 恒定可复现); ③ 霜缘 (内缩一圈厚白霜);
     * ④ 冰晶粒 (随机小亮点); ⑤ 前景字形提亮置顶。
     */
    private static Bitmap frostGlazeStyle(Bitmap in, int shape, int base,
                                          Bitmap sq, int s, int gr, int gc,
                                          int grows, int gcols) {
        try {
            int fill = (base == 0) ? FALLBACK_TINT : base;
            int cold = frostCool(fill);
            Bitmap out = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888);
            Canvas oc = new Canvas(out);
            // ① 冷化雪覆底 + 竖向白霜渐变
            Paint fp = new Paint(Paint.ANTI_ALIAS_FLAG);
            fp.setColor(cold);
            oc.drawPath(shapePath(shape, s, gr, gc, grows, gcols), fp);
            fp.setShader(new LinearGradient(0, 0, 0, s,
                    0xE6FFFFFF, 0x40D6E8F2, Shader.TileMode.CLAMP));
            oc.drawPath(shapePath(shape, s, gr, gc, grows, gcols), fp);
            // ② 冰羽晶 (自外缘向内分叉; 确定性种子)
            Path feather = new Path();
            long seed = (fill & 0xFFFFFFL) * 1315423911L + 97L;
            java.util.Random rnd = new java.util.Random(seed);
            Paint flake = new Paint(Paint.ANTI_ALIAS_FLAG);
            flake.setStyle(Paint.Style.STROKE);
            flake.setStrokeCap(Paint.Cap.ROUND);
            flake.setStrokeWidth(Math.max(1.4f, s * 0.012f));
            flake.setColor(0xB8FFFFFF);
            for (int b = 0; b < 9; b++) {
                double ang = rnd.nextDouble() * Math.PI * 2;
                float rr = s * (0.32f + rnd.nextFloat() * 0.16f);
                float x0 = (float) (s / 2.0 + Math.cos(ang) * rr * 0.52);
                float y0 = (float) (s / 2.0 + Math.sin(ang) * rr * 0.52);
                float x1 = (float) (s / 2.0 + Math.cos(ang) * rr);
                float y1 = (float) (s / 2.0 + Math.sin(ang) * rr);
                feather.moveTo(x0, y0);
                feather.lineTo(x1, y1);
                // 主羽两侧分叉小枝
                int forks = 2 + rnd.nextInt(2);
                for (int f = 0; f < forks; f++) {
                    float ft = 0.35f + 0.25f * f;
                    float mx = x0 + (x1 - x0) * ft;
                    float my = y0 + (y1 - y0) * ft;
                    double fa = ang + (rnd.nextBoolean() ? 1.1 : -1.1);
                    float flen = rr * 0.14f * (1f - ft * 0.5f);
                    feather.moveTo(mx, my);
                    feather.lineTo(mx + (float) (Math.cos(fa) * flen),
                            my + (float) (Math.sin(fa) * flen));
                }
            }
            oc.save();
            oc.clipPath(shapePath(shape, s, gr, gc, grows, gcols));
            oc.drawPath(feather, flake);
            // ④ 冰晶粒 (小亮点)
            Paint dot = new Paint(Paint.ANTI_ALIAS_FLAG);
            dot.setColor(0xE6FFFFFF);
            for (int d0 = 0; d0 < 14; d0++) {
                float dx = rnd.nextFloat() * s;
                float dy = rnd.nextFloat() * s;
                float dr = Math.max(1f, s * (0.008f + rnd.nextFloat() * 0.014f));
                oc.drawCircle(dx, dy, dr, dot);
            }
            oc.restore();
            // ③ 霜缘: 形状内缩描厚白霜环
            Paint rim = new Paint(Paint.ANTI_ALIAS_FLAG);
            rim.setStyle(Paint.Style.STROKE);
            rim.setStrokeWidth(s * 0.06f);
            rim.setColor(0x99F2F8FC);
            oc.drawPath(shapePath(shape, Math.round(s * 0.94f),
                    gr, gc, grows, gcols), rim);
            // ⑤ 前景字形 (提亮霜面) 置顶
            Bitmap gl = glyphMask(sq, s, fill);
            if (gl != null) {
                oc.drawBitmap(gl, 0f, 0f, null);
            }
            return out;
        } catch (Throwable t) {
            return in;
        }
    }

    /** 冷化色: 复用既有 frostCool (雾凇同款, 凝霜底共用) */

    private static int clamp8(int v) {
        return v < 0 ? 0 : (v > 255 ? 255 : v);
    }

    /** 雾凇: 冰蓝渐变底 + 霜针放射 + 六向冰枝 + 雾边 + 前景冷色置顶 */
    private static Bitmap frostStyle(Bitmap in, int shape, int base,
                                     Bitmap sq, int s, int gr, int gc,
                                     int grows, int gcols) {
        try {
            Bitmap out = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888);
            Canvas oc = new Canvas(out);
            int fill = (base == 0) ? FALLBACK_TINT : base;
            int cool = frostCool(fill);
            int lite = frostCool(lighten(fill, 0.45f));
            Paint fp = new Paint(Paint.ANTI_ALIAS_FLAG);
            fp.setShader(new LinearGradient(0, 0, 0, s, lite, cool,
                    Shader.TileMode.CLAMP));
            oc.drawPath(shapePath(shape, s, gr, gc, grows, gcols), fp);
            java.util.Random rnd = new java.util.Random(s * 29L + 7L);
            Paint ic = new Paint(Paint.ANTI_ALIAS_FLAG);
            ic.setStrokeWidth(Math.max(1f, s * 0.008f));
            ic.setColor(0xB8FFFFFF);
            float c = s / 2f;
            for (int i = 0; i < 46; i++) {
                double ang = rnd.nextDouble() * Math.PI * 2.0;
                float r0 = s * (0.05f + rnd.nextFloat() * 0.07f);
                float len = s * (0.14f + rnd.nextFloat() * 0.24f);
                ic.setAlpha(52 + (int) (rnd.nextFloat() * 78f));
                oc.drawLine(c + (float) (r0 * Math.cos(ang)),
                        c + (float) (r0 * Math.sin(ang)),
                        c + (float) ((r0 + len) * Math.cos(ang)),
                        c + (float) ((r0 + len) * Math.sin(ang)), ic);
            }
            Paint br = new Paint(Paint.ANTI_ALIAS_FLAG);
            br.setStrokeWidth(Math.max(1.5f, s * 0.014f));
            br.setColor(0xC2FFFFFF);
            Paint dot = new Paint(Paint.ANTI_ALIAS_FLAG);
            dot.setColor(0xD9FFFFFF);
            for (int i = 0; i < 6; i++) {
                double ang = Math.PI * 2.0 * i / 6.0 + 0.26;
                float r1 = s * 0.34f;
                float x1 = c + (float) (r1 * Math.cos(ang));
                float y1 = c + (float) (r1 * Math.sin(ang));
                oc.drawLine(c, c, x1, y1, br);
                float r2 = s * 0.45f;
                float x2 = c + (float) (r2 * Math.cos(ang));
                float y2 = c + (float) (r2 * Math.sin(ang));
                oc.drawCircle(x2, y2, Math.max(1.2f, s * 0.014f), dot);
            }
            Paint mist = new Paint(Paint.ANTI_ALIAS_FLAG);
            mist.setStyle(Paint.Style.STROKE);
            mist.setStrokeWidth(Math.max(2f, s * 0.05f));
            mist.setColor(0x30FFFFFF);
            oc.drawPath(shapePath(shape, Math.round(s - mist.getStrokeWidth() * 1.5f),
                    gr, gc, grows, gcols),
                    mist);
            Bitmap gl = glyphMask(sq, s, cool);
            if (!frostGlyphSafe(gl, s)) {
                gl = null;
            }
            if (gl != null) {
                ColorMatrix cm = new ColorMatrix();
                cm.setSaturation(0.35f);
                float[] m = cm.getArray();
                for (int ch = 0; ch < 3; ch++) {
                    for (int k = 0; k < 5; k++) {
                        m[ch * 5 + k] *= 0.72f;
                    }
                }
                oc.drawBitmap(gl, 0f, 0f, paintOf(cm));
            } else if (sq != null) {
                try {
                    Bitmap am = sq.extractAlpha();
                    if (am != null) {
                        Paint rim = new Paint(Paint.ANTI_ALIAS_FLAG);
                        rim.setColor(0xE6224A5E);
                        Matrix rm = new Matrix();
                        float kr = 0.83f;
                        rm.postScale(kr, kr, s / 2f, s / 2f);
                        Bitmap rimB = Bitmap.createBitmap(s, s,
                                Bitmap.Config.ARGB_8888);
                        new Canvas(rimB).drawBitmap(am, rm, rim);
                        float off = Math.max(1.5f, s * 0.014f);
                        for (int i = 0; i < 4; i++) {
                            float dx = (i == 0) ? off : (i == 1) ? -off : 0f;
                            float dy = (i == 2) ? off : (i == 3) ? -off : 0f;
                            oc.drawBitmap(rimB, dx, dy, null);
                        }
                    }
                    Matrix m2 = new Matrix();
                    m2.postScale(0.78f, 0.78f, s / 2f, s / 2f);
                    oc.drawBitmap(sq, m2, new Paint(Paint.ANTI_ALIAS_FLAG));
                } catch (Throwable tF) {
                    // 保底
                }
            }
            return out;
        } catch (Throwable t) {
            return in;
        }
    }

    private static boolean frostGlyphSafe(Bitmap gl, int s) {
        try {
            if (gl == null || gl.isRecycled()) {
                return false;
            }
            int n = gl.getWidth() * gl.getHeight();
            if (n <= 0) {
                return false;
            }
            int[] px = new int[n];
            gl.getPixels(px, 0, gl.getWidth(), 0, 0, gl.getWidth(), gl.getHeight());
            int hit = 0;
            for (int i = 0; i < n; i++) {
                if ((px[i] >>> 24) >= 32) {
                    hit++;
                    if (hit > n * 0.015f) {
                        return true;
                    }
                }
            }
            return false;
        } catch (Throwable t) {
            return gl != null;
        }
    }

    private static int frostCool(int color) {
        try {
            int r = (color >> 16) & 0xFF;
            int g = (color >> 8) & 0xFF;
            int b = color & 0xFF;
            float[] hsv = new float[3];
            android.graphics.Color.RGBToHSV(r, g, b, hsv);
            hsv[0] = 205f;
            hsv[1] = Math.min(1f, hsv[1] * 0.55f + 0.18f);
            hsv[2] = Math.min(1f, hsv[2] * 0.88f + 0.10f);
            return 0xFF000000 | android.graphics.Color.HSVToColor(hsv);
        } catch (Throwable t) {
            return 0xFF8FB6CE;
        }
    }

    private static Bitmap neonStyle(Bitmap in, int shape, int base, Bitmap sq,
                                    int s, int gr, int gc, int grows,
                                    int gcols) {
        try {
            Bitmap out = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888);
            Canvas oc = new Canvas(out);
            Paint bp = new Paint(Paint.ANTI_ALIAS_FLAG);
            bp.setColor(0xFF101016);
            oc.drawPath(shapePath(shape, s, gr, gc, grows, gcols), bp);
            int neon = neonColor(base == 0 ? FALLBACK_TINT : base);
            Paint glow = new Paint(Paint.ANTI_ALIAS_FLAG);
            glow.setStyle(Paint.Style.STROKE);
            glow.setStrokeWidth(Math.max(2f, s * 0.045f));
            glow.setColor(neon);
            float off = Math.max(1.5f, s * 0.022f);
            for (int i = 0; i < 4; i++) {
                oc.save();
                float dx = (i == 0) ? off : (i == 1) ? -off : 0f;
                float dy = (i == 2) ? off : (i == 3) ? -off : 0f;
                oc.translate(dx, dy);
                glow.setAlpha(70);
                oc.drawPath(shapePath(shape, Math.round(s - glow.getStrokeWidth()),
                        gr, gc, grows, gcols), glow);
                oc.restore();
            }
            glow.setAlpha(235);
            oc.drawPath(shapePath(shape, Math.round(s - glow.getStrokeWidth()),
                        gr, gc, grows, gcols), glow);
            Bitmap gl = glyphMask(sq, s, 0xFF101016);
            if (gl != null) {
                Paint gp = new Paint(Paint.ANTI_ALIAS_FLAG);
                gp.setColorFilter(new ColorMatrixColorFilter(neonMatrix(neon)));
                for (int i = 0; i < 4; i++) {
                    float dx = (i == 0) ? off : (i == 1) ? -off : 0f;
                    float dy = (i == 2) ? off : (i == 3) ? -off : 0f;
                    oc.save();
                    oc.translate(dx, dy);
                    gp.setAlpha(90);
                    oc.drawBitmap(gl, 0f, 0f, gp);
                    oc.restore();
                }
                gp.setAlpha(255);
                oc.drawBitmap(gl, 0f, 0f, paintOf(satMatrix(1.7f)));
            }
            return out;
        } catch (Throwable t) {
            return in;
        }
    }

    private static ColorMatrix neonMatrix(int neon) {
        float r = ((neon >> 16) & 0xFF) / 255f;
        float g = ((neon >> 8) & 0xFF) / 255f;
        float b = (neon & 0xFF) / 255f;
        return new ColorMatrix(new float[]{
                r, 0f, 0f, 0f, 0f,
                0f, g, 0f, 0f, 0f,
                0f, 0f, b, 0f, 0f,
                0f, 0f, 0f, 1f, 0f});
    }

    /* ---------------- 纹路叠加 (形状内雕纹) ---------------- */


    /**
     * 已绘制位图按形状像素级收边 (v32 公开入口): 供 不经过
     * transformSquare 的手绘底板 (前景分支/网页地球) 兑底 —— 无论
     * clipPath 在机型上是否生效, 恒按当前形状出图。
     */
    public static Bitmap trimToShape(Bitmap bmp, int shape, int gr, int gc,
                                     int grows, int gcols) {
        if (bmp == null) {
            return null;
        }
        try {
            Bitmap out = maskByPixels(bmp, shape,
                    shapePath(shape, bmp.getWidth(), gr, gc, grows, gcols),
                    gr, gc, grows, gcols);
            // v404: 纸鸢尾线 = 页色填实 + 黑线描轮廓 (蒙形收边后画, 盖住
            // 被 nonzero 绕向挖出来的那道洞)
            if (shape == 13 && out != null) {
                drawKiteTail(out, pageColorNow());
            }
            return out;
        } catch (Throwable t) {
            return bmp;
        }
    }

    /** 当前页色 (无上下文时回落纯白) —— 供 drawKiteTail 取色 */
    private static int pageColorNow() {
        try {
            android.content.Context c = Palette.appContext();
            if (c != null) {
                return Prefs.pageColor(c, Prefs.curTab());
            }
        } catch (Throwable t) {
            // 取色失败回落
        }
        return 0xFFFFFFFF;
    }

    /**
     * v404: 纸鸢尾带几何 (只取 Z 字尾带, 菱面归一参数与 kiteV73 同口径)。
     * 返回 { 中线点列(2n), 半宽 } —— 供填色 / 描轮廓共用。
     */
    private static Object[] kiteTailGeom(float s) {
        float[][] face = {
                {-0.05f, -0.46f}, {0.42f, 0.02f}, {0.05f, 0.46f}, {-0.42f, -0.02f}
        };
        float[][] tail = {
                {-0.12f, 0.02f}, {0.26f, 0.10f}, {0.34f, 0.38f},
                {0.50f, 0.58f}, {0.70f, 0.78f}
        };
        float faceR = 0f;
        for (int i = 0; i < face.length; i++) {
            faceR = Math.max(faceR, (float) Math.sqrt(
                    face[i][0] * face[i][0] + face[i][1] * face[i][1]));
        }
        float kF = (faceR > 1e-4f) ? 0.97f / faceR : 1f;
        float ax = tail[0][0];
        float ay = tail[0][1];
        float tailR = 0f;
        for (int i = 0; i < tail.length; i++) {
            float dx = tail[i][0] - ax;
            float dy = tail[i][1] - ay;
            tailR = Math.max(tailR, (float) Math.sqrt(dx * dx + dy * dy));
        }
        float kT = (tailR > 1e-4f) ? 1.15f / tailR : 1f;
        float c = s / 2f;
        float sx = c + ax * kF * c;
        float sy = c + ay * kF * c;
        float[] tm = new float[tail.length * 2];
        for (int i = 0; i < tail.length; i++) {
            tm[i * 2] = sx + (tail[i][0] - ax) * kT * c;
            tm[i * 2 + 1] = sy + (tail[i][1] - ay) * kT * c;
        }
        tm = chaikin(tm, 2);
        return new Object[]{tm, Float.valueOf(s * 0.024f * kT)};
    }

    /** v404: 尾带左右两侧边线 (开路径, 描黑轮廓用; 不含端头封口) */
    private static Path kiteTailSides(float s) {
        Path p = new Path();
        try {
            Object[] g = kiteTailGeom(s);
            float[] m = (float[]) g[0];
            float halfW = ((Float) g[1]).floatValue();
            int n = m.length / 2;
            if (n < 2) {
                return p;
            }
            float[] lx = new float[n];
            float[] ly = new float[n];
            float[] rx = new float[n];
            float[] ry = new float[n];
            for (int i = 0; i < n; i++) {
                float dx;
                float dy;
                if (i == 0) {
                    dx = m[2] - m[0];
                    dy = m[3] - m[1];
                } else if (i == n - 1) {
                    dx = m[i * 2] - m[(i - 1) * 2];
                    dy = m[i * 2 + 1] - m[(i - 1) * 2 + 1];
                } else {
                    dx = m[(i + 1) * 2] - m[(i - 1) * 2];
                    dy = m[(i + 1) * 2 + 1] - m[(i - 1) * 2 + 1];
                }
                float len = (float) Math.sqrt(dx * dx + dy * dy);
                if (len < 1e-4f) {
                    len = 1f;
                }
                float nx = -dy / len;
                float ny = dx / len;
                lx[i] = m[i * 2] + nx * halfW;
                ly[i] = m[i * 2 + 1] + ny * halfW;
                rx[i] = m[i * 2] - nx * halfW;
                ry[i] = m[i * 2 + 1] - ny * halfW;
            }
            p.moveTo(lx[0], ly[0]);
            for (int i = 1; i < n; i++) {
                p.lineTo(lx[i], ly[i]);
            }
            p.moveTo(rx[0], ry[0]);
            for (int i = 1; i < n; i++) {
                p.lineTo(rx[i], ry[i]);
            }
        } catch (Throwable t) {
            p.reset();
        }
        return p;
    }

    /**
     * v404: 纸鸢筝面上的尾线 —— 填页色 + 黑线描轮廓。
     * 反馈 "纸鸢筝面上的线应该改成页色 (用黑线描轮廓)": 此前尾带与菱面在
     * 同一 Path 里绕向相反, nonzero 蒙形把菱面内的尾带挖成一道洞, 洞里露
     * 出的是弹窗底/页色, 看着像一条没轮廓的缝 (而且连前景字形也被收边切
     * 断)。现在蒙形收边之后单独把尾带按页色填实、沿两侧描一道黑线, 这条
     * 线才算真正"画"在筝面上。
     */
    public static void drawKiteTail(Bitmap bmp, int pageColor) {
        if (bmp == null || bmp.isRecycled()) {
            return;
        }
        try {
            float s = bmp.getWidth();
            Canvas cv = new Canvas(bmp);
            int save = cv.save();
            // 黑线只描在纸鸢轮廓内侧 (外半幅被裁掉, 不越出剪影)
            cv.clipPath(kiteUnionPath(s));
            Object[] g = kiteTailGeom(s);
            float[] m = (float[]) g[0];
            float halfW = ((Float) g[1]).floatValue();
            Path strip = new Path();
            ribbon(strip, m, halfW);
            Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
            fill.setStyle(Paint.Style.FILL);
            fill.setColor(pageColor | 0xFF000000);
            // v405: 菱面里那一段线改按筝面自身的颜色 (反馈 "纸鸢菱形面里
            // 的线应该用蓝色") —— 落笔前先在菱面内取一处纯净的筝面色, 填完
            // 页色后只把菱面范围内的尾带重填一遍: 面上是蓝线 (只剩黑轮廓),
            // 面外仍是页色。
            int faceCol = facePlateColor(bmp, s);
            cv.drawPath(strip, fill);
            if (faceCol != 0) {
                int fs = cv.save();
                cv.clipPath(kiteFacePath(s));
                fill.setColor(faceCol);
                cv.drawPath(strip, fill);
                cv.restoreToCount(fs);
            }
            Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
            line.setStyle(Paint.Style.STROKE);
            line.setStrokeWidth(Math.max(1.4f, s * 0.011f));
            line.setStrokeJoin(Paint.Join.ROUND);
            line.setStrokeCap(Paint.Cap.ROUND);
            line.setColor(0xFF000000);
            cv.drawPath(kiteTailSides(s), line);
            cv.restoreToCount(save);
        } catch (Throwable t) {
            // 纸鸢尾线绘制失败不影响图标本体
        }
    }

    /** v405: 纸鸢菱面路径 (圆角菱形, 与 kiteV73 同口径) */
    private static Path kiteFacePath(float s) {
        Path faceP = new Path();
        try {
            float[][] face = {
                    {-0.05f, -0.46f}, {0.42f, 0.02f}, {0.05f, 0.46f}, {-0.42f, -0.02f}
            };
            float faceR = 0f;
            for (int i = 0; i < face.length; i++) {
                faceR = Math.max(faceR, (float) Math.sqrt(
                        face[i][0] * face[i][0] + face[i][1] * face[i][1]));
            }
            float kF = (faceR > 1e-4f) ? 0.97f / faceR : 1f;
            float c = s / 2f;
            float[] fp = new float[8];
            for (int i = 0; i < 4; i++) {
                fp[i * 2] = c + face[i][0] * kF * c;
                fp[i * 2 + 1] = c + face[i][1] * kF * c;
            }
            roundedPoly(faceP, fp, s * 0.045f);
        } catch (Throwable t) {
            faceP.reset();
            faceP.addCircle(s / 2f, s / 2f, s * 0.46f, Path.Direction.CW);
        }
        return faceP;
    }

    /**
     * v405: 取筝面 (菱面) 自身的颜色 —— 在菱形面内避开尾带/前景字形的几处
     * 采样, 每个点取 5x5 窗口的出现最多的颜色 (躲开纹路小点与抗锯齿边)。
     * 全取不到返回 0 (调用方保持页色)。
     */
    private static int facePlateColor(Bitmap bmp, float s) {
        try {
            int w = bmp.getWidth();
            int h = bmp.getHeight();
            Path face = kiteFacePath(w);
            android.graphics.Region reg = new android.graphics.Region();
            if (!reg.setPath(face, new android.graphics.Region(0, 0, w, h))) {
                return 0;
            }
            int[] px = new int[w * h];
            bmp.getPixels(px, 0, w, 0, 0, w, h);
            int pc = pageColorNow();
            int pr = (pc >> 16) & 0xFF;
            int pg = (pc >> 8) & 0xFF;
            int pb = pc & 0xFF;
            int ink = 0xFF000000;
            try {
                android.content.Context ac = Palette.appContext();
                if (ac != null) {
                    ink = Prefs.fgInkColor();
                }
            } catch (Throwable tInk) {
                ink = 0xFF000000;
            }
            int ir = (ink >> 16) & 0xFF;
            int ig = (ink >> 8) & 0xFF;
            int ib = ink & 0xFF;
            java.util.HashMap<Integer, Integer> cnt = new java.util.HashMap<>();
            int total = 0;
            for (int y = 0; y < h; y++) {
                for (int x = 0; x < w; x++) {
                    if (!reg.contains(x, y)) {
                        continue;
                    }
                    int c = px[y * w + x];
                    if ((c >>> 24) < 0xF0) {
                        continue;
                    }
                    int r = (c >> 16) & 0xFF;
                    int g = (c >> 8) & 0xFF;
                    int b = c & 0xFF;
                    // v406: 只认"不是底色/页色那一档"的面色 —— 反馈 "你这个
                    // 是底色 (壁纸色), 我要的是页色填充": 底色 (弹窗底/壁纸
                    // 取色) 会把整面染成同一色, 必须跳过它才取得到筝面本身
                    // 的那一色 (蓝)
                    if (Math.abs(r - pr) + Math.abs(g - pg) + Math.abs(b - pb) < 56) {
                        continue;
                    }
                    // 前景墨 (字形) 那一档同理跳过, 取的是"面"色不是"字"色
                    if (Math.abs(r - ir) + Math.abs(g - ig) + Math.abs(b - ib) < 56) {
                        continue;
                    }
                    float lum = (0.299f * r + 0.587f * g + 0.114f * b) / 255f;
                    if (lum < 0.12f || lum > 0.97f) {
                        continue;
                    }
                    total++;
                    Integer n = cnt.get(Integer.valueOf(c));
                    cnt.put(Integer.valueOf(c), Integer.valueOf(n == null ? 1 : n.intValue() + 1));
                }
            }
            if (total < 16) {
                return 0;
            }
            int best = 0;
            int bestN = 0;
            for (java.util.Map.Entry<Integer, Integer> e : cnt.entrySet()) {
                int v = e.getValue().intValue();
                if (v > bestN) {
                    bestN = v;
                    best = e.getKey().intValue();
                }
            }
            if (bestN < total * 0.25f) {
                return 0;                                 // 面色太散 (纹路) 不稳妥
            }
            return best | 0xFF000000;
        } catch (Throwable t) {
            return 0;
        }
    }

    /**
     * v404: 无洞的纸鸢整体轮廓 (菱面 ∪ 尾带, WINDING 求并)。
     * 蒙形用的 shapePath(13) 里尾带绕向与菱面相反, nonzero 会挖出洞;
     * 这里按并集重建, 只用于把黑描边裁在剪影内侧。
     */
    private static Path kiteUnionPath(float s) {
        Path out = new Path();
        try {
            Object[] g = kiteTailGeom(s);
            float[] m = (float[]) g[0];
            float halfW = ((Float) g[1]).floatValue();
            float faceR = 0f;
            float[][] face = {
                    {-0.05f, -0.46f}, {0.42f, 0.02f}, {0.05f, 0.46f}, {-0.42f, -0.02f}
            };
            for (int i = 0; i < face.length; i++) {
                faceR = Math.max(faceR, (float) Math.sqrt(
                        face[i][0] * face[i][0] + face[i][1] * face[i][1]));
            }
            float kF = (faceR > 1e-4f) ? 0.97f / faceR : 1f;
            float c = s / 2f;
            float[] fp = new float[8];
            for (int i = 0; i < 4; i++) {
                fp[i * 2] = c + face[i][0] * kF * c;
                fp[i * 2 + 1] = c + face[i][1] * kF * c;
            }
            Path faceP = kiteFacePath(s);
            Path tailP = new Path();
            ribbon(tailP, m, halfW);
            out.op(faceP, tailP, Path.Op.UNION);
        } catch (Throwable t) {
            // 并集失败则退回菱面
            out.reset();
            out.addCircle(s / 2f, s / 2f, s * 0.46f, Path.Direction.CW);
        }
        return out;
    }

    /** 形状路径 (19 式, 归一化满幅居中) ---------------- */

    public static Path shapePath(int shape, float s) {
        return shapePath(shape, s, 0, 0, 0, 0);
    }

    /**
     * 形状路径 (v24 重载: 拼图按应用列表行列排版自适应咬合 ——
     * gr/gc = 格坐标, grows/gcols = 排版行列; 其余形状忽略坐标)。
     */
    public static Path shapePath(int shape, float s, int gr, int gc,
                                 int grows, int gcols) {
        Path raw = rawShapePath(shape, s, gr, gc, grows, gcols);
        if (shape == 13) {
            return raw;                             // 纸鸢: 菱面/尾线分别归一
        }
        try {
            RectF b = new RectF();
            raw.computeBounds(b, true);
            float w = b.width();
            float h = b.height();
            if (w <= 0 || h <= 0) {
                return raw;
            }
            float k = s / Math.max(w, h);
            if (k < 0.999f || k > 1.001f || b.left != 0 || b.top != 0
                    || b.right != s || b.bottom != s) {
                Matrix m = new Matrix();
                float cx = b.centerX();
                float cy = b.centerY();
                m.postTranslate(s / 2f - cx, s / 2f - cy);
                m.postScale(k, k, s / 2f, s / 2f);
                Path np = new Path();
                raw.transform(m, np);
                np.computeBounds(b, true);
                float dx = (s - b.width()) / 2f - b.left;
                float dy = (s - b.height()) / 2f - b.top;
                Matrix m2 = new Matrix();
                m2.postTranslate(dx, dy);
                Path fp = new Path();
                np.transform(m2, fp);
                try {
                    fp.setFillType(raw.getFillType());
                } catch (Throwable t67) {
                    // 旧系统无碍
                }
                return fp;
            }
            return raw;
        } catch (Throwable t) {
            return raw;
        }
    }

    private static Path rawShapePath(int shape, float s, int gr, int gc,
                                     int grows, int gcols) {
        Path p = new Path();
        float c = s / 2f;
        switch (shape) {
            // v48: 方圆 (旧 1) 移除, 旧 >=2 整体 -1
            // v64: 枕风 (旧 2) 移除, 旧 >=3 整体 -1
            case 1:                                 // 月门
                arch(p, s);
                break;
            case 2:                                 // 圭锥
                peak(p, s);
                break;
            case 3:                                 // 卷轴
                scrollShape(p, s);
                break;
            case 4:                                 // 星辰 (五印)
                regularPoly(p, s, 5, s * 0.16f);
                break;
            case 5:                                 // 香菱 (宝钻)
                gem(p, s);
                break;
            case 6:                                 // 珑方
                lobedSquare(p, s);
                break;
            case 7:                                 // 蜂巢
                regularPoly(p, s, 6, s * 0.13f);
                break;
            case 8:                                 // 四瓣
                clover(p, s);
                break;
            case 9:                                 // 千瓣
                wave(p, s, 0.80f, 0.17f, 16, 0f);
                break;
            case 10:                                // 云朵
                cloud(p, s);
                break;
            case 11:                                // 桃符 (180° 中心对称心形)
                heart(p, s);
                try {
                    Matrix mm = new Matrix();
                    mm.setScale(-1f, -1f, s / 2f, s / 2f);
                    Path mq = new Path();
                    p.transform(mm, mq);
                    p.set(mq);
                } catch (Throwable t68) {
                    // 退化为原心形
                }
                break;
            case 12:                                // 浮梦
                ghost(p, s);
                break;
            case 13:                                // 纸鸢
                kiteV73(p, s);
                try {
                    p.setFillType(Path.FillType.EVEN_ODD);
                } catch (Throwable t72) {
                    // 旧系统无碍
                }
                break;
            case 14:                                // 折扇
                fanV69(p, s);
                break;
            case 15:                                // 灯笼 (v147 恢复: 方箱宫灯)
                lanternV69(p, s);
                break;
            case 16:                                // 拼图 (v21; v24 按排版咬合)
                if (grows > 0 && gcols > 0) {
                    jigsawGrid(p, s, gr, gc, grows, gcols);
                } else {
                    jigsaw(p, s);
                }
                break;
            default:                                // 圆盘
                p.addCircle(c, c, c, Path.Direction.CW);
                break;
        }
        return p;
    }

    /**
     * 破空: 上指圆锥 (v131: 圆角三角改 锥形 —— 两侧弧线 外鼓内收 成锥,
     * 锥腹外凸、锥颈收细入尖, 底缘双圆角如锥底; 反馈 "圭锥从三角形应该
     * 变为锥形"; 数值口径: 底半宽 0.445s, 底缘 0.94s, 底角 0.095s,
     * 贝塞尔 C1=(0.965s,0.45s) C2=(0.575s,0.22s) 尖(0.5s,0.032s),
     * 面积质心 y≈0.61s);
     * v132: 顶尖圆珠 撤除 (反馈 "圭锥顶部不该有圆珠") —— v129 珠
     * (半径 0.06s) 整体去掉, 锥尖 (0.5s, 0.032s) 直接露尖成纯锥形;
     * v134: 锥腹整段改 瓜子样凸收 (反馈 "扁平、描边、霓虹、像素、颗粒
     * 还有圆珠 (顶部应该全部统一瓜子样)") —— v131 贝塞尔的 锥颈收细
     * 入尖 在缩图后仍读作 顶尖圆珠 (尖+收颈+展肩三段), 本版撤净:
     * 右腹 C1=(0.95s,0.40s) 贴底角竖直上行、C2=(0.66s,0.075s),
     * 尖 (0.5s,0.032s) —— 切向单调转侧 全程外凸无收颈无拐点,
     * 宽度斜率向尖单调增 (与圆同族凸剖面), 尖端入射角 ≈15° (瓜子尖);
     * 包围盒不变 [0.055s,0.945s]×[0.032s,0.94s], 归一化 k 不变,
     * 面积质心 y≈0.591s, shapeAnchorDyFrac(2) 同步 0.112 -> 0.091 */
    private static void peak(Path p, float s) {
        float c = s * 0.5f;
        float yB = s * 0.94f;                   // 底缘
        float bx = s * 0.445f;                  // 锥底半宽
        float rc = s * 0.095f;                  // 底角圆弧
        // 底缘 + 两底角 (锥底)
        p.moveTo(c - bx + rc, yB);
        p.lineTo(c + bx - rc, yB);
        p.quadTo(c + bx, yB, c + bx, yB - rc);
        // 右侧锥腹: 瓜子样凸收 (无收颈, 全程外凸)
        p.cubicTo(s * 0.95f, s * 0.40f,
                s * 0.66f, s * 0.075f,
                c, s * 0.032f);
        // 左侧锥腹 (对称)
        p.cubicTo(s * 0.34f, s * 0.075f,
                s * 0.05f, s * 0.40f,
                c - bx, yB - rc);
        p.quadTo(c - bx, yB, c - bx + rc, yB);
        p.close();
        // v132 顶尖圆珠撤除 / v134 收颈撤除 (瓜子样纯凸锥)
    }

    /**
     * 拼图 (v94 统一左凹右凸): 行内每格恒 左缘凹槽 + 右缘凸钮 (与 无坐标
     * 散块 jigsaw 完全同款 —— 上下缘恒平直), 不再按列位链式分配;
     * 旧行为 (v72 前向链: 首格平左缘 / 末格平右缘) 按反馈退役 —— 反馈
     * "切换拼图后, 风格栏 (芯片/散块 恒左凹右凸) 与应用列表 (行首平左/
     * 行末平右) 显示不一致, 应统一左凹右凸"。统一后 应用列表/网址底板/
     * 芯片/散块 四处形态完全一致; 相邻块 凸钮对凹槽 仍一凸一凹相呼应。
     * 坐标参数 (gr/gc/grows/gcols) 保留接收但不再参与形态 (调用侧不动)。
     */
    private static void jigsawGrid(Path p, float s, int gr, int gc,
                                   int grows, int gcols) {
        try {
            float r = s * 0.055f;
            float tab = s * 0.105f;
            // v55: 钮侧内缩量 = 钮半径 —— 钮心落在内缩后的板缘, 钮外缘恰抵
            // 格边。内缩 = 钮半径后各格包围盒恒 [0,s], 归一不再逐格缩放。
            float inset = tab;
            // v96: 按行内位置链式分配 (反馈明确: 一行最左侧不显示凹, 最右侧
            // 不显示凸) —— 行首 (gc==0) 左缘平直不凹, 行末 (gc==gcols-1)
            // 右缘平直不凸, 中段 左凹右凸; 单块行 (gcols==1) 两缘皆平。
            // v94 的"每格恒左凹右凸"把行首也开凹、行末也留凸, 与拼图咬合
            // 的行端语义不符 (描边/雕刻/琉璃/手绘等描边类风格尤其明显)。
            boolean sockL = gc > 0;                 // 凹左 (槽; 行首不凹)
            boolean knobR = gc < gcols - 1;         // 凸右 (钮; 行末不凸)
            float rt = knobR ? inset : 0f;
            Path body = new Path();
            body.addRoundRect(new RectF(0f, 0f, s - rt, s), r, r,
                    Path.Direction.CW);
            // 左缘: 凹 (槽, 与左邻凸钮咬合)
            if (sockL) {
                Path k = new Path();
                k.addCircle(0f, s / 2f, tab, Path.Direction.CW);
                body.op(k, Path.Op.DIFFERENCE);
            }
            // 右缘: 凸 (钮, 钮尖抵右格缘 = 与右邻凹槽对位)
            if (knobR) {
                Path k = new Path();
                k.addCircle(s - rt, s / 2f, tab, Path.Direction.CW);
                body.op(k, Path.Op.UNION);
            }
            p.set(body);
        } catch (Throwable t) {
            jigsaw(p, s);
        }
    }

    /**
     * 拼图散块 (v22 四边钮 → v71 行内链式同款): 无排版坐标的散块
     * (停靠栏/常用栏/预览芯片等) 改用网格链式中段块同款 —— 左缘凹槽 +
     * 右缘凸钮, 上下缘恒平直 (旧版 顶部/底部外突 + 左右内凹 的四边
     * 钮按反馈取消: 相邻散块左右凸凹相对即相接, 上下不再显凹凸);
     * 凸钮心落内缩板缘 (v55 同法), 包围盒恒 [0,s], 归一不缩放。
     */
    private static void jigsaw(Path p, float s) {
        try {
            float r = s * 0.055f;
            float tab = s * 0.105f;
            Path body = new Path();
            body.addRoundRect(new RectF(0f, 0f, s - tab, s), r, r,
                    Path.Direction.CW);
            // 左缘凹槽 (半圆咬口, 圆心落在左缘线上)
            Path bite = new Path();
            bite.addCircle(0f, s / 2f, tab, Path.Direction.CW);
            body.op(bite, Path.Op.DIFFERENCE);
            // 右缘凸钮 (圆心落内缩板缘, 钮尖抵右格缘 = 与右邻凹槽对位)
            Path knob = new Path();
            knob.addCircle(s - tab, s / 2f, tab, Path.Direction.CW);
            body.op(knob, Path.Op.UNION);
            p.set(body);
        } catch (Throwable t) {
            // 旧系统无 Path.op: 退化为圆角方
            float c = s / 2f;
            float half = s * 0.40f;
            p.addRoundRect(new RectF(c - half, c - half, c + half, c + half),
                    s * 0.09f, s * 0.09f, Path.Direction.CW);
        }
    }

    /** 纸鸢: 菱面 (单独归一) + Z 字尾线 (以起笔为轴缩小, Chaikin 圆化) */
    private static void kiteV73(Path p, float s) {
        float[][] face = {
                {-0.05f, -0.46f}, {0.42f, 0.02f}, {0.05f, 0.46f}, {-0.42f, -0.02f}
        };
        float[][] tail = {
                {-0.12f, 0.02f}, {0.26f, 0.10f}, {0.34f, 0.38f},
                {0.50f, 0.58f}, {0.70f, 0.78f}
        };
        float faceR = 0f;
        for (int i = 0; i < face.length; i++) {
            faceR = Math.max(faceR, (float) Math.sqrt(
                    face[i][0] * face[i][0] + face[i][1] * face[i][1]));
        }
        float kF = (faceR > 1e-4f) ? 0.97f / faceR : 1f;
        float ax = tail[0][0];
        float ay = tail[0][1];
        float tailR = 0f;
        for (int i = 0; i < tail.length; i++) {
            float dx = tail[i][0] - ax;
            float dy = tail[i][1] - ay;
            tailR = Math.max(tailR, (float) Math.sqrt(dx * dx + dy * dy));
        }
        float kT = (tailR > 1e-4f) ? 1.15f / tailR : 1f;
        float c = s / 2f;
        float[] fp = new float[8];
        for (int i = 0; i < 4; i++) {
            fp[i * 2] = c + face[i][0] * kF * c;
            fp[i * 2 + 1] = c + face[i][1] * kF * c;
        }
        roundedPoly(p, fp, s * 0.045f);
        float sx = c + ax * kF * c;
        float sy = c + ay * kF * c;
        float[] tm = new float[tail.length * 2];
        for (int i = 0; i < tail.length; i++) {
            tm[i * 2] = sx + (tail[i][0] - ax) * kT * c;
            tm[i * 2 + 1] = sy + (tail[i][1] - ay) * kT * c;
        }
        tm = chaikin(tm, 2);
        ribbon(p, tm, s * 0.024f * kT);
    }

    private static float[] chaikin(float[] src, int iter) {
        float[] cur = src;
        for (int k = 0; k < iter; k++) {
            int n = cur.length / 2;
            if (n < 3) {
                break;
            }
            float[] out = new float[(n - 1) * 4 + 4];
            int o = 0;
            out[o++] = cur[0];
            out[o++] = cur[1];
            for (int i = 0; i < n - 1; i++) {
                float x0 = cur[i * 2];
                float y0 = cur[i * 2 + 1];
                float x1 = cur[(i + 1) * 2];
                float y1 = cur[(i + 1) * 2 + 1];
                out[o++] = 0.75f * x0 + 0.25f * x1;
                out[o++] = 0.75f * y0 + 0.25f * y1;
                out[o++] = 0.25f * x0 + 0.75f * x1;
                out[o++] = 0.25f * y0 + 0.75f * y1;
            }
            out[o++] = cur[(n - 1) * 2];
            out[o++] = cur[(n - 1) * 2 + 1];
            cur = out;
        }
        return cur;
    }

    /** 波浪带 (沿折线中线等宽带) */
    private static void ribbon(Path p, float[] mid, float halfW) {
        int n = mid.length / 2;
        if (n < 2) {
            return;
        }
        float[] left = new float[n * 2];
        float[] right = new float[n * 2];
        for (int i = 0; i < n; i++) {
            float dx;
            float dy;
            if (i == 0) {
                dx = mid[2] - mid[0];
                dy = mid[3] - mid[1];
            } else if (i == n - 1) {
                dx = mid[i * 2] - mid[(i - 1) * 2];
                dy = mid[i * 2 + 1] - mid[(i - 1) * 2 + 1];
            } else {
                dx = mid[(i + 1) * 2] - mid[(i - 1) * 2];
                dy = mid[(i + 1) * 2 + 1] - mid[(i - 1) * 2 + 1];
            }
            float len = (float) Math.sqrt(dx * dx + dy * dy);
            if (len < 1e-4f) {
                len = 1f;
            }
            float nx = -dy / len;
            float ny = dx / len;
            left[i * 2] = mid[i * 2] + nx * halfW;
            left[i * 2 + 1] = mid[i * 2 + 1] + ny * halfW;
            right[i * 2] = mid[i * 2] - nx * halfW;
            right[i * 2 + 1] = mid[i * 2 + 1] - ny * halfW;
        }
        p.moveTo(left[0], left[1]);
        for (int i = 1; i < n; i++) {
            p.lineTo(left[i * 2], left[i * 2 + 1]);
        }
        for (int i = n - 1; i >= 0; i--) {
            p.lineTo(right[i * 2], right[i * 2 + 1]);
        }
        p.close();
    }

    /** 折扇: 180° 环面 + 扇骨细缝 (EVEN_ODD 挖空) + 扇钉 */
    private static void fanV69(Path p, float s) {
        p.setFillType(Path.FillType.EVEN_ODD);
        float cx = s / 2f;
        float cy = s * 0.86f;
        float rOut = s * 0.80f;
        float rIn = s * 0.17f;
        RectF orbOut = new RectF(cx - rOut, cy - rOut, cx + rOut, cy + rOut);
        RectF orbIn = new RectF(cx - rIn, cy - rIn, cx + rIn, cy + rIn);
        p.moveTo(cx - rOut, cy);
        p.arcTo(orbOut, 180f, 180f, false);
        p.lineTo(cx + rIn, cy);
        p.arcTo(orbIn, 0f, -180f, false);
        p.close();
        int bones = 8;
        for (int i = 1; i <= bones; i++) {
            double a = Math.PI + Math.PI * i / (bones + 1);
            float half = 0.011f;
            float a0 = (float) (a - half);
            float a1 = (float) (a + half);
            p.moveTo((float) (cx + rIn * Math.cos(a0)),
                    (float) (cy + rIn * Math.sin(a0)));
            p.lineTo((float) (cx + rOut * Math.cos(a0)),
                    (float) (cy + rOut * Math.sin(a0)));
            p.lineTo((float) (cx + rOut * Math.cos(a1)),
                    (float) (cy + rOut * Math.sin(a1)));
            p.lineTo((float) (cx + rIn * Math.cos(a1)),
                    (float) (cy + rIn * Math.sin(a1)));
            p.close();
        }
        p.addCircle(cx, cy, s * 0.040f, Path.Direction.CW);
    }

    /** 卷轴: 左右卷轴辊 + 中段圆角卷身 */
    private static void scrollShape(Path p, float s) {
        float rollerW = s * 0.17f;
        p.addRoundRect(new RectF(s * 0.11f, s * 0.17f, s * 0.89f, s * 0.83f),
                s * 0.06f, s * 0.06f, Path.Direction.CW);
        p.addRoundRect(new RectF(0, 0, rollerW, s), rollerW / 2f, rollerW / 2f,
                Path.Direction.CW);
        p.addRoundRect(new RectF(s - rollerW, 0, s, s), rollerW / 2f, rollerW / 2f,
                Path.Direction.CW);
    }

    /** 云朵: 基座椭圆 + 三团隆起 (union 合并为单一外轮廓, 描边仅画外形) */
    private static void cloud(Path p, float s) {
        Path q = new Path();
        q.addOval(new RectF(s * 0.14f, s * 0.50f, s * 0.86f, s * 0.86f),
                Path.Direction.CW);
        Path acc = new Path();
        Path b = new Path();
        b.addCircle(s * 0.36f, s * 0.48f, s * 0.19f, Path.Direction.CW);
        acc.op(q, b, Path.Op.UNION);
        b.reset();
        b.addCircle(s * 0.58f, s * 0.42f, s * 0.23f, Path.Direction.CW);
        Path acc2 = new Path();
        acc2.op(acc, b, Path.Op.UNION);
        b.reset();
        b.addCircle(s * 0.77f, s * 0.54f, s * 0.16f, Path.Direction.CW);
        Path acc3 = new Path();
        acc3.op(acc2, b, Path.Op.UNION);
        p.set(acc3);
    }

    private static void wave(Path p, float s, float base, float amp, int k,
                             float phase) {
        float c = s / 2f;
        int steps = 240;
        for (int i = 0; i <= steps; i++) {
            double t = Math.PI * 2.0 * i / steps;
            double r = c * (base + amp * Math.cos(k * t + phase));
            float x = c + (float) (r * Math.cos(t));
            float y = c + (float) (r * Math.sin(t));
            if (i == 0) {
                p.moveTo(x, y);
            } else {
                p.lineTo(x, y);
            }
        }
        p.close();
    }

    private static void lobedSquare(Path p, float s) {
        float c = s / 2f;
        int steps = 200;
        for (int i = 0; i <= steps; i++) {
            double t = Math.PI * 2.0 * i / steps;
            double r = c * (0.935 + 0.08 * Math.cos(4 * t)
                    - 0.015 * Math.cos(8 * t));
            float x = c + (float) (r * Math.cos(t));
            float y = c + (float) (r * Math.sin(t));
            if (i == 0) {
                p.moveTo(x, y);
            } else {
                p.lineTo(x, y);
            }
        }
        p.close();
    }

    private static void arch(Path p, float s) {
        float w = s * 0.84f;
        float x0 = (s - w) / 2f;
        float x1 = x0 + w;
        float rBottom = s * 0.10f;
        p.moveTo(x0, s);
        p.lineTo(x0, s / 2f);
        p.quadTo(x0, 0, s / 2f, 0);
        p.quadTo(x1, 0, x1, s / 2f);
        p.lineTo(x1, s - rBottom);
        p.quadTo(x1, s, x1 - rBottom, s);
        p.lineTo(x0 + rBottom, s);
        p.quadTo(x0, s, x0, s - rBottom);
        p.close();
    }

    private static void regularPoly(Path p, float s, int n, float r) {
        float c = s / 2f;
        float rr = s * 0.50f;
        float[] pts = new float[n * 2];
        double a0 = -Math.PI / 2.0;
        for (int i = 0; i < n; i++) {
            double a = a0 + Math.PI * 2.0 * i / n;
            pts[i * 2] = c + rr * (float) Math.cos(a);
            pts[i * 2 + 1] = c + rr * (float) Math.sin(a);
        }
        roundedPoly(p, pts, r);
    }

    private static void clover(Path p, float s) {
        float c = s / 2f;
        float r = s * 0.27f;
        float d = s * 0.25f;
        Path acc = new Path();
        Path b = new Path();
        b.addCircle(c - d, c - d, r, Path.Direction.CW);
        Path q = new Path();
        q.addCircle(c + d, c - d, r, Path.Direction.CW);
        acc.op(b, q, Path.Op.UNION);
        b.reset();
        b.addCircle(c - d, c + d, r, Path.Direction.CW);
        Path acc2 = new Path();
        acc2.op(acc, b, Path.Op.UNION);
        b.reset();
        b.addCircle(c + d, c + d, r, Path.Direction.CW);
        Path acc3 = new Path();
        acc3.op(acc2, b, Path.Op.UNION);
        b.reset();
        float k = s * 0.18f;
        b.addRoundRect(new RectF(c - k, c - k, c + k, c + k), s * 0.08f,
                s * 0.08f, Path.Direction.CW);
        Path acc4 = new Path();
        acc4.op(acc3, b, Path.Op.UNION);
        p.set(acc4);
    }

    private static void ghost(Path p, float s) {
        float w = s * 0.80f;
        float x0 = (s - w) / 2f;
        float x1 = x0 + w;
        float body = s * 0.78f;
        p.moveTo(x0, body);
        p.lineTo(x0, s * 0.34f);
        p.quadTo(x0, 0, s / 2f, 0);
        p.quadTo(x1, 0, x1, s * 0.34f);
        p.lineTo(x1, body);
        float seg = w / 3f;
        p.quadTo(x1 - seg * 0.5f, s, x1 - seg, body);
        p.quadTo(x1 - seg * 1.5f, s, x0 + seg, body);
        p.quadTo(x0 + seg * 0.5f, s, x0, body);
        p.close();
    }

    /** v147: 灯笼 —— 方箱宫灯 (顶梁 + 方灯箱 + 底梁 + 两翼红柱 + 吊绳),
     *  非零环绕填充保证各构件并集; 归一化到 0..1 方幅内 */
    private static void lanternV69(Path p, float s) {
        p.setFillType(Path.FillType.WINDING);
        // 顶吊绳
        p.addRoundRect(new RectF(s * 0.494f, s * 0.005f, s * 0.506f, s * 0.070f),
                s * 0.006f, s * 0.006f, Path.Direction.CW);
        // 出檐顶梁
        p.addRoundRect(new RectF(s * 0.210f, s * 0.062f, s * 0.790f, s * 0.126f),
                s * 0.020f, s * 0.020f, Path.Direction.CW);
        // 方灯箱
        p.addRoundRect(new RectF(s * 0.252f, s * 0.115f, s * 0.748f, s * 0.862f),
                s * 0.018f, s * 0.018f, Path.Direction.CW);
        // 底梁
        p.addRoundRect(new RectF(s * 0.222f, s * 0.850f, s * 0.778f, s * 0.906f),
                s * 0.018f, s * 0.018f, Path.Direction.CW);
        // 两翼红柱
        p.addRoundRect(new RectF(s * 0.108f, s * 0.190f, s * 0.170f, s * 0.735f),
                s * 0.031f, s * 0.031f, Path.Direction.CW);
        p.addRoundRect(new RectF(s * 0.830f, s * 0.190f, s * 0.892f, s * 0.735f),
                s * 0.031f, s * 0.031f, Path.Direction.CW);
        // 柱顶细吊绳
        p.addRoundRect(new RectF(s * 0.216f, s * 0.120f, s * 0.228f, s * 0.196f),
                s * 0.006f, s * 0.006f, Path.Direction.CW);
        p.addRoundRect(new RectF(s * 0.772f, s * 0.120f, s * 0.784f, s * 0.196f),
                s * 0.006f, s * 0.006f, Path.Direction.CW);
    }

    private static void heart(Path p, float s) {
        float w = s * 0.92f;
        float x0 = (s - w) / 2f;
        float x1 = x0 + w;
        p.moveTo(s / 2f, s * 0.88f);
        p.cubicTo(x0, s * 0.58f, x0, s * 0.18f, s * 0.34f, s * 0.18f);
        p.cubicTo(s * 0.42f, s * 0.18f, s / 2f, s * 0.26f, s / 2f, s * 0.34f);
        p.cubicTo(s / 2f, s * 0.26f, s * 0.58f, s * 0.18f, s * 0.66f, s * 0.18f);
        p.cubicTo(x1, s * 0.18f, x1, s * 0.58f, s / 2f, s * 0.88f);
        p.close();
    }

    private static void gem(Path p, float s) {
        float c = s / 2f;
        float k = s * 0.355f;
        Path r4 = new Path();
        r4.addRoundRect(new RectF(-k, -k, k, k), s * 0.10f, s * 0.10f,
                Path.Direction.CW);
        Matrix m = new Matrix();
        m.setRotate(45f, 0f, 0f);
        r4.transform(m);
        Matrix t = new Matrix();
        t.setTranslate(c, c);
        r4.transform(t);
        p.set(r4);
    }

    private static void roundedPoly(Path p, float[] pts, float r) {
        int n = pts.length / 2;
        for (int i = 0; i < n; i++) {
            int pi = ((i - 1 + n) % n) * 2;
            int ni = ((i + 1) % n) * 2;
            float cx = pts[i * 2];
            float cy = pts[i * 2 + 1];
            float dx1 = pts[pi] - cx;
            float dy1 = pts[pi + 1] - cy;
            float dx2 = pts[ni] - cx;
            float dy2 = pts[ni + 1] - cy;
            float d1 = (float) Math.sqrt(dx1 * dx1 + dy1 * dy1);
            float d2 = (float) Math.sqrt(dx2 * dx2 + dy2 * dy2);
            if (d1 < 1e-3f || d2 < 1e-3f) {
                continue;
            }
            float r1 = Math.min(r, d1 / 2f);
            float r2 = Math.min(r, d2 / 2f);
            float x1 = cx + dx1 / d1 * r1;
            float y1 = cy + dy1 / d1 * r1;
            float x2 = cx + dx2 / d2 * r2;
            float y2 = cy + dy2 / d2 * r2;
            if (i == 0) {
                p.moveTo(x1, y1);
            } else {
                p.lineTo(x1, y1);
            }
            p.quadTo(cx, cy, x2, y2);
        }
        p.close();
    }

    /** 剪影外轮廓 (Region 解析: 多子路径形状描边无内部接缝) */
    public static Path silhouettePath(int shape, float s) {
        return silhouettePath(shape, s, 0, 0, 0, 0);
    }

    /** v99: 坐标版剪影 —— 拼图按行列咬合轮廓 (行首平左/行末平右),
     *  风格层描边/裁形与网格咬合块对齐 (无坐标 散块剪影在行首/行末
     *  与真实块形错位, 描边/雕刻/琉璃/手绘 尤其明显) */
    public static Path silhouettePath(int shape, float s, int gr, int gc,
                                      int grows, int gcols) {
        Path p = shapePath(shape, s, gr, gc, grows, gcols);
        try {
            android.graphics.Region rg = new android.graphics.Region();
            android.graphics.RectF fr = new android.graphics.RectF(-s, -s,
                    2 * s, 2 * s);
            if (rg.setPath(p, new android.graphics.Region(
                    (int) fr.left, (int) fr.top, (int) fr.right,
                    (int) fr.bottom))) {
                Path u = new Path();
                rg.getBoundaryPath(u);
                return u;
            }
        } catch (Throwable t) {
            // 回落原路径
        }
        return p;
    }

    /* ---------------- 颜色助手 ---------------- */


    private static int dist2(int c, int ref) {
        int dr = ((c >> 16) & 0xFF) - ((ref >> 16) & 0xFF);
        int dg = ((c >> 8) & 0xFF) - ((ref >> 8) & 0xFF);
        int db = (c & 0xFF) - (ref & 0xFF);
        return dr * dr + dg * dg + db * db;
    }

    private static int strokeColor(int base) {
        if (base == 0) {
            return 0xFFFFFFFF;
        }
        try {
            return Palette.fgOn(base);
        } catch (Throwable t) {
            return 0xFFFFFFFF;
        }
    }

    private static int neonColor(int base) {
        try {
            float[] hsv = new float[3];
            android.graphics.Color.colorToHSV(base, hsv);
            hsv[1] = Math.min(1f, hsv[1] * 1.4f + 0.25f);
            hsv[2] = 1f;
            return android.graphics.Color.HSVToColor(255, hsv);
        } catch (Throwable t) {
            return 0xFF56F0D8;
        }
    }

    private static Paint paintOf(ColorMatrix cm) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColorFilter(new ColorMatrixColorFilter(cm));
        return p;
    }

    private static ColorMatrix satMatrix(float sat) {
        ColorMatrix cm = new ColorMatrix();
        cm.setSaturation(sat);
        return cm;
    }

    private static int lighten(int c, float k) {
        int r = (c >> 16) & 0xFF;
        int g = (c >> 8) & 0xFF;
        int b = c & 0xFF;
        r = Math.round(r + (255 - r) * k);
        g = Math.round(g + (255 - g) * k);
        b = Math.round(b + (255 - b) * k);
        return 0xFF000000 | (Math.min(255, r) << 16) | (Math.min(255, g) << 8)
                | Math.min(255, b);
    }

    private static int darken(int c, float k) {
        int r = (c >> 16) & 0xFF;
        int g = (c >> 8) & 0xFF;
        int b = c & 0xFF;
        r = Math.max(0, Math.round(r * (1f - k)));
        g = Math.max(0, Math.round(g * (1f - k)));
        b = Math.max(0, Math.round(b * (1f - k)));
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }
}
