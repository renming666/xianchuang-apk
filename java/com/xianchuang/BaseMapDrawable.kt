package com.xianchuang

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Region
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.view.animation.DecelerateInterpolator
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * 舷窗主页底图 (三层):
 *   其一 = 左区: 页色 (实色至 ext*0.45) -> 渐变过渡至 ext;
 *   其二 = 右区: 壁纸取色 / 自定义色 (ext..1);
 *   其三 = 星点缀 (DecorView 在其上绘制)。
 * 主题 = 渐变 (默认) / 纯色 (全幅页色)。恒不透明 (忽略外部 alpha)。
 *
 * v193: Java -> Kotlin (第 17 个迁移文件)。逐语句直译, 缓存键/像素级
 * 蒙版/七曜分层全部保留原算法 (底图是整块面板的视觉底, 不做任何"顺手
 * 优化"); 只有 Java 的 int 常量写法改成 Kotlin 的位运算。
 */
class BaseMapDrawable(pageColorIn: Int, rightColorIn: Int, cornerPx: Float) : Drawable() {

    private var pageColor = pageColorIn
    private var rightColor = rightColorIn
    private var corner = cornerPx
    private var lum = 100
    private var lumPage = 100
    private var theme = 0
    private var ext = 0.30f
    private var solidRight = false
    /** v76: 悬浮羽化 (侧栏窄条专用; 与 solidRight 同现) */
    private var railFeather = false
    private var railLeft = false
    /** 侧栏居右分区镜像 (v35): 页色区居右 / 底色区居左 */
    private var mirrorZones = false
    /** 纯色底图档: 0..6 七曜 / 7 自设 / 8..16 九州 (面板恒回页色) */
    private var solidStyle = 0
    /** 自设底图图片 (空 = 自定义颜色) */
    private var solidBmp: Bitmap? = null
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rf = RectF()
    private var w = -1
    private var h = -1
    /** v45: 整体透明度 (明度属·面板只淡背景) */
    private var alphaMul = 255
    private var cacheKey = ""
    private var ctxRef: Context? = null

    private val clipPath = Path()
    private val flowPath = Path()
    /** v408: 页色切换的"液态"漫入进度 (0..1, 1 = 静止) */
    private var flow = 1f
    private var flowAnim: ValueAnimator? = null
    private var oldPc = 0
    private var oldRc = 0
    private var shaderKey = ""
    private var shaderCached: Shader? = null

    /** 上下文 (创建后由宿主注入) */
    fun setContext(c: Context) {
        ctxRef = c.applicationContext
    }

    private fun ctx(): Context? = ctxRef

    fun setColors(pageColor: Int, rightColor: Int) {
        applyColors(pageColor, rightColor, true)
    }

    /** 直接换色 (不做液态过渡) —— 开面板/重排等不该有动效的场合用 */
    fun setColorsInstant(pageColor: Int, rightColor: Int) {
        applyColors(pageColor, rightColor, false)
    }

    private fun applyColors(pageColor: Int, rightColor: Int, animate: Boolean) {
        val np = pageColor or -0x1000000
        val nr = rightColor or -0x1000000
        if (np == this.pageColor && nr == this.rightColor) {
            return
        }
        oldPc = this.pageColor
        oldRc = this.rightColor
        this.pageColor = np
        this.rightColor = nr
        if (animate) {
            startFlow()
        } else {
            try {
                flowAnim?.cancel()
            } catch (t: Throwable) {
                // 不崩
            }
            flow = 1f
        }
        invalidateSelf()
    }

    /** v408: 页色换色以"液态"漫入 —— 新色沿一道水波前缘自左向右铺开 */
    private fun startFlow() {
        try {
            flowAnim?.cancel()
            flow = 0f
            val a = ValueAnimator.ofFloat(0f, 1f)
            flowAnim = a
            a.duration = 460
            a.interpolator = DecelerateInterpolator(0.7f)
            a.addUpdateListener { an ->
                flow = an.animatedValue as Float
                invalidateSelf()
            }
            a.start()
        } catch (t: Throwable) {
            flow = 1f
        }
    }

    private fun effPageOf(c0: Int): Int {
        val pc = deepen(c0, 0.55f + 0.45f * lumPage / 100f, 0.9f)
        return if (lum >= 100) pc else deepen(pc, 0.70f + 0.30f * lum / 100f, 0.85f)
    }

    private fun effRightOf(r0: Int): Int =
        if (lum >= 100) r0
        else deepen(r0, 0.70f + 0.30f * lum / 100f, 0.85f)

    private fun shaderFor(pc: Int, rc: Int): Shader {
        val e = ext
        val k = pc.toString() + ":" + rc + ":" + w + ":" + h + ":" + e + ":" + mirrorZones
        if (k == shaderKey && shaderCached != null) {
            return shaderCached!!
        }
        val s = if (mirrorZones) {
            LinearGradient(
                0f, 0f, w.toFloat(), 0f,
                intArrayOf(rc, rc, pc, pc),
                floatArrayOf(0f, 1f - e, 1f - e * 0.45f, 1f),
                Shader.TileMode.CLAMP
            )
        } else {
            LinearGradient(
                0f, 0f, w.toFloat(), 0f,
                intArrayOf(pc, pc, rc, rc),
                floatArrayOf(0f, e * 0.45f, e, 1f),
                Shader.TileMode.CLAMP
            )
        }
        shaderKey = k
        shaderCached = s
        return s
    }

    private fun fillBase(c: Canvas, pc: Int, rc: Int) {
        paint.alpha = 255
        if (solidRight) {
            paint.shader = null
            paint.color = rc
        } else if (theme == 1) {
            paint.shader = null
            paint.color = if (solidStyle == 7 && solidBmp != null) rc else pc
        } else {
            paint.shader = shaderFor(pc, rc)
        }
        c.drawRoundRect(rf, corner, corner, paint)
    }

    /** 液态前缘: 自左向右推进的水波边界 (左 = 新色已覆盖区) */
    private fun liquidPath(): Path {
        flowPath.reset()
        val e = 1f - (1f - flow) * (1f - flow)
        val fx = rf.left + rf.width() * e
        val damp = 1f - Math.abs(flow - 0.5f) * 1.7f
        val amp = rf.width() * 0.05f * (if (damp > 0f) damp else 0f)
        val phase = flow * Math.PI.toFloat() * 2.2f
        val steps = 26
        flowPath.moveTo(rf.left - 2f, rf.top)
        for (i in 0..steps) {
            val y = rf.top + rf.height() * i / steps
            val x = fx + amp * sin(i.toFloat() / steps * Math.PI.toFloat() * 3f + phase)
            flowPath.lineTo(x, y)
        }
        flowPath.lineTo(rf.left - 2f, rf.bottom)
        flowPath.close()
        return flowPath
    }

    fun setCorner(px: Float) {
        corner = px
        invalidateSelf()
    }



    /** 主题: 0 渐变 / 1 纯色 */
    fun setTheme(t: Int) {
        theme = if (t == 1) 1 else 0
        invalidateSelf()
    }

    /** 侧栏窄条模式: 全幅右区色 (壁纸取色) */
    fun setSolidRight(s: Boolean) {
        if (solidRight != s) {
            solidRight = s
            cacheKey = ""
            invalidateSelf()
        }
    }

    /** v76: 悬浮羽化 (侧栏悬浮窄条专属; 配合 solidRight) */
    fun setRailFeather(on: Boolean, edgeLeft: Boolean) {
        if (railFeather != on || (on && railLeft != edgeLeft)) {
            railFeather = on
            railLeft = edgeLeft
            cacheKey = ""
            invalidateSelf()
        }
    }

    /** 侧栏居右分区镜像 (v35) */
    fun setMirrorZones(m: Boolean) {
        if (mirrorZones != m) {
            mirrorZones = m
            cacheKey = ""
            invalidateSelf()
        }
    }

    /** 左侧渐变延伸区宽度 (0.10..0.70; 分野滑杆) */
    fun setExtent(e: Float) {
        ext = max(0.10f, min(0.70f, e))
        invalidateSelf()
    }

    /** 纯色底图档: 0..6 七曜 / 7 自设 / 8..16 九州 */
    fun setSolidStyle(s: Int) {
        val v = if (s < 0) 0 else if (s > 16) 16 else s
        if (solidStyle != v) {
            solidStyle = v
            cacheKey = ""
            invalidateSelf()
        }
    }

    /** 自设底图图片: 传入 null 回到自定义颜色 */
    fun setSolidBitmap(b: Bitmap?) {
        if (solidBmp !== b) {
            solidBmp = b
            cacheKey = ""
            invalidateSelf()
        }
    }


    /** 实际绘出的左区页色 (供点缀取色) */
    fun effectivePage(): Int {
        val pc = deepen(pageColor, 0.55f + 0.45f * lumPage / 100f, 0.9f)
        return if (lum >= 100) pc else deepen(pc, 0.70f + 0.30f * lum / 100f, 0.85f)
    }

    /** 实际绘出的右区色 (供点缀/纹路取色) */
    fun effectiveRight(): Int =
        if (lum >= 100) rightColor
        else deepen(rightColor, 0.70f + 0.30f * lum / 100f, 0.85f)

    fun extent(): Float = if (theme == 1) 1f else ext

    private fun deepen(color: Int, f: Float, keep: Float): Int =
        Palette.deepen(color, f, keep)

    override fun draw(c: Canvas) {
        val b: Rect = bounds
        if (b.isEmpty) return
        rf.set(b.left.toFloat(), b.top.toFloat(), b.right.toFloat(), b.bottom.toFloat())
        w = b.width()
        h = b.height()
        var layer = -1
        if (alphaMul < 255) {
            layer = c.saveLayerAlpha(
                b.left.toFloat(), b.top.toFloat(),
                b.right.toFloat(), b.bottom.toFloat(), alphaMul
            )
        }
        val pc = effectivePage()
        val rc = effectiveRight()
        if (flow < 1f && (oldPc != pageColor || oldRc != rightColor)) {
            // 旧色铺满 -> 新色按水波前缘漫入 (页色区看上去像液体流过去)
            fillBase(c, effPageOf(oldPc), effRightOf(oldRc))
            val sv = c.save()
            c.clipPath(roundPath())
            c.clipPath(liquidPath(), Region.Op.INTERSECT)
            fillBase(c, pc, rc)
            c.restoreToCount(sv)
        } else {
            fillBase(c, pc, rc)
        }
        if (solidRight && railFeather) {
            drawRailFeather(c, rc)
        }
        if (theme == 1 && solidStyle == 7) {
            val bmp = solidBmp
            if (bmp != null) {
                val save = c.save()
                c.clipPath(roundPath())
                val bw = bmp.width.toFloat()
                val bh = bmp.height.toFloat()
                val sc = max(w / max(1f, bw), h / max(1f, bh))
                val dw = bw * sc
                val dh = bh * sc
                val bp = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
                c.drawBitmap(bmp, null, RectF(
                    (w - dw) / 2f, (h - dh) / 2f,
                    (w + dw) / 2f, (h + dh) / 2f
                ), bp)
                c.drawColor(0x20000000)
                c.restoreToCount(save)
            }
        }
        if (layer >= 0) {
            c.restoreToCount(layer)
        }
    }

    private fun roundPath(): Path {
        clipPath.reset()
        clipPath.addRoundRect(rf, corner, corner, Path.Direction.CW)
        return clipPath
    }


    /**
     * v76: 圆头羽化纹理 —— 羽轴沿条长 (竖向), 羽枝自羽轴伸向屏幕内侧
     * (圆头) 渐收: 中段浓、上下端淡, 羽尖端 = 圆头侧中部。
     */
    private fun drawRailFeather(c: Canvas, rc: Int) {
        try {
            val save = c.save()
            c.clipPath(roundPath())
            val fp = Paint(Paint.ANTI_ALIAS_FLAG)
            fp.style = Paint.Style.STROKE
            fp.strokeCap = Paint.Cap.ROUND
            val ink = Palette.lighten(rc, 0.34f)
            val left = railLeft
            // 羽轴: 贴缘侧 30% 宽处, 竖向全高
            val qx = if (left) w * 0.30f else w * 0.70f
            val tipX = if (left) w * 0.86f else w * 0.14f
            val y0 = h * 0.08f
            val y1 = h * 0.92f
            fp.strokeWidth = max(1.6f, w * 0.035f)
            fp.shader = LinearGradient(
                0f, y0, 0f, y1,
                intArrayOf(
                    (ink and 0x00FFFFFF) or 0x20000000,
                    (ink and 0x00FFFFFF) or 0x5C000000,
                    (ink and 0x00FFFFFF) or 0x20000000
                ),
                floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP
            )
            c.drawLine(qx, y0, qx, y1, fp)
            // 羽枝: 14 枚, 自羽轴伸向圆头侧
            fp.strokeWidth = max(1.1f, w * 0.022f)
            fp.shader = null
            val bp = Path()
            val n = 14
            for (i in 0 until n) {
                val t = (i + 0.5f) / n
                val y = y0 + (y1 - y0) * t
                val alpha = Math.round(0x52 * sin(Math.PI * t).toFloat())
                if (alpha < 0x0C) {
                    continue
                }
                fp.color = (ink and 0x00FFFFFF) or (alpha shl 24)
                val bend = (h * 0.055f) * (if (t < 0.5f) -1f else 1f) *
                        (0.35f + 1.3f * abs(t - 0.5f))
                bp.reset()
                bp.moveTo(qx, y)
                bp.quadTo(qx + (tipX - qx) * 0.55f, y + bend * 0.6f, tipX, y + bend)
                c.drawPath(bp, fp)
            }
            // 圆头羽尖柔光
            fp.shader = RadialGradient(
                tipX, h * 0.5f, w * 0.55f,
                intArrayOf(
                    (ink and 0x00FFFFFF) or 0x30000000,
                    (ink and 0x00FFFFFF) or 0x12000000,
                    0x00000000
                ),
                floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP
            )
            fp.style = Paint.Style.FILL
            fp.strokeWidth = 0f
            c.drawCircle(tipX, h * 0.5f, w * 0.55f, fp)
            c.restoreToCount(save)
        } catch (t: Throwable) {
            // 羽化绘制失败不影响底色
        }
    }

    override fun setAlpha(alpha: Int) {
        val a = if (alpha < 0) 0 else if (alpha > 255) 255 else alpha
        if (a != alphaMul) {
            alphaMul = a
            invalidateSelf()
        }
    }

    override fun setColorFilter(cf: ColorFilter?) {
        // 恒不透明底图, 不接外部滤镜
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT

    private fun clamp100(v: Int): Int = if (v < 0) 0 else if (v > 100) 100 else v
}
