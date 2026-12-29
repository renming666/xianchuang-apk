package com.xianchuang

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF

/**
 * v317: 设定面板左栏"选中页签"的徽记。
 *
 * 三档页签各一种形制 (mode = 页签序号):
 *  - 0 布局 —— 整格圆角框 + 一道横线 + 三粒点
 *  - 1 美化 —— 匾额 (上下收口的曲线牌面) + 窄横条 + 竖牌 + 一粒点
 *  - 2 繁项 —— 上方"插座"形 + 下方梯形牌 + 一粒点
 *
 * 画完返回"名字竖排需要下移多少"(未减中心偏移前的半高), 由调用方叠加。
 * 全部几何按格宽/格高比例算, 颜色一律由强调色派生 (26/52/C0 三档透明度)。
 *
 * v361: 本类由 TabIconThumb.java 迁移为 Kotlin (迁移批次二十一)。Java 侧
 * 调用点 (`TabIconThumb.draw(...)`) 靠 @JvmStatic 保持不变。
 */
object TabIconThumb {

    @JvmStatic
    fun dp(ctx: Context, f: Float): Float =
            f * ctx.resources.displayMetrics.density

    @JvmStatic
    fun fillStyle(p: Paint, color: Int) {
        p.style = Paint.Style.FILL
        p.color = color
    }

    @JvmStatic
    fun strokeStyle(p: Paint, color: Int, w: Float) {
        p.style = Paint.Style.STROKE
        p.color = color
        p.strokeWidth = w
        p.strokeCap = Paint.Cap.ROUND
        p.strokeJoin = Paint.Join.ROUND
    }

    @JvmStatic
    fun draw(c: Canvas, p: Paint, ctx: Context, mode: Int,
             l: Float, t: Float, r: Float, b: Float, color: Int): Float {
        val cx = (l + r) * 0.5f
        val w = r - l
        val hgt = b - t
        val cy = (t + b) * 0.5f
        if (hgt < dp(ctx, 24f)) {
            return 0f
        }
        val base = color and 0x00FFFFFF
        val fill = base or 0x26000000
        val half = base or 0x52000000
        val dark = base or 0xC0000000.toInt()
        val sw = Math.max(dp(ctx, 1.4f), 2f)

        if (mode == 1) {
            // 匾额: 顶点在格顶中线, 两侧鼓出, 底边平收
            val hh = Math.min(hgt * 0.27f, dp(ctx, 34f))
            val b0 = t + hh
            val s9 = 0.43f * w
            val yMid = 0.62f * b0 + 0.38f * (t + hh * 0.38f)
            val path = Path()
            path.moveTo(cx, t)
            path.cubicTo(cx + 0.72f * s9, t + 0.32f * hh,
                    cx + 1.08f * s9, yMid,
                    cx + 0.78f * s9, b0)
            path.lineTo(cx - 0.78f * s9, b0)
            path.cubicTo(cx - 1.08f * s9, yMid,
                    cx - 0.72f * s9, t + 0.32f * hh,
                    cx, t)
            path.close()
            fillStyle(p, half)
            c.drawPath(path, p)
            strokeStyle(p, dark, sw)
            c.drawPath(path, p)

            // 匾下窄横条
            val ra = RectF(cx - 0.31f * w, b0 - dp(ctx, 1f),
                    cx + 0.31f * w, b0 + dp(ctx, 6.5f))
            fillStyle(p, fill)
            c.drawRoundRect(ra, dp(ctx, 2f), dp(ctx, 2f), p)
            strokeStyle(p, dark, sw)
            c.drawRoundRect(ra, dp(ctx, 2f), dp(ctx, 2f), p)

            // 竖牌 (从窄横条下方一直到格底)
            val y4 = b0 + dp(ctx, 6.5f) + dp(ctx, 1.5f)
            val hb = w * 0.35f
            val rb = RectF(cx - hb, y4, cx + hb, b)
            val rad = hb * 0.85f
            fillStyle(p, fill)
            c.drawRoundRect(rb, rad, rad, p)
            strokeStyle(p, dark, sw)
            c.drawRoundRect(rb, rad, rad, p)

            // v367: 按反馈去掉竖牌下端的点
            val dotY = b - dp(ctx, 7f)

            val acc = y4 + dp(ctx, 3f) + dotY - dp(ctx, 7f)
            return acc * 0.5f - cy
        }

        if (mode == 2) {
            // 上插座 + 下梯形牌
            val e = 0.46f * w
            val q = t + e
            val r9 = 0.4f * e
            val y1 = t + dp(ctx, 4f)
            val yA = q + 0.52f * e
            val ybot = t + Math.min(hgt * 0.29f, dp(ctx, 36f))
            val hb = w * 0.345f
            val p2 = Path()
            p2.moveTo(cx - 0.86f * e, t + dp(ctx, 1f))
            p2.lineTo(cx - r9, y1)
            p2.lineTo(cx - r9, q)
            p2.cubicTo(cx - r9, yA + dp(ctx, 2f),
                    cx + r9, yA + dp(ctx, 2f),
                    cx + r9, q)
            p2.lineTo(cx + r9, y1)
            p2.lineTo(cx + 0.86f * e, t + dp(ctx, 1f))
            p2.cubicTo(cx + 1.18f * e, q - 0.18f * e,
                    cx + 1.08f * e, q + 0.72f * e,
                    cx + hb, ybot)
            p2.lineTo(cx + hb, b - hb)
            p2.cubicTo(cx + hb, b - 0.15f * w,
                    cx - hb, b - 0.15f * w,
                    cx - hb, b - hb)
            p2.lineTo(cx - hb, ybot)
            p2.cubicTo(cx - 1.08f * e, q + 0.72f * e,
                    cx - 1.18f * e, q - 0.18f * e,
                    cx - 0.86f * e, t + dp(ctx, 1f))
            p2.close()
            fillStyle(p, fill)
            c.drawPath(p2, p)
            strokeStyle(p, dark, sw)
            c.drawPath(p2, p)

            // v367: 按反馈去掉插座形下端的点

            val acc = ybot + dp(ctx, 3f) + (b - dp(ctx, 11.5f)) - dp(ctx, 12f)
            return acc * 0.5f - cy
        }

        // 0 布局: 整格圆角框 + 横线 + 三粒点
        val hh = Math.min(dp(ctx, 21f), hgt * 0.24f)
        val ra = RectF(l, t, r, b)
        fillStyle(p, fill)
        c.drawRoundRect(ra, dp(ctx, 10f), dp(ctx, 10f), p)
        strokeStyle(p, dark, sw)
        c.drawRoundRect(ra, dp(ctx, 10f), dp(ctx, 10f), p)

        strokeStyle(p, dark, sw * 0.85f)
        c.drawLine(l + dp(ctx, 2f), t + hh, r - dp(ctx, 2f), t + hh, p)

        fillStyle(p, half)
        for (i in 0 until 3) {
            c.drawCircle(l + dp(ctx, 9f) + i * dp(ctx, 6.8f),
                    t + hh * 0.5f, dp(ctx, 1.9f), p)
        }
        val acc2 = (t + hh) + ((b - (t + hh)) * 0.5f)
        return acc2 - cy
    }
}
