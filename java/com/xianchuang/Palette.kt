package com.xianchuang

import android.app.Dialog
import android.app.WallpaperManager
import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.TextView
import java.util.Random
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * 舷窗调色中枢 (v265: Java -> Kotlin 迁移, 原 Palette.java 一比一移植):
 * - 页色表 (T1..T8) + 随机页色 (排除黑白) + hex 解析;
 * - 壁纸取色 (亮度/饱和钳制);
 * - 系统亮/暗 与 反色 (滑杆 / 方位名称栏色块);
 * - 深浅调制 (点缀: 左页色深区 0.82 保色相 / 右白区浅调);
 * - 图标主色提取 (前景底色)。
 */
object Palette {

    /** 默认页色表 (T1 钢蓝 / T2 米白 / T3 青 / T4 藕紫 / T5 深绿 / T6 红 / T7 青绿 / T8 蓝灰) */
    @JvmField
    val PAGE_COLORS = intArrayOf(
            0xFF5E8FBF.toInt(), 0xFFEDE6CF.toInt(), 0xFF4E9C8F.toInt(), 0xFFB58AA5.toInt(),
            0xFF3E6B50.toInt(), 0xFFC94F4F.toInt(), 0xFF47A28F.toInt(), 0xFF6C7F9F.toInt())

    /** v84 紫 (壁纸取色默认值 / 自定义色预填) */
    @JvmField
    val REF_PURPLE = 0xFF832FFB.toInt()

    /** v84 蓝 (页色深区取色基准, 供预览) */
    @JvmField
    val REF_BLUE = 0xFF65A4CF.toInt()

    private var sWallTint = 0
    private var sWallTintDone = false
    private val RND = Random()

    // ================= 系统亮/暗 =================

    @JvmStatic
    fun systemSurface(c: Context): Int {
        val night = c.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
        return if (night == Configuration.UI_MODE_NIGHT_YES) 0xFF26292E.toInt() else 0xFFE3E6EA.toInt()
    }

    @JvmStatic
    fun isSystemDark(c: Context): Boolean {
        val night = c.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
        return night == Configuration.UI_MODE_NIGHT_YES
    }

    /** 弹窗表面色 (v74): 暗色 = 设定面板同款深灰, 亮色 = 同款纸白 */
    @JvmStatic
    fun dialogSurface(c: Context): Int {
        // v178: 窗口底走 莫奈容器色 (系统表面色渗入壁纸强调色)
        return try {
            monetContainer(c)
        } catch (t: Throwable) {
            if (isSystemDark(c)) 0xFF1F2227.toInt() else 0xFFFCFDFE.toInt()
        }
    }

    /** 弹窗窗口底色/字墨/按钮 严格按系统亮暗 (v74; 幂等, show() 后调用) */
    @JvmStatic
    fun applyDialogSurface(d: Dialog) {
        val sys = try {
            isSystemDark(d.context)
        } catch (t: Throwable) {
            false
        }
        try {
            val w: Window = d.window ?: return
            w.setBackgroundDrawable(ColorDrawable(dialogSurface(d.context)))
            val ink = if (sys) 0xFFE6E9EE.toInt() else 0xFF16191D.toInt()
            val btn = if (sys) 0xFF8AB8E8.toInt() else 0xFF3F86D6.toInt()
            var ti = w.findViewById<TextView>(android.R.id.title)
            if (ti == null) {
                // v179: 部分 ROM 弹窗标题不在 DecorView 树里直接可取,
                // 回落到 Dialog.findViewById (否则标题保持主题白字 ->
                // 浅底上 "网址详情" 看不见)
                ti = try {
                    d.findViewById<TextView>(android.R.id.title)
                } catch (t2: Throwable) {
                    null
                }
            }
            if (ti == null) {
                // v277: AlertDialog 系窗口的标题其实挂在
                // android.R.id.alertTitle 上 (alert_dialog_material 布局),
                // 旧代码只找 android.R.id.title 取不到 -> 标题保持主题
                // 着色 (亮色机型上呈淡粉/淡紫) 对不上我们的墨色
                val aid = alertTitleId(d.context)
                ti = if (aid != 0) w.findViewById<TextView>(aid) else null
                if (ti == null && aid != 0) {
                    ti = d.findViewById<TextView>(aid)
                }
            }
            ti?.setTextColor(ink)
            w.findViewById<TextView>(android.R.id.message)?.setTextColor(ink)
            val btnIds = intArrayOf(android.R.id.button1, android.R.id.button2,
                    android.R.id.button3)
            for (bid in btnIds) {
                w.findViewById<Button>(bid)?.setTextColor(btn)
            }
            FontKit.applyTree(w.decorView)
        } catch (t: Throwable) {
            // 不崩
        }
    }

    /**
     * v199: 弹窗标题上墨色 —— 修 "亮色模式下 网址详情/页色 标题白字看不见"。
     * 不依赖 framework id: 直接在 decor 树里按标题文本定位那个 TextView 上墨。
     */
    @JvmStatic
    fun applyDialogTitleInk(d: Dialog?, title: String?) {
        if (d == null || title == null || title.isEmpty()) {
            return
        }
        val sys = try {
            isSystemDark(d.context)
        } catch (t: Throwable) {
            false
        }
        val ink = if (sys) 0xFFE6E9EE.toInt() else 0xFF16191D.toInt()
        try {
            val w: Window = d.window ?: return
            inkTitleView(w.decorView, title, ink, 0)
        } catch (t: Throwable) {
            // 不崩
        }
    }

    /** v277: framework 标题 id —— android.R.id 里没有公开常量, 按名解析 */
    private fun alertTitleId(c: Context): Int {
        return try {
            c.resources.getIdentifier("alertTitle", "id", "android")
        } catch (t: Throwable) {
            0
        }
    }

    private fun inkTitleView(v: View?, title: String, ink: Int, depth: Int): Boolean {
        if (v == null || depth > 24) {
            return false
        }
        if (v is TextView) {
            val cs = v.text
            if (cs != null && title.contentEquals(cs)) {
                v.setTextColor(ink)
                return true
            }
        }
        if (v is ViewGroup) {
            for (i in 0 until v.childCount) {
                if (inkTitleView(v.getChildAt(i), title, ink, depth + 1)) {
                    return true
                }
            }
        }
        return false
    }

    /**
     * v277: 指定亮色模式的标题墨色 (暗色模式仍走亮墨) —— 用于按要求把
     * 个别弹窗标题压成纯黑的场合 (操作说明 / 改名)。
     */
    @JvmStatic
    fun applyDialogTitleInk(d: Dialog?, title: String?, lightInk: Int) {
        if (d == null || title == null || title.isEmpty()) {
            return
        }
        val sys = try {
            isSystemDark(d.context)
        } catch (t: Throwable) {
            false
        }
        val ink = if (sys) 0xFFE6E9EE.toInt() else lightInk
        try {
            val w: Window = d.window ?: return
            if (!inkTitleView(w.decorView, title, ink, 0)) {
                // 文本对不上时再按 framework 标题 id 兜底
                val aid = alertTitleId(d.context)
                var ti = if (aid != 0) w.findViewById<TextView>(aid) else null
                if (ti == null && aid != 0) {
                    ti = d.findViewById<TextView>(aid)
                }
                ti?.setTextColor(ink)
            }
        } catch (t: Throwable) {
            // 不崩
        }
    }

    @JvmStatic
    fun isDialogDark(d: Dialog): Boolean {
        val sys = try {
            isSystemDark(d.context)
        } catch (t: Throwable) {
            false
        }
        applyDialogSurface(d)
        return sys
    }

    /**
     * v75: 弹窗列表行适配器 (AlertDialog.Builder.setAdapter 专用) —— 行
     * TextView 恒按系统亮暗出墨色 + 挂全局字体, 滚动回收复用时逐次着色。
     */
    @JvmStatic
    fun dialogListAdapter(c: Context, items: Array<String>): android.widget.ListAdapter {
        return object : ArrayAdapter<String>(c, android.R.layout.simple_list_item_1, items) {
            override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                val v = super.getView(position, convertView, parent)
                try {
                    val tv = v.findViewById<TextView>(android.R.id.text1)
                    if (tv != null) {
                        tv.setTextColor(if (isSystemDark(c)) 0xFFE6E9EE.toInt()
                        else 0xFF16191D.toInt())
                        tv.typeface = FontKit.current(c)
                    }
                } catch (t: Throwable) {
                    // 不崩
                }
                return v
            }
        }
    }

    // ================= 壁纸取色 =================

    @JvmStatic
    fun wallpaperTint(c: Context, fallbackPage: Int): Int {
        if (sWallTintDone) {
            return if (sWallTint != 0) sWallTint else fallbackPage
        }
        var got = 0
        // 路一: 系统 Material You 取色 (Android 12+ 由壁纸派生的 system_accent1_*)
        got = dynamicAccent(c)
        // 路二: 直接读壁纸 (需为默认桌面 / 旧系统)
        if (got == 0) {
            try {
                val wm = WallpaperManager.getInstance(c)
                val dw = wm?.drawable
                if (dw != null) {
                    val w = max(1, dw.intrinsicWidth)
                    val h = max(1, dw.intrinsicHeight)
                    val bw = 64
                    val bh = max(8, (64f * h / max(1, w)).roundToInt())
                    val bmp = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
                    val cv = Canvas(bmp)
                    dw.setBounds(0, 0, bw, bh)
                    dw.draw(cv)
                    var r = 0L
                    var g = 0L
                    var b = 0L
                    var n = 0L
                    for (y in 0 until bh) {
                        for (x in 0 until bw) {
                            val px = bmp.getPixel(x, y)
                            r += ((px shr 16) and 0xFF).toLong()
                            g += ((px shr 8) and 0xFF).toLong()
                            b += (px and 0xFF).toLong()
                            n++
                        }
                    }
                    bmp.recycle()
                    if (n > 0) {
                        got = Color.rgb((r / n).toInt(), (g / n).toInt(), (b / n).toInt())
                    }
                }
            } catch (t: Throwable) {
                got = 0
            }
        }
        if (got == 0) {
            got = fallbackPage
        }
        sWallTint = liftTint(got) or 0xFF000000.toInt()
        sWallTintDone = true
        return sWallTint
    }

    /**
     * 系统 Material You 强调色 (Android 12+ 壁纸派生): system_accent1_600 -> 500;
     * 不可用 = 0。即 Octopi / 快捷设置栏所用取色源。
     */
    @JvmStatic
    fun dynamicAccent(c: Context?): Int {
        return try {
            if (android.os.Build.VERSION.SDK_INT < 31 || c == null) {
                return 0
            }
            val res = c.resources
            var id = res.getIdentifier("system_accent1_600", "color", "android")
            if (id == 0) {
                id = res.getIdentifier("system_accent1_500", "color", "android")
            }
            if (id == 0) {
                return 0
            }
            val v = res.getColor(id)
            if ((v and 0xFF000000.toInt()) == 0) (v and 0x00FFFFFF) or 0xFF000000.toInt() else v
        } catch (t: Throwable) {
            0
        }
    }

    // ================= v178: 莫奈 (Material You) 取色 =================
    /** 全局上下文 (PanelApp 启动时注入) —— 供不带 Context 的绘制类取色 */
    private var sAppCtx: Context? = null
    private var sMonetAccent = 0
    private var sMonetDone = false

    @JvmStatic
    fun initMonet(c: Context?) {
        sAppCtx = c?.applicationContext
        sMonetDone = false
    }

    private fun appCtx(): Context? = sAppCtx

    /** v404: 全局上下文对外只读 (供不带 Context 的绘制链取页色) */
    @JvmStatic
    fun appContext(): Context? = sAppCtx

    /** 莫奈强调色: 系统 system_accent1 优先, 退壁纸平均色, 再退页色 */
    @JvmStatic
    fun monetAccent(c0: Context?): Int {
        var c = c0
        if (c == null) {
            c = appCtx()
        }
        if (c == null) {
            return REF_BLUE
        }
        if (sMonetDone) {
            return sMonetAccent
        }
        var a = dynamicAccent(c)
        if (a == 0) {
            a = wallpaperTint(c, PAGE_COLORS[0])
        }
        sMonetAccent = a or 0xFF000000.toInt()
        sMonetDone = true
        return sMonetAccent
    }

    /** 莫奈容器色 (面板 / 窗口底): 强调色淡淡渗进系统表面色 */
    @JvmStatic
    fun monetContainer(c: Context): Int {
        val acc = monetAccent(c)
        val surf = systemSurface(c)
        val w = if (isSystemDark(c)) 0.16f else 0.10f
        return blend(surf, acc, w) or 0xFF000000.toInt()
    }

    /** 抹痕三团色: 由莫奈强调色派生 (亮色偏浅, 暗色偏深) */
    @JvmStatic
    fun monetBlob(dark: Boolean, i: Int): Int {
        val acc = monetAccent(null)
        return if (dark) {
            blend(acc, 0xFF0B1016.toInt(), 0.42f - 0.10f * i) or 0xFF000000.toInt()
        } else {
            blend(acc, 0xFFFFFFFF.toInt(), 0.72f - 0.14f * i) or 0xFF000000.toInt()
        }
    }

    @JvmStatic
    fun resetWallTint() {
        sWallTintDone = false
        sWallTint = 0
    }

    @JvmStatic
    fun liftTint(color: Int): Int {
        val hsv = FloatArray(3)
        Color.RGBToHSV((color shr 16) and 0xFF, (color shr 8) and 0xFF, color and 0xFF, hsv)
        hsv[2] = max(0.35f, min(0.82f, hsv[2]))
        hsv[1] = min(0.85f, hsv[1])
        // 注意: 恒用不透明重载 —— 传 0xFF000000 当 alpha 会截断为 0 (透明)
        return 0xFF000000.toInt() or Color.HSVToColor(hsv)
    }

    // ================= 页色工具 =================

    /** 随机页色 (新分页配对): 恒有彩度、非黑非白 */
    @JvmStatic
    fun randomPageColor(): Int {
        val h = RND.nextFloat() * 360f
        val s = 0.38f + RND.nextFloat() * 0.40f
        val v = 0.50f + RND.nextFloat() * 0.36f
        return 0xFF000000.toInt() or Color.HSVToColor(floatArrayOf(h, s, v))
    }

    /** parseHex 的 long 口径 (v37): 有效值 0..0xFFFFFFFFL, 失败 -1L */
    @JvmStatic
    fun parseHexL(s0: String?): Long {
        if (s0 == null) {
            return -1L
        }
        var t = fullToHalf(s0).trim()
        if (t.startsWith("#")) {
            t = t.substring(1)
        }
        if (t.length == 3) {
            t = "" + t[0] + t[0] + t[1] + t[1] + t[2] + t[2]
        }
        if (t.length != 6) {
            // 纯十六进制长串 (>=8 位, 如 #AARRGGBB 8 位色码): 取末六位
            var allHex = t.length > 6
            var i = 0
            while (i < t.length && allHex) {
                if (!isHexCh(t[i])) {
                    allHex = false
                }
                i++
            }
            if (allHex) {
                t = t.substring(t.length - 6)
            }
        }
        if (t.length != 6) {
            // 末段六位十六进制回退 (前缀旧值/剪贴板串/多余字)
            var found = -1
            var run = 0
            for (i in 0..t.length) {
                if (i < t.length && isHexCh(t[i])) {
                    run++
                } else {
                    if (run == 6) {
                        found = i - 6
                    }
                    run = 0
                }
            }
            if (found < 0) {
                return -1L
            }
            t = t.substring(found, found + 6)
        }
        return try {
            0xFF000000L or t.toLong(16)
        } catch (e: Throwable) {
            -1L
        }
    }

    /** 词条 (LangKit 返回可空, 缺译回退原文) */
    private fun tr(k: String): String = LangKit.t(k) ?: k

    private fun isHexCh(ch: Char): Boolean =
            (ch in '0'..'9') || (ch in 'A'..'F') || (ch in 'a'..'f')

    /** 全角区 (FF01-FF5E) -> ASCII; 去空白/零宽/控制字 */
    private fun fullToHalf(s: String): String {
        val sb = StringBuilder(s.length)
        for (ch0 in s) {
            var ch = ch0
            if (ch == '\u3000') {
                ch = ' '
            } else if (ch in '\uFF01'..'\uFF5E') {
                ch = (ch - 0xFEE0)
            }
            if (ch == ' ' || ch == '\t' || ch == '\n' || ch == '\r'
                    || ch == '\u200B' || ch == '\uFEFF' || ch == '\u00A0') {
                continue
            }
            sb.append(ch)
        }
        return sb.toString()
    }

    @JvmStatic
    fun hex(color: Int): String = String.format("#%06X", color and 0x00FFFFFF)

    /** parseColorInput 的 long 口径 (v37): 有效值 0..0xFFFFFFFFL, 失败 -1L */
    @JvmStatic
    fun parseColorInputL(s: String?): Long {
        if (s == null) {
            return -1L
        }
        val hexV = parseHexL(s)
        if (hexV != -1L) {
            return hexV
        }
        var t = fullToHalf(s).trim().lowercase()
        if (t.isEmpty()) {
            return -1L
        }
        // 后缀: 红色 / 蓝颜色 -> 红 / 蓝
        while (t.length > 1 && (t.endsWith("颜色") || t.endsWith("色"))) {
            t = t.substring(0, if (t.endsWith("颜色") && t.length > 2) t.length - 2
            else t.length - 1).trim()
        }
        if (t.isEmpty()) {
            return -1L
        }
        // 前缀修饰: 深 / 浅 (淡) / 亮
        var deep = false
        var light = false
        while (t.length > 1 && (t.startsWith(tr("深")) || t.startsWith(tr("浅"))
                        || t.startsWith(tr("淡")) || t.startsWith(tr("亮")))) {
            deep = deep || t.startsWith(tr("深"))
            light = light || t.startsWith(tr("浅")) || t.startsWith(tr("淡"))
            t = t.substring(1).trim()
        }
        if (deep && light) {
            return -1L
        }
        // 色名表无 0xFFFFFFFF 档 (白 = 0xFFF4F7FA), -1 哨兵无冲突
        val base = baseNamedColor(t)
        if (base == -1) {
            return -1L
        }
        if (deep) {
            val hsv = FloatArray(3)
            Color.RGBToHSV((base shr 16) and 0xFF, (base shr 8) and 0xFF, base and 0xFF, hsv)
            hsv[1] = min(1f, hsv[1] * 1.18f + 0.04f)
            hsv[2] = max(0.20f, hsv[2] * 0.62f)
            return 0xFF000000L or Color.HSVToColor(hsv).toLong()
        }
        if (light) {
            val hsv = FloatArray(3)
            Color.RGBToHSV((base shr 16) and 0xFF, (base shr 8) and 0xFF, base and 0xFF, hsv)
            hsv[1] = hsv[1] * 0.55f
            hsv[2] = 0.55f + 0.45f * hsv[2]
            return 0xFF000000L or Color.HSVToColor(hsv).toLong()
        }
        return base.toLong() and 0xFFFFFFFFL
    }

    /**
     * parseColorAny 的 long 口径 (v37): 有效值 0..0xFFFFFFFFL, 失败 -1L。
     * ①各层有效性判定改 != -1L; ②十进制层只收真正的 ARGB 序号。
     */
    @JvmStatic
    fun parseColorAnyL(s: String?): Long {
        if (s == null) {
            return -1L
        }
        // 纯十进制 ARGB 序号先行拦截 (v37)
        val t0 = fullToHalf(s).trim()
        val d00 = t0.replace("+", "")
        if (d00.matches(Regex("-?\\d+")) && d00.length >= 8) {
            try {
                val lv0 = d00.toLong()
                if (lv0 < 0L || lv0 > 0xFFFFFFL) {
                    var a0 = lv0 and 0xFFFFFFFFL
                    if ((a0 ushr 24) == 0L) {
                        a0 = a0 or 0xFF000000L
                    }
                    return a0
                }
            } catch (e0: Throwable) {
                // 落回常规层序
            }
        }
        val v = parseColorInputL(s)
        if (v != -1L) {
            return v
        }
        val t = fullToHalf(s).trim()
        if (t.isEmpty()) {
            return -1L
        }
        // 0x 前缀十六进制 (parseHexL 已含末六位回退, 双保险)
        val low = t.lowercase()
        if (low.startsWith("0x")) {
            val hx = low.substring(2).replace(Regex("[^0-9a-f]"), "")
            if (hx.length == 8) {
                try {
                    return hx.toLong(16) and 0xFFFFFFFFL
                } catch (e: Throwable) {
                    // 落下一层
                }
            }
            if (hx.length == 6) {
                try {
                    return 0xFF000000L or hx.toLong(16)
                } catch (e: Throwable) {
                    // 落下一层
                }
            }
        }
        // RGB/ARGB 元组: 提取全部整数 (超大数由下一层十进制分支接住)
        val nums = ArrayList<Int>()
        val m = Regex("\\d+").findAll(t)
        for (hit in m) {
            if (nums.size >= 4) {
                break
            }
            try {
                nums.add(hit.value.toInt())
            } catch (e: Throwable) {
                nums.add(255) // 溢出当满值, 保不崩
            }
        }
        if (nums.size == 3 || nums.size == 4) {
            var fit = true
            for (q in nums) {
                if (q > 255) {
                    fit = false
                }
            }
            if (fit) {
                val a = if (nums.size == 4) {
                    (if (nums[3] > 1) nums[3] else nums[3] * 255)
                } else 255
                return ((a.toLong() shl 24) or (nums[0].toLong() shl 16)
                        or (nums[1].toLong() shl 8) or nums[2].toLong())
            }
        }
        // 纯十进制 ARGB 序号 (如 -16777216 / 4294901760)
        val digits = t.replace("+", "")
        if (digits.matches(Regex("-?\\d+"))) {
            try {
                val lv = digits.toLong()
                if (lv < 0L || lv > 0xFFFFFFL) {
                    var a = lv and 0xFFFFFFFFL
                    if ((a ushr 24) == 0L) {
                        a = a or 0xFF000000L
                    }
                    return a
                }
            } catch (e: Throwable) {
                // 落下一层
            }
        }
        // 复合中文色名 (含前缀修饰)
        val named = parseColorInputL(t)
        if (named != -1L) {
            return named
        }
        // 兜底: 剔除杂字符取最长十六进制串 (>=3)
        val clean = t.replace(Regex("[^0-9a-fA-F]"), "")
        if (clean.length >= 6) {
            try {
                if (clean.length == 8) {
                    return clean.toLong(16) and 0xFFFFFFFFL
                }
                return 0xFF000000L or clean.substring(clean.length - 6).toLong(16)
            } catch (e: Throwable) {
                // 落下一层
            }
        }
        if (clean.length == 3 || clean.length == 4) {
            try {
                val s3 = if (clean.length == 4) clean.substring(1) else clean
                val sb = StringBuilder(6)
                for (i in 0 until 3) {
                    sb.append(s3[i]).append(s3[i])
                }
                return 0xFF000000L or sb.toString().toLong(16)
            } catch (e: Throwable) {
                // 失败
            }
        }
        return -1L
    }

    /**
     * parseColorBroad 的 long 口径 (v37): 宽谱三层取色 —— 全口径 / 宽清洗
     * 后 parseHex 兑底 / 抽首个六位十六进制段。未命中 = -1L。
     */
    @JvmStatic
    fun parseColorBroadL(s: String?): Long {
        if (s == null) {
            return -1L
        }
        val t = s.trim()
        if (t.isEmpty()) {
            return -1L
        }
        var c = parseColorAnyL(t)
        if (c != -1L) {
            return c
        }
        c = parseHexL(sanitizeHexInput(t))
        if (c != -1L) {
            return c
        }
        if (t.length >= 6) {
            val hit = Regex("[0-9a-fA-F]{6}").find(sanitizeHexInput(t))
            if (hit != null) {
                c = parseHexL(hit.value.lowercase())
            }
        }
        return c
    }

    /** 色名基础表 (中/英; 未命中 -1) */
    private fun baseNamedColor(t: String): Int {
        // v30: 常用色名扩充 (30+) —— 深浅/雅称直达, 不再依赖修饰组合
        if (t == "米色" || t == "米白" || t == "cream") {
            return 0xFFF5F0E1.toInt()
        }
        if (t == "卡其" || t == "khaki") return 0xFFBFA76F.toInt()
        if (t == "藏青" || t == "navy") return 0xFF1B2A4A.toInt()
        if (t == "薄荷" || t == "薄荷绿") return 0xFFA8E6CF.toInt()
        if (t == "珊瑚" || t == "珊瑚红") return 0xFFF08080.toInt()
        if (t == "驼色" || t == "驼") return 0xFFB08968.toInt()
        if (t == "姜黄") return 0xFFE0A526.toInt()
        if (t == "靛蓝" || t == "靛") return 0xFF3F51B5.toInt()
        if (t == "墨绿") return 0xFF2A4B3C.toInt()
        if (t == "橄榄") return 0xFF808000.toInt()
        if (t == "蜜桃" || t == "桃粉") return 0xFFFFCDB3.toInt()
        if (t == "天蓝" || t == "天空蓝") return 0xFF87CEEB.toInt()
        if (t == "湖蓝" || t == "湖水蓝") return 0xFF2E86AB.toInt()
        if (t == "抹茶" || t == "抹茶绿") return 0xFFB5C689.toInt()
        if (t == "藕粉" || t == "藕荷") return 0xFFE8C4C4.toInt()
        if (t == "酒红" || t == "枣红") return 0xFF7B2330.toInt()
        if (t == "茶褐" || t == "茶色") return 0xFF8A6642.toInt()
        if (t == "青灰") return 0xFF7A8B8B.toInt()
        if (t == "蓝灰" || t == "灰蓝") return 0xFF7A94A8.toInt()
        if (t == "紫罗兰") return 0xFF8E6BBF.toInt()
        if (t == "柠檬黄" || t == "柠檬") return 0xFFEFFF70.toInt()
        if (t == "橘红" || t == "桔红") return 0xFFFF7043.toInt()
        if (t == "品红") return 0xFFE91E63.toInt()
        if (t == "绛红" || t == "绛") return 0xFF8C2333.toInt()
        if (t == "月白") return 0xFFD6E7F2.toInt()
        if (t == "雪青") return 0xFFB3A6D9.toInt()
        if (t == "琥珀" || t == "琥珀色") return 0xFFCA8A2B.toInt()
        if (t == "黛青") return 0xFF3B5F6D.toInt()
        if (t == "黛绿") return 0xFF2F5C4F.toInt()
        if (t == "黛蓝") return 0xFF3A5A7C.toInt()
        if (t == "银白" || t == "银色") return 0xFFD9DCE1.toInt()
        if (t == "金" || t == "金色" || t == "金黄") {
            return 0xFFD4A017.toInt()
        }
        if (t == "红" || t == "red") return 0xFFE53935.toInt()
        if (t == "橙" || t == "orange") return 0xFFFB8C00.toInt()
        if (t == "黄" || t == "yellow") return 0xFFFDD835.toInt()
        if (t == "绿" || t == "green") return 0xFF43A047.toInt()
        if (t == "青" || t == "cyan" || t == "cyanblue") {
            return 0xFF00ACC1.toInt()
        }
        if (t == "蓝" || t == "blue") return 0xFF1E88E5.toInt()
        if (t == "紫" || t == "purple" || t == "violet") {
            return 0xFF8E24AA.toInt()
        }
        if (t == "粉" || t == "pink") return 0xFFEC407A.toInt()
        if (t == "黑" || t == "black") return 0xFF171A1E.toInt()
        if (t == "白" || t == "white") return 0xFFF4F7FA.toInt()
        if (t == "灰" || t == "gray" || t == "grey") {
            return 0xFF9E9E9E.toInt()
        }
        if (t == "棕" || t == "brown") return 0xFF795548.toInt()
        if (t == "金" || t == "gold") return 0xFFC9A227.toInt()
        if (t == "银" || t == "silver") return 0xFFC0C4C8.toInt()
        if (t == "草绿") return 0xFF7CB342.toInt()
        if (t == "藏青" || t == "navy") return 0xFF1B2A5E.toInt()
        if (t == "玫红" || t == "magenta") return 0xFFD81B60.toInt()
        if (t == "咖啡" || t == "coffee") return 0xFF6D4C41.toInt()
        if (t == "珊瑚" || t == "coral") return 0xFFFF7F66.toInt()
        if (t == "薄荷" || t == "mint") return 0xFF7BD8C0.toInt()
        if (t == "杏") return 0xFFFFCCAA.toInt()
        // v28 扩展表: 复合中文色名 (宽谱识别口径)
        if (t == "胭脂" || t == "胭脂红") return 0xFF9D2933.toInt()
        if (t == "绯红" || t == "绯") return 0xFFC3272B.toInt()
        if (t == "品红") return 0xFFE4393C.toInt()
        if (t == "酒红" || t == "枣红") return 0xFF871F32.toInt()
        if (t == "暗红" || t == "殷红") return 0xFF6B2C33.toInt()
        if (t == "桃红") return 0xFFF47983.toInt()
        if (t == "藕荷" || t == "藕荷色") return 0xFFE4C8D8.toInt()
        if (t == "绛紫") return 0xFF8C4356.toInt()
        if (t == "藏蓝" || t == "藏青色") return 0xFF2E4E7E.toInt()
        if (t == "雾霾蓝") return 0xFF8FB2C9.toInt()
        if (t == "深空灰") return 0xFF454B54.toInt()
        if (t == "铁灰") return 0xFF53595E.toInt()
        if (t == "瓦灰") return 0xFF7E8285.toInt()
        if (t == "雪白") return 0xFFEFF4F8.toInt()
        if (t == "漆黑" || t == "墨黑") return 0xFF101012.toInt()
        if (t == "墨蓝") return 0xFF1B2E45.toInt()
        if (t == "竹青") return 0xFF789262.toInt()
        if (t == "翠绿") return 0xFF2BAE85.toInt()
        if (t == "橄榄" || t == "橄榄绿") return 0xFF6B6B3A.toInt()
        if (t == "卡其" || t == "卡其色") return 0xFFB0A173.toInt()
        if (t == "驼色" || t == "驼") return 0xFFA88462.toInt()
        if (t == "土黄") return 0xFFB48A4A.toInt()
        if (t == "杏黄") return 0xFFE8A33D.toInt()
        if (t == "橙红") return 0xFFE0602A.toInt()
        if (t == "橙黄") return 0xFFEFA35C.toInt()
        if (t == "月白") return 0xFFD6E4F0.toInt()
        if (t == "水色" || t == "水蓝") return 0xFF88ABDA.toInt()
        if (t == "青绿") return 0xFF3C8877.toInt()
        if (t == "鸦青") return 0xFF424C50.toInt()
        if (t == "秋香" || t == "秋香色") return 0xFFD9B612.toInt()
        if (t == "暗金" || t == "古铜") return 0xFF8C6A2B.toInt()
        if (t == "珊瑚红") return 0xFFEF7B66.toInt()
        if (t == "青灰") return 0xFF7F97A2.toInt()
        if (t == "灰蓝") return 0xFF6A89A7.toInt()
        if (t == "灰绿") return 0xFF7BA08D.toInt()
        if (t == "米黄") return 0xFFEAE0C0.toInt()
        if (t == "奶白" || t == "乳白") return 0xFFF5EFE2.toInt()
        if (t == "azure") return 0xFF007FFF.toInt()
        if (t == "aqua") return 0xFF00BFFF.toInt()
        if (t == "crimson") return 0xFFDC143C.toInt()
        if (t == "indigo") return 0xFF4B0082.toInt()
        if (t == "lime") return 0xFF7CFC00.toInt()
        if (t == "olive") return 0xFF808000.toInt()
        if (t == "maroon") return 0xFF800000.toInt()
        if (t == "teal") return 0xFF008080.toInt()
        if (t == "beige") return 0xFFF5F5DC.toInt()
        if (t == "khaki") return 0xFFF0E68C.toInt()
        if (t == "ivory") return 0xFFFFFFF0.toInt()
        if (t == "tomato") return 0xFFFF6347.toInt()
        if (t == "skyblue") return 0xFF87CEEB.toInt()
        if (t == "deeppink") return 0xFFFF1493.toInt()
        if (t == "goldenrod") return 0xFFDAA520.toInt()
        if (t == "turquoise") return 0xFF40E0D0.toInt()
        if (t == "lavender") return 0xFFB57EDC.toInt()
        if (t == "amber" || t == "琥珀") return 0xFFFFBF00.toInt()
        if (t == "wine" || t == "winecolor") return 0xFF722F37.toInt()
        return -1
    }

    /** hex 输入清洗: 全角归一, 保留开头的 # (可手输), 去掉其余非十六进制字符,
     *  大写, 最多 6 位色值 (#RRGGBB 最长 7 字符) */
    @JvmStatic
    fun sanitizeHexInput(s: String?): String {
        val t = fullToHalf(s ?: "")
        val sb = StringBuilder()
        val hash = t.startsWith("#")
        if (hash) {
            sb.append('#')
        }
        var i = if (hash) 1 else 0
        while (i < t.length && sb.length < (if (hash) 7 else 6)) {
            val ch = t[i]
            if (ch != '#') {
                if (ch in '0'..'9' || ch in 'A'..'F' || ch in 'a'..'f') {
                    sb.append(ch.uppercaseChar())
                }
            }
            i++
        }
        return sb.toString()
    }

    @JvmStatic
    fun withAlpha(color: Int, alpha: Int): Int {
        return (max(0, min(255, alpha)) shl 24) or (color and 0x00FFFFFF)
    }

    @JvmStatic
    fun blend(a: Int, b: Int, w: Float): Int {
        val ar = (a shr 16) and 0xFF
        val ag = (a shr 8) and 0xFF
        val ab = a and 0xFF
        val br = (b shr 16) and 0xFF
        val bg = (b shr 8) and 0xFF
        val bb = b and 0xFF
        return Color.rgb(
                (ar + (br - ar) * w).roundToInt(),
                (ag + (bg - ag) * w).roundToInt(),
                (ab + (bb - ab) * w).roundToInt())
    }

    // ================= 明度调制 =================

    /** 深调: 亮度 x f, 保 chroma x keep (同色系) */
    @JvmStatic
    fun deepen(color: Int, f: Float, keep: Float): Int {
        val r = (color shr 16) and 0xFF
        val g = (color shr 8) and 0xFF
        val b = color and 0xFF
        val lum = 0.299f * r + 0.587f * g + 0.114f * b
        val base = lum * f
        val nr = (base + (r - lum) * keep).roundToInt()
        val ng = (base + (g - lum) * keep).roundToInt()
        val nb = (base + (b - lum) * keep).roundToInt()
        return Color.rgb(clamp8(nr), clamp8(ng), clamp8(nb))
    }

    /** 浅调: 混白 w (同色系) */
    @JvmStatic
    fun lighten(color: Int, w: Float): Int {
        val r = (color shr 16) and 0xFF
        val g = (color shr 8) and 0xFF
        val b = color and 0xFF
        return Color.rgb(
                clamp8((r + (255 - r) * w).roundToInt()),
                clamp8((g + (255 - g) * w).roundToInt()),
                clamp8((b + (255 - b) * w).roundToInt()))
    }

    @JvmStatic
    fun invertLuminance(color: Int): Int {
        val hsv = FloatArray(3)
        Color.RGBToHSV((color shr 16) and 0xFF, (color shr 8) and 0xFF, color and 0xFF, hsv)
        var v = 1f - hsv[2]
        if (v > 0.38f && v < 0.62f) {
            v = if (v < 0.5f) 0.38f else 0.62f
        }
        hsv[1] = min(hsv[1], 0.25f)
        hsv[2] = v
        return 0xFF000000.toInt() or Color.HSVToColor(hsv)
    }

    @JvmStatic
    fun fgOn(bg: Int): Int {
        val lum = luminance(bg)
        return if (lum > 0.62f) 0xFF2B3A46.toInt() else 0xFFF5F7FA.toInt()
    }

    @JvmStatic
    fun luminance(color: Int): Float {
        val r = (color shr 16) and 0xFF
        val g = (color shr 8) and 0xFF
        val b = color and 0xFF
        return (0.299f * r + 0.587f * g + 0.114f * b) / 255f
    }

    /** 面板底色反字 */
    @JvmStatic
    fun labelOnBase(baseColor: Int): Int {
        // v206: 墨色抬到 #3B3F46 (58,63,70), 仍是冷调墨黑
        return 0xFF3B3F46.toInt()
    }

    /** 图标主色 (前景底 / 文本前景色): 不透明像素 RGB 粗量化取众数 */
    @JvmStatic
    fun dominantColor(bmp: Bitmap?): Int {
        if (bmp == null) {
            return 0xFF4A90D9.toInt()
        }
        try {
            val w = bmp.width
            val h = bmp.height
            val step = max(1, max(w, h) / 48)
            val hist = HashMap<Int, Int>()
            var y = 0
            while (y < h) {
                var x = 0
                while (x < w) {
                    val px = bmp.getPixel(x, y)
                    if ((px ushr 24) < 160) {
                        x += step
                        continue
                    }
                    val key = ((px shr 16) and 0xF0) shl 4 or ((px shr 8) and 0xF0) or ((px and 0xF0) shr 4)
                    val n = hist[key]
                    hist[key] = if (n == null) 1 else n + 1
                    x += step
                }
                y += step
            }
            var best = 0
            var bestN = -1
            for ((k, v) in hist) {
                if (v > bestN) {
                    bestN = v
                    best = k
                }
            }
            if (bestN <= 0) {
                return 0xFF4A90D9.toInt()
            }
            val r = ((best shr 8) and 0x0F) shl 4 or 0x08
            val g = ((best shr 4) and 0x0F) shl 4 or 0x08
            val b = (best and 0x0F) shl 4 or 0x08
            return Color.rgb(r, g, b)
        } catch (t: Throwable) {
            return 0xFF4A90D9.toInt()
        }
    }

    private fun clamp8(v: Int): Int = if (v < 0) 0 else (if (v > 255) 255 else v)
}
