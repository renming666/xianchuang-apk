package com.xianchuang;

import android.content.Context;
import android.content.Intent;
import android.content.DialogInterface;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

/**
 * + 号弹出面板 (舷窗): 三页签 应用 / 快捷方式 / 网页。
 * - 应用: 全部可启动应用 (隐藏表过滤) 网格, 点选即加入当前页;
 * - 快捷方式: 双路读取 (LauncherApps + 清单静态回退) + 创建协议入口
 *   (系统 "应用程序快捷方式" 选择器, 意图快捷方式全系统可加);
 * - 网页: 名称 + 网址 -> 加入当前页 (点击用浏览器打开, 长按小窗)。
 */
public final class AddPanel extends FrameLayout {

    public interface Host {
        void onAdded(String key);

        void onClose();

        /** 发起某应用的 "创建快捷方式" 入口 (ACTION_CREATE_SHORTCUT 处理者; cls = null 走系统选择器) */
        void onCreateShortcutFrom(String pkg, String cls);
    }

    private final Context ctx;
    private final Host host;
    private final int page;
    private final LinearLayout sheet;
    private final FrameLayout body;
    private final Widgets.TabBar tabs;
    private int tab = 0;
    private int fg;
    private int sub;
    private int accent = 0xFF4A90D9;
    private int dark;
    /** v72: 应用页多选 —— 点行勾选, 底栏一次加入全部选中项 */
    private final java.util.LinkedHashSet<String> selected =
            new java.util.LinkedHashSet<String>();
    private final java.util.HashMap<String, TextView> checks =
            new java.util.HashMap<String, TextView>();
    private final java.util.HashMap<String, View> rows =
            new java.util.HashMap<String, View>();
    private TextView confirmBtn;

    public AddPanel(Context c, Host h, int pageIdx) {
        super(c);
        ctx = c;
        host = h;
        page = pageIdx;
        // 海拔高于主页面板 (面板 6dp): 72% 屏高添加窗口完整显示, 不再被面板裁掉下缘
        setElevation(dp(14));
        resolveTheme();
        setBackgroundColor(0x66000000);
        setClickable(true);
        sheet = new LinearLayout(c);
        sheet.setOrientation(LinearLayout.VERTICAL);
        sheet.setBackgroundColor(dark == 1 ? 0xFF202328 : 0xFFF7F9FB);
        sheet.setPadding(0, dp(6), 0, dp(14));
        sheet.setBackground(Widgets.roundBg(dark == 1 ? 0xFF202328 : 0xFFF7F9FB, 0));
        // 顶栏: 标题 + 关闭
        LinearLayout top = new LinearLayout(c);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = Widgets.text(c, LangKit.f("添加到 {0}",
                Prefs.pageName(page)), 15, fg, true);
        title.setPadding(dp(16), dp(10), 0, dp(6));
        top.addView(title, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView close = Widgets.text(c, "✕", 18, sub, false);
        close.setPadding(dp(10), dp(8), dp(14), dp(6));
        close.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                dismiss();
            }
        });
        top.addView(close, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        sheet.addView(top, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        // 页签 (指针 + 水花)
        tabs = new Widgets.TabBar(c, new String[]{LangKit.t("应用"), LangKit.t("快捷方式"), LangKit.t("网页")}, 0,
                fg, sub, accent);
        tabs.setOnTab(new Widgets.TabBar.OnTab() {
            @Override
            public void onTab(int idx, boolean fromUser) {
                tab = idx;
                buildBody();
            }
        });
        sheet.addView(tabs, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(46)));
        // 底缘圆角条 (v11: 加高到 72% 屏, 侧栏模式点 + 弹出的添加窗口更宽敞)
        // v59: 横屏改竖长窗 —— 旧版 高 72% 屏 x 满宽 = 横宽扁窗 (添加到
        // 文件夹的窗口横躺), 现横屏收成竖长列 (宽 ≈ 58% 短边, 高 ≈ 86%
        // 短边, 竖长比例与竖屏一致), 竖屏仍满宽 x 72% 高
        android.util.DisplayMetrics dm0 = getResources()
                .getDisplayMetrics();
        boolean land0 = dm0.widthPixels > dm0.heightPixels;
        int sheetH = land0
                ? Math.round(dm0.heightPixels * 0.86f)
                : Math.round(dm0.heightPixels * 0.72f);
        int sheetW = land0
                ? Math.max(dp(280), Math.round(dm0.heightPixels * 0.58f))
                : ViewGroup.LayoutParams.MATCH_PARENT;
        FrameLayout.LayoutParams slp = new FrameLayout.LayoutParams(
                sheetW, sheetH,
                Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        addView(sheet, slp);
        body = new FrameLayout(c);
        sheet.addView(body, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        buildBody();
        setOnApplyWindowInsetsListener(null);
        sheet.setClipToOutline(true);
        sheet.setOutlineProvider(new android.view.ViewOutlineProvider() {
            @Override
            public void getOutline(View view, android.graphics.Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(),
                        dpf(22));
            }
        });
    }

    private void resolveTheme() {
        // v74: 弹出面板严格按手机亮/暗 —— sheetTheme 档位 (亮/暗/跟随)
        // 不再参与判定 (与设定面板同口径)
        dark = Palette.isSystemDark(ctx) ? 1 : 0;
        int cardBg = dark == 1 ? 0xFF202328 : 0xFFF7F9FB;
        fg = Palette.invertLuminance(cardBg);
        sub = dark == 1 ? 0xFF9AA3AD : 0xFF7A848E;
    }

    private int dp(float v) {
        return Math.round(v * ctx.getResources().getDisplayMetrics().density);
    }

    /** 本面板落项的目标页序 (创建协议回执用) */
    public int page() {
        return page;
    }

    private float dpf(float v) {
        return v * ctx.getResources().getDisplayMetrics().density;
    }

    public void show() {
        // 无收缩/位移动画: 仅淡入 (与参照底包的闪现一致, 不再有收缩通知栏窗口动画)
        setAlpha(0f);
        animate().alpha(1f).setDuration(120).start();
        sheet.setTranslationY(0f);
    }

    /** 软键盘弹出: 底缘上移 (面板整体抬到键盘之上) */
    public void setImeInset(int px) {
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) sheet.getLayoutParams();
        if (lp != null && lp.bottomMargin != px) {
            lp.bottomMargin = Math.max(0, px);
            sheet.setLayoutParams(lp);
        }
    }

    /** 侧栏模式: 添加窗口贴窄条旁变窄 (不遮挡分页栏; v13) */
    public void setSheetSide(int w, int horizontalGravity, int margin) {
        try {
            FrameLayout.LayoutParams lp =
                    (FrameLayout.LayoutParams) sheet.getLayoutParams();
            if (lp == null) {
                return;
            }
            lp.width = w;
            lp.gravity = Gravity.BOTTOM | horizontalGravity;
            lp.leftMargin = horizontalGravity == Gravity.START ? margin : 0;
            lp.rightMargin = horizontalGravity == Gravity.END ? margin : 0;
            sheet.setLayoutParams(lp);
        } catch (Throwable t) {
            // 不崩
        }
    }

    public void dismiss() {
        animate().alpha(0f).setDuration(140).withEndAction(new Runnable() {
            @Override
            public void run() {
                host.onClose();
            }
        }).start();
    }

    private void buildBody() {
        body.removeAllViews();
        tabs.select(tab, false);
        if (tab == 0) {
            body.addView(buildApps(), new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT));
        } else if (tab == 1) {
            body.addView(buildShortcuts(), new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT));
        } else {
            body.addView(buildWeb(), new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT));
        }
        FontKit.applyTree(body);
    }

    private int rows() {
        return Prefs.matrixRows();
    }

    private int cols() {
        return Prefs.matrixCols();
    }

    // ---------- 应用 ----------

    private View buildApps() {
        final List<AppRepo.App> apps = AppRepo.apps(ctx);
        checks.clear();
        rows.clear();
        LinearLayout col = new LinearLayout(ctx);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(4), dp(2), dp(4), dp(8));
        for (int i = 0; i < apps.size(); i++) {
            col.addView(appRow(apps.get(i)));
        }
        ScrollView sc = new ScrollView(ctx);
        sc.addView(col, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout root = new LinearLayout(ctx);
        root.setOrientation(LinearLayout.VERTICAL);
        root.addView(sc, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        root.addView(appFooter(), new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        return root;
    }

    /** 应用页底栏: 取消 / 添加 (N) —— 多选确认后一次加入全部选中项 */
    private View appFooter() {
        LinearLayout bar = new LinearLayout(ctx);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(12), dp(7), dp(12), dp(7));
        TextView cancel = Widgets.text(ctx, LangKit.t("取消"), 14, sub, false);
        cancel.setPadding(dp(14), dp(7), dp(14), dp(7));
        cancel.setBackground(Widgets.roundBg(
                (sub & 0x00FFFFFF) | 0x14000000, dp(12)));
        cancel.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                dismiss();
            }
        });
        bar.addView(cancel, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        TextView confirm = Widgets.text(ctx, LangKit.t("添加 (0)"), 14, 0xFFFFFFFF, true);
        confirm.setPadding(dp(16), dp(7), dp(16), dp(7));
        confirm.setBackground(Widgets.roundBg(
                (accent & 0x00FFFFFF) | 0x66000000, dp(12)));
        confirm.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                confirmMulti();
            }
        });
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.leftMargin = dp(10);
        bar.addView(confirm, clp);
        confirmBtn = confirm;
        updateConfirm();
        return bar;
    }

    /** 刷新底栏按钮文案/可点态 */
    private void updateConfirm() {
        if (confirmBtn == null) {
            return;
        }
        int n = selected.size();
        confirmBtn.setText(n > 0 ? LangKit.f("添加 ({0})", n)
                : LangKit.t("添加 (0)"));
        confirmBtn.setTextColor(n > 0 ? 0xFFFFFFFF
                : (sub & 0x00FFFFFF) | 0x99000000);
        confirmBtn.setBackground(Widgets.roundBg(n > 0
                ? (accent & 0x00FFFFFF) | 0xFF000000
                : (sub & 0x00FFFFFF) | 0x22000000, dp(12)));
        confirmBtn.setEnabled(n > 0);
    }

    /** 勾选/取消一行 */
    private void toggleApp(String key, String label) {
        if (selected.contains(key)) {
            selected.remove(key);
        } else {
            selected.add(key);
        }
        TextView ck = checks.get(key);
        if (ck != null) {
            boolean on = selected.contains(key);
            ck.setText(on ? "✓" : "○");
            ck.setTextColor(on ? accent : sub);
        }
        View row = rows.get(key);
        if (row != null) {
            row.setBackground(Widgets.roundBg(selected.contains(key)
                    ? (accent & 0x00FFFFFF) | 0x22000000
                    : 0x00000000, dp(10)));
        }
        updateConfirm();
    }

    /** 多选确认: 逐项加入 (去重), 汇总提示后关闭 */
    private void confirmMulti() {
        if (selected.isEmpty()) {
            return;
        }
        int ok = 0;
        int dup = 0;
        String last = null;
        for (String key : new java.util.ArrayList<String>(selected)) {
            try {
                if (AppRepo.addItem(ctx, page, key, rows(), cols())) {
                    ok++;
                    last = key;
                } else {
                    dup++;
                }
            } catch (Throwable t) {
                // 单项失败不中断整批
            }
        }
        String msg = ok > 0 ? LangKit.f("已添加 {0} 个应用", ok)
                + (dup > 0 ? LangKit.f(" ({0} 个已在列表)", dup) : "")
                : LangKit.t("所选应用均已在列表中");
        Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show();
        selected.clear();
        if (last != null) {
            host.onAdded(last);
        }
        dismiss();
    }

    /** 纵向列表行: 图标 + 名称 + 勾选圈 (v72: 单击勾选, 底栏确认多选)
     *  v34: 图标恒定样式 (圆盘无风格无纹路) —— 不随 样式属 改动变动 */
    private View appRow(final AppRepo.App a) {
        final String key = "a:" + a.pkg;
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(12), dp(7), dp(12), dp(7));
        ImageView iv = new ImageView(ctx);
        Drawable ic = AppRepo.shapedForAppPlain(ctx, a);
        if (ic == null) {
            ic = AppRepo.shaped(ctx, a.icon, 0);
        }
        iv.setImageDrawable(ic);
        row.addView(iv, new LinearLayout.LayoutParams(dp(40), dp(40)));
        TextView tv = Widgets.text(ctx, a.label, 14, fg, false);
        tv.setSingleLine(true);
        tv.setPadding(dp(12), 0, dp(6), 0);
        row.addView(tv, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView check = Widgets.text(ctx,
                selected.contains(key) ? "✓" : "○", 16,
                selected.contains(key) ? accent : sub, false);
        check.setPadding(dp(6), 0, dp(2), 0);
        row.addView(check, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        checks.put(key, check);
        rows.put(key, row);
        row.setBackground(Widgets.roundBg(selected.contains(key)
                ? (accent & 0x00FFFFFF) | 0x22000000
                : 0x00000000, dp(10)));
        row.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                toggleApp(key, a.label);
            }
        });
        return row;
    }

    // ---------- 快捷方式 (双路读取 + 创建协议入口) ----------

    private View buildShortcuts() {
        LinearLayout col = new LinearLayout(ctx);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(4), dp(2), dp(4), dp(8));
        // 新建快捷方式 (自定义应用活动 / 意图 URI / 网页地址)
        col.addView(refRow(null, LangKit.t("新建快捷方式"), new OnClickListener() {
            @Override
            public void onClick(View v) {
                showNewShortcut();
            }
        }));
        // 一、可创建快捷方式的应用 (ACTION_CREATE_SHORTCUT 处理者)
        final List<android.content.pm.ResolveInfo> ris = new ArrayList<android.content.pm.ResolveInfo>();
        try {
            android.content.pm.PackageManager pm = ctx.getPackageManager();
            List<android.content.pm.ResolveInfo> q = pm.queryIntentActivities(
                    new Intent("android.intent.action.CREATE_SHORTCUT"), 0);
            if (q != null) {
                for (android.content.pm.ResolveInfo r : q) {
                    if (r != null && r.activityInfo != null
                            && r.activityInfo.packageName != null
                            && !"com.xianchuang".equals(r.activityInfo.packageName)) {
                        ris.add(r);
                    }
                }
            }
        } catch (Throwable t) {
            // 保底空表
        }
        for (int i = 0; i < ris.size(); i++) {
            final android.content.pm.ResolveInfo r = ris.get(i);
            String lb;
            try {
                lb = String.valueOf(r.loadLabel(ctx.getPackageManager()));
            } catch (Throwable t) {
                lb = r.activityInfo.packageName;
            }
            final String label = lb;
            col.addView(refRow(r.loadIcon(ctx.getPackageManager()), label,
                    new OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            host.onCreateShortcutFrom(r.activityInfo.packageName,
                                    r.activityInfo.name);
                        }
                    }));
        }
        if (ris.isEmpty()) {
            col.addView(refRow(null, LangKit.t("系统选择器创建快捷方式"), new OnClickListener() {
                @Override
                public void onClick(View v) {
                    host.onCreateShortcutFrom(null, null);
                }
            }));
        }
        // 二、应用快捷方式 (静态清单解析 + LauncherApps; 后者需默认桌面)
        final List<AppRepo.ShortRef> list = AppRepo.shortRefs(ctx);
        for (int i = 0; i < list.size(); i++) {
            final AppRepo.ShortRef ref = list.get(i);
            col.addView(refRow(AppRepo.shortcutRefIcon(ctx, ref), ref.label,
                    new OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            add("s:" + ref.pkg + "/" + ref.sid, ref.label);
                        }
                    }));
        }
        ScrollView sc = new ScrollView(ctx);
        sc.addView(col, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        return sc;
    }

    /** 纵向列表行 (图标可空; v34: 图标恒定样式, 不随 样式属 变动) */
    private View refRow(android.graphics.drawable.Drawable icon, String label,
                        OnClickListener onClick) {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(12), dp(7), dp(12), dp(7));
        ImageView iv = new ImageView(ctx);
        if (icon != null) {
            Drawable ic = AppRepo.shapedPlain(ctx, icon);
            if (ic == null) {
                ic = AppRepo.shaped(ctx, icon, 0);
            }
            iv.setImageDrawable(ic);
        }
        row.addView(iv, new LinearLayout.LayoutParams(dp(40), dp(40)));
        TextView tv = Widgets.text(ctx, label, 14, fg, false);
        tv.setSingleLine(true);
        tv.setPadding(dp(12), 0, 0, 0);
        row.addView(tv, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        row.setOnClickListener(onClick);
        return row;
    }

    // ---------- 网页 ----------

    private View buildWeb() {
        LinearLayout col = new LinearLayout(ctx);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(18), dp(14), dp(18), dp(10));
        TextView hint = Widgets.text(ctx, LangKit.t("输入网址, 加入当前页; 单击用浏览器打开, 长按小窗"),
                12, sub, false);
        col.addView(hint, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        final EditText url = new EditText(ctx);
        url.setSingleLine(true);
        url.setHint(LangKit.t("网址 (如: https://www.bilibili.com)"));
        url.setInputType(android.text.InputType.TYPE_TEXT_VARIATION_URI);
        url.setTextColor(fg);
        url.setHintTextColor(sub);
        url.setText("https://");
        url.setSelection(url.getText().length());
        LinearLayout.LayoutParams ulp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        ulp.topMargin = dp(10);
        col.addView(url, ulp);
        Button add = new Button(ctx);
        add.setText(LangKit.t("添加到本页"));
        add.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                String u = url.getText().toString().trim();
                if (u.length() == 0) {
                    Toast.makeText(ctx, LangKit.t("请输入网址"), Toast.LENGTH_SHORT).show();
                    return;
                }
                if (!u.startsWith("http://") && !u.startsWith("https://")) {
                    u = "https://" + u;
                }
                // v62: 精简网址 (剥追踪参数/尾斜杠)
                u = AppRepo.stripTracking(u);
                // v72: 网页窗口不再要求填名称 —— 名称恒取域名
                String n = AppRepo.defaultWebName(u);
                add("w:" + n.replace('|', '/') + "|" + u, n);
            }
        });
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        alp.topMargin = dp(12);
        alp.gravity = Gravity.END;
        col.addView(add, alp);
        ScrollView sc = new ScrollView(ctx);
        sc.addView(col, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        return sc;
    }

    /** 新建快捷方式: 名称 + 活动 (包名/类名、Intent URI 或 http 网址) */
    private void showNewShortcut() {
        LinearLayout root = new LinearLayout(ctx);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(18), dp(10), dp(18), dp(4));
        final EditText name = new EditText(ctx);
        name.setSingleLine(true);
        name.setHint(LangKit.t("名称 (如: 设置)"));
        name.setTextColor(fg);
        name.setHintTextColor(sub);
        root.addView(name, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        final EditText act = new EditText(ctx);
        act.setSingleLine(true);
        act.setHint(LangKit.t("包名/类名 或 #Intent;...;end 或 https://…"));
        act.setInputType(android.text.InputType.TYPE_CLASS_TEXT
                | android.text.InputType.TYPE_TEXT_VARIATION_URI);
        act.setTextColor(fg);
        act.setHintTextColor(sub);
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        alp.topMargin = dp(8);
        root.addView(act, alp);
        TextView tip = Widgets.text(ctx, LangKit.t("示例: com.android.settings/.Settings\n")
                + LangKit.t("或 https://example.com"), 11, sub, false);
        tip.setPadding(0, dp(6), 0, 0);
        root.addView(tip, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        android.app.AlertDialog scDlg = new android.app.AlertDialog.Builder(ctx,
                android.R.style.Theme_DeviceDefault_Dialog_NoActionBar)
                .setTitle(LangKit.t("新建快捷方式"))
                .setView(root)
                .setPositiveButton(LangKit.t("添加"), new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int w) {
                        String n = name.getText().toString().trim();
                        String a = act.getText().toString().trim();
                        if (a.length() == 0) {
                            Toast.makeText(ctx, LangKit.t("请输入活动地址"), Toast.LENGTH_SHORT).show();
                            return;
                        }
                        if (n.length() == 0) {
                            n = LangKit.t("快捷方式");
                        }
                        n = n.replace('|', '/').replace('\n', ' ');
                        String key;
                        if (a.startsWith("http://") || a.startsWith("https://")) {
                            // v62: 网址快捷方式同剥追踪参数/尾斜杠
                            key = "w:" + n + "|"
                                    + AppRepo.stripTracking(a);
                        } else if (a.startsWith("#Intent;")) {
                            key = "i:" + n + "|" + a;
                        } else if (a.contains("/")) {
                            key = "i:" + n + "|#Intent;action=android.intent.action.MAIN;"
                                    + "component=" + a + ";end";
                        } else {
                            key = "i:" + n + "|#Intent;action=android.intent.action.MAIN;"
                                    + "package=" + a + ";end";
                        }
                        add(key, n);
                    }
                })
                .setNegativeButton(LangKit.t("取消"), null)
                .create();
        scDlg.show();
        // v74: 弹窗严格按系统亮暗 + 全局字体
        Palette.applyDialogSurface(scDlg);
    }

    private View message(String s) {
        TextView tv = Widgets.text(ctx, s, 13, sub, false);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(dp(20), dp(30), dp(20), dp(30));
        return tv;
    }

    /** 加入当前页 (去重) 并关闭, 回调项键供网格高亮定位; 全程容错 (失败可见) */
    private void add(String key, String label) {
        try {
            boolean ok = AppRepo.addItem(ctx, page, key, rows(), cols());
            Toast.makeText(ctx, ok ? LangKit.f("已添加 {0}", label)
                    : LangKit.f("已在列表中: {0}", label),
                    Toast.LENGTH_SHORT).show();
            host.onAdded(key);
            dismiss();
            // v39: 网址项后台识别网站描述 + 图标 (名称保留用户所取)
            if (ok && key.startsWith("w:")) {
                int bar = key.indexOf('|');
                if (bar > 2) {
                    final String u = key.substring(bar + 1);
                    AppRepo.fetchWebIdentityAsync(ctx, key, u, new Runnable() {
                        @Override
                        public void run() {
                            try {
                                ((PanelActivity) ctx).refreshGrid();
                            } catch (Throwable t) {
                                // 不崩
                            }
                        }
                    });
                }
            }
        } catch (Throwable t) {
            Toast.makeText(ctx, LangKit.f("添加失败: {0}", t),
                    Toast.LENGTH_SHORT).show();
        }
    }
}
