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
                + ":" + mirrorZones;
        if (w != b.width() || h != b.height() || !key.equals(cacheKey)) {
            w = b.width();
            h = b.height();
            cacheKey = key;
            rf.set(b.left, b.top, b.right, b.bottom);
            if (solidRight) {
                paint.setShader(null);
                paint.setColor(rc);
            } else if (theme == 1) {
                paint.setShader(null);
                // 自设档: 自定义色作底; 七曜档: 先铺页色, 其上再绘七曜分层
                paint.setColor(solidStyle == 7 ? rc : pc);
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
        if (theme == 1) {
            drawSolidArt(c, w, h);
        }
        // 纹路: 叠在底色区 (渐变模式), 极淡白纹 (参考图 ±4% 级);
        // v35: 居右镜像时底色区在左, 裁左段
        if (pattern > 0 && w > 80 && h > 80) {
            int save = c.save();
            if (!solidRight) {
                if (mirrorZones) {
                    c.clipRect(0, 0, w * (1f - ext), h);
                } else {
                    c.clipRect(w * ext, 0, w, h);
                }
            }
            c.clipPath(roundPath());
            TextureKit.draw(c, w, h,
                    solidRight || mirrorZones ? 0 : w * ext, pattern,
                    Palette.lighten(rc, 0.25f), 0x18);
            c.restoreToCount(save);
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
                int base = effectiveRight();
                Paint g = new Paint(Paint.ANTI_ALIAS_FLAG);
                g.setShader(new LinearGradient(0, 0, w * 0.25f, h, new int[]{
                        Palette.lighten(base, 0.22f), base,
                        Palette.deepen(base, 0.34f, 0.82f)},
                        new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
                c.drawRect(0, 0, w, h, g);
                Paint band = new Paint(Paint.ANTI_ALIAS_FLAG);
                band.setShader(new LinearGradient(0, 0, w, h, new int[]{
                        0x00FFFFFF, 0x24FFFFFF, 0x00FFFFFF},
                        new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
                c.save();
                c.rotate(-18f, w / 2f, h / 2f);
                c.drawRect(-w, h * 0.24f, w * 2, h * 0.40f, band);
                c.drawRect(-w, h * 0.56f, w * 2, h * 0.64f, band);
                c.restore();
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
            Paint lp = new Paint(Paint.ANTI_ALIAS_FLAG);
            switch (st) {
                case 0: {                               // 日: 日轮光晕 + 霞带 + 细芒
                    lp.setShader(new RadialGradient(w * 0.5f, h * 0.30f,
                            Math.min(w, h) * 0.58f, new int[]{
                            0xCCFFF3C4, 0x44FFD98A, 0x00FFD98A},
                            new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
                    c.drawRect(0, 0, w, h, lp);
                    lp.setShader(null);
                    lp.setStyle(Paint.Style.STROKE);
                    lp.setStrokeWidth(Math.max(1f, w / 420f));
                    for (int i = 0; i < 28; i++) {
                        double a = Math.toRadians(i * 360 / 28.0);
                        float r0 = Math.min(w, h) * 0.20f;
                        float r1 = Math.min(w, h) * (0.44f + 0.10f
                                * ((i % 3) / 2f));
                        lp.setColor(0x16FFFFFF);
                        c.drawLine(w * 0.5f + (float) Math.cos(a) * r0,
                                h * 0.30f + (float) Math.sin(a) * r0,
                                w * 0.5f + (float) Math.cos(a) * r1,
                                h * 0.30f + (float) Math.sin(a) * r1, lp);
                    }
                    lp.setStyle(Paint.Style.FILL);
                    for (int k = 0; k < 3; k++) {
                        lp.setShader(new LinearGradient(0, h * (0.52f + k * 0.12f),
                                0, h * (0.62f + k * 0.12f), new int[]{
                                0x00FFFFFF, 0x1EFFFFFF, 0x00FFFFFF},
                                null, Shader.TileMode.CLAMP));
                        c.drawRect(0, h * (0.52f + k * 0.12f), w,
                                h * (0.62f + k * 0.12f), lp);
                    }
                    break;
                }
                case 1: {                               // 月: 月轮 + 光晕 + 云绡
                    float mx = w * 0.70f;
                    float my = h * 0.30f;
                    float mr = Math.min(w, h) * 0.115f;
                    lp.setStyle(Paint.Style.FILL);
                    lp.setColor(0x22E9EFF9);
                    c.drawCircle(mx, my, mr * 1.9f, lp);
                    lp.setColor(0x18E9EFF9);
                    c.drawCircle(mx, my, mr * 1.45f, lp);
                    lp.setColor(0xFFE9EFF9);
                    c.drawCircle(mx, my, mr, lp);
                    lp.setColor(0x33FFFFFF);
                    c.drawCircle(mx - mr * 0.32f, my - mr * 0.18f,
                            mr * 0.30f, lp);
                    lp.setStyle(Paint.Style.STROKE);
                    lp.setStrokeWidth(Math.max(1.2f, w / 360f));
                    lp.setColor(0x26FFFFFF);
                    for (int k = 0; k < 2; k++) {
                        float yy = h * (0.62f + k * 0.18f);
                        c.drawLine(w * 0.06f, yy, w * 0.44f, yy - h * 0.05f, lp);
                        c.drawLine(w * 0.56f, yy + h * 0.03f, w * 0.94f, yy, lp);
                    }
                    break;
                }
                case 2: {                               // 金: 斜向丝缎光带 + 金屑
                    c.save();
                    c.rotate(-24f, w / 2f, h / 2f);
                    for (int k = 0; k < 6; k++) {
                        lp.setColor((k & 1) == 0 ? 0x1CFFFFFF : 0x14000000);
                        c.drawRect(-w, h * (0.10f + k * 0.16f), w * 2,
                                h * (0.16f + k * 0.16f), lp);
                    }
                    c.restore();
                    lp.setColor(0x40FFF2CC);
                    java.util.Random rnd = new java.util.Random(7L);
                    for (int k = 0; k < 26; k++) {
                        float x = rnd.nextFloat() * w;
                        float y = rnd.nextFloat() * h;
                        c.drawCircle(x, y, Math.max(1f, w / 520f), lp);
                    }
                    break;
                }
                case 3: {                               // 木: 竖向木理 + 叶脉
                    lp.setStyle(Paint.Style.STROKE);
                    lp.setStrokeWidth(Math.max(1.2f, w / 380f));
                    lp.setColor(0x24FFFFFF);
                    for (int k = 0; k < 11; k++) {
                        float x = w * (0.06f + k * 0.09f);
                        Path gp = new Path();
                        gp.moveTo(x, h);
                        gp.quadTo(x + w * 0.03f, h * 0.6f, x, h * 0.3f);
                        gp.quadTo(x - w * 0.02f, h * 0.12f, x, 0);
                        c.drawPath(gp, lp);
                    }
                    lp.setColor(0x1EFFFFFF);
                    for (int k = 0; k < 4; k++) {
                        float ax = w * (0.16f + k * 0.24f);
                        Path vp = new Path();
                        vp.moveTo(ax, h * 0.18f);
                        vp.quadTo(ax + w * 0.10f, h * 0.30f, ax, h * 0.44f);
                        vp.quadTo(ax - w * 0.10f, h * 0.30f, ax, h * 0.18f);
                        c.drawPath(vp, lp);
                    }
                    break;
                }
                case 4: {                               // 水: 同心涟漪 + 水光
                    lp.setStyle(Paint.Style.STROKE);
                    lp.setStrokeWidth(Math.max(1.2f, w / 360f));
                    float ox = w * 0.14f;
                    float oy = h * 1.02f;
                    for (int k = 1; k <= 6; k++) {
                        lp.setColor(0x2EFFFFFF);
                        c.drawCircle(ox, oy, w * (0.12f + k * 0.11f), lp);
                    }
                    lp.setColor(0x22FFFFFF);
                    for (int k = 0; k < 3; k++) {
                        float yy = h * (0.30f + k * 0.22f);
                        Path wp = new Path();
                        wp.moveTo(w * 0.05f, yy);
                        wp.quadTo(w * 0.30f, yy - h * 0.05f, w * 0.55f, yy);
                        wp.quadTo(w * 0.80f, yy + h * 0.05f, w * 0.95f, yy);
                        c.drawPath(wp, lp);
                    }
                    break;
                }
                case 5: {                               // 火: 炭火余烬 + 焰梢
                    lp.setShader(new RadialGradient(w * 0.5f, h * 1.05f,
                            Math.min(w, h) * 0.75f, new int[]{
                            0xCCFFB347, 0x66E0653A, 0x00E0653A},
                            new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
                    c.drawRect(0, 0, w, h, lp);
                    lp.setShader(null);
                    lp.setStyle(Paint.Style.STROKE);
                    lp.setStrokeWidth(Math.max(1.4f, w / 300f));
                    lp.setColor(0x33FFD98A);
                    for (int k = 0; k < 3; k++) {
                        float bx = w * (0.30f + k * 0.20f);
                        Path fp = new Path();
                        fp.moveTo(bx, h * 0.92f);
                        fp.cubicTo(bx - w * 0.06f, h * 0.72f,
                                bx + w * 0.08f, h * 0.58f, bx, h * 0.40f);
                        c.drawPath(fp, lp);
                    }
                    break;
                }
                default: {                              // 土: 层叠岩理 + 矿屑
                    for (int k = 0; k < 6; k++) {
                        float yy = h * (0.12f + k * 0.15f);
                        lp.setColor((k & 1) == 0 ? 0x18FFFFFF : 0x14000000);
                        Path bp = new Path();
                        bp.moveTo(0, yy);
                        bp.quadTo(w * 0.30f, yy - h * 0.03f, w * 0.55f, yy);
                        bp.quadTo(w * 0.80f, yy + h * 0.03f, w, yy);
                        bp.lineTo(w, yy + h * 0.07f);
                        bp.lineTo(0, yy + h * 0.07f);
                        bp.close();
                        c.drawPath(bp, lp);
                    }
                    java.util.Random rnd = new java.util.Random(23L);
                    lp.setColor(0x2EFFFFFF);
                    for (int k = 0; k < 34; k++) {
                        c.drawCircle(rnd.nextFloat() * w, rnd.nextFloat() * h,
                                Math.max(1f, w / 560f), lp);
                    }
                    break;
                }
            }
            c.restoreToCount(save);
        } catch (Throwable t) {
            // 七曜绘制失败不影响底色
        }
    }
}
