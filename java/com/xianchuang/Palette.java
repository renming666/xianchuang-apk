package com.xianchuang;

import android.app.WallpaperManager;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.drawable.Drawable;

import java.util.Random;

/**
 * 舷窗调色中枢:
 * - 页色表 (T1..T8) + 随机页色 (排除黑白) + hex 解析;
 * - 壁纸取色 (亮度/饱和钳制);
 * - 系统亮/暗 与 反色 (滑杆 / 方位名称栏色块);
 * - 深浅调制 (点缀: 左页色深区 0.82 保色相 / 右白区浅调);
 * - 图标主色提取 (前景底色)。
 */
public final class Palette {

    /** 默认页色表 (T1 钢蓝 / T2 米白 / T3 青 / T4 藕紫 / T5 深绿 / T6 红 / T7 青绿 / T8 蓝灰) */
    public static final int[] PAGE_COLORS = {
            0xFF5E8FBF, 0xFFEDE6CF, 0xFF4E9C8F, 0xFFB58AA5,
            0xFF3E6B50, 0xFFC94F4F, 0xFF47A28F, 0xFF6C7F9F
    };

    /** v84 紫 (壁纸取色默认值 / 自定义色预填) */
    public static final int REF_PURPLE = 0xFF832FFB;
    /** v84 蓝 (页色深区取色基准, 供预览) */
    public static final int REF_BLUE = 0xFF65A4CF;

    private static int sWallTint = 0;
    private static boolean sWallTintDone = false;
    private static final Random RND = new Random();

    private Palette() {
    }

    // ================= 系统亮/暗 =================

    public static int systemSurface(Context c) {
        int night = c.getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK;
        return night == Configuration.UI_MODE_NIGHT_YES
                ? 0xFF26292E : 0xFFE3E6EA;
    }

    public static boolean isSystemDark(Context c) {
        int night = c.getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK;
        return night == Configuration.UI_MODE_NIGHT_YES;
    }

    /** 颜色亮度 0..1 (v26: 弹窗实际底色判暗用) */
    public static float luminanceOf(int color) {
        int r = (color >> 16) & 0xFF;
        int g = (color >> 8) & 0xFF;
        int b = color & 0xFF;
        return (0.299f * r + 0.587f * g + 0.114f * b) / 255f;
    }

    public static boolean isDarkColor(int color) {
        return luminanceOf(color) < 0.5f;
    }

    /**
     * 弹窗实际底色判暗 (v26): 直接读弹窗主题的 colorBackground —— 部分
     * 机型 (HyperOS 等) 应用资源配置仍报亮色而弹窗主题渲染暗色, 按
     * isSystemDark 取字色会把黑字画上黑底 (真机反馈 "暗色模式下文本框
     * 文字看不见" 的根因)。属性缺失回落系统亮暗。
     */
    /** 弹窗表面色 (v74): 暗色 = 设定面板同款深灰, 亮色 = 同款纸白 */
    public static int dialogSurface(android.content.Context c) {
        return isSystemDark(c) ? 0xFF1F2227 : 0xFFFCFDFE;
    }

    /** 弹窗窗口底色/字墨/按钮 严格按系统亮暗 (v74; 幂等, show() 后调用) */
    public static void applyDialogSurface(android.app.Dialog d) {
        boolean sys;
        try {
            sys = isSystemDark(d.getContext());
        } catch (Throwable t) {
            sys = false;
        }
        try {
            android.view.Window w = d.getWindow();
            if (w == null) {
                return;
            }
            w.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(
                    dialogSurface(d.getContext())));
            int ink = sys ? 0xFFE6E9EE : 0xFF16191D;
            int btn = sys ? 0xFF8AB8E8 : 0xFF3F86D6;
            android.widget.TextView ti =
                    w.findViewById(android.R.id.title);
            if (ti != null) {
                ti.setTextColor(ink);
            }
            android.widget.TextView ms =
                    w.findViewById(android.R.id.message);
            if (ms != null) {
                ms.setTextColor(ink);
            }
            int[] btnIds = {android.R.id.button1, android.R.id.button2,
                    android.R.id.button3};
            for (int bid : btnIds) {
                android.widget.Button b = w.findViewById(bid);
                if (b != null) {
                    b.setTextColor(btn);
                }
            }
            FontKit.applyTree(w.getDecorView());
        } catch (Throwable t) {
            // 不崩
        }
    }

    /**
     * 弹窗实际底色判暗 (v26 → v74 严格跟随系统): 旧实现读弹窗主题
     * colorBackground —— HyperOS 等机型与应用资源配置脱节 (亮色系统
     * 弹黑窗 / 暗色系统弹白窗), 按反馈改为 严格按手机亮/暗: isSystemDark
     * 判定, 并顺带把 弹窗窗口底色/标题/正文/按钮字色 一并设为系统对应
     * 配色 (applyDialogSurface), 保证底与字同源; 所有弹窗共用。
     */
    public static boolean isDialogDark(android.app.Dialog d) {
        boolean sys;
        try {
            sys = isSystemDark(d.getContext());
        } catch (Throwable t) {
            sys = false;
        }
        applyDialogSurface(d);
        return sys;
    }

    /**
     * v75: 弹窗列表行适配器 (AlertDialog.Builder.setAdapter 专用) —— 行
     * TextView 恒按系统亮暗出墨色 + 挂全局字体, 滚动回收复用时逐次着色。
     * 根治: setItems 的行字色随 ROM 弹窗主题 (v74 已知边界), 个别机型
     * (HyperOS 等) 白字白底, 应用菜单/页编辑/选字体 列表文本不可见;
     * 布局沿用 AOSP simple_list_item_1 (行高随主题 listPreferredItem
     * HeightSmall, 与 setItems 同款), 仅接管字色与字体。
     */
    public static android.widget.ListAdapter dialogListAdapter(
            final Context c, final String[] items) {
        return new android.widget.ArrayAdapter<String>(c,
                android.R.layout.simple_list_item_1, items) {
            @Override
            public android.view.View getView(int position,
                    android.view.View convertView,
                    android.view.ViewGroup parent) {
                android.view.View v =
                        super.getView(position, convertView, parent);
                try {
                    android.widget.TextView tv =
                            v.findViewById(android.R.id.text1);
                    if (tv != null) {
                        tv.setTextColor(isSystemDark(c)
                                ? 0xFFE6E9EE : 0xFF16191D);
                        tv.setTypeface(FontKit.current(c));
                    }
                } catch (Throwable t) {
                    // 不崩
                }
                return v;
            }
        };
    }

    public static int inverseSystemSurface(Context c) {
        return invertLuminance(systemSurface(c));
    }

    // ================= 壁纸取色 =================

    public static int wallpaperTint(Context c, int fallbackPage) {
        if (sWallTintDone) {
            return sWallTint != 0 ? sWallTint : fallbackPage;
        }
        int got = 0;
        // 路一: 系统 Material You 取色 (Android 12+ 由壁纸派生的 system_accent1_*,
        // 与桌面/快捷设置栏同源, 无需读壁纸权限)
        got = dynamicAccent(c);
        // 路二: 直接读壁纸 (需为默认桌面 / 旧系统)
        if (got == 0) {
            try {
                WallpaperManager wm = WallpaperManager.getInstance(c);
                Drawable dw = wm != null ? wm.getDrawable() : null;
                if (dw != null) {
                    int w = Math.max(1, dw.getIntrinsicWidth());
                    int h = Math.max(1, dw.getIntrinsicHeight());
                    int bw = 64;
                    int bh = Math.max(8, Math.round(64f * h / Math.max(1, w)));
                    Bitmap bmp = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888);
                    Canvas cv = new Canvas(bmp);
                    dw.setBounds(0, 0, bw, bh);
                    dw.draw(cv);
                    long r = 0;
                    long g = 0;
                    long b = 0;
                    long n = 0;
                    for (int y = 0; y < bh; y++) {
                        for (int x = 0; x < bw; x++) {
                            int px = bmp.getPixel(x, y);
                            r += (px >> 16) & 0xFF;
                            g += (px >> 8) & 0xFF;
                            b += px & 0xFF;
                            n++;
                        }
                    }
                    bmp.recycle();
                    if (n > 0) {
                        got = Color.rgb((int) (r / n), (int) (g / n), (int) (b / n));
                    }
                }
            } catch (Throwable t) {
                got = 0;
            }
        }
        if (got == 0) {
            got = fallbackPage;
        }
        sWallTint = liftTint(got) | 0xFF000000;
        sWallTintDone = true;
        return sWallTint;
    }

    /**
     * 系统 Material You 强调色 (Android 12+ 壁纸派生): system_accent1_600 -> 500;
     * 不可用 = 0。即 Octopi / 快捷设置栏所用取色源。
     */
    public static int dynamicAccent(Context c) {
        try {
            if (android.os.Build.VERSION.SDK_INT < 31 || c == null) {
                return 0;
            }
            android.content.res.Resources res = c.getResources();
            int id = res.getIdentifier("system_accent1_600", "color", "android");
            if (id == 0) {
                id = res.getIdentifier("system_accent1_500", "color", "android");
            }
            if (id == 0) {
                return 0;
            }
            int v = res.getColor(id);
            return (v & 0xFF000000) == 0 ? ((v & 0x00FFFFFF) | 0xFF000000) : v;
        } catch (Throwable t) {
            return 0;
        }
    }

    public static void resetWallTint() {
        sWallTintDone = false;
        sWallTint = 0;
    }

    public static int liftTint(int color) {
        float[] hsv = new float[3];
        Color.RGBToHSV((color >> 16) & 0xFF, (color >> 8) & 0xFF,
                color & 0xFF, hsv);
        hsv[2] = Math.max(0.35f, Math.min(0.82f, hsv[2]));
        hsv[1] = Math.min(0.85f, hsv[1]);
        // 注意: Color.HSVToColor(int alpha, hsv) 的 alpha 为 0..255, 传 0xFF000000
        // 会截断为 0 -> 透明色 (v8 之前右区/随机页色/反字色透明的真因); 恒用不透明重载
        return 0xFF000000 | Color.HSVToColor(hsv);
    }

    // ================= 页色工具 =================

    /** 随机页色 (新分页配对): 恒有彩度、非黑非白 */
    public static int randomPageColor() {
        float h = RND.nextFloat() * 360f;
        float s = 0.38f + RND.nextFloat() * 0.40f;
        float v = 0.50f + RND.nextFloat() * 0.36f;
        return 0xFF000000 | Color.HSVToColor(new float[]{h, s, v});
    }

    /**
     * "#RRGGBB" / "RRGGBB" / "#RGB" -> ARGB; 非法 = -1。
     * 鲁棒: 全角字符归一 (＃ 与 全角数字 -> ASCII) / 剔除空白与零宽字 /
     * 内容杂夹旧值时取末段六位十六进制 (输入框未清空也可应用)。
     * v37: 旧 int 口径有致命符号位缺陷 —— 不透明色 (alpha 0x80+) 的
     * int 恒为负, 与 -1 失败哨兵同域, 上层 ">= 0" 判定恒 false ——
     * 这就是历代 "颜色代码识别不了" 的真正根源; 现核心改 long 口径
     * (parseHexL, 0..0xFFFFFFFF 有效, -1L 失败), int 版仅为兼容包装。
     */
    public static int parseHex(String s) {
        long v = parseHexL(s);
        return v == -1L ? -1 : (int) v;
    }

    /** parseHex 的 long 口径 (v37): 有效值 0..0xFFFFFFFFL, 失败 -1L */
    public static long parseHexL(String s) {
        if (s == null) {
            return -1L;
        }
        String t = fullToHalf(s);
        t = t.trim();
        if (t.startsWith("#")) {
            t = t.substring(1);
        }
        if (t.length() == 3) {
            t = "" + t.charAt(0) + t.charAt(0) + t.charAt(1) + t.charAt(1)
                    + t.charAt(2) + t.charAt(2);
        }
        if (t.length() != 6) {
            // 纯十六进制长串 (>=8 位, 如 #AARRGGBB 8 位色码): 取末六位
            boolean allHex = t.length() > 6;
            for (int i = 0; i < t.length() && allHex; i++) {
                if (!isHexCh(t.charAt(i))) {
                    allHex = false;
                }
            }
            if (allHex) {
                t = t.substring(t.length() - 6);
            }
        }
        if (t.length() != 6) {
            // 末段六位十六进制回退 (前缀旧值/剪贴板串/多余字)
            int found = -1;
            int run = 0;
            for (int i = 0; i <= t.length(); i++) {
                if (i < t.length() && isHexCh(t.charAt(i))) {
                    run++;
                } else {
                    if (run == 6) {
                        found = i - 6;
                    }
                    run = 0;
                }
            }
            if (found < 0) {
                return -1L;
            }
            t = t.substring(found, found + 6);
        }
        try {
            return 0xFF000000L | Long.parseLong(t, 16);
        } catch (Throwable e) {
            return -1L;
        }
    }

    private static boolean isHexCh(char ch) {
        return (ch >= '0' && ch <= '9') || (ch >= 'A' && ch <= 'F')
                || (ch >= 'a' && ch <= 'f');
    }

    /** 全角区 (FF01-FF5E) -> ASCII; 去空白/零宽/控制字 */
    private static String fullToHalf(String s) {
        StringBuilder sb = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            if (ch == 0x3000) {
                ch = ' ';
            } else if (ch >= 0xFF01 && ch <= 0xFF5E) {
                ch = (char) (ch - 0xFEE0);
            }
            if (ch == ' ' || ch == '\t' || ch == '\n' || ch == '\r'
                    || ch == '\u200B' || ch == '\uFEFF' || ch == '\u00A0') {
                continue;
            }
            sb.append(ch);
        }
        return sb.toString();
    }

    /**
     * 七曜纯色底图配色 (v21): 每曜三阶色 (暗 -> 中 -> 亮), 用于面板纯色
     * 主题的分层绘制与设定面板芯片预览; 7 = 自设 (由自定义色决定)。
     */
    public static int[] solidColors(int style) {
        switch (style) {
            case 0:                                  // 朱雀 (南·火)
                return new int[]{0xFF5A1620, 0xFFB33A3A, 0xFFF0A46A};
            case 1:                                  // 玄武 (北·水)
                return new int[]{0xFF0E1B2A, 0xFF233D52, 0xFF7FA0B4};
            case 2:                                  // 青龙 (东·木)
                return new int[]{0xFF0F2B24, 0xFF2C6653, 0xFF8FC4A8};
            case 3:                                  // 白虎 (西·金)
                return new int[]{0xFF2A3038, 0xFF5C6874, 0xFFC9D2D8};
            case 4:                                  // 旧·岁星 (回落青龙)
            case 5:                                  // 旧·荧惑 (回落朱雀)
            case 6:                                  // 旧·镇星 (回落白虎)
                return style == 5 ? new int[]{0xFF5A1620, 0xFFB33A3A, 0xFFF0A46A}
                        : (style == 4 ? new int[]{0xFF0F2B24, 0xFF2C6653, 0xFF8FC4A8}
                        : new int[]{0xFF2A3038, 0xFF5C6874, 0xFFC9D2D8});
            case 8:                                  // 冀 (北原·暖灰褐)
                return new int[]{0xFF4C4238, 0xFF71614C, 0xFFB9AA8C};
            case 9:                                  // 兖 (河济·青灰)
                return new int[]{0xFF404E45, 0xFF607469, 0xFFAABAB0};
            case 10:                                 // 青 (岳渎·黛青)
                return new int[]{0xFF374D4D, 0xFF567270, 0xFFA0B5B2};
            case 11:                                 // 徐 (淮泗·灰绿)
                return new int[]{0xFF42503F, 0xFF63745D, 0xFFAFBAA6};
            case 12:                                 // 扬 (江淮·烟青)
                return new int[]{0xFF384E5E, 0xFF567286, 0xFFA5B6C2};
            case 13:                                 // 荆 (云梦·黛绿)
                return new int[]{0xFF32463A, 0xFF506C5A, 0xFF9FB4A8};
            case 14:                                 // 豫 (中原·赭褐)
                return new int[]{0xFF473A2A, 0xFF6A5842, 0xFFB6A68E};
            case 15:                                 // 梁 (华阳·黛紫)
                return new int[]{0xFF3C3644, 0xFF5A5162, 0xFFAAA2AE};
            case 16:                                 // 雍 (西陲·黄土)
                return new int[]{0xFF4C4030, 0xFF6D5E46, 0xFFB8AA90};
            default:
                return null;                         // 自设
        }
    }

    public static String hex(int color) {
        return String.format("#%06X", color & 0x00FFFFFF);
    }

    /**
     * 颜色输入统一解析 (v26): 色码 (#RGB / #RRGGBB / #AARRGGBB / 0xRRGGBB,
     * 全角/杂字符鲁棒) + 色名 (红 / 红色 / 深红 / 浅蓝 / 天蓝 / red / blue
     * …); 未命中 = -1。自设色与页色弹窗共用, 修 "红色式色名识别不了"。
     */
    public static int parseColorInput(String s) {
        long v = parseColorInputL(s);
        return v == -1L ? -1 : (int) v;
    }

    /** parseColorInput 的 long 口径 (v37): 有效值 0..0xFFFFFFFFL, 失败 -1L */
    public static long parseColorInputL(String s) {
        if (s == null) {
            return -1L;
        }
        long hex = parseHexL(s);
        if (hex != -1L) {
            return hex;
        }
        String t = fullToHalf(s).trim().toLowerCase();
        if (t.length() == 0) {
            return -1L;
        }
        // 后缀: 红色 / 蓝颜色 -> 红 / 蓝
        while (t.length() > 1 && (t.endsWith("颜色") || t.endsWith("色"))) {
            t = t.substring(0, t.endsWith("颜色") && t.length() > 2
                    ? t.length() - 2 : t.length() - 1).trim();
        }
        if (t.length() == 0) {
            return -1L;
        }
        // 前缀修饰: 深 / 浅 (淡) / 亮
        boolean deep = false;
        boolean light = false;
        while (t.length() > 1 && (t.startsWith(LangKit.t("深")) || t.startsWith(LangKit.t("浅"))
                || t.startsWith(LangKit.t("淡")) || t.startsWith(LangKit.t("亮")))) {
            deep = deep || t.startsWith(LangKit.t("深"));
            light = light || t.startsWith(LangKit.t("浅")) || t.startsWith(LangKit.t("淡"));
            t = t.substring(1).trim();
        }
        if (deep && light) {
            return -1L;
        }
        // 色名表无 0xFFFFFFFF 档 (白 = 0xFFF4F7FA), -1 哨兵无冲突
        int base = baseNamedColor(t);
        if (base == -1) {
            return -1L;
        }
        if (deep) {
            float[] hsv = new float[3];
            Color.RGBToHSV((base >> 16) & 0xFF, (base >> 8) & 0xFF,
                    base & 0xFF, hsv);
            hsv[1] = Math.min(1f, hsv[1] * 1.18f + 0.04f);
            hsv[2] = Math.max(0.20f, hsv[2] * 0.62f);
            return 0xFF000000L | Color.HSVToColor(hsv);
        }
        if (light) {
            float[] hsv = new float[3];
            Color.RGBToHSV((base >> 16) & 0xFF, (base >> 8) & 0xFF,
                    base & 0xFF, hsv);
            hsv[1] = hsv[1] * 0.55f;
            hsv[2] = 0.55f + 0.45f * hsv[2];
            return 0xFF000000L | Color.HSVToColor(hsv);
        }
        return base & 0xFFFFFFFFL;
    }

    /**
     * 宽谱颜色识别 (v28 换口径): 旧口径 (parseHex + 基本色名) 覆盖不了
     * rgb() 元组 / 纯十进制 int / 复合中文色名 / 0x 前缀 / 逗号串, 旧档
     * 恢复与手输仍会识别不了。现按层尝试, 任一层命中即回:
     *   1) 一切色码形态: #RGB #RRGGBB #AARRGGBB 0x… FFRRGGBB (8位取末6)
     *   2) RGB/ARGB 元组: rgb(86,152,195) / 86,152,195 / R86 G152 B195 /
     *      全角逗号, 3-4 个 0..255 数字 (第 4 个作 alpha);
     *   3) 纯十进制 int (Color.toArgb 序号, 含负数): 直接当 ARGB;
     *   4) 扩展色名表 (复合中文 + CSS 英文) + 深/浅修饰;
     *   5) 兜底: 剔除杂字符后取最长 >=3 位十六进制串 (3 位扩 6 位)。
     */
    public static int parseColorAny(String s) {
        long v = parseColorAnyL(s);
        return v == -1L ? -1 : (int) v;
    }

    /**
     * parseColorAny 的 long 口径 (v37): 有效值 0..0xFFFFFFFFL, 失败 -1L。
     * 层序同 v28; 另修两点:
     * ①各层有效性判定改 != -1L —— 旧版 ">= 0" 把所有不透明色 (alpha
     *   0x80+, int 恒为负) 当失败, 色码/元组/色名全层被误杀 (历代
     *   "颜色代码识别不了" 的真正根源);
     * ②十进制层只收真正的 ARGB 序号 (绝对值 > 0xFFFFFF) —— 旧版 "00"/
     *   "000000" 被当十进制 0 返回 0x00000000 (全透明), 应用后底图
     *   恒看不见 ("底图不生效" 的另一半根源)。
     */
    public static long parseColorAnyL(String s) {
        if (s == null) {
            return -1L;
        }
        // 纯十进制 ARGB 序号先行拦截 (v37): -16777216 / 4294901760 这类
        // Color.toArgb 序号全为数字, 会被十六进制层当作十六进制串取末六位
        // (4294901760 -> FF901760 误读); 仅 8 位以上纯数字/带符号才拦截
        String t0 = fullToHalf(s).trim();
        String d0 = t0.replace("+", "");
        if (d0.matches("-?\\d+") && d0.length() >= 8) {
            try {
                long lv0 = Long.parseLong(d0);
                if (lv0 < 0L || lv0 > 0xFFFFFFL) {
                    long a0 = lv0 & 0xFFFFFFFFL;
                    if ((a0 >>> 24) == 0L) {
                        a0 |= 0xFF000000L;           // 无 alpha 字节时强制不透明
                    }
                    return a0;
                }
            } catch (Throwable e0) {
                // 落回常规层序
            }
        }
        long v = parseColorInputL(s);
        if (v != -1L) {
            return v;
        }
        String t = fullToHalf(s).trim();
        if (t.length() == 0) {
            return -1L;
        }
        // 0x 前缀十六进制 (parseHexL 已含末六位回退, 双保险)
        String low = t.toLowerCase();
        if (low.startsWith("0x")) {
            String hx = low.substring(2).replaceAll("[^0-9a-f]", "");
            if (hx.length() == 8) {
                try {
                    return Long.parseLong(hx, 16) & 0xFFFFFFFFL;
                } catch (Throwable e) {
                    // 落下一层
                }
            }
            if (hx.length() == 6) {
                try {
                    return 0xFF000000L | Long.parseLong(hx, 16);
                } catch (Throwable e) {
                    // 落下一层
                }
            }
        }
        // RGB/ARGB 元组: 提取全部整数 (超大数由下一层十进制分支接住)
        java.util.regex.Matcher m = java.util.regex.Pattern.compile(
                "\\d+").matcher(t);
        java.util.ArrayList<Integer> nums = new java.util.ArrayList<Integer>();
        while (m.find() && nums.size() < 4) {
            try {
                nums.add(Integer.parseInt(m.group()));
            } catch (Throwable e) {
                nums.add(255);                       // 溢出当满值, 保不崩
            }
        }
        if (nums.size() == 3 || nums.size() == 4) {
            boolean fit = true;
            for (int q : nums) {
                if (q > 255) {
                    fit = false;
                }
            }
            if (fit) {
                long a = nums.size() == 4
                        ? (nums.get(3) > 1 ? nums.get(3) : nums.get(3) * 255)
                        : 255;
                return (a << 24) | (nums.get(0) << 16)
                        | (nums.get(1) << 8) | nums.get(2);
            }
        }
        // 纯十进制 ARGB 序号 (如 -16777216 / 4294901760): 仅收真正的
        // ARGB (绝对值 > 0xFFFFFF); 小数字留给十六进制/色名层;
        // 无 alpha 字节时强制不透明 (免全透明不可见)
        String digits = t.replace("+", "");
        if (digits.matches("-?\\d+")) {
            try {
                long lv = Long.parseLong(digits);
                if (lv < 0L || lv > 0xFFFFFFL) {
                    long a = lv & 0xFFFFFFFFL;
                    if ((a >>> 24) == 0L) {
                        a |= 0xFF000000L;
                    }
                    return a;
                }
            } catch (Throwable e) {
                // 落下一层
            }
        }
        // 复合中文色名 (含前缀修饰)
        long named = parseColorInputL(t);
        if (named != -1L) {
            return named;
        }
        // 兜底: 剔除杂字符取最长十六进制串 (>=3)
        String clean = t.replaceAll("[^0-9a-fA-F]", "");
        if (clean.length() >= 6) {
            try {
                if (clean.length() == 8) {
                    return Long.parseLong(clean, 16) & 0xFFFFFFFFL;
                }
                return 0xFF000000L | Long.parseLong(
                    clean.substring(clean.length() - 6), 16);
            } catch (Throwable e) {
                // 落下一层
            }
        }
        if (clean.length() == 3 || clean.length() == 4) {
            try {
                String s3 = clean.length() == 4 ? clean.substring(1) : clean;
                StringBuilder sb = new StringBuilder(6);
                for (int i = 0; i < 3; i++) {
                    sb.append(s3.charAt(i)).append(s3.charAt(i));
                }
                return 0xFF000000L | Long.parseLong(sb.toString(), 16);
            } catch (Throwable e) {
                // 失败
            }
        }
        return -1L;
    }

    /**
     * 宽谱三层取色 (v36 自 SettingsSheet.clipboardColor 上收, 输入框/
     * 剪贴板共用同一口径): 1) parseColorAny 全口径 (色码/元组/十进制/
     * 色名); 2) 宽清洗后 parseHex 兑底 (剔杂取位); 3) 带前后缀串抽首个
     * 六位十六进制段 (如 "颜色: #3A5A66")。未命中 = -1。
     */
    public static int parseColorBroad(String s) {
        long v = parseColorBroadL(s);
        return v == -1L ? -1 : (int) v;
    }

    /**
     * parseColorBroad 的 long 口径 (v37): 有效值 0..0xFFFFFFFFL, 失败 -1L。
     * 宽谱三层取色 (v36 自 SettingsSheet.clipboardColor 上收, 输入框/
     * 剪贴板共用同一口径): 1) parseColorAnyL 全口径 (色码/元组/十进制/
     * 色名); 2) 宽清洗后 parseHexL 兑底 (剔杂取位); 3) 带前后缀串抽首个
     * 六位十六进制段 (如 "颜色: #3A5A66")。未命中 = -1L。
     */
    public static long parseColorBroadL(String s) {
        if (s == null) {
            return -1L;
        }
        String t = s.trim();
        if (t.length() == 0) {
            return -1L;
        }
        long c = parseColorAnyL(t);
        if (c != -1L) {
            return c;
        }
        c = parseHexL(sanitizeHexInput(t));
        if (c != -1L) {
            return c;
        }
        if (t.length() >= 6) {
            java.util.regex.Matcher mm = java.util.regex.Pattern
                    .compile("[0-9a-fA-F]{6}").matcher(sanitizeHexInput(t));
            if (mm.find()) {
                c = parseHexL(mm.group().toLowerCase());
            }
        }
        return c;
    }

    /** 色名基础表 (中/英; 未命中 -1) */
    private static int baseNamedColor(String t) {
        // v30: 常用色名扩充 (30+) —— 深浅/雅称直达, 不再依赖修饰组合
        if (t.equals("米色") || t.equals("米白") || t.equals("cream")) {
            return 0xFFF5F0E1;
        }
        if (t.equals("卡其") || t.equals("khaki")) return 0xFFBFA76F;
        if (t.equals("藏青") || t.equals("navy")) return 0xFF1B2A4A;
        if (t.equals("薄荷") || t.equals("薄荷绿")) return 0xFFA8E6CF;
        if (t.equals("珊瑚") || t.equals("珊瑚红")) return 0xFFF08080;
        if (t.equals("驼色") || t.equals("驼")) return 0xFFB08968;
        if (t.equals("姜黄")) return 0xFFE0A526;
        if (t.equals("靛蓝") || t.equals("靛")) return 0xFF3F51B5;
        if (t.equals("墨绿")) return 0xFF2A4B3C;
        if (t.equals("橄榄")) return 0xFF808000;
        if (t.equals("蜜桃") || t.equals("桃粉")) return 0xFFFFCDB3;
        if (t.equals("天蓝") || t.equals("天空蓝")) return 0xFF87CEEB;
        if (t.equals("湖蓝") || t.equals("湖水蓝")) return 0xFF2E86AB;
        if (t.equals("抹茶") || t.equals("抹茶绿")) return 0xFFB5C689;
        if (t.equals("藕粉") || t.equals("藕荷")) return 0xFFE8C4C4;
        if (t.equals("酒红") || t.equals("枣红")) return 0xFF7B2330;
        if (t.equals("茶褐") || t.equals("茶色")) return 0xFF8A6642;
        if (t.equals("青灰")) return 0xFF7A8B8B;
        if (t.equals("蓝灰") || t.equals("灰蓝")) return 0xFF7A94A8;
        if (t.equals("紫罗兰")) return 0xFF8E6BBF;
        if (t.equals("柠檬黄") || t.equals("柠檬")) return 0xFFEFFF70;
        if (t.equals("橘红") || t.equals("桔红")) return 0xFFFF7043;
        if (t.equals("品红")) return 0xFFE91E63;
        if (t.equals("绛红") || t.equals("绛")) return 0xFF8C2333;
        if (t.equals("月白")) return 0xFFD6E7F2;
        if (t.equals("雪青")) return 0xFFB3A6D9;
        if (t.equals("琥珀") || t.equals("琥珀色")) return 0xFFCA8A2B;
        if (t.equals("黛青")) return 0xFF3B5F6D;
        if (t.equals("黛绿")) return 0xFF2F5C4F;
        if (t.equals("黛蓝")) return 0xFF3A5A7C;
        if (t.equals("银白") || t.equals("银色")) return 0xFFD9DCE1;
        if (t.equals("金") || t.equals("金色") || t.equals("金黄")) {
            return 0xFFD4A017;
        }
        if (t.equals("红") || t.equals("red")) return 0xFFE53935;
        if (t.equals("橙") || t.equals("orange")) return 0xFFFB8C00;
        if (t.equals("黄") || t.equals("yellow")) return 0xFFFDD835;
        if (t.equals("绿") || t.equals("green")) return 0xFF43A047;
        if (t.equals("青") || t.equals("cyan") || t.equals("cyanblue")) {
            return 0xFF00ACC1;
        }
        if (t.equals("蓝") || t.equals("blue")) return 0xFF1E88E5;
        if (t.equals("紫") || t.equals("purple") || t.equals("violet")) {
            return 0xFF8E24AA;
        }
        if (t.equals("粉") || t.equals("pink")) return 0xFFEC407A;
        if (t.equals("黑") || t.equals("black")) return 0xFF171A1E;
        if (t.equals("白") || t.equals("white")) return 0xFFF4F7FA;
        if (t.equals("灰") || t.equals("gray") || t.equals("grey")) {
            return 0xFF9E9E9E;
        }
        if (t.equals("棕") || t.equals("brown")) return 0xFF795548;
        if (t.equals("金") || t.equals("gold")) return 0xFFC9A227;
        if (t.equals("银") || t.equals("silver")) return 0xFFC0C4C8;
        if (t.equals("天蓝")) return 0xFF4FA8E0;
        if (t.equals("草绿")) return 0xFF7CB342;
        if (t.equals("墨绿")) return 0xFF1B4D2E;
        if (t.equals("藏青") || t.equals("navy")) return 0xFF1B2A5E;
        if (t.equals("玫红") || t.equals("magenta")) return 0xFFD81B60;
        if (t.equals("米白")) return 0xFFEFE7D8;
        if (t.equals("咖啡") || t.equals("coffee")) return 0xFF6D4C41;
        if (t.equals("珊瑚") || t.equals("coral")) return 0xFFFF7F66;
        if (t.equals("薄荷") || t.equals("mint")) return 0xFF7BD8C0;
        if (t.equals("杏")) return 0xFFFFCCAA;
        // v28 扩展表: 复合中文色名 (宽谱识别口径)
        if (t.equals("胭脂") || t.equals("胭脂红")) return 0xFF9D2933;
        if (t.equals("绯红") || t.equals("绯")) return 0xFFC3272B;
        if (t.equals("品红")) return 0xFFE4393C;
        if (t.equals("酒红") || t.equals("枣红")) return 0xFF871F32;
        if (t.equals("暗红") || t.equals("殷红")) return 0xFF6B2C33;
        if (t.equals("桃红")) return 0xFFF47983;
        if (t.equals("藕荷") || t.equals("藕荷色")) return 0xFFE4C8D8;
        if (t.equals("绛紫")) return 0xFF8C4356;
        if (t.equals("黛蓝")) return 0xFF425066;
        if (t.equals("黛绿")) return 0xFF2B333E;
        if (t.equals("藏蓝") || t.equals("藏青色")) return 0xFF2E4E7E;
        if (t.equals("湖蓝")) return 0xFF30A4C8;
        if (t.equals("雾霾蓝")) return 0xFF8FB2C9;
        if (t.equals("深空灰") || t.equals("深空灰")) return 0xFF454B54;
        if (t.equals("铁灰") || t.equals("铁灰")) return 0xFF53595E;
        if (t.equals("瓦灰")) return 0xFF7E8285;
        if (t.equals("雪白")) return 0xFFEFF4F8;
        if (t.equals("漆黑") || t.equals("墨黑")) return 0xFF101012;
        if (t.equals("墨蓝")) return 0xFF1B2E45;
        if (t.equals("墨绿")) return 0xFF1B4D2E;
        if (t.equals("竹青")) return 0xFF789262;
        if (t.equals("翠绿")) return 0xFF2BAE85;
        if (t.equals("橄榄") || t.equals("橄榄绿")) return 0xFF6B6B3A;
        if (t.equals("卡其") || t.equals("卡其色")) return 0xFFB0A173;
        if (t.equals("驼色") || t.equals("驼")) return 0xFFA88462;
        if (t.equals("土黄")) return 0xFFB48A4A;
        if (t.equals("姜黄")) return 0xFFD9932C;
        if (t.equals("杏黄")) return 0xFFE8A33D;
        if (t.equals("橙红")) return 0xFFE0602A;
        if (t.equals("橙黄")) return 0xFFEFA35C;
        if (t.equals("月白")) return 0xFFD6E4F0;
        if (t.equals("水色") || t.equals("水蓝")) return 0xFF88ABDA;
        if (t.equals("青绿")) return 0xFF3C8877;
        if (t.equals("鸦青")) return 0xFF424C50;
        if (t.equals("秋香") || t.equals("秋香色")) return 0xFFD9B612;
        if (t.equals("暗金") || t.equals("古铜")) return 0xFF8C6A2B;
        if (t.equals("珊瑚红")) return 0xFFEF7B66;
        if (t.equals("青灰")) return 0xFF7F97A2;
        if (t.equals("灰蓝")) return 0xFF6A89A7;
        if (t.equals("灰绿")) return 0xFF7BA08D;
        if (t.equals("米黄")) return 0xFFEAE0C0;
        if (t.equals("奶白") || t.equals("乳白")) return 0xFFF5EFE2;
        if (t.equals("azure")) return 0xFF007FFF;
        if (t.equals("aqua")) return 0xFF00BFFF;
        if (t.equals("crimson")) return 0xFFDC143C;
        if (t.equals("indigo")) return 0xFF4B0082;
        if (t.equals("lime")) return 0xFF7CFC00;
        if (t.equals("olive")) return 0xFF808000;
        if (t.equals("maroon")) return 0xFF800000;
        if (t.equals("teal")) return 0xFF008080;
        if (t.equals("beige")) return 0xFFF5F5DC;
        if (t.equals("khaki")) return 0xFFF0E68C;
        if (t.equals("ivory")) return 0xFFFFFFF0;
        if (t.equals("tomato")) return 0xFFFF6347;
        if (t.equals("skyblue")) return 0xFF87CEEB;
        if (t.equals("deeppink")) return 0xFFFF1493;
        if (t.equals("goldenrod")) return 0xFFDAA520;
        if (t.equals("turquoise")) return 0xFF40E0D0;
        if (t.equals("lavender")) return 0xFFB57EDC;
        if (t.equals("amber") || t.equals("琥珀")) return 0xFFFFBF00;
        if (t.equals("wine") || t.equals("winecolor")) return 0xFF722F37;
        return -1;
    }

    /** hex 输入清洗: 全角归一, 保留开头的 # (可手输), 去掉其余非十六进制字符,
     *  大写, 最多 6 位色值 (#RRGGBB 最长 7 字符) */
    public static String sanitizeHexInput(String s) {
        String t = fullToHalf(s == null ? "" : s);
        StringBuilder sb = new StringBuilder();
        boolean hash = t.startsWith("#");
        if (hash) {
            sb.append('#');
        }
        for (int i = hash ? 1 : 0; i < t.length() && sb.length() < (hash ? 7 : 6);
             i++) {
            char ch = t.charAt(i);
            if (ch == '#') {
                continue;
            }
            if ((ch >= '0' && ch <= '9') || (ch >= 'A' && ch <= 'F')
                    || (ch >= 'a' && ch <= 'f')) {
                sb.append(Character.toUpperCase(ch));
            }
        }
        return sb.toString();
    }

    public static int withAlpha(int color, int alpha) {
        return (Math.max(0, Math.min(255, alpha)) << 24) | (color & 0x00FFFFFF);
    }

    public static int blend(int a, int b, float w) {
        int ar = (a >> 16) & 0xFF;
        int ag = (a >> 8) & 0xFF;
        int ab = a & 0xFF;
        int br = (b >> 16) & 0xFF;
        int bg = (b >> 8) & 0xFF;
        int bb = b & 0xFF;
        return Color.rgb(
                Math.round(ar + (br - ar) * w),
                Math.round(ag + (bg - ag) * w),
                Math.round(ab + (bb - ab) * w));
    }

    // ================= 明度调制 =================

    /** 深调: 亮度 x f, 保 chroma x keep (同色系) */
    public static int deepen(int color, float f, float keep) {
        int r = (color >> 16) & 0xFF;
        int g = (color >> 8) & 0xFF;
        int b = color & 0xFF;
        float lum = 0.299f * r + 0.587f * g + 0.114f * b;
        float base = lum * f;
        int nr = Math.round(base + (r - lum) * keep);
        int ng = Math.round(base + (g - lum) * keep);
        int nb = Math.round(base + (b - lum) * keep);
        return Color.rgb(clamp8(nr), clamp8(ng), clamp8(nb));
    }

    /** 浅调: 混白 w (同色系) */
    public static int lighten(int color, float w) {
        int r = (color >> 16) & 0xFF;
        int g = (color >> 8) & 0xFF;
        int b = color & 0xFF;
        return Color.rgb(
                clamp8(Math.round(r + (255 - r) * w)),
                clamp8(Math.round(g + (255 - g) * w)),
                clamp8(Math.round(b + (255 - b) * w)));
    }

    public static int invertLuminance(int color) {
        float[] hsv = new float[3];
        Color.RGBToHSV((color >> 16) & 0xFF, (color >> 8) & 0xFF,
                color & 0xFF, hsv);
        float v = 1f - hsv[2];
        if (v > 0.38f && v < 0.62f) {
            v = v < 0.5f ? 0.38f : 0.62f;
        }
        hsv[1] = Math.min(hsv[1], 0.25f);
        hsv[2] = v;
        return 0xFF000000 | Color.HSVToColor(hsv);
    }

    public static int fgOn(int bg) {
        float lum = luminance(bg);
        return lum > 0.62f ? 0xFF2B3A46 : 0xFFF5F7FA;
    }

    /** 页色加深 (当前签白芯上的标签色) */
    public static int deepenedLabel(int page) {
        int c = deepen(page, 0.72f, 0.5f);
        if (luminance(c) > 0.50f) {
            float[] hsv = new float[3];
            Color.RGBToHSV((c >> 16) & 0xFF, (c >> 8) & 0xFF, c & 0xFF, hsv);
            hsv[2] = 0.32f;
            c = 0xFF000000 | Color.HSVToColor(hsv);
        }
        if (hsvSat(page) < 0.12f) {
            c = 0xFF46545E;
        }
        return c | 0xFF000000;
    }

    public static float luminance(int color) {
        int r = (color >> 16) & 0xFF;
        int g = (color >> 8) & 0xFF;
        int b = color & 0xFF;
        return (0.299f * r + 0.587f * g + 0.114f * b) / 255f;
    }

    public static float hsvSat(int color) {
        float[] hsv = new float[3];
        Color.RGBToHSV((color >> 16) & 0xFF, (color >> 8) & 0xFF,
                color & 0xFF, hsv);
        return hsv[1];
    }

    /** 面板底色反字 */
    public static int labelOnBase(int baseColor) {
        float lum = luminance(baseColor);
        if (lum > 0.58f) {
            return 0xFF333B45;
        }
        if (lum < 0.34f) {
            return 0xFFEDEFF3;
        }
        return 0xFF39424E;
    }

    /** 图标主色 (前景底 / 文本前景色): 不透明像素 RGB 粗量化取众数 */
    public static int dominantColor(Bitmap bmp) {
        if (bmp == null) {
            return 0xFF4A90D9;
        }
        try {
            int w = bmp.getWidth();
            int h = bmp.getHeight();
            int step = Math.max(1, Math.max(w, h) / 48);
            java.util.HashMap<Integer, Integer> hist = new java.util.HashMap<Integer, Integer>();
            for (int y = 0; y < h; y += step) {
                for (int x = 0; x < w; x += step) {
                    int px = bmp.getPixel(x, y);
                    if ((px >>> 24) < 160) {
                        continue;
                    }
                    int key = ((px >> 16) & 0xF0) << 4
                            | ((px >> 8) & 0xF0) | ((px & 0xF0) >> 4);
                    Integer n = hist.get(key);
                    hist.put(key, n == null ? 1 : n + 1);
                }
            }
            int best = 0;
            int bestN = -1;
            for (java.util.Map.Entry<Integer, Integer> e : hist.entrySet()) {
                if (e.getValue() > bestN) {
                    bestN = e.getValue();
                    best = e.getKey();
                }
            }
            if (bestN <= 0) {
                return 0xFF4A90D9;
            }
            int r = ((best >> 8) & 0x0F) << 4 | 0x08;
            int g = ((best >> 4) & 0x0F) << 4 | 0x08;
            int b = (best & 0x0F) << 4 | 0x08;
            return Color.rgb(r, g, b);
        } catch (Throwable t) {
            return 0xFF4A90D9;
        }
    }

    private static int clamp8(int v) {
        return v < 0 ? 0 : (v > 255 ? 255 : v);
    }
}
