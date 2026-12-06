package com.xianchuang;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.DialogInterface;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.Charset;
import java.util.HashMap;

/**
 * 设定面板 (舷窗 v11, 三页签):
 * - 页签 布局 | 美化 | 繁项: 滑动指针切换 (无水花); 属名水平居中 (两侧对称虚线, v6 版式);
 * - 布局: 比例 (图/名/分 三滑杆) / 方位 (主页 居下·居左·居右, 名称 居下·居左·居右;
 *   蓝块 = 图标位, 虚线 = 名称) / 行列 (行/列/页 三数字芯片, 点按弹横向数字框 1..9);
 * - 美化: 样式 (风格 10 式 + 形状 18 式 + 纹路 11 式+无 + 点缀 二十八宿) /
 *   明度 (主页 = 面板不透明度, 分页 = 签透明度) / 主题 (分页 作用域栏:
 *   全局 = 渐变/纯色全分页生效 + 页1..页N 单独主题 [随行列属页数], 色域
 *   渐变·纯色 预览芯片, 底色 壁纸取色·自设色 [仅渐变], 底图 七曜+自设图片
 *   [纯色·面板] / 九州+自设图片 [纯色·轮盘], 分野 滑杆 [仅渐变]; 页作用域
 *   下另设 改名/页色 —— 自主页面板分页栏弹窗迁入);
 * - 选中选项框 = 参照抹痕 1:1 (浅色淡蓝云团 / 深色深蓝云团 + 粗蓝外环);
 * - 繁项: 引擎 / 字体 / AI 接口 (v41: OpenAI 兼容 地址/密钥/模型) / 备份 (文件);
 *   v41: 剪贴板导入导出移除;
 * - 芯片行横向滚动位置在重建后保持 (选取点缀不再回弹到最左)。
 */
public final class SettingsSheet extends FrameLayout {

    public interface Host {
        void onSheetClosed();

        void onPanelModelChanged();

        void onPanelStructureChanged();

        void requestPickFont();

        void requestPickFontFor(String pkg);

        void toast(String s);

        /** API < 29: 请求写存储权限 (备份到 Download) */
        void requestStorage();

        /** 备份到用户选择的文件 (SAF; 含图标) */
        void requestBackup();

        /** 从用户选择的文件恢复 (SAF; 含图标) */
        void requestRestore();

        /** 引擎轮盘: 点黑块 1 添加快捷方式 */
        void requestAddShortcut();

        void requestPickImageFor(int page);

        /** 导入旧启动器备份 (gzip XML 档; v28, 只取 应用/快捷方式+名+图+页色) */
        void requestImportLegacy();
    }

    private final Host host;
    private final Context ctx;
    private final LinearLayout content;
    private final Widgets.TabBar tabBar;
    private final ScrollView scroller;
    private int tab = 1;
    /** 引擎属页签 (0=面板 1=轮盘) */
    private int engineTab = 0;
    private int dark;
    private int fg;
    private int sub;
    private int accent = 0xFF4A90D9;
    private int cardBg;
    private int wallTint;
    private int sysColor;
    private int pageColor;
    private int rightColor;
    /** 各页签滚动位置 (切换/重建后保持) */
    private final int[] tabScroll = new int[3];
    /** 芯片行横向滚动位置 (标签 -> x) */
    private final HashMap<String, Integer> chipScroll = new HashMap<String, Integer>();

    public SettingsSheet(Context c, Host h) {
        super(c);
        ctx = c;
        host = h;
        tabInset = dp(56);
        // v43/v45: 滑动时标签栏沉浸 —— 内容区伸入页签区, 停止后页签回到
        // 设定面板左侧栏 (竖排三页签 + 圆角线框)
        scroller = new ScrollView(c) {
            @Override
            protected void onScrollChanged(int x, int l, int ox, int ol) {
                super.onScrollChanged(x, l, ox, ol);
                immersiveTick();
            }
        };
        scroller.setVerticalScrollBarEnabled(false);
        content = new LinearLayout(c);
        content.setOrientation(LinearLayout.VERTICAL);
        // 左内边距含页签栏宽 (页签悬浮于滚动区左侧; 沉浸时内容补住空档)
        content.setPadding(tabInset + dp(4), dp(4), dp(4), dp(16));
        scroller.addView(content, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        tabBar = new Widgets.TabBar(c, new String[]{"布局", "美化", "繁项"}, 1,
                fg, sub, accent, true);
        tabBar.setOnTab(new Widgets.TabBar.OnTab() {
            @Override
            public void onTab(int idx, boolean fromUser) {
                // 切页签: 记住当前页滚动位置, 新页从其记忆位置继续 (无水花, 指针滑动)
                tabScroll[Math.max(0, Math.min(2, tab))] = scroller.getScrollY();
                tab = idx;
                rebuild();
                // v20: 切页签后同步刷新主面板; v30: 延后一拍 (新页布局就位
                // 后再重建网格, 应用列表图标恒在, 不再随切页签消失)
                // v43: 切页签先清图标渲染缓存 (全量重绘, 修 "切到 繁项页
                // 图标消失"), 并在布局就位后二次刷新兜底
                AppRepo.invalidateIcons();
                content.post(new Runnable() {
                    @Override
                    public void run() {
                        try {
                            host.onPanelModelChanged();
                        } catch (Throwable t) {
                            // 不崩
                        }
                    }
                });
                content.postDelayed(new Runnable() {
                    @Override
                    public void run() {
                        try {
                            host.onPanelModelChanged();
                        } catch (Throwable t) {
                            // 不崩
                        }
                    }
                }, 160);
            }
        });
        // v45: 根布局 FrameLayout —— 滚动区满幅, 页签悬浮于左侧栏
        // (竖排三页签 + 圆角线框; 沉浸 = 页签左滑出 + 内容左内边距归零)
        FrameLayout root = new FrameLayout(c);
        root.addView(scroller, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        root.addView(tabBar, new FrameLayout.LayoutParams(
                tabInset, ViewGroup.LayoutParams.MATCH_PARENT,
                Gravity.LEFT | Gravity.TOP));
        addView(root, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        // 海拔高于主页面板 (面板 6dp): 设定面板恒在面板上层, 不被裁切
        setElevation(dp(10));
    }

    // ---------------- 页签栏沉浸 (v43) ----------------

    /** 页签栏宽 (滚动区左内边距; 沉浸时归零让内容补入) */
    private int tabInset;
    /** 沉浸态: 真 = 页签已滑出, 内容占满 */
    private boolean immersive;
    /** 重建/收起过程抑制沉浸 (恢复滚动位置触发的 scroll 不算滑动) */
    private boolean imSuppress;
    private android.animation.ValueAnimator imAnim;
    private final android.os.Handler imHandler = new android.os.Handler(
            android.os.Looper.getMainLooper());
    /** 滑动停止判定: 最后一次滚动变化后 420ms 无新事件 = 停 */
    private final Runnable imSettle = new Runnable() {
        @Override
        public void run() {
            setImmersive(false);
        }
    };

    /** v46: 设定面板页签栏常驻左侧栏 —— 滑动不再沉浸/隐藏 */
    private void immersiveTick() {
        // v46: 按反馈取消滑动隐藏 (页签栏常驻; 切页签不再显示指针)
    }

    /** v46: 保留空实现 (旧沉浸链路退役, 页签栏恒在左侧) */
    private void setImmersive(boolean on) {
        // v46: 页签栏常驻, 不滑出不滑入
    }

    /** 立即复位页签 (切页签重建 / 面板收起 / 分离时) */
    private void resetImmersive() {
        imHandler.removeCallbacks(imSettle);
        if (imAnim != null) {
            imAnim.cancel();
            imAnim = null;
        }
        immersive = false;
        imSuppress = false;
        content.setPadding(tabInset + dp(4), dp(4), dp(4), dp(16));
        tabBar.setTranslationX(0f);
        tabBar.setAlpha(1f);
    }

    private int dp(float v) {
        return Math.round(v * ctx.getResources().getDisplayMetrics().density);
    }

    private void resolveTheme() {
        // 面板主题属已移除: 恒跟随系统亮暗
        boolean isDark = Palette.isSystemDark(ctx);
        dark = isDark ? 1 : 0;
        cardBg = isDark ? 0xFF1F2227 : 0xFFFCFDFE;
        // 属名 / 行名: 浅色面板 = 黑色, 深色面板 = 浅字 (不用蓝)
        fg = isDark ? 0xFFE6E9EE : 0xFF111111;
        sub = isDark ? 0xFF9AA3AD : 0xFF7A848E;
        accent = isDark ? 0xFF8AB8E8 : 0xFF3F86D6;
        // v31 作用域预览: 页作用域下 芯片/预览 按该页取色 (页色/右区色)
        int dispPage = scopePage() >= 0 ? scopePage() : Prefs.curTab();
        pageColor = Prefs.pageColor(ctx, dispPage);
        rightColor = PanelRoot.rightColorOf(ctx, pageColor, dispPage);
        wallTint = rightColor;
        sysColor = Palette.systemSurface(ctx);
        if (tabBar != null) {
            tabBar.setColors(fg, sub, accent);
            // v45: 页签悬浮于滚动区左侧 (沉浸链路) —— 圆角面板底,
            // 与外围线框同心; 滚动时内容不从页签下透出
            try {
                tabBar.setBackground(Widgets.roundBg(cardBg, dp(16)));
            } catch (Throwable t) {
                // 不崩
            }
        }
    }

    public void open(int availH) {
        resolveTheme();
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) getLayoutParams();
        lp.height = Math.max(dp(160), availH);
        lp.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        setLayoutParams(lp);
        tabScroll[0] = 0;
        tabScroll[1] = 0;
        tabScroll[2] = 0;
        rebuild();
        setVisibility(VISIBLE);
        setAlpha(0f);
        animate().alpha(1f).setDuration(140).start();
    }

    public void close() {
        resetImmersive();
        animate().alpha(0f).setDuration(110).withEndAction(new Runnable() {
            @Override
            public void run() {
                setVisibility(GONE);
            }
        }).start();
        host.onSheetClosed();
    }

    public boolean isOpen() {
        return getVisibility() == VISIBLE;
    }

    @Override
    protected void onDetachedFromWindow() {
        // v43: 分离时清沉浸回调 (页签复位, 不留悬挂动画)
        try {
            resetImmersive();
        } catch (Throwable t) {
            // 不崩
        }
        super.onDetachedFromWindow();
    }

    public void refresh() {
        rebuild();
    }

    /** 仅改高度 (输入中 / 键盘收起 时重算几何, 不重建内容) */
    public void resize(int h) {
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) getLayoutParams();
        if (lp != null && lp.height != h) {
            lp.height = Math.max(dp(160), h);
            setLayoutParams(lp);
        }
    }

    /** 宿主设定页签宽度 (侧栏模式: 面板拉窄, 置于窄条旁) */
    public void setSheetWidth(int w, int gravity, int leftMargin, int rightMargin) {
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) getLayoutParams();
        if (lp == null) {
            return;
        }
        lp.width = w;
        lp.gravity = Gravity.TOP | gravity;
        lp.leftMargin = leftMargin;
        lp.rightMargin = rightMargin;
        setLayoutParams(lp);
    }

    // ================= 内容构建 =================

    private void rebuild() {
        // v43: 切页签/刷新先复位页签 (沉浸态不跨重建); 恢复滚动位置触发的
        // scroll 变化不触发沉浸 (短窗抑制, 布局就位后解除)
        resetImmersive();
        imSuppress = true;
        resolveTheme();
        setBackground(Widgets.roundBg(cardBg, 0));
        tabBar.select(tab, false);
        final int keepY = tabScroll[tab];
        content.removeAllViews();
        if (tab == 0) {
            buildLayoutPage();
        } else if (tab == 1) {
            buildBeautyPage();
        } else {
            buildMiscPage();
        }
        FontKit.applyTree(this);
        if (keepY > 0) {
            content.post(new Runnable() {
                @Override
                public void run() {
                    scroller.scrollTo(0, keepY);
                }
            });
        }
        content.postDelayed(new Runnable() {
            @Override
            public void run() {
                imSuppress = false;
            }
        }, 80);
    }

    // ---------- 布局页: 比例 / 方位 / 行列 (v6 属名版式) ----------

    private void buildLayoutPage() {
        boolean wheel = Prefs.engineMode() == 1;
        // 比例: 面板引擎 = 图/名/分 三滑杆; 轮盘引擎 (v27) = 图标滑杆 +
        // 内圈/外圈/分页 三杆 —— v26 独立「轮盘属」整段并入比例属
        LinearLayout ratioBody = new LinearLayout(ctx);
        ratioBody.setOrientation(LinearLayout.VERTICAL);
        ratioBody.addView(sliderRow("图标", Prefs.ratioIcon(), 0, 100,
                new Widgets.DualTrackSlider.OnProgress() {
                    @Override
                    public void onProgress(float v, boolean u) {
                        Prefs.ratioIcon(pct(v));
                        host.onPanelStructureChanged();
                    }
                }), rowLp());
        // v29: 前景占比 (双引擎共用) —— 前景图形在底板中的占比
        // (快捷方式前景 / 自设前景 / 轮盘同一合成自动同步);
        // v40: 范围 30..100 —— 前景恒不放大 (调前景图标不再变大)
        ratioBody.addView(sliderRow("前景", Prefs.fgRatio(), 30, 100,
                new Widgets.DualTrackSlider.OnProgress() {
                    @Override
                    public void onProgress(float v, boolean u) {
                        Prefs.fgRatio(pctR(v, 30, 100));
                        host.onPanelModelChanged();
                    }
                }), rowLp());
        if (!wheel) {
            ratioBody.addView(sliderRow("名称", Prefs.ratioName(), 0, 100,
                    new Widgets.DualTrackSlider.OnProgress() {
                        @Override
                        public void onProgress(float v, boolean u) {
                            Prefs.ratioName(pct(v));
                            host.onPanelStructureChanged();
                        }
                    }), rowLp());
            ratioBody.addView(sliderRow("分页", Prefs.ratioPage(), 0, 100,
                    new Widgets.DualTrackSlider.OnProgress() {
                        @Override
                        public void onProgress(float v, boolean u) {
                            Prefs.ratioPage(pct(v));
                            host.onPanelStructureChanged();
                        }
                    }), rowLp());
        } else {
            // v27: 内圈/外圈 两滑杆 (原轮盘属两栏)
            // v34: 分页 (刻环远近) 滑杆按反馈移除 (刻环用固定值 90)
            // v37: 刻尺滑杆按反馈整体移除 (v35/v36 的 视角远近 实验废止)
            ratioBody.addView(sliderRow("内圈", Prefs.wheelInnerPct(), 30, 85,
                    new Widgets.DualTrackSlider.OnProgress() {
                        @Override
                        public void onProgress(float v, boolean u) {
                            Prefs.wheelInnerPct(pctR(v, 30, 85));
                            host.onPanelModelChanged();
                        }
                    }), rowLp());
            ratioBody.addView(sliderRow("外圈", Prefs.wheelOuterPct(), 80, 100,
                    new Widgets.DualTrackSlider.OnProgress() {
                        @Override
                        public void onProgress(float v, boolean u) {
                            Prefs.wheelOuterPct(pctR(v, 80, 100));
                            host.onPanelModelChanged();
                        }
                    }), rowLp());
            TextView wbHint = Widgets.text(ctx,
                    "内圈 = 盘心圆 / 外圈 = 盘底", 10.5f,
                    sub, false);
            wbHint.setPadding(dp(2), dp(2), dp(2), dp(4));
            ratioBody.addView(wbHint, rowLp());
        }
        content.addView(section("比例", ratioBody), secLp());

        // 方位: 主页 (居下/居左/居右) + 名称 (名称居下/名称居左/名称居右);
        // v27: 仅面板引擎显示 —— 轮盘引擎下方位属整体移除 (轮盘无方位概念)
        if (!wheel) {
            LinearLayout posBody = new LinearLayout(ctx);
            posBody.setOrientation(LinearLayout.VERTICAL);
            String[] homeNames = {"居下", "居左", "居右"};
            LinearLayout homeRow = optionRow("主页");
            for (int i = 0; i < 3; i++) {
                final int idx = i;
                Widgets.HomeBlock bk = new Widgets.HomeBlock(ctx, i);
                LinearLayout cell = blockCell(bk, homeNames[i],
                        Prefs.homePos() == i);
                cell.setOnClickListener(new OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        Prefs.homePos(idx);
                        host.onPanelStructureChanged();
                    }
                });
                homeRow.addView(cell, cellLp());
            }
            String[] nameNames = {"居下", "居左", "居右"};
            LinearLayout nameRow = optionRow("名称");
            for (int i = 0; i < 3; i++) {
                final int idx = i;
                Widgets.NameBlock bk = new Widgets.NameBlock(ctx, i);
                LinearLayout cell = blockCell(bk, nameNames[i],
                        Prefs.labelPos() == i);
                cell.setOnClickListener(new OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        Prefs.labelPos(idx);
                        host.onPanelStructureChanged();
                    }
                });
                nameRow.addView(cell, cellLp());
            }
            posBody.addView(homeRow, rowLp());
            posBody.addView(nameRow, rowLp());
            content.addView(section("方位", posBody), secLp());
        }

        // 行列: 点数字 -> 数字框;
        // v27: 轮盘引擎只保留「刻」(行/列选项移除, 刻数 = 分页数);
        // v29 共用行列属转置 (按真机反馈纠正 v28): 行列属只有一份,
        // 侧栏显示 = 底栏转置 (底栏的行 = 侧栏的列, 反之亦然) —— 底栏
        // 4x2 切侧栏后 行/列 显示 2/4, 编辑侧栏行即改底栏列 (对应值),
        // 名称 行/列/页 固定不动; 网格物理排版同步转置 (PanelRoot)
        LinearLayout mx = new LinearLayout(ctx);
        mx.setOrientation(LinearLayout.HORIZONTAL);
        mx.setGravity(Gravity.CENTER_VERTICAL);
        if (wheel) {
            mx.addView(matrixSlot("刻", 2, Prefs.pageCount()), slotLp());
        } else if (Prefs.homePos() != 0) {
            // 侧栏: 转置显示 (行 = 底栏列, 列 = 底栏行), 编辑对应值
            mx.addView(matrixSlot("行", 1, Prefs.matrixCols()), slotLp());
            mx.addView(matrixSlot("列", 0, Prefs.matrixRows()), slotLp());
            mx.addView(matrixSlot("页", 2, Prefs.pageCount()), slotLp());
        } else {
            mx.addView(matrixSlot("行", 0, Prefs.matrixRows()), slotLp());
            mx.addView(matrixSlot("列", 1, Prefs.matrixCols()), slotLp());
            mx.addView(matrixSlot("页", 2, Prefs.pageCount()), slotLp());
        }
        content.addView(section("行列", mx), secLp());
        // v27: 轮盘属已并入比例属, 独立属栏不再单独出现
    }

    /** 行列格: 属名 + 数字芯片 (粗蓝环 + 抹痕洗色 + 蓝数字), 等宽容器内居中 */
    private View matrixSlot(String axis, final int kind, int val) {
        FrameLayout slot = new FrameLayout(ctx);
        slot.setPadding(dp(4), dp(6), dp(4), dp(6));
        LinearLayout cell = new LinearLayout(ctx);
        cell.setOrientation(LinearLayout.HORIZONTAL);
        cell.setGravity(Gravity.CENTER_VERTICAL);
        TextView axisName = Widgets.text(ctx, axis, 16, fg, true);
        axisName.setPadding(dp(2), 0, dp(8), 0);
        // v16: 属名与数字同一水平线 (去除字体内边距差导致的基线错位)
        axisName.setIncludeFontPadding(false);
        axisName.setGravity(Gravity.CENTER_VERTICAL);
        cell.addView(axisName);
        final TextView num = Widgets.text(ctx, String.valueOf(val), 16,
                Widgets.REF_BLUE, true);
        num.setBackground(new Widgets.SmearMask(cardBg, dark == 1, dp(14), true,
                dp(2.4f)));
        num.setPadding(dp(13), dp(3), dp(13), dp(3));
        num.setGravity(Gravity.CENTER);
        num.setIncludeFontPadding(false);
        num.setMinWidth(dp(40));
        cell.addView(num);
        num.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                showNumberRow(kind, num);
            }
        });
        FrameLayout.LayoutParams clp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER);
        slot.addView(cell, clp);
        return slot;
    }

    private LinearLayout.LayoutParams slotLp() {
        return new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
    }

    /**
     * 数字弹窗 (1..9 / 1..5): 行 = 纵向数字栈, 选中数字与芯片重合; 列/页 =
     * 横向一排, 弹窗竖直中心与数字芯片中心同一水平线 (v20); 顶层弹层, 点外部关闭。
     */
    private void showNumberRow(final int kind, View anchor) {
        int cur;
        if (kind == 0) {
            cur = Prefs.matrixRows();
        } else if (kind == 1) {
            cur = Prefs.matrixCols();
        } else {
            cur = Prefs.pageCount();
        }
        final int curV = cur;
        // 行 / 列 最大 5; 页 1..9
        final int maxV = kind == 2 ? 9 : 5;
        boolean vert = kind == 0;
        LinearLayout box = new LinearLayout(ctx);
        box.setOrientation(vert ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        box.setGravity(Gravity.CENTER);
        box.setPadding(dp(8), dp(8), dp(8), dp(8));
        box.setBackground(Widgets.roundBg(dark == 1 ? 0xFF2A2F36 : 0xFFF4F6F9, dp(18)));
        box.setElevation(dp(8));
        for (int v = 1; v <= maxV; v++) {
            final int vv = v;
            boolean on = v == curV;
            TextView t = Widgets.text(ctx, String.valueOf(v), 16,
                    on ? Widgets.REF_BLUE : fg, on);
            t.setGravity(Gravity.CENTER);
            t.setPadding(dp(8), vert ? dp(7) : dp(9), dp(8), vert ? dp(7) : dp(9));
            t.setBackground(on
                    ? new Widgets.SmearMask(dark == 1 ? 0xFF2A2F36 : 0xFFF4F6F9,
                    dark == 1, dp(13), true, dp(2.2f))
                    : Widgets.roundBg((fg & 0x00FFFFFF) | 0x0A000000, dp(13)));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            if (vert) {
                lp.bottomMargin = dp(3);
            } else {
                lp.leftMargin = dp(3);
                lp.rightMargin = dp(3);
            }
            box.addView(t, lp);
            t.setOnClickListener(new OnClickListener() {
                @Override
                public void onClick(View v) {
                    applyValue(kind, vv);
                    dismissMatrixPicker();
                }
            });
        }
        final LinearLayout pickerBox = box;
        final FrameLayout overlay = new FrameLayout(ctx);
        overlay.setBackgroundColor(0x40000000);
        overlay.addView(pickerBox, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.NO_GRAVITY));
        overlay.post(new Runnable() {
            @Override
            public void run() {
                try {
                    int[] loc = new int[2];
                    anchor.getLocationOnScreen(loc);
                    int[] ol = new int[2];
                    overlay.getLocationOnScreen(ol);
                    float pw = pickerBox.getWidth();
                    float ph = pickerBox.getHeight();
                    float x;
                    float y;
                    if (kind == 0) {
                        // 行: 纵向数字栈; 选中数字与 "行" 数字芯片重合 (整体左移),
                        // 竖直中心与芯片中心对齐
                        float selCenterX = pw / 2f;
                        if (curV - 1 >= 0 && curV - 1 < pickerBox.getChildCount()) {
                            View sv = pickerBox.getChildAt(curV - 1);
                            selCenterX = sv.getLeft() + sv.getWidth() / 2f;
                        }
                        x = loc[0] + anchor.getWidth() / 2f - selCenterX - ol[0];
                        float selCenterY = ph / 2f;
                        if (curV - 1 >= 0 && curV - 1 < pickerBox.getChildCount()) {
                            View sv = pickerBox.getChildAt(curV - 1);
                            selCenterY = sv.getTop() + sv.getHeight() / 2f;
                        }
                        y = loc[1] + anchor.getHeight() / 2f - selCenterY - ol[1];
                    } else {
                        // 列 / 页: 横向一排; 弹窗竖直中心与数字芯片中心同一
                        // 水平线 (v20 恢复同行对齐: 与弹出前的数字一条水平线),
                        // 横向中心与数字芯片中心对齐
                        x = loc[0] + anchor.getWidth() / 2f - pw / 2f - ol[0];
                        y = loc[1] + anchor.getHeight() / 2f - ph / 2f - ol[1];
                    }
                    x = Math.max(ol[0] + dp(6),
                            Math.min(ol[0] + overlay.getWidth() - pw - dp(6), x));
                    y = Math.max(ol[1] + dp(6),
                            Math.min(ol[1] + overlay.getHeight() - ph - dp(6), y));
                    pickerBox.setX(x);
                    pickerBox.setY(y);
                } catch (Throwable t) {
                    // 居中兑底
                }
            }
        });
        overlay.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                dismissMatrixPicker();
            }
        });
        overlay.setTag("matrix");
        ((PanelActivity) ctx).addOverlay(overlay);
    }

    /** 应用数值 (0 行 / 1 列 / 2 页数), 新增页配随机色
     *  v34: 该位原有数据 (减页前遗留) 不覆写 —— 减页再恢复应用不丢
     *  v37: 行/列变化后 resliceOverflow 回灌溢出项 —— 面板行数与设定
     *  恒对等 (不再 "比调节的行数量多 1") */
    private void applyValue(int kind, int v) {
        if (kind == 0) {
            Prefs.matrixRows(Math.min(5, v));
            AppRepo.resliceOverflow(ctx);
        } else if (kind == 1) {
            Prefs.matrixCols(Math.min(5, v));
            AppRepo.resliceOverflow(ctx);
        } else {
            int old = Prefs.pageCount();
            Prefs.pageCount(v);
            if (v > old) {
                for (int k = old; k < v; k++) {
                    if (!Prefs.pageHasData(k)) {
                        Prefs.pageColor(k, Palette.randomPageColor());
                        Prefs.pageItems(k, "");
                    }
                }
            }
            if (Prefs.curTab() > v - 1) {
                Prefs.curTab(v - 1);
            }
        }
        host.onPanelStructureChanged();
        rebuild();
    }

    private void dismissMatrixPicker() {
        ((PanelActivity) ctx).removeOverlay("matrix");
    }

    // ---------- 属栏容器: 属名水平居中 (两侧对称虚线, v6 版式) ----------

    private LinearLayout section(String name, View body) {
        LinearLayout sec = new LinearLayout(ctx);
        sec.setOrientation(LinearLayout.VERTICAL);
        sec.setPadding(dp(12), dp(8), dp(12), dp(12));
        LinearLayout head = new LinearLayout(ctx);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        int dashColor = (fg & 0x00FFFFFF) | 0x66000000;
        Widgets.DashLineH lineL = new Widgets.DashLineH(ctx, dashColor);
        TextView title = Widgets.text(ctx, name, 15, fg, true);
        title.setGravity(Gravity.CENTER);
        title.setPadding(dp(10), 0, dp(10), 0);
        Widgets.DashLineH lineR = new Widgets.DashLineH(ctx, dashColor);
        head.addView(lineL, new LinearLayout.LayoutParams(0, dp(14), 1f));
        head.addView(title, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        head.addView(lineR, new LinearLayout.LayoutParams(0, dp(14), 1f));
        sec.addView(head, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout bodyWrap = new LinearLayout(ctx);
        bodyWrap.setOrientation(LinearLayout.VERTICAL);
        bodyWrap.setPadding(dp(4), dp(6), 0, 0);
        bodyWrap.addView(body, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        sec.addView(bodyWrap, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.leftMargin = dp(10);
        lp.rightMargin = dp(10);
        lp.topMargin = dp(8);
        sec.setBackground(Widgets.roundBg((fg & 0x00FFFFFF) | 0x0A000000, dp(12)));
        return sec;
    }

    private LinearLayout.LayoutParams secLp() {
        return new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    /**
     * 滑杆行 (20 点): [行名] [滑杆]; min..max 映射 0..1。
     * 行高 = 内容 (行名 WRAP_CONTENT 不裁切), 滑杆 42dp 垂直居中。
     */
    private View sliderRow(String name, int cur, int min, int max,
                           final Widgets.DualTrackSlider.OnProgress cb) {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.addView(vLabelCol(name, fg), new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        Widgets.DualTrackSlider sk = new Widgets.DualTrackSlider(ctx);
        sk.setColors(wallTint, sysColor, cardBg);
        float p = (cur - min) / (float) Math.max(1, max - min);
        sk.setProgress(p, false);
        sk.setListener(new Widgets.DualTrackSlider.OnProgress() {
            @Override
            public void onProgress(float v, boolean fromUser) {
                if (fromUser) {
                    cb.onProgress(v, true);
                }
            }
        });
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(0, dp(42), 1f);
        row.addView(sk, slp);
        return row;
    }

    /** 竖排行名 (面板字色) */
    private View vLabelCol(String name) {
        return vLabelCol(name, fg);
    }

    /** 竖排行名 (面板字色, 不用蓝) */
    private View vLabelCol(String name, int color) {
        LinearLayout col = new LinearLayout(ctx);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER);
        col.setMinimumHeight(dp(42));
        TextView lb = Widgets.vLabel(ctx, name, color, 13);
        lb.setPadding(dp(2), 0, dp(2), 0);
        col.addView(lb, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        col.setPadding(dp(2), dp(4), dp(10), dp(4));
        return col;
    }

    private LinearLayout.LayoutParams rowLp() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(4);
        lp.bottomMargin = dp(2);
        return lp;
    }

    private int pct(float v) {
        return Math.round(v * 100f);
    }

    /** v38: 轨道相对值 -> 绝对值 (滑杆 min≠0 的属行专用)。
     *  DualTrackSlider 回调 v = 轨道相对 0..1, 旧 pct(v)=v*100 把
     *  30..130 类滑杆映射成 0..100 —— 前景拖到最右只存得 100,
     *  拖动中赋值与缩略位置互不相符, 表现为 "前景栏不生效"。 */
    private int pctR(float v, int min, int max) {
        return Math.round(min + v * (max - min));
    }

    // ---------- 美化页 ----------

    private void buildBeautyPage() {
        boolean wheel = Prefs.engineMode() == 1;
        // 样式: 风格 (10 式) + 形状 (18 式) + 纹路 (无 + 11 式) + 点缀 (二十八宿)
        // v35: 轮盘引擎下移除点缀 (盘内不绘, 设定面板不出点缀栏);
        // 面板引擎点缀照旧
        LinearLayout styleBody = new LinearLayout(ctx);
        styleBody.setOrientation(LinearLayout.VERTICAL);
        styleBody.addView(styleChipRow(), rowLp());
        styleBody.addView(shapeChipRow(), rowLp());
        styleBody.addView(patternChipRow(), rowLp());
        if (wheel) {
            // v42: 样式属·路径 (轮盘连接图标的线; 6 式, 轮盘引擎专属)
            styleBody.addView(pipeChipRow(), rowLp());
        }
        if (!wheel) {
            styleBody.addView(decorChipRow(), rowLp());
        }
        content.addView(section("样式", styleBody), secLp());

        // 明度: 面板 (面板不透明度, v34 由 主页 改名) / 分页 (签透明度);
        // v25 轮盘引擎只保留面板 (v34: 轮盘下同样生效)
        // v42: 曾加 轮盘 栏 —— v43 按反馈移除 (与 面板 效果重复, 轮盘
        // 不透明度随 面板 滑杆一体调节)
        LinearLayout lumBody = new LinearLayout(ctx);
        lumBody.setOrientation(LinearLayout.VERTICAL);
        lumBody.addView(sliderRow("面板", Prefs.lumHome(), 0, 100,
                new Widgets.DualTrackSlider.OnProgress() {
                    @Override
                    public void onProgress(float v, boolean u) {
                        Prefs.lumHome(pct(v));
                        host.onPanelModelChanged();
                    }
                }), rowLp());
        if (!wheel) {
            lumBody.addView(sliderRow("分页", Prefs.lumPage(), 0, 100,
                    new Widgets.DualTrackSlider.OnProgress() {
                        @Override
                        public void onProgress(float v, boolean u) {
                            Prefs.lumPage(pct(v));
                            host.onPanelModelChanged();
                        }
                    }), rowLp());
        }
        content.addView(section("明度", lumBody), secLp());

        // 主题: 分页作用域 / 色域 / 底色 / 底图 / 分野 (v31 重构为独立构建)
        buildThemeSection(content, wheel);
    }

    /** 主题作用域 (v31): -1 = 全局 (渐变/纯色全分页生效); 轮盘引擎恒全局; 页数缩水后回落全局 */
    private int scopeSel = -1;

    private int scopePage() {
        if (Prefs.engineMode() == 1) {
            return -1;
        }
        int n = Math.max(1, Prefs.pageCount());
        if (scopeSel >= 0 && scopeSel > n - 1) {
            return -1;
        }
        return scopeSel;
    }

    /** 色域写入 (作用域内): 全局 = 写全局并清空页覆写 (全分页生效); 页 = 只写该页覆写。
     *  v32: 切到 纯色 时底图档复位为 七曜·太阳 (不再按页色生成纯色底图);
     *  v34: 轮盘引擎切到 纯色 时默认 冀州 (轮盘底图栏无七曜, 恒有九州底图) */
    private void applyThemeMode(int m) {
        int page = scopePage();
        if (page >= 0) {
            Prefs.pgThemeMode(page, m);
            if (m == 1) {
                Prefs.pgSolidTheme(page, 0);
            }
        } else {
            Prefs.themeMode(m);
            if (m == 1) {
                if (Prefs.engineMode() == 1) {
                    // v34: 轮盘纯色默认 冀州 (从渐变色切底图不再空盘)
                    int st = Prefs.solidTheme();
                    if (st < 8 || st > 16) {
                        Prefs.solidTheme(8);
                    }
                } else {
                    Prefs.solidTheme(0);
                }
            }
            if (Prefs.hasPageThemes()) {
                Prefs.clearAllPageThemes();
            }
        }
        host.onPanelModelChanged();
        rebuild();
    }

    /** 底色来源写入 (作用域内): 0 壁纸取色 / 1 自设色 */
    private void applyRightSource(int src) {
        int page = scopePage();
        if (page >= 0) {
            Prefs.pgRightSource(page, src);
        } else {
            Prefs.rightSource(src);
            if (Prefs.hasPageThemes()) {
                Prefs.clearAllPageThemes();
            }
        }
        Palette.resetWallTint();
        host.onPanelModelChanged();
        rebuild();
    }

    /** 分野写入 (作用域内; 拖动中不重建) */
    private void applyExtent(int pct) {
        int page = scopePage();
        if (page >= 0) {
            Prefs.pgGradExtent(page, pct);
        } else {
            Prefs.gradExtent(pct);
        }
        host.onPanelModelChanged();
    }

    /** 作用域内自设底图图片 (页覆写优先, 其余跟随全局) */
    private String scopeSolidImage() {
        int page = scopePage();
        return page >= 0 ? Prefs.effSolidImage(page) : Prefs.solidImage();
    }

    /** 作用域内纯色底图档 */
    private int scopeSolidTheme() {
        int page = scopePage();
        return page >= 0 ? Prefs.effSolidTheme(page) : Prefs.solidTheme();
    }

    /** 作用域内底色来源/自设色 */
    private int scopeRightSource() {
        int page = scopePage();
        return page >= 0 ? Prefs.effRightSource(page) : Prefs.rightSource();
    }

    private String scopeRightHex() {
        int page = scopePage();
        return page >= 0 ? Prefs.effRightHex(page) : Prefs.rightHex();
    }

    // ---------------- 主题: 分页 / 色域 / 底色 / 底图 / 分野 ----------------

    /**
     * v31 分页栏 (色域栏上层): 全局 = 渐变色/纯色 全分页生效; 页1..页N =
     * 该页单独主题 (N 随行列属选择的页数)。页作用域下另设 改名/页色 入口
     * (自主页面板分页栏弹窗迁入)。
     */
    private View pageScopeRow() {
        LinearLayout row = optionRow("分页");
        HorizontalScrollView hs = scrollWrap("pgscope");
        LinearLayout chips = new LinearLayout(ctx);
        chips.setOrientation(LinearLayout.HORIZONTAL);
        chips.setGravity(Gravity.CENTER_VERTICAL);
        int n = Math.max(1, Prefs.pageCount());
        for (int i = -1; i < n; i++) {
            chips.addView(scopeChip(i), new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        hs.addView(chips, new HorizontalScrollView.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        row.addView(hs, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        return row;
    }

    /** 作用域芯片: 全局 = 蓝灰胶囊; 页 = 该页页色胶囊; 选中 = 粗蓝环 + 加粗 */
    private View scopeChip(final int page) {
        boolean sel = page == scopePage();
        String name = page < 0 ? "全局" : Prefs.pageName(page);
        TextView tv = Widgets.text(ctx, name, 11,
                sel ? Widgets.REF_BLUE : (page < 0 ? fg : 0xFFFFFFFF), sel);
        tv.setPadding(dp(10), dp(4), dp(10), dp(4));
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(dp(14));
        if (page < 0) {
            g.setColor((accent & 0x00FFFFFF) | 0x22000000);
        } else {
            g.setColor(Prefs.pageColor(ctx, page));
        }
        if (sel) {
            g.setStroke(dp(2), Widgets.REF_BLUE);
        }
        tv.setBackground(g);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.rightMargin = dp(6);
        tv.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                scopeSel = page;
                rebuild();
            }
        });
        return tv;
    }

    /** 页作用域编辑行 (v31): 改名 / 页色; v34 右侧新增 删除 (删页后各页前移) */
    private View pageEditRow(final int page) {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(30), dp(2), dp(2), dp(4));
        TextView rename = pillButton("改名", accent, fg);
        rename.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                showPageRename(page);
            }
        });
        row.addView(rename, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        TextView color = pillButton("页色", accent, fg);
        color.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                showPageColor(page);
            }
        });
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.leftMargin = dp(10);
        row.addView(color, clp);
        // v34: 删除 (页色右侧) —— 该页及其后各页依次前移, 页内应用一并移除
        TextView del = pillButton("删除", accent, fg);
        del.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                showDeletePage(page);
            }
        });
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        dlp.leftMargin = dp(10);
        row.addView(del, dlp);
        return row;
    }

    /** 删除分页确认弹窗 (v34): 首页不可删; 确认后数据左移, 页数减一 */
    private void showDeletePage(final int page) {
        if (page <= 0 || Prefs.pageCount() <= 1) {
            host.toast("首页不可删除");
            return;
        }
        String msg = "删除 " + Prefs.pageName(page) + " ? 页内应用将一并移除,"
                + " 其后各页依次前移。";
        android.app.AlertDialog dlg = new android.app.AlertDialog.Builder(ctx,
                android.R.style.Theme_DeviceDefault_Dialog_NoActionBar)
                .setTitle("删除分页")
                .setMessage(msg)
                .setPositiveButton("删除", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int w) {
                        if (Prefs.deletePage(page)) {
                            scopeSel = -1;
                            host.onPanelStructureChanged();
                            rebuild();
                            host.toast("已删除该分页, 后续各页已前移");
                        } else {
                            host.toast("该分页无法删除");
                        }
                    }
                })
                .setNegativeButton("取消", null)
                .create();
        dlg.show();
        PageStrip.applyDialogInkPublic(dlg, null);
    }

    /** 页改名弹窗 (自主页面板分页栏迁入, v31): 空名不落盘;
     *  v40 改公开 —— 主页面板分页栏 "笔" 符号入口调用 */
    public void showPageRename(final int page) {
        final android.widget.EditText et = new android.widget.EditText(ctx);
        et.setSingleLine(true);
        et.setText(Prefs.pageName(page));
        et.setSelection(et.getText().length());
        LinearLayout root = new LinearLayout(ctx);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(8), dp(16), dp(2));
        root.addView(et, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        android.app.AlertDialog dlg = new android.app.AlertDialog.Builder(ctx,
                android.R.style.Theme_DeviceDefault_Dialog_NoActionBar)
                .setTitle("改名 (" + Prefs.pageName(page) + ")")
                .setView(root)
                .setPositiveButton("确定", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int w) {
                        String s = et.getText().toString().trim();
                        if (s.length() > 0) {
                            Prefs.pageName(page, s);
                            host.onPanelStructureChanged();
                        }
                    }
                })
                .setNegativeButton("取消", null)
                .create();
        dlg.show();
        PageStrip.applyDialogInkPublic(dlg, et);
    }

    /** 页色弹窗 (自主页面板分页栏迁入, v31; v32 换方式):
     *  v36 双通道: 输入框实时识别 (长按粘贴/手输) + 粘贴导入 (剪贴板)
     *  + 随机一色 —— 剪贴板读取受系统限制时不再无处落手 (详见
     *  showColorPickDialog); 不再只靠一键导入。 */
    public void showPageColor(final int page) {
        final int cur = Prefs.pageColor(ctx, page);
        showColorPickDialog("页色", cur, new ColorSink() {
            @Override
            public void apply(int c) {
                Prefs.pageColor(page, c);
                host.onPanelStructureChanged();
            }
        });
    }

    /** 颜色落地回调 (页色 / 自设底色 共用) */
    private interface ColorSink {
        void apply(int c);
    }

    /**
     * 颜色拾取弹窗 (v36 双通道共用): 预览块 + 实时识别输入框 +
     * 随机一色 / 粘贴导入 / 应用 三按钮。
     * 根源剖析 (官方文档): Android 10+ 仅 默认输入法 或 当前聚焦应用
     * 可读剪贴板; 弹窗/透明弹层在部分 ROM (剪贴板隐私保护) 会被拦截,
     * Android 13 起剪贴板还会限时自动清空 —— 所以 一键导入 会失效。
     * 因此: 输入框内 长按粘贴/手输 恒可用 (IME 通道), 粘贴导入 失败时
     * 按文档分级提示具体原因, 不再笼统 报不识别。 */
    private void showColorPickDialog(String title, int cur,
                                     final ColorSink sink) {
        LinearLayout root = new LinearLayout(ctx);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(10), dp(16), dp(6));
        final View sw = new View(ctx);
        GradientDrawable g = new GradientDrawable();
        g.setColor(cur);
        g.setCornerRadius(dp(10));
        sw.setBackground(g);
        root.addView(sw, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(40)));
        final TextView st = Widgets.text(ctx,
                "框内实时识别 (仅 hex); 粘贴导入 = 读剪贴板 (受限时框内长按粘贴)",
                11f, sub, false);
        st.setPadding(0, dp(6), 0, dp(2));
        root.addView(st, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        final EditText et = new EditText(ctx);
        et.setSingleLine(true);
        et.setInputType(InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        // v38: 占位文本改为当前色码预填 (页色弹窗 = 当前页色颜色代码),
        // 仅支持 hex; 带 # 最多 7 位 / 不带 # 最多 6 位, 超限清空、新入字符上顶
        et.setHint("当前色码 (仅 hex)");
        et.setText(Palette.hex(cur));
        et.setTextSize(13);
        root.addView(et, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        et.setSelection(et.getText() != null ? et.getText().length() : 0);
        // v38 长度规则: 带 # 7 位 / 不带 6 位; 单字键入超限 = 全清空后新字
        // 上顶为首字符; 粘贴/导入超限 = 截断到上限 (带 # 7 / 不带 6)
        final boolean[] guard = {false};
        final boolean[] singleType = {false};
        final char[] lastChar = {0};
        et.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int a,
                                          int b, int c2) {
            }

            @Override
            public void onTextChanged(CharSequence s, int a,
                                      int b, int c2) {
                singleType[0] = b == 0 && c2 == 1;
                lastChar[0] = c2 == 1 && s != null
                        && a >= 0 && a < s.length() ? s.charAt(a) : 0;
            }

            @Override
            public void afterTextChanged(Editable s) {
                if (guard[0]) {
                    return;
                }
                String t = s == null ? "" : s.toString();
                int max = !t.isEmpty() && t.charAt(0) == '#' ? 7 : 6;
                if (t.length() <= max) {
                    applyHexPreview(sw, st, t);
                    return;
                }
                guard[0] = true;
                try {
                    if (singleType[0] && lastChar[0] != 0) {
                        // 超上限: 直接输入的代码全清空, 新输入字符上顶为首字符
                        s.clear();
                        s.append(lastChar[0]);
                    } else {
                        // 粘贴/导入: 截断到上限 (带 # 7 位 / 不带 6 位)
                        s.clear();
                        s.append(t.substring(0, max));
                    }
                } catch (Throwable tx) {
                    // 不崩
                }
                guard[0] = false;
                applyHexPreview(sw, st, s.toString());
            }
        });
        LinearLayout rowBtn = new LinearLayout(ctx);
        rowBtn.setOrientation(LinearLayout.HORIZONTAL);
        rowBtn.setGravity(Gravity.CENTER);
        rowBtn.setPadding(0, dp(8), 0, 0);
        TextView rnd = pillButton("随机一色", accent, fg);
        rnd.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                int c = Palette.randomPageColor();
                GradientDrawable gg = new GradientDrawable();
                gg.setColor(c);
                gg.setCornerRadius(dp(10));
                sw.setBackground(gg);
                et.setText(Palette.hex(c));
                sink.apply(c);
                host.toast("已随机一色 " + Palette.hex(c));
            }
        });
        rowBtn.addView(rnd, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        final TextView pst = pillButton("粘贴导入", accent, fg);
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        plp.leftMargin = dp(8);
        pst.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                String raw = clipRawText();
                if (raw == null || raw.length() == 0) {
                    // 官方文档 (Android 10 隐私变更 / 安全剪贴板处理):
                    // 仅 默认输入法 或 当前聚焦应用 可读剪贴板; A12+ 每次
                    // 读取弹系统提示, A13+ 限时自动清空; 部分 ROM 对弹窗/
                    // 悬浮窗 一律拦截。此时输入框长按粘贴 (IME 通道) 恒可用。
                    host.toast("系统未放行剪贴板读取 (Android 10+ 仅聚焦"
                            + "应用可读, A13+ 限时自动清除, 部分机型拦截弹窗)");
                    return;
                }
                // v38: 仅 hex (粘贴导入亦同); 超限截断由输入框长度规则执行
                long c = Palette.parseHexL(raw);
                et.setText(raw);
                et.setSelection(Math.min(et.length(), raw.length()));
                if (c == -1L) {
                    host.toast("剪贴板内容不是 hex 色码 (已填入输入框, 可修改后点 应用)");
                    return;
                }
                GradientDrawable gg = new GradientDrawable();
                gg.setColor((int) c);
                gg.setCornerRadius(dp(10));
                sw.setBackground(gg);
                sink.apply((int) c);
                host.toast("已导入 " + Palette.hex((int) c));
            }
        });
        rowBtn.addView(pst, plp);
        final TextView app = pillButton("应用", accent, fg);
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        alp.leftMargin = dp(8);
        app.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                // v38: 仅 hex
                long c = Palette.parseHexL(
                        et.getText() == null ? "" : et.getText().toString());
                if (c == -1L) {
                    host.toast("输入框内容不是 hex 色码 (#RRGGBB / RRGGBB)");
                    return;
                }
                GradientDrawable gg = new GradientDrawable();
                gg.setColor((int) c);
                gg.setCornerRadius(dp(10));
                sw.setBackground(gg);
                sink.apply((int) c);
                host.toast("已应用 " + Palette.hex((int) c));
            }
        });
        rowBtn.addView(app, alp);
        root.addView(rowBtn, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        android.app.AlertDialog dlg = new android.app.AlertDialog.Builder(ctx,
                android.R.style.Theme_DeviceDefault_Dialog_NoActionBar)
                .setTitle(title)
                .setView(root)
                .setNegativeButton("关闭", null)
                .create();
        dlg.show();
        PageStrip.applyDialogInkPublic(dlg, et);
        boolean dlgDark = Palette.isDialogDark(dlg);
        rnd.setTextColor(dlgDark ? 0xFFF2F5F9 : 0xFF16191D);
        pst.setTextColor(dlgDark ? 0xFFF2F5F9 : 0xFF16191D);
        app.setTextColor(dlgDark ? 0xFFF2F5F9 : 0xFF16191D);
        st.setTextColor(dlgDark ? 0xFF9AA3AD : 0xFF7A848E);
        // 输入法 完成/回车 = 应用 (免再点按钮)
        et.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            @Override
            public boolean onEditorAction(TextView v, int actionId,
                                          KeyEvent ev) {
                app.performClick();
                return true;
            }
        });
        // v38: 预填当前色码 (et.setText 发生在监听注册前, 说明行保持原样;
        // 用户键入/粘贴后由 watcher 切换 识别/未识别 行)
    }

    /** v38: 弹窗实时识别行 (仅 hex; 识别成功更新色块与提示) */
    private void applyHexPreview(View sw, TextView st, String t) {
        long c = Palette.parseHexL(t == null ? "" : t);
        if (c != -1L) {
            GradientDrawable gg = new GradientDrawable();
            gg.setColor((int) c);
            gg.setCornerRadius(dp(10));
            sw.setBackground(gg);
            st.setText("识别: " + Palette.hex((int) c) + " (点 应用 生效)");
        } else if (t == null || t.length() == 0) {
            st.setText("");
        } else {
            st.setText("未识别 (仅支持 hex: #RRGGBB / RRGGBB)");
        }
    }

    /** 主题属主体 (v31): 分页作用域栏 + 色域 + 底色/底图 + 分野 */
    private void buildThemeSection(LinearLayout content, boolean wheel) {
        LinearLayout viewBody = new LinearLayout(ctx);
        viewBody.setOrientation(LinearLayout.VERTICAL);
        final int scope = scopePage();
        // v31 分页栏: 全局 (渐变色/纯色全分页生效) / 页1..页N (随行列属页数);
        // v40: 页作用域下的 改名/页色/删除 编辑行移除 —— 编辑改由 主页面板
        // 分页栏一旁的 "笔" 符号 (改名/页色) 与 长按页签划到设定面板 (删除)
        if (!wheel) {
            viewBody.addView(pageScopeRow(), rowLp());
        }
        // 色域: 渐变色/纯色 预览芯片 (作用域内生效值)
        int dispMode = scope >= 0 ? Prefs.effThemeMode(scope) : Prefs.themeMode();
        LinearLayout domainRow = optionRow("色域");
        domainRow.addView(previewCell(0, "渐变色", dispMode == 0,
                new Runnable() {
                    @Override
                    public void run() {
                        applyThemeMode(0);
                    }
                }), cellLp());
        domainRow.addView(previewCell(1, "纯色", dispMode == 1,
                new Runnable() {
                    @Override
                    public void run() {
                        applyThemeMode(1);
                    }
                }), cellLp());
        viewBody.addView(domainRow, rowLp());
        if (dispMode == 0) {
            // 底色: 壁纸取色 / 自设色 (仅渐变展开)
            LinearLayout rightRow = optionRow("底色");
            int effSrc = scopeRightSource();
            rightRow.addView(previewCell(2, "壁纸色", effSrc == 0,
                    new Runnable() {
                        @Override
                        public void run() {
                            applyRightSource(0);
                        }
                    }), cellLp());
            rightRow.addView(previewCell(3, "自设", effSrc == 1,
                    new Runnable() {
                        @Override
                        public void run() {
                            applyRightSource(1);
                            showHexDialog();
                        }
                    }), cellLp());
            viewBody.addView(rightRow, rowLp());
            // v25: 填写代码文本栏已删 —— 自设色改由 自定义颜色 弹窗输入
        } else {
            if (wheel) {
                // v32: 纯色下 九州 更名「底图」, 设定 放在九枚选项右侧
                // (点 = 自设图片导入, 沿 v31 行为); 不再有独立 自设 行
                LinearLayout mapRow = optionRow("底图");
                for (int i = 0; i < 9; i++) {
                    final int idx = i;
                    mapRow.addView(cityCell(idx), new LinearLayout.LayoutParams(
                            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                }
                mapRow.addView(solidCell(7, "设定", false), new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                viewBody.addView(mapRow, rowLp());
                // v37: 分界 (九方位选项) 按反馈整体移除 (v36 实验废止)
            } else {
                // v21 面板底图: 七曜 + 自设 —— v31 自设 = 从文件导入图片作底图
                // (不再自定义颜色; 说明文本移除)
                LinearLayout mapRow = optionRow("底图");
                String[] names = {"太阳", "太阴", "太白", "岁星", "辰星",
                        "荧惑", "镇星", "自设"};
                for (int i = 0; i < 8; i++) {
                    final int idx = i;
                    // v43: 面板纯色末位 自设 = 自定义颜色 (不再导入图片;
                    // 修 "切纯色后点自设会更换底图")
                    mapRow.addView(solidCell(idx, names[i], idx == 7),
                            new LinearLayout.LayoutParams(
                                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                }
                viewBody.addView(mapRow, rowLp());
            }
        }
        // v32: 轮盘引擎渐变盘底无分野 —— 分野滑杆不再出现 (仅面板渐变)
        if (dispMode == 0 && !wheel) {
            viewBody.addView(sliderRow("分野",
                    scope >= 0 ? Prefs.effGradExtentPct(scope)
                            : Prefs.gradExtentPct(), 10, 70,
                    new Widgets.DualTrackSlider.OnProgress() {
                        @Override
                        public void onProgress(float v, boolean u) {
                            // 10..70: 内外圈渐变范围 (v25 径向: 内圈底色至
                            // 分野处渐变至外圈页色)
                            applyExtent(10 + Math.round(60 * v));
                        }
                    }), rowLp());
        }
        content.addView(section("主题", viewBody), secLp());
    }

    /** 九州底图芯片 (v29): 圆形地形缩略 + 州名; 选中 = 粗蓝环 */
    private LinearLayout cityCell(final int city) {
        LinearLayout cell = new LinearLayout(ctx);
        cell.setOrientation(LinearLayout.VERTICAL);
        cell.setGravity(Gravity.CENTER);
        cell.setPadding(dp(2), dp(8), dp(2), dp(6));
        boolean sel = Prefs.solidTheme() == 8 + city;
        if (sel) {
            cell.setBackground(new Widgets.SmearMask(cardBg, dark == 1, dp(18),
                    true, dp(3f)));
        }
        View sw = new CityThumb(ctx, city, sel);
        cell.addView(sw, new LinearLayout.LayoutParams(dp(30), dp(30)));
        TextView tv = Widgets.text(ctx, CityKit.nameOf(city), 10.5f,
                sel ? Widgets.REF_BLUE : sub, sel);
        tv.setPadding(0, dp(3), 0, 0);
        cell.addView(tv, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        cell.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                Prefs.solidTheme(8 + city);
                host.onPanelModelChanged();
                rebuild();
            }
        });
        return cell;
    }

    /** 圆形城景缩略 (选中 = 蓝环; 缺图回落城名首字圆牌) */
    private static final class CityThumb extends View {
        private final int city;
        private final boolean sel;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

        CityThumb(Context c, int city, boolean sel) {
            super(c);
            this.city = city;
            this.sel = sel;
        }

        @Override
        protected void onDraw(Canvas c) {
            float r = Math.min(getWidth(), getHeight()) / 2f - dp(1.5f);
            float cx = getWidth() / 2f;
            float cy = getHeight() / 2f;
            android.graphics.Path clip = new android.graphics.Path();
            clip.addCircle(cx, cy, r, android.graphics.Path.Direction.CW);
            int save = c.save();
            c.clipPath(clip);
            Bitmap bmp = CityKit.bitmap(getContext(), city);
            if (bmp != null) {
                float bw = bmp.getWidth();
                float bh = bmp.getHeight();
                float sc = Math.max(2f * r / bw, 2f * r / bh);
                RectF dst = new RectF(cx - bw * sc / 2f, cy - bh * sc / 2f,
                        cx + bw * sc / 2f, cy + bh * sc / 2f);
                Paint bp = new Paint(Paint.ANTI_ALIAS_FLAG
                        | Paint.FILTER_BITMAP_FLAG);
                c.drawBitmap(bmp, null, dst, bp);
            } else {
                p.setStyle(Paint.Style.FILL);
                p.setColor(0xFF5E7A96);
                c.drawCircle(cx, cy, r, p);
                p.setColor(0xFFFFFFFF);
                p.setTextSize(r * 0.9f);
                p.setTextAlign(Paint.Align.CENTER);
                c.drawText(CityKit.nameOf(city).substring(0, 1),
                        cx, cy + r * 0.32f, p);
            }
            c.restoreToCount(save);
            if (sel) {
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(dp(2));
                p.setColor(Widgets.REF_BLUE);
                c.drawCircle(cx, cy, r - dp(1), p);
            }
        }

        private float dp(float v) {
            return v * getResources().getDisplayMetrics().density;
        }
    }

    /**
     * 底图芯片 (v31): 七曜 = 三阶渐变预览 + 名称; 自设 = 从文件导入图片
     * 作底图 (不再自定义颜色; 预览 = 已导入图片缩略, 缺图 = 山形导入图标)。
     * 作用域内生效: 页作用域写页覆写, 全局作用域写全局。
     * v43: 面板纯色行 自设 = 自定义颜色 (customColor 真, 不再选图);
     * 轮盘纯色行 设定 (customColor 假) 沿用导入图片 (九州地图)。
     */
    private LinearLayout solidCell(final int idx, String name,
                                   final boolean customColor) {
        LinearLayout cell = new LinearLayout(ctx);
        cell.setOrientation(LinearLayout.VERTICAL);
        cell.setGravity(Gravity.CENTER);
        cell.setPadding(dp(2), dp(8), dp(2), dp(6));
        boolean sel = scopeSolidTheme() == idx;
        if (sel) {
            cell.setBackground(new Widgets.SmearMask(cardBg, dark == 1, dp(18),
                    true, dp(3f)));
        }
        View sw;
        if (idx == 7) {
            // v31 自设 = 导入图片: 已导入 = 图片缩略; 未导入 = 山形导入图标
            String img = scopeSolidImage();
            if (img != null && img.length() > 0) {
                sw = new ImageThumbView(ctx, img);
            } else {
                sw = new Widgets.PreviewChip(ctx, 2, pageColor, rightColor, dark);
            }
        } else {
            View v0 = new View(ctx);
            GradientDrawable g = new GradientDrawable();
            int[] col = Palette.solidColors(idx);
            g.setColors(new int[]{col[2], col[1], col[0]});
            g.setOrientation(GradientDrawable.Orientation.TL_BR);
            g.setCornerRadius(dp(8));
            v0.setBackground(g);
            sw = v0;
        }
        cell.addView(sw, new LinearLayout.LayoutParams(dp(30), dp(30)));
        TextView tv = Widgets.text(ctx, name, 10.5f, sel ? Widgets.REF_BLUE : sub, sel);
        tv.setPadding(0, dp(3), 0, 0);
        cell.addView(tv, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        cell.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                int page = scopePage();
                if (idx == 7 && customColor) {
                    // v43: 纯色·自设 = 自定义颜色 —— 选中 自设档 (底 = 右区
                    // 自设色柔光), 清底图图片档 (不再弹选图/不再换底图)
                    if (page >= 0) {
                        Prefs.pgSolidTheme(page, 7);
                        Prefs.pgSolidImage(page, "");
                    } else {
                        Prefs.solidTheme(7);
                        Prefs.solidImage("");
                    }
                    host.onPanelModelChanged();
                    rebuild();
                    showSolidColorSink();
                    return;
                }
                if (page >= 0) {
                    Prefs.pgSolidTheme(page, idx);
                } else {
                    Prefs.solidTheme(idx);
                }
                if (idx == 7) {
                    // v31: 自设 = 从文件导入图片作底图 (不再弹自定义颜色);
                    // 选图回传后按当前作用域落盘 (v43: 仅轮盘 设定 沿用)
                    host.onPanelModelChanged();
                    rebuild();
                    host.requestPickImageFor(page);
                    return;
                }
                host.onPanelModelChanged();
                rebuild();
            }
        });
        return cell;
    }

    /**
     * 纯色·自设色落盘 (v43): 复用自定义颜色弹窗 —— 写 右区自设色
     * (纯色自设档 = 右区色绘 自定义色柔光底, 不动底图图片)
     */
    private void showSolidColorSink() {
        long curHex0 = Palette.parseHexL(scopeRightHex());
        final int cur = curHex0 != -1L ? (int) curHex0
                : (rightColor | 0xFF000000);
        showColorPickDialog("自定义颜色", cur, new ColorSink() {
            @Override
            public void apply(int c) {
                String hx = Palette.hex(c);
                int page = scopePage();
                if (page >= 0) {
                    Prefs.pgRightSource(page, 1);
                    Prefs.pgRightHex(page, hx);
                } else {
                    Prefs.rightSource(1);
                    Prefs.rightHex(hx);
                }
                Palette.resetWallTint();
                host.onPanelModelChanged();
                rebuild();
            }
        });
    }

    /**
     * 自设底图缩略 (v31): 圆角 cover 绘制已导入图片; 缺图 = 山形导入图标
     * (与壁纸取色图标同语)。静态缓存最近一张 (重建频繁, 避免反复解码)。
     */
    private static final class ImageThumbView extends View {
        private final String path;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private static Bitmap bmp;
        private static String bmpKey = "";

        ImageThumbView(Context c, String p2) {
            super(c);
            path = p2 == null ? "" : p2;
        }

        private Bitmap load() {
            try {
                if (path.equals(bmpKey) && bmp != null) {
                    return bmp;
                }
                BitmapFactory.Options o = new BitmapFactory.Options();
                o.inJustDecodeBounds = true;
                BitmapFactory.decodeFile(path, o);
                int sample = 1;
                while (o.outWidth / sample > 96 || o.outHeight / sample > 96) {
                    sample *= 2;
                }
                o.inJustDecodeBounds = false;
                o.inSampleSize = sample;
                Bitmap b = BitmapFactory.decodeFile(path, o);
                if (b != null) {
                    bmpKey = path;
                    bmp = b;
                }
                return b;
            } catch (Throwable t) {
                return null;
            }
        }

        @Override
        protected void onDraw(Canvas c) {
            float w = getWidth();
            float h = getHeight();
            float r = Math.min(w, h) / 4f;
            android.graphics.Path clip = new android.graphics.Path();
            clip.addRoundRect(new RectF(0, 0, w, h), r, r,
                    android.graphics.Path.Direction.CW);
            int save = c.save();
            c.clipPath(clip);
            Bitmap b = load();
            if (b != null && !b.isRecycled()) {
                float bw = b.getWidth();
                float bh = b.getHeight();
                float sc = Math.max(w / bw, h / bh);
                RectF dst = new RectF((w - bw * sc) / 2f, (h - bh * sc) / 2f,
                        (w + bw * sc) / 2f, (h + bh * sc) / 2f);
                Paint bp = new Paint(Paint.ANTI_ALIAS_FLAG
                        | Paint.FILTER_BITMAP_FLAG);
                c.drawBitmap(b, null, dst, bp);
            } else {
                // 缺图占位: 山形 + 日 (导入图片语义, 与壁纸取色图标同语)
                p.setStyle(Paint.Style.FILL);
                p.setColor(0xFF5E7A96);
                c.drawRect(0, 0, w, h, p);
                p.setColor(0xCCFFFFFF);
                c.drawCircle(w * 0.70f, h * 0.34f, Math.min(w, h) * 0.10f, p);
                android.graphics.Path mtn = new android.graphics.Path();
                mtn.moveTo(w * 0.08f, h * 0.78f);
                mtn.lineTo(w * 0.40f, h * 0.42f);
                mtn.lineTo(w * 0.62f, h * 0.78f);
                mtn.close();
                c.drawPath(mtn, p);
                p.setColor(0x99FFFFFF);
                mtn.reset();
                mtn.moveTo(w * 0.42f, h * 0.78f);
                mtn.lineTo(w * 0.66f, h * 0.52f);
                mtn.lineTo(w * 0.92f, h * 0.78f);
                mtn.close();
                c.drawPath(mtn, p);
            }
            c.restoreToCount(save);
        }
    }

    /** 自设色弹窗 (渐变底色自设; v36 双通道): 输入框实时识别 + 粘贴导入
     *  (剪贴板) + 随机一色 —— 与 页色弹窗 同一实现 (showColorPickDialog,
     *  剪贴板受限时框内长按粘贴恒可用) */
    private void showHexDialog() {
        long curHex0 = Palette.parseHexL(scopeRightHex());
        final int cur = curHex0 != -1L ? (int) curHex0
                : (rightColor | 0xFF000000);
        showColorPickDialog("自定义颜色", cur, new ColorSink() {
            @Override
            public void apply(int c) {
                String hx = Palette.hex(c);
                int page = scopePage();
                if (page >= 0) {
                    Prefs.pgRightSource(page, 1);
                    Prefs.pgRightHex(page, hx);
                } else {
                    Prefs.rightSource(1);
                    Prefs.rightHex(hx);
                }
                host.onPanelModelChanged();
                rebuild();
            }
        });
    }

    /** 预览芯片选项 (色域 / 底色): 粗蓝环 + 抹痕 选中, 芯片 64x40dp + 标签 */
    private LinearLayout previewCell(int kind, String name, boolean sel,
                                     final Runnable onPick) {
        LinearLayout cell = new LinearLayout(ctx);
        cell.setOrientation(LinearLayout.VERTICAL);
        cell.setGravity(Gravity.CENTER);
        cell.setPadding(dp(10), dp(8), dp(10), dp(6));
        if (sel) {
            cell.setBackground(new Widgets.SmearMask(cardBg, dark == 1, dp(20),
                    true, dp(3f)));
        }
        Widgets.PreviewChip chip = new Widgets.PreviewChip(ctx, kind, pageColor,
                rightColor, dark);
        cell.addView(chip, new LinearLayout.LayoutParams(dp(64), dp(40)));
        TextView tv = Widgets.text(ctx, name, 11.5f, sel ? Widgets.REF_BLUE : sub, sel);
        tv.setPadding(dp(2), dp(4), dp(2), 0);
        cell.addView(tv, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        cell.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                onPick.run();
            }
        });
        return cell;
    }

    /**
     * 宽清洗 (v20 修 #832FFB 误报): 抽出全部十六进制位后取 6 位
     * (8 位 ARGB 舍去前两位 alpha; 3 位扩为 6 位); 兼容 IME 附带的
     * 零宽字符/尾随空白等任意非十六进制残留。
     */
    private static String looseHex(String s) {
        if (s == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            if ((ch >= '0' && ch <= '9') || (ch >= 'A' && ch <= 'F')
                    || (ch >= 'a' && ch <= 'f')) {
                sb.append(Character.toUpperCase(ch));
            }
        }
        String t = sb.toString();
        if (t.length() >= 8) {
            t = t.substring(t.length() - 6);        // ARGB 末六位 = RGB
        } else if (t.length() == 3) {
            t = "" + t.charAt(0) + t.charAt(0) + t.charAt(1) + t.charAt(1)
                    + t.charAt(2) + t.charAt(2);
        } else if (t.length() > 6) {
            t = t.substring(0, 6);
        }
        return t;
    }

    /**
     * 剪贴板原文 (v36 自 clipboardColor 拆出, 供分级诊断):
     * null = 系统未放行或剪贴板为空 (Android 10+ 仅 默认输入法/当前聚焦
     * 应用 可读剪贴板; Android 13 起限时自动清空; 部分 ROM 对弹窗/
     * 悬浮窗一律拦截 —— 失败时按文档提示, 不再笼统报不识别)。
     */
    private String clipRawText() {
        try {
            ClipboardManager cm =
                    (ClipboardManager) ctx.getSystemService(
                            Context.CLIPBOARD_SERVICE);
            if (cm == null || cm.getPrimaryClip() == null
                    || cm.getPrimaryClip().getItemCount() <= 0) {
                return null;
            }
            CharSequence cs = cm.getPrimaryClip().getItemAt(0)
                    .coerceToText(ctx);
            return cs == null ? null : cs.toString().trim();
        } catch (Throwable t) {
            return null;
        }
    }

    /** 剪贴板取色 (v37 long 口径 parseColorBroadL; 无文本 = -1) */
    private long clipboardColorL() {
        String s = clipRawText();
        return (s == null || s.length() == 0)
                ? -1L : Palette.parseColorBroadL(s);
    }

    /** 点缀芯片行 (无 + 二十八宿, 横向滚动; 样式属内, 纹路下层) */
    private View decorChipRow() {
        LinearLayout wrap = new LinearLayout(ctx);
        wrap.setOrientation(LinearLayout.HORIZONTAL);
        wrap.setGravity(Gravity.CENTER_VERTICAL);
        wrap.addView(vLabelCol("点缀"), new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        HorizontalScrollView hs = scrollWrap("decor");
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.addView(glyphChip(2, -1, new Runnable() {
            @Override
            public void run() {
                host.onPanelModelChanged();
            }
        }));
        for (int m = 0; m < DecorEngine.MANSION_NAMES.length; m++) {
            final int mi = m;
            row.addView(glyphChip(2, mi, new Runnable() {
                @Override
                public void run() {
                    host.onPanelModelChanged();
                }
            }));
        }
        hs.addView(row, new HorizontalScrollView.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        wrap.addView(hs, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        return wrap;
    }

    /** 横向滚动容器 (记忆滚动位置: 选取后重建不回弹到最左) */
    private HorizontalScrollView scrollWrap(final String key) {
        HorizontalScrollView hs = new HorizontalScrollView(ctx);
        hs.setHorizontalScrollBarEnabled(false);
        hs.setOnScrollChangeListener(new View.OnScrollChangeListener() {
            @Override
            public void onScrollChange(View v, int x, int y, int ox, int oy) {
                chipScroll.put(key, x);
            }
        });
        final Integer sx = chipScroll.get(key);
        if (sx != null && sx > 0) {
            hs.post(new Runnable() {
                @Override
                public void run() {
                    hs.scrollTo(sx, 0);
                }
            });
        }
        return hs;
    }

    /** 风格芯片行 (10 式, 徽章 = 当前形状走真实管线) */
    private View styleChipRow() {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.addView(vLabelCol("风格"), new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        for (int i = 0; i < Prefs.STYLE_COUNT; i++) {
            final int idx = i;
            // 10 式等分一屏: 芯片 26dp (随屏宽自适应, 不横向溢出)
            row.addView(glyphChip(3, idx, new Runnable() {
                @Override
                public void run() {
                    host.onPanelModelChanged();
                }
            }, 26), new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }
        return row;
    }

    /** 形状芯片行 (18 式, 横向滚动) */
    private View shapeChipRow() {
        LinearLayout wrap = new LinearLayout(ctx);
        wrap.setOrientation(LinearLayout.HORIZONTAL);
        wrap.setGravity(Gravity.CENTER_VERTICAL);
        wrap.addView(vLabelCol("形状"), new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        HorizontalScrollView hs = scrollWrap("shape");
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        for (int i = 0; i < Prefs.SHAPE_COUNT; i++) {
            final int idx = i;
            row.addView(glyphChip(0, idx, new Runnable() {
                @Override
                public void run() {
                    host.onPanelModelChanged();
                }
            }));
        }
        hs.addView(row, new HorizontalScrollView.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        wrap.addView(hs, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        return wrap;
    }

    /**
     * 路径芯片行 (v42: 轮盘连接图标的线; 样式属, 轮盘引擎专属; 横向滚动)。
     * 芯片 = 44dp 小画布画一段三折管道 (当前选中样式真实管线, 随页色)。
     */
    private View pipeChipRow() {
        LinearLayout wrap = new LinearLayout(ctx);
        wrap.setOrientation(LinearLayout.HORIZONTAL);
        wrap.setGravity(Gravity.CENTER_VERTICAL);
        wrap.addView(vLabelCol("路径"), new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        HorizontalScrollView hs = scrollWrap("pipe");
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        for (int i = 0; i < CityKit.PIPE_COUNT; i++) {
            final int idx = i;
            LinearLayout chip = new LinearLayout(ctx);
            chip.setOrientation(LinearLayout.VERTICAL);
            chip.setGravity(Gravity.CENTER);
            chip.setPadding(dp(3), dp(4), dp(3), dp(4));
            boolean sel = Prefs.pipeStyle() == idx;
            if (sel) {
                chip.setBackground(new Widgets.SmearMask(cardBg, dark == 1));
            }
            chip.addView(new PipeChipView(ctx, idx, pageColor),
                    new LinearLayout.LayoutParams(dp(44), dp(44)));
            TextView name = Widgets.text(ctx, CityKit.PIPE_NAMES[idx], 10,
                    sel ? Widgets.REF_BLUE : sub, sel);
            name.setGravity(Gravity.CENTER);
            chip.addView(name, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
            chip.setOnClickListener(new OnClickListener() {
                @Override
                public void onClick(View v) {
                    Prefs.pipeStyle(idx);
                    host.onPanelModelChanged();
                    rebuild();
                }
            });
            row.addView(chip);
        }
        hs.addView(row, new HorizontalScrollView.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        wrap.addView(hs, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        return wrap;
    }

    /** 管道芯片预览 (v42): 小画布画一段三折管道 (真实管线) */
    private static final class PipeChipView extends View {
        private final int style;
        private final int color;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

        PipeChipView(Context c, int style, int color) {
            super(c);
            this.style = style;
            this.color = color;
        }

        @Override
        protected void onDraw(Canvas cv) {
            float w = getWidth();
            float h = getHeight();
            if (w <= 0 || h <= 0) {
                return;
            }
            float[] pts = new float[]{
                    w * 0.10f, h * 0.80f, w * 0.40f, h * 0.28f,
                    w * 0.40f, h * 0.28f, w * 0.90f, h * 0.54f};
            android.graphics.Path route = new android.graphics.Path();
            route.moveTo(pts[0], pts[1]);
            route.lineTo(pts[2], pts[3]);
            route.lineTo(pts[4], pts[5]);
            route.lineTo(pts[6], pts[7]);
            float block = Math.min(w, h) * 0.34f;
            CityKit.drawPipe(cv, p, route, pts, block, color, -1, style);
        }
    }

    /** 纹路芯片行 (无 + 11 式, 横向滚动) */
    private View patternChipRow() {
        LinearLayout wrap = new LinearLayout(ctx);
        wrap.setOrientation(LinearLayout.HORIZONTAL);
        wrap.setGravity(Gravity.CENTER_VERTICAL);
        wrap.addView(vLabelCol("纹路"), new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        HorizontalScrollView hs = scrollWrap("pattern");
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        for (int i = 0; i <= Prefs.PATTERN_COUNT; i++) {
            final int idx = i;
            row.addView(glyphChip(1, idx, new Runnable() {
                @Override
                public void run() {
                    host.onPanelModelChanged();
                }
            }));
        }
        hs.addView(row, new HorizontalScrollView.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        wrap.addView(hs, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        return wrap;
    }

    private LinearLayout optionRow(String name) {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.addView(vLabelCol(name), new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        return row;
    }

    /** v37: 分界九方位选项行已随该栏整体移除 (mapRegionRow 废止) */

    /** 选项框 (参照 1:1): 选中 = 粗蓝外环 + 环内抹痕; 未选中 = 透明底 */
    private LinearLayout blockCell(View block, String name, boolean sel) {
        LinearLayout cell = new LinearLayout(ctx);
        cell.setOrientation(LinearLayout.VERTICAL);
        cell.setGravity(Gravity.CENTER);
        cell.setPadding(dp(12), dp(8), dp(12), dp(6));
        if (sel) {
            cell.setBackground(new Widgets.SmearMask(cardBg, dark == 1, dp(22),
                    true, dp(3.2f)));
        } else {
            cell.setBackground(null);
        }
        cell.addView(block, new LinearLayout.LayoutParams(dp(46), dp(46)));
        TextView tv = Widgets.text(ctx, name, 12, sel ? Widgets.REF_BLUE : sub, sel);
        tv.setPadding(dp(2), dp(3), dp(2), 0);
        cell.addView(tv, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        return cell;
    }

    private LinearLayout.LayoutParams cellLp() {
        return new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
    }

    private TextView pillButton(String s, int color, int textColor) {
        TextView tv = Widgets.text(ctx, s, 13, textColor, true);
        tv.setPadding(dp(12), dp(7), dp(12), dp(7));
        tv.setBackground(Widgets.roundBg((color & 0x00FFFFFF) | 0x22000000, dp(10)));
        return tv;
    }

    /** 图形芯片 (风格/形状/纹路/宿象), 带 10sp 名称; 风格/形状芯片 = 页色 (随页变色),
     *  纹路/点缀 = 固定墨色 (图示版); 选中底 = 抹痕 (无环) */
    private View glyphChip(final int kind, final int idx, final Runnable after) {
        return glyphChip(kind, idx, after, 44);
    }

    /** @param sizeDp 芯片画布边长 (风格行 26dp 等分一屏; 其余 44dp 横向滚动) */
    private View glyphChip(final int kind, final int idx, final Runnable after,
                           int sizeDp) {
        LinearLayout chip = new LinearLayout(ctx);
        chip.setOrientation(LinearLayout.VERTICAL);
        chip.setGravity(Gravity.CENTER);
        chip.setPadding(dp(sizeDp <= 30 ? 1 : 3), dp(4), dp(sizeDp <= 30 ? 1 : 3), dp(4));
        boolean sel;
        if (kind == 0) {
            sel = Prefs.iconStyle() == idx;
        } else if (kind == 1) {
            sel = Prefs.pattern() == idx;
        } else if (kind == 3) {
            sel = Prefs.iconStyle2() == idx;
        } else {
            sel = Prefs.decor() == idx + 1;
        }
        if (sel) {
            chip.setBackground(new Widgets.SmearMask(cardBg, dark == 1));
        }
        Widgets.GlyphChip cv = new Widgets.GlyphChip(ctx, kind, idx, sel, dark,
                pageColor);
        chip.addView(cv, new LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp)));
        String nm;
        if (kind == 0) {
            nm = Glyphs.SHAPE_NAMES[idx];
        } else if (kind == 1) {
            nm = Glyphs.PATTERN_NAMES[idx];
        } else if (kind == 3) {
            nm = Glyphs.STYLE_NAMES[idx];
        } else {
            nm = idx < 0 ? "无" : DecorEngine.MANSION_NAMES[idx];
        }
        TextView name = Widgets.text(ctx, nm, 10, sel ? Widgets.REF_BLUE : sub, sel);
        name.setGravity(Gravity.CENTER);
        chip.addView(name, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        chip.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                if (kind == 0) {
                    Prefs.iconStyle(idx);
                    AppRepo.invalidate();
                } else if (kind == 1) {
                    Prefs.pattern(idx);
                } else if (kind == 3) {
                    Prefs.iconStyle2(idx);
                    AppRepo.invalidate();
                } else {
                    Prefs.decor(idx + 1);
                }
                // v20: 形状/纹路/风格变更走结构刷新路径 (与滑杆同链路:
                // dock + 全量重排 + 图标重绘), 修切换后图标不渲染/消失
                if (kind == 2) {
                    host.onPanelModelChanged();
                } else {
                    host.onPanelStructureChanged();
                }
                rebuild();
            }
        });
        return chip;
    }

    // ---------- 繁项页: 备份 (上层) / 字体 (下层) ----------

    private void buildMiscPage() {
        // 引擎 (最上层): 面板 / 轮盘 两张可选卡片 (图示复刻)
        LinearLayout engBody = new LinearLayout(ctx);
        engBody.setOrientation(LinearLayout.VERTICAL);
        LinearLayout cardRow = new LinearLayout(ctx);
        cardRow.setOrientation(LinearLayout.HORIZONTAL);
        final EngineViews.ModeCard panelCard = new EngineViews.ModeCard(ctx, 0);
        panelCard.setSelected(Prefs.engineMode() == 0);
        LinearLayout.LayoutParams pclp = new LinearLayout.LayoutParams(0, dp(104), 1f);
        pclp.rightMargin = dp(6);
        cardRow.addView(panelCard, pclp);
        final EngineViews.ModeCard wheelCard = new EngineViews.ModeCard(ctx, 1);
        wheelCard.setSelected(Prefs.engineMode() == 1);
        LinearLayout.LayoutParams wclp = new LinearLayout.LayoutParams(0, dp(104), 1f);
        wclp.leftMargin = dp(6);
        cardRow.addView(wheelCard, wclp);
        panelCard.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                Prefs.engineMode(0);
                host.onPanelStructureChanged();
                rebuild();
            }
        });
        wheelCard.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                Prefs.engineMode(1);
                host.onPanelStructureChanged();
                rebuild();
            }
        });
        engBody.addView(cardRow, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(104)));
        TextView engHint = Widgets.text(ctx,
                Prefs.engineMode() == 1 ? "轮盘视图 (主页面板已切换)" : "面板视图",
                11, sub, false);
        engHint.setPadding(dp(2), dp(4), dp(2), dp(4));
        engBody.addView(engHint, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        if (Prefs.engineMode() == 0) {
            EngineViews.PanelPreview pv = new EngineViews.PanelPreview(ctx);
            pv.setData(Prefs.curTab(), Prefs.matrixRows(), Prefs.matrixCols(),
                    Prefs.pageColor(ctx, Prefs.curTab()));
            // v27: 引擎预览标签 (主屏变化时 refreshEnginePreview 定位刷新)
            pv.setTag("enginePreview");
            engBody.addView(pv, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(150)));
        } else {
            final EngineViews.Wheel wheel = new EngineViews.Wheel(ctx);
            wheel.setThemeColors(pageColor, rightColor);
            wheel.setListener(new EngineViews.Wheel.Listener() {
                @Override
                public void onPageChanged(int page) {
                    host.onPanelStructureChanged();
                }

                @Override
                public void onAddRequested() {
                    host.requestAddShortcut();
                }
            });
            engBody.addView(wheel, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(220)));
            // v27: 引擎预览标签
            wheel.setTag("enginePreview");
            TextView knead = Widgets.text(ctx,
                    "挼一下: 拖拽方块可拉伸各块间距, 连线随之变形",
                    10.5f, sub, false);
            knead.setPadding(dp(2), dp(2), dp(2), dp(4));
            engBody.addView(knead, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        content.addView(section("引擎", engBody), secLp());

        // 字体 (中层)
        buildFontSection();

        // AI 接口 (v41: 字体之下, 备份之上)
        buildAiSection();

        // 备份 (最下层)
        buildBackupSection();

        // 最近异常 (未捕获异常落盘首行, 便于反馈定位; 点按看全文/复制)
        String crash = PanelApp.lastCrashLine(ctx);
        if (crash.length() > 0) {
            TextView crashTv = Widgets.text(ctx, "最近异常: " + crash, 10.5f,
                    0xFFB00020, false);
            crashTv.setPadding(dp(6), dp(2), dp(6), dp(2));
            crashTv.setOnClickListener(new OnClickListener() {
                @Override
                public void onClick(View v) {
                    showCrashDialog();
                }
            });
            content.addView(crashTv, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        // 版本行 (括号内数字与版本号对齐, 不再显示构建码)
        try {
            String vn = ctx.getPackageManager()
                    .getPackageInfo(ctx.getPackageName(), 0).versionName;
            TextView ver = Widgets.text(ctx, "舷窗 " + vn, 10.5f, sub, false);
            ver.setGravity(Gravity.CENTER);
            ver.setPadding(dp(6), dp(8), dp(6), dp(2));
            content.addView(ver, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
        } catch (Throwable t) {
            // 不崩
        }
    }

    /** 最近异常全文 (可复制, 便于反馈定位) */
    private void showCrashDialog() {
        String txt = PanelApp.readCrash(ctx);
        if (txt == null || txt.trim().length() == 0) {
            host.toast("没有异常记录");
            return;
        }
        TextView tv = new TextView(ctx);
        tv.setText(txt);
        tv.setTextSize(10.5f);
        tv.setTextColor(fg);
        tv.setTextIsSelectable(true);
        tv.setPadding(dp(14), dp(10), dp(14), dp(6));
        ScrollView sc = new ScrollView(ctx);
        sc.addView(tv, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        new android.app.AlertDialog.Builder(ctx,
                android.R.style.Theme_DeviceDefault_Dialog_NoActionBar)
                .setTitle("最近异常 (全文)")
                .setView(sc)
                .setPositiveButton("复制", new android.content.DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(android.content.DialogInterface d, int w) {
                        try {
                            ClipboardManager cm = (ClipboardManager) ctx.getSystemService(
                                    Context.CLIPBOARD_SERVICE);
                            cm.setPrimaryClip(ClipData.newPlainText("xc_crash",
                                    PanelApp.readCrash(ctx)));
                            host.toast("已复制异常全文");
                        } catch (Throwable t) {
                            host.toast("复制失败");
                        }
                    }
                })
                .setNegativeButton("关闭", null)
                .show();
    }

    /**
     * 引擎预览实时跟随 (v27): 主屏轮盘转动/内外圈滑杆拖动时, 繁项页的
     * 引擎预览即时刷新 (不再等页签重建) —— 预览图与主屏 1:1 同步,
     * 修 "外圈调小不生效 / 轮盘转动预览不跟" 类反馈的观感问题。
     */
    public void refreshEnginePreview() {
        try {
            View v = findTagged(content, "enginePreview");
            if (v instanceof EngineViews.Wheel) {
                EngineViews.Wheel w = (EngineViews.Wheel) v;
                int pc = Prefs.pageColor(ctx, Prefs.curTab());
                w.setThemeColors(pc, PanelRoot.rightColorOf(ctx, pc,
                        Prefs.curTab()));
                w.refreshPage();
            } else if (v instanceof EngineViews.PanelPreview) {
                ((EngineViews.PanelPreview) v).setData(Prefs.curTab(),
                        Prefs.matrixRows(), Prefs.matrixCols(),
                        Prefs.pageColor(ctx, Prefs.curTab()));
            }
        } catch (Throwable t) {
            // 不崩 (预览刷新失败不影响主屏)
        }
    }

    /** 递归找带标签的子视图 (enginePreview 定位用) */
    private static View findTagged(ViewGroup g, String tag) {
        for (int i = 0; i < g.getChildCount(); i++) {
            View c = g.getChildAt(i);
            if (tag.equals(c.getTag())) {
                return c;
            }
            if (c instanceof ViewGroup) {
                View r = findTagged((ViewGroup) c, tag);
                if (r != null) {
                    return r;
                }
            }
        }
        return null;
    }

    /** 备份属 (SAF 自定义文件 备份/恢复; v41 剪贴板通道移除) */
    private void buildBackupSection() {
        LinearLayout bkBody = new LinearLayout(ctx);
        bkBody.setOrientation(LinearLayout.VERTICAL);
        final TextView st = Widgets.text(ctx,
                "备份到自定义文件 (含图标) · 恢复自选文件", 11, sub, false);
        st.setPadding(dp(6), dp(2), dp(6), dp(8));
        bkBody.addView(st, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        bkBody.addView(buttonRow(new String[]{"备份", "恢复"},
                new Runnable[]{new Runnable() {
                    @Override
                    public void run() {
                        backup();
                    }
                }, new Runnable() {
                    @Override
                    public void run() {
                        restore();
                    }
                }}), rowLp());
        // v41: 剪贴板导出/导入 按反馈移除 (备份属只留 备份/恢复 两个文件
        // 通道; 剪贴板多级压缩通道随之退役)
        // v30: 「导入旧档」按反馈移除 (旧档解析管线保留在 AppRepo 内)
        // 旧版启动器 .xml 恢复栏已按需求移除 (v11)
        content.addView(section("备份", bkBody), secLp());
    }

    /**
     * 字体属 (v20 累加制): 系统/黑体/宋体/等宽 + 已导入自设字体逐款成项
     * (以字体名显示), 末位恒 "自设…" = 再导入下一款 (不再替换首次导入)。
     */
    private void buildFontSection() {
        LinearLayout fontBody = new LinearLayout(ctx);
        fontBody.setOrientation(LinearLayout.VERTICAL);
        String[] imported = FontKit.importedNames();
        int sel = Prefs.font();
        String curName;
        if (sel < 4) {
            curName = new String[]{"系统", "黑体", "宋体", "等宽"}[Math.max(0,
                    Math.min(3, sel))];
        } else {
            String nm = sel - 4 < imported.length ? imported[sel - 4] : null;
            curName = nm != null ? nm : "自设";
        }
        TextView cur = Widgets.text(ctx, "当前：" + curName, 13, sub, false);
        cur.setPadding(dp(6), dp(2), dp(6), dp(6));
        fontBody.addView(cur);
        // v45: 预设只留 系统/黑体/宋体/等宽, 自设字体从索引 4 起
        String[] names = new String[5 + imported.length];
        names[0] = "系统";
        names[1] = "黑体";
        names[2] = "宋体";
        names[3] = "等宽";
        for (int i = 0; i < imported.length; i++) {
            names[4 + i] = imported[i];
        }
        names[names.length - 1] = "自设";
        int selIdx = sel <= 3 ? sel : Math.min(names.length - 2, sel);
        Widgets.SegRow fs = new Widgets.SegRow(ctx, names,
                Math.max(0, Math.min(names.length - 1, selIdx)), fg, sub, accent);
        fs.setOnPick(new Widgets.SegRow.OnPick() {
            @Override
            public void onPick(int idx) {
                if (idx == names.length - 1) {
                    // 再点自设 = 导入下一款 (累加, 不替换)
                    host.requestPickFont();
                    return;
                }
                Prefs.font(idx);
                FontKit.applyTree(SettingsSheet.this);
                AppRepo.invalidate();
                host.onPanelModelChanged();
                rebuild();
            }
        });
        // 侧栏模式面板较窄: 字体选项横向可滚, 等宽/自设不再被挤出
        HorizontalScrollView fhs = new HorizontalScrollView(ctx);
        fhs.setHorizontalScrollBarEnabled(false);
        fhs.addView(fs, new HorizontalScrollView.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        fontBody.addView(fhs, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        content.addView(section("字体", fontBody), secLp());
    }

    // ================= 备份 / 恢复 (Download/xuanchuangbackup.json) =================

    /** 默认备份路径 (公开 Download 目录) */
    public static final String BACKUP_NAME = "xuanchuangbackup.json";
    public static final String BACKUP_DISPLAY =
            "/storage/emulated/0/Download/" + BACKUP_NAME;

    /** API < 29: 直写公开 Download 目录 */
    private File backupFile() {
        File dir = Environment.getExternalStoragePublicDirectory(
                Environment.DIRECTORY_DOWNLOADS);
        if (dir != null) {
            dir.mkdirs();
        }
        return new File(dir, BACKUP_NAME);
    }

    /** API >= 29: MediaStore 写入公开 Download (同名覆盖) */
    private boolean backupViaMediaStore(String json) {
        try {
            ContentResolver resolver = ctx.getContentResolver();
            ContentValues cv = new ContentValues();
            cv.put(MediaStore.MediaColumns.DISPLAY_NAME, BACKUP_NAME);
            cv.put(MediaStore.MediaColumns.MIME_TYPE, "application/json");
            cv.put(MediaStore.MediaColumns.RELATIVE_PATH, "Download");
            Uri uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, cv);
            if (uri == null) {
                return false;
            }
            OutputStream os = resolver.openOutputStream(uri, "w");
            if (os == null) {
                return false;
            }
            os.write(json.getBytes(Charset.forName("UTF-8")));
            os.flush();
            os.close();
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    /** API >= 29: MediaStore 读取 Download 下同名文件 (无则 null) */
    private String readViaMediaStore() {
        try {
            ContentResolver resolver = ctx.getContentResolver();
            android.database.Cursor cr = resolver.query(
                    MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                    new String[]{MediaStore.MediaColumns._ID},
                    MediaStore.MediaColumns.DISPLAY_NAME + "=?",
                    new String[]{BACKUP_NAME}, null);
            if (cr == null || !cr.moveToFirst()) {
                if (cr != null) {
                    cr.close();
                }
                return null;
            }
            long id = cr.getLong(0);
            cr.close();
            Uri uri = Uri.withAppendedPath(
                    MediaStore.Downloads.EXTERNAL_CONTENT_URI, String.valueOf(id));
            InputStream in = resolver.openInputStream(uri);
            if (in == null) {
                return null;
            }
            java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) {
                bo.write(buf, 0, n);
            }
            in.close();
            return new String(bo.toByteArray(), Charset.forName("UTF-8"));
        } catch (Throwable t) {
            return null;
        }
    }

    private void backup() {
        try {
            host.requestBackup();
        } catch (Throwable t) {
            host.toast("备份失败: " + t.getMessage());
        }
    }

    private void restore() {
        try {
            host.requestRestore();
        } catch (Throwable t) {
            host.toast("恢复失败: " + t.getMessage());
        }
    }

    // ---------- 繁项页: AI 接口 (v41; 字体之下, 备份之上) ----------

    /**
     * AI 接口属 (v41): OpenAI 兼容 chat/completions —— 接口地址 (填到 /v1
     * 为止) / 密钥 (Bearer, 本地中转可留空; 只存本机不进备份) / 模型
     * (手填, 或 "获取模型列表" 从 /models 拉取后点选)。供 网址描述 AI 生成
     * 与 文本选择菜单 "AI打开" 共用; 输入即存, 无需保存钮。
     */
    private void buildAiSection() {
        LinearLayout body = new LinearLayout(ctx);
        body.setOrientation(LinearLayout.VERTICAL);
        TextView st = Widgets.text(ctx,
                "OpenAI 兼容接口 · 地址填到 /v1 为止 · 密钥只存本机 (不进备份)",
                11, sub, false);
        st.setPadding(dp(6), dp(2), dp(6), dp(6));
        body.addView(st, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        final EditText etBase = aiField("接口地址, 如 https://api.openai.com/v1",
                Prefs.aiBase(), false);
        final EditText etKey = aiField("密钥 (Bearer; 本地中转可留空)",
                Prefs.aiKey(), true);
        final EditText etModel = aiField("模型名, 如 gpt-4o-mini",
                Prefs.aiModel(), false);
        etBase.addTextChangedListener(aiSaver(0));
        etKey.addTextChangedListener(aiSaver(1));
        etModel.addTextChangedListener(aiSaver(2));
        body.addView(aiLabeled("地址", etBase), rowLp());
        body.addView(aiLabeled("密钥", etKey), rowLp());
        body.addView(aiLabeled("模型", etModel), rowLp());
        body.addView(buttonRow(new String[]{"获取模型列表"},
                new Runnable[]{new Runnable() {
                    @Override
                    public void run() {
                        fetchAiModels(etModel);
                    }
                }}), rowLp());
        TextView state = Widgets.text(ctx,
                AiKit.configured() ? "已配置模型: " + Prefs.aiModel()
                        : "未配置 (网址描述 AI 生成 / 文本菜单 AI打开 暂不可用)",
                10.5f, sub, false);
        state.setPadding(dp(6), dp(2), dp(6), dp(2));
        body.addView(state, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        content.addView(section("AI 接口", body), secLp());
    }

    /** 属名 + 输入框 横排 (AI 接口属) */
    private View aiLabeled(String name, EditText et) {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        TextView lb = Widgets.text(ctx, name, 13, fg, false);
        lb.setGravity(Gravity.CENTER);
        lb.setMinWidth(dp(34));
        row.addView(lb, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        row.addView(et, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        return row;
    }

    /** AI 接口输入框 (面板字色, 圆角底, 单行; 密钥 = 可见密码态免联想) */
    private EditText aiField(String hint, String value, boolean secret) {
        EditText et = new EditText(ctx);
        et.setSingleLine(true);
        et.setTextSize(13);
        et.setTextColor(fg);
        et.setHintTextColor(sub);
        et.setHint(hint);
        et.setText(value == null ? "" : value);
        et.setPadding(dp(10), dp(7), dp(10), dp(7));
        et.setBackground(Widgets.roundBg((fg & 0x00FFFFFF) | 0x0F000000, dp(10)));
        et.setInputType(secret
                ? (InputType.TYPE_CLASS_TEXT
                        | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD)
                : (InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI));
        et.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_DONE);
        return et;
    }

    /** 输入即存 (0 地址 / 1 密钥 / 2 模型) */
    private TextWatcher aiSaver(final int which) {
        return new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {
            }

            @Override
            public void onTextChanged(CharSequence s, int a, int b, int c) {
            }

            @Override
            public void afterTextChanged(Editable e) {
                String v = e == null ? "" : e.toString().trim();
                if (which == 0) {
                    Prefs.aiBase(v);
                } else if (which == 1) {
                    Prefs.aiKey(v);
                } else {
                    Prefs.aiModel(v);
                }
            }
        };
    }

    /** 拉取 /models 列表 (兼作连通测试): 成功弹单选列表, 点选即存为模型 */
    private void fetchAiModels(final EditText etModel) {
        if (Prefs.aiBase().length() == 0) {
            host.toast("请先填写接口地址");
            return;
        }
        host.toast("正在获取模型列表…");
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    final String[] models = AiKit.listModels();
                    post(new Runnable() {
                        @Override
                        public void run() {
                            if (models.length == 0) {
                                host.toast("接口未返回模型 (可手填模型名)");
                                return;
                            }
                            new android.app.AlertDialog.Builder(ctx,
                                    android.R.style.Theme_DeviceDefault_Dialog_NoActionBar)
                                    .setTitle("选择模型 (" + models.length + ")")
                                    .setItems(models,
                                            new DialogInterface.OnClickListener() {
                                                @Override
                                                public void onClick(DialogInterface d, int w) {
                                                    etModel.setText(models[w]);
                                                    Prefs.aiModel(models[w]);
                                                    host.toast("模型: " + models[w]);
                                                }
                                            })
                                    .setNegativeButton("取消", null)
                                    .show();
                        }
                    });
                } catch (final Throwable t) {
                    post(new Runnable() {
                        @Override
                        public void run() {
                            host.toast("获取失败: " + AiKit.brief(t));
                        }
                    });
                }
            }
        }).start();
    }

    private LinearLayout buttonRow(String[] names, final Runnable[] acts) {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        for (int i = 0; i < names.length; i++) {
            final Runnable act = acts[i];
            TextView b = pillButton(names[i], accent, fg);
            b.setPadding(dp(12), dp(9), dp(12), dp(9));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            lp.rightMargin = i == names.length - 1 ? 0 : dp(8);
            b.setOnClickListener(new OnClickListener() {
                @Override
                public void onClick(View v) {
                    act.run();
                }
            });
            row.addView(b, lp);
        }
        return row;
    }
}
