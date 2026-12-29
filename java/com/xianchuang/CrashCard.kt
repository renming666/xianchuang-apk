package com.xianchuang

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/**
 * v351: 崩溃现场卡片 —— "面板打不开" 时用户进不了 繁项>最近异常,
 * 剪贴板在部分 ROM 的收尾阶段也写不进, 索性把栈直接贴到屏幕上
 * (overlay 窗口, 不依赖任何 Activity): 顶部一行异常本体, 下面全栈可滚,
 * 底部 复制 / 关闭。一张截图即可定位。
 */
object CrashCard {

    private var shownFor = ""

    @JvmStatic
    fun show(c: Context?, text: String?) {
        if (c == null || text == null || text.isEmpty()) {
            return
        }
        if (shownFor == text) {
            return
        }
        shownFor = text
        val app = c.applicationContext
        Handler(Looper.getMainLooper()).post {
            try {
                val wm = app.getSystemService(Context.WINDOW_SERVICE) as WindowManager
                val dp = { v: Float ->
                    TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v,
                            app.resources.displayMetrics).toInt()
                }
                val card = LinearLayout(app)
                card.orientation = LinearLayout.VERTICAL
                card.setPadding(dp(14f), dp(12f), dp(14f), dp(10f))
                val bg = GradientDrawable()
                bg.cornerRadius = dp(14f).toFloat()
                bg.setColor(0xF21A1D22.toInt())
                bg.setStroke(dp(1f), 0x66FFFFFF)
                card.background = bg

                val head = TextView(app)
                val firstLine = text.indexOf('\n').let { if (it > 0) text.substring(0, it) else text }
                head.text = firstLine
                head.setTextColor(0xFFFF8A80.toInt())
                head.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                head.typeface = Typeface.MONOSPACE
                head.setPadding(0, 0, 0, dp(6f))
                card.addView(head)

                val sv = ScrollView(app)
                val body = TextView(app)
                body.text = text
                body.setTextColor(0xFFE8EAED.toInt())
                body.setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f)
                body.typeface = Typeface.MONOSPACE
                body.setTextIsSelectable(true)
                sv.addView(body, ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT))
                card.addView(sv, LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, dp(230f)))

                val row = LinearLayout(app)
                row.orientation = LinearLayout.HORIZONTAL
                row.gravity = Gravity.END
                val copy = Button(app)
                copy.text = LangKit.t("复制")
                copy.setOnClickListener {
                    try {
                        val cm = app.getSystemService(Context.CLIPBOARD_SERVICE)
                                as ClipboardManager
                        cm.setPrimaryClip(ClipData.newPlainText("xc_crash", text))
                    } catch (t: Throwable) {
                        // 不崩
                    }
                }
                row.addView(copy)
                val close = Button(app)
                close.text = LangKit.t("关闭")
                close.setOnClickListener {
                    try {
                        (card.parent as? ViewGroup)?.removeView(card)
                        // 关掉后允许下次再弹
                        shownFor = ""
                    } catch (t: Throwable) {
                        // 不崩
                    }
                }
                row.addView(close)
                card.addView(row, LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT))

                val lp = WindowManager.LayoutParams(
                        WindowManager.LayoutParams.MATCH_PARENT,
                        WindowManager.LayoutParams.WRAP_CONTENT,
                        if (Build.VERSION.SDK_INT >= 26)
                            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                        else WindowManager.LayoutParams.TYPE_PHONE,
                        WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
                        android.graphics.PixelFormat.TRANSLUCENT)
                lp.gravity = Gravity.TOP
                lp.y = dp(90f)
                wm.addView(card, lp)
            } catch (t: Throwable) {
                // 弹不出就算了 (无悬浮窗权限时)
            }
        }
    }
}
