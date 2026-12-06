package com.xianchuang;

import android.content.Context;
import android.content.Intent;
import android.content.pm.LauncherApps;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.pm.ShortcutInfo;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.os.Build;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 轻应用仓库 + 页项模型 (舷窗 v11):
 * - 页项 (显式排布, 每行一项): "a:包名" 应用 / "s:包名/快捷方式id" 快捷方式 /
 *   "w:名称|网址" 网页; 页项为空 = 全部应用按容量自动切片 (兼容初始状态);
 * - 快捷方式: LauncherApps 全量查询 (需为默认桌面; 失败列表为空);
 * - 前景覆盖: v 描摹 SVG / s 云端 SVG / t 文本字体 -> 形状蒙形上的矢量前景;
 * - 图标蒙形: 圆月 / 方圆 / 月门 / 枕风 / 破空。
 */
public final class AppRepo {

    public static final int KIND_APP = 0;
    public static final int KIND_SHORTCUT = 1;
    public static final int KIND_WEB = 2;
    /** 创建协议快捷方式 (系统 "应用程序快捷方式" 选择器返回的 意图+名+图标) */
    public static final int KIND_INTENT = 3;

    /** 页项 */
    public static final class Item {
        public final int kind;
        public final String key;
        public final String pkg;
        public final String shortId;
        public final String label;
        public final String url;
        public final Intent launch;
        public final App app;

        Item(int kind, String key, String pkg, String sid, String label,
             String url, Intent launch, App app) {
            this.kind = kind;
            this.key = key;
            this.pkg = pkg;
            this.shortId = sid;
            this.label = label;
            this.url = url;
            this.launch = launch;
            this.app = app;
        }

        public String flat() {
            return key;
        }
    }

    public static final class App {
        public final String pkg;
        public final String label;
        public final Drawable icon;
        public final Intent launch;
        private int domColor = 0;

        App(String pkg, String label, Drawable icon, Intent launch) {
            this.pkg = pkg;
            this.label = label;
            this.icon = icon;
            this.launch = launch;
        }

        public String flat() {
            return "a:" + pkg;
        }

        /** 图标主色 (惰性) */
        public int dominant(Context c) {
            if (domColor == 0) {
                domColor = dominantOf(c, icon);
            }
            return domColor;
        }
    }

    private static List<App> all;
    private static HashMap<String, App> byPkg;

    /** 已装应用 (label 排序, 隐藏表过滤, 不含本包); 双路读取容错 */
    public static synchronized List<App> apps(Context c) {
        // v32 一次性迁移: 旧版 "移除 = 全局隐藏" 已废弃 —— 清空隐藏表,
        // 全部应用重新可选 (修 "全部移除后 添加窗口无应用可选")
        if (!Prefs.rb("dg_hidden_m32", false)) {
            try {
                Prefs.unhideAll();
            } catch (Throwable t0) {
                // 不崩
            }
            Prefs.setFlag("dg_hidden_m32");
        }
        List<App> cached = all;
        if (cached != null) {
            return cached;
        }
        List<App> out = new ArrayList<App>();
        HashMap<String, App> map = new HashMap<String, App>();
        try {
            PackageManager pm = c.getPackageManager();
            Set<String> hidden = Prefs.hiddenApps();
            // 路一: LAUNCHER 意图查询
            try {
                Intent main = new Intent(Intent.ACTION_MAIN);
                main.addCategory(Intent.CATEGORY_LAUNCHER);
                List<ResolveInfo> ris = pm.queryIntentActivities(main, 0);
                for (ResolveInfo ri : ris) {
                    addApp(out, map, pm, ri, hidden);
                }
            } catch (Throwable t1) {
                // 路一失败走路二
            }
            if (out.isEmpty()) {
                // 路二: 全量已装应用 -> 取启动意图 (某些系统查询受限时兑底)
                try {
                    List<android.content.pm.ApplicationInfo> ais =
                            pm.getInstalledApplications(0);
                    for (android.content.pm.ApplicationInfo ai : ais) {
                        if (ai == null) {
                            continue;
                        }
                        Intent li = pm.getLaunchIntentForPackage(ai.packageName);
                        if (li == null) {
                            continue;
                        }
                        String label;
                        try {
                            label = String.valueOf(pm.getApplicationLabel(ai));
                        } catch (Throwable t2) {
                            label = ai.packageName;
                        }
                        Drawable ic = null;
                        try {
                            ic = pm.getApplicationIcon(ai.packageName);
                        } catch (Throwable t3) {
                            ic = null;
                        }
                        if (!map.containsKey(ai.packageName)
                                && !"com.xianchuang".equals(ai.packageName)
                                && !hidden.contains(ai.packageName)) {
                            App a = new App(ai.packageName, label, ic, li);
                            out.add(a);
                            map.put(ai.packageName, a);
                        }
                    }
                } catch (Throwable t4) {
                    // 保底空列表
                }
            }
            Collections.sort(out, new Comparator<App>() {
                @Override
                public int compare(App a, App b) {
                    return a.label.compareToIgnoreCase(b.label);
                }
            });
        } catch (Throwable t) {
            // 权限/环境异常: 保底空列表 (不缓存空表, 下次重查)
        }
        if (!out.isEmpty()) {
            all = out;
            byPkg = map;
        }
        return out;
    }

    /** 单条查询结果入表 (去重/隐藏过滤/缺意图跳过) */
    private static void addApp(List<App> out, HashMap<String, App> map,
                               PackageManager pm, ResolveInfo ri, Set<String> hidden) {
        try {
            if (ri == null || ri.activityInfo == null) {
                return;
            }
            String pkg = ri.activityInfo.packageName;
            if (pkg == null || "com.xianchuang".equals(pkg) || hidden.contains(pkg)
                    || map.containsKey(pkg)) {
                return;
            }
            String label;
            try {
                label = String.valueOf(ri.loadLabel(pm));
            } catch (Throwable t) {
                label = pkg;
            }
            Drawable ic;
            try {
                ic = ri.loadIcon(pm);
            } catch (Throwable t) {
                ic = null;
            }
            Intent launch = pm.getLaunchIntentForPackage(pkg);
            if (launch == null) {
                return;
            }
            App a = new App(pkg, label, ic, launch);
            out.add(a);
            map.put(pkg, a);
        } catch (Throwable t) {
            // 单条失败不影响其余
        }
    }

    public static synchronized void invalidate() {
        all = null;
        byPkg = null;
        shortRefsCache = null;
        shortRefsQueried = false;
        synchronized (ICON_CACHE) {
            ICON_CACHE.clear();
        }
        StyleKit.purge();
    }

    /**
     * 仅清图标渲染缓存 (v43): 不动应用/快捷方式索引 (免重查 PackageManager),
     * 供页签切换后强制图标全量重绘 —— 修 "切到 繁项页 应用列表图标消失"
     * (重建网格仍复用旧渲染缓存时, 受污染的绘制态会把图标画空)。
     */
    public static synchronized void invalidateIcons() {
        synchronized (ICON_CACHE) {
            ICON_CACHE.clear();
        }
        StyleKit.purge();
    }

    // ================= 预设手机应用 (首启默认 2行x4列) =================

    /** 常用手机应用包名候选 (电话/信息/相机/浏览器/时钟/日历/相册/设置) */
    private static final String[][] PRESET_PKGS = {
            {"com.android.dialer", "com.google.android.dialer",
                    "com.samsung.android.dialer", "com.android.contacts",
                    "com.sec.android.app.dialertab", "com.oneplus.contacts",
                    "com.oplus.contacts", "com.miui.dialer"},
            {"com.google.android.apps.messaging", "com.android.mms",
                    "com.samsung.android.messaging", "com.android.messaging",
                    "com.oneplus.mms", "com.oplus.mms", "com.miui.sms"},
            {"com.android.camera2", "com.android.camera",
                    "com.huawei.camera", "com.sec.android.app.camera",
                    "com.oplus.camera", "com.oneplus.camera", "com.miui.camera",
                    "com.motorola.camera2", "com.android.camera2.debug"},
            {"com.android.browser", "com.android.chrome",
                    "com.heytap.browser", "com.sec.android.app.sbrowser",
                    "com.mi.globalbrowser", "com.android.browser"},
            {"com.android.deskclock", "com.google.android.deskclock",
                    "com.sec.android.app.clockpackage", "com.oplus.alarm",
                    "com.oneplus.deskclock", "com.miui.clock"},
            {"com.android.calendar", "com.google.android.calendar",
                    "com.samsung.android.calendar", "com.oplus.calendar",
                    "com.oneplus.calendar", "com.miui.calendar"},
            {"com.google.android.apps.photos", "com.android.gallery3d",
                    "com.sec.android.gallery3d", "com.oplus.gallery",
                    "com.oneplus.gallery", "com.miui.gallery",
                    "com.dianxinos.gallery", "com.alensw.PicFolder"},
            {"com.android.settings", "com.miui.securitycenter"},
    };

    /** 包名候选命中不了时的名称关键字兑底 */
    private static final String[][] PRESET_LABELS = {
            {"电话", "拨号"},
            {"信息", "短信", "消息"},
            {"相机", "相机", "摄像"},
            {"浏览器"},
            {"时钟", "闹钟"},
            {"日历"},
            {"相册", "图库", "照片"},
            {"设置", "设定"},
    };

    /**
     * 首启预设 (像旧版一样默认预置 8 枚手机应用, 2行x4列显示):
     * 一次性写入第 1 页显式页项; 命中不到的槽位从字母序应用兑底补齐。
     */
    public static synchronized void ensurePreset(Context c) {
        try {
            if (Prefs.firstLaunchDone() || Prefs.pageItems(0).trim().length() > 0) {
                return;
            }
            List<App> src = apps(c);
            if (src.isEmpty()) {
                return;
            }
            HashMap<String, App> byP = new HashMap<String, App>();
            for (App a : src) {
                byP.put(a.pkg, a);
            }
            ArrayList<String> keys = new ArrayList<String>();
            for (int slot = 0; slot < PRESET_PKGS.length; slot++) {
                App hit = null;
                for (String p : PRESET_PKGS[slot]) {
                    hit = byP.get(p);
                    if (hit != null) {
                        break;
                    }
                }
                if (hit == null) {
                    for (App a : src) {
                        for (String kw : PRESET_LABELS[slot]) {
                            if (a.label != null && a.label.contains(kw)) {
                                hit = a;
                                break;
                            }
                        }
                        if (hit != null) {
                            break;
                        }
                    }
                }
                if (hit != null && !keys.contains("a:" + hit.pkg)) {
                    keys.add("a:" + hit.pkg);
                }
            }
            // 兑底补齐 8 槽 (字母序, 去重)
            for (App a : src) {
                if (keys.size() >= 8) {
                    break;
                }
                String k = "a:" + a.pkg;
                if (!keys.contains(k)) {
                    keys.add(k);
                }
            }
            if (keys.isEmpty()) {
                return;
            }
            StringBuilder sb = new StringBuilder();
            for (String k : keys) {
                if (sb.length() > 0) {
                    sb.append('\n');
                }
                sb.append(k);
            }
            Prefs.pageItems(0, sb.toString());
        } catch (Throwable t) {
            // 预设失败不影响启动
        }
    }

    // ================= 快捷方式 (双路: LauncherApps + 清单静态回退) =================

    /**
     * 快捷方式引用: 双路归一模型。
     * - LauncherApps 路 (默认桌面时可用): 全量 manifest/dynamic/pinned,
     *   nativeRef = ShortcutInfo (图标/启动走系统 API);
     * - 清单解析路 (无需默认桌面): 解析各应用 meta-data "android.app.shortcuts"
     *   资源 XML (<shortcut> 静态项), label/icon 从其资源读取, launch =
     *   Intent.parseUri 直启意图。
     */
    public static final class ShortRef {
        public final String pkg;
        public final String sid;
        public final String label;
        public final Intent launch;          // 可直启 (清单路), 可 null
        public final Object nativeRef;       // ShortcutInfo (LauncherApps 路), 可 null
        final android.content.res.Resources res;   // 清单路图标资源
        final int iconRes;
        private Drawable iconCache;

        ShortRef(String pkg, String sid, String label, Intent launch,
                 Object nativeRef, android.content.res.Resources res, int iconRes) {
            this.pkg = pkg;
            this.sid = sid;
            this.label = label;
            this.launch = launch;
            this.nativeRef = nativeRef;
            this.res = res;
            this.iconRes = iconRes;
        }

        public String key() {
            return pkg + "/" + sid;
        }
    }

    private static ArrayList<ShortRef> shortRefsCache;
    private static boolean shortRefsQueried;

    /** 全部快捷方式 (LauncherApps 路 + 清单静态路 合并, 同键去重) */
    public static synchronized List<ShortRef> shortRefs(Context c) {
        if (shortRefsQueried && shortRefsCache != null) {
            return shortRefsCache;
        }
        ArrayList<ShortRef> out = new ArrayList<ShortRef>();
        HashMap<String, ShortRef> seen = new HashMap<String, ShortRef>();
        // 路一: LauncherApps (需默认桌面; 失败静默)
        if (Build.VERSION.SDK_INT >= 25) {
            try {
                LauncherApps la = (LauncherApps) c.getSystemService(
                        Context.LAUNCHER_APPS_SERVICE);
                LauncherApps.ShortcutQuery q = new LauncherApps.ShortcutQuery();
                q.setQueryFlags(LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST
                        | LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC
                        | LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED);
                List<ShortcutInfo> list = la.getShortcuts(q,
                        android.os.Process.myUserHandle());
                if (list != null) {
                    for (ShortcutInfo si : list) {
                        if (si == null || si.getPackage() == null
                                || si.getId() == null || si.getActivity() == null) {
                            continue;
                        }
                        String label = si.getShortLabel() != null
                                ? String.valueOf(si.getShortLabel()) : si.getId();
                        ShortRef r = new ShortRef(si.getPackage(), si.getId(), label,
                                null, si, null, 0);
                        seen.put(r.key(), r);
                        out.add(r);
                    }
                }
            } catch (Throwable t) {
                // 非默认桌面 / 系统限制: 走清单回退
            }
        }
        // 路二: 清单静态快捷方式解析 (无需默认桌面)
        try {
            PackageManager pm = c.getPackageManager();
            for (App a : apps(c)) {
                try {
                    android.content.pm.ApplicationInfo ai = pm.getApplicationInfo(
                            a.pkg, PackageManager.GET_META_DATA);
                    if (ai == null || ai.metaData == null) {
                        continue;
                    }
                    Object o = ai.metaData.get("android.app.shortcuts");
                    if (!(o instanceof Integer)) {
                        continue;
                    }
                    android.content.res.Resources res = pm.getResourcesForApplication(ai);
                    parseManifestShortcuts(c, a.pkg, res, (Integer) o, seen, out);
                } catch (Throwable t2) {
                    // 单应用失败不影响其余
                }
            }
        } catch (Throwable t) {
            // 保底
        }
        shortRefsCache = out;
        shortRefsQueried = true;
        return out;
    }

        /**
     * 现代静态快捷方式: <shortcut><intent android:action=".." android:targetPackage=".."
     * android:targetClass=".."><extra android:name=".." android:value=".."/></intent></shortcut>
     * 解析到子 <intent> 结束为止 (首个 intent 为主意图)。
     */
    private static Intent readShortcutIntent(org.xmlpull.v1.XmlPullParser xp,
                                             String sid) {
        try {
            int depth0 = xp.getDepth();
            int ev = xp.getEventType();
            Intent main = null;
            while (ev != org.xmlpull.v1.XmlPullParser.END_DOCUMENT) {
                if (ev == org.xmlpull.v1.XmlPullParser.END_TAG
                        && "shortcut".equals(xp.getName())
                        && xp.getDepth() == depth0) {
                    break;
                }
                if (ev == org.xmlpull.v1.XmlPullParser.START_TAG
                        && "intent".equals(xp.getName())) {
                    String action = xp.getAttributeValue(
                            "http://schemas.android.com/apk/res/android", "action");
                    String tp = xp.getAttributeValue(
                            "http://schemas.android.com/apk/res/android", "targetPackage");
                    String tc = xp.getAttributeValue(
                            "http://schemas.android.com/apk/res/android", "targetClass");
                    Intent i = new Intent(action == null ? Intent.ACTION_MAIN : action);
                    if (tp != null && tc != null) {
                        i.setClassName(tp, tc);
                    } else if (tp != null) {
                        i.setPackage(tp);
                    }
                    // extras: <extra android:name android:value/>
                    int d1 = xp.getDepth();
                    while (true) {
                        int e2 = xp.next();
                        if (e2 == org.xmlpull.v1.XmlPullParser.END_TAG
                                && "intent".equals(xp.getName()) && xp.getDepth() == d1) {
                            break;
                        }
                        if (e2 == org.xmlpull.v1.XmlPullParser.END_DOCUMENT) {
                            break;
                        }
                        if (e2 == org.xmlpull.v1.XmlPullParser.START_TAG
                                && "extra".equals(xp.getName())) {
                            String nm = xp.getAttributeValue(
                                    "http://schemas.android.com/apk/res/android", "name");
                            String vl = xp.getAttributeValue(
                                    "http://schemas.android.com/apk/res/android", "value");
                            if (nm != null && vl != null) {
                                i.putExtra(nm, vl);
                            }
                        }
                    }
                    i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    if (main == null) {
                        main = i;
                    }
                    ev = xp.getEventType();
                    continue;
                }
                ev = xp.next();
            }
            return main;
        } catch (Throwable t) {
            return null;
        }
    }

    /** 解析某应用清单 shortcuts 资源 XML (静态项) */
    private static void parseManifestShortcuts(Context c, String pkg,
                                               android.content.res.Resources res,
                                               int xmlRes,
                                               HashMap<String, ShortRef> seen,
                                               List<ShortRef> out) {
        try {
            android.content.res.XmlResourceParser xp = res.getXml(xmlRes);
            int ev = xp.getEventType();
            while (ev != org.xmlpull.v1.XmlPullParser.END_DOCUMENT) {
                if (ev == org.xmlpull.v1.XmlPullParser.START_TAG
                        && "shortcut".equals(xp.getName())) {
                    try {
                        String sid = xp.getAttributeValue(
                                "http://schemas.android.com/apk/res/android", "shortcutId");
                        if (sid == null || sid.length() == 0) {
                            sid = xp.getAttributeValue(null, "shortcutId");
                        }
                        if (sid != null && sid.length() > 0) {
                            String key = pkg + "/" + sid;
                            if (!seen.containsKey(key)) {
                                int iconRes = xp.getAttributeResourceValue(
                                        "http://schemas.android.com/apk/res/android", "icon", 0);
                                int labelRes = xp.getAttributeResourceValue(
                                        "http://schemas.android.com/apk/res/android",
                                        "shortcutShortLabel", 0);
                                String label = null;
                                if (labelRes != 0) {
                                    try {
                                        label = res.getString(labelRes);
                                    } catch (Throwable t3) {
                                        label = null;
                                    }
                                }
                                if (label == null) {
                                    label = xp.getAttributeValue(
                                            "http://schemas.android.com/apk/res/android",
                                            "shortcutShortLabel");
                                }
                                if (label == null || label.length() == 0) {
                                    label = sid;
                                }
                                Intent launch = readShortcutIntent(xp, sid);
                                if (launch == null) {
                                    String intentUri = xp.getAttributeValue(
                                            "http://schemas.android.com/apk/res/android", "intent");
                                    if (intentUri != null && intentUri.length() > 0) {
                                        try {
                                            launch = Intent.parseUri(intentUri, 0);
                                            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                                        } catch (Throwable t4) {
                                            launch = null;
                                        }
                                    }
                                }
                                ShortRef r = new ShortRef(pkg, sid, label, launch,
                                        null, res, iconRes);
                                seen.put(key, r);
                                out.add(r);
                            }
                        }
                    } catch (Throwable t5) {
                        // 单项失败跳过
                    }
                }
                ev = xp.next();
            }
            xp.close();
        } catch (Throwable t) {
            // 解析失败静默
        }
    }

    /** 快捷方式是否可读 (至少一路有结果) */
    public static boolean shortcutsAvailable(Context c) {
        return !shortRefs(c).isEmpty();
    }

    public static ShortRef findRef(String pkg, String sid) {
        List<ShortRef> list = shortRefsCache;
        if (list == null) {
            return null;
        }
        String key = pkg + "/" + sid;
        for (ShortRef r : list) {
            if (r.key().equals(key)) {
                return r;
            }
        }
        return null;
    }

    /** 快捷方式图标 (LauncherApps 路走系统 API, 清单路读其资源; 惰性) */
    public static Drawable shortcutRefIcon(Context c, ShortRef r) {
        try {
            if (r.iconCache != null) {
                return r.iconCache;
            }
            Drawable d = null;
            if (r.nativeRef instanceof ShortcutInfo) {
                LauncherApps la = (LauncherApps) c.getSystemService(
                        Context.LAUNCHER_APPS_SERVICE);
                d = la.getShortcutIconDrawable((ShortcutInfo) r.nativeRef,
                        c.getResources().getDisplayMetrics().densityDpi);
            } else if (r.res != null && r.iconRes != 0) {
                try {
                    d = r.res.getDrawableForDensity(r.iconRes,
                            c.getResources().getDisplayMetrics().densityDpi);
                } catch (Throwable t2) {
                    d = r.res.getDrawable(r.iconRes);
                }
            }
            r.iconCache = d;
            return d;
        } catch (Throwable t) {
            return null;
        }
    }

    /** 快捷方式名 (键查表, 未命中回落 id) */
    public static String shortcutLabel(Context c, String pkg, String sid) {
        ShortRef r = findRef(pkg, sid);
        if (r != null && r.label != null && r.label.length() > 0) {
            return r.label;
        }
        return sid;
    }

    /** 启动一个页项 (引擎轮盘点按方块用; 应用/快捷方式/网页/意图) */
    public static void launchItem(Context c, Item it) {
        try {
            if (it == null) {
                               return;
            }
            if (it.kind == KIND_WEB) {
                Intent i = new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(it.url));
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                c.startActivity(i);
                return;
            }
            if (it.kind == KIND_SHORTCUT) {
                startShortcut(c, it.pkg, it.shortId);
                return;
            }
            if (it.kind == KIND_INTENT) {
                if (it.launch != null) {
                    Intent i = new Intent(it.launch);
                    i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    c.startActivity(i);
                }
                return;
            }
            if (it.launch != null) {
                it.launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                c.startActivity(it.launch);
            }
        } catch (Throwable t) {
            // 启动失败不崩
        }
    }

    /** 启动快捷方式 (LauncherApps 失败 = 清单路直启 = 启动其应用 兕底) */
    public static boolean startShortcut(Context c, String pkg, String sid) {
        try {
            LauncherApps la = (LauncherApps) c.getSystemService(
                    Context.LAUNCHER_APPS_SERVICE);
            la.startShortcut(pkg, sid, null, null, android.os.Process.myUserHandle());
            return true;
        } catch (Throwable t) {
            ShortRef r = findRef(pkg, sid);
            if (r != null && r.launch != null) {
                try {
                    Intent i = new Intent(r.launch);
                    i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    c.startActivity(i);
                    return true;
                } catch (Throwable t2) {
                    // 兕底启动应用
                }
            }
            Intent i = c.getPackageManager().getLaunchIntentForPackage(pkg);
            if (i != null) {
                try {
                    i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    c.startActivity(i);
                    return true;
                } catch (Throwable t2) {
                    return false;
                }
            }
        }
        return false;
    }

    // ================= 页项 =================

    /** 最近一次页项解析异常 (诊断用, 空串 = 正常) */
    public static volatile String lastItemsError = "";

    /** 第 page 页的项 (显式页项全量可滚动; 无显式 = 自动切片行x列); 全程容错 */
    public static List<Item> pageItems(Context c, int page, int rows, int cols) {
        List<Item> out = new ArrayList<Item>();
        try {
            lastItemsError = "";
            String spec = Prefs.pageItems(page);
            if (spec.trim().length() == 0) {
                int cap = Math.max(1, rows * cols);
                List<App> src = apps(c);
                Set<String> hiddenAuto = Prefs.hiddenApps();
                int taken = 0;
                for (int i = 0; i < src.size() && taken < (page + 1) * cap; i++) {
                    App a = src.get(i);
                    if (hiddenAuto.contains(a.pkg)) {
                        continue;
                    }
                    if (taken >= page * cap) {
                        out.add(fromApp(a));
                    }
                    taken++;
                }
                return out;
            }
            String[] lines = spec.split("\n");
            for (String ln : lines) {
                ln = ln.trim();
                if (ln.length() == 0) {
                    continue;
                }
                Item it = resolve(c, ln);
                if (it == null) {
                    continue;
                }
                // 显式页项恒显示: 隐藏表只作用于自动切片, 不再把已加入的项藏掉
                out.add(it);
            }
            try {
                android.util.Log.i("Xianchuang", "pageItems page=" + page
                        + " spec=" + spec.length() + " items=" + out.size());
            } catch (Throwable t) {
                // 不崩
            }
        } catch (Throwable t) {
            lastItemsError = String.valueOf(t);
        }
        return out;
    }

    /** 当前页显式页项键数 (诊断) */
    public static int specLineCount(int page) {
        try {
            String s = Prefs.pageItems(page).trim();
            return s.length() == 0 ? 0 : s.split("\n").length;
        } catch (Throwable t) {
            return -1;
        }
    }

    /** 当前页显式页项键 (无显式 = 自动切片键), 供增删 */
    public static ArrayList<String> keysOfPage(Context c, int page, int rows, int cols) {
        ArrayList<String> out = new ArrayList<String>();
        for (Item it : pageItems(c, page, rows, cols)) {
            out.add(it.key);
        }
        return out;
    }

    /**
     * 向第 page 页追加一项 (v12 加强): 只对显式页项键去重 —— 空页 (自动切片页)
     * 一律直接落项物化为显式页项, 不再与自动切片键比对 (消除"已在列表中"误报);
     * 写入后回读校验, 失败原地重写一次。返回是否真正加入。
     */
    public static synchronized boolean addItem(Context c, int page, String key,
                                               int rows, int cols) {
        if (key == null || key.trim().length() == 0) {
            return false;
        }
        key = key.trim();
        try {
            // 加入应用时解除其隐藏标记 (此前从自动切片移除会全局隐藏, 再加入必须解禁)
            if (key.startsWith("a:") && key.length() > 2) {
                Prefs.unhideApp(key.substring(2));
            }
            String spec = "";
            try {
                spec = Prefs.pageItems(page);
            } catch (Throwable t) {
                spec = "";
            }
            ArrayList<String> keys = new ArrayList<String>();
            if (spec != null && spec.trim().length() > 0) {
                for (String ln : spec.split("\\n")) {
                    String t = ln.trim();
                    if (t.length() > 0) {
                        keys.add(t);
                    }
                }
                if (keys.contains(key)) {
                    return false;                       // 显式键真重复
                }
            } else {
                // v21: 自动切片页 (空 spec) 加项时, 先把当前切片已显示的项
                // 物化进 spec, 再追加新项 —— 否则新 spec 只含新项, 原有
                // 自动项全部消失 (第 9 个快捷方式 "不显示" 的根因)。
                try {
                    List<Item> auto = pageItems(c, page, rows, cols);
                    for (Item it : auto) {
                        String k = it.flat();
                        if (k != null && k.trim().length() > 0
                                && !keys.contains(k)) {
                            keys.add(k.trim());
                        }
                    }
                } catch (Throwable tAuto) {
                    // 物化失败不阻断追加
                }
                if (keys.contains(key)) {
                    return false;
                }
            }
            keys.add(key);
            String out = join(keys);
            Prefs.pageItemsCommit(page, out);
            try {
                android.util.Log.i("Xianchuang", "addItem page=" + page
                        + " key=" + key + " total=" + keys.size());
            } catch (Throwable t) {
                // 不崩
            }
            // 回读校验: 未落盘则原地重写一次 (加强力度)
            String back = "";
            try {
                back = Prefs.pageItems(page);
            } catch (Throwable t2) {
                back = "";
            }
            if (back == null || !back.contains(key)) {
                Prefs.pageItemsCommit(page, out);
            }
            // v46: 加项不再触发容量外溢 (旧版把页尾项挤到后续页/自动新建页9,
            // 导入旧备份后在页1加应用会减少初始应用); 页项超出视口时由
            // 应用列表内建滚动到达, 行列变化仍由 resliceOverflow 守恒
            return true;
        } catch (Throwable t) {
            try {
                String now = Prefs.pageItems(page);
                String fix = (now == null || now.trim().length() == 0)
                        ? key : now.trim() + "\n" + key;
                Prefs.pageItemsCommit(page, fix);
                return true;
            } catch (Throwable t2) {
                return false;
            }
        }
    }

    /** 显式页项键列表 (空行剔除) */
    private static ArrayList<String> splitKeys(String spec) {
        ArrayList<String> keys = new ArrayList<String>();
        if (spec != null) {
            for (String ln : spec.split("\\n")) {
                String t = ln.trim();
                if (t.length() > 0) {
                    keys.add(t);
                }
            }
        }
        return keys;
    }

    /**
     * 页容量守恒 (v41): 自 fromPage 起, 显式页项数 > 行x列 容量时, 页尾项
     * 依次流向后续「有空位」的页 (显式页按项数、自动切片页按当前切片项数
     * 判定); 后续页全满则保留在当前页滚动显示 (v46: 不再自动新建页 ——
     * 修 "导入旧备份后在页1加应用, 初始应用被挤到从未添加的页9")。
     * 触发: 加项 (addItem, 含跨页拖入 moveItemToPage) / 行列调节
     * (resliceOverflow 末页溢出) / v41 首启一次性迁移 —— 修 "侧栏面板
     * 应用列表行数与设定面板的行数不一致" (页项超出 行x列 即多出一行)。
     * 返回是否有项迁移。
     */
    public static synchronized boolean spillOverflow(Context c, int fromPage) {
        boolean moved = false;
        try {
            int rows = Prefs.matrixRows();
            int cols = Prefs.matrixCols();
            int cap = Math.max(1, rows * cols);
            for (int p = Math.max(0, fromPage); p < Prefs.pageCount(); p++) {
                String spec = Prefs.pageItems(p);
                if (spec.trim().length() == 0) {
                    continue;                        // 自动切片页按容量切片
                }
                ArrayList<String> keys = splitKeys(spec);
                while (keys.size() > cap) {
                    int dst = -1;
                    for (int q = p + 1; q < Prefs.pageCount(); q++) {
                        String qs = Prefs.pageItems(q);
                        int cnt;
                        if (qs.trim().length() == 0) {
                            cnt = keysOfPage(c, q, rows, cols).size();
                        } else {
                            cnt = splitKeys(qs).size();
                        }
                        if (cnt < cap) {
                            dst = q;
                            break;
                        }
                    }
                    if (dst < 0) {
                        break;                   // 后续全满: 保留当前页滚动显示
                    }
                    String tail = keys.remove(keys.size() - 1);
                    Prefs.pageItemsCommit(p, join(keys));
                    addItem(c, dst, tail, rows, cols);
                    moved = true;
                }
                if (keys.size() != splitKeys(Prefs.pageItems(p)).size()) {
                    Prefs.pageItemsCommit(p, join(keys));
                }
            }
        } catch (Throwable t) {
            // 守恒失败不影响原排布
        }
        if (moved) {
            invalidate();
        }
        return moved;
    }

    /** 从第 page 页移除一项 (v32: 仅本页移除, 不再全局隐藏 —— 旧版自动
     *  切片页移除 = 全局隐藏, 全部移除后 添加窗口无应用可选;
     *  现改为先物化当前切片再删键, 应用恒留在 添加 窗口可选) */
    public static void removeItem(Context c, int page, String key, int rows, int cols) {
        String spec = Prefs.pageItems(page);
        ArrayList<String> keys = new ArrayList<String>();
        if (spec.trim().length() == 0) {
            // 自动切片页: 物化当前切片, 再删去本项 (不再 hideApp)
            try {
                List<Item> auto = pageItems(c, page, rows, cols);
                for (Item it : auto) {
                    String k = it == null ? null : it.flat();
                    if (k != null && k.trim().length() > 0) {
                        keys.add(k.trim());
                    }
                }
            } catch (Throwable t) {
                keys = new ArrayList<String>();
            }
        } else {
            for (String ln : spec.split("\\n")) {
                if (ln.trim().length() > 0) {
                    keys.add(ln.trim());
                }
            }
        }
        ArrayList<String> keep = new ArrayList<String>();
        for (String k : keys) {
            if (!k.equals(key)) {
                keep.add(k);
            }
        }
        Prefs.pageItemsCommit(page, join(keep));
        // 保险: 该应用若在旧版被误入隐藏表, 移除时顺带解除
        if (key.startsWith("a:") && key.length() > 2) {
            Prefs.unhideApp(key.substring(2));
            invalidate();
        }
    }

    private static String join(ArrayList<String> keys) {
        StringBuilder sb = new StringBuilder();
        for (String k : keys) {
            if (sb.length() > 0) {
                sb.append('\n');
            }
            sb.append(k);
        }
        return sb.toString();
    }

    /**
     * 替换网址 (v39): 原位换项键, 迁移 名称覆盖 / 网站描述 / 持久图标。
     * 目标键已在本页 = 不换 (避免同页重复项)。返回是否成功。
     */
    public static synchronized boolean replaceItemKey(Context c, int page,
                                                      String oldKey,
                                                      String newKey) {
        if (oldKey == null || newKey == null || oldKey.equals(newKey)) {
            return false;
        }
        try {
            String spec = Prefs.pageItems(page);
            ArrayList<String> keys = new ArrayList<String>();
            for (String ln : spec.split("\\n")) {
                String t = ln.trim();
                if (t.length() > 0) {
                    keys.add(t);
                }
            }
            boolean oldFound = false;
            for (String k : keys) {
                if (k.equals(oldKey)) {
                    oldFound = true;
                }
                if (k.equals(newKey)) {
                    return false;
                }
            }
            if (!oldFound) {
                return false;
            }
            for (int i = 0; i < keys.size(); i++) {
                if (keys.get(i).equals(oldKey)) {
                    keys.set(i, newKey);
                }
            }
            Prefs.pageItemsCommit(page, join(keys));
            // 名称覆盖迁移 (保留用户所取 / 书签所带名)
            if (Prefs.hasItemLabel(oldKey)) {
                Prefs.setItemLabel(newKey, Prefs.itemLabel(oldKey));
                Prefs.setItemLabel(oldKey, null);
            }
            // 网站描述迁移 (替换后由重新抓取覆盖)
            if (Prefs.hasItemDesc(oldKey)) {
                Prefs.setItemDesc(newKey, Prefs.itemDesc(oldKey));
                Prefs.setItemDesc(oldKey, null);
            }
            // 持久图标迁移 (项键哈希文件名)
            try {
                File of = iconFile(c, oldKey);
                File nf = iconFile(c, newKey);
                if (of.exists() && of.length() > 0 && !nf.exists()) {
                    FileInputStream in = new FileInputStream(of);
                    FileOutputStream out = new FileOutputStream(nf);
                    byte[] buf = new byte[8192];
                    int n;
                    while ((n = in.read(buf)) > 0) {
                        out.write(buf, 0, n);
                    }
                    out.close();
                    in.close();
                }
            } catch (Throwable tIc) {
                // 图标迁移失败 = 回落首字牌, 不阻断替换
            }
            invalidate();
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    /** v39: 补抓旧版网址/书签项的网站描述 (每台机一次; 上限 24 项) */
    private static volatile boolean webDescScanning = false;

    public static void ensureWebDescsAsync(final Context c, final Runnable onDone) {
        ensureWebDescsAsync(c, onDone, false);
    }

    /** force=true: 忽略一次性标志 (旧启动器备份导入后补抓新加入的书签) */
    public static void ensureWebDescsAsync(final Context c, final Runnable onDone,
                                           final boolean force) {
        if (webDescScanning) {
            return;
        }
        try {
            if (!force && Prefs.webDescScanDone()) {
                return;
            }
        } catch (Throwable t) {
            return;
        }
        webDescScanning = true;
        new Thread(new Runnable() {
            @Override
            public void run() {
                int fetched = 0;
                try {
                    ArrayList<String[]> queue = new ArrayList<String[]>();
                    int pages = Prefs.pageCount();
                    for (int p = 0; p < pages && queue.size() < 24; p++) {
                        String spec;
                        try {
                            spec = Prefs.pageItems(p);
                        } catch (Throwable t) {
                            spec = "";
                        }
                        if (spec == null || spec.trim().length() == 0) {
                            continue;
                        }
                        for (String ln : spec.split("\\n")) {
                            ln = ln.trim();
                            if (ln.length() == 0 || queue.size() >= 24) {
                                continue;
                            }
                            // 只解析网址/书签项, 避免后台线程触碰应用缓存
                            if (!ln.startsWith("w:") && !ln.startsWith("i:")) {
                                continue;
                            }
                            Item it = resolve(c, ln);
                            if (it == null || !isWebItem(it)) {
                                continue;
                            }
                            if (Prefs.itemDesc(ln).length() > 0) {
                                continue;
                            }
                            String u = webUrlOf(it);
                            if (u != null) {
                                queue.add(new String[]{ln, u});
                            }
                        }
                    }
                    for (int i = 0; i < queue.size(); i++) {
                        String[] q = queue.get(i);
                        if (Prefs.itemDesc(q[0]).length() > 0) {
                            continue;
                        }
                        if (fetchWebIdentitySync(c, q[0], q[1], false)) {
                            fetched++;
                        }
                    }
                    Prefs.setWebDescScanDone();
                } catch (Throwable t) {
                    // 下次启动再试
                }
                final boolean changed = fetched > 0;
                webDescScanning = false;
                if (changed && c instanceof android.app.Activity) {
                    ((android.app.Activity) c).runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            try {
                                AppRepo.invalidate();
                                if (onDone != null) {
                                    onDone.run();
                                }
                            } catch (Throwable t) {
                                // 不崩
                            }
                        }
                    });
                }
            }
        }).start();
    }

    /** 跨页移动一项 (拖到分页栏另一页签落页); v32: 空切片源页先物化再移
     *  除 (不再全局隐藏 —— 添加窗口不再丢应用) */
    public static synchronized boolean moveItemToPage(Context c, int fromPage,
                                                      String key, int toPage) {
        try {
            if (fromPage == toPage || toPage < 0
                    || toPage >= Prefs.pageCount()) {
                return false;
            }
            String spec = Prefs.pageItems(fromPage);
            if (spec.trim().length() == 0) {
                // 物化当前切片后按显式键移动 (不写隐藏表)
                ArrayList<String> keys = new ArrayList<String>();
                try {
                    List<Item> auto = pageItems(c, fromPage,
                            Prefs.matrixRows(), Prefs.matrixCols());
                    for (Item it : auto) {
                        String k = it == null ? null : it.flat();
                        if (k != null && k.trim().length() > 0) {
                            keys.add(k.trim());
                        }
                    }
                } catch (Throwable t0) {
                    // 物化失败按旧路兑底
                }
                ArrayList<String> keep = new ArrayList<String>();
                boolean found = false;
                for (String k : keys) {
                    if (k.equals(key)) {
                        found = true;
                    } else {
                        keep.add(k);
                    }
                }
                if (!found) {
                    return false;
                }
                Prefs.pageItemsCommit(fromPage, join(keep));
                if (key.startsWith("a:") && key.length() > 2) {
                    Prefs.unhideApp(key.substring(2));
                }
                addItem(c, toPage, key, Prefs.matrixRows(),
                        Prefs.matrixCols());
                invalidate();
                return true;
            }
            ArrayList<String> keys = new ArrayList<String>();
            boolean found = false;
            for (String ln : spec.split("\\n")) {
                String t = ln.trim();
                if (t.equals(key)) {
                    found = true;
                } else if (t.length() > 0) {
                    keys.add(t);
                }
            }
            if (!found) {
                return false;
            }
            Prefs.pageItems(fromPage, join(keys));
            addItem(c, toPage, key, Prefs.matrixRows(), Prefs.matrixCols());
            invalidate();
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    /**
     * 行列调节后按新容量回灌溢出项 (v37): 修 "面板总是比调节的行数量多 1"。
     * 显式页项超出行 x 列 容量时, 页尾项依次流向后续页 (遇自动切片页则按
     * v21 规则先物化当前切片再并入), 总溢出落到末页 —— 任何页都不再构建
     * 超过设定行数的行 (应用一项不丢)。行/列变化时由设定面板调用。
     */
    public static synchronized void resliceOverflow(Context c) {
        try {
            int rows = Prefs.matrixRows();
            int cols = Prefs.matrixCols();
            int cap = Math.max(1, rows * cols);
            int n = Prefs.pageCount();
            ArrayList<String> carry = new ArrayList<String>();
            boolean dirty = false;
            for (int p = 0; p < n; p++) {
                String spec = "";
                try {
                    spec = Prefs.pageItems(p);
                } catch (Throwable t0) {
                    spec = "";
                }
                ArrayList<String> keys = new ArrayList<String>();
                boolean explicit = spec.trim().length() > 0;
                if (explicit) {
                    for (String ln : spec.split("\\n")) {
                        String t = ln.trim();
                        if (t.length() > 0) {
                            keys.add(t);
                        }
                    }
                } else if (!carry.isEmpty()) {
                    // 自动切片页收到前页溢出: 物化当前切片 (v21 同规) 再并入
                    try {
                        List<Item> auto = pageItems(c, p, rows, cols);
                        for (Item it : auto) {
                            String k = it == null ? null : it.flat();
                            if (k != null && k.trim().length() > 0) {
                                keys.add(k.trim());
                            }
                        }
                    } catch (Throwable tA) {
                        // 物化失败不阻断
                    }
                    keys.addAll(0, carry);
                    carry.clear();
                    explicit = true;
                }
                if (!explicit) {
                    continue;                        // 自动页未受扰动, 保持切片
                }
                while (keys.size() > cap) {
                    carry.add(keys.remove(keys.size() - 1));
                }
                Prefs.pageItemsCommit(p, join(keys));
                dirty = true;
            }
            // v41: 总溢出不再硬塞末页 (旧版 "只多一行" = 末页行数比设定多 1,
            // 侧栏面板行数与设定不一致的来源) —— 末页放不下按容量守恒自动
            // 新建一页承接 (未达 9 页); 已达 9 页仍落末页 (滚动显示, 不丢项)
            if (!carry.isEmpty() && n > 0) {
                ArrayList<String> keys = splitKeys(Prefs.pageItems(n - 1));
                keys.addAll(carry);
                Prefs.pageItemsCommit(n - 1, join(keys));
                dirty = true;
                if (spillOverflow(c, n - 1)) {
                    n = Prefs.pageCount();
                }
            }
            // v40: 容量增大后反向回灌 —— 修 "行/列减少再增加回去, 溢出到
            // 后续页的图标不回原页, 全堆末页"。容量较上次切片增大时, 把
            // 后续显式页的项按序拉回前面未满的显式页 (自动切片页不参与,
            // 不拉入也不拉出); 容量未变不回灌 (不扰动原有疏密排布)。
            try {
                int lastCap = Prefs.ri("dg_reslice_cap", -1);
                Prefs.pi("dg_reslice_cap", cap);
                if (cap > lastCap && lastCap > 0) {
                    for (int p = 0; p < n - 1; p++) {
                        String spec = Prefs.pageItems(p);
                        if (spec.trim().length() == 0) {
                            continue;                // 自动切片页不回灌
                        }
                        ArrayList<String> keys = new ArrayList<String>();
                        for (String ln : spec.split("\\n")) {
                            String t = ln.trim();
                            if (t.length() > 0) {
                                keys.add(t);
                            }
                        }
                        boolean changedPage = false;
                        while (keys.size() < cap) {
                            int src = -1;
                            for (int q = p + 1; q < n; q++) {
                                if (Prefs.pageItems(q).trim().length() > 0) {
                                    src = q;
                                    break;
                                }
                            }
                            if (src < 0) {
                                break;
                            }
                            ArrayList<String> sk = new ArrayList<String>();
                            for (String ln : Prefs.pageItems(src).split("\\n")) {
                                String t = ln.trim();
                                if (t.length() > 0) {
                                    sk.add(t);
                                }
                            }
                            if (sk.isEmpty()) {
                                break;
                            }
                            String moved = sk.remove(0);
                            keys.add(moved);
                            Prefs.pageItemsCommit(src, join(sk));
                            changedPage = true;
                        }
                        if (changedPage) {
                            Prefs.pageItemsCommit(p, join(keys));
                        }
                    }
                }
            } catch (Throwable tB) {
                // 回灌失败不影响原排布
            }
            if (dirty) {
                invalidate();
            }
        } catch (Throwable t) {
            // 重切片失败不影响原排布
        }
    }

    /** 页内重排 (编辑态拖动落格; 自动切片页先物化当前项再重排) */
    public static synchronized void reorderItem(Context c, int page,
                                                String key, int toIndex) {
        try {
            String spec = Prefs.pageItems(page);
            ArrayList<String> keys;
            if (spec.trim().length() == 0) {
                keys = keysOfPage(c, page, Prefs.matrixRows(),
                        Prefs.matrixCols());
            } else {
                keys = new ArrayList<String>();
                for (String ln : spec.split("\\n")) {
                    String t = ln.trim();
                    if (t.length() > 0) {
                        keys.add(t);
                    }
                }
            }
            int at = keys.indexOf(key);
            if (at < 0) {
                return;
            }
            keys.remove(at);
            int to = Math.max(0, Math.min(keys.size(), toIndex));
            keys.add(to, key);
            Prefs.pageItems(page, join(keys));
        } catch (Throwable t) {
            // 重排失败不影响原排布
        }
    }

    /**
     * 视觉重排提交 (v40): 编辑态拖动按 缺口跟随 预览松手 —— order[i] =
     * 旧数据序 -> 新第 i 位 (视图序 = 视觉读序, 镜像/转置天然正确)。
     * 自动切片页先物化当前项再全量重写; 缺项按原序补回, 一项不丢。
     */
    public static synchronized boolean applyVisualOrder(Context c, int page,
                                                        java.util.List<Integer> order) {
        try {
            if (order == null || order.isEmpty()) {
                return false;
            }
            String spec = Prefs.pageItems(page);
            ArrayList<String> keys;
            if (spec.trim().length() == 0) {
                keys = keysOfPage(c, page, Prefs.matrixRows(),
                        Prefs.matrixCols());
            } else {
                keys = new ArrayList<String>();
                for (String ln : spec.split("\\n")) {
                    String t = ln.trim();
                    if (t.length() > 0) {
                        keys.add(t);
                    }
                }
            }
            if (keys.isEmpty()) {
                return false;
            }
            ArrayList<String> out = new ArrayList<String>();
            for (Integer d : order) {
                if (d == null || d < 0 || d >= keys.size()) {
                    continue;
                }
                if (!out.contains(keys.get(d))) {
                    out.add(keys.get(d));
                }
            }
            // 保险: 顺序表缺项按原序补回 (一项不丢)
            for (String k : keys) {
                if (!out.contains(k)) {
                    out.add(k);
                }
            }
            Prefs.pageItemsCommit(page, join(out));
            invalidate();
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    /**
     * 应用列表已用作前景的矢量图标 (v40 常用栏数据源): 枚举 dg_fg_*
     * (v: 矢量类), 按 值 去重, 附来源名 (应用名 / 网页名 / 项名)。
     * v43: 只收 真正在图标库点选过的 (Prefs.libFavs 登记) —— 描摹自
     * 应用图标 / 本地图片 / 云端获取的矢量不再混入常用栏。
     */
    public static java.util.ArrayList<String[]> usedForegrounds() {
        java.util.ArrayList<String[]> out = new java.util.ArrayList<String[]>();
        try {
            java.util.HashSet<String> lib = Prefs.libFavs();
            java.util.Map<String, ?> all = Prefs.allPrefs();
            java.util.TreeSet<String> ks = new java.util.TreeSet<String>(
                    all.keySet());
            java.util.HashSet<String> seen = new java.util.HashSet<String>();
            for (String k : ks) {
                if (!k.startsWith("dg_fg_") || k.equals("dg_fg_ink")) {
                    continue;
                }
                Object v = all.get(k);
                if (!(v instanceof String)) {
                    continue;
                }
                String s = (String) v;
                if (s.length() <= 2 || s.charAt(0) != 'v') {
                    continue;                    // 只收矢量前景 (图标库/描摹)
                }
                String svg = s.substring(2);
                if (!lib.contains(svg)) {
                    continue;                    // v43: 非图标库点选不进常用
                }
                if (!seen.add(svg)) {
                    continue;                    // 同图去重
                }
                out.add(new String[]{labelForFgKey(k.substring(6)), svg});
            }
        } catch (Throwable t) {
            // 枚举失败回落空
        }
        return out;
    }

    /** 前景键 -> 可读来源名 (a:包名 / w:名|url / i:名|uri / s:pkg/sid) */
    private static String labelForFgKey(String key) {
        try {
            if (key == null || key.length() < 2) {
                return "常用";
            }
            if (key.startsWith("a:")) {
                String pkg = key.substring(2);
                App a = byPkg != null ? byPkg.get(pkg) : null;
                return a != null && a.label != null && a.label.length() > 0
                        ? a.label : pkg;
            }
            int bar = key.indexOf('|');
            if (bar > 2) {
                return key.substring(2, bar);
            }
            return key.substring(2);
        } catch (Throwable t) {
            return "常用";
        }
    }

    private static Item resolve(Context c, String key) {
        if (key.startsWith("a:")) {
            String pkg = key.substring(2);
            List<App> list = apps(c);
            App a = byPkg == null ? null : byPkg.get(pkg);
            if (a == null && list != null) {
                // 索引未命中 (缓存失效窗口) -> 全表扫一次, 保证落项可见
                for (App x : list) {
                    if (pkg.equals(x.pkg)) {
                        a = x;
                        break;
                    }
                }
            }
            if (a == null) {
                // 应用列表暂不可读 (PM 查询失败/缓存窗口) 也要保证已加入项可见:
                // 以包名构造占位项, 图标回落首字牌, 不再让整项消失
                try {
                    Intent li = c.getPackageManager().getLaunchIntentForPackage(pkg);
                    App ph = new App(pkg, pkg, null, li != null ? li : new Intent());
                    return new Item(KIND_APP, key, ph.pkg, null,
                            labelOverride(key, ph.label), null, ph.launch, ph);
                } catch (Throwable t) {
                    App ph = new App(pkg, pkg, null, new Intent());
                    return new Item(KIND_APP, key, ph.pkg, null,
                            labelOverride(key, ph.label), null, ph.launch, ph);
                }
            }
            return new Item(KIND_APP, key, a.pkg, null,
                    labelOverride(key, a.label), null, a.launch, a);
        }
        if (key.startsWith("s:")) {
            String rest = key.substring(2);
            int slash = rest.indexOf('/');
            if (slash <= 0) {
                return null;
            }
            String pkg = rest.substring(0, slash);
            String sid = rest.substring(slash + 1);
            // 缓存未命中 (添加后失效窗口) 则重查, 保证名/图可辨
            ShortRef r = findRef(pkg, sid);
            if (r == null) {
                shortRefs(c);
                r = findRef(pkg, sid);
            }
            return new Item(KIND_SHORTCUT, key, pkg, sid,
                    labelOverride(key, shortcutLabel(c, pkg, sid)), null, null,
                    null);
        }
        if (key.startsWith("i:")) {
            String rest = key.substring(2);
            int bar = rest.indexOf('|');
            if (bar <= 0) {
                return null;
            }
            String name = rest.substring(0, bar);
            String uri = rest.substring(bar + 1);
            Intent launch = null;
            try {
                launch = Intent.parseUri(uri, 0);
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            } catch (Throwable t) {
                launch = null;
            }
            return new Item(KIND_INTENT, key, null, null,
                    labelOverride(key, name), null, launch, null);
        }
        if (key.startsWith("w:")) {
            String rest = key.substring(2);
            int bar = rest.indexOf('|');
            if (bar <= 0) {
                return null;
            }
            String name = rest.substring(0, bar);
            String url = rest.substring(bar + 1);
            return new Item(KIND_WEB, key, null, null,
                    labelOverride(key, name), url, null, null);
        }
        return null;
    }

    /** 页项显示名覆盖 (弹窗 修改名称落盘; v25 空串 = 显式空名只显图标) */
    private static String labelOverride(String key, String def) {
        try {
            if (Prefs.hasItemLabel(key)) {
                String v = Prefs.itemLabel(key);
                return v == null ? "" : v.trim();
            }
        } catch (Throwable t) {
            // 覆盖缺失用默认名
        }
        return def;
    }

    private static Item fromApp(App a) {
        return new Item(KIND_APP, a.flat(), a.pkg, null, a.label, null, a.launch, a);
    }

    // ================= 图标渲染 =================

    /** 项图标 (应用 = 蒙形/前景覆盖; 快捷方式 = 系统图标 + 蒙形; 网页 = 地球;
     *  创建协议快捷方式 = 添加时持久化的图标 + 蒙形, 缺图回落首字牌) */
    public static Drawable iconFor(Context c, Item it, int iconStyle) {
        return iconFor(c, it, iconStyle, 0, 0, 0, 0);
    }

    /** 项图标 (v24 重载: 拼图按应用列表行列排版自适应咬合) */
    public static Drawable iconFor(Context c, Item it, int iconStyle,
                                   int jr, int jc, int jrows, int jcols) {
        try {
            Drawable out = null;
            if (it.kind == KIND_WEB) {
                // v30: 抓取到的网站图标 (filesDir/sci 持久 PNG) 优先,
                // 缺图回落通用地球位图
                android.graphics.Bitmap site = null;
                try {
                    File f = iconFile(c, it.key);
                    if (f.exists()) {
                        FileInputStream in = new FileInputStream(f);
                        site = android.graphics.BitmapFactory.decodeStream(in);
                        in.close();
                    }
                } catch (Throwable tW) {
                    site = null;
                }
                // v47: 网页/书签图标改走 页色底板 + 前景 合成 (旧版
                // shapedUserImage 只裁图标本体, 圆形 favicon 裁方圆仍是圆
                // —— 形状栏对网页项 "方圆不生效" 的根因)
                out = site != null
                        ? shortcutComposite(c,
                                new BitmapDrawable(c.getResources(), site),
                                iconStyle, jr, jc, jrows, jcols)
                        : new BitmapDrawable(c.getResources(),
                                webBitmap(c, iconStyle, jr, jc, jrows, jcols));
            } else if (it.kind == KIND_INTENT) {
                Bitmap b = intentIconBitmap(c, it);
                out = b == null ? null : shortcutComposite(c,
                        new BitmapDrawable(c.getResources(), b),
                        iconStyle, jr, jc, jrows, jcols);
            } else if (it.kind == KIND_SHORTCUT) {
                ShortRef r = findRef(it.pkg, it.shortId);
                if (r == null) {
                    shortRefs(c);
                    r = findRef(it.pkg, it.shortId);
                }
                Drawable d = r != null ? shortcutRefIcon(c, r) : null;
                // v29: 快捷方式 = 页色底板 (走形状/风格/纹路全管线,
                // 修 "应用快捷方式风格/纹路不生效") + 前景图标浮置居中
                // (前景不随背景形状改变, 修 "圭锥下前景跟着背景变形");
                // 前景占比 = 比例属·前景, 轮盘同一合成自动同步
                out = d != null ? shortcutComposite(c, d, iconStyle,
                        jr, jc, jrows, jcols) : null;
            } else {
                out = shapedForApp(c, it.app, iconStyle, jr, jc, jrows, jcols);
            }
            if (out != null) {
                // v20: 非应用项 (快捷方式/网页/意图) 也应用前景覆盖
                // (键 = 包名或项键; 与编辑态 "文本前景/获取前景" 同键)
                Drawable fg = foregroundDrawable(c, it, iconStyle);
                return fg != null ? fg : out;
            }
            // 兜底: 任何原因导致图标为空 (未安装/变换失败) 都回落首字牌, 不静默空白
            Drawable fb = letterDrawable(c, it.label);
            if (fb != null) {
                return fb;
            }
            return new BitmapDrawable(c.getResources(), letterBitmap(c, it.label));
        } catch (Throwable t) {
            try {
                return new BitmapDrawable(c.getResources(), letterBitmap(c, it.label));
            } catch (Throwable t2) {
                // v30: 永不返回空 —— 首字牌也失败时返回单色圆牌 (图标
                // 不再可能消失; 修 "繁项窗口切页后底栏面板图标消失")
                try {
                    Bitmap fb = Bitmap.createBitmap(96, 96,
                            Bitmap.Config.ARGB_8888);
                    Canvas cv = new Canvas(fb);
                    Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
                    p.setColor(0xFF5E7A96);
                    cv.drawCircle(48, 48, 46, p);
                    return new BitmapDrawable(c.getResources(), fb);
                } catch (Throwable t3) {
                    return null;
                }
            }
        }
    }

    /** 前景键 (v20): 有包名 = 包名; 无 = 项键 (网页/隐式意图快捷方式) */
    public static String fgKeyOf(Item it) {
        if (it != null && it.pkg != null && it.pkg.length() > 0) {
            return it.pkg;
        }
        return it == null ? "" : it.key;
    }

    /** 是否已创造前景 (v47: 仅 v/t/i 类前景参与 比例属·前景 缩放;
     *  无前景的基础应用/首字牌不随滑杆缩放) */
    public static boolean hasForeground(Item it) {
        try {
            String fg = Prefs.foreground(fgKeyOf(it));
            if (fg == null || fg.length() <= 2) {
                return false;
            }
            char t = fg.charAt(0);
            return t == 'v' || t == 't' || t == 'i';
        } catch (Throwable e) {
            return false;
        }
    }

    /** 项指向的网址 (v39): w: 网页项, 或 i: 书签项的 http(s) 意图; 无 = null */
    public static String webUrlOf(Item it) {
        if (it == null) {
            return null;
        }
        if (it.kind == KIND_WEB) {
            return it.url;
        }
        if (it.kind == KIND_INTENT && it.launch != null) {
            android.net.Uri d = it.launch.getData();
            if (d != null) {
                String s = d.toString();
                if (s.startsWith("http://") || s.startsWith("https://")) {
                    return s;
                }
            }
        }
        return null;
    }

    /** 是否网址/书签项 (v39: 名称下显示网站描述; 选项窗口含 替换网址) */
    public static boolean isWebItem(Item it) {
        return webUrlOf(it) != null;
    }

    /** 项网站描述 (v39; 无 = 空串) */
    public static String itemDescOf(Item it) {
        if (it == null) {
            return "";
        }
        try {
            return Prefs.itemDesc(it.key);
        } catch (Throwable t) {
            return "";
        }
    }

    /** 网址项默认名 (v39): 去 scheme/路径/www./端口, 取域名, 截 14 字 */
    public static String defaultWebName(String url) {
        String host = url == null ? "" : url.replaceFirst("^https?://", "")
                .replaceAll("/.*$", "");
        if (host.startsWith("www.")) {
            host = host.substring(4);
        }
        int colon = host.indexOf(':');
        if (colon > 0) {
            host = host.substring(0, colon);
        }
        if (host.length() > 14) {
            host = host.substring(0, 14);
        }
        return host;
    }

    /** 快捷方式底板缓存 (键含页色/形状/风格/纹路/拼图坐标; 上限 16) */
    private static final HashMap<String, Bitmap> SC_DISC_CACHE =
            new HashMap<String, Bitmap>();

    /**
     * 快捷方式合成 (v29): 复刻旧启动器 "前景浮置" 语义 ——
     * ① 页色底板满幅方图 -> transformSquare 全管线 (形状蒙形 + 风格 +
     *    纹路 + 收边), 风格/纹路恒生效;
     * ② 前景图标: 自适应图标按系统圆形蒙形 (保持图标自身形状, 不随
     *    背景形状改变), 非自适应图标原样绘制 (透明底字形浮在底板上);
     * ③ 前景按 比例属·前景 占比居中缩放 (默认 100% = 原观感)。
     */
    private static Drawable shortcutComposite(Context c, Drawable icon,
                                              int shape, int jr, int jc,
                                              int jrows, int jcols) {
        try {
            int size = iconPx(c);
            int style = Prefs.iconStyle2();
            int pattern = Prefs.pattern();
            int bg;
            try {
                // v47: 页色底板与页面同色会融进背景, 圆形 favicon/快捷方式
                // 的形状 (方圆等) 看不出 —— 底板按明暗对比调一档, 让形状轮廓
                // 可见 (深色页提亮, 浅色页压暗)
                int page = Prefs.pageColor(c, Prefs.curTab());
                bg = (Palette.isDarkColor(page)
                        ? Palette.lighten(page, 0.14f)
                        : Palette.deepen(page, 0.84f, 0.92f))
                        | 0xFF000000;
            } catch (Throwable t0) {
                bg = 0xFF3A5A66;
            }
            String dkey = bg + "|" + shape + "|" + style + "|" + pattern
                    + "|" + jr + "," + jc + "," + jrows + "," + jcols
                    + "|" + size;
            Bitmap disc;
            synchronized (SC_DISC_CACHE) {
                disc = SC_DISC_CACHE.get(dkey);
            }
            if (disc == null) {
                Bitmap plate = Bitmap.createBitmap(size, size,
                        Bitmap.Config.ARGB_8888);
                Canvas pcv = new Canvas(plate);
                Paint pp = new Paint(Paint.ANTI_ALIAS_FLAG);
                pp.setColor(bg);
                pcv.drawRect(0, 0, size, size, pp);
                disc = StyleKit.transformSquare(plate, shape, style, pattern,
                        bg, jr, jc, jrows, jcols);
                if (disc == null) {
                    disc = StyleKit.maskShape(plate, shape, bg,
                            jr, jc, jrows, jcols);
                }
                synchronized (SC_DISC_CACHE) {
                    if (SC_DISC_CACHE.size() >= 16) {
                        SC_DISC_CACHE.clear();
                    }
                    SC_DISC_CACHE.put(dkey, disc);
                }
            }
            Bitmap out = Bitmap.createBitmap(size, size,
                    Bitmap.Config.ARGB_8888);
            Canvas oc = new Canvas(out);
            if (disc != null) {
                oc.drawBitmap(disc, 0f, 0f, null);
            }
            // 前景层: 先绘入同尺寸透明位图, 再按占比缩放居中
            Bitmap fb = Bitmap.createBitmap(size, size,
                    Bitmap.Config.ARGB_8888);
            Canvas fc = new Canvas(fb);
            // v46: 快捷方式前景层按当前形状裁形 (旧版 adaptive 恒裁圆、
            // 非 adaptive 不裁, 方圆等形状对快捷方式不生效)
            Path shapeClip = new Path();
            Glyphs.shapePath(shapeClip, size, shape, jr, jc, jrows, jcols);
            fc.save();
            fc.clipPath(shapeClip);
            boolean adaptive = false;
            try {
                adaptive = Build.VERSION.SDK_INT >= 26
                        && icon instanceof android.graphics.drawable.AdaptiveIconDrawable;
            } catch (Throwable t1) {
                adaptive = false;
            }
            if (adaptive) {
                try {
                    icon.mutate().setBounds(0, 0, size, size);
                    icon.draw(fc);
                } catch (Throwable t2) {
                    drawDrawableFallback(icon, fc, size);
                }
            } else {
                Drawable m;
                try {
                    m = icon.mutate();
                } catch (Throwable t3) {
                    m = icon;
                }
                m.setBounds(0, 0, size, size);
                try {
                    m.draw(fc);
                } catch (Throwable t4) {
                    drawDrawableFallback(m, fc, size);
                }
            }
            fc.restore();
            // v43: 合成体内不再乘 前景占比 (显示层统一缩放, 免双重缩放)
            int fg = Math.max(8, size);
            int off = (size - fg) / 2;
            Paint fp = new Paint(Paint.ANTI_ALIAS_FLAG
                    | Paint.FILTER_BITMAP_FLAG);
            oc.drawBitmap(fb, null, new RectF(off, off, off + fg, off + fg),
                    fp);
            return new BitmapDrawable(c.getResources(), out);
        } catch (Throwable t) {
            // 合成失败回落蒙形旧路 (形状仍可见)
            try {
                return shaped(c, icon, shape, jr, jc, jrows, jcols);
            } catch (Throwable t2) {
                return null;
            }
        }
    }

    /**
     * 未蒙形原图 (v21): 供「获取前景」描摹 —— 蒙形后的图标四角透明,
     * 抠底洪泛只会剔掉透明角而留下整块圆盘, 前景就变成实心圆 (外圈页色/
     * 内圈前景色的根因); 用原图 (满幅底板) 描摹, 四边洪泛才能把底板
     * 整体剔掉, 只留下图形本体。
     */
    public static Drawable rawIconFor(Context c, Item it) {
        if (it == null) {
            return null;
        }
        try {
            if (it.kind == KIND_WEB) {
                return new BitmapDrawable(c.getResources(), webBitmap(c, 0));
            }
            if (it.kind == KIND_INTENT) {
                Bitmap b = intentIconBitmap(c, it);
                return b == null ? null
                        : new BitmapDrawable(c.getResources(), b);
            }
            if (it.kind == KIND_SHORTCUT) {
                ShortRef r = findRef(it.pkg, it.shortId);
                if (r == null) {
                    shortRefs(c);
                    r = findRef(it.pkg, it.shortId);
                }
                return r != null ? shortcutRefIcon(c, r) : null;
            }
            if (it.app != null) {
                return it.app.icon;
            }
        } catch (Throwable t) {
            // 回落 null
        }
        return null;
    }

    /** 非应用项前景覆盖绘制 (无前景/失败返回 null 走原图标) */
    private static Drawable foregroundDrawable(Context c, Item it, int iconStyle) {
        try {
            String fg = Prefs.foreground(fgKeyOf(it));
            if (fg == null || fg.length() <= 2) {
                return null;
            }
            int size = iconPx(c);
            Bitmap bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
            Canvas cv = new Canvas(bmp);
            int bg = Prefs.pageColor(c, Prefs.curTab());
            int ink = Prefs.fgInkColor();
            Path clip = new Path();
            Glyphs.shapePath(clip, size, iconStyle);
            cv.save();
            cv.clipPath(clip);
            cv.drawColor(bg);
            boolean whole = fg.charAt(0) == 'i';
            // v29: 前景占比接入 (比例属·前景, 默认 100 = 原观感)
            // v43: 占比改在显示层统一缩放 (应用列表格/轮盘方块), 合成体
            // 内不再乘, 免双重缩放
            float inner = whole ? size
                    : size * (fg.charAt(0) == 't' ? 0.70f : 0.76f);
            float off = (size - inner) / 2f;
            cv.save();
            cv.translate(off, off);
            if (whole) {
                // v45: 获取前景 = 整个项图标原样作前景 (满幅, 形状裁形)
                Drawable raw = rawIconFor(c, it);
                if (raw != null) {
                    raw = raw.mutate();
                    raw.setBounds(0, 0, size, size);
                    raw.draw(cv);
                }
            } else if (fg.charAt(0) == 't') {
                // v29: 文本前景 = 任意文本 ("t:<字体>|<文本>"; 无 | = 旧档
                // 仅字体, 回落名称首字); 多字自动缩排 (最多 4 字)
                String body = fg.substring(2);
                int bar = body.indexOf('|');
                String fontPart = bar >= 0 ? body.substring(0, bar) : body;
                String txt = bar >= 0 ? body.substring(bar + 1) : null;
                Typeface tf = FontKit.typefaceOf(c, fontPart);
                Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
                p.setColor(ink);
                p.setTypeface(tf);
                p.setTextAlign(Paint.Align.CENTER);
                String ch = (txt != null && txt.trim().length() > 0)
                        ? txt.trim() : firstGlyph(it.label);
                int[] cps = ch.codePoints().toArray();
                int n = Math.max(1, Math.min(4, cps.length));
                float ts = inner * (n == 1 ? 1.05f : n == 2 ? 0.52f : 0.36f);
                p.setTextSize(ts);
                float ty = inner / 2f - (p.descent() + p.ascent()) / 2f;
                float x0 = inner / 2f - (n - 1) * ts / 2f;
                for (int ci = 0; ci < n; ci++) {
                    cv.drawText(new String(Character.toChars(cps[ci])),
                            x0 + ci * ts, ty, p);
                }
            } else {
                String svg = fg.substring(2);
                SvgKit.draw(cv, svg, inner, ink);
            }
            cv.restore();
            cv.restore();
            if (whole) {
                // v45: 整图前景保持原图, 不再叠风格/纹路 (整图即前景)
                return new BitmapDrawable(c.getResources(), bmp);
            }
            // v29: 前景底板同走 风格/纹路 全管线 (修 "应用快捷方式切换
            // 风格、纹路选项不生效" —— 自设前景的底板此前恒是扁平色盘)
            try {
                Bitmap styled = StyleKit.transformCached(bmp, iconStyle,
                        Prefs.iconStyle2(), Prefs.pattern());
                if (styled != null) {
                    return new BitmapDrawable(c.getResources(), styled);
                }
            } catch (Throwable tSt) {
                // 回落扁平版
            }
            return new BitmapDrawable(c.getResources(), bmp);
        } catch (Throwable t) {
            return null;
        }
    }

    /**
     * 首字牌 (v23): 与前景同管线 —— 页色底板 + 首字字形, 底板按当前形状
     * 蒙形并走风格/纹路管线。形状栏切换对无原生图标/兜底项同样生效
     * (不再只有设了前景的项能变背景形状)。
     */
    private static Bitmap letterBitmapShaped(Context c, String label,
                                             int shape, int style, int pattern) {
        try {
            int size = Math.max(96, iconPx(c));
            Bitmap b = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
            Canvas cv = new Canvas(b);
            int bg = Prefs.pageColor(c, Prefs.curTab());
            int ink = Prefs.fgInkColor();
            Path clip = new Path();
            Glyphs.shapePath(clip, size, shape);
            cv.save();
            cv.clipPath(clip);
            cv.drawColor(bg);
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            p.setColor(ink);
            p.setTextSize(size * 0.52f);
            p.setTextAlign(Paint.Align.CENTER);
            p.setTypeface(Typeface.DEFAULT_BOLD);
            Paint.FontMetrics fm = p.getFontMetrics();
            float ty = size / 2f - (fm.ascent + fm.descent) / 2f;
            cv.drawText(firstGlyph(label), size / 2f, ty, p);
            cv.restore();
            try {
                Bitmap out = StyleKit.transformCached(b, shape, style, pattern);
                if (out != null) {
                    return out;
                }
            } catch (Throwable t) {
                // 回落未雕纹版本
            }
            return b;
        } catch (Throwable t) {
            return letterBitmap(c, label);
        }
    }

    /** 首字牌 Drawable (网格兜底直接可用; v23 走形状蒙形) */
    public static Drawable letterDrawable(Context c, String label) {
        try {
            return new BitmapDrawable(c.getResources(), letterBitmapShaped(
                    c, label, Prefs.iconStyle(), Prefs.iconStyle2(),
                    Prefs.pattern()));
        } catch (Throwable t) {
            // v30: 永不空 —— 雕纹失败回落纯首字牌
            try {
                return new BitmapDrawable(c.getResources(),
                        letterBitmap(c, label));
            } catch (Throwable t2) {
                return null;
            }
        }
    }

    /** 首字牌位图 (图标缺失兜底; 圆角方块 + 首字) */
    private static Bitmap letterBitmap(Context c, String label) {
        int size = 96;
        Bitmap b = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(0xFF5E7A96);
        cv.drawRoundRect(new RectF(0, 0, size, size), size * 0.22f,
                size * 0.22f, p);
        p.setColor(0xFFF5F8FB);
        p.setTextSize(size * 0.52f);
        p.setTextAlign(Paint.Align.CENTER);
        p.setTypeface(Typeface.DEFAULT_BOLD);
        Paint.FontMetrics fm = p.getFontMetrics();
        float ty = size / 2f - (fm.ascent + fm.descent) / 2f;
        cv.drawText(firstGlyph(label), size / 2f, ty, p);
        return b;
    }



    /** 应用图标: 前景覆盖 (v/s/t) 优先, 否则原图蒙形 (按包名缓存);
     *  前景图标底色 = 当前分页页色 (自动), 前景色 = 默认 #7FECAD */
    public static Drawable shapedForApp(Context c, App a, int style) {
        return shapedForApp(c, a, style, 0, 0, 0, 0);
    }

    /** 应用图标 (v24 重载: 拼图按行列排版咬合) */
    public static Drawable shapedForApp(Context c, App a, int style,
                                        int jr, int jc, int jrows, int jcols) {
        if (a == null) {
            return null;
        }
        String fg = Prefs.foreground(a.pkg);
        if (fg.length() > 2) {
            try {
                int size = iconPx(c);
                Bitmap bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
                Canvas cv = new Canvas(bmp);
                int bg = Prefs.pageColor(c, Prefs.curTab());
                int ink = Prefs.fgInkColor();
                Path clip = new Path();
                Glyphs.shapePath(clip, size, style, jr, jc, jrows, jcols);
                cv.save();
                cv.clipPath(clip);
                cv.drawColor(bg);
                boolean whole = fg.charAt(0) == 'i';
                float inner = whole ? size
                        : size * (fg.charAt(0) == 't' ? 0.70f : 0.76f);
                float off = (size - inner) / 2f;
                cv.save();
                cv.translate(off, off);
                if (whole) {
                    // v45: 获取前景 = 整个应用图标原样作前景 (满幅, 形状裁形)
                    if (a.icon != null) {
                        Drawable raw = a.icon.mutate();
                        raw.setBounds(0, 0, size, size);
                        raw.draw(cv);
                    }
                } else if (fg.charAt(0) == 't') {
                    String body = fg.substring(2);
                    Typeface tf = FontKit.typefaceOf(c, body);
                    Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
                    p.setColor(ink);
                    p.setTypeface(tf);
                    p.setTextSize(inner * 1.05f);
                    p.setTextAlign(Paint.Align.CENTER);
                    String ch = firstGlyph(a.label);
                    cv.drawText(ch, inner / 2f,
                            inner / 2f - (p.descent() + p.ascent()) / 2f, p);
                } else {
                    String svg = fg.substring(2);
                    SvgKit.draw(cv, svg, inner, ink);
                }
                cv.restore();
                cv.restore();
                // v32: 像素级收边兑底 (clipPath 失效机型恒按形状出图)
                Bitmap tfg = StyleKit.trimToShape(bmp, style, jr, jc,
                        jrows, jcols);
                return new BitmapDrawable(c.getResources(),
                        tfg != null ? tfg : bmp);
            } catch (Throwable t) {
                // 回落原图
            }
        }
        int shape = style;
        return shapedKeyed(c, a.icon, shape, a.pkg + "|" + shape + "|"
                + Prefs.iconStyle2() + "|" + Prefs.pattern()
                + "|" + jr + "," + jc + "," + jrows + "," + jcols,
                jr, jc, jrows, jcols);
    }

    /**
     * 原图统一蒙形 + 风格/纹路管线: 风格或纹路开启时走 StyleKit 全量重绘
     * (形状蒙形 + 风格 + 雕纹 + 收边), 否则仅形状蒙形 (快速路径);
     * cacheKey 命中直接复用 (滑杆拖动/切页 不重复渲染)。
     */
    public static Drawable shaped(Context c, Drawable icon, final int shape) {
        return shapedKeyed(c, icon, shape, null, 0, 0, 0, 0);
    }

    /** 蒙形 (v24 重载: 拼图按行列排版咬合) */
    public static Drawable shaped(Context c, Drawable icon, final int shape,
                                  int jr, int jc, int jrows, int jcols) {
        return shapedKeyed(c, icon, shape, null, jr, jc, jrows, jcols);
    }

    /**
     * 用户自备图片图标 (v34): 抠图透明 png / 导入图 原样蒙形 —— 不做
     * 遗留图标的 fillSquare 包围盒放大 (透明主体会被误判成字形小图
     * 放大裁切, 修 "添加抠图出来的应用图标显示错误");
     * 风格/纹路开启时仍走全管线。
     */
    private static Drawable shapedUserImage(Context c, Drawable icon,
                                            int jr, int jc,
                                            int jrows, int jcols) {
        int shape = 0;
        try {
            shape = Prefs.iconStyle();
        } catch (Throwable t) {
            shape = 0;
        }
        boolean plain = true;
        try {
            plain = Prefs.iconStyle2() == 0 && Prefs.pattern() == 0;
        } catch (Throwable t) {
            plain = true;
        }
        if (plain) {
            int plate = 0;
            try {
                plate = Prefs.pageColor(c, Prefs.curTab()) | 0xFF000000;
            } catch (Throwable t0) {
                plate = 0;
            }
            Bitmap b = StyleKit.launcherShape3(c, icon, shape, plate,
                    jr, jc, jrows, jcols, false);
            if (b != null) {
                return new BitmapDrawable(c.getResources(), b);
            }
        }
        return shaped(c, icon, shape, jr, jc, jrows, jcols);
    }

    /** 添加窗口专用恒定样式 (v34): 圆盘 + 无风格无纹路, 不随 样式属 变动 */
    public static Drawable shapedForAppPlain(Context c, App a) {
        try {
            if (a == null || a.icon == null) {
                return null;
            }
            return renderShaped(c, a.icon, 0, 0, 0, 0, 0, 0, 0);
        } catch (Throwable t) {
            return null;
        }
    }

    /** 添加窗口专用恒定样式 (Drawable 版, v34) */
    public static Drawable shapedPlain(Context c, Drawable d) {
        try {
            if (d == null) {
                return null;
            }
            return renderShaped(c, d, 0, 0, 0, 0, 0, 0, 0);
        } catch (Throwable t) {
            return null;
        }
    }

    private static final HashMap<String, Drawable> ICON_CACHE = new HashMap<String, Drawable>();

    private static Drawable shapedKeyed(Context c, Drawable icon, final int shape,
                                        String cacheKey,
                                        int jr, int jc, int jrows, int jcols) {
        if (icon == null) {
            return null;
        }
        int style = Prefs.iconStyle2();
        int pattern = Prefs.pattern();
        String key = cacheKey != null ? cacheKey : String.valueOf(System.identityHashCode(icon))
                + "|" + shape + "|" + style + "|" + pattern
                + "|" + jr + "," + jc + "," + jrows + "," + jcols;
        synchronized (ICON_CACHE) {
            Drawable hit = ICON_CACHE.get(key);
            if (hit != null) {
                return hit;
            }
        }
        Drawable out = renderShaped(c, icon, shape, style, pattern,
                jr, jc, jrows, jcols);
        synchronized (ICON_CACHE) {
            if (ICON_CACHE.size() >= 128) {
                ICON_CACHE.clear();
            }
            ICON_CACHE.put(key, out);
        }
        return out;
    }

    private static Drawable renderShaped(Context c, Drawable icon, int shape,
                                         int style, int pattern,
                                         int jr, int jc, int jrows, int jcols) {
        Bitmap src = null;
        try {
            final int size = iconPx(c);
            src = drawableToBitmap(icon, size);
            Bitmap out;
            int plate = 0;
            try {
                plate = Prefs.pageColor(c, Prefs.curTab()) | 0xFF000000;
            } catch (Throwable t0) {
                plate = 0;
            }
            if (style == 0 && pattern == 0) {
                // v28: Launcher3 式蒙形为主路 (复刻 iconloaderlib 全图标
                // 形状管线: 自适应双层 / 遗留图标盘上缩放 + 形状 Path 裁形)
                Bitmap l3 = StyleKit.launcherShape3(c, icon, shape, plate,
                        jr, jc, jrows, jcols);
                if (l3 != null) {
                    return new BitmapDrawable(c.getResources(), l3);
                }
            }
            out = StyleKit.transformSquare(src, shape, style, pattern, plate,
                    jr, jc, jrows, jcols);
            if (out == null && (style != 0 || pattern != 0)) {
                // 风格/纹路开启时蒙形失败 -> 退 Launcher3 式纯蒙形 (形状优先)
                out = StyleKit.launcherShape3(c, icon, shape, plate,
                        jr, jc, jrows, jcols);
            }
            if (out == null) {
                // v27: 直接蒙形兜底 —— 形状恒可见 (旧版回落原图,
                // "切形状有些应用不生效" 的一半来源)
                out = StyleKit.maskShape(src, shape, plate,
                        jr, jc, jrows, jcols);
            }
            if (out == null) {
                return icon;
            }
            return new BitmapDrawable(c.getResources(), out);
        } catch (Throwable t) {
            try {
                if (src != null) {
                    int plate = 0;
                    try {
                        plate = Prefs.pageColor(c, Prefs.curTab()) | 0xFF000000;
                    } catch (Throwable t0) {
                        plate = 0;
                    }
                    Bitmap m2 = StyleKit.maskShape(src, shape, plate,
                            jr, jc, jrows, jcols);
                    if (m2 != null) {
                        return new BitmapDrawable(c.getResources(), m2);
                    }
                }
            } catch (Throwable t2) {
                // 不崩
            }
            return icon;
        }
    }

    /**
     * drawable -> 指定尺寸方形位图 (v27 加固): 部分机型系统图标 drawable
     * 内含 HARDWARE 位图 (如 HyperOS 相机/游戏类), 直接画上软件画布抛
     * 异常 —— 蒙形管线整体失败回落原图, 形状切换对这类应用恒 "不生效"。
     * 现按层拆画: BitmapDrawable/AdaptiveIconDrawable 逐层把硬件位图
     * copy 回软件位图再绘, 恒产出可蒙形的软件位图。
     */
    private static Bitmap drawableToBitmap(Drawable d, int size) {
        Bitmap bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(bmp);
        Drawable m = d;
        try {
            m = d.mutate();
        } catch (Throwable tm) {
            m = d;
        }
        m.setBounds(0, 0, size, size);
        try {
            m.draw(cv);
            return bmp;
        } catch (Throwable t0) {
            // 硬件位图等不可软绘情形 -> 逐层回退
        }
        drawDrawableFallback(m, cv, size);
        return bmp;
    }

    /** 逐层软绘回退 (硬件位图 copy 回软件位图; 自适应图标拆底/前景层)
     *  v28: 包内可见 (StyleKit.launcherShape3 复刻管线同用) */
    static void drawDrawableFallback(Drawable d, Canvas cv, int size) {
        try {
            if (d instanceof android.graphics.drawable.AdaptiveIconDrawable) {
                android.graphics.drawable.AdaptiveIconDrawable ai =
                        (android.graphics.drawable.AdaptiveIconDrawable) d;
                Drawable[] layers = {ai.getBackground(), ai.getForeground()};
                for (Drawable ly : layers) {
                    if (ly == null) {
                        continue;
                    }
                    Drawable lm = ly;
                    try {
                        lm = ly.mutate();
                    } catch (Throwable t) {
                        lm = ly;
                    }
                    lm.setBounds(0, 0, size, size);
                    try {
                        lm.draw(cv);
                    } catch (Throwable t2) {
                        drawBitmapLayerSoft(lm, cv, size);
                    }
                }
                return;
            }
            drawBitmapLayerSoft(d, cv, size);
        } catch (Throwable tEnd) {
            // 放弃: 空位图 (上层回落首字牌)
        }
    }

    /** 单层软绘: BitmapDrawable 内的硬件位图 copy 回 ARGB_8888 再画 */
    private static void drawBitmapLayerSoft(Drawable d, Canvas cv, int size) {
        try {
            if (!(d instanceof android.graphics.drawable.BitmapDrawable)) {
                return;
            }
            Bitmap hb = ((android.graphics.drawable.BitmapDrawable) d)
                    .getBitmap();
            if (hb == null) {
                return;
            }
            Bitmap soft = hb.getConfig() == Bitmap.Config.HARDWARE
                    ? hb.copy(Bitmap.Config.ARGB_8888, false) : hb;
            if (soft == null) {
                return;
            }
            Paint bp = new Paint(Paint.ANTI_ALIAS_FLAG
                    | Paint.FILTER_BITMAP_FLAG);
            cv.drawBitmap(soft, null,
                    new android.graphics.Rect(0, 0, size, size), bp);
        } catch (Throwable t) {
            // 不崩
        }
    }

    public static int iconPx(Context c) {
        return Math.max(48, Math.round(64 * c.getResources().getDisplayMetrics().density));
    }

    // ================= 创建协议快捷方式 (系统选择器 -> 意图项) =================

    private static File iconDir(Context c) {
        File d = new File(c.getFilesDir(), "sci");
        if (!d.exists()) {
            d.mkdirs();
        }
        return d;
    }

    /** 项键 -> 图标文件 (FNV-1a 64 位, 稳定命名) */
    private static File iconFile(Context c, String key) {
        long h = 0xCBF29CE484222325L;
        for (int i = 0; i < key.length(); i++) {
            h ^= (byte) key.charAt(i);
            h *= 0x100000001B3L;
        }
        return new File(iconDir(c), Long.toHexString(h) + ".png");
    }

    /**
     * 加入一条创建协议快捷方式 (与参照底包同协议):
     * EXTRA_SHORTCUT_INTENT / NAME / ICON(Bitmap) / ICON_RESOURCE。
     * 图标持久化到 filesDir/sci (Bitmap 直存; IconResource 解包后存);
     * 返回项键 ("i:名|意图Uri"), 失败 = null。
     */
    public static String addCreatedShortcut(Context c, int page, String name,
                                            Intent launch, Object iconBitmap,
                                            Object iconResource) {
        try {
            if (launch == null) {
                return null;
            }
            if (name == null || name.trim().length() == 0) {
                name = "快捷方式";
            }
            name = name.trim().replace('|', '/').replace('\n', ' ');
            String key = "i:" + name + "|" + launch.toUri(0);
            Drawable d = null;
            if (iconBitmap instanceof android.graphics.Bitmap) {
                d = new BitmapDrawable(c.getResources(),
                        (android.graphics.Bitmap) iconBitmap);
            } else if (iconResource instanceof Intent.ShortcutIconResource) {
                try {
                    Intent.ShortcutIconResource ir =
                            (Intent.ShortcutIconResource) iconResource;
                    android.content.res.Resources r = c.getPackageManager()
                            .getResourcesForApplication(ir.packageName);
                    int id = r.getIdentifier(ir.resourceName, "drawable",
                            ir.packageName);
                    d = id != 0 ? r.getDrawable(id) : null;
                } catch (Throwable t2) {
                    d = null;
                }
            }
            if (d != null) {
                saveIconPng(c, key, drawableToBitmap(d, 192));
            }
            addItem(c, page, key, Prefs.matrixRows(), Prefs.matrixCols());
            return key;
        } catch (Throwable t) {
            return null;
        }
    }

    private static void saveIconPng(Context c, String key, android.graphics.Bitmap bmp) {
        try {
            FileOutputStream fo = new FileOutputStream(iconFile(c, key));
            bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, fo);
            fo.close();
        } catch (Throwable t) {
            // 图标存失败仅回落首字牌
        }
    }

    /**
     * 网页项身份抓取 (v30 起; v39 改为描述): 后台取 网站描述
     * (meta description / og:description, 无则 <title>) + 图标
     * (HTML icon link -> /favicon.ico -> 谷歌 s2 镜像)。
     * v39: 描述落 dg_item_desc_ 显示在名称下, 不再覆盖名称
     * (保留用户所取 / 浏览器书签所带名称)。
     */
    public static void fetchWebIdentityAsync(final Context c, final String key,
                                             final String url,
                                             final Runnable onDone) {
        fetchWebIdentityAsync(c, key, url, onDone, true);
    }

    /** withIcon=false: 只识别描述, 保留既有图标 (浏览器书签自带图标不被覆盖) */
    public static void fetchWebIdentityAsync(final Context c, final String key,
                                             final String url,
                                             final Runnable onDone,
                                             final boolean withIcon) {
        new Thread(new Runnable() {
            @Override
            public void run() {
                final boolean ok = fetchWebIdentitySync(c, key, url, withIcon);
                if (ok && c instanceof android.app.Activity) {
                    ((android.app.Activity) c).runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            try {
                                AppRepo.invalidate();
                                if (onDone != null) {
                                    onDone.run();
                                }
                            } catch (Throwable t) {
                                // 不崩
                            }
                        }
                    });
                }
            }
        }).start();
    }

    /** 同步抓取 (补抓队列复用): 描述 + 可选图标; 返回是否取到 */
    static boolean fetchWebIdentitySync(Context c, String key, String url,
                                        boolean withIcon) {
        boolean gotAny = false;
        try {
            String host = url.replaceFirst("^https?://", "")
                    .replaceAll("/.*$", "");
            byte[] html = httpGet(url, 96 * 1024);
            String page = html != null ? new String(html,
                    java.nio.charset.StandardCharsets.UTF_8) : null;
            // 描述: meta description / og:description, 无则 <title>
            String desc = page != null ? metaDescription(page) : "";
            if (desc == null || desc.length() == 0) {
                if (page != null) {
                    java.util.regex.Matcher tm = java.util.regex.Pattern
                            .compile("<title[^>]*>(.*?)</title>",
                                    java.util.regex.Pattern.CASE_INSENSITIVE
                                            | java.util.regex.Pattern.DOTALL)
                            .matcher(page);
                    if (tm.find() && tm.group(1) != null) {
                        desc = cleanDesc(tm.group(1));
                    }
                }
            }
            if (desc != null) {
                desc = cleanDesc(desc);
                if (desc.length() > 0) {
                    Prefs.setItemDesc(key, desc);
                    gotAny = true;
                }
            }
            // 图标: 页内 <link rel=..icon..> 逐标签扫描 (免正则转义)
            android.graphics.Bitmap icon = null;
            if (withIcon) {
                if (page != null) {
                    String low = page.toLowerCase();
                    int li = 0;
                    while (icon == null) {
                        int lt = low.indexOf("<link", li);
                        if (lt < 0) {
                            break;
                        }
                        int gt = low.indexOf('>', lt);
                        if (gt < 0) {
                            break;
                        }
                        String tag = page.substring(lt, gt + 1);
                        String tlow = tag.toLowerCase();
                        li = gt + 1;
                        if (!tlow.contains("rel=")
                                || !tlow.contains("icon")
                                || tlow.contains("shortcut")) {
                            continue;
                        }
                        String href = attr(tag, "href");
                        if (href == null || href.length() == 0) {
                            continue;
                        }
                        if (href.startsWith("//")) {
                            href = "https:" + href;
                        } else if (href.startsWith("/")) {
                            href = origin(url) + href;
                        } else if (!href.startsWith("http")) {
                            href = origin(url) + "/" + href;
                        }
                        byte[] ib = httpGet(href, 256 * 1024);
                        if (ib != null) {
                            icon = android.graphics.BitmapFactory
                                    .decodeByteArray(ib, 0, ib.length);
                        }
                    }
                }
                if (icon == null) {
                    byte[] ib = httpGet(origin(url) + "/favicon.ico",
                            256 * 1024);
                    if (ib != null) {
                        icon = android.graphics.BitmapFactory
                                .decodeByteArray(ib, 0, ib.length);
                    }
                }
                if (icon == null) {
                    byte[] ib = httpGet(
                            "https://www.google.com/s2/favicons?sz=128&domain="
                                    + host, 256 * 1024);
                    if (ib != null) {
                        icon = android.graphics.BitmapFactory
                                .decodeByteArray(ib, 0, ib.length);
                    }
                }
                if (icon != null && icon.getWidth() >= 16) {
                    int side = Math.max(icon.getWidth(), icon.getHeight());
                    android.graphics.Bitmap sq = Bitmap.createBitmap(
                            side, side, Bitmap.Config.ARGB_8888);
                    Canvas sc = new Canvas(sq);
                    sc.drawBitmap(icon, (side - icon.getWidth()) / 2f,
                            (side - icon.getHeight()) / 2f, null);
                    saveIconPng(c, key, sq);
                    gotAny = true;
                }
            }
        } catch (Throwable t) {
            // 抓取失败保持通用地球与链接名
        }
        return gotAny;
    }

    /** meta description / og:description 提取 (v39) */
    static String metaDescription(String page) {
        if (page == null) {
            return "";
        }
        try {
            String low = page.toLowerCase();
            int li = 0;
            while (true) {
                int lt = low.indexOf("<meta", li);
                if (lt < 0) {
                    break;
                }
                int gt = page.indexOf('>', lt);
                if (gt < 0) {
                    break;
                }
                String tag = page.substring(lt, gt + 1);
                String tlow = tag.toLowerCase();
                li = gt + 1;
                if (!tlow.contains("description")) {
                    continue;
                }
                boolean named = tlow.contains("name=\"description\"")
                        || tlow.contains("name=description")
                        || tlow.contains("name='description'")
                        || tlow.contains("property=\"og:description\"")
                        || tlow.contains("property=og:description")
                        || tlow.contains("property='og:description'");
                if (!named) {
                    continue;
                }
                String content = attr(tag, "content");
                if (content != null && content.trim().length() > 0) {
                    return content;
                }
            }
        } catch (Throwable t) {
            // 无描述
        }
        return "";
    }

    /** 简易 HTML 属性提取 (name="v" / name='v' / name=v) */
    private static String attr(String tag, String name) {
        try {
            int i = tag.toLowerCase().indexOf(name + "=");
            if (i < 0) {
                return null;
            }
            String rest = tag.substring(i + name.length() + 1).trim();
            if (rest.startsWith("\"")) {
                int e = rest.indexOf('"', 1);
                return e > 0 ? rest.substring(1, e) : null;
            }
            if (rest.startsWith("'")) {
                int e = rest.indexOf('\'', 1);
                return e > 0 ? rest.substring(1, e) : null;
            }
            int e = rest.indexOf('>');
            return e > 0 ? rest.substring(0, e).trim() : rest.trim();
        } catch (Throwable t) {
            return null;
        }
    }

    /** 链接 origin (scheme://host) */
    private static String origin(String url) {
        int i = url.indexOf('/', url.indexOf("//") + 2);
        return i > 0 ? url.substring(0, i) : url;
    }

    /** 标题清洗: 去标签内嵌套/实体/换行, 截 24 字 */
    private static String cleanTitle(String raw) {
        if (raw == null) {
            return "";
        }
        String t = raw.replaceAll("(?is)<[^>]+>", " ").trim();
        t = t.replace("&amp;", "&").replace("&lt;", "<")
                .replace("&gt;", ">").replace("&quot;", "\"")
                .replace("&#39;", "'").replace("&nbsp;", " ")
                .replace("\r", " ").replace("\n", " ").replace("\t", " ");
        t = t.replaceAll(" {2,}", " ").trim();
        if (t.length() > 24) {
            t = t.substring(0, 24);
        }
        return t.replace('|', '/');
    }

    /** 描述清洗 (v39): 去标签/实体/换行, 截 48 字 (显示在名称下) */
    private static String cleanDesc(String raw) {
        if (raw == null) {
            return "";
        }
        String t = raw.replaceAll("(?is)<[^>]+>", " ").trim();
        t = t.replace("&amp;", "&").replace("&lt;", "<")
                .replace("&gt;", ">").replace("&quot;", "\"")
                .replace("&#39;", "'").replace("&nbsp;", " ")
                .replace("&#x27;", "'").replace("&middot;", "·")
                .replace("\r", " ").replace("\n", " ").replace("\t", " ");
        t = t.replaceAll(" {2,}", " ").trim();
        if (t.length() > 48) {
            t = t.substring(0, 48);
        }
        return t.replace('|', '/');
    }

    /** 小额 HTTP GET (UA 浏览器, 限时, 限量) */
    /** HTTP GET (v41: 包内开放 —— AiKit 抓网页文本摘录复用) */
    static byte[] httpGet(String url, int cap) {
        try {
            java.net.HttpURLConnection conn = (java.net.HttpURLConnection)
                    new java.net.URL(url).openConnection();
            conn.setConnectTimeout(6000);
            conn.setReadTimeout(6000);
            conn.setInstanceFollowRedirects(true);
            conn.setRequestProperty("User-Agent",
                    "Mozilla/5.0 (Linux; Android) AppleWebKit/537.36");
            int code = conn.getResponseCode();
            if (code != 200) {
                conn.disconnect();
                return null;
            }
            java.io.InputStream in = conn.getInputStream();
            java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            int total = 0;
            while ((n = in.read(buf)) > 0 && total < cap) {
                bo.write(buf, 0, n);
                total += n;
            }
            in.close();
            conn.disconnect();
            return bo.toByteArray();
        } catch (Throwable t) {
            return null;
        }
    }

    // ================= 备份图标 (filesDir/sci 内 PNG 以项键哈希命名, 随设定一起走) =================

    /**
     * 备份 JSON (设定 + 图标 base64): 图标在 "__icons__" 对象,
     * 文件名 = 项键哈希。v44: 备份不再携带字体文件 (v38 曾以 "__fonts__"
     * 随档 base64, 自设字体动辄数 MB 把备份撑得又大又慢) —— 字体回落
     * 规则不变: 预设字体随系统/内置规则就位 (v45 起无内置字体预设),
     * 自设字体档名在而文件不在时恒回落默认体; 旧备份档内的 "__fonts__"
     * 恢复时仍兼容读取。
     */
    public static String backupJsonWithIcons(Context c) {
        String base = Prefs.exportJson();
        try {
            org.json.JSONObject o = new org.json.JSONObject(base);
            org.json.JSONObject ic = new org.json.JSONObject();
            File dir = iconDir(c);
            File[] fs = dir.listFiles();
            if (fs != null) {
                for (File f : fs) {
                    if (f == null || !f.getName().endsWith(".png")) {
                        continue;
                    }
                    try {
                        FileInputStream in = new FileInputStream(f);
                        byte[] buf = new byte[(int) f.length()];
                        int n = 0;
                        while (n < buf.length) {
                            int r = in.read(buf, n, buf.length - n);
                            if (r < 0) {
                                break;
                            }
                            n += r;
                        }
                        in.close();
                        ic.put(f.getName(), android.util.Base64.encodeToString(
                                buf, android.util.Base64.NO_WRAP));
                    } catch (Throwable t2) {
                        // 单枚失败跳过
                    }
                }
            }
            if (ic.length() > 0) {
                o.put("__icons__", ic);
            }
            // v44: 字体文件不再随档 (自设字体动辄数 MB, 备份又大又慢);
            // 字体回落规则见方法注释, 旧档 "__fonts__" 恢复仍兼容
            return o.toString();
        } catch (Throwable t) {
            return base;
        }
    }

    /** 从备份 JSON 恢复图标 + 字体 (图标写回 filesDir/sci, 字体写回
     *  filesDir/fonts 并把 dg_font_files 内同名旧路径重写为新路径;
     *  文件名与项键哈希/档内名一致) */
    public static void importIconsJson(Context c, String json) {
        try {
            org.json.JSONObject o = new org.json.JSONObject(json);
            org.json.JSONObject ic = o.optJSONObject("__icons__");
            if (ic != null) {
                java.util.Iterator<String> it = ic.keys();
                File dir = iconDir(c);
                while (it.hasNext()) {
                    String nm = it.next();
                    if (nm == null || !nm.endsWith(".png")) {
                        continue;
                    }
                    try {
                        byte[] b = android.util.Base64.decode(ic.getString(nm),
                                android.util.Base64.NO_WRAP);
                        FileOutputStream fo = new FileOutputStream(new File(dir, nm));
                        fo.write(b);
                        fo.close();
                    } catch (Throwable t2) {
                        // 单枚失败跳过
                    }
                }
            }
            // v38: 字体文件恢复 (同名写回 fonts 目录, 再重写路径键)
            try {
                org.json.JSONObject fo = o.optJSONObject("__fonts__");
                if (fo != null && fo.length() > 0) {
                    File fdir = new File(c.getFilesDir(), "fonts");
                    if (!fdir.exists()) {
                        fdir.mkdirs();
                    }
                    java.util.HashMap<String, String> got = new java.util.HashMap<String, String>();
                    java.util.Iterator<String> ft = fo.keys();
                    while (ft.hasNext()) {
                        String nm = ft.next();
                        if (nm == null || nm.indexOf('/') >= 0) {
                            continue;
                        }
                        String low = nm.toLowerCase();
                        if (!low.endsWith(".ttf") && !low.endsWith(".otf")) {
                            continue;
                        }
                        try {
                            byte[] b = android.util.Base64.decode(
                                    fo.getString(nm), android.util.Base64.NO_WRAP);
                            File dst = new File(fdir, nm);
                            FileOutputStream fo2 = new FileOutputStream(dst);
                            fo2.write(b);
                            fo2.close();
                            got.put(nm, dst.getAbsolutePath());
                        } catch (Throwable t2) {
                            // 单枚失败跳过
                        }
                    }
                    if (!got.isEmpty()) {
                        rewriteFontPaths(got);
                    }
                }
            } catch (Throwable tF) {
                // 字体段失败不影响设定/图标
            }
        } catch (Throwable t) {
            // 无图标段 = 忽略
        }
    }

    /** v38: dg_font_files 内文件名命中恢复字体的旧路径 -> 重写为新绝对路径 */
    private static void rewriteFontPaths(java.util.HashMap<String, String> got) {
        try {
            org.json.JSONArray fa = new org.json.JSONArray(
                    Prefs.fontFilesJsonPublic());
            boolean ch = false;
            for (int i = 0; i < fa.length(); i++) {
                String p = fa.optString(i, "");
                if (p == null || p.length() == 0) {
                    continue;
                }
                String hit = got.get(new File(p).getName());
                if (hit != null && !hit.equals(p)) {
                    fa.put(i, hit);
                    ch = true;
                }
            }
            if (ch) {
                Prefs.fontFilesJsonPublic(fa.toString());
            }
        } catch (Throwable t) {
            // 不崩
        }
    }

    /**
     * v38: 剪贴板导出紧凑载荷 —— __icons__ 内图标重编码为 ≤128px WebP/PNG,
     * 体积从数 MB 缩到百 KB 级, 剪贴板 binder 事务 (~1MB) 内恒可直投。
     * 仅压缩通道使用; 备份按钮 / 文件兜底仍用全尺寸原档。失败返回 null。
     */
    public static String compactClipJson(String json) {
        try {
            org.json.JSONObject o = new org.json.JSONObject(json);
            org.json.JSONObject ic = o.optJSONObject("__icons__");
            if (ic == null || ic.length() == 0) {
                return json;
            }
            org.json.JSONObject ni = new org.json.JSONObject();
            java.util.Iterator<String> it = ic.keys();
            while (it.hasNext()) {
                String nm = it.next();
                try {
                    byte[] b = android.util.Base64.decode(ic.getString(nm),
                            android.util.Base64.NO_WRAP);
                    android.graphics.Bitmap bmp =
                            android.graphics.BitmapFactory.decodeByteArray(
                                    b, 0, b.length);
                    if (bmp == null) {
                        ni.put(nm, ic.getString(nm));    // 解不开 = 原样保留
                        continue;
                    }
                    int ms = Math.max(bmp.getWidth(), bmp.getHeight());
                    if (ms > 128) {
                        float k = 128f / ms;
                        bmp = android.graphics.Bitmap.createScaledBitmap(bmp,
                                Math.max(1, Math.round(bmp.getWidth() * k)),
                                Math.max(1, Math.round(bmp.getHeight() * k)),
                                true);
                    }
                    java.io.ByteArrayOutputStream bo =
                            new java.io.ByteArrayOutputStream();
                    boolean ok = bmp.compress(
                            android.graphics.Bitmap.CompressFormat.WEBP, 78, bo);
                    if (!ok || bo.size() <= 0) {
                        bo.reset();
                        bmp.compress(android.graphics.Bitmap.CompressFormat.PNG,
                                100, bo);
                    }
                    ni.put(nm, android.util.Base64.encodeToString(
                            bo.toByteArray(), android.util.Base64.NO_WRAP));
                } catch (Throwable t2) {
                    try {
                        ni.put(nm, ic.getString(nm));    // 单枚失败原样保留
                    } catch (Throwable t3) {
                        // 极端情况丢弃该枚
                    }
                }
            }
            o.put("__icons__", ni);
            return o.toString();
        } catch (Throwable t) {
            return null;
        }
    }

    // ================= 旧启动器备份导入 (v28: gzip XML 档) =================

    /** 导入结果 (供提示) */
    public static final class LegacyImportResult {
        public int apps;
        public int shortcuts;
        public int icons;
        public int pages;
        public int skipped;
        public String note = "";
    }

    /**
     * 导入旧启动器备份 (gzip 压缩 XML): 档根 &lt;body&gt;, 子节点 &lt;entry&gt;
     * 以子元素承载字段 —— 普通项 = group/key/type/value, 图标项 =
     * group=icons / key=图标名 / icon=大写十六进制 PNG 字节流。
     * 页组 apps / apps1 / apps2… (页序 = 数字); 项键形如 "xx-…" (第 3 字符
     * 为 '-'; sc- 快捷方式 cu- 自建 fl- 文件夹 s2- 双开), 项值以 "|#" 分隔
     * 多条, 每条以 "|" 分字段, 首字段 = 图标名。
     * 只导入: 应用 / 快捷方式 (统一落 "i:名|意图Uri" 创建协议项, 保名称
     * 与图标) + 各页页色 (宽谱口径识别)。文件夹/空壳不可解析项跳过。
     * 图标写入 filesDir/sci (项键 FNV 哈希命名, 与舷窗自有备份同机制)。
     */
    public static LegacyImportResult importLegacyBackup(Context c, byte[] data) {
        LegacyImportResult res = new LegacyImportResult();
        try {
            // 1) 解压 (0x1F8B = gzip; 否则按纯 XML 容错)
            java.io.InputStream in = new java.io.ByteArrayInputStream(data);
            if (data.length > 2 && (data[0] & 0xFF) == 0x1F
                    && (data[1] & 0xFF) == 0x8B) {
                in = new java.util.zip.GZIPInputStream(in);
            }
            // 2) 解析 entry 表
            ArrayList<HashMap<String, String>> entries =
                    new ArrayList<HashMap<String, String>>();
            org.xmlpull.v1.XmlPullParser xp = android.util.Xml.newPullParser();
            xp.setInput(in, java.nio.charset.StandardCharsets.UTF_8.name());
            HashMap<String, String> cur = null;
            String textTag = null;
            int ev = xp.getEventType();
            while (ev != org.xmlpull.v1.XmlPullParser.END_DOCUMENT) {
                if (ev == org.xmlpull.v1.XmlPullParser.START_TAG) {
                    String nm = xp.getName();
                    if ("entry".equals(nm)) {
                        cur = new HashMap<String, String>();
                    }
                    textTag = cur != null ? nm : null;
                } else if (ev == org.xmlpull.v1.XmlPullParser.TEXT
                        && textTag != null && cur != null) {
                    String t = xp.getText();
                    if (t != null && t.length() > 0) {
                        String old = cur.get(textTag);
                        cur.put(textTag, old == null ? t : old + t);
                    }
                } else if (ev == org.xmlpull.v1.XmlPullParser.END_TAG) {
                    String nm = xp.getName();
                    if ("entry".equals(nm) && cur != null) {
                        entries.add(cur);
                        cur = null;
                    }
                    textTag = null;
                }
                ev = xp.next();
            }
            try {
                in.close();
            } catch (Throwable t0) {
                // 忽略
            }
            if (entries.isEmpty()) {
                return null;
            }
            // 3) 图标表 + 组内项收集
            HashMap<String, byte[]> iconMap = new HashMap<String, byte[]>();
            for (HashMap<String, String> e : entries) {
                if ("icons".equals(e.get("group"))) {
                    // v29 修: 旧档 entry 为嵌套子元素, 十六进制 PNG 在
                    // <value> 里 (v28 误取 <icon>, 图标恒 0 枚的根因)
                    String hexv = e.get("value");
                    if (hexv == null || hexv.length() == 0) {
                        hexv = e.get("icon");
                    }
                    if (hexv != null && hexv.length() >= 2) {
                        byte[] b = hexBytes(hexv);
                        if (b != null) {
                            iconMap.put(e.get("key"), b);
                        }
                    }
                }
            }
            // 全局设定值 (页色候选)
            HashMap<String, String> settings = new HashMap<String, String>();
            for (HashMap<String, String> e : entries) {
                String g = e.get("group");
                if (g == null || "settings".equals(g)) {
                    String k = e.get("key");
                    String v = e.get("value");
                    if (k != null && v != null) {
                        settings.put(k, v);
                    }
                }
            }
            // 4) 各页项 (apps = 页0, apps1 = 页1 …)
            HashMap<Integer, ArrayList<String[]>> tabs =
                    new HashMap<Integer, ArrayList<String[]>>();
            int maxTab = -1;
            for (HashMap<String, String> e : entries) {
                String g = e.get("group");
                if (g == null || !g.startsWith("apps")) {
                    continue;
                }
                int ti = 0;
                try {
                    ti = g.length() > 4 ? Integer.parseInt(g.substring(4)) : 0;
                } catch (Throwable t1) {
                    continue;
                }
                String key = e.get("key");
                String val = e.get("value");
                // v29 修: 旧档每个 entry = 一项, 值形如
                // "<两字前缀>-<组件>|#<名称>[|#...]" —— 校验与拆分都以
                // value 为准 (v28 误校验 key.charAt(2), 全部项被跳过,
                // "档内无页项组" 的根因)
                if (val == null || val.trim().length() == 0) {
                    continue;
                }
                ArrayList<String[]> list = tabs.get(ti);
                if (list == null) {
                    list = new ArrayList<String[]>();
                    tabs.put(ti, list);
                }
                list.add(new String[]{key == null ? "" : key, val});
                maxTab = Math.max(maxTab, ti);
            }
            if (maxTab < 0) {
                res.note = "档内无页项组";
                return res;
            }
            // 5) 落页: 追加到现有页之后 (不动当前排布)
            int base = Prefs.pageCount();
            int want = base + (maxTab + 1);
            if (want > base) {
                Prefs.pageCount(want);
            }
            PackageManager pm = c.getPackageManager();
            for (int ti = 0; ti <= maxTab; ti++) {
                int page = base + ti;
                ArrayList<String> keys = new ArrayList<String>();
                ArrayList<String[]> items = tabs.get(ti);
                if (items != null) {
                    for (String[] pair : items) {
                        String key0 = pair[0];
                        String seg = pair[1];
                        // v29 修: 旧档项值 = "<两字前缀>-<组件>|#<名称>";
                        // 组件在首个 |# 之前, 名称紧随其后 (旧版按 |# 分条
                        // 再按 | 分字段, 方向整个反了)
                        String comp;
                        String label;
                        int cut = seg.indexOf("|#");
                        if (cut > 0) {
                            comp = seg.substring(0, cut);
                            label = seg.substring(cut + 2);
                            int c2 = label.indexOf("|#");
                            if (c2 >= 0) {
                                label = label.substring(0, c2);
                            }
                        } else {
                            int bar = seg.indexOf('|');
                            if (bar > 0) {
                                comp = seg.substring(0, bar);
                                label = seg.substring(bar + 1);
                            } else {
                                comp = seg;
                                label = "";
                            }
                        }
                        int bar2 = label.indexOf('|');
                        if (bar2 >= 0) {
                            label = label.substring(0, bar2);
                        }
                        // 剥两字前缀 ("XX-" 形态; charAt(2) == '-')
                        String compClean = comp;
                        if (compClean.length() > 3 && compClean.charAt(2) == '-') {
                            compClean = compClean.substring(3);
                        }
                        String iconKey = comp;
                        String pkg = looksLikeComponent(compClean)
                                ? compClean : null;
                        label = label == null ? "" : label.trim();
                        if (key0.startsWith("fl-")) {
                            res.skipped++;               // 文件夹不导入
                            continue;
                        }
                        Intent launch = null;
                        if (pkg != null) {
                            String fp = pkg;
                            int slash = fp.indexOf('/');
                            if (slash > 0) {
                                fp = fp.substring(0, slash);
                            }
                            try {
                                launch = pm.getLaunchIntentForPackage(fp);
                            } catch (Throwable t2) {
                                launch = null;
                            }
                        }
                        if (launch == null) {
                            res.skipped++;               // 组件不可解析
                            continue;
                        }
                        boolean isShort = key0.startsWith("sc-")
                                || key0.startsWith("cu-");
                        String name = (label.length() > 0 ? label : pkgOf(pkg))
                                .replace('|', '/').replace('\n', ' ');
                        String itemKey = "i:" + name + "|"
                                + launch.toUri(0);
                        byte[] png = iconMap.get(iconKey);
                        if (png == null && compClean != null) {
                            png = iconMap.get(compClean);
                        }
                        if (png == null && pkg != null) {
                            png = iconMap.get(pkg);
                        }
                        if (png != null) {
                            try {
                                Bitmap b = BitmapFactory.decodeByteArray(
                                        png, 0, png.length);
                                if (b != null) {
                                    saveIconPng(c, itemKey, b);
                                    res.icons++;
                                }
                            } catch (Throwable t3) {
                                // 单枚图标失败跳过
                            }
                        }
                        if (keys.contains(itemKey)) {
                            continue;
                        }
                        keys.add(itemKey);
                        if (isShort) {
                            res.shortcuts++;
                        } else {
                            res.apps++;
                        }
                    }
                }
                Prefs.pageItemsCommit(page, join(keys));
                // 页色: 组内 color 键优先, 全局 bgColor* 兑底 (宽谱口径)
                // v37: long 口径 + found 标记 (不透明色 int 恒负, 不得用
                // "col < 0" 判有效性 —— 旧版这里同样被符号位坑过)
                int col = -1;
                boolean colFound = false;
                for (HashMap<String, String> e : entries) {
                    String g = e.get("group");
                    String k = e.get("key") == null ? "" : e.get("key");
                    String v = e.get("value");
                    if (v == null || v.length() == 0) {
                        continue;
                    }
                    boolean sameGroup = g != null
                            && g.equals("apps" + (ti == 0 ? "" : ti));
                    boolean colorKey = k.toLowerCase().contains("color")
                            || k.toLowerCase().startsWith("bg");
                    if (sameGroup && colorKey && !colFound) {
                        long q = Palette.parseColorAnyL(v);
                        if (q != -1L) {
                            col = (int) q;
                            colFound = true;
                        }
                    }
                }
                if (!colFound && ti == 0) {
                    for (String k : new String[]{"bgColorLight",
                            "bgColorDark", "bgColorTransparent"}) {
                        String v = settings.get(k);
                        if (v != null && !colFound) {
                            long q = Palette.parseColorAnyL(v);
                            if (q != -1L) {
                                col = (int) q;
                                colFound = true;
                            }
                        }
                    }
                }
                if (colFound) {
                    Prefs.pageColor(page, col);
                    res.pages++;
                }
            }
            AppRepo.invalidate();
            return res;
        } catch (Throwable t) {
            res.note = String.valueOf(t);
            return res;
        }
    }

    /** ASCII 点分组件/包名形态 (com.example[.x][/Class]) */
    private static boolean looksLikeComponent(String s) {
        if (s == null || s.length() < 3) {
            return false;
        }
        String head = s;
        int slash = s.indexOf('/');
        if (slash > 0) {
            head = s.substring(0, slash);
        }
        return head.matches("[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z0-9_]+)+");
    }

    private static String pkgOf(String pkg) {
        int slash = pkg == null ? -1 : pkg.indexOf('/');
        return slash > 0 ? pkg.substring(0, slash) : pkg;
    }

    /** 大写十六进制流 -> 字节 (旧档图标编码; 容错空白) */
    private static byte[] hexBytes(String s) {
        try {
            String t = s.trim().toUpperCase();
            int n = t.length() / 2;
            byte[] out = new byte[n];
            for (int i = 0; i < n; i++) {
                out[i] = (byte) Integer.parseInt(
                        t.substring(i * 2, i * 2 + 2), 16);
            }
            return out;
        } catch (Throwable t) {
            return null;
        }
    }

    /** 创建协议项图标: 持久化 PNG 优先, 缺图回落首字牌位图 */
    private static android.graphics.Bitmap intentIconBitmap(Context c, Item it) {
        try {
            File f = iconFile(c, it.key);
            if (f.exists()) {
                FileInputStream in = new FileInputStream(f);
                android.graphics.Bitmap b = android.graphics.BitmapFactory
                        .decodeStream(in);
                in.close();
                if (b != null) {
                    return b;
                }
            }
        } catch (Throwable t) {
            // 回落
        }
        // 首字牌位图 (圆角方块 + 白字)
        try {
            int size = 96;
            android.graphics.Bitmap b = android.graphics.Bitmap.createBitmap(
                    size, size, android.graphics.Bitmap.Config.ARGB_8888);
            Canvas cv = new Canvas(b);
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            p.setColor(0xFF5E7A96);
            float r = size * 0.22f;
            cv.drawRoundRect(new RectF(0, 0, size, size), r, r, p);
            p.setColor(0xFFF5F8FB);
            p.setTextSize(size * 0.52f);
            p.setTextAlign(Paint.Align.CENTER);
            p.setTypeface(Typeface.DEFAULT_BOLD);
            Paint.FontMetrics fm = p.getFontMetrics();
            float ty = size / 2f - (fm.ascent + fm.descent) / 2f;
            cv.drawText(firstGlyph(it.label), size / 2f, ty, p);
            return b;
        } catch (Throwable t) {
            return null;
        }
    }

    /** 网页项图标: 形状底 + 地球 (经纬线) */
    private static Bitmap webBitmap(Context c, int style) {
        return webBitmap(c, style, 0, 0, 0, 0);
    }

    /** 网页项图标 (v24 重载: 拼图按行列排版咬合) */
    private static Bitmap webBitmap(Context c, int style,
                                    int jr, int jc, int jrows, int jcols) {
        int size = iconPx(c);
        Bitmap bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(bmp);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        Path clip = new Path();
        Glyphs.shapePath(clip, size, style, jr, jc, jrows, jcols);
        cv.save();
        cv.clipPath(clip);
        p.setColor(0xFF4A90D9);
        cv.drawRect(0, 0, size, size, p);
        p.setColor(0xFFF4F8FC);
        p.setStyle(Paint.Style.STROKE);
        float stw = size * 0.06f;
        p.setStrokeWidth(stw);
        float r = size * 0.26f;
        float cx = size / 2f;
        float cy = size / 2f;
        cv.drawCircle(cx, cy, r, p);
        cv.drawOval(new RectF(cx - r * 0.42f, cy - r, cx + r * 0.42f, cy + r), p);
        cv.drawLine(cx - r, cy, cx + r, cy, p);
        cv.drawLine(cx - r * 0.78f, cy - r * 0.52f, cx + r * 0.78f, cy - r * 0.52f, p);
        cv.drawLine(cx - r * 0.78f, cy + r * 0.52f, cx + r * 0.78f, cy + r * 0.52f, p);
        cv.restore();
        // v32: 像素级收边兑底 (clipPath 失效机型恒按形状出图)
        Bitmap tw = StyleKit.trimToShape(bmp, style, jr, jc, jrows, jcols);
        return tw != null ? tw : bmp;
    }

    private static int dominantOf(Context c, Drawable d) {
        try {
            int size = 48;
            Bitmap b = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
            Canvas cv = new Canvas(b);
            Drawable m = d.mutate();
            m.setBounds(0, 0, size, size);
            m.draw(cv);
            int col = Palette.dominantColor(b);
            b.recycle();
            return col;
        } catch (Throwable t) {
            return 0xFF4A90D9;
        }
    }

    /** 首个字形 (CJK / 拉丁首字; 表情取整码点) */
    public static String firstGlyph(String s) {
        if (s == null || s.isEmpty()) {
            return "?";
        }
        int cp = s.codePointAt(0);
        return new String(Character.toChars(cp));
    }

    /** 应用包名 (用于前景覆盖键) */
    public static String pkgOf(Item it) {
        return it == null ? null : it.pkg;
    }

    /** 全部页中是否已含某项键 */
    public static boolean anyPageHas(String key) {
        for (int p = 0; p < Prefs.pageCount(); p++) {
            for (String ln : Prefs.pageItems(p).split("\\n")) {
                if (ln.trim().equals(key)) {
                    return true;
                }
            }
        }
        return false;
    }

    /** 页显式项数 */
    public static int explicitCount(int page) {
        String s = Prefs.pageItems(page).trim();
        return s.length() == 0 ? 0 : s.split("\\n").length;
    }
}
