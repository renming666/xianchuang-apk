package com.xianchuang;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.RadialGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;

/**
 * 舷窗主页底图 (三层):
 *   其一 = 左区: 页色 (实色至 ext*0.45) -> 渐变过渡至 ext (左侧渐变延伸区,
 *   分野滑杆可调); 其二 = 右区: 壁纸取色 / 自定义色 (ext..1);
 *   其三 = 星点缀 (DecorView 在其上绘制)。
 *   v27 恢复横向渐变视图 (v25 径向内外圈渐变按反馈移除); 窄条
 *   (侧栏悬浮胶囊态) 恒全幅右区色。
 * 主题 = 渐变 (默认) / 纯色 (全幅页色)。恒不透明 (忽略外部 alpha)。
 * 明度: 主页 = 两区明暗调制 (0 = 加深 0.70x, 100 = 原色);
 *       页色 = 左区页色明暗调制 (0 = 0.55x, 100 = 原色)。
 * v29: 九州档 (8..16) 仅轮盘引擎生效 (EngineViews/CityKit 自绘地形盘底),
 *   主页面板底图不再混入九州地形元素 —— 纯色底图档 8..16 在面板恒回页色。
 */
public final class BaseMapDrawable extends Drawable {

    private int pageColor;
    private int rightColor;
    private float corner;
    private int lum = 100;
    private int lumPage = 100;
    private int theme = 0;
    private float ext = 0.30f;
    private int pattern = 0;
    private boolean solidRight = false;
    /** v76: 悬浮羽化 (侧栏窄条专用; 与 solidRight 同现) —— 羽化朝向:
     *  railLeft = 屏幕缘在左 (面板居左); 绘制时 沿条长出羽轴, 羽枝朝
     *  屏幕内侧 (圆头) 渐收渐淡 */
    private boolean railFeather = false;
    private boolean railLeft = false;
    /** 侧栏居右分区镜像 (v35): 页色区居右 / 底色区居左 */
    private boolean mirrorZones = false;
    /** 纯色底图档 (v21 七曜): 0..6 太阳/太阴/太白/岁星/辰星/荧惑/镇星,
     *  7 自设; 8..16 = 九州 (v29, 仅轮盘引擎生效; 面板恒回页色) */
    private int solidStyle = 0;
    /** 自设底图图片 (v22, 系统文件选择; 空 = 自定义颜色) */
    private Bitmap solidBmp;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rf = new RectF();
    private int w = -1;
    private int h = -1;
    /** v45: 整体透明度 (明度属·面板只淡背景, 图标/管道不随淡) */
    private int alphaMul = 255;
    private String cacheKey = "";
    private android.content.Context ctxRef;

    /** 上下文 (创建后由宿主注入) */
    public void setContext(android.content.Context c) {
        ctxRef = c.getApplicationContext();
    }

    private android.content.Context ctx() {
        return ctxRef;
    }

    public BaseMapDrawable(int pageColor, int rightColor, float cornerPx) {
        this.pageColor = pageColor;
        this.rightColor = rightColor;
        this.corner = cornerPx;
    }

    public void setColors(int pageColor, int rightColor) {
        this.pageColor = pageColor | 0xFF000000;
        this.rightColor = rightColor | 0xFF000000;
        invalidateSelf();
    }

    public void setCorner(float px) {
        corner = px;
        invalidateSelf();
    }

    /** 明度-主页 (0..100) */
    public void setLum(int v) {
        lum = clamp100(v);
        invalidateSelf();
    }

    /** 明度-页色 (0..100) */
    public void setLumPage(int v) {
        lumPage = clamp100(v);
        invalidateSelf();
    }

    /** 主题: 0 渐变 / 1 纯色 */
    public void setTheme(int t) {
        theme = t == 1 ? 1 : 0;
        invalidateSelf();
    }

    /** 侧栏窄条模式: 全幅右区色 (壁纸取色) */
    public void setSolidRight(boolean s) {
        if (solidRight != s) {
            solidRight = s;
            cacheKey = "";
            invalidateSelf();
        }
    }

    /**
     * v76: 悬浮羽化 (侧栏悬浮窄条专属; 配合 solidRight):
     * v77 二轮修订 —— 窄条本体恒实色 (不再沿条宽做颜色渐变),
     * 羽化只保留圆头羽轴/羽枝纹理层。
     *
     * @param on       开启 (仅在 solidRight 态生效)
     * @param edgeLeft 屏幕缘是否在左侧 (面板居左 = true, 居右 = false)
     */
    public void setRailFeather(boolean on, boolean edgeLeft) {
        if (railFeather != on || (on && railLeft != edgeLeft)) {
            railFeather = on;
            railLeft = edgeLeft;
            cacheKey = "";
            invalidateSelf();
        }
    }

    /** 侧栏居右分区镜像 (v35): 页色区居右、底色区居左 ——
     *  与居左 (页色左 / 底色右) 成镜像视图; 渐变与纹路同步换位 */
    public void setMirrorZones(boolean m) {
        if (mirrorZones != m) {
            mirrorZones = m;
            cacheKey = "";
            invalidateSelf();
        }
    }

    /** 左侧渐变延伸区宽度 (0.10..0.70; 分野滑杆) */
    public void setExtent(float e) {
        ext = Math.max(0.10f, Math.min(0.70f, e));
        invalidateSelf();
    }

    /** 纯色底图档 (v21): 0..6 七曜 / 7 自设 / 8..16 九州 (v29) */
    public void setSolidStyle(int s) {
        int v = s < 0 ? 0 : (s > 16 ? 16 : s);
        if (solidStyle != v) {
            solidStyle = v;
            cacheKey = "";
            invalidateSelf();
        }
    }

    /** 自设底图图片 (v22): 传入 null 回到自定义颜色 */
    public void setSolidBitmap(Bitmap b) {
        if (solidBmp != b) {
            solidBmp = b;
            cacheKey = "";
            invalidateSelf();
        }
    }

    /** 纹路 0 无 / 1 云雷纹 / 2 祥云纹 / 3 蟠螭纹 / 4 环带纹 */
    public void setPattern(int p) {
        pattern = p;
        invalidateSelf();
    }

    /** 实际绘出的左区页色 (供点缀取色) */
    public int effectivePage() {
        int pc = deepen(pageColor, 0.55f + 0.45f * lumPage / 100f, 0.9f);
        return lum >= 100 ? pc : deepen(pc, 0.70f + 0.30f * lum / 100f, 0.85f);
    }

    /** 实际绘出的右区色 (供点缀/纹路取色) */
    public int effectiveRight() {
        return lum >= 100 ? rightColor
                : deepen(rightColor, 0.70f + 0.30f * lum / 100f, 0.85f);
    }

    public float extent() {
        return theme == 1 ? 1f : ext;
    }

    private static int deepen(int color, float f, float keep) {
        return Palette.deepen(color, f, keep);
    }

    @Override
    public void draw(Canvas c) {
        android.graphics.Rect b = getBounds();
        if (b.isEmpty()) {
            return;
        }
        int layer = -1;
        if (alphaMul < 255) {
            layer = c.saveLayerAlpha(b.left, b.top, b.right, b.bottom,
                    alphaMul);
        }
        int pc = effectivePage();
        int rc = effectiveRight();
        String key = w + "x" + h + ":" + pc + ":" + rc + ":" + theme + ":" + ext
                + ":" + corner + ":" + solidRight + ":" + solidStyle
                + ":" + mirrorZones + ":" + railFeather + ":" + railLeft;
        if (w != b.width() || h != b.height() || !key.equals(cacheKey)) {
            w = b.width();
            h = b.height();
            cacheKey = key;
            rf.set(b.left, b.top, b.right, b.bottom);
            if (solidRight) {
                // v77 二轮: 悬浮窄条恒实色 (不再沿条宽渐变);
                // 圆头羽化只保留 drawRailFeather 羽纹层
                paint.setShader(null);
                paint.setColor(rc);
            } else if (theme == 1) {
                paint.setShader(null);
                // 自设档: 自定义色作底; 七曜档: 先铺页色, 其上再绘七曜分层
                // v77: 自设档无图不再生成右区色底图 (错误底图彻底删除)
                paint.setColor(solidStyle == 7 && solidBmp != null ? rc : pc);
            } else {
                // v27 恢复横向渐变 (v25 径向内外圈视图移除): 页色实色
                // (0..0.45e) -> 渐变 (..e); 右区 = 壁纸取色/自设色 (e..1)
                // v35: 侧栏居右 = 分区镜像 —— 底色实色 (0..1-e) ->
                // 渐变 (..1-0.45e); 页色 (1-0.45e..1), 页色居右底色居左
                float e = ext;
                if (mirrorZones) {
                    paint.setShader(new LinearGradient(0, 0, w, 0, new int[]{
                            rc, rc, pc, pc
                    }, new float[]{0f, 1f - e, 1f - e * 0.45f, 1f},
                            Shader.TileMode.CLAMP));
                } else {
                    paint.setShader(new LinearGradient(0, 0, w, 0, new int[]{
                            pc, pc, rc, rc
                    }, new float[]{0f, e * 0.45f, e, 1f}, Shader.TileMode.CLAMP));
                }
            }
        }
        paint.setAlpha(255); // 恒不透明 (面板透明度由 body alpha 控制)
        c.drawRoundRect(rf, corner, corner, paint);
        if (solidRight && railFeather) {
            // v76: 圆头羽化 —— 羽轴 + 羽枝 (细羽纹) 裁在圆角胶囊内
            drawRailFeather(c, rc);
        }
        if (theme == 1) {
            drawSolidArt(c, w, h);
        }
        // 纹路: 叠在底色区 (渐变模式), 极淡白纹 (参考图 ±4% 级);
        // v35: 居右镜像时底色区在左, 裁左段
        // v134: 裁形撤 clipPath —— v32 已证 部分机型 clipPath 对位图合成
        //   静默失效 (同 "云雷纹溢出方盘" 根因: 图标侧 v32 改像素级,
        //   面板侧遗留), 圆角面板 纹路溢出圆角外; 本版 图层一次栅格
        //   (缓存) + 圆角∩底色区 蒙版 逐像素乘, 机型无关恒精确;
        //   clipRect 分区语义不变 (遮罩栅格内先矩形后圆角, 交运算)
        if (pattern > 0 && w > 80 && h > 80) {
            drawPatternLayer(c, rc);
        }
        if (layer >= 0) {
            c.restoreToCount(layer);
        }
    }

    private final Path clipPath = new Path();

    private Path roundPath() {
        clipPath.reset();
        clipPath.addRoundRect(rf, corner, corner, android.graphics.Path.Direction.CW);
        return clipPath;
    }

    /**
     * v134: 面板纹路图层 (缓存) —— TextureKit 平铺进 w×h 位图后, 按
     * 圆角面板 ∩ 底色区 遮罩逐像素乘 alpha, 再整幅 drawBitmap。
     * 遮罩栅格: 先 clipRect 底色区 (矩形裁剪机型无关) 再 drawPath
     * 圆角面板 (drawPath 栅格机型无关) —— 撤 clipPath 后弧缘不再
     * 依赖 Region 近似, 恒像素精确。图层按 尺寸/分区/纹路/圆角/取色
     * 键缓存, 面板静态时不重复生成。
     */
    private Bitmap patternLayer;
    private String patternKey;

    private void drawPatternLayer(Canvas c, int rc) {
        int ink = Palette.lighten(rc, 0.25f);
        String key = w + "x" + h + ":" + corner + ":" + pattern
                + ":" + ext + ":" + mirrorZones + ":" + solidRight
                + ":" + ink;
        if (patternLayer == null || !key.equals(patternKey)
                || patternLayer.isRecycled()) {
            try {
                Bitmap layer = Bitmap.createBitmap(w, h,
                        Bitmap.Config.ARGB_8888);
                Canvas lc = new Canvas(layer);
                TextureKit.draw(lc, w, h,
                        solidRight || mirrorZones ? 0 : w * ext, pattern,
                        ink, 0x18);
                // 遮罩: 圆角面板 ∩ 底色区 (clipRect 语义同 v35)
                Bitmap mask = Bitmap.createBitmap(w, h,
                        Bitmap.Config.ARGB_8888);
                Canvas mc = new Canvas(mask);
                Paint mp = new Paint(Paint.ANTI_ALIAS_FLAG);
                mp.setStyle(Paint.Style.FILL);
                mp.setColor(0xFFFFFFFF);
                if (!solidRight) {
                    if (mirrorZones) {
                        mc.clipRect(0, 0, w * (1f - ext), h);
                    } else {
                        mc.clipRect(w * ext, 0, w, h);
                    }
                }
                mc.drawPath(roundPath(), mp);
                int[] px = new int[w * h];
                layer.getPixels(px, 0, w, 0, 0, w, h);
                int[] mx = new int[w * h];
                mask.getPixels(mx, 0, w, 0, 0, w, h);
                boolean touched = false;
                for (int i = 0; i < px.length; i++) {
                    int a = px[i] >>> 24;
                    if (a == 0) {
                        continue;
                    }
                    int na = a * (mx[i] >>> 24) / 255;
                    if (na <= 0) {
                        px[i] = 0;
                    } else {
                        px[i] = (na << 24) | (px[i] & 0x00FFFFFF);
                        touched = true;
                    }
                }
                if (!touched) {
                    patternLayer = null;
                    patternKey = key;
                    return;                       // 空层 (分区外无纹) 不缓存
                }
                layer.setPixels(px, 0, w, 0, 0, w, h);
                patternLayer = layer;
                patternKey = key;
            } catch (Throwable t) {
                patternLayer = null;
                patternKey = "";
                return;                           // 纹路失败不影响底色
            }
        }
        if (patternLayer != null && !patternLayer.isRecycled()) {
            c.drawBitmap(patternLayer, 0, 0, null);
        }
    }

    /**
     * v76: 圆头羽化纹理 —— 羽轴沿条长 (竖向), 羽枝自羽轴伸向屏幕内侧
     * (圆头) 渐收: 中段浓、上下端淡 (羽化), 羽尖端 = 圆头侧中部。
     * 全部裁在圆角胶囊内; 绘制失败不影响羽面底色。
     */
    private void drawRailFeather(Canvas c, int rc) {
        try {
            int save = c.save();
            c.clipPath(roundPath());
            Paint fp = new Paint(Paint.ANTI_ALIAS_FLAG);
            fp.setStyle(Paint.Style.STROKE);
            fp.setStrokeCap(Paint.Cap.ROUND);
            int ink = Palette.lighten(rc, 0.34f);
            boolean left = railLeft;
            // 羽轴: 贴缘侧 30% 宽处, 竖向全高 (端头略收)
            float qx = left ? w * 0.30f : w * 0.70f;
            float tipX = left ? w * 0.86f : w * 0.14f;
            float y0 = h * 0.08f;
            float y1 = h * 0.92f;
            fp.setStrokeWidth(Math.max(1.6f, w * 0.035f));
            fp.setShader(new LinearGradient(0, y0, 0, y1, new int[]{
                    (ink & 0x00FFFFFF) | 0x20000000,
                    (ink & 0x00FFFFFF) | 0x5C000000,
                    (ink & 0x00FFFFFF) | 0x20000000},
                    new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
            c.drawLine(qx, y0, qx, y1, fp);
            // 羽枝: 14 枚, 自羽轴伸向圆头侧; 上半枝朝上弯、下半枝朝下弯
            // (羽尖端在圆头侧中部收拢), 透明度自中段向两端递减
            fp.setStrokeWidth(Math.max(1.1f, w * 0.022f));
            fp.setShader(null);
            Path bp = new Path();
            int n = 14;
            for (int i = 0; i < n; i++) {
                float t = (i + 0.5f) / n;
                float y = y0 + (y1 - y0) * t;
                int alpha = Math.round(0x52
                        * (float) Math.sin(Math.PI * t));
                if (alpha < 0x0C) {
                    continue;
                }
                fp.setColor((ink & 0x00FFFFFF) | (alpha << 24));
                float bend = (h * 0.055f) * (t < 0.5f ? -1f : 1f)
                        * (0.35f + 1.3f * Math.abs(t - 0.5f));
                bp.reset();
                bp.moveTo(qx, y);
                bp.quadTo(qx + (tipX - qx) * 0.55f, y + bend * 0.6f,
                        tipX, y + bend);
                c.drawPath(bp, fp);
            }
            // 圆头羽尖柔光: 圆头侧中部一小片径向淡出 (羽化余晖)
            fp.setShader(new RadialGradient(tipX, h * 0.5f, w * 0.55f,
                    new int[]{(ink & 0x00FFFFFF) | 0x30000000,
                            (ink & 0x00FFFFFF) | 0x12000000,
                            0x00000000},
                    new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
            fp.setStyle(Paint.Style.FILL);
            fp.setStrokeWidth(0);
            c.drawCircle(tipX, h * 0.5f, w * 0.55f, fp);
            c.restoreToCount(save);
        } catch (Throwable t) {
            // 羽化绘制失败不影响底色
        }
    }

    @Override
    public void setAlpha(int alpha) {
        // v45: 明度属·面板 —— 背景整体透明度 (图标/管道不随淡)
        int a = alpha < 0 ? 0 : (alpha > 255 ? 255 : alpha);
        if (a != alphaMul) {
            alphaMul = a;
            invalidateSelf();
        }
    }

    @Override
    public void setColorFilter(android.graphics.ColorFilter cf) {
    }

    @Override
    public int getOpacity() {
        return android.graphics.PixelFormat.TRANSLUCENT;
    }

    private static int clamp100(int v) {
        return v < 0 ? 0 : (v > 100 ? 100 : v);
    }

    /**
     * 七曜纯色底图 (v21): 日/月/金/木/水/火/土 七档分层绘制, 唯美、
     * 高级感、有层次 (每曜 = 主渐变 + 专属意象层 + 细部肌理); 7 = 自设
     * (自定义色 + 竖向柔光 + 斜向光带)。全部裁在圆角面板内。
     */
    private void drawSolidArt(Canvas c, int w, int h) {
        try {
            int st = solidStyle;
            int save = c.save();
            c.clipPath(roundPath());
            if (st >= 8) {
                // v32: 九州档 (轮盘专属) 在面板不再回退页色平铺 —— 恒按
                // 七曜·太阳 绘制 (纯色不再按页色生成底图)
                st = 0;
            }
            if (st == 7 && solidBmp != null) {
                // v22: 系统文件自定义图片 —— 等比铺满 (cover) + 轻微压暗
                float bw = solidBmp.getWidth();
                float bh = solidBmp.getHeight();
                float sc = Math.max(w / Math.max(1f, bw), h / Math.max(1f, bh));
                float dw = bw * sc;
                float dh = bh * sc;
                RectF dst = new RectF((w - dw) / 2f, (h - dh) / 2f,
                        (w + dw) / 2f, (h + dh) / 2f);
                Paint bp = new Paint(Paint.ANTI_ALIAS_FLAG
                        | Paint.FILTER_BITMAP_FLAG);
                c.drawBitmap(solidBmp, null, dst, bp);
                c.drawColor(0x20000000);
                c.restoreToCount(save);
                return;
            }
            if (st == 7) {
                // v77: 自设档无图时不再生成右区色柔光底 —— 露出页色底,
                // 等待用户真正选图 (错误生成的底图彻底删除)
                c.restoreToCount(save);
                return;
            }
            int[] col = Palette.solidColors(st);
            if (col == null) {
                c.restoreToCount(save);
                return;
            }
            Paint g = new Paint(Paint.ANTI_ALIAS_FLAG);
            g.setShader(new LinearGradient(0, 0, w * 0.9f, h, col,
                    new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
            c.drawRect(0, 0, w, h, g);
            // v77: 四象底图 = 描绘四象之形 (朱雀振翅/玄武龟蛇/青龙腾云/
            // 白虎山君) —— 剪影内部三阶色渐变, 外缘多层低透明晕开,
            // 见其形而无硬线条; 其下再垫一层柔边底晕 (主晕+副晕+斜光),
            // 使形体「比底图突出」又不压图标。
            Paint lp = new Paint(Paint.ANTI_ALIAS_FLAG);
            float m = Math.min(w, h);
            // ① 主晕 (左上, 浓)
            lp.setShader(new RadialGradient(w * 0.34f, h * 0.32f, m * 0.62f,
                    new int[]{(col[2] & 0x00FFFFFF) | 0x5A000000,
                            (col[1] & 0x00FFFFFF) | 0x2A000000,
                            (col[1] & 0x00FFFFFF) | 0x00000000},
                    new float[]{0f, 0.52f, 1f}, Shader.TileMode.CLAMP));
            c.drawRect(0, 0, w, h, lp);
            // ② 副晕 (右下, 淡)
            lp.setShader(new RadialGradient(w * 0.76f, h * 0.74f, m * 0.55f,
                    new int[]{(col[1] & 0x00FFFFFF) | 0x36000000,
                            (col[0] & 0x00FFFFFF) | 0x10000000,
                            (col[0] & 0x00FFFFFF) | 0x00000000},
                    new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
            c.drawRect(0, 0, w, h, lp);
            // ③ 斜向柔光带 (宽, 无描边)
            lp.setShader(new LinearGradient(0, h, w, 0,
                    new int[]{0x00000000,
                            (col[2] & 0x00FFFFFF) | 0x24000000,
                            0x00000000},
                    new float[]{0.16f, 0.50f, 0.84f},
                    Shader.TileMode.CLAMP));
            c.drawRect(0, 0, w, h, lp);
            lp.setShader(null);
            // ④ 四象之形 (居中偏右, 约占短边 0.92)
            float size = Math.min(w, h) * 0.92f;
            RectF area = new RectF(w * 0.5f - size / 2f,
                    h * 0.5f - size / 2f,
                    w * 0.5f + size / 2f,
                    h * 0.5f + size / 2f);
            FourSymbols.draw(c, area, st, col, 0.92f);
            c.restoreToCount(save);
        } catch (Throwable t) {
            // 七曜绘制失败不影响底色
        }
    }
}
