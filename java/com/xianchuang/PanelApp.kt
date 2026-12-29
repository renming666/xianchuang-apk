package com.xianchuang

import android.app.Application
import android.content.Context
import android.util.Log
import android.widget.Toast
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.PrintWriter
import java.io.StringWriter
import java.nio.charset.Charset
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 舷窗 - 设定面板 + 轻应用, 全新架构独立实现 (舷窗 v3 起)。
 * v9: 未捕获异常落盘 (files/xc_crash.txt), 繁项页可见 "最近异常" 便于定位。
 * v13: 拦截闪退 —— 异常落盘 + 轻提示后不再交给系统默认处理 (进程不再被杀,
 * 系统不再弹 "已停止运行"); 10 秒内连发 6 次才转交系统 (防死循环);
 * 另存滚动历史 xc_crash_log.txt (累计多条, 上限 24KB) 便于回溯。
 *
 * v186: Java -> Kotlin (第 11 个迁移文件)。清单里仍是
 * com.xianchuang.PanelApp, 类名/包名不变, 无需改 AndroidManifest。
 */
class PanelApp : Application() {

    companion object {
        const val CRASH_FILE = "xc_crash.txt"
        const val CRASH_HIST = "xc_crash_log.txt"

        /** 死循环保险: 近 10 秒崩溃次数上限 (超过转交系统) */
        private const val LOOP_LIMIT = 6
        private const val LOOP_WINDOW_MS = 10000L
        private var firstCrashAt = 0L
        private var burstCount = 0

        /** 最近异常首行 (无 = 空串) */
        @JvmStatic
        fun lastCrashLine(c: Context): String {
            try {
                val f = File(c.filesDir, CRASH_FILE)
                if (!f.exists()) return ""
                val inp = FileInputStream(f)
                val buf = ByteArray(Math.min(4096, inp.available()))
                var n = 0
                while (n < buf.size) {
                    val r = inp.read(buf, n, buf.size - n)
                    if (r < 0) break
                    n += r
                }
                inp.close()
                val s = String(buf, 0, n, Charset.forName("UTF-8"))
                val nl = s.indexOf('\n')
                val line = if (nl > 0) s.substring(0, nl) else s
                return if (line.length > 90) line.substring(0, 90) + "…" else line
            } catch (t: Throwable) {
                return ""
            }
        }

        /** 最近异常全文 (供繁项查看/复制; 无 = 空串) */
        @JvmStatic
        fun readCrash(c: Context): String {
            try {
                val f = File(c.filesDir, CRASH_FILE)
                if (!f.exists()) return ""
                val inp = FileInputStream(f)
                val buf = ByteArray(Math.min(16384, inp.available()))
                var n = 0
                while (n < buf.size) {
                    val r = inp.read(buf, n, buf.size - n)
                    if (r < 0) break
                    n += r
                }
                inp.close()
                return String(buf, 0, n, Charset.forName("UTF-8"))
            } catch (t: Throwable) {
                return ""
            }
        }

        private var self: PanelApp? = null

        /** v352: 被兜住的异常也落盘 —— 面板能开时在 繁项>最近异常 看全文 */
        @JvmStatic
        fun noteCaught(e: Throwable?) {
            if (e == null) {
                return
            }
            try {
                self?.writeCrash(e)
            } catch (t: Throwable) {
                // 不崩
            }
        }

        /** 追加写入并封顶 (超限丢最旧一半) */
        private fun appendCapped(f: File, add: String, cap: Int) {
            try {
                var old = ""
                if (f.exists()) {
                    val inp = FileInputStream(f)
                    val buf = ByteArray(Math.min(f.length(), cap.toLong()).toInt())
                    var n = 0
                    while (n < buf.size) {
                        val r = inp.read(buf, n, buf.size - n)
                        if (r < 0) break
                        n += r
                    }
                    inp.close()
                    old = String(buf, 0, n, Charset.forName("UTF-8"))
                }
                var out = old + add
                if (out.length > cap) {
                    out = out.substring(out.length - cap)
                }
                val fo = FileOutputStream(f, false)
                fo.write(out.toByteArray(Charset.forName("UTF-8")))
                fo.close()
            } catch (t: Throwable) {
                // 历史写失败不影响主档
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        self = this
        Prefs.init(this)
        // v178: 莫奈取色初始化 (面板/窗口/线框/抹痕/匾 统一色源)
        try {
            Palette.initMonet(this)
        } catch (tM: Throwable) {
            // 取色失败不影响启动
        }
        Prefs.stampVer(this, 7)
        purgeOrphanSolidBg()
        try {
            val prev = Thread.getDefaultUncaughtExceptionHandler()
            Thread.setDefaultUncaughtExceptionHandler { t, e ->
                var overflow = false
                try {
                    val now = System.currentTimeMillis()
                    if (firstCrashAt <= 0 || now - firstCrashAt > LOOP_WINDOW_MS) {
                        firstCrashAt = now
                        burstCount = 1
                    } else {
                        burstCount++
                    }
                    overflow = burstCount > LOOP_LIMIT
                } catch (tt: Throwable) {
                    overflow = false
                }
                writeCrash(e)
                // v350: 崩溃全文同时放剪贴板 —— 面板打不开时用户没法进
                // 繁项看 "最近异常", 但一条粘贴就能把栈贴回来定位
                var stack = ""
                try {
                    val sw = java.io.StringWriter()
                    e.printStackTrace(java.io.PrintWriter(sw))
                    stack = sw.toString()
                    if (stack.length > 6000) {
                        stack = stack.substring(0, 6000)
                    }
                    val cm = getSystemService(Context.CLIPBOARD_SERVICE)
                            as android.content.ClipboardManager
                    cm.setPrimaryClip(android.content.ClipData
                            .newPlainText("xc_crash", stack))
                } catch (tc: Throwable) {
                    // 剪贴板失败不碍事
                }
                // v351: 再把栈贴到屏幕上 —— 面板打不开时这是唯一可见通道
                try {
                    CrashCard.show(this, stack)
                } catch (t4: Throwable) {
                    // 不崩
                }
                if (overflow) {
                    // 崩溃风暴: 转交系统 (避免无休止重启循环)
                    if (prev != null) {
                        prev.uncaughtException(t, e)
                    } else {
                        Runtime.getRuntime().exit(2)
                    }
                    return@setDefaultUncaughtExceptionHandler
                }
                // 拦截: 落盘已毕, 进程存活 (主线程 Looper 继续跑下一帧)
                try {
                    if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) {
                        // v350: Toast 直接带异常首行 (一屏截图即可定位),
                        // 全文同时留在剪贴板里
                        val head = lastCrashLine(this)
                        val msg = if (head == null || head.isEmpty())
                            LangKit.t("已拦截异常: 详情已复制到剪贴板")
                        else LangKit.t("异常: ") + head
                        Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
                    }
                } catch (t3: Throwable) {
                    // 提示失败不碍事
                }
            }
        } catch (t: Throwable) {
            Log.w("PanelApp", "crash logger unavailable")
        }
    }

    /**
     * v77/v98: 清理「错误生成的底图」—— 没有图片可用的自设档复位回
     * 四象·朱雀 (0), 并删除已无任何作用域引用的 solid_bg* 孤儿文件。
     */
    private fun purgeOrphanSolidBg() {
        try {
            val refs = HashSet<String>()
            if (Prefs.solidTheme() == 7) {
                val p = Prefs.solidImage()
                if (p == null || p.isEmpty() || !File(p).exists()) {
                    Prefs.solidTheme(0)
                } else {
                    refs.add(p)
                }
            }
            for (i in 0 until Prefs.PAGE_MAX) {
                if (Prefs.pgSolidTheme(i) == 7) {
                    val p = Prefs.pgSolidImage(i)
                    if (p == null || p.isEmpty() || !File(p).exists()) {
                        Prefs.pgSolidTheme(i, 0)
                    } else {
                        refs.add(p)
                    }
                }
            }
            val all = filesDir.listFiles()
            if (all != null) {
                for (f in all) {
                    if (!f.name.startsWith("solid_bg")) continue
                    if (!refs.contains(f.absolutePath)) {
                        f.delete()
                    }
                }
            }
        } catch (t: Throwable) {
            // 清理失败不碍事
        }
    }

    /** 最新一次异常落盘 (xc_crash.txt) + 滚动历史 (xc_crash_log.txt) */
    private fun writeCrash(e: Throwable) {
        try {
            val ts = SimpleDateFormat("MM-dd HH:mm:ss", Locale.US).format(Date())
            val sw = StringWriter()
            e.printStackTrace(PrintWriter(sw))
            var body = sw.toString()
            if (body.length > 6000) {
                body = body.substring(0, 6000)
            }
            val sb = StringBuilder()
            sb.append(ts).append(" ").append(e.javaClass.name)
                .append(": ").append(e.message?.toString() ?: "null").append('\n')
                .append(body)
            val f = File(filesDir, CRASH_FILE)
            val fo = FileOutputStream(f, false)
            fo.write(sb.toString().toByteArray(Charset.forName("UTF-8")))
            fo.close()
            appendCapped(
                File(filesDir, CRASH_HIST),
                sb.append('\n').toString(), 24 * 1024
            )
        } catch (t2: Throwable) {
            // 落盘失败静默
        }
    }
}
