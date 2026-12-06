package com.xianchuang;

import android.app.Activity;
import android.content.Intent;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.HashSet;

/**
 * 文本选择菜单 "舷窗—识别" (v44 由单入口 "舷窗" 改名; 透明浮层)。
 * 按选中文本自行判断:
 * - 纯链接 (或可打开的网址) -> 交主面板导入当前分页 (弹面板 + "已导入" Toast +
 *   后台补抓网站描述);
 * - 有文字语义 (或链接之外还有文字) -> 链接先导入, 再把文本交给 AI (繁项 ›
 *   AI 接口 的 OpenAI 兼容接口) 语义分析 —— 泛词先按语义链展开 (如 「图片」→
 *   图源/相册/壁纸, 「棋」→ 围棋/象棋), 模型可回 最多 3 项:
 *   唯一命中 = 直接打开; 多候选 = 弹窗列出 图标+名称 由用户点选;
 * - AI 未配置 / 失败 / 无命中 -> 本地语义链兑底 (仍无 -> Toast 提示)。
 * 全程透明, 居中小提示条, 20 秒超时自动退出, 点浮层外/返回键可取消。
 */
public class AiOpenActivity extends Activity {

    private final Handler h = new Handler(Looper.getMainLooper());
    private volatile boolean finished;
    private TextView status;
    private LinearLayout box;
    private String lastUrl;
    private final Runnable timeout = new Runnable() {
        @Override
        public void run() {
            toast("AI 响应超时");
            finishQuietly();
        }
    };

    private int dp(float v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        try {
            overridePendingTransition(0, 0);
        } catch (Throwable t) {
            // 旧系统忽略
        }
        Prefs.init(this);
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(0x00000000);
        box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER);
        box.setPadding(dp(18), dp(12), dp(18), dp(12));
        GradientDrawable g = new GradientDrawable();
        g.setColor(0xE61E252C);
        g.setCornerRadius(dp(16));
        box.setBackground(g);
        TextView title = Widgets.text(this, "舷窗 AI", 13, 0xFFFFFFFF, true);
        title.setGravity(Gravity.CENTER);
        title.setTypeface(FontKit.current(this));
        status = Widgets.text(this, "正在分析文本…", 12, 0xFFC9D2DB, false);
        status.setGravity(Gravity.CENTER);
        status.setPadding(0, dp(4), 0, 0);
        status.setTypeface(FontKit.current(this));
        box.addView(title);
        box.addView(status);
        root.addView(box, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        root.setClickable(true);
        root.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                toast("已取消");
                finishQuietly();
            }
        });
        setContentView(root);
        Intent in = getIntent();
        CharSequence cs = in == null ? null
                : in.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT);
        String action = in == null ? "" : String.valueOf(in.getAction());
        final String text = cs == null ? "" : cs.toString().trim();
        if (text.length() == 0 || !Intent.ACTION_PROCESS_TEXT.equals(action)) {
            finishQuietly();
            return;
        }
        h.postDelayed(timeout, 20000);
        final String url = AiKit.extractUrl(text);
        lastUrl = url;
        // v42: 纯链接 = 只导入 (交由主面板完成: 弹面板 + "已导入" Toast +
        // 后台补抓描述, 与旧 "导入网址" 入口完全同链路); 含文字语义 = 先导入
        // 链接 (若有) 再交给 AI 语义分析选应用
        String rest = text;
        if (url != null) {
            rest = text.replace(url, " ").trim();
        }
        boolean hasWords = rest.length() > 1 && !AiKit.looksLikeUrl(rest)
                && !rest.startsWith("http");
        if (url != null && !hasWords) {
            try {
                Intent pi = new Intent(this, PanelActivity.class);
                pi.setAction(Intent.ACTION_PROCESS_TEXT);
                pi.putExtra(Intent.EXTRA_PROCESS_TEXT, text);
                pi.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(pi);
            } catch (Throwable t) {
                toast("导入失败");
            }
            finishQuietly();
            return;
        }
        // ① 导入网址 (文本含链接且有其他文字时, 先导入再分析)
        if (url != null) {
            try {
                String name = AppRepo.defaultWebName(url);
                String key = "w:" + name.replace('|', '/') + "|" + url;
                if (!AppRepo.anyPageHas(key)) {
                    AppRepo.addItem(this, Prefs.curTab(), key,
                            Prefs.matrixRows(), Prefs.matrixCols());
                    AppRepo.invalidate();
                    // 后台补抓网站描述 (下次打开面板即见)
                    AppRepo.fetchWebIdentityAsync(getApplicationContext(), key, url, null);
                }
            } catch (Throwable t) {
                // 导入失败不阻断 AI 选择
            }
        }
        // ② 语义分析: 选中文本 -> 最相关的 应用/快捷方式/书签 -> 打开
        // v44: AI 未配置也可走本地语义链 (泛词展开) 识别; 无命中才提示去配置
        final ArrayList<AppRepo.Item> cands = candidates();
        if (cands.isEmpty()) {
            fail("舷窗列表里还没有可打开的应用", url);
            return;
        }
        if (!AiKit.configured()) {
            int[] local = AiKit.pickAppsLocal(text, cands, 3);
            if (local.length == 0) {
                fail("请先在 舷窗 › 设定 › 繁项 › AI 接口 填写地址与模型", url);
            } else if (local.length == 1) {
                openPicked(local[0], cands);
            } else {
                showChoices(cands, local);
            }
            return;
        }
        status.setText("AI 正在分析并选择应用…");
        AiKit.pickApps(this, text, cands, new AiKit.PickAppsCallback() {
            @Override
            public void onPick(final int[] idxs) {
                if (finished) {
                    return;                        // 已超时/用户取消: 不再打开
                }
                // v44: 模型无命中 -> 本地语义链兑底 (泛词展开)
                int[] use = idxs != null ? idxs : new int[0];
                if (use.length == 0) {
                    use = AiKit.pickAppsLocal(text, cands, 3);
                }
                if (use.length == 0) {
                    if (lastUrl != null) {
                        openUrl(lastUrl);
                        toast("AI 未匹配到应用, 已打开链接");
                    } else {
                        toast("AI 未匹配到合适的应用");
                    }
                    finishQuietly();
                } else if (use.length == 1) {
                    openPicked(use[0], cands);
                } else {
                    showChoices(cands, use);
                }
            }

            @Override
            public void onFail(String msg) {
                if (finished) {
                    return;
                }
                // v44: AI 失败 -> 本地语义链兑底 (无网/未配也能 识别)
                int[] local = AiKit.pickAppsLocal(text, cands, 3);
                if (local.length == 0) {
                    fail("AI 分析失败: " + msg, lastUrl);
                } else if (local.length == 1) {
                    openPicked(local[0], cands);
                } else {
                    showChoices(cands, local);
                }
            }
        });
    }

    /** 唯一命中: 直接打开 + 提示 + 退出 */
    private void openPicked(int idx, ArrayList<AppRepo.Item> cands) {
        if (idx >= 0 && idx < cands.size()) {
            AppRepo.Item it = cands.get(idx);
            AppRepo.launchItem(this, it);
            toast("已打开: " + (it.label != null && it.label.length() > 0
                    ? it.label : "项"));
        } else if (lastUrl != null) {
            openUrl(lastUrl);
            toast("AI 未匹配到应用, 已打开链接");
        } else {
            toast("AI 未匹配到合适的应用");
        }
        finishQuietly();
    }

    /**
     * v44 多候选弹窗 (仍在本浮层内): 列出 识别到的相关 应用/快捷方式/书签
     * (图标 + 名称), 点按即打开 —— 例: 文本 「棋」 -> 弹出 「围棋」「象棋」。
     */
    private void showChoices(final ArrayList<AppRepo.Item> cands, int[] idxs) {
        status.setText("识别到多个相关项, 点按打开");
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        int shown = 0;
        for (final int idx : idxs) {
            if (idx < 0 || idx >= cands.size() || cands.get(idx) == null) {
                continue;
            }
            final AppRepo.Item it = cands.get(idx);
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setClickable(true);
            GradientDrawable rg = new GradientDrawable();
            rg.setColor(0x22FFFFFF);
            rg.setCornerRadius(dp(10));
            row.setBackground(rg);
            row.setPadding(dp(10), dp(8), dp(14), dp(8));
            ImageView iv = new ImageView(this);
            try {
                Drawable d = AppRepo.iconFor(this, it, Prefs.iconStyle());
                if (d != null) {
                    iv.setImageDrawable(d);
                }
            } catch (Throwable t) {
                // 无图标留白
            }
            iv.setLayoutParams(new LinearLayout.LayoutParams(dp(26), dp(26)));
            row.addView(iv);
            TextView tv = Widgets.text(this,
                    it.label != null && it.label.length() > 0 ? it.label : "未命名项",
                    13, 0xFFFFFFFF, false);
            tv.setPadding(dp(9), 0, 0, 0);
            tv.setSingleLine(true);
            tv.setEllipsize(android.text.TextUtils.TruncateAt.END);
            tv.setMaxWidth(dp(170));
            row.addView(tv);
            TextView kind = Widgets.text(this, kindName(it), 10, 0xFF93A3B2, false);
            kind.setPadding(dp(6), 0, 0, 0);
            row.addView(kind);
            row.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    AppRepo.launchItem(AiOpenActivity.this, it);
                    toast("已打开: " + (it.label != null && it.label.length() > 0
                            ? it.label : "项"));
                    finishQuietly();
                }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.topMargin = dp(6);
            list.addView(row, lp);
            shown++;
        }
        if (shown == 0) {
            toast("AI 未匹配到合适的应用");
            finishQuietly();
            return;
        }
        box.setMinimumWidth(dp(210));
        box.addView(list, 1);                       // 插在 标题 与 状态 之间
        box.setOnClickListener(null);               // 弹层内点击不再整体取消
        box.setClickable(true);
    }

    /** 项类型小标签 (书签/快捷方式/应用) */
    private static String kindName(AppRepo.Item it) {
        if (it.kind == AppRepo.KIND_WEB) {
            return "书签";
        }
        if (it.kind == AppRepo.KIND_SHORTCUT || it.kind == AppRepo.KIND_INTENT) {
            return "快捷";
        }
        return "应用";
    }

    /** 舷窗各页项 (应用/快捷方式/书签; 按键去重; 上限 160 项) */
    private ArrayList<AppRepo.Item> candidates() {
        ArrayList<AppRepo.Item> out = new ArrayList<AppRepo.Item>();
        HashSet<String> seen = new HashSet<String>();
        int rows = Prefs.matrixRows();
        int cols = Prefs.matrixCols();
        for (int p = 0; p < Prefs.pageCount() && out.size() < 160; p++) {
            try {
                for (AppRepo.Item it : AppRepo.pageItems(this, p, rows, cols)) {
                    if (it == null || it.key == null || !seen.add(it.key)) {
                        continue;
                    }
                    out.add(it);
                    if (out.size() >= 160) {
                        break;
                    }
                }
            } catch (Throwable t) {
                // 单页失败不影响其余
            }
        }
        return out;
    }

    /** 失败兜底: 提示 + (有网址) 系统打开链接 + 退出 */
    private void fail(String msg, String url) {
        toast(msg);
        if (url != null) {
            openUrl(url);
        }
        finishQuietly();
    }

    private void openUrl(String url) {
        try {
            Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
        } catch (Throwable t) {
            toast("无法打开链接");
        }
    }

    private void toast(String s) {
        try {
            Toast.makeText(getApplicationContext(), s, Toast.LENGTH_SHORT).show();
        } catch (Throwable t) {
            // 不崩
        }
    }

    private void finishQuietly() {
        if (finished) {
            return;
        }
        finished = true;
        h.removeCallbacks(timeout);
        try {
            overridePendingTransition(0, 0);
        } catch (Throwable t) {
            // 旧系统忽略
        }
        finish();
    }

    @Override
    public void onBackPressed() {
        toast("已取消");
        finishQuietly();
    }

    @Override
    protected void onDestroy() {
        h.removeCallbacks(timeout);
        super.onDestroy();
    }
}
