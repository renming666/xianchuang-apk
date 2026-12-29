package com.xianchuang

import android.content.Context
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.view.MotionEvent
import android.view.View

/**
 * 面板内教程 (v192 重排): 首启不弹窗、不压暗面板 —— 说明文本与引线箭头
 * 直接画在真实面板上, 并按"页"排版: 每页一条手势, 轻点翻页, 翻完收起。
 *
 * v192 修两处:
 * 1. "划动" 那枚圈必须落在 **分页栏** 上 (此前按面板宽 10% 估算, 面板横排
 *    时这个点落在左侧图标上)。现在直接取 PageStrip 的实时矩形做指向点。
 * 2. 文本不再裸字压图标 —— 加一枚半透明胶囊底, 标题/说明/提示三行收在
 *    同一块里, 箭头从胶囊边缘连到指向点, 不再与图标标签糊成一片。
 */
class PanelTutorial : View {

    private val onDone: Runnable?
    private val panel: View?
    private val rail: View?
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rf = RectF()
    private val rr = RectF()
    private val line = Path()
    private val dens: Float

    private val titles = arrayOf("点击", "长按", "划动")
    private val descs = arrayOf(
        "打开应用；编辑态弹出选项",
        "小窗打开；编辑态拖动换位",
        "开设定面板；列表滚动"
    )

    private var page = 0

    constructor(c: Context, onDone: Runnable?) : this(c, null, null, onDone)

    constructor(c: Context, panel: View?, rail: View?, onDone: Runnable?) : super(c) {
        this.panel = panel
        this.rail = rail
        this.onDone = onDone
        dens = c.resources.displayMetrics.density
        isClickable = true
        p.typeface = Typeface.DEFAULT
    }

    private fun dp(v: Float): Float = v * dens

    private val loc = IntArray(2)
    private val selfLoc = IntArray(2)

    /**
     * v192: 目标视图在教程坐标系里的矩形 —— 必须走 getLocationInWindow。
     * 面板与教程层不是同一个父容器 (教程挂在 Activity 的 root、面板是它的
     * 子 View), 直接读 getLeft/getTop 得到的是相对各自父容器的坐标,
     * 会把 "划动" 的圈画到面板外面去。
     */
    private fun boundsOf(v: View?, minW: Float, out: RectF): Boolean {
        if (v == null || v.width <= minW || v.height <= minW) return false
        v.getLocationInWindow(loc)
        getLocationInWindow(selfLoc)
        val ox = (loc[0] - selfLoc[0]).toFloat()
        val oy = (loc[1] - selfLoc[1]).toFloat()
        out.set(ox, oy, ox + v.width, oy + v.height)
        return true
    }

    private fun panelRect(): RectF {
        if (!boundsOf(panel, dp(24f), rf)) {
            rf.set(0f, 0f, width.toFloat(), height.toFloat())
        }
        return rf
    }

    /** 分页栏矩形 (取不到 = 空矩形) */
    private fun railRect(pr: RectF): RectF {
        if (!boundsOf(rail, dp(8f), rr)) {
            rr.set(pr.left, pr.top, pr.left, pr.top)
        }
        return rr
    }

    override fun onDraw(c: Canvas) {
        if (page < 0 || page >= titles.size) return
        val pr = panelRect()
        val pw = pr.width()
        val ph = pr.height()
        if (pw <= 0 || ph <= 0) return
        val railR = railRect(pr)
        val hasRail = railR.width() > 0f && railR.height() > 0f

        // 内容区起点: 有分页栏时=栏底, 否则=面板上沿
        val top = if (hasRail) railR.bottom else pr.top + ph * 0.18f
        val gridH = Math.max(dp(60f), pr.bottom - top)
        val rowH = gridH / 2.4f

        val tx: Float
        val ty: Float
        when (page) {
            0 -> {
                tx = pr.left + pw * 0.50f
                ty = top + rowH * 0.42f
            }
            1 -> {
                tx = pr.left + pw * 0.24f
                ty = top + rowH * 0.42f
            }
            else -> {
                // 划动 = 分页栏本身 (v192 修正指向点)
                tx = if (hasRail) railR.centerX() else pr.left + pw * 0.12f
                ty = if (hasRail) railR.centerY() else pr.top + ph * 0.07f
            }
        }

        // 胶囊: 三行文字收在一枚半透明底上
        val bw = Math.min(Math.max(pw - dp(20f), dp(168f)), dp(300f))
        val bh = dp(66f)
        val bcx = tx.coerceIn(bw / 2f + dp(6f), width - bw / 2f - dp(6f))
        val below = page != 1
        var bcy = if (below) ty + rowH * 0.62f else ty - rowH * 0.62f
        bcy = bcy.coerceIn(bh / 2f + dp(8f), height - bh / 2f - dp(8f))
        rf.set(bcx - bw / 2f, bcy - bh / 2f, bcx + bw / 2f, bcy + bh / 2f)

        // 引线: 胶囊边缘 -> 指向点
        val fromY = if (bcy > ty) rf.top else rf.bottom
        val dir = if (bcy > ty) -1f else 1f
        line.reset()
        line.moveTo(tx.coerceIn(rf.left + dp(10f), rf.right - dp(10f)), fromY)
        line.cubicTo(
            tx, fromY + dir * dp(16f),
            tx, ty - dir * dp(20f),
            tx, ty - dir * dp(4f)
        )
        p.style = Paint.Style.STROKE
        p.strokeWidth = Math.max(1.2f, dp(1.3f))
        p.pathEffect = DashPathEffect(floatArrayOf(dp(4f), dp(3.4f)), 0f)
        p.color = 0xCCE8C98A.toInt()
        c.drawPath(line, p)
        p.pathEffect = null
        val ay = ty - dir * dp(4f)
        c.drawLine(tx, ay, tx - dp(5.5f), ay - dir * dp(7f), p)
        c.drawLine(tx, ay, tx + dp(5.5f), ay - dir * dp(7f), p)
        p.strokeWidth = Math.max(1.4f, dp(1.6f))
        p.color = 0x99E8C98A.toInt()
        c.drawCircle(tx, ty, dp(12f), p)

        // 胶囊底 + 细金边
        p.style = Paint.Style.FILL
        p.color = 0xE615181C.toInt()
        c.drawRoundRect(rf, dp(12f), dp(12f), p)
        p.style = Paint.Style.STROKE
        p.strokeWidth = Math.max(1f, dp(1f))
        p.color = 0x66E8C98A.toInt()
        c.drawRoundRect(rf, dp(12f), dp(12f), p)

        // 标题 + 说明 (左对齐, 竖排三行)
        p.style = Paint.Style.FILL
        p.textAlign = Paint.Align.LEFT
        val lx = rf.left + dp(12f)
        p.typeface = Typeface.DEFAULT_BOLD
        p.textSize = dp(14f)
        p.color = 0xFFF0D68C.toInt()
        c.drawText(titles[page], lx, rf.top + dp(24f), p)
        p.typeface = Typeface.DEFAULT
        p.textSize = dp(11.5f)
        p.color = 0xFFEDF1F5.toInt()
        c.drawText(descs[page], lx, rf.top + dp(43f), p)

        // 页码点 + 下一步提示 (第三行, 收在同一块胶囊里)
        val dotY = rf.top + dp(57f)
        for (i in 0 until titles.size) {
            p.style = Paint.Style.FILL
            p.color = if (i == page) 0xFFE8C98A.toInt() else 0x66E8C98A.toInt()
            c.drawCircle(lx + dp(2.6f) + dp(9f) * i, dotY,
                if (i == page) dp(3f) else dp(2.2f), p)
        }
        p.textSize = dp(10.5f)
        p.color = 0xCCEDF1F5.toInt()
        val tail = if (page == titles.size - 1) "轻点开始使用" else "轻点看下一条"
        c.drawText(tail, lx + dp(42f), dotY + dp(3.6f), p)
        p.textAlign = Paint.Align.LEFT
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (e.actionMasked == MotionEvent.ACTION_UP) {
            if (page < titles.size - 1) {
                page++
                invalidate()
            } else {
                close()
            }
            return true
        }
        return true
    }

    private fun close() {
        try {
            (parent as? android.view.ViewGroup)?.removeView(this)
        } catch (t: Throwable) {
            // 不崩
        }
        try {
            onDone?.run()
        } catch (t: Throwable) {
            // 不崩
        }
    }
}
