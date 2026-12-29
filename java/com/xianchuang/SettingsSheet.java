package com.xianchuang;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.DialogInterface;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.BlurMaskFilter;
import android.graphics.LinearGradient;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Shader;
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

        /** v368: 拖动中轻量同步 (只刷主面板, 不改设定面板几何) */
        void onPanelModelChangedLight();

        void onPanelStructureChangedLight();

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
    private final InkContent content;
    private final Widgets.TabBar tabBar;
    private final ScrollView scroller;
    private int tab = 1;
    /** v369: 页色弹窗当前指向的页 (-1 = 不是页色弹窗, 是自设底图色窗) */
    private int colorPage = -1;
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
    /** v360n: 本页是否已经摆过属卡 (决定属间与首属的上边距) */
    private boolean secSeen;

    /** v261: 样式属容器 (换芯片只重建这三行) */
    private LinearLayout styleBodyRef;

    /** 芯片行横向滚动位置 (标签 -> x) */
    private final HashMap<String, Integer> chipScroll = new HashMap<String, Integer>();

    /** v55: 本次重建是否由切页签触发 (v71 起切页签恒回顶, 其余按锚点) */
    private boolean tabSwitch;

    /** v263: 手指正压在滑杆上 —— 期间任何结构刷新都推迟, 否则设定面板
     *  会在拖动中途整表重建, 滑杆视图被换掉, 表现为"只能点选, 拖不动" */
    private boolean sliderDragging;

    /** v257: 竖排弹幕跟手 —— 每次落点/位移都交给 WarCry 记下 */
    @Override
    public boolean dispatchTouchEvent(MotionEvent ev) {
        WarCry.track(ev);
        if (ev != null && (ev.getActionMasked() == MotionEvent.ACTION_UP
                || ev.getActionMasked() == MotionEvent.ACTION_CANCEL)) {
            // v263: 抬手/取消恒解除"拖动中"锁, 免得中断后结构刷新一直被推迟
            sliderDragging = false;
        }
        return super.dispatchTouchEvent(ev);
    }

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
        content = new InkContent(c);
        // 左内边距含页签栏宽 (页签悬浮于滚动区左侧; 沉浸时内容补住空档)
        // v72: 底部留白 28dp —— 末行 (节气滑块) 滚到底时完整露出
        // v360m: 底部留白归零 —— 末属蒙版直接贴面板底缘
        // v360u: 底留白回 3dp 微呼吸 (14dp 会让末属之下多出一条面板底色)
        content.setPadding(tabInset + dp(4), dp(4), dp(4), dp(3));
        scroller.addView(content, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        // v191: 只把 三面板名称 / 名称线框 交给莫奈强调色 —— 面板底、盒子底、
        // 其他芯片一律维持 v189 (反馈 "退回到 v189 版本, 只给三面板名称、
        // 名称线框莫奈取色"), 所以这里单独传莫奈色, 不动 accent 字段
        tabBar = new Widgets.TabBar(c, new String[]{LangKit.t("布局"), LangKit.t("美化"), LangKit.t("繁项")}, 1,
                fg, sub, accentMonet(), true);
        // v136: 三面板名称改牌匾形制 (反馈 "布局/美化/繁项三面板名称改牌匾
        // 风格 (金书深木)") —— 深木匾面 + 金边 + 金书; 添加入口的三签
        // (应用/快捷方式/网页) 不启用, 保持原指针页签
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

    /** v360k: 面板自身形状 —— 底缘两角随圆角收, 底边贴屏幕时不收
     *  (原来底一律方角, 页签条/内容的圆角外会露出方形直边) */
    private float sheetRadius;
    private final Path sheetClip = new Path();

    private void applySheetShape() {
        float r = sheetRadius;
        if (r < 0f) {
            r = dp(22);
        }
        android.graphics.drawable.GradientDrawable g =
                new android.graphics.drawable.GradientDrawable();
        // v360v: 属框之外的背景层取消莫奈取色 —— 原来是 mist(cardBg,26),
        // 即把莫奈/壁纸色按 26% 混进面板底, 属与属之间的空当整片偏蓝;
        // 改为系统亮/暗中性色, 面板底不再随壁纸与莫奈色变化
        g.setColor(sheetBg());
        // v360y: 面板底四角全方 (撤 v360x 的左下 16dp 圆角)
        g.setCornerRadii(new float[]{0, 0, 0, 0, 0, 0, 0, 0});
        setBackground(g);
    }

    @Override
    protected void onLayout(boolean ch, int l, int t, int r, int b) {
        super.onLayout(ch, l, t, r, b);
        // v360w: 面板底缘两侧改直边 —— 半径恒 0, 不再按"是否贴屏底"在
        // 22dp / 方角之间切换 (那个切换也是打开时左下角收角动画的来源)
        if (sheetRadius != 0f) {
            sheetRadius = 0f;
            applySheetShape();
        }
        // v360w: 布局完再收口 —— 内容实高此时才是新的, 面板比内容高就
        // 收到底缘贴内容 (不再靠手动 measure, 也就不会再出那条空指针)
        final int need = content.getHeight();
        if (need > 0 && getHeight() > need + dp(1)) {
            post(new Runnable() {
                @Override
                public void run() {
                    try {
                        if (content.getHeight() == need) {
                            resize(need);
                        }
                    } catch (Throwable t) {
                        // 不崩
                    }
                }
            });
        }
    }

    /** 子视图一并裁进同一圆角, 免得页签条/属卡在底的圆角外留直角 */
    @Override
    protected void dispatchDraw(Canvas cv) {
        if (sheetRadius <= 0.5f) {
            super.dispatchDraw(cv);
            return;
        }
        int sv = cv.save();
        float r = sheetRadius;
        sheetClip.reset();
        sheetClip.addRoundRect(0, 0, getWidth(), getHeight(),
                new float[]{0, 0, 0, 0, 0, 0, r, r}, Path.Direction.CW);
        cv.clipPath(sheetClip);
        super.dispatchDraw(cv);
        cv.restoreToCount(sv);
    }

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
        content.setPadding(tabInset + dp(4), dp(4), dp(4), dp(3));
        tabBar.setTranslationX(0f);
        tabBar.setAlpha(1f);
    }

    private int dp(float v) {
        return Math.round(v * ctx.getResources().getDisplayMetrics().density);
    }

    /**
     * v192: 统一强调色 —— 三面板名称/名称线框、字体属选项、翻译属选项 共用。
     *
     * 为什么不再直接用 system_accent1: 本机 Android 的 system_accent1 恒为
     * 系统默认蓝 (与壁纸无关), 于是 "莫奈取色" 一直出钢蓝, 与面板的
     * 壁纸色/自设色对不上。改取 底色栏生效色 (rightColor: 壁纸取色档=壁纸
     * 均值, 自设色档=自设色) —— 与滑杆、抹痕同源; 再按亮暗补一档亮度,
     * 保证在面板底上读得出。
     */
    private int accentMonet() {
        // 亮色下 accent 本来就是 莫奈强调色 (用户认可的那档), 暗色沿用同一个
        // 色源再提亮 —— 不再走 "亮=莫奈 / 暗=写死钢蓝" 的两套色
        int base = Palette.monetAccent(ctx) | 0xFF000000;
        int l = (int) (0.299 * ((base >> 16) & 0xFF)
                + 0.587 * ((base >> 8) & 0xFF) + 0.114 * (base & 0xFF));
        if (dark == 1) {
            if (l < 140) {
                return Palette.blend(base, 0xFFFFFFFF, 0.46f) | 0xFF000000;
            }
            return Palette.blend(base, 0xFFFFFFFF, 0.10f) | 0xFF000000;
        }
        if (l > 200) {
            return Palette.blend(base, 0xFF000000, 0.34f) | 0xFF000000;
        }
        return base;
    }

    private void resolveTheme() {
        // 面板主题属已移除: 恒跟随系统亮暗
        boolean isDark = Palette.isSystemDark(ctx);
        dark = isDark ? 1 : 0;
        cardBg = isDark ? 0xFF1F2227 : 0xFFFCFDFE;
        // 属名 / 行名: 浅色面板 = 黑色, 深色面板 = 浅字 (不用蓝)
        fg = isDark ? 0xFFE6E9EE : 0xFF111111;
        sub = isDark ? 0xFF9AA3AD : 0xFF7A848E;
        // v193: 暗色不再写死 0xFF8AB8E8 —— 那正是 "为何一直是蓝色" 的根因:
        // 亮色档走莫奈、暗色档走常量钢蓝, 切暗色后整块 UI 立刻变蓝。
        // 现两档同源 (莫奈强调色), 暗色只补一档亮度。
        accent = accentMonet();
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
                tabBar.setBackground(tabBoardBg());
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
        // v360u: 撤 果冻边角入场 —— 打开瞬间左下角会被这条动画裁出
        // 一道收角, 只留 140ms 淡入
    }

    public void close() {
        // v369: 收起设定面板 = 页色卡片一并摘掉 —— 旧版卡片挂在面板根上,
        // 只把面板设 GONE, 下次打开又原样冒出来
        dismissColorPopup();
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
        // v263: 拖动中一律推迟 (v261 把结构变更合并到下一帧, 同步的
        // suppressRebuild 已复位, 旧判断失效 -> 拖动途中整表重建,
        // 滑杆被换掉, 只见点选不见滑动)
        if (suppressRebuild || sliderDragging) {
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
        // v360w: 不再手动 content.measure(...) —— 在整个视图树正被
        // ViewRootImpl 遍历 (滑杆拖动 / 属页重建) 时强行 measure 子层,
        // 会让某个 ViewGroup 的 mChildren 里出现 null, 随后
        // ViewGroup.resolvePadding -> View.isLayoutDirectionInherited
        // 空指针崩溃 (真机报错栈就是这条)。改用已经布局好的实高。
        int ch = -1;
        try {
            int h = content.getHeight();
            if (h <= 0) {
                h = content.getMeasuredHeight();
            }
            ch = h;
        } catch (Throwable t) {
            ch = -1;
        }
        if (ch <= 0) {
            resize(availH);
            return;
        }
        // v360m: 高度恒等于内容实高 —— 末属卡底缘与面板底缘重合
        resize(Math.min(availH, ch));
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

    /** v261: 只重建样式属 (风格/形状/点缀 三行芯片) —— 换一种样式时
     *  整页重建太贵 (每行十几枚芯片 + 各属取 Prefs), 触发一次就掉帧;
     *  样式的选中态只落在这三行, 局部重建即可 */
    private void rebuildStyleSection() {
        final LinearLayout body = styleBodyRef;
        if (body == null || body.getParent() == null) {
            rebuild();
            return;
        }
        try {
            body.removeAllViews();
            body.addView(styleChipRow(), rowLp());
            body.addView(shapeChipRow(), rowLp());
            body.addView(decorChipRow(), rowLp());
            // v361: 新行不带背景 —— 按与 section() 同一口径重铺各栏蒙版,
            // 否则一按选项, 风格/形状/点缀三行的小圆角卡整片消失
            decorateStackRows(body, false, LangKit.t("样式"));
        } catch (Throwable t) {
            rebuild();
        }
    }

    private void rebuild() {
        // v43: 切页签/刷新先复位页签 (沉浸态不跨重建); 恢复滚动位置触发的
        // scroll 变化不触发沉浸 (短窗抑制, 布局就位后解除)
        resetImmersive();
        imSuppress = true;
        resolveTheme();
        // v98: 各属蒙版回归 v85 —— 面板底壁纸色着色 26% (v85 附图实测), v86 的
        // 饱和度增强撤除 (mist 内), 深艳蒙版回 v85 浅蒙版
        applySheetShape();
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
        secSeen = false;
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
        // v360p: 每次重建后都按内容实高收口 —— 切页签/换属后内容变矮时,
        // 面板底缘跟着收到内容底, 末属之下不再留一条面板底色 (旧版只在
        // 打开面板那一下算过高, 之后一直沿用旧高)
        content.post(new Runnable() {
            @Override
            public void run() {
                try {
                    int cur = getHeight();
                    if (cur > 0) {
                        resizeToContent(cur);
                    }
                } catch (Throwable t) {
                    // 不崩
                }
            }
        });
        content.postDelayed(new Runnable() {
            @Override
            public void run() {
                try {
                    int cur = getHeight();
                    if (cur > 0) {
                        resizeToContent(cur);
                    }
                } catch (Throwable t) {
                    // 不崩
                }
            }
        }, 140);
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
                        if (u) {
                            host.onPanelStructureChangedLight();
                        } else {
                            host.onPanelStructureChanged();
                        }
                    }
                });
        // v29: 前景占比 (双引擎共用) —— 前景图形在底板中的占比
        // (快捷方式前景 / 自设前景 / 轮盘同一合成自动同步);
        // v40: 范围 30..100 —— 前景恒不放大 (调前景图标不再变大)
        // v175: 前景滑杆两端收窄 (30..100 -> 55..100), 反馈 "左右两端
        // 数值差距不要这么大"
        View rFg = sliderRow(LangKit.t("前景"), Prefs.fgRatio(), 55, 100,
                new Widgets.DualTrackSlider.OnProgress() {
                    @Override
                    public void onProgress(float v, boolean u) {
                        Prefs.fgRatio(pctR(v, 55, 100));
                        if (u) {
                            host.onPanelModelChangedLight();
                        } else {
                            host.onPanelModelChanged();
                        }
                    }
                });
        
            // v360: 比例属不再出「名称」栏 (补丁线口径) —— 名称占比仍按
            // Prefs.ratioName 渲染, 只是把这一行滑杆撤掉
            View rPage = sliderRow(LangKit.t("分页"), Prefs.ratioPage(), 0, 100,
                    new Widgets.DualTrackSlider.OnProgress() {
                        @Override
                        public void onProgress(float v, boolean u) {
                            Prefs.ratioPage(pct(v));
                            if (u) {
                                host.onPanelStructureChangedLight();
                            } else {
                                host.onPanelStructureChanged();
                            }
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
                g2.addView(rPage, new LinearLayout.LayoutParams(wlp));
                ratioBody.addView(g1, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT));
                ratioBody.addView(g2, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT));
            } else {
                ratioBody.addView(rIcon, rowLp());
                // v272: 应用列表里没有任何前景覆盖时, 前景滑杆无意义 ——
                // 按反馈隐藏该行 (列表里出现前景后重建即恢复)
                if (hasAnyForeground()) {
                    ratioBody.addView(rFg, rowLp());
                }
                ratioBody.addView(rPage, rowLp());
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
        if (Prefs.homePos() != 0) {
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
        
            LinearLayout posBody = new LinearLayout(ctx);
            posBody.setOrientation(LinearLayout.VERTICAL);
            String[] homeNames = {LangKit.t("居下"), LangKit.t("居左"), LangKit.t("居右")};
            LinearLayout homeRow = optionRow(LangKit.t("主页"), 1.45f);
            for (int i = 0; i < 3; i++) {
                final int idx = i;
                Widgets.HomeBlock bk = new Widgets.HomeBlock(ctx, i);
                LinearLayout cell = blockCell(bk, homeNames[i],
                        Prefs.homePos() == i);
                cell.setOnClickListener(new OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        Prefs.homePos(idx);
                        // v146: 撤 v144 的"切方位先清图标缓存" —— 清完
                        // 首轮重建拿到的常是空图, 整片格子回落首字牌
                        // (反馈 "名称居左/右 应用列表像空了")
                        host.onPanelStructureChanged();
                        // v145: 结构重建与图标合成不同步 —— 稍后再排一次,
                        // 避免 "切完方位 应用列表只剩首字牌/空白"
                        final View self = v;
                        self.postDelayed(new Runnable() {
                            @Override
                            public void run() {
                                try {
                                    host.onPanelStructureChanged();
                                } catch (Throwable tR) {
                                    // 面板已关
                                }
                            }
                        }, 320);
                    }
                });
                homeRow.addView(cell, cellLp());
            }
            String[] nameNames = {LangKit.t("居下"), LangKit.t("居左"), LangKit.t("居右")};
            LinearLayout nameRow = optionRow(LangKit.t("名称"), 1.45f);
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
                        final View self2 = v;
                        self2.postDelayed(new Runnable() {
                            @Override
                            public void run() {
                                try {
                                    host.onPanelStructureChanged();
                                } catch (Throwable tR2) {
                                    // 面板已关
                                }
                            }
                        }, 320);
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
        // v198: 抹痕里的数字与其它选项同色 (选中只靠抹痕 + 加粗)
        final TextView num = Widgets.text(ctx, String.valueOf(val), 16, fg, true);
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
        // v254: 列 回到纵向栈 (v250 形态); 行仍横向一排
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
        View selCell = null;
        for (int v = 1; v <= maxV; v++) {
            final int vv = v;
            boolean on = v == curV;
            String cellText = String.valueOf(v);
            if (kind == 2) {
                // v126: 已有页 = 其页名 (自拟或默认 页N/ペN/one..nine);
                // 未开启页 = 默认页名 (新建后即此名, 旧档留名的照旧)
                cellText = Prefs.pageName(v - 1);
            }
            // v243: 旧的 左侧抹痕 / 选中抹痕+蓝环 全部撤除
            // v246: 各选项无线框; 当前页名 = 抹痕 + 强调色加粗, 光柱由
            // 整排背景 (RadialGlow) 从当前页名 向正左 打出单束光。
            TextView t = Widgets.text(ctx, cellText, kind == 2 ? 15 : 16,
                    kind == 2 && on ? Palette.monetAccent(ctx) : fg, on);
            // v250 原状: 页 选项内边距/字号/间距一律不动 (v251 曾误改, 现撤回)
            if (on) {
                // v248: 行/列/页 三种弹窗 的 当前选项 统一抹痕 (不再描线框);
                // 页弹窗另有整排左向光柱
                t.setBackground(new Widgets.SmearMask(
                        dark == 1 ? 0xFF2A2F36 : 0xFFF4F6F9, dark == 1,
                        dp(13), false, 0f));
            }
            // v255: 行/列 选项改正方形 28x28 (数字居中) —— 反馈 "在其基础上
            // 把行的水平方向长度调跟列纵向方向长度一致"; 每格长度 28dp,
            // 竖排只留 下 3dp、横排只留 右 3dp, 四格总长都是
            // 16 + 4x28 + 4x3 = 140dp, 行窗横向总长 = 列窗纵向总长
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    kind == 2 ? ViewGroup.LayoutParams.WRAP_CONTENT : dp(28),
                    kind == 2 ? ViewGroup.LayoutParams.WRAP_CONTENT : dp(28));
            if (kind != 2) {
                t.setGravity(Gravity.CENTER);
                t.setIncludeFontPadding(false);
                if (vert) {
                    lp.bottomMargin = dp(3);
                } else {
                    lp.rightMargin = dp(3);
                }
            } else {
                // 页: 恢复 v250 的左右 3dp 格距 (v251-v254 误改过, 不动)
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
                // v243: 9 个分页上方都放笔 (反馈 "给9个分页上方都添加笔")
                // —— 未开启的页也能先命名, 应用页数后直接沿用
                LinearLayout cell = new LinearLayout(ctx);
                cell.setOrientation(LinearLayout.VERTICAL);
                cell.setGravity(Gravity.CENTER_HORIZONTAL);
                FrameLayout penWrap = new FrameLayout(ctx);
                Widgets.PenView pen = new Widgets.PenView(ctx);
                pen.setInk(on ? Palette.monetAccent(ctx) : sub);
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
                cell.addView(t, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT));
                if (on) {
                    selCell = cell;
                }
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
            // v246: 当前页名 = 灯头 —— 单束锥形光柱只向正左; cells 留
            // 内边距给灯头光晕与光柱起点
            cells.setPadding(dp(14), dp(6), dp(14), dp(6));
            if (selCell != null) {
                cells.setBackground(new Widgets.RadialGlow(selCell,
                        Palette.monetAccent(ctx)));
            }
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
        // v409: 先隐身再定位 —— 弹窗定位在 post 里算, 若先画出会先在左上角
        // 闪一帧 (反馈 "左上部分短暂残影"), 定位完成再显出来
        pickerBox.setAlpha(0f);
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
                    // v252: 行/列/页 全部横向一排 —— 弹窗竖直中心与数字芯片
                    // 中心同一水平线; 行/列 让 "当前值" 那格正压在芯片上,
                    // 页数 (滚动容器) 整排居中
                    if (vert) {
                        // 列 (纵向): 当前值那格与 "列" 芯片重合, 上下对称展开
                        float selCenterX = pw / 2f;
                        float selCenterY = ph / 2f;
                        int idx = curV - 1;
                        if (idx >= 0 && idx < pickerBox.getChildCount()) {
                            View sv = pickerBox.getChildAt(idx);
                            selCenterX = sv.getLeft() + sv.getWidth() / 2f;
                            selCenterY = sv.getTop() + sv.getHeight() / 2f;
                        }
                        x = loc[0] + anchor.getWidth() / 2f - selCenterX - ol[0];
                        y = loc[1] + anchor.getHeight() / 2f - selCenterY - ol[1];
                    } else {
                        // 行 / 页: 横向一排, 整排居中压在芯片中线上
                        x = loc[0] + anchor.getWidth() / 2f - pw / 2f - ol[0];
                        y = loc[1] + anchor.getHeight() / 2f - ph / 2f - ol[1];
                    }
                    x = Math.max(ol[0] + dp(6),
                            Math.min(ol[0] + overlay.getWidth() - pw - dp(6), x));
                    y = Math.max(ol[1] + dp(6),
                            Math.min(ol[1] + overlay.getHeight() - ph - dp(6), y));
                    pickerBox.setX(x);
                    pickerBox.setY(y);
                    pickerBox.setAlpha(1f);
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
                pickerBox.setAlpha(1f);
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
    /** v360y: 左侧页签条底板 —— 上两角 16dp, 下两角直角 (左下角整块
     *  铺满页签条底色, 不再透出面板背景层那块方角) */
    private android.graphics.drawable.GradientDrawable tabBoardBg() {
        android.graphics.drawable.GradientDrawable g =
                new android.graphics.drawable.GradientDrawable();
        g.setColor(cardBg);
        float r = dp(16);
        // 顺序: 左上 / 右上 / 右下 / 左下
        // v360z: 只有左下角留直角 (整块铺满页签条底色, 不透出背景层),
        // 左上 / 右上 / 右下 全是 16dp 圆角
        g.setCornerRadii(new float[]{r, r, r, r, r, r, 0, 0});
        return g;
    }

    /** v360v: 面板背景 (各属线框之外那层) —— 系统亮/暗中性色, 不掺莫奈色 */
    private int sheetBg() {
        return dark == 1 ? 0xFF15181C : 0xFFE9EDF1;
    }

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

    /** v361: 属内各栏蒙版 —— 首栏上两角、末栏下两角 12dp 圆角, 中间栏方角,
     *  栏间留缝 (缝里透出面板底, 即"呼吸"); body 本身即一横排时整块铺一块。
     *  抽成方法是因为「换风格/形状/点缀只重建样式属三行」那条快路径
     *  重建出来的新行不带背景, 反馈"按样式属任一选项各栏蒙版线框会消失" ——
     *  重建后必须原样再铺一次, 两处共用一个口径。 */
    private void decorateStackRows(ViewGroup bodyGrp, boolean oneRow, String name) {
        // v360ab: 属内各栏各自的蒙版 —— 首栏上两角、末栏下两角 12dp 圆角,
        // 中间栏方角, 栏间 6dp 空隙 (空隙里透出的是面板底, 即"呼吸")
        if (oneRow) {
            float r1 = dp(12);
            try {
                android.graphics.drawable.GradientDrawable rg1 =
                        new android.graphics.drawable.GradientDrawable();
                rg1.setColor(mist(cardBg, 13));
                rg1.setCornerRadii(new float[]{r1, r1, r1, r1, r1, r1, r1, r1});
                bodyGrp.setBackground(rg1);
                bodyGrp.setPadding(dp(8), dp(7), dp(8), dp(7));
                bindDashes(bodyGrp, bodyGrp);
            } catch (Throwable t) {
                // 不崩
            }
        }
        int rowN = (bodyGrp == null || oneRow) ? 0 : bodyGrp.getChildCount();
        // v360am: 方位属 / 主题属 的两栏之间再松开一点 —— 这两属里栏与栏
        // 各自有块状缩略(方格 / 底图预览), 6dp 缝显得贴在一起
        int rowGap = dp(6);
        if (name.equals(LangKit.t("方位")) || name.equals(LangKit.t("主题"))) {
            rowGap = dp(12);
        }
        for (int i = 0; i < rowN; i++) {
            View row = bodyGrp.getChildAt(i);
            if (row == null) {
                continue;
            }
            float rr = dp(12);
            float[] cs;
            if (rowN == 1) {
                cs = new float[]{rr, rr, rr, rr, rr, rr, rr, rr};
            } else if (i == 0) {
                cs = new float[]{rr, rr, rr, rr, 0, 0, 0, 0};
            } else if (i == rowN - 1) {
                cs = new float[]{0, 0, 0, 0, rr, rr, rr, rr};
            } else {
                cs = new float[]{0, 0, 0, 0, 0, 0, 0, 0};
            }
            try {
                android.graphics.drawable.GradientDrawable rg =
                        new android.graphics.drawable.GradientDrawable();
                rg.setColor(mist(cardBg, 13));
                rg.setCornerRadii(cs);
                row.setBackground(rg);
            } catch (Throwable t) {
                // 不崩
            }
            row.setPadding(dp(8), dp(7), dp(8), dp(7));
            bindDashes(row, row);
            if (i > 0) {
                ViewGroup.LayoutParams vlp = row.getLayoutParams();
                if (vlp instanceof LinearLayout.LayoutParams) {
                    ((LinearLayout.LayoutParams) vlp).topMargin = rowGap;
                    row.setLayoutParams(vlp);
                }
            }
        }
    }

    private LinearLayout section(String name, View body) {
        InkCard sec = new InkCard(ctx, name);
        // v360ab: 属名标题不再被蒙版线框覆盖 —— 卡本身素底, 蒙版只落在
        // 属下的各栏 (竖排栏名 + 选项) 上, 栏与栏之间留出呼吸缝
        sec.bare = true;
        sec.setPadding(dp(12), 0, dp(12), dp(2));
        // v136: 属名题头改 一圈两弧 (反馈 "各属标签……改成一圈两弧这种")
        // —— 撤两侧对称虚线, 属名外套细圆环, 环外左右各一道缓弧收向
        // 面板边; 宋式 团窠 语汇, 留白为主 (见 Widgets.SectionHead)
        Widgets.SectionHead head = new Widgets.SectionHead(ctx, name, fg, 15f);
        // v365: 属名条抬到 40dp —— 给彩墨飞溅留出上下余地, 不再被 30dp
        // 的框切成一道硬边
        sec.addView(head, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(40)));
        LinearLayout bodyWrap = new LinearLayout(ctx);
        bodyWrap.setOrientation(LinearLayout.VERTICAL);
        bodyWrap.setPadding(dp(4), dp(6), 0, 0);
        bodyWrap.addView(body, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        sec.addView(bodyWrap, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        // v360ad: body 自己就是一行 (横向排布, 如 行列属 行/列/页) 时整块铺
        // 一个蒙版 —— 按子项切会让首项少一道外边距, 行 4 被抬高一档
        ViewGroup bodyGrp = (body instanceof ViewGroup) ? (ViewGroup) body : null;
        boolean oneRow = bodyGrp instanceof LinearLayout
                && ((LinearLayout) bodyGrp).getOrientation()
                        == LinearLayout.HORIZONTAL;
        decorateStackRows(bodyGrp, oneRow, name);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.leftMargin = dp(10);
        lp.rightMargin = dp(10);
        // v360o: 首属与面板顶缘 10dp (顶部留白刚刚好); 属与属之间拉开到
        // 22dp —— 两张卡的蒙版线框之间明显留白, 不再紧凑
        // v360s: 属与属之间「圆角线框之外」的空当 = Octopi 组与组之间的
        // 呼吸感 (1080 宽截图实测 42px ≈ 15dp), 取 12dp; 卡内 padding 不参与
        // v360u: 撤回 14dp —— 12dp 圆角的两条边隔 14dp 会互相咬住,
        // 回到 40dp 让两道圆角分开
        lp.topMargin = secSeen ? dp(40) : dp(10);
        secSeen = true;
        // v98: 属卡蒙版回归 v85 口径 —— 撤 v86 饱和增强 (mist 内已改),
        // 属卡回 13% (v85 附图实测), 面板底 26%; 混后卡比底
        // 浅一档, 属名+各栏处蒙版可见 (与 v85 设定面板同观感)
        // v143: 撤 v138 的 各属线框垂幔+四道柔褶 (反馈 "取消内容区各属
        // 线框全换垂幔＋四道柔褶") —— 属卡回到 v135 素底: 页底浅染一层
        // 圆角卡 (mist 13%), 仅 样式属 内层仍挂幔 (该条仍在, 未被撤)
        // v368: 卡底 (页底浅染 13% + 圆角) 与彩墨都由 InkCard 自绘,
        // 不再挂不透明底, 否则会把卡里的墨整片盖掉
        return sec;
    }

    /** v360aj: 把一栏里的所有竖虚线绑到该栏上 (虚线据此画满整栏) */
    private void bindDashes(View v, View row) {
        if (v instanceof DashRule) {
            ((DashRule) v).rowRef = row;
            return;
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                View c = g.getChildAt(i);
                if (c != null) {
                    bindDashes(c, row);
                }
            }
        }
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
                    sliderDragging = true;
                    suppressRebuild = true;
                    try {
                        cb.onProgress(v, true);
                    } finally {
                        suppressRebuild = false;
                    }
                    scheduleLazyRebuild();
                } else {
                    // v262: 抬手一次 (fromUser=false) —— 各属回调据此才出弹幕
                    sliderDragging = false;
                    cb.onProgress(v, false);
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

    /** v360c: 素竖排行名 —— 一列直排的字, 无底纹、无点缀
     *  v360an: 改成自绘 —— 字沿整栏内容区等距铺开, 于是不论该栏线框
     *  高矮 (方位属 方格栏 / 主题属 底图栏), 首字到上框、末字到下框
     *  的距离都与矮栏一致, 不再被整块居中挤在中间 */
    private View vPlainLabel(String name, int color, float sizeSp) {
        return new VSpread(name, color, sizeSp, 1f);
    }

    private View vPlainLabel(String name, int color, float sizeSp, float gap) {
        return new VSpread(name, color, sizeSp, gap);
    }

    private final class VSpread extends View {
        private final String vt;
        private final Paint vp = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final float vBase;      // 字号固定, 不随栏高变
        private final float vScale;     // 字距倍数: 构造时给定, 恒定
        private final float vInset;

        VSpread(String text, int color, float sizeSp, float gapScale) {
            super(ctx);
            vt = text == null ? "" : text;
            vp.setColor(color);
            vBase = sizeSp
                    * getResources().getDisplayMetrics().scaledDensity;
            vp.setTextSize(vBase);
            vp.setTypeface(FontKit.current(ctx));
            vp.setTextAlign(Paint.Align.CENTER);
            vp.setSubpixelText(true);
            vScale = gapScale;
            vInset = dp(1.5f);
            setWillNotDraw(false);
        }

        @Override
        protected void onMeasure(int wSpec, int hSpec) {
            // v360ar: 字距放大后整块比 42dp 高, 自身高度要跟着长 ——
            // 否则末字下半截会被栏名容器裁掉 (方位属 主页/名称 现场)
            Paint.FontMetrics fm0 = vp.getFontMetrics();
            float chh0 = fm0.descent - fm0.ascent;
            int n0 = Math.max(1, vt.length());
            float blk0 = n0 == 1 ? chh0
                    : chh0 + (n0 - 1) * (chh0 * 0.92f * vScale);
            int hInt = (int) Math.max(dp(42), blk0 + 2 * vInset + dp(0.5f));
            int mode = MeasureSpec.getMode(hSpec);
            int h = hInt;
            if (mode == MeasureSpec.EXACTLY) {
                h = Math.max(hInt, MeasureSpec.getSize(hSpec));
            } else if (mode == MeasureSpec.AT_MOST) {
                h = Math.min(hInt, MeasureSpec.getSize(hSpec));
            }
            float mw = 0f;
            for (int i = 0; i < vt.length(); i++) {
                mw = Math.max(mw, vp.measureText(vt, i, i + 1));
            }
            int w = (int) Math.ceil(mw) + (int) dp(4);
            setMeasuredDimension(resolveSize(w, wSpec), h);
        }

        @Override
        protected void onDraw(Canvas cv) {
            int n = vt.length();
            if (n <= 0) {
                return;
            }
            Paint.FontMetrics fm = vp.getFontMetrics();
            float chh = fm.descent - fm.ascent;
            // v360aq: 字距倍数构造时固定 (板块格栏传 1.45), 与实测高度
            // 无关 —— 切页签重建时栏名不会先挤后散地动一下
            float step = n == 1 ? 0f : chh * 0.92f * vScale;
            float block = n == 1 ? chh : chh + (n - 1) * step;
            float top = (getHeight() - block) / 2f;
            if (top < vInset) {
                top = vInset;
            }
            float x = getWidth() / 2f;
            float base = top - fm.ascent;
            for (int i = 0; i < n; i++) {
                cv.drawText(vt, i, i + 1, x, base + i * step, vp);
            }
        }
    }

    /** 竖排行名 (面板字色, 不用蓝) */
    private View vLabelCol(String name, int color) {
        return vLabelCol(name, color, 1f);
    }

    private View vLabelCol(String name, int color, float gap) {
        LinearLayout col = new LinearLayout(ctx);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER);
        col.setMinimumHeight(dp(42));
        // v360c: 撤祥云纹 —— 竖排行名回到素字 (只按字符换行, 不加任何点缀)
        View lb = vPlainLabel(name, color, 14f, gap);
        lb.setPadding(dp(2), 0, dp(2), 0);
        col.addView(lb, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        col.setPadding(dp(2), dp(4), dp(4), dp(4));
        // v360ac: 栏名与选项之间加一条竖虚线作分割
        LinearLayout wrap = new LinearLayout(ctx);
        wrap.setOrientation(LinearLayout.HORIZONTAL);
        wrap.setGravity(Gravity.CENTER_VERTICAL);
        wrap.addView(col, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        // 虚线自身不参与高度: 允许越出容器, 由 DashRule 自己按整栏高度画
        wrap.setClipChildren(false);
        DashRule dash = new DashRule(ctx);
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                dp(5), dp(26));
        dlp.leftMargin = dp(2);
        dlp.rightMargin = dp(6);
        wrap.addView(dash, dlp);
        return wrap;
    }

    /** v360ae: 属名右侧的棋牌暗纹 —— 横排属名的右段铺一层极淡棋盘,
     *  越靠左/上越淡, 只在属名这一条里出现, 不铺到栏位上 */
    private final class HeadMosaic extends View {
        private final Paint mp = new Paint(Paint.FILTER_BITMAP_FLAG);
        private final Paint gp = new Paint(Paint.ANTI_ALIAS_FLAG);
        private Bitmap bm;
        private int bw;
        private int bh;
        private boolean bDark;
        private int glW;
        private int glH;
        private int glCol;

        HeadMosaic(Context c) {
            super(c);
            setWillNotDraw(false);
        }

        @Override
        protected void onSizeChanged(int w, int h, int ow, int oh) {
            super.onSizeChanged(w, h, ow, oh);
            bm = null;
        }

        @Override
        protected void onDraw(Canvas cv) {
            int w = getWidth();
            int h = getHeight();
            if (w < 24 || h < 8) {
                return;
            }
            boolean dark = Palette.isSystemDark(ctx);
            if (bm == null || bw != w || bh != h || bDark != dark) {
                bm = buildMosaic2(w, h);
                bw = w;
                bh = h;
                bDark = dark;
            }
            int band;
            if (bm != null) {
                band = bm.getWidth();
                cv.drawBitmap(bm, null,
                        new RectF(w - band, 0, w, h), mp);
            } else {
                band = Math.min(w, Math.max(dp(96), Math.round(w * 0.46f)));
            }
            // v360af: 暗纹区加一层莫奈取色浮光 (铺满整块暗纹, 边缘自然衰减)
            // v360ag: 浮光回到"肌理自然过渡"那一版的口径 —— 圆心落在肌理
            // 右上角内侧 (右移 band*0.30, 下移 h*0.26), 半径 max(band,h)*0.78,
            // 中心 0x30 直接线性收到 0, 不做中间保持段
            int tint = accentMonet();
            if (gp.getShader() == null || glW != w || glH != h || glCol != tint) {
                float cx = w - band * 0.30f;
                float cy = h * 0.26f;
                float rad = Math.max(band, h) * 0.78f;
                int c0 = (tint & 0x00FFFFFF) | 0x2A000000;
                int c1 = (tint & 0x00FFFFFF);
                gp.setShader(new RadialGradient(cx, cy, rad,
                        new int[]{c0, c1}, null, Shader.TileMode.CLAMP));
                glW = w;
                glH = h;
                glCol = tint;
            }
            // v360ai: 浮光铺满整条属名 —— 只铺肌理带会在带的左缘留一道硬边
            cv.drawRect(0, 0, w, h, gp);
        }

        private Bitmap buildMosaic2(int w, int h) {
            int band = Math.min(w, Math.max(dp(96), Math.round(w * 0.46f)));
            int cell = Math.max(5, dp(9));
            int cols = Math.max(3, (int) Math.ceil((float) band / cell));
            int rows = Math.max(2, (int) Math.ceil((float) h / cell));
            int bwi = cols * cell;
            int bhi = rows * cell;
            int[] dk = new int[bwi * bhi];
            int[] lt = new int[bwi * bhi];
            int seed0 = 31;
            for (int cy = 0; cy < rows; cy++) {
                for (int cx = 0; cx < cols; cx++) {
                    int seed = seed0 * 31 + cx * 17 + cy * 61;
                    int rnd = (seed ^ (seed >>> 13)) & 0xFFFF;
                    boolean darkCell = ((cx + cy) & 1) == 0;
                    int aDark = 0;
                    int aLight = 0;
                    if (darkCell) {
                        aDark = 0x09 + (rnd % 5);
                    } else if ((rnd & 3) == 0) {
                        aLight = 0x04 + (rnd % 3);
                    } else {
                        aDark = 0x06 + (rnd % 3);
                    }
                    if (((seed >>> 6) & 7) == 0) {
                        aDark = aDark / 2;
                        aLight = aLight / 2;
                    }
                    if (aDark == 0 && aLight == 0) {
                        continue;
                    }
                    int x0 = cx * cell;
                    int y0 = cy * cell;
                    for (int y = y0; y < y0 + cell && y < bhi; y++) {
                        float ry = (float) y / (float) bhi;
                        for (int x = x0; x < x0 + cell && x < bwi; x++) {
                            // v360ai: 回"肌理自然过渡"口径 —— 距右缘/上缘
                            // 归一后 d>=0.8 直接归零 (斜率 1.25, 平方增益
                            // 1.18), 格子在触到肌理边界之前就收干净
                            float rx = (float) (bwi - x) / (float) bwi;
                            float d = Math.max(rx, ry * 0.92f);
                            float f = 1f - d * 1.25f;
                            if (f <= 0f) {
                                continue;
                            }
                            f = f * f * 1.18f;
                            int i = y * bwi + x;
                            if (aDark > 0) {
                                dk[i] = (int) (aDark * f);
                            }
                            if (aLight > 0) {
                                lt[i] = (int) (aLight * f);
                            }
                        }
                    }
                }
            }
            Bitmap b1 = blurPx(dk, bwi, bhi, 0x000000);
            Bitmap b2 = blurPx(lt, bwi, bhi, 0xFFFFFF);
            if (b1 == null && b2 == null) {
                return null;
            }
            Bitmap out = Bitmap.createBitmap(bwi, bhi, Bitmap.Config.ARGB_8888);
            Canvas oc = new Canvas(out);
            if (b1 != null) {
                oc.drawBitmap(b1, 0, 0, null);
            }
            if (b2 != null) {
                oc.drawBitmap(b2, 0, 0, null);
            }
            return out;
        }

        private Bitmap blurPx(int[] src, int w, int h, int rgb) {
            int[] a = src;
            int[] tmp = new int[a.length];
            for (int pass = 0; pass < 2; pass++) {
                int[] in = (pass == 0) ? a : tmp;
                int[] out = (pass == 0) ? tmp : a;
                for (int y = 0; y < h; y++) {
                    for (int x = 0; x < w; x++) {
                        int sum = 0;
                        int cnt = 0;
                        for (int dy = -1; dy <= 1; dy++) {
                            int yy = y + dy;
                            if (yy < 0 || yy >= h) {
                                continue;
                            }
                            for (int dx = -1; dx <= 1; dx++) {
                                int xx = x + dx;
                                if (xx < 0 || xx >= w) {
                                    continue;
                                }
                                sum += in[yy * w + xx];
                                cnt++;
                            }
                        }
                        out[y * w + x] = cnt == 0 ? 0 : sum / cnt;
                    }
                }
            }
            int[] px = new int[a.length];
            boolean any = false;
            for (int i = 0; i < a.length; i++) {
                int v = a[i];
                if (v > 0) {
                    px[i] = (v << 24) | rgb;
                    any = true;
                }
            }
            if (!any) {
                return null;
            }
            Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            b.setPixels(px, 0, w, 0, 0, w, h);
            return b;
        }
    }

    /** v360ac: 栏名右侧的竖虚线 (只在栏名与选项之间画一段) */
    private final class DashRule extends View {
        private final Paint dpt = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path dpath = new Path();
        private final android.graphics.PathEffect dpe;
        /** v360aj: 绑定的那一栏 (section 里铺设蒙版的那一行), 虚线按它的
         *  高度画满, 方位 / 样式 / 主题 各属都不再只画一小段 */
        View rowRef;

        DashRule(Context c) {
            super(c);
            setWillNotDraw(false);
            float on = dp(3);
            float off = dp(3);
            dpe = new android.graphics.DashPathEffect(new float[]{on, off}, 0);
            dpt.setStyle(Paint.Style.STROKE);
            dpt.setStrokeWidth(dp(1));
            dpt.setColor((fg & 0x00FFFFFF) | 0x66000000);
            dpt.setPathEffect(dpe);
        }

        @Override
        protected void onDraw(Canvas cv) {
            // 按整栏 (栏名所在那一行) 的高度画满: 本视图自身只有 26dp,
            // 靠 wrap.setClipChildren(false) 让它画到上下越界
            // v360ak: 以该栏「内容区」为准自适应满高 —— 取该栏 view 的
            // 高减去上下 padding, 再折算成相对本视图的坐标
            float h = getHeight();
            float y0 = 0f;
            float y1 = h;
            try {
                if (rowRef != null && rowRef.getHeight() > 0) {
                    // v360al: 用屏幕坐标换算, 不管虚线套了几层容器, 都精确
                    // 落在 "该栏内容区" 的上下边 (栏高减上下 padding)。
                    // 各属线框高矮不一 (方位属两行更矮、样式属芯片行更高),
                    // 虚线按各栏自己的内容区自适应, 不再统一取一个高度
                    int[] ra = new int[2];
                    int[] da = new int[2];
                    rowRef.getLocationInWindow(ra);
                    getLocationInWindow(da);
                    int topY = ra[1] + rowRef.getPaddingTop() - da[1];
                    int botY = ra[1] + rowRef.getHeight()
                            - rowRef.getPaddingBottom() - da[1];
                    if (botY > topY + 1) {
                        y0 = topY;
                        y1 = botY;
                    }
                }
            } catch (Throwable t) {
                y0 = 0f;
                y1 = h;
            }
            float x = getWidth() / 2f;
            dpath.reset();
            dpath.moveTo(x, y0);
            dpath.lineTo(x, y1);
            cv.drawPath(dpath, dpt);
        }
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
        // 样式: 风格 (10 式) + 形状 (18 式) + 纹路 (无 + 11 式) + 点缀 (二十八宿)
        // v35: 轮盘引擎下移除点缀 (盘内不绘, 设定面板不出点缀栏);
        // 面板引擎点缀照旧
        LinearLayout styleBody = new LinearLayout(ctx);
        styleBody.setOrientation(LinearLayout.VERTICAL);
        // v261: 记下样式属容器 —— 换风格/形状/点缀时只重建这三行,
        // 不再整页重建 (导入备份后项多页多, 整页重建一次就卡一下)
        styleBodyRef = styleBody;
        // v144: 撤 样式属帷幔底 (反馈 "去掉样式属帷幔背景") —— 芯片直接
        // 落在属卡素底上, 全设定面板再无垂幔层
        styleBody.addView(styleChipRow(), rowLp());
        styleBody.addView(shapeChipRow(), rowLp());
        // v160: 纹路属按反馈移除 (设定面板不再有 纹路 芯片行; 已选纹路
        // 仍按存档绘制, 只是不再提供入口)
        // v85: 轮盘 样式属·管道栏 按反馈移除 (屏幕视图同步不画管道,
        // 恒绘默认盘缠带)
        
            styleBody.addView(decorChipRow(), rowLp());
        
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
        lumBody.addView(sliderRow(LangKit.t("主页"), Prefs.lumHome(),
                Prefs.LUM_MIN, 100,
                new Widgets.DualTrackSlider.OnProgress() {
                    @Override
                    public void onProgress(float v, boolean u) {
                        // v202: 轨道 0..1 映射回 50..100 (旧 pct(v) 会把
                        // 左端写成 0, 被 50 下限抬回, 表现为"一拖就回退")
                        Prefs.lumHome(pctR(v, Prefs.LUM_MIN, 100));
                        host.onPanelModelChanged();
                    }
                }), rowLp());
        
            lumBody.addView(sliderRow(LangKit.t("分页"), Prefs.lumPage(),
                    0, 100, new Widgets.DualTrackSlider.OnProgress() {
                        @Override
                        public void onProgress(float v, boolean u) {
                            Prefs.lumPage(pct(v));
                            host.onPanelModelChanged();
                        }
                    }), rowLp());
        
        // 主题: v85 重构 —— 面板引擎 = 色域(渐变色/自设) + 分野;
        // 轮盘引擎 = 底色(节气/自设) + 节气滑块; 分页/刻度作用域栏移除
        buildThemeSection(content);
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
        } else {
            Prefs.themeMode(m);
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





    // ---------------- 主题: 分页 / 色域 / 底色 / 底图 / 分野 ----------------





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
        // v361: 取消 / 确定 各自一枚圆角蒙版 (不再连成一条通栏蒙版),
        // 字色取莫奈强调色
        LinearLayout bar = new LinearLayout(ctx);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        final int acc = Palette.monetAccent(ctx);
        final TextView cancelTv = Widgets.text(ctx, LangKit.t("取消"), 14,
                acc, true);
        cancelTv.setGravity(Gravity.CENTER);
        cancelTv.setPadding(dp(16), dp(8), dp(16), dp(8));
        // v361: 蒙版撤除 —— 只留文字, 不再铺圆角底
        final TextView okTv = Widgets.text(ctx, LangKit.t("确定"), 14,
                acc, true);
        okTv.setGravity(Gravity.CENTER);
        okTv.setPadding(dp(16), dp(8), dp(16), dp(8));

        bar.addView(cancelTv, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams okLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        okLp.leftMargin = dp(8);
        bar.addView(okTv, okLp);
        LinearLayout.LayoutParams barLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        barLp.topMargin = dp(10);
        root.addView(bar, barLp);
        android.app.AlertDialog dlg = new android.app.AlertDialog.Builder(ctx,
                android.R.style.Theme_DeviceDefault_Dialog_NoActionBar)
                .setTitle(LangKit.f("改名 ({0})", Prefs.pageName(page)))
                .setView(root)
                .create();
        cancelTv.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                try {
                    dlg.dismiss();
                } catch (Throwable t) {
                    // 不崩
                }
            }
        });
        okTv.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                String s = et.getText().toString().trim();
                if (s.length() > 0) {
                    Prefs.pageName(page, s);
                    host.onPanelStructureChanged();
                }
                try {
                    dlg.dismiss();
                } catch (Throwable t) {
                    // 不崩
                }
            }
        });
        dlg.show();
        // v277: 标题压纯黑 (此前是主题着色淡粉)
        Palette.applyDialogTitleInk(dlg, LangKit.f("改名 ({0})",
                Prefs.pageName(page)), 0xFF000000);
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
                // v369: 落到弹窗当前指向的页 (切页后卡片已跟着换页)
                Prefs.pageColor(colorPage >= 0 ? colorPage : page, c);
                host.onPanelStructureChanged();
            }
        });
        // 注意: 必须放在 showColorPickDialog 之后 —— 它开头会 dismissColorPopup
        // 把指向复位成 -1
        colorPage = page;
    }

    /** v369: 主面板切页 —— 页色卡片开着时跟着当前页换色 (不换页不动) */
    public void onCurrentPageChanged(int page) {
        if (colorPage >= 0 && colorPage != page && hasColorPopup()) {
            showPageColor(page);
        }
    }

    private boolean hasColorPopup() {
        for (int i = 0; i < getChildCount(); i++) {
            View c = getChildAt(i);
            if (c != null && "colorpop".equals(c.getTag())) {
                return true;
            }
        }
        return false;
    }

    /** v361: 色码与原色一致 → 隐 "恢复"; 已改动 → 露出 */
    private void syncUndoBtn(TextView undo, android.widget.EditText et, int orig) {
        try {
            String t = et.getText() == null ? "" : et.getText().toString();
            long c = Palette.parseHexL(t);
            undo.setVisibility(c != -1L && (int) c != orig
                    ? View.VISIBLE : View.GONE);
        } catch (Throwable t) {
            undo.setVisibility(View.GONE);
        }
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
        final int origC = cur;
        // v361: 同一时刻只留一张页色卡片
        dismissColorPopup();
        LinearLayout root = new LinearLayout(ctx);
        root.setOrientation(LinearLayout.VERTICAL);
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
        et.setTextColor(fg);
        et.setTextSize(13);
        et.setSelection(et.getText() != null ? et.getText().length() : 0);
        // v360: 原 "随机一色" 药丸撤除, 改成输入框右侧一枚骰子 (点 = 随机一色)
        final Runnable doRandom = new Runnable() {
            @Override
            public void run() {
                int c = Palette.randomPageColor();
                GradientDrawable gg = new GradientDrawable();
                gg.setColor(c);
                gg.setCornerRadius(dp(10));
                sw.setBackground(gg);
                et.setText(Palette.hex(c));
                sink.apply(c);
                host.toast(LangKit.f("已随机一色 {0}", Palette.hex(c)));
            }
        };
        final View dice = new View(ctx) {
            private final android.graphics.Paint dpn =
                    new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);

            @Override
            protected void onDraw(android.graphics.Canvas cv) {
                float w = getWidth();
                float h = getHeight();
                // v361: 骰子整体顺时针转 90°
                cv.save();
                cv.rotate(90f, w / 2f, h / 2f);
                float side = Math.min(w, h) * 0.70f;
                float l = (w - side) / 2f;
                float t = (h - side) / 2f;
                dpn.setColor(fg);
                dpn.setStyle(android.graphics.Paint.Style.STROKE);
                dpn.setStrokeWidth(Math.max(1.3f, dp(1.5f)));
                cv.drawRoundRect(new android.graphics.RectF(l, t, l + side,
                        t + side), side * 0.26f, side * 0.26f, dpn);
                dpn.setStyle(android.graphics.Paint.Style.FILL);
                float r = side * 0.072f;
                float p1 = l + side * 0.28f;
                float p2 = l + side * 0.50f;
                float p3 = l + side * 0.72f;
                cv.drawCircle(p1, t + side * 0.28f, r, dpn);
                cv.drawCircle(p3, t + side * 0.28f, r, dpn);
                cv.drawCircle(p2, t + side * 0.50f, r, dpn);
                cv.drawCircle(p1, t + side * 0.72f, r, dpn);
                cv.drawCircle(p3, t + side * 0.72f, r, dpn);
                cv.restore();
            }
        };
        dice.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                doRandom.run();
            }
        });
        LinearLayout hexRow = new LinearLayout(ctx);
        hexRow.setOrientation(LinearLayout.HORIZONTAL);
        hexRow.setGravity(Gravity.CENTER_VERTICAL);
        hexRow.addView(et, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        LinearLayout.LayoutParams diceLp = new LinearLayout.LayoutParams(
                dp(34), dp(34));
        diceLp.leftMargin = dp(6);
        hexRow.addView(dice, diceLp);
        root.addView(hexRow, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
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
        // v361: 色码被改动后 底栏左侧露 "恢复" —— 一点回退到开窗时的原色,
        // 回退完即隐去 (未改动时不占位)
        final TextView undo = Widgets.text(ctx, LangKit.t("恢复"), 14,
                accent, true);
        undo.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        undo.setPadding(0, dp(8), dp(10), dp(8));
        undo.setVisibility(View.GONE);
        final Runnable syncUndo = new Runnable() {
            @Override
            public void run() {
                syncUndoBtn(undo, et, origC);
            }
        };
        undo.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                guard[0] = true;
                try {
                    GradientDrawable gg = new GradientDrawable();
                    gg.setColor(origC);
                    gg.setCornerRadius(dp(10));
                    sw.setBackground(gg);
                    et.setText(Palette.hex(origC));
                    et.setSelection(et.length());
                    sink.apply(origC);
                } catch (Throwable t) {
                    // 不崩
                }
                guard[0] = false;
                undo.setVisibility(View.GONE);
                host.toast(LangKit.f("已恢复 {0}", Palette.hex(origC)));
            }
        });
        et.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int a,
                                          int b, int c2) {
            }

            @Override
            public void onTextChanged(CharSequence s, int a,
                                      int b, int c2) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                syncUndo.run();
            }
        });
        // v360: 底栏原 "关闭" 的位置改放 粘贴导入 / 应用 (右对齐文字钮)
        LinearLayout rowBtn = new LinearLayout(ctx);
        rowBtn.setOrientation(LinearLayout.HORIZONTAL);
        rowBtn.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        rowBtn.setPadding(0, dp(2), 0, 0);
        final TextView pst = Widgets.text(ctx, LangKit.t("粘贴导入"), 14,
                accent, true);
        pst.setGravity(Gravity.CENTER);
        pst.setPadding(dp(10), dp(8), dp(10), dp(8));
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
        final TextView app = Widgets.text(ctx, LangKit.t("应用"), 14,
                accent, true);
        app.setGravity(Gravity.CENTER);
        app.setPadding(dp(10), dp(8), dp(4), dp(8));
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
        rowBtn.addView(undo, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        rowBtn.addView(pst, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        rowBtn.addView(app, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(rowBtn, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        // v361: 页色不再走独立窗口弹窗 —— 卡片直接贴在设定面板内侧底缘
        // (底边与面板底栏齐平), 只压住设定面板, 不越界盖主页面板; 整卡是
        // 面板的子视图, 随面板一起转, 横屏贴边也不会错位
        final FrameLayout pop = new FrameLayout(ctx);
        pop.setBackgroundColor(0x40000000);
        pop.setClickable(true);
        pop.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                dismissColorPopup();
            }
        });
        LinearLayout card = new LinearLayout(ctx);
        card.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable cb = new GradientDrawable();
        cb.setColor(cardBg);
        cb.setCornerRadius(dp(18));
        card.setBackground(cb);
        card.setPadding(dp(16), dp(10), dp(16), dp(6));
        card.setClickable(true);
        TextView ttl = Widgets.text(ctx, title, 15, fg, true);
        ttl.setPadding(0, 0, 0, dp(2));
        card.addView(ttl, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        card.addView(root, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        FrameLayout.LayoutParams clp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM);
        clp.leftMargin = dp(10);
        clp.rightMargin = dp(10);
        clp.bottomMargin = 0;
        pop.addView(card, clp);
        pop.setTag("colorpop");
        addView(pop, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        // 说明行 / 底栏 字色 (说明行淡, 底栏走莫奈)
        st.setTextColor(sub);
        pst.setTextColor(accent);
        app.setTextColor(accent);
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

    /** v361: 摘掉贴在面板底的页色卡片 (无卡片时什么都不做) */
    private void dismissColorPopup() {
        colorPage = -1;
        for (int i = getChildCount() - 1; i >= 0; i--) {
            View c = getChildAt(i);
            if (c != null && "colorpop".equals(c.getTag())) {
                removeView(c);
            }
        }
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
    private void buildThemeSection(LinearLayout content) {
        LinearLayout viewBody = new LinearLayout(ctx);
        viewBody.setOrientation(LinearLayout.VERTICAL);
        final int scope = scopePage();
        // v274: 主题属按反馈再收 —— 分页栏 / 分野独立行 全部移除;
        // 底图栏不再有"当前选项"语义 (默认渐变): 左 = 渐变预览 (窄宽,
        // 纵向滑柄调分野, 点滑柄以外的预览改页色), 右 = 自设 (未设 =
        // 中性块点按选图; 已设 = 图片缩略, 右上角 × 移除后回渐变底图)
        LinearLayout domainRow = optionRow(LangKit.t("底图"), 1.45f);
        domainRow.addView(blockCell(new GradBar(scope), LangKit.t("渐变")),
                cellLp());
        domainRow.addView(blockCell(solidCell(scope), LangKit.t("自设")),
                cellLp());
        viewBody.addView(domainRow, rowLp());
        content.addView(section(LangKit.t("主题"), viewBody), secLp());
    }

    /** v274: 底图栏格子 = 预览块 (64x64) + 名称, 无选中态 */
    private View blockCell(View block, String name) {
        LinearLayout cell = new LinearLayout(ctx);
        cell.setOrientation(LinearLayout.VERTICAL);
        cell.setGravity(Gravity.CENTER);
        cell.setPadding(dp(10), dp(6), dp(10), dp(4));
        cell.addView(block, new LinearLayout.LayoutParams(dp(64), dp(64)));
        TextView tv = Widgets.text(ctx, name, 11.5f, sub, false);
        tv.setPadding(dp(2), dp(4), dp(2), 0);
        cell.addView(tv, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        return cell;
    }

    /** v274: 自设底图块 —— 未设 = 中性块 (点按选图); 已设 = 图片缩略,
     *  右上角 × 移除 (移除后主页面板回到渐变底图) */
    private View solidCell(final int scope) {
        String img = scope >= 0 ? Prefs.pgSolidImage(scope) : Prefs.solidImage();
        final boolean has = img != null && img.length() > 0;
        FrameLayout box = new FrameLayout(ctx);
        FrameLayout.LayoutParams lp40 = new FrameLayout.LayoutParams(
                dp(64), dp(40), Gravity.CENTER);
        if (has) {
            box.addView(new ImageThumbView(ctx, img), lp40);
            // × (右上角): 与缩略同层, 小圆底 + 叉号
            TextView x = Widgets.text(ctx, "×", 12, 0xFFFFFFFF, true);
            x.setGravity(Gravity.CENTER);
            android.graphics.drawable.GradientDrawable bg =
                    new android.graphics.drawable.GradientDrawable();
            bg.setShape(android.graphics.drawable.GradientDrawable.OVAL);
            bg.setColor(0x99000000);
            x.setBackground(bg);
            FrameLayout.LayoutParams xlp = new FrameLayout.LayoutParams(
                    dp(18), dp(18), Gravity.TOP | Gravity.RIGHT);
            xlp.rightMargin = dp(1);
            xlp.topMargin = dp(10);
            x.setOnClickListener(new OnClickListener() {
                @Override
                public void onClick(View v) {
                    clearSolid(scope);
                }
            });
            box.addView(x, xlp);
        } else {
            View blank = new View(ctx);
            android.graphics.drawable.GradientDrawable bg =
                    new android.graphics.drawable.GradientDrawable();
            bg.setShape(android.graphics.drawable.GradientDrawable.RECTANGLE);
            bg.setCornerRadius(dp(10));
            bg.setColor(dark == 1 ? 0x2EFFFFFF : 0x22303A46);
            bg.setStroke(dp(1), (fg & 0x00FFFFFF) | 0x2E000000);
            blank.setBackground(bg);
            box.addView(blank, lp40);
            TextView plus = Widgets.text(ctx, "+", 18, sub, false);
            plus.setGravity(Gravity.CENTER);
            box.addView(plus, lp40);
            box.setOnClickListener(new OnClickListener() {
                @Override
                public void onClick(View v) {
                    host.requestPickImageFor(scope);
                }
            });
        }
        return box;
    }

    /** v276: 分区镜像判据 (与 PanelRoot 底图接线一致): 横屏且竖屏居下 =
     *  按旋转方向 (逆时针 90 = 镜像); 其余 = 侧栏居右 (homePos == 2) */
    private boolean gradMirrorNow() {
        try {
            android.util.DisplayMetrics dm = ctx.getResources()
                    .getDisplayMetrics();
            boolean land = dm.widthPixels > dm.heightPixels;
            int rot = 0;
            try {
                android.view.WindowManager wm =
                        (android.view.WindowManager) ctx.getSystemService(
                                Context.WINDOW_SERVICE);
                if (wm != null) {
                    rot = wm.getDefaultDisplay().getRotation();
                }
            } catch (Throwable tR) {
                rot = 0;
            }
            if (land && Prefs.homePos() == 0) {
                return rot == 1;
            }
            return Prefs.homePos() == 2;
        } catch (Throwable t) {
            return false;
        }
    }

    /** v274: 移除自设底图 —— 清图 + 回渐变档 */
    private void clearSolid(int scope) {
        try {
            if (scope >= 0) {
                Prefs.pgSolidImage(scope, "");
                Prefs.pgThemeMode(scope, 0);
            } else {
                Prefs.solidImage("");
                Prefs.themeMode(0);
            }
            Palette.resetWallTint();
        } catch (Throwable t) {
            // 不崩
        }
        host.onPanelModelChanged();
        rebuild();
    }

    /**
     * v274: 底图栏 渐变预览 (窄宽 64x64) —— 预览条本身 64x40 居中,
     * 竖向滑柄高 64dp, 纵向超出预览条 (按反馈 "滑杆应该纵向拉长超出
     * 渐变预览图范围"); 拖滑柄 = 调渐变分野 (10..70%), 点滑柄以外的
     * 预览 = 改页色 (保留 v272 加的调页色口径)。
     */
    private final class GradBar extends View {
        private final int scope;
        private final Paint gp = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF grf = new RectF();
        private int baseColor;
        private int pageColorBar;
        private int extent;
        private boolean dragging;
        private float downX;
        /** v276: 分区镜像 (与 PanelRoot 同一判据) —— true = 底色居左、页色居右 */
        private boolean mirror;

        GradBar(int scope) {
            super(ctx);
            this.scope = scope;
            mirror = gradMirrorNow();
            reload();
        }

        private void reload() {
            int page = scope >= 0 ? scope : Prefs.curTab();
            pageColorBar = Prefs.pageColor(ctx, page) | 0xFF000000;
            baseColor = PanelRoot.rightColorOf(ctx, pageColorBar, page)
                    | 0xFF000000;
            extent = scope >= 0 ? Prefs.effGradExtentPct(scope)
                    : Prefs.gradExtentPct();
            extent = Math.max(10, Math.min(70, extent));
        }

        private int mix(int a, int b, float t) {
            int ar = (a >> 16) & 0xFF, ag = (a >> 8) & 0xFF, ab = a & 0xFF;
            int br = (b >> 16) & 0xFF, bg = (b >> 8) & 0xFF, bb = b & 0xFF;
            return 0xFF000000
                    | (Math.round(ar + (br - ar) * t) << 16)
                    | (Math.round(ag + (bg - ag) * t) << 8)
                    | Math.round(ab + (bb - ab) * t);
        }

        @Override
        protected void onDraw(Canvas c) {
            float w = getWidth();
            float h = getHeight();
            if (w < 4f || h < 4f) {
                requestLayout();
                postInvalidateDelayed(120);
                return;
            }
            float barH = Math.min(dp(40), h);
            float top = (h - barH) / 2f;
            float r = dp(9);
            grf.set(0, top, w, top + barH);
            android.graphics.Path clip = new android.graphics.Path();
            clip.addRoundRect(grf, r, r, android.graphics.Path.Direction.CW);
            int sv = c.save();
            c.clipPath(clip);
            // v276: 预览色序与主面板完全同式 —— BaseMapDrawable 的
            // LinearGradient 色停: 非镜像 [页色,页色,底色,底色]/[0,.45e,e,1]
            // (页色居左), 镜像 [底色,底色,页色,页色]/[0,1-e,1-.45e,1]
            // (底色居左)。镜像判据与 PanelRoot 一致 (横屏居下按旋转方向,
            // 其余随 居右), 旧版恒按非镜像画, 侧栏居右等下就是
            // "底色和页色顺序反了"
            float e = Math.max(0.10f, Math.min(0.70f, extent / 100f));
            float x0 = mirror ? (1f - e) : (e * 0.45f);
            float x1 = mirror ? (1f - e * 0.45f) : e;
            int leftCol = mirror ? baseColor : pageColorBar;
            int rightCol = mirror ? pageColorBar : baseColor;
            float hx = Math.max(1f, (mirror ? (1f - e) : e) * w);
            int n = Math.max(12, Math.min(48, Math.round(w / 3f)));
            for (int i = 0; i < n; i++) {
                float f = (w * (i + 0.5f) / n) / w;
                int col;
                if (f <= x0) {
                    col = leftCol;
                } else if (f < x1) {
                    float t = (f - x0) / Math.max(1e-4f, x1 - x0);
                    col = mix(leftCol, rightCol, t);
                } else {
                    col = rightCol;
                }
                gp.setColor(col);
                c.drawRect(w * i / n, top, w * (i + 1) / n, top + barH, gp);
            }
            c.restoreToCount(sv);
            // 描边
            gp.setStyle(Paint.Style.STROKE);
            gp.setStrokeWidth(dp(1));
            gp.setColor(0x33000000);
            c.drawRoundRect(grf, r, r, gp);
            gp.setStyle(Paint.Style.FILL);
            // 竖柄: 高 = 整块 (纵向超出预览条上下各 12dp)
            float bw = dp(4);
            grf.set(hx - bw / 2f - dp(1f), 0, hx + bw / 2f + dp(1f), h);
            gp.setColor(0x44FFFFFF);
            c.drawRoundRect(grf, dp(3), dp(3), gp);
            grf.set(hx - bw / 2f, dp(2), hx + bw / 2f, h - dp(2));
            gp.setColor(0xFFFFFFFF);
            c.drawRoundRect(grf, dp(2), dp(2), gp);
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            float w = getWidth();
            if (w <= 0) {
                return false;
            }
            float eb = Math.max(0.10f, Math.min(0.70f, extent / 100f));
            float hx = (mirror ? (1f - eb) : eb) * w;
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    downX = e.getX();
                    dragging = Math.abs(e.getX() - hx) < dp(14);
                    if (dragging) {
                        try {
                            getParent().requestDisallowInterceptTouchEvent(true);
                        } catch (Throwable t) {
                            // 不崩
                        }
                    }
                    return true;
                case MotionEvent.ACTION_MOVE:
                    if (dragging) {
                        float frac = mirror ? (1f - e.getX() / w)
                                : (e.getX() / w);
                        int pv = Math.round(Math.max(10f, Math.min(70f,
                                frac * 100f)));
                        if (pv != extent) {
                            extent = pv;
                            applyExtent(extent);
                            invalidate();
                        }
                    }
                    return true;
                case MotionEvent.ACTION_UP:
                    if (dragging) {
                        dragging = false;
                        applyExtent(extent);
                        invalidate();
                    } else if (Math.abs(e.getX() - downX) < dp(10)) {
                        // 点滑柄以外的预览 = 改页色
                        showPageColor(scope >= 0 ? scope : Prefs.curTab());
                    }
                    return true;
                case MotionEvent.ACTION_CANCEL:
                    dragging = false;
                    applyExtent(extent);
                    return true;
                default:
                    return true;
            }
        }
    }

    /** v272: 应用列表里是否已有前景覆盖 (无 = 比例属隐藏前景行) */
    private boolean hasAnyForeground() {
        try {
            return AppRepo.anyForegroundInList(ctx);
        } catch (Throwable t) {
            return true;
        }
    }

    /** 自设底图缩略: 圆角 cover 绘制已导入图片; 缺图 = 中性空白块
     *  (v205: 原类随 底图属 一并删, 色域·自设 芯片仍要用, 这里补回最小实现) */
    private final class ImageThumbView extends View {
        private final String path;
        private Bitmap bmp;

        ImageThumbView(Context c, String p) {
            super(c);
            path = p;
        }

        @Override
        protected void onDraw(Canvas c) {
            if (bmp == null && path != null && path.length() > 0) {
                try {
                    bmp = BitmapFactory.decodeFile(path);
                } catch (Throwable t) {
                    bmp = null;
                }
            }
            int w = getWidth();
            int h = getHeight();
            if (w <= 0 || h <= 0) {
                return;
            }
            android.graphics.Path clip = new android.graphics.Path();
            clip.addRoundRect(new RectF(0, 0, w, h), dp(10), dp(10),
                    android.graphics.Path.Direction.CW);
            int save = c.save();
            c.clipPath(clip);
            if (bmp != null) {
                float bw = bmp.getWidth();
                float bh = bmp.getHeight();
                float sc = Math.max(w / Math.max(1f, bw), h / Math.max(1f, bh));
                float dw = bw * sc;
                float dh = bh * sc;
                Paint p = new Paint(Paint.FILTER_BITMAP_FLAG);
                c.drawBitmap(bmp, null, new RectF((w - dw) / 2f,
                        (h - dh) / 2f, (w + dw) / 2f, (h + dh) / 2f), p);
            } else {
                c.drawColor(0x33FFFFFF);
            }
            c.restoreToCount(save);
        }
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
            String img = Prefs.solidImage();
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
        TextView tv = Widgets.text(ctx, name, 11.5f, sub, sel);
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


    /** 点缀芯片行 (无 + 二十八宿, 横向滚动; 样式属内, 纹路下层) */
    private View decorChipRow() {
        LinearLayout wrap = new LinearLayout(ctx);
        wrap.setOrientation(LinearLayout.HORIZONTAL);
        wrap.setGravity(Gravity.CENTER_VERTICAL);
        // v360as: 芯片 44dp 的栏比标准栏高一档, 栏名字距按 1.24 倍等比例
        wrap.addView(vLabelCol(LangKit.t("点缀"), fg, 1.24f),
                new LinearLayout.LayoutParams(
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
    /** v177: 芯片行滚动容器 —— 记住的横向位置改为在每次 onLayout 之后
     *  重申 (此前只在 post 里 scrollTo 一次, 此时子行还没量完宽, 位置被
     *  夹回 0; 结果 "拉到后页 -> 切走再切回" 就跳回首页)。 */
    private final class ChipScroll extends HorizontalScrollView {
        private int wantX;

        ChipScroll(Context c) {
            super(c);
            setHorizontalScrollBarEnabled(false);
        }

        void wantX(int x) {
            wantX = x;
        }

        @Override
        protected void onLayout(boolean changed, int l, int t, int r, int b) {
            super.onLayout(changed, l, t, r, b);
            if (wantX > 0 && getScrollX() != wantX) {
                scrollTo(wantX, 0);
            }
        }
    }

    private HorizontalScrollView scrollWrap(final String key) {
        ChipScroll hs = new ChipScroll(ctx);
        hs.setOnScrollChangeListener(new View.OnScrollChangeListener() {
            @Override
            public void onScrollChange(View v, int x, int y, int ox, int oy) {
                chipScroll.put(key, x);
            }
        });
        Integer sx = chipScroll.get(key);
        if (sx != null && sx > 0) {
            hs.wantX(sx);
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
        // v360as: 芯片 44dp 的栏比标准栏高一档, 栏名字距按 1.24 倍等比例
        wrap.addView(vLabelCol(LangKit.t("形状"), fg, 1.24f),
                new LinearLayout.LayoutParams(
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



    private LinearLayout optionRow(String name) {
        return optionRow(name, 1f);
    }

    /** v360aq: 板块格栏 (方位属 主页/名称, 主题属 底图) 的栏高约 95dp,
     *  栏名字距按固定倍数拉开, 不用实测高度 */
    private LinearLayout optionRow(String name, float gap) {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        // v145: 方位属行名退回 v135 竖排 (反馈 "名称居左/右也退回")
        row.addView(vLabelCol(name, fg, gap), new LinearLayout.LayoutParams(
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
        // v197: 抹痕里的名称与其它选项同色 (选中只靠抹痕底 + 加粗)
        TextView tv = Widgets.text(ctx, name, 12, sub, sel);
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
            sel = 0 == idx;
        } else if (kind == 3) {
            sel = Prefs.iconStyle2() == idx;
        } else {
            sel = Prefs.decor() == idx + 1;
        }
        if (sel) {
            chip.setBackground(new Widgets.SmearMask(cardBg, dark == 1));
        }
        // v360h: 风格栏 (kind 3) / 形状栏 (kind 0) 的图形不再跟页色,
        // 统一走莫奈取色 (与属名/按钮同一色源)
        int chipClr = (kind == 0 || kind == 3) ? accentMonet() : pageColor;
        Widgets.GlyphChip cv = new Widgets.GlyphChip(ctx, kind, idx, sel, dark,
                chipClr);
        chip.addView(cv, new LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp)));
        String nm;
        if (kind == 0) {
            nm = LangKit.t(Glyphs.SHAPE_NAMES[idx]);
        } else if (kind == 3) {
            nm = LangKit.t(Glyphs.STYLE_NAMES[idx]);
        } else {
            nm = idx < 0 ? LangKit.t("无")
                    : LangKit.t(DecorEngine.MANSION_NAMES[idx]);
        }
        TextView name = Widgets.text(ctx, nm, 10, sub, sel);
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
                // v261: 点在已选中的那枚上 = 无变化, 不做任何重活
                boolean same = kind == 0 ? Prefs.iconStyle() == idx
                        : kind == 3 ? Prefs.iconStyle2() == idx
                        : Prefs.decor() == idx + 1;
                if (same) {
                    return;
                }
                if (kind == 0) {
                    Prefs.iconStyle(idx);
                    AppRepo.invalidate();
                } else if (kind == 3) {
                    Prefs.iconStyle2(idx);
                    AppRepo.invalidate();
                } else {
                    Prefs.decor(idx + 1);
                }
                // v20: 形状/纹路/风格变更走结构刷新路径 (与滑杆同链路:
                // dock + 全量重排 + 图标重绘), 修切换后图标不渲染/消失
                // v360i: 样式属只保留「点缀」栏的弹幕交互 —— 风格/形状切换
                // 不再出弹幕 (此前 look() 各发一句, 反馈要求去掉)
                if (kind == 2) {
                    // 二十八宿 = 步天歌该宿起句
                    // v349: 点缀选「无」不出弹幕 (原 idx<0 会回落到通用句)
                    if (idx >= 0) {
                        WarCry.mansion(ctx, idx);
                    }
                }
                if (kind == 2) {
                    host.onPanelModelChanged();
                } else {
                    host.onPanelStructureChanged();
                }
                // v261: 只重建样式属三行 (原 rebuild() 整页重建)
                rebuildStyleSection();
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
        // v160: 翻译属按反馈移除 (语言档位仍按存档生效, 不再出设定入口)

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
        // v360l: 版本行按反馈整行撤除 —— 它正是末属之下那片面板底的由来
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



    /**
     * 引擎预览实时跟随 (v27): 主屏轮盘转动/内外圈滑杆拖动时, 繁项页的
     * 引擎预览即时刷新 (不再等页签重建) —— 预览图与主屏 1:1 同步,
     * 修 "外圈调小不生效 / 轮盘转动预览不跟" 类反馈的观感问题。
     */
    public void refreshEnginePreview() {
        // v206: 引擎属预览 (PanelPreview) 已随轮盘/引擎属删除, 此回调保留
        // 兼容旧调用点, 不再有可刷新的视图。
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
                {LangKit.t("点击"), LangKit.t("打开应用；编辑态弹窗")},
                {LangKit.t("长按"), LangKit.t("小窗打开；编辑态拖动")},
                {LangKit.t("划动"), LangKit.t("开设定面板；列表滚动")}
        };
        for (int i = 0; i < rows.length; i++) {
            final int idx = i;
            LinearLayout row = new LinearLayout(ctx);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(6), dp(7), dp(6), dp(7));
            // v136: 栏名回退文字 (反馈 "说明属栏名回退: 点击栏、长按栏、
            // 划动栏的名称由 v134 的图标改回栏名文字; 仅滚动页保留双∧∨
            // 图标") —— 三行栏名复为 点击/长按/划动 文字 (宋式排版:
            // 字距略收, 墨色同栏名原色); 图文演示内 滚动页 双∧∨ 保留
            TextView name = Widgets.text(ctx, rows[i][0], 13, fg, true);
            name.setGravity(Gravity.CENTER_VERTICAL);
            name.setSingleLine(true);
            name.setIncludeFontPadding(false);
            name.setLetterSpacing(0.06f);
            row.addView(name, new LinearLayout.LayoutParams(dp(52), dp(28)));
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
     * v115: 说明属 可视化交互 —— 点速览行弹出 图文分页演示 (每手势两页):
     * 页1 = 平时面板状态 (箭头 + 对话框框标注), 页2 = 可编辑模式面板状态
     * (反馈 "说明属新增可视化交互，比方我点击'长按'栏，显示两页，第一页
     * 面板状态出现箭头对话框标注，第二页显示可编辑模式面板状态")。
     * 舞台 = 示意面板 (页色渐变 + 图标阵 + 分页栏), 标注 = 箭头 + 圆角框。
     * v128: 主体抽为静态 showHelpDemo(Context, int, Runnable) —— 首启
     * 自动演示 (反馈 "新用户首次启动apk时自动加载说明属可视化视图")
     * 与 速览行 共用同一弹窗; 实例入口只做委托 (颜色按系统亮暗现取)。
     */
    /** v137: 演示场景号 —— 每手势第 1/2 页用原场景表; 点击第 3 页 = 5
     *  (书签列表, 见 HelpDemoView) */
    private static int sceneOf(int g, int v) {
        if (v == 2) {
            return 5;
        }
        if (v == 1) {
            final int[] scene2 = {1, 1, 4};
            return scene2[g];
        }
        final int[] scene1 = {0, 2, 3};
        return scene1[g];
    }

    private static DemoNote[] notesOf(int g, int v, DemoNote[][] n1,
                                     DemoNote[][] n2, DemoNote[] bk) {
        if (v == 2) {
            return bk;
        }
        return v == 1 ? n2[g] : n1[g];
    }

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
                {new DemoNote(LangKit.t("沿分页栏划动：打开设定面板"),
                        0.33f, 0.86f, 0.60f, 0.05f, true)}};
        final DemoNote[][] notes2 = {
                {new DemoNote(LangKit.t("编辑态：单击图标弹出选项"), 0.32f, 0.40f,
                        0.66f, 0.10f)},
                {new DemoNote(LangKit.t("编辑态：长按拖动排序、跨页移动"),
                        0.44f, 0.26f, 0.66f, 0.06f)},
                {new DemoNote(LangKit.t("应用列表：划动滚动"), 0.32f, 0.55f,
                        0.66f, 0.10f)}};
        // v134: 划动手势第 2 页场景改 4 = 列表滚动双∧∨ (反馈 "可视化划动
        // 中的滚动是双'∧∨'") —— 原场景 0 (平时面板) 列表区无滚动指示

        // v137: 书签说明并入 点击 —— 点击 三页 (平时/编辑/书签列表),
        // 长按、划动 各两页; 全部手势 (gesture<0) 七页
        // (反馈 "说明属不是书签单开一页说明, 而是把其放在点击里新添一页")
        final int[] perG = {2, 2, 2};   // v162: 撤书签演示页 (点击 回到两页)
        int tot = 0;
        for (int g = 0; g < 3; g++) {
            if (gesture < 0 || g == gesture) {
                tot += perG[g];
            }
        }
        final int total = tot;
        final int[] pgGesture = new int[total];
        final int[] pgVar = new int[total];
        final String[] caps = new String[total];
        final DemoNote[] bkNotes = new DemoNote[0];   // v162: 书签演示已撤
        int pi = 0;
        for (int g = 0; g < 3; g++) {
            if (gesture >= 0 && g != gesture) {
                continue;
            }
            for (int v = 0; v < perG[g]; v++) {
                pgGesture[pi] = g;
                pgVar[pi] = v;
                DemoNote[] nn = v == 0 ? notes1[g]
                        : (v == 1 ? notes2[g] : bkNotes);
                caps[pi] = joinNoteText(nn);
                pi++;
            }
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
        stage.addView(new HelpDemoView(c, sceneOf(pgGesture[0], pgVar[0]),
                        notesOf(pgGesture[0], pgVar[0], notes1, notes2,
                                bkNotes)),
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
                Palette.monetAccent(c), true);
        prev.setGravity(Gravity.CENTER);
        prev.setPadding(0, 0, 0, dpS(c, 3));
        prev.setBackground(pagerArrowBgS(c, fg));
        final TextView ind = Widgets.text(c, "1 / " + total, 14, fg, true);
        ind.setPadding(dpS(c, 6), dpS(c, 2), dpS(c, 6), dpS(c, 2));
        final TextView next = Widgets.text(c, "›", 20,
                Palette.monetAccent(c), true);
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
                int v = pgVar[page[0]];
                stage.removeAllViews();
                stage.addView(new HelpDemoView(c, sceneOf(g, v),
                        notesOf(g, v, notes1, notes2, bkNotes)),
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
        final String tutTitle = gesture < 0 ? LangKit.t("操作说明")
                : LangKit.f("操作说明 · {0}", titles[gesture]);
        android.app.AlertDialog dlg = new android.app.AlertDialog.Builder(c,
                android.R.style.Theme_DeviceDefault_Dialog_NoActionBar)
                .setTitle(tutTitle)
                .setView(wrap)
                .setPositiveButton(LangKit.t("关闭"), null)
                .create();
        dlg.show();
        Palette.applyDialogSurface(dlg);
        // v277: 标题压纯黑 (此前保留主题淡色, 浅底上近乎看不清)
        Palette.applyDialogTitleInk(dlg, tutTitle, 0xFF000000);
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


    /** v115: 图文演示标注 (箭头目标 + 圆角框位置, 均为舞台宽高比例) */
    private static final class DemoNote {
        final String text;
        final float tx;
        final float ty;
        final float bx;
        final float by;

        /** 箭头是否直指 分页栏 (分页栏位置随舞台高度浮动, 只能现算) */
        final boolean onBar;

        DemoNote(String text, float tx, float ty, float bx, float by) {
            this(text, tx, ty, bx, by, false);
        }

        DemoNote(String text, float tx, float ty, float bx, float by,
                 boolean onBar) {
            this.text = text;
            this.tx = tx;
            this.ty = ty;
            this.bx = bx;
            this.by = by;
            this.onBar = onBar;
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
        /** v360: 分页栏几何 (onDraw 里现算, 供标注箭头直指栏面用) */
        private float barL;
        private float barR;
        private float barY;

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
            barL = px0;
            barR = px1;
            this.barY = barY;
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
            // v137: 书签列表页 (点击 第 3 页) —— 面板整幅换成书签行
            // (反馈 "在当前分页点击当前分页就会打开该分页栏书签"):
            // 页签排上给 当前页 描一环, 其下即 形 + 名 + 址 三件的书签行
            if (scene == 5) {
                p.setColor((pageColors[0] & 0x00FFFFFF) | 0xF2000000);
                c.drawRoundRect(panel, dpx(12), dpx(12), p);
                float cxp = px0 + dpx(8) + 2 * (capW + dpx(5));
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(dpx(1.4f));
                p.setColor(0xE6FFFFFF);
                c.drawRoundRect(new RectF(cxp - dpx(2.5f), barY - dpx(7),
                        cxp + capW + dpx(2.5f), barY + dpx(7)),
                        dpx(7), dpx(7), p);
                p.setStyle(Paint.Style.FILL);
                // 题名 (短横, 示意 页首题名)
                p.setColor(0xAAFFFFFF);
                c.drawRoundRect(new RectF(px0 + dpx(10), py0 + dpx(24),
                        px0 + dpx(56), py0 + dpx(29)), dpx(2.5f),
                        dpx(2.5f), p);
                for (int i = 0; i < 4; i++) {
                    float ry = py0 + dpx(37) + i * dpx(26);
                    p.setColor(0x1FFFFFFF);
                    c.drawRoundRect(new RectF(px0 + dpx(8), ry,
                            px1 - dpx(8), ry + dpx(22)), dpx(6), dpx(6), p);
                    p.setColor(0x66FFFFFF);
                    c.drawCircle(px0 + dpx(20), ry + dpx(11), dpx(6), p);
                    p.setColor(0x99FFFFFF);
                    c.drawRoundRect(new RectF(px0 + dpx(32), ry + dpx(5),
                            px0 + dpx(32) + (px1 - px0) * 0.42f,
                            ry + dpx(9)), dpx(2), dpx(2), p);
                    p.setColor(0x55FFFFFF);
                    c.drawRoundRect(new RectF(px0 + dpx(32), ry + dpx(12),
                            px1 - dpx(16), ry + dpx(15)), dpx(2), dpx(2), p);
                }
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
            // v360: 划动页的标注直指 分页栏 (原先落在面板左下的图标阵上)
            if (n.onBar && barR > barL) {
                tx = barL + (barR - barL) * 0.30f;
                tyy = barY;
            }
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
                Math.max(0, Math.min(lastIdx, selIdx)), fg, sub, accentMonet());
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

    /**
     * v366: 彩墨改铺整个内容区 —— 三面板各一套图案 (页签号做种子), 墨核在
     * 属名题头一带加密加浓, 越离题头越疏越淡; 题头本身只留文字。
     * 内容区尺寸大 (可滚到几千 dp), 若每帧现画几百个圆会拖慢滚动, 所以
     * 先绘到一幅缩小位图 (0.36 倍) 再放大贴回, 只在尺寸/页签/明暗变化时重绘。
     */
    /** v368: 内容容器回到素体 —— 彩墨改到每个属自己的卡里画 (见 InkCard) */
    private final class InkContent extends LinearLayout {
        InkContent(Context c) {
            super(c);
            setOrientation(LinearLayout.VERTICAL);
        }
    }

    /**
     * v368: 每个属一张彩墨卡 —— 卡底 (页底浅染 + 圆角) 与彩墨都在卡内自绘,
     * 属名/各栏压在上层, 所以墨不会被不透明的卡底盖住 (v366 铺在内容容器
     * 底下时被各属卡整片遮掉, 一点都看不见)。
     * 每卡只取一对色 (主/辅), 再派生两色混色 + 各一档邻近色做过渡; 种子取
     * 属名, 同一属每次重绘图案恒定, 不同属互不相同。
     */
    private final class InkCard extends LinearLayout {
        private final String nm;
        private Bitmap bm;
        private int bw;
        private int bh;
        private boolean bDark;
        private final Paint bp = new Paint(Paint.FILTER_BITMAP_FLAG);
        private final Path clip = new Path();
        private final RectF rf = new RectF();
        /** v360c: 黑白暗纹 —— 龟背六角网, 只比卡底深/浅一档 */
        private final Paint tp = new Paint(Paint.ANTI_ALIAS_FLAG);
        private Bitmap patBm;
        private Bitmap patBm2;
        private Paint gp;
        private int glW, glH, glCol;
        private int patBw, patBh;
        private boolean patDark;
        private final Paint pp = new Paint(Paint.FILTER_BITMAP_FLAG);
        /** v360ab: 素卡 —— 不画整卡蒙版与棋盘纹, 蒙版交给各栏各自那层 */
        boolean bare;

        InkCard(Context c, String name) {
            super(c);
            nm = name == null ? "" : name;
            setOrientation(LinearLayout.VERTICAL);
            setWillNotDraw(false);
        }

        @Override
        protected void onSizeChanged(int w, int h, int ow, int oh) {
            super.onSizeChanged(w, h, ow, oh);
            bm = null;
        }

        @Override
        protected void onDraw(Canvas cv) {
            if (bare) {
                return;
            }
            int w = getWidth();
            int h = getHeight();
            boolean dark = Palette.isSystemDark(ctx);
            if (w > 8 && h > 8) {
                if (bm == null || bw != w || bh != h || bDark != dark) {
                    build(w, h, dark);
                }
                if (bm != null) {
                    cv.drawBitmap(bm, null, new RectF(0, 0, w, h), bp);
                }
                drawPattern(cv, w, h, dark);
            }
            super.onDraw(cv);
        }

        /** v360g: 卡内暗纹 —— 右上角一块极淡的棋盘肌理, 暗块为主、亮块零星 (照图示的暗淡与明暗) */
        private void drawPattern(Canvas cv, int w, int h, boolean dark) {
            float pw = Math.min(w * 0.55f, dp(190));
            float ph = Math.min(h * 0.55f, dp(96));
            int cw = (int) Math.ceil(pw);
            int ch = (int) Math.ceil(ph);
            if (patBw != cw || patBh != ch || patDark != dark || (patBm == null && patBm2 == null)) {
                buildMosaic(cw, ch, dark);
                patBw = cw;
                patBh = ch;
                patDark = dark;
            }
            // v360i: 整块肌理裁进卡的圆角轮廓 —— 否则方块状的角会压在
            // 圆角之外, 看着像一道硬边
            int svc = cv.save();
            rf.set(0, 0, w, h);
            clip.reset();
            clip.addRoundRect(rf, dp(12), dp(12), Path.Direction.CW);
            cv.clipPath(clip);
            // v360h: 棋盘纹底下垫一层莫奈取色浮光 (极淡, 只染右上角这一块)
            int acc = accentMonet();
            if (gp == null || glW != w || glH != h || glCol != acc) {
                float rad = Math.max(pw, ph) * 0.78f;
                gp = new Paint(Paint.ANTI_ALIAS_FLAG);
                gp.setShader(new RadialGradient(w - pw * 0.30f, ph * 0.26f, rad,
                        new int[]{(acc & 0x00FFFFFF) | 0x30000000,
                                (acc & 0x00FFFFFF)},
                        new float[]{0f, 1f}, Shader.TileMode.CLAMP));
                glW = w;
                glH = h;
                glCol = acc;
            }
            // v360j: 浮光铺满整卡 —— 原先只在肌理矩形内画, 渐变在矩形
            // 左/下边还没衰减到 0, 于是留下一条硬边 (反馈: 颜色很重的边)
            cv.drawRect(0, 0, w, h, gp);
            if (patBm != null) {
                rf.set(w - patBm.getWidth(), 0, w, patBm.getHeight());
                cv.drawBitmap(patBm, null, rf, pp);
            }
            if (patBm2 != null) {
                rf.set(w - patBm2.getWidth(), 0, w, patBm2.getHeight());
                cv.drawBitmap(patBm2, null, rf, pp);
            }
            cv.restoreToCount(svc);
        }

        /** 按卡片尺寸逐格铺块面: 暗块为主、亮块零星, 都极淡, 从右上角往外淡出, 再轻模糊成朦胧感 */
        private void buildMosaic(int pw, int ph, boolean dark) {
            int cell = Math.max(6, (int) dp(11));
            int cols = Math.max(3, (int) Math.ceil((float) pw / cell));
            int rows = Math.max(3, (int) Math.ceil((float) ph / cell));
            int bw = cols * cell;
            int bh = rows * cell;
            int n = bw * bh;
            int seed0 = nm == null ? 7 : nm.hashCode();
            int[] dk = new int[n];
            int[] lt = new int[n];
            for (int cy = 0; cy < rows; cy++) {
                for (int cx = 0; cx < cols; cx++) {
                    int seed = seed0 * 31 + cx * 17 + cy * 61;
                    int rnd = (seed ^ (seed >>> 13)) & 0xFFFF;
                    boolean darkCell = ((cx + cy) & 1) == 0;
                    int aDark = 0;
                    int aLight = 0;
                    if (darkCell) {
                        aDark = 0x0D + (rnd % 7);
                    } else {
                        // 交替格里: 少数略亮, 多数仍略暗
                        if ((rnd & 3) == 0) {
                            aLight = 0x06 + (rnd % 4);
                        } else {
                            aDark = 0x08 + (rnd % 5);
                        }
                    }
                    if (((seed >>> 6) & 7) == 0) {
                        aDark = aDark / 2;
                        aLight = aLight / 2;
                    }
                    if (aDark == 0 && aLight == 0) {
                        continue;
                    }
                    int x0 = cx * cell;
                    int y0 = cy * cell;
                    for (int y = y0; y < y0 + cell && y < bh; y++) {
                        float ry = (float) y / (float) bh;
                        for (int x = x0; x < x0 + cell && x < bw; x++) {
                            float rx = (float) (bw - x) / (float) bw;
                            float d = Math.max(rx, ry * 0.92f);
                            float f = 1f - d * 1.25f;
                            if (f <= 0f) {
                                continue;
                            }
                            // v360i: 平方衰减 —— 越远离右上角越疏, 不再像一整块
                            f = f * f * 1.18f;
                            int i = y * bw + x;
                            if (aDark > 0) {
                                dk[i] = (int) (aDark * f);
                            }
                            if (aLight > 0) {
                                lt[i] = (int) (aLight * f);
                            }
                        }
                    }
                }
            }
            patBm = blurToBitmap(dk, bw, bh, 0x000000);
            patBm2 = blurToBitmap(lt, bw, bh, 0xFFFFFF);
        }

        /** 两遍 3x3 盒模糊只化开格子边缘, 块面仍看得见; 同色相单独成图, 便于叠加 */
        private Bitmap blurToBitmap(int[] src, int bw, int bh, int rgb) {
            int[] a = src;
            int[] tmp = new int[a.length];
            for (int pass = 0; pass < 2; pass++) {
                int[] in = (pass == 0) ? a : tmp;
                int[] out = (pass == 0) ? tmp : a;
                for (int y = 0; y < bh; y++) {
                    for (int x = 0; x < bw; x++) {
                        int sum = 0, cnt = 0;
                        for (int dy = -1; dy <= 1; dy++) {
                            int yy = y + dy;
                            if (yy < 0 || yy >= bh) {
                                continue;
                            }
                            for (int dx = -1; dx <= 1; dx++) {
                                int xx = x + dx;
                                if (xx < 0 || xx >= bw) {
                                    continue;
                                }
                                sum += in[yy * bw + xx];
                                cnt++;
                            }
                        }
                        out[y * bw + x] = cnt == 0 ? 0 : sum / cnt;
                    }
                }
            }
            int[] px = new int[a.length];
            boolean any = false;
            for (int i = 0; i < a.length; i++) {
                int v = a[i];
                if (v > 0) {
                    px[i] = (v << 24) | rgb;
                    any = true;
                }
            }
            if (!any) {
                return null;
            }
            Bitmap b = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888);
            b.setPixels(px, 0, bw, 0, 0, bw, bh);
            return b;
        }

        private void build(int w, int h, boolean dark) {
            float sc = 0.30f;
            int tw = Math.max(1, Math.round(w * sc));
            int th = Math.max(1, Math.round(h * sc));
            Bitmap b;
            try {
                b = Bitmap.createBitmap(tw, th, Bitmap.Config.ARGB_8888);
            } catch (Throwable t) {
                bm = null;
                return;
            }
            Canvas c = new Canvas(b);
            c.scale(sc, sc);
            paintCard(c, w, h, dark);
            bm = b;
            bw = w;
            bh = h;
            bDark = dark;
        }

        /** 题头带 (卡顶 ~20dp) 最浓, 越往下越淡, 但整张卡都留墨 */
        private float nearOf(float y) {
            float d = Math.abs(y - dp(20));
            if (d <= dp(18)) {
                return 1f;
            }
            return Math.max(0.20f, 1f - (d - dp(18)) / dp(160));
        }

        private float hueOf(int col) {
            float[] hsv = new float[3];
            android.graphics.Color.RGBToHSV((col >> 16) & 0xFF,
                    (col >> 8) & 0xFF, col & 0xFF, hsv);
            return hsv[0];
        }

        /** 两色色相间隔 (0..180) */
        private float hueGap(int a, int b) {
            float d = Math.abs(hueOf(a) - hueOf(b)) % 360f;
            return d > 180f ? 360f - d : d;
        }

        /** 邻近色: 只挪色相, 明度饱和度守在原料附近 (只做过渡) */
        private int hueNear(int col, float deg) {
            float[] hsv = new float[3];
            android.graphics.Color.RGBToHSV((col >> 16) & 0xFF,
                    (col >> 8) & 0xFF, col & 0xFF, hsv);
            hsv[0] = (hsv[0] + deg + 360f) % 360f;
            hsv[1] = Math.min(1f, hsv[1] * 1.06f);
            return android.graphics.Color.HSVToColor(hsv) | 0xFF000000;
        }

        /** 五档取色: 主/辅各四成, 两色混色一成, 两档邻近色做过渡 */
        private int inkOf(int[] t, java.util.Random rnd) {
            int r = rnd.nextInt(10);
            int idx = r < 4 ? 0 : (r < 8 ? 1 : (r < 9 ? 2
                    : (rnd.nextBoolean() ? 3 : 4)));
            return t[idx];
        }

        private void paintCard(Canvas c, float w, float h, boolean dark) {
            // v375: 属卡回到素底 —— 彩墨改为画在各属竖排标题上 (见
            // Widgets.InkLabel), 卡面不再抹色, 只留一层极淡页底
            float rad = dp(12);
            rf.set(0, 0, w, h);
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            p.setColor(mist(cardBg, 13));
            c.drawRoundRect(rf, rad, rad, p);
        }
    }
}
