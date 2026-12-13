package com.xianchuang;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;

import java.util.ArrayList;

/**
 * 点缀引擎 (二十八宿象 = 星位小星 + 点化连线):
 * - 渲染 = 原比例纹理平铺 + fBm 分形噪声填充 (复刻参照底图星星做法):
 *   宿象按密度无关的原比例 (GLYPH_DP) 织成一枚周期平铺单元 (两行错排织入
 *   单元内, BitmapShader REPEAT 连续铺满), 单元内点阵以 周期化 fBm (三倍频
 *   value noise, 格点环绕 -> 无缝) 调制亮度与透明度 —— 点缀不再平涂, 而是
 *   云雾状噪声体, 融于底图只显阴影亮暗 (隐隐约约);
 * - 取色 = 两区一致: 同色相轻微加深 (阴影亮暗), 左右不两张皮;
 * - 象 "隐隐约约": 低对比 + 低不透明度, 线与星同色; 连续线最多 3 点 ("...").
 */
public final class DecorEngine {

    // ================= 二十八宿象表 (v85 原表移植) =================

    public static final String[] MANSION_NAMES = {
            "角", "亢", "氐", "房", "心", "尾", "箕",
            "斗", "牛", "女", "虚", "危", "室", "壁",
            "奎", "娄", "胃", "昴", "毕", "觜", "参",
            "井", "鬼", "柳", "星", "张", "翼", "轸"
    };

    static final float[][] MANSION_PTS = {
            {36, 14, 64, 14, 50, 36, 42, 60, 58, 60, 50, 82},
            {30, 16, 52, 22, 66, 40, 62, 62, 42, 74, 26, 64},
            {30, 28, 50, 16, 70, 28, 50, 50, 50, 74, 40, 88, 60, 88},
            {50, 12, 50, 28, 32, 42, 68, 42, 32, 66, 68, 66, 50, 82},
            {28, 42, 50, 26, 72, 42},
            {16, 24, 28, 30, 40, 36, 52, 44, 62, 54, 70, 66, 76, 80, 62, 84, 48, 80},
            {24, 40, 76, 40, 58, 70, 42, 70},
            {26, 20, 52, 18, 58, 44, 30, 48, 58, 44, 72, 62, 84, 80},
            {30, 22, 50, 26, 70, 22, 38, 48, 58, 52, 50, 76},
            {30, 30, 70, 30, 58, 62, 42, 62},
            {34, 30, 66, 52, 50, 72},
            {50, 16, 30, 56, 70, 56, 50, 80},
            {36, 26, 64, 26, 36, 52, 64, 52, 50, 78},
            {34, 26, 66, 36, 58, 60, 30, 72},
            {22, 26, 78, 26, 78, 74, 22, 74, 38, 42, 38, 62, 62, 42, 62, 62},
            {32, 26, 68, 26, 50, 60},
            {32, 26, 52, 36, 68, 52},
            {50, 28, 68, 39, 68, 61, 50, 72, 32, 61, 32, 39, 50, 50},
            {22, 16, 34, 42, 50, 62, 66, 56, 80, 36},
            {50, 14, 34, 30, 22, 50, 66, 30, 78, 50},
            {26, 14, 74, 14, 30, 38, 50, 42, 70, 46, 36, 74, 64, 76},
            {30, 28, 70, 28, 30, 52, 70, 52, 40, 76, 60, 76},
            {32, 30, 68, 30, 68, 62, 32, 62, 50, 46},
            {24, 18, 34, 34, 42, 50, 50, 64, 60, 76, 72, 84, 60, 88, 46, 82},
            {22, 28, 36, 40, 50, 52, 64, 62, 78, 70, 86, 84, 32, 66},
            {24, 24, 44, 30, 62, 32, 78, 30, 50, 52, 50, 76},
            {18, 42, 27, 33, 38, 26, 48, 22, 56, 22, 66, 26, 77, 33, 86, 42,
                    52, 46, 52, 60, 52, 74, 44, 84, 60, 84},
            {28, 28, 72, 28, 72, 62, 28, 62, 50, 80}
    };

    static final int[][] MANSION_EDGES = {
            {0, 2, 1, 2, 2, 3, 2, 4, 3, 5, 4, 5},
            {0, 1, 1, 2, 2, 3, 3, 4, 4, 5},
            {0, 1, 1, 2, 0, 3, 2, 3, 3, 4, 4, 5, 4, 6},
            {0, 1, 1, 2, 1, 3, 2, 4, 3, 5, 4, 6, 5, 6},
            {0, 1, 1, 2},
            {0, 1, 1, 2, 2, 3, 3, 4, 4, 5, 5, 6, 6, 7, 6, 8},
            {0, 1, 1, 2, 2, 3, 3, 0},
            {0, 1, 1, 2, 2, 3, 3, 0, 4, 5, 5, 6},
            {0, 3, 1, 3, 2, 4, 3, 4, 4, 5},
            {0, 1, 1, 2, 2, 3, 3, 0},
            {0, 1, 1, 2},
            {0, 1, 0, 2, 1, 3, 2, 3},
            {0, 1, 2, 3, 0, 2, 1, 3, 2, 4},
            {0, 1, 1, 2, 2, 3},
            {0, 1, 1, 2, 2, 3, 3, 0, 4, 5, 6, 7, 0, 4, 1, 6, 3, 5, 2, 7},
            {0, 1, 1, 2, 2, 0},
            {0, 1, 1, 2},
            {0, 1, 1, 2, 2, 3, 3, 4, 4, 5, 5, 0, 6, 0, 6, 1, 6, 2, 6, 3,
                    6, 4, 6, 5},
            {0, 1, 1, 2, 2, 3, 3, 4},
            {0, 1, 1, 2, 0, 3, 3, 4},
            {0, 2, 1, 4, 2, 3, 3, 4, 2, 5, 4, 6},
            {0, 1, 2, 3, 0, 2, 1, 3, 4, 5, 2, 4, 3, 5},
            {0, 1, 1, 2, 2, 3, 3, 0, 4, 2, 4, 3},
            {0, 1, 1, 2, 2, 3, 3, 4, 4, 5, 5, 6, 6, 7, 7, 5},
            {0, 1, 1, 2, 2, 3, 3, 4, 4, 5, 5, 6, 3, 6},
            {0, 1, 1, 2, 2, 3, 1, 4, 4, 5},
            {0, 1, 1, 2, 2, 3, 3, 4, 4, 5, 5, 6, 6, 7, 7, 8, 8, 9, 9, 10,
                    10, 11, 10, 12},
            {0, 1, 1, 2, 2, 3, 3, 0, 3, 4, 2, 4}
    };

    /** 星点半径 / 连线宽 (相对图形尺寸) */
    public static final float STAR_R = 0.052f;
    public static final float LINE_W = 0.024f;
    /** 连线点化: 一条连续线无论多长, 最多显示为三个点 (...) */
    public static final int EDGE_MAX_DOTS = 3;

    // ================= 原比例平铺参数 (密度无关, 与参照底图同观感) =================

    /** 宿象原比例 (dp): 平铺单元按此缩放, 不随面板尺寸变形 (v8 等比例缩小) */
    public static final float GLYPH_DP = 38f;
    /** 列距 / 行距 (dp, 原比例) */
    public static final float STEP_X_DP = 58f;
    public static final float STEP_Y_DP = 48f;
    /** 错排相位 (奇数行右移半列, 织入平铺单元) */
    public static final float STAGGER = 0.5f;
    /** 整体隐约度 (0..1, 点缀基础不透明度) */
    public static final float VEIL = 0.62f;
    /** 区域剪切系数: 左区 (页色) "＼" / 右区 (壁纸取色) "／" */
    public static final float SHEAR_LEFT = 0.38f;
    public static final float SHEAR_RIGHT = -0.38f;

    // ================= 周期化 fBm 分形噪声 =================

    /** 确定性伪随机 (0..1) */
    static float hash(int a, int seed) {
        int k = (a * 73856093) ^ (seed * 19349663);
        k = (k ^ (k >>> 13)) * 0x5BD1E995;
        k = k ^ (k >>> 15);
        return (k & 0xFFFF) / 65535f;
    }

    private static int wrap(int v, int p) {
        v %= p;
        return v < 0 ? v + p : v;
    }

    /** 环绕格点值 (格点下标按周期 wrap -> 平铺无缝) */
    private static float lattice(int xi, int yi, int px, int py, int seed) {
        return hash(wrap(xi, px) * 7349 + wrap(yi, py) * 193, seed);
    }

    /** 周期 value noise (cellX/cellY = 噪声单元在位图中的实际间距) */
    private static float vnoise(float x, float y, float cellX, float cellY,
                                int px, int py, int seed) {
        float fx = x / cellX;
        float fy = y / cellY;
        int xi = (int) Math.floor(fx);
        int yi = (int) Math.floor(fy);
        float tx = fx - xi;
        float ty = fy - yi;
        tx = tx * tx * (3f - 2f * tx);
        ty = ty * ty * (3f - 2f * ty);
        float a = lattice(xi, yi, px, py, seed);
        float b = lattice(xi + 1, yi, px, py, seed);
        float c = lattice(xi, yi + 1, px, py, seed);
        float d = lattice(xi + 1, yi + 1, px, py, seed);
        return a + (b - a) * tx + (c - a) * ty + (a - b - c + d) * tx * ty;
    }

    /** fBm 三倍频 (分形布朗运动, 周期随倍频翻倍 -> 恒平铺无缝) */
    public static float fbm(float x, float y, float cellX, float cellY,
                            int px, int py, int seed) {
        float v = 0f;
        float amp = 0.55f;
        float norm = 0f;
        for (int o = 0; o < 3; o++) {
            v += amp * vnoise(x, y, cellX, cellY, px << o, py << o,
                    seed + o * 31);
            norm += amp;
            amp *= 0.5f;
        }
        return v / norm;
    }

    // ================= 平铺单元 (原比例纹理 + fBm 填充) =================

    /**
     * 织一枚平铺单元: 尺寸 = (STEP_X, STEP_Y*2), 内织两行错排宿象;
     * 点阵掩膜内以 fBm 调制亮度 (0.78..1.22) 与 alpha (0.42..1.0 * veil)。
     * seed 随区色不同 (左右两区噪声相位错开, 接缝自然)。
     */
    public static Bitmap tile(int mi, float glyphPx, float stepX, float stepY,
                              int tint, float veil, int seed) {
        return tile(mi, glyphPx, stepX, stepY, tint, veil, seed, 0f);
    }

    /** 同上, 带区域剪切 (shear > 0 = "＼", < 0 = "／") */
    public static Bitmap tile(int mi, float glyphPx, float stepX, float stepY,
                              int tint, float veil, int seed, float shear) {
        if (mi < 0 || mi >= MANSION_PTS.length || glyphPx < 6) {
            return null;
        }
        int w = Math.max(8, Math.round(stepX));
        int h = Math.max(8, Math.round(stepY * 2f));
        Bitmap mask = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas mc = new Canvas(mask);
        Paint pf = new Paint(Paint.ANTI_ALIAS_FLAG);
        pf.setStyle(Paint.Style.FILL);
        pf.setColor(Color.WHITE);
        Paint ps = new Paint(Paint.ANTI_ALIAS_FLAG);
        ps.setStyle(Paint.Style.STROKE);
        ps.setStrokeCap(Paint.Cap.ROUND);
        // 两行错排织入单元 (行 2 贴左缘: 左右各织一枚保证环绕完整)
        drawGlyphSheared(mc, mi, w * 0.5f, h * 0.25f, glyphPx, 0xFFFFFFFF, ps, pf, shear);
        drawGlyphSheared(mc, mi, 0f, h * 0.75f, glyphPx, 0xFFFFFFFF, ps, pf, shear);
        drawGlyphSheared(mc, mi, w, h * 0.75f, glyphPx, 0xFFFFFFFF, ps, pf, shear);
        int[] buf = new int[w * h];
        mask.getPixels(buf, 0, w, 0, 0, w, h);
        mask.recycle();
        int latX = Math.max(2, Math.round(w / 9f));
        int latY = Math.max(2, Math.round(h / 9f));
        float cellX = w / (float) latX;
        float cellY = h / (float) latY;
        int ar = (tint >> 16) & 0xFF;
        int ag = (tint >> 8) & 0xFF;
        int ab = tint & 0xFF;
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int i = y * w + x;
                int a8 = buf[i] >>> 24;
                if (a8 < 8) {
                    buf[i] = 0;
                    continue;
                }
                float n = fbm(x, y, cellX, cellY, latX, latY, seed);
                float lum = 0.78f + 0.44f * n;
                int r = clamp8(Math.round(ar * lum));
                int g = clamp8(Math.round(ag * lum));
                int b = clamp8(Math.round(ab * lum));
                int aa = Math.round((a8 / 255f) * veil * (0.45f + 0.55f * n)
                        * 255f);
                buf[i] = (aa << 24) | (r << 16) | (g << 8) | b;
            }
        }
        Bitmap out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        out.setPixels(buf, 0, w, 0, 0, w, h);
        return out;
    }

    private static int clamp8(int v) {
        return v < 0 ? 0 : (v > 255 ? 255 : v);
    }

    /** 生成底图内的全部点缀锚位 (兼容旧接口; 平铺渲染不再逐点绘制) */
    public static ArrayList<Spot> layout(float w, float h, float splitX) {
        ArrayList<Spot> out = new ArrayList<Spot>();
        if (w <= 10 || h <= 10) {
            return out;
        }
        float g = GLYPH_DP * 3f;
        for (float y = g; y < h; y += STEP_Y_DP * 3f) {
            for (float x = g; x < w; x += STEP_X_DP * 3f) {
                out.add(new Spot(x, y, g, x < splitX));
            }
        }
        return out;
    }

    /** 一枚点缀 */
    public static final class Spot {
        public final float cx;
        public final float cy;
        public final float size;
        public final boolean pageSide;

        Spot(float cx, float cy, float size, boolean pageSide) {
            this.cx = cx;
            this.cy = cy;
            this.size = size;
            this.pageSide = pageSide;
        }
    }

    // ================= 颜色 (两区一致, 阴影亮暗) =================

    /**
     * 一枚点缀的色: 左右两区统一 = 就地取底色 同色相轻微加深 (0.87x),
     * 与底图融于一体 (只呈现阴影亮暗, 不再左深右白两张皮)。
     */
    public static int spotColor(float cx, float splitX, int pageColor,
                                int rightColor) {
        int base = cx < splitX ? pageColor : rightColor;
        return Palette.deepen(base, 0.87f, 0.95f);
    }

    // ================= 绘制 (星位小星 + 点化连线; 掩膜/预览共用) =================

    /** 点化连线: 短线 = 两端 2 点; 长线 = 起/中/末 3 点 (...), 恒不超过三枚 */
    public static void drawDottedEdge(Canvas c, float x0, float y0,
                                      float x1, float y1, float dotR,
                                      Paint p) {
        float dx = x1 - x0;
        float dy = y1 - y0;
        float len = (float) Math.sqrt(dx * dx + dy * dy);
        float dia = dotR * 2f;
        int k = len < dia * 1.9f ? 2 : EDGE_MAX_DOTS;
        for (int i = 0; i < k; i++) {
            float t = k == 1 ? 0.5f : i / (float) (k - 1);
            c.drawCircle(x0 + dx * t, y0 + dy * t, dotR, p);
        }
    }

    /** 在 (cx,cy) 处画第 mi 宿象 (box = size 边长) */
    public static void drawGlyph(Canvas c, int mi, float cx, float cy,
                                 float size, int color, Paint pStroke,
                                 Paint pFill) {
        drawGlyphSheared(c, mi, cx, cy, size, color, pStroke, pFill, 0f);
    }

    /**
     * 带剪切的宿象: 星位按 x' = x + shear x (y - cy) 水平错移 (仅改点位, 星点仍为圆),
     * shear > 0 连线呈 "＼" (页色区), < 0 呈 "／" (壁纸取色区)。
     */
    public static void drawGlyphSheared(Canvas c, int mi, float cx, float cy,
                                        float size, int color, Paint pStroke,
                                        Paint pFill, float shear) {
        if (mi < 0 || mi >= MANSION_PTS.length || size <= 2) {
            return;
        }
        float[] pts = MANSION_PTS[mi];
        int[] edges = MANSION_EDGES[mi];
        int stars = pts.length / 2;
        float half = size / 2f;
        float lx = cx - half;
        float ty = cy - half;
        float[] sx = new float[stars];
        float[] sy = new float[stars];
        for (int i = 0; i < stars; i++) {
            float x = lx + pts[i * 2] / 100f * size;
            float y = ty + pts[i * 2 + 1] / 100f * size;
            sx[i] = x + shear * (y - cy);
            sy[i] = y;
        }
        pStroke.setColor(color);
        pStroke.setStrokeWidth(Math.max(1f, LINE_W * size));
        float dotR = Math.max(1f, STAR_R * 0.72f * size);
        for (int i = 0; i + 1 < edges.length; i += 2) {
            int a = edges[i];
            int b = edges[i + 1];
            if (a >= stars || b >= stars) {
                continue;
            }
            drawDottedEdge(c, sx[a], sy[a], sx[b], sy[b], dotR, pStroke);
        }
        pFill.setColor(color);
        float rr = Math.max(1f, STAR_R * size);
        for (int i = 0; i < stars; i++) {
            c.drawCircle(sx[i], sy[i], rr, pFill);
        }
    }

    private DecorEngine() {
    }
}
