package com.xianchuang

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.app.Dialog
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Vibrator
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.View.MeasureSpec
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * 分页栏 (舷窗 v12, 两种排版同构):
 * - 底部面板 (顶栏) = 横排: 比例-分 = 分页栏高度 (22..42dp);
 *   页签按面板横向区域权重均分, 全部可见;
 * - 侧栏窄条 = 纵排: 各页胶囊签竖排;
 * - 当前页 = 同色胶囊加粗白字 + 底部滑动指针 (无白框);
 * - 切换分页 = 指针 280ms 滑动 + 点击处水花环 + 本页三分损益音效;
 * - 长按后拖动 = 换序; 编辑态 (设定面板开) 单击 = 切页;
 * - 再点当前页签 = 展开/收拢 (侧栏窄条 <-> 完整面板);
 * v109: 取消 "+" 显示, 两窗口入口改由分页栏划动手势承担;
 * v110: 划动反馈收紧为 沿栏主导且划程 >=16dp 才激活, 轻漂点击仍按点击处理。
 *
 * v268: 整文件 Java -> Kotlin 移植 (逻辑一比一, 无行为变更)。
 */
class PageStrip(c: Context, callbacks: Callbacks) : FrameLayout(c) {

    interface Callbacks {
        fun onPageSelected(idx: Int)

        fun onPageStructureChanged()

        fun onOpenSettings()

        fun onAddPanel()

        fun onCurrentPillTapped()

        /** v40: "笔" 符号点按 —— 修改当前页名称 / 页色 */
        fun onPenTapped()
    }

    private val rail: LinearLayout
    private val indicator: Indicator
    private val splash: Splash
    private val cb: Callbacks? = callbacks
    private val ctx: Context = c
    private var pillH = 30
    private var chipAlpha = 255
    private var pills: Array<TextView?> = arrayOf()
    /** 纵向可用预算 px (PanelRoot 下发; 0 = 不限制) */
    private var railBudgetPx = 0
    /** 拖项悬停页签 (落页高亮) */
    private var hoverPage = -1
    /** true = 侧栏窄条纵排; false = 底部面板顶栏横排 */
    private var vertical = true
    private var editMode = false
    /** 侧栏折叠态 (窄条): 单击任意页签 = 展开到该页 */
    private var collapsed = false

    /** 排版方向 (纵排 = 侧栏窄条 / 横排 = 底部顶栏); 变化即重建 */
    fun setVertical(v: Boolean) {
        if (vertical != v) {
            vertical = v
            rebuild()
        }
    }

    /** 编辑态: 分页栏单击 = 切页 (v109 "+"/扳手位已撤, 两窗口入口 = 划动手势) */
    fun setEditMode(e: Boolean) {
        if (editMode != e) {
            editMode = e
            rebuild()
        }
    }

    /** 侧栏折叠态标记 (窄条): 影响单击行为 */
    fun setCollapsed(c: Boolean) {
        if (collapsed != c) {
            collapsed = c
            rebuild()
        }
    }

    /** 拖动换序状态
     *  v106: indHidden = 拖拽期间隐藏当前页指示 —— 拖拽时页签逐枚让位,
     *  指示仍钉在原槽位无意义; 松手/取消即恢复 */
    private var indHidden = false

    /** v106: 拖拽分页栏时隐藏/恢复当前页指示 */
    fun setIndicatorHidden(h: Boolean) {
        if (indHidden != h) {
            indHidden = h
            indicator.setHidden(h)
        }
    }

    // 拖动换序状态
    private var downIdx = -1
    private var downPos = 0f
    private var downAt = 0L
    private var moved = false
    private var dragging = false
    private var longPending = false
    // v40: 页签拖入设定面板 = 删除模式
    private var pillDelete = false
    // v30: 拖拽让位交互 —— 被拖页签跟手, 目标页签动画让入原位 (松手才提交)
    private var dragPill: View? = null
    private var pillDownX = 0f
    private var pillDownY = 0f
    private var hoverIdx = -1
    private var pillViews: Array<View?>? = null
    private var pillSlots: FloatArray? = null
    private val handler = Handler()

    private val longFire = Runnable {
        if (longPending && !moved && downIdx >= 0) {
            longPending = false
            // 编辑态长按 = 进入拖动 (可换序)
            dragging = true
            // v106: 拖拽开始隐藏当前页指示
            setIndicatorHidden(true)
            try {
                val vb = ctx.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
                vb?.vibrate(24)
            } catch (t: Throwable) {
                // 无振动器不碍事
            }
            // v40: 拖动期间全部页签恒显胶囊, 松手恢复原透明度
            styleAllPills(true)
            snapPills()
        }
    }

    init {
        rail = LinearLayout(c)
        rail.orientation = LinearLayout.VERTICAL
        rail.gravity = Gravity.CENTER_HORIZONTAL
        addView(rail, FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT))
        indicator = Indicator(c)
        indicator.isClickable = false
        addView(indicator, FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT))
        splash = Splash(c)
        splash.isClickable = false
        addView(splash, FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT))
        clipChildren = false
    }

    private fun dp(v: Float): Int = (v * ctx.resources.displayMetrics.density).roundToInt()

    /** 纵向可用预算 (PanelRoot 量定展开面板后下发; 页签过多时收缩块高保全部可见) */
    fun setRailBudget(px: Int) {
        railBudgetPx = if (px > 0) px else 0
    }

    /**
     * 量算修正 (v19 底栏应用列表根治): 底部模式分页栏以 WRAP_CONTENT 参与
     * 纵排量算 —— 指示器/水花两层 MATCH_PARENT 孙层在 WRAP 量算下按
     * "父可用高" 取值, 令分页栏把面板整高吃满, 下方应用列表被挤成 0 高。
     * 现在 WRAP 情形只按页签行本体量高, 指示器/水花按该高度精确补齐;
     * EXACTLY (侧栏窄条/展开, 高度由宿主锁定) 走原路径不变。
     */
    override fun onMeasure(wSpec: Int, hSpec: Int) {
        if (MeasureSpec.getMode(hSpec) == MeasureSpec.EXACTLY) {
            super.onMeasure(wSpec, hSpec)
            return
        }
        try {
            measureChildWithMargins(rail, wSpec, 0, hSpec, 0)
            val w = rail.measuredWidth + paddingLeft + paddingRight
            val h = rail.measuredHeight + paddingTop + paddingBottom
            setMeasuredDimension(resolveSize(suggestedMinimumWidth, wSpec),
                    resolveSize(max(h, suggestedMinimumHeight), hSpec))
            val innerH = measuredHeight - paddingTop - paddingBottom
            val innerW = measuredWidth - paddingLeft - paddingRight
            measureChildWithMargins(indicator,
                    MeasureSpec.makeMeasureSpec(innerW, MeasureSpec.EXACTLY), 0,
                    MeasureSpec.makeMeasureSpec(max(0, innerH), MeasureSpec.EXACTLY), 0)
            measureChildWithMargins(splash,
                    MeasureSpec.makeMeasureSpec(innerW, MeasureSpec.EXACTLY), 0,
                    MeasureSpec.makeMeasureSpec(max(0, innerH), MeasureSpec.EXACTLY), 0)
        } catch (t: Throwable) {
            super.onMeasure(wSpec, hSpec)
        }
    }

    /** 拖项悬停高亮 (目标页签放大) */
    fun setHoverPage(idx: Int) {
        if (idx == hoverPage) {
            return
        }
        if (hoverPage >= 0 && hoverPage < pills.size) {
            pills[hoverPage]?.let {
                it.scaleX = 1f
                it.scaleY = 1f
                it.alpha = 1f
            }
        }
        hoverPage = idx
        if (idx >= 0 && idx < pills.size) {
            // v47: 拖拽悬停 = 分页栏自身放大 (取消放大镜)
            pills[idx]?.let {
                it.scaleX = 1.22f
                it.scaleY = 1.22f
                it.alpha = 1f
            }
        }
    }

    /** 重建分页栏 (纵排/横排均只剩页签本身; v109 符号已全部撤出) */
    fun rebuild() {
        try {
            for (ja in jellyMap.values) {
                ja.cancel()
            }
        } catch (t: Throwable) {
            // 不崩
        }
        jellyMap.clear()
        rail.removeAllViews()
        rail.orientation = LinearLayout.VERTICAL
        rail.gravity = Gravity.CENTER_HORIZONTAL
        val n = Prefs.pageCount()
        val cur = Prefs.curTab()
        // 比例-分页 (v12): 纵排 = 块高预算收缩; 横排 = 分页栏高度 22..42dp
        pillH = if (vertical) fitPillH(n)
        else dp(22f + (20 * max(0, min(100, Prefs.ratioPage())) / 100f).roundToInt().toFloat())
        // v74: 分页栏字号调大 (12 -> 14 / 9 页 10.5 -> 12)
        val textSp = if (vertical) 14f else horizTextSp(n)
        chipAlpha = (255f * max(0, min(100, Prefs.lumPage())) / 100f).roundToInt()
        // v53/v109: 分页栏只剩页签本身
        pills = arrayOfNulls(n)
        for (i in 0 until n) {
            pills[i] = makePill(i, cur, textSp)
        }
        if (vertical) {
            for (i in 0 until n) {
                rail.addView(pills[i], pillLpV())
            }
        } else {
            try {
                rebuildHorizontal()
            } catch (t: Throwable) {
                // 兜底: 简单一行 (签固定宽居中), 分页栏恒不空
                rail.removeAllViews()
                val row = LinearLayout(ctx)
                row.orientation = LinearLayout.HORIZONTAL
                row.gravity = Gravity.CENTER_VERTICAL
                for (i in 0 until n) {
                    row.addView(pills[i], pillLpH(dp(34f)))
                }
                rail.addView(row, LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, dp(38f)))
            }
        }
        // 指针对齐当前签 (布局后定位; 切页时滑动动画)
        post { alignIndicator(!vertical && lastCur >= 0 && lastCur != cur) }
        lastCur = cur
    }

    private var lastCur = -1

    /**
     * 横排 (底部顶栏): 比例-分 = 分页栏高度 (块高在 rebuild 定);
     * v58: 页签按 面板横向区域 / 分页数 权重均分。
     */
    private fun rebuildHorizontal() {
        val n = pills.size
        val gap = dp(4f)
        val row = LinearLayout(ctx)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        for (i in 0 until n) {
            val plp = LinearLayout.LayoutParams(0, pillH, 1f)
            plp.leftMargin = if (i == 0) 0 else gap / 2
            plp.rightMargin = gap / 2
            row.addView(pills[i], plp)
        }
        val hlp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT)
        hlp.topMargin = dp(2f)
        hlp.bottomMargin = dp(5f)
        hlp.leftMargin = dp(4f)
        hlp.rightMargin = dp(4f)
        rail.addView(row, hlp)
    }

    private fun pillLpV(): LinearLayout.LayoutParams {
        // v25: 侧栏纵排间距收紧 (上下 4dp -> 2dp, 左右 4dp -> 2dp)
        val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, pillH)
        lp.topMargin = dp(2f)
        lp.bottomMargin = dp(2f)
        lp.leftMargin = dp(2f)
        lp.rightMargin = dp(2f)
        return lp
    }

    private fun pillLpH(width: Int): LinearLayout.LayoutParams {
        val lp = LinearLayout.LayoutParams(width, pillH)
        lp.topMargin = dp(2f)
        return lp
    }

    /**
     * 纵排胶囊块高: 有纵向预算时收缩块高 (最低 22dp) 保证全部页签完整可见。
     */
    private fun fitPillH(n: Int): Int {
        var h = dp(28f)
        if (railBudgetPx > 0 && n > 0) {
            val block = (railBudgetPx - dp(2f)) / n - dp(4f)
            h = max(dp(22f), block)
        }
        return h
    }

    /** 横排字号 (v74 调大): 9 页及以上 12sp, 其余 14sp */
    private fun horizTextSp(n: Int): Float = if (n >= 9) 12f else 14f

    private fun makePill(i: Int, cur: Int, textSp: Float): TextView {
        val label = TextView(ctx)
        // 侧栏模式 (纵排) 也显示页签名称 (v14 恢复显示)
        label.text = Prefs.pageName(i)
        // v41: 页签文字挂全局字体
        label.typeface = FontKit.current(ctx)
        label.setTextSize(textSp)
        label.gravity = Gravity.CENTER
        label.isSingleLine = true
        label.setPadding(dp(2f), 0, dp(2f), 0)
        stylePill(label, i, i == cur)
        label.setOnTouchListener { v, ev -> pillTouch(v, i, ev) }
        return label
    }

    /** 胶囊签外观: 全部 = 各自页色胶囊 + 白字; 当前页 = 加粗白字 */
    private fun stylePill(pill: TextView, i: Int, isCur: Boolean) {
        val g = GradientDrawable()
        g.cornerRadius = pillH / 2f
        val page = Prefs.pageColor(ctx, i)
        g.setColor((pillAlpha() shl 24) or (page and 0x00FFFFFF))
        pill.setTextColor(0xFFFFFFFF.toInt())
        pill.paint.isFakeBoldText = isCur
        pill.background = g
    }

    // v40: 拖动中全部页签恒显胶囊 (签透明/沉浸下排序拖动仍可见)
    private var pillOpaque = false

    /** 拖动期间胶囊底透明度提升 (>=232), 平时 = 签透明度设定 */
    private fun pillAlpha(): Int = if (pillOpaque) max(chipAlpha, 232) else chipAlpha

    /** 全部页签统一重刷胶囊底 (拖动加显 / 松手恢复) */
    private fun styleAllPills(opaque: Boolean) {
        pillOpaque = opaque
        try {
            val cur = Prefs.curTab()
            for (i in pills.indices) {
                pills[i]?.let { stylePill(it, i, i == cur) }
            }
        } catch (t: Throwable) {
            // 不崩
        }
    }

    /**
     * 统一手势:
     * - 编辑态: 长按后拖动 = 换序; 单击 = 切页;
     * - 非编辑态: 单击 = 选页 (再点当前页 = 展开/收拢);
     *   划动 = 沿栏划过 (液态果冻 + 管弦音效), 划程超过阈值:
     *   纵排 上划 = 设定面板 / 下划 = 添加应用窗口; 横排 左划/右划同理。
     */
    private fun pillTouch(v: View, i: Int, ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downIdx = i
                downPos = if (vertical) ev.rawY else ev.rawX
                downAt = System.currentTimeMillis()
                moved = false
                dragging = false
                longPending = editMode
                // v109: 划动手势起点
                swipeX = ev.rawX
                swipeY = ev.rawY
                swipeJellyIdx = -1
                // v110: 划动反馈未激活
                swipeEngaged = false
                // v30: 让位交互登记
                dragPill = v
                pillDownX = ev.rawX
                pillDownY = ev.rawY
                hoverIdx = -1
                handler.removeCallbacks(longFire)
                if (editMode) {
                    handler.postDelayed(longFire, 420)
                }
                v.parent?.requestDisallowInterceptTouchEvent(true)
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                val d = abs((if (vertical) ev.rawY else ev.rawX) - downPos)
                if (!moved && d > dp(10f)) {
                    moved = true
                    longPending = false
                    handler.removeCallbacks(longFire)
                }
                // v110: 非编辑态划动 = 液态果冻 + 箜篌音效
                if (!editMode && moved && !dragging) {
                    val sax = ev.rawX - swipeX
                    val say = ev.rawY - swipeY
                    val along = if (vertical) say else sax
                    val cross = if (vertical) sax else say
                    if (!swipeEngaged && abs(along) >= dp(16f)
                            && abs(along) > abs(cross)) {
                        swipeEngaged = true
                    }
                    if (swipeEngaged) {
                        swipeFeedback(ev)
                    }
                }
                // 仅编辑态且长按已触发才拖动换序
                if (moved && dragging && downIdx >= 0) {
                    // v40: 页签拖入设定面板 = 删除模式 (提示 + 不做让位)
                    val del = ctx is PanelActivity
                            && (ctx as PanelActivity).pointInSheet(ev.rawX, ev.rawY)
                    if (del != pillDelete) {
                        pillDelete = del
                        if (ctx is PanelActivity) {
                            (ctx as PanelActivity).showDragDelete(del, ev.rawX, ev.rawY)
                        }
                    }
                    dragPill?.let { dp2 ->
                        dp2.translationX = if (vertical) 0f else ev.rawX - pillDownX
                        dp2.translationY = if (vertical) ev.rawY - pillDownY else 0f
                    }
                    if (pillDelete) {
                        if (ctx is PanelActivity) {
                            (ctx as PanelActivity).showDragDelete(true, ev.rawX, ev.rawY)
                        }
                        return true
                    }
                    // v30: 让位交互 —— 页签本体跟手, 压到目标页中心时目标页动画让入本位
                    val target = if (vertical) pillIndexAt(ev.rawY)
                    else pillIndexAtX(ev.rawX)
                    if (target >= 0 && target != downIdx) {
                        if (target != hoverIdx) {
                            // v103: 让位目标变更时先把上一枚目标页签复位
                            val pv = pillViews
                            if (hoverIdx >= 0 && pv != null && hoverIdx < pv.size) {
                                pv[hoverIdx]?.animate()?.translationX(0f)
                                        ?.translationY(0f)?.setDuration(120)?.start()
                            }
                            hoverIdx = target
                            previewSwap(downIdx, target)
                        }
                    } else if (hoverIdx != -1) {
                        hoverIdx = -1
                        resetSwapPreview()
                    }
                }
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                handler.removeCallbacks(longFire)
                longPending = false
                val wasDrag = dragging
                val committed = hoverIdx
                val wasDelete = pillDelete && wasDrag
                pillDelete = false
                if (ctx is PanelActivity) {
                    (ctx as PanelActivity).showDragDelete(false, 0f, 0f)
                }
                // v40: 拖动结束恢复页签原透明度
                if (wasDrag) {
                    styleAllPills(false)
                    // v106: 松手恢复当前页指示
                    setIndicatorHidden(false)
                }
                dragging = false
                hoverIdx = -1
                dragPill = null
                pillViews = null
                pillSlots = null
                val tapped = downIdx
                downIdx = -1
                if (wasDrag) {
                    // v40: 划到设定面板松手 = 删除该分页 (首页不可删); 否则提交换序
                    if (wasDelete) {
                        val nm = Prefs.pageName(tapped)
                        if (Prefs.deletePage(tapped)) {
                            Toast.makeText(ctx,
                                    LangKit.f("已删除分页 {0}, 后续各页已前移", nm),
                                    Toast.LENGTH_SHORT).show()
                            cb?.onPageStructureChanged()
                            try {
                                (ctx as PanelActivity).onPanelPageSwitched()
                            } catch (tS: Throwable) {
                                // 设定面板未开则跳过
                            }
                            return true
                        }
                        Toast.makeText(ctx, LangKit.t("该分页无法删除 (首页不可删)"),
                                Toast.LENGTH_SHORT).show()
                        rebuild()
                    } else if (committed >= 0 && tapped >= 0 && committed != tapped) {
                        swapPages(tapped, committed)
                    } else {
                        rebuild()
                    }
                }
                if (!wasDrag) {
                    // v109: 分页栏划动手势 (非编辑态) —— 沿栏划程 >=34dp 即开对应窗口
                    if (!editMode && moved && ev.actionMasked == MotionEvent.ACTION_UP
                            && tapped >= 0) {
                        val ax = ev.rawX - swipeX
                        val ay = ev.rawY - swipeY
                        val along = if (vertical) ay else ax
                        val cross = if (vertical) ax else ay
                        if (abs(along) >= dp(34f) && abs(along) >= abs(cross)) {
                            // v360: 划动不再打开 添加捷径 面板 —— 沿栏两向
                            // (底栏左/右、侧栏上/下) 一律开 设定面板
                            cb?.onOpenSettings()
                            return true
                        }
                    }
                }
                if (!wasDrag && ev.actionMasked == MotionEvent.ACTION_UP && tapped >= 0
                        && (!moved || (!editMode && !swipeEngaged))) {
                    if (editMode) {
                        // v31: 编辑态单击 = 切页, 当前页不动作
                        if (Prefs.curTab() != tapped) {
                            Prefs.curTab(tapped)
                            cb?.onPageSelected(tapped)
                        }
                        return true
                    }
                    // 点击: 切页 (再点当前页 = 展开/收拢); 音效 = 本页三分损益五音
                    splashAt(v)
                    Sfx.page(ctx, tapped)
                    if (collapsed && !editMode) {
                        // 侧栏折叠态: 单击任意页签 = 展开快捷方式列表到该页
                        Prefs.curTab(tapped)
                        cb?.onCurrentPillTapped()
                    } else if (Prefs.curTab() == tapped) {
                        cb?.onCurrentPillTapped()
                    } else {
                        Prefs.curTab(tapped)
                        cb?.onPageSelected(tapped)
                    }
                } else if (wasDrag) {
                    cb?.onPageStructureChanged()
                }
                return true
            }
            else -> return true
        }
    }

    /** 页签拖拽起拍 (v30): 快照页签视图与槽位坐标 (提交前仅视觉换位) */
    private fun snapPills() {
        try {
            val n = max(1, Prefs.pageCount())
            pillViews = arrayOfNulls(n)
            pillSlots = FloatArray(n)
            if (vertical) {
                // v40: 直接取页签视图
                for (i in 0 until n) {
                    val ch = pills[i]
                    pillViews!![i] = ch
                    pillSlots!![i] = if (ch != null) ch.top.toFloat() else 0f
                }
            } else {
                for (i in 0 until n) {
                    if (i >= pills.size) {
                        break
                    }
                    pillViews!![i] = pills[i]
                    pillSlots!![i] = if (pills[i] != null) pills[i]!!.left.toFloat() else 0f
                }
            }
        } catch (t: Throwable) {
            pillViews = null
        }
    }

    /** 让位预览 (v30): 目标页签动画让入被拖页签的原槽位 (松手才提交) */
    private fun previewSwap(a: Int, b: Int) {
        try {
            val views = pillViews ?: return
            val slots = pillSlots ?: return
            if (a < 0 || b < 0 || a >= views.size || b >= views.size) {
                return
            }
            val vb = views[b] ?: return
            val d = slots[a] - slots[b]
            vb.animate().translationX(if (vertical) 0f else d)
                    .translationY(if (vertical) d else 0f)
                    .setDuration(140)
                    .setInterpolator(DecelerateInterpolator()).start()
        } catch (t: Throwable) {
            // 不崩
        }
    }

    /** 复位让位预览 (回中/松手未换) */
    private fun resetSwapPreview() {
        try {
            val views = pillViews ?: return
            for (pv in views) {
                if (pv != null && (pv.translationX != 0f || pv.translationY != 0f)) {
                    pv.animate().translationX(0f).translationY(0f)
                            .setDuration(120).start()
                }
            }
        } catch (t: Throwable) {
            // 不崩
        }
    }

    // ---- v109/v110: 分页栏划动手势 (液态果冻 + 箜篌音效 + 两窗口入口) ----
    /** 划动起点 (屏幕坐标) */
    private var swipeX = 0f
    private var swipeY = 0f
    /** 上一次果冻触发的胶囊下标 (-1 = 尚未触发) */
    private var swipeJellyIdx = -1
    /** v110: 划动反馈是否已激活 */
    private var swipeEngaged = false
    /** 进行中的果冻动画 (按胶囊视图登记, 重建时统一取消) */
    private val jellyMap = HashMap<View, ValueAnimator>()

    /** 划过胶囊反馈: 命中页签逐枚果冻摆动 + 箜篌音效 (同枚不重复触发) */
    private fun swipeFeedback(ev: MotionEvent) {
        try {
            val idx = if (vertical) pillIndexAt(ev.rawY) else pillIndexAtX(ev.rawX)
            if (idx < 0 || idx >= pills.size) {
                return
            }
            val pill = pills[idx] ?: return
            if (idx != swipeJellyIdx) {
                swipeJellyIdx = idx
                jelly(pill)
                Sfx.orch(ctx, idx)
            }
        } catch (t: Throwable) {
            // 不崩
        }
    }

    /**
     * 液态果冻摆动: 挤压-回弹阻尼振荡 (scaleX/scaleY 反相, 体积近似守恒),
     * 460ms 内衰减归位。
     */
    private fun jelly(v: View) {
        try {
            jellyMap[v]?.let {
                it.cancel()
                jellyMap.remove(v)
            }
            val a = ValueAnimator.ofFloat(0f, 1f)
            a.duration = 460
            a.addUpdateListener { an ->
                try {
                    val t = an.animatedValue as Float
                    val decay = Math.exp(-3.6 * t.toDouble()).toFloat()
                    val wob = Math.sin(t.toDouble() * Math.PI * 3.0).toFloat()
                    v.scaleX = 1f + 0.30f * decay * wob
                    v.scaleY = 1f - 0.24f * decay * wob
                } catch (t2: Throwable) {
                    // 不崩
                }
            }
            a.addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(an: Animator) {
                    try {
                        v.scaleX = 1f
                        v.scaleY = 1f
                    } catch (t2: Throwable) {
                        // 不崩
                    }
                    jellyMap.remove(v)
                }
            })
            jellyMap[v] = a
            a.start()
        } catch (t: Throwable) {
            // 不崩
        }
    }

    private fun pillIndexAt(rawY: Float): Int {
        try {
            val ol = IntArray(2)
            rail.getLocationOnScreen(ol)
            val y = rawY - ol[1]
            val n = pills.size
            if (n == 0 || pills[0] == null) {
                return -1
            }
            // v40: 直接按页签视图纵向区间命中
            for (i in 0 until n) {
                val p = pills[i] ?: continue
                if (y < p.bottom) {
                    return i
                }
            }
            return n - 1
        } catch (t: Throwable) {
            return -1
        }
    }

    /** 屏幕 X -> 胶囊签下标 (横排) */
    private fun pillIndexAtX(rawX: Float): Int {
        if (pills.isEmpty() || pills[0] == null) {
            return -1
        }
        val row = pills[0]!!.parent as ViewGroup
        val rl = IntArray(2)
        row.getLocationOnScreen(rl)
        val x = rawX - rl[0]
        for (i in pills.indices) {
            val tv = pills[i] ?: continue
            val left = tv.left
            val right = left + tv.width
            if (x >= left && x < right && tv.width > 0) {
                return i
            }
        }
        return if (rawX >= rl[0]) pills.size - 1 else 0
    }

    /** 屏幕坐标 -> 页签下标 (快捷方式拖动落页命中; 沿轴 18dp 容差) */
    fun pageIndexAtScreen(rawX: Float, rawY: Float): Int {
        try {
            if (pills.isEmpty() || pills[0] == null) {
                return -1
            }
            val sl = IntArray(2)
            getLocationOnScreen(sl)
            // v35: 横向容差收窄 18dp -> 4dp
            val pad = dp(4f).toFloat()
            val padAxis = dp(18f).toFloat()
            if (rawX < sl[0] - pad || rawX > sl[0] + width + pad) {
                return -1
            }
            if (vertical) {
                if (rawY < sl[1] - padAxis || rawY > sl[1] + height + padAxis) {
                    return -1
                }
                return pillIndexAt(rawY)
            }
            val row = pills[0]!!.parent as ViewGroup
            val rl = IntArray(2)
            row.getLocationOnScreen(rl)
            if (rawY < rl[1] - pad || rawY > rl[1] + row.height + pad) {
                return -1
            }
            return pillIndexAtX(rawX)
        } catch (t: Throwable) {
            return -1
        }
    }

    /**
     * 屏幕坐标 -> 页签下标 (v51 紧凑命中: 仅认页签胶囊本体, 无容差)——
     * 拖拽松手的提交判定专用。
     */
    fun pageIndexAtScreenTight(rawX: Float, rawY: Float): Int {
        try {
            for (i in pills.indices) {
                val tv = pills[i] ?: continue
                if (tv.width <= 0 || tv.height <= 0) {
                    continue
                }
                val pl = IntArray(2)
                tv.getLocationOnScreen(pl)
                if (rawX >= pl[0] && rawX <= pl[0] + tv.width
                        && rawY >= pl[1] && rawY <= pl[1] + tv.height) {
                    return i
                }
            }
            return -1
        } catch (t: Throwable) {
            return -1
        }
    }

    /** 交换两页数据 (名/色/页项), 当前页索引跟随; 原位刷新两枚胶囊签 (保触摸流) */
    private fun swapPages(a: Int, b: Int) {
        if (a < 0 || b < 0 || a == b) {
            return
        }
        val na = Prefs.pageName(a)
        val nb = Prefs.pageName(b)
        Prefs.pageName(a, nb)
        Prefs.pageName(b, na)
        val ca = Prefs.pageColor(ctx, a)
        val cb2 = Prefs.pageColor(ctx, b)
        Prefs.pageColor(a, cb2)
        Prefs.pageColor(b, ca)
        val ia = Prefs.pageItems(a)
        val ib = Prefs.pageItems(b)
        Prefs.pageItems(a, ib)
        Prefs.pageItems(b, ia)
        val cur = Prefs.curTab()
        if (cur == a) {
            Prefs.curTab(b)
        } else if (cur == b) {
            Prefs.curTab(a)
        }
        refreshPill(a)
        refreshPill(b)
    }

    /** 原位刷新一枚胶囊签 (文本/底色/重绑触摸下标; 签从 pills[] 取) */
    private fun refreshPill(pageIdx: Int) {
        if (pageIdx < 0 || pageIdx >= pills.size) {
            return
        }
        val tv = pills[pageIdx] ?: return
        val isCur = Prefs.curTab() == pageIdx
        tv.text = Prefs.pageName(pageIdx)
        stylePill(tv, pageIdx, isCur)
        tv.setOnTouchListener { v, ev -> pillTouch(v, pageIdx, ev) }
        post { alignIndicator(false) }
    }

    private fun splashAt(v: View) {
        val cl = IntArray(2)
        val ol = IntArray(2)
        v.getLocationOnScreen(cl)
        getLocationOnScreen(ol)
        splash.fire(cl[0] - ol[0] + v.width / 2f,
                cl[1] - ol[1] + v.height / 2f)
    }

    /** 指针对齐当前签 (布局后调用; animate = 切页滑动) */
    private fun alignIndicator(animate: Boolean) {
        val cur = Prefs.curTab()
        if (cur < 0 || cur >= pills.size) {
            return
        }
        val tv = pills[cur] ?: return
        if (tv.width <= 0) {
            return
        }
        val cl = IntArray(2)
        val ol = IntArray(2)
        tv.getLocationOnScreen(cl)
        getLocationOnScreen(ol)
        val cx = cl[0] - ol[0] + tv.width / 2f
        val bottom = cl[1] - ol[1] + tv.height
        val w = max(dp(14f).toFloat(), tv.width * 0.5f)
        if (vertical) {
            // 侧栏 = 当前签身后抹痕云团 (无指针杆)
            indicator.targetSmear(cl[0] - ol[0] + tv.width / 2f,
                    cl[1] - ol[1] + tv.height / 2f,
                    (tv.width + dp(8f)).toFloat(), (tv.height + dp(3f)).toFloat(), animate)
        } else {
            indicator.target(cx, bottom + dp(2.5f).toFloat(), w, dp(3f).toFloat(), animate)
        }
    }

    /**
     * 当前页指示 (280ms 滑动): 底部 = 当前签下方圆角短杆; 侧栏 = 签身抹痕云团
     * (羽化径向渐变 + 细蓝环, 无指针杆)。
     */
    internal class Indicator(c: Context) : View(c) {
        private var tx = -1f
        private var ty = 0f
        private var tw = 0f
        private var th = 0f
        private var curX = -1f
        private var curY = 0f
        private var vert = false
        private var smear = false
        /** v106: 拖拽期间隐藏 (当前页线框/抹痕不跟手, 拖拽中不画) */
        private var hidden = false
        private var sw = 0f
        private var sh = 0f
        private var anim: ValueAnimator? = null
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)

        /** v106: 隐藏开关 (变化即取消动画并重绘; 复位后由宿主重放定位) */
        fun setHidden(h: Boolean) {
            if (hidden != h) {
                hidden = h
                if (h) {
                    anim?.cancel()
                }
                invalidate()
            }
        }

        fun target(cx: Float, cy: Float, w: Float, h: Float, animate: Boolean) {
            vert = false
            smear = false
            tx = cx
            ty = cy
            tw = w
            th = h
            animateTo(animate)
        }

        fun targetVertical(cy: Float, cx: Float, w: Float, h: Float, animate: Boolean) {
            vert = true
            smear = false
            tx = cx
            ty = cy
            tw = h
            th = w
            animateTo(animate)
        }

        /** 侧栏抹痕云团 (中心 = 当前签中心, 尺寸 = 签身 + 余量) */
        fun targetSmear(cx: Float, cy: Float, w: Float, h: Float, animate: Boolean) {
            vert = false
            smear = true
            tx = cx
            ty = cy
            sw = w
            sh = h
            tw = w
            th = h
            animateTo(animate)
        }

        private fun animateTo(animate: Boolean) {
            if (curX < 0 || !animate) {
                curX = tx
                curY = ty
                invalidate()
                return
            }
            val fromX = curX
            val fromY = curY
            anim?.cancel()
            val a = ValueAnimator.ofFloat(0f, 1f)
            anim = a
            a.duration = 280
            a.interpolator = DecelerateInterpolator(1.3f)
            a.addUpdateListener { an ->
                val t = an.animatedValue as Float
                curX = fromX + (tx - fromX) * t
                curY = fromY + (ty - fromY) * t
                invalidate()
            }
            a.start()
        }

        override fun onDraw(c: Canvas) {
            // v106: 拖拽中隐藏 (细蓝环 = 用户所称 "当前页线框")
            if (hidden || curX < 0 || tw <= 0) {
                return
            }
            if (smear) {
                // 抹痕云团: 径向羽化 (中心蓝, 向外淡出) + 细蓝环
                val r = max(sw, sh) * 0.62f
                p.shader = RadialGradient(curX, curY, max(1f, r), intArrayOf(
                        (INDICATOR_BLUE and 0x00FFFFFF) or 0x59000000,
                        (INDICATOR_BLUE and 0x00FFFFFF) or 0x2E000000,
                        (INDICATOR_BLUE and 0x00FFFFFF)), floatArrayOf(
                        0f, 0.62f, 1f), Shader.TileMode.CLAMP)
                p.style = Paint.Style.FILL
                c.drawRoundRect(curX - sw / 2f, curY - sh / 2f,
                        curX + sw / 2f, curY + sh / 2f, sh / 2f, sh / 2f, p)
                p.shader = null
                p.style = Paint.Style.STROKE
                p.strokeWidth = dpC(1.6f)
                p.color = (INDICATOR_BLUE and 0x00FFFFFF) or 0x8C000000.toInt()
                c.drawRoundRect(curX - sw / 2f, curY - sh / 2f,
                        curX + sw / 2f, curY + sh / 2f, sh / 2f, sh / 2f, p)
                p.style = Paint.Style.FILL
                return
            }
            p.color = INDICATOR_BLUE
            if (vert) {
                c.drawRoundRect(curX - th, curY - tw / 2f, curX, curY + tw / 2f,
                        th / 2f, th / 2f, p)
            } else {
                c.drawRoundRect(curX - tw / 2f, curY - th, curX + tw / 2f, curY,
                        th / 2f, th / 2f, p)
            }
        }

        private fun dpC(v: Float): Float = v * resources.displayMetrics.density

        override fun onTouchEvent(ev: MotionEvent?): Boolean = false
    }

    /** 点击水花环 (扩散 + 渐变内圈淡出) */
    internal class Splash(c: Context) : View(c) {
        private var sx = 0f
        private var sy = 0f
        private var sr = 0f
        private var st = 1f
        private var anim: ValueAnimator? = null
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)

        fun fire(x: Float, y: Float) {
            sx = x
            sy = y
            st = 0f
            anim?.cancel()
            val a = ValueAnimator.ofFloat(0f, 1f)
            anim = a
            a.duration = 520
            a.interpolator = DecelerateInterpolator(0.6f)
            a.addUpdateListener { an ->
                st = an.animatedValue as Float
                sr = dpC(16f) + dpC(78f) * st
                invalidate()
            }
            a.start()
        }

        private fun dpC(v: Float): Int = (v * resources.displayMetrics.density).roundToInt()

        override fun onDraw(c: Canvas) {
            if (st < 1f) {
                val a = (0x77 * (1f - st)).toInt()
                p.style = Paint.Style.STROKE
                p.strokeWidth = max(1f, dpC(2.2f) * (1f - st))
                p.color = (INDICATOR_BLUE and 0x00FFFFFF) or (a shl 24)
                c.drawCircle(sx, sy, sr, p)
                p.style = Paint.Style.FILL
                p.shader = RadialGradient(sx, sy, max(1f, sr), intArrayOf(
                        (INDICATOR_BLUE and 0x00FFFFFF) or ((0x55 * (1f - st)).toInt() shl 24),
                        (INDICATOR_BLUE and 0x00FFFFFF) or 0),
                        floatArrayOf(0f, 1f), Shader.TileMode.CLAMP)
                c.drawCircle(sx, sy, sr, p)
                p.shader = null
            }
        }

        override fun onTouchEvent(ev: MotionEvent?): Boolean = false
    }

    /** 弹窗输入框字色 (v26): v74 起底/字严格按系统亮暗, 这里再挂全局字体 */
    companion object {
        @JvmField
        val INDICATOR_BLUE = 0xFF5698C3.toInt()

        @JvmStatic
        fun applyDialogInkPublic(d: Dialog, et: EditText?) {
            try {
                val dark = Palette.isDialogDark(d)
                if (et != null) {
                    et.setTextColor(if (dark) 0xFFF2F5F9.toInt() else 0xFF16191D.toInt())
                    et.setHintTextColor(if (dark) 0xFF9AA3AD.toInt() else 0xFF7A848E.toInt())
                }
                try {
                    d.window?.decorView?.let { FontKit.applyTree(it) }
                } catch (t2: Throwable) {
                    // 不崩
                }
            } catch (t: Throwable) {
                // 不崩
            }
        }
    }
}
