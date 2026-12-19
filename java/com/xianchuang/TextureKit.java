package com.xianchuang;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;

/**
 * 纹路 (右区底纹 + 图标雕纹, 舷窗 十一式): 云雷纹 (方形回纹) /
 * 祥云纹 (双卷云) / 蟠螭纹 (互扣 S) / 环带纹 (横向波浪带) / 蒲纹 (卷叶点阵) /
 * 象纹 (卷鼻象首) / 蟠虺纹 (细密双螺旋) / 凤鸟纹 (冠+翅弧) /
 * 饕殄纹 (对称兽面) / 垂鳞纹 (叠鳞弧排) / 席纹 (人字编织席面)。
 * 笔路平铺, 极淡, 仅作隐约质感。
 */
public final class TextureKit {

    private TextureKit() {
    }

    /** 在 [x0, w] x [0, h] 区域平铺纹路单元 */
    public static void draw(Canvas c, float w, float h, float x0, int pattern,
                             int color, int alpha) {
        try {
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(Math.max(1.2f, w / 720f));
            p.setColor((color & 0x00FFFFFF) | (alpha << 24));
            float tile = Math.max(48f, w / 7.5f);
            int cols = (int) Math.ceil((w - x0) / tile) + 1;
            int rows = (int) Math.ceil(h / tile) + 1;
            for (int r = 0; r < rows; r++) {
                for (int col = 0; col < cols; col++) {
                    float x = x0 + col * tile;
                    float y = r * tile;
                    Path path = new Path();
                    unit(path, pattern, x, y, tile);
                    c.drawPath(path, p);
                }
            }
        } catch (Throwable t) {
            // 纹路失败不影响底图
        }
    }

    /** 单元纹路 (设定面板预览 / 底图平铺 / 图标雕纹 共用) */
    public static void unit(Path path, int pattern, float x, float y, float tile) {
        switch (pattern) {
            case 1:
                thunder(path, x, y, tile);
                break;
            case 2:
                cloud(path, x, y, tile);
                break;
            case 3:
                panChi(path, x, y, tile);
                break;
            case 4:
                ringBand(path, x, y, tile);
                break;
            case 5:
                rush(path, x, y, tile);
                break;
            case 6:
                elephant(path, x, y, tile);
                break;
            case 7:
                panHui(path, x, y, tile);
                break;
            case 8:
                phoenix(path, x, y, tile);
                break;
            case 9:
                taotie(path, x, y, tile);
                break;
            case 10:
                scales(path, x, y, tile);
                break;
            case 11:
                mat(path, x, y, tile);
                break;
            case 12:
                kuiDragon(path, x, y, tile);
                break;
            case 13:
                quWater(path, x, y, tile);
                break;
            default:
                break;
        }
    }

    /** 夔龙纹单元 (v21 恢复重制): 侧身夔龙 —— 卷唇龙首 + S 形龙身 +
     *  单足卷勾 + 点睛 (青铜器夔龙一笔连绵意) */
    private static void kuiDragon(Path p, float x0, float y0, float u) {
        // 龙身: 上起下落 S 形主弧
        p.moveTo(x0 + u * 0.16f, y0 + u * 0.34f);
        p.cubicTo(x0 + u * 0.16f, y0 + u * 0.08f,
                x0 + u * 0.64f, y0 + u * 0.10f,
                x0 + u * 0.62f, y0 + u * 0.34f);
        p.cubicTo(x0 + u * 0.60f, y0 + u * 0.56f,
                x0 + u * 0.26f, y0 + u * 0.52f,
                x0 + u * 0.30f, y0 + u * 0.76f);
        p.cubicTo(x0 + u * 0.33f, y0 + u * 0.90f,
                x0 + u * 0.56f, y0 + u * 0.92f,
                x0 + u * 0.70f, y0 + u * 0.84f);
        // 龙首: 上卷唇 + 张口下颚
        p.moveTo(x0 + u * 0.16f, y0 + u * 0.34f);
        p.cubicTo(x0 + u * 0.05f, y0 + u * 0.32f,
                x0 + u * 0.05f, y0 + u * 0.13f,
                x0 + u * 0.19f, y0 + u * 0.13f);
        p.moveTo(x0 + u * 0.16f, y0 + u * 0.34f);
        p.lineTo(x0 + u * 0.31f, y0 + u * 0.43f);
        // 单足: 自龙身下探后回卷
        p.moveTo(x0 + u * 0.44f, y0 + u * 0.44f);
        p.cubicTo(x0 + u * 0.45f, y0 + u * 0.60f,
                x0 + u * 0.37f, y0 + u * 0.68f,
                x0 + u * 0.29f, y0 + u * 0.61f);
        // 点睛
        p.addCircle(x0 + u * 0.20f, y0 + u * 0.25f, u * 0.026f,
                Path.Direction.CW);
    }

    /** 曲水纹单元 (v21 恢复重制): 连续曲水 —— 上下两排错位水波弧,
     *  弧弧相接、首尾相衔, 如曲水回环 */
    private static void quWater(Path p, float x0, float y0, float u) {
        for (int k = 0; k < 3; k++) {
            float ax = x0 + u * (0.12f + k * 0.30f);
            p.moveTo(ax, y0 + u * 0.44f);
            p.quadTo(ax + u * 0.15f, y0 + u * 0.14f,
                    ax + u * 0.30f, y0 + u * 0.44f);
        }
        for (int k = 0; k < 3; k++) {
            float ax = x0 + u * (0.12f + k * 0.30f);
            p.moveTo(ax - u * 0.15f, y0 + u * 0.60f);
            p.quadTo(ax, y0 + u * 0.90f,
                    ax + u * 0.15f, y0 + u * 0.60f);
        }
        // 两排之间的连心弧 (水波回环)
        for (int k = 0; k < 2; k++) {
            float ax = x0 + u * (0.27f + k * 0.30f);
            p.moveTo(ax - u * 0.12f, y0 + u * 0.52f);
            p.quadTo(ax, y0 + u * 0.58f,
                    ax + u * 0.12f, y0 + u * 0.52f);
        }
    }

    /** 席纹单元: 2x2 编织格, 每格三道平行斜线, 相邻格斜向交替 (人字席面) */
    private static void mat(Path p, float x0, float y0, float u) {
        float h = u * 0.5f;
        for (int gy = 0; gy < 2; gy++) {
            for (int gx = 0; gx < 2; gx++) {
                float cx = x0 + gx * h;
                float cy = y0 + gy * h;
                boolean down = ((gx + gy) & 1) == 0;      // true = " 斜向
                for (int k = -1; k <= 1; k++) {
                    float d = h * 0.26f * k;
                    if (down) {
                        p.moveTo(cx + Math.max(0f, d), cy + Math.max(0f, -d));
                        p.lineTo(cx + h - Math.max(0f, -d), cy + h - Math.max(0f, d));
                    } else {
                        p.moveTo(cx + Math.max(0f, d), cy + h - Math.max(0f, d));
                        p.lineTo(cx + h - Math.max(0f, -d), cy + Math.max(0f, -d));
                    }
                }
            }
        }
    }

    /** 云雷纹单元: 方形回纹 (三层嵌套回旋) */
    private static void thunder(Path p, float x0, float y0, float u) {
        float m = u * 0.12f;
        float w = u - 2 * m;
        p.moveTo(x0 + m, y0 + m + w);
        p.lineTo(x0 + m, y0 + m);
        p.lineTo(x0 + m + w, y0 + m);
        p.lineTo(x0 + m + w, y0 + m + w * 0.62f);
        p.lineTo(x0 + m + w * 0.30f, y0 + m + w * 0.62f);
        p.lineTo(x0 + m + w * 0.30f, y0 + m + w * 0.30f);
        p.lineTo(x0 + m + w * 0.72f, y0 + m + w * 0.30f);
        p.lineTo(x0 + m + w * 0.72f, y0 + m + w * 0.45f);
    }

    /** 祥云纹单元: 双卷云头 + 尾弧 */
    private static void cloud(Path p, float x0, float y0, float u) {
        float cy = y0 + u * 0.55f;
        p.moveTo(x0 + u * 0.10f, cy);
        p.quadTo(x0 + u * 0.10f, y0 + u * 0.22f, x0 + u * 0.34f, y0 + u * 0.22f);
        p.quadTo(x0 + u * 0.52f, y0 + u * 0.22f, x0 + u * 0.52f, cy);
        p.moveTo(x0 + u * 0.48f, cy);
        p.quadTo(x0 + u * 0.48f, y0 + u * 0.10f, x0 + u * 0.76f, y0 + u * 0.10f);
        p.quadTo(x0 + u * 0.94f, y0 + u * 0.10f, x0 + u * 0.94f, cy);
        p.moveTo(x0 + u * 0.06f, cy + u * 0.10f);
        p.quadTo(x0 + u * 0.5f, cy + u * 0.30f, x0 + u * 0.94f, cy + u * 0.10f);
    }

    /** 蟠螭纹单元 (v20 重绘): 四方连续盘曲小龙 —— 双龙交缠重叠, 头尾卷勾
     *  互扣, 沿四边中点进出 (邻格无缝续缠, 「蟠」= 互相缠绕重叠) */
    private static void panChi(Path p, float x0, float y0, float u) {
        float m = u * 0.5f;
        // 横向龙: 左边中点进 -> 右边中点出, 途中双卷 (头卷 + 尾卷)
        p.moveTo(x0, y0 + m);
        p.cubicTo(x0 + u * 0.18f, y0 + u * 0.16f,
                x0 + u * 0.34f, y0 + u * 0.84f,
                x0 + m, y0 + m);
        p.cubicTo(x0 + u * 0.62f, y0 + u * 0.20f,
                x0 + u * 0.80f, y0 + u * 0.82f,
                x0 + u, y0 + m);
        // 纵向龙: 上边中点进 -> 下边中点出 (与横向龙交叠成四向连续)
        p.moveTo(x0 + m, y0);
        p.cubicTo(x0 + u * 0.16f, y0 + u * 0.18f,
                x0 + u * 0.84f, y0 + u * 0.34f,
                x0 + m, y0 + m);
        p.cubicTo(x0 + u * 0.20f, y0 + u * 0.62f,
                x0 + u * 0.82f, y0 + u * 0.80f,
                x0 + m, y0 + u);
        // 四角头卷 (小螺旋, 龙首回望)
        float cs = u * 0.10f;
        p.moveTo(x0 + u * 0.06f, y0 + u * 0.06f);
        p.quadTo(x0 + u * 0.06f, y0 + cs * 2f, x0 + cs * 2f, y0 + u * 0.06f);
        p.moveTo(x0 + u * 0.94f, y0 + u * 0.94f);
        p.quadTo(x0 + u * 0.94f, y0 + u - cs * 2f, x0 + u - cs * 2f, y0 + u * 0.94f);
    }

    /** 环带纹 (v20 重绘): 双线旋臂交缠成环 (弃河流状横带) —— 两条双线
     *  旋臂各占半环, 相互缠绕涡旋入心, 交缠处一头一尾圆弧收笔 */
    private static void ringBand(Path p, float x0, float y0, float u) {
        float cx = x0 + u * 0.5f;
        float cy = y0 + u * 0.5f;
        float r = u * 0.40f;
        double st = Math.toRadians(160);
        double en = Math.toRadians(-20);
        // 臂一: 外环上侧 -> 涡心 (双线 = 主线 + 内偏线)
        for (int line = 0; line < 2; line++) {
            float ro = r - line * u * 0.085f;
            double a0 = st + line * Math.toRadians(14);
            double a1 = en + line * Math.toRadians(40);
            p.moveTo((float) (cx + Math.cos(a0) * ro),
                    (float) (cy + Math.sin(a0) * ro));
            int n = 22;
            for (int i = 1; i <= n; i++) {
                double a = a0 + (a1 - a0) * i / n;
                double rad = ro * (1.0 - 0.82 * ((double) i / n)
                        * ((double) i / n));
                p.lineTo((float) (cx + Math.cos(a) * rad),
                        (float) (cy + Math.sin(a) * rad));
            }
        }
        // 臂二 (镜像 180°): 外环下侧 -> 涡心, 与臂一交缠成环
        for (int line = 0; line < 2; line++) {
            float ro = r - line * u * 0.085f;
            double a0 = st + Math.PI + line * Math.toRadians(14);
            double a1 = en + Math.PI + line * Math.toRadians(40);
            p.moveTo((float) (cx + Math.cos(a0) * ro),
                    (float) (cy + Math.sin(a0) * ro));
            int n = 22;
            for (int i = 1; i <= n; i++) {
                double a = a0 + (a1 - a0) * i / n;
                double rad = ro * (1.0 - 0.82 * ((double) i / n)
                        * ((double) i / n));
                p.lineTo((float) (cx + Math.cos(a) * rad),
                        (float) (cy + Math.sin(a) * rad));
            }
        }
    }

    /** 蟠虺纹单元 (v20 重绘): 盘曲小蛇构成几何图形 —— 2x2 阵列, 每蛇
     *  一记 S 盘曲 (圆帽首尾, 头点小圆), 相邻旋转 90° 互应成几何阵 */
    private static void panHui(Path p, float x0, float y0, float u) {
        float h = u * 0.5f;
        for (int gy = 0; gy < 2; gy++) {
            for (int gx = 0; gx < 2; gx++) {
                float cx = x0 + gx * h;
                float cy = y0 + gy * h;
                boolean flip = ((gx + gy) & 1) == 0;
                float m = h * 0.14f;
                float w = h - 2 * m;
                float yy = cy + m;
                float x1 = cx + m;
                float x2 = cx + m + w;
                float midX = cx + h * 0.5f;
                float midY = yy + w * 0.5f;
                if (flip) {
                    p.moveTo(x1, yy);
                    p.cubicTo(midX, yy, midX, yy + w,
                            midX, yy + w * 0.5f);
                    p.cubicTo(midX, yy + w, x2, yy + w, x2, yy + w * 0.5f);
                } else {
                    p.moveTo(x1, yy + w);
                    p.cubicTo(midX, yy + w, midX, yy,
                            midX, yy + w * 0.5f);
                    p.cubicTo(midX, yy, x2, yy, x2, yy + w * 0.5f);
                }
                // 蛇首点
                p.addCircle(flip ? x1 : x2, flip ? yy : yy + w,
                        Math.max(1f, h * 0.045f), Path.Direction.CW);
            }
        }
    }

    /** 蒲纹单元: 卷叶点阵 (小圆 + 内卷, 双排) */
    private static void rush(Path p, float x0, float y0, float u) {
        for (int row = 0; row < 2; row++) {
            for (int col = 0; col < 2; col++) {
                float cx = x0 + u * (0.28f + 0.44f * col);
                float cy = y0 + u * (0.28f + 0.44f * row);
                float r = u * 0.15f;
                p.addCircle(cx, cy, r, Path.Direction.CW);
                p.moveTo(cx + r * 0.5f, cy);
                p.quadTo(cx, cy - r * 0.9f, cx - r * 0.5f, cy);
            }
        }
    }

    /** 象纹单元: 卷鼻象首简化 (耳弧 + 上扬卷鼻) */
    private static void elephant(Path p, float x0, float y0, float u) {
        p.moveTo(x0 + u * 0.16f, y0 + u * 0.72f);
        p.quadTo(x0 + u * 0.10f, y0 + u * 0.30f, x0 + u * 0.42f, y0 + u * 0.26f);
        p.quadTo(x0 + u * 0.86f, y0 + u * 0.22f, x0 + u * 0.84f, y0 + u * 0.56f);
        p.quadTo(x0 + u * 0.84f, y0 + u * 0.80f, x0 + u * 0.66f, y0 + u * 0.82f);
        p.moveTo(x0 + u * 0.66f, y0 + u * 0.82f);
        p.quadTo(x0 + u * 0.88f, y0 + u * 0.88f, x0 + u * 0.76f, y0 + u * 0.94f);
        p.moveTo(x0 + u * 0.20f, y0 + u * 0.42f);
        p.quadTo(x0 + u * 0.30f, y0 + u * 0.36f, x0 + u * 0.38f, y0 + u * 0.44f);
    }

    /** 凤鸟纹单元: 冠羽 + 翅弧 + 尾羽 */
    private static void phoenix(Path p, float x0, float y0, float u) {
        p.moveTo(x0 + u * 0.34f, y0 + u * 0.18f);
        p.quadTo(x0 + u * 0.30f, y0 + u * 0.06f, x0 + u * 0.44f, y0 + u * 0.10f);
        p.moveTo(x0 + u * 0.40f, y0 + u * 0.20f);
        p.quadTo(x0 + u * 0.62f, y0 + u * 0.16f, x0 + u * 0.72f, y0 + u * 0.40f);
        p.quadTo(x0 + u * 0.78f, y0 + u * 0.58f, x0 + u * 0.60f, y0 + u * 0.66f);
        p.quadTo(x0 + u * 0.40f, y0 + u * 0.72f, x0 + u * 0.34f, y0 + u * 0.56f);
        p.moveTo(x0 + u * 0.30f, y0 + u * 0.50f);
        p.quadTo(x0 + u * 0.16f, y0 + u * 0.62f, x0 + u * 0.20f, y0 + u * 0.86f);
        p.moveTo(x0 + u * 0.34f, y0 + u * 0.54f);
        p.quadTo(x0 + u * 0.28f, y0 + u * 0.72f, x0 + u * 0.36f, y0 + u * 0.88f);
    }

    /** 饕殄纹单元: 对称兽面 (双目 + 鼻梁 + 双角卷) */
    private static void taotie(Path p, float x0, float y0, float u) {
        float cx = x0 + u * 0.5f;
        // 鼻梁
        p.moveTo(cx, y0 + u * 0.22f);
        p.lineTo(cx, y0 + u * 0.72f);
        // 双目 (卷云目)
        p.moveTo(cx - u * 0.30f, y0 + u * 0.44f);
        p.quadTo(cx - u * 0.16f, y0 + u * 0.28f, cx - u * 0.06f, y0 + u * 0.44f);
        p.quadTo(cx - u * 0.16f, y0 + u * 0.58f, cx - u * 0.30f, y0 + u * 0.44f);
        p.moveTo(cx + u * 0.30f, y0 + u * 0.44f);
        p.quadTo(cx + u * 0.16f, y0 + u * 0.28f, cx + u * 0.06f, y0 + u * 0.44f);
        p.quadTo(cx + u * 0.16f, y0 + u * 0.58f, cx + u * 0.30f, y0 + u * 0.44f);
        // 双角 (外卷)
        p.moveTo(cx - u * 0.36f, y0 + u * 0.36f);
        p.quadTo(cx - u * 0.30f, y0 + u * 0.16f, cx - u * 0.12f, y0 + u * 0.20f);
        p.moveTo(cx + u * 0.36f, y0 + u * 0.36f);
        p.quadTo(cx + u * 0.30f, y0 + u * 0.16f, cx + u * 0.12f, y0 + u * 0.20f);
        // 口缘
        p.moveTo(cx - u * 0.22f, y0 + u * 0.78f);
        p.quadTo(cx, y0 + u * 0.86f, cx + u * 0.22f, y0 + u * 0.78f);
    }

    /** 垂鳞纹单元: 叠鳞弧排 (三层错位下垂鳞弧) */
    private static void scales(Path p, float x0, float y0, float u) {
        float w = u * 0.5f;
        float h = u * 0.30f;
        for (int row = 0; row < 3; row++) {
            float yy = y0 + u * (0.16f + 0.28f * row);
            float shift = (row % 2 == 0) ? 0f : w * 0.5f;
            for (int col = 0; col < 2; col++) {
                float xx = x0 + col * w + shift;
                if (xx + w > x0 + u + 1f) {
                    continue;
                }
                p.moveTo(xx, yy + h);
                p.quadTo(xx + w * 0.5f, yy - h * 0.6f, xx + w, yy + h);
            }
        }
    }
}
