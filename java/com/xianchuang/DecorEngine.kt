package com.xianchuang

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import java.util.ArrayList
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.sqrt

/**
 * 点缀引擎 (二十八宿象): 原比例纹理平铺单元 + 周期化 fBm 分形噪声。
 * v189: Java -> Kotlin (第 14 个迁移文件)。常量表 @JvmField (Java 侧仍可
 * 用 MANSION_PTS.length 取枚数), 方法 @JvmStatic, tile 的两参重载
 * 合并为 @JvmOverloads (shear 默认 0)。
 */
object DecorEngine {

    @JvmField
    val MANSION_NAMES = arrayOf("角", "亢", "氐", "房", "心", "尾", "箕", "斗", "牛", "女", "虚", "危", "室", "壁", "奎", "娄", "胃", "昴", "毕", "觜", "参", "井", "鬼", "柳", "星", "张", "翼", "轸")

    @JvmField
    val MANSION_PTS = arrayOf(
            floatArrayOf(36f, 14f, 64f, 14f, 50f, 36f, 42f, 60f, 58f, 60f, 50f, 82f),
            floatArrayOf(30f, 16f, 52f, 22f, 66f, 40f, 62f, 62f, 42f, 74f, 26f, 64f),
            floatArrayOf(30f, 28f, 50f, 16f, 70f, 28f, 50f, 50f, 50f, 74f, 40f, 88f, 60f, 88f),
            floatArrayOf(50f, 12f, 50f, 28f, 32f, 42f, 68f, 42f, 32f, 66f, 68f, 66f, 50f, 82f),
            floatArrayOf(28f, 42f, 50f, 26f, 72f, 42f),
            floatArrayOf(16f, 24f, 28f, 30f, 40f, 36f, 52f, 44f, 62f, 54f, 70f, 66f, 76f, 80f, 62f, 84f, 48f, 80f),
            floatArrayOf(24f, 40f, 76f, 40f, 58f, 70f, 42f, 70f),
            floatArrayOf(26f, 20f, 52f, 18f, 58f, 44f, 30f, 48f, 58f, 44f, 72f, 62f, 84f, 80f),
            floatArrayOf(30f, 22f, 50f, 26f, 70f, 22f, 38f, 48f, 58f, 52f, 50f, 76f),
            floatArrayOf(30f, 30f, 70f, 30f, 58f, 62f, 42f, 62f),
            floatArrayOf(34f, 30f, 66f, 52f, 50f, 72f),
            floatArrayOf(50f, 16f, 30f, 56f, 70f, 56f, 50f, 80f),
            floatArrayOf(36f, 26f, 64f, 26f, 36f, 52f, 64f, 52f, 50f, 78f),
            floatArrayOf(34f, 26f, 66f, 36f, 58f, 60f, 30f, 72f),
            floatArrayOf(22f, 26f, 78f, 26f, 78f, 74f, 22f, 74f, 38f, 42f, 38f, 62f, 62f, 42f, 62f, 62f),
            floatArrayOf(32f, 26f, 68f, 26f, 50f, 60f),
            floatArrayOf(32f, 26f, 52f, 36f, 68f, 52f),
            floatArrayOf(50f, 28f, 68f, 39f, 68f, 61f, 50f, 72f, 32f, 61f, 32f, 39f, 50f, 50f),
            floatArrayOf(22f, 16f, 34f, 42f, 50f, 62f, 66f, 56f, 80f, 36f),
            floatArrayOf(50f, 14f, 34f, 30f, 22f, 50f, 66f, 30f, 78f, 50f),
            floatArrayOf(26f, 14f, 74f, 14f, 30f, 38f, 50f, 42f, 70f, 46f, 36f, 74f, 64f, 76f),
            floatArrayOf(30f, 28f, 70f, 28f, 30f, 52f, 70f, 52f, 40f, 76f, 60f, 76f),
            floatArrayOf(32f, 30f, 68f, 30f, 68f, 62f, 32f, 62f, 50f, 46f),
            floatArrayOf(24f, 18f, 34f, 34f, 42f, 50f, 50f, 64f, 60f, 76f, 72f, 84f, 60f, 88f, 46f, 82f),
            floatArrayOf(22f, 28f, 36f, 40f, 50f, 52f, 64f, 62f, 78f, 70f, 86f, 84f, 32f, 66f),
            floatArrayOf(24f, 24f, 44f, 30f, 62f, 32f, 78f, 30f, 50f, 52f, 50f, 76f),
            floatArrayOf(18f, 42f, 27f, 33f, 38f, 26f, 48f, 22f, 56f, 22f, 66f, 26f, 77f, 33f, 86f, 42f, 52f, 46f, 52f, 60f, 52f, 74f, 44f, 84f, 60f, 84f),
            floatArrayOf(28f, 28f, 72f, 28f, 72f, 62f, 28f, 62f, 50f, 80f)
    )

    @JvmField
    val MANSION_EDGES = arrayOf(
            intArrayOf(0, 2, 1, 2, 2, 3, 2, 4, 3, 5, 4, 5),
            intArrayOf(0, 1, 1, 2, 2, 3, 3, 4, 4, 5),
            intArrayOf(0, 1, 1, 2, 0, 3, 2, 3, 3, 4, 4, 5, 4, 6),
            intArrayOf(0, 1, 1, 2, 1, 3, 2, 4, 3, 5, 4, 6, 5, 6),
            intArrayOf(0, 1, 1, 2),
            intArrayOf(0, 1, 1, 2, 2, 3, 3, 4, 4, 5, 5, 6, 6, 7, 6, 8),
            intArrayOf(0, 1, 1, 2, 2, 3, 3, 0),
            intArrayOf(0, 1, 1, 2, 2, 3, 3, 0, 4, 5, 5, 6),
            intArrayOf(0, 3, 1, 3, 2, 4, 3, 4, 4, 5),
            intArrayOf(0, 1, 1, 2, 2, 3, 3, 0),
            intArrayOf(0, 1, 1, 2),
            intArrayOf(0, 1, 0, 2, 1, 3, 2, 3),
            intArrayOf(0, 1, 2, 3, 0, 2, 1, 3, 2, 4),
            intArrayOf(0, 1, 1, 2, 2, 3),
            intArrayOf(0, 1, 1, 2, 2, 3, 3, 0, 4, 5, 6, 7, 0, 4, 1, 6, 3, 5, 2, 7),
            intArrayOf(0, 1, 1, 2, 2, 0),
            intArrayOf(0, 1, 1, 2),
            intArrayOf(0, 1, 1, 2, 2, 3, 3, 4, 4, 5, 5, 0, 6, 0, 6, 1, 6, 2, 6, 3, 6, 4, 6, 5),
            intArrayOf(0, 1, 1, 2, 2, 3, 3, 4),
            intArrayOf(0, 1, 1, 2, 0, 3, 3, 4),
            intArrayOf(0, 2, 1, 4, 2, 3, 3, 4, 2, 5, 4, 6),
            intArrayOf(0, 1, 2, 3, 0, 2, 1, 3, 4, 5, 2, 4, 3, 5),
            intArrayOf(0, 1, 1, 2, 2, 3, 3, 0, 4, 2, 4, 3),
            intArrayOf(0, 1, 1, 2, 2, 3, 3, 4, 4, 5, 5, 6, 6, 7, 7, 5),
            intArrayOf(0, 1, 1, 2, 2, 3, 3, 4, 4, 5, 5, 6, 3, 6),
            intArrayOf(0, 1, 1, 2, 2, 3, 1, 4, 4, 5),
            intArrayOf(0, 1, 1, 2, 2, 3, 3, 4, 4, 5, 5, 6, 6, 7, 7, 8, 8, 9, 9, 10, 10, 11, 10, 12),
            intArrayOf(0, 1, 1, 2, 2, 3, 3, 0, 3, 4, 2, 4)
    )

    /** 星点半径 / 连线宽 (相对图形尺寸) */
    const val STAR_R = 0.052f
    const val LINE_W = 0.024f

    /** 连线点化: 一条连续线无论多长, 最多显示为三个点 (...) */
    const val EDGE_MAX_DOTS = 3

    /** 宿象原比例 (dp) */
    const val GLYPH_DP = 38f
    /** 列距 / 行距 (dp, 原比例) */
    const val STEP_X_DP = 58f
    const val STEP_Y_DP = 48f
    /** 错排相位 (奇数行右移半列, 织入平铺单元) */
    const val STAGGER = 0.5f
    /** 整体隐约度 (0..1, 点缀基础不透明度) */
    const val VEIL = 0.62f
    /** 区域剪切系数: 左区 (页色) "＼" / 右区 (壁纸取色) "／" */
    const val SHEAR_LEFT = 0.38f
    const val SHEAR_RIGHT = -0.38f

    /** 确定性伪随机 (0..1) */
    @JvmStatic
    fun hash(a: Int, seed: Int): Float {
        var k = (a * 73856093) xor (seed * 19349663)
        k = (k xor (k ushr 13)) * 0x5BD1E995
        k = k xor (k ushr 15)
        return (k and 0xFFFF) / 65535f
    }

    private fun wrap(v: Int, p: Int): Int {
        var x = v % p
        if (x < 0) x += p
        return x
    }

    /** 环绕格点值 (格点下标按周期 wrap -> 平铺无缝) */
    private fun lattice(xi: Int, yi: Int, px: Int, py: Int, seed: Int): Float =
        hash(wrap(xi, px) * 7349 + wrap(yi, py) * 193, seed)

    /** 周期 value noise (cellX/cellY = 噪声单元在位图中的实际间距) */
    private fun vnoise(
        x: Float, y: Float, cellX: Float, cellY: Float,
        px: Int, py: Int, seed: Int
    ): Float {
        val fx = x / cellX
        val fy = y / cellY
        val xi = floor(fx).toInt()
        val yi = floor(fy).toInt()
        var tx = fx - xi
        var ty = fy - yi
        tx = tx * tx * (3f - 2f * tx)
        ty = ty * ty * (3f - 2f * ty)
        val a = lattice(xi, yi, px, py, seed)
        val b = lattice(xi + 1, yi, px, py, seed)
        val c = lattice(xi, yi + 1, px, py, seed)
        val d = lattice(xi + 1, yi + 1, px, py, seed)
        return a + (b - a) * tx + (c - a) * ty + (a - b - c + d) * tx * ty
    }

    /** fBm 三倍频 (周期随倍频翻倍 -> 恒平铺无缝) */
    @JvmStatic
    fun fbm(
        x: Float, y: Float, cellX: Float, cellY: Float,
        px: Int, py: Int, seed: Int
    ): Float {
        var v = 0f
        var amp = 0.55f
        var norm = 0f
        for (o in 0 until 3) {
            v += amp * vnoise(x, y, cellX, cellY, px shl o, py shl o, seed + o * 31)
            norm += amp
            amp *= 0.5f
        }
        return v / norm
    }

    /**
     * 织一枚平铺单元: 尺寸 = (STEP_X, STEP_Y*2), 内织两行错排宿象;
     * 点阵掩膜内以 fBm 调制亮度 (0.78..1.22) 与 alpha (0.42..1.0 * veil)。
     */
    @JvmStatic
    @JvmOverloads
    fun tile(
        mi: Int, glyphPx: Float, stepX: Float, stepY: Float,
        tint: Int, veil: Float, seed: Int, shear: Float = 0f
    ): Bitmap? {
        if (mi < 0 || mi >= MANSION_PTS.size || glyphPx < 6) return null
        val w = max(8, Math.round(stepX))
        val h = max(8, Math.round(stepY * 2f))
        val mask = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val mc = Canvas(mask)
        val pf = Paint(Paint.ANTI_ALIAS_FLAG)
        pf.style = Paint.Style.FILL
        pf.color = Color.WHITE
        val ps = Paint(Paint.ANTI_ALIAS_FLAG)
        ps.style = Paint.Style.STROKE
        ps.strokeCap = Paint.Cap.ROUND
        drawGlyphSheared(mc, mi, w * 0.5f, h * 0.25f, glyphPx, 0xFFFFFFFF.toInt(), ps, pf, shear)
        drawGlyphSheared(mc, mi, 0f, h * 0.75f, glyphPx, 0xFFFFFFFF.toInt(), ps, pf, shear)
        drawGlyphSheared(mc, mi, w.toFloat(), h * 0.75f, glyphPx, 0xFFFFFFFF.toInt(), ps, pf, shear)
        val buf = IntArray(w * h)
        mask.getPixels(buf, 0, w, 0, 0, w, h)
        mask.recycle()
        val latX = max(2, Math.round(w / 9f))
        val latY = max(2, Math.round(h / 9f))
        val cellX = w / latX.toFloat()
        val cellY = h / latY.toFloat()
        val ar = (tint shr 16) and 0xFF
        val ag = (tint shr 8) and 0xFF
        val ab = tint and 0xFF
        for (y in 0 until h) {
            for (x in 0 until w) {
                val i = y * w + x
                val a8 = buf[i] ushr 24
                if (a8 < 8) {
                    buf[i] = 0
                    continue
                }
                val n = fbm(x.toFloat(), y.toFloat(), cellX, cellY, latX, latY, seed)
                val lum = 0.78f + 0.44f * n
                val r = clamp8(Math.round(ar * lum))
                val g = clamp8(Math.round(ag * lum))
                val b = clamp8(Math.round(ab * lum))
                val aa = Math.round((a8 / 255f) * veil * (0.45f + 0.55f * n) * 255f)
                buf[i] = (aa shl 24) or (r shl 16) or (g shl 8) or b
            }
        }
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(buf, 0, w, 0, 0, w, h)
        return out
    }

    private fun clamp8(v: Int): Int = if (v < 0) 0 else if (v > 255) 255 else v


    /** 一枚点缀 */
    class Spot(
        @JvmField val cx: Float,
        @JvmField val cy: Float,
        @JvmField val size: Float,
        @JvmField val pageSide: Boolean
    )

    /** 一枚点缀的色: 就地取底色 同色相轻微加深 (0.87x) */
    @JvmStatic
    fun spotColor(cx: Float, splitX: Float, pageColor: Int, rightColor: Int): Int {
        val base = if (cx < splitX) pageColor else rightColor
        return Palette.deepen(base, 0.87f, 0.95f)
    }

    /** 点化连线: 短线 = 两端 2 点; 长线 = 起/中/末 3 点, 恒不超过三枚 */
    @JvmStatic
    fun drawDottedEdge(
        c: Canvas, x0: Float, y0: Float, x1: Float, y1: Float,
        dotR: Float, p: Paint
    ) {
        val dx = x1 - x0
        val dy = y1 - y0
        val len = sqrt(dx * dx + dy * dy)
        val dia = dotR * 2f
        val k = if (len < dia * 1.9f) 2 else EDGE_MAX_DOTS
        for (i in 0 until k) {
            val t = if (k == 1) 0.5f else i / (k - 1).toFloat()
            c.drawCircle(x0 + dx * t, y0 + dy * t, dotR, p)
        }
    }

    /** 在 (cx,cy) 处画第 mi 宿象 (box = size 边长) */
    @JvmStatic
    fun drawGlyph(
        c: Canvas, mi: Int, cx: Float, cy: Float, size: Float,
        color: Int, pStroke: Paint, pFill: Paint
    ) {
        drawGlyphSheared(c, mi, cx, cy, size, color, pStroke, pFill, 0f)
    }

    /** 带剪切的宿象: 星位按 x'' = x + shear * (y - cy) 水平错移 */
    @JvmStatic
    fun drawGlyphSheared(
        c: Canvas, mi: Int, cx: Float, cy: Float, size: Float,
        color: Int, pStroke: Paint, pFill: Paint, shear: Float
    ) {
        if (mi < 0 || mi >= MANSION_PTS.size || size <= 2) return
        val pts = MANSION_PTS[mi]
        val edges = MANSION_EDGES[mi]
        val stars = pts.size / 2
        val half = size / 2f
        val lx = cx - half
        val ty = cy - half
        val sx = FloatArray(stars)
        val sy = FloatArray(stars)
        for (i in 0 until stars) {
            val x = lx + pts[i * 2] / 100f * size
            val y = ty + pts[i * 2 + 1] / 100f * size
            sx[i] = x + shear * (y - cy)
            sy[i] = y
        }
        pStroke.color = color
        pStroke.strokeWidth = max(1f, LINE_W * size)
        val dotR = max(1f, STAR_R * 0.72f * size)
        var i = 0
        while (i + 1 < edges.size) {
            val a = edges[i]
            val b = edges[i + 1]
            if (a < stars && b < stars) {
                drawDottedEdge(c, sx[a], sy[a], sx[b], sy[b], dotR, pStroke)
            }
            i += 2
        }
        pFill.color = color
        val rr = max(1f, STAR_R * size)
        for (j in 0 until stars) {
            c.drawCircle(sx[j], sy[j], rr, pFill)
        }
    }
}
