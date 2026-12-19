package com.xianchuang;

import android.app.Application;
import android.content.Context;
import android.util.Log;
import android.widget.Toast;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.Charset;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * 舷窗 - 设定面板 + 轻应用, 全新架构独立实现 (舷窗 v3 起)。
 * v9: 未捕获异常落盘 (files/xc_crash.txt), 繁项页可见 "最近异常" 便于定位。
 * v13: 拦截闪退 —— 异常落盘 + 轻提示后不再交给系统默认处理 (进程不再被杀,
 * 系统不再弹 "已停止运行"); 10 秒内连发 6 次才转交系统 (防死循环);
 * 另存滚动历史 xc_crash_log.txt (累计多条, 上限 24KB) 便于回溯。
 */
public class PanelApp extends Application {

    public static final String CRASH_FILE = "xc_crash.txt";
    public static final String CRASH_HIST = "xc_crash_log.txt";
    /** 死循环保险: 近 10 秒崩溃次数上限 (超过转交系统) */
    private static final int LOOP_LIMIT = 6;
    private static final long LOOP_WINDOW_MS = 10000L;
    private static long firstCrashAt = 0L;
    private static int burstCount = 0;

    @Override
    public void onCreate() {
        super.onCreate();
        Prefs.init(this);
        Prefs.stampVer(this, 7);
        purgeOrphanSolidBg();
        try {
            final Thread.UncaughtExceptionHandler prev =
                    Thread.getDefaultUncaughtExceptionHandler();
            Thread.setDefaultUncaughtExceptionHandler(new Thread.UncaughtExceptionHandler() {
                @Override
                public void uncaughtException(Thread t, Throwable e) {
                    boolean overflow = false;
                    try {
                        long now = System.currentTimeMillis();
                        if (firstCrashAt <= 0 || now - firstCrashAt > LOOP_WINDOW_MS) {
                            firstCrashAt = now;
                            burstCount = 1;
                        } else {
                            burstCount++;
                        }
                        overflow = burstCount > LOOP_LIMIT;
                    } catch (Throwable tt) {
                        overflow = false;
                    }
                    writeCrash(e);
                    if (overflow) {
                        // 崩溃风暴: 转交系统 (避免无休止重启循环)
                        if (prev != null) {
                            prev.uncaughtException(t, e);
                        } else {
                            Runtime.getRuntime().exit(2);
                        }
                        return;
                    }
                    // 拦截: 落盘已毕, 进程存活 (主线程 Looper 继续跑下一帧)
                    try {
                        if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) {
                            Toast.makeText(PanelApp.this,
                                    LangKit.t("已拦截异常, 可在 繁项 > 最近异常 查看"),
                                    Toast.LENGTH_SHORT).show();
                        }
                    } catch (Throwable t3) {
                        // 提示失败不碍事
                    }
                }
            });
        } catch (Throwable t) {
            Log.w("PanelApp", "crash logger unavailable");
        }
    }

    /**
     * v77: 清理「错误生成的底图」—— 旧版切纯色后点自设 (未选图) 会把
     * 自设档落在 7 并生成一张右区色底图; 现自设 = 选图后才换底图,
     * 启动时把 没有图片可用的自设档 复位回 四象·朱雀 (0), 并删除
     * 已无任何作用域引用的 solid_bg 孤儿文件。
     * v98: 自设底图改唯一文件名 (solid_bg_<时间戳>.png) 后, 清理同步
     * 扩展 —— 扫描 filesDir 全部 solid_bg*.png, 无任何作用域引用
     * (全局档 + 9 页覆写档) 的一律回收; 旧版固定名 solid_bg.png
     * 也纳入同一清理 (兼容升级)。
     */
    private void purgeOrphanSolidBg() {
        try {
            java.util.HashSet<String> refs = new java.util.HashSet<String>();
            if (Prefs.solidTheme() == 7) {
                String p = Prefs.solidImage();
                if (p == null || p.length() == 0 || !new File(p).exists()) {
                    Prefs.solidTheme(0);
                } else {
                    refs.add(p);
                }
            }
            for (int i = 0; i < Prefs.PAGE_MAX; i++) {
                if (Prefs.pgSolidTheme(i) == 7) {
                    String p = Prefs.pgSolidImage(i);
                    if (p == null || p.length() == 0 || !new File(p).exists()) {
                        Prefs.pgSolidTheme(i, 0);
                    } else {
                        refs.add(p);
                    }
                }
            }
            File dir = getFilesDir();
            File[] all = dir.listFiles();
            if (all != null) {
                for (File f : all) {
                    String nm = f.getName();
                    if (!nm.startsWith("solid_bg")) {
                        continue;
                    }
                    boolean used = refs.contains(f.getAbsolutePath());
                    if (!used) {
                        //noinspection ResultOfMethodCallIgnored
                        f.delete();
                    }
                }
            }
        } catch (Throwable t) {
            // 清理失败不碍事
        }
    }

    /** 最新一次异常落盘 (xc_crash.txt) + 滚动历史 (xc_crash_log.txt) */
    private void writeCrash(Throwable e) {
        try {
            String ts = new SimpleDateFormat("MM-dd HH:mm:ss", Locale.US)
                    .format(new Date());
            java.io.StringWriter sw = new java.io.StringWriter();
            e.printStackTrace(new java.io.PrintWriter(sw));
            String body = sw.toString();
            if (body.length() > 6000) {
                body = body.substring(0, 6000);
            }
            StringBuilder sb = new StringBuilder();
            sb.append(ts).append(" ").append(e.getClass().getName())
                    .append(": ").append(String.valueOf(e.getMessage())).append('\n')
                    .append(body);
            File f = new File(getFilesDir(), CRASH_FILE);
            FileOutputStream fo = new FileOutputStream(f, false);
            fo.write(sb.toString().getBytes(Charset.forName("UTF-8")));
            fo.close();
            appendCapped(new File(getFilesDir(), CRASH_HIST),
                    sb.append('\n').toString(), 24 * 1024);
        } catch (Throwable t2) {
            // 落盘失败静默
        }
    }

    /** 追加写入并封顶 (超限丢最旧一半) */
    private static void appendCapped(File f, String add, int cap) {
        try {
            String old = "";
            if (f.exists()) {
                java.io.FileInputStream in = new java.io.FileInputStream(f);
                byte[] buf = new byte[(int) Math.min(f.length(), cap)];
                int n = 0;
                while (n < buf.length) {
                    int r = in.read(buf, n, buf.length - n);
                    if (r < 0) {
                        break;
                    }
                    n += r;
                }
                in.close();
                old = new String(buf, 0, n, Charset.forName("UTF-8"));
            }
            String out = old + add;
            if (out.length() > cap) {
                out = out.substring(out.length() - cap);
            }
            FileOutputStream fo = new FileOutputStream(f, false);
            fo.write(out.getBytes(Charset.forName("UTF-8")));
            fo.close();
        } catch (Throwable t) {
            // 历史写失败不影响主档
        }
    }

    /** 最近异常首行 (无 = 空串) */
    public static String lastCrashLine(Context c) {
        try {
            File f = new File(c.getFilesDir(), CRASH_FILE);
            if (!f.exists()) {
                return "";
            }
            java.io.FileInputStream in = new java.io.FileInputStream(f);
            byte[] buf = new byte[Math.min(4096, in.available())];
            int n = 0;
            while (n < buf.length) {
                int r = in.read(buf, n, buf.length - n);
                if (r < 0) {
                    break;
                }
                n += r;
            }
            in.close();
            String s = new String(buf, 0, n, Charset.forName("UTF-8"));
            int nl = s.indexOf('\n');
            String line = nl > 0 ? s.substring(0, nl) : s;
            return line.length() > 90 ? line.substring(0, 90) + "…" : line;
        } catch (Throwable t) {
            return "";
        }
    }

    /** 最近异常全文 (供繁项查看/复制; 无 = 空串) */
    public static String readCrash(Context c) {
        try {
            File f = new File(c.getFilesDir(), CRASH_FILE);
            if (!f.exists()) {
                return "";
            }
            java.io.FileInputStream in = new java.io.FileInputStream(f);
            byte[] buf = new byte[Math.min(16384, in.available())];
            int n = 0;
            while (n < buf.length) {
                int r = in.read(buf, n, buf.length - n);
                if (r < 0) {
                    break;
                }
                n += r;
            }
            in.close();
            return new String(buf, 0, n, Charset.forName("UTF-8"));
        } catch (Throwable t) {
            return "";
        }
    }
}
