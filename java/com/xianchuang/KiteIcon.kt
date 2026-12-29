package com.xianchuang

import android.graphics.Path
import kotlin.math.hypot
import kotlin.math.min

/**
 * 纸鸢绘制 (kiteV73 移植): 菱面 + Z 尾 (chaikin 切角 + 等宽 ribbon)。
 * 用于: 启动图标 / 图标样式=纸鸢 的图标蒙形。
 * chaikin 数组长度铁律: (n-1)*4+4 (v81 教训)。
 *
 * v185: Java -> Kotlin (第 9 个迁移文件)。path() 对外 @JvmStatic,
 * 原 Java 侧 KiteIcon.path(...) 调用点零改动。
 */
object KiteIcon {

    /** 把纸鸢画进 path (左上原点, 边长 s) */
    @JvmStatic
    fun path(p: Path, s: Float) {
        try {
            val face = arrayOf(
                floatArrayOf(-0.05f, -0.46f),
                floatArrayOf(0.42f, 0.02f),
                floatArrayOf(0.05f, 0.46f),
                floatArrayOf(-0.42f, -0.02f)
            )
            val tail = arrayOf(
                floatArrayOf(-0.12f, 0.02f),
                floatArrayOf(0.26f, 0.10f),
                floatArrayOf(0.34f, 0.38f),
                floatArrayOf(0.50f, 0.58f),
                floatArrayOf(0.70f, 0.78f)
            )
            var faceR = 0f
            for (i in 0 until 4) {
                faceR = Math.max(faceR, hypot(face[i][0], face[i][1]))
            }
            val kF = if (faceR > 1e-4f) 0.97f / faceR else 1f
            val ax = tail[0][0]
            val ay = tail[0][1]
            var tailR = 0f
            for (aTail in tail) {
                tailR = Math.max(tailR, hypot(aTail[0] - ax, aTail[1] - ay))
            }
            val kT = if (tailR > 1e-4f) 1.15f / tailR else 1f
            val c = s / 2f
            val fp = FloatArray(8)
            for (i in 0 until 4) {
                fp[i * 2] = c + face[i][0] * kF * c
                fp[i * 2 + 1] = c + face[i][1] * kF * c
            }
            roundedPoly(p, fp, s * 0.045f)
            val sx = c + ax * kF * c
            val sy = c + ay * kF * c
            var tm = FloatArray(tail.size * 2)
            for (i in tail.indices) {
                tm[i * 2] = sx + (tail[i][0] - ax) * kT * c
                tm[i * 2 + 1] = sy + (tail[i][1] - ay) * kT * c
            }
            tm = chaikin(tm, 2)
            ribbon(p, tm, s * 0.024f * kT)
        } catch (t: Throwable) {
            p.reset()
            p.addCircle(s / 2f, s / 2f, s * 0.42f, Path.Direction.CW)
        }
    }

    /** 圆角多边形 (顶点数组 2n, 圆角 r) */
    private fun roundedPoly(p: Path, v: FloatArray, r: Float) {
        val n = v.size / 2
        if (n < 3) return
        for (i in 0 until n) {
            val x0 = v[((i + n - 1) % n) * 2]
            val y0 = v[((i + n - 1) % n) * 2 + 1]
            val x1 = v[i * 2]
            val y1 = v[i * 2 + 1]
            val x2 = v[((i + 1) % n) * 2]
            val y2 = v[((i + 1) % n) * 2 + 1]
            val d1 = hypot(x1 - x0, y1 - y0)
            val d2 = hypot(x2 - x1, y2 - y1)
            val rr = min(r, min(d1, d2) / 2f)
            val p1x = x1 + (x0 - x1) * (if (d1 > 0) rr / d1 else 0f)
            val p1y = y1 + (y0 - y1) * (if (d1 > 0) rr / d1 else 0f)
            val p2x = x1 + (x2 - x1) * (if (d2 > 0) rr / d2 else 0f)
            val p2y = y1 + (y2 - y1) * (if (d2 > 0) rr / d2 else 0f)
            if (i == 0) p.moveTo(p1x, p1y) else p.lineTo(p1x, p1y)
            p.quadTo(x1, y1, p2x, p2y)
        }
        p.close()
    }

    /** Chaikin 切角 (0.75/0.25, 保首尾; 数组长度 (n-1)*4+4) */
    private fun chaikin(src: FloatArray, iter: Int): FloatArray {
        var cur = src
        for (k in 0 until iter) {
            val n = cur.size / 2
            if (n < 3) break
            val out = FloatArray((n - 1) * 4 + 4)
            var o = 0
            out[o++] = cur[0]
            out[o++] = cur[1]
            for (i in 0 until n - 1) {
                val x0 = cur[i * 2]
                val y0 = cur[i * 2 + 1]
                val x1 = cur[(i + 1) * 2]
                val y1 = cur[(i + 1) * 2 + 1]
                out[o++] = 0.75f * x0 + 0.25f * x1
                out[o++] = 0.75f * y0 + 0.25f * y1
                out[o++] = 0.25f * x0 + 0.75f * x1
                out[o++] = 0.25f * y0 + 0.75f * y1
            }
            out[o++] = cur[(n - 1) * 2]
            out[o++] = cur[(n - 1) * 2 + 1]
            cur = out
        }
        return cur
    }

    /** 波浪带 (沿中线等宽带, 圆头) */
    private fun ribbon(p: Path, mid: FloatArray, halfW: Float) {
        val n = mid.size / 2
        if (n < 2) return
        val left = FloatArray(n * 2)
        val right = FloatArray(n * 2)
        for (i in 0 until n) {
            var dx: Float
            var dy: Float
            if (i == 0) {
                dx = mid[2] - mid[0]
                dy = mid[3] - mid[1]
            } else if (i == n - 1) {
                dx = mid[i * 2] - mid[(i - 1) * 2]
                dy = mid[i * 2 + 1] - mid[(i - 1) * 2 + 1]
            } else {
                dx = mid[(i + 1) * 2] - mid[(i - 1) * 2]
                dy = mid[(i + 1) * 2 + 1] - mid[(i - 1) * 2 + 1]
            }
            var l = hypot(dx, dy)
            if (l < 1e-4f) {
                dx = 1f
                dy = 0f
                l = 1f
            }
            val nx = -dy / l * halfW
            val ny = dx / l * halfW
            left[i * 2] = mid[i * 2] + nx
            left[i * 2 + 1] = mid[i * 2 + 1] + ny
            right[i * 2] = mid[i * 2] - nx
            right[i * 2 + 1] = mid[i * 2 + 1] - ny
        }
        p.moveTo(left[0], left[1])
        for (i in 1 until n) {
            p.lineTo(left[i * 2], left[i * 2 + 1])
        }
        val ex = mid[(n - 1) * 2]
        val ey = mid[(n - 1) * 2 + 1]
        p.quadTo(
            ex + (ex - mid[(n - 2) * 2]) * 0.4f,
            ey + (ey - mid[(n - 2) * 2 + 1]) * 0.4f,
            right[(n - 1) * 2], right[(n - 1) * 2 + 1]
        )
        for (i in n - 2 downTo 0) {
            p.lineTo(right[i * 2], right[i * 2 + 1])
        }
        p.quadTo(
            mid[0] - (mid[2] - mid[0]) * 0.4f,
            mid[1] - (mid[3] - mid[1]) * 0.4f,
            left[0], left[1]
        )
        p.close()
    }
}
