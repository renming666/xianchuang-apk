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
import android.view.MotionEvent;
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
 *   [纯色·面板] / 节气+自设图片 [纯色·轮盘], 分野 滑杆 [仅渐变]; 页作用域
 *   下另设 改名/页色 —— 自主页面板分页栏弹窗迁入);
 * - 选中选项框 = 参照抹痕 1:1 (浅色淡蓝云团 / 深色深蓝云团 + 粗蓝外环);
 * - 繁项: 引擎 / 字体 / 备份 (文件); v64: AI 接口属 按反馈整体移除;
 *   v41: 剪贴板导入导出移除;
 * - 芯片行横向滚动位置在重建后保持 (选取点缀不再回弹到最左)。
 * - v134: ①本面板 (与 添加窗口) 果冻边角入场 (Widgets.jellyIn); ②明度属
 *   撤 横屏两滑杆并排特例, 横竖屏恒纵向堆叠; ③说明属 点击/长按/划动 栏名
 *   改 GestureGlyph 图标 (准星/准星+外圈/左右箭头), 划动可视化第 2 页改
 *   场景 4 列表滚动 双∧∨; ④字体属 各字体名按各自字体渲染 (自设除外)。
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
    /** 芯片行横向滚动位置 (标签 -> x) */
    private final HashMap<String, Integer> chipScroll = new HashMap<String, Integer>();

    /** v55: 本次重建是否由切页签触发 (v71 起切页签恒回顶, 其余按锚点) */
    private boolean tabSwitch;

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
        // v72: 底部留白 28dp —— 末行 (节气滑块) 滚到底时完整露出
        content.setPadding(tabInset + dp(4), dp(4), dp(4), dp(28));
        scroller.addView(content, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        tabBar = new Widgets.TabBar(c, new String[]{LangKit.t("布局"), LangKit.t("美化"), LangKit.t("繁项")}, 1,
                fg, sub, accent, true);
        tabBar.setOnTab(new Widgets.TabBar.OnTab() {
            @Override
            public void onTab(int idx, boolean fromUser) {
                // v71: 切页签不再记忆/恢复各页滚动位置 —— 每页切换后恒从
                // 顶部显示 (旧版回该页上次位置, 出现自上而下回位过渡)
                tab = idx;
                tabSwitch = true;
                rebuild();
                tabSwitch = false;
                // v20: 切页签后同步刷新主面板; v30: 延后一拍 (新页布局就位
                // 后再重建网格, 应用列表图标恒在, 不再随切页签消失)
                // v49: 不再清图标渲染缓存 —— 切页签不改变任何图标模型, 清
                // 缓存只会令冷缓存逐格重绘 (图标集体消失数秒、行高坍成纯字、
                // 内容区上移); v49 缓存改存位图无绘制态, 热重建恒即时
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

    /**
     * v106: 选图/弹窗回归焦点后全量重算内容区 —— 过渡期量算的陈旧帧
     * (曾表现为 主题属 渐变色预览变白) 在此统一自愈; 与 PreviewChip
     * 自身 0 尺寸自愈 + previewCell 附着自愈 三层兜底。
     */
    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus && isOpen()) {
            post(new Runnable() {
                @Override
                public void run() {
                    try {
                        content.requestLayout();
                        content.invalidate();
                    } catch (Throwable tFocus) {
                        // 不崩
                    }
                }
            });
        }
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
        // v77: 滑杆颜色 = 底色栏生效色 (壁纸取色档 = 系统壁纸取色;
        // 自设色档 = 底色栏存的自设色) —— 比例属/明度属/主题属分野
        // 三处滑杆同源跟随, 不再恒取壁纸色, 也不取分页栏底色
        wallTint = rightColor;
        sysColor = Palette.systemSurface(ctx);
        if (tabBar != null) {
            tabBar.setColors(fg, sub, accent);
            // v45: 页签悬浮于滚动区左侧 (沉浸链路) —— 圆角面板底;
            // v72: 外围线框已取消, 只保留圆角底板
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
        rebuild();
        setVisibility(VISIBLE);
        setAlpha(0f);
        animate().alpha(1f).setDuration(140).start();
        // v134: 果冻边角入场 (反馈 "面板分页栏划动打开的两弹窗增加果冻
        // 边角入场动画") —— 设定面板贴顶, pivot 顶缘; 布局就位后启动
        post(new Runnable() {
            @Override
            public void run() {
                Widgets.jellyIn(SettingsSheet.this, mist(cardBg, 26), true, 640);
            }
        });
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
            removeCallbacks(lazyRebuild);
        } catch (Throwable t) {
            // 不崩
        }
        super.onDetachedFromWindow();
    }

    /** v72: 滑杆拖动期间不逐帧重建整页 —— 只即时刷新主面板, 设定面板
     *  内容延后合并重建 (140ms 内连续拖动只重建一次), 消除拖杆/滚动卡顿 */
    private boolean suppressRebuild;

    private final Runnable lazyRebuild = new Runnable() {
        @Override
        public void run() {
            rebuild();
        }
    };

    private void scheduleLazyRebuild() {
        removeCallbacks(lazyRebuild);
        postDelayed(lazyRebuild, 140);
    }

    public void refresh() {
        if (suppressRebuild) {
            scheduleLazyRebuild();
            return;
        }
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

    /**
     * v76: 高度贴内容 —— 量内容实高, 面板底缘收到内容底 (不再恒拉到
     * 沉底轮盘盘顶)。旧口径 (resize 到 wheelSheetAvail) 在新版页签式
     * 设定面板下每页内容少, 面板底部长出大片空白带, 正好盖住沉底轮盘
     * 的盘顶与 刻1 刻名 (真机截图: 刻1 不见、盘顶被切)。现收到底缘贴
     * 内容, 轮盘盘顶/刻名完整露出; 上限仍为 availH —— 内容超高 (美化/
     * 繁项页) 时维持上限, 面板内滚动; 量不出实高时回落旧口径。
     * 轮盘沉底位只贴自身公式 (盘底贴屏), 不随面板底缘移动, 面板收矮
     * 后盘顶区域让出 = 空白遮挡的根治。
     */
    public void resizeToContent(int availH) {
        int ch = -1;
        try {
            int w = getWidth() > 0 ? getWidth()
                    : ctx.getResources().getDisplayMetrics().widthPixels;
            content.measure(View.MeasureSpec.makeMeasureSpec(w,
                    View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.UNSPECIFIED);
            ch = content.getMeasuredHeight();
        } catch (Throwable t) {
            ch = -1;
        }
        if (ch <= 0) {
            resize(availH);
            return;
        }
        resize(Math.min(availH, ch + dp(6)));
    }

    /** 宿主设定页签宽度 (侧栏模式: 面板拉窄, 置于窄条旁) */
    public void setSheetWidth(int w, int gravity, int leftMargin, int rightMargin) {
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) getLayoutParams();
        if (lp == null) {
            return;
        }
        lp.width = w;
        // v92: gravity = BOTTOM 时面板贴宿主底部 (横屏轮盘设定面板
        // 满宽沉底横条), 其余恒 TOP 拼接 (v88 原语义)
        lp.gravity = gravity == Gravity.BOTTOM
                ? Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL
                : Gravity.TOP | gravity;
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
        // v98: 各属蒙版回归 v85 —— 面板底壁纸色着色 26% (v85 附图实测), v86 的
        // 饱和度增强撤除 (mist 内), 深艳蒙版回 v85 浅蒙版
        setBackground(Widgets.roundBg(mist(cardBg, 26), 0));
        tabBar.select(tab, false);
        // v55: 滚动锚定 —— 重建前记下视口顶端所在子块与其偏移, 重建后把同一
        // 子块放回原位 (主题属切换令上方区块高度变化时, 内容区不再整体上跳);
        // v71: 切页签不回该页记忆位 —— 恒从顶部显示, 且同步先清滚动位
        // (新页首帧即顶部, 不再出现自上而下的回位过渡)
        final int keepY = tabSwitch ? 0 : scroller.getScrollY();
        if (tabSwitch) {
            scroller.scrollTo(0, 0);
        }
        int anchorIdx = -1;
        int anchorDelta = 0;
        if (!tabSwitch) {
            for (int i = 0; i < content.getChildCount(); i++) {
                View ch = content.getChildAt(i);
                if (ch.getBottom() > keepY + dp(2)) {
                    anchorIdx = i;
                    anchorDelta = keepY - ch.getTop();
                    break;
                }
            }
        }
        content.removeAllViews();
        if (tab == 0) {
            try {
                buildLayoutPage();
            } catch (Throwable tBuild) {
                buildFailFallback(tBuild);
            }
        } else if (tab == 1) {
            try {
                buildBeautyPage();
            } catch (Throwable tBuild) {
                buildFailFallback(tBuild);
            }
        } else {
            try {
                buildMiscPage();
            } catch (Throwable tMisc) {
                buildFailFallback(tMisc);
            }
        }
        FontKit.applyTree(this);
        final int ai = anchorIdx;
        final int ad = anchorDelta;
        final int ky = Math.max(0, keepY);
        content.post(new Runnable() {
            @Override
            public void run() {
                try {
                    if (ai >= 0 && ai < content.getChildCount()) {
                        View ch = content.getChildAt(ai);
                        scroller.scrollTo(0, Math.max(0, ch.getTop() + ad));
                    } else {
                        scroller.scrollTo(0, ky);
                    }
                } catch (Throwable t) {
                    // 不崩
                }
            }
        });
        content.postDelayed(new Runnable() {
            @Override
            public void run() {
                imSuppress = false;
            }
        }, 80);
    }

    /** v77: 属页构建兜底 —— 任一属页构建异常不再空白/崩循环, 给出
     *  可见红字提示 (点按看最近异常全文, 便于反馈定位) */
    private void buildFailFallback(Throwable t) {
        try {
            TextView fb = Widgets.text(ctx,
                    LangKit.t("最近异常") + ": " + String.valueOf(t),
                    10.5f, 0xFFB00020, false);
            fb.setPadding(dp(6), dp(6), dp(6), dp(6));
            fb.setOnClickListener(new OnClickListener() {
                @Override
                public void onClick(View v) {
                    showCrashDialog();
                }
            });
            content.addView(fb, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
        } catch (Throwable tFb) {
            // 不崩
        }
    }

    // ---------- 布局页: 比例 / 方位 / 行列 (v6 属名版式) ----------

    private void buildLayoutPage() {
        boolean wheel = Prefs.engineMode() == 1;
        // v77: 横屏 = 设定面板紧凑排 (比例属滑杆一排 / 方位属两栏一排;
        // 与横屏侧栏应用列 2x3 宽排同口径)
        // v103: 按反馈 "横屏模式下不要多栏放一起" —— 撤销 v77 横屏紧凑排,
        // 横屏与竖屏同式竖排 (比例滑杆逐行 / 方位 主页·名称 各占一行),
        // 不再把多栏挤在一排
        boolean land = false;
        // 比例: 面板引擎 = 图/名/分 三滑杆; 轮盘引擎 (v27) = 图标滑杆 +
        // 内圈/外圈/分页 三杆 —— v26 独立「轮盘属」整段并入比例属
        // v77: 滑杆行先建成局部变量再入格 (横屏 2x2 直接建入目标容器,
        // 不再收集-清空-回填, 根绝 "child already has a parent")
        LinearLayout ratioBody = new LinearLayout(ctx);
        ratioBody.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams wlp = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        View rIcon = sliderRow(LangKit.t("图标"), Prefs.ratioIcon(), 0, 100,
                new Widgets.DualTrackSlider.OnProgress() {
                    @Override
                    public void onProgress(float v, boolean u) {
                        Prefs.ratioIcon(pct(v));
                        host.onPanelStructureChanged();
                    }
                });
        // v29: 前景占比 (双引擎共用) —— 前景图形在底板中的占比
        // (快捷方式前景 / 自设前景 / 轮盘同一合成自动同步);
        // v40: 范围 30..100 —— 前景恒不放大 (调前景图标不再变大)
        View rFg = sliderRow(LangKit.t("前景"), Prefs.fgRatio(), 30, 100,
                new Widgets.DualTrackSlider.OnProgress() {
                    @Override
                    public void onProgress(float v, boolean u) {
                        Prefs.fgRatio(pctR(v, 30, 100));
                        host.onPanelModelChanged();
                    }
                });
        if (!wheel) {
            View rName = sliderRow(LangKit.t("名称"), Prefs.ratioName(), 0, 100,
                    new Widgets.DualTrackSlider.OnProgress() {
                        @Override
                        public void onProgress(float v, boolean u) {
                            Prefs.ratioName(pct(v));
                            host.onPanelStructureChanged();
                        }
                    });
            View rPage = sliderRow(LangKit.t("分页"), Prefs.ratioPage(), 0, 100,
                    new Widgets.DualTrackSlider.OnProgress() {
                        @Override
                        public void onProgress(float v, boolean u) {
                            Prefs.ratioPage(pct(v));
                            host.onPanelStructureChanged();
                        }
                    });
            if (land) {
                // v77: 横屏 3x2 —— 比例属 2x2 (图标|前景 / 名称|分页)
                LinearLayout g1 = new LinearLayout(ctx);
                g1.setOrientation(LinearLayout.HORIZONTAL);
                g1.addView(rIcon, new LinearLayout.LayoutParams(wlp));
                g1.addView(rFg, new LinearLayout.LayoutParams(wlp));
                LinearLayout g2 = new LinearLayout(ctx);
                g2.setOrientation(LinearLayout.HORIZONTAL);
                g2.addView(rName, new LinearLayout.LayoutParams(wlp));
                g2.addView(rPage, new LinearLayout.LayoutParams(wlp));
                ratioBody.addView(g1, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT));
                ratioBody.addView(g2, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT));
            } else {
                ratioBody.addView(rIcon, rowLp());
                ratioBody.addView(rFg, rowLp());
                ratioBody.addView(rName, rowLp());
                ratioBody.addView(rPage, rowLp());
            }
        } else {
            // v27: 内圈/外圈 两滑杆 (原轮盘属两栏)
            // v34: 分页 (刻环远近) 滑杆按反馈移除 (刻环用固定值 90)
            // v37: 刻尺滑杆按反馈整体移除 (v35/v36 的 视角远近 实验废止)
            View rIn = sliderRow(LangKit.t("内圈"), Prefs.wheelInnerPct(), 30, 85,
                    new Widgets.DualTrackSlider.OnProgress() {
                        @Override
                        public void onProgress(float v, boolean u) {
                            Prefs.wheelInnerPct(pctR(v, 30, 85));
                            host.onPanelModelChanged();
                        }
                    });
            View rOut = sliderRow(LangKit.t("外圈"), Prefs.wheelOuterPct(), 80, 100,
                    new Widgets.DualTrackSlider.OnProgress() {
                        @Override
                        public void onProgress(float v, boolean u) {
                            Prefs.wheelOuterPct(pctR(v, 80, 100));
                            host.onPanelModelChanged();
                        }
                    });
            TextView wbHint = Widgets.text(ctx,
                    LangKit.t("内圈 = 盘心圆 / 外圈 = 盘底"), 10.5f,
                    sub, false);
            wbHint.setPadding(dp(2), dp(2), dp(2), dp(4));
            if (land) {
                LinearLayout g1 = new LinearLayout(ctx);
                g1.setOrientation(LinearLayout.HORIZONTAL);
                g1.addView(rIcon, new LinearLayout.LayoutParams(wlp));
                g1.addView(rFg, new LinearLayout.LayoutParams(wlp));
                LinearLayout g2 = new LinearLayout(ctx);
                g2.setOrientation(LinearLayout.HORIZONTAL);
                g2.addView(rIn, new LinearLayout.LayoutParams(wlp));
                g2.addView(rOut, new LinearLayout.LayoutParams(wlp));
                ratioBody.addView(g1, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT));
                ratioBody.addView(g2, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT));
                // v77 五轮: 备注独立一行 —— 不再挤占 内圈|外圈 行,
                // 内圈/外圈 与上层 图标|前景 同宽 (各占半行)
                ratioBody.addView(wbHint, rowLp());
            } else {
                ratioBody.addView(rIcon, rowLp());
                ratioBody.addView(rFg, rowLp());
                ratioBody.addView(rIn, rowLp());
                ratioBody.addView(rOut, rowLp());
                ratioBody.addView(wbHint, rowLp());
            }
        }
        content.addView(section(LangKit.t("比例"), ratioBody), secLp());

        // 方位: 主页 (居下/居左/居右) + 名称 (名称居下/名称居左/名称居右);
        // v27: 仅面板引擎显示 —— 轮盘引擎下方位属整体移除 (轮盘无方位概念)
        // 行列: 点数字 -> 数字框;
        // v27: 轮盘引擎只保留「刻」(行/列选项移除, 刻数 = 分页数);
        // v29 共用行列属转置 (按真机反馈纠正 v28): 行列属只有一份,
        // 侧栏显示 = 底栏转置 (底栏的行 = 侧栏的列, 反之亦然) —— 底栏
        // 4x2 切侧栏后 行/列 显示 2/4, 编辑侧栏行即改底栏列 (对应值),
        // 名称 行/列/页 固定不动; 网格物理排版同步转置 (PanelRoot)
        // v61: 行/列 数字框上限 4 (Prefs 读取钳 1..4 同口径)
        // v77: 行/列 显示 应用列表实占行列 (实有项数折行; 页内 6 项 x 2 列
        // = 行3列2, 配置的第 4 空行不再计入) —— 数字随当前页变化,
        // 点按编辑仍是配置值 (行/列/页 配置口径不变)
        LinearLayout mx = new LinearLayout(ctx);
        mx.setOrientation(LinearLayout.HORIZONTAL);
        mx.setGravity(Gravity.CENTER_VERTICAL);
        if (wheel) {
            mx.addView(matrixSlot(LangKit.t("刻"), 2, Prefs.pageCount()), slotLp());
        } else if (Prefs.homePos() != 0) {
            // 侧栏: 转置显示 (行 = 底栏列, 列 = 底栏行), 编辑对应值
            mx.addView(matrixSlot(LangKit.t("行"), 1, effListRows(
                    Prefs.matrixCols(), Prefs.matrixRows())), slotLp());
            mx.addView(matrixSlot(LangKit.t("列"), 0, Prefs.matrixRows()), slotLp());
            mx.addView(matrixSlot(LangKit.t("页"), 2, Prefs.pageCount()), slotLp());
        } else {
            mx.addView(matrixSlot(LangKit.t("行"), 0, effListRows(
                    Prefs.matrixRows(), Prefs.matrixCols())), slotLp());
            mx.addView(matrixSlot(LangKit.t("列"), 1, Prefs.matrixCols()), slotLp());
            mx.addView(matrixSlot(LangKit.t("页"), 2, Prefs.pageCount()), slotLp());
        }
        if (!wheel) {
            LinearLayout posBody = new LinearLayout(ctx);
            posBody.setOrientation(LinearLayout.VERTICAL);
            String[] homeNames = {LangKit.t("居下"), LangKit.t("居左"), LangKit.t("居右")};
            LinearLayout homeRow = optionRow(LangKit.t("主页"));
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
            String[] nameNames = {LangKit.t("居下"), LangKit.t("居左"), LangKit.t("居右")};
            LinearLayout nameRow = optionRow(LangKit.t("名称"));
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
            if (land) {
                // v77: 横屏紧凑 —— 主页栏与名称栏并排一排
                LinearLayout posRow = new LinearLayout(ctx);
                posRow.setOrientation(LinearLayout.HORIZONTAL);
                posRow.addView(homeRow, new LinearLayout.LayoutParams(0,
                        ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                posRow.addView(nameRow, new LinearLayout.LayoutParams(0,
                        ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                posBody.addView(posRow, rowLp());
            } else {
                posBody.addView(homeRow, rowLp());
                posBody.addView(nameRow, rowLp());
            }
            // v77 二轮: 横屏下 方位属与行列属不再并排一排 —— 各占
            // 一行 (与竖排同式); 横屏紧凑只保留 比例属 2x2 与
            // 方位属 主页|名称 并排
            content.addView(section(LangKit.t("方位"), posBody), secLp());
            // v50: 面板引擎保持 行列 (行/列/页 三槽)
            content.addView(section(LangKit.t("行列"), mx), secLp());
        } else {
            // v50: 轮盘引擎下该栏只剩 刻 —— 栏名改「刻数」 (不再叫 行列)
            content.addView(section(LangKit.t("刻数"), mx), secLp());
        }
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
     * 数字弹窗 (1..9 / 1..4): 行 = 纵向数字栈, 选中数字与芯片重合; 列/页 =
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
        // 行 / 列 最大 4 (v61: 旧 5 收回, 与 行列属 钳制同口径); 页 1..9
        final int maxV = kind == 2 ? 9 : 4;
        boolean vert = kind == 0;
        LinearLayout box = new LinearLayout(ctx);
        box.setOrientation(vert ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        box.setGravity(Gravity.CENTER);
        box.setPadding(dp(8), dp(8), dp(8), dp(8));
        box.setBackground(Widgets.roundBg(dark == 1 ? 0xFF2A2F36 : 0xFFF4F6F9, dp(18)));
        box.setElevation(dp(8));
        // v126: 页数格 = 已重命名的页名 (数字 1..9 撤, 反馈 "行列属'页'点开
        // 选择数字窗口1—9应该改为已经重命名的名称"); 页名长度不定, 整行
        // 放不下时横向滚动 (弹窗宽封顶 屏宽-12dp), 行/列 仍为数字直排
        LinearLayout cells = box;
        HorizontalScrollView hsv = null;
        if (kind == 2) {
            cells = new LinearLayout(ctx);
            cells.setOrientation(LinearLayout.HORIZONTAL);
            cells.setGravity(Gravity.CENTER);
        }
        final LinearLayout cellsF = cells;
        for (int v = 1; v <= maxV; v++) {
            final int vv = v;
            boolean on = v == curV;
            String cellText = String.valueOf(v);
            if (kind == 2) {
                // v126: 已有页 = 其页名 (自拟或默认 页N/ペN/one..nine);
                // 未开启页 = 默认页名 (新建后即此名, 旧档留名的照旧)
                cellText = Prefs.pageName(v - 1);
            }
            TextView t = Widgets.text(ctx, cellText, kind == 2 ? 15 : 16,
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
            if (kind == 2) {
                // v115: 页数数字加 "笔" 符号 —— 点笔 = 修改该页分页名称
                // (反馈 "行列属'页'数点击弹出的1—9窗口，数字上添加笔符号
                // (可以改变分页名称)")
                // v117: "笔"单独一栏 (反馈 "上层笔应该单独一栏") —— 数字
                // 一行, 笔另起一行居中放数字下方, 不再叠在数字右上角;
                // 未开启的页补等高占位, 整排所有数字高度一致
                // v119: 笔栏移到数字上层 (反馈 "笔应该在上层，不应该在
                // 下层") —— cell 内 上=笔、下=数字; 未开启的页占位随之
                // 移到上方, 整排高度仍一致
                final int pageIdx = v - 1;
                boolean has = v <= Prefs.pageCount();
                LinearLayout cell = new LinearLayout(ctx);
                cell.setOrientation(LinearLayout.VERTICAL);
                cell.setGravity(Gravity.CENTER_HORIZONTAL);
                if (has) {
                    FrameLayout penWrap = new FrameLayout(ctx);
                    Widgets.PenView pen = new Widgets.PenView(ctx);
                    pen.setInk(on ? Widgets.REF_BLUE : sub);
                    penWrap.addView(pen, new FrameLayout.LayoutParams(
                            dp(13), dp(13), Gravity.CENTER));
                    penWrap.setOnClickListener(new OnClickListener() {
                        @Override
                        public void onClick(View v2) {
                            dismissMatrixPicker();
                            showPageRename(pageIdx);
                        }
                    });
                    cell.addView(penWrap, new LinearLayout.LayoutParams(
                            dp(22), dp(17)));
                } else {
                    cell.addView(new View(ctx), new LinearLayout.LayoutParams(
                            1, dp(17)));
                }
                cell.addView(t, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT));
                cells.addView(cell, lp);
            } else {
                cells.addView(t, lp);
            }
            t.setOnClickListener(new OnClickListener() {
                @Override
                public void onClick(View v) {
                    applyValue(kind, vv);
                    dismissMatrixPicker();
                }
            });
        }
        if (kind == 2) {
            // v126: 页名行滚动容器 —— 9 格页名在窄屏 (竖屏) 放不下时横向
            // 滚动; 宽度按内容量取, 封顶 屏宽-12dp (定位仍按整窗居中芯片)
            hsv = new HorizontalScrollView(ctx);
            hsv.setHorizontalScrollBarEnabled(false);
            hsv.addView(cells, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
            cells.measure(View.MeasureSpec.makeMeasureSpec(0,
                            View.MeasureSpec.UNSPECIFIED),
                    View.MeasureSpec.makeMeasureSpec(0,
                            View.MeasureSpec.UNSPECIFIED));
            int needW = cells.getMeasuredWidth() + dp(16);
            // 封顶再扣弹窗自身左右内边距 16dp —— 整窗 (含内边距) 不超屏宽-12dp
            int maxW = getResources().getDisplayMetrics().widthPixels - dp(28);
            box.addView(hsv, new LinearLayout.LayoutParams(
                    Math.min(needW, maxW),
                    ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        final HorizontalScrollView hsvF = hsv;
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
                    // v126: 页名行初始滚到 当前页数对应格 (横屏 9 格全显,
                    // 竖屏放不下时当前格仍居中可见)
                    if (hsvF != null && hsvF.getWidth() > 0) {
                        View sv = cellsF.getChildAt(curV - 1);
                        if (sv != null) {
                            int tx = sv.getLeft() + sv.getWidth() / 2
                                    - hsvF.getWidth() / 2;
                            hsvF.scrollTo(Math.max(0, tx), 0);
                        }
                    }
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
     *  v55: 行/列变化改为 冻结页成员 + 只改视口 (不再 resliceOverflow) */
    private void applyValue(int kind, int v) {
        if (kind == 0) {
            // v55: 行列只改视口 —— 先按旧行列冻结各页成员 (增行列不从他页
            // 拉入应用, 减行列不把页尾项推到末页)
            AppRepo.freezePages(ctx);
            Prefs.matrixRows(Math.min(5, v));
        } else if (kind == 1) {
            AppRepo.freezePages(ctx);
            Prefs.matrixCols(Math.min(5, v));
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

    /** v85: 蒙版混色 —— 底色向壁纸色 (wallTint) 混入 ratio%:
     *  设定面板各属蒙版统一用壁纸色 (亮暗面板同式, 混后恒不透明)。
     *  v98: 撤除 v86 的饱和度增强 (x1.6 + 0.15) —— 增强使整体蒙版
     *  变深变艳, v85 的浅蒙版观感消失 (反馈 "各属线框内的蒙版取消,
     *  应与 v85 版本设定面板保持一致"); 回归 v85 原始混色: 原色
     *  直混, 面板底 26% / 属卡 13% (v85 附图实测比值)。 */
    private int mist(int base, int ratio) {
        int tint = wallTint;
        int br = (base >> 16) & 0xFF;
        int bg2 = (base >> 8) & 0xFF;
        int bb = base & 0xFF;
        int wr = (tint >> 16) & 0xFF;
        int wg = (tint >> 8) & 0xFF;
        int wb = tint & 0xFF;
        int r = br + (wr - br) * ratio / 100;
        int g = bg2 + (wg - bg2) * ratio / 100;
        int b = bb + (wb - bb) * ratio / 100;
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }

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
        // v98: 属卡蒙版回归 v85 口径 —— 撤 v86 饱和增强 (mist 内已改),
        // 属卡回 13% (v85 附图实测), 面板底 26%; 混后卡比底
        // 浅一档, 属名+各栏处蒙版可见 (与 v85 设定面板同观感)
        sec.setBackground(Widgets.roundBg(mist(cardBg, 13), dp(12)));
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
                    // v72: 拖动中抑制设定面板整页重建 (主面板仍即时跟手),
                    // 松手/停顿 140ms 后合并重建一次
                    suppressRebuild = true;
                    try {
                        cb.onProgress(v, true);
                    } finally {
                        suppressRebuild = false;
                    }
                    scheduleLazyRebuild();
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
        // v85: 轮盘 样式属·管道栏 按反馈移除 (屏幕视图同步不画管道,
        // 恒绘默认盘缠带)
        if (!wheel) {
            styleBody.addView(decorChipRow(), rowLp());
        }
        content.addView(section(LangKit.t("样式"), styleBody), secLp());

        // 明度: 主页 (面板不透明度; v129 按反馈 "明度属面板栏改为主页栏"
        // 由 面板 改回 主页 —— 与 布局属 主页方位 同名) / 分页 (签透明度);
        // v25 轮盘引擎只保留面板 (v34: 轮盘下同样生效)
        // v42: 曾加 轮盘 栏 —— v43 按反馈移除 (与 面板 效果重复, 轮盘
        // 不透明度随 面板 滑杆一体调节)
        // v134: 撤 v77 二轮的 横屏两滑杆并排一排 特例 (反馈 "横屏下设定
        // 面板明度属不应该两栏处于一条水平") —— 横竖屏恒 主页/分页
        // 纵向堆叠, 两杆各自通栏, 读序一致
        LinearLayout lumBody = new LinearLayout(ctx);
        lumBody.setOrientation(LinearLayout.VERTICAL);
        lumBody.addView(sliderRow(LangKit.t("主页"), Prefs.lumHome(), 0, 100,
                new Widgets.DualTrackSlider.OnProgress() {
                    @Override
                    public void onProgress(float v, boolean u) {
                        Prefs.lumHome(pct(v));
                        host.onPanelModelChanged();
                    }
                }), rowLp());
        if (!wheel) {
            lumBody.addView(sliderRow(LangKit.t("分页"), Prefs.lumPage(),
                    0, 100, new Widgets.DualTrackSlider.OnProgress() {
                        @Override
                        public void onProgress(float v, boolean u) {
                            Prefs.lumPage(pct(v));
                            host.onPanelModelChanged();
                        }
                    }), rowLp());
        }
        // 主题: v85 重构 —— 面板引擎 = 色域(渐变色/自设) + 分野;
        // 轮盘引擎 = 底色(节气/自设) + 节气滑块; 分页/刻度作用域栏移除
        buildThemeSection(content, wheel);
        // v85: 明度属移到 主题属 下层 (原在 样式 与 主题 之间)
        content.addView(section(LangKit.t("明度"), lumBody), secLp());
    }

    /** 主题作用域 (v31): -1 = 全局 (渐变/纯色全分页生效); v57: 轮盘引擎
     *  = 刻作用域 (刻N 对应页N); 页数缩水后回落全局 */
    private int scopeSel = -1;

    private int scopePage() {
        int n = Math.max(1, Prefs.pageCount());
        if (scopeSel >= 0 && scopeSel > n - 1) {
            return -1;
        }
        return scopeSel;
    }

    /** 色域写入 (作用域内): 全局 = 写全局并清空页覆写 (全分页生效); 页 = 只写该页覆写。
     *  v32: 切到 纯色 时底图档复位为 七曜·太阳 (不再按页色生成纯色底图);
     *  v34: 轮盘引擎切到 纯色 时默认 冀州 (轮盘底图栏无七曜, 恒有九州底图);
     *  v65: 九州已移除 —— 轮盘切 纯色 默认 节气 (17), 不再落冀州。 */
    private void applyThemeMode(int m) {
        int page = scopePage();
        if (page >= 0) {
            Prefs.pgThemeMode(page, m);
            if (m == 1) {
                // v65: 轮盘 刻作用域 切纯色 默认 节气; 面板仍复位 太阳
                Prefs.pgSolidTheme(page, Prefs.engineMode() == 1 ? 17 : 0);
            }
        } else {
            Prefs.themeMode(m);
            if (m == 1) {
                if (Prefs.engineMode() == 1) {
                    // v65: 轮盘纯色默认 节气 (17); 保留用户已选 自设 (7)
                    int st = Prefs.solidTheme();
                    if (st != 7 && st != 17) {
                        Prefs.solidTheme(17);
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

    /** v31 分页栏 (色域栏上层): 全局 = 渐变色/纯色 全分页生效; 页1..页N =
     *  该页单独主题 (N 随行列属选择的页数)。v57: 面板引擎 = "分页" (页1..页N),
     *  轮盘引擎 = "刻度" (刻1..刻N); 全局作用域下不挂 "笔" (无页可编),
     *  选中 页/刻 才在行末挂笔。 */
    private View pageScopeRow(String label, boolean tickMode) {
        LinearLayout row = optionRow(label);
        HorizontalScrollView hs = scrollWrap(tickMode ? "tkscope" : "pgscope");
        LinearLayout chips = new LinearLayout(ctx);
        chips.setOrientation(LinearLayout.HORIZONTAL);
        chips.setGravity(Gravity.CENTER_VERTICAL);
        int n = Math.max(1, Prefs.pageCount());
        // v72: 恢复 刻1..刻N 芯片 (逐刻显示对应节气名), 与旧版一致
        for (int i = -1; i < n; i++) {
            chips.addView(scopeChip(i, tickMode), new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        hs.addView(chips, new HorizontalScrollView.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        row.addView(hs, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        // v76: 主题属 “笔” (改名/页色) 按反馈移除 —— 编辑改在 繁项页·引擎属
        // 面板预览图进行 (点页签胶囊; 轮盘 = 预览下 “笔”), 主题属只留
        // 作用域芯片 (色域/底色/底图的目标选择)
        return row;
    }

    /** v61: 该刻实际盘底是否节气 (与轮盘刻名牌换名同口径:
     *  effThemeMode==1 且 effSolidTheme==17) */
    private boolean termTick(int page) {
        try {
            return Prefs.effThemeMode(page) == 1
                    && Prefs.effSolidTheme(page) == 17;
        } catch (Throwable t) {
            return false;
        }
    }

    /** 作用域芯片: 全局 = 蓝灰胶囊; 页 = 该页页色胶囊; 选中 = 粗蓝环 + 加粗
     *  v61: 轮盘刻度栏 芯片名 = 对应节气名 (该刻实际盘底为节气时, 逐刻取
     *  effTermIdx, 与 v58 轮盘刻名牌同口径); v77 四轮: 未用节气时 芯片名
     *  同步轮盘刻名 (该刻自定义分页名, 与轮盘刻名牌同口径) —— 轮盘引擎
     *  改 刻2 名为 "的" 后刻度栏跟着显示 "的", 不再停留 刻N; 默认页名
     *  (页N/ペ一N/oneN) 仍显示 刻N */
    private View scopeChip(final int page, boolean tickMode) {
        boolean sel = page == scopePage();
        String name;
        if (page < 0) {
            name = LangKit.t("全局");
        } else if (tickMode && termTick(page)) {
            name = TermArt.nameOf(Prefs.effTermIdx(page));
        } else if (tickMode) {
            // v77 四轮: 轮盘刻名 (自定义分页名) 同步刻度栏芯片
            String pn = Prefs.pageName(page);
            name = (pn != null && pn.length() > 0
                    && !Prefs.isDefaultPageName(pn))
                    ? pn : LangKit.f("刻{0}", page + 1);
        } else {
            name = Prefs.pageName(page);
        }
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
        TextView rename = pillButton(LangKit.t("改名"), accent, fg);
        rename.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                showPageRename(page);
            }
        });
        row.addView(rename, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        TextView color = pillButton(LangKit.t("页色"), accent, fg);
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
        TextView del = pillButton(LangKit.t("删除"), accent, fg);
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
            host.toast(LangKit.t("首页不可删除"));
            return;
        }
        String msg = LangKit.f(
                "删除 {0} ? 页内应用将一并移除, 其后各页依次前移。",
                Prefs.pageName(page));
        android.app.AlertDialog dlg = new android.app.AlertDialog.Builder(ctx,
                android.R.style.Theme_DeviceDefault_Dialog_NoActionBar)
                .setTitle(LangKit.t("删除分页"))
                .setMessage(msg)
                .setPositiveButton(LangKit.t("删除"), new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int w) {
                        if (Prefs.deletePage(page)) {
                            scopeSel = -1;
                            host.onPanelStructureChanged();
                            rebuild();
                            host.toast(LangKit.t("已删除该分页, 后续各页已前移"));
                        } else {
                            host.toast(LangKit.t("该分页无法删除"));
                        }
                    }
                })
                .setNegativeButton(LangKit.t("取消"), null)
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
                .setTitle(LangKit.f("改名 ({0})", Prefs.pageName(page)))
                .setView(root)
                .setPositiveButton(LangKit.t("确定"), new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int w) {
                        String s = et.getText().toString().trim();
                        if (s.length() > 0) {
                            Prefs.pageName(page, s);
                            host.onPanelStructureChanged();
                        }
                    }
                })
                .setNegativeButton(LangKit.t("取消"), null)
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
        showColorPickDialog(LangKit.t("页色"), cur, new ColorSink() {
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
                LangKit.t("框内实时识别 (仅 hex); 粘贴导入 = 读剪贴板 (受限时框内长按粘贴)"),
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
        et.setHint(LangKit.t("当前色码 (仅 hex)"));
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
        TextView rnd = pillButton(LangKit.t("随机一色"), accent, fg);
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
                host.toast(LangKit.f("已随机一色 {0}", Palette.hex(c)));
            }
        });
        rowBtn.addView(rnd, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        final TextView pst = pillButton(LangKit.t("粘贴导入"), accent, fg);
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
                    host.toast(LangKit.t("系统未放行剪贴板读取 (Android 10+ 仅聚焦")
                            + LangKit.t("应用可读, A13+ 限时自动清除, 部分机型拦截弹窗)"));
                    return;
                }
                // v38: 仅 hex (粘贴导入亦同); 超限截断由输入框长度规则执行
                long c = Palette.parseHexL(raw);
                et.setText(raw);
                et.setSelection(Math.min(et.length(), raw.length()));
                if (c == -1L) {
                    host.toast(LangKit.t("剪贴板内容不是 hex 色码 (已填入输入框, 可修改后点 应用)"));
                    return;
                }
                GradientDrawable gg = new GradientDrawable();
                gg.setColor((int) c);
                gg.setCornerRadius(dp(10));
                sw.setBackground(gg);
                sink.apply((int) c);
                host.toast(LangKit.f("已导入 {0}", Palette.hex((int) c)));
            }
        });
        rowBtn.addView(pst, plp);
        final TextView app = pillButton(LangKit.t("应用"), accent, fg);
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
                    host.toast(LangKit.t("输入框内容不是 hex 色码 (#RRGGBB / RRGGBB)"));
                    return;
                }
                GradientDrawable gg = new GradientDrawable();
                gg.setColor((int) c);
                gg.setCornerRadius(dp(10));
                sw.setBackground(gg);
                sink.apply((int) c);
                host.toast(LangKit.f("已应用 {0}", Palette.hex((int) c)));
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
                .setNegativeButton(LangKit.t("关闭"), null)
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
            st.setText(LangKit.f("识别: {0} (点 应用 生效)", Palette.hex((int) c)));
        } else if (t == null || t.length() == 0) {
            st.setText("");
        } else {
            st.setText(LangKit.t("未识别 (仅支持 hex: #RRGGBB / RRGGBB)"));
        }
    }

    /** 主题属主体 (v85 重构): 面板引擎 = 色域(渐变色/自设·自定义壁纸
     *  底图) + 分野; 轮盘引擎 = 底色(节气/自设) + 节气滑块; 分页/刻度
     *  作用域栏 与 面板底色栏 按反馈移除 —— 主题改动恒全局生效
     *  (存量页覆写仍按回落渲染, 点任一选项即切离) */
    private void buildThemeSection(LinearLayout content, boolean wheel) {
        LinearLayout viewBody = new LinearLayout(ctx);
        viewBody.setOrientation(LinearLayout.VERTICAL);
        final int scope = scopePage();
        // v85: 分页/刻度作用域栏 按反馈移除 —— 主题不再逐页/逐刻覆写
        int dispMode = scope >= 0 ? Prefs.effThemeMode(scope) : Prefs.themeMode();
        if (!wheel) {
            // v115: 分页栏 —— 各页胶囊 (页色底 + 页名), 点击胶囊改该页页色
            // (反馈 "主题属增加分页栏，点击各分页胶囊颜色可以改变页色")
            viewBody.addView(themePageBarRow(), rowLp());
            // 面板引擎 色域: 渐变色 / 自设 (自定义壁纸作为底图)
            LinearLayout domainRow = optionRow(LangKit.t("色域"));
            domainRow.addView(previewCell(0, LangKit.t("渐变色"), dispMode == 0,
                    new Runnable() {
                        @Override
                        public void run() {
                            // v85: 底色栏移除 —— 渐变恒按 壁纸取色
                            applyRightSource(0);
                            applyThemeMode(0);
                        }
                    }), cellLp());
            domainRow.addView(previewCell(4, LangKit.t("自设"), dispMode == 1,
                    new Runnable() {
                        @Override
                        public void run() {
                            // v87: 渐变→自设 不先改底图 —— 只发起选图,
                            // 选图成功才切换并落图 (取消则一切照旧)
                            // v107: 未选图 预览 = 白色中性块 (原 页色实心,
                            // 切分页跟着变色 = 反馈); 已选图 = 真图缩略
                            // (与轮盘 底图·自设 同语, 预览跟图变色)
                            host.requestPickImageFor(scopePage());
                        }
                    }), cellLp());
            viewBody.addView(domainRow, rowLp());
            // 分野 (仅渐变展开; 轮盘渐变盘底无分野)
            if (dispMode == 0) {
                viewBody.addView(sliderRow(LangKit.t("分野"),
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
        } else {
            // 轮盘引擎 底图: 节气 / 自设 (v85: 色域栏移除, 不再有渐变档;
            // v105: 栏名 底色 -> 底图 —— 按反馈 "轮盘引擎底色栏改为底图栏",
            // 本栏 = 轮盘底图档 (节气/自设), 与 CityKit 主题属·底图栏 同名)
            int st = scopeSolidTheme();
            LinearLayout mapRow = optionRow(LangKit.t("底图"));
            mapRow.addView(termCell(), cellLp());
            mapRow.addView(solidCell(7, LangKit.t("自设"), st == 7, true),
                    cellLp());
            viewBody.addView(mapRow, rowLp());
            // v55: 节气划块 (24 段, 划块长度 = 刻数; 拖动选节气)
            if (st == 17) {
                viewBody.addView(termSliderRow(), rowLp());
            }
        }
        content.addView(section(LangKit.t("主题"), viewBody), secLp());
    }

    /**
     * v115: 主题属 分页栏 —— 各页胶囊横排 (胶囊底色 = 该页页色), 点击
     * 胶囊直接弹出该页 页色 拾取窗 (反馈 "主题属增加分页栏，点击各分页
     * 胶囊颜色可以改变页色")。页色落地后重建本属, 胶囊即时变色。
     * v116: 曾去行标签仅留胶囊条 (误解)。
     * v117: 按反馈 "我说的是分页栏各分页名称隐藏，不是分页栏名称" ——
     * 行标签 "分页栏" 恢复 (与 色域/分野 等行同式), 胶囊改 纯页色色块
     * (各分页名称隐藏, 不再显示页名文字), 页序 = 胶囊从左到右。
     * v126: 按反馈 "主题属分页栏应该改名为'分页'" —— 行标签 分页栏 ->
     * 分页 (与 布局属 分页滑杆 同词; 胶囊/点击改页色口径不变)。
     */
    private View themePageBarRow() {
        // v117: 恢复 "分页栏" 行标签 (v116 曾误删); 胶囊 = 纯色块
        // v120: 按反馈 "不应该显示长条胶囊。应该显示圆胶囊，并且排版
        // 紧凑些" —— 胶囊改 圆形色点 (OVAL, 直径 20dp, 撤 34x20dp
        // 长条胶囊), 间距 6dp -> 4dp, 行内更紧凑; 细描边随面板墨色
        // 与 点击胶囊改页色 保持 v117 口径
        // v121: 按反馈 "主题属分页栏胶囊居中显示" —— 滚动容器
        // setFillViewport + chips 满宽 + CENTER_HORIZONTAL: 圆点总数不足
        // 行宽时居中排 (超出仍可横向滚动, 与其余芯片行同语)
        LinearLayout row = optionRow(LangKit.t("分页"));
        HorizontalScrollView hs = scrollWrap("themepgbar");
        hs.setPadding(dp(2), dp(2), dp(2), dp(2));
        hs.setFillViewport(true);
        LinearLayout chips = new LinearLayout(ctx);
        chips.setOrientation(LinearLayout.HORIZONTAL);
        chips.setGravity(Gravity.CENTER_VERTICAL | Gravity.CENTER_HORIZONTAL);
        int n = Math.max(1, Prefs.pageCount());
        for (int i = 0; i < n; i++) {
            final int page = i;
            // v120: 圆胶囊 = 纯页色圆点 (无页名文字); 淡色页在亮暗
            // 面板上都可辨 (细描边随面板墨色)
            View cap = new View(ctx);
            GradientDrawable g = new GradientDrawable();
            g.setShape(GradientDrawable.OVAL);
            g.setColor(Prefs.pageColor(ctx, page));
            g.setStroke(dp(1), (fg & 0x00FFFFFF) | 0x3C000000);
            cap.setBackground(g);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    dp(20), dp(20));
            lp.rightMargin = dp(4);
            cap.setOnClickListener(new OnClickListener() {
                @Override
                public void onClick(View v) {
                    showPageColor(page);
                }
            });
            chips.addView(cap, lp);
        }
        hs.addView(chips, new HorizontalScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        row.addView(hs, cellLp());
        return row;
    }

    /** v57: 作用域内节气序 (页/刻覆写优先, 否则 全局基准 + 页序) */
    private int scopeTermIdx() {
        int page = scopePage();
        return page >= 0 ? Prefs.effTermIdx(page) : Prefs.termIdx();
    }

    /** v57: 底图档写入 (作用域内; 全局 = 写全局基准) */
    private void applySolidTheme(int v) {
        int page = scopePage();
        // v85: 色域栏已移除 —— 点 节气/自设 即切纯色档 (旧流程靠色域栏
        // 先切纯色, 现底色栏直接落 themeMode=1, 渐变档不再残留)
        if (page >= 0) {
            Prefs.pgThemeMode(page, 1);
            Prefs.pgSolidTheme(page, v);
        } else {
            Prefs.themeMode(1);
            Prefs.solidTheme(v);
        }
        host.onPanelModelChanged();
        rebuild();
    }

    /** v55: 节气盘底芯片 (末位): 24 点环 + 「节气」名; 选中 = 粗蓝环。
     *  v65: 与 色域 两枚同尺寸/同间距 (40dp 预览 + 11.5sp 名, 等权格) */
    private LinearLayout termCell() {
        LinearLayout cell = new LinearLayout(ctx);
        cell.setOrientation(LinearLayout.VERTICAL);
        cell.setGravity(Gravity.CENTER);
        cell.setPadding(dp(10), dp(8), dp(10), dp(6));
        final boolean sel = scopeSolidTheme() == 17;
        if (sel) {
            cell.setBackground(new Widgets.SmearMask(cardBg, dark == 1, dp(18),
                    true, dp(3f)));
        }
        View sw = new View(ctx) {
            private final Paint pp = new Paint(Paint.ANTI_ALIAS_FLAG);

            @Override
            protected void onDraw(Canvas c) {
                float cx = getWidth() / 2f;
                float cy = getHeight() / 2f;
                float r = Math.min(cx, cy) - dp(2);
                pp.setStyle(Paint.Style.STROKE);
                pp.setStrokeWidth(dp(1));
                pp.setColor(sel ? Widgets.REF_BLUE : 0x66FFFFFF);
                c.drawCircle(cx, cy, r, pp);
                pp.setStyle(Paint.Style.FILL);
                for (int i = 0; i < 24; i++) {
                    double a = Math.toRadians(i * 15 - 90);
                    float x = cx + (float) Math.cos(a) * r * 0.72f;
                    float y = cy + (float) Math.sin(a) * r * 0.72f;
                    boolean on = i == scopeTermIdx();
                    pp.setColor(on ? 0xFFFFFFFF : 0x55FFFFFF);
                    c.drawCircle(x, y, on ? dp(1.9f) : dp(1.1f), pp);
                }
            }
        };
        cell.addView(sw, new LinearLayout.LayoutParams(dp(64), dp(40)));
        TextView tv = Widgets.text(ctx, LangKit.t("节气"), 11.5f,
                sel ? Widgets.REF_BLUE : sub, sel);
        tv.setPadding(0, dp(3), 0, 0);
        cell.addView(tv, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        cell.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                applySolidTheme(17);
            }
        });
        return cell;
    }

    /** v55: 节气划块行 (24 段, 段符 = 节气首字; 划块长 = 刻数) */
    private View termSliderRow() {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(dp(30), dp(2), dp(2), dp(10));
        TermSlider sl = new TermSlider(ctx);
        // v72: 加高到 60dp, 并给底边留 10dp —— 旧版滑块贴面板底缘被裁,
        // 可触区域只剩半条, 表现为"无法滑动"
        row.addView(sl, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(60)));
        return row;
    }

    /**
     * 节气划块 (v55): 长方体可滑动划块, 按 24 节气分段 (段符 = 节气首字);
     * 划块长度 = 刻数 (页数, 越大越长) —— 划块覆盖到的段即当前节气;
     * 右侧拖出边缘时超出部分从左侧回卷显示 (环形滚动)。
     */
    private final class TermSlider extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint tp = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.Rect clip =
                new android.graphics.Rect();
        private float x0;          // 划块左缘 (内容区坐标)
        private float downX;
        private float downX0;
        private boolean dragging;
        private int sel = scopeTermIdx();

        TermSlider(Context c) {
            super(c);
            tp.setTextAlign(Paint.Align.CENTER);
            tp.setTypeface(FontKit.current(c));
            // v72: 可点 + 可焦点, 确保触摸流不被外层 ScrollView 抢走
            setFocusable(true);
            setClickable(true);
            setPadding(0, dp(4), 0, dp(4));
        }

        private float pad() {
            return dp(3);
        }

        private float contentW() {
            return Math.max(1f, getWidth() - pad() * 2);
        }

        private float segW() {
            return contentW() / TermArt.COUNT;
        }

        private float coverW() {
            int tk = Math.max(1, Math.min(9, Prefs.pageCount()));
            return Math.max(segW(), segW() * tk);
        }

        @Override
        protected void onSizeChanged(int w, int h, int ow, int oh) {
            super.onSizeChanged(w, h, ow, oh);
            if (!dragging) {
                x0 = sel * segW() + segW() / 2f - coverW() / 2f;
            }
        }

        @Override
        protected void onDraw(Canvas c) {
            float pd = pad();
            float w = contentW();
            float h = getHeight();
            float sw = segW();
            float cw = coverW();
            clip.set((int) pd, 0, (int) (pd + w), (int) h);
            c.save();
            c.clipRect(clip);
            // 底槽
            p.setStyle(Paint.Style.FILL);
            p.setColor(0x22000000);
            c.drawRoundRect(pd, dp(9), pd + w, h - dp(9), dp(12), dp(12), p);
            // 24 段分隔 + 段符
            tp.setTextSize(Math.max(8f, dp(9.5f)));
            for (int i = 0; i < TermArt.COUNT; i++) {
                float x = pd + i * sw;
                if (i > 0) {
                    p.setColor(0x22FFFFFF);
                    c.drawLine(x, dp(11), x, h - dp(11), p);
                }
                boolean on = i == sel;
                tp.setColor(on ? 0xFFFFFFFF : 0x99FFFFFF);
                tp.setFakeBoldText(on);
                c.drawText(TermArt.glyphOf(i), x + sw / 2f,
                        h / 2f - (tp.descent() + tp.ascent()) / 2f, tp);
            }
            // 划块 (覆盖段数 = 刻数), 环绕绘制 (右缘超出 → 左侧显示)
            float bx = pd + x0;
            drawCover(c, bx, pd, w, h, cw);
            if (bx + cw > pd + w) {
                drawCover(c, bx - w, pd, w, h, cw);
            }
            if (bx < pd) {
                drawCover(c, bx + w, pd, w, h, cw);
            }
            c.restore();
            // 选中段名 (右上小字, 右对齐)
            tp.setTextSize(Math.max(8f, dp(9f)));
            tp.setColor(0xCCFFFFFF);
            tp.setFakeBoldText(false);
            tp.setTextAlign(Paint.Align.RIGHT);
            // v73: 按澄清回退 v72 的「中文 · English」对照 —— 英文翻译
            // 指繁项·翻译属 (v72 已交付), 节气滑块恢复只显示中文节气名
            String nm = TermArt.nameOf(sel);
            c.drawText(nm, pd + w, dp(8), tp);
            tp.setTextAlign(Paint.Align.CENTER);
        }

        private void drawCover(Canvas c, float x, float pd, float w,
                               float h, float cw) {
            p.setStyle(Paint.Style.FILL);
            p.setColor(0x553F86D6);
            c.drawRoundRect(x, dp(3), x + cw, h - dp(3), dp(14), dp(14), p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(dp(1.4f));
            p.setColor(0xCCFFFFFF);
            c.drawRoundRect(x, dp(3), x + cw, h - dp(3), dp(14), dp(14), p);
        }

        @Override
        public boolean onTouchEvent(MotionEvent ev) {
            switch (ev.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    downX = ev.getX();
                    downX0 = x0;
                    dragging = true;
                    // v72: 沿祖先链全部禁止拦截 (外层 ScrollView 曾在
                    // 斜向拖动时抢走事件, 表现为滑块拖不动)
                    android.view.ViewParent vp = getParent();
                    while (vp != null) {
                        vp.requestDisallowInterceptTouchEvent(true);
                        vp = vp.getParent();
                    }
                    return true;
                case MotionEvent.ACTION_MOVE:
                    if (dragging) {
                        x0 = downX0 + (ev.getX() - downX);
                        // v62: 拖动中不再触发宿主重建 (v61 每跨一段
                        // host.onPanelModelChanged() = 重建风暴 → 先拦截
                        // 异常再 ANR)
                        // v63: 拖动中 连 偏好也不再落 —— 选段只改内存
                        // sel/x0 + 重绘滑块自身，整段拖动零副作用
                        // (零写盘/零重建/零解码)，主线程只剩一次自绘;
                        // 落盘与宿主重建收敛到 松手一帧后 (延帧避开触摸
                        // 分派中重建视图树的再入风险)
                        pickTerm(true);
                        invalidate();
                    }
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    dragging = false;
                    pickTerm(false);
                    invalidate();
                    // v61: 松手即重建 —— 刻度栏 芯片名 (全局基准移位后逐刻
                    // 改名) 与 轮盘刻名 同步刷新。
                    // v63: 重建延到 touch 事件分派完成后一帧 —— 触摸分派
                    // 过程中 removeAllViews/rebuild 会拆掉正在处理事件的
                    // 视图树，是 真机 “已拦截异常”/ANR 的另一来源;
                    // try-catch 兑底 (滑块故障不影响面板本身)
                    post(new Runnable() {
                        @Override
                        public void run() {
                            try {
                                host.onPanelModelChanged();
                                rebuild();
                            } catch (Throwable tR) {
                                // 不崩
                            }
                        }
                    });
                    return true;
                default:
                    return super.onTouchEvent(ev);
            }
        }

        /** 划块中心所在段 = 当前节气 (环形取模);
         *  drag = 拖动中: 只改内存 sel (零落盘/零重建，防 ANR);
         *  松手 (drag=false): 落盘一次 (段变化才写) */
        private void pickTerm(boolean drag) {
            try {
                float w = contentW();
                float cw = coverW();
                float ctr = x0 + cw / 2f;
                float m = ctr % w;
                if (m < 0) {
                    m += w;
                }
                int t = (int) Math.floor(m / Math.max(0.5f, segW()));
                t = TermArt.clamp(t);
                sel = t;
                // v72: 拖动中只改内存; 松手必须落盘当前 sel —— 旧版
                // 仅在 t != sel 时写, 而 sel 在拖动中已同步, 松手恒判
                // "无变化", 表现为滑块松手回到原位
                if (!drag) {
                    int page = scopePage();
                    if (page >= 0) {
                        Prefs.pgTermIdx(page, sel);
                    } else {
                        Prefs.termIdx(sel);
                    }
                }
            } catch (Throwable t) {
                // 不崩
            }
        }
    }


    /**
     * v63: 七曜预览 = 七星图。太阳 = 琥珀球 + 柔光晕; 太阴 = 银蓝球 +
     * 三枚环形山; 太白 = 米金球 + 斜向云带; 岁星 = 绿球 + 横向条带;
     * 辰星 = 青灰球 + 坑点; 荧惑 = 赤球 + 暗斑 + 极冠; 镇星 = 土黄球
     * + 倾斜环 (后半环在球后, 前半环在球前)。
     * 透明底只画星球本体 (不画其他区域); 光源居左上, 明暗过渡自然;
     * 全部取该档 solidColors 深中浅三色, 观感与盘底同色系。
     */
    /**
     * v77: 四象预览 = 四象之形 (朱雀/玄武/青龙/白虎) —— 底色晕 + 剪影,
     * 与盘底同一 FourSymbols 绘制, 观感同源。
     */
    private static final class StarThumb extends View {
        private final int idx;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

        StarThumb(Context c, int i) {
            super(c);
            idx = i;
        }

        @Override
        protected void onDraw(Canvas c) {
            try {
                int[] col = Palette.solidColors(idx);
                if (col == null) {
                    return;
                }
                float w = getWidth();
                float h = getHeight();
                float r = Math.min(w, h) * 0.5f;
                // 底色晕 (偏左上, 柔边)
                p.setShader(new android.graphics.RadialGradient(
                        w * 0.42f, h * 0.38f, r * 1.2f,
                        new int[]{(col[2] & 0x00FFFFFF) | 0xCC000000,
                                (col[1] & 0x00FFFFFF) | 0x88000000,
                                (col[0] & 0x00FFFFFF) | 0x1A000000,
                                (col[0] & 0x00FFFFFF) | 0x00000000},
                        new float[]{0f, 0.42f, 0.78f, 1f},
                        android.graphics.Shader.TileMode.CLAMP));
                c.drawRect(0, 0, w, h, p);
                p.setShader(null);
                // 四象剪影
                FourSymbols.draw(c, new android.graphics.RectF(
                                w * 0.08f, h * 0.06f, w * 0.92f, h * 0.94f),
                        idx, col, 1f);
            } catch (Throwable t) {
                // 预览绘制永不崩
            }
        }
    }

    /**
     * 底图芯片 (v31): 七曜 = 七星图预览 (v63, 对应星球) + 名称; 自设 =
     * 从文件导入图片作底图 (不再自定义颜色; 预览 = 已导入图片缩略,
     * 缺图 = 山形导入图标)。作用域内生效: 页作用域写页覆写, 全局作用域写全局。
     * v43: 面板纯色行 自设 = 自定义颜色 (customColor 真, 不再选图);
     * 轮盘纯色行 设定 (customColor 假) 沿用导入图片。
     */
    private LinearLayout solidCell(final int idx, String name,
                                   final boolean customColor) {
        return solidCell(idx, name, customColor, false);
    }

    /** @param wide v65: 轮盘底图行与 色域 同尺寸 (40dp 预览 + 11.5sp 名) */
    private LinearLayout solidCell(final int idx, String name,
                                   final boolean customColor,
                                   final boolean wide) {
        LinearLayout cell = new LinearLayout(ctx);
        cell.setOrientation(LinearLayout.VERTICAL);
        cell.setGravity(Gravity.CENTER);
        cell.setPadding(wide ? dp(10) : dp(2), dp(8),
                wide ? dp(10) : dp(2), dp(6));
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
            // v63: 七曜预览 = 七星图 —— 每档画对应星球 (太阳带光晕/
            // 太阴环形山/太白云带/岁星条带/辰星坑点/荧惑极冠/镇星带环),
            // 只画星球本体, 不画渐变底/地形等其他区域; 配色取该档
            // 三色板 (深/中/浅), 预览主色与盘底一致。
            // 旧 v31 三阶渐变方块撤销
            sw = new StarThumb(ctx, idx);
        }
        cell.addView(sw, wide
                ? new LinearLayout.LayoutParams(dp(64), dp(40))
                : new LinearLayout.LayoutParams(dp(30), dp(30)));
        TextView tv = Widgets.text(ctx, name, wide ? 11.5f : 10.5f,
                sel ? Widgets.REF_BLUE : sub, sel);
        tv.setPadding(0, dp(3), 0, 0);
        cell.addView(tv, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        cell.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                int page = scopePage();
                if (idx == 7) {
                    // v77: 自设 = 选图后才换底图 —— 点按只发起选图, 不先
                    // 落 7 档 (选图前底图保持 四象/节气 不变); 取消选图
                    // 则一切照旧, 不再生成错误的底图
                    host.requestPickImageFor(page);
                    return;
                }
                if (page >= 0) {
                    Prefs.pgSolidTheme(page, idx);
                } else {
                    Prefs.solidTheme(idx);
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
        showColorPickDialog(LangKit.t("自定义颜色"), cur, new ColorSink() {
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
        showColorPickDialog(LangKit.t("自定义颜色"), cur, new ColorSink() {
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

    /** 预览芯片选项 (色域 / 底色): 粗蓝环 + 抹痕 选中, 芯片 64x40dp + 标签。
     *  v107: 自设 (kind 4) 已导入图片 = 图片缩略 (ImageThumbView, 与轮盘
     *  底图·自设 同语, 选图后预览跟着变); 未导入 = 白色中性块。 */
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
        View chip;
        if (kind == 4) {
            // v107: 自设 已导入图片 = 真图缩略 (轮盘底图·自设同款);
            // 未导入 = PreviewChip kind 4 白色中性块 (不随页色变)
            String img = scopeSolidImage();
            if (img != null && img.length() > 0) {
                chip = new ImageThumbView(ctx, img);
            } else {
                chip = new Widgets.PreviewChip(ctx, 4, pageColor, rightColor,
                        dark);
            }
        } else {
            chip = new Widgets.PreviewChip(ctx, kind, pageColor, rightColor,
                    dark);
        }
        cell.addView(chip, new LinearLayout.LayoutParams(dp(64), dp(40)));
        // v106: 选图/弹窗过渡期芯片可能以 未完成量算 的陈旧态入画 (预览
        // 变白) —— 附着后补一次量算+重绘自愈
        chip.post(new Runnable() {
            @Override
            public void run() {
                try {
                    chip.requestLayout();
                    chip.invalidate();
                } catch (Throwable tHeal) {
                    // 不崩
                }
            }
        });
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
        wrap.addView(vLabelCol(LangKit.t("点缀")), new LinearLayout.LayoutParams(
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

    /** 风格芯片行 (v77 七轮: 凝霜/雾凇 按反馈移除, 余 9 式;
     *  徽章 = 当前形状走真实管线) */
    private View styleChipRow() {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.addView(vLabelCol(LangKit.t("风格")), new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        for (int i = 0; i <= Prefs.STYLE_COUNT; i++) {
            // v77 七轮: 凝霜(8)/雾凇(9) 不再进栏; v78: 毛绒(10) 也已移除
            // (更早按反馈删除) —— 余 8 式: 扁平/描边/雕刻/琉璃/霓虹/像素/
            // 颗粒/手绘
            if (i == 8 || i == 9 || i >= Glyphs.STYLE_NAMES.length) {
                continue;
            }
            final int idx = i;
            // 8 式等分一屏: 芯片 26dp (随屏宽自适应, 不横向溢出)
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
        wrap.addView(vLabelCol(LangKit.t("形状")), new LinearLayout.LayoutParams(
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
        wrap.addView(vLabelCol(LangKit.t("管道")), new LinearLayout.LayoutParams(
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
            TextView name = Widgets.text(ctx,
                    LangKit.t(CityKit.PIPE_NAMES[idx]), 10,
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
        wrap.addView(vLabelCol(LangKit.t("纹路")), new LinearLayout.LayoutParams(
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
            nm = LangKit.t(Glyphs.SHAPE_NAMES[idx]);
        } else if (kind == 1) {
            nm = LangKit.t(Glyphs.PATTERN_NAMES[idx]);
        } else if (kind == 3) {
            nm = LangKit.t(Glyphs.STYLE_NAMES[idx]);
        } else {
            nm = idx < 0 ? LangKit.t("无")
                    : LangKit.t(DecorEngine.MANSION_NAMES[idx]);
        }
        TextView name = Widgets.text(ctx, nm, 10, sel ? Widgets.REF_BLUE : sub, sel);
        name.setGravity(Gravity.CENTER);
        // v65: 芯片名恒单行横排 —— 导入自设字体后字宽变大, 旧版在 26dp
        // 窄格里被折成一字一行 ("扁平—颗粒" 名称竖排); 现单行居中,
        // 超宽时由父格裁切, 与后续风格保持同一水平线
        name.setSingleLine(true);
        name.setMaxLines(1);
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
        // v114: 按反馈 说明文档放在 繁项面板首层 —— 说明属移到本页首位,
        // 打开繁项页即见 (字体/备份/翻译 随后)
        buildHelpSection();

        // v113: 引擎属 按反馈整体删除 —— 轮盘引擎移除, 引擎模式恒为
        // 面板 (Prefs.engineMode() 恒 0), 设定面板不再有 引擎属
        // (引擎卡片/引擎预览图/改名页色入口一并撤; 页名/页色编辑仍在
        // 主面板 分页栏 "笔")。
        buildFontSection();

        // v64: AI 接口属 按反馈整体移除 (不再有 AI 服务)
        // 备份 (最下层)
        buildBackupSection();
        // v72: 翻译属 (备份属下层): 网址描述翻译目标语言 中文/日文/英文
        buildDescLangSection();

        // 最近异常 (未捕获异常落盘首行, 便于反馈定位; 点按看全文/复制)
        String crash = PanelApp.lastCrashLine(ctx);
        if (crash.length() > 0) {
            TextView crashTv = Widgets.text(ctx,
                    LangKit.f("最近异常: {0}", crash), 10.5f,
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
            TextView ver = Widgets.text(ctx, LangKit.f("舷窗 {0}", vn), 10.5f,
                    sub, false);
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
            host.toast(LangKit.t("没有异常记录"));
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
        android.app.AlertDialog crashDlg = new android.app.AlertDialog.Builder(ctx,
                android.R.style.Theme_DeviceDefault_Dialog_NoActionBar)
                .setTitle(LangKit.t("最近异常 (全文)"))
                .setView(sc)
                .setPositiveButton(LangKit.t("复制"), new android.content.DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(android.content.DialogInterface d, int w) {
                        try {
                            ClipboardManager cm = (ClipboardManager) ctx.getSystemService(
                                    Context.CLIPBOARD_SERVICE);
                            cm.setPrimaryClip(ClipData.newPlainText("xc_crash",
                                    PanelApp.readCrash(ctx)));
                            host.toast(LangKit.t("已复制异常全文"));
                        } catch (Throwable t) {
                            host.toast(LangKit.t("复制失败"));
                        }
                    }
                })
                .setNegativeButton(LangKit.t("关闭"), null)
                .create();
        crashDlg.show();
        // v74: 弹窗严格按系统亮暗 + 全局字体
        Palette.applyDialogSurface(crashDlg);
    }

    /**
     * v77: 应用列表实占行数 —— min(配置行数, 实有项数按列数折行)。
     * 页内项数不足时配置的空行不再计入 (6 项 x 2 列 = 行3列2),
     * 行列属与引擎预览图都按此口径显示, 与所见列表一致。
     *
     * v77 三轮: 侧栏模式再加 视口钳制 —— 竖屏侧栏开设定面板转横屏后,
     * 网格视口只装得下 3 整行 (短边封顶, availRows74 口径), 行列属与
     * 繁项预览图同步显示 行3, 不再停留竖屏的 行4; 竖屏放得下时钳制
     * 不生效 (维持实占折行口径)。设定面板旋转后按新朝向重开, 此处每次
     * 重建都以当前朝向的可用高现算。底栏模式面板高随内容量定 (不足才
     * 内建滚动), 维持原口径不钳。
     *
     * @param listRows 配置行数 (侧栏 = 底栏列)
     * @param listCols 配置列数 (侧栏 = 底栏行)
     */
    private int effListRows(int listRows, int listCols) {
        try {
            int items = AppRepo.explicitCount(Prefs.curTab());
            int filled = listCols <= 0 ? listRows
                    : (int) Math.ceil(items / (float) listCols);
            int rows = Math.max(1, Math.min(listRows, Math.max(1, filled)));
            if (Prefs.homePos() != 0) {
                try {
                    int avail = ((PanelActivity) ctx).panelRootAvailPx();
                    int vpRows = AppGridView.availViewportRows(ctx, avail);
                    rows = Math.max(1, Math.min(rows, vpRows));
                } catch (Throwable tVp) {
                    // 不崩 (拿不到宿主可用高时维持实占折行口径)
                }
            }
            return rows;
        } catch (Throwable t) {
            return Math.max(1, listRows);
        }
    }

    /** 引擎预览网格行数 (v85: 恒按 底部视图排版 —— 不随侧栏模式转置,
     *  预览图与方位解耦; 仍取实占行数) */
    private int previewRows() {
        try {
            return effListRows(Prefs.matrixRows(), Prefs.matrixCols());
        } catch (Throwable t) {
            return 2;
        }
    }

    /** 引擎预览网格列数 (v85: 恒按 底部视图排版 —— 不随侧栏模式转置) */
    private int previewCols() {
        try {
            return Prefs.matrixCols();
        } catch (Throwable t) {
            return 4;
        }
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
                EngineViews.PanelPreview pp = (EngineViews.PanelPreview) v;
                pp.setInk(Palette.isSystemDark(ctx)
                        ? 0xFFE6E9EE : 0xFF111111);
                pp.setData(Prefs.curTab(), previewRows(), previewCols(),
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
                LangKit.t("备份到自定义文件 (含图标) · 恢复自选文件"), 11, sub, false);
        st.setPadding(dp(6), dp(2), dp(6), dp(8));
        bkBody.addView(st, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        bkBody.addView(buttonRow(new String[]{LangKit.t("备份"), LangKit.t("恢复")},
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
        content.addView(section(LangKit.t("备份"), bkBody), secLp());
    }

    /** 翻译属 (v72 新建, v74 升级, v75 改名): 整包文本语言 ——
     *  漢文/日文/英文 三枚预设芯片 (v75: 首枚「中文」更名「漢文」,
     *  仅改显示名, Prefs 仍存 0/1/2 档位不变); 切换后 全部界面文本
     *  (设定面板/弹窗/提示/轮盘刻名/节气名/图标库分类...) 即时按所选
     *  语言出文 (LangKit 词典), 网址描述抓取亦译入所选语言
     *  (已有描述不重译)。 */
    private void buildDescLangSection() {
        LinearLayout body = new LinearLayout(ctx);
        body.setOrientation(LinearLayout.VERTICAL);
        TextView st = Widgets.text(ctx,
                LangKit.t("应用与网址描述的语言 · 切换即时生效"), 11, sub, false);
        st.setPadding(dp(6), dp(2), dp(6), dp(8));
        body.addView(st, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        // v75: 首枚芯片名 中文→漢文 (显示名, 存档档位不变)
        String[] names = {"漢文", "日文", "英文"};
        int cur = Prefs.descLang();
        for (int i = 0; i < names.length; i++) {
            final int idx = i;
            boolean on = cur == idx;
            TextView chip = Widgets.text(ctx, names[i], 13,
                    on ? Widgets.REF_BLUE : fg, on);
            chip.setGravity(Gravity.CENTER);
            chip.setPadding(dp(18), dp(9), dp(18), dp(9));
            chip.setBackground(on
                    ? new Widgets.SmearMask(cardBg, dark == 1, dp(13), true,
                    dp(2.2f))
                    : Widgets.roundBg((fg & 0x00FFFFFF) | 0x0A000000, dp(13)));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            if (i > 0) {
                lp.leftMargin = dp(10);
            }
            row.addView(chip, lp);
            chip.setOnClickListener(new OnClickListener() {
                @Override
                public void onClick(View v) {
                    Prefs.descLang(idx);
                    rebuild();
                    // v74: 语言切换全局生效 —— 主面板/页签/轮盘立即重建
                    if (host != null) {
                        host.onPanelModelChanged();
                    }
                }
            });
        }
        body.addView(row, rowLp());
        content.addView(section(LangKit.t("翻译"), body), secLp());
    }

    /**
     * v112: 说明属 —— 手势与操作说明文档。四行速览 (点击/长按/拖拽/
     * 划动) 常显, 点按任一行展开完整说明窗口。文案全部走 LangKit
     * (漢文/日文/英文)。
     * v113: 移除 "可编辑模式" 一节与 轮盘相关条目 (轮盘引擎已整体移除)。
     * v114: 按反馈 说明文档放在 繁项面板首层 (本属移至繁项页首位);
     * 取消分屏模式 —— 长按速览行改 "小窗打开", 完整说明 长按节
     * 删 分屏条目。
     * v127: 按反馈 "繁项属把完整说明栏移除" —— 完整说明入口按钮
     * 撤除 (openHelpDialog 链路保留, 速览三行 图文演示不变)。
     */
    private void buildHelpSection() {
        LinearLayout body = new LinearLayout(ctx);
        body.setOrientation(LinearLayout.VERTICAL);

        TextView hint = Widgets.text(ctx,
                LangKit.t("点按任一行查看详细说明"), 10.5f, sub, false);
        hint.setPadding(dp(6), dp(2), dp(6), dp(4));
        body.addView(hint, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        final String[][] rows = new String[][]{
                {LangKit.t("点击"), LangKit.t("打开应用；编辑态下弹出选项")},
                {LangKit.t("长按"), LangKit.t("小窗打开；编辑态拖动")},
                {LangKit.t("划动"), LangKit.t("分页栏划动开两窗口；列表滚动")}
        };
        for (int i = 0; i < rows.length; i++) {
            final int idx = i;
            LinearLayout row = new LinearLayout(ctx);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(6), dp(7), dp(6), dp(7));
            // v134: 栏名改图标 (反馈 "说明属点击栏、长按栏、划动栏名称改为
            // 以图标形式显示") —— 点击 = 准星 (环+心点+四向刻线), 长按 =
            // 准星外围加一圈 (双环), 划动 = 左右箭头 (与 划动可视化
            // 首页沿栏双向箭头同语); 图标墨色 = 栏名原色, 保留点击入口
            GestureGlyph glyph = new GestureGlyph(ctx, i, fg);
            glyph.setContentDescription(rows[i][0]);
            row.addView(glyph, new LinearLayout.LayoutParams(dp(84), dp(28)));
            TextView desc = Widgets.text(ctx, rows[i][1], 11, sub, false);
            desc.setSingleLine(true);
            desc.setEllipsize(android.text.TextUtils.TruncateAt.END);
            row.addView(desc, new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            row.setOnClickListener(new OnClickListener() {
                @Override
                public void onClick(View v) {
                    openHelpDemo(idx);
                }
            });
            body.addView(row, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
        }

        // v127: 完整说明入口按钮已按反馈撤除 (速览三行 图文演示保留;
        // openHelpDialog 方法与符号保留, 供演示窗文字节复用/后续恢复)
        content.addView(section(LangKit.t("说明"), body), secLp());
    }

    /**
     * v112: 操作说明窗口 —— 手势文档, 逐节标题 + 条目; scrollTo >= 0
     * 时定位到对应节首行。
     * v114: 取消分屏 —— 长按节删 分屏条目, 小窗为长按唯一结果。
     * v115: 按反馈文档改为三节 (点击/长按/划动) —— 拖拽说明并入长按节;
     * 删划红线文本: 点击节 分页栏句、长按节 "（面板保持开启）" 与
     * 小窗位置行、划动节 分页栏划动句。
     */
    private void openHelpDialog(int scrollTo) {
        String[][] sections = new String[][]{
                {LangKit.t("点击"),
                        LangKit.t("平时：单击图标打开应用、网页或快捷方式（全屏）。")
                                + "\n" + LangKit.t("编辑态：单击图标弹出选项窗口（改名、换图标、调整前景、添加描述、从列表移除等）。")},
                {LangKit.t("长按"),
                        LangKit.t("平时：长按图标，图标先左右轻晃，随后以小窗打开。")
                                + "\n" + LangKit.t("编辑态：长按图标后拖动，可在页内排序；拖到分页栏的其它页签上可跨页移动。")
                                + "\n" + LangKit.t("分页栏（编辑态）：长按页签拖动，可调整页序。")},
                {LangKit.t("划动"),
                        LangKit.t("应用列表：上下划动滚动查看本页全部应用。")}
        };

        LinearLayout doc = new LinearLayout(ctx);
        doc.setOrientation(LinearLayout.VERTICAL);
        doc.setPadding(dp(18), dp(14), dp(18), dp(10));
        // 节序号: 漢文/日文用 汉字序数, 英文用 阿拉伯序号
        String[] nums = LangKit.lang() == 2
                ? new String[]{"1. ", "2. ", "3. "}
                : new String[]{"一、", "二、", "三、"};
        final View[] anchors = new View[sections.length];
        for (int i = 0; i < sections.length; i++) {
            TextView h = Widgets.text(ctx, nums[i] + sections[i][0],
                    13.5f, fg, true);
            h.setPadding(0, dp(10), 0, dp(4));
            anchors[i] = h;
            doc.addView(h, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
            TextView b = Widgets.text(ctx, sections[i][1], 11.5f, fg, false);
            b.setLineSpacing(dp(2), 1.15f);
            b.setPadding(dp(2), 0, dp(2), dp(2));
            doc.addView(b, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
        }

        ScrollView sc = new ScrollView(ctx);
        sc.addView(doc, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        final android.app.AlertDialog dlg = new android.app.AlertDialog.Builder(ctx,
                android.R.style.Theme_DeviceDefault_Dialog_NoActionBar)
                .setTitle(LangKit.t("操作说明"))
                .setView(sc)
                .setPositiveButton(LangKit.t("关闭"), null)
                .create();
        dlg.show();
        Palette.applyDialogSurface(dlg);
        if (scrollTo >= 0 && scrollTo < anchors.length) {
            final View a = anchors[scrollTo];
            sc.post(new Runnable() {
                @Override
                public void run() {
                    try {
                        int y = a.getTop();
                        if (y > 0) {
                            sc.scrollTo(0, Math.max(0, y - dp(8)));
                        }
                    } catch (Throwable t) {
                        // 不崩
                    }
                }
            });
        }
    }

    /**
     * v115: 说明属 可视化交互 —— 点速览行弹出 图文分页演示 (每手势两页):
     * 页1 = 平时面板状态 (箭头 + 对话框框标注), 页2 = 可编辑模式面板状态
     * (反馈 "说明属新增可视化交互，比方我点击'长按'栏，显示两页，第一页
     * 面板状态出现箭头对话框标注，第二页显示可编辑模式面板状态")。
     * 舞台 = 示意面板 (页色渐变 + 图标阵 + 分页栏), 标注 = 箭头 + 圆角框。
     * v128: 主体抽为静态 showHelpDemo(Context, int, Runnable) —— 首启
     * 自动演示 (反馈 "新用户首次启动apk时自动加载说明属可视化视图")
     * 与 速览行 共用同一弹窗; 实例入口只做委托 (颜色按系统亮暗现取)。
     */
    private void openHelpDemo(final int gesture) {
        showHelpDemo(ctx, gesture, null);
    }

    /** v128: 说明属可视化视图 静态入口 (原 openHelpDemo 主体)。
     *  v129: gesture < 0 = 全部手势六页 (首启自动演示用, 反馈 "首次安装
     *  打开弹出的说明应该显示全部页（不只显示点击页）"); gesture >= 0 =
     *  该手势两页 (速览行入口不变)。
     *  @param onDismiss 弹窗关闭回调 (首启链: 关闭后再跳悬浮权限;
     *         null = 无后续) —— 点关闭/返回键均触发
     */
    static void showHelpDemo(Context c, int gesture, Runnable onDismiss) {
        boolean isDark = Palette.isSystemDark(c);
        final int fg = isDark ? 0xFFE6E9EE : 0xFF111111;
        final String[] titles = {LangKit.t("点击"), LangKit.t("长按"),
                LangKit.t("划动")};
        // 场景: 0 平时面板 / 1 编辑态面板 / 2 小窗 / 3 分页栏划动 /
        //       4 列表滚动 (划动第 2 页, v134 双∧∨)
        final int[] scene1 = {0, 2, 3};
        final int[] scene2 = {1, 1, 4};
        final DemoNote[][] notes1 = {
                {new DemoNote(LangKit.t("单击图标：打开应用"), 0.32f, 0.40f,
                        0.66f, 0.10f)},
                {new DemoNote(LangKit.t("长按图标：小窗打开"), 0.80f, 0.38f,
                        0.62f, 0.66f)},
                {new DemoNote(LangKit.t("沿分页栏划动：打开设定面板/添加快捷方式面板"),
                        0.33f, 0.86f, 0.60f, 0.05f)}};
        final DemoNote[][] notes2 = {
                {new DemoNote(LangKit.t("编辑态：单击图标弹出选项"), 0.32f, 0.40f,
                        0.66f, 0.10f)},
                {new DemoNote(LangKit.t("编辑态：长按拖动排序、跨页移动"),
                        0.44f, 0.26f, 0.66f, 0.06f)},
                {new DemoNote(LangKit.t("应用列表：上下划动滚动"), 0.32f, 0.55f,
                        0.66f, 0.10f)}};
        // v134: 划动手势第 2 页场景改 4 = 列表滚动双∧∨ (反馈 "可视化划动
        // 中的滚动是双'∧∨'") —— 原场景 0 (平时面板) 列表区无滚动指示

        // v129: 页表 —— 单手势 2 页; 全部手势 (gesture<0) 6 页 (点击两页
        // + 长按两页 + 划动两页)
        final int total = gesture < 0 ? 6 : 2;
        final int[] pgGesture = new int[total];
        final boolean[] pgSecond = new boolean[total];
        final String[] caps = new String[total];
        for (int i = 0; i < total; i++) {
            int g = gesture < 0 ? (i / 2) : gesture;
            boolean second = (i % 2 == 1);
            pgGesture[i] = g;
            pgSecond[i] = second;
            caps[i] = joinNoteText(second ? notes2[g] : notes1[g]);
        }

        final int[] page = {0};
        LinearLayout root = new LinearLayout(c);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dpS(c, 12), dpS(c, 8), dpS(c, 12), dpS(c, 2));
        final FrameLayout stage = new FrameLayout(c);
        // v117: 舞台略收 (0.32 -> 0.30 屏高) —— 弹窗总高更稳, 说明文字
        // 与翻页行不再被挤出视口 (配合 ScrollView 全文可达)
        int stageH = Math.min(dpS(c, 240),
                Math.round(c.getResources().getDisplayMetrics().heightPixels
                        * 0.30f));
        stage.addView(new HelpDemoView(c, scene1[pgGesture[0]],
                        notes1[pgGesture[0]]),
                new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, stageH));
        root.addView(stage, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, stageH));
        // v117: 说明行 = 当前页全部标注文本连接 —— 多标注页不再只显示
        // 首条 (反馈 "窗口文本没显示全")
        final TextView cap = Widgets.text(c, caps[0], 11.5f, fg, false);
        cap.setPadding(dpS(c, 2), dpS(c, 8), dpS(c, 2), dpS(c, 2));
        root.addView(cap, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout pager = new LinearLayout(c);
        pager.setOrientation(LinearLayout.HORIZONTAL);
        pager.setGravity(Gravity.CENTER_VERTICAL);
        // v117: 翻页指示再清晰化 (反馈 "〈〉看不清晰") —— 箭头 20sp
        // 加粗 + 描边圆钮 (墨色边线 + 墨色底纹), 箭头墨色 = 强调蓝,
        // 页码 14sp 加粗; 禁用态 0.3 透明 (v116 的淡灰胶囊钮退役)
        final TextView prev = Widgets.text(c, "‹", 20,
                Widgets.REF_BLUE, true);
        prev.setGravity(Gravity.CENTER);
        prev.setPadding(0, 0, 0, dpS(c, 3));
        prev.setBackground(pagerArrowBgS(c, fg));
        final TextView ind = Widgets.text(c, "1 / " + total, 14, fg, true);
        ind.setPadding(dpS(c, 6), dpS(c, 2), dpS(c, 6), dpS(c, 2));
        final TextView next = Widgets.text(c, "›", 20,
                Widgets.REF_BLUE, true);
        next.setGravity(Gravity.CENTER);
        next.setPadding(0, 0, 0, dpS(c, 3));
        next.setBackground(pagerArrowBgS(c, fg));
        pager.addView(prev, new LinearLayout.LayoutParams(dpS(c, 40), dpS(c, 32)));
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        ilp.leftMargin = dpS(c, 10);
        ilp.rightMargin = dpS(c, 10);
        pager.addView(ind, ilp);
        pager.addView(next, new LinearLayout.LayoutParams(dpS(c, 40), dpS(c, 32)));

        final Runnable refresh = new Runnable() {
            @Override
            public void run() {
                int g = pgGesture[page[0]];
                boolean second = pgSecond[page[0]];
                stage.removeAllViews();
                stage.addView(new HelpDemoView(c,
                        second ? scene2[g] : scene1[g],
                        second ? notes2[g] : notes1[g]),
                        new FrameLayout.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT, stageH));
                cap.setText(caps[page[0]]);
                ind.setText((page[0] + 1) + " / " + total);
                prev.setAlpha(page[0] == 0 ? 0.35f : 1f);
                next.setAlpha(page[0] == total - 1 ? 0.35f : 1f);
            }
        };
        prev.setOnClickListener(new android.view.View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (page[0] > 0) {
                    page[0]--;
                    refresh.run();
                }
            }
        });
        next.setOnClickListener(new android.view.View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (page[0] < total - 1) {
                    page[0]++;
                    refresh.run();
                }
            }
        });
        refresh.run();
        // v117: 内容套 ScrollView —— 舞台+说明+翻页行 小屏不再被裁
        // (反馈 "窗口文本没显示全"), 全部文本滚动可达
        // v119: 翻页行移出滚动区固定底部 (反馈 "说明文档打开窗口还是
        // 有遮挡" —— 真机截图红框: 翻页钮/页码被窗口底缘裁半; 旧式
        // 翻页行在 ScrollView 内容末尾, 初始视口底缘正好切到它中部)
        // —— 现改为 舞台+说明 在滚动区 (weight=1 收缩), 翻页行固定在
        // 关闭按钮上方恒完整可见, 不随内容高度被裁
        ScrollView sc = new ScrollView(c);
        sc.addView(root, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout wrap = new LinearLayout(c);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.addView(sc, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        pager.setPadding(dpS(c, 6), dpS(c, 4), dpS(c, 6), dpS(c, 6));
        pager.setGravity(Gravity.CENTER_HORIZONTAL);
        wrap.addView(pager, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        android.app.AlertDialog dlg = new android.app.AlertDialog.Builder(c,
                android.R.style.Theme_DeviceDefault_Dialog_NoActionBar)
                .setTitle(gesture < 0 ? LangKit.t("操作说明")
                        : LangKit.f("操作说明 · {0}", titles[gesture]))
                .setView(wrap)
                .setPositiveButton(LangKit.t("关闭"), null)
                .create();
        dlg.show();
        Palette.applyDialogSurface(dlg);
        // v128: 首启自动演示链 —— 关闭 (点关闭钮/返回键) 后再续后续动作
        if (onDismiss != null) {
            dlg.setOnDismissListener(
                    new android.content.DialogInterface.OnDismissListener() {
                @Override
                public void onDismiss(android.content.DialogInterface d) {
                    onDismiss.run();
                }
            });
        }
    }

    /** v128: 静态 dp (无实例上下文取密度) */
    private static int dpS(Context c, float v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }

    /** v128: 翻页圆钮底 静态版 (色值随参; 与实例 pagerArrowBg 同式) */
    private static android.graphics.drawable.GradientDrawable pagerArrowBgS(
            Context c, int fg) {
        android.graphics.drawable.GradientDrawable g =
                new android.graphics.drawable.GradientDrawable();
        g.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        g.setColor((fg & 0x00FFFFFF) | 0x14000000);
        g.setStroke(dpS(c, 1), fg);
        return g;
    }

    /** v117: 演示页说明行 = 该页全部标注文本连接 (多标注不再只显首条;
     *  漢文/日文 分号全形, 英文 半形) */
    private static String joinNoteText(DemoNote[] notes) {
        if (notes == null || notes.length == 0) {
            return "";
        }
        String sep = LangKit.lang() == 2 ? "; " : "；";
        StringBuilder sb = new StringBuilder(notes[0].text);
        for (int i = 1; i < notes.length; i++) {
            sb.append(sep).append(notes[i].text);
        }
        return sb.toString();
    }

    /** v117: 说明演示 翻页圆钮底 (墨色 8% 底纹 + 1dp 墨色描边圆) ——
     *  箭头字符本身用 强调蓝加粗, 圆钮只供形廓 */
    private android.graphics.drawable.GradientDrawable pagerArrowBg() {
        android.graphics.drawable.GradientDrawable g =
                new android.graphics.drawable.GradientDrawable();
        g.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        g.setColor((fg & 0x00FFFFFF) | 0x14000000);
        g.setStroke(dp(1), fg);
        return g;
    }

    /** v115: 图文演示标注 (箭头目标 + 圆角框位置, 均为舞台宽高比例) */
    private static final class DemoNote {
        final String text;
        final float tx;
        final float ty;
        final float bx;
        final float by;

        DemoNote(String text, float tx, float ty, float bx, float by) {
            this.text = text;
            this.tx = tx;
            this.ty = ty;
            this.bx = bx;
            this.by = by;
        }
    }

    /**
     * v115: 说明属图文演示舞台 —— 示意面板 (页色渐变 + 分页栏 + 图标阵)
     * + 场景元素 (编辑态抬起图标/小窗/划动果冻摆动) + 箭头标注框。
     * 全部 Canvas 自绘, 不依赖截图素材。
     * v128: 按反馈 "说明属可视化视图分页栏应该在应用列表上层" —— 分页
     * 胶囊移到 面板顶部 (图标阵上方), 与真实面板 contentRow 恒
     * [分页栏, 应用列表] 的同序对齐; 图标阵整体下移 10dp 让位,
     * 编辑态笔标识对齐胶囊中心。
     * v132: 划动场景 左右箭头 从 胶囊下方 (v128 贴下 +16dp) 移到
     * 分页栏上 (ay=barY, 反馈 "说明属划动可视化图示箭头应该移至
     * 上层分页栏") —— 双向箭头压在胶囊排上。
     */
    private static final class HelpDemoView extends View {
        private final int scene;
        private final DemoNote[] notes;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final int[] pageColors = new int[3];
        private final float dens;

        HelpDemoView(Context c, int scene, DemoNote[] notes) {
            super(c);
            this.scene = scene;
            this.notes = notes;
            dens = c.getResources().getDisplayMetrics().density;
            int pc = Math.max(1, Prefs.pageCount());
            for (int i = 0; i < 3; i++) {
                pageColors[i] = Prefs.pageColor(c, Math.min(i, pc - 1));
            }
        }

        private int dpx(float v) {
            return Math.round(v * dens);
        }

        @Override
        protected void onDraw(Canvas c) {
            float w = getWidth();
            float h = getHeight();
            if (w < 30 || h < 30) {
                return;
            }
            // 背景壁纸示意
            p.setShader(new android.graphics.LinearGradient(0, 0, 0, h,
                    0xFF2B3140, 0xFF171B26,
                    android.graphics.Shader.TileMode.CLAMP));
            c.drawRect(0, 0, w, h, p);
            p.setShader(null);
            // 主面板 (页色渐变)
            float px0 = w * 0.05f;
            float py0 = h * 0.08f;
            float px1 = w * (scene == 2 ? 0.52f : 0.64f);
            float py1 = h * 0.92f;
            RectF panel = new RectF(px0, py0, px1, py1);
            p.setShader(new android.graphics.LinearGradient(px0, py0, px1, py1,
                    pageColors[0], pageColors[1],
                    android.graphics.Shader.TileMode.CLAMP));
            c.drawRoundRect(panel, dpx(12), dpx(12), p);
            p.setShader(null);
            // 图标阵 (2 行 x 2/3 列)
            int cols = scene == 2 ? 2 : 3;
            int rows = 2;
            float cellW = (px1 - px0) / (cols + 0.6f);
            float cellH = (py1 - py0 - dpx(26)) / 2.6f;
            float r = Math.min(cellW, cellH) * 0.30f;
            float[][] centers = new float[cols * rows][];
            int k = 0;
            for (int ry = 0; ry < rows; ry++) {
                for (int cx = 0; cx < cols; cx++) {
                    float ix = px0 + cellW * (cx + 0.8f);
                    // v128: 图标阵整体下移 10dp —— 顶部胶囊区让位
                    float iy = py0 + cellH * (ry + 0.7f) + dpx(10);
                    centers[k] = new float[]{ix, iy};
                    k++;
                    p.setColor(0x33FFFFFF);
                    c.drawCircle(ix, iy, r, p);
                }
            }
            // 编辑态: 抬起一个图标 + 原位虚线 + 拖动箭头 + 笔标识
            if (scene == 1 && centers.length > 1) {
                float ox = centers[1][0];
                float oy = centers[1][1];
                float lx = ox + dpx(8);
                float ly = oy - dpx(14);
                p.setColor(0x99FFFFFF);
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(dpx(1));
                p.setPathEffect(new android.graphics.DashPathEffect(
                        new float[]{dpx(3), dpx(3)}, 0));
                c.drawCircle(ox, oy, r, p);
                p.setPathEffect(null);
                p.setStyle(Paint.Style.FILL);
                p.setColor(0x66000000);
                c.drawCircle(lx + dpx(2), ly + dpx(4), r, p);
                p.setColor(0xFFFFFFFF);
                c.drawCircle(lx, ly, r, p);
                drawArrow(c, lx + r, ly, lx + r + dpx(20), ly + dpx(12),
                        0xCCFFFFFF);
                Widgets.drawPen(c, px1 - dpx(11), py0 + dpx(8), dpx(12),
                        0xFFFFFFFF);
            }
            // v128: 分页栏胶囊 (面板顶部 · 应用列表上层 —— 与真实面板
            // contentRow [分页栏, 应用列表] 同序; 原画在面板底部)
            float barY = py0 + dpx(14);
            float capW = (px1 - px0 - dpx(16)) / 3.4f;
            for (int i = 0; i < 3; i++) {
                float cx0 = px0 + dpx(8) + i * (capW + dpx(5));
                p.setColor(pageColors[i]);
                c.drawRoundRect(new RectF(cx0, barY - dpx(5), cx0 + capW,
                        barY + dpx(5)), dpx(5), dpx(5), p);
            }
            // 小窗场景: 面板右侧一扇小窗
            if (scene == 2) {
                RectF win = new RectF(w * 0.56f, h * 0.10f, w * 0.97f,
                        h * 0.60f);
                p.setColor(0xF5FFFFFF);
                c.drawRoundRect(win, dpx(8), dpx(8), p);
                p.setColor(0xFF3D4450);
                c.drawRoundRect(new RectF(win.left, win.top, win.right,
                        win.top + dpx(13)), dpx(8), dpx(8), p);
                p.setColor(0xFF3D4450);
                c.drawRect(win.left, win.top + dpx(8), win.right,
                        win.top + dpx(13), p);
                p.setColor(0x223D4450);
                for (int i = 0; i < 3; i++) {
                    c.drawRoundRect(new RectF(win.left + dpx(6),
                            win.top + dpx(20) + i * dpx(11), win.right - dpx(8),
                            win.top + dpx(25) + i * dpx(11)), dpx(2), dpx(2), p);
                }
            }
            // 划动场景: 分页栏果冻摆动 + 上下划箭头
            // v121: 划动场景首页改 左右箭头 (反馈 "说明属划动首页应该是
            // 左右箭头") —— 撤 果冻摆动倾斜与 上下划箭头, 胶囊正排 +
            // 沿栏左右双向箭头 (指向 打开设定面板/添加快捷方式面板 两向)
            if (scene == 3) {
                for (int i = 0; i < 3; i++) {
                    float cx0 = px0 + dpx(8) + i * (capW + dpx(5));
                    RectF jr = new RectF(cx0, barY - dpx(6), cx0 + capW,
                            barY + dpx(6));
                    p.setColor(pageColors[i]);
                    c.drawRoundRect(jr, dpx(6), dpx(6), p);
                }
                // 左右箭头: 左箭头 = 向左划 (横排向左 = 划开设定面板),
                // 右箭头 = 向右划 (横排向右 = 划开添加快捷方式面板)
                // v128: 胶囊已在顶部, 箭头贴其下方 (不再 +22dp 压首行图标)
                // v132: 箭头移到 分页栏上 (反馈 "说明属划动可视化图示
                // 箭头应该移至上层分页栏") —— ay = barY 与 胶囊同轴心,
                // 双向箭头压在胶囊排上, 读作 "沿这条栏划动"; 不再悬在
                // 栏下方 (v128 的 +16dp 贴下方口径撤除)
                float ay = barY;
                drawArrow(c, px0 + (px1 - px0) * 0.52f, ay,
                        px0 + (px1 - px0) * 0.24f, ay, 0xCCFFFFFF);
                drawArrow(c, px0 + (px1 - px0) * 0.48f, ay,
                        px0 + (px1 - px0) * 0.76f, ay, 0xCCFFFFFF);
            }
            // v134: 列表滚动场景 (划动手势第 2 页) —— 应用列表中央
            // 双∧∨ (反馈 "可视化划动中的滚动是双'∧∨'"): 上∧下∨ 各两道
            // 平行折线 (双线箭头, 按反馈手绘图示), 指向 上下划动滚动
            if (scene == 4) {
                float gx = (px0 + px1) / 2f;
                float gy = (py0 + py1) / 2f + dpx(8);
                float gw = Math.min(px1 - px0, py1 - py0) * 0.11f;
                p.setColor(0xE6FFFFFF);
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(dpx(2));
                p.setStrokeCap(Paint.Cap.ROUND);
                p.setStrokeJoin(Paint.Join.ROUND);
                for (int k2 = 0; k2 < 2; k2++) {
                    float off = k2 * dpx(3.4f);
                    // 上 ∧ (双线): 顶点在上, 两脚在下
                    c.drawLine(gx - gw, gy - dpx(3) - off,
                            gx, gy - dpx(10) - off, p);
                    c.drawLine(gx, gy - dpx(10) - off,
                            gx + gw, gy - dpx(3) - off, p);
                    // 下 ∨ (双线): 顶点在下, 两脚在上
                    c.drawLine(gx - gw, gy + dpx(3) + off,
                            gx, gy + dpx(10) + off, p);
                    c.drawLine(gx, gy + dpx(10) + off,
                            gx + gw, gy + dpx(3) + off, p);
                }
                p.setStyle(Paint.Style.FILL);
            }
            // 箭头标注
            if (notes != null) {
                for (DemoNote n : notes) {
                    drawNote(c, n, w, h);
                }
            }
        }

        /** 圆角标注框 + 指向目标的箭头 (文字自动换行, 框钳制在舞台内) */
        private void drawNote(Canvas c, DemoNote n, float w, float h) {
            float pad = dpx(6);
            float maxTextW = w - w * n.bx - pad * 2 - dpx(4);
            if (maxTextW < dpx(40)) {
                maxTextW = dpx(40);
            }
            p.setTextSize(dpx(10));
            java.util.ArrayList<String> lines = new java.util.ArrayList<String>();
            StringBuilder cur = new StringBuilder();
            for (int i = 0; i < n.text.length(); i++) {
                char ch = n.text.charAt(i);
                cur.append(ch);
                if (p.measureText(cur.toString()) > maxTextW
                        && cur.length() > 1) {
                    cur.deleteCharAt(cur.length() - 1);
                    lines.add(cur.toString());
                    cur = new StringBuilder();
                    cur.append(ch);
                }
            }
            if (cur.length() > 0) {
                lines.add(cur.toString());
            }
            float lineH = dpx(13);
            float boxW = 0;
            for (String s : lines) {
                boxW = Math.max(boxW, p.measureText(s));
            }
            boxW += pad * 2;
            float boxH = lines.size() * lineH + pad * 2 - dpx(3);
            float bx = Math.min(w * n.bx, w - boxW - dpx(2));
            float by = Math.min(h * n.by, h - boxH - dpx(2));
            RectF box = new RectF(bx, by, bx + boxW, by + boxH);
            p.setColor(0xEE1E2430);
            c.drawRoundRect(box, dpx(8), dpx(8), p);
            p.setColor(0xFF5698C3);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(dpx(1));
            c.drawRoundRect(box, dpx(8), dpx(8), p);
            p.setStyle(Paint.Style.FILL);
            p.setColor(0xFFFFFFFF);
            float ty0 = by + pad + dpx(9);
            for (String s : lines) {
                c.drawText(s, bx + pad, ty0, p);
                ty0 += lineH;
            }
            float tx = w * n.tx;
            float tyy = h * n.ty;
            float sx;
            float sy;
            if (tx < box.left) {
                sx = box.left;
                sy = box.centerY();
            } else if (tx > box.right) {
                sx = box.right;
                sy = box.centerY();
            } else if (tyy < box.top) {
                sx = box.centerX();
                sy = box.top;
            } else {
                sx = box.centerX();
                sy = box.bottom;
            }
            drawArrow(c, sx, sy, tx, tyy, 0xCC5698C3);
        }

        /** 箭头 (线 + 三角头) */
        private void drawArrow(Canvas c, float x0, float y0, float x1,
                               float y1, int color) {
            p.setColor(color);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(dpx(1.6f));
            c.drawLine(x0, y0, x1, y1, p);
            p.setStyle(Paint.Style.FILL);
            double ang = Math.atan2(y1 - y0, x1 - x0);
            float ah = dpx(5.5f);
            double a1 = ang + Math.toRadians(150);
            double a2 = ang - Math.toRadians(150);
            android.graphics.Path path = new android.graphics.Path();
            path.moveTo(x1, y1);
            path.lineTo((float) (x1 + ah * Math.cos(a1)),
                    (float) (y1 + ah * Math.sin(a1)));
            path.lineTo((float) (x1 + ah * Math.cos(a2)),
                    (float) (y1 + ah * Math.sin(a2)));
            path.close();
            c.drawPath(path, p);
        }
    }

    /**
     * v134: 说明属 手势栏名图标 (反馈 "说明属点击栏、长按栏、划动栏名称
     * 改为以图标形式显示（根据图示，点击为准星，长按在准星外围增加一圈，
     * 划动是左右箭头）"):
     * - kind 0 点击 = 准星: 主环 + 中心点 + 环缘向外的 四向刻线;
     * - kind 1 长按 = 准星 + 外圈 (双环准星, 外圈示 按压持续);
     * - kind 2 划动 = 左右双向箭头 (与 划动可视化首页 沿栏双向箭头同语)。
     * 全 Canvas 自绘, 墨色随栏名原色 (浅面板深墨 / 深面板浅墨)。
     */
    private static final class GestureGlyph extends View {
        private final int kind;
        private final int ink;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

        GestureGlyph(Context c, int kind, int ink) {
            super(c);
            this.kind = kind;
            this.ink = ink;
        }

        @Override
        protected void onDraw(Canvas c) {
            float w = getWidth();
            float h = getHeight();
            if (w < 8 || h < 8) {
                return;
            }
            float cx = w / 2f;
            float cy = h / 2f;
            float u = Math.min(w, h);
            p.setColor(ink);
            if (kind == 2) {
                // 左右双向箭头: 横线 + 两端 V 头
                float half = w * 0.30f;
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(Math.max(1.6f, u * 0.075f));
                p.setStrokeCap(Paint.Cap.ROUND);
                p.setStrokeJoin(Paint.Join.ROUND);
                c.drawLine(cx - half, cy, cx + half, cy, p);
                float ah = u * 0.16f;
                float aw = u * 0.10f;
                // 左头 (指向左)
                c.drawLine(cx - half, cy, cx - half + ah, cy - aw, p);
                c.drawLine(cx - half, cy, cx - half + ah, cy + aw, p);
                // 右头 (指向右)
                c.drawLine(cx + half, cy, cx + half - ah, cy - aw, p);
                c.drawLine(cx + half, cy, cx + half - ah, cy + aw, p);
                p.setStyle(Paint.Style.FILL);
                return;
            }
            // 准星 (点击) / 双环准星 (长按)
            float r = u * 0.24f;
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(Math.max(1.4f, u * 0.06f));
            p.setStrokeCap(Paint.Cap.ROUND);
            // 长按: 准星外围加一圈
            if (kind == 1) {
                c.drawCircle(cx, cy, r * 1.62f, p);
            }
            // 主环
            c.drawCircle(cx, cy, r, p);
            // 四向刻线: 自环缘向外延伸
            float ext = u * 0.17f;
            c.drawLine(cx, cy - r, cx, cy - r - ext, p);
            c.drawLine(cx, cy + r, cx, cy + r + ext, p);
            c.drawLine(cx - r, cy, cx - r - ext, cy, p);
            c.drawLine(cx + r, cy, cx + r + ext, cy, p);
            // 中心点
            p.setStyle(Paint.Style.FILL);
            c.drawCircle(cx, cy, Math.max(1.4f, u * 0.075f), p);
        }
    }

    /**
     * 字体属 (v20 累加制): 系统/黑体/宋体/等宽 + 已导入自设字体逐款成项
     * (以字体名显示), 末位恒 "自设…" = 再导入下一款 (不再替换首次导入)。
     * v110: 恢复等宽归位索引 3 (内置字族 monospace 映射, 零包体; v108 曾
     * 被内置楷体占用, v109 按 1MB 规则取消楷体后索引空置), 预设回四档;
     * 自设字体仍从索引 4 起, 显示列下标与 Prefs 索引直映射 (存档兼容)。
     */
    private void buildFontSection() {
        LinearLayout fontBody = new LinearLayout(ctx);
        fontBody.setOrientation(LinearLayout.VERTICAL);
        String[] imported = FontKit.importedNames();
        int sel = Prefs.font();
        String curName;
        if (sel <= 3) {
            curName = new String[]{LangKit.t("系统"), LangKit.t("黑体"),
                    LangKit.t("宋体"), LangKit.t("等宽")}[Math.max(0,
                    Math.min(3, sel))];
        } else {
            String nm = sel - 4 < imported.length ? imported[sel - 4] : null;
            curName = nm != null ? nm : LangKit.t("自设");
        }
        TextView cur = Widgets.text(ctx, LangKit.f("当前：{0}", curName), 13,
                sub, false);
        cur.setPadding(dp(6), dp(2), dp(6), dp(6));
        fontBody.addView(cur);
        // v110: 预设回四档 系统/黑体/宋体/等宽 (等宽归位索引 3, monospace
        // 映射零包体), 自设字体仍从索引 4 起 —— 显示列与 Prefs 索引直映射
        java.util.List<String> names = new java.util.ArrayList<String>();
        names.add(LangKit.t("系统"));
        names.add(LangKit.t("黑体"));
        names.add(LangKit.t("宋体"));
        names.add(LangKit.t("等宽"));
        for (int i = 0; i < imported.length; i++) {
            names.add(imported[i]);
        }
        names.add(LangKit.t("自设"));
        final int lastIdx = names.size() - 1;
        int selIdx;
        if (sel <= 3) {
            selIdx = sel;
        } else {
            int k = sel - 4;
            selIdx = k < imported.length ? 4 + k : lastIdx;
        }
        Widgets.SegRow fs = new Widgets.SegRow(ctx,
                names.toArray(new String[names.size()]),
                Math.max(0, Math.min(lastIdx, selIdx)), fg, sub, accent);
        // v134: 各字体名称按各自字体渲染 (反馈 "字数属各字体名称应该按照
        // 各字体渲染，而不再是当前字体（除了"自设"名称）") —— 系统/黑体/
        // 宋体/等宽/各导入字体名 各按 FontKit.typeface(对应档) 出字;
        // 末位 "自设…" 保持当前字体 (faces 置 null 不覆盖)
        android.graphics.Typeface[] faces =
                new android.graphics.Typeface[names.size()];
        faces[0] = FontKit.typeface(0);
        faces[1] = FontKit.typeface(1);
        faces[2] = FontKit.typeface(2);
        faces[3] = FontKit.typeface(3);
        for (int i = 0; i < imported.length; i++) {
            faces[4 + i] = FontKit.typeface(4 + i);
        }
        fs.setItemFaces(faces);
        fs.setOnPick(new Widgets.SegRow.OnPick() {
            @Override
            public void onPick(int idx) {
                if (idx == lastIdx) {
                    // 再点自设 = 导入下一款 (累加, 不替换)
                    host.requestPickFont();
                    return;
                }
                // 显示列下标 -> Prefs 字体索引 (0..3 直映射, 其后 4+i)
                Prefs.font(idx <= 3 ? idx : 4 + (idx - 4));
                FontKit.applyTree(SettingsSheet.this);
                AppRepo.invalidate();
                host.onPanelModelChanged();
                rebuild();
            }
        });
        // 侧栏模式面板较窄: 字体选项横向可滚, 自设不再被挤出
        HorizontalScrollView fhs = new HorizontalScrollView(ctx);
        fhs.setHorizontalScrollBarEnabled(false);
        fhs.addView(fs, new HorizontalScrollView.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        fontBody.addView(fhs, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        content.addView(section(LangKit.t("字体"), fontBody), secLp());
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
            host.toast(LangKit.f("备份失败: {0}", t.getMessage()));
        }
    }

    private void restore() {
        try {
            host.requestRestore();
        } catch (Throwable t) {
            host.toast(LangKit.f("恢复失败: {0}", t.getMessage()));
        }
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
