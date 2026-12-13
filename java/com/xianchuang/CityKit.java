package com.xianchuang;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;

/**
 * 九州地形底图 (v29): 轮盘引擎主题属·底图栏 九州预设 ——
 * 冀 / 兖 / 青 / 徐 / 扬 / 荆 / 豫 / 梁 / 雍 (solidTheme 8..16)。
 * - 底图 = 程序化地形图 (山川 / 湖泊), 别无其他元素 ——
 *   不再塑造古城市井, 无人流舟船市集; 全部裁圆后作轮盘盘底;
 *   v34: 背景不再绘 关隘 (城隘剪影整层移除) —— 关隘只作为图标外景
 *   (盘缠带中点路标 + 方块关隘形) 出现, 背景纯山川湖泽;
 * - 每州一系邻近色 (极度克制: 天 / 远山 / 中山 / 近丘 / 水 五阶同族),
 *   构图分层大气 (天 -> 远山 -> 川湖 -> 近丘);
 * - 选中州后, 图标之间的盘缠粗带 = 「关隘 -> 城池」分布路径 (古道
 *   虚线 + 中点 关隘/山地/城池 路标), 每个方块按序换形 (城池/关隘/
 *   山地 独特形状), 图标仍绘于形心;
 * - 地形位图按州懒建常驻 (512px, 确定性种子), 失败回落纯色盘底;
 * - v34 分界: drawDisk 支持比例尺缩放 —— 沿当前刻方向取景放大
 *   (1..4.5x, 一方天地), 圆内恒不露底。
 */
public final class CityKit {

    /** 九州名 (solidTheme 8..16 依次对应) */
    public static final String[] CITY_NAMES = {
            "冀", "兖", "青", "徐", "扬", "荆", "豫", "梁", "雍"
    };

    /** 方块角色: 0 城池 / 1 关隘 / 2 山地 */
    public static final int ROLE_CITY = 0;
    public static final int ROLE_GATE = 1;
    public static final int ROLE_HILL = 2;

    /** 九州邻近色板: {天顶, 天际, 远山, 中山, 近丘, 水, 城隘} */
    private static final int[][] PAL = {
            {0xFFB9AA8C, 0xFFD8C9A8, 0xFF948268, 0xFF71614C, 0xFF4C4238,
                    0xFFA2B2A4, 0xFF3B332A},     // 冀 · 暖灰褐 (北原)
            {0xFFAABAB0, 0xFFCBD6CA, 0xFF82948A, 0xFF607469, 0xFF404E45,
                    0xFF96B1A8, 0xFF2F3933},     // 兖 · 青灰 (河济)
            {0xFFA0B5B2, 0xFFC4D3CD, 0xFF77958F, 0xFF567270, 0xFF374D4D,
                    0xFF92B0AA, 0xFF293C3C},     // 青 · 黛青 (岳渎)
            {0xFFAFBAa6, 0xFFCED6C2, 0xFF85977E, 0xFF63745D, 0xFF42503F,
                    0xFF9FB096, 0xFF313B2F},     // 徐 · 灰绿 (淮泗)
            {0xFFA5B6C2, 0xFFC6D4DC, 0xFF73899B, 0xFF567286, 0xFF384E5E,
                    0xFF91AAB8, 0xFF2A3B48},     // 扬 · 烟青 (江淮)
            {0xFF9FB4a8, 0xFFC2D2C4, 0xFF708C7A, 0xFF506C5A, 0xFF32463A,
                    0xFF8CA894, 0xFF26362A},     // 荆 · 黛绿 (云梦)
            {0xFFB6A68E, 0xFFD4C6AA, 0xFF89765A, 0xFF6A5842, 0xFF473A2A,
                    0xFF9E9074, 0xFF372D20},     // 豫 · 赭褐 (中原)
            {0xFFAAA2AE, 0xFFCAC2CC, 0xFF79707F, 0xFF5A5162, 0xFF3C3644,
                    0xFF908696, 0xFF2C2832},     // 梁 · 黛紫 (华阳)
            {0xFFB8AA90, 0xFFD6CAAE, 0xFF8C7C60, 0xFF6D5E46, 0xFF4C4030,
                    0xFFA29072, 0xFF3A3124},     // 雍 · 黄土 (西陲)
    };

    /** 各州地形参数: {山幅(0..1), 水幅(0..1), 城隘数} */
    private static final float[][] TERR = {
            {0.55f, 0.50f, 2},       // 冀: 平原 + 河道
            {0.45f, 0.75f, 2},       // 兖: 河网
            {0.80f, 0.35f, 2},       // 青: 岱岳
            {0.50f, 0.80f, 3},       // 徐: 湖泽
            {0.35f, 1.00f, 3},       // 扬: 江淮水乡
            {0.70f, 0.85f, 2},       // 荆: 山水
            {0.40f, 0.55f, 3},       // 豫: 中原
            {1.00f, 0.25f, 2},       // 梁: 高山
            {0.90f, 0.20f, 2},       // 雍: 高原
    };

    private static final Bitmap[] CITY_BMP = new Bitmap[9];

    private CityKit() {
    }

    /** solidTheme 档 -> 州序 (0..8); 非九州档 = -1 */
    public static int cityOf(int solidTheme) {
        int i = solidTheme - 8;
        return (i >= 0 && i < 9) ? i : -1;
    }

    /** 州名 (越界回落 "冀") */
    public static String nameOf(int city) {
        return (city >= 0 && city < 9) ? CITY_NAMES[city] : CITY_NAMES[0];
    }

    /** 州色板 (越界回落冀) */
    public static int[] paletteOf(int city) {
        return PAL[(city >= 0 && city < 9) ? city : 0];
    }

    /** 地形位图 (按州懒建常驻; 失败 = null 走纯色盘底) */
    public static Bitmap bitmap(Context c, int city) {
        if (city < 0 || city >= 9) {
            return null;
        }
        Bitmap hit = CITY_BMP[city];
        if (hit != null && !hit.isRecycled()) {
            return hit;
        }
        try {
            Bitmap b = buildTerrain(city);
            CITY_BMP[city] = b;
            return b;
        } catch (Throwable t) {
            return null;
        }
    }

    /** 方块角色 (沿带按序轮换: 城池 -> 关隘 -> 山地) */
    public static int roleOf(int blockIndex) {
        return ((blockIndex % 3) + 3) % 3;
    }

    /** 城主题下盘底主色 (深化页色, 供带/标取色) */
    public static int bandColor(int pageColor) {
        return Palette.deepen(pageColor, 0.55f, 0.62f);
    }

    // ================= 地形图生成 (山川 / 湖泊 / 城隘, 九州各自成貌) =================

    /** 各州盘缠布局参数: {turns, blockScale} (v30: 切州后方块/线段布局随之变) */
    private static final float[][] COIL = {
            {1.7f, 1.05f}, {2.0f, 1.00f}, {2.5f, 0.94f}, {1.6f, 1.06f},
            {2.3f, 0.96f}, {2.1f, 1.00f}, {1.8f, 1.04f}, {2.7f, 0.90f},
            {2.2f, 1.00f},
    };

    /** 州序 -> 盘缠圈数 (非九州 = 2.2 默认) */
    public static float coilTurns(int city) {
        return (city >= 0 && city < 9) ? COIL[city][0] : 2.2f;
    }

    /** 州序 -> 方块尺寸系数 (非九州 = 1) */
    public static float blockScale(int city) {
        return (city >= 0 && city < 9) ? COIL[city][1] : 1f;
    }

    /**
     * 程序化地形图 (512px, 确定性): 九州各自成貌 —— 冀 北原河道 /
     * 兖 河网 / 青 岱岳孤峰 / 徐 湖泽 / 扬 水乡渠网 / 荆 云梦山水 /
     * 豫 河洛阶原 / 梁 深山峡谷 / 雍 黄土高原; 皆山川湖泊城隘, 别无他物。
     */
    private static Bitmap buildTerrain(int city) {
        final int S = 512;
        Bitmap b = Bitmap.createBitmap(S, S, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(b);
        Paint pt = new Paint(Paint.ANTI_ALIAS_FLAG);
        int[] pal = paletteOf(city);
        java.util.Random rnd = new java.util.Random(4100 + city * 13);

        // 天: 竖向渐变 (天顶 -> 天际, 留出地平线)
        pt.setShader(new LinearGradient(0, 0, 0, S * 0.74f, pal[0], pal[1],
                Shader.TileMode.CLAMP));
        cv.drawRect(0, 0, S, S, pt);
        pt.setShader(null);
        pt.setStyle(Paint.Style.FILL);

        switch (city) {
            case 0:                                  // 冀: 北原 + 大河横贯
                ridge(cv, pt, pal[2], S * 0.38f, S * 0.055f, rnd, 18);
                ridge(cv, pt, pal[3], S * 0.47f, S * 0.075f, rnd, 16);
                river(cv, pt, pal[5], S * 0.55f, S * 0.62f, S * 0.048f,
                        rnd, 3);
                lake(cv, pt, pal[5], S * 0.78f, S * 0.74f, S * 0.16f,
                        S * 0.10f, rnd);
                plain(cv, pt, pal[4], S * 0.80f, S * 0.035f, rnd);
                break;
            case 1:                                  // 兖: 河网三川归流
                ridge(cv, pt, pal[2], S * 0.40f, S * 0.06f, rnd, 18);
                ridge(cv, pt, pal[3], S * 0.50f, S * 0.08f, rnd, 14);
                river(cv, pt, pal[5], S * 0.24f, S * 0.78f, S * 0.038f,
                        rnd, 4);
                river(cv, pt, pal[5], S * 0.50f, S * 0.80f, S * 0.034f,
                        rnd, 3);
                river(cv, pt, pal[5], S * 0.76f, S * 0.74f, S * 0.036f,
                        rnd, 4);
                lake(cv, pt, pal[5], S * 0.50f, S * 0.68f, S * 0.20f,
                        S * 0.11f, rnd);
                plain(cv, pt, pal[4], S * 0.86f, S * 0.04f, rnd);
                break;
            case 2:                                  // 青: 岱岳孤峰
                ridge(cv, pt, pal[2], S * 0.42f, S * 0.07f, rnd, 20);
                peak(cv, pt, pal[3], S * 0.50f, S * 0.17f, S * 0.62f, rnd);
                ridge(cv, pt, pal[4], S * 0.62f, S * 0.05f, rnd, 16);
                lake(cv, pt, pal[5], S * 0.80f, S * 0.66f, S * 0.14f,
                        S * 0.09f, rnd);
                river(cv, pt, pal[5], S * 0.30f, S * 0.82f, S * 0.030f,
                        rnd, 2);
                break;
            case 3:                                  // 徐: 大泽环丘
                ridge(cv, pt, pal[2], S * 0.36f, S * 0.055f, rnd, 20);
                ridge(cv, pt, pal[3], S * 0.45f, S * 0.075f, rnd, 16);
                river(cv, pt, pal[5], S * 0.36f, S * 0.60f, S * 0.034f,
                        rnd, 3);
                river(cv, pt, pal[5], S * 0.70f, S * 0.58f, S * 0.034f,
                        rnd, 3);
                lake(cv, pt, pal[5], S * 0.50f, S * 0.66f, S * 0.30f,
                        S * 0.15f, rnd);
                ridge(cv, pt, pal[4], S * 0.86f, S * 0.045f, rnd, 14);
                break;
            case 4:                                  // 扬: 水乡渠网
                ridge(cv, pt, pal[2], S * 0.40f, S * 0.04f, rnd, 22);
                ridge(cv, pt, pal[3], S * 0.50f, S * 0.05f, rnd, 18);
                river(cv, pt, pal[5], S * 0.30f, S * 0.86f, S * 0.040f,
                        rnd, 2);
                river(cv, pt, pal[5], S * 0.72f, S * 0.88f, S * 0.040f,
                        rnd, 2);
                // 两条横向水渠 (东西向)
                river(cv, pt, pal[5], S * 0.86f, S * 0.90f, S * 0.034f,
                        rnd, 2, true);
                river(cv, pt, pal[5], S * 0.70f, S * 0.74f, S * 0.030f,
                        rnd, 2, true);
                plain(cv, pt, pal[4], S * 0.88f, S * 0.03f, rnd);
                break;
            case 5:                                  // 荆: 云梦山水
                ridge(cv, pt, pal[2], S * 0.34f, S * 0.10f, rnd, 14);
                ridge(cv, pt, pal[3], S * 0.44f, S * 0.13f, rnd, 12);
                river(cv, pt, pal[5], S * 0.42f, S * 0.86f, S * 0.052f,
                        rnd, 3);
                lake(cv, pt, pal[5], S * 0.24f, S * 0.72f, S * 0.18f,
                        S * 0.12f, rnd);
                ridge(cv, pt, pal[4], S * 0.82f, S * 0.06f, rnd, 12);
                break;
            case 6:                                  // 豫: 河洛阶原
                ridge(cv, pt, pal[2], S * 0.36f, S * 0.05f, rnd, 20);
                terraces(cv, pt, pal[3], pal[4], rnd, S);
                river(cv, pt, pal[5], S * 0.52f, S * 0.64f, S * 0.045f,
                        rnd, 4);
                plain(cv, pt, pal[4], S * 0.84f, S * 0.03f, rnd);
                break;
            case 7:                                  // 梁: 深山峡谷
                ridge(cv, pt, pal[2], S * 0.34f, S * 0.15f, rnd, 10);
                ridge(cv, pt, pal[3], S * 0.46f, S * 0.17f, rnd, 9);
                ridge(cv, pt, pal[4], S * 0.62f, S * 0.13f, rnd, 10);
                river(cv, pt, pal[5], S * 0.86f, S * 0.94f, S * 0.036f,
                        rnd, 2);
                mist(cv, pt, S * 0.40f);
                mist(cv, pt, S * 0.60f);
                break;
            default:                                 // 雍: 黄土高原 + 峡谷
                terraces(cv, pt, pal[2], pal[3], rnd, S);
                river(cv, pt, pal[5], S * 0.50f, S * 0.90f, S * 0.048f,
                        rnd, 2);
                ridge(cv, pt, pal[4], S * 0.84f, S * 0.05f, rnd, 14);
                break;
        }

        // 淡霭两条 (大气层次; 梁/雍 更浓)
        pt.setStyle(Paint.Style.FILL);
        int mistA = (city == 7 || city == 8) ? 0x1AFFFFFF : 0x0DFFFFFF;
        pt.setColor(mistA);
        cv.drawRect(0, S * 0.475f, S, S * 0.515f, pt);
        cv.drawRect(0, S * 0.665f, S, S * 0.695f, pt);
        return b;
    }

    /** 山脊剪影 (基线 baseY, 振幅 amp, n 峰; 填到画面底) */
    private static void ridge(Canvas cv, Paint pt, int color, float baseY,
                              float amp, java.util.Random rnd, int n) {
        Path p = new Path();
        p.moveTo(0, 512);
        p.lineTo(0, baseY);
        float step = 512f / n;
        for (int i = 0; i <= n; i++) {
            float x = i * step;
            float k = (i % 2 == 0) ? 0.55f + rnd.nextFloat() * 0.45f
                    : 0.18f + rnd.nextFloat() * 0.30f;
            float y = baseY - amp * k;
            float px = x - step * 0.5f;
            p.quadTo(px, y + amp * 0.10f, x, y);
        }
        p.lineTo(512, baseY);
        p.lineTo(512, 512);
        p.close();
        pt.setStyle(Paint.Style.FILL);
        pt.setColor(color);
        cv.drawPath(p, pt);
    }

    /** 孤峰 (中轴主峰: 大三角 + 两肩小峰) */
    private static void peak(Canvas cv, Paint pt, int color, float apexX,
                             float apexY, float baseW, java.util.Random rnd) {
        pt.setStyle(Paint.Style.FILL);
        pt.setColor(color);
        Path p = new Path();
        p.moveTo(apexX - baseW / 2f, 512);
        p.quadTo(apexX - baseW * 0.22f, apexY + 512 * 0.30f, apexX, apexY);
        p.quadTo(apexX + baseW * 0.22f, apexY + 512 * 0.30f,
                apexX + baseW / 2f, 512);
        p.close();
        cv.drawPath(p, pt);
        int sh = Palette.lighten(color, 0.10f) | 0xFF000000;
        Path side = new Path();
        side.moveTo(apexX, apexY);
        side.quadTo(apexX + baseW * 0.10f, apexY + 512 * 0.30f,
                apexX + baseW * 0.16f, 512);
        side.lineTo(apexX + baseW / 2f, 512);
        side.quadTo(apexX + baseW * 0.22f, apexY + 512 * 0.30f, apexX, apexY);
        side.close();
        pt.setColor(sh);
        cv.drawPath(side, pt);
    }

    /** 平原带 (低平起伏, 填到底) */
    private static void plain(Canvas cv, Paint pt, int color, float baseY,
                              float amp, java.util.Random rnd) {
        ridge(cv, pt, color, baseY, amp, rnd, 22);
    }

    /** 河道 (起 y0 至 y1 的弯流; horizontal = 东西向) */
    private static void river(Canvas cv, Paint pt, int color, float y0,
                              float y1, float w, java.util.Random rnd,
                              int bends) {
        river(cv, pt, color, y0, y1, w, rnd, bends, false);
    }

    private static void river(Canvas cv, Paint pt, int color, float y0,
                              float y1, float w, java.util.Random rnd,
                              int bends, boolean horizontal) {
        Path p = new Path();
        if (horizontal) {
            float x0 = 0;
            float x1 = 512;
            p.moveTo(x0, y0);
            float step = (x1 - x0) / Math.max(1, bends);
            for (int i = 1; i <= bends; i++) {
                float mx = x0 + step * (i - 0.5f);
                float my = y0 + (y1 - y0) * (0.35f + 0.3f
                        * ((i % 2 == 0) ? 1 : -1)) + (rnd.nextFloat() - 0.5f)
                        * 20f;
                p.quadTo(mx, Math.max(30f, Math.min(482f, my)),
                        x0 + step * i, y0 + (y1 - y0) * i
                        / (float) Math.max(1, bends));
            }
        } else {
            p.moveTo(512 * 0.5f, y0);
            float step = (y1 - y0) / Math.max(1, bends);
            for (int i = 1; i <= bends; i++) {
                float my = y0 + step * (i - 0.5f);
                float mx = 512 * (0.5f + 0.24f
                        * ((i % 2 == 0) ? 1 : -1)) + (rnd.nextFloat() - 0.5f)
                        * 30f;
                p.quadTo(Math.max(30f, Math.min(482f, mx)), my,
                        512 * (0.5f + 0.10f * ((i % 2 == 0) ? -1 : 1)),
                        y0 + step * i);
            }
        }
        pt.setStyle(Paint.Style.STROKE);
        pt.setStrokeCap(Paint.Cap.ROUND);
        pt.setStrokeWidth(w);
        pt.setColor(color);
        cv.drawPath(p, pt);
        // 水纹 (同族浅色细线)
        pt.setStrokeWidth(Math.max(1.5f, w * 0.10f));
        pt.setColor(0x2EFFFFFF);
        cv.drawPath(p, pt);
        pt.setStyle(Paint.Style.FILL);
        pt.setStrokeCap(Paint.Cap.BUTT);
        pt.setStrokeWidth(1f);
    }

    /** 湖面 (有机椭圆 + 水纹) */
    private static void lake(Canvas cv, Paint pt, int color, float cx,
                             float cy, float rx, float ry,
                             java.util.Random rnd) {
        pt.setStyle(Paint.Style.FILL);
        pt.setColor(color);
        cv.drawOval(new RectF(cx - rx, cy - ry, cx + rx, cy + ry), pt);
        pt.setStyle(Paint.Style.STROKE);
        pt.setStrokeWidth(Math.max(1.5f, rx * 0.02f));
        pt.setColor(0x2EFFFFFF);
        for (int i = 0; i < 3; i++) {
            float wy = cy - ry * 0.34f + i * ry * 0.34f;
            float wl = rx * (1.1f - i * 0.22f);
            cv.drawLine(cx - wl * 0.5f, wy, cx + wl * 0.5f, wy, pt);
        }
        pt.setStyle(Paint.Style.FILL);
        pt.setStrokeWidth(1f);
    }

    /** 阶原 (黄土梯层 / 水平阶地) */
    private static void terraces(Canvas cv, Paint pt, int cFar, int cNear,
                                 java.util.Random rnd, int S) {
        int[] cols = {cFar, Palette.lighten(cFar, 0.08f) | 0xFF000000,
                cNear, Palette.lighten(cNear, 0.06f) | 0xFF000000};
        float y = S * 0.30f;
        for (int i = 0; i < 4; i++) {
            float nextY = S * (0.44f + i * 0.115f);
            Path p = new Path();
            p.moveTo(0, y);
            float step = S / 8f;
            for (int k = 0; k <= 8; k++) {
                float x = k * step;
                float yy = y - S * 0.012f * ((k % 2 == 0) ? 1f : -0.6f)
                        + (rnd.nextFloat() - 0.5f) * 6f;
                p.quadTo(x - step * 0.5f, yy, x, y + (nextY - y) * 0.08f);
            }
            p.lineTo(S, nextY);
            p.lineTo(S, S);
            p.lineTo(0, S);
            p.close();
            pt.setStyle(Paint.Style.FILL);
            pt.setColor(cols[i % cols.length]);
            cv.drawPath(p, pt);
            // 崖缘线 (阶地坎)
            pt.setStyle(Paint.Style.STROKE);
            pt.setStrokeWidth(Math.max(2f, S * 0.006f));
            pt.setColor(Palette.deepen(cols[i % cols.length], 0.72f, 0.80f)
                    | 0xFF000000);
            p.reset();
            p.moveTo(0, nextY);
            p.lineTo(S, nextY);
            cv.drawPath(p, pt);
            pt.setStyle(Paint.Style.FILL);
            pt.setStrokeWidth(1f);
            y = nextY;
        }
    }

    /** 淡霭带 (山腰层雾) */
    private static void mist(Canvas cv, Paint pt, float y) {
        pt.setStyle(Paint.Style.FILL);
        pt.setColor(0x14FFFFFF);
        cv.drawRect(0, y, 512, y + 512 * 0.05f, pt);
        pt.setStyle(Paint.Style.FILL);
    }

    // ================= 盘底 (裁圆地形 + 压暗垫层 + 分界缩放) =================

    /**
     * 九州盘底: 圆内绘地形图 (短边 cover 居中) + 页色压暗垫层 (保图标可读)
     * + 内圈色罩; 返回 false = 位图缺失 (调用方回落纯色盘底)。
     * v34: 背景无关隘 (关隘只作图标外景 —— 盘缠带中点路标 + 方块形)。
     */
    public static boolean drawDisk(Context c, Canvas cv, Paint p, float cx,
                                   float cy, float ro, int city, int pageColor,
                                   int rightColor, float innerPct) {
        return drawDisk(c, cv, p, cx, cy, ro, city, pageColor, rightColor,
                innerPct, 1f, 0f, 0.5f, 0f);
    }

    /**
     * 九州盘底 (v34 分界): zoom > 1 时按 比例尺 放大地形 —— 取景中心 =
     * 框取方向 半径 anchorR 处, 放大后平移收拢, 圆内恒不露底。
     * dirDeg = 框取方向在画布上的方向角 (度); anchorR = 锚点半径占比
     * (八方位 0.5, 中 0 = 盘心)。
     * v36 刻尺远近: tiltDeg > 0 时以相机 rotateX 把底图压成俯视斜面
     * (上端远端收缩, 下端近端放大), 绘制域上下扩展保证倾斜后圆内不露底;
     * 压暗垫层/内圈色罩不随倾斜 (平面覆盖层, 保图标可读)。
     */
    public static boolean drawDisk(Context c, Canvas cv, Paint p, float cx,
                                   float cy, float ro, int city, int pageColor,
                                   int rightColor, float innerPct,
                                   float zoom, float dirDeg, float anchorR,
                                   float tiltDeg) {
        Bitmap bmp = bitmap(c, city);
        if (bmp == null || bmp.isRecycled()) {
            return false;
        }
        int save = cv.save();
        Path clip = new Path();
        clip.addCircle(cx, cy, ro, Path.Direction.CW);
        cv.clipPath(clip);
        // 地形 cover 居中
        float bw = bmp.getWidth();
        float bh = bmp.getHeight();
        float sc = Math.max(2f * ro / bw, 2f * ro / bh);
        float dw = bw * sc;
        float dh = bh * sc;
        RectF dst = new RectF(cx - dw / 2f, cy - dh / 2f,
                cx + dw / 2f, cy + dh / 2f);
        float zm = Math.max(1f, Math.min(6f, zoom));
        float tilt = Math.max(0f, Math.min(60f, tiltDeg));
        if (zm > 1.001f) {
            // 取景中心: 框取方向 半径 anchorR 处, 该点在放大前后不动
            double rad = Math.toRadians(dirDeg);
            float ar = Math.max(0f, Math.min(0.95f, anchorR));
            float px = cx + (float) Math.cos(rad) * ro * ar;
            float py = cy + (float) Math.sin(rad) * ro * ar;
            float zl = px - (px - dst.left) * zm;
            float zt = py - (py - dst.top) * zm;
            float zw = dw * zm;
            float zh = dh * zm;
            // 收拢平移: 位图恒覆盖圆内 (不露底)
            if (zl > cx - ro) {
                zl = cx - ro;
            }
            if (zt > cy - ro) {
                zt = cy - ro;
            }
            if (zl + zw < cx + ro) {
                zl = cx + ro - zw;
            }
            if (zt + zh < cy + ro) {
                zt = cy + ro - zh;
            }
            dst.set(zl, zt, zl + zw, zt + zh);
        }
        if (tilt > 0.01f) {
            // 倾斜覆盖精确补偿 (v36): 按相机透视公式反解绘制域, 令斜面
            // 投影后恒覆盖圆内 —— 上端目标 y = cy - ro*d/(cos*d - ro*sin),
            // 下端目标 y = cy + ro*d/(cos*d + ro*sin), 左右按近端放大率扩展
            double tr = Math.toRadians(tilt);
            double sinT = Math.sin(tr);
            double cosT = Math.cos(tr);
            float dcam = Math.max(1f, ro) * 3.2f;
            float denT = (float) (cosT * dcam - ro * sinT);
            float denB = (float) (cosT * dcam + ro * sinT);
            float extT = denT > 0.01f
                    ? Math.max(0f, dst.top
                            - (cy - ro * dcam / denT)) : dh;
            float extB = denB > 0.01f
                    ? Math.max(0f, cy + ro * dcam / denB
                            - dst.bottom) : dh;
            float sNear = (float) (dcam / (dcam - ro * sinT));
            float extS = Math.max(0f, dw * (sNear - 1f) * 0.55f);
            dst.set(dst.left - extS, dst.top - extT,
                    dst.right + extS, dst.bottom + extB);
        }
        Paint bp = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        if (tilt > 0.01f) {
            // v36 俯视斜面: 相机绕 X 轴旋转 (负角 = 上端远端收缩/下端近端
            // 放大, 即从平面上方俯视的透视); 相机距离随盘径缩放, 保持
            // 大小盘一致的透视强度
            android.graphics.Camera cam = new android.graphics.Camera();
            cam.setLocation(0f, 0f, -Math.max(1f, ro) * 3.2f);
            cam.save();
            cam.rotateX(-tilt);
            android.graphics.Matrix pm = new android.graphics.Matrix();
            cam.getMatrix(pm);
            cam.restore();
            pm.preTranslate(-cx, -cy);
            pm.postTranslate(cx, cy);
            int save2 = cv.save();
            cv.concat(pm);
            cv.drawBitmap(bmp, null, dst, bp);
            cv.restoreToCount(save2);
        } else {
            cv.drawBitmap(bmp, null, dst, bp);
        }
        // 压暗垫层: 页色薄罩 + 外缘晕影 (边缘暗、中心透)
        p.setStyle(Paint.Style.FILL);
        p.setColor((pageColor & 0x00FFFFFF) | 0x3C000000);
        cv.drawRect(cx - ro, cy - ro, cx + ro, cy + ro, p);
        android.graphics.RadialGradient rg =
                new android.graphics.RadialGradient(cx, cy, ro,
                        new int[]{0x00000000, 0x00000000, 0x5E000000},
                        new float[]{0f, 0.62f, 1f},
                        android.graphics.Shader.TileMode.CLAMP);
        p.setShader(rg);
        cv.drawRect(cx - ro, cy - ro, cx + ro, cy + ro, p);
        p.setShader(null);
        // 内圈色罩 (与纯色盘底同义: 右区色薄罩)
        p.setColor((rightColor & 0x00FFFFFF) | 0x22000000);
        cv.drawCircle(cx, cy, ro * Math.max(0.1f, Math.min(0.95f, innerPct)), p);
        cv.restoreToCount(save);
        return true;
    }

    // ================= 自设图片盘底 (v31) =================

    private static Bitmap userBmp;
    private static String userBmpKey = "";

    /** 载入自设底图图片 (宽边采样 <= 1440; 失败 = null) */
    public static Bitmap userBitmap(String path) {
        try {
            if (path == null || path.length() == 0) {
                return null;
            }
            if (path.equals(userBmpKey) && userBmp != null
                    && !userBmp.isRecycled()) {
                return userBmp;
            }
            android.graphics.BitmapFactory.Options o =
                    new android.graphics.BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            android.graphics.BitmapFactory.decodeFile(path, o);
            int sample = 1;
            while (o.outWidth / sample > 1440) {
                sample *= 2;
            }
            o.inJustDecodeBounds = false;
            o.inSampleSize = sample;
            Bitmap b = android.graphics.BitmapFactory.decodeFile(path, o);
            if (b != null) {
                userBmpKey = path;
                userBmp = b;
            }
            return b;
        } catch (Throwable t) {
            return null;
        }
    }

    /**
     * 自设图片盘底 (v31): 圆内绘用户导入图片 (cover 居中) + 页色压暗垫层
     * (保图标可读) + 内圈色罩; 图片缺失返回 false (调用方回落纯色盘底)。
     */
    public static boolean drawUserDisk(Context c, Canvas cv, Paint p, float cx,
                                       float cy, float ro, String imgPath,
                                       int pageColor, int rightColor,
                                       float innerPct) {
        Bitmap bmp = userBitmap(imgPath);
        if (bmp == null || bmp.isRecycled()) {
            return false;
        }
        int save = cv.save();
        Path clip = new Path();
        clip.addCircle(cx, cy, ro, Path.Direction.CW);
        cv.clipPath(clip);
        float bw = bmp.getWidth();
        float bh = bmp.getHeight();
        float sc = Math.max(2f * ro / bw, 2f * ro / bh);
        float dw = bw * sc;
        float dh = bh * sc;
        RectF dst = new RectF(cx - dw / 2f, cy - dh / 2f,
                cx + dw / 2f, cy + dh / 2f);
        Paint bp = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        cv.drawBitmap(bmp, null, dst, bp);
        // 压暗垫层: 页色薄罩 + 外缘晕影 (边缘暗、中心透)
        p.setStyle(Paint.Style.FILL);
        p.setColor((pageColor & 0x00FFFFFF) | 0x3C000000);
        cv.drawRect(cx - ro, cy - ro, cx + ro, cy + ro, p);
        android.graphics.RadialGradient rg =
                new android.graphics.RadialGradient(cx, cy, ro,
                        new int[]{0x00000000, 0x00000000, 0x5E000000},
                        new float[]{0f, 0.62f, 1f},
                        android.graphics.Shader.TileMode.CLAMP);
        p.setShader(rg);
        cv.drawRect(cx - ro, cy - ro, cx + ro, cy + ro, p);
        p.setShader(null);
        // 内圈色罩 (与纯色盘底同义: 右区色薄罩)
        p.setColor((rightColor & 0x00FFFFFF) | 0x22000000);
        cv.drawCircle(cx, cy, ro * Math.max(0.1f, Math.min(0.95f, innerPct)), p);
        cv.restoreToCount(save);
        return true;
    }

    // ================= 关隘/山地/城池 形状方块 =================

    /** 方块轮廓 (左上原点, 边长 s; role = 城池/关隘/山地) */
    public static void blockPath(Path out, float s, int role) {
        out.reset();
        float n = s * 0.16f;                       // 垛/脊粒度
        if (role == ROLE_CITY) {
            // 城池: 矩形城垣 + 顶部三垛口 (凹口在下沿之间)
            float top = s * 0.12f;
            out.moveTo(0, s);
            out.lineTo(0, top + n);
            out.lineTo(n * 0.9f, top + n);
            out.lineTo(n * 0.9f, top);
            out.lineTo(n * 2.1f, top);
            out.lineTo(n * 2.1f, top + n);
            out.lineTo(n * 3.9f, top + n);
            out.lineTo(n * 3.9f, top);
            out.lineTo(n * 5.1f, top);
            out.lineTo(n * 5.1f, top + n);
            out.lineTo(s, top + n);
            out.lineTo(s, s);
            out.close();
            return;
        }
        if (role == ROLE_GATE) {
            // 关隘: 关楼方块, 底部正中拱形门洞 (even-odd 抠空)
            out.addRoundRect(new RectF(0, 0, s, s),
                    s * 0.14f, s * 0.14f, Path.Direction.CW);
            float aw = s * 0.30f;
            float ah = s * 0.42f;
            float ax0 = s / 2f - aw / 2f;
            Path arch = new Path();
            arch.moveTo(ax0, s);
            arch.lineTo(ax0, s * 0.66f);
            arch.quadTo(s / 2f, s * (0.66f - ah) * 0.92f,
                    ax0 + aw, s * 0.66f);
            arch.lineTo(ax0 + aw, s);
            arch.close();
            out.op(out, arch, Path.Op.DIFFERENCE);
            return;
        }
        // 山地: 方底 + 山脊顶 (双峰一谷)
        float base = s * 0.30f;
        out.moveTo(0, s);
        out.lineTo(0, base + n * 0.6f);
        out.lineTo(s * 0.20f, base - n * 0.7f);
        out.lineTo(s * 0.40f, base + n * 0.9f);
        out.lineTo(s * 0.56f, base - n * 1.3f);
        out.lineTo(s * 0.74f, base + n * 0.7f);
        out.lineTo(s * 0.90f, base - n * 0.4f);
        out.lineTo(s, base + n * 0.5f);
        out.lineTo(s, s);
        out.close();
    }

    /** 方块 + 图标 + 序号位 (九州主题专用; 与 WheelPanel.drawSquare 同布局) */
    public static void drawBlock(Canvas c, Paint p, float x, float y,
                                 float block, int role, Drawable icon,
                                 int plate, boolean cur) {
        drawBlock(c, p, x, y, block, role, icon, plate, cur, 1f);
    }

    /**
     * 方块 + 图标 (v34 重载): fgScale = 比例属·前景 占比 (0.4..1.3) ——
     * 图标以形心为中心按占比缩放 (1.0 = 原观感, v35 图标占方块 84%)。
     */
    public static void drawBlock(Canvas c, Paint p, float x, float y,
                                 float block, int role, Drawable icon,
                                 int plate, boolean cur, float fgScale) {
        Path bp = new Path();
        blockPath(bp, block, role);
        int save = c.save();
        c.translate(x - block / 2f, y - block / 2f);
        p.setStyle(Paint.Style.FILL);
        p.setColor(cur ? 0xFFFFFFFF : 0xE6F4F7FA);
        c.drawPath(bp, p);
        c.restoreToCount(save);
        if (icon != null) {
            // v37: 轮盘屏幕图标至少扩大三倍 (0.42 -> 1.26) —— 九州档
            // 城池/关隘方块保留地形标尺寸, 图标以形心按 3 倍占比绘出
            float s = Math.max(0.4f, Math.min(1.3f, fgScale));
            float half = block * 1.26f * s;
            icon.setBounds((int) (x - half), (int) (y - half),
                    (int) (x + half), (int) (y + half));
            icon.draw(c);
        }
    }

    // ================= 古道分布路径 (粗带 + 路标) =================

    /**
     * 九州分布路径: 盘缠带两道底描 (同旧观感) + 古道虚线 + 相邻方块中点
     * 落 关隘/山地/城池 小形标 (段序轮换)。route = 已连好的带 Path。
     */
    public static void drawRoute(Canvas c, Paint p, Path route,
                                 float[] pts, float block, int pageColor,
                                 int city) {
        // 两道底描 (宽淡 + 窄深, 与旧盘缠带同式)
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeJoin(Paint.Join.ROUND);
        p.setColor((pageColor & 0x00FFFFFF) | 0x66000000);
        p.setStrokeWidth(block * 0.62f);
        c.drawPath(route, p);
        int deep = bandColor(pageColor);
        p.setColor(deep);
        p.setStrokeWidth(block * 0.40f);
        c.drawPath(route, p);
        // 古道虚线 (浅色, 走带中心)
        p.setStrokeCap(Paint.Cap.ROUND);
        android.graphics.DashPathEffect de = new android.graphics.DashPathEffect(
                new float[]{block * 0.34f, block * 0.42f}, 0);
        p.setPathEffect(de);
        p.setColor(0x66FFFFFF);
        p.setStrokeWidth(block * 0.10f);
        c.drawPath(route, p);
        p.setPathEffect(null);
        p.setStrokeCap(Paint.Cap.BUTT);
        // 中点路标: 相邻方块 (含带首中心) 之间, 段序轮换 关隘/山地/城池
        if (pts == null || pts.length < 4) {
            return;
        }
        float m = block * 0.24f;
        Path mk = new Path();
        int seg = 1;                            // 段 0 = 中心->首块, 路标从 关隘 起
        for (int i = 1; i < pts.length / 2; i++) {
            float x0 = pts[i * 2 - 2];
            float y0 = pts[i * 2 - 1];
            float x1 = pts[i * 2];
            float y1 = pts[i * 2 + 1];
            float mx = (x0 + x1) / 2f;
            float my = (y0 + y1) / 2f;
            int role = seg % 3;
            seg++;
            markerPath(mk, m, role);
            int save = c.save();
            c.translate(mx, my);
            p.setStyle(Paint.Style.FILL);
            p.setColor(0xB3FFFFFF);
            c.drawPath(mk, p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(Math.max(1f, m * 0.10f));
            p.setColor(deep);
            c.drawPath(mk, p);
            c.restoreToCount(save);
        }
    }

    /** 路标小形 (中心原点, 外接 s): 城池垛顶 / 关隘拱门 / 山地双峰 */
    private static void markerPath(Path out, float s, int role) {
        out.reset();
        float h = s / 2f;
        if (role == ROLE_CITY) {
            // 城池: 垛口墙 (三齿)
            out.moveTo(-h, h);
            out.lineTo(-h, -h * 0.1f);
            out.lineTo(-h * 0.5f, -h * 0.1f);
            out.lineTo(-h * 0.5f, -h);
            out.lineTo(-h * 0.05f, -h);
            out.lineTo(-h * 0.05f, -h * 0.1f);
            out.lineTo(h * 0.05f, -h * 0.1f);
            out.lineTo(h * 0.05f, -h);
            out.lineTo(h * 0.5f, -h);
            out.lineTo(h * 0.5f, -h * 0.1f);
            out.lineTo(h, -h * 0.1f);
            out.lineTo(h, h);
            out.close();
            return;
        }
        if (role == ROLE_GATE) {
            // 关隘: 方框 + 拱门洞 (even-odd)
            out.addRoundRect(new RectF(-h, -h * 0.8f, h, h),
                    h * 0.22f, h * 0.22f, Path.Direction.CW);
            Path arch = new Path();
            float aw = h * 0.62f;
            arch.moveTo(-aw / 2f, h);
            arch.lineTo(-aw / 2f, h * 0.18f);
            arch.quadTo(0, -h * 0.34f, aw / 2f, h * 0.18f);
            arch.lineTo(aw / 2f, h);
            arch.close();
            out.op(out, arch, Path.Op.DIFFERENCE);
            return;
        }
        // 山地: 双峰
        out.moveTo(-h, h);
        out.lineTo(-h * 0.42f, -h * 0.30f);
        out.lineTo(0, h * 0.18f);
        out.lineTo(h * 0.44f, -h);
        out.lineTo(h, h * 0.06f);
        out.lineTo(h, h);
        out.close();
    }

    /** 清缓存 (内存紧张时由外层调) */
    public static void recycle() {
        for (int i = 0; i < 9; i++) {
            CITY_BMP[i] = null;
        }
    }

    // ================= 管道 (v42: 轮盘连接图标的线, 样式属·管道) =================

    /** 管道样式名 (v72: 原六式保留, 另增 藤蔓/溪流/山石/芦苇 四式
     *  自然风物; 竹子恢复 v71 原效果) */
    public static final String[] PIPE_NAMES = {
            "路径", "竹子", "铁轨", "链环", "珠链", "虚线",
            "藤蔓", "溪流", "山石", "芦苇"};
    public static final int PIPE_COUNT = PIPE_NAMES.length;

    // v43 管道本色 (各式专属色, 深浅底皆可辨):
    // 竹子 = 竹青系 (竿带/竿芯/竹节/两档竹叶)
    private static final int BAMBOO_TAIL = 0x596B9648;
    private static final int BAMBOO_BAND = 0xC25E8A3F;
    private static final int BAMBOO_NODE = 0xD93E5A2B;
    private static final int BAMBOO_LEAF = 0xC2568A44;
    private static final int BAMBOO_LEAF2 = 0xC23F6B33;
    // 铁轨 = 灰路基 / 深钢灰轨 / 褐木枕
    private static final int RAIL_BED = 0x528C929C;
    private static final int RAIL_STEEL = 0xD2535B66;
    private static final int RAIL_TIE = 0xD29A6F49;
    // 链环 = 灰轨迹 / 深灰环 / 浅灰高光环
    private static final int LINK_TAIL = 0x80949CA6;
    private static final int LINK_DARK = 0xD25D6673;
    private static final int LINK_LITE = 0xD2AAB4C0;
    // 珠链 = 极淡乳白轨迹 / 珠白 / 描边
    private static final int BEAD_TAIL = 0x33C9BFA8;
    private static final int BEAD_PEARL = 0xE6F2ECDC;
    private static final int BEAD_RIM = 0xD2A79C82;
    // v72 自然风物四式
    private static final int VINE_TAIL = 0x596B8E4E;
    private static final int VINE_CORE = 0xE06B8E4E;
    private static final int VINE_LEAF = 0xCC8FBF6A;
    private static final int STREAM_TAIL = 0x664A90D9;
    private static final int STREAM_CORE = 0xCC7FC4E8;
    private static final int STREAM_FOAM = 0xE6EAF7FF;
    private static final int ROCK_TAIL = 0x806E6A63;
    private static final int ROCK_CORE = 0xD08A8378;
    private static final int ROCK_MOSS = 0xB36B7F4A;
    private static final int REED_TAIL = 0x80A98B5B;
    private static final int REED_CORE = 0xE0C2A76B;
    private static final int REED_PLUME = 0xE6E8DCC0;

    /**
     * 连接图标的管道 (v42; v43 各式按本色绘制, 管道几何不变):
     * 0 路径 = 旧默认 (九州档 = 古道+路标; 其余 = 宽淡+窄深 双描带, 随页色);
     * 1 竹子 = 竹青色 竹竿 (宽淡+窄深) + 每段中点 竹节 + 竹叶 (两片狭叶,
     *         沿段向交替斜出, 不离带心太远);
     * 2 铁轨 = 灰路基 + 段两侧 钢轨 (深钢灰) + 中点 枕木 (褐木色);
     * 3 链环 = 灰轨迹带 + 深灰中线 + 每段中点 链扣 (深灰环 + 浅灰高光环);
     * 4 珠链 = 极淡乳白轨迹 + 每段中点 圆珠 (珠白 + 描边 + 高光);
     * 5 虚线 = 带中心 圆头点线 (随页色, 中性);
     * 各式装饰均以带心为基准, 不越出带宽一个方块的量级。
     * route = 已连好的带 Path; pts = 折线点序 (x0,y0,x1,y1,...)。
     */
    public static void drawPipe(Canvas c, Paint p, Path route, float[] pts,
                                float block, int pageColor, int city,
                                int style) {
        int deep = bandColor(pageColor);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeJoin(Paint.Join.ROUND);
        if (style <= 0) {
            // 路径 (旧默认)
            if (city >= 0) {
                drawRoute(c, p, route, pts, block, pageColor, city);
            } else {
                p.setColor((pageColor & 0x00FFFFFF) | 0x66000000);
                p.setStrokeWidth(block * 0.62f);
                c.drawPath(route, p);
                p.setColor(deep);
                p.setStrokeWidth(block * 0.40f);
                c.drawPath(route, p);
                p.setStrokeCap(Paint.Cap.BUTT);
            }
            return;
        }
        if (style == 5) {
            // 虚线: 带中心点线 (圆头, 随页色中性)
            p.setColor(deep);
            p.setStrokeWidth(Math.max(2f, block * 0.22f));
            p.setPathEffect(new android.graphics.DashPathEffect(
                    new float[]{block * 0.02f, block * 0.42f}, 0));
            c.drawPath(route, p);
            p.setPathEffect(null);
            p.setStrokeCap(Paint.Cap.BUTT);
            return;
        }
        // 路基 (v43 各式本色): 竹子 = 竹青; 铁轨 = 灰路基;
        // 链环 = 灰轨迹带 + 深灰中线 (v45: 补上可见路径); 珠链 = 极淡轨迹
        if (style == 1) {
            p.setColor(BAMBOO_TAIL);
            p.setStrokeWidth(block * 0.62f);
            c.drawPath(route, p);
            p.setColor(BAMBOO_BAND);
            p.setStrokeWidth(block * 0.34f);
            c.drawPath(route, p);
        } else if (style == 2) {
            p.setColor(RAIL_BED);
            p.setStrokeWidth(block * 0.62f);
            c.drawPath(route, p);
        } else if (style == 3 || style == 4) {
            p.setColor(style == 4 ? BEAD_TAIL : LINK_TAIL);
            p.setStrokeWidth(style == 3 ? block * 0.40f
                    : Math.max(2f, block * 0.14f));
            c.drawPath(route, p);
            if (style == 3) {
                p.setColor((LINK_DARK & 0x00FFFFFF) | 0x66000000);
                p.setStrokeWidth(Math.max(1.5f, block * 0.10f));
                c.drawPath(route, p);
            }
        } else if (style == 6) {
            // 藤蔓: 深绿宽带 + 亮绿细芯
            p.setColor(VINE_TAIL);
            p.setStrokeWidth(block * 0.58f);
            c.drawPath(route, p);
            p.setColor(VINE_CORE);
            p.setStrokeWidth(block * 0.20f);
            c.drawPath(route, p);
        } else if (style == 7) {
            // 溪流: 半透明水带 + 浅蓝水芯
            p.setColor(STREAM_TAIL);
            p.setStrokeWidth(block * 0.62f);
            c.drawPath(route, p);
            p.setColor(STREAM_CORE);
            p.setStrokeWidth(block * 0.32f);
            c.drawPath(route, p);
        } else if (style == 8) {
            // 山石: 灰褐石带 + 深石芯
            p.setColor(ROCK_TAIL);
            p.setStrokeWidth(block * 0.60f);
            c.drawPath(route, p);
            p.setColor(ROCK_CORE);
            p.setStrokeWidth(block * 0.24f);
            c.drawPath(route, p);
        } else if (style == 9) {
            // 芦苇: 淡褐草带 + 草芯
            p.setColor(REED_TAIL);
            p.setStrokeWidth(block * 0.50f);
            c.drawPath(route, p);
            p.setColor(REED_CORE);
            p.setStrokeWidth(block * 0.14f);
            c.drawPath(route, p);
        }
        p.setStrokeCap(Paint.Cap.BUTT);
        if (pts == null || pts.length < 4) {
            return;
        }
        int n = pts.length / 2;
        for (int i = 1; i < n; i++) {
            float x0 = pts[i * 2 - 2];
            float y0 = pts[i * 2 - 1];
            float x1 = pts[i * 2];
            float y1 = pts[i * 2 + 1];
            float mx = (x0 + x1) / 2f;
            float my = (y0 + y1) / 2f;
            float dx = x1 - x0;
            float dy = y1 - y0;
            float len = (float) Math.sqrt(dx * dx + dy * dy);
            if (len < 1e-3f) {
                continue;
            }
            float ux = dx / len;
            float uy = dy / len;
            float px = -uy;                     // 垂直方向
            float py = ux;
            if (style == 1) {
                // 竹子: 中点 竹节 (深竹青 短横) + 竹叶 (两片, 交替斜出)
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeCap(Paint.Cap.ROUND);
                p.setStrokeWidth(Math.max(2f, block * 0.20f));
                p.setColor(BAMBOO_NODE);
                float tl = block * 0.46f;
                c.drawLine(mx - px * tl, my - py * tl,
                        mx + px * tl, my + py * tl, p);
                p.setStrokeCap(Paint.Cap.BUTT);
                drawBambooLeaves(c, p, mx, my, ux, uy, px, py, block, i);
            } else if (style == 2) {
                // 铁轨: 段两侧 钢轨 (深钢灰) + 中点 枕木 (褐木)
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeCap(Paint.Cap.BUTT);
                p.setStrokeWidth(Math.max(1.5f, block * 0.10f));
                p.setColor(RAIL_STEEL);
                float gw = block * 0.26f;
                c.drawLine(x0 + px * gw, y0 + py * gw,
                        x1 + px * gw, y1 + py * gw, p);
                c.drawLine(x0 - px * gw, y0 - py * gw,
                        x1 - px * gw, y1 - py * gw, p);
                p.setStrokeCap(Paint.Cap.ROUND);
                p.setStrokeWidth(Math.max(1.5f, block * 0.12f));
                p.setColor(RAIL_TIE);
                float tl = block * 0.40f;
                c.drawLine(mx - px * tl, my - py * tl,
                        mx + px * tl, my + py * tl, p);
            } else if (style == 3) {
                // 链环: 中点 沿段向 长圆环 —— 深灰环 + 内侧浅灰高光环
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeCap(Paint.Cap.BUTT);
                p.setStrokeWidth(Math.max(1.5f, block * 0.13f));
                p.setColor(LINK_DARK);
                android.graphics.RectF rf = new android.graphics.RectF(
                        -block * 0.34f, -block * 0.18f,
                        block * 0.34f, block * 0.18f);
                int sv = c.save();
                c.translate(mx, my);
                c.rotate((float) Math.toDegrees(Math.atan2(dy, dx)));
                c.drawOval(rf, p);
                p.setStrokeWidth(Math.max(1f, block * 0.05f));
                p.setColor(LINK_LITE);
                android.graphics.RectF rf2 = new android.graphics.RectF(
                        -block * 0.26f, -block * 0.10f,
                        block * 0.26f, block * 0.10f);
                c.drawOval(rf2, p);
                c.restoreToCount(sv);
            } else if (style == 4) {
                // 珠链: 中点 圆珠 —— 珠白实心 + 描边 + 左上高光
                float br = Math.max(2.5f, block * 0.17f);
                p.setStyle(Paint.Style.FILL);
                p.setColor(BEAD_PEARL);
                c.drawCircle(mx, my, br, p);
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(Math.max(1f, block * 0.045f));
                p.setColor(BEAD_RIM);
                c.drawCircle(mx, my, br, p);
                p.setStyle(Paint.Style.FILL);
                p.setColor(0xB9FFFFFF);
                c.drawCircle(mx - br * 0.34f, my - br * 0.34f,
                        Math.max(1f, br * 0.30f), p);
            } else if (style == 6) {
                drawVineSeg(c, p, mx, my, ux, uy, px, py, block, i);
            } else if (style == 7) {
                drawStreamSeg(c, p, mx, my, ux, uy, px, py, block, i);
            } else if (style == 8) {
                drawRockSeg(c, p, mx, my, ux, uy, px, py, block, i);
            } else if (style == 9) {
                drawReedSeg(c, p, mx, my, ux, uy, px, py, block, i);
            }
        }
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.BUTT);
    }

    /** 藤蔓段饰 (v72): 中点一卷卷须 + 两片小叶 */
    private static void drawVineSeg(Canvas c, Paint p, float mx, float my,
                                    float ux, float uy, float px, float py,
                                    float block, int segIdx) {
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeWidth(Math.max(1f, block * 0.055f));
        p.setColor(VINE_CORE);
        float r = block * 0.20f;
        android.graphics.RectF rf = new android.graphics.RectF(
                mx - r, my - r, mx + r, my + r);
        c.drawArc(rf, segIdx % 2 == 0 ? 20f : 200f, 250f, false, p);
        p.setStyle(Paint.Style.FILL);
        p.setColor(VINE_LEAF);
        for (int k = 0; k < 2; k++) {
            float sgn = k == 0 ? 1f : -1f;
            float ox = mx + px * block * 0.18f * sgn;
            float oy = my + py * block * 0.18f * sgn;
            int sv = c.save();
            c.translate(ox, oy);
            c.rotate((float) Math.toDegrees(Math.atan2(uy, ux))
                    + (k == 0 ? 35f : -35f));
            c.drawOval(new android.graphics.RectF(-block * 0.16f,
                    -block * 0.065f, block * 0.16f, block * 0.065f), p);
            c.restoreToCount(sv);
        }
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.BUTT);
    }

    /** 溪流段饰 (v72): 三道白色微波 + 两点水花 */
    private static void drawStreamSeg(Canvas c, Paint p, float mx, float my,
                                      float ux, float uy, float px, float py,
                                      float block, int segIdx) {
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeWidth(Math.max(1f, block * 0.045f));
        p.setColor(STREAM_FOAM);
        float half = block * 0.34f;
        for (int k = -1; k <= 1; k++) {
            float ox = ux * block * 0.14f * k;
            float oy = uy * block * 0.14f * k;
            c.drawLine(mx + ox - px * half, my + oy - py * half,
                    mx + ox + px * half, my + oy + py * half, p);
        }
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xCCFFFFFF);
        c.drawCircle(mx + ux * block * 0.22f, my + uy * block * 0.22f,
                Math.max(1f, block * 0.035f), p);
        c.drawCircle(mx - ux * block * 0.22f, my - uy * block * 0.22f,
                Math.max(1f, block * 0.028f), p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.BUTT);
    }

    /** 山石段饰 (v72): 两块圆石 + 一点苔绿 */
    private static void drawRockSeg(Canvas c, Paint p, float mx, float my,
                                    float ux, float uy, float px, float py,
                                    float block, int segIdx) {
        p.setStyle(Paint.Style.FILL);
        for (int k = 0; k < 2; k++) {
            float sgn = k == 0 ? 1f : -1f;
            float ox = mx + px * block * 0.16f * sgn + ux * block * 0.08f * k;
            float oy = my + py * block * 0.16f * sgn + uy * block * 0.08f * k;
            float rw = block * (k == 0 ? 0.22f : 0.16f);
            float rh = block * (k == 0 ? 0.15f : 0.11f);
            p.setColor(k == 0 ? ROCK_CORE : ROCK_TAIL);
            c.drawOval(new android.graphics.RectF(ox - rw, oy - rh,
                    ox + rw, oy + rh), p);
        }
        p.setColor(ROCK_MOSS);
        c.drawCircle(mx - px * block * 0.10f, my - py * block * 0.10f,
                Math.max(1f, block * 0.035f), p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.BUTT);
    }

    /** 芦苇段饰 (v72): 三根斜出草茎 + 顶端絮点 */
    private static void drawReedSeg(Canvas c, Paint p, float mx, float my,
                                    float ux, float uy, float px, float py,
                                    float block, int segIdx) {
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeWidth(Math.max(1f, block * 0.035f));
        p.setColor(REED_CORE);
        for (int k = -1; k <= 1; k++) {
            float ox = ux * block * 0.10f * k;
            float oy = uy * block * 0.10f * k;
            float tx = mx + ox + px * block * 0.34f + ux * block * 0.10f * k;
            float ty = my + oy + py * block * 0.34f + uy * block * 0.10f * k;
            c.drawLine(mx + ox, my + oy, tx, ty, p);
            p.setStyle(Paint.Style.FILL);
            p.setColor(REED_PLUME);
            c.drawCircle(tx, ty, Math.max(1f, block * 0.045f), p);
            p.setStyle(Paint.Style.STROKE);
        }
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.BUTT);
    }

    /** 竹叶 (v43): 中点向两侧交替斜出的狭长叶 (Path, 竹青两档), 叶尖
     *  离带心最远约 0.58 方块, 不破坏管道几何 */
    private static void drawBambooLeaves(Canvas c, Paint p, float mx, float my,
                                         float ux, float uy, float px,
                                         float py, float block, int segIdx) {
        float ll = block * 0.52f;               // 叶长
        float lw = block * 0.15f;               // 叶宽
        for (int k = 0; k < 2; k++) {
            boolean side = (segIdx + k) % 2 == 0;
            float sgn = side ? 1f : -1f;
            float dirx = ux * sgn + px * (k == 0 ? 1f : 0.55f) * sgn;
            float diry = uy * sgn + py * (k == 0 ? 1f : 0.55f) * sgn;
            float dl = (float) Math.sqrt(dirx * dirx + diry * diry);
            if (dl < 1e-3f) {
                continue;
            }
            dirx /= dl;
            diry /= dl;
            float tipx = mx + dirx * ll;
            float tipy = my + diry * ll;
            float nx = -diry;
            float ny = dirx;
            Path leaf = new Path();
            leaf.moveTo(mx, my);
            leaf.quadTo(mx + dirx * ll * 0.45f + nx * lw,
                    my + diry * ll * 0.45f + ny * lw,
                    tipx, tipy);
            leaf.quadTo(mx + dirx * ll * 0.45f - nx * lw * 0.35f,
                    my + diry * ll * 0.45f - ny * lw * 0.35f,
                    mx, my);
            leaf.close();
            p.setStyle(Paint.Style.FILL);
            p.setColor(k == 0 ? BAMBOO_LEAF : BAMBOO_LEAF2);
            c.drawPath(leaf, p);
        }
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.BUTT);
    }
}
