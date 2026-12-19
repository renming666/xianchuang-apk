package com.xianchuang;

import android.content.Context;
import android.graphics.Typeface;
import android.provider.OpenableColumns;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import java.util.HashMap;

/**
 * 字体应用 (v20 自设字体累加制): 系统/黑体/宋体/等宽 + 多款自设字体。
 * - 每次导入都追加为独立选项 (以字体文件名显示), 不再替换第一次导入的字体;
 * - 索引语义: 0系统 1黑体 2宋体 3等宽 4+i = 第 i 款自设字体
 *   (四预设均为 Android 平台内置字族名映射 —— sans-serif / serif /
 *   monospace, APK 只存字族名字符串零包体; v108 曾以内置楷体占用索引 3,
 *   v109 按 "字体超过 1MB 就取消该字体预设" 规则取消后索引 3 空置,
 *   v110 按反馈恢复等宽归位索引 3 —— 旧档存 3 的直接落等宽渲染,
 *   备份/恢复与 文本前景 存档无需迁移, 自设字体仍从 4 起);
 * - typeface(idx) 供全局字体与 "文本前景" 共用; applyTree 遍历整棵视图树。
 */
public final class FontKit {

    /**
     * v135: 每项独立字体的锁定标记 —— applyTree 整树覆盖当前字体时跳过
     * 带此标记的 TextView (字体属各字体名按各自字体渲染, 面板刷新不再
     * 闪变)。
     */
    public static final Object FACE_LOCK = new Object();

    private static final HashMap<String, Typeface> FILE_CACHE =
            new HashMap<String, Typeface>();
    private static Typeface last;
    private static int lastIdx = -1;

    private FontKit() {
    }

    /** 已导入自设字体名列表 (供选项行显示) */
    public static String[] importedNames() {
        return Prefs.customFontNames();
    }

    public static Typeface current(Context c) {
        int idx = Prefs.font();
        if (idx == lastIdx && last != null) {
            return last;
        }
        Typeface tf = typeface(idx);
        lastIdx = idx;
        last = tf;
        return tf;
    }

    /** 按索引取字体 ("文本前景" 存 "t:<索引>") */
    public static Typeface typefaceOf(String s) {
        return typefaceOf(null, s);
    }

    /** 按索引取字体 (带上下文) */
    public static Typeface typefaceOf(Context c, String s) {
        int idx = 0;
        try {
            idx = Integer.parseInt(s.trim());
        } catch (Throwable t) {
            idx = 0;
        }
        return typeface(idx);
    }

    public static Typeface typeface(int idx) {
        switch (idx) {
            case 1:
                return Typeface.create("sans-serif", Typeface.NORMAL);
            case 2:
                return Typeface.create("serif", Typeface.NORMAL);
            case 3:
                // v110: 等宽归位索引 3 (v107 原语义; 内置字族 monospace
                // 映射, 零包体) —— v108 曾被内置楷体占用, v109 取消楷体后
                // 空置, 本版恢复
                return Typeface.create("monospace", Typeface.NORMAL);
            default:
                if (idx >= 4) {
                    String p = Prefs.customFontPath(idx - 4);
                    if (p != null && p.length() > 0) {
                        return file(p);
                    }
                }
                return Typeface.DEFAULT;
        }
    }

    /** 按文件路径取字体 (进程内缓存; 旧单档 custom_font.ttf 兼容) */
    private static Typeface file(String path) {
        synchronized (FILE_CACHE) {
            Typeface hit = FILE_CACHE.get(path);
            if (hit != null) {
                return hit;
            }
        }
        try {
            Typeface tf = Typeface.createFromFile(path);
            synchronized (FILE_CACHE) {
                FILE_CACHE.put(path, tf);
            }
            return tf;
        } catch (Throwable t) {
            return Typeface.DEFAULT;
        }
    }

    public static void applyTree(View root) {
        try {
            Typeface tf = current(root.getContext());
            walk(root, tf);
        } catch (Throwable t) {
            // 不崩
        }
    }

    private static void walk(View v, Typeface tf) {
        if (v instanceof TextView) {
            try {
                // v135: 带字体锁的 TextView (字体属各字体名按各自字体渲染)
                // 不被整树覆盖为当前字体 —— 否则每次面板刷新 (applyTree)
                // 先把 宋体/黑体 等名抹成当前字体, post 再贴回, 肉眼可见
                // "宋体每次刷新会变" 的闪变 (反馈)
                if (v.getTag() != FACE_LOCK) {
                    ((TextView) v).setTypeface(tf);
                }
            } catch (Throwable t) {
                // 不崩
            }
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                walk(g.getChildAt(i), tf);
            }
        }
    }

    /** 自定义字体导入 (v20: 追加为一款新自设字体并切换为全局字体) */
    public static boolean importFrom(Context c, android.net.Uri uri) {
        return importGet(c, uri, true) >= 0;
    }

    /** 仅导入字体文件 (不改全局字体; 供 "文本前景" 自定义字体) */
    public static boolean importFontOnly(Context c, android.net.Uri uri) {
        return importGet(c, uri, false) >= 0;
    }

    /**
     * 导入并追加 (v20 累加制): 拷入 filesDir/fonts/font_<ts>.ttf,
     * 登记名 (URI 显示名或文件名) 与路径, 追加到自设字体列表末尾。
     *
     * @param switchGlobal true = 导入后把全局字体切到新字体
     * @return 成功返回新字体索引 (自设序; 全局字体索引 = 4 + 返回值), 失败 -1
     */
    public static int importGet(Context c, android.net.Uri uri,
                                boolean switchGlobal) {
        try {
            java.io.InputStream in = c.getContentResolver().openInputStream(uri);
            if (in == null) {
                return -1;
            }
            java.io.File dir = new java.io.File(c.getFilesDir(), "fonts");
            if (!dir.exists()) {
                dir.mkdirs();
            }
            java.io.File dst = new java.io.File(dir,
                    "font_" + System.currentTimeMillis() + ".ttf");
            java.io.FileOutputStream fo = new java.io.FileOutputStream(dst);
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) {
                fo.write(buf, 0, n);
            }
            fo.close();
            in.close();
            Typeface probe = Typeface.createFromFile(dst.getAbsolutePath());
            if (probe == null) {
                return -1;
            }
            String name = displayName(c, uri);
            if (name == null || name.trim().length() == 0) {
                name = dst.getName();
            }
            if (name.toLowerCase().endsWith(".ttf")) {
                name = name.substring(0, name.length() - 4);
            } else if (name.toLowerCase().endsWith(".otf")) {
                name = name.substring(0, name.length() - 4);
            }
            int slot = Prefs.addCustomFont(name, dst.getAbsolutePath());
            if (slot < 0) {
                return -1;
            }
            if (switchGlobal) {
                Prefs.font(4 + slot);
            }
            reset();
            return slot;
        } catch (Throwable t) {
            return -1;
        }
    }

    /** URI 显示名 (OpenableColumns; 失败回落最后段) */
    private static String displayName(Context c, android.net.Uri uri) {
        try {
            android.database.Cursor cr = c.getContentResolver().query(uri,
                    null, null, null, null);
            if (cr != null) {
                try {
                    int ni = cr.getColumnIndex(
                            android.provider.OpenableColumns.DISPLAY_NAME);
                    if (ni >= 0 && cr.moveToFirst()) {
                        String v = cr.getString(ni);
                        if (v != null && v.trim().length() > 0) {
                            return v.trim();
                        }
                    }
                } finally {
                    cr.close();
                }
            }
        } catch (Throwable t) {
            // 回落
        }
        try {
            String p = uri.getPath();
            if (p != null && p.lastIndexOf('/') >= 0) {
                return p.substring(p.lastIndexOf('/') + 1);
            }
        } catch (Throwable t2) {
            // 回落
        }
        return null;
    }

    /** 清缓存 (导入/恢复后; 字体文件可能已变) */
    public static void reset() {
        synchronized (FILE_CACHE) {
            FILE_CACHE.clear();
        }
        last = null;
        lastIdx = -1;
    }
}
