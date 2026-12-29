package com.xianchuang

import android.app.AlertDialog
import android.content.Context
import android.content.DialogInterface
import android.content.Intent
import android.content.pm.ResolveInfo
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Outline
import android.graphics.Path
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

/**
 * + 号弹出面板 (舷窗): 三页签 应用 / 快捷方式 / 网页。
 * - 应用: 全部可启动应用 (隐藏表过滤) 网格, 点选即加入当前页;
 * - 快捷方式: 双路读取 (LauncherApps + 清单静态回退) + 创建协议入口;
 * - 网页: 网址 -> 加入当前页 (点击用浏览器打开, 长按小窗)。
 *
 * v206: 本类由 AddPanel.java 迁移为 Kotlin (迁移批次二十)。Java 侧调用点
 * (`new AddPanel(ctx, host, page)`) 保持不变。
 */
class AddPanel(c: Context, private val host: Host, private val pageIdx: Int)
    : FrameLayout(c) {

    interface Host {
        fun onAdded(key: String?)

        fun onClose()

        /** 发起某应用的 "创建捷径" 入口 (cls = null 走系统选择器) */
        fun onCreateShortcutFrom(pkg: String?, cls: String?)
    }

    private val ctx: Context = c
    private val sheet: LinearLayout
    private val body: FrameLayout
    private val tabs: Widgets.TabBar
    private var tab = 0
    private var fg = 0xFF111111.toInt()
    private var subColor = 0xFF7A848E.toInt()
    private var accent = 0xFF4A90D9.toInt()
    private var dark = 0

    /** v134: 果冻边角入场 —— 四角当前圆度 (px) */
    private val jellyR = FloatArray(8)
    private val jellyRect = RectF()
    private val jellyPath = Path()

    /** v72: 应用页多选 —— 点行勾选, 底栏一次加入全部选中项 */
    private val selected = LinkedHashSet<String>()
    private val checks = HashMap<String, TextView>()
    private val rows = HashMap<String, View>()
    private var confirmBtn: TextView? = null

    /** v364: 网页页滚动容器 —— 加入书签后滚到下方书签区 */
    private var webSc: ScrollView? = null
    /** v361: 新加书签要滚到的那一行 (同主域时插在组内、不一定在末尾) */
    private var bmScrollKey: String? = null

    /** v365: 网页页书签列表的多选 (与 应用 页同一套 取消/添加 底栏) */
    private val bmSel = LinkedHashSet<String>()
    private val bmChecks = HashMap<String, TextView>()
    private val bmRows = HashMap<String, View>()
    private var bmConfirm: TextView? = null

    init {
        // 海拔高于主页面板 (面板 6dp): 72% 屏高添加窗口完整显示
        elevation = dpf(14f)
        resolveTheme()
        setBackgroundColor(0x66000000)
        isClickable = true
        sheet = LinearLayout(c)
        sheet.orientation = LinearLayout.VERTICAL
        sheet.setPadding(0, dp(6f), 0, dp(14f))
        // v179: 窗口整体走 莫奈容器色
        sheet.background = Widgets.roundBg(Palette.monetContainer(c), 0f)
        // 顶栏: 标题 + 关闭
        val top = LinearLayout(c)
        top.orientation = LinearLayout.HORIZONTAL
        top.gravity = Gravity.CENTER_VERTICAL
        val title = Widgets.text(c, LangKit.f("添加到 {0}",
                Prefs.pageName(pageIdx)), 15f, fg, true)
        title.setPadding(dp(16f), dp(10f), 0, dp(6f))
        top.addView(title, LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val close = Widgets.text(c, "✕", 18f, subColor, false)
        close.setPadding(dp(10f), dp(8f), dp(14f), dp(6f))
        close.setOnClickListener { dismiss() }
        top.addView(close, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT))
        sheet.addView(top, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT))
        // 页签 (指针 + 水花)
        tabs = Widgets.TabBar(c, arrayOf(
                LangKit.t("应用") ?: "", LangKit.t("捷径") ?: "",
                LangKit.t("网页") ?: ""), 0, fg, subColor, accent)
        tabs.setOnTab(object : Widgets.TabBar.OnTab {
            override fun onTab(idx: Int, fromUser: Boolean) {
                tab = idx
                buildBody()
            }
        })
        sheet.addView(tabs, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(46f)))
        // 底缘圆角条: 竖屏满宽 x 72% 高; 横屏收成竖长列
        val dm0 = resources.displayMetrics
        val land0 = dm0.widthPixels > dm0.heightPixels
        val sheetH = if (land0) Math.round(dm0.heightPixels * 0.86f)
        else Math.round(dm0.heightPixels * 0.72f)
        val sheetW = if (land0) Math.max(dp(280f),
                Math.round(dm0.heightPixels * 0.58f))
        else ViewGroup.LayoutParams.MATCH_PARENT
        val slp = FrameLayout.LayoutParams(sheetW, sheetH,
                Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL)
        addView(sheet, slp)
        body = FrameLayout(c)
        sheet.addView(body, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        buildBody()
        setOnApplyWindowInsetsListener(null)
        sheet.clipToOutline = true
        // v134: 轮廓圆度由 jellyR 驱动 (静态恒 22dp 原口径)
        java.util.Arrays.fill(jellyR, dpf(22f))
        sheet.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                // Outline 无 圆角数组重载 —— 凸圆角矩形轮廓经 Path 提交
                jellyPath.reset()
                jellyRect.set(0f, 0f, view.width.toFloat(), view.height.toFloat())
                jellyPath.addRoundRect(jellyRect, jellyR, Path.Direction.CW)
                outline.setConvexPath(jellyPath)
            }
        }
    }

    private fun resolveTheme() {
        // v74: 弹出面板严格按手机亮/暗 (sheetTheme 档位不参与判定)
        dark = if (Palette.isSystemDark(ctx)) 1 else 0
        // v179: 底色/强调色均取莫奈 (容器色 + 壁纸强调色)
        val cardBg = Palette.monetContainer(ctx)
        accent = Palette.monetAccent(ctx)
        fg = Palette.invertLuminance(cardBg)
        subColor = if (dark == 1) 0xFF9AA3AD.toInt() else 0xFF7A848E.toInt()
    }

    private fun dp(v: Float): Int =
        Math.round(v * ctx.resources.displayMetrics.density)

    private fun dpf(v: Float): Float =
        v * ctx.resources.displayMetrics.density

    /** 本面板落项的目标页序 (创建协议回执用) */
    fun page(): Int = pageIdx

    fun show() {
        // v136: 取消开场动画 —— 窗口就位即全不透明、四角恒 22dp
        alpha = 1f
        animate().cancel()
        sheet.alpha = 1f
        sheet.translationY = 0f
        sheet.scaleX = 1f
        sheet.scaleY = 1f
        java.util.Arrays.fill(jellyR, dpf(22f))
        try {
            sheet.invalidateOutline()
        } catch (t: Throwable) {
            // 不崩: 轮廓重查询失败不影响打开
        }
    }

    /** 软键盘弹出: 底缘上移 (面板整体抬到键盘之上) */
    fun setImeInset(px: Int) {
        val lp = sheet.layoutParams as? FrameLayout.LayoutParams ?: return
        if (lp.bottomMargin != px) {
            lp.bottomMargin = Math.max(0, px)
            sheet.layoutParams = lp
        }
    }

    /** 侧栏模式: 添加窗口贴窄条旁变窄 (不遮挡分页栏; v13) */
    fun setSheetSide(w: Int, horizontalGravity: Int, margin: Int) {
        try {
            val lp = sheet.layoutParams as? FrameLayout.LayoutParams ?: return
            lp.width = w
            lp.gravity = Gravity.BOTTOM or horizontalGravity
            lp.leftMargin = if (horizontalGravity == Gravity.START) margin else 0
            lp.rightMargin = if (horizontalGravity == Gravity.END) margin else 0
            sheet.layoutParams = lp
        } catch (t: Throwable) {
            // 不崩
        }
    }

    fun dismiss() {
        animate().alpha(0f).setDuration(140).withEndAction { host.onClose() }.start()
    }

    private fun buildBody() {
        body.removeAllViews()
        tabs.select(tab, false)
        val v: View = when (tab) {
            0 -> buildApps()
            1 -> buildShortcuts()
            else -> buildWeb()
        }
        body.addView(v, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT))
        FontKit.applyTree(body)
    }

    private fun rows(): Int = Prefs.matrixRows()

    private fun cols(): Int = Prefs.matrixCols()

    // ---------- 应用 ----------

    private fun buildApps(): View {
        val apps = AppRepo.apps(ctx)
        checks.clear()
        rows.clear()
        val col = LinearLayout(ctx)
        col.orientation = LinearLayout.VERTICAL
        col.setPadding(dp(4f), dp(2f), dp(4f), dp(8f))
        for (a in apps) {
            col.addView(appRow(a))
        }
        val sc = ScrollView(ctx)
        sc.addView(col, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT))
        val root = LinearLayout(ctx)
        root.orientation = LinearLayout.VERTICAL
        root.addView(sc, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        root.addView(appFooter(), LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT))
        return root
    }

    /** 应用页底栏: 取消 / 添加 (N) */
    private fun appFooter(): View {
        val bar = LinearLayout(ctx)
        bar.orientation = LinearLayout.HORIZONTAL
        bar.gravity = Gravity.CENTER_VERTICAL
        bar.setPadding(dp(12f), dp(7f), dp(12f), dp(7f))
        val cancel = Widgets.text(ctx, LangKit.t("取消"), 14f, subColor, false)
        cancel.setPadding(dp(14f), dp(7f), dp(14f), dp(7f))
        cancel.background = Widgets.roundBg(
                (subColor and 0x00FFFFFF) or 0x14000000.toInt(), dp(12f).toFloat())
        // v277: "取消" = 取消当前勾选 (清空多选), 不再退出面板;
        // 退出面板仍走右上角 × / 返回键
        cancel.setOnClickListener { clearSelection() }
        bar.addView(cancel, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT))
        val confirm = Widgets.text(ctx, LangKit.t("添加 (0)"), 14f,
                0xFFFFFFFF.toInt(), true)
        confirm.setPadding(dp(16f), dp(7f), dp(16f), dp(7f))
        confirm.background = Widgets.roundBg(
                (accent and 0x00FFFFFF) or 0x66000000.toInt(), dp(12f).toFloat())
        confirm.setOnClickListener { confirmMulti() }
        val clp = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT)
        clp.leftMargin = dp(10f)
        bar.addView(confirm, clp)
        confirmBtn = confirm
        updateConfirm()
        return bar
    }

    /** 刷新底栏按钮文案/可点态 */
    private fun updateConfirm() {
        val b = confirmBtn ?: return
        val n = selected.size
        b.text = if (n > 0) LangKit.f("添加 ({0})", n) else LangKit.t("添加 (0)")
        b.setTextColor(if (n > 0) 0xFFFFFFFF.toInt()
        else (subColor and 0x00FFFFFF) or 0x99000000.toInt())
        b.background = Widgets.roundBg(if (n > 0)
            (accent and 0x00FFFFFF) or 0xFF000000.toInt()
        else (subColor and 0x00FFFFFF) or 0x22000000.toInt(), dp(12f).toFloat())
        b.isEnabled = n > 0
    }

    /** v277: 清空当前全部勾选 —— 底栏"取消"的语义 */
    private fun clearSelection() {
        if (selected.isEmpty()) {
            return
        }
        selected.clear()
        for ((k, ck) in checks) {
            ck.text = "○"
            ck.setTextColor(subColor)
            rows[k]?.background = Widgets.roundBg(0, dp(10f).toFloat())
        }
        updateConfirm()
    }

    /** 勾选/取消一行 */
    private fun toggleApp(key: String, label: String?) {
        if (selected.contains(key)) {
            selected.remove(key)
        } else {
            selected.add(key)
        }
        val ck = checks[key]
        if (ck != null) {
            val on = selected.contains(key)
            ck.text = if (on) "✓" else "○"
            ck.setTextColor(if (on) accent else subColor)
        }
        val row = rows[key]
        if (row != null) {
            row.background = Widgets.roundBg(if (selected.contains(key))
                (accent and 0x00FFFFFF) or 0x22000000 else 0,
                    dp(10f).toFloat())
        }
        updateConfirm()
    }

    /** 多选确认: 逐项加入 (去重), 汇总提示后关闭 */
    private fun confirmMulti() {
        if (selected.isEmpty()) {
            return
        }
        var ok = 0
        var dup = 0
        var last: String? = null
        var movedTo = -1
        for (key in ArrayList(selected)) {
            try {
                // v113: 页满自动顺延 —— 每项按当时的空位逐页落位
                val dst = AppRepo.autoFlowPage(ctx, pageIdx, rows(), cols())
                if (AppRepo.addItem(ctx, dst, key, rows(), cols())) {
                    ok++
                    last = key
                    if (dst != pageIdx) {
                        movedTo = dst
                    }
                } else {
                    dup++
                }
            } catch (t: Throwable) {
                // 单项失败不中断整批
            }
        }
        var msg = if (ok > 0) LangKit.f("已添加 {0} 个应用", ok) +
                (if (dup > 0) LangKit.f(" ({0} 个已在列表)", dup) else "")
        else LangKit.t("所选应用均已在列表中")
        if (movedTo >= 0 && movedTo != pageIdx) {
            msg = LangKit.f("{0} 已满，已加入 {1}",
                    Prefs.pageName(pageIdx), Prefs.pageName(movedTo)) +
                    " · " + msg
        }
        Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show()
        selected.clear()
        if (last != null) {
            host.onAdded(last)
        }
        dismiss()
    }

    /** 纵向列表行: 图标 + 名称 + 勾选圈 (v72: 单击勾选, 底栏确认多选) */
    private fun appRow(a: AppRepo.App): View {
        val key = "a:" + a.pkg
        val row = LinearLayout(ctx)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        row.setPadding(dp(12f), dp(7f), dp(12f), dp(7f))
        val iv = ImageView(ctx)
        var ic: Drawable? = AppRepo.shapedForAppPlain(ctx, a)
        if (ic == null) {
            ic = AppRepo.shaped(ctx, a.icon, 0)
        }
        iv.setImageDrawable(ic)
        row.addView(iv, LinearLayout.LayoutParams(dp(40f), dp(40f)))
        val tv = Widgets.text(ctx, a.label, 14f, fg, false)
        tv.isSingleLine = true
        tv.setPadding(dp(12f), 0, dp(6f), 0)
        row.addView(tv, LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val check = Widgets.text(ctx,
                if (selected.contains(key)) "✓" else "○", 16f,
                if (selected.contains(key)) accent else subColor, false)
        check.setPadding(dp(6f), 0, dp(2f), 0)
        row.addView(check, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT))
        checks[key] = check
        rows[key] = row
        row.background = Widgets.roundBg(if (selected.contains(key))
            (accent and 0x00FFFFFF) or 0x22000000 else 0,
                dp(10f).toFloat())
        row.setOnClickListener { toggleApp(key, a.label) }
        return row
    }

    // ---------- 快捷方式 (双路读取 + 创建协议入口) ----------

    /** v360: "新建捷径" 图标改用系统设置图标 (原先自绘的圆角方框 +
     *  斜插笔撤掉); 取不到时退回系统自带的偏好图标, 再不行无图标 */
    private fun newShortcutIcon(): Drawable? {
        return try {
            val intent = Intent(android.provider.Settings.ACTION_SETTINGS)
            val ri = ctx.packageManager.resolveActivity(intent, 0)
            val pkg = ri?.activityInfo?.packageName
            (if (pkg != null) ctx.packageManager.getApplicationIcon(pkg) else null)
                    ?: ctx.getDrawable(android.R.drawable.ic_menu_preferences)
        } catch (t: Throwable) {
            null
        }
    }

    private fun buildShortcuts(): View {
        val col = LinearLayout(ctx)
        col.orientation = LinearLayout.VERTICAL
        col.setPadding(dp(4f), dp(2f), dp(4f), dp(8f))
        // 新建快捷方式 (自定义应用活动 / 意图 URI / 网页地址)
        col.addView(refRow(newShortcutIcon(), LangKit.t("新建捷径")) {
            showNewShortcut()
        })
        // 一、可创建快捷方式的应用 (ACTION_CREATE_SHORTCUT 处理者)
        val ris = ArrayList<ResolveInfo>()
        try {
            val pm = ctx.packageManager
            val q = pm.queryIntentActivities(
                    Intent("android.intent.action.CREATE_SHORTCUT"), 0)
            if (q != null) {
                for (r in q) {
                    if (r != null && r.activityInfo != null
                            && r.activityInfo.packageName != null
                            && "com.xianchuang" != r.activityInfo.packageName) {
                        ris.add(r)
                    }
                }
            }
        } catch (t: Throwable) {
            // 保底空表
        }
        for (r in ris) {
            var lb: String
            try {
                lb = r.loadLabel(ctx.packageManager).toString()
            } catch (t: Throwable) {
                lb = r.activityInfo.packageName ?: ""
            }
            col.addView(refRow(r.loadIcon(ctx.packageManager), lb) {
                host.onCreateShortcutFrom(r.activityInfo.packageName,
                        r.activityInfo.name)
            })
        }
        if (ris.isEmpty()) {
            col.addView(refRow(null, LangKit.t("系统选择器创建捷径")) {
                host.onCreateShortcutFrom(null, null)
            })
        }
        // 二、应用快捷方式 (静态清单解析 + LauncherApps)
        // v114: 行文案 "宿主应用 · 捷径名"
        val appNames = HashMap<String, String>()
        try {
            for (a in AppRepo.apps(ctx)) {
                appNames[a.pkg] = a.label
            }
        } catch (tN: Throwable) {
            // 保底: 行文案退回纯快捷名
        }
        val list = AppRepo.shortRefs(ctx)
        for (ref in list) {
            val hostName = appNames[ref.pkg]
            // v367: 名字若是 "@<资源id>" 这类未解析引用, 只显示宿主名
            val clean = AppRepo.resolveShortLabel(null, ref.label)
            val show = if (hostName == null || hostName.isEmpty()
                    || clean == null || clean.startsWith(hostName))
                (clean ?: hostName ?: "") else hostName + " · " + clean
            col.addView(refRow(AppRepo.shortcutRefIcon(ctx, ref), show) {
                add("s:" + ref.pkg + "/" + ref.sid, ref.label)
            })
        }
        val sc = ScrollView(ctx)
        sc.addView(col, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT))
        return sc
    }

    /** v362: 本体判定 —— 路径为空或 "/" 视为网站主站, 其余 (文章/详情页)
     *  视为书签 */
    private fun isSiteRoot(u: String): Boolean {
        return try {
            val uri = android.net.Uri.parse(u)
            val path = uri.path
            path == null || path.isEmpty() || path == "/"
        } catch (t: Throwable) {
            true
        }
    }

    /** v362: 深链收进下方书签列表 (与书签栈同键, 同站同文去重) */
    private fun addAsBookmark(u: String) {
        val n = AppRepo.defaultWebName(u)
        val key = "w:" + n.replace('|', '/') + "|" + u
        val ok = AppRepo.addBookmark(ctx, key)
        Toast.makeText(ctx,
                if (ok) LangKit.f("已加入书签: {0}", n)
                else LangKit.f("已在书签中: {0}", n),
                Toast.LENGTH_SHORT).show()
        host.onAdded(null)
        try {
            AppRepo.fetchWebIdentityAsync(ctx, key, u, Runnable {
                try {
                    (ctx as PanelActivity).refreshBookmarksIfOpen()
                } catch (t: Throwable) {
                    // 不崩
                }
            })
        } catch (t: Throwable) {
            // 不崩
        }
        // 窗口不关: 新书签就落在下方, 看得见
        bmScrollKey = key
        rebuildBodyInPlace()
    }

    /** 重绘当前页签 (书签增删后刷新下方列表) */
    private fun rebuildBodyInPlace() {
        try {
            buildBody()
            val sv = webSc
            if (sv != null) {
                val k = bmScrollKey
                bmScrollKey = null
                sv.post {
                    try {
                        val row = if (k != null) bmRows[k] else null
                        if (row != null) {
                            val y = Math.max(0, row.top - dp(6f).toInt())
                            sv.smoothScrollTo(0, y)
                        } else {
                            sv.fullScroll(View.FOCUS_DOWN)
                        }
                    } catch (t: Throwable) {
                    }
                }
            }
        } catch (t: Throwable) {
            // 不崩
        }
    }

    /** v365: 书签列表 —— 行只显示 图标 + 描述 (与 应用 页同形制),
     *  单击勾选, 底栏一次加入 */
    private fun fillBookmarks(box: LinearLayout, cnt: TextView) {
        box.removeAllViews()
        bmChecks.clear()
        bmRows.clear()
        val keys = AppRepo.bookmarkKeys()
        cnt.text = " " + keys.size
        if (keys.isEmpty()) {
            val empty = Widgets.text(ctx, LangKit.t("暂无书签") ?: "",
                    11f, subColor, false)
            empty.setPadding(dp(18f), dp(8f), dp(18f), 0)
            box.addView(empty)
            return
        }
        for (k in keys) {
            box.addView(bookmarkRow(k))
        }
    }

    /** 书签行: 形状裁形图标 + 描述 + 勾选圈 */
    private fun bookmarkRow(key: String): View {
        val row = LinearLayout(ctx)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        row.setPadding(dp(12f), dp(7f), dp(12f), dp(7f))
        val it = AppRepo.itemOfKey(ctx, key)
        val iv = ImageView(ctx)
        var ic: Drawable? = null
        try {
            if (it != null) {
                ic = AppRepo.shaped(ctx, AppRepo.iconFor(ctx, it, Prefs.iconStyle()), 0)
            }
        } catch (t: Throwable) {
            ic = null
        }
        if (ic == null) {
            try {
                ic = AppRepo.shaped(ctx, ctx.getDrawable(
                        android.R.drawable.ic_menu_view), 0)
            } catch (t: Throwable) {
                ic = null
            }
        }
        iv.setImageDrawable(ic)
        row.addView(iv, LinearLayout.LayoutParams(dp(40f), dp(40f)))
        // 描述优先; 未识别出描述时退回名称
        var desc = ""
        try {
            if (it != null) {
                desc = AppRepo.itemDescOf(it) ?: ""
                if (desc.isEmpty()) {
                    desc = it.label ?: ""
                }
            }
        } catch (t: Throwable) {
            desc = ""
        }
        if (desc.isEmpty()) {
            desc = key
        }
        // v366: 去掉描述末尾的逗号/顿号/分号 —— 勾选时字宽变化会把
        // 这一截露出来, 看着像"多了一个逗号"
        desc = desc.replace(Regex("[\\s，,、；;：:。\\.]+$"), "")
        val tv = Widgets.text(ctx, desc, 13f, fg, false)
        tv.isSingleLine = true
        tv.ellipsize = android.text.TextUtils.TruncateAt.END
        tv.setPadding(dp(12f), 0, dp(6f), 0)
        row.addView(tv, LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val sel = bmSel.contains(key)
        val check = Widgets.text(ctx, if (sel) "✓" else "○", 16f,
                if (sel) accent else subColor, false)
        check.gravity = Gravity.CENTER
        // v366: 勾选圈定宽 —— ○ 与 ✓ 字宽不同, 不定宽时勾选后描述
        // 会多露一截 (看着像多个逗号)
        row.addView(check, LinearLayout.LayoutParams(
                dp(24f), ViewGroup.LayoutParams.WRAP_CONTENT))
        bmChecks[key] = check
        bmRows[key] = row
        row.background = Widgets.roundBg(
                if (sel) (accent and 0x00FFFFFF) or 0x22000000 else 0,
                dp(10f).toFloat())
        row.setOnClickListener { toggleBookmark(key) }
        return row
    }

    /** 纵向列表行 (图标可空) */
    private fun refRow(icon: Drawable?, label: String?,
                       onClick: View.OnClickListener): View {
        val row = LinearLayout(ctx)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        row.setPadding(dp(12f), dp(7f), dp(12f), dp(7f))
        val iv = ImageView(ctx)
        if (icon != null) {
            var ic: Drawable? = AppRepo.shapedPlain(ctx, icon)
            if (ic == null) {
                ic = AppRepo.shaped(ctx, icon, 0)
            }
            iv.setImageDrawable(ic)
        }
        row.addView(iv, LinearLayout.LayoutParams(dp(40f), dp(40f)))
        val tv = Widgets.text(ctx, label ?: "", 14f, fg, false)
        tv.isSingleLine = true
        tv.ellipsize = android.text.TextUtils.TruncateAt.END
        tv.setPadding(dp(12f), 0, 0, 0)
        row.addView(tv, LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        row.setOnClickListener(onClick)
        return row
    }

    /** 网页页: 网址加入当前页 */
    private fun buildWeb(): View {
        val col = LinearLayout(ctx)
        col.orientation = LinearLayout.VERTICAL
        col.setPadding(dp(18f), dp(14f), dp(18f), dp(10f))
        // v362: 网址自动归类 —— 只到域名/端口的 "本体" = 主站, 加入当前页;
        // 带路径的深链 (文章/详情页, 如 /post/123) = 书签, 落到本页下层的
        // 书签列表, 不再占用主页面板的格位
        val hint = Widgets.text(ctx,
                LangKit.t("输入网址: 主站加入本页, 文章/详情页自动收进下方书签"),
                12f, subColor, false)
        col.addView(hint, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT))
        val urlRow = LinearLayout(ctx)
        urlRow.orientation = LinearLayout.HORIZONTAL
        urlRow.gravity = Gravity.CENTER_VERTICAL
        val url = EditText(ctx)
        url.isSingleLine = true
        url.hint = LangKit.t("网址 (如: https://www.bilibili.com)")
        url.inputType = InputType.TYPE_TEXT_VARIATION_URI
        url.setTextColor(fg)
        url.setHintTextColor(subColor)
        url.setText("https://")
        url.setSelection(url.text.length)
        urlRow.addView(url, LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        // v366: 右侧 ↵ —— 回车即提交 (按网址归类: 主站进本页 / 深链进书签)
        val enter = Widgets.text(ctx, "↵", 20f, accent, false)
        enter.gravity = Gravity.CENTER
        enter.setPadding(dp(8f), dp(2f), dp(4f), dp(2f))
        urlRow.addView(enter, LinearLayout.LayoutParams(
                dp(40f), dp(40f)))
        val ulp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT)
        ulp.topMargin = dp(10f)
        col.addView(urlRow, ulp)

        fun normalized(): String {
            var raw = url.text.toString().trim()
            if (raw.isEmpty()) {
                return ""
            }
            if (!raw.startsWith("http://") && !raw.startsWith("https://")) {
                raw = "https://$raw"
            }
            // v367: 只剩协议 (https:// / http://) 时不算网址 —— 回车不反应
            val u = AppRepo.stripTracking(raw)
            val uri = try {
                android.net.Uri.parse(u)
            } catch (t: Throwable) {
                null
            }
            val host = uri?.host
            if (host == null || host.isEmpty()) {
                return ""
            }
            return u
        }
        fun submit() {
            val u = normalized()
            if (u.isEmpty()) {
                // v367: 空内容 / 只有 "https://" 时回车不起反应 (不弹提示)
                return
            }
            if (isSiteRoot(u)) {
                // v72: 名称恒取域名
                val n = AppRepo.defaultWebName(u)
                add("w:" + n.replace('|', '/') + "|" + u, n)
            } else {
                addAsBookmark(u)
            }
        }
        enter.setOnClickListener { submit() }
        url.imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_DONE
        // v367: 输入法回车 (任意 action) 与键盘 Enter 键都走同一段识别
        url.setOnEditorActionListener { _, actionId, event ->
            if (event == null
                    || event.keyCode == android.view.KeyEvent.KEYCODE_ENTER) {
                submit()
                true
            } else if (actionId != android.view.inputmethod.EditorInfo.IME_ACTION_NONE) {
                submit()
                true
            } else {
                false
            }
        }
        url.setOnKeyListener { _, keyCode, event ->
            if (keyCode == android.view.KeyEvent.KEYCODE_ENTER
                    && event.action == android.view.KeyEvent.ACTION_DOWN) {
                submit()
                true
            } else {
                false
            }
        }
        // v364: 下层 = 书签列表 (深链自动落到这里)
        // v365: 复刻 应用 页底栏 —— 行只显示 图标 + 描述, 可打勾多选,
        // 底栏 取消 清勾选 / 添加 (N) 把所选书签加入当前页
        val root = LinearLayout(ctx)
        root.orientation = LinearLayout.VERTICAL
        root.addView(col, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT))
        val bmHead = LinearLayout(ctx)
        bmHead.orientation = LinearLayout.HORIZONTAL
        bmHead.gravity = Gravity.CENTER_VERTICAL
        bmHead.setPadding(dp(18f), 0, dp(18f), dp(2f))
        val bmTitle = Widgets.text(ctx, LangKit.t("书签") ?: "", 12.5f, fg, true)
        bmHead.addView(bmTitle, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT))
        val bmCount = Widgets.text(ctx, "", 10.5f, subColor, false)
        bmCount.setPadding(dp(6f), 0, 0, 0)
        bmHead.addView(bmCount, LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        root.addView(bmHead, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT))
        val bmBox = LinearLayout(ctx)
        bmBox.orientation = LinearLayout.VERTICAL
        bmBox.setPadding(0, 0, 0, dp(6f))
        fillBookmarks(bmBox, bmCount)
        val sc = ScrollView(ctx)
        sc.isVerticalScrollBarEnabled = false
        sc.addView(bmBox, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT))
        root.addView(sc, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        root.addView(bmFooter(), LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT))
        webSc = sc
        return root
    }

    /** v365: 书签页底栏 —— 取消 / 添加 (N), 与 应用 页同一形制 */
    private fun bmFooter(): View {
        val bar = LinearLayout(ctx)
        bar.orientation = LinearLayout.HORIZONTAL
        bar.gravity = Gravity.CENTER_VERTICAL
        bar.setPadding(dp(12f), dp(7f), dp(12f), dp(7f))
        val cancel = Widgets.text(ctx, LangKit.t("取消"), 14f, subColor, false)
        cancel.setPadding(dp(14f), dp(7f), dp(14f), dp(7f))
        cancel.background = Widgets.roundBg(
                (subColor and 0x00FFFFFF) or 0x14000000.toInt(), dp(12f).toFloat())
        cancel.setOnClickListener { clearBookmarkSelection() }
        bar.addView(cancel, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT))
        val confirm = Widgets.text(ctx, LangKit.t("添加 (0)"), 14f,
                0xFFFFFFFF.toInt(), true)
        confirm.setPadding(dp(16f), dp(7f), dp(16f), dp(7f))
        confirm.background = Widgets.roundBg(
                (accent and 0x00FFFFFF) or 0x66000000.toInt(), dp(12f).toFloat())
        confirm.setOnClickListener { confirmBookmarks() }
        val clp = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT)
        clp.leftMargin = dp(10f)
        bar.addView(confirm, clp)
        bmConfirm = confirm
        updateBmConfirm()
        return bar
    }

    private fun updateBmConfirm() {
        val b = bmConfirm ?: return
        val n = bmSel.size
        b.text = if (n > 0) LangKit.f("添加 ({0})", n) else LangKit.t("添加 (0)")
        b.setTextColor(if (n > 0) 0xFFFFFFFF.toInt()
        else (subColor and 0x00FFFFFF) or 0x99000000.toInt())
        b.background = Widgets.roundBg(if (n > 0)
            (accent and 0x00FFFFFF) or 0xFF000000.toInt()
        else (subColor and 0x00FFFFFF) or 0x22000000.toInt(), dp(12f).toFloat())
        b.isEnabled = n > 0
    }

    private fun clearBookmarkSelection() {
        if (bmSel.isEmpty()) {
            return
        }
        bmSel.clear()
        for ((k, ck) in bmChecks) {
            ck.text = "○"
            ck.setTextColor(subColor)
            bmRows[k]?.background = Widgets.roundBg(0, dp(10f).toFloat())
        }
        updateBmConfirm()
    }

    private fun toggleBookmark(key: String) {
        if (bmSel.contains(key)) {
            bmSel.remove(key)
        } else {
            bmSel.add(key)
        }
        val on = bmSel.contains(key)
        bmChecks[key]?.let {
            it.text = if (on) "✓" else "○"
            it.setTextColor(if (on) accent else subColor)
        }
        bmRows[key]?.background = Widgets.roundBg(
                if (on) (accent and 0x00FFFFFF) or 0x22000000 else 0,
                dp(10f).toFloat())
        updateBmConfirm()
    }

    /** 把所选书签加进当前页 (页满按原规顺延), 汇总提示后收起面板 */
    private fun confirmBookmarks() {
        if (bmSel.isEmpty()) {
            return
        }
        var ok = 0
        var dup = 0
        var last: String? = null
        var movedTo = -1
        for (key in ArrayList(bmSel)) {
            try {
                val dst = AppRepo.autoFlowPage(ctx, pageIdx, rows(), cols())
                if (AppRepo.addItem(ctx, dst, key, rows(), cols())) {
                    ok++
                    last = key
                    if (dst != pageIdx) {
                        movedTo = dst
                    }
                } else {
                    dup++
                }
            } catch (t: Throwable) {
                // 单项失败不中断整批
            }
        }
        var msg = if (ok > 0) LangKit.f("已添加 {0} 个书签", ok) +
                (if (dup > 0) LangKit.f(" ({0} 个已在列表)", dup) else "")
        else LangKit.t("所选书签均已在列表中")
        if (movedTo >= 0 && movedTo != pageIdx) {
            msg = LangKit.f("{0} 已满，已加入 {1}",
                    Prefs.pageName(pageIdx), Prefs.pageName(movedTo)) +
                    " · " + msg
        }
        Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show()
        bmSel.clear()
        if (last != null) {
            host.onAdded(last)
        }
        dismiss()
    }


    /** 新建快捷方式: 名称 + 活动 (包名/类名、Intent URI 或 http 网址) */
    private fun showNewShortcut() {
        val root = LinearLayout(ctx)
        root.orientation = LinearLayout.VERTICAL
        root.setPadding(dp(18f), dp(10f), dp(18f), dp(4f))
        val name = EditText(ctx)
        name.isSingleLine = true
        name.hint = LangKit.t("名称 (如: 设置)")
        name.setTextColor(fg)
        name.setHintTextColor(subColor)
        root.addView(name, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT))
        val act = EditText(ctx)
        act.isSingleLine = true
        act.hint = LangKit.t("包名/类名 或 #Intent;...;end 或 https://…")
        act.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
        act.setTextColor(fg)
        act.setHintTextColor(subColor)
        val alp = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT)
        alp.topMargin = dp(8f)
        root.addView(act, alp)
        val tip = Widgets.text(ctx, (LangKit.t("示例: com.android.settings/.Settings\n")
                ?: "") + (LangKit.t("或 https://example.com") ?: ""),
                11f, subColor, false)
        tip.setPadding(0, dp(6f), 0, 0)
        root.addView(tip, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT))
        val scDlg = AlertDialog.Builder(ctx,
                android.R.style.Theme_DeviceDefault_Dialog_NoActionBar)
                .setTitle(LangKit.t("新建捷径"))
                .setView(root)
                .setPositiveButton(LangKit.t("添加"),
                        DialogInterface.OnClickListener { _: DialogInterface?, _: Int ->
                            var n = name.text.toString().trim()
                            val a = act.text.toString().trim()
                            if (a.isEmpty()) {
                                Toast.makeText(ctx, LangKit.t("请输入活动地址"),
                                        Toast.LENGTH_SHORT).show()
                            } else {
                                if (n.isEmpty()) {
                                    n = LangKit.t("捷径") ?: ""
                                }
                                n = n.replace('|', '/').replace('\n', ' ')
                                val key: String = when {
                                    a.startsWith("http://") || a.startsWith("https://") ->
                                        // v62: 网址快捷方式同剥追踪参数/尾斜杠
                                        "w:$n|" + AppRepo.stripTracking(a)
                                    a.startsWith("#Intent;") -> "i:$n|$a"
                                    a.contains("/") ->
                                        "i:$n|#Intent;action=android.intent.action.MAIN;component=$a;end"
                                    else ->
                                        "i:$n|#Intent;action=android.intent.action.MAIN;package=$a;end"
                                }
                                add(key, n)
                            }
                        })
                .setNegativeButton(LangKit.t("取消"), null)
                .create()
        scDlg.show()
        // v74: 弹窗严格按系统亮暗 + 全局字体
        Palette.applyDialogSurface(scDlg)
        // v239: 标题 "新建捷径" 压浅底显白 —— 按标题文本定位上墨
        Palette.applyDialogTitleInk(scDlg, LangKit.t("新建捷径"))
    }

    /** 加入当前页 (去重) 并关闭, 回调项键供网格高亮定位; 全程容错 */
    private fun add(key: String, label: String?) {
        try {
            // v113: 页满自动顺延
            val dst = AppRepo.autoFlowPage(ctx, pageIdx, rows(), cols())
            val ok = AppRepo.addItem(ctx, dst, key, rows(), cols())
            if (ok && dst != pageIdx) {
                Toast.makeText(ctx, LangKit.f("{0} 已满，已加入 {1}",
                        Prefs.pageName(pageIdx), Prefs.pageName(dst)),
                        Toast.LENGTH_LONG).show()
            } else {
                Toast.makeText(ctx, if (ok) LangKit.f("已添加 {0}", label)
                else LangKit.f("已在列表中: {0}", label),
                        Toast.LENGTH_SHORT).show()
            }
            host.onAdded(key)
            dismiss()
            // v39: 网址项后台识别网站描述 + 图标
            if (ok && key.startsWith("w:")) {
                val bar = key.indexOf('|')
                if (bar > 2) {
                    val u = key.substring(bar + 1)
                    AppRepo.fetchWebIdentityAsync(ctx, key, u, Runnable {
                        try {
                            (ctx as PanelActivity).refreshGrid()
                        } catch (t: Throwable) {
                            // 不崩
                        }
                    })
                }
            }
        } catch (t: Throwable) {
            Toast.makeText(ctx, LangKit.f("添加失败: {0}", t),
                    Toast.LENGTH_SHORT).show()
        }
    }
}
