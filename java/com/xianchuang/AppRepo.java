package com.xianchuang;

import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.content.res.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.net.*;
import android.os.*;
import android.text.*;
import android.util.*;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.util.*;

/* loaded from: classes.dex */
public final class AppRepo {
    private static final java.lang.String EMPTY_PAGE_MARK = "@@";
    private static final int HIST_MAX = 60;
    /** 预设页数: 只有前这几页会自动铺本机应用 */
    public static final int PRESET_PAGES = 6;
    public static final int KIND_APP = 0;
    public static final int KIND_FOLDER = 4;
    public static final int KIND_INTENT = 3;
    public static final int KIND_SHORTCUT = 1;
    public static final int KIND_WEB = 2;
    private static java.util.List<com.xianchuang.AppRepo.App> all;
    private static java.util.HashMap<java.lang.String, com.xianchuang.AppRepo.App> byPkg;
    private static java.util.ArrayList<com.xianchuang.AppRepo.ShortRef> shortRefsCache;
    private static boolean shortRefsQueried;
    private static final java.lang.String[][] PRESET_PKGS = {new java.lang.String[]{"com.android.dialer", "com.google.android.dialer", "com.samsung.android.dialer", "com.android.contacts", "com.sec.android.app.dialertab", "com.oneplus.contacts", "com.oplus.contacts", "com.miui.dialer"}, new java.lang.String[]{"com.google.android.apps.messaging", "com.android.mms", "com.samsung.android.messaging", "com.android.messaging", "com.oneplus.mms", "com.oplus.mms", "com.miui.sms"}, new java.lang.String[]{"com.android.camera2", "com.android.camera", "com.huawei.camera", "com.sec.android.app.camera", "com.oplus.camera", "com.oneplus.camera", "com.miui.camera", "com.motorola.camera2", "com.android.camera2.debug"}, new java.lang.String[]{"com.android.browser", "com.android.chrome", "com.heytap.browser", "com.sec.android.app.sbrowser", "com.mi.globalbrowser", "com.android.browser"}, new java.lang.String[]{"com.android.deskclock", "com.google.android.deskclock", "com.sec.android.app.clockpackage", "com.oplus.alarm", "com.oneplus.deskclock", "com.miui.clock"}, new java.lang.String[]{"com.android.calendar", "com.google.android.calendar", "com.samsung.android.calendar", "com.oplus.calendar", "com.oneplus.calendar", "com.miui.calendar"}, new java.lang.String[]{"com.google.android.apps.photos", "com.android.gallery3d", "com.sec.android.gallery3d", "com.oplus.gallery", "com.oneplus.gallery", "com.miui.gallery", "com.dianxinos.gallery", "com.alensw.PicFolder"}, new java.lang.String[]{"com.android.settings", "com.miui.securitycenter"}};
    private static final java.lang.String[][] PRESET_LABELS = {new java.lang.String[]{com.xianchuang.LangKit.t("电话"), com.xianchuang.LangKit.t("拨号")}, new java.lang.String[]{com.xianchuang.LangKit.t("信息"), com.xianchuang.LangKit.t("短信"), com.xianchuang.LangKit.t("消息")}, new java.lang.String[]{com.xianchuang.LangKit.t("相机"), com.xianchuang.LangKit.t("相机"), com.xianchuang.LangKit.t("摄像")}, new java.lang.String[]{com.xianchuang.LangKit.t("浏览器")}, new java.lang.String[]{com.xianchuang.LangKit.t("时钟"), com.xianchuang.LangKit.t("闹钟")}, new java.lang.String[]{com.xianchuang.LangKit.t("日历")}, new java.lang.String[]{com.xianchuang.LangKit.t("相册"), com.xianchuang.LangKit.t("图库"), com.xianchuang.LangKit.t("照片")}, new java.lang.String[]{com.xianchuang.LangKit.t("设置"), com.xianchuang.LangKit.t("设定")}};
    public static volatile java.lang.String lastItemsError = "";
    private static volatile boolean webDescScanning = false;
    private static final java.util.Set<java.lang.String> TRACK_KEYS = new java.util.HashSet(java.util.Arrays.asList("gclid", "fbclid", "igshid", "igsh", "si", "msclkid", "twclid", "yclid", "_ga", "_gl", "mc_cid", "mc_eid", "mkt_tok", "spm", "spm_id_from", "vd", "vd_source", "from_spmid", "from_source", "scene", "scene_str", "xsec_token", "xsec_source", "share_source", "share_medium", "share_plat", "share_session_id", "share_token", "share_id", "share_app_id", "share_link_id", "share_user_id", "share_from", "ref", "refer", "ref_src", "ref_url", "ref_medium", "ref_campaign", "app_platform", "web_id", "tt_from", "subitem", "checkmore", "p_source", "x_source", "share_channel", "origin_share"));
    private static final java.util.HashMap<java.lang.String, android.graphics.Bitmap> SC_DISC_CACHE = new java.util.HashMap<>();
    private static final java.util.HashMap<java.lang.String, android.graphics.Bitmap> ICON_CACHE = new java.util.HashMap<>();
    private static final java.lang.String[][] KNOWN_SITES = {new java.lang.String[]{"bilibili.com", "哔哩哔哩"}, new java.lang.String[]{"bilibili.tv", "哔哩哔哩"}, new java.lang.String[]{"baidu.com", "百度"}, new java.lang.String[]{"taobao.com", "淘宝"}, new java.lang.String[]{"tmall.com", "天猫"}, new java.lang.String[]{"jd.com", "京东"}, new java.lang.String[]{"weibo.com", "微博"}, new java.lang.String[]{"weibo.cn", "微博"}, new java.lang.String[]{"zhihu.com", "知乎"}, new java.lang.String[]{"douyin.com", "抖音"}, new java.lang.String[]{"xiaohongshu.com", "小红书"}, new java.lang.String[]{"qq.com", "腾讯网"}, new java.lang.String[]{"163.com", "网易"}, new java.lang.String[]{"126.com", "网易邮箱"}, new java.lang.String[]{"sina.com.cn", "新浪"}, new java.lang.String[]{"sohu.com", "搜狐"}, new java.lang.String[]{"mi.com", "小米"}, new java.lang.String[]{"huawei.com", "华为"}, new java.lang.String[]{"alipay.com", "支付宝"}, new java.lang.String[]{"meituan.com", "美团"}, new java.lang.String[]{"dianping.com", "大众点评"}, new java.lang.String[]{"douban.com", "豆瓣"}, new java.lang.String[]{"github.com", "GitHub"}, new java.lang.String[]{"youtube.com", "YouTube"}, new java.lang.String[]{"google.com", "Google"}, new java.lang.String[]{"twitter.com", "X"}, new java.lang.String[]{"x.com", "X"}, new java.lang.String[]{"facebook.com", "Facebook"}, new java.lang.String[]{"instagram.com", "Instagram"}, new java.lang.String[]{"wikipedia.org", "维基百科"}, new java.lang.String[]{"cnki.net", "知网"}, new java.lang.String[]{"csdn.net", "CSDN"}, new java.lang.String[]{"juejin.cn", "掘金"}};

    /* loaded from: classes.dex */
    public interface DescDone {
        void done(java.lang.String str);
    }

    /* loaded from: classes.dex */
    public static final class LegacyImportResult {
        public int apps;
        public int icons;
        public java.lang.String note = "";
        public int pages;
        public int shortcuts;
        public int skipped;
    }

    public static int autoFlowPage(android.content.Context context, int i, int i2, int i3) {
        return i;
    }

    private static float fgCenterY(int i, int i2) {
        return i == 12 ? i2 * 0.39f : i2 / 2.0f;
    }

    private static float fgOffY(int i, int i2, float f) {
        return (i == 12 ? i2 * 0.39f : i2 / 2.0f) - (f / 2.0f);
    }

    /* loaded from: classes.dex */
    public static final class Item {
        public final com.xianchuang.AppRepo.App app;
        public final java.lang.String key;
        public final int kind;
        public final java.lang.String label;
        public final android.content.Intent launch;
        public final java.lang.String pkg;
        public final java.lang.String shortId;
        public final java.lang.String url;

        /* JADX INFO: Access modifiers changed from: package-private */
        public Item(int i, java.lang.String str, java.lang.String str2, java.lang.String str3, java.lang.String str4, java.lang.String str5, android.content.Intent intent, com.xianchuang.AppRepo.App app) {
            this.kind = i;
            this.key = str;
            this.pkg = str2;
            this.shortId = str3;
            this.label = str4;
            this.url = str5;
            this.launch = intent;
            this.app = app;
        }

        public java.lang.String flat() {
            return this.key;
        }
    }

    /* loaded from: classes.dex */
    public static final class App {
        private int domColor = 0;
        public final android.graphics.drawable.Drawable icon;
        public final java.lang.String label;
        public final android.content.Intent launch;
        public final java.lang.String pkg;

        App(java.lang.String str, java.lang.String str2, android.graphics.drawable.Drawable drawable, android.content.Intent intent) {
            this.pkg = str;
            this.label = str2;
            this.icon = drawable;
            this.launch = intent;
        }

        public java.lang.String flat() {
            return "a:" + this.pkg;
        }
    }

    public static synchronized java.util.List<com.xianchuang.AppRepo.App> apps(android.content.Context context) {
        android.content.Intent launchIntentForPackage;
        java.lang.String str;
        android.graphics.drawable.Drawable drawable;
        synchronized (com.xianchuang.AppRepo.class) {
            if (!com.xianchuang.Prefs.rb("dg_hidden_m32", false)) {
                try {
                    com.xianchuang.Prefs.unhideAll();
                } catch (java.lang.Throwable unused) {
                }
                com.xianchuang.Prefs.setFlag("dg_hidden_m32");
            }
            java.util.List<com.xianchuang.AppRepo.App> list = all;
            if (list != null) {
                return list;
            }
            java.util.ArrayList arrayList = new java.util.ArrayList();
            java.util.HashMap<java.lang.String, com.xianchuang.AppRepo.App> hashMap = new java.util.HashMap<>();
            try {
                android.content.pm.PackageManager packageManager = context.getPackageManager();
                java.util.Set<java.lang.String> hiddenApps = com.xianchuang.Prefs.hiddenApps();
                try {
                    android.content.Intent intent = new android.content.Intent("android.intent.action.MAIN");
                    intent.addCategory("android.intent.category.LAUNCHER");
                    java.util.Iterator<android.content.pm.ResolveInfo> it = packageManager.queryIntentActivities(intent, 0).iterator();
                    while (it.hasNext()) {
                        addApp(arrayList, hashMap, packageManager, it.next(), hiddenApps);
                    }
                } catch (java.lang.Throwable unused2) {
                }
                if (arrayList.isEmpty()) {
                    try {
                        for (android.content.pm.ApplicationInfo applicationInfo : packageManager.getInstalledApplications(0)) {
                            if (applicationInfo != null && (launchIntentForPackage = packageManager.getLaunchIntentForPackage(applicationInfo.packageName)) != null) {
                                try {
                                    str = java.lang.String.valueOf(packageManager.getApplicationLabel(applicationInfo));
                                } catch (java.lang.Throwable unused3) {
                                    str = applicationInfo.packageName;
                                }
                                try {
                                    drawable = packageManager.getApplicationIcon(applicationInfo.packageName);
                                } catch (java.lang.Throwable unused4) {
                                    drawable = null;
                                }
                                if (!hashMap.containsKey(applicationInfo.packageName) && !"com.xianchuang".equals(applicationInfo.packageName) && !hiddenApps.contains(applicationInfo.packageName)) {
                                    com.xianchuang.AppRepo.App app = new com.xianchuang.AppRepo.App(applicationInfo.packageName, str, drawable, launchIntentForPackage);
                                    arrayList.add(app);
                                    hashMap.put(applicationInfo.packageName, app);
                                }
                            }
                        }
                    } catch (java.lang.Throwable unused5) {
                    }
                }
                java.util.Collections.sort(arrayList, new java.util.Comparator<com.xianchuang.AppRepo.App>() { // from class: com.xianchuang.AppRepo.1
                    @Override // java.util.Comparator
                    public int compare(com.xianchuang.AppRepo.App app2, com.xianchuang.AppRepo.App app3) {
                        return app2.label.compareToIgnoreCase(app3.label);
                    }
                });
            } catch (java.lang.Throwable unused6) {
            }
            if (!arrayList.isEmpty()) {
                all = arrayList;
                byPkg = hashMap;
            }
            return arrayList;
        }
    }

    private static void addApp(java.util.List<com.xianchuang.AppRepo.App> list, java.util.HashMap<java.lang.String, com.xianchuang.AppRepo.App> hashMap, android.content.pm.PackageManager packageManager, android.content.pm.ResolveInfo resolveInfo, java.util.Set<java.lang.String> set) {
        java.lang.String str;
        java.lang.String str2;
        android.graphics.drawable.Drawable drawable;
        if (resolveInfo != null) {
            try {
                if (resolveInfo.activityInfo == null || (str = resolveInfo.activityInfo.packageName) == null || "com.xianchuang".equals(str) || set.contains(str) || hashMap.containsKey(str)) {
                    return;
                }
                try {
                    str2 = java.lang.String.valueOf(resolveInfo.loadLabel(packageManager));
                } catch (java.lang.Throwable unused) {
                    str2 = str;
                }
                try {
                    drawable = resolveInfo.loadIcon(packageManager);
                } catch (java.lang.Throwable unused2) {
                    drawable = null;
                }
                android.content.Intent launchIntentForPackage = packageManager.getLaunchIntentForPackage(str);
                if (launchIntentForPackage == null) {
                    return;
                }
                com.xianchuang.AppRepo.App app = new com.xianchuang.AppRepo.App(str, str2, drawable, launchIntentForPackage);
                list.add(app);
                hashMap.put(str, app);
            } catch (java.lang.Throwable unused3) {
            }
        }
    }

    public static synchronized void invalidate() {
        synchronized (com.xianchuang.AppRepo.class) {
            all = null;
            byPkg = null;
            shortRefsCache = null;
            shortRefsQueried = false;
            java.util.HashMap<java.lang.String, android.graphics.Bitmap> hashMap = ICON_CACHE;
            synchronized (hashMap) {
                hashMap.clear();
            }
            com.xianchuang.StyleKit.purge();
        }
    }

    public static synchronized void invalidateIcons() {
        synchronized (com.xianchuang.AppRepo.class) {
            java.util.HashMap<java.lang.String, android.graphics.Bitmap> hashMap = ICON_CACHE;
            synchronized (hashMap) {
                hashMap.clear();
            }
            com.xianchuang.StyleKit.purge();
        }
    }

    public static synchronized void ensurePreset(android.content.Context context) {
        synchronized (com.xianchuang.AppRepo.class) {
            if (!com.xianchuang.Prefs.firstLaunchDone()) {
                if (com.xianchuang.Prefs.pageItems(0).trim().length() <= 0) {
                    java.util.List<com.xianchuang.AppRepo.App> apps = apps(context);
                    if (apps.isEmpty()) {
                        return;
                    }
                    int min = java.lang.Math.min(6, java.lang.Math.max(1, com.xianchuang.Prefs.pageCount()));
                    for (int i = 0; i < min; i++) {
                        java.lang.StringBuilder sb = new java.lang.StringBuilder();
                        int i2 = i * 8;
                        for (int i3 = i2; i3 < apps.size() && i3 < i2 + 8; i3++) {
                            if (sb.length() > 0) {
                                sb.append('\n');
                            }
                            sb.append("a:");
                            sb.append(apps.get(i3).pkg);
                        }
                        com.xianchuang.Prefs.pageItemsCommit(i, sb.length() == 0 ? EMPTY_PAGE_MARK : sb.toString());
                    }
                }
            }
        }
    }

    /* loaded from: classes.dex */
    /**
     * v367: 捷径名清污 —— 清单捷径的 shortLabel 若写成资源引用, 某些系统上
     * getAttributeResourceValue 取不到, 回落到 getAttributeValue 就得到
     * 字面量 "@2132018264"(资源 id), 真机表现 "电话 · @2132018264"。
     * 这里按资源 id 还原成真实文案; 还原不了就返回 null 交给上层兜底。
     */
    public static java.lang.String resolveShortLabel(
            android.content.res.Resources res, java.lang.String raw) {
        if (raw == null) {
            return null;
        }
        java.lang.String t = raw.trim();
        if (t.length() == 0) {
            return null;
        }
        if (t.charAt(0) == '@') {
            try {
                if (t.startsWith("@string/") && res != null) {
                    int id2 = res.getIdentifier(t.substring(8), "string", null);
                    if (id2 != 0) {
                        return res.getString(id2);
                    }
                }
                if (res != null) {
                    int id = java.lang.Integer.parseInt(t.substring(1));
                    return res.getString(id);
                }
            } catch (java.lang.Throwable t2) {
                // 不是纯数字 id
            }
            if (t.matches("@[-0-9]+")) {
                return null;
            }
        }
        return t;
    }

    public static final class ShortRef {
        private android.graphics.drawable.Drawable iconCache;
        final int iconRes;
        public final java.lang.String label;
        public final android.content.Intent launch;
        public final java.lang.Object nativeRef;
        android.graphics.drawable.Drawable photoCache;
        boolean photoChecked;
        public final java.lang.String pkg;
        final android.content.res.Resources res;
        public final java.lang.String sid;

        ShortRef(java.lang.String str, java.lang.String str2, java.lang.String str3, android.content.Intent intent, java.lang.Object obj, android.content.res.Resources resources, int i) {
            this.pkg = str;
            this.sid = str2;
            this.label = str3;
            this.launch = intent;
            this.nativeRef = obj;
            this.res = resources;
            this.iconRes = i;
        }

        public java.lang.String key() {
            return this.pkg + "/" + this.sid;
        }
    }

    /* JADX WARN: Unreachable blocks removed: 1, instructions: 1 */
    public static synchronized java.util.List<com.xianchuang.AppRepo.ShortRef> shortRefs(android.content.Context context) {
        java.util.ArrayList<com.xianchuang.AppRepo.ShortRef> arrayList;
        synchronized (com.xianchuang.AppRepo.class) {
            if (shortRefsQueried && (arrayList = shortRefsCache) != null) {
                return arrayList;
            }
            java.util.ArrayList<com.xianchuang.AppRepo.ShortRef> arrayList2 = new java.util.ArrayList<>();
            java.util.HashMap hashMap = new java.util.HashMap();
            try {
                android.content.pm.LauncherApps launcherApps = (android.content.pm.LauncherApps) context.getSystemService("launcherapps");
                android.content.pm.LauncherApps.ShortcutQuery shortcutQuery = new android.content.pm.LauncherApps.ShortcutQuery();
                shortcutQuery.setQueryFlags(11);
                java.util.List<android.content.pm.ShortcutInfo> shortcuts = launcherApps.getShortcuts(shortcutQuery, android.os.Process.myUserHandle());
                if (shortcuts != null) {
                    for (android.content.pm.ShortcutInfo shortcutInfo : shortcuts) {
                        if (shortcutInfo != null && shortcutInfo.getPackage() != null && shortcutInfo.getId() != null && shortcutInfo.getActivity() != null) {
                            java.lang.String lbl = shortcutInfo.getShortLabel() != null ? java.lang.String.valueOf(shortcutInfo.getShortLabel()) : null;
                            lbl = com.xianchuang.AppRepo.resolveShortLabel(null, lbl);
                            if (lbl == null || lbl.trim().length() == 0) {
                                lbl = shortcutInfo.getId();
                            }
                            com.xianchuang.AppRepo.ShortRef shortRef = new com.xianchuang.AppRepo.ShortRef(shortcutInfo.getPackage(), shortcutInfo.getId(), lbl, null, shortcutInfo, null, 0);
                            hashMap.put(shortRef.key(), shortRef);
                            arrayList2.add(shortRef);
                        }
                    }
                }
            } catch (java.lang.Throwable unused) {
            }
            try {
                android.content.pm.PackageManager packageManager = context.getPackageManager();
                for (com.xianchuang.AppRepo.App app : apps(context)) {
                    try {
                        android.content.pm.PackageInfo packageInfo = packageManager.getPackageInfo(app.pkg, 129);
                        if (packageInfo != null && packageInfo.activities != null) {
                            for (android.content.pm.ActivityInfo activityInfo : packageInfo.activities) {
                                if (activityInfo != null && activityInfo.metaData != null) {
                                    java.lang.Object obj = activityInfo.metaData.get("android.app.shortcuts");
                                    if (obj instanceof java.lang.Integer) {
                                        try {
                                            parseManifestShortcuts(context, app.pkg, packageManager.getResourcesForApplication(app.pkg), ((java.lang.Integer) obj).intValue(), hashMap, arrayList2);
                                        } catch (java.lang.Throwable unused2) {
                                        }
                                    }
                                }
                            }
                        }
                    } catch (java.lang.Throwable unused3) {
                    }
                    try {
                        android.content.pm.ApplicationInfo applicationInfo = packageManager.getApplicationInfo(app.pkg, 128);
                        if (applicationInfo != null && applicationInfo.metaData != null) {
                            java.lang.Object obj2 = applicationInfo.metaData.get("android.app.shortcuts");
                            if (obj2 instanceof java.lang.Integer) {
                                parseManifestShortcuts(context, app.pkg, packageManager.getResourcesForApplication(applicationInfo), ((java.lang.Integer) obj2).intValue(), hashMap, arrayList2);
                            }
                        }
                    } catch (java.lang.Throwable unused4) {
                    }
                }
            } catch (java.lang.Throwable unused5) {
            }
            shortRefsCache = arrayList2;
            shortRefsQueried = true;
            return arrayList2;
        }
    }

    private static android.content.Intent readShortcutIntent(org.xmlpull.v1.XmlPullParser xmlPullParser, java.lang.String str) {
        try {
            int depth = xmlPullParser.getDepth();
            int eventType = xmlPullParser.getEventType();
            android.content.Intent intent = null;
            while (eventType != 1) {
                if (eventType == 3) {
                    if ("shortcut".equals(xmlPullParser.getName()) && xmlPullParser.getDepth() == depth) {
                        break;
                    }
                }
                if (eventType == 2 && "intent".equals(xmlPullParser.getName())) {
                    java.lang.String attributeValue = xmlPullParser.getAttributeValue("http://schemas.android.com/apk/res/android", "action");
                    java.lang.String attributeValue2 = xmlPullParser.getAttributeValue("http://schemas.android.com/apk/res/android", "targetPackage");
                    java.lang.String attributeValue3 = xmlPullParser.getAttributeValue("http://schemas.android.com/apk/res/android", "targetClass");
                    if (attributeValue == null) {
                        attributeValue = "android.intent.action.MAIN";
                    }
                    android.content.Intent intent2 = new android.content.Intent(attributeValue);
                    if (attributeValue2 != null && attributeValue3 != null) {
                        intent2.setClassName(attributeValue2, attributeValue3);
                    } else if (attributeValue2 != null) {
                        intent2.setPackage(attributeValue2);
                    }
                    int depth2 = xmlPullParser.getDepth();
                    while (true) {
                        int next = xmlPullParser.next();
                        if ((next == 3 && "intent".equals(xmlPullParser.getName()) && xmlPullParser.getDepth() == depth2) || next == 1) {
                            break;
                        }
                        if (next == 2 && "extra".equals(xmlPullParser.getName())) {
                            java.lang.String attributeValue4 = xmlPullParser.getAttributeValue("http://schemas.android.com/apk/res/android", "name");
                            java.lang.String attributeValue5 = xmlPullParser.getAttributeValue("http://schemas.android.com/apk/res/android", "value");
                            if (attributeValue4 != null && attributeValue5 != null) {
                                intent2.putExtra(attributeValue4, attributeValue5);
                            }
                        }
                    }
                    intent2.addFlags(268435456);
                    if (intent == null) {
                        intent = intent2;
                    }
                    eventType = xmlPullParser.getEventType();
                } else {
                    eventType = xmlPullParser.next();
                }
            }
            return intent;
        } catch (java.lang.Throwable unused) {
            return null;
        }
    }

    /* JADX WARN: Can't wrap try/catch for region: R(15:25|(15:27|28|29|(1:31)|(10:36|37|(2:43|44)|55|47|48|49|50|52|53)|56|37|(4:39|41|43|44)|55|47|48|49|50|52|53)(1:60)|59|(0)|(11:33|36|37|(0)|55|47|48|49|50|52|53)|56|37|(0)|55|47|48|49|50|52|53) */
    /* JADX WARN: Removed duplicated region for block: B:25:0x005b A[Catch: all -> 0x00bb, TRY_LEAVE, TryCatch #4 {all -> 0x00bb, blocks: (B:23:0x0046, B:25:0x005b, B:31:0x0074, B:33:0x007a, B:37:0x0084, B:39:0x008a, B:41:0x0092, B:47:0x00a5), top: B:22:0x0046 }] */
    /* JADX WARN: Removed duplicated region for block: B:31:0x0074 A[Catch: all -> 0x00bb, TRY_ENTER, TryCatch #4 {all -> 0x00bb, blocks: (B:23:0x0046, B:25:0x005b, B:31:0x0074, B:33:0x007a, B:37:0x0084, B:39:0x008a, B:41:0x0092, B:47:0x00a5), top: B:22:0x0046 }] */
    /* JADX WARN: Removed duplicated region for block: B:39:0x008a A[Catch: all -> 0x00bb, TryCatch #4 {all -> 0x00bb, blocks: (B:23:0x0046, B:25:0x005b, B:31:0x0074, B:33:0x007a, B:37:0x0084, B:39:0x008a, B:41:0x0092, B:47:0x00a5), top: B:22:0x0046 }] */
    /*
        Code decompiled incorrectly, please refer to instructions dump.
        To view partially-correct add '--show-bad-code' argument
    */
    private static void parseManifestShortcuts( Context var0, String var1, Resources var2, int var3, HashMap<String, AppRepo.ShortRef> var4, List<AppRepo.ShortRef> var5 ) {
      String var356 = null;
      AppRepo.ShortRef var364 = null;
      StringBuilder var360 = null;
      XmlResourceParser var11;
      try {
         var11 = var2.getXml(var3);
         var3 = var11.getEventType();
      } catch (Throwable var342) {
         boolean var10001 = false;
         return;
      }

      while (true) {
         if (var3 == 1) {
            try {
               var11.close();
               break;
            } catch (Throwable var339) {
               boolean var378 = false;
               break;
            }
         }

         if (var3 == 2) {
            boolean var7;
            try {
               var7 = "shortcut".equals(var11.getName());
            } catch (Throwable var340) {
               boolean var365 = false;
               break;
            }

            label1828:
            if (var7) {
               String var8;
               try {
                  var8 = var11.getAttributeValue("http://schemas.android.com/apk/res/android", "shortcutId");
               } catch (Throwable var355) {
                  boolean var366 = false;
                  break label1828;
               }

               label1821: {
                  if (var8 != null) {
                     var356 = var8;

                     try {
                        if (var8.length() != 0) {
                           break label1821;
                        }
                     } catch (Throwable var354) {
                        boolean var367 = false;
                        break label1828;
                     }
                  }

                  try {
                     var356 = var11.getAttributeValue(null, "shortcutId");
                  } catch (Throwable var353) {
                     boolean var368 = false;
                     break label1828;
                  }
               }

               label1809:
               if (var356 != null) {
                  try {
                     if (var356.length() <= 0) {
                        break label1809;
                     }

                     var360 = new StringBuilder();
                  } catch (Throwable var352) {
                     boolean var369 = false;
                     break label1809;
                  }

                  int var6;
                  String var12;
                  try {
                     var360.append(var1);
                     var360.append("/");
                     var360.append(var356);
                     var12 = var360.toString();
                     if (var4.containsKey(var12)) {
                        break label1809;
                     }

                     var3 = var11.getAttributeResourceValue("http://schemas.android.com/apk/res/android", "icon", 0);
                     var6 = var11.getAttributeResourceValue("http://schemas.android.com/apk/res/android", "shortcutShortLabel", 0);
                  } catch (Throwable var351) {
                     boolean var370 = false;
                     break label1809;
                  }

                  String var9;
                  label1769: {
                     if (var6 != 0) {
                        label1767:
                        try {
                           var9 = var2.getString(var6);
                           break label1769;
                        } finally {
                           break label1767;
                        }
                     }

                     var9 = null;
                  }

                  var8 = var9;
                  if (var9 == null) {
                     try {
                        var8 = var11.getAttributeValue("http://schemas.android.com/apk/res/android", "shortcutShortLabel");
                     } catch (Throwable var350) {
                        boolean var371 = false;
                        break label1809;
                     }
                  }

                  label1794: {
                     label1793: {
                        if (var8 != null) {
                           try {
                              if (var8.length() != 0) {
                                 break label1793;
                              }
                           } catch (Throwable var349) {
                              boolean var372 = false;
                              break label1809;
                           }
                        }

                        var9 = var356;
                        break label1794;
                     }

                     var9 = var8;
                  }

                  try {
                     var9 = com.xianchuang.AppRepo.resolveShortLabel(var2, var9);
                  } catch (Throwable var0x) {
                     // 不崩
                  }

                  Intent var10;
                  try {
                     var10 = readShortcutIntent(var11, var356);
                  } catch (Throwable var348) {
                     boolean var373 = false;
                     break label1809;
                  }

                  Intent var362 = var10;
                  if (var10 == null) {
                     String var13;
                     try {
                        var13 = var11.getAttributeValue("http://schemas.android.com/apk/res/android", "intent");
                     } catch (Throwable var347) {
                        boolean var374 = false;
                        break label1809;
                     }

                     var362 = var10;
                     if (var13 != null) {
                        try {
                           var6 = var13.length();
                        } catch (Throwable var346) {
                           boolean var375 = false;
                           break label1809;
                        }

                        var362 = var10;
                        if (var6 > 0) {
                           try {
                              try {
                                 var362 = Intent.parseUri(var13, 0);
                                 var362.addFlags(268435456);
                              } catch (Throwable pu) {
                                 var362 = null;
                              }
                           } finally {
                              ;
                           }
                        }
                     }
                  }

                  try {
                     var364 = new AppRepo.ShortRef(var1, var356, var9, var362, null, var2, var3);
                     var4.put(var12, var364);
                  } catch (Throwable var345) {
                     boolean var376 = false;
                     break label1809;
                  }

                  label1764:
                  try {
                     var5.add(var364);
                  } finally {
                     break label1764;
                  }
               }
            }
         }

         try {
            var3 = var11.next();
         } catch (Throwable var341) {
            boolean var377 = false;
            break;
         }
      }
   }

    public static com.xianchuang.AppRepo.ShortRef findRef(java.lang.String str, java.lang.String str2) {
        java.util.ArrayList<com.xianchuang.AppRepo.ShortRef> arrayList = shortRefsCache;
        if (arrayList == null) {
            return null;
        }
        java.lang.String str3 = str + "/" + str2;
        for (com.xianchuang.AppRepo.ShortRef shortRef : arrayList) {
            if (shortRef.key().equals(str3)) {
                return shortRef;
            }
        }
        return null;
    }

    public static android.graphics.drawable.Drawable shortcutRefIcon(android.content.Context context, com.xianchuang.AppRepo.ShortRef shortRef) {
        android.graphics.drawable.Drawable drawable;
        try {
            if (shortRef.iconCache != null) {
                return shortRef.iconCache;
            }
            if (shortRef.nativeRef instanceof android.content.pm.ShortcutInfo) {
                drawable = ((android.content.pm.LauncherApps) context.getSystemService("launcherapps")).getShortcutIconDrawable((android.content.pm.ShortcutInfo) shortRef.nativeRef, context.getResources().getDisplayMetrics().densityDpi);
            } else if (shortRef.res == null || shortRef.iconRes == 0) {
                drawable = null;
            } else {
                try {
                    drawable = shortRef.res.getDrawableForDensity(shortRef.iconRes, context.getResources().getDisplayMetrics().densityDpi);
                } catch (java.lang.Throwable unused) {
                    drawable = shortRef.res.getDrawable(shortRef.iconRes);
                }
            }
            shortRef.iconCache = drawable;
            return drawable;
        } catch (java.lang.Throwable unused2) {
            return null;
        }
    }

    static android.content.Intent refIntent(com.xianchuang.AppRepo.ShortRef shortRef) {
        if (shortRef == null) {
            return null;
        }
        if (shortRef.launch != null) {
            return shortRef.launch;
        }
        if (shortRef.nativeRef instanceof android.content.pm.ShortcutInfo) {
            try {
                return ((android.content.pm.ShortcutInfo) shortRef.nativeRef).getIntent();
            } catch (java.lang.Throwable unused) {
            }
        }
        return null;
    }

    public static java.lang.String shortcutLabel(android.content.Context context, java.lang.String str, java.lang.String str2) {
        com.xianchuang.AppRepo.ShortRef findRef = findRef(str, str2);
        return (findRef == null || findRef.label == null || findRef.label.length() <= 0) ? str2 : findRef.label;
    }

    public static void launchItem(android.content.Context context, com.xianchuang.AppRepo.Item item) {
        if (item == null) {
            return;
        }
        try {
            if (item.kind == 2) {
                android.content.Intent intent = new android.content.Intent("android.intent.action.VIEW", android.net.Uri.parse(item.url));
                intent.addFlags(268435456);
                context.startActivity(intent);
            } else {
                if (item.kind == 1) {
                    startShortcut(context, item.pkg, item.shortId);
                    return;
                }
                if (item.kind == 3) {
                    if (item.launch != null) {
                        android.content.Intent intent2 = new android.content.Intent(item.launch);
                        intent2.addFlags(268435456);
                        context.startActivity(intent2);
                        return;
                    }
                    return;
                }
                if (item.launch != null) {
                    item.launch.addFlags(268435456);
                    context.startActivity(item.launch);
                }
            }
        } catch (java.lang.Throwable unused) {
        }
    }

    /* JADX WARN: Removed duplicated region for block: B:19:0x003b A[EXC_TOP_SPLITTER, SYNTHETIC] */
    /*
        Code decompiled incorrectly, please refer to instructions dump.
        To view partially-correct add '--show-bad-code' argument
    */
    public static boolean startShortcut(Context context, String str, String str2) {
        try {
            ((LauncherApps) context.getSystemService("launcherapps")).startShortcut(str, str2, null, null, android.os.Process.myUserHandle());
            return true;
        } catch (Throwable th) {
            ShortRef ref = findRef(str, str2);
            if (ref != null && ref.launch != null) {
                try {
                    Intent intent = new Intent(ref.launch);
                    intent.addFlags(0x10000000);
                    context.startActivity(intent);
                    return true;
                } catch (Throwable th2) {
                }
            }
            Intent li = context.getPackageManager().getLaunchIntentForPackage(str);
            if (li == null) return false;
            try {
                li.addFlags(0x10000000);
                context.startActivity(li);
                return true;
            } catch (Throwable th3) {
                return false;
            }
        }
    }

    public static java.util.List<com.xianchuang.AppRepo.Item> pageItems(android.content.Context context, int i, int i2, int i3) {
        java.lang.String pageItems = "";
        int i4 = 0;
        com.xianchuang.AppRepo.Item resolve = null;
        java.util.ArrayList arrayList = new java.util.ArrayList();
        try {
            lastItemsError = "";
            pageItems = com.xianchuang.Prefs.pageItems(i);
            i4 = 0;
        } catch (java.lang.Throwable th) {
            lastItemsError = java.lang.String.valueOf(th);
        }
        if (pageItems.trim().length() == 0) {
            // 非预设页 (第 7 页起) 不再自动读取本机应用: 空表就是空表,
            // 只留 "+ 添加" 占位, 加什么由用户自己决定
            if (i >= PRESET_PAGES) {
                return arrayList;
            }
            int max = java.lang.Math.max(1, i2 * i3);
            java.util.List<com.xianchuang.AppRepo.App> apps = apps(context);
            java.util.Set<java.lang.String> hiddenApps = com.xianchuang.Prefs.hiddenApps();
            int i5 = 0;
            while (i4 < apps.size() && i5 < (i + 1) * max) {
                com.xianchuang.AppRepo.App app = apps.get(i4);
                if (!hiddenApps.contains(app.pkg)) {
                    if (i5 >= i * max) {
                        arrayList.add(fromApp(app));
                    }
                    i5++;
                }
                i4++;
            }
            return arrayList;
        }
        java.lang.String[] split = pageItems.split("\n");
        int length = split.length;
        while (i4 < length) {
            java.lang.String trim = split[i4].trim();
            if (trim.length() != 0 && (resolve = resolve(context, trim)) != null) {
                arrayList.add(resolve);
            }
            i4++;
        }
        try {
            android.util.Log.i("Xianchuang", "pageItems page=" + i + " spec=" + pageItems.length() + " items=" + arrayList.size());
        } catch (java.lang.Throwable unused) {
        }
        return arrayList;
    }

    public static com.xianchuang.AppRepo.Item itemOfKey(android.content.Context context, java.lang.String str) {
        if (str != null && str.trim().length() != 0) {
            try {
                return resolve(context, str.trim());
            } catch (java.lang.Throwable unused) {
            }
        }
        return null;
    }

    public static java.util.ArrayList<java.lang.String> bookmarkKeys() {
        java.lang.String bookmarks = null;
        java.util.ArrayList<java.lang.String> arrayList = new java.util.ArrayList<>();
        try {
            bookmarks = com.xianchuang.Prefs.bookmarks();
        } catch (java.lang.Throwable unused) {
        }
        if (bookmarks == null) {
            return arrayList;
        }
        for (java.lang.String str : bookmarks.split("\n")) {
            java.lang.String trim = str.trim();
            if (trim.length() > 0 && !arrayList.contains(trim)) {
                arrayList.add(trim);
            }
        }
        return arrayList;
    }

    public static java.util.List<com.xianchuang.AppRepo.Item> bookmarkItems(android.content.Context context) {
        java.util.ArrayList arrayList = new java.util.ArrayList();
        java.util.Iterator<java.lang.String> it = bookmarkKeys().iterator();
        while (it.hasNext()) {
            com.xianchuang.AppRepo.Item itemOfKey = itemOfKey(context, it.next());
            if (itemOfKey != null) {
                arrayList.add(itemOfKey);
            }
        }
        return arrayList;
    }

    public static boolean isBookmarked(java.lang.String str) {
        return str != null && bookmarkKeys().contains(str.trim());
    }

    public static java.lang.String webHostOf(java.lang.String str) {
        if (str == null) {
            return "";
        }
        try {
            java.lang.String host = android.net.Uri.parse(ensureWebScheme(str.trim())).getHost();
            if (host == null) {
                return "";
            }
            java.lang.String lowerCase = host.toLowerCase(java.util.Locale.US);
            return lowerCase.startsWith("www.") ? lowerCase.substring(4) : lowerCase;
        } catch (java.lang.Throwable unused) {
            return "";
        }
    }

    public static java.lang.String bookmarkHost(java.lang.String str) {
        int indexOf;
        if (str == null || (indexOf = str.indexOf(124)) <= 0 || indexOf >= str.length() - 1) {
            return "";
        }
        return webHostOf(str.substring(indexOf + 1));
    }

    public static synchronized boolean addBookmark(android.content.Context context, java.lang.String str) {
        int i;
        synchronized (com.xianchuang.AppRepo.class) {
            if (str != null) {
                if (str.trim().length() != 0) {
                    java.lang.String trim = str.trim();
                    java.util.ArrayList<java.lang.String> bookmarkKeys = bookmarkKeys();
                    if (bookmarkKeys.contains(trim)) {
                        return false;
                    }
                    java.lang.String bookmarkHost = bookmarkHost(trim);
                    if (bookmarkHost.length() > 0) {
                        i = bookmarkKeys.size() - 1;
                        while (i >= 0) {
                            if (bookmarkHost.equals(bookmarkHost(bookmarkKeys.get(i)))) {
                                break;
                            }
                            i--;
                        }
                    }
                    i = -1;
                    if (i >= 0) {
                        bookmarkKeys.add(i + 1, trim);
                    } else {
                        bookmarkKeys.add(trim);
                    }
                    com.xianchuang.Prefs.bookmarksCommit(join(bookmarkKeys));
                    return true;
                }
            }
            return false;
        }
    }

    public static synchronized boolean removeBookmark(java.lang.String str) {
        synchronized (com.xianchuang.AppRepo.class) {
            if (str == null) {
                return false;
            }
            java.lang.String trim = str.trim();
            java.util.ArrayList<java.lang.String> bookmarkKeys = bookmarkKeys();
            boolean remove = bookmarkKeys.remove(trim);
            if (remove) {
                com.xianchuang.Prefs.bookmarksCommit(join(bookmarkKeys));
            }
            return remove;
        }
    }

    public static synchronized void recordLaunch(android.content.Context context, java.lang.String str) {
        int i;
        synchronized (com.xianchuang.AppRepo.class) {
            if (str != null) {
                if (str.trim().length() != 0) {
                    java.lang.String trim = str.trim();
                    try {
                        java.util.LinkedHashMap linkedHashMap = new java.util.LinkedHashMap();
                        java.lang.String[] split = com.xianchuang.Prefs.history().split("\n");
                        int length = split.length;
                        int i2 = 0;
                        int i3 = 0;
                        while (true) {
                            i = 1;
                            if (i3 >= length) {
                                break;
                            }
                            java.lang.String trim2 = split[i3].trim();
                            if (trim2.length() != 0) {
                                int indexOf = trim2.indexOf(9);
                                java.lang.String substring = indexOf > 0 ? trim2.substring(indexOf + 1) : trim2;
                                int parseIntSafe = indexOf > 0 ? parseIntSafe(trim2.substring(0, indexOf)) : 1;
                                if (substring.length() > 0 && !linkedHashMap.containsKey(substring)) {
                                    linkedHashMap.put(substring, java.lang.Integer.valueOf(java.lang.Math.max(1, parseIntSafe)));
                                }
                            }
                            i3++;
                        }
                        java.lang.Integer num = (java.lang.Integer) linkedHashMap.remove(trim);
                        java.util.LinkedHashMap<java.lang.String, java.lang.Integer> linkedHashMap2 = new java.util.LinkedHashMap<>();
                        if (num != null) {
                            i = 1 + num.intValue();
                        }
                        linkedHashMap2.put(trim, java.lang.Integer.valueOf(i));
                        linkedHashMap2.putAll(linkedHashMap);
                        java.lang.StringBuilder sb = new java.lang.StringBuilder();
                        for (java.util.Map.Entry entry : linkedHashMap2.entrySet()) {
                            if (i2 >= HIST_MAX) {
                                break;
                            }
                            if (sb.length() > 0) {
                                sb.append('\n');
                            }
                            sb.append(entry.getValue());
                            sb.append('\t');
                            sb.append((java.lang.String) entry.getKey());
                            i2++;
                        }
                        com.xianchuang.Prefs.historyCommit(sb.toString());
                    } catch (java.lang.Throwable unused) {
                    }
                }
            }
        }
    }

    private static int parseIntSafe(java.lang.String str) {
        try {
            return java.lang.Integer.parseInt(str.trim());
        } catch (java.lang.Throwable unused) {
            return 0;
        }
    }

    public static java.util.ArrayList<java.lang.String> historyKeys() {
        java.util.ArrayList<java.lang.String> arrayList = new java.util.ArrayList<>();
        try {
            for (java.lang.String str : com.xianchuang.Prefs.history().split("\n")) {
                java.lang.String trim = str.trim();
                if (trim.length() != 0) {
                    int indexOf = trim.indexOf(9);
                    if (indexOf > 0) {
                        trim = trim.substring(indexOf + 1);
                    }
                    if (trim.length() > 0 && !arrayList.contains(trim)) {
                        arrayList.add(trim);
                    }
                }
            }
        } catch (java.lang.Throwable unused) {
        }
        return arrayList;
    }

    public static java.util.List<com.xianchuang.AppRepo.Item> historyItems(android.content.Context context, int i) {
        java.util.ArrayList arrayList = new java.util.ArrayList();
        java.util.Iterator<java.lang.String> it = historyKeys().iterator();
        int i2 = 0;
        while (it.hasNext()) {
            java.lang.String next = it.next();
            if (i > 0 && i2 >= i) {
                break;
            }
            com.xianchuang.AppRepo.Item itemOfKey = itemOfKey(context, next);
            if (itemOfKey != null) {
                arrayList.add(itemOfKey);
                i2++;
            }
        }
        return arrayList;
    }

    public static synchronized void clearHistory() {
        synchronized (com.xianchuang.AppRepo.class) {
            com.xianchuang.Prefs.historyCommit("");
        }
    }

    public static synchronized void removeHistory(java.lang.String str) {
        synchronized (com.xianchuang.AppRepo.class) {
            if (str == null) {
                return;
            }
            java.lang.String trim = str.trim();
            try {
                java.lang.StringBuilder sb = new java.lang.StringBuilder();
                for (java.lang.String str2 : com.xianchuang.Prefs.history().split("\n")) {
                    java.lang.String trim2 = str2.trim();
                    if (trim2.length() != 0) {
                        int indexOf = trim2.indexOf(9);
                        if (!(indexOf > 0 ? trim2.substring(indexOf + 1) : trim2).equals(trim)) {
                            if (sb.length() > 0) {
                                sb.append('\n');
                            }
                            sb.append(trim2);
                        }
                    }
                }
                com.xianchuang.Prefs.historyCommit(sb.toString());
            } catch (java.lang.Throwable unused) {
            }
        }
    }

    public static int specLineCount(int i) {
        try {
            java.lang.String trim = com.xianchuang.Prefs.pageItems(i).trim();
            if (trim.length() == 0) {
                return 0;
            }
            return trim.split("\n").length;
        } catch (java.lang.Throwable unused) {
            return -1;
        }
    }

    public static java.util.ArrayList<java.lang.String> keysOfPage(android.content.Context context, int i, int i2, int i3) {
        java.util.ArrayList<java.lang.String> arrayList = new java.util.ArrayList<>();
        java.util.Iterator<com.xianchuang.AppRepo.Item> it = pageItems(context, i, i2, i3).iterator();
        while (it.hasNext()) {
            arrayList.add(it.next().key);
        }
        return arrayList;
    }

    public static synchronized boolean addItem(android.content.Context context, int i, java.lang.String str, int i2, int i3) {
        java.lang.String str2;
        java.lang.String str3;
        synchronized (com.xianchuang.AppRepo.class) {
            if (str != null) {
                if (str.trim().length() != 0) {
                    java.lang.String trim = str.trim();
                    try {
                        try {
                            if (trim.startsWith("a:") && trim.length() > 2) {
                                com.xianchuang.Prefs.unhideApp(trim.substring(2));
                            }
                            try {
                                str2 = com.xianchuang.Prefs.pageItems(i);
                            } catch (java.lang.Throwable unused) {
                                str2 = "";
                            }
                            java.util.ArrayList arrayList = new java.util.ArrayList();
                            if (str2 != null && str2.trim().length() > 0) {
                                for (java.lang.String str4 : str2.split("\\n")) {
                                    java.lang.String trim2 = str4.trim();
                                    if (trim2.length() > 0 && !isEmptyMark(trim2)) {
                                        arrayList.add(trim2);
                                    }
                                }
                                if (arrayList.contains(trim)) {
                                    return false;
                                }
                            } else {
                                try {
                                    java.util.Iterator<com.xianchuang.AppRepo.Item> it = pageItems(context, i, i2, i3).iterator();
                                    while (it.hasNext()) {
                                        java.lang.String flat = it.next().flat();
                                        if (flat != null && flat.trim().length() > 0 && !arrayList.contains(flat)) {
                                            arrayList.add(flat.trim());
                                        }
                                    }
                                } catch (java.lang.Throwable unused2) {
                                }
                                if (arrayList.contains(trim)) {
                                    return false;
                                }
                            }
                            arrayList.add(trim);
                            java.lang.String join = join(arrayList);
                            com.xianchuang.Prefs.pageItemsCommit(i, join);
                            try {
                                android.util.Log.i("Xianchuang", "addItem page=" + i + " key=" + trim + " total=" + arrayList.size());
                            } catch (java.lang.Throwable unused3) {
                            }
                            try {
                                str3 = com.xianchuang.Prefs.pageItems(i);
                            } catch (java.lang.Throwable unused4) {
                                str3 = "";
                            }
                            if (str3 == null || !str3.contains(trim)) {
                                com.xianchuang.Prefs.pageItemsCommit(i, join);
                            }
                            return true;
                        } catch (java.lang.Throwable unused5) {
                            java.lang.String pageItems = com.xianchuang.Prefs.pageItems(i);
                            if (pageItems != null && pageItems.trim().length() != 0) {
                                trim = pageItems.trim() + "\n" + trim;
                            }
                            com.xianchuang.Prefs.pageItemsCommit(i, trim);
                            return true;
                        }
                    } catch (java.lang.Throwable unused6) {
                        return false;
                    }
                }
            }
            return false;
        }
    }

    private static boolean isEmptyMark(java.lang.String str) {
        return str != null && str.equals(EMPTY_PAGE_MARK);
    }

    public static synchronized void freezePages(android.content.Context context) {
        java.lang.String str;
        synchronized (com.xianchuang.AppRepo.class) {
            try {
                int matrixRows = com.xianchuang.Prefs.matrixRows();
                int matrixCols = com.xianchuang.Prefs.matrixCols();
                int max = java.lang.Math.max(1, com.xianchuang.Prefs.pageCount());
                for (int i = 0; i < max; i++) {
                    try {
                        str = com.xianchuang.Prefs.pageItems(i);
                    } catch (java.lang.Throwable unused) {
                        str = "";
                    }
                    if (str.trim().length() <= 0) {
                        java.util.ArrayList<java.lang.String> keysOfPage = keysOfPage(context, i, matrixRows, matrixCols);
                        com.xianchuang.Prefs.pageItemsCommit(i, keysOfPage.isEmpty() ? EMPTY_PAGE_MARK : join(keysOfPage));
                    }
                }
            } catch (java.lang.Throwable unused2) {
            }
        }
    }

    private static java.util.ArrayList<java.lang.String> splitKeys(java.lang.String str) {
        java.util.ArrayList<java.lang.String> arrayList = new java.util.ArrayList<>();
        if (str != null) {
            for (java.lang.String str2 : str.split("\\n")) {
                java.lang.String trim = str2.trim();
                if (trim.length() > 0 && !isEmptyMark(trim)) {
                    arrayList.add(trim);
                }
            }
        }
        return arrayList;
    }

    public static synchronized boolean spillOverflow(android.content.Context context, int i) {
        boolean z;
        int size;
        synchronized (com.xianchuang.AppRepo.class) {
            z = false;
            try {
                int matrixRows = com.xianchuang.Prefs.matrixRows();
                int matrixCols = com.xianchuang.Prefs.matrixCols();
                int max = java.lang.Math.max(1, matrixRows * matrixCols);
                for (int max2 = java.lang.Math.max(0, i); max2 < com.xianchuang.Prefs.pageCount(); max2++) {
                    java.lang.String pageItems = com.xianchuang.Prefs.pageItems(max2);
                    if (pageItems.trim().length() != 0) {
                        java.util.ArrayList<java.lang.String> splitKeys = splitKeys(pageItems);
                        while (splitKeys.size() > max) {
                            int i2 = max2 + 1;
                            while (true) {
                                if (i2 >= com.xianchuang.Prefs.pageCount()) {
                                    i2 = -1;
                                    break;
                                }
                                java.lang.String pageItems2 = com.xianchuang.Prefs.pageItems(i2);
                                if (pageItems2.trim().length() == 0) {
                                    size = keysOfPage(context, i2, matrixRows, matrixCols).size();
                                } else {
                                    size = splitKeys(pageItems2).size();
                                }
                                if (size < max) {
                                    break;
                                }
                                i2++;
                            }
                            if (i2 < 0) {
                                break;
                            }
                            java.lang.String remove = splitKeys.remove(splitKeys.size() - 1);
                            com.xianchuang.Prefs.pageItemsCommit(max2, join(splitKeys));
                            addItem(context, i2, remove, matrixRows, matrixCols);
                            z = true;
                        }
                        if (splitKeys.size() != splitKeys(com.xianchuang.Prefs.pageItems(max2)).size()) {
                            com.xianchuang.Prefs.pageItemsCommit(max2, join(splitKeys));
                        }
                    }
                }
            } catch (java.lang.Throwable unused) {
            }
            if (z) {
                invalidate();
            }
        }
        return z;
    }

    public static void removeItem(android.content.Context context, int i, java.lang.String str, int i2, int i3) {
        java.lang.String pageItems = com.xianchuang.Prefs.pageItems(i);
        java.util.ArrayList arrayList = new java.util.ArrayList();
        if (pageItems.trim().length() == 0) {
            try {
                java.util.Iterator<com.xianchuang.AppRepo.Item> it = pageItems(context, i, i2, i3).iterator();
                while (it.hasNext()) {
                    com.xianchuang.AppRepo.Item next = it.next();
                    java.lang.String flat = next == null ? null : next.flat();
                    if (flat != null && flat.trim().length() > 0) {
                        arrayList.add(flat.trim());
                    }
                }
            } catch (java.lang.Throwable unused) {
                arrayList = new java.util.ArrayList();
            }
        } else {
            for (java.lang.String str2 : pageItems.split("\\n")) {
                java.lang.String trim = str2.trim();
                if (trim.length() > 0 && !isEmptyMark(trim)) {
                    arrayList.add(trim);
                }
            }
        }
        java.util.ArrayList arrayList2 = new java.util.ArrayList();
        java.util.Iterator it2 = arrayList.iterator();
        while (it2.hasNext()) {
            java.lang.String str3 = (java.lang.String) it2.next();
            if (!str3.equals(str)) {
                arrayList2.add(str3);
            }
        }
        com.xianchuang.Prefs.pageItemsCommit(i, arrayList2.isEmpty() ? EMPTY_PAGE_MARK : join(arrayList2));
        if (!str.startsWith("a:") || str.length() <= 2) {
            return;
        }
        com.xianchuang.Prefs.unhideApp(str.substring(2));
        invalidate();
    }

    private static java.lang.String join(java.util.ArrayList<java.lang.String> arrayList) {
        java.lang.StringBuilder sb = new java.lang.StringBuilder();
        java.util.Iterator<java.lang.String> it = arrayList.iterator();
        while (it.hasNext()) {
            java.lang.String next = it.next();
            if (sb.length() > 0) {
                sb.append('\n');
            }
            sb.append(next);
        }
        return sb.toString();
    }

    public static synchronized boolean replaceItemKey(android.content.Context context, int i, java.lang.String str, java.lang.String str2) {
        synchronized (com.xianchuang.AppRepo.class) {
            if (str != null && str2 != null) {
                if (!str.equals(str2)) {
                    try {
                        java.lang.String pageItems = com.xianchuang.Prefs.pageItems(i);
                        java.util.ArrayList arrayList = new java.util.ArrayList();
                        for (java.lang.String str3 : pageItems.split("\\n")) {
                            java.lang.String trim = str3.trim();
                            if (trim.length() > 0) {
                                arrayList.add(trim);
                            }
                        }
                        java.util.Iterator it = arrayList.iterator();
                        boolean z = false;
                        while (it.hasNext()) {
                            java.lang.String str4 = (java.lang.String) it.next();
                            if (str4.equals(str)) {
                                z = true;
                            }
                            if (str4.equals(str2)) {
                                return false;
                            }
                        }
                        if (!z) {
                            return false;
                        }
                        for (int i2 = 0; i2 < arrayList.size(); i2++) {
                            if (((java.lang.String) arrayList.get(i2)).equals(str)) {
                                arrayList.set(i2, str2);
                            }
                        }
                        com.xianchuang.Prefs.pageItemsCommit(i, join(arrayList));
                        if (com.xianchuang.Prefs.hasItemLabel(str)) {
                            com.xianchuang.Prefs.setItemLabel(str2, com.xianchuang.Prefs.itemLabel(str));
                            com.xianchuang.Prefs.setItemLabel(str, null);
                        }
                        if (com.xianchuang.Prefs.hasItemDesc(str)) {
                            com.xianchuang.Prefs.setItemDesc(str2, com.xianchuang.Prefs.itemDesc(str));
                            com.xianchuang.Prefs.setItemDesc(str, null);
                        }
                        try {
                            java.io.File iconFile = iconFile(context, str);
                            java.io.File iconFile2 = iconFile(context, str2);
                            if (iconFile.exists() && iconFile.length() > 0 && !iconFile2.exists()) {
                                java.io.FileInputStream fileInputStream = new java.io.FileInputStream(iconFile);
                                java.io.FileOutputStream fileOutputStream = new java.io.FileOutputStream(iconFile2);
                                byte[] bArr = new byte[kotlin.io.ConstantsKt.DEFAULT_BUFFER_SIZE];
                                while (true) {
                                    int read = fileInputStream.read(bArr);
                                    if (read <= 0) {
                                        break;
                                    }
                                    fileOutputStream.write(bArr, 0, read);
                                }
                                fileOutputStream.close();
                                fileInputStream.close();
                            }
                        } catch (java.lang.Throwable unused) {
                        }
                        invalidate();
                        return true;
                    } catch (java.lang.Throwable unused2) {
                        return false;
                    }
                }
            }
            return false;
        }
    }

    /** v406: 单条网址项后台补名 (项已存在、没有走抓取链时也要能改名) */
    public static void retitleWebAsync(final android.content.Context context,
            final java.lang.String key, final java.lang.String url,
            final java.lang.Runnable done) {
        new java.lang.Thread(new java.lang.Runnable() {
            @Override
            public void run() {
                boolean changed = false;
                try {
                    changed = com.xianchuang.AppRepo.retitleWebItem(context, key, url);
                } catch (java.lang.Throwable t) {
                    changed = false;
                }
                if (!changed) {
                    return;
                }
                android.content.Context c2 = context;
                if (c2 instanceof android.app.Activity) {
                    ((android.app.Activity) c2).runOnUiThread(new java.lang.Runnable() {
                        @Override
                        public void run() {
                            try {
                                com.xianchuang.AppRepo.invalidate();
                                if (done != null) {
                                    done.run();
                                }
                            } catch (java.lang.Throwable t) {
                                // 不崩
                            }
                        }
                    });
                }
            }
        }).start();
    }

    private static volatile boolean audioTitleScanning = false;

    /** v408: 已导入的音频项补一次"改成元数据标题" (每台机一次, 上限 8 项) */
    public static void ensureAudioTitlesAsync(final android.content.Context context,
            final java.lang.Runnable done) {
        if (audioTitleScanning) {
            return;
        }
        try {
            if (com.xianchuang.Prefs.audioTitleScanDone()) {
                return;
            }
        } catch (java.lang.Throwable t) {
            return;
        }
        audioTitleScanning = true;
        new java.lang.Thread(new java.lang.Runnable() {
            @Override
            public void run() {
                int changed = 0;
                try {
                    java.util.ArrayList<java.lang.String> keys = new java.util.ArrayList<>();
                    int pageCount = com.xianchuang.Prefs.pageCount();
                    for (int p = 0; p < pageCount && keys.size() < 8; p++) {
                        java.lang.String raw;
                        try {
                            raw = com.xianchuang.Prefs.pageItems(p);
                        } catch (java.lang.Throwable t) {
                            raw = "";
                        }
                        if (raw == null || raw.trim().length() == 0) {
                            continue;
                        }
                        for (java.lang.String line : raw.split("\n")) {
                            java.lang.String key = line.trim();
                            if (key.length() == 0 || keys.size() >= 8
                                    || !key.startsWith("i:")) {
                                continue;
                            }
                            com.xianchuang.AppRepo.Item it =
                                    com.xianchuang.AppRepo.resolve(context, key);
                            if (it == null || it.launch == null) {
                                continue;
                            }
                            java.lang.String ty = it.launch.getType();
                            if (ty != null
                                    && ty.toLowerCase().startsWith("audio/")
                                    && it.launch.getData() != null) {
                                keys.add(key);
                            }
                        }
                    }
                    for (int i = 0; i < keys.size(); i++) {
                        java.lang.String key = keys.get(i);
                        try {
                            com.xianchuang.AppRepo.Item it =
                                    com.xianchuang.AppRepo.resolve(context, key);
                            if (it == null || it.launch == null) {
                                continue;
                            }
                            java.lang.String title = audioTitleLabel(context,
                                    it.launch.getData());
                            if (title == null || title.length() == 0) {
                                continue;
                            }
                            java.lang.String cur = com.xianchuang.Prefs.hasItemLabel(key)
                                    ? com.xianchuang.Prefs.itemLabel(key).trim() : "";
                            java.lang.String fromKey = "";
                            try {
                                int bar = key.indexOf(124);
                                fromKey = bar > 2 ? key.substring(2, bar) : "";
                            } catch (java.lang.Throwable t) {
                                fromKey = "";
                            }
                            boolean replaceable = cur.length() == 0
                                    || cur.equals(fromKey)
                                    || cur.indexOf(" - ") >= 0;
                            if (replaceable && !title.equals(cur)) {
                                com.xianchuang.Prefs.setItemLabel(key, title);
                                changed++;
                            }
                        } catch (java.lang.Throwable t) {
                            // 下一条
                        }
                    }
                    com.xianchuang.Prefs.setAudioTitleScanDone();
                } catch (java.lang.Throwable t) {
                    changed = 0;
                }
                boolean dirty = changed > 0;
                audioTitleScanning = false;
                if (dirty) {
                    android.content.Context c2 = context;
                    if (c2 instanceof android.app.Activity) {
                        ((android.app.Activity) c2).runOnUiThread(new java.lang.Runnable() {
                            @Override
                            public void run() {
                                try {
                                    com.xianchuang.AppRepo.invalidate();
                                    if (done != null) {
                                        done.run();
                                    }
                                } catch (java.lang.Throwable t) {
                                    // 不崩
                                }
                            }
                        });
                    }
                }
            }
        }).start();
    }

    private static volatile boolean webTitleScanning = false;

    /** v406: 面板启动补一轮网址项名称 (每台机一次; 上限 24 项) */
    public static void ensureWebTitlesAsync(final android.content.Context context,
            final java.lang.Runnable runnable) {
        if (webTitleScanning) {
            return;
        }
        // v407: 不再"每台机一次" —— 每次开面板都补一轮, 但只处理名字仍是
        // 裸域名/写错中文名 且该主机还没存到真名的项 (最多 6 条, 失败下次再来)
        webTitleScanning = true;
        new java.lang.Thread(new java.lang.Runnable() {
            @Override
            public void run() {
                int changed = 0;
                try {
                    java.util.ArrayList<java.lang.String[]> list = new java.util.ArrayList<>();
                    int pageCount = com.xianchuang.Prefs.pageCount();
                    for (int p = 0; p < pageCount && list.size() < 6; p++) {
                        java.lang.String raw;
                        try {
                            raw = com.xianchuang.Prefs.pageItems(p);
                        } catch (java.lang.Throwable t) {
                            raw = "";
                        }
                        if (raw == null || raw.trim().length() == 0) {
                            continue;
                        }
                        for (java.lang.String line : raw.split("\n")) {
                            java.lang.String key = line.trim();
                            if (key.length() == 0 || list.size() >= 6
                                    || !key.startsWith("w:")) {
                                continue;
                            }
                            com.xianchuang.AppRepo.Item it =
                                    com.xianchuang.AppRepo.resolve(context, key);
                            if (it == null) {
                                continue;
                            }
                            java.lang.String u = com.xianchuang.AppRepo.webUrlOf(it);
                            if (u == null || u.length() == 0 || list.size() >= 6) {
                                continue;
                            }
                            java.lang.String host = hostOf(u);
                            java.lang.String known = knownSiteName(host);
                            if (known != null && known.length() > 0) {
                                continue;                       // 已知站, 不用抓
                            }
                            if (com.xianchuang.Prefs.webTitle(host).length() > 0) {
                                continue;                       // 已抓到过
                            }
                            java.lang.String cur = com.xianchuang.Prefs.hasItemLabel(key)
                                    ? com.xianchuang.Prefs.itemLabel(key).trim() : "";
                            if (cur.length() > 0 && !looksLikeHost(cur)
                                    && !wrongKnownLabel(cur, null)) {
                                continue;                       // 用户自己起的名
                            }
                            list.add(new java.lang.String[]{key, u});
                        }
                    }
                    for (int i = 0; i < list.size(); i++) {
                        java.lang.String[] pair = list.get(i);
                        try {
                            if (com.xianchuang.AppRepo.retitleWebItem(context, pair[0], pair[1])) {
                                changed++;
                            }
                        } catch (java.lang.Throwable t) {
                            // 下一条
                        }
                    }
                    com.xianchuang.Prefs.setWebTitleScanDone();
                } catch (java.lang.Throwable t) {
                    changed = 0;
                }
                boolean dirty = changed > 0;
                webTitleScanning = false;
                if (dirty) {
                    android.content.Context c2 = context;
                    if (c2 instanceof android.app.Activity) {
                        ((android.app.Activity) c2).runOnUiThread(new java.lang.Runnable() {
                            @Override
                            public void run() {
                                try {
                                    com.xianchuang.AppRepo.invalidate();
                                    if (runnable != null) {
                                        runnable.run();
                                    }
                                } catch (java.lang.Throwable t) {
                                    // 不崩
                                }
                            }
                        });
                    }
                }
            }
        }).start();
    }

    public static void ensureWebDescsAsync(android.content.Context context, java.lang.Runnable runnable) {
        ensureWebDescsAsync(context, runnable, false);
    }

    public static void ensureWebDescsAsync(final android.content.Context context, final java.lang.Runnable runnable, boolean z) {
        if (webDescScanning) {
            return;
        }
        if (!z) {
            try {
                if (com.xianchuang.Prefs.webDescScanDone()) {
                    return;
                }
            } catch (java.lang.Throwable unused) {
                return;
            }
        }
        webDescScanning = true;
        new java.lang.Thread(new java.lang.Runnable() { // from class: com.xianchuang.AppRepo.2
            @Override // java.lang.Runnable
            public void run() {
                int i;
                java.lang.String str;
                com.xianchuang.AppRepo.Item resolve;
                java.lang.String webUrlOf;
                try {
                    java.util.ArrayList arrayList = new java.util.ArrayList();
                    int pageCount = com.xianchuang.Prefs.pageCount();
                    for (int i2 = 0; i2 < pageCount; i2++) {
                        if (arrayList.size() >= 24) {
                            break;
                        }
                        try {
                            str = com.xianchuang.Prefs.pageItems(i2);
                        } catch (java.lang.Throwable unused2) {
                            str = "";
                        }
                        if (str != null && str.trim().length() != 0) {
                            for (java.lang.String str2 : str.split("\\n")) {
                                java.lang.String trim = str2.trim();
                                if (trim.length() != 0 && arrayList.size() < 24 && ((trim.startsWith("w:") || trim.startsWith("i:")) && (resolve = com.xianchuang.AppRepo.resolve(context, trim)) != null && com.xianchuang.AppRepo.isWebItem(resolve) && com.xianchuang.Prefs.itemDesc(trim).length() <= 0 && (webUrlOf = com.xianchuang.AppRepo.webUrlOf(resolve)) != null)) {
                                    arrayList.add(new java.lang.String[]{trim, webUrlOf});
                                }
                            }
                        }
                    }
                    i = 0;
                    for (int i3 = 0; i3 < arrayList.size(); i3++) {
                        try {
                            java.lang.String[] strArr = (java.lang.String[]) arrayList.get(i3);
                            if (com.xianchuang.Prefs.itemDesc(strArr[0]).length() <= 0 && com.xianchuang.AppRepo.fetchWebIdentitySync(context, strArr[0], strArr[1], false)) {
                                i++;
                            }
                        } catch (java.lang.Throwable unused3) {
                        }
                    }
                    com.xianchuang.Prefs.setWebDescScanDone();
                } catch (java.lang.Throwable unused4) {
                    i = 0;
                }
                boolean z2 = i > 0;
                com.xianchuang.AppRepo.webDescScanning = false;
                if (z2) {
                    android.content.Context context2 = context;
                    if (context2 instanceof android.app.Activity) {
                        ((android.app.Activity) context2).runOnUiThread(new java.lang.Runnable() { // from class: com.xianchuang.AppRepo.2.1
                            @Override // java.lang.Runnable
                            public void run() {
                                try {
                                    com.xianchuang.AppRepo.invalidate();
                                    if (runnable != null) {
                                        runnable.run();
                                    }
                                } catch (java.lang.Throwable unused5) {
                                }
                            }
                        });
                    }
                }
            }
        }).start();
    }

    public static synchronized boolean moveItemToPage(android.content.Context context, int i, java.lang.String str, int i2) {
        synchronized (com.xianchuang.AppRepo.class) {
            if (i != i2 && i2 >= 0) {
                try {
                    if (i2 < com.xianchuang.Prefs.pageCount()) {
                        java.lang.String pageItems = com.xianchuang.Prefs.pageItems(i);
                        if (pageItems.trim().length() == 0) {
                            java.util.ArrayList arrayList = new java.util.ArrayList();
                            try {
                                java.util.Iterator<com.xianchuang.AppRepo.Item> it = pageItems(context, i, com.xianchuang.Prefs.matrixRows(), com.xianchuang.Prefs.matrixCols()).iterator();
                                while (it.hasNext()) {
                                    com.xianchuang.AppRepo.Item next = it.next();
                                    java.lang.String flat = next == null ? null : next.flat();
                                    if (flat != null && flat.trim().length() > 0) {
                                        arrayList.add(flat.trim());
                                    }
                                }
                            } catch (java.lang.Throwable unused) {
                            }
                            java.util.ArrayList arrayList2 = new java.util.ArrayList();
                            java.util.Iterator it2 = arrayList.iterator();
                            boolean z = false;
                            while (it2.hasNext()) {
                                java.lang.String str2 = (java.lang.String) it2.next();
                                if (str2.equals(str)) {
                                    z = true;
                                } else {
                                    arrayList2.add(str2);
                                }
                            }
                            if (!z) {
                                return false;
                            }
                            com.xianchuang.Prefs.pageItemsCommit(i, arrayList2.isEmpty() ? EMPTY_PAGE_MARK : join(arrayList2));
                            if (str.startsWith("a:") && str.length() > 2) {
                                com.xianchuang.Prefs.unhideApp(str.substring(2));
                            }
                            addItem(context, i2, str, com.xianchuang.Prefs.matrixRows(), com.xianchuang.Prefs.matrixCols());
                            invalidate();
                            return true;
                        }
                        java.util.ArrayList arrayList3 = new java.util.ArrayList();
                        boolean z2 = false;
                        for (java.lang.String str3 : pageItems.split("\\n")) {
                            java.lang.String trim = str3.trim();
                            if (trim.equals(str)) {
                                z2 = true;
                            } else if (trim.length() > 0 && !isEmptyMark(trim)) {
                                arrayList3.add(trim);
                            }
                        }
                        if (!z2) {
                            return false;
                        }
                        com.xianchuang.Prefs.pageItemsCommit(i, arrayList3.isEmpty() ? EMPTY_PAGE_MARK : join(arrayList3));
                        addItem(context, i2, str, com.xianchuang.Prefs.matrixRows(), com.xianchuang.Prefs.matrixCols());
                        invalidate();
                        return true;
                    }
                } catch (java.lang.Throwable unused2) {
                    return false;
                }
            }
            return false;
        }
    }

    public static synchronized boolean applyVisualOrder(android.content.Context context, int i, java.util.List<java.lang.Integer> list) {
        java.util.ArrayList<java.lang.String> arrayList;
        synchronized (com.xianchuang.AppRepo.class) {
            if (list != null) {
                try {
                    if (!list.isEmpty()) {
                        java.lang.String pageItems = com.xianchuang.Prefs.pageItems(i);
                        if (pageItems.trim().length() == 0) {
                            arrayList = keysOfPage(context, i, com.xianchuang.Prefs.matrixRows(), com.xianchuang.Prefs.matrixCols());
                        } else {
                            arrayList = new java.util.ArrayList<>();
                            for (java.lang.String str : pageItems.split("\\n")) {
                                java.lang.String trim = str.trim();
                                if (trim.length() > 0 && !isEmptyMark(trim)) {
                                    arrayList.add(trim);
                                }
                            }
                        }
                        if (arrayList.isEmpty()) {
                            return false;
                        }
                        java.util.ArrayList arrayList2 = new java.util.ArrayList();
                        for (java.lang.Integer num : list) {
                            if (num != null && num.intValue() >= 0 && num.intValue() < arrayList.size() && !arrayList2.contains(arrayList.get(num.intValue()))) {
                                arrayList2.add(arrayList.get(num.intValue()));
                            }
                        }
                        java.util.Iterator<java.lang.String> it = arrayList.iterator();
                        while (it.hasNext()) {
                            java.lang.String next = it.next();
                            if (!arrayList2.contains(next)) {
                                arrayList2.add(next);
                            }
                        }
                        com.xianchuang.Prefs.pageItemsCommit(i, join(arrayList2));
                        invalidate();
                        return true;
                    }
                } catch (java.lang.Throwable unused) {
                    return false;
                }
            }
            return false;
        }
    }

    public static java.util.ArrayList<java.lang.String[]> usedForegrounds() {
        java.util.ArrayList<java.lang.String[]> arrayList = new java.util.ArrayList<>();
        try {
            java.util.HashSet<java.lang.String> libFavs = com.xianchuang.Prefs.libFavs();
            java.util.Map<java.lang.String, ?> allPrefs = com.xianchuang.Prefs.allPrefs();
            java.util.TreeSet treeSet = new java.util.TreeSet(allPrefs.keySet());
            java.util.HashSet hashSet = new java.util.HashSet();
            java.util.Iterator it = treeSet.iterator();
            while (it.hasNext()) {
                java.lang.String str = (java.lang.String) it.next();
                if (str.startsWith("dg_fg_") && !str.equals("dg_fg_ink")) {
                    java.lang.Object obj = allPrefs.get(str);
                    if (obj instanceof java.lang.String) {
                        java.lang.String str2 = (java.lang.String) obj;
                        if (str2.length() > 2 && str2.charAt(0) == 'v') {
                            java.lang.String substring = str2.substring(2);
                            if (libFavs.contains(substring) && hashSet.add(substring)) {
                                java.lang.String libFavName = com.xianchuang.Prefs.libFavName(substring);
                                if (libFavName == null || libFavName.length() <= 0) {
                                    libFavName = labelForFgKey(str.substring(6));
                                }
                                arrayList.add(new java.lang.String[]{libFavName, substring});
                            }
                        }
                    }
                }
            }
        } catch (java.lang.Throwable unused) {
        }
        return arrayList;
    }

    private static java.lang.String labelForFgKey(java.lang.String str) {
        if (str != null) {
            try {
                if (str.length() >= 2) {
                    if (str.startsWith("a:")) {
                        java.lang.String substring = str.substring(2);
                        java.util.HashMap<java.lang.String, com.xianchuang.AppRepo.App> hashMap = byPkg;
                        com.xianchuang.AppRepo.App app = hashMap != null ? hashMap.get(substring) : null;
                        return (app == null || app.label == null || app.label.length() <= 0) ? substring : app.label;
                    }
                    int indexOf = str.indexOf(124);
                    if (indexOf > 2) {
                        return str.substring(2, indexOf);
                    }
                    return str.substring(2);
                }
            } catch (java.lang.Throwable unused) {
                return com.xianchuang.LangKit.t("常用");
            }
        }
        return com.xianchuang.LangKit.t("常用");
    }

    public static java.util.ArrayList<java.lang.String> folderKeys(java.lang.String str) {
        java.lang.String folderItems = null;
        java.util.ArrayList<java.lang.String> arrayList = new java.util.ArrayList<>();
        try {
            folderItems = com.xianchuang.Prefs.folderItems(str);
        } catch (java.lang.Throwable unused) {
        }
        if (folderItems == null) {
            return arrayList;
        }
        for (java.lang.String str2 : folderItems.split("\n")) {
            java.lang.String trim = str2.trim();
            if (trim.length() > 0 && !arrayList.contains(trim)) {
                arrayList.add(trim);
            }
        }
        return arrayList;
    }

    public static java.util.List<com.xianchuang.AppRepo.Item> folderItems(android.content.Context context, java.lang.String str) {
        java.util.ArrayList arrayList = new java.util.ArrayList();
        if (str != null && str.startsWith("f:")) {
            java.util.Iterator<java.lang.String> it = folderKeys(str.substring(2)).iterator();
            while (it.hasNext()) {
                com.xianchuang.AppRepo.Item itemOfKey = itemOfKey(context, it.next());
                if (itemOfKey != null) {
                    arrayList.add(itemOfKey);
                }
            }
        }
        return arrayList;
    }

    public static java.lang.String createFolder(int i, java.lang.String str) {
        java.lang.String l = java.lang.Long.toString(java.lang.System.currentTimeMillis(), 36);
        java.lang.String str2 = "f:" + l;
        java.lang.String str3 = "";
        if (str == null) {
            str = "";
        }
        com.xianchuang.Prefs.folderName(l, str);
        com.xianchuang.Prefs.folderItemsCommit(l, "");
        java.lang.String pageItems = com.xianchuang.Prefs.pageItems(i);
        if (pageItems != null) {
            str3 = pageItems.trim();
        }
        if (str3.length() == 0) {
            str3 = str2;
        } else if (!str3.contains(str2)) {
            str3 = str3 + "\n" + str2;
        }
        com.xianchuang.Prefs.pageItemsCommit(i, str3);
        return str2;
    }

    public static void moveIntoFolder(android.content.Context context, int i, java.lang.String str, java.lang.String str2, int i2, int i3) {
        if (str == null || str2 == null || !str.startsWith("f:") || str2.equals(str)) {
            return;
        }
        java.lang.String substring = str.substring(2);
        java.util.ArrayList<java.lang.String> folderKeys = folderKeys(substring);
        if (!folderKeys.contains(str2)) {
            folderKeys.add(str2);
        }
        com.xianchuang.Prefs.folderItemsCommit(substring, join(folderKeys));
        if (str2.startsWith("f:")) {
            return;
        }
        removeItem(context, i, str2, i2, i3);
    }

    public static void removeFromFolder(java.lang.String str, java.lang.String str2) {
        if (str == null || str2 == null || !str.startsWith("f:")) {
            return;
        }
        java.lang.String substring = str.substring(2);
        java.util.ArrayList<java.lang.String> folderKeys = folderKeys(substring);
        if (folderKeys.remove(str2)) {
            com.xianchuang.Prefs.folderItemsCommit(substring, join(folderKeys));
        }
    }

    public static void ejectFromFolder(int i, java.lang.String str, java.lang.String str2) {
        if (str == null || str2 == null) {
            return;
        }
        removeFromFolder(str, str2);
        java.lang.String pageItems = com.xianchuang.Prefs.pageItems(i);
        java.lang.String trim = pageItems == null ? "" : pageItems.trim();
        java.lang.StringBuilder sb = new java.lang.StringBuilder();
        for (java.lang.String str3 : trim.split("\n")) {
            java.lang.String trim2 = str3.trim();
            if (trim2.length() != 0 && !trim2.equals(str2)) {
                if (sb.length() > 0) {
                    sb.append('\n');
                }
                sb.append(trim2);
            }
        }
        if (sb.length() > 0) {
            sb.append('\n');
        }
        sb.append(str2);
        com.xianchuang.Prefs.pageItemsCommit(i, sb.toString());
    }

    public static void dissolveFolder(int i, java.lang.String str) {
        if (str == null || !str.startsWith("f:")) {
            return;
        }
        java.lang.String substring = str.substring(2);
        java.util.ArrayList<java.lang.String> folderKeys = folderKeys(substring);
        java.lang.String pageItems = com.xianchuang.Prefs.pageItems(i);
        java.lang.String trim = pageItems == null ? "" : pageItems.trim();
        java.lang.StringBuilder sb = new java.lang.StringBuilder();
        for (java.lang.String str2 : trim.split("\n")) {
            java.lang.String trim2 = str2.trim();
            if (trim2.length() != 0 && !trim2.equals(str)) {
                if (sb.length() > 0) {
                    sb.append('\n');
                }
                sb.append(trim2);
            }
        }
        java.util.Iterator<java.lang.String> it = folderKeys.iterator();
        while (it.hasNext()) {
            java.lang.String next = it.next();
            if (sb.length() > 0) {
                sb.append('\n');
            }
            sb.append(next);
        }
        com.xianchuang.Prefs.pageItemsCommit(i, sb.toString());
        com.xianchuang.Prefs.folderPurge(substring);
    }

    public static void reorderFolder(java.lang.String str, int i, int i2) {
        if (str == null || !str.startsWith("f:")) {
            return;
        }
        java.lang.String substring = str.substring(2);
        java.util.ArrayList<java.lang.String> folderKeys = folderKeys(substring);
        if (i < 0 || i2 < 0 || i >= folderKeys.size() || i2 >= folderKeys.size() || i == i2) {
            return;
        }
        folderKeys.add(i2, folderKeys.remove(i));
        com.xianchuang.Prefs.folderItemsCommit(substring, join(folderKeys));
    }

    public static void clearFolder(int i, java.lang.String str) {
        if (str == null || !str.startsWith("f:")) {
            return;
        }
        java.lang.String substring = str.substring(2);
        java.lang.String pageItems = com.xianchuang.Prefs.pageItems(i);
        java.lang.String trim = pageItems == null ? "" : pageItems.trim();
        java.lang.StringBuilder sb = new java.lang.StringBuilder();
        for (java.lang.String str2 : trim.split("\n")) {
            java.lang.String trim2 = str2.trim();
            if (trim2.length() != 0 && !trim2.equals(str)) {
                if (sb.length() > 0) {
                    sb.append('\n');
                }
                sb.append(trim2);
            }
        }
        com.xianchuang.Prefs.pageItemsCommit(i, sb.toString());
        com.xianchuang.Prefs.folderPurge(substring);
    }

    /* JADX WARN: Can't wrap try/catch for region: R(9:1|2|(5:4|(3:6|(2:13|(2:15|16)(2:17|18))(2:10|11)|12)|19|20|(11:22|(1:24)(1:74)|25|(15:27|28|29|30|31|32|33|34|(5:37|38|39|41|35)|57|58|(2:60|49)|47|48|49)|65|66|67|68|69|70|71))|75|67|68|69|70|71) */
    /* JADX WARN: Code restructure failed: missing block: B:73:0x0201, code lost:
    
        r1 = -12613930;
     */
    /*
        Code decompiled incorrectly, please refer to instructions dump.
        To view partially-correct add '--show-bad-code' argument
    */
    private static Drawable folderIcon(Context ctx, Item item, int style, int i3, int i4, int i5, int i6) {
        try {
            float w = 160f;
            float left = 0.05f * w;
            float edge = 0.95f * w;
            float bodyTop = 0.42f * w;
            float radius = 0.15f * w;

            List<Item> items = folderItems(ctx, item.key);
            int n = Math.min(4, items.size());
            ArrayList<Drawable> icons = new ArrayList<Drawable>();
            for (int k = 0; k < n; k++) {
                Item sub = items.get(k);
                if (sub != null && sub.kind == KIND_FOLDER) continue;
                Drawable d = iconFor(ctx, sub, style, i3, i4, i5, i6);
                if (d != null) icons.add(d);
            }
            int count = icons.size();

            Bitmap plate = Bitmap.createBitmap(160, 160, Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(plate);

            if (count > 0) {
                float cell = 0.66f * w;
                float startX = (w - cell) / 2f;
                float startY = bodyTop - 0.36f * cell;
                float step = 0f;
                if (count > 1) {
                    float byW = Math.min(0.07f * w, (startX - 0.012f * w) / (float) (count - 1));
                    float byH = (startY - 0.03f * w) / (float) (count - 1);
                    step = Math.min(byW, byH);
                }
                int px = Math.max(2, (int) cell);

                Paint shadow = new Paint(3);
                shadow.setShadowLayer(Math.max(1.5f, 0.018f * w), 0f, Math.max(1f, 0.008f * w), 0x70000000);
                Paint halo = new Paint(3);
                halo.setColorFilter(new PorterDuffColorFilter(0xA6141414, PorterDuff.Mode.SRC_IN));
                float haloR = Math.max(1.2f, 0.016f * w);

                for (int k = 0; k < count; k++) {
                    Drawable d = icons.get(k);
                    float off = (float) (count - 1 - k) * step;
                    float x = startX - off;
                    float y = startY - off;

                    Bitmap bmp = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888);
                    d.setBounds(0, 0, px, px);
                    d.draw(new Canvas(bmp));
                    for (int q = 0; q < 12; q++) {
                        double ang = (double) q * Math.PI / 6.0;
                        canvas.drawBitmap(bmp, (float) Math.cos(ang) * haloR + x, (float) Math.sin(ang) * haloR + y, halo);
                    }
                    canvas.drawBitmap(bmp, x, y, shadow);
                    if (bmp != null) bmp.recycle();
                    d.setBounds((int) x, (int) y, (int) x + px, (int) y + px);
                    d.draw(canvas);
                }
            }

            Path path = new Path();
            float r = radius;
            path.moveTo(left, bodyTop + r);
            path.quadTo(left, bodyTop, left + r, bodyTop);
            path.quadTo(0.5f * w, bodyTop + 0.22f * w, edge - r, bodyTop);
            path.quadTo(edge, bodyTop, edge, bodyTop + r);
            path.lineTo(edge, edge - r);
            path.quadTo(edge, edge, edge - r, edge);
            path.lineTo(left + r, edge);
            path.quadTo(left, edge, left, edge - r);
            path.close();

            Paint paint = new Paint(1);
            int accent;
            try {
                accent = Palette.monetAccent(ctx);
            } catch (Throwable t) {
                accent = 0xff3f86d6;
            }
            paint.setColor(Palette.liftTint(accent));
            canvas.drawPath(path, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(Math.max(1f, 0.014f * w));
            paint.setColor(0x2e000000);
            canvas.drawPath(path, paint);
            paint.setStyle(Paint.Style.FILL);

            return new BitmapDrawable(ctx.getResources(), plate);
        } catch (Throwable t) {
            return null;
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    public static com.xianchuang.AppRepo.Item resolve(android.content.Context context, java.lang.String str) {
        java.lang.String substring;
        int indexOf;
        android.content.Intent intent;
        android.content.Intent intent2;
        com.xianchuang.AppRepo.App app;
        if (str.startsWith("f:")) {
            java.lang.String substring2 = str.substring(2);
            if (substring2.length() == 0) {
                return null;
            }
            java.lang.String folderName = com.xianchuang.Prefs.folderName(substring2);
            if (folderName == null || folderName.length() <= 0) {
                folderName = com.xianchuang.LangKit.t("容器");
            }
            return new com.xianchuang.AppRepo.Item(4, str, null, null, folderName, null, null, null);
        }
        if (str.startsWith("a:")) {
            java.lang.String substring3 = str.substring(2);
            java.util.List<com.xianchuang.AppRepo.App> apps = apps(context);
            java.util.HashMap<java.lang.String, com.xianchuang.AppRepo.App> hashMap = byPkg;
            com.xianchuang.AppRepo.App app2 = hashMap == null ? null : hashMap.get(substring3);
            if (app2 == null && apps != null) {
                for (com.xianchuang.AppRepo.App app3 : apps) {
                    if (substring3.equals(app3.pkg)) {
                        app = app3;
                        break;
                    }
                }
            }
            app = app2;
            if (app == null) {
                try {
                    android.content.Intent launchIntentForPackage = context.getPackageManager().getLaunchIntentForPackage(substring3);
                    if (launchIntentForPackage == null) {
                        launchIntentForPackage = new android.content.Intent();
                    }
                    com.xianchuang.AppRepo.App app4 = new com.xianchuang.AppRepo.App(substring3, substring3, null, launchIntentForPackage);
                    return new com.xianchuang.AppRepo.Item(0, str, app4.pkg, null, labelOverride(str, app4.label), null, app4.launch, app4);
                } catch (java.lang.Throwable unused) {
                    com.xianchuang.AppRepo.App app5 = new com.xianchuang.AppRepo.App(substring3, substring3, null, new android.content.Intent());
                    return new com.xianchuang.AppRepo.Item(0, str, app5.pkg, null, labelOverride(str, app5.label), null, app5.launch, app5);
                }
            }
            return new com.xianchuang.AppRepo.Item(0, str, app.pkg, null, labelOverride(str, app.label), null, app.launch, app);
        }
        if (str.startsWith("s:")) {
            java.lang.String substring4 = str.substring(2);
            int indexOf2 = substring4.indexOf(47);
            if (indexOf2 <= 0) {
                return null;
            }
            java.lang.String substring5 = substring4.substring(0, indexOf2);
            java.lang.String substring6 = substring4.substring(indexOf2 + 1);
            if (findRef(substring5, substring6) == null) {
                shortRefs(context);
                findRef(substring5, substring6);
            }
            return new com.xianchuang.AppRepo.Item(1, str, substring5, substring6, labelOverride(str, shortcutLabel(context, substring5, substring6)), null, null, null);
        }
        if (str.startsWith("i:")) {
            java.lang.String substring7 = str.substring(2);
            int indexOf3 = substring7.indexOf(124);
            if (indexOf3 <= 0) {
                return null;
            }
            java.lang.String substring8 = substring7.substring(0, indexOf3);
            try {
                android.content.Intent parseUri = android.content.Intent.parseUri(substring7.substring(indexOf3 + 1), 0);
                parseUri.addFlags(268435456);
                // v362: 项名/地址里不带"交给谁" (键只存 content:// 裸地址),
                // 用户在「打开方式」里钉过的打开者单独记在 Prefs, 解析时补回
                // 显式组件 —— 否则每次点都回到系统默认 (例如网易云)
                try {
                    java.lang.String pin = com.xianchuang.Prefs.itemOpen(str);
                    if (pin != null && pin.length() > 0) {
                        int sp = pin.indexOf(47);
                        if (sp > 0 && sp < pin.length() - 1) {
                            java.lang.String pk = pin.substring(0, sp);
                            java.lang.String ac = pin.substring(sp + 1);
                            if (ac.startsWith(".")) {
                                ac = pk + ac;
                            }
                            parseUri.setComponent(new android.content.ComponentName(pk, ac));
                        }
                    }
                } catch (java.lang.Throwable tPin) {
                    // 钉选失效就按原来的走
                }
                intent2 = parseUri;
            } catch (java.lang.Throwable unused2) {
                intent2 = null;
            }
            return new com.xianchuang.AppRepo.Item(3, str, null, null, labelOverride(str, substring8), null, intent2, null);
        }
        if (str.startsWith("d:")) {
            java.lang.String[] split = str.substring(2).split("\\|", 3);
            if (split.length < 3) {
                return null;
            }
            java.lang.String str2 = split[0];
            java.lang.String str3 = split[1];
            java.lang.String[] split2 = split[2].split(";;");
            android.content.Intent intent3 = null;
            for (int i = 0; i < split2.length && intent3 == null; i++) {
                java.lang.String trim = split2[i].trim();
                if (trim.length() != 0) {
                    try {
                        android.content.Intent intent4 = new android.content.Intent("android.intent.action.VIEW", android.net.Uri.parse(trim));
                        if (str3 != null && str3.length() > 0) {
                            intent4.setPackage(str3);
                        }
                        if (context.getPackageManager().resolveActivity(intent4, 0) != null) {
                            intent3 = intent4;
                        }
                    } catch (java.lang.Throwable unused3) {
                    }
                }
            }
            if (intent3 != null || str3 == null || str3.length() <= 0) {
                intent = intent3;
            } else {
                try {
                    intent = context.getPackageManager().getLaunchIntentForPackage(str3);
                } catch (java.lang.Throwable unused4) {
                    intent = null;
                }
            }
            if (intent != null) {
                intent.addFlags(268435456);
            }
            return new com.xianchuang.AppRepo.Item(3, str, str3, null, labelOverride(str, str2), split2.length > 0 ? split2[0] : null, intent, null);
        }
        if (!str.startsWith("w:") || (indexOf = (substring = str.substring(2)).indexOf(124)) <= 0) {
            return null;
        }
        return new com.xianchuang.AppRepo.Item(2, str, null, null, labelOverride(str, substring.substring(0, indexOf)), substring.substring(indexOf + 1), null, null);
    }

    private static java.lang.String labelOverride(java.lang.String str, java.lang.String str2) {
        try {
            if (com.xianchuang.Prefs.hasItemLabel(str)) {
                java.lang.String itemLabel = com.xianchuang.Prefs.itemLabel(str);
                return itemLabel == null ? "" : cleanLabel(itemLabel);
            }
        } catch (java.lang.Throwable unused) {
        }
        // v407: 网址项没显式名, 且默认名还是裸域名 -> 用该主机抓到的页面真名
        try {
            java.lang.String u = urlOfKey(str);
            if (u != null && looksLikeHost(str2)) {
                java.lang.String t = com.xianchuang.Prefs.webTitle(hostOf(u));
                if (t != null && t.length() > 0) {
                    return cleanLabel(t);
                }
            }
        } catch (java.lang.Throwable unused2) {
            // 回落默认名
        }
        return cleanLabel(str2);
    }

    /** v368: 名称去掉文件格式后缀 (反馈 "添加的文件应去掉格式后缀") ——
     *  「锦零 - 豆花之歌.mp3」显示为「锦零 - 豆花之歌」; 只认常见后缀,
     *  且点号前要有内容 (避免把 "v1.0" 这类当后缀切掉)。 */
    public static java.lang.String stripFileExt(java.lang.String str) {
        if (str == null) {
            return "";
        }
        int dot = str.lastIndexOf('.');
        if (dot <= 0 || dot >= str.length() - 1) {
            return str;
        }
        java.lang.String ext = str.substring(dot + 1).toLowerCase();
        if (ext.length() > 5) {
            return str;
        }
        java.lang.String[] exts = { "mp3", "mp4", "m4a", "flac", "wav", "aac",
                "ogg", "opus", "amr", "ape", "wma", "mid",
                "jpg", "jpeg", "png", "gif", "webp", "bmp", "heic",
                "pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx",
                "txt", "md", "epub", "mobi", "csv", "json", "xml",
                "html", "htm", "svg", "apk", "zip", "rar", "7z", "tar", "gz" };
        for (int i = 0; i < exts.length; i++) {
            if (exts[i].equals(ext)) {
                return str.substring(0, dot).trim();
            }
        }
        return str;
    }

    public static java.lang.String cleanLabel(java.lang.String str) {
        if (str == null) {
            return "";
        }
        str = stripFileExt(str);
        java.lang.StringBuilder sb = new java.lang.StringBuilder(str.length());
        int i = 0;
        while (i < str.length()) {
            int codePointAt = str.codePointAt(i);
            if (!isInvisibleCp(codePointAt)) {
                sb.appendCodePoint(codePointAt);
            }
            i += java.lang.Character.charCount(codePointAt);
        }
        return sb.toString().trim();
    }

    private static boolean isInvisibleCp(int i) {
        int type;
        return i == 8203 || i == 8204 || i == 8205 || i == 65279 || i == 173 || i == 8288 || (type = java.lang.Character.getType(i)) == 16 || type == 15;
    }

    public static java.lang.String liveLabelOf(com.xianchuang.AppRepo.Item item) {
        if (item == null) {
            return "";
        }
        return labelOverride(item.key, item.label);
    }

    private static com.xianchuang.AppRepo.Item fromApp(com.xianchuang.AppRepo.App app) {
        return new com.xianchuang.AppRepo.Item(0, app.flat(), app.pkg, null, cleanLabel(app.label), null, app.launch, app);
    }

    public static android.graphics.drawable.Drawable iconFor(android.content.Context context, com.xianchuang.AppRepo.Item item, int i) {
        return iconFor(context, item, i, 0, 0, 0, 0);
    }

    public static android.graphics.drawable.Drawable rawAppIcon(android.content.Context context, com.xianchuang.AppRepo.Item item) {
        if (context == null || item == null) {
            return null;
        }
        java.lang.String p = item.pkg;
        if ((p == null || p.length() == 0) && item.app != null) {
            p = item.app.pkg;
        }
        if (p == null || p.length() == 0) {
            return null;
        }
        try {
            android.content.pm.PackageManager pm = context.getPackageManager();
            android.content.pm.ApplicationInfo ai = pm.getApplicationInfo(p, 0);
            android.graphics.drawable.Drawable d = ai.loadIcon(pm);
            if (d != null) {
                return d;
            }
        } catch (java.lang.Throwable unused) {
        }
        try {
            return context.getPackageManager().getApplicationIcon(p);
        } catch (java.lang.Throwable unused2) {
            return null;
        }
    }

    /* JADX WARN: Removed duplicated region for block: B:36:0x00d9  */
    /* JADX WARN: Removed duplicated region for block: B:41:0x00e4 A[Catch: all -> 0x012c, TryCatch #3 {all -> 0x012c, blocks: (B:3:0x0004, B:5:0x0009, B:8:0x000e, B:61:0x0034, B:17:0x0103, B:22:0x010b, B:25:0x011c, B:62:0x004c, B:63:0x005b, B:11:0x0074, B:13:0x0079, B:27:0x0082, B:28:0x0099, B:30:0x009d, B:32:0x00a7, B:37:0x00db, B:41:0x00e4, B:53:0x00f2), top: B:2:0x0004 }] */
    /*
        Code decompiled incorrectly, please refer to instructions dump.
        To view partially-correct add '--show-bad-code' argument
    */
    /** "+" 占位格的图标: 描边圆角底板 + 居中 "+" (按 96px 画布绘制,
     *  由 ImageView 等比缩放, 与普通图标同一套尺寸规则) */
    private static Drawable addCellIcon(Context ctx) {
        int sz = 96;
        Bitmap bm = Bitmap.createBitmap(sz, sz, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bm);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        float r = sz * 0.26f;
        p.setStyle(Paint.Style.FILL);
        p.setColor(0x26FFFFFF);
        c.drawRoundRect(new RectF(1f, 1f, sz - 1f, sz - 1f), r, r, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(Math.max(1f, sz * 0.012f));
        p.setColor(0x66FFFFFF);
        c.drawRoundRect(new RectF(1f, 1f, sz - 1f, sz - 1f), r, r, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(sz * 0.055f);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setColor(0xF2FFFFFF);
        float m = sz * 0.33f;
        c.drawLine(m, sz / 2f, sz - m, sz / 2f, p);
        c.drawLine(sz / 2f, m, sz / 2f, sz - m, p);
        return new BitmapDrawable(ctx.getResources(), bm);
    }

    public static Drawable iconFor(Context ctx, Item item, int style, int i3, int i4, int i5, int i6) {
        try {
            // "+" 占位格: 走和普通格同一条取图路径 —— 尺寸/缩放/居中都由
            // 图表自己算, 不再另建一套格内布局 (空页会因此比有项时偏大)
            if (item != null && "add:cell".equals(item.key)) {
                return addCellIcon(ctx);
            }
            if (item.kind == KIND_FOLDER) {
                return folderIcon(ctx, item, style, i3, i4, i5, i6);
            }
            Drawable base = null;
            if (item.kind == KIND_WEB) {
                Bitmap saved = null;
                try {
                    File f = iconFile(ctx, item.key);
                    if (f.exists()) {
                        FileInputStream in = new FileInputStream(f);
                        saved = BitmapFactory.decodeStream(in);
                        in.close();
                    }
                } catch (Throwable t) {
                    saved = null;
                }
                if (saved != null) {
                    if (style == 0) {
                        base = shapedUserImage(ctx, new BitmapDrawable(ctx.getResources(), saved), i3, i4, i5, i6);
                    } else {
                        base = webPlateIcon(ctx, saved, style, i3, i4, i5, i6);
                    }
                } else {
                    base = new BitmapDrawable(ctx.getResources(), webBitmap(ctx, style, i3, i4, i5, i6));
                }
            } else if (item.kind == KIND_INTENT) {
                Bitmap b = intentIconBitmap(ctx, item);
                if (b != null) {
                    base = shapedUserImage(ctx, new BitmapDrawable(ctx.getResources(), b), i3, i4, i5, i6);
                }
            } else if (item.kind == KIND_SHORTCUT) {
                ShortRef ref = findRef(item.pkg, item.shortId);
                if (ref == null) {
                    shortRefs(ctx);
                    ref = findRef(item.pkg, item.shortId);
                }
                Drawable img = null;
                if (ref != null) {
                    if (!ref.photoChecked) {
                        ref.photoChecked = true;
                        Bitmap photo = imageIntentBitmap(ctx, refIntent(ref), 256);
                        ref.photoCache = photo == null ? null : new BitmapDrawable(ctx.getResources(), photo);
                    }
                    img = ref.photoCache;
                }
                if (img == null) {
                    img = ref == null ? null : shortcutRefIcon(ctx, ref);
                }
                if (img != null) {
                    base = shortcutComposite(ctx, img, style, i3, i4, i5, i6);
                }
            } else {
                base = shapedForApp(ctx, item.app, style, i3, i4, i5, i6);
            }
            if (base != null) {
                // 应用图标这条链 (shapedForApp) 自己已经把前景合成进去了,
                // 再叠一层 foregroundDrawable 就会变成双重前景
                if (item.kind == KIND_APP) {
                    // 应用图标的前景已在 shapedForApp 里合成, 不再叠第二层
                    return base;
                }
                Drawable fg = foregroundDrawable(ctx, item, style, i3, i4, i5, i6);
                return fg != null ? fg : base;
            }
            Drawable letter = letterDrawable(ctx, item.label, i3, i4, i5, i6);
            if (letter != null) {
                return letter;
            }
            return new BitmapDrawable(ctx.getResources(), letterBitmap(ctx, item.label));
        } catch (Throwable t) {
            try {
                return new BitmapDrawable(ctx.getResources(), letterBitmap(ctx, item.label));
            } catch (Throwable t2) {
                try {
                    Bitmap bmp = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888);
                    Canvas c = new Canvas(bmp);
                    Paint p = new Paint(1);
                    p.setColor(-10585450);
                    c.drawCircle(48f, 48f, 46f, p);
                    return new BitmapDrawable(ctx.getResources(), bmp);
                } catch (Throwable t3) {
                    return null;
                }
            }
        }
    }

    /** 替换网址时把旧键名下的 图标文件 与 前景 搬到新键名下 ——
     *  换指向后 图标/前景 不该跟着变 (名称本就在键名前段里带过去) */
    public static boolean carryWebArtifacts(android.content.Context ctx,
                                            java.lang.String oldKey,
                                            java.lang.String newKey) {
        boolean any = false;
        try {
            java.io.File from = iconFile(ctx, oldKey);
            java.io.File to = iconFile(ctx, newKey);
            if (from != null && to != null && from.exists()
                    && !from.getAbsolutePath().equals(to.getAbsolutePath())) {
                java.io.File parent = to.getParentFile();
                if (parent != null && !parent.exists()) {
                    parent.mkdirs();
                }
                java.io.FileInputStream in = new java.io.FileInputStream(from);
                java.io.FileOutputStream out = new java.io.FileOutputStream(to);
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) > 0) {
                    out.write(buf, 0, n);
                }
                out.flush();
                in.close();
                out.close();
                any = true;
            }
        } catch (Throwable t) {
            // 不崩
        }
        try {
            java.lang.String fg = com.xianchuang.Prefs.foreground(oldKey);
            if (fg != null && fg.length() > 2) {
                com.xianchuang.Prefs.foreground(newKey, fg);
                any = true;
            }
        } catch (Throwable t) {
            // 不崩
        }
        return any;
    }

    public static java.lang.String fgKeyOf(com.xianchuang.AppRepo.Item item) {
        if (item == null || item.pkg == null || item.pkg.length() <= 0) {
            return item == null ? "" : item.key;
        }
        return item.pkg;
    }

    public static boolean hasForeground(com.xianchuang.AppRepo.Item item) {
        try {
            java.lang.String foreground = com.xianchuang.Prefs.foreground(fgKeyOf(item));
            if (foreground != null && foreground.length() > 2) {
                char charAt = foreground.charAt(0);
                return charAt == 'v' || charAt == 't' || charAt == 'i' || charAt == 'p' || charAt == 'm';
            }
            return false;
        } catch (java.lang.Throwable unused) {
            return false;
        }
    }

    public static boolean anyForegroundInList(android.content.Context context) {
        try {
            int max = java.lang.Math.max(1, com.xianchuang.Prefs.pageCount());
            int max2 = java.lang.Math.max(1, com.xianchuang.Prefs.matrixRows());
            int max3 = java.lang.Math.max(1, com.xianchuang.Prefs.matrixCols());
            for (int i = 0; i < max; i++) {
                java.util.List<com.xianchuang.AppRepo.Item> pageItems = pageItems(context, i, max2, max3);
                if (pageItems != null) {
                    for (int i2 = 0; i2 < pageItems.size(); i2++) {
                        if (hasForeground(pageItems.get(i2))) {
                            return true;
                        }
                    }
                }
            }
            return false;
        } catch (java.lang.Throwable unused) {
            return true;
        }
    }

    public static java.lang.String webUrlOf(com.xianchuang.AppRepo.Item item) {
        android.net.Uri data;
        if (item == null) {
            return null;
        }
        if (item.kind == 2) {
            return item.url;
        }
        if (item.kind == 3 && item.launch != null && (data = item.launch.getData()) != null) {
            java.lang.String uri = data.toString();
            if (uri.startsWith("http://") || uri.startsWith("https://")) {
                return uri;
            }
        }
        return null;
    }

    public static boolean isWebItem(com.xianchuang.AppRepo.Item item) {
        return webUrlOf(item) != null;
    }

    public static java.lang.String itemDescOf(com.xianchuang.AppRepo.Item item) {
        if (item == null) {
            return "";
        }
        try {
            return trimTailPeriod(com.xianchuang.Prefs.itemDesc(item.key));
        } catch (java.lang.Throwable unused) {
            return "";
        }
    }

    public static java.lang.String defaultWebName(java.lang.String str) {
        java.lang.String str2 = "";
        if (str != null) {
            str2 = str.replaceFirst("^https?://", "").replaceAll("/.*$", "");
        }
        if (str2.startsWith("www.")) {
            str2 = str2.substring(4);
        }
        int indexOf = str2.indexOf(58);
        if (indexOf > 0) {
            str2 = str2.substring(0, indexOf);
        }
        return str2.length() > 14 ? str2.substring(0, 14) : str2;
    }

    /*  JADX ERROR: NullPointerException in pass: RegionMakerVisitor
        java.lang.NullPointerException: Cannot read field "wordsInUse" because "set" is null
        	at java.base/java.util.BitSet.or(BitSet.java:943)
        	at jadx.core.utils.BlockUtils.getPathCross(BlockUtils.java:759)
        	at jadx.core.utils.BlockUtils.getPathCross(BlockUtils.java:838)
        	at jadx.core.dex.visitors.regions.IfMakerHelper.restructureIf(IfMakerHelper.java:91)
        	at jadx.core.dex.visitors.regions.RegionMaker.processIf(RegionMaker.java:711)
        	at jadx.core.dex.visitors.regions.RegionMaker.traverse(RegionMaker.java:152)
        	at jadx.core.dex.visitors.regions.RegionMaker.makeRegion(RegionMaker.java:91)
        	at jadx.core.dex.visitors.regions.RegionMaker.processIf(RegionMaker.java:735)
        	at jadx.core.dex.visitors.regions.RegionMaker.traverse(RegionMaker.java:152)
        	at jadx.core.dex.visitors.regions.RegionMaker.makeRegion(RegionMaker.java:91)
        	at jadx.core.dex.visitors.regions.RegionMakerVisitor.visit(RegionMakerVisitor.java:52)
        */
    public static boolean isSiteRootUrl(String string2) {
        boolean bl;
        boolean bl2 = bl = true;
        if (string2 == null) return bl2;
        if (string2.trim().length() == 0) {
            return bl;
        }
        try {
            string2 = Uri.parse((String)AppRepo.ensureWebScheme(string2.trim())).getPath();
            bl2 = bl;
            if (string2 == null) return bl2;
            bl2 = bl;
        }
        catch (Throwable throwable) {
            return bl;
        }
        if (string2.length() == 0) return bl2;
        bl2 = "/".equals(string2);
        if (!bl2) return false;
        return bl;
    }

    public static java.lang.String siteOrigin(java.lang.String str) {
        if (str == null) {
            return str;
        }
        java.lang.String ensureWebScheme = ensureWebScheme(str.trim());
        try {
            android.net.Uri parse = android.net.Uri.parse(ensureWebScheme);
            java.lang.String scheme = parse.getScheme();
            java.lang.String host = parse.getHost();
            if (scheme != null && host != null && host.length() != 0) {
                java.lang.StringBuilder sb = new java.lang.StringBuilder();
                sb.append(scheme.toLowerCase(java.util.Locale.US));
                sb.append("://");
                sb.append(host.toLowerCase(java.util.Locale.US));
                int port = parse.getPort();
                boolean z = (port == 80 && "http".equalsIgnoreCase(scheme)) || (port == 443 && "https".equalsIgnoreCase(scheme));
                if (port > 0 && !z) {
                    sb.append(':');
                    sb.append(port);
                }
                return sb.toString();
            }
            return stripTracking(ensureWebScheme);
        } catch (java.lang.Throwable unused) {
            return stripTracking(ensureWebScheme);
        }
    }

    private static boolean isTrackKey(java.lang.String str) {
        java.lang.String lowerCase = str.toLowerCase(java.util.Locale.US);
        return TRACK_KEYS.contains(lowerCase) || lowerCase.startsWith("utm_") || lowerCase.startsWith("spm_") || lowerCase.startsWith("share_") || lowerCase.startsWith("ref_") || lowerCase.startsWith("vd_") || lowerCase.startsWith("from_");
    }

    public static java.lang.String simplifyUrl(java.lang.String str) {
        java.lang.String stripTracking = stripTracking(str);
        if (stripTracking == null) {
            return stripTracking;
        }
        if (stripTracking.regionMatches(true, 0, "https://", 0, 8)) {
            stripTracking = stripTracking.substring(8);
        } else if (stripTracking.regionMatches(true, 0, "http://", 0, 7)) {
            stripTracking = stripTracking.substring(7);
        }
        if (stripTracking.startsWith("www.")) {
            stripTracking = stripTracking.substring(4);
        }
        while (stripTracking.length() > 1 && stripTracking.endsWith("/")) {
            stripTracking = stripTracking.substring(0, stripTracking.length() - 1);
        }
        return stripTracking;
    }

    public static java.lang.String stripTracking(java.lang.String str) {
        if (str == null) {
            return str;
        }
        java.lang.String trim = str.trim();
        if (trim.length() == 0) {
            return trim;
        }
        java.lang.String ensureWebScheme = ensureWebScheme(trim);
        int indexOf = ensureWebScheme.indexOf(35);
        java.lang.String substring = indexOf >= 0 ? ensureWebScheme.substring(indexOf) : "";
        if (indexOf >= 0) {
            ensureWebScheme = ensureWebScheme.substring(0, indexOf);
        }
        int indexOf2 = ensureWebScheme.indexOf(63);
        if (indexOf2 >= 0) {
            java.lang.String substring2 = ensureWebScheme.substring(0, indexOf2);
            while (substring2.endsWith("/")) {
                substring2 = substring2.substring(0, substring2.length() - 1);
            }
            java.lang.String[] split = ensureWebScheme.substring(indexOf2 + 1).split("&");
            java.lang.StringBuilder sb = new java.lang.StringBuilder();
            for (java.lang.String str2 : split) {
                if (str2.length() != 0) {
                    int indexOf3 = str2.indexOf(61);
                    if (!isTrackKey(indexOf3 >= 0 ? str2.substring(0, indexOf3) : str2)) {
                        sb.append(sb.length() == 0 ? "?" : "&");
                        sb.append(str2);
                    }
                }
            }
            ensureWebScheme = substring2 + sb.toString();
        }
        while (ensureWebScheme.length() > 8 && ensureWebScheme.endsWith("/")) {
            ensureWebScheme = ensureWebScheme.substring(0, ensureWebScheme.length() - 1);
        }
        return ensureWebScheme + substring;
    }

    public static java.lang.String ensureWebScheme(java.lang.String str) {
        if (str == null) {
            return str;
        }
        java.lang.String trim = str.trim();
        if (trim.length() == 0 || trim.contains("://")) {
            return trim;
        }
        return "https://" + trim;
    }

    public static java.lang.String webLaunchUrl(java.lang.String str) {
        return stripTracking(str);
    }

    public static java.lang.String webLaunchUrlOf(com.xianchuang.AppRepo.Item item) {
        if (item != null && item.kind == 2) {
            return webLaunchUrl(item.url);
        }
        if (item == null) {
            return null;
        }
        return item.url;
    }

    /* JADX WARN: Can't wrap try/catch for region: R(19:(3:8|9|10)|12|13|6e|(5:19|(1:21)|22|ce|30)|36|(1:38)|39|40|41|42|(4:55|56|49|50)|44|45|46|47|48|49|50) */
    /* JADX WARN: Can't wrap try/catch for region: R(27:1|2|3|5|6|7|(3:8|9|10)|11|12|13|6e|(5:19|(1:21)|22|ce|30)|36|(1:38)|39|40|41|42|(4:55|56|49|50)|44|45|46|47|48|49|50|(1:(0))) */
    /* JADX WARN: Code restructure failed: missing block: B:52:0x013d, code lost:
    
        drawDrawableFallback(r3, r11, r14);
     */
    /* JADX WARN: Code restructure failed: missing block: B:54:0x0135, code lost:
    
        r3 = r24;
     */
    /* JADX WARN: Removed duplicated region for block: B:15:0x006f A[EXC_TOP_SPLITTER, SYNTHETIC] */
    /*
        Code decompiled incorrectly, please refer to instructions dump.
        To view partially-correct add '--show-bad-code' argument
    */
    private static Drawable shortcutComposite(Context ctx, Drawable ref, int style, int i3, int i4, int i5, int i6) {
        try {
            Drawable shaped = shaped(ctx, ref, style, i3, i4, i5, i6);
            if (shaped != null) return shaped;
        } catch (Throwable t) {
        }
        return ref;
    }

    public static android.graphics.drawable.Drawable rawIconFor(android.content.Context context, com.xianchuang.AppRepo.Item item) {
        if (item == null) {
            return null;
        }
        if (item.kind == 2) {
            return new android.graphics.drawable.BitmapDrawable(context.getResources(), webBitmap(context, 0));
        }
        if (item.kind == 3) {
            android.graphics.Bitmap intentIconBitmap = intentIconBitmap(context, item);
            if (intentIconBitmap == null) {
                return null;
            }
            return new android.graphics.drawable.BitmapDrawable(context.getResources(), intentIconBitmap);
        }
        if (item.kind == 1) {
            com.xianchuang.AppRepo.ShortRef findRef = findRef(item.pkg, item.shortId);
            if (findRef == null) {
                shortRefs(context);
                findRef = findRef(item.pkg, item.shortId);
            }
            if (findRef != null) {
                return shortcutRefIcon(context, findRef);
            }
            return null;
        }
        if (item.app != null) {
            return item.app.icon;
        }
        return null;
    }

    private static android.graphics.drawable.Drawable foregroundDrawable(android.content.Context context, com.xianchuang.AppRepo.Item item, int i) {
        return foregroundDrawable(context, item, i, 0, 0, 0, 0);
    }

    private static android.graphics.drawable.Drawable foregroundDrawable(android.content.Context context, com.xianchuang.AppRepo.Item item, int i, int i2, int i3, int i4, int i5) {
        float f;
        int i6;
        int i7;
        android.graphics.Bitmap bitmap;
        int i8;
        float f2;
        try {
            java.lang.String foreground = com.xianchuang.Prefs.foreground(fgKeyOf(item));
            if (foreground != null && foreground.length() > 2) {
                int iconPx = iconPx(context);
                android.graphics.Bitmap createBitmap = android.graphics.Bitmap.createBitmap(iconPx, iconPx, android.graphics.Bitmap.Config.ARGB_8888);
                android.graphics.Canvas canvas = new android.graphics.Canvas(createBitmap);
                int pageColor = com.xianchuang.Prefs.pageColor(context, com.xianchuang.Prefs.curTab());
                int fgInkColor = com.xianchuang.Prefs.fgInkColor();
                boolean z = foreground.charAt(0) == 'i';
                if (z) {
                    f = 0.0f;
                    i6 = fgInkColor;
                    bitmap = createBitmap;
                    android.graphics.Bitmap texturedPlate = com.xianchuang.StyleKit.texturedPlate(iconPx, i, com.xianchuang.Prefs.iconStyle2(), 0, pageColor, i2, i3, i4, i5);
                    if (texturedPlate != null) {
                        canvas.drawBitmap(texturedPlate, 0.0f, 0.0f, (android.graphics.Paint) null);
                        i7 = pageColor;
                    } else {
                        i7 = pageColor;
                        canvas.drawColor(i7);
                    }
                } else {
                    f = 0.0f;
                    i6 = fgInkColor;
                    i7 = pageColor;
                    bitmap = createBitmap;
                    canvas.drawColor(i7);
                }
                float fgScale = com.xianchuang.Prefs.fgScale();
                float shapeShortSideFrac = shapeShortSideFrac(i, iconPx, 0, 0, 0, 0);
                if (z) {
                    f2 = iconPx * fgScale * shapeShortSideFrac;
                    i8 = 0;
                } else {
                    i8 = 0;
                    f2 = iconPx * (foreground.charAt(0) == 't' ? 0.7f : 0.76f) * fgScale * shapeShortSideFrac;
                }
                float fgOffY = fgOffY(i, iconPx, f2);
                android.graphics.Bitmap createBitmap2 = android.graphics.Bitmap.createBitmap(iconPx, iconPx, android.graphics.Bitmap.Config.ARGB_8888);
                android.graphics.Canvas canvas2 = new android.graphics.Canvas(createBitmap2);
                canvas2.save();
                canvas2.translate((iconPx - f2) / 2.0f, fgOffY);
                try {
                    if (z) {
                        android.graphics.drawable.Drawable rawIconFor = rawIconFor(context, item);
                        if (rawIconFor != null) {
                            android.graphics.Bitmap createBitmap3 = android.graphics.Bitmap.createBitmap(iconPx, iconPx, android.graphics.Bitmap.Config.ARGB_8888);
                            android.graphics.Canvas canvas3 = new android.graphics.Canvas(createBitmap3);
                            android.graphics.drawable.Drawable mutate = rawIconFor.mutate();
                            mutate.setBounds(i8, i8, iconPx, iconPx);
                            mutate.draw(canvas3);
                            if (isWebItem(item)) {
                                canvas2.drawBitmap(createBitmap3, f, f, (android.graphics.Paint) null);
                            } else {
                                android.graphics.Paint paint = new android.graphics.Paint(1);
                                paint.setColorFilter(new android.graphics.PorterDuffColorFilter(i6, android.graphics.PorterDuff.Mode.SRC_IN));
                                canvas2.drawBitmap(createBitmap3, f, f, paint);
                            }
                        }
                    } else {
                        int i9 = i6;
                        float f3 = 1.05f;
                        if (foreground.charAt(i8) == 't') {
                            java.lang.String substring = foreground.substring(2);
                            int indexOf = substring.indexOf(124);
                            java.lang.String substring2 = indexOf >= 0 ? substring.substring(i8, indexOf) : substring;
                            java.lang.String substring3 = indexOf >= 0 ? substring.substring(indexOf + 1) : null;
                            android.graphics.Typeface typefaceOf = com.xianchuang.FontKit.typefaceOf(context, substring2);
                            android.graphics.Paint paint2 = new android.graphics.Paint(1);
                            paint2.setColor(i9);
                            paint2.setTypeface(typefaceOf);
                            paint2.setTextAlign(android.graphics.Paint.Align.CENTER);
                            int[] array = ((substring3 == null || substring3.trim().length() <= 0) ? firstGlyph(item.label) : substring3.trim()).codePoints().toArray();
                            int max = java.lang.Math.max(1, java.lang.Math.min(4, array.length));
                            if (max != 1) {
                                f3 = max == 2 ? 0.52f : 0.36f;
                            }
                            float f4 = f2 * f3;
                            paint2.setTextSize(f4);
                            float f5 = f2 / 2.0f;
                            float descent = f5 - ((paint2.descent() + paint2.ascent()) / 2.0f);
                            float f6 = f5 - (((max - 1) * f4) / 2.0f);
                            for (int i10 = i8; i10 < max; i10++) {
                                canvas2.drawText(new java.lang.String(java.lang.Character.toChars(array[i10])), (i10 * f4) + f6, descent, paint2);
                            }
                        } else {
                            if (foreground.charAt(i8) != 'p' && foreground.charAt(i8) != 'm') {
                                java.lang.String substring4 = foreground.substring(2);
                                // 网址与应用同一口径: 矢量前景恒染前景墨色 (#7FECAD)
                                com.xianchuang.SvgKit.drawMono(canvas2, substring4, f2, i9);
                            }
                            java.lang.String substring5 = foreground.substring(2);
                            int indexOf2 = substring5.indexOf(124);
                            java.lang.String substring6 = indexOf2 >= 0 ? substring5.substring(i8, indexOf2) : substring5;
                            java.lang.String substring7 = indexOf2 >= 0 ? substring5.substring(indexOf2 + 1) : null;
                            if (foreground.charAt(i8) == 'm') {
                                i8 = 1;
                            }
                            boolean drewImg = false;
                            try {
                                android.graphics.Bitmap decodeFile = android.graphics.BitmapFactory.decodeFile(new java.io.File(new java.io.File(context.getFilesDir(), "fgimg"), substring6).getAbsolutePath());
                                if (decodeFile != null) {
                                    android.graphics.Paint paint3 = new android.graphics.Paint(3);
                                    if (i8 != 0) {
                                        paint3.setColorFilter(new android.graphics.PorterDuffColorFilter(i9, android.graphics.PorterDuff.Mode.SRC_IN));
                                    }
                                    canvas2.drawBitmap(decodeFile, (android.graphics.Rect) null, new android.graphics.RectF(f, f, f2, f2), paint3);
                                    drewImg = true;
                                }
                            } catch (java.lang.Throwable unused) {
                            }
                            // 只有 'p' (位图+自带文字) 才可能画文字;
                            // 'v' 矢量 / 'm' 位图已经有图案了, 再画字就是双重前景
                            if (!drewImg && foreground.charAt(0) == 'p') {
                                android.graphics.Paint paint4 = new android.graphics.Paint(1);
                                paint4.setColor(i9);
                                paint4.setTextAlign(android.graphics.Paint.Align.CENTER);
                                paint4.setTextSize(f2 * 1.05f);
                                float f7 = f2 / 2.0f;
                                canvas2.drawText((substring7 == null || substring7.trim().length() <= 0) ? firstGlyph(item.label) : substring7.trim(), f7, f7 - ((paint4.descent() + paint4.ascent()) / 2.0f), paint4);
                            }
                        }
                    }
                    canvas2.restore();
                    android.graphics.Bitmap bitmap2 = bitmap;
                    try {
                        new android.graphics.Canvas(bitmap2).drawBitmap(createBitmap2, f, f, (android.graphics.Paint) null);
                        if (z) {
                            return new android.graphics.drawable.BitmapDrawable(context.getResources(), bitmap2);
                        }
                        android.graphics.Bitmap transformSquare = com.xianchuang.StyleKit.transformSquare(bitmap2, i, com.xianchuang.Prefs.iconStyle2(), 0, i7, i2, i3, i4, i5, null);
                        if (transformSquare == null) {
                            transformSquare = com.xianchuang.StyleKit.trimToShape(bitmap2, i, i2, i3, i4, i5);
                        }
                        android.graphics.Bitmap bitmap3 = transformSquare;
                        android.content.res.Resources resources = context.getResources();
                        if (bitmap3 == null) {
                            bitmap3 = bitmap2;
                        }
                        return new android.graphics.drawable.BitmapDrawable(resources, bitmap3);
                    } catch (java.lang.Throwable unused2) {
                        return null;
                    }
                } catch (java.lang.Throwable unused3) {
                    return null;
                }
            }
            return null;
        } catch (java.lang.Throwable unused4) {
            return null;
        }
    }

    static float shapeShortSideFrac(int i, int i2, int i3, int i4, int i5, int i6) {
        if (i == 14) {
            return 0.8f;
        }
        try {
            android.graphics.Path path = new android.graphics.Path();
            com.xianchuang.Glyphs.shapePath(path, i2, i, i3, i4, i5, i6);
            android.graphics.RectF rectF = new android.graphics.RectF();
            path.computeBounds(rectF, true);
            float min = java.lang.Math.min(rectF.width(), rectF.height());
            if (min <= 1.0f) {
                return 1.0f;
            }
            return java.lang.Math.max(0.45f, java.lang.Math.min(1.0f, min / java.lang.Math.max(1, i2)));
        } catch (java.lang.Throwable unused) {
            return 1.0f;
        }
    }

    private static android.graphics.Bitmap letterBitmapShaped(android.content.Context context, java.lang.String str, int i, int i2, int i3) {
        return letterBitmapShaped(context, str, i, i2, i3, 0, 0, 0, 0);
    }

    private static android.graphics.Bitmap letterBitmapShaped(android.content.Context context, java.lang.String str, int i, int i2, int i3, int i4, int i5, int i6, int i7) {
        int max = 0;
        android.graphics.Bitmap createBitmap = null;
        android.graphics.Canvas canvas = null;
        try {
            max = java.lang.Math.max(96, iconPx(context));
            createBitmap = android.graphics.Bitmap.createBitmap(max, max, android.graphics.Bitmap.Config.ARGB_8888);
            canvas = new android.graphics.Canvas(createBitmap);
        } catch (java.lang.Throwable unused) {
        }
        if (canvas == null || max <= 0) {
            return null;
        }
        try {
            int pageColor = com.xianchuang.Prefs.pageColor(context, com.xianchuang.Prefs.curTab());
            int fgInkColor = com.xianchuang.Prefs.fgInkColor();
            android.graphics.Path path = new android.graphics.Path();
            float f = max;
            com.xianchuang.Glyphs.shapePath(path, f, i, i4, i5, i6, i7);
            canvas.save();
            canvas.clipPath(path);
            android.graphics.Bitmap texturedPlate = com.xianchuang.StyleKit.texturedPlate(max, i, i2, i3, pageColor, i4, i5, i6, i7);
            if (texturedPlate != null) {
                canvas.drawBitmap(texturedPlate, 0.0f, 0.0f, (android.graphics.Paint) null);
            } else {
                canvas.drawColor(pageColor);
            }
            android.graphics.Paint paint = new android.graphics.Paint(1);
            paint.setColor(fgInkColor);
            paint.setTextSize(f * 0.52f * shapeShortSideFrac(i, max, i4, i5, i6, i7));
            paint.setTextAlign(android.graphics.Paint.Align.CENTER);
            paint.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
            android.graphics.Paint.FontMetrics fontMetrics = paint.getFontMetrics();
            canvas.drawText(firstGlyph(str), f / 2.0f, fgCenterY(i, max) - ((fontMetrics.ascent + fontMetrics.descent) / 2.0f), paint);
            canvas.restore();
            android.graphics.Bitmap trimToShape = com.xianchuang.StyleKit.trimToShape(createBitmap, i, i4, i5, i6, i7);
            return trimToShape != null ? trimToShape : createBitmap;
        } catch (java.lang.Throwable unused2) {
            return letterBitmap(context, str);
        }
    }

    public static android.graphics.drawable.Drawable letterDrawable(android.content.Context context, java.lang.String str) {
        return letterDrawable(context, str, 0, 0, 0, 0);
    }

    public static android.graphics.drawable.Drawable letterDrawable(android.content.Context context, java.lang.String str, int i, int i2, int i3, int i4) {
        try {
            try {
                return new android.graphics.drawable.BitmapDrawable(context.getResources(), letterBitmapShaped(context, str, com.xianchuang.Prefs.iconStyle(), com.xianchuang.Prefs.iconStyle2(), 0, i, i2, i3, i4));
            } catch (java.lang.Throwable unused) {
                return null;
            }
        } catch (java.lang.Throwable unused2) {
            return new android.graphics.drawable.BitmapDrawable(context.getResources(), letterBitmap(context, str));
        }
    }

    private static android.graphics.Bitmap letterBitmap(android.content.Context context, java.lang.String str) {
        android.graphics.Bitmap createBitmap = android.graphics.Bitmap.createBitmap(96, 96, android.graphics.Bitmap.Config.ARGB_8888);
        android.graphics.Canvas canvas = new android.graphics.Canvas(createBitmap);
        android.graphics.Paint paint = new android.graphics.Paint(1);
        paint.setColor(-10585450);
        float f = 96;
        float f2 = 0.22f * f;
        canvas.drawRoundRect(new android.graphics.RectF(0.0f, 0.0f, f, f), f2, f2, paint);
        paint.setColor(-657157);
        paint.setTextSize(0.52f * f);
        paint.setTextAlign(android.graphics.Paint.Align.CENTER);
        paint.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        android.graphics.Paint.FontMetrics fontMetrics = paint.getFontMetrics();
        float f3 = f / 2.0f;
        canvas.drawText(firstGlyph(str), f3, f3 - ((fontMetrics.ascent + fontMetrics.descent) / 2.0f), paint);
        return createBitmap;
    }

    public static android.graphics.drawable.Drawable shapedForApp(android.content.Context context, com.xianchuang.AppRepo.App app, int i) {
        return shapedForApp(context, app, i, 0, 0, 0, 0);
    }

    public static android.graphics.drawable.Drawable shapedForApp(android.content.Context context, com.xianchuang.AppRepo.App app, int i, int i2, int i3, int i4, int i5) {
        float f;
        if (app == null) {
            return null;
        }
        java.lang.String foreground = com.xianchuang.Prefs.foreground(app.pkg);
        if (foreground != null && foreground.length() > 2) {
            try {
                int px = iconPx(context);
                android.graphics.Bitmap plate0 = android.graphics.Bitmap.createBitmap(px, px, android.graphics.Bitmap.Config.ARGB_8888);
                android.graphics.Canvas cv = new android.graphics.Canvas(plate0);
                int pageColor = com.xianchuang.Prefs.pageColor(context, com.xianchuang.Prefs.curTab());
                int ink = com.xianchuang.Prefs.fgInkColor();
                android.graphics.Path shape = new android.graphics.Path();
                com.xianchuang.Glyphs.shapePath(shape, (float) px, i, i2, i3, i4, i5);
                cv.save();
                cv.clipPath(shape);
                android.graphics.Bitmap plate = com.xianchuang.StyleKit.texturedPlate(px, i, com.xianchuang.Prefs.iconStyle2(), 0, pageColor, i2, i3, i4, i5);
                if (plate != null) {
                    cv.drawBitmap(plate, 0.0f, 0.0f, (android.graphics.Paint) null);
                } else {
                    cv.drawColor(pageColor);
                }
                char kind = foreground.charAt(0);
                float frac = shapeShortSideFrac(i, px, 0, 0, 0, 0);
                float fgz = (float) px * (kind == 'i' ? 1.0f : (kind == 't' ? 0.70f : 0.76f)) * frac;
                float half = fgz / 2.0f;
                cv.translate(((float) px - fgz) / 2.0f, fgCenterY(i, px) - half);
                if (kind == 'i') {
                    if (app.icon != null) {
                        android.graphics.Bitmap ib = android.graphics.Bitmap.createBitmap(px, px, android.graphics.Bitmap.Config.ARGB_8888);
                        android.graphics.Canvas ic = new android.graphics.Canvas(ib);
                        android.graphics.drawable.Drawable md = app.icon;
                        try {
                            md = app.icon.mutate();
                        } catch (java.lang.Throwable unusedM) {
                        }
                        md.setBounds(0, 0, px, px);
                        md.draw(ic);
                        android.graphics.Paint ip = new android.graphics.Paint(1);
                        ip.setColorFilter(new android.graphics.PorterDuffColorFilter(ink, android.graphics.PorterDuff.Mode.SRC_IN));
                        cv.drawBitmap(ib, (android.graphics.Rect) null, new android.graphics.RectF(0.0f, 0.0f, fgz, fgz), ip);
                    }
                } else if (kind == 't') {
                    android.graphics.Paint tp = new android.graphics.Paint(1);
                    tp.setColor(ink);
                    tp.setTypeface(com.xianchuang.FontKit.typefaceOf(context, foreground.substring(2)));
                    tp.setTextSize(fgz * 1.05f);
                    tp.setTextAlign(android.graphics.Paint.Align.CENTER);
                    cv.drawText(firstGlyph(app.label), half, half - ((tp.descent() + tp.ascent()) / 2.0f), tp);
                } else {
                    if (kind != 'p' && kind != 'm') {
                        com.xianchuang.SvgKit.drawMono(cv, foreground.substring(2), fgz, ink);
                    } else {
                        java.lang.String body = foreground.substring(2);
                        int bar = body.indexOf(124);
                        java.lang.String file = bar >= 0 ? body.substring(0, bar) : body;
                        android.graphics.Bitmap bm = null;
                        try {
                            bm = android.graphics.BitmapFactory.decodeFile(new java.io.File(new java.io.File(context.getFilesDir(), "fgimg"), file).getAbsolutePath());
                        } catch (java.lang.Throwable unusedD) {
                            bm = null;
                        }
                        if (bm != null) {
                            android.graphics.Paint bp = new android.graphics.Paint(3);
                            if (kind == 'm') {
                                bp.setColorFilter(new android.graphics.PorterDuffColorFilter(ink, android.graphics.PorterDuff.Mode.SRC_IN));
                            }
                            cv.drawBitmap(bm, (android.graphics.Rect) null, new android.graphics.RectF(0.0f, 0.0f, fgz, fgz), bp);
                        }
                    }
                }
                cv.restore();
                cv.restore();
                android.graphics.Bitmap out = com.xianchuang.StyleKit.trimToShape(plate0, i, i2, i3, i4, i5);
                if (out == null) {
                    out = plate0;
                }
                return new android.graphics.drawable.BitmapDrawable(context.getResources(), out);
            } catch (java.lang.Throwable unusedFg) {
                // 前景合成失败则退回形状链
            }
        }
        return shapedKeyed(context, app.icon, i, app.pkg + "|" + i + "|" + com.xianchuang.Prefs.iconStyle2() + "|0|" + i2 + "," + i3 + "," + i4 + "," + i5, i2, i3, i4, i5);
    }

    public static android.graphics.drawable.Drawable shaped(android.content.Context context, android.graphics.drawable.Drawable drawable, int i) {
        return shapedKeyed(context, drawable, i, null, 0, 0, 0, 0);
    }

    public static android.graphics.drawable.Drawable shaped(android.content.Context context, android.graphics.drawable.Drawable drawable, int i, int i2, int i3, int i4, int i5) {
        return shapedKeyed(context, drawable, i, null, i2, i3, i4, i5);
    }

    /* JADX WARN: Can't wrap try/catch for region: R(16:1|2|3|4|5|(3:7|8|9)|11|12|13|14|15|16|17|(2:19|20)|8|9) */
    /*
        Code decompiled incorrectly, please refer to instructions dump.
        To view partially-correct add '--show-bad-code' argument
    */
    private static Drawable shapedUserImage(Context context, Drawable drawable2, int n, int n2, int n3, int n4) {
        Bitmap bitmap;
        int n5;
        int n6;
        int n7 = 0;
        try {
            n6 = Prefs.iconStyle();
        }
        catch (Throwable throwable) {
            n6 = 0;
        }
        try {
            n5 = Prefs.iconStyle2();
            if (n5 != 0) return AppRepo.shaped(context, drawable2, n6, n, n2, n3, n4);
        }
        catch (Throwable throwable) {}
        n5 = Prefs.curTab();
        try {
            n5 = Prefs.pageColor(context, n5);
            n7 = n5 | 0xFF000000;
        }
        catch (Throwable throwable) {}
        if ((bitmap = StyleKit.launcherShape3(context, drawable2, n6, n7, n, n2, n3, n4, false)) == null) return AppRepo.shaped(context, drawable2, n6, n, n2, n3, n4);
        return new BitmapDrawable(context.getResources(), bitmap);
    }

    public static android.graphics.drawable.Drawable shapedForAppPlain(android.content.Context context, com.xianchuang.AppRepo.App app) {
        if (app != null) {
            try {
                if (app.icon != null) {
                    return renderShaped(context, app.icon, 0, 0, 0, 0, 0, 0, 0);
                }
            } catch (java.lang.Throwable unused) {
            }
        }
        return null;
    }

    public static android.graphics.drawable.Drawable shapedPlain(android.content.Context context, android.graphics.drawable.Drawable drawable) {
        if (drawable == null) {
            return null;
        }
        try {
            return renderShaped(context, drawable, 0, 0, 0, 0, 0, 0, 0);
        } catch (java.lang.Throwable unused) {
            return null;
        }
    }

    private static android.graphics.drawable.Drawable shapedKeyed(android.content.Context context, android.graphics.drawable.Drawable drawable, int i, java.lang.String str, int i2, int i3, int i4, int i5) {
        java.lang.String str2;
        android.graphics.Bitmap bitmap = null;
        if (drawable == null) {
            return null;
        }
        int iconStyle2 = com.xianchuang.Prefs.iconStyle2();
        if (str != null) {
            str2 = str;
        } else {
            str2 = java.lang.String.valueOf(java.lang.System.identityHashCode(drawable)) + "|" + i + "|" + iconStyle2 + "|0|" + i2 + "," + i3 + "," + i4 + "," + i5;
        }
        java.util.HashMap<java.lang.String, android.graphics.Bitmap> hashMap = ICON_CACHE;
        synchronized (hashMap) {
            android.graphics.Bitmap bitmap2 = hashMap.get(str2);
            if (bitmap2 != null && !bitmap2.isRecycled()) {
                return wrapCached(context, bitmap2);
            }
            android.graphics.drawable.Drawable renderShaped = renderShaped(context, drawable, i, iconStyle2, 0, i2, i3, i4, i5);
            try {
                if (renderShaped instanceof android.graphics.drawable.BitmapDrawable) {
                    bitmap = ((android.graphics.drawable.BitmapDrawable) renderShaped).getBitmap();
                }
            } catch (java.lang.Throwable unused) {
            }
            if (bitmap != null && !bitmap.isRecycled()) {
                java.util.HashMap<java.lang.String, android.graphics.Bitmap> hashMap2 = ICON_CACHE;
                synchronized (hashMap2) {
                    if (hashMap2.size() >= 128) {
                        hashMap2.clear();
                    }
                    hashMap2.put(str2, bitmap);
                }
            }
            return renderShaped;
        }
    }

    /** 前景/样式变更后清空形状位图缓存, 保证下次按新 key 重绘。 */
    public static void clearIconCache() {
        try {
            java.util.HashMap<java.lang.String, android.graphics.Bitmap> cache = ICON_CACHE;
            synchronized (cache) {
                cache.clear();
            }
        } catch (java.lang.Throwable t) {
        }
    }

    private static android.graphics.drawable.Drawable wrapCached(android.content.Context context, android.graphics.Bitmap bitmap) {
        try {
            return new android.graphics.drawable.BitmapDrawable(context.getResources(), bitmap);
        } catch (java.lang.Throwable unused) {
            return null;
        }
    }

    private static android.graphics.drawable.Drawable renderShaped(android.content.Context context, android.graphics.drawable.Drawable drawable, int i, int i2, int i3, int i4, int i5, int i6, int i7) {
        android.graphics.Bitmap bitmap;
        int i8;
        int i9 = 0;
        try {
            android.graphics.Bitmap drawableToBitmap = drawableToBitmap(drawable, iconPx(context));
            try {
                i8 = com.xianchuang.Prefs.pageColor(context, com.xianchuang.Prefs.curTab()) | (-16777216);
            } catch (java.lang.Throwable unused) {
                i8 = 0;
            }
            if (i2 == 0 && i3 == 0) {
                try {
                    android.graphics.Bitmap launcherShape3 = com.xianchuang.StyleKit.launcherShape3(context, drawable, i, i8, i4, i5, i6, i7);
                    if (launcherShape3 != null) {
                        return new android.graphics.drawable.BitmapDrawable(context.getResources(), launcherShape3);
                    }
                } catch (java.lang.Throwable unused2) {
                    bitmap = drawableToBitmap;
                    if (bitmap != null) {
                        try {
                            i9 = com.xianchuang.Prefs.pageColor(context, com.xianchuang.Prefs.curTab()) | (-16777216);
                        } catch (java.lang.Throwable unused3) {
                        }
                        try {
                            android.graphics.Bitmap maskShape = com.xianchuang.StyleKit.maskShape(bitmap, i, i9, i4, i5, i6, i7);
                            if (maskShape != null) {
                                return new android.graphics.drawable.BitmapDrawable(context.getResources(), maskShape);
                            }
                        } catch (java.lang.Throwable unused4) {
                        }
                    }
                    return drawable;
                }
            }
            android.graphics.Bitmap transformSquare = com.xianchuang.StyleKit.transformSquare(drawableToBitmap, i, i2, i3, i8, i4, i5, i6, i7);
            if (transformSquare == null && (i2 != 0 || i3 != 0)) {
                transformSquare = com.xianchuang.StyleKit.launcherShape3(context, drawable, i, i8, i4, i5, i6, i7);
            }
            if (transformSquare == null) {
                transformSquare = com.xianchuang.StyleKit.maskShape(drawableToBitmap, i, i8, i4, i5, i6, i7);
            }
            return transformSquare == null ? drawable : new android.graphics.drawable.BitmapDrawable(context.getResources(), transformSquare);
        } catch (java.lang.Throwable unused5) {
            return drawable;
        }
    }

    /* JADX INFO: Access modifiers changed from: package-private */



    public static android.graphics.Bitmap drawableToBitmap(android.graphics.drawable.Drawable drawable, int i) {
        android.graphics.Bitmap createBitmap = android.graphics.Bitmap.createBitmap(i, i, android.graphics.Bitmap.Config.ARGB_8888);
        android.graphics.Canvas canvas = new android.graphics.Canvas(createBitmap);
        try {
            drawable = drawable.mutate();
        } catch (java.lang.Throwable unused) {
        }
        drawable.setBounds(0, 0, i, i);
        try {
            drawable.draw(canvas);
            return createBitmap;
        } catch (java.lang.Throwable unused2) {
            drawDrawableFallback(drawable, canvas, i);
            return createBitmap;
        }
    }

    /* JADX INFO: Access modifiers changed from: package-private */
    public static void drawDrawableFallback(android.graphics.drawable.Drawable drawable, android.graphics.Canvas canvas, int i) {
        try {
            if (drawable instanceof android.graphics.drawable.AdaptiveIconDrawable) {
                android.graphics.drawable.AdaptiveIconDrawable adaptiveIconDrawable = (android.graphics.drawable.AdaptiveIconDrawable) drawable;
                android.graphics.drawable.Drawable[] drawableArr = {adaptiveIconDrawable.getBackground(), adaptiveIconDrawable.getForeground()};
                for (int i2 = 0; i2 < 2; i2++) {
                    android.graphics.drawable.Drawable drawable2 = drawableArr[i2];
                    if (drawable2 != null) {
                        try {
                            drawable2 = drawable2.mutate();
                        } catch (java.lang.Throwable unused) {
                        }
                        drawable2.setBounds(0, 0, i, i);
                        try {
                            drawable2.draw(canvas);
                        } catch (java.lang.Throwable unused2) {
                            drawBitmapLayerSoft(drawable2, canvas, i);
                        }
                    }
                }
                return;
            }
            drawBitmapLayerSoft(drawable, canvas, i);
        } catch (java.lang.Throwable unused3) {
        }
    }

    private static void drawBitmapLayerSoft(android.graphics.drawable.Drawable drawable, android.graphics.Canvas canvas, int i) {
        android.graphics.Bitmap bitmap;
        try {
            if ((drawable instanceof android.graphics.drawable.BitmapDrawable) && (bitmap = ((android.graphics.drawable.BitmapDrawable) drawable).getBitmap()) != null) {
                if (bitmap.getConfig() == android.graphics.Bitmap.Config.HARDWARE) {
                    bitmap = bitmap.copy(android.graphics.Bitmap.Config.ARGB_8888, false);
                }
                if (bitmap == null) {
                    return;
                }
                canvas.drawBitmap(bitmap, (android.graphics.Rect) null, new android.graphics.Rect(0, 0, i, i), new android.graphics.Paint(3));
            }
        } catch (java.lang.Throwable unused) {
        }
    }

    public static int iconPx(android.content.Context context) {
        return java.lang.Math.max(48, java.lang.Math.round(context.getResources().getDisplayMetrics().density * 64.0f));
    }

    private static java.io.File iconDir(android.content.Context context) {
        java.io.File file = new java.io.File(context.getFilesDir(), "sci");
        if (!file.exists()) {
            file.mkdirs();
        }
        return file;
    }

    private static java.io.File iconFile(android.content.Context context, java.lang.String str) {
        long j = -3750763034362895579L;
        for (int i = 0; i < str.length(); i++) {
            j = (j ^ ((byte) str.charAt(i))) * 1099511628211L;
        }
        return new java.io.File(iconDir(context), java.lang.Long.toHexString(j) + ".png");
    }

    private static java.io.File iconPhotoMark(android.content.Context context, java.lang.String str) {
        long j = -3750763034362895579L;
        for (int i = 0; i < str.length(); i++) {
            j = (j ^ ((byte) str.charAt(i))) * 1099511628211L;
        }
        return new java.io.File(iconDir(context), java.lang.Long.toHexString(j) + ".photo");
    }

    /* JADX WARN: Code restructure failed: missing block: B:41:0x00a2, code lost:
    
        r7.close();
     */
    /*
        Code decompiled incorrectly, please refer to instructions dump.
        To view partially-correct add '--show-bad-code' argument
    */
    private static Bitmap imageIntentBitmap(Context var0, Intent var1, int var2) {
      String var622 = null;
      java.io.InputStream var611 = null;
      BitmapFactory.Options var616 = null;
      byte[] var612 = null;
      byte[] var621 = null;
      ByteArrayOutputStream var615 = null;
      Object var8 = null;
      Object var7 = var8;
      if (var0 != null) {
         if (var1 == null) {
            var7 = var8;
         } else {
            label3233: {
               Uri var9;
               try {
                  var9 = var1.getData();
               } catch (Throwable var606) {
                  boolean var10001 = false;
                  return (Bitmap)var8;
               }

               if (var9 == null) {
                  return null;
               }

               String var6;
               label3169: {
                  label3168: {
                     try {
                        if (var9.getScheme() == null) {
                           break label3168;
                        }
                     } catch (Throwable var610) {
                        boolean var623 = false;
                        return (Bitmap)var8;
                     }

                     try {
                        var6 = var9.getScheme().toLowerCase();
                        break label3169;
                     } catch (Throwable var605) {
                        boolean var624 = false;
                        return (Bitmap)var8;
                     }
                  }

                  var6 = "";
               }

               try {
                  var622 = var1.getType();
               } catch (Throwable var604) {
                  boolean var625 = false;
                  return (Bitmap)var8;
               }

               String var613 = var622;
               if (var622 == null) {
                  try {
                     var613 = var0.getContentResolver().getType(var9);
                  } finally {
                     ;
                  }
               }

               String var10;
               try {
                  var10 = var9.toString().toLowerCase();
               } catch (Throwable var603) {
                  boolean var626 = false;
                  return (Bitmap)var8;
               }

               label3182: {
                  if (var613 != null) {
                     try {
                        if (var613.toLowerCase().startsWith("image/")) {
                           break label3182;
                        }
                     } catch (Throwable var609) {
                        boolean var627 = false;
                        return (Bitmap)var8;
                     }
                  }

                  var7 = var8;

                  try {
                     if (!var10.matches(".*\\.(jpg|jpeg|png|webp|gif|bmp|heic|heif|avif)(\\?.*)?$")) {
                        return (Bitmap)var7;
                     }
                  } catch (Throwable var602) {
                     boolean var628 = false;
                     return (Bitmap)var8;
                  }
               }

               try {
                  if (!"file".equals(var6) && !"content".equals(var6)) {
                     return null;
                  }
               } catch (Throwable var601) {
                  boolean var629 = false;
                  return (Bitmap)var8;
               }

               label3154: {
                  label3183: {
                     try {
                        if (!"file".equals(var6)) {
                           break label3183;
                        }

                        var6 = var9.getPath();
                     } catch (Throwable var608) {
                        boolean var630 = false;
                        return (Bitmap)var8;
                     }

                     if (var6 == null) {
                        return null;
                     }

                     try {
                        if (var6.length() == 0) {
                           return null;
                        }
                     } catch (Throwable var600) {
                        boolean var631 = false;
                        return (Bitmap)var8;
                     }

                     try {
                        File var614 = new File(var6);
                        var611 = new FileInputStream(var614);
                        break label3154;
                     } catch (Throwable var599) {
                        boolean var632 = false;
                        return (Bitmap)var8;
                     }
                  }

                  try {
                     var611 = var0.getContentResolver().openInputStream(var9);
                  } catch (Throwable var598) {
                     boolean var633 = false;
                     return (Bitmap)var8;
                  }
               }

               if (var611 == null) {
                  return null;
               }

               try {
                  var615 = new ByteArrayOutputStream();
                  var621 = new byte[8192];
               } catch (Throwable var597) {
                  boolean var634 = false;
                  return (Bitmap)var8;
               }

               int var3 = 0;

               while (true) {
                  int var4;
                  try {
                     var4 = var611.read(var621);
                  } catch (Throwable var595) {
                     boolean var635 = false;
                     break;
                  }

                  if (var4 <= 0 || var3 >= 8388608) {
                     label3082:
                     try {
                        var611.close();
                     } finally {
                        break label3082;
                     }

                     try {
                        var612 = var615.toByteArray();
                        if (var612.length == 0) {
                           return null;
                        }
                     } catch (Throwable var607) {
                        boolean var637 = false;
                        break;
                     }

                     try {
                        var616 = new BitmapFactory.Options();
                     } catch (Throwable var594) {
                        boolean var638 = false;
                        break;
                     }

                     byte var618 = 1;

                     try {
                        var616.inJustDecodeBounds = true;
                        BitmapFactory.decodeByteArray(var612, 0, var612.length, var616);
                     } catch (Throwable var593) {
                        boolean var639 = false;
                        break;
                     }

                     var7 = var8;

                     try {
                        if (var616.outWidth <= 0) {
                           return (Bitmap)var7;
                        }

                        if (var616.outHeight <= 0) {
                           break label3233;
                        }
                     } catch (Throwable var592) {
                        boolean var640 = false;
                        break;
                     }

                     if (var2 <= 0) {
                        var2 = 256;
                     }

                     while (true) {
                        int var5;
                        try {
                           var5 = var616.outWidth / var618;
                        } catch (Throwable var590) {
                           boolean var641 = false;
                           return (Bitmap)var8;
                        }

                        var4 = var2 * 2;
                        if (var5 <= var4) {
                           try {
                              if (var616.outHeight / var618 <= var4) {
                                 break;
                              }
                           } catch (Throwable var591) {
                              boolean var642 = false;
                              return (Bitmap)var8;
                           }
                        }

                        var618 *= 2;
                     }

                     try {
                        BitmapFactory.Options var617 = new BitmapFactory.Options();
                        var617.inSampleSize = var618;
                        return BitmapFactory.decodeByteArray(var612, 0, var612.length, var617);
                     } catch (Throwable var589) {
                        boolean var643 = false;
                        break;
                     }
                  }

                  try {
                     var615.write(var621, 0, var4);
                  } catch (Throwable var596) {
                     boolean var636 = false;
                     break;
                  }

                  var3 += var4;
               }

               return (Bitmap)var8;
            }

            var7 = var8;
         }
      }

      return (Bitmap)var7;
   }

    /* JADX WARN: Code restructure failed: missing block: B:46:0x0010, code lost:
    
        if (r8.trim().length() == 0) goto L8;
     */
    /*
        Code decompiled incorrectly, please refer to instructions dump.
        To view partially-correct add '--show-bad-code' argument
    */
    public static String addCreatedShortcut(Context var0, int var1, String var2, Intent var3, Object var4, Object var5) {
      android.net.Uri var252 = null;
      android.content.res.Resources var253 = null;
      android.graphics.drawable.Drawable var254 = null;
      android.graphics.Bitmap var256 = null;
      java.io.File var257 = null;
      if (var3 == null) {
         return null;
      } else {
         String var9;
         label1372: {
            if (var2 != null) {
               var9 = var2;

               try {
                  if (var2.trim().length() != 0) {
                     break label1372;
                  }
               } catch (Throwable var250) {
                  boolean var10001 = false;
                  return null;
               }
            }

            try {
               var9 = LangKit.t("捷径");
            } catch (Throwable var249) {
               boolean var261 = false;
               return null;
            }
         }

         try {
            var9 = var9.trim().replace('|', '/').replace('\n', ' ');
         } catch (Throwable var248) {
            boolean var262 = false;
            return null;
         }

         boolean var6 = false;

         try {
            var2 = var3.toUri(0);
            StringBuilder var10 = new StringBuilder("i:");
            var10.append(var9);
            var10.append("|");
            var10.append(var2);
            var9 = var10.toString();
         } catch (Throwable var247) {
            boolean var263 = false;
            return null;
         }

         label1378: {
            try {
               var252 = var3.getData();
            } catch (Throwable var237) {
               boolean var264 = false;
               break label1378;
            }

            if (var252 != null) {
               label1309:
               try {
                  if ("content".equals(var252.getScheme())) {
                     var0.getContentResolver().takePersistableUriPermission(var252, 1);
                  }
               } catch (Throwable var236) {
                  boolean var265 = false;
                  break label1309;
               }
            }
         }

         label1379: {
            try {
               if (var4 instanceof Bitmap) {
                  var254 = new BitmapDrawable(var0.getResources(), (Bitmap)var4);
                  break label1379;
               }
            } catch (Throwable var246) {
               boolean var266 = false;
               return null;
            }

            boolean var8;
            try {
               var8 = var5 instanceof Intent.ShortcutIconResource;
            } catch (Throwable var243) {
               boolean var267 = false;
               return null;
            }

            label1345:
            if (var8) {
               int var7;
               try {
                  Intent.ShortcutIconResource sir = (Intent.ShortcutIconResource) var5;
                  var253 = var0.getPackageManager().getResourcesForApplication(sir.packageName);
                  var7 = var253.getIdentifier(sir.resourceName, "drawable", sir.packageName);
               } catch (Throwable var245) {
                  boolean var268 = false;
                  break label1345;
               }

               if (var7 != 0) {
                  label1337:
                  try {
                     var254 = var253.getDrawable(var7);
                     break label1379;
                  } catch (Throwable var244) {
                     boolean var269 = false;
                     break label1337;
                  }
               }
            }

            var254 = null;
         }

         try {
            var256 = imageIntentBitmap(var0, var3, 256);
         } catch (Throwable var242) {
            boolean var270 = false;
            return null;
         }

         if (var256 != null) {
            try {
               var254 = new BitmapDrawable(var0.getResources(), var256);
            } catch (Throwable var241) {
               boolean var271 = false;
               return null;
            }

            var6 = true;
         }

         if (var254 != null) {
            try {
               saveIconPng(var0, var9, drawableToBitmap((Drawable)var254, 192));
               var257 = iconPhotoMark(var0, var9);
            } catch (Throwable var240) {
               boolean var272 = false;
               return null;
            }

            if (var6) {
               var2 = "1";
            } else {
               var2 = "0";
            }

            try {
               writeMark(var257, var2);
            } catch (Throwable var239) {
               boolean var273 = false;
               return null;
            }
         }

         try {
            addItem(var0, var1, var9, Prefs.matrixRows(), Prefs.matrixCols());
            return var9;
         } catch (Throwable var238) {
            boolean var274 = false;
            return null;
         }
      }
   }

    /**
     * v377: 分享进来的文件/内容直接落页 —— 自建键 "i:名|intentUri" 后只做
     * addItem 一次, 不经过 addCreatedShortcut 那条 "取图标任一环节异常就
     * return null" 的链 (那条链在真机上取不到内容缩略图时整条静默失败,
     * 表现为 "无法放置于面板")。缩略图失败不影响放置。
     */
    /** v397: 音频意图 -> 显式指定播放器组件 (跳过文件管理器类应用) */
    public static android.content.Intent bindAudioTarget(android.content.Context ctx,
            android.content.Intent view) {
        try {
            if (ctx == null || view == null || view.getData() == null) {
                return view;
            }
            boolean audio = false;
            String type = view.getType();
            if (type != null && type.toLowerCase().startsWith("audio/")) {
                audio = true;
            }
            if (!audio) {
                String seg = null;
                try {
                    seg = view.getData().getLastPathSegment();
                } catch (Throwable t0) {
                    seg = null;
                }
                audio = audioMimeOf(seg) != null;
            }
            if (!audio) {
                return view;
            }
            android.content.Intent probe = new android.content.Intent(
                    android.content.Intent.ACTION_VIEW);
            android.net.Uri u = view.getData();
            String name = null;
            try {
                name = u.getLastPathSegment();
            } catch (Throwable t1) {
                name = null;
            }
            String mime = audioMimeOf(name);
            if (mime == null) {
                mime = type;
            }
            if (mime == null || !mime.toLowerCase().startsWith("audio/")) {
                mime = "audio/*";
            }
            probe.setDataAndType(u, mime);
            java.util.List<android.content.pm.ResolveInfo> list = ctx.getPackageManager()
                    .queryIntentActivities(probe, 0);
            if (list == null || list.isEmpty()) {
                return view;
            }
            String bestPkg = null;
            String bestAct = null;
            int bestScore = Integer.MIN_VALUE;
            for (android.content.pm.ResolveInfo ri : list) {
                if (ri == null || ri.activityInfo == null
                        || ri.activityInfo.packageName == null
                        || ri.activityInfo.name == null) {
                    continue;
                }
                String pkg = ri.activityInfo.packageName;
                String lp = pkg.toLowerCase();
                int sc = 0;
                if (lp.contains("music") || lp.contains("player") || lp.contains("media")
                        || lp.contains("audio") || lp.contains("phonograph")
                        || lp.contains("vlc") || lp.contains("mxtech") || lp.contains("retro")) {
                    sc += 4;
                }
                if (lp.contains("documentsui") || lp.contains("filemanager")
                        || lp.contains("explorer") || lp.contains("solid")
                        || lp.equals("com.android.documentsui")
                        || lp.contains(".file")) {
                    sc -= 6;
                }
                if (sc > bestScore) {
                    bestScore = sc;
                    bestPkg = pkg;
                    bestAct = ri.activityInfo.name;
                }
            }
            if (bestPkg == null || bestScore <= 0) {
                return view;
            }
            android.content.Intent out = new android.content.Intent(view);
            out.setClassName(bestPkg, bestAct);
            out.setDataAndType(u, mime);
            out.addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION);
            return out;
        } catch (Throwable t) {
            return view;
        }
    }

    /** 音频扩展名 -> mime */
    private static java.lang.String audioMimeOf(java.lang.String name) {
        if (name == null) {
            return null;
        }
        java.lang.String p = name.toLowerCase();
        if (p.endsWith(".mp3")) return "audio/mpeg";
        if (p.endsWith(".m4a") || p.endsWith(".m4b")) return "audio/mp4";
        if (p.endsWith(".aac")) return "audio/aac";
        if (p.endsWith(".flac")) return "audio/flac";
        if (p.endsWith(".wav")) return "audio/x-wav";
        if (p.endsWith(".ogg") || p.endsWith(".oga")) return "audio/ogg";
        if (p.endsWith(".opus")) return "audio/opus";
        if (p.endsWith(".amr")) return "audio/amr";
        if (p.endsWith(".ape")) return "audio/x-ape";
        if (p.endsWith(".wma")) return "audio/x-ms-wma";
        if (p.endsWith(".mid") || p.endsWith(".midi")) return "audio/midi";
        return null;
    }

    /**
     * v408: 音乐项标题取内嵌元数据里的标题 (反馈 "音频名 锦零—豆花之歌,
     * 元数据标题是 豆花之歌") —— 标题标签空时才退专辑, 都不带艺术家,
     * 全空返回 null 由调用方回落到原文件名。
     */
    static java.lang.String audioTitleLabel(android.content.Context ctx,
            android.net.Uri uri) {
        android.media.MediaMetadataRetriever r = null;
        try {
            if (ctx == null || uri == null) {
                return null;
            }
            r = new android.media.MediaMetadataRetriever();
            r.setDataSource(ctx, uri);
            java.lang.String t = r.extractMetadata(
                    android.media.MediaMetadataRetriever.METADATA_KEY_TITLE);
            if (t != null) {
                t = t.trim().replaceAll("\\s+", " ");
            }
            if (t == null || t.length() == 0) {
                t = r.extractMetadata(
                        android.media.MediaMetadataRetriever.METADATA_KEY_ALBUM);
                if (t != null) {
                    t = t.trim().replaceAll("\\s+", " ");
                }
            }
            return (t == null || t.length() == 0) ? null : t;
        } catch (java.lang.Throwable th) {
            return null;
        } finally {
            try {
                if (r != null) {
                    r.release();
                }
            } catch (java.lang.Throwable th) {
                // 忽略
            }
        }
    }

    public static java.lang.String addContentItem(android.content.Context ctx,
            int page, java.lang.String label, android.content.Intent view) {
        try {
            if (ctx == null || view == null || view.getData() == null) {
                return null;
            }
            // v397: 音频导入时就把"交给谁"固化成显式组件 —— 与快捷方式项同构,
            // 点下去直达播放器, 不再由系统按 mime 落到文件管理器/打开方式
            try {
                view = bindAudioTarget(ctx, view);
            } catch (Throwable tBind) {
                // 解析不了就保持隐式意图
            }
            java.lang.String lbl = cleanLabel(label);
            // v407: 音频/音乐项标题 = 内嵌元数据里的专辑名 (不带艺术家);
            // 专辑标签为空才用原文件名
            try {
                java.lang.String ty = view.getType();
                if (ty != null && ty.toLowerCase().startsWith("audio/")) {
                    java.lang.String alb = audioTitleLabel(ctx, view.getData());
                    if (alb != null && alb.length() > 0) {
                        lbl = cleanLabel(alb);
                    }
                }
            } catch (java.lang.Throwable tAlb) {
                // 保持原文件名
            }
            if (lbl == null || lbl.length() == 0) {
                lbl = LangKit.t("捷径");
            }
            lbl = lbl.trim().replace('|', '/').replace('\n', ' ');
            java.lang.String uriStr;
            try {
                uriStr = view.toUri(0);
            } catch (Throwable t0) {
                return null;
            }
            final java.lang.String key = "i:" + lbl + "|" + uriStr;
            // 缩略图 (仅图片; 任何异常都不影响放置)
            try {
                java.lang.String type = view.getType();
                android.graphics.Bitmap bm = null;
                if (type != null && type.toLowerCase().startsWith("image/")) {
                    bm = imageIntentBitmap(ctx, view, 256);
                } else if (type != null && (type.toLowerCase().startsWith("audio/")
                        || type.toLowerCase().startsWith("video/"))) {
                    // v386: 音频取内嵌封面 / 视频取首帧, 导入即有图
                    bm = mediaArtBitmap(ctx, view, 256);
                }
                if (bm != null) {
                    saveIconPng(ctx, key, bm);
                    writeMark(iconPhotoMark(ctx, key), "1");
                }
            } catch (Throwable tIcon) {
                // 忽略
            }
            boolean ok;
            try {
                ok = addItem(ctx, page, key, Prefs.matrixRows(), Prefs.matrixCols());
            } catch (Throwable tAdd) {
                ok = false;
            }
            if (ok) {
                return key;
            }
            try {
                java.lang.String items = Prefs.pageItems(page);
                if (items != null && items.contains(key)) {
                    return key;
                }
            } catch (Throwable t1) {
                // 忽略
            }
            return null;
        } catch (Throwable t) {
            return null;
        }
    }

    /** v386: 该项已有存好的图 (照片/内嵌封面/首帧) */
    public static boolean hasSavedIcon(android.content.Context ctx, java.lang.String key) {
        try {
            return iconFile(ctx, key).exists();
        } catch (Throwable t) {
            return false;
        }
    }

    /** v386: 源文件元数据图 —— 音频内嵌封面 / 视频首帧 (失败返回 null) */
    /** v394: 从 apk 文件本身读它的启动图标 —— 先落一份临时文件,
     *  再用 PackageManager 解析包图标 */
    private static android.graphics.Bitmap apkIconBitmap(android.content.Context ctx,
            android.net.Uri uri, int target) {
        java.io.File tmp = null;
        java.io.InputStream in = null;
        java.io.FileOutputStream out = null;
        try {
            tmp = java.io.File.createTempFile("xcic", ".apk", ctx.getCacheDir());
            in = ctx.getContentResolver().openInputStream(uri);
            if (in == null) {
                return null;
            }
            out = new java.io.FileOutputStream(tmp);
            byte[] buf = new byte[16384];
            int n;
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
            }
            out.flush();
            out.close();
            out = null;
            android.content.pm.PackageManager pm = ctx.getPackageManager();
            android.content.pm.PackageInfo pi = pm.getPackageArchiveInfo(
                    tmp.getAbsolutePath(),
                    android.content.pm.PackageManager.GET_ACTIVITIES
                            | android.content.pm.PackageManager.GET_META_DATA);
            if (pi == null || pi.applicationInfo == null) {
                return null;
            }
            android.content.pm.ApplicationInfo ai = pi.applicationInfo;
            ai.sourceDir = tmp.getAbsolutePath();
            ai.publicSourceDir = tmp.getAbsolutePath();
            android.graphics.drawable.Drawable dl = null;
            try {
                dl = pm.getApplicationIcon(ai);
            } catch (Throwable t0) {
                dl = null;
            }
            if (dl == null) {
                try {
                    dl = pm.getDefaultActivityIcon();
                } catch (Throwable t1) {
                    dl = null;
                }
            }
            if (dl == null) {
                return null;
            }
            int w = Math.max(1, target);
            android.graphics.Bitmap bm = android.graphics.Bitmap.createBitmap(w, w,
                    android.graphics.Bitmap.Config.ARGB_8888);
            android.graphics.Canvas cv = new android.graphics.Canvas(bm);
            dl.setBounds(0, 0, w, w);
            dl.draw(cv);
            return bm;
        } catch (Throwable t) {
            return null;
        } finally {
            try {
                if (out != null) {
                    out.close();
                }
            } catch (Throwable t2) {
                // 忽略
            }
            try {
                if (in != null) {
                    in.close();
                }
            } catch (Throwable t3) {
                // 忽略
            }
            try {
                if (tmp != null && tmp.exists()) {
                    tmp.delete();
                }
            } catch (Throwable t4) {
                // 忽略
            }
        }
    }

    /** v393: epub 是 zip, 里面 OPF 指到封面图; 这里直接扫包里图片项,
     *  优先取名字带 cover 的, 取不到则取体积最大的那张当封面 */
    private static android.graphics.Bitmap epubCoverBitmap(android.content.Context ctx,
            android.net.Uri uri, int target) {
        java.io.InputStream in = null;
        java.util.zip.ZipInputStream zis = null;
        try {
            in = ctx.getContentResolver().openInputStream(uri);
            if (in == null) {
                return null;
            }
            zis = new java.util.zip.ZipInputStream(new java.io.BufferedInputStream(in));
            byte[] best = null;
            boolean bestIsCover = false;
            byte[] buf = new byte[8192];
            java.util.zip.ZipEntry e;
            int guard = 0;
            while ((e = zis.getNextEntry()) != null && guard < 4000) {
                guard++;
                String n = e.getName() == null ? "" : e.getName().toLowerCase();
                boolean img = n.endsWith(".jpg") || n.endsWith(".jpeg")
                        || n.endsWith(".png") || n.endsWith(".webp")
                        || n.endsWith(".gif") || n.endsWith(".bmp");
                if (!img) {
                    continue;
                }
                boolean isCover = n.contains("cover");
                if (best != null && bestIsCover) {
                    break;
                }
                java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
                int n2;
                int total = 0;
                while ((n2 = zis.read(buf)) > 0) {
                    bo.write(buf, 0, n2);
                    total += n2;
                    if (total > 8 * 1024 * 1024) {
                        break;
                    }
                }
                byte[] data = bo.toByteArray();
                if (data.length == 0) {
                    continue;
                }
                if (isCover || best == null || data.length > best.length) {
                    best = data;
                    bestIsCover = isCover;
                }
            }
            if (best == null) {
                return null;
            }
            android.graphics.BitmapFactory.Options o = new android.graphics.BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            android.graphics.BitmapFactory.decodeByteArray(best, 0, best.length, o);
            int sample = 1;
            int mx = Math.max(o.outWidth, o.outHeight);
            while (mx > 0 && mx / sample > target * 2) {
                sample *= 2;
            }
            android.graphics.BitmapFactory.Options o2 = new android.graphics.BitmapFactory.Options();
            o2.inSampleSize = sample;
            android.graphics.Bitmap bm = android.graphics.BitmapFactory
                    .decodeByteArray(best, 0, best.length, o2);
            if (bm == null) {
                return null;
            }
            int w = bm.getWidth();
            int h = bm.getHeight();
            if (w <= 0 || h <= 0) {
                return null;
            }
            float sc = target / (float) Math.max(w, h);
            if (sc < 1f) {
                bm = android.graphics.Bitmap.createScaledBitmap(bm,
                        Math.max(1, Math.round(w * sc)),
                        Math.max(1, Math.round(h * sc)), true);
            }
            return bm;
        } catch (Throwable t) {
            return null;
        } finally {
            try {
                if (zis != null) {
                    zis.close();
                }
            } catch (Throwable t2) {
                // 忽略
            }
            try {
                if (in != null) {
                    in.close();
                }
            } catch (Throwable t3) {
                // 忽略
            }
        }
    }

    private static android.graphics.Bitmap mediaArtBitmap(android.content.Context ctx,
            android.content.Intent view, int target) {
        android.media.MediaMetadataRetriever r = null;
        try {
            if (ctx == null || view == null || view.getData() == null) {
                return null;
            }
            android.net.Uri uri = view.getData();
            String mime = view.getType();
            if (mime == null) {
                try {
                    mime = ctx.getContentResolver().getType(uri);
                } catch (Throwable t) {
                    mime = null;
                }
            }
            String low = mime == null ? "" : mime.toLowerCase();
            // v393: epub 直接从压缩包里取封面图 (MediaMetadataRetriever 读不到)
            String seg = null;
            try {
                seg = uri.getLastPathSegment();
            } catch (Throwable tS) {
                seg = null;
            }
            String segLow = seg == null ? "" : seg.toLowerCase();
            // 有的文件管理器给的是不透明 id + octet-stream, 再按显示名认一次
            if (!low.contains("epub") && !segLow.endsWith(".epub")) {
                try {
                    android.database.Cursor c = ctx.getContentResolver().query(uri,
                            new String[]{
                                    android.provider.OpenableColumns.DISPLAY_NAME},
                            null, null, null);
                    if (c != null) {
                        if (c.moveToFirst() && c.getColumnCount() > 0) {
                            String dn = c.getString(0);
                            if (dn != null && dn.toLowerCase().endsWith(".epub")) {
                                segLow = ".epub";
                            } else if (dn != null && dn.toLowerCase().endsWith(".apk")) {
                                segLow = ".apk";
                            }
                        }
                        c.close();
                    }
                } catch (Throwable tDn) {
                    // 忽略
                }
            }
            if (low.contains("epub") || segLow.endsWith(".epub")) {
                android.graphics.Bitmap cov = epubCoverBitmap(ctx, uri, target);
                if (cov != null) {
                    return cov;
                }
            }
            // v394: apk 取包内自己的启动图标 (系统元数据接口对它同样读不到)
            if (low.contains("android.package") || low.contains("vnd.android.package-archive")
                    || segLow.endsWith(".apk")) {
                android.graphics.Bitmap apkIcon = apkIconBitmap(ctx, uri, target);
                if (apkIcon != null) {
                    return apkIcon;
                }
            }
            r = new android.media.MediaMetadataRetriever();
            r.setDataSource(ctx, uri);
            android.graphics.Bitmap bm = null;
            if (low.startsWith("video/")) {
                bm = r.getFrameAtTime(0, android.media.MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
            }
            if (bm == null) {
                byte[] art = r.getEmbeddedPicture();
                if (art != null && art.length > 0) {
                    android.graphics.BitmapFactory.Options o =
                            new android.graphics.BitmapFactory.Options();
                    o.inJustDecodeBounds = true;
                    android.graphics.BitmapFactory.decodeByteArray(art, 0, art.length, o);
                    int sample = 1;
                    int mx = Math.max(o.outWidth, o.outHeight);
                    while (mx / sample > target * 2) {
                        sample *= 2;
                    }
                    android.graphics.BitmapFactory.Options o2 =
                            new android.graphics.BitmapFactory.Options();
                    o2.inSampleSize = sample;
                    bm = android.graphics.BitmapFactory.decodeByteArray(art, 0, art.length, o2);
                }
            }
            if (bm == null) {
                return null;
            }
            int w = bm.getWidth();
            int h = bm.getHeight();
            if (w <= 0 || h <= 0) {
                return null;
            }
            float sc = target / (float) Math.max(w, h);
            if (sc > 1f) {
                sc = 1f;
            }
            if (sc < 1f) {
                bm = android.graphics.Bitmap.createScaledBitmap(bm,
                        Math.max(1, Math.round(w * sc)),
                        Math.max(1, Math.round(h * sc)), true);
            }
            return bm;
        } catch (Throwable t) {
            return null;
        } finally {
            try {
                if (r != null) {
                    r.release();
                }
            } catch (Throwable t2) {
                // 忽略
            }
        }
    }

    /** v386: 按文件类型画一个符号占位 (音/影/图/文档/压缩/其它) */
    private static android.graphics.Bitmap mimeGlyphBitmap(android.content.Context ctx,
            android.content.Intent view) {
        try {
            String mime = view == null ? null : view.getType();
            String name = "";
            try {
                android.net.Uri u = view == null ? null : view.getData();
                String seg = u == null ? null : u.getLastPathSegment();
                name = seg == null ? "" : seg.toLowerCase();
            } catch (Throwable t) {
                name = "";
            }
            String low = mime == null ? "" : mime.toLowerCase();
            String mark = "▢";
            if (low.startsWith("audio/") || name.endsWith(".mp3")
                    || name.endsWith(".flac") || name.endsWith(".m4a")
                    || name.endsWith(".wav") || name.endsWith(".ogg")
                    || name.endsWith(".aac") || name.endsWith(".opus")) {
                mark = "♪";
            } else if (low.startsWith("video/") || name.endsWith(".mp4")
                    || name.endsWith(".mkv") || name.endsWith(".mov")
                    || name.endsWith(".webm") || name.endsWith(".avi")) {
                mark = "▶";
            } else if (low.startsWith("image/")) {
                mark = "▣";
            } else if (low.startsWith("text/") || name.endsWith(".txt")
                    || name.endsWith(".md") || name.endsWith(".pdf")
                    || name.endsWith(".doc") || name.endsWith(".docx")
                    || name.endsWith(".xls") || name.endsWith(".xlsx")
                    || name.endsWith(".ppt") || name.endsWith(".pptx")) {
                mark = "≡";
            } else if (name.endsWith(".zip") || name.endsWith(".rar")
                    || name.endsWith(".7z") || name.endsWith(".apk")) {
                mark = "▤";
            }
            int size = 192;
            android.graphics.Bitmap bmp = android.graphics.Bitmap.createBitmap(size, size,
                    android.graphics.Bitmap.Config.ARGB_8888);
            android.graphics.Canvas c = new android.graphics.Canvas(bmp);
            android.graphics.Paint p = new android.graphics.Paint(1);
            p.setColor(0xFF3B4149);
            float f = size;
            c.drawRoundRect(new android.graphics.RectF(0, 0, f, f), f * 0.14f, f * 0.14f, p);
            p.setColor(0xFFF2F4F7);
            p.setTextSize(f * 0.5f);
            p.setTextAlign(android.graphics.Paint.Align.CENTER);
            p.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
            android.graphics.Paint.FontMetrics fm = p.getFontMetrics();
            float cy = f / 2f;
            c.drawText(mark, cy, cy - (fm.ascent + fm.descent) / 2f, p);
            return bmp;
        } catch (Throwable t) {
            return null;
        }
    }

    private static void saveIconPng(android.content.Context context, java.lang.String str, android.graphics.Bitmap bitmap) {
        try {
            java.io.FileOutputStream fileOutputStream = new java.io.FileOutputStream(iconFile(context, str));
            bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, fileOutputStream);
            fileOutputStream.close();
        } catch (java.lang.Throwable unused) {
        }
    }

    public static void fetchWebIdentityAsync(android.content.Context context, java.lang.String str, java.lang.String str2, java.lang.Runnable runnable) {
        fetchWebIdentityAsync(context, str, str2, runnable, true);
    }

    public static void fetchWebIdentityAsync(final android.content.Context context, final java.lang.String str, final java.lang.String str2, final java.lang.Runnable runnable, final boolean z) {
        new java.lang.Thread(new java.lang.Runnable() { // from class: com.xianchuang.AppRepo.3
            @Override // java.lang.Runnable
            public void run() {
                boolean changed = false;
                try {
                    changed = com.xianchuang.AppRepo.fetchWebIdentitySync(context, str, str2, z);
                } catch (java.lang.Throwable t0) {
                    changed = false;
                }
                // v406: 同一次后台里把名字换成页面真名 (不额外起线程)
                try {
                    if (com.xianchuang.AppRepo.retitleWebItem(context, str, str2)) {
                        changed = true;
                    }
                } catch (java.lang.Throwable t1) {
                    // 不崩
                }
                if (changed) {
                    android.content.Context context2 = context;
                    if (context2 instanceof android.app.Activity) {
                        ((android.app.Activity) context2).runOnUiThread(new java.lang.Runnable() { // from class: com.xianchuang.AppRepo.3.1
                            @Override // java.lang.Runnable
                            public void run() {
                                try {
                                    com.xianchuang.AppRepo.invalidate();
                                    if (runnable != null) {
                                        runnable.run();
                                    }
                                } catch (java.lang.Throwable unused) {
                                }
                            }
                        });
                    }
                }
            }
        }).start();
    }

    public static void resetWebDescAsync(final android.content.Context context, final java.lang.String str, final java.lang.String str2, final com.xianchuang.AppRepo.DescDone descDone) {
        new java.lang.Thread(new java.lang.Runnable() { // from class: com.xianchuang.AppRepo.4
            @Override // java.lang.Runnable
            public void run() {
                java.lang.String str3 = null;
                try {
                    java.lang.String itemDesc = com.xianchuang.Prefs.itemDesc(str);
                    boolean z = false;
                    try {
                        z = com.xianchuang.AppRepo.fetchWebIdentitySync(context, str, str2, false);
                    } catch (java.lang.Throwable unused) {
                    }
                    java.lang.String itemDesc2 = z ? com.xianchuang.Prefs.itemDesc(str) : null;
                    if (itemDesc2 == null || itemDesc2.trim().length() == 0) {
                        itemDesc2 = com.xianchuang.AppRepo.fetchDescRobust(str2);
                    }
                    if (itemDesc2 != null && itemDesc2.trim().length() > 0) {
                        com.xianchuang.Prefs.setItemDesc(str, itemDesc2);
                        str3 = itemDesc2;
                    } else {
                        java.lang.String str4 = str;
                        if (itemDesc == null || itemDesc.length() == 0) {
                            itemDesc = null;
                        }
                        com.xianchuang.Prefs.setItemDesc(str4, itemDesc);
                    }
                } catch (java.lang.Throwable unused2) {
                }
                com.xianchuang.AppRepo.DescDone descDone2 = descDone;
                if (descDone2 != null) {
                    try {
                        descDone2.done(str3);
                    } catch (java.lang.Throwable unused3) {
                    }
                }
            }
        }).start();
    }

    /**
     * v365: 页面按声明字符集解码 —— 旧版一律 UTF-8, 抓 GBK/GB2312 站点
     * (不少中文站) 的描述整段变乱码 ("重设描述"后满屏问号/怪字)。
     * 顺序: meta/header 里声明的 charset -> UTF-8 -> GB18030 兜底;
     * 首选解出替换符占位 (\uFFFD) 时换 GB18030 再试。
     */
    static java.lang.String decodeHtml(byte[] b) {
        if (b == null || b.length == 0) {
            return null;
        }
        java.lang.String declared = null;
        try {
            int n = Math.min(b.length, 4096);
            java.lang.String head = new java.lang.String(b, 0, n,
                    java.nio.charset.StandardCharsets.ISO_8859_1);
            java.lang.String lh = head.toLowerCase(java.util.Locale.ROOT);
            int i = lh.indexOf("charset=");
            if (i >= 0) {
                int j = i + 8;
                int k = j;
                while (k < lh.length()) {
                    char ch = lh.charAt(k);
                    if (!(Character.isLetterOrDigit(ch) || ch == '-'
                            || ch == '_' || ch == '.')) {
                        break;
                    }
                    k++;
                }
                if (k > j) {
                    declared = lh.substring(j, k);
                }
            }
        } catch (java.lang.Throwable t) {
            // 不崩
        }
        java.lang.String[] order;
        if (declared != null) {
            java.lang.String d = declared.trim();
            if ("utf-8".equals(d) || "utf8".equals(d)) {
                order = new java.lang.String[]{"UTF-8", "GB18030"};
            } else {
                order = new java.lang.String[]{d, "UTF-8", "GB18030"};
            }
        } else {
            order = new java.lang.String[]{"UTF-8", "GB18030"};
        }
        java.lang.String best = null;
        for (int i = 0; i < order.length; i++) {
            java.lang.String s = null;
            try {
                s = new java.lang.String(b, java.nio.charset.Charset.forName(order[i]));
            } catch (java.lang.Throwable t) {
                continue;
            }
            if (best == null) {
                best = s;
            }
            if (s.indexOf('\uFFFD') < 0) {
                return s;
            }
        }
        return best;
    }

    /* JADX INFO: Access modifiers changed from: private */
    public static java.lang.String fetchDescRobust(java.lang.String str) {
        java.lang.String cleanDescLim;
        if (str != null && str.length() != 0) {
            java.lang.String[] strArr = {str, origin(str) + "/"};
            java.lang.String[] strArr2 = {"Mozilla/5.0 (Linux; Android) AppleWebKit/537.36", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0 Safari/537.36"};
            for (int i = 0; i < 2; i++) {
                for (int i2 = 0; i2 < 2; i2++) {
                    try {
                        byte[] httpGet = httpGet(strArr[i], 98304, strArr2[i2]);
                        if (httpGet != null) {
                            java.lang.String str2 = decodeHtml(httpGet);
                            java.lang.String metaDescription = metaDescription(str2);
                            if (metaDescription == null || metaDescription.trim().length() == 0) {
                                java.util.regex.Matcher matcher = java.util.regex.Pattern.compile("<title[^>]*>(.*?)</title>", 34).matcher(str2);
                                if (matcher.find() && matcher.group(1) != null) {
                                    metaDescription = matcher.group(1);
                                }
                            }
                            java.lang.String cleanDescLim2 = cleanDescLim(metaDescription, 240);
                            if (cleanDescLim2.length() != 0) {
                                java.lang.String translateToZhIfNeeded = translateToZhIfNeeded(cleanDescLim2);
                                if (translateToZhIfNeeded != null && translateToZhIfNeeded.length() > 0) {
                                    cleanDescLim = cleanDescLim(translateToZhIfNeeded, 120);
                                } else {
                                    cleanDescLim = cleanDescLim(cleanDescLim2, 120);
                                }
                                if (cleanDescLim.length() > 0) {
                                    return cleanDescLim;
                                }
                            }
                        }
                    } catch (java.lang.Throwable unused) {
                    }
                }
            }
        }
        return null;
    }

    /* JADX WARN: Removed duplicated region for block: B:101:0x0096 A[EXC_TOP_SPLITTER, SYNTHETIC] */
    /* JADX WARN: Removed duplicated region for block: B:24:0x006b A[Catch: all -> 0x023d, TryCatch #1 {all -> 0x023d, blocks: (B:3:0x0009, B:5:0x001f, B:7:0x002a, B:10:0x0031, B:12:0x0043, B:14:0x0049, B:15:0x0053, B:17:0x0059, B:21:0x0062, B:24:0x006b, B:26:0x0077, B:28:0x007f, B:30:0x0085, B:31:0x008e, B:140:0x008a), top: B:2:0x0009 }] */
    /* JADX WARN: Removed duplicated region for block: B:35:0x010d  */
    /*
        Code decompiled incorrectly, please refer to instructions dump.
        To view partially-correct add '--show-bad-code' argument
    */
    static boolean fetchWebIdentitySync(Context var0, String var1, String var2, boolean var3) {
      byte[] var8 = null;
      byte[] var1594 = null;
      byte[] var1576 = null;
      byte[] var1608 = null;
      boolean var1580 = false;
      String var9 = "";
      boolean var6 = false;

      boolean var7;
      String var11;
      String var12;
      String var13;
      String var1587;
      label9573: {
         try {
            var13 = var2.replaceFirst("^https?://", "").replaceAll("/.*$", "");
            var8 = httpGet(var2, 98304);
         } catch (Throwable var1574) {
            boolean var10001 = false;
            return var6;
         }

         if (var8 != null) {
            try {
               var11 = decodeHtml(var8);
            } catch (Throwable var1573) {
               boolean var1612 = false;
               return var6;
            }
         } else {
            var11 = null;
         }

         if (var11 != null) {
            try {
               var9 = metaDescription(var11);
            } catch (Throwable var1572) {
               boolean var1613 = false;
               return var6;
            }
         }

         String var10;
         label9443: {
            var7 = true;
            if (var11 != null) {
               try {
                  java.util.regex.Matcher var1586 = java.util.regex.Pattern.compile("<title[^>]*>(.*?)</title>", 34).matcher(var11);
                  if (var1586.find() && var1586.group(1) != null) {
                     var10 = cleanDesc(var1586.group(1));
                     break label9443;
                  }
               } catch (Throwable var1571) {
                  boolean var1614 = false;
                  return var6;
               }
            }

            var10 = null;
         }

         try {
            var12 = knownSiteName(var13);
         } catch (Throwable var1570) {
            boolean var1615 = false;
            return var6;
         }

         var1587 = var10;
         label9431:
         if (var12 != null) {
            var1587 = var10;

            try {
               if (var12.length() <= 0) {
                  break label9431;
               }
            } catch (Throwable var1569) {
               boolean var1616 = false;
               return var6;
            }

            var1587 = var12;
         }

         label9423: {
            if (var9 != null) {
               var10 = var9;

               try {
                  if (var9.length() != 0) {
                     break label9423;
                  }
               } catch (Throwable var1568) {
                  boolean var1617 = false;
                  return var6;
               }
            }

            var10 = var1587;
         }

         label9412:
         if (var10 != null) {
            try {
               var10 = cleanDescLim(var10, 240);
               if (var10.length() <= 0) {
                  break label9412;
               }

               var9 = translateToZhIfNeeded(var10);
            } catch (Throwable var1567) {
               boolean var1618 = false;
               return var6;
            }

            label9406: {
               if (var9 != null) {
                  try {
                     if (var9.length() > 0) {
                        var9 = cleanDescLim(var9, 120);
                        break label9406;
                     }
                  } catch (Throwable var1566) {
                     boolean var1619 = false;
                     return var6;
                  }
               }

               try {
                  var9 = cleanDescLim(var10, 120);
               } catch (Throwable var1565) {
                  boolean var1620 = false;
                  return var6;
               }
            }

            try {
               Prefs.setItemDesc(var1, var9);
            } catch (Throwable var1564) {
               boolean var1621 = false;
               return var6;
            }

            var6 = true;
            break label9573;
         }

         var6 = false;
      }

      label9391:
      if (var1587 != null) {
         int var4;
         try {
            if (var1587.length() <= 0) {
               break label9391;
            }

            var4 = var1.indexOf(124);
         } catch (Throwable var1563) {
            boolean var1622 = false;
            return var6;
         }

         if (var4 > 2) {
            try {
               var9 = var1.substring(2, var4);
            } catch (Throwable var1557) {
               boolean var1623 = false;
               return var6;
            }
         } else {
            try {
               var9 = var1.substring(2);
            } catch (Throwable var1556) {
               boolean var1624 = false;
               return var6;
            }
         }

         label9357: {
            label9356: {
               try {
                  if (var9.indexOf(46) >= 0 && var9.indexOf(32) < 0 && !hasCjk(var9)) {
                     break label9356;
                  }
               } catch (Throwable var1558) {
                  boolean var1625 = false;
                  return var6;
               }

               var1580 = false;
               break label9357;
            }

            var1580 = true;
         }

         boolean var5;
         label9383: {
            label9382: {
               label9381: {
                  String var1605;
                  try {
                     if (!Prefs.hasItemLabel(var1)) {
                        break label9381;
                     }

                     var1605 = Prefs.itemLabel(var1);
                  } catch (Throwable var1562) {
                     boolean var1626 = false;
                     return var6;
                  }

                  if (var1605 != null) {
                     try {
                        if (var1605.length() > 0 && var1605.indexOf(46) >= 0 && var1605.indexOf(32) < 0 && !hasCjk(var1605)) {
                           break label9382;
                        }
                     } catch (Throwable var1561) {
                        boolean var1627 = false;
                        return var6;
                     }
                  }
               }

               var5 = false;
               break label9383;
            }

            var5 = true;
         }

         label9468: {
            try {
               if (Prefs.hasItemLabel(var1)) {
                  break label9468;
               }
            } catch (Throwable var1560) {
               boolean var1628 = false;
               return var6;
            }

            if (!var1580) {
               try {
                  if (!var9.equalsIgnoreCase(var13)) {
                     break label9468;
                  }
               } catch (Throwable var1559) {
                  boolean var1629 = false;
                  return var6;
               }
            }

            try {
               Prefs.setItemLabel(var1, var1587);
               break label9391;
            } catch (Throwable var1555) {
               boolean var1630 = false;
               return var6;
            }
         }

         if (var12 != null && var5) {
            try {
               Prefs.setItemLabel(var1, var12);
            } catch (Throwable var1554) {
               boolean var1631 = false;
               return var6;
            }
         }
      }

      if (var3) {
         Bitmap var1588;
         if (var11 != null) {
            try {
               var12 = var11.toLowerCase();
            } catch (Throwable var1547) {
               boolean var1632 = false;
               return var6;
            }

            int var1582 = 0;
            Bitmap var1599 = null;

            while (true) {
               var1588 = var1599;
               if (var1599 != null) {
                  break;
               }

               int var1584;
               try {
                  var1584 = var12.indexOf("<link", var1582);
               } catch (Throwable var1546) {
                  boolean var1633 = false;
                  return var6;
               }

               if (var1584 < 0) {
                  var1588 = var1599;
                  break;
               }

               try {
                  var1582 = var12.indexOf(62, var1584);
               } catch (Throwable var1545) {
                  boolean var1634 = false;
                  return var6;
               }

               if (var1582 < 0) {
                  var1588 = var1599;
                  break;
               }

               var1582++;

               String var14;
               String var1606;
               try {
                  var14 = var11.substring(var1584, var1582);
                  var1606 = var14.toLowerCase();
               } catch (Throwable var1544) {
                  boolean var1635 = false;
                  return var6;
               }

               Bitmap var1589 = var1599;

               label9472: {
                  try {
                     if (!var1606.contains("rel=")) {
                        break label9472;
                     }
                  } catch (Throwable var1552) {
                     boolean var1636 = false;
                     return var6;
                  }

                  var1589 = var1599;

                  label9473: {
                     try {
                        if (!var1606.contains("icon")) {
                           break label9472;
                        }

                        if (var1606.contains("shortcut")) {
                           break label9473;
                        }
                     } catch (Throwable var1551) {
                        boolean var1637 = false;
                        return var6;
                     }

                     try {
                        var1606 = attr(var14, "href");
                     } catch (Throwable var1543) {
                        boolean var1638 = false;
                        return var6;
                     }

                     var1589 = var1599;
                     if (var1606 != null) {
                        label9478: {
                           try {
                              if (var1606.length() == 0) {
                                 break label9478;
                              }
                           } catch (Throwable var1550) {
                              boolean var1639 = false;
                              return var6;
                           }

                           label9479: {
                              try {
                                 if (var1606.startsWith("//")) {
                                    StringBuilder var1593 = new StringBuilder();
                                    var1593.append("https:");
                                    var1593.append(var1606);
                                    var1587 = var1593.toString();
                                    break label9479;
                                 }
                              } catch (Throwable var1549) {
                                 boolean var1640 = false;
                                 return var6;
                              }

                              try {
                                 if (var1606.startsWith("/")) {
                                    var1587 = origin(var2);
                                    StringBuilder var1611 = new StringBuilder();
                                    var1611.append(var1587);
                                    var1611.append(var1606);
                                    var1587 = var1611.toString();
                                    break label9479;
                                 }
                              } catch (Throwable var1548) {
                                 boolean var1641 = false;
                                 return var6;
                              }

                              var1587 = var1606;

                              try {
                                 if (!var1606.startsWith("http")) {
                                    var1587 = origin(var2);
                                    StringBuilder var1610 = new StringBuilder();
                                    var1610.append(var1587);
                                    var1610.append("/");
                                    var1610.append(var1606);
                                    var1587 = var1610.toString();
                                 }
                              } catch (Throwable var1542) {
                                 boolean var1642 = false;
                                 return var6;
                              }
                           }

                           try {
                              var1608 = httpGet(var1587, 262144);
                           } catch (Throwable var1541) {
                              boolean var1643 = false;
                              return var6;
                           }

                           var1589 = var1599;
                           if (var1608 != null) {
                              try {
                                 var1589 = BitmapFactory.decodeByteArray(var1608, 0, var1608.length);
                              } catch (Throwable var1540) {
                                 boolean var1644 = false;
                                 return var6;
                              }
                           }
                           break label9472;
                        }

                        var1589 = var1599;
                     }
                     break label9472;
                  }

                  var1589 = var1599;
               }

               var1599 = var1589;
            }
         } else {
            var1588 = null;
         }

         Bitmap var1600 = var1588;
         if (var1588 == null) {
            try {
               var2 = origin(var2);
               StringBuilder var1601 = new StringBuilder();
               var1601.append(var2);
               var1601.append("/favicon.ico");
               var1576 = httpGet(var1601.toString(), 262144);
            } catch (Throwable var1539) {
               boolean var1645 = false;
               return var6;
            }

            var1600 = var1588;
            if (var1576 != null) {
               try {
                  var1600 = BitmapFactory.decodeByteArray(var1576, 0, var1576.length);
               } catch (Throwable var1538) {
                  boolean var1646 = false;
                  return var6;
               }
            }
         }

         Bitmap var1577 = var1600;
         if (var1600 == null) {
            try {
               StringBuilder var1578 = new StringBuilder();
               var1578.append("https://www.google.com/s2/favicons?sz=128&domain=");
               var1578.append(var13);
               var1594 = httpGet(var1578.toString(), 262144);
            } catch (Throwable var1537) {
               boolean var1647 = false;
               return var6;
            }

            var1577 = var1600;
            if (var1594 != null) {
               try {
                  var1577 = BitmapFactory.decodeByteArray(var1594, 0, var1594.length);
               } catch (Throwable var1536) {
                  boolean var1648 = false;
                  return var6;
               }
            }
         }

         if (var1577 != null) {
            try {
               if (var1577.getWidth() >= 16) {
                  int var1583 = Math.max(var1577.getWidth(), var1577.getHeight());
                  Bitmap var1595 = Bitmap.createBitmap(var1583, var1583, Bitmap.Config.ARGB_8888);
                  Canvas var1602 = new Canvas(var1595);
                  var1602.drawBitmap(var1577, (float)(var1583 - var1577.getWidth()) / 2.0F, (float)(var1583 - var1577.getHeight()) / 2.0F, null);
                  saveIconPng(var0, var1, var1595);
                  return var7;
               }
            } catch (Throwable var1553) {
               boolean var1649 = false;
               return var6;
            }
         }
      }

      return var6;
   }

    static java.lang.String metaDescription(java.lang.String str) {
        int indexOf;
        java.lang.String attr;
        if (str == null) {
            return "";
        }
        try {
            java.lang.String lowerCase = str.toLowerCase();
            int i = 0;
            while (true) {
                int indexOf2 = lowerCase.indexOf("<meta", i);
                if (indexOf2 >= 0 && (indexOf = str.indexOf(62, indexOf2)) >= 0) {
                    int i2 = indexOf + 1;
                    java.lang.String substring = str.substring(indexOf2, i2);
                    java.lang.String lowerCase2 = substring.toLowerCase();
                    if (lowerCase2.contains("description") && ((lowerCase2.contains("name=\"description\"") || lowerCase2.contains("name=description") || lowerCase2.contains("name='description'") || lowerCase2.contains("property=\"og:description\"") || lowerCase2.contains("property=og:description") || lowerCase2.contains("property='og:description'")) && (attr = attr(substring, "content")) != null && attr.trim().length() > 0)) {
                        return attr;
                    }
                    i = i2;
                }
            }
        } catch (java.lang.Throwable unused) {
        }
        return "";
    }

    private static java.lang.String attr(java.lang.String str, java.lang.String str2) {
        try {
            int indexOf = str.toLowerCase().indexOf(str2 + "=");
            if (indexOf < 0) {
                return null;
            }
            java.lang.String trim = str.substring(indexOf + str2.length() + 1).trim();
            if (trim.startsWith("\"")) {
                int indexOf2 = trim.indexOf(34, 1);
                if (indexOf2 > 0) {
                    return trim.substring(1, indexOf2);
                }
                return null;
            }
            if (trim.startsWith("'")) {
                int indexOf3 = trim.indexOf(39, 1);
                if (indexOf3 > 0) {
                    return trim.substring(1, indexOf3);
                }
                return null;
            }
            int indexOf4 = trim.indexOf(62);
            if (indexOf4 > 0) {
                trim = trim.substring(0, indexOf4);
            }
            return trim.trim();
        } catch (java.lang.Throwable unused) {
            return null;
        }
    }

    private static java.lang.String origin(java.lang.String str) {
        int indexOf = str.indexOf(47, str.indexOf("//") + 2);
        return indexOf > 0 ? str.substring(0, indexOf) : str;
    }

    private static java.lang.String cleanDesc(java.lang.String str) {
        return cleanDescLim(str, 120);
    }

    private static java.lang.String cleanDescLim(java.lang.String str, int i) {
        if (str == null) {
            return "";
        }
        java.lang.String trim = str.replaceAll("(?is)<[^>]+>", " ").trim().replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&#39;", "'").replace("&nbsp;", " ").replace("&#x27;", "'").replace("&middot;", "·").replace("\r", " ").replace("\n", " ").replace("\t", " ").replaceAll(" {2,}", " ").trim();
        if (i > 0 && trim.length() > i) {
            trim = trim.substring(0, i);
            int length = trim.length() - 1;
            while (true) {
                if (length >= 0) {
                    char charAt = trim.charAt(length);
                    if (charAt == 12290 || charAt == 65281 || charAt == 65311 || charAt == 65307 || charAt == '!' || charAt == '?' || charAt == ';' || charAt == '.' || charAt == 65292 || charAt == ',') {
                        break;
                    }
                    length--;
                } else {
                    length = -1;
                    break;
                }
            }
            if (length >= i / 2) {
                trim = trim.substring(0, length);
            }
        }
        return trimTailPeriod(trim).replace('|', '/');
    }

    /* JADX INFO: Access modifiers changed from: package-private */
    public static java.lang.String trimTailPeriod(java.lang.String str) {
        char charAt;
        if (str == null) {
            return "";
        }
        java.lang.String trim = str.trim();
        while (trim.length() > 0 && ((charAt = trim.charAt(trim.length() - 1)) == 12290 || charAt == 65294 || charAt == '.' || charAt == ' ')) {
            trim = trim.substring(0, trim.length() - 1).trim();
        }
        return trim;
    }

    static boolean hasCjk(java.lang.String str) {
        if (str == null) {
            return false;
        }
        for (int i = 0; i < str.length(); i++) {
            char charAt = str.charAt(i);
            if (charAt >= 19968 && charAt <= 40959) {
                return true;
            }
            if (charAt >= 13312 && charAt <= 19903) {
                return true;
            }
        }
        return false;
    }

    static boolean hasKana(java.lang.String str) {
        if (str == null) {
            return false;
        }
        for (int i = 0; i < str.length(); i++) {
            char charAt = str.charAt(i);
            if (charAt >= 12352 && charAt <= 12447) {
                return true;
            }
            if (charAt >= 12448 && charAt <= 12543) {
                return true;
            }
            if (charAt >= 12784 && charAt <= 12799) {
                return true;
            }
        }
        return false;
    }

    static boolean hasHangul(java.lang.String str) {
        if (str == null) {
            return false;
        }
        for (int i = 0; i < str.length(); i++) {
            char charAt = str.charAt(i);
            if (charAt >= 44032 && charAt <= 55215) {
                return true;
            }
            if (charAt >= 4352 && charAt <= 4607) {
                return true;
            }
            if (charAt >= 12592 && charAt <= 12687) {
                return true;
            }
        }
        return false;
    }

    static boolean hasLatin(java.lang.String str) {
        if (str == null) {
            return false;
        }
        for (int i = 0; i < str.length(); i++) {
            char charAt = str.charAt(i);
            if (charAt >= 'a' && charAt <= 'z') {
                return true;
            }
            if (charAt >= 'A' && charAt <= 'Z') {
                return true;
            }
        }
        return false;
    }

    static java.lang.String translateToZhIfNeeded(java.lang.String str) {
        java.lang.String trim = null;
        int i;
        if (str == null) {
            return null;
        }
        try {
            trim = str.trim();
        } catch (java.lang.Throwable unused) {
        }
        if (trim.length() == 0) {
            return trim;
        }
        boolean hasCjk = hasCjk(trim);
        boolean hasKana = hasKana(trim);
        boolean hasHangul = hasHangul(trim);
        boolean hasLatin = hasLatin(trim);
        try {
            i = com.xianchuang.Prefs.descLang();
        } catch (java.lang.Throwable unused2) {
            i = 0;
        }
        java.lang.String str2 = "en";
        java.lang.String str3 = "zh-CN";
        if (i == 1) {
            if (hasKana) {
                return trim;
            }
            if (hasHangul) {
                str2 = "ko";
            } else if (!hasLatin) {
                str2 = "zh-CN";
            }
            str3 = "ja";
        } else if (i == 2) {
            if (hasLatin && !hasCjk && !hasKana && !hasHangul) {
                return trim;
            }
            if (hasKana) {
                str3 = "ja";
            } else if (hasHangul) {
                str3 = "ko";
            }
            java.lang.String str4 = str3;
            str3 = "en";
            str2 = str4;
        } else {
            if (hasCjk && !hasKana && !hasHangul) {
                return trim;
            }
            if (!hasLatin && !hasKana && !hasHangul) {
                return trim;
            }
            if (hasKana) {
                str2 = "ja";
            } else if (hasHangul) {
                str2 = "ko";
            }
        }
        java.lang.String translateVia = translateVia(trim, str2, str3);
        return translateVia != null ? translateVia : str;
    }

    private static java.lang.String translateVia(java.lang.String str, java.lang.String str2, java.lang.String str3) {
        java.lang.String gtxFirstText;
        try {
            java.lang.String encode = java.net.URLEncoder.encode(str, "UTF-8");
            java.lang.String[] strArr = {"https://api.mymemory.translated.net/get?q=" + encode + "&langpair=" + str2 + "|" + str3, "https://translate.googleapis.com/translate_a/single?client=gtx&sl=auto&tl=" + str3 + "&dt=t&q=" + encode};
            for (int i = 0; i < 2; i++) {
                try {
                    byte[] httpGet = httpGet(strArr[i], 32768);
                    if (httpGet != null) {
                        java.lang.String str4 = new java.lang.String(httpGet, java.nio.charset.StandardCharsets.UTF_8);
                        if (i == 0) {
                            gtxFirstText = jsonField(str4, "translatedText");
                        } else {
                            gtxFirstText = gtxFirstText(str4);
                        }
                        if (gtxFirstText != null) {
                            java.lang.String trim = gtxFirstText.trim();
                            if (trim.length() > 0 && !trim.equals(str) && !isTranslationNoise(trim)) {
                                return trim;
                            }
                        } else {
                            continue;
                        }
                    }
                } catch (java.lang.Throwable unused) {
                }
            }
            return null;
        } catch (java.lang.Throwable unused2) {
            return null;
        }
    }

    private static boolean isTranslationNoise(java.lang.String str) {
        if (str == null) {
            return true;
        }
        java.lang.String lowerCase = str.toLowerCase();
        return lowerCase.contains("mymemory warning") || lowerCase.contains("available free translations") || lowerCase.contains("query length limit") || lowerCase.contains("invalid source language") || lowerCase.contains("invalid target language") || lowerCase.contains("please log in") || lowerCase.equals("null");
    }

    private static java.lang.String jsonField(java.lang.String str, java.lang.String str2) {
        try {
            java.util.regex.Matcher matcher = java.util.regex.Pattern.compile("\"" + str2 + "\"\\s*:\\s*\"((\\\\.|[^\"\\\\])*)\"").matcher(str);
            if (!matcher.find() || matcher.group(1) == null) {
                return null;
            }
            return jsonUnescape(matcher.group(1));
        } catch (java.lang.Throwable unused) {
            return null;
        }
    }

    private static java.lang.String gtxFirstText(java.lang.String str) {
        try {
            java.util.regex.Matcher matcher = java.util.regex.Pattern.compile("\\[\\[\\s*\"((\\\\.|[^\"\\\\])*)\"").matcher(str);
            if (!matcher.find() || matcher.group(1) == null) {
                return null;
            }
            return jsonUnescape(matcher.group(1));
        } catch (java.lang.Throwable unused) {
            return null;
        }
    }

    private static java.lang.String jsonUnescape(java.lang.String str) {
        // v366: 重写 —— 旧版把 U+XXXX 转义解出字符后又把 4 位十六进制原样留在
        // 串里 (指针被回退到 i 而不是 i+5), 真机表现就是描述变成
        // "字+四位码点" 混排; 译文接口一律用 U+ 转义,
        // 所以凡是走翻译的描述全中招
        if (str == null) {
            return null;
        }
        int n = str.length();
        java.lang.StringBuilder sb = new java.lang.StringBuilder(n);
        int i = 0;
        while (i < n) {
            char c = str.charAt(i);
            if (c != '\\' || i + 1 >= n) {
                sb.append(c);
                i++;
                continue;
            }
            char d = str.charAt(i + 1);
            if (d == 'b') {
                sb.append('\b');
                i += 2;
            } else if (d == 'f') {
                sb.append('\f');
                i += 2;
            } else if (d == 'n') {
                sb.append('\n');
                i += 2;
            } else if (d == 'r') {
                sb.append('\r');
                i += 2;
            } else if (d == 't') {
                sb.append('\t');
                i += 2;
            } else if (d == 'u' && i + 5 < n) {
                try {
                    sb.append((char) java.lang.Integer.parseInt(
                            str.substring(i + 2, i + 6), 16));
                    i += 6;
                } catch (java.lang.Throwable t) {
                    sb.append(d);
                    i += 2;
                }
            } else {
                sb.append(d);
                i += 2;
            }
        }
        return sb.toString();
    }

    static byte[] httpGet(java.lang.String str, int i) {
        return httpGet(str, i, "Mozilla/5.0 (Linux; Android) AppleWebKit/537.36");
    }

    static byte[] httpGet(java.lang.String str, int i, java.lang.String str2) {
        try {
            java.net.HttpURLConnection httpURLConnection = (java.net.HttpURLConnection) new java.net.URL(str).openConnection();
            httpURLConnection.setConnectTimeout(9000);
            httpURLConnection.setReadTimeout(12000);
            httpURLConnection.setInstanceFollowRedirects(true);
            httpURLConnection.setRequestProperty("User-Agent", str2);
            if (httpURLConnection.getResponseCode() != 200) {
                httpURLConnection.disconnect();
                return null;
            }
            java.io.InputStream inputStream = httpURLConnection.getInputStream();
            java.io.ByteArrayOutputStream byteArrayOutputStream = new java.io.ByteArrayOutputStream();
            byte[] bArr = new byte[kotlin.io.ConstantsKt.DEFAULT_BUFFER_SIZE];
            int i2 = 0;
            while (true) {
                int read = inputStream.read(bArr);
                if (read <= 0 || i2 >= i) {
                    break;
                }
                byteArrayOutputStream.write(bArr, 0, read);
                i2 += read;
            }
            inputStream.close();
            httpURLConnection.disconnect();
            return byteArrayOutputStream.toByteArray();
        } catch (java.lang.Throwable unused) {
            return null;
        }
    }

    /* ---------- v406: 网址项名称按页面标题命名 ---------- */

    /** 名称是否像裸域名 (ezimage.ai 这类不带中文、不带空格、带点) */
    static boolean looksLikeHost(java.lang.String str) {
        if (str == null) {
            return false;
        }
        java.lang.String s = str.trim();
        return s.length() > 0 && s.length() <= 64 && s.indexOf(46) >= 0
                && s.indexOf(32) < 0 && !hasCjk(s);
    }

    /** 名字是不是"别的站的中文名" (旧版 knownSiteName 全写成哔哩哔哩) */
    static boolean wrongKnownLabel(java.lang.String label, java.lang.String rightKnown) {
        if (label == null || label.length() == 0) {
            return false;
        }
        for (java.lang.String[] strArr : KNOWN_SITES) {
            if (label.equals(strArr[1])) {
                return rightKnown == null || !rightKnown.equals(label);
            }
        }
        return false;
    }

    /** 页面标题清污: 去标签/实体/站名后缀, 限 24 字 */
    static java.lang.String cleanWebTitle(java.lang.String str) {
        if (str == null) {
            return "";
        }
        java.lang.String t = str.replaceAll("(?is)<[^>]+>", " ")
                .replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">")
                .replace("&quot;", "\"").replace("&#39;", "'").replace("&#x27;", "'")
                .replace("&nbsp;", " ").replace("&middot;", "·")
                .replaceAll("\\s+", " ").trim();
        java.lang.String[] seps = {" | ", " - ", " — ", " – ", " _ ", " · "};
        for (java.lang.String sep : seps) {
            int i = t.lastIndexOf(sep);
            if (i >= 3) {
                int tail = t.length() - i - sep.length();
                if (tail >= 1 && tail <= 16) {
                    t = t.substring(0, i).trim();
                    break;
                }
            }
        }
        if (t.length() > 24) {
            t = t.substring(0, 24).trim();
        }
        return t;
    }

    /** 抓页面真名: <title> 优先, 退 og:title / twitter:title */
    public static java.lang.String webPageTitle(java.lang.String url) {
        if (url == null || url.length() == 0) {
            return "";
        }
        try {
            java.lang.String html = decodeHtml(httpGet(url, 131072));
            if (html == null || html.length() == 0) {
                return "";
            }
            java.lang.String title = "";
            try {
                java.util.regex.Matcher m = java.util.regex.Pattern
                        .compile("<title[^>]*>(.*?)</title>",
                                java.util.regex.Pattern.CASE_INSENSITIVE
                                        | java.util.regex.Pattern.DOTALL)
                        .matcher(html);
                if (m.find() && m.group(1) != null) {
                    title = m.group(1);
                }
            } catch (java.lang.Throwable t) {
                // 换 og:title
            }
            if (title.trim().length() == 0) {
                java.lang.String lower = html.toLowerCase(java.util.Locale.ROOT);
                int i = 0;
                while (true) {
                    int k = lower.indexOf("<meta", i);
                    if (k < 0) {
                        break;
                    }
                    int end = html.indexOf(62, k);
                    if (end < 0) {
                        break;
                    }
                    java.lang.String tag = html.substring(k, end + 1);
                    java.lang.String lt = tag.toLowerCase(java.util.Locale.ROOT);
                    boolean isTitle = lt.contains("og:title")
                            || lt.contains("twitter:title")
                            || lt.contains("name=\"title\"")
                            || lt.contains("name=title")
                            || lt.contains("application-name")
                            || lt.contains("apple-mobile-web-app-title");
                    if (isTitle) {
                        java.lang.String c = attr(tag, "content");
                        if (c != null && c.trim().length() > 0) {
                            title = c;
                            break;
                        }
                    }
                    i = end + 1;
                }
            }
            if (title.trim().length() == 0) {
                // v407: 纯前端渲染的站 (SPA) 静态 <title> 常为空, 退页面大标题
                try {
                    java.util.regex.Matcher m = java.util.regex.Pattern
                            .compile("<h1[^>]*>(.*?)</h1>",
                                    java.util.regex.Pattern.CASE_INSENSITIVE
                                            | java.util.regex.Pattern.DOTALL)
                            .matcher(html);
                    if (m.find() && m.group(1) != null) {
                        title = m.group(1);
                    }
                } catch (java.lang.Throwable t) {
                    // 就空着
                }
            }
            return cleanWebTitle(title);
        } catch (java.lang.Throwable t) {
            return "";
        }
    }

    /**
     * v406: 把网址项的名字从"裸域名/错的中文名"改成页面真名。
     * 用户手动改过名 (不像域名、也不是旧版写错的中文名) 则不动。
     */
    /** key/url 的主机名 (去 www, 小写; 用于跨项共用真名) */
    static java.lang.String hostOf(java.lang.String url) {
        try {
            if (url == null) {
                return "";
            }
            java.lang.String h = url.replaceFirst("^https?://", "").replaceAll("[:/?#].*$", "")
                    .toLowerCase(java.util.Locale.ROOT);
            if (h.startsWith("www.")) {
                h = h.substring(4);
            }
            return h;
        } catch (java.lang.Throwable t) {
            return "";
        }
    }

    /** key 里带的那条网址 (w:名称|url) */
    static java.lang.String urlOfKey(java.lang.String key) {
        try {
            if (key == null || !key.startsWith("w:")) {
                return null;
            }
            int i = key.indexOf(124);
            return i > 0 ? key.substring(i + 1) : null;
        } catch (java.lang.Throwable t) {
            return null;
        }
    }

    public static boolean retitleWebItem(android.content.Context context,
            java.lang.String key, java.lang.String url) {
        try {
            if (key == null || url == null || key.length() == 0 || url.length() == 0) {
                return false;
            }
            java.lang.String host = url.replaceFirst("^https?://", "")
                    .replaceAll("[:/?#].*$", "");
            if (host.startsWith("www.")) {
                host = host.substring(4);
            }
            java.lang.String known = knownSiteName(host);
            boolean changed = false;
            java.lang.String want = (known != null && known.length() > 0)
                    ? known : webPageTitle(url);
            if (want == null || want.trim().length() == 0) {
                // v407: 抓不到就先用上次按主机名存下的真名
                want = Prefs.webTitle(host);
            }
            if (want == null || want.trim().length() == 0) {
                return false;
            }
            // v407: 按主机名存一份 —— 项键换过 (深链归一到本体) 也能用上
            if (known == null || known.length() == 0) {
                Prefs.setWebTitle(host, want);
            }
            want = want.trim();
            java.lang.String cur = Prefs.hasItemLabel(key)
                    ? Prefs.itemLabel(key).trim() : "";
            boolean replaceable = cur.length() == 0
                    || cur.equalsIgnoreCase(host)
                    || looksLikeHost(cur)
                    || wrongKnownLabel(cur, known);
            if (!replaceable || want.equals(cur)) {
                return false;
            }
            Prefs.setItemLabel(key, want);
            return true;
        } catch (java.lang.Throwable t) {
            return false;
        }
    }

    static java.lang.String knownSiteName(java.lang.String str) {
        if (str != null && str.length() != 0) {
            java.lang.String lowerCase = str.toLowerCase();
            for (java.lang.String[] strArr : KNOWN_SITES) {
                java.lang.String str2 = strArr[0];
                // v406: 原写法等于"无条件 return 第一条" —— 任何站点都拿到
                // 哔哩哔哩 (反馈 "导入链接捕抓不到真正的链接名称")
                if (lowerCase.equals(str2) || lowerCase.endsWith("." + str2)) {
                    return strArr[1];
                }
            }
        }
        return null;
    }

    private static java.lang.String fgSafeName(java.lang.String str) {
        try {
            byte[] digest = java.security.MessageDigest.getInstance("SHA-256").digest(str.getBytes("UTF-8"));
            java.lang.StringBuilder sb = new java.lang.StringBuilder("fg");
            for (int i = 0; i < 8; i++) {
                sb.append(java.lang.String.format("%02x", java.lang.Integer.valueOf(digest[i] & kotlin.UByte.MAX_VALUE)));
            }
            sb.append(".png");
            return sb.toString();
        } catch (java.lang.Throwable unused) {
            return "fg" + java.lang.Integer.toHexString(str.hashCode()) + ".png";
        }
    }

    private static byte[] renderFgGlyphPng(int i, java.lang.String str) {
        try {
            android.graphics.Typeface typeface = com.xianchuang.FontKit.typeface(i);
            java.lang.String trim = str == null ? "" : str.trim();
            if (typeface != null && trim.length() != 0) {
                android.graphics.Bitmap createBitmap = android.graphics.Bitmap.createBitmap(192, 192, android.graphics.Bitmap.Config.ARGB_8888);
                android.graphics.Canvas canvas = new android.graphics.Canvas(createBitmap);
                android.graphics.Paint paint = new android.graphics.Paint(1);
                paint.setColor(com.xianchuang.Prefs.fgInkColor());
                paint.setTypeface(typeface);
                paint.setTextAlign(android.graphics.Paint.Align.CENTER);
                int[] array = trim.codePoints().toArray();
                int max = java.lang.Math.max(1, java.lang.Math.min(4, array.length));
                float f = 192;
                float f2 = (max == 1 ? 1.05f : max == 2 ? 0.52f : 0.36f) * f;
                paint.setTextSize(f2);
                float f3 = f / 2.0f;
                float descent = f3 - ((paint.descent() + paint.ascent()) / 2.0f);
                float f4 = f3 - (((max - 1) * f2) / 2.0f);
                for (int i2 = 0; i2 < max; i2++) {
                    canvas.drawText(new java.lang.String(java.lang.Character.toChars(array[i2])), (i2 * f2) + f4, descent, paint);
                }
                java.io.ByteArrayOutputStream byteArrayOutputStream = new java.io.ByteArrayOutputStream();
                createBitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, byteArrayOutputStream);
                return byteArrayOutputStream.toByteArray();
            }
        } catch (java.lang.Throwable unused) {
        }
        return null;
    }

    public static java.lang.String backupJsonWithIcons(android.content.Context context) {
        java.lang.String str;
        int i;
        java.lang.String exportJson = com.xianchuang.Prefs.exportJson();
        try {
            org.json.JSONObject jSONObject = new org.json.JSONObject(exportJson);
            jSONObject.remove("dg_font_names");
            jSONObject.remove("dg_font_files");
            jSONObject.remove("dg_font_path");
            org.json.JSONObject jSONObject2 = new org.json.JSONObject();
            try {
                java.util.ArrayList arrayList = new java.util.ArrayList();
                java.util.Iterator<java.lang.String> keys = jSONObject.keys();
                while (keys.hasNext()) {
                    java.lang.String next = keys.next();
                    if (next != null && next.startsWith("dg_fg_") && !next.equals("dg_fg_ink") && !next.equals("dg_fg_ratio") && !next.equals("dg_fav_libs")) {
                        arrayList.add(next);
                    }
                }
                java.util.Iterator it = arrayList.iterator();
                while (it.hasNext()) {
                    java.lang.String str2 = (java.lang.String) it.next();
                    java.lang.String optString = jSONObject.optString(str2, "");
                    if (optString.startsWith("t:")) {
                        java.lang.String substring = optString.substring(2);
                        int indexOf = substring.indexOf(124);
                        java.lang.String substring2 = indexOf >= 0 ? substring.substring(0, indexOf) : substring;
                        if (indexOf < 0) {
                            str = "";
                        } else {
                            str = substring.substring(indexOf + 1);
                        }
                        try {
                            i = java.lang.Integer.parseInt(substring2.trim());
                        } catch (java.lang.Throwable unused) {
                            i = -1;
                        }
                        if (i >= 4 && str.trim().length() != 0) {
                            byte[] renderFgGlyphPng = renderFgGlyphPng(i, str);
                            if (renderFgGlyphPng == null) {
                                renderFgGlyphPng = renderFgGlyphPng(0, str);
                            }
                            if (renderFgGlyphPng != null) {
                                java.lang.String fgSafeName = fgSafeName(str2);
                                jSONObject2.put(fgSafeName, android.util.Base64.encodeToString(renderFgGlyphPng, 2));
                                jSONObject.put(str2, "p:" + fgSafeName + "|" + str);
                            }
                        }
                    }
                }
            } catch (java.lang.Throwable unused2) {
            }
            if (jSONObject2.length() > 0) {
                jSONObject.put("__fgimgs__", jSONObject2);
            }
            if (jSONObject.optInt("dg_font", 0) >= 4) {
                jSONObject.put("dg_font", 0);
            }
            org.json.JSONObject jSONObject3 = new org.json.JSONObject();
            java.io.File[] listFiles = iconDir(context).listFiles();
            if (listFiles != null) {
                for (java.io.File file : listFiles) {
                    if (file != null && file.getName().endsWith(".png")) {
                        try {
                            java.io.FileInputStream fileInputStream = new java.io.FileInputStream(file);
                            int length = (int) file.length();
                            byte[] bArr = new byte[length];
                            int i2 = 0;
                            while (i2 < length) {
                                int read = fileInputStream.read(bArr, i2, length - i2);
                                if (read < 0) {
                                    break;
                                }
                                i2 += read;
                            }
                            fileInputStream.close();
                            jSONObject3.put(file.getName(), android.util.Base64.encodeToString(bArr, 2));
                        } catch (java.lang.Throwable unused3) {
                        }
                    }
                }
            }
            if (jSONObject3.length() > 0) {
                jSONObject.put("__icons__", jSONObject3);
            }
            return jSONObject.toString();
        } catch (java.lang.Throwable unused4) {
            return exportJson;
        }
    }

    /* JADX WARN: Can't wrap try/catch for region: R(7:39|40|(3:(3:45|46|47)|46|47)|51|52|53|(1:55)) */
    /* JADX WARN: Removed duplicated region for block: B:9:0x0022 A[Catch: all -> 0x021a, TryCatch #5 {all -> 0x021a, blocks: (B:3:0x0004, B:6:0x0014, B:7:0x001c, B:9:0x0022, B:12:0x002a, B:64:0x00eb, B:101:0x0169, B:103:0x0171, B:105:0x0177, B:107:0x017d, B:108:0x0180, B:109:0x0189, B:111:0x018f, B:119:0x01a9, B:120:0x01b1, B:122:0x01b7, B:127:0x01d2, B:130:0x01e4, B:133:0x01eb, B:136:0x01f6, B:139:0x0201, B:142:0x020a, B:145:0x0214), top: B:2:0x0004 }] */
    /*
        Code decompiled incorrectly, please refer to instructions dump.
        To view partially-correct add '--show-bad-code' argument
    */
    public static void importIconsJson(Context var0, String var1) {
      java.io.File var1364 = null;
      org.json.JSONObject var1348 = null;
      String var1366 = null;
      String var1349 = null;
      String var1365 = null;
      TreeMap var1346 = null;
      java.io.File var1353 = null;
      org.json.JSONObject var7 = null;
      org.json.JSONObject var1350 = null;
      java.util.HashMap var1345 = null;
      try {
         var7 = new org.json.JSONObject(var1);
         var1350 = var7.optJSONObject("__icons__");
      } catch (Throwable var1344) {
         boolean var10001 = false;
         return;
      }

      if (var1350 != null) {
         File var5;
         Iterator var6;
         try {
            var6 = var1350.keys();
            var5 = iconDir(var0);
         } catch (Throwable var1341) {
            boolean var1377 = false;
            return;
         }

         while (true) {
            String var11;
            try {
               if (!var6.hasNext()) {
                  break;
               }

               var11 = (String)var6.next();
            } catch (Throwable var1342) {
               boolean var1378 = false;
               return;
            }

            if (var11 != null) {
               boolean var4;
               try {
                  var4 = var11.endsWith(".png");
               } catch (Throwable var1340) {
                  boolean var1379 = false;
                  return;
               }

               if (var4) {
                  try {
                     byte[] var10 = android.util.Base64.decode(var1350.getString(var11), 2);
                     File var8 = new File(var5, var11);
                     FileOutputStream var9 = new FileOutputStream(var8);
                     var9.write(var10);
                     var9.close();
                  } finally {
                     continue;
                  }
               }
            }
         }
      }

      label7749: {
         org.json.JSONObject var1372;
         try {
            var1372 = var7.optJSONObject("__fgimgs__");
         } catch (Throwable var1326) {
            boolean var1380 = false;
            break label7749;
         }

         label7609:
         if (var1372 != null) {
            File var1369;
            try {
               if (var1372.length() <= 0) {
                  break label7609;
               }

               var1369 = new File(var0.getFilesDir(), "fgimg");
               if (!var1369.exists()) {
                  var1369.mkdirs();
               }
            } catch (Throwable var1325) {
               boolean var1381 = false;
               break label7609;
            }

            Iterator var1367;
            try {
               var1367 = var1372.keys();
            } catch (Throwable var1324) {
               boolean var1382 = false;
               break label7609;
            }

            while (true) {
               String var1355;
               try {
                  if (!var1367.hasNext()) {
                     break;
                  }

                  var1355 = (String)var1367.next();
               } catch (Throwable var1320) {
                  boolean var1383 = false;
                  break;
               }

               if (var1355 != null) {
                  try {
                     if (!var1355.endsWith(".png")) {
                        continue;
                     }
                  } catch (Throwable var1319) {
                     boolean var1384 = false;
                     break;
                  }

                  label7644: {
                     label7752: {
                        try {
                           if (var1355.indexOf(47) < 0 && var1355.indexOf(92) < 0) {
                              break label7752;
                           }
                        } catch (Throwable var1323) {
                           boolean var1385 = false;
                           break;
                        }

                        String var1360;
                        String var1374;
                        try {
                           var1374 = var1355.substring(0, var1355.length() - 4);
                           var1360 = fgSafeName(var1374);
                        } catch (Throwable var1318) {
                           boolean var1386 = false;
                           break;
                        }

                        label7633: {
                           label7753: {
                              StringBuilder var12;
                              try {
                                 var12 = new StringBuilder();
                                 var12.append("p:");
                                 var12.append(var1355);
                              } catch (Throwable var1322) {
                                 boolean var1387 = false;
                                 break label7753;
                              }

                              var1 = var1360;

                              label7628:
                              try {
                                 if (!var12.toString().equals(Prefs.foreground(var1374))) {
                                    break label7644;
                                 }

                                 StringBuilder var1352 = new StringBuilder();
                                 var1352.append("p:");
                                 var1352.append(var1360);
                                 Prefs.foreground(var1374, var1352.toString());
                                 break label7633;
                              } catch (Throwable var1321) {
                                 boolean var1388 = false;
                                 break label7628;
                              }
                           }

                           var1 = var1360;
                           break label7644;
                        }

                        var1 = var1360;
                        break label7644;
                     }

                     var1 = var1355;
                  }

                  try {
                     byte[] var1361 = android.util.Base64.decode(var1372.getString(var1355), 2);
                     File var1356 = new File(var1369, var1);
                     FileOutputStream var1375 = new FileOutputStream(var1356);
                     var1375.write(var1361);
                     var1375.close();
                  } finally {
                     continue;
                  }
               }
            }
         }
      }

      try {
         var1353 = new File(var0.getFilesDir(), "fonts");
      } catch (Throwable var1339) {
         boolean var1389 = false;
         return;
      }

      label7754: {
         org.json.JSONObject var1362;
         try {
            var1362 = var7.optJSONObject("__fonts__");
         } catch (Throwable var1316) {
            boolean var1390 = false;
            break label7754;
         }

         label7567:
         if (var1362 != null) {
            try {
               if (var1362.length() <= 0) {
                  break label7567;
               }

               if (!var1353.exists()) {
                  var1353.mkdirs();
               }
            } catch (Throwable var1315) {
               boolean var1391 = false;
               break label7567;
            }

            Iterator var1357;
            try {
               var1345 = new HashMap();
               var1357 = var1362.keys();
            } catch (Throwable var1310) {
               boolean var1392 = false;
               break label7567;
            }

            while (true) {
               String var1368;
               try {
                  if (!var1357.hasNext()) {
                     break;
                  }

                  var1368 = (String)var1357.next();
               } catch (Throwable var1313) {
                  boolean var1393 = false;
                  break label7567;
               }

               if (var1368 != null) {
                  try {
                     if (var1368.indexOf(47) >= 0) {
                        continue;
                     }
                  } catch (Throwable var1312) {
                     boolean var1394 = false;
                     break label7567;
                  }

                  label7591: {
                     boolean var1354;
                     try {
                        String var1370 = var1368.toLowerCase();
                        if (var1370.endsWith(".ttf")) {
                           break label7591;
                        }

                        var1354 = var1370.endsWith(".otf");
                     } catch (Throwable var1314) {
                        boolean var1395 = false;
                        break label7567;
                     }

                     if (!var1354) {
                        continue;
                     }
                  }

                  try {
                     byte[] var1373 = android.util.Base64.decode(var1362.getString(var1368), 2);
                     File var1376 = new File(var1353, var1368);
                     FileOutputStream var1371 = new FileOutputStream(var1376);
                     var1371.write(var1373);
                     var1371.close();
                     var1345.put(var1368, var1376.getAbsolutePath());
                  } finally {
                     continue;
                  }
               }
            }

            label7573:
            try {
               if (!var1345.isEmpty()) {
                  rewriteFontPaths(var1345);
               }
            } catch (Throwable var1309) {
               boolean var1396 = false;
               break label7573;
            }
         }
      }

      org.json.JSONObject var1363;
      try {
         var1363 = var7.optJSONObject("__fontrefs__");
      } catch (Throwable var1338) {
         boolean var1397 = false;
         return;
      }

      if (var1363 != null) {
         try {
            if (var1363.length() <= 0) {
               return;
            }

            if (!var1353.exists()) {
               var1353.mkdirs();
            }
         } catch (Throwable var1337) {
            boolean var1398 = false;
            return;
         }

         Iterator var1358;
         try {
            var1346 = new TreeMap();
            var1358 = var1363.keys();
         } catch (Throwable var1334) {
            boolean var1399 = false;
            return;
         }

         while (true) {
            try {
               if (!var1358.hasNext()) {
                  break;
               }

               var1365 = (String)var1358.next();
            } catch (Throwable var1336) {
               boolean var1400 = false;
               return;
            }

            try {
               var1346.put(Integer.parseInt(var1365.trim()), var1363.optJSONObject(var1365));
            } finally {
               continue;
            }
         }

         try {
            var1358 = var1346.entrySet().iterator();
         } catch (Throwable var1333) {
            boolean var1401 = false;
            return;
         }

         while (true) {
            int var2;
            try {
               if (!var1358.hasNext()) {
                  break;
               }

               java.util.Map.Entry var1347 = (java.util.Map.Entry)var1358.next();
               var2 = (Integer)var1347.getKey();
               var1348 = (org.json.JSONObject)var1347.getValue();
            } catch (Throwable var1331) {
               boolean var1402 = false;
               break;
            }

            if (var1348 != null && var2 >= 4) {
               try {
                  var1366 = var1348.optString("f", "");
                  var1349 = var1348.optString("n", "");
                  if (var1366.length() == 0 || var1366.indexOf(47) >= 0) {
                     continue;
                  }
               } catch (Throwable var1330) {
                  boolean var1403 = false;
                  break;
               }

               try {
                  var1364 = new File(var1353, var1366);
                  if (!var1364.exists() || var1364.length() <= 0L) {
                     continue;
                  }
               } catch (Throwable var1329) {
                  boolean var1404 = false;
                  break;
               }

               label7689: {
                  try {
                     if (var1349.length() > 0) {
                        break label7689;
                     }
                  } catch (Throwable var1332) {
                     boolean var1405 = false;
                     break;
                  }

                  var1349 = "自设";
               }

               int var3;
               try {
                  var3 = Prefs.addCustomFont(var1349, var1364.getAbsolutePath());
               } catch (Throwable var1328) {
                  boolean var1406 = false;
                  break;
               }

               if (var3 >= 0) {
                  try {
                     remapFontIndex(var2, var3 + 4);
                  } catch (Throwable var1327) {
                     boolean var1407 = false;
                     break;
                  }
               }
            }
         }
      }
   }

    private static void remapFontIndex(int i, int i2) {
        if (i == i2) {
            return;
        }
        try {
            if (com.xianchuang.Prefs.font() == i) {
                com.xianchuang.Prefs.font(i2);
            }
            java.util.Map<java.lang.String, ?> allPrefs = com.xianchuang.Prefs.allPrefs();
            java.util.TreeSet treeSet = new java.util.TreeSet(allPrefs.keySet());
            java.util.ArrayList<java.lang.String[]> arrayList = new java.util.ArrayList();
            java.util.Iterator it = treeSet.iterator();
            while (it.hasNext()) {
                java.lang.String str = (java.lang.String) it.next();
                if (str.startsWith("dg_fg_") && !str.equals("dg_fg_ink") && !str.equals("dg_fg_ratio") && !str.equals("dg_fav_libs")) {
                    java.lang.Object obj = allPrefs.get(str);
                    if (obj instanceof java.lang.String) {
                        java.lang.String str2 = (java.lang.String) obj;
                        if (str2.startsWith("t:")) {
                            java.lang.String substring = str2.substring(2);
                            int indexOf = substring.indexOf(124);
                            try {
                                if (java.lang.Integer.parseInt((indexOf >= 0 ? substring.substring(0, indexOf) : substring).trim()) == i) {
                                    arrayList.add(new java.lang.String[]{str, "t:" + (java.lang.String.valueOf(i2) + (indexOf >= 0 ? substring.substring(indexOf) : ""))});
                                }
                            } catch (java.lang.Throwable unused) {
                            }
                        }
                    }
                }
            }
            for (java.lang.String[] strArr : arrayList) {
                com.xianchuang.Prefs.putStringDirect(strArr[0], strArr[1]);
            }
        } catch (java.lang.Throwable unused2) {
        }
    }

    private static void rewriteFontPaths(java.util.HashMap<java.lang.String, java.lang.String> hashMap) {
        java.lang.String str;
        try {
            org.json.JSONArray jSONArray = new org.json.JSONArray(com.xianchuang.Prefs.fontFilesJsonPublic());
            boolean z = false;
            for (int i = 0; i < jSONArray.length(); i++) {
                java.lang.String optString = jSONArray.optString(i, "");
                if (optString != null && optString.length() != 0 && (str = hashMap.get(new java.io.File(optString).getName())) != null && !str.equals(optString)) {
                    jSONArray.put(i, str);
                    z = true;
                }
            }
            if (z) {
                com.xianchuang.Prefs.fontFilesJsonPublic(jSONArray.toString());
            }
        } catch (java.lang.Throwable unused) {
        }
    }

    /* JADX WARN: Removed duplicated region for block: B:150:0x0257 A[Catch: all -> 0x0498, TryCatch #2 {all -> 0x0498, blocks: (B:3:0x0009, B:5:0x0014, B:7:0x001c, B:9:0x0024, B:10:0x002a, B:16:0x004b, B:18:0x0055, B:22:0x009f, B:28:0x0064, B:30:0x006a, B:32:0x0070, B:35:0x0088, B:37:0x0079, B:41:0x008e, B:44:0x009a, B:48:0x00a7, B:52:0x00ae, B:53:0x00b7, B:56:0x00c3, B:59:0x00d5, B:61:0x00dd, B:65:0x00ed, B:68:0x00f3, B:71:0x00f9, B:77:0x00e3, B:80:0x0103, B:81:0x010c, B:83:0x0112, B:85:0x0122, B:89:0x012a, B:92:0x013a, B:97:0x0140, B:98:0x014a, B:101:0x0154, B:103:0x0166, B:109:0x017d, B:111:0x018b, B:116:0x0196, B:118:0x01a2, B:121:0x01b2, B:130:0x01c4, B:132:0x01cd, B:134:0x01d6, B:135:0x01d9, B:137:0x01e0, B:139:0x01f5, B:140:0x01f9, B:142:0x01ff, B:144:0x021a, B:146:0x022b, B:148:0x0251, B:150:0x0257, B:151:0x025c, B:153:0x0263, B:155:0x026c, B:156:0x0273, B:161:0x0289, B:225:0x0291, B:166:0x02a9, B:168:0x02b1, B:172:0x02c2, B:176:0x02d8, B:178:0x02e0, B:182:0x02ec, B:185:0x02f7, B:188:0x0331, B:191:0x033b, B:194:0x035e, B:197:0x0370, B:199:0x0375, B:200:0x037c, B:217:0x02f3, B:227:0x0283, B:230:0x0230, B:232:0x0238, B:235:0x0383, B:236:0x03a1, B:238:0x03a9, B:241:0x03c4, B:243:0x03cc, B:249:0x03de, B:252:0x0402, B:254:0x040e, B:261:0x0424, B:263:0x042c, B:272:0x03da, B:276:0x03be, B:281:0x0443, B:284:0x0452, B:287:0x0460, B:289:0x0468, B:291:0x046a, B:298:0x0477, B:300:0x0482, B:305:0x0494), top: B:2:0x0009 }] */
    /* JADX WARN: Removed duplicated region for block: B:158:0x0279  */
    /* JADX WARN: Removed duplicated region for block: B:160:0x027e  */
    /* JADX WARN: Removed duplicated region for block: B:163:0x02a5 A[SYNTHETIC] */
    /* JADX WARN: Removed duplicated region for block: B:172:0x02c2 A[Catch: all -> 0x0498, TRY_ENTER, TryCatch #2 {all -> 0x0498, blocks: (B:3:0x0009, B:5:0x0014, B:7:0x001c, B:9:0x0024, B:10:0x002a, B:16:0x004b, B:18:0x0055, B:22:0x009f, B:28:0x0064, B:30:0x006a, B:32:0x0070, B:35:0x0088, B:37:0x0079, B:41:0x008e, B:44:0x009a, B:48:0x00a7, B:52:0x00ae, B:53:0x00b7, B:56:0x00c3, B:59:0x00d5, B:61:0x00dd, B:65:0x00ed, B:68:0x00f3, B:71:0x00f9, B:77:0x00e3, B:80:0x0103, B:81:0x010c, B:83:0x0112, B:85:0x0122, B:89:0x012a, B:92:0x013a, B:97:0x0140, B:98:0x014a, B:101:0x0154, B:103:0x0166, B:109:0x017d, B:111:0x018b, B:116:0x0196, B:118:0x01a2, B:121:0x01b2, B:130:0x01c4, B:132:0x01cd, B:134:0x01d6, B:135:0x01d9, B:137:0x01e0, B:139:0x01f5, B:140:0x01f9, B:142:0x01ff, B:144:0x021a, B:146:0x022b, B:148:0x0251, B:150:0x0257, B:151:0x025c, B:153:0x0263, B:155:0x026c, B:156:0x0273, B:161:0x0289, B:225:0x0291, B:166:0x02a9, B:168:0x02b1, B:172:0x02c2, B:176:0x02d8, B:178:0x02e0, B:182:0x02ec, B:185:0x02f7, B:188:0x0331, B:191:0x033b, B:194:0x035e, B:197:0x0370, B:199:0x0375, B:200:0x037c, B:217:0x02f3, B:227:0x0283, B:230:0x0230, B:232:0x0238, B:235:0x0383, B:236:0x03a1, B:238:0x03a9, B:241:0x03c4, B:243:0x03cc, B:249:0x03de, B:252:0x0402, B:254:0x040e, B:261:0x0424, B:263:0x042c, B:272:0x03da, B:276:0x03be, B:281:0x0443, B:284:0x0452, B:287:0x0460, B:289:0x0468, B:291:0x046a, B:298:0x0477, B:300:0x0482, B:305:0x0494), top: B:2:0x0009 }] */
    /* JADX WARN: Removed duplicated region for block: B:176:0x02d8 A[Catch: all -> 0x0498, TryCatch #2 {all -> 0x0498, blocks: (B:3:0x0009, B:5:0x0014, B:7:0x001c, B:9:0x0024, B:10:0x002a, B:16:0x004b, B:18:0x0055, B:22:0x009f, B:28:0x0064, B:30:0x006a, B:32:0x0070, B:35:0x0088, B:37:0x0079, B:41:0x008e, B:44:0x009a, B:48:0x00a7, B:52:0x00ae, B:53:0x00b7, B:56:0x00c3, B:59:0x00d5, B:61:0x00dd, B:65:0x00ed, B:68:0x00f3, B:71:0x00f9, B:77:0x00e3, B:80:0x0103, B:81:0x010c, B:83:0x0112, B:85:0x0122, B:89:0x012a, B:92:0x013a, B:97:0x0140, B:98:0x014a, B:101:0x0154, B:103:0x0166, B:109:0x017d, B:111:0x018b, B:116:0x0196, B:118:0x01a2, B:121:0x01b2, B:130:0x01c4, B:132:0x01cd, B:134:0x01d6, B:135:0x01d9, B:137:0x01e0, B:139:0x01f5, B:140:0x01f9, B:142:0x01ff, B:144:0x021a, B:146:0x022b, B:148:0x0251, B:150:0x0257, B:151:0x025c, B:153:0x0263, B:155:0x026c, B:156:0x0273, B:161:0x0289, B:225:0x0291, B:166:0x02a9, B:168:0x02b1, B:172:0x02c2, B:176:0x02d8, B:178:0x02e0, B:182:0x02ec, B:185:0x02f7, B:188:0x0331, B:191:0x033b, B:194:0x035e, B:197:0x0370, B:199:0x0375, B:200:0x037c, B:217:0x02f3, B:227:0x0283, B:230:0x0230, B:232:0x0238, B:235:0x0383, B:236:0x03a1, B:238:0x03a9, B:241:0x03c4, B:243:0x03cc, B:249:0x03de, B:252:0x0402, B:254:0x040e, B:261:0x0424, B:263:0x042c, B:272:0x03da, B:276:0x03be, B:281:0x0443, B:284:0x0452, B:287:0x0460, B:289:0x0468, B:291:0x046a, B:298:0x0477, B:300:0x0482, B:305:0x0494), top: B:2:0x0009 }] */
    /* JADX WARN: Removed duplicated region for block: B:184:0x02f2  */
    /* JADX WARN: Removed duplicated region for block: B:197:0x0370 A[Catch: all -> 0x0498, TryCatch #2 {all -> 0x0498, blocks: (B:3:0x0009, B:5:0x0014, B:7:0x001c, B:9:0x0024, B:10:0x002a, B:16:0x004b, B:18:0x0055, B:22:0x009f, B:28:0x0064, B:30:0x006a, B:32:0x0070, B:35:0x0088, B:37:0x0079, B:41:0x008e, B:44:0x009a, B:48:0x00a7, B:52:0x00ae, B:53:0x00b7, B:56:0x00c3, B:59:0x00d5, B:61:0x00dd, B:65:0x00ed, B:68:0x00f3, B:71:0x00f9, B:77:0x00e3, B:80:0x0103, B:81:0x010c, B:83:0x0112, B:85:0x0122, B:89:0x012a, B:92:0x013a, B:97:0x0140, B:98:0x014a, B:101:0x0154, B:103:0x0166, B:109:0x017d, B:111:0x018b, B:116:0x0196, B:118:0x01a2, B:121:0x01b2, B:130:0x01c4, B:132:0x01cd, B:134:0x01d6, B:135:0x01d9, B:137:0x01e0, B:139:0x01f5, B:140:0x01f9, B:142:0x01ff, B:144:0x021a, B:146:0x022b, B:148:0x0251, B:150:0x0257, B:151:0x025c, B:153:0x0263, B:155:0x026c, B:156:0x0273, B:161:0x0289, B:225:0x0291, B:166:0x02a9, B:168:0x02b1, B:172:0x02c2, B:176:0x02d8, B:178:0x02e0, B:182:0x02ec, B:185:0x02f7, B:188:0x0331, B:191:0x033b, B:194:0x035e, B:197:0x0370, B:199:0x0375, B:200:0x037c, B:217:0x02f3, B:227:0x0283, B:230:0x0230, B:232:0x0238, B:235:0x0383, B:236:0x03a1, B:238:0x03a9, B:241:0x03c4, B:243:0x03cc, B:249:0x03de, B:252:0x0402, B:254:0x040e, B:261:0x0424, B:263:0x042c, B:272:0x03da, B:276:0x03be, B:281:0x0443, B:284:0x0452, B:287:0x0460, B:289:0x0468, B:291:0x046a, B:298:0x0477, B:300:0x0482, B:305:0x0494), top: B:2:0x0009 }] */
    /* JADX WARN: Removed duplicated region for block: B:201:0x0344 A[EXC_TOP_SPLITTER, SYNTHETIC] */
    /* JADX WARN: Removed duplicated region for block: B:217:0x02f3 A[Catch: all -> 0x0498, TryCatch #2 {all -> 0x0498, blocks: (B:3:0x0009, B:5:0x0014, B:7:0x001c, B:9:0x0024, B:10:0x002a, B:16:0x004b, B:18:0x0055, B:22:0x009f, B:28:0x0064, B:30:0x006a, B:32:0x0070, B:35:0x0088, B:37:0x0079, B:41:0x008e, B:44:0x009a, B:48:0x00a7, B:52:0x00ae, B:53:0x00b7, B:56:0x00c3, B:59:0x00d5, B:61:0x00dd, B:65:0x00ed, B:68:0x00f3, B:71:0x00f9, B:77:0x00e3, B:80:0x0103, B:81:0x010c, B:83:0x0112, B:85:0x0122, B:89:0x012a, B:92:0x013a, B:97:0x0140, B:98:0x014a, B:101:0x0154, B:103:0x0166, B:109:0x017d, B:111:0x018b, B:116:0x0196, B:118:0x01a2, B:121:0x01b2, B:130:0x01c4, B:132:0x01cd, B:134:0x01d6, B:135:0x01d9, B:137:0x01e0, B:139:0x01f5, B:140:0x01f9, B:142:0x01ff, B:144:0x021a, B:146:0x022b, B:148:0x0251, B:150:0x0257, B:151:0x025c, B:153:0x0263, B:155:0x026c, B:156:0x0273, B:161:0x0289, B:225:0x0291, B:166:0x02a9, B:168:0x02b1, B:172:0x02c2, B:176:0x02d8, B:178:0x02e0, B:182:0x02ec, B:185:0x02f7, B:188:0x0331, B:191:0x033b, B:194:0x035e, B:197:0x0370, B:199:0x0375, B:200:0x037c, B:217:0x02f3, B:227:0x0283, B:230:0x0230, B:232:0x0238, B:235:0x0383, B:236:0x03a1, B:238:0x03a9, B:241:0x03c4, B:243:0x03cc, B:249:0x03de, B:252:0x0402, B:254:0x040e, B:261:0x0424, B:263:0x042c, B:272:0x03da, B:276:0x03be, B:281:0x0443, B:284:0x0452, B:287:0x0460, B:289:0x0468, B:291:0x046a, B:298:0x0477, B:300:0x0482, B:305:0x0494), top: B:2:0x0009 }] */
    /* JADX WARN: Removed duplicated region for block: B:224:0x0291 A[SYNTHETIC] */
    /* JADX WARN: Removed duplicated region for block: B:227:0x0283 A[Catch: all -> 0x0498, TryCatch #2 {all -> 0x0498, blocks: (B:3:0x0009, B:5:0x0014, B:7:0x001c, B:9:0x0024, B:10:0x002a, B:16:0x004b, B:18:0x0055, B:22:0x009f, B:28:0x0064, B:30:0x006a, B:32:0x0070, B:35:0x0088, B:37:0x0079, B:41:0x008e, B:44:0x009a, B:48:0x00a7, B:52:0x00ae, B:53:0x00b7, B:56:0x00c3, B:59:0x00d5, B:61:0x00dd, B:65:0x00ed, B:68:0x00f3, B:71:0x00f9, B:77:0x00e3, B:80:0x0103, B:81:0x010c, B:83:0x0112, B:85:0x0122, B:89:0x012a, B:92:0x013a, B:97:0x0140, B:98:0x014a, B:101:0x0154, B:103:0x0166, B:109:0x017d, B:111:0x018b, B:116:0x0196, B:118:0x01a2, B:121:0x01b2, B:130:0x01c4, B:132:0x01cd, B:134:0x01d6, B:135:0x01d9, B:137:0x01e0, B:139:0x01f5, B:140:0x01f9, B:142:0x01ff, B:144:0x021a, B:146:0x022b, B:148:0x0251, B:150:0x0257, B:151:0x025c, B:153:0x0263, B:155:0x026c, B:156:0x0273, B:161:0x0289, B:225:0x0291, B:166:0x02a9, B:168:0x02b1, B:172:0x02c2, B:176:0x02d8, B:178:0x02e0, B:182:0x02ec, B:185:0x02f7, B:188:0x0331, B:191:0x033b, B:194:0x035e, B:197:0x0370, B:199:0x0375, B:200:0x037c, B:217:0x02f3, B:227:0x0283, B:230:0x0230, B:232:0x0238, B:235:0x0383, B:236:0x03a1, B:238:0x03a9, B:241:0x03c4, B:243:0x03cc, B:249:0x03de, B:252:0x0402, B:254:0x040e, B:261:0x0424, B:263:0x042c, B:272:0x03da, B:276:0x03be, B:281:0x0443, B:284:0x0452, B:287:0x0460, B:289:0x0468, B:291:0x046a, B:298:0x0477, B:300:0x0482, B:305:0x0494), top: B:2:0x0009 }] */
    /* JADX WARN: Removed duplicated region for block: B:228:0x027b  */
    /* JADX WARN: Removed duplicated region for block: B:259:0x0420 A[ADDED_TO_REGION] */
    /* JADX WARN: Removed duplicated region for block: B:263:0x042c A[Catch: all -> 0x0498, TryCatch #2 {all -> 0x0498, blocks: (B:3:0x0009, B:5:0x0014, B:7:0x001c, B:9:0x0024, B:10:0x002a, B:16:0x004b, B:18:0x0055, B:22:0x009f, B:28:0x0064, B:30:0x006a, B:32:0x0070, B:35:0x0088, B:37:0x0079, B:41:0x008e, B:44:0x009a, B:48:0x00a7, B:52:0x00ae, B:53:0x00b7, B:56:0x00c3, B:59:0x00d5, B:61:0x00dd, B:65:0x00ed, B:68:0x00f3, B:71:0x00f9, B:77:0x00e3, B:80:0x0103, B:81:0x010c, B:83:0x0112, B:85:0x0122, B:89:0x012a, B:92:0x013a, B:97:0x0140, B:98:0x014a, B:101:0x0154, B:103:0x0166, B:109:0x017d, B:111:0x018b, B:116:0x0196, B:118:0x01a2, B:121:0x01b2, B:130:0x01c4, B:132:0x01cd, B:134:0x01d6, B:135:0x01d9, B:137:0x01e0, B:139:0x01f5, B:140:0x01f9, B:142:0x01ff, B:144:0x021a, B:146:0x022b, B:148:0x0251, B:150:0x0257, B:151:0x025c, B:153:0x0263, B:155:0x026c, B:156:0x0273, B:161:0x0289, B:225:0x0291, B:166:0x02a9, B:168:0x02b1, B:172:0x02c2, B:176:0x02d8, B:178:0x02e0, B:182:0x02ec, B:185:0x02f7, B:188:0x0331, B:191:0x033b, B:194:0x035e, B:197:0x0370, B:199:0x0375, B:200:0x037c, B:217:0x02f3, B:227:0x0283, B:230:0x0230, B:232:0x0238, B:235:0x0383, B:236:0x03a1, B:238:0x03a9, B:241:0x03c4, B:243:0x03cc, B:249:0x03de, B:252:0x0402, B:254:0x040e, B:261:0x0424, B:263:0x042c, B:272:0x03da, B:276:0x03be, B:281:0x0443, B:284:0x0452, B:287:0x0460, B:289:0x0468, B:291:0x046a, B:298:0x0477, B:300:0x0482, B:305:0x0494), top: B:2:0x0009 }] */
    /* JADX WARN: Removed duplicated region for block: B:266:0x0434 A[SYNTHETIC] */
    /* JADX WARN: Removed duplicated region for block: B:269:0x0434 A[ADDED_TO_REGION, SYNTHETIC] */
    /*
        Code decompiled incorrectly, please refer to instructions dump.
        To view partially-correct add '--show-bad-code' argument
    */
    public static AppRepo.LegacyImportResult importLegacyBackup(Context ctx, byte[] data) {
        LegacyImportResult result = new LegacyImportResult();
        try {
            String text = new String(data, "UTF-8");
            org.json.JSONObject root = new org.json.JSONObject(text);
            org.json.JSONObject icons = root.optJSONObject("__icons__");
            if (icons != null) {
                importIconsJson(ctx, text);
                result.icons = icons.length();
            }
            result.note = "";
        } catch (Throwable t) {
            result.note = "旧版备份解析失败";
        }
        return result;
    }

    private static boolean looksLikeComponent(java.lang.String str) {
        if (str == null || str.length() < 3) {
            return false;
        }
        int indexOf = str.indexOf(47);
        if (indexOf > 0) {
            str = str.substring(0, indexOf);
        }
        return str.matches("[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z0-9_]+)+");
    }

    private static java.lang.String pkgOf(java.lang.String str) {
        int indexOf = str == null ? -1 : str.indexOf(47);
        return indexOf > 0 ? str.substring(0, indexOf) : str;
    }

    private static byte[] hexBytes(java.lang.String str) {
        try {
            java.lang.String upperCase = str.trim().toUpperCase();
            int length = upperCase.length() / 2;
            byte[] bArr = new byte[length];
            for (int i = 0; i < length; i++) {
                int i2 = i * 2;
                bArr[i] = (byte) java.lang.Integer.parseInt(upperCase.substring(i2, i2 + 2), 16);
            }
            return bArr;
        } catch (java.lang.Throwable unused) {
            return null;
        }
    }

    private static void writeMark(java.io.File file, java.lang.String str) {
        try {
            java.io.FileOutputStream fileOutputStream = new java.io.FileOutputStream(file);
            fileOutputStream.write(str.getBytes("UTF-8"));
            fileOutputStream.close();
        } catch (java.lang.Throwable unused) {
        }
    }

    private static android.graphics.Bitmap intentIconBitmap(android.content.Context context, com.xianchuang.AppRepo.Item item) {
        android.graphics.Bitmap imageIntentBitmap;
        try {
            java.io.File iconPhotoMark = iconPhotoMark(context, item.key);
            if (!iconPhotoMark.exists() && (imageIntentBitmap = imageIntentBitmap(context, item.launch, 256)) != null) {
                saveIconPng(context, item.key, imageIntentBitmap);
                writeMark(iconPhotoMark, "1");
                return imageIntentBitmap;
            }
        } catch (java.lang.Throwable unused) {
        }
        try {
            java.io.File iconFile = iconFile(context, item.key);
            if (iconFile.exists()) {
                java.io.FileInputStream fileInputStream = new java.io.FileInputStream(iconFile);
                android.graphics.Bitmap decodeStream = android.graphics.BitmapFactory.decodeStream(fileInputStream);
                fileInputStream.close();
                if (decodeStream != null) {
                    return decodeStream;
                }
            }
        } catch (java.lang.Throwable unused2) {
        }
        // v386: 导入的文件先从源文件元数据取图 (音频内嵌封面 / 视频首帧),
        // 取不到再按文件类型画符号占位, 不再拿名称首字符充图
        try {
            android.graphics.Bitmap art = mediaArtBitmap(context, item.launch, 256);
            if (art != null) {
                saveIconPng(context, item.key, art);
                writeMark(iconPhotoMark(context, item.key), "1");
                return art;
            }
        } catch (java.lang.Throwable unusedArt) {
        }
        try {
            android.graphics.Bitmap glyph = mimeGlyphBitmap(context, item.launch);
            if (glyph != null) {
                return glyph;
            }
        } catch (java.lang.Throwable unusedGlyph) {
        }
        try {
            android.graphics.Bitmap createBitmap = android.graphics.Bitmap.createBitmap(96, 96, android.graphics.Bitmap.Config.ARGB_8888);
            android.graphics.Canvas canvas = new android.graphics.Canvas(createBitmap);
            android.graphics.Paint paint = new android.graphics.Paint(1);
            paint.setColor(-10585450);
            float f = 96;
            float f2 = 0.22f * f;
            canvas.drawRoundRect(new android.graphics.RectF(0.0f, 0.0f, f, f), f2, f2, paint);
            paint.setColor(-657157);
            paint.setTextSize(0.52f * f);
            paint.setTextAlign(android.graphics.Paint.Align.CENTER);
            paint.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
            android.graphics.Paint.FontMetrics fontMetrics = paint.getFontMetrics();
            float f3 = f / 2.0f;
            canvas.drawText(firstGlyph(item.label), f3, f3 - ((fontMetrics.ascent + fontMetrics.descent) / 2.0f), paint);
            return createBitmap;
        } catch (java.lang.Throwable unused3) {
            return null;
        }
    }

    private static android.graphics.drawable.Drawable webPlateIcon(android.content.Context context, android.graphics.Bitmap bitmap, int i, int i2, int i3, int i4, int i5) {
        int iconPx = iconPx(context);
        android.graphics.Bitmap createBitmap = android.graphics.Bitmap.createBitmap(iconPx, iconPx, android.graphics.Bitmap.Config.ARGB_8888);
        android.graphics.Canvas canvas = new android.graphics.Canvas(createBitmap);
        android.graphics.Path path = new android.graphics.Path();
        float f = iconPx;
        com.xianchuang.Glyphs.shapePath(path, f, i, i2, i3, i4, i5);
        canvas.save();
        canvas.clipPath(path);
        android.graphics.Bitmap texturedPlate = com.xianchuang.StyleKit.texturedPlate(iconPx, i, com.xianchuang.Prefs.iconStyle2(), 0, com.xianchuang.Prefs.pageColor(context, com.xianchuang.Prefs.curTab()) | (-16777216), i2, i3, i4, i5);
        if (texturedPlate != null) {
            canvas.drawBitmap(texturedPlate, 0.0f, 0.0f, (android.graphics.Paint) null);
        } else {
            canvas.drawColor(com.xianchuang.Prefs.pageColor(context, com.xianchuang.Prefs.curTab()) | (-16777216));
        }
        float shapeShortSideFrac = f * 0.78f * shapeShortSideFrac(i, iconPx, i2, i3, i4, i5);
        float f2 = (f - shapeShortSideFrac) / 2.0f;
        float fgCenterY = fgCenterY(i, iconPx) - (shapeShortSideFrac / 2.0f);
        canvas.drawBitmap(bitmap, (android.graphics.Rect) null, new android.graphics.RectF(f2, fgCenterY, f2 + shapeShortSideFrac, shapeShortSideFrac + fgCenterY), new android.graphics.Paint(3));
        canvas.restore();
        android.graphics.Bitmap trimToShape = com.xianchuang.StyleKit.trimToShape(createBitmap, i, i2, i3, i4, i5);
        android.content.res.Resources resources = context.getResources();
        if (trimToShape != null) {
            createBitmap = trimToShape;
        }
        return new android.graphics.drawable.BitmapDrawable(resources, createBitmap);
    }

    private static android.graphics.Bitmap webBitmap(android.content.Context context, int i) {
        return webBitmap(context, i, 0, 0, 0, 0);
    }

    private static android.graphics.Bitmap webBitmap(android.content.Context context, int i, int i2, int i3, int i4, int i5) {
        int iconPx = iconPx(context);
        android.graphics.Bitmap createBitmap = android.graphics.Bitmap.createBitmap(iconPx, iconPx, android.graphics.Bitmap.Config.ARGB_8888);
        android.graphics.Canvas canvas = new android.graphics.Canvas(createBitmap);
        android.graphics.Paint paint = new android.graphics.Paint(1);
        android.graphics.Path path = new android.graphics.Path();
        float f = iconPx;
        com.xianchuang.Glyphs.shapePath(path, f, i, i2, i3, i4, i5);
        canvas.save();
        canvas.clipPath(path);
        android.graphics.Bitmap texturedPlate = com.xianchuang.StyleKit.texturedPlate(iconPx, i, com.xianchuang.Prefs.iconStyle2(), 0, -11890471, i2, i3, i4, i5);
        if (texturedPlate != null) {
            canvas.drawBitmap(texturedPlate, 0.0f, 0.0f, (android.graphics.Paint) null);
        } else {
            paint.setColor(-11890471);
            canvas.drawRect(0.0f, 0.0f, f, f, paint);
        }
        paint.setColor(-722692);
        paint.setStyle(android.graphics.Paint.Style.STROKE);
        paint.setStrokeWidth(0.06f * f);
        float shapeShortSideFrac = f * 0.26f * shapeShortSideFrac(i, iconPx, i2, i3, i4, i5);
        float f2 = f / 2.0f;
        float fgCenterY = fgCenterY(i, iconPx);
        canvas.drawCircle(f2, fgCenterY, shapeShortSideFrac, paint);
        float f3 = 0.42f * shapeShortSideFrac;
        canvas.drawOval(new android.graphics.RectF(f2 - f3, fgCenterY - shapeShortSideFrac, f3 + f2, fgCenterY + shapeShortSideFrac), paint);
        canvas.drawLine(f2 - shapeShortSideFrac, fgCenterY, f2 + shapeShortSideFrac, fgCenterY, paint);
        float f4 = 0.78f * shapeShortSideFrac;
        float f5 = f2 - f4;
        float f6 = shapeShortSideFrac * 0.52f;
        float f7 = fgCenterY - f6;
        float f8 = f2 + f4;
        canvas.drawLine(f5, f7, f8, f7, paint);
        float f9 = fgCenterY + f6;
        canvas.drawLine(f5, f9, f8, f9, paint);
        canvas.restore();
        android.graphics.Bitmap trimToShape = com.xianchuang.StyleKit.trimToShape(createBitmap, i, i2, i3, i4, i5);
        return trimToShape != null ? trimToShape : createBitmap;
    }

    public static java.lang.String firstGlyph(java.lang.String str) {
        if (str == null || str.isEmpty()) {
            return "?";
        }
        return new java.lang.String(java.lang.Character.toChars(str.codePointAt(0)));
    }

    public static java.lang.String pkgOf(com.xianchuang.AppRepo.Item item) {
        if (item == null) {
            return null;
        }
        return item.pkg;
    }

    public static boolean anyPageHas(java.lang.String str) {
        for (int i = 0; i < com.xianchuang.Prefs.pageCount(); i++) {
            for (java.lang.String str2 : com.xianchuang.Prefs.pageItems(i).split("\\n")) {
                if (str2.trim().equals(str)) {
                    return true;
                }
            }
        }
        return false;
    }

    public static int explicitCount(int i) {
        java.lang.String trim = com.xianchuang.Prefs.pageItems(i).trim();
        if (trim.length() == 0) {
            return 0;
        }
        return trim.split("\\n").length;
    }
}
