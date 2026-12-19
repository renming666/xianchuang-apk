package com.xianchuang;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * 舷窗设定存取 (独立存储 xianchuang_v1)。
 * 默认: 6 分页 / 行2列4 / 比例 / 明度 / 点缀 / 方位 / 主题渐变。
 */
public final class Prefs {

    private static SharedPreferences sp;

    public static void init(Context c) {
        if (sp == null) {
            sp = c.getApplicationContext()
                    .getSharedPreferences("xianchuang_v1", Context.MODE_PRIVATE);
        }
    }

    private static SharedPreferences sp() {
        return sp;
    }

    /** 全部键值快照 (v40 常用栏枚举 dg_fg_* 用) */
    public static java.util.Map<String, ?> allPrefs() {
        try {
            return sp().getAll();
        } catch (Throwable t) {
            return new java.util.HashMap<String, Object>();
        }
    }

    // ---------- 图标库常用收集 (v43): 选择前景·图标库 点选过的矢量体 ----------
    // 常用栏只收录真正在图标库里选过的图标 (描摹/本地图片/云端获取不再混入);
    // 逐条以 '\n' 分隔存一档, 上限 240 条 (先进先出)。

    private static final int FAV_LIB_MAX = 240;

    private static final String FAV_LIB_KEY = "dg_fav_libs";

    /** 图标库点选过的矢量体集合 (查重用; 失败回落空集) */
    public static java.util.HashSet<String> libFavs() {
        java.util.HashSet<String> out = new java.util.HashSet<String>();
        try {
            String s = rs(FAV_LIB_KEY, "");
            if (s.length() > 0) {
                for (String ln : s.split("\n")) {
                    if (ln.length() > 0) {
                        out.add(ln);
                    }
                }
            }
        } catch (Throwable t) {
            // 回落空
        }
        return out;
    }

    private static final String FAV_LIB_NAMES = "dg_fav_lib_names";

    /** 矢量体 -> 短哈希键 (常用栏名称表用; SVG 体太长不宜直接作 JSON 键) */
    private static String favKey(String svg) {
        return Integer.toHexString(svg == null ? 0 : svg.hashCode());
    }

    /** 常用栏图标库名称 (v66: 优先显示图标库前景名; 未登记回落空) */
    public static String libFavName(String svg) {
        try {
            if (svg == null || svg.length() < 4) {
                return "";
            }
            org.json.JSONObject o = new org.json.JSONObject(
                    rs(FAV_LIB_NAMES, "{}"));
            return o.optString(favKey(svg), "");
        } catch (Throwable t) {
            return "";
        }
    }

    /** 登记一款图标库选过的矢量体 (去重; 超限挤掉最旧) */
    public static void addLibFav(String svg) {
        addLibFav(svg, null);
    }

    /** v66: 同时登记图标库前景名称 —— 常用栏不再显示应用名 */
    public static void addLibFav(String svg, String name) {
        try {
            if (svg == null || svg.length() < 4) {
                return;
            }
            java.util.ArrayList<String> ls = new java.util.ArrayList<String>(
                    libFavs());
            ls.remove(svg);
            ls.add(svg);
            while (ls.size() > FAV_LIB_MAX) {
                ls.remove(0);
            }
            StringBuilder sb = new StringBuilder();
            for (String s : ls) {
                if (sb.length() > 0) {
                    sb.append('\n');
                }
                sb.append(s);
            }
            sp().edit().putString(FAV_LIB_KEY, sb.toString()).apply();
            if (name != null && name.trim().length() > 0) {
                try {
                    org.json.JSONObject o = new org.json.JSONObject(
                            rs(FAV_LIB_NAMES, "{}"));
                    o.put(favKey(svg), name.trim());
                    sp().edit().putString(FAV_LIB_NAMES, o.toString()).apply();
                } catch (Throwable tN) {
                    // 名称登记失败不影响常用收录
                }
            }
        } catch (Throwable t) {
            // 不崩
        }
    }

    /**
     * v43 一次性迁移: 字体预设插入 奶酪 (索引 4) —— 自设字体索引整体 +1
     * (全局字体 dg_font 与 文本前景 t:<n>; 旧索引 >=4 的值 +1, 预设 0..3
     * 不变); 只跑一次 (dg_m43_font 旗标)。
     */
    public static void migrateV43() {
        try {
            if (rb("dg_m43_font", false)) {
                return;
            }
            if (font() >= 4) {
                font(font() + 1);
            }
            java.util.Map<String, ?> all = allPrefs();
            java.util.TreeSet<String> ks = new java.util.TreeSet<String>(
                    all.keySet());
            for (String k : ks) {
                if (!k.startsWith("dg_fg_") || k.equals("dg_fg_ink")
                        || k.equals(FAV_LIB_KEY) || k.equals("dg_fg_ratio")) {
                    continue;
                }
                Object v = all.get(k);
                if (!(v instanceof String)) {
                    continue;
                }
                String s = (String) v;
                if (!s.startsWith("t:")) {
                    continue;
                }
                String body = s.substring(2);
                int bar = body.indexOf('|');
                String fp = bar >= 0 ? body.substring(0, bar) : body;
                try {
                    int idx = Integer.parseInt(fp.trim());
                    if (idx >= 4) {
                        String nb = String.valueOf(idx + 1)
                                + (bar >= 0 ? body.substring(bar) : "");
                        sp().edit().putString(k, "t:" + nb).apply();
                    }
                } catch (Throwable t2) {
                    // 非数字索引不动
                }
            }
            setFlag("dg_m43_font");
        } catch (Throwable t) {
            // 迁移失败不影响启动
        }
    }

    /**
     * v45 一次性迁移: 字体预设移除 奶酪 (旧索引 4) —— 旧自设字体索引整体 -1
     * (全局字体 dg_font 与 文本前景 t:<n>; 旧索引 >=5 的值 -1, 选 奶酪 的
     * 回落系统字体), 只跑一次 (dg_m45_font 旗标)。
     */
    public static void migrateV45() {
        try {
            if (rb("dg_m45_font", false)) {
                return;
            }
            // 只对 v43/v44 (已插入 奶酪 槽, dg_m43_font 旗标已立) 的旧档做
            // 索引回退; v42 及更早 (旗标未立) 的自设字体本就从 4 起, 不动。
            if (rb("dg_m43_font", false)) {
                int f = ri("dg_font", 0);
                if (f == 4) {
                    font(0);
                } else if (f >= 5) {
                    font(f - 1);
                }
                java.util.Map<String, ?> all = allPrefs();
                java.util.TreeSet<String> ks = new java.util.TreeSet<String>(
                        all.keySet());
                for (String k : ks) {
                    if (!k.startsWith("dg_fg_") || k.equals("dg_fg_ink")
                            || k.equals(FAV_LIB_KEY) || k.equals("dg_fg_ratio")) {
                        continue;
                    }
                    Object v = all.get(k);
                    if (!(v instanceof String)) {
                        continue;
                    }
                    String s = (String) v;
                    if (!s.startsWith("t:")) {
                        continue;
                    }
                    String body = s.substring(2);
                    int bar = body.indexOf('|');
                    String fp = bar >= 0 ? body.substring(0, bar) : body;
                    try {
                        int idx = Integer.parseInt(fp.trim());
                        if (idx == 4 || idx >= 5) {
                            int ni = idx == 4 ? 0 : idx - 1;
                            String nb = String.valueOf(ni)
                                    + (bar >= 0 ? body.substring(bar) : "");
                            sp().edit().putString(k, "t:" + nb).apply();
                        }
                    } catch (Throwable t2) {
                        // 非数字索引不动
                    }
                }
            }
            setFlag("dg_m45_font");
        } catch (Throwable t) {
            // 迁移失败不影响启动
        }
    }

    // ---------- v35 分引擎设定槽 ----------
    // 轮盘 / 面板两引擎除 刻 (当前刻位 = 当前页 curTab) 与 页 (分页数据:
    // 页数/页名/页色/页项/页主题覆写) 恒共用外, 其余属行 (色域/底色/底图/
    // 分野/分界/刻尺/样式/形状/纹路/点缀/比例/明度/行列) 各自存取 ——
    // 在轮盘用了纯色, 切到面板不再跟着变。
    // 键 = 原全局键 + "@p" (面板) / "@w" (轮盘); 某引擎槽首次读取时
    // 从 v34 及之前的旧全局键播种 (两引擎都从旧档现值起步, 之后各自演化)。
    private static String scopedKey(String key) {
        return key + (engineMode() == 1 ? "@w" : "@p");
    }

    /** 分引擎整型读取 (槽空时从旧全局键播种一次) */
    private static int riE(String key, int def) {
        String k = scopedKey(key);
        try {
            if (!sp().contains(k)) {
                int v = ri(key, def);
                sp().edit().putInt(k, v).apply();
                return v;
            }
            return ri(k, def);
        } catch (Throwable t) {
            return def;
        }
    }

    /** 分引擎整型写入 */
    private static void piE(String key, int v) {
        try {
            sp().edit().putInt(scopedKey(key), v).apply();
        } catch (Throwable t) {
            // 不崩
        }
    }

    /** 全局整型写入 (v40: 容量记忆等非引擎键) */
    public static void pi(String key, int v) {
        try {
            sp().edit().putInt(key, v).apply();
        } catch (Throwable t) {
            // 不崩
        }
    }

    /** 分引擎字符串读取 (槽空时从旧全局键播种一次) */
    private static String rsE(String key, String def) {
        String k = scopedKey(key);
        try {
            if (!sp().contains(k)) {
                String v = rs(key, def);
                sp().edit().putString(k, v).apply();
                return v;
            }
            return rs(k, def);
        } catch (Throwable t) {
            return def;
        }
    }

    /** 分引擎字符串写入 */
    private static void psE(String key, String v) {
        try {
            sp().edit().putString(scopedKey(key),
                    v == null ? "" : v).apply();
        } catch (Throwable t) {
            // 不崩
        }
    }

    // ---------- 行列页 (分页网格 行x列 + 分页数; 数字弹窗默认预设 1..9) ----------
    // v35: 行/列 分引擎存取 (页数仍共用); 轮盘引擎不用行列 (只保留刻)
    public static int matrixRows() {
        // v61: 行/列 上限 4 (旧 5 收回; 已存 5 读出钳为 4)
        return clamp(riE("dg_matrix_r", 2), 1, 4);
    }

    public static void matrixRows(int v) {
        piE("dg_matrix_r", clamp(v, 1, 4));
    }

    public static int matrixCols() {
        return clamp(riE("dg_matrix_c", 4), 1, 4);
    }

    public static void matrixCols(int v) {
        piE("dg_matrix_c", clamp(v, 1, 4));
    }

    // ---------- 比例 (图标/名称/分页 0..100, 吸附在滑杆圆点位) ----------
    // v35: 比例属各滑杆分引擎存取 (轮盘/面板互不跟随)
    public static int ratioIcon() {
        return snap(riE("dg_ratio_icon", 60));
    }

    public static void ratioIcon(int v) {
        piE("dg_ratio_icon", snap(v));
    }

    public static int ratioName() {
        return snap(riE("dg_ratio_name", 45));
    }

    public static void ratioName(int v) {
        piE("dg_ratio_name", snap(v));
    }

    public static int ratioPage() {
        return snap(riE("dg_ratio_page", 55));
    }

    public static void ratioPage(int v) {
        piE("dg_ratio_page", snap(v));
    }

    // ---------- 页色 (主页 = 主页面板不透明度 0..100, 0 = 完全沉浸透出壁纸;
    //               分页 = 芯片透明度) ----------
    // v35: 明度属各滑杆分引擎存取
    public static int lumHome() {
        return snap(riE("dg_lum_home", 100));
    }

    public static void lumHome(int v) {
        piE("dg_lum_home", snap(v));
    }

    /** 主页面板整体不透明度 (0..1) */
    public static float panelAlpha() {
        return Math.max(0f, Math.min(1f, lumHome() / 100f));
    }

    public static int lumPageColor() {
        return snap(riE("dg_lum_pagecolor", 100));
    }

    public static void lumPageColor(int v) {
        piE("dg_lum_pagecolor", snap(v));
    }

    public static int lumPage() {
        return snap(riE("dg_lum_page", 100));
    }

    public static void lumPage(int v) {
        piE("dg_lum_page", snap(v));
    }

    // v42 曾有 明度属·轮盘 (dg_lum_wheel) —— v43 按反馈移除 (与 面板
    // 滑杆效果重复), 档内残留键值不再读取。

    // ---------- 管道 (v42: 轮盘连接图标的线; 样式属·管道; 0 关隘 = 旧默认) ----------
    // v35: 分引擎存取 (轮盘专属)
    public static int pipeStyle() {
        return clamp(riE("dg_pipe", 0), 0, CityKit.PIPE_COUNT - 1);
    }

    public static void pipeStyle(int v) {
        piE("dg_pipe", clamp(v, 0, CityKit.PIPE_COUNT - 1));
    }

    // ---------- 点缀 (0=无, 1..28=二十八宿) ----------
    // v35: 分引擎存取; 轮盘引擎恒不绘点缀 (设定面板也不出点缀栏)
    public static int decor() {
        return clamp(riE("dg_decor", 1), 0, 28);
    }

    public static void decor(int v) {
        piE("dg_decor", clamp(v, 0, 28));
    }

    // ---------- 方位 (主页: 0=下 1=左侧 2=右侧; 名称: 0=在下 1=在左 2=在右) ----------
    public static int homePos() {
        return clamp(ri("dg_home_pos", 0), 0, 2);
    }

    public static void homePos(int v) {
        sp().edit().putInt("dg_home_pos", clamp(v, 0, 2)).apply();
    }

    /** v85: 渲染方位 —— 横屏时与存储方位互换 (底部→侧栏居右, 侧栏→底部):
     *  竖屏底部面板在横屏以侧栏排版呈现, 竖屏侧栏面板在横屏以底部排版
     *  呈现 (存储值仍 = 竖屏方位, 方位属芯片选择不变; 旋转即互换)。
     *  v97 曾全面撤接线 ("方位跨旋转不变"), v99 按反馈恢复接线 ——
     *  "横屏底栏等于竖屏时的侧栏, 横屏侧栏等于竖屏底栏" */
    public static int effHomePos() {
        // v104: 回退 v103 撤互换 —— v103 令 竖屏底部旋转后仍居底部、
        // 竖屏侧栏旋转后仍居侧栏, 反馈 "面板位置都变了, 版本应该回退
        // 到v102, 只改变+号位置"。恢复 v85/v99/v102 横屏互换 (底部↔侧
        // 栏交叉): 竖屏底栏 横屏以侧栏排版呈现, 竖屏侧栏 横屏以底部
        // 横条呈现; 存储值恒竖屏方位。本轮除 + 号位 (PanelRoot.dock)
        // 外, 面板比例/位置与 v102 全同。
        int v = homePos();
        boolean land = android.content.res.Resources.getSystem()
                .getConfiguration().orientation
                == android.content.res.Configuration.ORIENTATION_LANDSCAPE;
        if (land) {
            return v == 0 ? 2 : 0;
        }
        return v;
    }

    public static int labelPos() {
        return clamp(ri("dg_label_pos", 0), 0, 2);
    }

    public static void labelPos(int v) {
        sp().edit().putInt("dg_label_pos", clamp(v, 0, 2)).apply();
    }

    // ---------- 视图 (主题 0=渐变 1=纯色; 右区取色 0=壁纸取色 1=自定义; 延伸 10..70) ----------
    // v35: 主题属全部分引擎存取 (轮盘用了纯色, 切面板不再跟着变)
    // v105: 分引擎默认 —— 轮盘引擎 (@w) 默认 = 纯色 (1): 轮盘默认主题 =
    // 节气 (solidTheme 17) 需 纯色门控 (v32 "九州/自设/节气盘底只在
    // 纯色生效"), 默认 渐变 (0) 时轮盘盘底恒 页色圆盘, 节气档不生效;
    // 面板引擎 (@p) 默认仍 渐变 (0)。旧档轮盘槽 渐变+太阳 (均旧默认,
    // 未自选过) 一次性迁到 纯色+节气 (旗标 dg_wheel_term_default)。
    public static int themeMode() {
        return clamp(riE("dg_theme_mode", engineMode() == 1 ? 1 : 0), 0, 1);
    }

    /** 纯色底图档 (v21 七曜): 0..6 = 太阳/太阴/太白/岁星/辰星/荧惑/镇星,
     *  7 = 自设, 8..16 = 九州 (v29 冀/兖/青/徐/扬/荆/豫/梁/雍),
     *  17 = 节气 (v55, 24 节气轮盘底图, 见 dg_term_idx)。
     *  v105: 分引擎默认 —— 轮盘引擎 (@w) 默认 = 节气 (17) —— 按反馈
     *  "轮盘引擎默认是节气主题"; 面板引擎 (@p) 默认仍 太阳 (0)。旧档
     *  轮盘槽已按旧默认播种 0 (太阳) 的, 一次性迁到 节气 (旗标
     *  dg_wheel_term_default; 用户自选 1..7 不动)。 */
    public static int solidTheme() {
        boolean wheel = engineMode() == 1;
        int v = clamp(riE("dg_solid_theme", wheel ? 17 : 0), 0, 17);
        if (wheel && !rb("dg_wheel_term_default", false)
                && v == 0 && themeMode() == 0) {
            // v105: 轮盘槽 = 旧默认 (渐变 + 太阳, 未自选过) -> 一次性落
            // 纯色 + 节气 (两键同迁, 单旗标; 任一自选过则不动)
            v = 17;
            piE("dg_solid_theme", 17);
            piE("dg_theme_mode", 1);
            sp().edit().putBoolean("dg_wheel_term_default", true).apply();
        }
        // v65: 九州 (8..16) 选项已移除 —— 旧档遗留值一律按 节气 (17) 显示,
        // 不再回落到州地形 (真机 "切纯色默认显示已移除的九州")
        return (v >= 8 && v <= 16) ? 17 : v;
    }

    public static void solidTheme(int v) {
        piE("dg_solid_theme", clamp(v, 0, 17));
    }

    /** v55: 节气盘底选中序 (0..23 = 立春..大寒) */
    public static int termIdx() {
        return clamp(riE("dg_term_idx", 0), 0, TermArt.COUNT - 1);
    }

    public static void termIdx(int v) {
        piE("dg_term_idx", clamp(v, 0, TermArt.COUNT - 1));
    }

    /** 纯色自设底图 (v22): 系统文件选择的图片路径 (空 = 用自定义颜色) */
    public static String solidImage() {
        return rsE("dg_solid_image", "");
    }

    public static void solidImage(String path) {
        psE("dg_solid_image", path);
    }

    // ---------- 分页主题 (v31): 页 0..8 可单独覆写主题属; -1/"" = 跟随全局 ----------
    //  覆写字段: 色域 (mode) / 底色 (rsrc+rhex) / 底图 (solid+img) / 分野 (ext)。
    //  全局档编辑 = 清空全部页覆写 (渐变色/纯色 全分页生效); 页档编辑 = 只写该页。
    private static String pgtKey(int page, String f) {
        return "dg_pgt_" + page + "_" + f;
    }

    /** 页覆写: 色域 (-1 = 跟随全局, 0 渐变 / 1 纯色) */
    public static int pgThemeMode(int page) {
        return ri(pgtKey(page, "mode"), -1);
    }

    public static void pgThemeMode(int page, int v) {
        sp().edit().putInt(pgtKey(page, "mode"), v).apply();
    }

    /** 页覆写: 底色来源 (-1 = 跟随全局, 0 壁纸取色 / 1 自设色) */
    public static int pgRightSource(int page) {
        return ri(pgtKey(page, "rsrc"), -1);
    }

    public static void pgRightSource(int page, int v) {
        sp().edit().putInt(pgtKey(page, "rsrc"), v).apply();
    }

    /** 页覆写: 自设色 (rsrc 覆写为 1 时生效) */
    public static String pgRightHex(int page) {
        return rs(pgtKey(page, "rhex"), "");
    }

    public static void pgRightHex(int page, String s) {
        sp().edit().putString(pgtKey(page, "rhex"), s == null ? "" : s).apply();
    }

    /** 页覆写: 纯色底图档 (-1 = 跟随全局; 0..7 七曜/自设) */
    public static int pgSolidTheme(int page) {
        return ri(pgtKey(page, "solid"), -1);
    }

    public static void pgSolidTheme(int page, int v) {
        sp().edit().putInt(pgtKey(page, "solid"), v).apply();
    }

    /** 页覆写: 自设底图图片路径 */
    public static String pgSolidImage(int page) {
        return rs(pgtKey(page, "img"), "");
    }

    public static void pgSolidImage(int page, String s) {
        sp().edit().putString(pgtKey(page, "img"), s == null ? "" : s).apply();
    }

    /** 页覆写: 分野 (-1 = 跟随全局, 10..70) */
    public static int pgGradExtent(int page) {
        return ri(pgtKey(page, "ext"), -1);
    }

    public static void pgGradExtent(int page, int v) {
        sp().edit().putInt(pgtKey(page, "ext"), clamp(v, 10, 70)).apply();
    }

    /** v57: 页/刻 节气覆写 (-1 = 跟随全局) */
    public static int pgTermIdx(int page) {
        return ri(pgtKey(page, "term"), -1);
    }

    public static void pgTermIdx(int page, int v) {
        sp().edit().putInt(pgtKey(page, "term"), clamp(v, 0,
                TermArt.COUNT - 1)).apply();
    }

    /** 该页/刻实际节气序: 页覆写优先; 否则 全局基准 + 页序 ——
     *  轮盘每转一刻, 节气底图随之推进一档 (修 "转动轮盘刻不更换节气") */
    public static int effTermIdx(int page) {
        int v = pgTermIdx(page);
        if (v >= 0) {
            return clamp(v, 0, TermArt.COUNT - 1);
        }
        int p = page < 0 ? 0 : page;
        return (termIdx() + p) % TermArt.COUNT;
    }

    /** 清空某页主题覆写 (回到跟随全局) */
    public static void clearPageTheme(int page) {
        sp().edit()
                .remove(pgtKey(page, "mode")).remove(pgtKey(page, "rsrc"))
                .remove(pgtKey(page, "rhex")).remove(pgtKey(page, "solid"))
                .remove(pgtKey(page, "img")).remove(pgtKey(page, "ext"))
                .remove(pgtKey(page, "term"))
                .apply();
    }

    /** 清空全部页主题覆写 (全局档编辑后全分页生效) */
    public static void clearAllPageThemes() {
        SharedPreferences.Editor ed = sp().edit();
        for (int i = 0; i < PAGE_MAX; i++) {
            ed.remove(pgtKey(i, "mode")).remove(pgtKey(i, "rsrc"))
                    .remove(pgtKey(i, "rhex")).remove(pgtKey(i, "solid"))
                    .remove(pgtKey(i, "img")).remove(pgtKey(i, "ext"))
                    .remove(pgtKey(i, "term"));
        }
        ed.apply();
    }

    /** 是否存在任一页主题覆写 (全局编辑时避免反复清写) */
    public static boolean hasPageThemes() {
        for (int i = 0; i < PAGE_MAX; i++) {
            if (pgThemeMode(i) >= 0 || pgRightSource(i) >= 0
                    || pgSolidTheme(i) >= 0 || pgGradExtent(i) >= 0
                    || pgTermIdx(i) >= 0) {
                return true;
            }
        }
        return false;
    }

    // ---------- 分页主题生效值 (v31): 页覆写优先, 其余跟随全局 ----------

    /** 该页实际色域 (0 渐变 / 1 纯色) */
    public static int effThemeMode(int page) {
        int v = pgThemeMode(page);
        return v >= 0 ? clamp(v, 0, 1) : themeMode();
    }

    /** 该页实际底色来源 (0 壁纸取色 / 1 自设色) */
    public static int effRightSource(int page) {
        int v = pgRightSource(page);
        return v >= 0 ? clamp(v, 0, 1) : rightSource();
    }

    /** 该页实际自设色 (仅 effRightSource = 1 时被取色读取) */
    public static String effRightHex(int page) {
        return pgRightSource(page) >= 0 ? pgRightHex(page) : rightHex();
    }

    /** 该页实际纯色底图档 (0..7 七曜/自设, 17 = 节气) */
    public static int effSolidTheme(int page) {
        int v = pgSolidTheme(page);
        if (v < 0) {
            return solidTheme();
        }
        // v65: 页/刻 遗留的 九州值 (8..16) 同样按 节气 (17) 显示
        v = clamp(v, 0, 17);
        return (v >= 8 && v <= 16) ? 17 : v;
    }

    /** 该页实际自设底图图片路径 (仅 effSolidTheme = 7 时被读取) */
    public static String effSolidImage(int page) {
        return pgSolidTheme(page) >= 0 ? pgSolidImage(page) : solidImage();
    }

    /** 该页实际分野 (0.10..0.70) */
    public static float effGradExtent(int page) {
        int v = pgGradExtent(page);
        return clamp(v >= 0 ? v : gradExtentPct(), 10, 70) / 100f;
    }

    /** 该页实际分野 (10..70 整数, 滑杆用) */
    public static int effGradExtentPct(int page) {
        int v = pgGradExtent(page);
        return clamp(v >= 0 ? v : gradExtentPct(), 10, 70);
    }

    // ---------- 轮盘挼伸展 (v24: 预览挼动随轮盘生效, 归一化半径存储) ----------
    /** 各方块径向伸展量 (相对盘半径的归一化值; 空数组 = 无伸展) */
    public static float[] wheelStretch() {
        String s = rs("dg_wheel_stretch", "");
        if (s == null || s.length() == 0) {
            return new float[0];
        }
        try {
            String[] ps = s.split(",");
            float[] out = new float[ps.length];
            for (int i = 0; i < ps.length; i++) {
                float v = Float.parseFloat(ps[i].trim());
                out[i] = Math.max(-0.30f, Math.min(0.35f, v));
            }
            return out;
        } catch (Throwable t) {
            return new float[0];
        }
    }

    public static void wheelStretch(float[] v) {
        if (v == null) {
            return;
        }
        StringBuilder sb = new StringBuilder();
        int n = Math.min(24, v.length);
        for (int i = 0; i < n; i++) {
            if (i > 0) {
                sb.append(',');
            }
            sb.append(Math.round(v[i] * 1000f) / 1000f);
        }
        sp().edit().putString("dg_wheel_stretch", sb.toString()).apply();
    }

    // ---------- 轮盘内外圈显示区域 (v26: 内圈/外圈/分页 三滑杆) ----------
    /** 内圈显示区域: 内圈 (右区色圆) 半径 = 外圈半径 x 内圈% (30..85, 默认 70) */
    public static int wheelInnerPct() {
        return clamp(ri("dg_wheel_inner", 70), 30, 85);
    }

    public static void wheelInnerPct(int v) {
        sp().edit().putInt("dg_wheel_inner", clamp(v, 30, 85)).apply();
    }

    /** 外圈显示区域: 外圈 (盘底) 半径 = 可用半径 x 外圈% (80..100, 默认 98) */
    public static int wheelOuterPct() {
        return clamp(ri("dg_wheel_outer", 98), 80, 100);
    }

    public static void wheelOuterPct(int v) {
        sp().edit().putInt("dg_wheel_outer", clamp(v, 80, 100)).apply();
    }

    /** 分页刻环显示区域: 刻线内端半径 = 外圈半径 x 分页% (55..95, 默认 90) */
    public static int wheelTickPct() {
        return clamp(ri("dg_wheel_tick", 90), 55, 95);
    }

    public static void wheelTickPct(int v) {
        sp().edit().putInt("dg_wheel_tick", clamp(v, 55, 95)).apply();
    }

    // ---------- 分界 (v34 比例尺滑杆; v35 州内区块取景滑杆) ----------
    // v37: 分界/刻尺两栏按反馈整体移除 (v35/v36 实验废止)。取景参数
    // 固定为中性默认: 中 (盘心) + 1x 全貌 + 0 度平视 = 整张九州底图
    // 平铺盘面 (v33 及之前的经典观感); 存取键保留 (备份兼容), 不再被
    // 任何界面写入。
    public static int mapZoomPct() {
        return clamp(riE("dg_map_zoom", 0), 0, 100);
    }

    public static void mapZoomPct(int v) {
        piE("dg_map_zoom", clamp(v, 0, 100));
    }

    /** 刻尺 (v36 规则更改): 比例属滑杆; 0 = 近 (此山中), 100 = 远 (窥见全貌) */
    public static int mapScalePct() {
        return clamp(riE("dg_map_scale", 0), 0, 100);
    }

    public static void mapScalePct(int v) {
        piE("dg_map_scale", clamp(v, 0, 100));
    }

    /** 分界九方位 (v36): 0..7 = 八方位 (锚点 0.5 半径), 8 = 中 (锚点盘心) */
    public static final String[] MAP_REGION_NAMES = {
            LangKit.t("东"), LangKit.t("南"), LangKit.t("西"), LangKit.t("北"), LangKit.t("东南"), LangKit.t("东北"), LangKit.t("西南"), LangKit.t("西北"), LangKit.t("中")};

    /** v37: 界面入口已移除, 取景恒为 中 (整盘全貌) */
    public static int mapRegion() {
        return 8;
    }

    public static void mapRegion(int v) {
        piE("dg_map_region", clamp(v, 0, 8));
    }

    /** 方位 -> 底图框取方向角 (画布角: 右=东 0, 下=南 90, 左=西 180,
     *  上=北 270, 斜角居间; 中档方向不参与) */
    public static float mapRegionDirDeg(int idx) {
        switch (Math.max(0, Math.min(8, idx))) {
            case 0: return 0f;                          // 东
            case 1: return 90f;                         // 南
            case 2: return 180f;                        // 西
            case 3: return 270f;                        // 北
            case 4: return 45f;                         // 东南
            case 5: return 315f;                        // 东北
            case 6: return 135f;                        // 西南
            case 7: return 225f;                        // 西北
            default: return 0f;                         // 中
        }
    }

    /** 方位锚点半径 (占盘半径比): 八方位 0.5 (v35 取景深度), 中 = 盘心 */
    public static float mapRegionAnchor(int idx) {
        return (idx >= 0 && idx <= 7) ? 0.5f : 0f;
    }

    /** 近景缩放 (v36): 刻尺 = 0 (近) 时选中方位区块充满盘面的倍率 */
    public static float mapNearZoom() {
        return 2.6f;
    }

    /** v37: 取景恒为全貌 (1x), 旧刻尺口径废止 */
    public static float mapZoomFactor() {
        return 1f;
    }

    /** v37: 档名判定恒 0 (此山中档标记不再绘制) */
    public static float mapZoomNorm() {
        return 0f;
    }

    /** v37: 透视倾斜废止, 恒平视 (0 度) */
    public static float mapTiltDeg() {
        return 0f;
    }

    // ---------- 前景占比 (v29: 比例属·前景 滑杆; 前景在背景中的占比,
    //   30..130, 默认 100 = 原观感; 快捷方式前景 / 文本与图形前景 /
    //   首字字形 全部同用, 轮盘引擎同一合成管线自动同步) ----------
    public static int fgRatio() {
        return clamp(riE("dg_fg_ratio", 100), 30, 130);
    }

    public static void fgRatio(int v) {
        piE("dg_fg_ratio", clamp(v, 30, 130));
    }

    /** 前景占比 -> 实际缩放系数 (1.00 = 原观感)。v60 恢复 v40/v41 的
     *  恒钳 ≤1.0 (前景恒不放大) —— 前景 滑杆范围 30..100; 显示层整体
     *  缩放撤销后 (v60 回 合成体内只缩前景), >1.0 只会把前景裁在底板
     *  边上, 且旧档 >100 的残留占比不应再放大图标 */
    public static float fgScale() {
        return Math.min(1f, fgRatio() / 100f);
    }

    public static void themeMode(int v) {
        piE("dg_theme_mode", clamp(v, 0, 1));
    }

    public static int rightSource() {
        return clamp(riE("dg_right_src", 0), 0, 1);
    }

    public static void rightSource(int v) {
        piE("dg_right_src", clamp(v, 0, 1));
    }

    public static String rightHex() {
        return rsE("dg_right_hex", "#832FFB");
    }

    public static void rightHex(String s) {
        psE("dg_right_hex", s);
    }

    /** 左侧页色至渐变延伸区宽度 (0.10..0.70) */
    public static float gradExtent() {
        return clamp(riE("dg_grad_ext", 30), 10, 70) / 100f;
    }

    public static int gradExtentPct() {
        return clamp(riE("dg_grad_ext", 30), 10, 70);
    }

    public static void gradExtent(int pct) {
        piE("dg_grad_ext", clamp(pct, 10, 70));
    }

    // ---------- 设定面板主题 (v4 起 移除属行, 恒跟随系统亮暗; 键保留兼容旧备份) ----------
    public static int sheetTheme() {
        return 2;
    }

    public static void sheetTheme(int v) {
        sp().edit().putInt("dg_sheet_theme", 2).apply();
    }

    // ---------- 字体 (0=系统 1=黑体 2=宋体 3=废弃; 4+i=第 i 款自设; v109 楷体预设按 1MB 规则取消, 旧档 3 回落系统) ----------
    public static int font() {
        return clamp(ri("dg_font", 0), 0, 3 + customFontCount());
    }

    public static void font(int v) {
        sp().edit().putInt("dg_font", clamp(v, 0, 3 + customFontCount())).apply();
    }

    public static String fontPath() {
        return rs("dg_font_path", "");
    }

    public static void fontPath(String p) {
        sp().edit().putString("dg_font_path", p == null ? "" : p).apply();
    }

    /** 自设字体名列表 (JSON 数组串) */
    private static String fontNamesJson() {
        return rs("dg_font_names", "[]");
    }

    private static String fontFilesJson() {
        return rs("dg_font_files", "[]");
    }

    /** v38: 自设字体文件键读取 (备份恢复重写路径用) */
    public static String fontFilesJsonPublic() {
        return fontFilesJson();
    }

    /** v38: 自设字体文件键写入 (备份恢复重写路径用) */
    public static void fontFilesJsonPublic(String v) {
        sp().edit().putString("dg_font_files",
                v == null ? "[]" : v).apply();
    }

    private static org.json.JSONArray jar(String s) {
        try {
            return new org.json.JSONArray(s);
        } catch (Throwable t) {
            return new org.json.JSONArray();
        }
    }

    /** 自设字体款数 (旧单档 custom_font.ttf 一次性迁入为第 0 款) */
    public static int customFontCount() {
        int n = jar(fontNamesJson()).length();
        if (n == 0) {
            String legacy = fontPath();
            if (legacy != null && legacy.length() > 0) {
                addCustomFont(LangKit.t("自设"), legacy);
                return 1;
            }
        }
        return n;
    }

    /** 第 i 款自设字体名 (越界 = null) */
    public static String customFontName(int i) {
        org.json.JSONArray a = jar(fontNamesJson());
        try {
            if (i >= 0 && i < a.length()) {
                return a.getString(i);
            }
        } catch (Throwable t) {
            // 回落
        }
        return null;
    }

    /** 第 i 款自设字体文件路径 (越界 = "") */
    public static String customFontPath(int i) {
        org.json.JSONArray a = jar(fontFilesJson());
        try {
            if (i >= 0 && i < a.length()) {
                return a.getString(i);
            }
        } catch (Throwable t) {
            // 回落
        }
        return "";
    }

    /** 全部自设字体名 (空 = 空数组) */
    public static String[] customFontNames() {
        org.json.JSONArray a = jar(fontNamesJson());
        int n = Math.min(a.length(), jar(fontFilesJson()).length());
        String[] out = new String[n];
        for (int i = 0; i < n; i++) {
            String v = customFontName(i);
            out[i] = v != null ? v : LangKit.f("自设{0}", i + 1);
        }
        return out;
    }

    /** 追加一款自设字体 (v20 累加制); 返回其序 (0 基), 失败 -1 */
    public static int addCustomFont(String name, String path) {
        try {
            if (name == null || path == null || path.length() == 0) {
                return -1;
            }
            org.json.JSONArray na = jar(fontNamesJson());
            org.json.JSONArray fa = jar(fontFilesJson());
            na.put(name);
            fa.put(path);
            sp().edit().putString("dg_font_names", na.toString())
                    .putString("dg_font_files", fa.toString()).apply();
            return na.length() - 1;
        } catch (Throwable t) {
            return -1;
        }
    }

    // ---------- 图标形状 (17 式: 0圆盘 1月门 2圭锥 3卷轴 4星辰 5香菱
    //   6珑方 7蜂巢 8四瓣 9千瓣 10云朵 11桃符 12浮梦 13纸鸢 14折扇 15灯笼
    //   16拼图;
    //   v64: 枕风 (旧 2) 移除 —— 旧档 2 -> 圆盘, >=3 整体 -1;
    //   v98: 瓦当 (旧 16) 移除 —— 旧档 16 -> 圆盘, >=17 整体 -1) ----------
    public static final int SHAPE_COUNT = 17;

    public static int iconStyle() {
        int v = riE("dg_icon_style", 1);
        if (v == 5 && !rb("dg_icon_style_m5", false)) {
            // 旧档星辰 (5) -> 圆月 (0), 标记一次性迁移;
            // 注意: 用户主动选择 5 时 iconStyle(5) 会先置标记, 不会被误迁
            v = 0;
            sp().edit().putBoolean("dg_icon_style_m5", true).apply();
        }
        // v48: 移除 方圆 (旧索引 1) —— 旧档 1 -> 圆盘, >=2 整体 -1
        // (一次性迁移; 分引擎槽 @p/@w 一并迁移)
        if (!rb("dg_shape_m48", false)) {
            String[] ks = {"dg_icon_style", "dg_icon_style@p", "dg_icon_style@w"};
            for (String k : ks) {
                if (!sp().contains(k)) {
                    continue;
                }
                int vv = ri(k, 0);
                if (vv == 1) {
                    vv = 0;
                } else if (vv >= 2) {
                    vv = vv - 1;
                }
                sp().edit().putInt(k, clamp(vv, 0, SHAPE_COUNT - 1)).apply();
            }
            setFlag("dg_shape_m48");
        }
        // v64: 移除 枕风 (旧索引 2) —— 旧档 2 -> 圆盘 (0), >=3 整体 -1
        // (一次性迁移; 分引擎槽 @p/@w 一并迁移; 值不动用户其它设定)
        if (!rb("dg_shape_m64", false)) {
            String[] ks = {"dg_icon_style", "dg_icon_style@p", "dg_icon_style@w"};
            for (String k : ks) {
                if (!sp().contains(k)) {
                    continue;
                }
                int vv = ri(k, 0);
                if (vv == 2) {
                    vv = 0;
                } else if (vv >= 3) {
                    vv = vv - 1;
                }
                sp().edit().putInt(k, clamp(vv, 0, SHAPE_COUNT - 1)).apply();
            }
            setFlag("dg_shape_m64");
        }
        // v98: 移除 瓦当 (旧索引 16) —— 旧档 16 -> 圆盘 (0), >=17 整体 -1
        // (一次性迁移; 分引擎槽 @p/@w 一并迁移; 值不动用户其它设定)
        if (!rb("dg_shape_m98", false)) {
            String[] ks = {"dg_icon_style", "dg_icon_style@p", "dg_icon_style@w"};
            for (String k : ks) {
                if (!sp().contains(k)) {
                    continue;
                }
                int vv = ri(k, 0);
                if (vv == 16) {
                    vv = 0;
                } else if (vv >= 17) {
                    vv = vv - 1;
                }
                sp().edit().putInt(k, clamp(vv, 0, SHAPE_COUNT - 1)).apply();
            }
            setFlag("dg_shape_m98");
        }
        // 迁移可能改写当前槽 —— 回读迁移后的值 (首次调用即正确)
        v = riE("dg_icon_style", 1);
        return clamp(v, 0, SHAPE_COUNT - 1);
    }

    public static void iconStyle(int v) {
        // 主动选形状: 先落迁移标记, 防止下一次读取把 5 (卷轴) 误当旧档星辰迁走
        sp().edit().putBoolean("dg_icon_style_m5", true)
                .putBoolean("dg_shape_m64", true).apply();
        piE("dg_icon_style", clamp(v, 0, SHAPE_COUNT - 1));
    }

    // ---------- 图标风格 (11 式: 0扁平 1描边 2雕刻 3玻璃 4霓虹 5像素 6颗粒 7手绘
    //   8凝霜 9雾凇 10毛绒 (v20 晕染改凝霜, 同位替换)) ----------
    public static final int STYLE_COUNT = 10;

    public static int iconStyle2() {
        int v = riE("dg_icon_style2", 0);
        if (!rb("dg_style2_m14", false)) {
            // 旧档: 8=雾凇 -> 9, 9=毛绒 -> 10 (晕染插入到 8)
            if (v == 8) {
                v = 9;
            } else if (v == 9) {
                v = 10;
            }
            sp().edit().putInt("dg_icon_style2", v)
                    .putBoolean("dg_style2_m14", true).apply();
        }
        // v77 七轮: 凝霜(8)/雾凇(9) 按反馈从风格栏移除; v78: 毛绒(10)
        // 也已移除 —— 存量档一次性回落 扁平(0) (绘制管线保留, 不再可选)
        if (v == 8 || v == 9 || v == 10) {
            v = 0;
            sp().edit().putInt("dg_icon_style2", 0).apply();
        }
        return clamp(v, 0, STYLE_COUNT - 1);
    }

    public static void iconStyle2(int v) {
        piE("dg_icon_style2", clamp(v, 0, STYLE_COUNT - 1));
    }

    // ---------- 纹路 (0=无, 1..13: 云雷/祥云/蟠螭/环带/蒲/象/蟠虺/凤鸟/饕殄/
    //   垂鳞/席纹/夔龙/曲水; v21 恢复重制 夔龙=12 曲水=13) ----------
    public static final int PATTERN_COUNT = 13;

    public static int pattern() {
        int v = riE("dg_pattern", 0);
        if (!rb("dg_pattern_m6", false)) {
            // 旧档: 9夔龙->0无, 10饕殄->9, 11曲水->0无, 12垂鳞->10
            if (v == 9 || v == 11) {
                v = 0;
            } else if (v == 10) {
                v = 9;
            } else if (v == 12) {
                v = 10;
            }
            sp().edit().putInt("dg_pattern", v)
                    .putBoolean("dg_pattern_m6", true).apply();
        }
        return clamp(v, 0, PATTERN_COUNT);
    }
    public static void pattern(int v) {
        piE("dg_pattern", clamp(v, 0, PATTERN_COUNT));
    }

    // ---------- 分页 (默认 6 页 / 上限 9 页 / 页名 / 页色) ----------
    /** 分页上限 (与行列 "页" 数字框 1..9 一致) */
    public static final int PAGE_MAX = 9;

    public static int pageCount() {
        return clamp(ri("dg_page_count", 6), 1, PAGE_MAX);
    }

    public static void pageCount(int v) {
        sp().edit().putInt("dg_page_count", clamp(v, 1, PAGE_MAX)).apply();
    }

    public static int curTab() {
        return clamp(ri("dg_cur_tab", 0), 0, pageCount() - 1);
    }

    public static void curTab(int v) {
        sp().edit().putInt("dg_cur_tab", clamp(v, 0, pageCount() - 1)).apply();
    }

    public static String pageName(int i) {
        return rs("dg_page_name_" + i, defaultPageName(i));
    }

    public static void pageName(int i, String n) {
        sp().edit().putString("dg_page_name_" + i, n).apply();
    }

    /**
     * 默认页名 (v76): 日文 ペ一..ペ九 / 英文 one..nine (LangKit.pageWord),
     * 漢文仍 页1..页N; 序词越界 (页上限 9, 防御 10+) 回落 页N。
     * 名随语言即时出文 (未存储时) —— 与 v74 "默认页名随语言" 同口径。
     */
    public static String defaultPageName(int i) {
        String w = LangKit.pageWord(i + 1);
        if (w != null && w.length() > 0) {
            return w;
        }
        return LangKit.f("页{0}", i + 1);
    }

    /**
     * v38: 是否默认页名 (页N / 空) —— 备份导入合并规则用。
     * v76: 日文 ペ一..ペ九 / 英文 one..nine 新默认名同为默认名 (不随
     * 当前语言档变化, 任意档存档的序词都识别); 旧默认 页N/ページN/Page N
     * (前缀 + 纯数字) 照旧识别 —— 前缀取 原文「页」或当前语言译文, 两表
     * 任一命中即可 (语言切换后的存档不误判为自拟名)。
     */
    public static boolean isDefaultPageName(String s) {
        if (s == null) {
            return true;
        }
        String t = s.trim();
        if (LangKit.isPageWord(t)) {
            return true;
        }
        String num = null;
        if (t.startsWith("页")) {
            num = t.substring(2);
        } else if (t.startsWith("ページ")) {
            // v104: 旧日文默认名前缀 ページN 照旧识别 (v76 口径) ——
            // 行列属「页」日文译文改 ペ 后, 当前语言译文前缀 (t("页")
            // = "ペ") 不再命中旧存档 "ページN", 此处补旧前缀分支兜住
            num = t.substring(4);
        } else {
            String pfx = LangKit.t("页");
            if (pfx != null && pfx.length() > 0 && t.startsWith(pfx)) {
                num = t.substring(pfx.length());
            }
        }
        if (num == null || num.length() < 1) {
            return false;
        }
        for (int i = 0; i < num.length(); i++) {
            if (!Character.isDigit(num.charAt(i))) {
                return false;
            }
        }
        return true;
    }

    /**
     * 页名迁移 (v8): 旧默认页名 t1..tN -> 页1..页N (仅迁移仍为旧默认样式的名字,
     * 用户自拟名不动; 一次性标记)。
     */
    public static synchronized void migratePageNames() {
        try {
            if (sp() == null || rb("dg_page_name_m8", false)) {
                return;
            }
            SharedPreferences.Editor ed = sp().edit();
            for (int i = 0; i < 16; i++) {
                String k = "dg_page_name_" + i;
                String v = rs(k, null);
                if (v == null) {
                    continue;
                }
                String t = v.trim();
                boolean digits = t.length() >= 2;
                for (int c = 1; c < t.length() && digits; c++) {
                    digits = Character.isDigit(t.charAt(c));
                }
                if (digits && (t.charAt(0) == 't' || t.charAt(0) == 'T')) {
                    ed.putString(k, LangKit.f("页{0}", t.substring(1)));
                }
            }
            ed.putBoolean("dg_page_name_m8", true).apply();
        } catch (Throwable t) {
            // 迁移失败不影响启动
        }
    }

    /**
     * 页色: 各页随机色 (首读生成并落盘, 无位置固定色表; 用户改色后用其改色)。
     * 一次性迁移: 仍为旧位置色表默认值的页 -> 随机色。
     */
    public static int pageColor(Context c, int i) {
        int v = ri("dg_tab_color_" + i, 0);
        if (v == 0 || (v & 0xFF000000) == 0) {
            v = 0xFF000000 | Palette.randomPageColor();
            sp().edit().putInt("dg_tab_color_" + i, v).apply();
            return v;
        }
        return v;
    }

    /** 旧位置色表默认值 -> 随机色 (一次性) */
    public static synchronized void migrateRandomPageColors() {
        try {
            if (sp() == null || sp().getBoolean("dg_rand_color_m10", false)) {
                return;
            }
            for (int i = 0; i < 16; i++) {
                int v = ri("dg_tab_color_" + i, 0);
                if (v == 0) {
                    continue;
                }
                int def = Palette.PAGE_COLORS[i % Palette.PAGE_COLORS.length];
                if ((v & 0x00FFFFFF) == (def & 0x00FFFFFF)) {
                    sp().edit().putInt("dg_tab_color_" + i,
                            0xFF000000 | Palette.randomPageColor()).apply();
                }
            }
            sp().edit().putBoolean("dg_rand_color_m10", true).apply();
        } catch (Throwable t) {
            // 迁移失败不影响启动
        }
    }

    public static void pageColor(int i, int color) {
        sp().edit().putInt("dg_tab_color_" + i, color | 0xFF000000).apply();
    }

    /**
     * 页项列表 (显式排布; 空 = 自动切片全部应用)。
     * 每项一行: "a:包名" 应用 / "s:包名/快捷方式id" 快捷方式 / "w:名称|网址" 网页。
     */
    public static String pageItems(int i) {
        return rs("dg_page_items_" + i, "");
    }

    public static void pageItems(int i, String v) {
        sp().edit().putString("dg_page_items_" + i, v == null ? "" : v).apply();
    }

    /** v53: 图标库源档 (0 = 谷歌 Material Symbols, 1 = 卢西德 Lucide) */
    public static int libSrc() {
        return ri("dg_lib_src", 0);
    }

    public static void libSrc(int v) {
        sp().edit().putInt("dg_lib_src", v < 0 || v > 1 ? 0 : v).apply();
    }

    /** 页项同步落盘 (添加后立即回读/刷新用; apply 内存即时, commit 确保磁盘) */
    public static void pageItemsCommit(int i, String v) {
        try {
            sp().edit().putString("dg_page_items_" + i, v == null ? "" : v).commit();
        } catch (Throwable t) {
            sp().edit().putString("dg_page_items_" + i, v == null ? "" : v).apply();
        }
    }

    /** 页位是否已有数据 (v34: 名/色/项任一落盘过; 减页再恢复不覆写旧页) */
    public static boolean pageHasData(int i) {
        try {
            return sp().contains("dg_page_items_" + i)
                    || sp().contains("dg_tab_color_" + i)
                    || sp().contains("dg_page_name_" + i);
        } catch (Throwable t) {
            return false;
        }
    }

    /** 页数据整槽左移 (v34 删除分页): dst <- src (含名/色/项与页主题覆写) */
    private static void copyPageData(int dst, int src) {
        sp().edit()
                .putString("dg_page_name_" + dst, rs("dg_page_name_" + src, null))
                .putInt("dg_tab_color_" + dst, ri("dg_tab_color_" + src, 0))
                .putString("dg_page_items_" + dst, rs("dg_page_items_" + src, ""))
                .putInt(pgtKey(dst, "mode"), ri(pgtKey(src, "mode"), -1))
                .putInt(pgtKey(dst, "rsrc"), ri(pgtKey(src, "rsrc"), -1))
                .putString(pgtKey(dst, "rhex"), rs(pgtKey(src, "rhex"), ""))
                .putInt(pgtKey(dst, "solid"), ri(pgtKey(src, "solid"), -1))
                .putString(pgtKey(dst, "img"), rs(pgtKey(src, "img"), ""))
                .putInt(pgtKey(dst, "ext"), ri(pgtKey(src, "ext"), -1))
                .apply();
    }

    /** 清空页位数据 (v34 删除分页后清末位槽) */
    public static void clearPageData(int i) {
        sp().edit()
                .remove("dg_page_name_" + i).remove("dg_tab_color_" + i)
                .remove("dg_page_items_" + i)
                .remove(pgtKey(i, "mode")).remove(pgtKey(i, "rsrc"))
                .remove(pgtKey(i, "rhex")).remove(pgtKey(i, "solid"))
                .remove(pgtKey(i, "img")).remove(pgtKey(i, "ext"))
                .apply();
    }

    /** 删除第 i 页 (v34): 该页及其后各页依次前移, 页数减一; 首页不可删 */
    public static boolean deletePage(int i) {
        int n = pageCount();
        if (i <= 0 || i >= n || n <= 1) {
            return false;
        }
        for (int k = i; k < n - 1; k++) {
            copyPageData(k, k + 1);
        }
        clearPageData(n - 1);
        pageCount(n - 1);
        if (curTab() > n - 2) {
            curTab(n - 2);
        }
        return true;
    }

    // ---------- 隐藏的应用 (从列表移除) ----------
    public static java.util.Set<String> hiddenApps() {
        return rset("dg_hidden_apps");
    }

    public static void hideApp(String flat) {
        java.util.Set<String> s = new java.util.LinkedHashSet<String>(hiddenApps());
        s.add(flat);
        sp().edit().putStringSet("dg_hidden_apps", s).apply();
    }

    /** 解除某应用的隐藏标记 (重新加入列表时调用) */
    public static void unhideApp(String flat) {
        try {
            java.util.Set<String> s = new java.util.LinkedHashSet<String>(hiddenApps());
            if (s.remove(flat)) {
                sp().edit().putStringSet("dg_hidden_apps", s).apply();
            }
        } catch (Throwable t) {
            // 不崩
        }
    }

    /** 置一次性迁移标记 (v32) */
    public static void setFlag(String k) {
        sp().edit().putBoolean(k, true).apply();
    }

    /** v76: 直写任意键 (备份恢复 字体序重映射 用; 与迁移器同权限) */
    public static void putStringDirect(String k, String v) {
        try {
            sp().edit().putString(k, v).apply();
        } catch (Throwable t) {
            // 不崩
        }
    }

    public static void unhideAll() {
        sp().edit().putStringSet("dg_hidden_apps", new java.util.LinkedHashSet<String>()).apply();
    }

    // ---------- 图标前景覆盖 ("v:svg" 描摹 / "t:字体索引" 文本 / "s:svg" 云端) ----------
    public static String foreground(String pkg) {
        return rs("dg_fg_" + pkg, "");
    }

    public static void foreground(String pkg, String v) {
        if (v == null || v.length() == 0) {
            sp().edit().remove("dg_fg_" + pkg).apply();
        } else {
            sp().edit().putString("dg_fg_" + pkg, v).apply();
        }
    }

    /** 前景墨色 (文本/创造/获取前景图标的前景色, 默认 #7FECAD) */
    public static final String FG_INK_DEFAULT = "#7FECAD";

    public static String fgInk() {
        return rs("dg_fg_ink", FG_INK_DEFAULT);
    }

    public static void fgInk(String hex) {
        sp().edit().putString("dg_fg_ink", hex == null || hex.length() == 0
                ? FG_INK_DEFAULT : hex).apply();
    }

    /** 前景墨色 ARGB (非法回落默认; v37 long 口径修不透明色被误判) */
    public static int fgInkColor() {
        long v = Palette.parseHexL(fgInk());
        return v != -1L ? (int) v : 0xFF7FECAD;
    }

    // ---------- 首启 / 音效 ----------
    public static boolean firstLaunchDone() {
        return rb("dg_first_done", false);
    }

    public static void firstLaunchDone(boolean v) {
        sp().edit().putBoolean("dg_first_done", v).apply();
    }

    /** v128: 说明属可视化视图 首启自动演示 已放完 (一次性标记; 本机
     *  状态不进备份档 —— 新装/升级后首次启动弹一次 操作演示窗) */
    public static boolean demoAutoDone() {
        return rb("dg_demo_done", false);
    }

    public static void demoAutoDone(boolean v) {
        sp().edit().putBoolean("dg_demo_done", v).apply();
    }

    public static boolean soundOn() {
        return rb("dg_sound", true);
    }

    public static void soundOn(boolean v) {
        sp().edit().putBoolean("dg_sound", v).apply();
    }

    // ---------- 引擎模式 (0=面板 1=轮盘) ----------
    // v113: 轮盘引擎按反馈整体移除 (设定面板引擎属一并删除) ——
    // 引擎模式恒为 0 (面板); 存档值保留但不再生效 (旧备份导入
    // engineMode=1 也不回落轮盘), 设定面板不再提供切换入口。
    public static int engineMode() {
        return 0;
    }

    public static void engineMode(int v) {
        sp().edit().putInt("dg_engine_mode", 0).apply();
    }

    /** 悬浮胶囊点开后再进面板 = 直接展开应用栏 (一次性标记) */
    public static boolean floatReopen() {
        return rb("dg_float_reopen", false);
    }

    public static void floatReopen(boolean v) {
        sp().edit().putBoolean("dg_float_reopen", v).apply();
    }

    // ---------- 版本戳 ----------
    public static int stampVer(Context c) {
        return ri("dg_stamp_ver", 0);
    }

    public static void stampVer(Context c, int v) {
        sp().edit().putInt("dg_stamp_ver", v).apply();
    }

    // ---------- 备份 / 恢复 (全部键值 JSON) ----------
    public static String exportJson() {
        android.content.SharedPreferences p = sp();
        java.util.TreeMap<String, ?> all = new java.util.TreeMap<String, Object>(p.getAll());
        StringBuilder sb = new StringBuilder("{");
        boolean first = true;
        for (java.util.Map.Entry<String, ?> e : all.entrySet()) {
            if (e.getKey().startsWith("dg_stamp_") || e.getKey().equals("dg_first_done")
                    // v128: 演示窗一次性标记 同 首启标记 —— 只存本机
                    || e.getKey().equals("dg_demo_done")
                    // v64: AI 服务已移除 —— 旧档 AI 键 (地址/密钥/模型)
                    // 不再进备份档 (只存本机, 不外泄)
                    || e.getKey().startsWith("dg_ai_")) {
                continue;
            }
            Object v = e.getValue();
            if (v == null) {
                continue;
            }
            if (!first) {
                sb.append(',');
            }
            first = false;
            sb.append('"').append(jsonEsc(e.getKey())).append("\":");
            if (v instanceof Boolean) {
                sb.append(v.toString());
            } else if (v instanceof Integer || v instanceof Long || v instanceof Float) {
                sb.append(v.toString());
            } else if (v instanceof java.util.Set) {
                sb.append('[');
                boolean f2 = true;
                for (Object o : (java.util.Set<?>) v) {
                    if (!f2) {
                        sb.append(',');
                    }
                    f2 = false;
                    sb.append('"').append(jsonEsc(String.valueOf(o))).append('"');
                }
                sb.append(']');
            } else {
                sb.append('"').append(jsonEsc(String.valueOf(v))).append('"');
            }
        }
        sb.append('}');
        return sb.toString();
    }

    /** 分引擎键清单 (v35: 与分引擎存取一一对应; 备份兼容处理用) */
    private static final String[] ENGINE_SCOPED_KEYS = {
            "dg_matrix_r", "dg_matrix_c",
            "dg_ratio_icon", "dg_ratio_name", "dg_ratio_page", "dg_fg_ratio",
            "dg_lum_home", "dg_lum_pagecolor", "dg_lum_page",
            "dg_decor", "dg_theme_mode", "dg_solid_theme", "dg_solid_image",
            "dg_right_src", "dg_right_hex", "dg_grad_ext",
            "dg_map_zoom", "dg_map_scale",
            "dg_icon_style", "dg_icon_style2", "dg_pattern"
    };

    /** 导入 JSON (容错: 单项失败跳过)。
     *  v38 页名合并规则: 备份中的 默认名 (页N) 不覆盖本地的 自拟页名 ——
     *  旧备份 (改名前/他机导出) 恢复后本地改名被默认名冲掉, 开启设定
     *  面板分页栏即表现为 "名称变回默认"; 备份中也是自拟名时照常覆盖。 */
    public static int importJson(String json) {
        int n = 0;
        boolean sawLegacy = false;
        boolean sawScoped = false;
        try {
            org.json.JSONObject o = new org.json.JSONObject(json);
            java.util.Iterator<String> it = o.keys();
            SharedPreferences.Editor ed = sp().edit();
            while (it.hasNext()) {
                String k = it.next();
                if (k.startsWith("dg_stamp_") || k.equals("dg_first_done")
                        || k.equals("dg_demo_done") || k.startsWith("__")) {
                    continue;
                }
                if (k.startsWith("dg_page_name_")) {
                    try {
                        String inc = String.valueOf(o.get(k));
                        String cur = rs(k, null);
                        if (isDefaultPageName(inc) && cur != null
                                && !isDefaultPageName(cur)) {
                            continue;                // 默认名不覆盖自拟名
                        }
                    } catch (Throwable t1) {
                        // 解析异常照常覆盖
                    }
                }
                if (k.endsWith("@p") || k.endsWith("@w")) {
                    sawScoped = true;
                } else {
                    for (String sk : ENGINE_SCOPED_KEYS) {
                        if (k.equals(sk)) {
                            sawLegacy = true;
                            break;
                        }
                    }
                }
                Object v = o.get(k);
                if (v instanceof Boolean) {
                    ed.putBoolean(k, (Boolean) v);
                } else if (v instanceof Number) {
                    double d = ((Number) v).doubleValue();
                    if (d == Math.floor(d)) {
                        ed.putInt(k, (int) d);
                    } else {
                        ed.putFloat(k, (float) d);
                    }
                } else if (v instanceof org.json.JSONArray) {
                    java.util.LinkedHashSet<String> set = new java.util.LinkedHashSet<String>();
                    org.json.JSONArray a = (org.json.JSONArray) v;
                    for (int i = 0; i < a.length(); i++) {
                        set.add(a.getString(i));
                    }
                    ed.putStringSet(k, set);
                } else {
                    ed.putString(k, String.valueOf(v));
                }
                n++;
            }
            // v35 备份兼容: 导入的是 v34 及之前的旧档 (含全局属键但无
            // 分引擎槽键) 时, 清掉本机已播种的分引擎槽, 两引擎重新从
            // 导入的旧全局值播种 —— 恢复备份后属行设定不再停留在本机旧值
            if (sawLegacy && !sawScoped) {
                SharedPreferences.Editor ed2 = sp().edit();
                for (String sk : ENGINE_SCOPED_KEYS) {
                    ed2.remove(sk + "@p").remove(sk + "@w");
                }
                ed2.apply();
            }
            ed.commit();
        } catch (Throwable t) {
            // 不崩
        }
        return n;
    }

    private static String jsonEsc(String s) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            if (ch == '"' || ch == '\\') {
                sb.append('\\').append(ch);
            } else if (ch == '\n') {
                sb.append("\\n");
            } else if (ch < 0x20) {
                sb.append(' ');
            } else {
                sb.append(ch);
            }
        }
        return sb.toString();
    }

    // ---------- 网址描述翻译目标语言 (v72 翻译属) ----------
    /** 0 中文 / 1 日文 / 2 英文 —— 网址描述抓取后译入的目标语言
     *  (已有描述不重译; 轮盘刻名/界面文字不受此项影响) */
    public static int descLang() {
        return clamp(ri("dg_desc_lang", 0), 0, 2);
    }

    public static void descLang(int v) {
        pi("dg_desc_lang", clamp(v, 0, 2));
    }

    // ---------- 类型安全读取 (旧档/导入值类型不符时不崩, 能转则转) ----------

    public static int ri(String k, int def) {
        try {
            return sp().getInt(k, def);
        } catch (Throwable t) {
            try {
                Object v = sp().getAll().get(k);
                if (v instanceof String) {
                    return Integer.parseInt(((String) v).trim());
                }
                if (v instanceof Number) {
                    return ((Number) v).intValue();
                }
            } catch (Throwable t2) {
                // 回落默认
            }
            return def;
        }
    }

    /** 迁移标记读取 (v32 公开: AppRepo 一次性迁移用) */
    public static boolean rb(String k, boolean def) {
        try {
            return sp().getBoolean(k, def);
        } catch (Throwable t) {
            try {
                Object v = sp().getAll().get(k);
                if (v instanceof String) {
                    String x = ((String) v).trim();
                    return "true".equals(x) || "1".equals(x);
                }
                if (v instanceof Number) {
                    return ((Number) v).intValue() != 0;
                }
            } catch (Throwable t2) {
                // 回落默认
            }
            return def;
        }
    }

    private static String rs(String k, String def) {
        try {
            String v = sp().getString(k, def);
            return v == null ? def : v;
        } catch (Throwable t) {
            try {
                Object v = sp().getAll().get(k);
                if (v instanceof java.util.Set) {
                    // 旧档以 Set 存页项: 转为换行串并回写
                    StringBuilder sb = new StringBuilder();
                    for (Object o : (java.util.Set<?>) v) {
                        if (sb.length() > 0) {
                            sb.append('\n');
                        }
                        sb.append(String.valueOf(o));
                    }
                    sp().edit().putString(k, sb.toString()).apply();
                    return sb.toString();
                }
                if (v != null) {
                    return String.valueOf(v);
                }
            } catch (Throwable t2) {
                // 回落默认
            }
            return def;
        }
    }

    private static java.util.Set<String> rset(String k) {
        try {
            java.util.Set<String> v = sp().getStringSet(k, null);
            if (v != null) {
                return v;
            }
        } catch (Throwable t) {
            try {
                Object v = sp().getAll().get(k);
                if (v instanceof String) {
                    java.util.Set<String> out = new java.util.LinkedHashSet<String>();
                    for (String ln : ((String) v).split("\n")) {
                        if (ln.trim().length() > 0) {
                            out.add(ln.trim());
                        }
                    }
                    sp().edit().putStringSet(k, out).apply();
                    return out;
                }
            } catch (Throwable t2) {
                // 回落空集
            }
        }
        return new java.util.LinkedHashSet<String>();
    }

    // ---------- 页项名称覆盖 (弹窗 修改名称) ----------
    /** 页项显示名覆盖 (键 = 原项键; 空 = 用默认名) */
    public static String itemLabel(String key) {
        return rs("dg_item_label_" + key, "");
    }

    /** 是否存在显式名称覆盖 (v25: 空串也是覆盖 —— 名称支持空文本显示) */
    public static boolean hasItemLabel(String key) {
        try {
            return sp().contains("dg_item_label_" + key);
        } catch (Throwable t) {
            return false;
        }
    }

    /** null = 移除覆盖 (恢复默认名); 空串 = 显式空名 (只显图标) */
    public static void setItemLabel(String key, String label) {
        if (label == null) {
            sp().edit().remove("dg_item_label_" + key).apply();
        } else {
            sp().edit().putString("dg_item_label_" + key, label.trim()).apply();
        }
    }

    // ---------- 页项网站描述 (v39: 网址/浏览器书签的网站描述, 显示在名称下) ----------
    /** 页项网站描述 (键 = 项键; 空 = 无描述) */
    public static String itemDesc(String key) {
        return rs("dg_item_desc_" + key, "");
    }

    /** 是否存在网站描述 */
    public static boolean hasItemDesc(String key) {
        try {
            return sp().contains("dg_item_desc_" + key);
        } catch (Throwable t) {
            return false;
        }
    }

    /** null = 移除描述 */
    public static void setItemDesc(String key, String desc) {
        if (desc == null) {
            sp().edit().remove("dg_item_desc_" + key).apply();
        } else {
            sp().edit().putString("dg_item_desc_" + key, desc.trim()).apply();
        }
    }

    /** v39 旧版网址/书签项的描述补抓是否已跑过 (一次性, 每台机一次) */
    public static boolean webDescScanDone() {
        return rb("dg_web_desc_scan_v39", false);
    }

    /** v39 置描述补抓完成标志 */
    public static void setWebDescScanDone() {
        setFlag("dg_web_desc_scan_v39");
    }

    // ---------- 工具 ----------
    private static int clamp(int v, int lo, int hi) {
        return v < lo ? lo : (v > hi ? hi : v);
    }

    /** 滑杆圆点位 (20 点 = 19 段) 对应的规范百分数; 存值吸附到这些点位,
     *  保证重开面板时滑块中心恒正对圆点圆心 (旧 5 步进档值读时自动归点) */
    public static final int[] DOT_PCT = {
            0, 5, 11, 16, 21, 26, 32, 37, 42, 47,
            53, 58, 63, 68, 74, 79, 84, 89, 95, 100
    };

    private static int snap(int v) {
        v = clamp(v, 0, 100);
        int best = 0;
        int bd = Integer.MAX_VALUE;
        for (int i = 0; i < DOT_PCT.length; i++) {
            int d = Math.abs(v - DOT_PCT[i]);
            if (d < bd) {
                bd = d;
                best = i;
            }
        }
        return DOT_PCT[best];
    }
}
