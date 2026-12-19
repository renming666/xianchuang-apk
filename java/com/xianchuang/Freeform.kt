package com.xianchuang

import android.app.ActivityOptions
import android.content.Context
import android.content.Intent
import android.graphics.Rect
import android.os.Bundle

/**
 * 小窗 (freeform) 启动 (舷窗移植 v28 启动链, 全公开 API):
 *   ActivityOptions.makeBasic() + setLaunchBounds(...)
 *   -> toBundle() 直写 "android.activity.windowingMode"=5 (FREEFORM 序列化键)
 *   -> startActivity(intent, bundle); 失败逐级降级为普通启动。
 * v38: 每次长按都携带 freeform 选项 —— v36 的 FF_DONE 复用策略导致
 *   第二次起长按走普通启动 (小窗不生效), 与真实反馈相反。面板被 ROM
 *   小窗切换压入后台由 v36 断言 (onStop 600ms 原位拉回) 兑底, 不再
 *   用牺牲小窗选项换取面板驻留。
 * v98: 本类迁移 Kotlin (迁移批次三: VerticalLabel.kt / FourSymbols.kt 后
 *   第 3 个叶子类); 曾改 居中等比例几何 + 旋转重发边界。
 * v99: 按反馈 整体回退 v97 口径 ——
 *   ① 几何回 62% 宽 x 66% 高, 左缘 3% / 顶留 8% (v28 语义);
 *   ② 旋转不再重发边界, 任何时刻都不因旋转自动拉起小窗;
 * v100: 按反馈 横屏打开小窗改 居中 ——
 *   竖屏保持 v28/v97 口径 (左缘 3% / 顶留 8%), 横屏改为 水平/垂直
 *   居中 (反馈 "横屏打开小窗面板应该居中"); 尺寸仍 62% 宽 x 66% 高,
 *   不重发边界、不自动拉起的 v99 语义不变。
 * v101 (本版): 按反馈 横屏小窗往上偏移 ——
 *   横屏改 水平居中 + 顶留 8% (v100 垂直居中在真机落不出居中效果,
 *   实测窗口顶缘 33% / 底缘 94%, 系统对小窗边界有自己的再适配);
 *   度量改 最大窗口度量 (API 30+) 兜底 displayMetrics 非整屏。
 *   类保持 Kotlin (迁移批次不变, 仅逻辑修正)。
 * v112/v113: 分屏启动链 (windowingMode=6 直写 → 双扇半屏小窗)。
 * v114 (本版): 按反馈 取消分屏模式 —— v112 起的 "已有小窗再长按
 *   另一应用 = 两者分屏" 整体移除, 长按恒开标准小窗 (62%宽 x 66%高,
 *   v101 口径), splitBounds/launchPair/launchBundle 撤除, 本类回归
 *   v101 时点的纯小窗启动链。
 * v117: 居中复位补发 (反馈 "小窗还是没居中"; web 检索结论: 部分 ROM
 *   新建任务时忽略 setLaunchBounds 用自家默认几何, 而对已存在的
 *   freeform 任务再次携带选项 = 系统按边界复位/带回小窗, 本应用 v38
 *   真机同观察) —— 首启 600ms 后补发一次 同意图+同选项: 任务已在
 *   freeform → 系统按边界复位到请求位 (横屏 = 居中); 已在请求位时
 *   复位无视觉跳动; 仅补发一次, 不循环。状态栏: 小窗前台期间系统栏
 *   归焦点窗口 (小窗应用) 决定, 第三方无法隐藏他人窗口的系统栏 ——
 *   面板重回前台时 onWindowFocusChanged/onResume 即时重隐 (v102 链)。
 * v119 (本版): 网页链接意图 同构化 (反馈 "横竖屏打开快捷方式(网页)
 *   小窗模式会退出面板，打开基础应用正常") —— 无包名 隐式 VIEW
 *   (http/https) 注入默认浏览器包名 (部分 ROM 对隐式链接走全屏接管
 *   特殊链把面板顶出后台; 显式包名与 基础应用 getLaunchIntentForPackage
 *   同构, 小窗后面板保持), 且 网页链接不做 600ms 复位补发 (补发把
 *   浏览器任务再拉前台/压新实例, 面板 Z 序恒被压)。
 * v127 (本版): 按反馈 "小窗会退出问题应该出自v117版本调整" —— 撤
 *   v117 居中复位补发 (600ms 二次启动): 面板已进后台时 补发经
 *   startActivity 把 小窗任务再拉起/重排, 面板任务被 ROM 压出
 *   可见栈 (小窗一开面板就整块退出的根因); 小窗几何回 首启口径
 *   (ROM 对新建任务若忽略边界则不居中, 换面板驻留)。首启链
 *   (窗口模式 5 + 边界) 保持 v38/v99/v115 口径不变。
 */
object Freeform {

    private const val KEY_WINDOWING_MODE = "android.activity.windowingMode"
    private const val WINDOWING_MODE_FREEFORM = 5

    @JvmStatic
    fun open(ctx: Context?, pkg: String?): Boolean {
        if (ctx == null || pkg == null) {
            return false
        }
        return try {
            val i = ctx.packageManager.getLaunchIntentForPackage(pkg)
            if (i != null) {
                if (i.getPackage().isNullOrEmpty()) {
                    i.setPackage(pkg)
                }
                openIntent(ctx, i)
            } else {
                false
            }
        } catch (t: Throwable) {
            // 降级
            false
        }
    }

    @JvmStatic
    fun openIntent(ctx: Context?, src: Intent?): Boolean {
        if (ctx == null || src == null) {
            return false
        }
        return try {
            val base = Intent(src)
            // 与历史小窗链同旗标: NEW_TASK | SINGLE_TOP | CLEAR_WHEN_TASK_RESET
            base.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                    or Intent.FLAG_ACTIVITY_SINGLE_TOP
                    or Intent.FLAG_ACTIVITY_CLEAR_WHEN_TASK_RESET)
            // v119: 网页链接意图 同构化 —— 无包名 隐式 ACTION_VIEW
            // (http/https) 在部分 ROM 走 "外部链接" 特殊链 (全屏接管
            // 当前窗口), 面板被顶出后台 (反馈 "横竖屏打开快捷方式(网页)
            // 小窗模式会退出面板，打开基础应用正常"; 基础应用走
            // getLaunchIntentForPackage 带包名, 小窗后面板保持)。
            // 现解析默认浏览器并显式注入包名, 启动路径与基础应用一致;
            // 解析不到 (QUERY_ALL_PACKAGES 已声明, 可见性无忧) 保持隐式。
            // 此类意图同时不做 600ms 复位补发 —— 补发会把浏览器任务
            // 再次拉到前台/压出新实例, 面板 Z 序恒被压 (基础应用补发
            // 语义不变)。
            val webLink: Boolean = (Intent.ACTION_VIEW == src.action
                    && ("http" == src.data?.scheme
                    || "https" == src.data?.scheme))
            if (webLink && base.getPackage().isNullOrEmpty()) {
                try {
                    val ri = ctx.packageManager.resolveActivity(
                            Intent(Intent.ACTION_VIEW,
                                    android.net.Uri.parse(
                                            "https://www.example.com/")),
                            android.content.pm.PackageManager
                                    .MATCH_DEFAULT_ONLY)
                    val pkg = ri?.activityInfo?.packageName
                    // 排除 系统解析器 (android) / 自包 —— 两者注入都会
                    // startActivity 失败
                    if (!pkg.isNullOrEmpty() && pkg != "android"
                            && pkg != ctx.packageName) {
                        base.setPackage(pkg)
                    }
                } catch (tP: Throwable) {
                    // 注入失败保持隐式 (原行为)
                }
            }
            // v38: 每次长按恒先尝试完整 freeform 选项 (窗口模式 5 + 边界);
            // 已在 freeform 的任务再次携带选项 = 系统按边界复位/带回小窗,
            // 面板若被压入后台由 v36 断言原位拉回。
            try {
                val ao = ActivityOptions.makeBasic()
                ao.setLaunchBounds(launchBounds(ctx))
                val b: Bundle? = ao.toBundle()
                if (b != null) {
                    b.putInt(KEY_WINDOWING_MODE, WINDOWING_MODE_FREEFORM)
                    ctx.startActivity(base, b)
                    // v127: v117 居中复位补发 (600ms 二次启动) 已撤 ——
                    // 面板进后台后 补发把小窗任务再拉起/重排, 面板任务被
                    // ROM 压出可见栈 (小窗一开面板整块退出); 小窗几何回
                    // 首启口径 (v119 网页同构化注释保留作历史参考)
                    return true
                }
            } catch (t: Throwable) {
                // 下一级
            }
            // 第 2 级: 普通 NEW_TASK 带回 (ROM 不支持 freeform 时兜底;
            // 长按恒有响应)
            ctx.startActivity(base)
            true
        } catch (t: Throwable) {
            false
        }
    }

    /**
     * 小窗几何: 屏宽 62% x 屏高 66%;
     * 竖屏 = v28/v97 口径 (左缘 3% / 顶留 8% 停靠);
     * 横屏 = 水平 + 垂直居中 (v115 按反馈 "横屏打开小窗窗口还是会沉入
     * 底部（没有居中）"; v101 曾改 顶留 8%, 真机仍沉底)。
     * v115 根因修复: 部分 ROM 横屏下 maximumWindowMetrics / displayMetrics
     * 仍回竖屏口径 (w<h), 据此算出的小窗高 1584 > 屏高 1080, 系统裁界
     * 时把窗口压到屏底 —— 现 横屏且 w<h 时互换度量 (反向同), 请求边界
     * 恒落在实际屏内。
     * 度量仍优先 最大窗口度量 (API 30+), 兑底 displayMetrics。
     */
    @JvmStatic
    fun launchBounds(ctx: Context): Rect {
        var w = ctx.resources.displayMetrics.widthPixels
        var h = ctx.resources.displayMetrics.heightPixels
        try {
            val wm = ctx.getSystemService(android.view.WindowManager::class.java)
            if (wm != null) {
                val b = wm.maximumWindowMetrics.bounds
                if (b.width() > 0 && b.height() > 0) {
                    w = b.width()
                    h = b.height()
                }
            }
        } catch (t: Throwable) {
            // 回落 displayMetrics
        }
        val land: Boolean = try {
            (ctx.resources.configuration.orientation
                    == android.content.res.Configuration.ORIENTATION_LANDSCAPE)
        } catch (t: Throwable) {
            w > h
        }
        // v115: 度量防呆 —— 横屏仍报竖屏口径 (w<h) 时互换, 竖屏报横屏
        // 口径 (w>h) 时同; 否则小窗高超出屏高, 系统裁界沉底
        if (land && w < h) {
            val t = w
            w = h
            h = t
        } else if (!land && w > h) {
            val t = w
            w = h
            h = t
        }
        val bw = Math.round(w * 0.62f)
        val bh = Math.round(h * 0.66f)
        val l: Int
        val t0: Int
        if (land) {
            // v115: 横屏 = 水平 + 垂直居中 (反馈 "没有居中")
            l = Math.max(0, Math.round((w - bw) / 2f))
            t0 = Math.max(0, Math.round((h - bh) / 2f))
        } else {
            l = Math.max(0, Math.round(w * 0.03f))
            t0 = Math.max(0, Math.round(h * 0.08f))
        }
        return Rect(l, t0, l + bw, t0 + bh)
    }

}
