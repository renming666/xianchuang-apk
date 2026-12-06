package com.xianchuang;

import android.graphics.Path;

/**
 * 纸鸢绘制 (kiteV73 移植): 菱面 + Z 尾 (chaikin 切角 + 等宽 ribbon)。
 * 用于: 启动图标 / 图标样式=纸鸢 的图标蒙形。
 * chaikin 数组长度铁律: (n-1)*4+4 (v81 教训)。
 */
public final class KiteIcon {

    private KiteIcon() {
    }

    /** 把纸鸢画进 path (左上原点, 边长 s) */
    public static void path(Path p, float s) {
        try {
            float[][] face = {
                    {-0.05f, -0.46f},
                    {0.42f, 0.02f},
                    {0.05f, 0.46f},
                    {-0.42f, -0.02f}
            };
            float[][] tail = {
                    {-0.12f, 0.02f},
                    {0.26f, 0.10f},
                    {0.34f, 0.38f},
                    {0.50f, 0.58f},
                    {0.70f, 0.78f}
            };
            float faceR = 0f;
            for (int i = 0; i < 4; i++) {
                faceR = Math.max(faceR, (float) Math.hypot(face[i][0], face[i][1]));
            }
            float kF = faceR > 1e-4f ? 0.97f / faceR : 1f;
            float ax = tail[0][0];
            float ay = tail[0][1];
            float tailR = 0f;
            for (float[] aTail : tail) {
                tailR = Math.max(tailR, (float) Math.hypot(
                        aTail[0] - ax, aTail[1] - ay));
            }
            float kT = tailR > 1e-4f ? 1.15f / tailR : 1f;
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
        } catch (Throwable t) {
            p.reset();
            p.addCircle(s / 2f, s / 2f, s * 0.42f, Path.Direction.CW);
        }
    }

    /** 圆角多边形 (顶点数组 2n, 圆角 r) */
    private static void roundedPoly(Path p, float[] v, float r) {
        int n = v.length / 2;
        if (n < 3) {
            return;
        }
        for (int i = 0; i < n; i++) {
            float x0 = v[((i + n - 1) % n) * 2];
            float y0 = v[((i + n - 1) % n) * 2 + 1];
            float x1 = v[i * 2];
            float y1 = v[i * 2 + 1];
            float x2 = v[((i + 1) % n) * 2];
            float y2 = v[((i + 1) % n) * 2 + 1];
            float d1 = (float) Math.hypot(x1 - x0, y1 - y0);
            float d2 = (float) Math.hypot(x2 - x1, y2 - y1);
            float rr = Math.min(r, Math.min(d1, d2) / 2f);
            float p1x = x1 + (x0 - x1) * (d1 > 0 ? rr / d1 : 0);
            float p1y = y1 + (y0 - y1) * (d1 > 0 ? rr / d1 : 0);
            float p2x = x1 + (x2 - x1) * (d2 > 0 ? rr / d2 : 0);
            float p2y = y1 + (y2 - y1) * (d2 > 0 ? rr / d2 : 0);
            if (i == 0) {
                p.moveTo(p1x, p1y);
            } else {
                p.lineTo(p1x, p1y);
            }
            p.quadTo(x1, y1, p2x, p2y);
        }
        p.close();
    }

    /** Chaikin 切角 (0.75/0.25, 保首尾; 数组长度 (n-1)*4+4) */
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

    /** 波浪带 (沿中线等宽带, 圆头) */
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
            float L = (float) Math.hypot(dx, dy);
            if (L < 1e-4f) {
                dx = 1;
                dy = 0;
                L = 1;
            }
            float nx = -dy / L * halfW;
            float ny = dx / L * halfW;
            left[i * 2] = mid[i * 2] + nx;
            left[i * 2 + 1] = mid[i * 2 + 1] + ny;
            right[i * 2] = mid[i * 2] - nx;
            right[i * 2 + 1] = mid[i * 2 + 1] - ny;
        }
        p.moveTo(left[0], left[1]);
        for (int i = 1; i < n; i++) {
            p.lineTo(left[i * 2], left[i * 2 + 1]);
        }
        float ex = mid[(n - 1) * 2];
        float ey = mid[(n - 1) * 2 + 1];
        p.quadTo(ex + (ex - mid[(n - 2) * 2]) * 0.4f,
                ey + (ey - mid[(n - 2) * 2 + 1]) * 0.4f,
                right[(n - 1) * 2], right[(n - 1) * 2 + 1]);
        for (int i = n - 2; i >= 0; i--) {
            p.lineTo(right[i * 2], right[i * 2 + 1]);
        }
        p.quadTo(mid[0] - (mid[2] - mid[0]) * 0.4f,
                mid[1] - (mid[3] - mid[1]) * 0.4f,
                left[0], left[1]);
        p.close();
    }
}
