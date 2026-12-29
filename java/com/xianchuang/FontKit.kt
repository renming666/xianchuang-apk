package com.xianchuang

import android.content.Context
import android.graphics.Typeface
import android.net.Uri
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import java.io.File
import java.io.FileOutputStream

/**
 * 字体应用 (v20 自设字体累加制): 系统/黑体/宋体/等宽 + 多款自设字体。
 *
 * - 每次导入都追加为独立选项 (以字体文件名显示), 不再替换第一次导入的字体;
 * - 索引语义: 0系统 1黑体 2宋体 3等宽 4+i = 第 i 款自设字体
 *   (四预设均为 Android 平台内置字族名映射 —— sans-serif / serif /
 *   monospace, APK 只存字族名字符串零包体);
 * - typeface(idx) 供全局字体与 "文本前景" 共用; applyTree 遍历整棵视图树。
 *
 * v181: Java -> Kotlin (第 6 个迁移文件)。全部对外方法 @JvmStatic,
 * 常量 @JvmField, 原 Java 侧 FontKit.xxx(...) 调用点零改动。
 */
object FontKit {

    /**
     * v135: 每项独立字体的锁定标记 —— applyTree 整树覆盖当前字体时跳过
     * 带此标记的 TextView (字体属各字体名按各自字体渲染, 面板刷新不再
     * 闪变)。
     */
    @JvmField
    val FACE_LOCK: Any = Any()

    private val FILE_CACHE = HashMap<String, Typeface>()
    private var last: Typeface? = null
    private var lastIdx = -1

    /** 已导入自设字体名列表 (供选项行显示) */
    @JvmStatic
    fun importedNames(): Array<String> = Prefs.customFontNames()

    @JvmStatic
    fun current(c: Context?): Typeface {
        val idx = Prefs.font()
        if (idx == lastIdx) {
            last?.let { return it }
        }
        val tf = typeface(idx)
        lastIdx = idx
        last = tf
        return tf
    }

    /** 按索引取字体 ("文本前景" 存 "t:<索引>") */
    @JvmStatic
    fun typefaceOf(s: String?): Typeface = typefaceOf(null, s)

    /** 按索引取字体 (带上下文) */
    @JvmStatic
    fun typefaceOf(c: Context?, s: String?): Typeface {
        var idx = 0
        try {
            idx = (s ?: "").trim().toInt()
        } catch (t: Throwable) {
            idx = 0
        }
        return typeface(idx)
    }

    @JvmStatic
    fun typeface(idx: Int): Typeface {
        when (idx) {
            1 -> return Typeface.create("sans-serif", Typeface.NORMAL)
            2 -> return Typeface.create("serif", Typeface.NORMAL)
            3 ->
                // 等宽归位索引 3 (内置字族 monospace 映射, 零包体)
                return Typeface.create("monospace", Typeface.NORMAL)
            else -> {
                if (idx >= 4) {
                    val p = Prefs.customFontPath(idx - 4)
                    if (p != null && p.isNotEmpty()) {
                        return file(p)
                    }
                }
                return Typeface.DEFAULT
            }
        }
    }

    /** 按文件路径取字体 (进程内缓存; 旧单档 custom_font.ttf 兼容) */
    private fun file(path: String): Typeface {
        synchronized(FILE_CACHE) {
            FILE_CACHE[path]?.let { return it }
        }
        return try {
            val tf = Typeface.createFromFile(path)
            synchronized(FILE_CACHE) { FILE_CACHE[path] = tf }
            tf
        } catch (t: Throwable) {
            Typeface.DEFAULT
        }
    }

    @JvmStatic
    fun applyTree(root: View?) {
        if (root == null) return
        try {
            walk(root, current(root.context))
        } catch (t: Throwable) {
            // 不崩
        }
    }

    private fun walk(v: View, tf: Typeface) {
        if (v is TextView) {
            try {
                // v135: 带字体锁的 TextView (字体属各字体名按各自字体渲染)
                // 不被整树覆盖为当前字体
                if (v.tag !== FACE_LOCK) {
                    v.typeface = tf
                }
            } catch (t: Throwable) {
                // 不崩
            }
        }
        if (v is ViewGroup) {
            for (i in 0 until v.childCount) {
                walk(v.getChildAt(i), tf)
            }
        }
    }

    /** 自定义字体导入 (v20: 追加为一款新自设字体并切换为全局字体) */
    @JvmStatic
    fun importFrom(c: Context, uri: Uri): Boolean = importGet(c, uri, true) >= 0


    /**
     * 导入字体文件: 复制进应用私有 fonts/ 并追加为一款自设字体 (v20 累加制)。
     * @param switchTo true = 同时切为全局字体
     * @return 0 基自设序 (失败 -1)
     */
    @JvmStatic
    fun importGet(c: Context, uri: Uri, switchTo: Boolean): Int {
        var dst: File? = null
        try {
            val nm = displayName(c, uri) ?: (LangKit.t("自设") ?: "自设")
            val dir = File(c.filesDir, "fonts")
            if (!dir.exists()) {
                dir.mkdirs()
            }
            val f = File(dir, "font_" + System.currentTimeMillis() + ".ttf")
            dst = f
            val ins = c.contentResolver.openInputStream(uri) ?: return -1
            ins.use { input ->
                FileOutputStream(f).use { out -> input.copyTo(out) }
            }
            // 文件必须能被 Typeface 解析 (否则视为无效字体, 不落库)
            try {
                Typeface.createFromFile(f)
            } catch (t: Throwable) {
                f.delete()
                return -1
            }
            val slot = Prefs.addCustomFont(nm, f.absolutePath)
            if (slot < 0) {
                f.delete()
                return -1
            }
            reset()
            if (switchTo) {
                Prefs.font(4 + slot)
            }
            return slot
        } catch (t: Throwable) {
            try {
                dst?.delete()
            } catch (t2: Throwable) {
                // 忽略
            }
            return -1
        }
    }

    /** URI 显示名 (OpenableColumns; 失败回落最后段) */
    private fun displayName(c: Context, uri: Uri): String? {
        try {
            val cr = c.contentResolver.query(uri, null, null, null, null)
            if (cr != null) {
                try {
                    val ni = cr.getColumnIndex(
                        android.provider.OpenableColumns.DISPLAY_NAME
                    )
                    if (ni >= 0 && cr.moveToFirst()) {
                        val v = cr.getString(ni)
                        if (v != null && v.trim().isNotEmpty()) return v.trim()
                    }
                } finally {
                    cr.close()
                }
            }
        } catch (t: Throwable) {
            // 回落
        }
        try {
            val p = uri.path
            if (p != null && p.lastIndexOf('/') >= 0) {
                return p.substring(p.lastIndexOf('/') + 1)
            }
        } catch (t2: Throwable) {
            // 回落
        }
        return null
    }

    /** 清缓存 (导入/恢复后; 字体文件可能已变) */
    @JvmStatic
    fun reset() {
        synchronized(FILE_CACHE) { FILE_CACHE.clear() }
        last = null
        lastIdx = -1
    }
}
