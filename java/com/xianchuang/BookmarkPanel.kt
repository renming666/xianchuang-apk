package com.xianchuang

import android.app.AlertDialog
import android.content.Context
import android.content.DialogInterface
import android.content.Intent
import android.graphics.drawable.Drawable
import android.net.Uri
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

/**
 * 书签列表 (v136 新建, v189 转 Kotlin): 独立于各页应用列表的书签栈。
 *
 * 反馈:
 *  - "深链导入不再直接加入当前应用列表, 统一写入独立书签列表";
 *  - "无本体的导入链接也不再进 添加网页窗口, 同样落入书签列表";
 *  - "在当前列表点击 列表胶囊 时, 应用列表整体替换为书签列表
 *    (含书签项的展示与启动链路)";
 *  - "说明属新增一页: 描述书签列表打开方式"。
 *
 * 形态 = 覆盖应用列表区域的整幅书签页 (与 应用列表 同一矩形, 视觉上
 * 整体替换, 非弹窗叠加): 页首 牌名 书签 + 页数, 页尾 返回列表胶囊;
 * 行 = 形状裁形图标 + 名称 + 网址 (与网页项同源), 单击 = 浏览器打开
 * (与列表同链), 长按 = 移除书签。
 *
 * 数据全走 AppRepo.bookmarkItems (键栈在 Prefs.bookmarks), 展示/启动
 * 与网页项共用 AppRepo.Item 链路, 零新增图标/描述存储。
 */
class BookmarkPanel(c: Context, private val host: Host?) : FrameLayout(c) {

    interface Host {
        /** 返回应用列表 (关闭书签页) */
        fun onClose()

        /** 书签项启动 (面板收/悬浮口径由宿主决定) */
        fun onLaunch(it: AppRepo.Item)

        /** 书签增删后 (宿主刷新状态) */
        fun onBookmarksChanged()
    }

    private val ctx: Context = c
    private val list: LinearLayout
    private val count: TextView
    private val sc: ScrollView
    private val dark: Int
    private val fg: Int
    private val sub: Int
    private val cardBg: Int

    init {
        dark = if (Palette.isSystemDark(c)) 1 else 0
        cardBg = if (dark == 1) 0xFF202328.toInt() else 0xFFF7F9FB.toInt()
        fg = Palette.invertLuminance(cardBg)
        sub = if (dark == 1) 0xFF9AA3AD.toInt() else 0xFF7A848E.toInt()

        // 底幕: 轻暗 (书签页本体盖满内容区, 底幕只做层序分界)
        setBackgroundColor(0x22000000)
        isClickable = true

        val page = LinearLayout(c)
        page.orientation = LinearLayout.VERTICAL
        page.background = Widgets.roundBg(cardBg, dp(20f).toFloat())
        page.setPadding(dp(14f), dp(10f), dp(14f), dp(10f))
        val plp = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )
        plp.leftMargin = dp(6f)
        plp.rightMargin = dp(6f)
        plp.topMargin = dp(6f)
        plp.bottomMargin = dp(6f)
        addView(page, plp)

        // 页首: 牌名 (宋式: 字距微开) + 页数 + 返回列表胶囊
        val head = LinearLayout(c)
        head.orientation = LinearLayout.HORIZONTAL
        head.gravity = Gravity.CENTER_VERTICAL
        val title = Widgets.text(c, LangKit.t("书签"), 17f, fg, true)
        title.letterSpacing = 0.12f
        title.includeFontPadding = false
        head.addView(
            title, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        )
        count = Widgets.text(c, "", 10.5f, sub, false)
        count.setPadding(dp(8f), dp(2f), 0, 0)
        head.addView(
            count, LinearLayout.LayoutParams(
                0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f
            )
        )
        val back = Widgets.text(c, LangKit.t("返回列表"), 11f, fg, false)
        back.gravity = Gravity.CENTER
        back.setPadding(dp(14f), dp(7f), dp(14f), dp(7f))
        back.background = Widgets.SmearMask(cardBg, dark == 1, dp(14f).toFloat(), false, 0f)
        back.setOnClickListener { host?.onClose() }
        head.addView(
            back, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        )
        page.addView(
            head, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        )

        val dash = Widgets.DashLineH(c, (fg and 0x00FFFFFF) or 0x55000000)
        val dlp = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(12f)
        )
        dlp.topMargin = dp(6f)
        page.addView(dash, dlp)

        sc = ScrollView(c)
        sc.isVerticalScrollBarEnabled = false
        sc.clipToPadding = false
        list = LinearLayout(c)
        list.orientation = LinearLayout.VERTICAL
        list.setPadding(0, dp(2f), 0, dp(6f))
        sc.addView(
            list, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        )
        page.addView(
            sc, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
            )
        )

        refresh()
    }

    private fun dp(v: Float): Int =
        Math.round(v * ctx.resources.displayMetrics.density)

    /** 书签栈变化后重建 (增删/描述落盘后由宿主调用) */
    fun refresh() {
        list.removeAllViews()
        val items: List<AppRepo.Item> = try {
            AppRepo.bookmarkItems(ctx)
        } catch (t: Throwable) {
            java.util.ArrayList<AppRepo.Item>()
        }
        count.text = LangKit.f("{0} 项", items.size)
        // v140: 最近打开 —— 面板内启动过的应用/快捷方式/网页, 作为书签页
        // 顶部的快捷区 (反馈 "将应用浏览记录作为捷径放在书签列表")
        val hist: List<AppRepo.Item> = try {
            AppRepo.historyItems(ctx, 10)
        } catch (t: Throwable) {
            java.util.ArrayList<AppRepo.Item>()
        }
        if (hist.isNotEmpty()) {
            val hHead = LinearLayout(ctx)
            hHead.orientation = LinearLayout.HORIZONTAL
            hHead.gravity = Gravity.CENTER_VERTICAL
            val ht = Widgets.text(ctx, LangKit.t("最近打开"), 11.5f, sub, false)
            ht.letterSpacing = 0.08f
            hHead.addView(
                ht, LinearLayout.LayoutParams(
                    0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f
                )
            )
            val clr = Widgets.text(ctx, LangKit.t("清空"), 10.5f, sub, false)
            clr.setPadding(dp(10f), dp(4f), dp(10f), dp(4f))
            clr.background = Widgets.SmearMask(cardBg, dark == 1, dp(12f).toFloat(), false, 0f)
            clr.setOnClickListener {
                try {
                    AppRepo.clearHistory()
                } catch (t: Throwable) {
                    // 不崩
                }
                refresh()
            }
            hHead.addView(
                clr, LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            )
            hHead.setPadding(dp(4f), dp(2f), dp(4f), dp(2f))
            list.addView(
                hHead, LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            )
            for (i in hist.indices) {
                list.addView(
                    row(hist[i], true), LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    )
                )
            }
            val hd = Widgets.DashLineH(ctx, (fg and 0x00FFFFFF) or 0x22000000)
            val hdl = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(8f)
            )
            hdl.topMargin = dp(2f)
            hdl.bottomMargin = dp(2f)
            list.addView(hd, hdl)
        }
        if (items.isEmpty() && hist.isEmpty()) {
            val empty = Widgets.text(
                ctx,
                LangKit.t("暂无书签\n在任意页面长按选中链接，选「舷窗」导入"),
                12f, sub, false
            )
            empty.gravity = Gravity.CENTER
            empty.setLineSpacing(dp(3f).toFloat(), 1.15f)
            empty.setPadding(dp(10f), dp(28f), dp(10f), dp(28f))
            list.addView(
                empty, LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            )
            return
        }
        for (i in items.indices) {
            list.addView(
                row(items[i], false), LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            )
            if (i < items.size - 1) {
                val d = Widgets.DashLineH(ctx, (fg and 0x00FFFFFF) or 0x22000000)
                list.addView(
                    d, LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, dp(8f)
                    )
                )
            }
        }
    }

    private fun row(item: AppRepo.Item, fromHistory: Boolean): View {
        val r = LinearLayout(ctx)
        r.orientation = LinearLayout.HORIZONTAL
        r.gravity = Gravity.CENTER_VERTICAL
        r.setPadding(dp(4f), dp(8f), dp(4f), dp(8f))
        val iv = ImageView(ctx)
        var d: Drawable? = null
        try {
            d = AppRepo.iconFor(ctx, item, Prefs.iconStyle())
        } catch (t: Throwable) {
            d = null
        }
        if (d == null) {
            try {
                d = AppRepo.letterDrawable(ctx, item.label)
            } catch (t: Throwable) {
                d = null
            }
        }
        iv.setImageDrawable(d)
        r.addView(iv, LinearLayout.LayoutParams(dp(40f), dp(40f)))
        val col = LinearLayout(ctx)
        col.orientation = LinearLayout.VERTICAL
        val clp = LinearLayout.LayoutParams(
            0,
            ViewGroup.LayoutParams.WRAP_CONTENT, 1f
        )
        clp.leftMargin = dp(12f)
        r.addView(col, clp)
        val nm = if (item.label == null || item.label.length == 0)
            AppRepo.defaultWebName(AppRepo.webUrlOf(item)) else item.label
        val name = Widgets.text(ctx, nm, 13f, fg, false)
        name.isSingleLine = true
        name.ellipsize = android.text.TextUtils.TruncateAt.END
        col.addView(
            name, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        )
        var desc = AppRepo.itemDescOf(item)
        if (desc.length == 0) {
            desc = AppRepo.simplifyUrl(AppRepo.webUrlOf(item))
        }
        if (desc != null && desc.length > 0) {
            val dv = Widgets.text(ctx, desc, 10.5f, sub, false)
            dv.isSingleLine = true
            dv.ellipsize = android.text.TextUtils.TruncateAt.END
            dv.setPadding(0, dp(2f), 0, 0)
            col.addView(
                dv, LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            )
        }
        r.setOnClickListener { host?.onLaunch(item) }
        r.setOnLongClickListener {
            if (fromHistory) {
                showHistoryMenu(item)
            } else {
                showRowMenu(item)
            }
            true
        }
        return r
    }

    /** v140: 长按 最近打开 项: 可转成正式书签, 或从最近移除 */
    private fun showHistoryMenu(it: AppRepo.Item) {
        val saved = try {
            AppRepo.isBookmarked(it.key)
        } catch (t: Throwable) {
            false
        }
        val tSave = LangKit.t("加入书签")
        val tDrop = LangKit.t("从最近移除")
        val items = if (saved) arrayOf(tDrop) else arrayOf(tSave, tDrop)
        val dlg = AlertDialog.Builder(
            ctx,
            android.R.style.Theme_DeviceDefault_Dialog_NoActionBar
        )
            .setTitle(it.label)
            .setItems(
                items,
                DialogInterface.OnClickListener { _, which ->
                    val sel = items[which]
                    if (tSave == sel) {
                        try {
                            AppRepo.addBookmark(ctx, it.key)
                        } catch (t: Throwable) {
                            // 不崩
                        }
                        host?.onBookmarksChanged()
                        Toast.makeText(
                            ctx, LangKit.t("已加入书签"),
                            Toast.LENGTH_SHORT
                        ).show()
                    } else {
                        try {
                            AppRepo.removeHistory(it.key)
                        } catch (t: Throwable) {
                            // 不崩
                        }
                    }
                    refresh()
                }
            )
            .setNegativeButton(LangKit.t("取消"), null)
            .create()
        dlg.show()
        Palette.applyDialogSurface(dlg)
    }

    /** 长按书签项: 移除书签 */
    private fun showRowMenu(it: AppRepo.Item) {
        val items = arrayOf(LangKit.t("移除书签"))
        val dlg = AlertDialog.Builder(
            ctx,
            android.R.style.Theme_DeviceDefault_Dialog_NoActionBar
        )
            .setTitle(it.label)
            .setItems(
                items,
                DialogInterface.OnClickListener { _, which ->
                    if (which == 0) {
                        try {
                            AppRepo.removeBookmark(it.key)
                        } catch (t: Throwable) {
                            // 不崩
                        }
                        refresh()
                        host?.onBookmarksChanged()
                        Toast.makeText(
                            ctx, LangKit.t("已移除书签"),
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
            )
            .setNegativeButton(LangKit.t("取消"), null)
            .create()
        dlg.show()
        Palette.applyDialogSurface(dlg)
    }

    companion object {
        /** 书签项启动链: 应用/快捷方式/意图项按其意图启动, 网页项走浏览器 */
        @JvmStatic
        fun launch(c: Context, it: AppRepo.Item?) {
            try {
                AppRepo.recordLaunch(c, it?.key)
            } catch (tH: Throwable) {
                // 记不上不影响启动
            }
            if (it != null && it.launch != null) {
                try {
                    val li = Intent(it.launch)
                    li.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    c.startActivity(li)
                    return
                } catch (t0: Throwable) {
                    // 意图失效 -> 落到下面的浏览器分支
                }
            }
            try {
                val i = Intent(
                    Intent.ACTION_VIEW,
                    Uri.parse(AppRepo.webLaunchUrlOf(it))
                )
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                c.startActivity(i)
            } catch (t: Throwable) {
                try {
                    if (it != null && it.url != null) {
                        val i = Intent(Intent.ACTION_VIEW, Uri.parse(it.url))
                        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        c.startActivity(i)
                    }
                } catch (t2: Throwable) {
                    Toast.makeText(
                        c, LangKit.t("打开失败"),
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        }
    }
}
