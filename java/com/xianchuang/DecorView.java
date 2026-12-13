package com.xianchuang;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Shader;
import android.view.View;

/**
 * 点缀层 (主页底图之上、内容之下): 原比例纹理平铺 + fBm 分形噪声填充。
 * - 每区一枚宿象平铺单元 (DecorEngine.tile), BitmapShader REPEAT 连续铺满,
 *   左区 (页色墨) / 右区 (壁纸取色墨) 以分界裁开, 平铺网格跨区对齐;
 * - 点缀 = 噪声云雾体, 融于底图只显阴影亮暗 (隐隐约约, 不溢出 bounds);
 * - 旧锚位排布 (DecorEngine.layout) 仅留兼容, 绘制不再逐点。
 */
public final class DecorView extends View {

    private int decor = -1;
    private int pageColor;
    private int rightColor;
    private float splitX = 0.3f;
    /** 侧栏居右分区镜像 (v35): 页色墨居右、底色墨居左 */
    private boolean mirror = false;
    private Bitmap tileLeft;
    private Bitmap tileRight;
    private int tileKey;

    private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);

    /** v77 七轮曾加 四象亮阶色出墨 (后按八轮反馈撤销 —— 四象点缀
     *  与渐变底图同效: 同色相加深 0.87x + VEIL 0.62, 隐隐约约的灰);
     *  字段保留仅为 setter 兼容, 不再影响出墨 */
    private int solidStyle = -1;

    public void setSolidStyle(int st) {
        if (solidStyle != st) {
            solidStyle = st;
            tileKey = 0;
            invalidate();
        }
    }

    public DecorView(Context c) {
        super(c);
    }

    public void setModel(int decorIdx, int pageColor, int rightColor,
                         float splitX) {
        setModel(decorIdx, pageColor, rightColor, splitX, false);
    }

    /** v35: mirror = 侧栏居右分区镜像 (页色区居右) */
    public void setModel(int decorIdx, int pageColor, int rightColor,
                         float splitX, boolean mirrorIn) {
        this.decor = decorIdx;
        this.pageColor = pageColor;
        this.rightColor = rightColor;
        this.splitX = splitX;
        this.mirror = mirrorIn;
        tileKey = 0;
        invalidate();
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        tileKey = 0;
    }

    private int dp(float v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    /** 平铺单元 (惰性, 按 宿象+双色+原比例 缓存) */
    private void ensureTiles() {
        if (decor <= 0) {
            return;
        }
        int mi = decor - 1;
        if (mi >= DecorEngine.MANSION_PTS.length) {
            return;
        }
        float glyphPx = dp(DecorEngine.GLYPH_DP);
        float stepX = dp(DecorEngine.STEP_X_DP);
        float stepY = dp(DecorEngine.STEP_Y_DP);
        int split = Math.round(splitX * Math.max(1, getWidth()));
        // v77 八轮: 点缀恒按底图口径出墨 (同色相加深 0.87x + VEIL 0.62,
        // 隐隐约约的灰) —— 七轮的四象亮阶色特判按反馈撤销
        int lTint = DecorEngine.spotColor(0f, split + 1f, pageColor, rightColor);
        int rTint = DecorEngine.spotColor(split + 1f, split, pageColor, rightColor);
        float veil = DecorEngine.VEIL;
        int key = mi + 1;
        key = key * 31 + lTint;
        key = key * 31 + rTint;
        key = key * 31 + Math.round(glyphPx);
        key = key * 31 + Math.round(DecorEngine.SHEAR_LEFT * 100f);
        if (tileKey == key && tileLeft != null && !tileLeft.isRecycled()) {
            return;
        }
        try {
            Bitmap ol = tileLeft;
            Bitmap or2 = tileRight;
            // 左区 (页色) 连线呈 "＼", 右区 (壁纸取色) 呈 "／" (等比例缩小)
            tileLeft = DecorEngine.tile(mi, glyphPx, stepX, stepY,
                    lTint, veil, 11, DecorEngine.SHEAR_LEFT);
            tileRight = DecorEngine.tile(mi, glyphPx, stepX, stepY,
                    rTint, veil, 29, DecorEngine.SHEAR_RIGHT);
            if (ol != null && ol != tileLeft) {
                ol.recycle();
            }
            if (or2 != null && or2 != tileRight) {
                or2.recycle();
            }
            tileKey = key;
        } catch (Throwable t) {
            // 单元失败保底图
        }
    }

    @Override
    protected void onDraw(Canvas c) {
        if (decor <= 0) {
            return;
        }
        float w = getWidth();
        float h = getHeight();
        if (w < 40 || h < 40) {
            return;
        }
        int save = c.save();
        c.clipRect(0, 0, w, h);
        try {
            ensureTiles();
            if (tileLeft == null || tileRight == null) {
                return;
            }
            float split = splitX * w;
            if (mirror) {
                // v35 居右镜像: 页色区 (页色墨) 在右, 底色区在左
                paint.setShader(new BitmapShader(tileRight,
                        Shader.TileMode.REPEAT, Shader.TileMode.REPEAT));
                c.drawRect(0, 0, Math.max(0f, w - split), h, paint);
                if (split < w) {
                    paint.setShader(new BitmapShader(tileLeft,
                            Shader.TileMode.REPEAT, Shader.TileMode.REPEAT));
                    c.drawRect(Math.max(0f, w - split), 0, w, h, paint);
                }
            } else {
                // 左区: 页色墨平铺 (网格自左上起, 与右区同一相位 -> 跨区对齐)
                paint.setShader(new BitmapShader(tileLeft,
                        Shader.TileMode.REPEAT, Shader.TileMode.REPEAT));
                c.drawRect(0, 0, Math.max(0f, split), h, paint);
                if (split < w) {
                    paint.setShader(new BitmapShader(tileRight,
                            Shader.TileMode.REPEAT, Shader.TileMode.REPEAT));
                    c.drawRect(split, 0, w, h, paint);
                }
            }
            paint.setShader(null);
        } catch (Throwable t) {
            // 绘制失败保底图
        } finally {
            c.restoreToCount(save);
        }
    }

    // ================= 轮盘盘内点缀 (v34 静态绘制) =================

    /** 静态平铺缓存 (主屏轮盘 / 预览共用; 宿象+双色+尺寸 为键) */
    private static Bitmap sTileL;
    private static Bitmap sTileR;
    private static int sTileKey;

    /**
     * 在矩形 (l,t,r,b) 内平铺点缀 (v34): 供轮盘引擎盘内使用 ——
     * decor = Prefs.decor() (1..N), 0/-1 = 无; splitX = 左右区分界 (0..1)。
     * 调用方负责画布裁剪 (轮盘 = 裁到盘圆)。
     */
    public static void drawDecor(Canvas c, int decorIdx, int pageColor,
                                 int rightColor, float splitX,
                                 float l, float t, float r, float b) {
        try {
            if (decorIdx <= 0 || r - l < 40 || b - t < 40) {
                return;
            }
            int mi = decorIdx - 1;
            if (mi >= DecorEngine.MANSION_PTS.length) {
                return;
            }
            int w = Math.round(r - l);
            int h = Math.round(b - t);
            int split = Math.round(splitX * w);
            float glyphPx = dpStatic(DecorEngine.GLYPH_DP);
            float stepX = dpStatic(DecorEngine.STEP_X_DP);
            float stepY = dpStatic(DecorEngine.STEP_Y_DP);
            int lTint = DecorEngine.spotColor(0f, split + 1f, pageColor,
                    rightColor);
            int rTint = DecorEngine.spotColor(split + 1f, split, pageColor,
                    rightColor);
            int key = decorIdx;
            key = key * 31 + lTint;
            key = key * 31 + rTint;
            key = key * 31 + Math.round(glyphPx);
            if (key != sTileKey || sTileL == null || sTileR == null
                    || sTileL.isRecycled() || sTileR.isRecycled()) {
                Bitmap nl = DecorEngine.tile(mi, glyphPx, stepX, stepY,
                        lTint, DecorEngine.VEIL, 11, DecorEngine.SHEAR_LEFT);
                Bitmap nr = DecorEngine.tile(mi, glyphPx, stepX, stepY,
                        rTint, DecorEngine.VEIL, 29, DecorEngine.SHEAR_RIGHT);
                if (nl == null || nr == null) {
                    return;
                }
                if (sTileL != null && sTileL != nl) {
                    sTileL.recycle();
                }
                if (sTileR != null && sTileR != nr) {
                    sTileR.recycle();
                }
                sTileL = nl;
                sTileR = nr;
                sTileKey = key;
            }
            Paint sp = new Paint(Paint.FILTER_BITMAP_FLAG
                    | Paint.ANTI_ALIAS_FLAG);
            int save = c.save();
            c.clipRect(l, t, r, b);
            c.translate(l, t);
            sp.setShader(new BitmapShader(sTileL,
                    Shader.TileMode.REPEAT, Shader.TileMode.REPEAT));
            c.drawRect(0, 0, Math.max(0f, split), h, sp);
            if (split < w) {
                sp.setShader(new BitmapShader(sTileR,
                        Shader.TileMode.REPEAT, Shader.TileMode.REPEAT));
                c.drawRect(split, 0, w, h, sp);
            }
            sp.setShader(null);
            c.restoreToCount(save);
        } catch (Throwable th) {
            // 点缀失败不影响盘底
        }
    }

    /** 密度 (静态; 无视图上下文) */
    private static float dpStatic(float v) {
        return v * android.content.res.Resources.getSystem()
                .getDisplayMetrics().density;
    }
}
