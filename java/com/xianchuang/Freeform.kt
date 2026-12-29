package com.xianchuang

import android.app.ActivityOptions
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Rect
import android.view.WindowManager

/**
 * 小窗链 (系统自由窗口) —— v235 起是唯一的小窗实现 (自绘浮窗整体退役)。
 *
 * 覆盖: 网址项 (按系统解析结果交给 Hermit 轻应用 / 默认浏览器)、应用项、
 * 捷径项、原生意图项。
 *
 * v232 根因修复: v229–v231 用反射调 `ActivityOptions.setLaunchWindowingMode`
 * 设置窗口模式 —— 那是 @hide 方法, targetSdk 37 的运行时上取不到/不生效,
 * 于是只剩 setLaunchBounds, 系统就把应用当普通任务启动 = **全屏**。
 * 现在改为直接往 options Bundle 里写 `android.activity.windowingMode = 5`
 * (v101–v225 的老口径, 已由 v225 包内字节码核对), 小窗才真正成型。
 *
 * 几何同老口径: 用 `getMaximumWindowMetrics()` 取整屏(含系统栏)尺寸, 加
 * 朝向不符时的宽高互换防护, 取 62% × 66%; 竖屏落 左3%/上8%, 横屏居中。
 */
object Freeform {

    private const val WINDOWING_MODE_FREEFORM = 5

    /** 老口径启动标志: NEW_TASK | SINGLE_TOP | CLEAR_WHEN_TASK_RESET (0x30080000) */
    private const val LAUNCH_FLAGS = 0x30080000

    /** 项 → 小窗启动; 返回 false 由调用方回落 */
    @JvmStatic
    fun openItem(ctx: Context?, it: AppRepo.Item?): Boolean {
        if (ctx == null || it == null) {
            return false
        }
        val i = intentOf(ctx, it) ?: return false
        return startInWindow(ctx, i)
    }

    /** 指定窗口模式启动项 (v235 试验用: 5=FREEFORM, 6=MULTI_WINDOW) */
    @JvmStatic
    fun openItemMode(ctx: Context?, it: AppRepo.Item?, mode: Int): Boolean {
        if (ctx == null || it == null) {
            return false
        }
        val i = intentOf(ctx, it) ?: return false
        return startInWindow(ctx, i, mode)
    }

    /** 指定窗口模式启动网址 */
    @JvmStatic
    fun openUrlMode(ctx: Context?, url: String?, mode: Int): Boolean {
        if (ctx == null || url == null || url.length == 0) {
            return false
        }
        try {
            return startInWindow(ctx,
                    Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url)), mode)
        } catch (t: Throwable) {
            return false
        }
    }

    /** 网址 → 按系统解析结果交给真实处理者 (Hermit 轻应用 / 默认浏览器)。
     *  解析不到可用的第三方处理者时返回 false, 由调用方回落自绘浮窗。 */
    @JvmStatic
    fun openUrl(ctx: Context?, url: String?): Boolean {
        if (ctx == null || url == null || url.length == 0) {
            return false
        }
        try {
            return startInWindow(ctx,
                    Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url)))
        } catch (t: Throwable) {
            return false
        }
    }

    /** 清单外捷径 (LauncherApps 原生 ShortcutInfo, Hermit 轻应用走这一路)
     *  也带同一套窗口选项, 不再退化成"按包名启动"。 */
    @JvmStatic
    fun openShortcut(ctx: Context?, pkg: String?, sid: String?): Boolean {
        if (ctx == null || pkg == null || sid == null) {
            return false
        }
        try {
            val la = ctx.getSystemService(Context.LAUNCHER_APPS_SERVICE)
                    as android.content.pm.LauncherApps
            la.startShortcut(pkg, sid, null, boundsBundle(ctx),
                    android.os.Process.myUserHandle())
            return true
        } catch (t: Throwable) {
            return false
        }
    }

    /** 项 → 启动意图 (与 AppGridView.freeformIntentOf 同源) */
    @JvmStatic
    fun intentOf(ctx: Context, it: AppRepo.Item?): Intent? {
        if (it == null) {
            return null
        }
        try {
            if (it.kind == AppRepo.KIND_SHORTCUT) {
                // 捷径只认它自己的意图 —— 取不到就返回 null, 让调用方回落
                // startShortcut; 绝不能拿 getLaunchIntentForPackage 顶替,
                // 那会把 轻应用 之类开成该应用的本地界面 (v360)
                val r = AppRepo.findRef(it.pkg, it.shortId)
                return if (r != null && r.launch != null) Intent(r.launch)
                else null
            }
            if (it.kind == AppRepo.KIND_WEB) {
                val u = AppRepo.webLaunchUrlOf(it)
                if (u == null || u.length == 0) {
                    return null
                }
                return Intent(Intent.ACTION_VIEW, android.net.Uri.parse(u))
            }
            return if (it.launch != null) Intent(it.launch)
            else ctx.packageManager.getLaunchIntentForPackage(it.pkg)
        } catch (t: Throwable) {
            return null
        }
    }

    /** 真正落到窗口的一步: 补标志、定目标包、写入窗口模式与边界 */
    private fun startInWindow(ctx: Context, raw: Intent,
                              mode: Int = WINDOWING_MODE_FREEFORM): Boolean {
        try {
            val i = Intent(raw)
            i.addFlags(LAUNCH_FLAGS)
            // v360: 网址意图不再钉包 —— 钉包会绕过系统的处理者偏好, 把
            // "Hermit 轻应用" 这类接管某个域名的容器换成同域名的本地应用
            // (反馈 "酷安轻应用长按开小窗变成本地应用")。与单击同路: 交给
            // 系统按默认/优先处理者解析, 小窗里起的才是轻应用本身。
            ctx.startActivity(i, boundsBundle(ctx, mode))
            return true
        } catch (t: Throwable) {
            return false
        }
    }

    /** 窗口选项: 边界 + `android.activity.windowingMode=5` (自由窗) */
    private fun boundsBundle(ctx: Context,
                             mode: Int = WINDOWING_MODE_FREEFORM): android.os.Bundle {
        val opts = ActivityOptions.makeBasic()
        try {
            opts.setLaunchBounds(launchBounds(ctx))
        } catch (t: Throwable) {
            // 不崩
        }
        val b = opts.toBundle()
        try {
            b.putInt("android.activity.windowingMode", mode)
        } catch (t: Throwable) {
            // 不崩
        }
        return b
    }

    /** 62% × 66% 的落位: 竖屏 左3%/上8%, 横屏居中 */
    private fun launchBounds(ctx: Context): Rect {
        val dm = ctx.resources.displayMetrics
        var sw = dm.widthPixels
        var sh = dm.heightPixels
        try {
            val wm = ctx.getSystemService(WindowManager::class.java)
            if (wm != null) {
                val r = wm.maximumWindowMetrics.bounds
                if (r.width() > 0 && r.height() > 0) {
                    sw = r.width()
                    sh = r.height()
                }
            }
        } catch (t: Throwable) {
            // 用 displayMetrics
        }
        val land = ctx.resources.configuration.orientation ==
                Configuration.ORIENTATION_LANDSCAPE
        // 尺寸与朝向不一致时互换 (旋转瞬间 displayMetrics 可能仍是旧朝向)
        if (land && sw < sh) {
            val t = sw
            sw = sh
            sh = t
        } else if (!land && sw > sh) {
            val t = sw
            sw = sh
            sh = t
        }
        val w = Math.round(sw * 0.62f)
        val h = Math.round(sh * 0.66f)
        val x: Int
        val y: Int
        if (land) {
            x = Math.max(0, Math.round((sw - w) / 2f))
            y = Math.max(0, Math.round((sh - h) / 2f))
        } else {
            x = Math.max(0, Math.round(sw * 0.03f))
            y = Math.max(0, Math.round(sh * 0.08f))
        }
        return Rect(x, y, x + w, y + h)
    }
}
