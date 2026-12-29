package com.xianchuang

import android.animation.ValueAnimator
import android.app.Activity
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sign
import kotlin.random.Random

/**
 * v256/v257: 设定面板 竖排弹幕 —— 每改一项设定, 按该属的"象"打出一句竖排军令。
 *
 * v265: 只保留 样式属 弹幕 (方位属 / 行列属 的弹幕一并移除):
 *  样式 = 风格(渲染形制) · 形状(物理拓扑) · 二十八宿(步天歌) + 通用句
 *
 * v257: 位置与走向跟着手指走 —— SettingsSheet.dispatchTouchEvent 每次把落点/
 * 位移喂给 track(); 出句时以最后落点为锚, 出在手指旁侧的空白 (手指在右半屏
 * 就出在其左, 反之在右), 并沿手指实际拖动方向滑出 (横拖横向滑, 竖拖上下沉,
 * 纯点按按落点所在的上下半区决定沉落或上浮)。2.2 秒淡出, 不接收触摸。
 */
object WarCry {

    private val LINES: Map<String, Array<String>> = mapOf(
            "样式" to arrayOf(
                    "甲胄既换，威仪自生",
                    "衣纹一缕，见其性情",
                    "整装列队，各具其形")
)

    /** 二十八宿 步天歌 (唐·王希明《丹元子步天歌》各宿起句, 按
     *  角亢氐房心尾箕斗牛女虚危室壁奎娄胃昴毕觜参井鬼柳星张翼轸 排列) */
    private val MANSIONS = arrayOf(
            "角宿·两星南北正直著",
            "亢宿·四星恰如弯弓状",
            "氐宿·四星似斗侧量米",
            "房宿·四星直下主明堂",
            "心宿·三星中央色最深",
            "尾宿·九星如钩苍龙尾",
            "箕宿·四星形状如簸箕",
            "斗宿·六星其状似北斗",
            "牛宿·六星近在河岸头",
            "女宿·四星如箕主嫁娶",
            "虚宿·上下各一如连珠",
            "危宿·三星不直旧先知",
            "室宿·两星上有离宫出",
            "壁宿·两星下头是霹雳",
            "奎宿·腰细头尖似破鞋",
            "娄宿·三星不匀近一头",
            "胃宿·三星鼎足河之次",
            "昴宿·七星一聚实不少",
            "毕宿·恰似爪叉八星出",
            "觜宿·三星相近作参蕊",
            "参宿·总有十星觜相侵",
            "井宿·八星横列河中净",
            "鬼宿·四星册方似木匮",
            "柳宿·八星曲头垂似柳",
            "星宿·七星如钩柳下生",
            "张宿·六星似轸在星傍",
            "翼宿·二十二星大难识",
            "轸宿·四星似张翼相近")

    /** 样式·风格 (渲染形制): 与军事无关, 只讲这一式怎么落笔、怎么成像 */
    private val STYLES = arrayOf(
            "去浮雕之影，留纯色之面",   // 扁平
            "勾线为界，留白为心",       // 描边
            "阴刻则沉其影，阳起则浮其形", // 雕刻
            "透光而生晕，映彩而流霞",   // 琉璃
            "芯亮而辉散，色艳而边虚",   // 霓虹
            "格点成其形，锯齿见其骨",   // 像素
            "细砂聚为面，微尘散作边",   // 颗粒
            "笔触留其拙，线尾曳其锋",   // 手绘
            "薄霜浮于表，冷光凝于边",   // 凝霜
            "枝枝分其脉，处处结其晶")   // 雾凇

    /** 样式·形状 (物理拓扑): 只讲轮廓怎么起、面怎么合 */
    private val SHAPES = arrayOf(
            "边无起止，面有中心",       // 圆盘
            "上圆如半月，下空作一门",   // 月门
            "底宽而承重，顶尖而破空",   // 圭锥
            "两端收而卷，中间展而平",   // 卷轴
            "角多而外张，体锐而内聚",   // 星辰
            "四角收而向内，四面张而向外", // 香菱
            "四边直而成界，八角折而含光", // 珑方
            "六边相衔无缝，众格共壁同形", // 蜂巢
            "一轴分而四出，四瓣合而一圆", // 四瓣
            "瓣密而边碎，心一而形繁",   // 千瓣
            "边曲而无角，体团而有弧",   // 云朵
            "上尖而下圆，面对而背平",   // 桃符
            "界虚而形散，形在而边无",   // 浮梦
            "骨交而成角，面张而受风",   // 纸鸢
            "一端束为轴，一端展为弧",   // 折扇
            "上下收为箍，中间鼓为腹",   // 灯笼
            "凸凹相咬合，块片自成图")   // 拼图

    private var lastAt = 0L
    private var lastSec = ""
    private var lastLine = ""

    // 手指轨迹 (屏幕 raw 坐标)
    private var downX = Float.NaN
    private var downY = Float.NaN
    private var curX = Float.NaN
    private var curY = Float.NaN
    private var stamp = 0L

    /** 记录手指落点与位移 (SettingsSheet.dispatchTouchEvent 每帧喂进来) */
    @JvmStatic
    fun track(ev: MotionEvent?) {
        if (ev == null) {
            return
        }
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = ev.rawX
                downY = ev.rawY
                curX = downX
                curY = downY
                stamp = System.currentTimeMillis()
            }
            MotionEvent.ACTION_MOVE, MotionEvent.ACTION_UP -> {
                curX = ev.rawX
                curY = ev.rawY
                stamp = System.currentTimeMillis()
            }
        }
    }

    @JvmStatic
    fun say(ctx: Context?, sec: String?) {
        if (ctx == null || sec == null || sec.isEmpty()) {
            return
        }
        val arr = LINES[sec] ?: return
        show(ctx, sec, pick(sec, arr))
    }

    /** 样式属·二十八宿: 打出《步天歌》该宿起句 (idx<0 = 无点缀) */
    @JvmStatic
    fun mansion(ctx: Context?, idx: Int) {
        if (ctx == null) {
            return
        }
        // v349: 点缀选「无」(idx<0) 不再回落到通用句 —— 干脆不出弹幕
        if (idx < 0) {
            return
        }
        if (idx >= MANSIONS.size) {
            say(ctx, "样式")
            return
        }
        show(ctx, "宿", MANSIONS[idx])
    }

    /** 样式属·风格/形状: 按渲染形制或物理拓扑出对仗句 (不涉军旅) */
    @JvmStatic
    fun look(ctx: Context?, style: Boolean, idx: Int) {
        if (ctx == null) {
            return
        }
        val table = if (style) STYLES else SHAPES
        if (idx < 0 || idx >= table.size) {
            return
        }
        show(ctx, if (style) "样式·风格" else "样式·形状", table[idx])
    }

    private fun pick(sec: String, arr: Array<String>): String {
        if (arr.size == 1) {
            return arr[0]
        }
        var s = arr[Random.nextInt(arr.size)]
        if (s == lastLine) {
            s = arr[(arr.indexOf(s) + 1) % arr.size]
        }
        return s
    }

    private fun show(ctx: Context, sec: String, line: String) {
        val act = ctx as? Activity ?: return
        val now = System.currentTimeMillis()
        if (sec == lastSec && now - lastAt < 380L) {
            return
        }
        lastAt = now
        lastSec = sec
        lastLine = line
        val root = act.window?.decorView as? ViewGroup ?: return
        val color = try {
            Palette.monetAccent(act)
        } catch (t: Throwable) {
            Color.WHITE
        }
        val col = Column(act, line, color)
        val lp = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.TOP or Gravity.START)
        root.addView(col, lp)

        // 若这一下仍在 700ms 内, 就用它的落点与位移; 否则回落到面板中上部
        val fresh = stamp > 0 && now - stamp < 700L && !curX.isNaN()
        val dx = if (fresh && !downX.isNaN()) curX - downX else 0f
        val dy = if (fresh && !downY.isNaN()) curY - downY else 0f
        val tx = if (fresh) curX else -1f
        val ty = if (fresh) curY else -1f

        col.post {
            val rw = root.width.toFloat()
            val rh = root.height.toFloat()
            val cw = col.width.toFloat()
            val ch = col.height.toFloat()
            val loc = IntArray(2)
            root.getLocationOnScreen(loc)
            val px = if (tx >= 0f) tx - loc[0] else rw * 0.42f
            val py = if (ty >= 0f) ty - loc[1] else rh * 0.16f

            // 手指在右半屏 -> 出句落在其左; 反之落在其右 (避开手指与控件)
            var x = if (px > rw * 0.52f) px - cw - dp(act, 18f) else px + dp(act, 18f)
            var y = py - ch / 2f
            x = max(dp(act, 6f), min(rw - cw - dp(act, 6f), x))
            y = max(dp(act, 6f), min(rh - ch - dp(act, 6f), y))
            col.translationX = x
            col.translationY = y

            // 走向 = 手指实际拖动方向: 横拖横向滑, 竖拖上下沉;
            // 位移不足 8dp 视为点按, 按落点上下半区决定沉落/上浮
            val th = 8f * act.resources.displayMetrics.density
            var vx = 0f
            var vy = 0f
            if (abs(dx) > th || abs(dy) > th) {
                if (abs(dx) > abs(dy)) {
                    vx = sign(dx) * rw * 0.10f
                } else {
                    vy = sign(dy) * rh * 0.10f
                }
            } else {
                vy = if (py < rh / 2f) rh * 0.08f else -rh * 0.08f
            }
            col.alpha = 0f
            val anim = ValueAnimator.ofFloat(0f, 1f)
            anim.duration = 2200L
            anim.addUpdateListener { a ->
                val f = (a.animatedValue as Float)
                col.translationX = x + vx * f
                col.translationY = y + vy * f
                col.alpha = when {
                    f < 0.14f -> f / 0.14f
                    f > 0.66f -> max(0f, (1f - f) / 0.34f)
                    else -> 1f
                }
            }
            anim.start()
            col.postDelayed({
                (col.parent as? ViewGroup)?.removeView(col)
            }, 2400L)
        }
    }

    private fun dp(c: Context, v: Float): Float = v * c.resources.displayMetrics.density

    /** 两色按比例混 (t=0 取 a, t=1 取 b) */
    private fun mix(a: Int, b: Int, t: Float): Int {
        val k = max(0f, min(1f, t))
        return Color.rgb(
                (Color.red(a) * (1f - k) + Color.red(b) * k).toInt(),
                (Color.green(a) * (1f - k) + Color.green(b) * k).toInt(),
                (Color.blue(a) * (1f - k) + Color.blue(b) * k).toInt())
    }

    /** 竖排一栏: 一字一行, 自上而下 */
    private class Column(c: Context, private val text: String, color: Int) : View(c) {

        private val density = resources.displayMetrics.density

        private fun dp(v: Float): Float = v * density

        private val size = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 15f,
                resources.displayMetrics)

        private val step = size * 1.16f

        private val pad = dp(4f)

        // v260: 墨色调淡 —— 强调色先向白提亮 45%, 再压到 62% 不透明度,
        // 落在深底上仍可读, 又不抢控件的视线
        private val inkRgb = mix(color, Color.WHITE, 0.45f)

        private val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = Color.argb(158, Color.red(inkRgb),
                    Color.green(inkRgb), Color.blue(inkRgb))
            textSize = size
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            setShadowLayer(dp(7f), 0f, 0f,
                    Color.argb(70, Color.red(inkRgb),
                            Color.green(inkRgb), Color.blue(inkRgb)))
        }

        private val rule = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = Color.argb(44, Color.red(inkRgb),
                    Color.green(inkRgb), Color.blue(inkRgb))
            strokeWidth = dp(1.1f)
        }

        init {
            setLayerType(LAYER_TYPE_SOFTWARE, null)
        }

        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            val w = (size * 1.7f + pad * 2f).toInt()
            val h = (step * text.length + pad * 2f).toInt()
            setMeasuredDimension(w, h)
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val cx = width / 2f
            canvas.drawLine(cx, pad * 0.4f, cx, pad * 0.4f + dp(10f), rule)
            for ((i, ch) in text.withIndex()) {
                val base = pad + step * i + size
                canvas.drawText(ch.toString(), cx, base, ink)
            }
        }
    }
}
