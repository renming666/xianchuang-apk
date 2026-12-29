package com.xianchuang;

import android.animation.ValueAnimator;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Paint;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.FileOutputStream;
import java.util.Comparator;
import java.util.List;

/**
 * 快捷方式栏 (轻应用列表 行x列, 分页栏之下; 舷窗 v11):
 * - 页项 = 应用 / 快捷方式 / 网页 (AppRepo.pageItems);
 * - 单击 = 打开; 长按 = 小窗打开 (freeform);
 * - 编辑态 (设定面板开启): 单击 = 选项菜单 (修改名称/文本前景/
 *   选择前景/获取前景/清除前景/从列表移除; 网址项另有 网址详情 = 修改名称/
 *   网址描述(手动)/替换网址; v50 恢复 "从列表移除" 菜单项, 删除不再
 *   走 长按拖入设定面板), 长按 = 拖动 (页内重排 / 拖到分页栏跨页);
 * - 名称方位: 底部 = 居下 名牌在下 / 居左 名牌在左+图标在右 / 居右 图标在左
 *   + 名牌在右 (名牌为图标等大方块, 旋转文字不再被 WRAP 裁掉);
 *   侧栏 = 居下 同底部; 居左 只显示名称 (顺时针旋转 90° 竖排); 居右 只显示
 *   图标 (v18 恢复侧栏专属语义, 与 v13 图示一致);
 * - v18 视口恒定: 网格至少铺满设定 行x列 (不足留空槽), 页项超出部分仍全部
 *   构建, 由视口内滚动显示 (上划);
 * - v27 滚动改由标准 ScrollView 承载: 行容器 (WRAP_CONTENT) 放进
 *   ScrollView, 惯性/贴边/触摸分发全部平台内建 —— 旧版自绘位移滚动
 *   (行子项 translationY + 自管手势) 三版调优仍报 "无法滚动", 改用平台
 *   最成熟的滚动件; 编辑态拖项时 requestDisallowInterceptTouchEvent
 *   挂起滚动拦截 (拖项手势优先不变)。
 */
public final class AppGridView extends LinearLayout {

    public interface Callbacks {
        void onAppsChanged();
    }

    private Callbacks cb;
    private int page = 0;
    private boolean editMode;
    /** v369: 当前打开的容器窗口 (旋转时按新方位重贴主页面板) */
    private android.app.AlertDialog folderDlg;
    private LinearLayout folderBox;
    private boolean folderFitting;
    /** v360: 收进容器弹窗的底栏刷新 (勾选数 -> 添加 (N)) */
    private Runnable refreshPickAdd;
    private int baseColor;
    private int wallColor;
    private PageStrip strip;
    private int lastRows = 2;
    private int lastCols = 4;
    /** v42: 同页重排保留滚动位置 (切页/行列变化才回顶) */
    private int lastRebuildPage = -1;
    private int lastRebuildRows = -1;
    private int lastRebuildCols = -1;
    /** v72: 各页滚动位置记忆 —— 顶栏切页不回顶, 切回某页续接其上次位置;
     *  页序/页数变化 (签名变) 时整表清空, 避免记忆错位到别的页 */
    private final android.util.SparseIntArray pageScroll =
            new android.util.SparseIntArray();
    private String lastPageSig = "";

    private String pageSig() {
        try {
            StringBuilder sb = new StringBuilder();
            int n = Math.max(1, Prefs.pageCount());
            for (int i = 0; i < n; i++) {
                sb.append(Prefs.pageName(i)).append('\u0001');
            }
            return sb.toString();
        } catch (Throwable t) {
            return "";
        }
    }
    /** 侧栏模式标记 (v18: 居左 = 纯竖排名牌, 居右 = 纯图标) */
    private boolean sideMode;
    // v76: 侧栏居右的网格水平镜像曾取消 (拼图凹凸链倒向问题);
    // v77 七轮: 按反馈恢复镜像 —— 居右时行内数据序右起 (与居左成
    // 镜像视图), 拼图凹凸链按视觉列; v94: 拼图恒 左凹右凸 (与风格
    // 栏统一), 链不再倒向也不再区分行首/行末。
    /** v77 七轮: 侧栏居右 = 行内镜像 (数据序右起); 居左/底栏照旧左起 */
    private boolean mirrored() {
        try {
            // 回到「网址去双前景」那一版的口径: 侧栏居右不做水平镜像
            // (图标/名牌/加号恒按数据序左右排, 与居左一致)
            return false;
        } catch (Throwable t) {
            return false;
        }
    }

    /** v27: 视口滚动容器 (平台 ScrollView) + 行容器 */
    private final android.widget.ScrollView vpScroll;
    private final LinearLayout vpContent;

    public AppGridView(Context c) {
        super(c);
        setOrientation(VERTICAL);
        // v34: 整行吸附滚动 (SnapScroll) —— 静止时首/末行不再被视口
        // 上下缘裁切半格 (顶栏/底栏遮挡观感的根因); 拖动/惯性停稳后
        // 自动对齐最近一行行缘, 底部余空透底图
        vpScroll = new SnapScroll(c);
        vpScroll.setVerticalScrollBarEnabled(false);
        vpScroll.setClipChildren(true);
        vpScroll.setClipToPadding(true);
        vpContent = new LinearLayout(c);
        vpContent.setOrientation(VERTICAL);
        // v41: 行容器不裁切子格 —— 拖动让位时跨行平移的格 (下一行首格 ->
        // 上一行末格) 不再被行界裁掉 (修 "第二整列没有一个图标" 类异常)
        vpContent.setClipChildren(false);
        vpContent.setClipToPadding(false);
        vpScroll.addView(vpContent, new ScrollView.LayoutParams(
                LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        addView(vpScroll, new LayoutParams(
                LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        // v20: 视口外行严格裁剪 (滚动展示, 未滚动时不越界透出)
        setClipChildren(true);
        setClipToPadding(true);
    }

    /**
     * 整行吸附滚动容器 (v34): 拖动/惯性停稳后把 scrollY 对齐到最近
     * 一行的行顶 (子视图 getTop), 半行图标不再滞留在视口上/下缘。
     */
    private final class SnapScroll extends ScrollView {
        private long lastScrollAt;
        private boolean touching;

        private final Runnable snapCheck = new Runnable() {
            @Override
            public void run() {
                if (touching) {
                    postDelayed(this, 80);
                    return;
                }
                if (SystemClock.uptimeMillis() - lastScrollAt < 140) {
                    postDelayed(this, 60);
                    return;
                }
                snapToRow();
            }
        };

        SnapScroll(Context c) {
            super(c);
        }

        @Override
        protected void onScrollChanged(int x, int y, int ox, int oy) {
            super.onScrollChanged(x, y, ox, oy);
            lastScrollAt = SystemClock.uptimeMillis();
            removeCallbacks(snapCheck);
            postDelayed(snapCheck, 200);
        }

        @Override
        public boolean onTouchEvent(MotionEvent ev) {
            switch (ev.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    touching = true;
                    removeCallbacks(snapCheck);
                    break;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    touching = false;
                    lastScrollAt = SystemClock.uptimeMillis();
                    removeCallbacks(snapCheck);
                    postDelayed(snapCheck, 220);
                    break;
                default:
                    break;
            }
            return super.onTouchEvent(ev);
        }

        /** 对齐最近行缘 (仅吸附到可达位置; 底部余空透底) */
        private void snapToRow() {
            try {
                int n = vpContent.getChildCount();
                if (n < 1) {
                    return;
                }
                int max = Math.max(0, vpContent.getHeight() - getHeight());
                int y = getScrollY();
                if (y <= 0 || y >= max) {
                    if (y > max) {
                        scrollTo(0, max);
                    }
                    return;
                }
                int best = 0;
                int bd = Integer.MAX_VALUE;
                for (int i = 0; i < n; i++) {
                    int t = vpContent.getChildAt(i).getTop();
                    if (t > max) {
                        break;
                    }
                    int d = Math.abs(t - y);
                    if (d < bd) {
                        bd = d;
                        best = t;
                    }
                }
                if (Math.abs(best - y) > 2) {
                    smoothScrollTo(0, best);
                }
            } catch (Throwable t) {
                // 不崩
            }
        }
    }

    public void setCallbacks(Callbacks c) {
        cb = c;
    }

    /** 分页栏引用 (拖动落页命中/高亮) */
    public void setStrip(PageStrip ps) {
        strip = ps;
    }

    /** 侧栏展开列表模式 (v18: 居左 = 纯名称转 90°, 居右 = 纯图标) */
    public void setSideMode(boolean s) {
        if (sideMode != s) {
            sideMode = s;
            // v364: 换排版形态 (侧栏 <-> 底栏) 后滚动位置必须归零 ——
            // 侧栏是长竖向滚动, 底栏只有一两行, 沿用侧栏的 scrollY 会把
            // 首行顶上去, 真机表现 "切到居下, 首行只露半截图标"
            resetScrollTop();
        }
    }

    /** v364: 滚动回顶 (换形态/换方位后调用, 布局落定再补一次) */
    public void resetScrollTop() {
        try {
            final android.view.View sv = vpScroll;
            if (sv == null) {
                return;
            }
            sv.post(new Runnable() {
                @Override
                public void run() {
                    try {
                        sv.scrollTo(0, 0);
                    } catch (Throwable t) {
                        // 不崩
                    }
                }
            });
            sv.postDelayed(new Runnable() {
                @Override
                public void run() {
                    try {
                        sv.scrollTo(0, 0);
                    } catch (Throwable t) {
                        // 不崩
                    }
                }
            }, 60);
        } catch (Throwable t) {
            // 不崩
        }
    }


    /** v98: 横屏名称水平显示 (反馈 "旋转时面板应该固定, 只有名称、
     *  图标切换为水平显示") —— 横屏时 居左/居右 的竖排名牌改单行
     *  水平名牌, 竖屏保持竖排; 只存标志, 重建由 dock 后续刷新驱动 */
    private boolean horizLabel = false;

    /** v98: 横屏水平名牌开关 (PanelRoot.dock 按朝向下发) */
    public void setHorizLabel(boolean h) {
        horizLabel = h;
    }

    /** 侧栏格宽 (px; v29 名称居左/右时图标按格宽自适应) */
    private int sideCellW;
    // v138: 图标补载 —— 重建瞬间若图标未就绪 (回落首字牌), 稍后自愈重排
    private boolean iconMiss;
    private int iconRetries;
    // v143: 整页解析不出 (空表) 的静默重排计数
    private int emptyHits;
    // v266: 重建代数 —— 延时补排 (图标/空表自愈) 只在"仍是同一代同页"
    // 时生效, 防止过期回调把空白页画到已切回的页上
    private int rebuildSeq;
    private boolean lastListEmpty;
    // v144: 本轮流建的行 (供"末行下方不留空隙"的均分铺满)
    private final java.util.ArrayList<LinearLayout> rowRefs =
            new java.util.ArrayList<LinearLayout>();

    /** 侧栏格宽下发 (PanelRoot 停靠时按面板宽 - 分页栏宽 / 列数算好) */
    /** v147: 面板宽度落定后按真实宽度重算侧栏格宽 —— 停靠瞬间取到的
     *  宽度可能尚未定好 (退化为 30dp 下限), 旧值会让名牌被判定为"放不下"
     *  而隐藏 (反馈 "名称居左/右 应用列表空") */
    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        try {
            if (sideMode && w > 0 && lastCols > 0) {
                int cw = Math.max(dp(30), (w - dp(8)) / Math.max(1, lastCols));
                if (Math.abs(cw - sideCellW) > dp(2)) {
                    sideCellW = cw;
                    // 格宽一变, 格内图标边长 (按格宽算) 也随之变 —— 只
                    // requestLayout 会让"先按旧格宽画的格"原样留着, 看着
                    // 就像"加号/图标先正常、随后偏移"。这里静默整片重排
                    // 一次, 尺寸一次到位后不再变。
                    final int pg = page;
                    final int bc = baseColor;
                    final int wc = wallColor;
                    final int seq = rebuildSeq;
                    post(new Runnable() {
                        @Override
                        public void run() {
                            if (seq != rebuildSeq || Prefs.curTab() != pg) {
                                return;
                            }
                            try {
                                rebuild(pg, bc, wc);
                            } catch (Throwable t) {
                                // 不崩
                            }
                        }
                    });
                }
            }
        } catch (Throwable t) {
            // 不崩
        }
    }

    public void setSideCellW(int px) {
        sideCellW = px;
    }

    /** 侧栏竖排名牌宽度: 跟着字号走 (文本本身多宽就给多宽, 上限 24dp),
     *  字号小时不再白占 20dp 把图标挤小 */
    private int labelPlateW(int nameSp) {
        try {
            int w = (int) (nameSp * 1.15f) + dp(2);
            return Math.max(dp(14), Math.min(dp(24), w));
        } catch (Throwable t) {
            return dp(20);
        }
    }

    /** 当前真实格宽: 优先用本视图已量出的宽度 / 列数 —— 停靠时下发的
     *  sideCellW 可能按"还没扣掉给页签列让的边距"算, 偏大会让图标撑破
     *  单元格 (图标被裁、名牌被挤没) */
    private int sideCellWNow() {
        // 取"面板下发"与"本视图实测"两者较小值: 下发值可能在改行/列后
        // 还是上一套列数的旧值 (偏大), 按它出图会让图标撑破单元格、
        // 名牌被推到格外 (看着就是整片错位); 实测值只会更小, 取小不会
        // 造成来回跳
        int panelW = sideCellW;
        int meas = 0;
        try {
            int w = getWidth() - getPaddingLeft() - getPaddingRight();
            if (w > 0 && lastCols > 0) {
                meas = Math.max(dp(24), w / Math.max(1, lastCols));
            }
        } catch (Throwable t) {
            meas = 0;
        }
        if (meas > 0 && panelW > 0) {
            return Math.min(meas, panelW);
        }
        return panelW > 0 ? panelW : meas;
    }

    /** 侧栏名称居左/右时的图标尺寸 (格宽 - 名牌 24dp - 间隙; 下限 22dp) */
    private int sideIconPx(int iconPx) {
        if (sideCellW <= 0) {
            return iconPx;
        }
        int w = sideCellW - dp(20);   // v68: 回退竖排名牌 (名牌 24dp + 间隙)
        return Math.max(dp(22), Math.min(iconPx, w));
    }

    /** v360: 进编辑态后本次重建要滚到末行 (露出底部的 "+" 占位) */
    private boolean tailScrollArmed = false;
    /** v360: 进编辑态前的滚动位置/页 —— 退出时静默还原 */
    private int preEditScrollY = -1;
    /** v407: 进编辑态前 顶部行首格的项序 —— 退出时按"同一项回到顶部行"还原
     *  (比裸像素值稳: 版面换过列数/展开侧栏后行高与行数都会变) */
    private int preEditTopIndex = -1;
    /** v407: 快照已由面板开设定面板那一刻拍下 (早于任何重排) */
    private boolean posSnapTaken = false;
    private int preEditPage = -1;
    private int restoreScrollY = -1;

    /** v407: 在开设定面板之前拍下列表位置 (展开/沉底等重排之前) */
    public void captureScrollPos() {
        try {
            preEditPage = page;
            preEditScrollY = vpScroll.getScrollY();
            preEditTopIndex = topRowItemIndex();
            posSnapTaken = true;
        } catch (Throwable t) {
            posSnapTaken = false;
        }
    }

    /** 当前视口顶部仍在显示的那一行的首格项序 */
    private int topRowItemIndex() {
        int sy = vpScroll.getScrollY();
        int cc = Math.max(1, lastRebuildCols);
        for (int r = 0; r < rowRefs.size(); r++) {
            if (rowRefs.get(r).getBottom() > sy) {
                return r * cc;
            }
        }
        return Math.max(0, rowRefs.size() - 1) * cc;
    }

    public void setEditMode(boolean e) {
        if (e && !editMode) {
            // 记下进入前的列表状态 (同一页才还原, 编辑态里翻过页就不强拉回)
            if (!posSnapTaken) {
                try {
                    preEditScrollY = vpScroll.getScrollY();
                } catch (Throwable t0) {
                    preEditScrollY = -1;
                }
                preEditPage = page;
                preEditTopIndex = topRowItemIndex();
                posSnapTaken = true;
            }
        }
        editMode = e;
        if (e) {
            tailScrollArmed = true;
        } else {
            boolean same = posSnapTaken && page == preEditPage;
            restoreScrollY = same ? preEditScrollY : -1;
            if (!same) {
                preEditTopIndex = -1;
            }
            posSnapTaken = false;
            preEditScrollY = -1;
            preEditPage = -1;
        }
    }

    private int dp(float v) {
        return Math.round(v * getContext().getResources()
                .getDisplayMetrics().density);
    }

    public void rebuild(int pageIdx, int baseColorIn, int wallColorIn) {
        // 侧栏模式行列是转置的 (行=设定列, 列=设定行) —— 这层便捷重载
        // 必须跟着转置, 否则一按比例属的滑杆 (走这条重载) 就按底栏口径
        // 排成"设定列数"列, 真机表现为 "2x4 变 4x4"
        int rows = sideMode ? Prefs.matrixCols() : Prefs.matrixRows();
        int cols = sideMode ? Prefs.matrixRows() : Prefs.matrixCols();
        rebuild(pageIdx, baseColorIn, wallColorIn, rows, cols);
    }

    /**
     * 重排网格 (切页/行列/比例/方位 变化调用):
     * - 显式页项 = 全量展示 (超出 行x列 可视窗口则滚动);
     * - 自动切片页 = 行x列 容量;
     * - rows/cols 由宿主给定 (侧栏模式行列转置: 底栏的行 = 侧栏的列)。
     */
    public void rebuild(int pageIdx, int baseColorIn, int wallColorIn,
                        int rows, int cols) {
        // v266: 迟到重建直接丢弃 —— 网格恒只画当前页; 旧版延时补排 (空表
        // 自愈/图标补载) 会把已离开的空页重画到当前页上, 表现为 "切到空页
        // 再切回有应用的页, 列表变空"
        try {
            if (pageIdx != Prefs.curTab()) {
                return;
            }
        } catch (Throwable tCur) {
            // 读取失败按原流程继续
        }
        // v50: 拖拽中重建 (提交重排/跨页移动经 changed() 走到此处) ——
        // 先结束拖拽 (收幽灵/复位让位), 旧格子被回收后触摸流断掉不再
        // 造成幽灵滞留/源格不复原
        if (dragGhost != null) {
            endDrag(false);
        }
        // v42: 同页重排 (编辑态切换/增删项/让位提交) 保留滚动位置 —— 只有
        // 真正切页才回顶 (宿主 scrollToTop); 修 "滚动到底行后打开设定面板/
        // 删除应用 又回到顶行"
        // v72: 切页前记下当前页滚动位; 页序/页数变化时清空记忆表
        if (lastRebuildPage >= 0) {
            pageScroll.put(lastRebuildPage, vpScroll.getScrollY());
        }
        String sig = pageSig();
        if (!sig.equals(lastPageSig)) {
            pageScroll.clear();
            lastPageSig = sig;
        }
        boolean samePage = pageIdx == lastRebuildPage
                && rows == lastRebuildRows && cols == lastRebuildCols;
        int keepY = samePage ? vpScroll.getScrollY()
                : pageScroll.get(pageIdx, 0);
        page = pageIdx;
        final int seq = ++rebuildSeq;
        baseColor = baseColorIn;
        wallColor = wallColorIn;
        lastRows = rows;
        lastCols = cols;
        // v27: 行容器清空 (ScrollView 本体保留)
        vpContent.removeAllViews();
        rowRefs.clear();
        addCellView = null;
        try {
            // v175: 图标滑杆两端收窄 (36..72dp -> 48..66dp), 反馈 "左右两端
            // 数值差距不要这么大"
            int iconPx = Math.round((dp(48) + (dp(66) - dp(48))
                    * Prefs.ratioIcon() / 100f));
            int nameSp = Math.round((9 + (20 - 9) * Prefs.ratioName() / 100f));
            int labelPos = effLabelPos();
            int baseHere = Palette.blend(Palette.deepen(baseColor, 0.92f, 0.8f),
                    wallColor | 0xFF000000, 0.34f);
            int nameColor = Palette.labelOnBase(baseHere);
            List<AppRepo.Item> items = null;
            try {
                items = AppRepo.pageItems(getContext(), pageIdx, rows, cols);
            } catch (Throwable t) {
                AppRepo.lastItemsError = String.valueOf(t);
            }
            if (items == null) {
                items = new java.util.ArrayList<AppRepo.Item>();
            }
            String spec = "";
            try {
                spec = Prefs.pageItems(pageIdx).trim();
            } catch (Throwable t) {
                spec = "";
            }
            // v156: 撤掉 v143 的「空白自愈」(空表改显第一页项) ——
            // 该兜底是为 v136–v150 的 Kotlin 类缺失 (new VerticalLabel 抛
            // NoClassDefFoundError) 临时遮丑, 根因 v151 已修; 留着它反而把
            // 真正空着的分页 (如越界自动切片页 / 空页) 填成第一页的 8 个
            // 应用, 表现为 "页9 应该是空列表却有一堆图标"。现在空页就是空表,
            // 只落一条居中淡字提示。
            lastListEmpty = items.isEmpty();
            // v360: 编辑态在列表末尾多一格 "+" 占位 (点它 = 添加捷径/容器)
            final int totalCells = items.size() + (editMode ? 1 : 0);
            int contentRows;
            if (spec.length() == 0) {
                // 自动切片页: 容量 = 行x列, 恰好铺满视口
                contentRows = rows;
            } else {
                // v17: 视口恒为设定 行x列 —— 页项不足留空槽, 超出视口的页项
                // 仍全部构建 (在滚动容器内, 上划可见), 面板高不再拉伸
                contentRows = Math.max(rows,
                        Math.max(1, (int) Math.ceil(totalCells
                                / (float) Math.max(1, cols))));
            }
            // 空页不再落「未读取到应用」提示文本 —— 空表就是空表
            int built = 0;
            // 空列表编辑态: "+" 就落在第一个格子 (不再独占整行居中)
            // v32: 底部模式行高恒定 (不随图标滑杆) —— 行高固定后图标只在
            // 单元格内居中缩放, 行列排版面积恒均分
            // v41: 侧栏模式同样恒定行高 —— 旧版侧栏行按内容自适应 (比恒定
            // 行高矮 ~20dp), 视口按恒定行高量定, 一屏多塞进一行 = "侧栏面板
            // 行数与设定不一致"; 现与底部同口径, 可见行数恒 = 设定行数
            int fixedRowH = -1;
            try {
                fixedRowH = rowHeightPx(getContext());
            } catch (Throwable tRH) {
                fixedRowH = -1;
            }
            for (int r = 0; r < contentRows; r++) {
                // v72: 本行实有项数 (末行常不满列) —— v94 起拼图恒 左凹
                // 右凸 (与风格栏/散块统一), 坐标仅传不打; rowItems 仍供
                // 格构建/末行对齐用
                final int rowItems = Math.max(0, Math.min(cols,
                        totalCells - r * cols));
                LinearLayout row = new LinearLayout(getContext());
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                // v41: 行不裁切 —— 让位平移的格可越过行界显示 (vpContent 同)
                row.setClipChildren(false);
                row.setClipToPadding(false);
                // 侧栏居右 = 居左的镜像: 不改框架方向 (RTL 会把名牌/边距
                // 一起翻), 只把本行子视图按反序插进 LTR 行容器 —— 顺序镜像,
                // 格内排版与边距仍按 LTR 原样
                row.setLayoutDirection(android.view.View.LAYOUT_DIRECTION_LTR);
                LayoutParams rlp = new LayoutParams(
                        LayoutParams.MATCH_PARENT,
                        fixedRowH > 0 ? fixedRowH : LayoutParams.WRAP_CONTENT);
                // v25: 侧栏紧凑 (行距 3dp); 底部不变 (4/6dp)
                int vGap = sideMode ? dp(3) : dp(6);
                rlp.topMargin = r == 0 ? (items.isEmpty() ? dp(6)
                        : (sideMode ? dp(2) : dp(4))) : vGap;
                vpContent.addView(row, rlp);
                rowRefs.add(row);
                // v360: 编辑态 "+" 占位落在本行最左的空格 (镜像行不再挪到右端)
                int addIdx = items.size();
                int addRow = editMode ? (addIdx / Math.max(1, cols)) : -1;
                int addCol = -1;
                if (editMode && r == addRow) {
                    // "+" 恒落在该行的第一个格子 (视觉最左列),
                    // 不随 侧栏居右/名称居右 的镜像翻到右端
                    addCol = addIdx % cols;
                }
                View[] rowCells = new View[cols];
                LayoutParams[] rowLps = new LayoutParams[cols];
                for (int cIdx = 0; cIdx < cols; cIdx++) {
                    int slot = cIdx;
                    int posInRow = cIdx;
                    int i = r * cols + slot;
                    // 视觉列: 侧栏居右时 数据第 0 格摆在行最右
                    int vcol = mirrored() ? (cols - 1 - cIdx) : cIdx;
                    // 空表时 "+" 仍落在首行最右列 (居左首行最左列的镜像),
                    // 添上第一条捷径后它才左移一格 —— 与镜像填充顺序一致
                    try {
                        View cell;
                        if (editMode && r == addRow && cIdx == addCol) {
                            cell = makeAddCell(iconPx, nameSp, labelPos, nameColor);
                            addCellView = cell;
                        } else {
                            cell = makeCell(i < items.size() ? items.get(i) : null,
                                    iconPx, nameSp, labelPos, nameColor,
                                    r, posInRow, contentRows, rowItems);
                        }
                        LayoutParams clp = new LayoutParams(0,
                                fixedRowH > 0 ? LayoutParams.MATCH_PARENT
                                        : LayoutParams.WRAP_CONTENT, 1f);
                        // v24: 贴屏幕边缘 —— 边缘不再留显示位;
                        // v25: 侧栏列间距减半 (更紧凑)
                        int hGap = sideMode ? dp(1) : dp(2);
                        clp.leftMargin = vcol == 0 ? 0 : hGap;
                        clp.rightMargin = vcol == cols - 1 ? 0 : hGap;
                        rowCells[vcol] = cell;
                        rowLps[vcol] = clp;
                        built++;
                    } catch (Throwable t) {
                        // v19: 单格构建失败不再跳格留空洞 —— 补字牌兜底格
                        AppRepo.lastItemsError = "cell:" + t;
                        try {
                            View fb = makeFallbackCell(
                                    i < items.size() ? items.get(i) : null,
                                    nameColor);
                            rowCells[vcol] = fb;
                            rowLps[vcol] = new LayoutParams(0,
                                    fixedRowH > 0 ? LayoutParams.MATCH_PARENT
                                            : LayoutParams.WRAP_CONTENT, 1f);
                            built++;
                        } catch (Throwable t2) {
                            // 不崩
                        }
                    }
                }
                // 按视觉列左起顺序装配 (居右时已在上面的下标换算里反序)
                for (int k = 0; k < cols; k++) {
                    if (rowCells[k] != null) {
                        row.addView(rowCells[k], rowLps[k]);
                    }
                }
            }
            // 构建异常兜底: 有项但零格时补诊断提示 (白字固定色)
            if (built == 0 && !items.isEmpty()) {
                String diag;
                try {
                    diag = LangKit.f("页项 {0} 条 · 解析 {1} 条 · 应用 {2} 个 · {3}x{4}",
                            AppRepo.specLineCount(pageIdx), items.size(),
                            AppRepo.apps(getContext()).size(), rows, cols)
                            + (AppRepo.lastItemsError.length() > 0
                            ? " · " + AppRepo.lastItemsError : "");
                } catch (Throwable t) {
                    diag = "";
                }
                TextView hint = Widgets.text(getContext(), diag, 11,
                        0xCCFFFFFF, false);
                hint.setGravity(Gravity.CENTER);
                hint.setPadding(dp(10), dp(10), dp(10), dp(10));
                addView(hint, new LayoutParams(
                        LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
            }
        } catch (Throwable t) {
            // 全量兜底: 无论何处异常, 网格不再静默空白
            AppRepo.lastItemsError = "rebuild:" + t;
            try {
                TextView hint = Widgets.text(getContext(),
                        LangKit.t("未读取到应用 (点 + 添加)"), 11, 0xCCFFFFFF, false);
                hint.setGravity(Gravity.CENTER);
                vpContent.addView(hint, new LayoutParams(
                        LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
            } catch (Throwable t2) {
                // 不崩
            }
        }
        // v138: 图标补载 (反馈 "主页面板应用列表直接空了") —— 切 行列/页
        // 后新格按新坐标重合成, 若这一轮有格只拿到首字牌, 900ms 后静默
        // 重排一次 (最多两次), 图标就绪即回位; 不再停在"只剩名字"的样子
        if (iconMiss) {
            iconMiss = false;
            if (iconRetries < 2) {
                iconRetries++;
                final int pg = pageIdx;
                final int bc = baseColorIn;
                final int wc = wallColorIn;
                postDelayed(new Runnable() {
                    @Override
                    public void run() {
                        // v266: 期间已切页/又重排过 = 回调过期, 直接丢弃
                        if (seq != rebuildSeq || Prefs.curTab() != pg) {
                            return;
                        }
                        // v146: 不再清图标缓存 —— 清完首轮常为空图,
                        // 反而把整片格子推进"首字牌"态
                        try {
                            rebuild(pg, bc, wc);
                        } catch (Throwable t) {
                            // 不崩
                        }
                    }
                }, 900);
            }
        } else {
            iconRetries = 0;
        }
        // v143: 空表静默重排 (最多两次) —— 缓存未就绪时的空页会自己长回来
        if (lastListEmpty && emptyHits < 2) {
            emptyHits++;
            final int pg = pageIdx;
            final int bc = baseColorIn;
            final int wc = wallColorIn;
            postDelayed(new Runnable() {
                @Override
                public void run() {
                    // v266: 回调过期 (已切回有项的页) 时不再重排 —— 旧版在这里
                    // 把空页重建成空白, 表现为 "切到空页再切回来, 列表变空"
                    if (seq != rebuildSeq || Prefs.curTab() != pg) {
                        return;
                    }
                    try {
                        rebuild(pg, bc, wc);
                    } catch (Throwable t) {
                        // 不崩
                    }
                }
            }, 450);
        } else if (!lastListEmpty) {
            emptyHits = 0;
        }
        // v19 终检: 网格空则补白字诊断 (任何机型不再出现整块空白列表)
        if (vpContent.getChildCount() == 0) {
            try {
                TextView hint = Widgets.text(getContext(),
                        LangKit.t("列表为空") + (AppRepo.lastItemsError.length() > 0
                                ? " · " + AppRepo.lastItemsError : ""), 11,
                        0xCCFFFFFF, false);
                hint.setGravity(Gravity.CENTER);
                vpContent.addView(hint, new LayoutParams(
                        LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
            } catch (Throwable t2) {
                // 不崩
            }
        }
        // v147: 撤 v144 的"末行之下均分铺满" —— 均分把行拉得很散,
        // 启动后面板实际只看得到两行 (反馈 "初次启动面板后变为两行")
        // v42: 同页重排后恢复滚动位置 (布局完成后夹紧到可达范围); 切页 = 回顶
        // v360: 编辑态下翻页也统一滚到末行 —— 每切一页都露出该页底部的
        // "+" 占位 (原先只有刚进编辑态那一次滚, 翻页后又回到顶部)
        if (editMode && !samePage) {
            tailScrollArmed = true;
        }
        lastRebuildPage = pageIdx;
        lastRebuildRows = rows;
        lastRebuildCols = cols;
        // v72: 切页恒显式落位 —— 无记忆的新页也要回到顶部 (ScrollView
        // 不会因内容重建自动归零); 同页重排仅在原有位置时恢复
        if (tailScrollArmed || restoreScrollY >= 0 || !samePage || keepY > 0) {
            final boolean tail = tailScrollArmed;
            final int ky = keepY;
            final int rs = restoreScrollY;
            final int topIdx = rs >= 0 ? preEditTopIndex : -1;
            // v360: 落位标记不在这里清 —— 关设定面板会连着触发多次重建
            // (setEditMode -> refreshModel), 先清会让后一次重建用 "当前
            // 位置 (= 末行)" 覆盖还原, 表现就是 "退出后没回原位"。
            // 改为真正滚完再清, 多次重建共用同一目标。
            final int[] tries = {0};
            vpScroll.post(new Runnable() {
                @Override
                public void run() {
                    try {
                        int max = Math.max(0, vpContent.getHeight()
                                - vpScroll.getHeight());
                        // v360: 首帧常常还没量出行高 (max=0) -> 重试几次,
                        // 否则 "进编辑态滚到末行" 实际等于没滚
                        if (max <= 0 && tries[0] < 5) {
                            tries[0]++;
                            vpScroll.postDelayed(this, 24);
                            return;
                        }
                        // 进编辑态 = 直接落到末行 (静默, 露出 "+");
                        // 退出编辑态 = 回到进入前的位置
                        int ty;
                        if (tail) {
                            ty = max;
                        } else if (rs >= 0) {
                            ty = rs;
                            // v407: 优先"同一项所在行回到视口顶" —— 版面列数
                            // 或行高在进出编辑态之间变了也能对上行
                            if (topIdx >= 0) {
                                int cc = Math.max(1, lastRebuildCols);
                                int rr = topIdx / cc;
                                if (rr < rowRefs.size()) {
                                    int t2 = rowRefs.get(rr).getTop();
                                    if (t2 > 0) {
                                        ty = t2;
                                    }
                                }
                            }
                        } else {
                            ty = ky;
                        }
                        vpScroll.scrollTo(0, Math.max(0, Math.min(max, ty)));
                        if (tail && tailScrollArmed) {
                            tailScrollArmed = false;
                        }
                        if (rs >= 0 && restoreScrollY == rs) {
                            restoreScrollY = -1;
                            preEditTopIndex = -1;
                        }
                    } catch (Throwable t) {
                        // 不崩
                    }
                }
            });
        }
    }


    /**
     * 单行实建高 (v21: 与 makeCell 同一模型 —— 图标 + 名牌实测行高 +
     * 格内边距 + 行间距; 名称居下 = 图标上名牌下, 居左/右 = 横排等高)。
     * 面板高度按此量定, 末行名牌不再被面板下缘裁掉。
     */
    public static int rowHeightPx(Context c) {
        // v32: 行高恒定 —— 不随 图标 滑杆缩放 (旧版整体放大/缩小);
        // 行高 = 满幅图标基准 (66dp) + 名牌实测高, 图标只在固定单元格内
        // 居中缩放, 行列排版面积恒均分 (4x2 = 8 个等大区域)
        int iconPx = dp2(c, 72);
        int nameSp = Math.round((9 + (20 - 9) * Prefs.ratioName() / 100f));
        int namePx = Math.round(nameSp * c.getResources().getDisplayMetrics().scaledDensity);
        int labelPos = 0;
        try {
            labelPos = effLabelPos();
        } catch (Throwable t) {
            labelPos = 0;
        }
        // 名牌实测高: 文字行高 (约 1.32x 字号, 含字体上下留白) + 上下内边距 5dp
        int plateH = Math.round(namePx * 1.32f) + dp2(c, 5);
        int cellH = labelPos == 0 ? iconPx + plateH : iconPx;
        // 格 padding 上下各 2dp + 行间距 6dp
        return cellH + dp2(c, 4) + dp2(c, 6);
    }

    /** v88: 横屏转置名称位覆盖 (-1 = 跟随 设置; 横屏底位侧栏排版按
     *  设备旋转方向定: 逆时针转=名称居左(竖排), 顺时针转=名称居右;
     *  由 PanelRoot.dock 每次停靠时重设) */
    public static int rotLabelSide = -1;

    private static int effLabelPos() {
        return rotLabelSide >= 0 ? rotLabelSide : Prefs.labelPos();
    }

    public void setRotLabelSide(int s) {
        rotLabelSide = s;
        invalidate();
    }

    /** 网格内容高 (行数 x 实建行高 + 首行余量) */
    public static int contentHeight(Context c, int rows) {
        return Math.max(1, rows) * rowHeightPx(c) + dp2(c, 4);
    }

    /** v77 三轮: 当前朝向下 网格视口可容纳的整行数 —— 与 PanelRoot.dock()
     *  侧栏分支的 availRows74 同口径 ((可用高 - 60dp) / 行高); 行列属数字
     *  与引擎预览图用同一钳制, 横屏短边放不下配置行数时与主屏列表所见
     *  一致 (可用高 <= 0 = 拿不到宿主, 不钳制) */
    public static int availViewportRows(Context c, int rootAvailPx) {
        try {
            if (rootAvailPx <= 0) {
                return Integer.MAX_VALUE;
            }
            return Math.max(1, (rootAvailPx - dp2(c, 60)) / rowHeightPx(c));
        } catch (Throwable t) {
            return Integer.MAX_VALUE;
        }
    }

    private static int dp2(Context c, float v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }

    // ============ 视口内滚动 (v27: 交由标准 ScrollView 承载) ============
    // 旧版自绘位移滚动 (行子项 translationY + 自管拦截/手势/惯性) 经
    // v25/v26 两轮真机调优仍报 "添加应用后无法滚动"; v27 行容器改为
    // ScrollView 内的 WRAP_CONTENT 直排 —— 平台最成熟的滚动件, 惯性/
    // 贴边/触摸分发全部内建, 视口外的溢出行恒可滚动到达。



    /** 滚回顶部 (切页/重排) */
    public void scrollToTop() {
        try {
            vpScroll.scrollTo(0, 0);
        } catch (Throwable t) {
            // 不崩
        }
    }

    /** 滚到底部 (添加项后露出新行; 布局完成后一帧执行) */
    public void scrollToBottom() {
        post(new Runnable() {
            @Override
            public void run() {
                try {
                    vpScroll.scrollTo(0, Math.max(0,
                            vpContent.getHeight() - vpScroll.getHeight()));
                } catch (Throwable t) {
                    // 不崩
                }
            }
        });
    }


    private View makeCell(final AppRepo.Item it, int iconPx, int nameSp,
                          int labelPos, int nameColor,
                          int jr, int jc, int jrows, int jcols) {
        LinearLayout cell = new LinearLayout(getContext());
        cell.setOrientation(LinearLayout.HORIZONTAL);
        cell.setGravity(Gravity.CENTER);
        // 行容器在"侧栏居右"时按 RTL 镜像, 但单元格内部 (名牌在左/右)
        // 必须按设定面板的方位走, 不能被镜像
        try {
            cell.setLayoutDirection(android.view.View.LAYOUT_DIRECTION_LTR);
        } catch (Throwable tDir) {
            // 不崩
        }
        if (it == null) {
            // 空槽: v20 不再显示 "+" 占位 (设定面板下空列表不显 +), 留白即可
            cell.setPadding(0, dp(2), 0, dp(2));
            return cell;
        }
        // v29: 侧栏名称居左/右 —— 图标按格宽自适应 (面板已按需要展宽,
        // 仍不够时缩图标保证 [名牌+图标] 不溢出, 行水平拉伸填满)
        // v61: 侧栏图标 恒按格宽均匀缩放 (恢复 v41 口径) —— v55 的
        // narrowSide 跳过缩放后回退底栏分支 (名牌 24dp + 满幅图标),
        // 多列窄格下 内容溢出单元格 被裁成窄条 (真机 "侧栏 4 列图标
        // 挤压成竖条"); 现恒缩放: 名称居左/右 = 格宽-26dp, 名称居下 =
        // 格宽-8dp, 图标均匀缩小不再裁切; 仅 格宽 < 48dp 极窄时才隐藏
        // 竖排名牌 (v55 意图保留, 此时图标独占居中)
        int ivSz = iconPx;
        // v147: 侧栏不再有"极窄格隐藏竖排名牌"的分支 —— 旧分支 (格宽
        // < 48dp) 会只剩图标、名牌整个消失, 看起来就是"名称居左/右
        // 列表空了"; 现恒留 24dp 名牌, 图标按剩余宽让位缩小
        boolean narrowSide = false;
        int cwNow = sideCellWNow();
        int plateW = dp(24);
        if (sideMode && cwNow > 0) {
            ivSz = (labelPos == 1 || labelPos == 2)
                    ? Math.max(dp(16), Math.min(iconPx, cwNow - dp(26)))
                    : Math.max(dp(18), Math.min(iconPx, cwNow - dp(8)));
        }
        // v40: 名牌恒单行 (网站描述移至编辑态选项窗口), 图标不再为描述行收缩
        LinearLayout iconCol = new LinearLayout(getContext());
        iconCol.setOrientation(LinearLayout.VERTICAL);
        iconCol.setGravity(Gravity.CENTER);
        ImageView iv = new ImageView(getContext());
        Drawable cellIcon = null;
        try {
            // v24: 传入格坐标 (行列排版), 拼图块按邻位自适应咬合
            cellIcon = AppRepo.iconFor(getContext(), it, Prefs.iconStyle(),
                    jr, jc, jrows, jcols);
        } catch (Throwable t) {
            cellIcon = null;
        }
        if (cellIcon == null) {
            // v146: 先退回系统原图 (无蒙形), 再退首字牌 —— 形状链异常时
            // 格子里仍是真图标 (反馈 "名称居左/居右 列表像空的")
            try {
                cellIcon = AppRepo.rawAppIcon(getContext(), it);
            } catch (Throwable tRaw) {
                cellIcon = null;
            }
        }
        if (cellIcon == null) {
            try {
                // v80: 首字牌兜底同样贯通拼图坐标 (与网格行列咬合)
                cellIcon = AppRepo.letterDrawable(getContext(), it.label,
                        jr, jc, jrows, jcols);
            } catch (Throwable t2) {
                cellIcon = null;
            }
            // v138: 记一笔 —— 本轮是首字牌兜底, 图标可能只是尚未合成
            iconMiss = true;
        }
        iv.setImageDrawable(cellIcon);
        // v60: 显示层整体缩放撤销 (v43 引入) —— 恢复 v41 合成体内只缩
        // 前景 (AppRepo.foregroundDrawable / shortcutComposite): 调
        // 比例属·前景 只缩前景图形, 图标底板恒满幅不跟随缩放 (修
        // "调前景会连带图标变大小"); 无前景的基础应用/首字牌不经合成,
        // 前景调节对其本就不起作用 (v47 语义保持)。
        iconCol.addView(iv, new LinearLayout.LayoutParams(ivSz, ivSz));
        // v25: 空名 (显式空文本) = 只显图标不显名牌
        boolean noLabel = it.label == null || it.label.length() == 0;
        if (labelPos == 0 && !noLabel) {
            // 名称居下: 图标 + 横向名牌在下 (底部/侧栏一致)
            iconCol.addView(namePlateH(it, nameSp, iconPx),
                    new LinearLayout.LayoutParams(
                            LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT));
            cell.addView(iconCol, new LinearLayout.LayoutParams(
                    LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT));
            ((LinearLayout.LayoutParams) iconCol.getLayoutParams()).gravity = Gravity.CENTER;
        } else if (labelPos == 1 && sideMode && !noLabel && !narrowSide) {
            // v68: 侧栏名称回退竖排名牌 (v67 曾改横排单行); 竖排保留,
            // v70 名称整串垂直居中 (v68 首字顶对齐按反馈回退, 两字名
            // 如 地图/漫途 应回到 v66 居中版落点);
            // 渲染逻辑在 Kotlin 实现 (VerticalLabel.kt, 迁移第一批叶子类)
            // v98: 横屏改单行水平名牌 (竖屏仍竖排)
            View plate = namePlate(it, nameSp, ivSz);
            cell.addView(plate, horizLabel
                    ? new LinearLayout.LayoutParams(
                            LayoutParams.WRAP_CONTENT, ivSz)
                    : new LinearLayout.LayoutParams(plateW, ivSz));
            cell.addView(iconCol, new LinearLayout.LayoutParams(
                    ivSz, ivSz));
        } else if (labelPos == 2 && sideMode && !noLabel && !narrowSide) {
            // 侧栏展开列表 · 名称居右 (v23): 图标 + 名牌 (v98 横屏水平)
            cell.addView(iconCol, new LinearLayout.LayoutParams(
                    ivSz, ivSz));
            View plate = namePlate(it, nameSp, ivSz);
            cell.addView(plate, horizLabel
                    ? new LinearLayout.LayoutParams(
                            LayoutParams.WRAP_CONTENT, ivSz)
                    : new LinearLayout.LayoutParams(plateW, ivSz));
        } else if (labelPos == 1 && !noLabel && !(sideMode && narrowSide)) {
            // 名称居左 (底部): 窄名牌在左 + 图标在右
            // v61: 侧栏极窄格 (narrowSide) 不走此分支 —— 名牌已隐, 只显图标
            // v98: 横屏名牌水平单行 (宽自适应, 不再固定 24dp 竖排)
            View plate = namePlate(it, nameSp, iconPx);
            LinearLayout.LayoutParams plp = horizLabel
                    ? new LinearLayout.LayoutParams(
                            LayoutParams.WRAP_CONTENT, iconPx)
                    : new LinearLayout.LayoutParams(plateW, iconPx);
            // v95: 底部模式名称与图标间距调小 (6dp -> 2dp)
            plp.rightMargin = dp(2);
            cell.addView(plate, plp);
            cell.addView(iconCol, new LinearLayout.LayoutParams(
                    LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT));
        } else if (labelPos == 2 && !noLabel && !(sideMode && narrowSide)) {
            // 名称居右 (底部): 图标在左 + 名牌在右 (v98 横屏水平)
            cell.addView(iconCol, new LinearLayout.LayoutParams(
                    LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT));
            LinearLayout.LayoutParams iclp =
                    (LinearLayout.LayoutParams) iconCol.getLayoutParams();
            // v95: 底部模式名称与图标间距调小 (6dp -> 2dp)
            iclp.rightMargin = dp(2);
            View plate = namePlate(it, nameSp, iconPx);
            cell.addView(plate, horizLabel
                    ? new LinearLayout.LayoutParams(
                            LayoutParams.WRAP_CONTENT, iconPx)
                    : new LinearLayout.LayoutParams(plateW, iconPx));
        } else {
            // 空名或无名牌方位: 仅图标居中
            cell.addView(iconCol, new LinearLayout.LayoutParams(
                    LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT));
        }
        cell.setPadding(0, dp(2), 0, dp(2));
        cell.setTag(it.flat());
        cell.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                // v360: 文件夹恒为 "打开夹子" (编辑态也开, 夹内管理在夹内做)
                if (it.kind == AppRepo.KIND_FOLDER) {
                    showFolder(it, page);
                    return;
                }
                // 编辑态单击 = 选项弹窗; 平时单击 = 打开
                if (editMode) {
                    showMenu(it);
                } else {
                    launch(it, false);
                }
            }
        });
        cell.setOnLongClickListener(new OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                // 编辑态长按 = 拖动 (排序/跨页); 平时长按 = 小窗打开
                if (editMode) {
                    startDrag(it, v);
                } else {
                    // 仅图标 (前景) 晃动, 名牌/格子不动; 晃动后打开小窗
                    shakeThenLaunch(it, iv);
                }
                return true;
            }
        });
        return cell;
    }

    /** 长按小窗: 仅图标 (前景) 左右晃动, 名牌/格子静止; 晃动后打开小窗 */
    private void shakeThenLaunch(final AppRepo.Item it, final View icon) {
        // v360: 文件夹长按 = 打开夹子 (不晃动、不进小窗)
        if (it != null && it.kind == AppRepo.KIND_FOLDER) {
            showFolder(it, page);
            return;
        }
        try {
            if (icon != null && icon.getWidth() > 0) {
                icon.setPivotX(icon.getWidth() / 2f);
                icon.setPivotY(icon.getHeight() / 2f);
                ValueAnimator a = ValueAnimator.ofFloat(0f, 9f, -7f, 5f, -3f, 0f);
                a.setDuration(260);
                a.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
                    @Override
                    public void onAnimationUpdate(ValueAnimator an) {
                        icon.setRotation((Float) an.getAnimatedValue());
                    }
                });
                a.start();
                postDelayed(new Runnable() {
                    @Override
                    public void run() {
                        launch(it, true);
                    }
                }, 200);
                return;
            }
        } catch (Throwable t) {
            // 不崩
        }
        launch(it, true);
    }

    /** 该项的 小窗启动意图 (与 launch 各分支同源)。
     *  v113: 快捷方式项不再整体豁免 —— 解析 清单快捷方式意图
     *  (ShortRef.launch, Hermit 轻应用等), 无则回落 宿主应用 启动意图。
     *  v114: 取消分屏后不再供 分屏链 使用, 仍供 快捷方式项 小窗链。 */
    private Intent freeformIntentOf(AppRepo.Item it) {
        if (it == null) {
            return null;
        }
        try {
            if (it.kind == AppRepo.KIND_WEB) {
                Intent i = new Intent(Intent.ACTION_VIEW,
                        Uri.parse(AppRepo.webLaunchUrlOf(it)));
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                return i;
            }
            if (it.kind == AppRepo.KIND_SHORTCUT) {
                Intent i = null;
                AppRepo.ShortRef r = AppRepo.findRef(it.pkg, it.shortId);
                if (r != null && r.launch != null) {
                    i = new Intent(r.launch);
                }
                if (i == null) {
                    i = getContext().getPackageManager()
                            .getLaunchIntentForPackage(it.pkg);
                }
                if (i != null) {
                    i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                }
                return i;
            }
            if (it.kind == AppRepo.KIND_INTENT) {
                if (it.launch == null) {
                    return null;
                }
                Intent i = new Intent(it.launch);
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                return i;
            }
            // 应用项: 现取启动意图 (与 Freeform.open(pkg) 同源)
            Intent i = it.launch != null ? new Intent(it.launch)
                    : getContext().getPackageManager()
                            .getLaunchIntentForPackage(it.pkg);
            if (i != null) {
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            }
            return i;
        } catch (Throwable t) {
            return null;
        }
    }

    /** 启动: 小窗 = freeform; v20: 长按小窗不再退出面板 (任意方位模式);
     *  v59: 小窗优先 —— 启动后面板不再抢回前台 (v36 拉回断言已撤销),
     *  屏幕级左/右划手势的作用域恒落在小窗。
     *  v114: 取消分屏模式 (v112/v113 的 已有小窗再长按 = 两窗分屏 链
     *  撤除) —— 长按恒开标准小窗 (62%宽 x 66%高, v101 口径)。
     *  v129: 按反馈 "在面板打开其他小窗后只退出面板，不退出全屏应用" ——
     *  小窗启动后面板收起 (与全屏打开同口径); 面板任务移除后 小窗任务
     *  浮于原全屏应用之上, 后者保持不退 (v121 "除小窗外全部窗口退出"
     *  的根因在 v117 补发链, v127 已撤, 本版不再以 面板驻留 换稳定)。
     *  v130: 按反馈 "不要模仿search evo, search evo 在全屏应用打开小窗
     *  同样会使全屏应用重新加载，并使全屏应用缩放" —— 小窗启动后面板
     *  退到后台而不销毁 (hideBehind/moveTaskToBack): finishQuietly 在
     *  小窗落定的同一事务里移除面板任务, 桌面式 ROM 会因任务移除触发
     *  重排, 背后全屏应用被 重载/缩放; 退后台 = 与 ROM 小窗切换压面板
     *  后台同路径, 全屏应用不动。 */
    private void launch(AppRepo.Item it, boolean freeform) {
        // v140: 记一笔浏览记录 (书签页 最近打开 由此而来; 面板外启动不入)
        try {
            AppRepo.recordLaunch(getContext(), it == null ? null : it.key);
        } catch (Throwable tH) {
            // 记不上不影响启动
        }
        try {
            PanelActivity act = (PanelActivity) getContext();
            if (freeform && act != null) {
                try {
                    act.noteFreeformLaunch();
                } catch (Throwable tN) {
                    // 不崩
                }
            }
            if (it.kind == AppRepo.KIND_WEB) {
                // v235: 自绘浮窗整体退役 —— 网址项 小窗 = 系统自由窗, 与
                // 全屏同一目标 (Hermit 轻应用/默认浏览器)
                if (freeform && Freeform.openUrl(getContext(),
                        AppRepo.webLaunchUrlOf(it))) {
                    closePanel(act, true);
                    return;
                }
                // v62: 启动前剥追踪参数/尾斜杠 (存量项即时清洗)
                Intent i = new Intent(Intent.ACTION_VIEW,
                        Uri.parse(AppRepo.webLaunchUrlOf(it)));
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                getContext().startActivity(i);
                closePanel(act, false);
                return;
            }
            if (it.kind == AppRepo.KIND_SHORTCUT) {
                // v113: 小窗请求时改走 意图链 (携带窗口选项) —— 快捷
                // 方式项先解析 清单/宿主意图, 拿到即 Freeform.openIntent;
                // 解析不到或失败 回落 startShortcut (全屏, 恒有响应)
                // v229: 捷径项 (Hermit 轻应用等) 小窗 = 真实应用进系统小窗
                // (Freeform 链) —— 自绘 WebView 只会打开 原始网页, 丢掉
                // 轻应用自己的 UA/Cookie/脚本注入, 观感是"另一个浏览器"
                // v360: 小窗先走 startShortcut (带窗口选项) —— Hermit 轻应用
                // 这类捷径的启动意图只存在于 捷径 上, 先按包名取启动意图会
                // 退化成打开该应用的本地界面 (反馈 "酷安轻应用小窗开成
                // 本地应用"); startShortcut 沿用系统那份意图, 内容才是轻应用
                if (freeform && (Freeform.openShortcut(getContext(), it.pkg,
                        it.shortId)
                        || Freeform.openItem(getContext(), it))) {
                    closePanel(act, true);
                    return;
                }
                if (!AppRepo.startShortcut(getContext(), it.pkg, it.shortId)) {
                    Toast.makeText(getContext(), LangKit.t("无法打开该捷径"),
                            Toast.LENGTH_SHORT).show();
                }
                closePanel(act, false);
                return;
            }
            if (it.kind == AppRepo.KIND_INTENT) {
                // 带 http(s) 的分享意图: 交系统解析目标
                if (freeform && it.launch != null
                        && it.launch.getData() != null
                        && Freeform.openUrl(getContext(),
                                it.launch.getData().toString())) {
                    closePanel(act, true);
                    return;
                }
                // 其余原生意图: 真实应用进系统小窗
                if (freeform && Freeform.openItem(getContext(), it)) {
                    closePanel(act, true);
                    return;
                }
                if (it.launch != null) {
                    Intent i = new Intent(it.launch);
                    i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    getContext().startActivity(i);
                }
                closePanel(act, false);
                return;
            }
            if (freeform) {
                // v229: 应用项 小窗 = 真实界面进系统小窗; 失败方回落全屏
                if (Freeform.openItem(getContext(), it)) {
                    closePanel(act, true);
                    return;
                }
                it.launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                getContext().startActivity(it.launch);
                closePanel(act, false);
            } else {
                it.launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                getContext().startActivity(it.launch);
                closePanel(act, false);
            }
        } catch (Throwable t) {
            Toast.makeText(getContext(), LangKit.t("打开失败"), Toast.LENGTH_SHORT).show();
        }
    }

    /** v129: 启动后收面板; v130: 小窗 = 面板退到后台而不销毁
     *  (hideBehind) —— finishQuietly 在小窗落定的同一事务里移除面板
     *  任务, 桌面式 ROM 因任务移除触发重排, 背后全屏应用被 重载/缩放
     *  (反馈 "search evo 在全屏应用打开小窗同样会使全屏应用重新加载，
     *  并使全屏应用缩放"); 全屏打开仍 finish (面板让位, 标准口径) */
    private void closePanel(PanelActivity act, boolean freeform) {
        if (act == null) {
            return;
        }
        try {
            if (freeform) {
                // v137: 小窗路径也转悬浮 (竖屏侧栏), 其余模式退后台
                act.floatAfterSmallWindow();
            } else {
                // v136: 竖屏侧栏启动 = 面板转悬浮态 (贴边胶囊);
                // 底部模式 / 横屏 仍 finish (原口径, 见 floatAwayFromLaunch)
                act.floatAwayFromLaunch();
            }
        } catch (Throwable t) {
            // 不崩
        }
    }

    /** 单格构建失败的字牌兜底格 (与 letterDrawable 同风格), 保证不出现空洞 */
    private View makeFallbackCell(AppRepo.Item it, int nameColor) {
        LinearLayout cell = new LinearLayout(getContext());
        cell.setOrientation(LinearLayout.VERTICAL);
        cell.setGravity(Gravity.CENTER);
        char ch = (it == null || it.label == null || it.label.length() == 0)
                ? '+' : it.label.charAt(0);
        TextView tv = Widgets.text(getContext(), String.valueOf(ch), 16,
                (nameColor & 0x00FFFFFF) | 0xCC000000, false);
        tv.setGravity(Gravity.CENTER);
        GradientDrawable g = new GradientDrawable();
        g.setColor((nameColor & 0x00FFFFFF) | 0x1E000000);
        g.setCornerRadius(dp(9));
        tv.setBackground(g);
        cell.addView(tv, new LinearLayout.LayoutParams(dp(40), dp(40)));
        return cell;
    }

    /** 横向名牌方块 (名称在下): 壁纸取色圆角块 + 居中名, 宽度贴合图标;
     *  v25 恢复省略号: 超长名保留开头 + "…";
     *  v40: 名牌恢复单行 —— 网站描述改显在编辑态选项窗口顶部 */
    private View namePlateH(AppRepo.Item it, int nameSp, int iconPx) {
        TextView tv = new TextView(getContext());
        tv.setText(it.label);
        tv.setTextSize(nameSp);
        tv.setTextColor(Palette.labelOnBase(wallColor | 0xFF000000));
        // v34: 名牌直接用全局字体 (含自设) —— 应用列表不漏渲染字体
        tv.setTypeface(FontKit.current(getContext()));
        tv.setGravity(Gravity.CENTER);
        tv.setSingleLine(true);
        tv.setPadding(dp(4), dp(2), dp(4), dp(3));
        GradientDrawable g = new GradientDrawable();
        g.setColor(wallColor | 0xFF000000);
        g.setCornerRadius(dp(6));
        tv.setBackground(g);
        tv.setMaxWidth(iconPx + dp(10));
        tv.setMinWidth(Math.max(dp(28), Math.min(iconPx, dp(40))));
        return tv;
    }

    /**
     * 名牌方块 (名称在左/右, v22 重做): 圆角方块 = 壁纸取色;
     * 竖屏: 文字直立自上而下逐字堆叠 (v68); v98: 横屏单行水平;
     * v25 恢复省略号: 超长中段截断后末尾补 "…"。
     */
    private View namePlate(AppRepo.Item it, int nameSp, int iconPx) {
        FrameLayout plate = new FrameLayout(getContext());
        GradientDrawable g = new GradientDrawable();
        g.setColor(wallColor | 0xFF000000);
        g.setCornerRadius(dp(7));
        plate.setBackground(g);
        float sizePx = nameSp * getContext().getResources()
                .getDisplayMetrics().scaledDensity;
        // v98: 横屏 (horizLabel) 单行水平名牌, 超长省略 (宽上限 72dp);
        // 竖屏保持竖排 VerticalLabel (v68 语义)
        if (horizLabel) {
            TextView tv = new TextView(getContext());
            tv.setText(it.label);
            tv.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, nameSp);
            tv.setTextColor(Palette.labelOnBase(wallColor | 0xFF000000));
            tv.setTypeface(FontKit.current(getContext()));
            tv.setGravity(Gravity.CENTER_VERTICAL);
            tv.setSingleLine(true);
            tv.setEllipsize(android.text.TextUtils.TruncateAt.END);
            tv.setPadding(dp(6), 0, dp(6), 0);
            tv.setMaxWidth(dp(72));
            plate.addView(tv, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.MATCH_PARENT));
            return plate;
        }
        // v148: 竖排名牌按可用高自适应字号 —— 名牌高 = 图标边长, 侧栏窄格
        // 下 iconPx 偏小, 固定字号只能塞进一个字 (反馈 "名称居左/右
        // 只剩一个字母, 像列表空了"); 现按字数把字号压到整串能排下
        String clean = AppRepo.cleanLabel(it.label);
        int nChar = Math.max(1, clean.codePointCount(0, clean.length()));
        // v171: 字号不再按字数自适应压缩 —— 反馈 "基础应用名称比例大小跟
        // 快捷方式不同步 (基础应用偏小)": v148 的 fit 会让长名的应用被压
        // 得比短名的快捷方式小; 现统一用 比例属·名称 算出的 sizePx,
        // 与快捷方式同口径 (放不下时由名牌自身裁切, 不再缩字)
        float szUse = sizePx;
        if (szUse < 1f) {
            szUse = 1f;
        }
        VerticalLabel vl = new VerticalLabel(getContext(), clean, szUse,
                Palette.labelOnBase(wallColor | 0xFF000000));
        plate.addView(vl, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        return plate;
    }

    // v68: 竖排文字标签 VerticalLabel 已迁移为 Kotlin (java/com/xianchuang/
    // VerticalLabel.kt) —— Kotlin 迁移第一批叶子类; 渲染行为见该文件

    private void openAddPanel() {
        try {
            ((PanelActivity) getContext()).openAddPanel(page);
        } catch (Throwable t) {
            // 不崩
        }
    }

    // ================= 编辑态菜单 (点击弹出) =================

    // ================= v360: 文件夹窗口 =================

    private TextView folderTitle(final AppRepo.Item folder) {
        TextView tv = new TextView(getContext());
        tv.setText(folder.label == null ? LangKit.t("容器") : folder.label);
        tv.setTextSize(16);
        tv.setSingleLine(true);
        tv.setPadding(dp(18), dp(12), dp(18), dp(8));
        try {
            tv.setTextColor(Palette.isSystemDark(getContext())
                    ? 0xFFF2F5F9 : 0xFF16191D);
        } catch (Throwable t) {
            tv.setTextColor(0xFF16191D);
        }
        tv.setTypeface(FontKit.current(getContext()),
                android.graphics.Typeface.BOLD);
        return tv;
    }

    /** v360: 加号格 —— 图标边长/名称方位/比例与捷径格同口径;
     *  "+" 占位 (添加) 与 容器内的「收进容器」共用这一套 */
    private View plusCell(String label, int iconPx, int nameSp, int labelPos,
                          final int nameColor) {
        final Context tc = getContext();
        final AppRepo.Item fake = new AppRepo.Item(AppRepo.KIND_INTENT,
                "add:cell", null, null, label, null, null, null);
        final LinearLayout cell = new LinearLayout(tc);
        cell.setOrientation(LinearLayout.HORIZONTAL);
        cell.setGravity(Gravity.CENTER);
        try {
            cell.setLayoutDirection(android.view.View.LAYOUT_DIRECTION_LTR);
        } catch (Throwable tDir) {
            // 不崩
        }
        cell.setPadding(0, dp(2), 0, dp(2));
        // 图标边长: 与 makeCell 同一条换算 (侧栏按格宽让位)
        int ivSz = iconPx;
        int cwPlus = sideCellWNow();
        int plateW = dp(24);
        if (sideMode && cwPlus > 0) {
            ivSz = (labelPos == 1 || labelPos == 2)
                    ? Math.max(dp(16), Math.min(iconPx, cwPlus - dp(26)))
                    : Math.max(dp(18), Math.min(iconPx, cwPlus - dp(8)));
        }
        LinearLayout iconCol = new LinearLayout(tc);
        iconCol.setOrientation(LinearLayout.VERTICAL);
        iconCol.setGravity(Gravity.CENTER);
        // v360: 底板回退到有轮廓的版本 (半透明白底 + 墨色描边)
        TextView plus = Widgets.text(tc, "+",
                Math.max(11f, ivSz * 0.46f
                        / tc.getResources().getDisplayMetrics().scaledDensity),
                nameColor, false);
        plus.setGravity(Gravity.CENTER);
        plus.setIncludeFontPadding(false);
        GradientDrawable g = new GradientDrawable();
        g.setColor(0x26FFFFFF);
        g.setCornerRadius(ivSz * 0.26f);
        g.setStroke(Math.max(1, dp(1)),
                (nameColor & 0x00FFFFFF) | 0x66000000);
        plus.setBackground(g);
        iconCol.addView(plus, new LinearLayout.LayoutParams(ivSz, ivSz));
        if (labelPos == 0) {
            iconCol.addView(namePlateH(fake, nameSp, iconPx),
                    new LinearLayout.LayoutParams(
                            LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT));
            cell.addView(iconCol, new LinearLayout.LayoutParams(
                    LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT));
            ((LinearLayout.LayoutParams) iconCol.getLayoutParams()).gravity =
                    Gravity.CENTER;
        } else if (labelPos == 1 && sideMode) {
            View plate = namePlate(fake, nameSp, ivSz);
            cell.addView(plate, horizLabel
                    ? new LinearLayout.LayoutParams(
                            LayoutParams.WRAP_CONTENT, ivSz)
                    : new LinearLayout.LayoutParams(plateW, ivSz));
            cell.addView(iconCol, new LinearLayout.LayoutParams(ivSz, ivSz));
        } else if (labelPos == 2 && sideMode) {
            cell.addView(iconCol, new LinearLayout.LayoutParams(ivSz, ivSz));
            View plate = namePlate(fake, nameSp, ivSz);
            cell.addView(plate, horizLabel
                    ? new LinearLayout.LayoutParams(
                            LayoutParams.WRAP_CONTENT, ivSz)
                    : new LinearLayout.LayoutParams(plateW, ivSz));
        } else if (labelPos == 1) {
            View plate = namePlate(fake, nameSp, iconPx);
            LinearLayout.LayoutParams plp = horizLabel
                    ? new LinearLayout.LayoutParams(
                            LayoutParams.WRAP_CONTENT, iconPx)
                    : new LinearLayout.LayoutParams(plateW, iconPx);
            plp.rightMargin = dp(2);
            cell.addView(plate, plp);
            cell.addView(iconCol, new LinearLayout.LayoutParams(
                    LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT));
        } else if (labelPos == 2) {
            cell.addView(iconCol, new LinearLayout.LayoutParams(
                    LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT));
            LinearLayout.LayoutParams iclp =
                    (LinearLayout.LayoutParams) iconCol.getLayoutParams();
            iclp.rightMargin = dp(2);
            View plate = namePlate(fake, nameSp, iconPx);
            cell.addView(plate, horizLabel
                    ? new LinearLayout.LayoutParams(
                            LayoutParams.WRAP_CONTENT, iconPx)
                    : new LinearLayout.LayoutParams(plateW, iconPx));
        } else {
            cell.addView(iconCol, new LinearLayout.LayoutParams(
                    LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT));
        }
        cell.setPadding(0, dp(2), 0, dp(2));
        return cell;
    }

    /** v360: 编辑态列表末尾的 "+" 占位 —— 点它选 添加捷径 / 添加容器 */
    private int colsForAdd() {
        try {
            return Math.max(1, lastCols);
        } catch (Throwable t) {
            return 1;
        }
    }

    private View makeAddCell(int iconPx, int nameSp, int labelPos,
                             final int nameColor) {
        final AppRepo.Item fake = new AppRepo.Item(AppRepo.KIND_INTENT,
                "add:cell", null, null, LangKit.t("添加"), null, null, null);
        // 用普通格构建器画 "+": 与相邻格同一套 [名牌][图标] 布局与尺寸
        // (此前另建一套格内布局, 空页时加号明显比有项时大且偏)
        View cell = plusCell(LangKit.t("添加"), iconPx, nameSp, labelPos,
                nameColor);
        cell.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                showAddCellMenu();
            }
        });
        return cell;
    }

    /** "+" 占位的选项窗: 添加捷径 / 添加容器 */
    private void showAddCellMenu() {
        final Context tc = getContext();
        final String[] items = new String[]{
                LangKit.t("添加捷径"), LangKit.t("添加容器")};
        android.app.AlertDialog ad = new android.app.AlertDialog.Builder(tc,
                android.R.style.Theme_DeviceDefault_Dialog_NoActionBar)
                .setTitle(LangKit.t("添加"))
                .setAdapter(Palette.dialogListAdapter(tc, items),
                        new DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(DialogInterface d, int w) {
                                try {
                                    d.dismiss();
                                } catch (Throwable t) {
                                    // 不崩
                                }
                                if (w == 0) {
                                    try {
                                        ((PanelActivity) getContext())
                                                .openAddPanel(Prefs.curTab());
                                    } catch (Throwable t) {
                                        // 不崩
                                    }
                                } else {
                                    promptNewFolder(page, null);
                                }
                            }
                        }).show();
        Palette.applyDialogSurface(ad);
    }

    /** 打开容器: 图标网格 (点项出菜单 / 长按移出), 末尾 "+" 从本页收项 */
    /** v412: 外部 (文本入口的同名项面板等) 请求"直接在面板上开容器窗口" */
    public void openFolderItem(final AppRepo.Item folder) {
        try {
            if (folder == null || folder.kind != AppRepo.KIND_FOLDER) {
                return;
            }
            showFolder(folder, Prefs.curTab());
        } catch (Throwable t) {
            PanelActivity.reportFault(t);
        }
    }

    private void showFolder(final AppRepo.Item folder, final int pageIdx) {
        final Context tc = getContext();
        LinearLayout box = new LinearLayout(tc);
        folderBox = box;
        box.setOrientation(LinearLayout.VERTICAL);
        // v369: 横竖同式 —— 四列居中, 不再横屏时贴左留大片空白
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        box.setPadding(dp(14), dp(6), dp(14), dp(6));
        ScrollView sv = new ScrollView(tc);
        sv.addView(box, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        // v360: 标题行 = 容器名 (N) + 右侧「清空」(连带容器与夹内项一起消失)
        boolean darkH = false;
        try {
            darkH = Palette.isSystemDark(tc);
        } catch (Throwable t0) {
            darkH = false;
        }
        final int ink = darkH ? 0xFFF2F5F9 : 0xFF16191D;
        int cnt = 0;
        try {
            java.util.List<AppRepo.Item> kids0 = AppRepo.folderItems(tc, folder.key);
            cnt = kids0 == null ? 0 : kids0.size();
        } catch (Throwable t1) {
            cnt = 0;
        }
        final String nm = folder.label == null
                || folder.label.trim().length() == 0
                ? LangKit.t("容器") : folder.label;
        android.app.AlertDialog.Builder b = new android.app.AlertDialog.Builder(
                tc, android.R.style.Theme_DeviceDefault_Dialog_NoActionBar)
                .setView(sv);
        android.app.AlertDialog dlg;
        if (editMode) {
            // 编辑态: 标题行 = 容器名 + 右侧「清空」(容器与夹内项一起消失)
            LinearLayout head = new LinearLayout(tc);
            head.setOrientation(LinearLayout.HORIZONTAL);
            head.setGravity(Gravity.CENTER_VERTICAL);
            head.setPadding(dp(16), dp(10), dp(8), dp(6));
            TextView tvName = Widgets.text(tc, nm, 16, ink, true);
            tvName.setSingleLine(true);
            tvName.setEllipsize(android.text.TextUtils.TruncateAt.END);
            tvName.setIncludeFontPadding(false);
            tvName.setMaxWidth(dp(210));
            head.addView(tvName, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
            // v360: 名称右侧紧挨 "笔" = 改容器名 (与 行列属·页数弹窗 同一枚 PenView)
            FrameLayout penWrap = new FrameLayout(tc);
            Widgets.PenView pen = new Widgets.PenView(tc);
            pen.setInk(ink);
            penWrap.addView(pen, new FrameLayout.LayoutParams(
                    dp(13), dp(13), Gravity.CENTER));
            penWrap.setOnClickListener(new OnClickListener() {
                @Override
                public void onClick(View v) {
                    renameFolder(folder);
                }
            });
            LinearLayout.LayoutParams penLp = new LinearLayout.LayoutParams(
                    dp(22), dp(26));
            penLp.leftMargin = dp(4);
            head.addView(penWrap, penLp);
            // 名称与笔在左, 清空仍靠右
            View spring = new View(tc);
            head.addView(spring, new LinearLayout.LayoutParams(
                    0, 1, 1f));
            TextView clr = Widgets.text(tc, LangKit.t("清空"), 14, ink, false);
            clr.setPadding(dp(10), dp(6), dp(12), dp(6));
            head.addView(clr, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
            b.setCustomTitle(head);
            dlg = b.create();
            clr.setOnClickListener(new OnClickListener() {
                @Override
                public void onClick(View v) {
                    // 清空 = 容器与夹内捷径一并从面板消失 (子项不回页面)
                    AppRepo.clearFolder(pageIdx, folder.key);
                    try {
                        dlg.dismiss();
                    } catch (Throwable t) {
                        // 不崩
                    }
                    changed();
                }
            });
        } else {
            // 平时: 只留夹内捷径的图标与名称 —— 无标题、无「清空」、无「收进容器」
            dlg = b.create();
        }
        fillFolderBox(box, folder, pageIdx, dlg);
        // v374: 先定好窗口几何再 show —— 开窗即落右侧, 不再从默认位置挪过去
        folderDlg = dlg;
        fitFolderWindow();
        dlg.show();
        // 兜底: 开窗后确保不透明 (换位期间的临时透明必须收回)
        try {
            android.view.Window w0 = dlg.getWindow();
            if (w0 != null && w0.getDecorView() != null) {
                w0.getDecorView().post(new Runnable() {
                    @Override
                    public void run() {
                        try {
                            android.view.Window w1 = folderDlg == null
                                    ? null : folderDlg.getWindow();
                            if (w1 != null && w1.getDecorView() != null) {
                                w1.getDecorView().setAlpha(1f);
                            }
                        } catch (Throwable tA) {
                            // 不崩
                        }
                    }
                });
            }
        } catch (Throwable tW) {
            // 不崩
        }
        dlg.setOnDismissListener(new android.content.DialogInterface.OnDismissListener() {
            @Override
            public void onDismiss(android.content.DialogInterface d0) {
                if (folderDlg == d0) {
                    folderDlg = null;
                }
            }
        });
        fitFolderWindow();
        // 内容排好后按实际高度再定一次 (横屏据此封顶 4 行)
        if (box != null) {
            box.post(new Runnable() {
                @Override
                public void run() {
                    fitFolderWindow();
                }
            });
        }
        // v360: 容器窗口回常规弹窗底 (莫奈取色按反馈撤除)
        Palette.applyDialogSurface(dlg);
    }

    /**
     * v369: 容器窗口按方位适配 —— 横屏只覆盖主页面板 (位置/宽高 = 面板
     * 在屏上的矩形), 四列内容居中铺满; 竖屏回到内容自适应。
     */
    private void fitFolderWindow() {
        final android.app.AlertDialog d = folderDlg;
        if (d == null || folderFitting) {
            return;
        }
        folderFitting = true;
        android.view.View decor0 = null;
        try {
            android.view.Window w = d.getWindow();
            if (w == null) {
                return;
            }
            // v374: 换位期间窗口置透明 —— 系统对窗口矩形变化会做位移动画,
            // 这里隐掉过程帧, 直接就位
            try {
                decor0 = w.getDecorView();
                if (decor0 != null && decor0.getAlpha() != 0f) {
                    decor0.setAlpha(0f);
                }
            } catch (Throwable tA) {
                decor0 = null;
            }
            android.view.WindowManager.LayoutParams wl = w.getAttributes();
            boolean land = getResources().getConfiguration().orientation
                    == android.content.res.Configuration.ORIENTATION_LANDSCAPE;
            // v385: 先实测内容尺寸; "+ 添加" 那一行不计入窗口高度 ——
            // 即便文件只有一行, 也得滚一下才能看到它
            int contentW = 0;
            int contentH = 0;
            if (folderBox != null) {
                int fixedW = folderBox.getWidth();
                int wSpec = fixedW > 0
                        ? View.MeasureSpec.makeMeasureSpec(fixedW,
                                View.MeasureSpec.EXACTLY)
                        : View.MeasureSpec.makeMeasureSpec(0,
                                View.MeasureSpec.UNSPECIFIED);
                int uH = View.MeasureSpec.makeMeasureSpec(
                        0, View.MeasureSpec.UNSPECIFIED);
                folderBox.measure(wSpec, uH);
                contentW = fixedW > 0 ? fixedW : folderBox.getMeasuredWidth();
                contentH = folderBox.getMeasuredHeight();
                int plusH = 0;
                for (int i = 0; i < folderBox.getChildCount(); i++) {
                    View v = folderBox.getChildAt(i);
                    if (v != null && v.getTag() != null
                            && "plusrow".equals(String.valueOf(v.getTag()))) {
                        plusH += v.getMeasuredHeight();
                    }
                }
                if (plusH > 0) {
                    contentH = contentH - plusH;
                    if (contentH <= 0) {
                        // 空容器: 至少留一行的高度
                        contentH = plusH;
                    }
                }
            }
            // 编辑态有"容器名 + 清空"这一行标题, 平时没有
            int headH = editMode ? dp(44) : 0;
            int screenW = getResources().getDisplayMetrics().widthPixels;
            wl.horizontalMargin = 0;
            wl.verticalMargin = 0;
            if (land) {
                int capH = dp(4) * 4 + dp(3) * 8 + dp(12) * 2 + dp(46);
                try {
                    int iconPx = Math.round((dp(48) + (dp(66) - dp(48))
                            * Prefs.ratioIcon() / 100f));
                    int nameSp = Math.round(9 + (20 - 9)
                            * Prefs.ratioName() / 100f);
                    float namePx = nameSp
                            * getResources().getDisplayMetrics().scaledDensity
                            * 1.5f;
                    int rowH = iconPx + Math.round(namePx) + dp(10);
                    capH = dp(6) * 2 + dp(46) + rowH * 4 + dp(3) * 8;
                } catch (Throwable tCap) {
                    // 取不到比例就按默认封顶
                }
                int[] loc = new int[2];
                getLocationOnScreen(loc);
                if (editMode) {
                    // 设定面板开着 (面板贴边) —— 贴屏幕右侧
                    wl.gravity = Gravity.TOP | Gravity.RIGHT;
                    wl.x = 0;
                    wl.y = loc[1];
                } else {
                    // 非设定面板态 (面板浮在屏中) —— 居中显示
                    wl.gravity = Gravity.CENTER;
                    wl.x = 0;
                    wl.y = 0;
                }
                wl.width = contentW > 0
                        ? Math.min(contentW + (folderBox != null
                        && folderBox.getWidth() > 0 ? 0 : dp(2)), screenW)
                        : ViewGroup.LayoutParams.WRAP_CONTENT;
                // v388: 窗口高 = 标题行(编辑态的 容器名/清空) + 内容高;
                // 之前只按内容高设, 标题行把内容挤出可视区, 观感像"多算了一块"
                if (folderImageGrid()) {
                    int screenHL = getResources().getDisplayMetrics().heightPixels;
                    capH = Math.max(capH, screenHL - dp(36));
                }
                wl.height = contentH > 0
                        ? Math.min(contentH + headH + dp(2), capH + headH)
                        : ViewGroup.LayoutParams.WRAP_CONTENT;
            } else {
                wl.gravity = Gravity.CENTER;
                wl.x = 0;
                wl.y = 0;
                wl.width = ViewGroup.LayoutParams.WRAP_CONTENT;
                // v385: 竖屏同样按"不含 + 行"的内容高定窗高, 让 + 行靠滚动露出
                int screenH = getResources().getDisplayMetrics().heightPixels;
                // v404: 纯图片两列容器按"整行"定高 —— 只显示能完整容纳的行数
                // (不出现半行被拦腰截断的第四行), 其余靠滚动看到
                int capPortrait = screenH * 6 / 10;
                if (folderImageGrid()) {
                    // v405: 逐行累加实测行高, 取能完整放下的行数 ——
                    // 窗口高正好收到最后一整行的底 (不多留半个行距, 下一行不会露头)
                    int avail = Math.max(dp(160),
                            screenH - dp(140) - headH - dp(12));
                    int used = 0;
                    int rows = 0;
                    try {
                        if (folderBox != null) {
                            for (int i = 0; i < folderBox.getChildCount(); i++) {
                                android.view.View r = folderBox.getChildAt(i);
                                int rh = r == null ? 0 : r.getMeasuredHeight();
                                if (rh <= 0) {
                                    break;
                                }
                                if (rows > 0 && used + rh > avail) {
                                    break;
                                }
                                used += rh;
                                rows++;
                            }
                        }
                    } catch (Throwable tR) {
                        used = 0;
                        rows = 0;
                    }
                    if (rows == 0) {
                        used = Math.min(avail, dp(220));
                    }
                    capPortrait = headH + dp(6) + used + dp(6);
                }
                wl.height = contentH > 0
                        ? Math.min(contentH + headH + dp(2), capPortrait)
                        : ViewGroup.LayoutParams.WRAP_CONTENT;
            }
            // v402: 容器窗外整屏全黑 (设定面板开着时不暗化)
            try {
                if (!editMode) {
                    wl.flags |= android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND;
                    wl.dimAmount = 0.7f;
                } else {
                    wl.flags &= ~android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND;
                    wl.dimAmount = 0f;
                }
                setHostBlur(false);
            } catch (Throwable tDim) {
                // 不崩
            }
            w.setAttributes(wl);
        } catch (Throwable t) {
            // 不崩
        } finally {
            folderFitting = false;
            final android.view.View dv = decor0;
            if (dv != null) {
                dv.post(new Runnable() {
                    @Override
                    public void run() {
                        dv.setAlpha(1f);
                    }
                });
            }
        }
    }

    @Override
    protected void onConfigurationChanged(android.content.res.Configuration cfg) {
        super.onConfigurationChanged(cfg);
        // v369: 旋屏后重贴 (竖屏开的容器一转横屏也就只覆盖面板)
        if (folderDlg != null) {
            // 面板自身重排可能晚于旋屏回调, 排两次 (即时 + 稍后) 确保按新矩形贴
            postDelayed(new Runnable() {
                @Override
                public void run() {
                    fitFolderWindow();
                }
            }, 120);
        }
    }

    /** v382: 容器内只把 "图片格式" 排成两列大格 (缩略图铺满 + 底部透明名
     *  称栏); 其它非图片格式仍用旧排版 (图标 + 名称在下, 每行四格) */
    /** v403: 当前容器是否"纯图片两列方格" (该排版行高更大, 窗高上限要放宽) */
    private boolean folderImageGrid() {
        try {
            if (folderBox == null || folderBox.getChildCount() == 0) {
                return false;
            }
            android.view.View v0 = folderBox.getChildAt(0);
            return v0 != null && "img2".equals(String.valueOf(v0.getTag()));
        } catch (Throwable t) {
            return false;
        }
    }

    private void fillFolderBox(final LinearLayout box, final AppRepo.Item folder,
                               final int pageIdx,
                               final android.app.AlertDialog dlg) {
        final Context tc = getContext();
        box.removeAllViews();
        java.util.List<AppRepo.Item> kids = AppRepo.folderItems(tc, folder.key);
        int total = editMode ? kids.size() + 1 : kids.size();
        // v387: 只有"整容器都是图片"才走两列方格; 一旦混了别的格式,
        // 图片也回到与其它文件同一套 4×4 排版 (反过来的话比例就不一致了)
        boolean allImages = !kids.isEmpty();
        for (AppRepo.Item x : kids) {
            if (!isImageItem(x)) {
                allImages = false;
                break;
            }
        }
        if (allImages) {
            LinearLayout row = null;
            int buf = 0;
            for (int i = 0; i < total; i++) {
                final AppRepo.Item kid = i < kids.size() ? kids.get(i) : null;
                if (kid == null) {
                    // v392: 收容格不再另起一行, 紧跟最后一个文件排在格流里
                    if (row == null || buf >= 2) {
                        row = folderRow(box, 4);
                        row.setTag("img2");
                        buf = 0;
                    }
                    LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(0,
                            ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                    if (buf == 0) {
                        plp.rightMargin = dp(4);
                    } else {
                        plp.leftMargin = dp(4);
                    }
                    row.addView(folderPlusTile(folder, pageIdx, dlg), plp);
                    buf++;
                    if (buf >= 2) {
                        row = null;
                        buf = 0;
                    }
                    continue;
                }
                if (row == null || buf >= 2) {
                    row = folderRow(box, 4);
                    row.setTag("img2");
                    buf = 0;
                }
                boolean cover = isImageItem(kid)
                        || AppRepo.hasSavedIcon(tc, kid.key);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0,
                        ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                if (buf == 0) {
                    lp.rightMargin = dp(4);
                } else {
                    lp.leftMargin = dp(4);
                }
                row.addView(folderTile(kid, folder, pageIdx, dlg, box, i, cover), lp);
                buf++;
                if (buf >= 2) {
                    row = null;
                    buf = 0;
                }
            }
        } else {
            LinearLayout normRow = null;
            int normBuf = 0;
            for (int i = 0; i < total; i++) {
                final AppRepo.Item kid = i < kids.size() ? kids.get(i) : null;
                if (normRow == null || normBuf >= 4) {
                    normRow = folderRow(box, 3);
                    normBuf = 0;
                }
                LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(0,
                        ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                if (normBuf == 0) {
                    nlp.rightMargin = dp(4);
                } else {
                    nlp.leftMargin = dp(4);
                }
                normRow.addView(folderBarCell(kid, folder, pageIdx, dlg, box, i), nlp);
                normBuf++;

                if (normBuf >= 4) {
                    normRow = null;
                    normBuf = 0;
                }
            }
        }
        // v390: 行内格子数不足时补不可见占位, 让每个格子固定占一列
        // (只有 1 个文件的行, 名称栏也只占 1 列宽, 不会横着铺满整行)
        for (int r = 0; r < box.getChildCount(); r++) {
            View v = box.getChildAt(r);
            if (!(v instanceof LinearLayout)) {
                continue;
            }
            LinearLayout row = (LinearLayout) v;
            Object tag = row.getTag();
            if (tag != null && tag.equals("plusrow")) {
                continue;
            }
            int per = tag != null && tag.equals("img2") ? 2 : 4;
            int have = row.getChildCount();
            for (int c = have; c < per; c++) {
                View sp = new View(tc);
                sp.setVisibility(View.INVISIBLE);
                row.addView(sp, new LinearLayout.LayoutParams(0, dp(1), 1f));
            }
        }
    }

    private LinearLayout folderRow(LinearLayout box, int padDp) {
        LinearLayout row = new LinearLayout(box.getContext());
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER);
        row.setPadding(0, dp(padDp), 0, dp(padDp));
        box.addView(row, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        return row;
    }

    /** 图片格式 (mime 优先, 扩展名兜底) */
    private boolean isImageItem(AppRepo.Item it) {
        try {
            if (it == null) {
                return false;
            }
            Intent li = it.launch;
            String tp = li == null ? null : li.getType();
            if (tp != null) {
                tp = tp.toLowerCase();
                if (tp.startsWith("image/")) {
                    return true;
                }
            }
            String p = li == null || li.getData() == null
                    ? null : li.getData().getLastPathSegment();
            if (p == null) {
                return false;
            }
            p = p.toLowerCase();
            return p.endsWith(".jpg") || p.endsWith(".jpeg") || p.endsWith(".png")
                    || p.endsWith(".webp") || p.endsWith(".gif") || p.endsWith(".bmp")
                    || p.endsWith(".heic") || p.endsWith(".heif");
        } catch (Throwable t) {
            return false;
        }
    }

    /** v385: 图片容器里的 "+ 添加" —— 与图片格同比例的方格, 带底部名称栏 */
    private View folderPlusTile(final AppRepo.Item folder, final int pageIdx,
                                final android.app.AlertDialog dlg) {
        final Context tc = getContext();
        boolean dark = false;
        try {
            dark = Palette.isDialogDark(dlg);
        } catch (Throwable t) {
            dark = false;
        }
        final int nameSp = Math.round((10 + (17 - 10) * Prefs.ratioName() / 100f));
        final int maxTile = dp(240);
        final FrameLayout tile = new FrameLayout(tc) {
            @Override
            protected void onMeasure(int ws, int hs) {
                int w = MeasureSpec.getSize(ws);
                if (w <= 0) {
                    w = getResources().getDisplayMetrics().widthPixels / 2;
                }
                int h = Math.min(w, maxTile);
                super.onMeasure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY),
                        MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY));
            }
        };
        GradientDrawable plate = new GradientDrawable();
        plate.setCornerRadius(dp(12));
        plate.setColor(dark ? 0x1AFFFFFF : 0x14000000);
        tile.setBackground(plate);
        TextView plus = new TextView(tc);
        plus.setText("+");
        plus.setTextColor(dark ? 0xFFF2F5F9 : 0xFF16191D);
        plus.setTextSize(nameSp * 2.2f);
        plus.setGravity(Gravity.CENTER);
        tile.addView(plus, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        addTileName(tile, LangKit.t("收容"), nameSp);
        tile.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                pickItemIntoFolder(pageIdx, folder, dlg);
            }
        });
        return tile;
    }

    /** 夹内图片格 (两列): 缩略图铺满 + 底部透明名称栏 */
    private View folderTile(final AppRepo.Item kid, final AppRepo.Item folder,
                                 final int pageIdx,
                                 final android.app.AlertDialog dlg,
                                 final LinearLayout box, final int idx,
                                 final boolean cover) {
        final Context tc = getContext();
        boolean dark = false;
        try {
            dark = Palette.isDialogDark(dlg);
        } catch (Throwable t) {
            dark = false;
        }
        final int nameSp = Math.round((10 + (17 - 10) * Prefs.ratioName() / 100f));
        final int maxTile = dp(240);
        final FrameLayout tile = new FrameLayout(tc) {
            @Override
            protected void onMeasure(int ws, int hs) {
                int w = MeasureSpec.getSize(ws);
                if (w <= 0) {
                    w = getResources().getDisplayMetrics().widthPixels / 2;
                }
                int h = Math.min(w, maxTile);
                super.onMeasure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY),
                        MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY));
            }
        };
        GradientDrawable plate = new GradientDrawable();
        plate.setCornerRadius(dp(12));
        plate.setColor(dark ? 0x1AFFFFFF : 0x14000000);
        tile.setBackground(plate);
        try {
            tile.setClipToOutline(true);
        } catch (Throwable t) {
            // 忽略
        }
        ImageView img = new ImageView(tc);
        try {
            android.graphics.drawable.Drawable d = AppRepo.rawIconFor(tc, kid);
            if (d != null) {
                img.setImageDrawable(d);
            }
        } catch (Throwable t) {
            // 无图不影响格
        }
        if (cover) {
            img.setScaleType(ImageView.ScaleType.CENTER_CROP);
        } else {
            // 非图片也没有自带图: 居中的类型图标 (留白), 名称照样压底
            img.setScaleType(ImageView.ScaleType.FIT_CENTER);
            int pad = dp(22);
            img.setPadding(pad, pad, pad, pad);
        }
        tile.addView(img, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        addTileName(tile, kid.label, nameSp);

        final View cell = tile;
        cell.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                if (editMode) {
                    folderChildMenu(kid, folder, pageIdx, dlg);
                    return;
                }
                try {
                    dlg.dismiss();
                } catch (Throwable t) {
                    // 不崩
                }
                launch(kid, false);
            }
        });
        cell.setOnLongClickListener(new OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                if (!editMode) {
                    try {
                        dlg.dismiss();
                    } catch (Throwable t) {
                        // 不崩
                    }
                    launch(kid, true);
                    return true;
                }
                try {
                    android.content.ClipData cd =
                            android.content.ClipData.newPlainText("xc-folder",
                                    String.valueOf(idx));
                    v.startDragAndDrop(cd,
                            new View.DragShadowBuilder(v), null, 0);
                } catch (Throwable t) {
                    // 起拖失败不崩
                }
                return true;
            }
        });
        // 拖拽不出容器窗口
        try {
            if (box != null) {
                box.setOnDragListener(new View.OnDragListener() {
                    @Override
                    public boolean onDrag(View v, android.view.DragEvent e) {
                        int a = e.getAction();
                        return a == android.view.DragEvent.ACTION_DRAG_STARTED
                                || a == android.view.DragEvent.ACTION_DROP;
                    }
                });
            }
        } catch (Throwable tSw) {
            // 不崩
        }
        cell.setOnDragListener(new View.OnDragListener() {
            @Override
            public boolean onDrag(View v, android.view.DragEvent e) {
                switch (e.getAction()) {
                    case android.view.DragEvent.ACTION_DRAG_STARTED:
                        return true;
                    case android.view.DragEvent.ACTION_DRAG_ENTERED:
                        v.setAlpha(0.45f);
                        return true;
                    case android.view.DragEvent.ACTION_DRAG_EXITED:
                    case android.view.DragEvent.ACTION_DRAG_ENDED:
                        v.setAlpha(1f);
                        return true;
                    case android.view.DragEvent.ACTION_DROP:
                        v.setAlpha(1f);
                        int from = -1;
                        try {
                            from = Integer.parseInt(e.getClipData()
                                    .getItemAt(0).getText().toString());
                        } catch (Throwable t) {
                            from = -1;
                        }
                        if (from >= 0 && from != idx) {
                            AppRepo.reorderFolder(folder.key, from, idx);
                            try {
                                fillFolderBox(box, folder, pageIdx, dlg);
                            } catch (Throwable t) {
                                // 重排失败不影响落盘
                            }
                            changed();
                        }
                        return true;
                }
                return false;
            }
        });
        return cell;
    }

    /** v389: 容器小格 —— 名称栏直接压在图标底部, 并且宽度占满整格
     *  (链接 / 应用捷径 / 应用本体 / 文件一律同一口径) */
    private View folderBarCell(final AppRepo.Item kid, final AppRepo.Item folder,
                               final int pageIdx,
                               final android.app.AlertDialog dlg,
                               final LinearLayout box, final int idx) {
        final Context tc = getContext();
        boolean dark = false;
        try {
            dark = Palette.isDialogDark(dlg);
        } catch (Throwable t) {
            dark = false;
        }
        int iconPx = Math.round((dp(48) + (dp(66) - dp(48))
                * Prefs.ratioIcon() / 100f));
        int nameSp = Math.round((9 + (20 - 9) * Prefs.ratioName() / 100f));

        FrameLayout cell = new FrameLayout(tc);

        // 图标 (收容格用 "+")
        FrameLayout.LayoutParams ilp = new FrameLayout.LayoutParams(iconPx, iconPx);
        ilp.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        if (kid == null) {
            TextView plus = new TextView(tc);
            plus.setText("+");
            plus.setTextColor(dark ? 0xFFF2F5F9 : 0xFF16191D);
            plus.setTextSize(nameSp * 1.9f);
            plus.setGravity(Gravity.CENTER);
            cell.addView(plus, ilp);
        } else {
            ImageView iv = new ImageView(tc);
            iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
            try {
                android.graphics.drawable.Drawable d = AppRepo.iconFor(tc, kid, 0);
                if (d != null) {
                    iv.setImageDrawable(d);
                }
            } catch (Throwable t) {
                // 无图不崩
            }
            cell.addView(iv, ilp);
        }
        // 名称: 半透明栏, 压在图标下缘, 宽度占满整格
        TextView tv = new TextView(tc);
        tv.setText(kid == null ? LangKit.t("收容") : (kid.label == null ? "" : kid.label));
        tv.setTextColor(0xFFFFFFFF);
        tv.setTextSize(Math.min(nameSp, 11));
        tv.setSingleLine(true);
        tv.setEllipsize(android.text.TextUtils.TruncateAt.END);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(dp(6), dp(3), dp(6), dp(3));
        tv.setBackgroundColor(0x8A000000);
        FrameLayout.LayoutParams tlp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.gravity = Gravity.BOTTOM;
        cell.addView(tv, tlp);
        // 格高 = 图标高, 名称栏正好压在最底一条
        cell.setMinimumHeight(iconPx);

        cell.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                if (kid == null) {
                    pickItemIntoFolder(pageIdx, folder, dlg);
                    return;
                }
                if (editMode) {
                    folderChildMenu(kid, folder, pageIdx, dlg);
                    return;
                }
                try {
                    dlg.dismiss();
                } catch (Throwable t) {
                    // 不崩
                }
                launch(kid, false);
            }
        });
        if (kid == null) {
            return cell;
        }
        cell.setOnLongClickListener(new OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                if (!editMode) {
                    try {
                        dlg.dismiss();
                    } catch (Throwable t) {
                        // 不崩
                    }
                    launch(kid, true);
                    return true;
                }
                try {
                    android.content.ClipData cd =
                            android.content.ClipData.newPlainText("xc-folder",
                                    String.valueOf(idx));
                    v.startDragAndDrop(cd,
                            new View.DragShadowBuilder(v), null, 0);
                } catch (Throwable t) {
                    // 起拖失败不崩
                }
                return true;
            }
        });
        // 拖拽: 窗口空白处吞 DROP, 格上落点 = 换位
        try {
            box.setOnDragListener(new View.OnDragListener() {
                @Override
                public boolean onDrag(View v, android.view.DragEvent e) {
                    int a = e.getAction();
                    return a == android.view.DragEvent.ACTION_DRAG_STARTED
                            || a == android.view.DragEvent.ACTION_DROP;
                }
            });
        } catch (Throwable tSw) {
            // 不崩
        }
        cell.setOnDragListener(new View.OnDragListener() {
            @Override
            public boolean onDrag(View v, android.view.DragEvent e) {
                switch (e.getAction()) {
                    case android.view.DragEvent.ACTION_DRAG_STARTED:
                        return true;
                    case android.view.DragEvent.ACTION_DRAG_ENTERED:
                        v.setAlpha(0.45f);
                        return true;
                    case android.view.DragEvent.ACTION_DRAG_EXITED:
                    case android.view.DragEvent.ACTION_DRAG_ENDED:
                        v.setAlpha(1f);
                        return true;
                    case android.view.DragEvent.ACTION_DROP:
                        v.setAlpha(1f);
                        int from = -1;
                        try {
                            from = Integer.parseInt(e.getClipData()
                                    .getItemAt(0).getText().toString());
                        } catch (Throwable t) {
                            from = -1;
                        }
                        if (from >= 0 && from != idx) {
                            AppRepo.reorderFolder(folder.key, from, idx);
                            try {
                                fillFolderBox(box, folder, pageIdx, dlg);
                            } catch (Throwable t) {
                                // 重排失败不影响落盘
                            }
                            changed();
                        }
                        return true;
                }
                return false;
            }
        });
        return cell;
    }

    /** 夹内一格 (旧排版): 图标 + 名称在下, 每行四格; 编辑态末格 "+" */
    private View folderCell(final AppRepo.Item kid, final AppRepo.Item folder,
                            final int pageIdx,
                            final android.app.AlertDialog dlg,
                            final LinearLayout box, final int idx) {
        final Context tc = getContext();
        boolean dark = false;
        try {
            dark = Palette.isDialogDark(dlg);
        } catch (Throwable t) {
            dark = false;
        }
        int ink = dark ? 0xFFF2F5F9 : 0xFF16191D;
        // 夹内格与主页面对齐 —— 图标/名称比例、名称方位随设定面板
        int iconPx = Math.round((dp(48) + (dp(66) - dp(48))
                * Prefs.ratioIcon() / 100f));
        int nameSp = Math.round((9 + (20 - 9) * Prefs.ratioName() / 100f));
        int lp = 0;
        try {
            lp = effLabelPos();
        } catch (Throwable tLp) {
            lp = 0;
        }
        int baseHere = Palette.blend(Palette.deepen(baseColor, 0.92f, 0.8f),
                wallColor | 0xFF000000, 0.34f);
        int nameColor = Palette.labelOnBase(baseHere);
        if (kid == null) {
            // "收进容器" 与捷径格同一套排版
            final View cell = plusCell(LangKit.t("收容"),
                    iconPx, nameSp, lp, nameColor);
            cell.setOnClickListener(new OnClickListener() {
                @Override
                public void onClick(View v) {
                    pickItemIntoFolder(pageIdx, folder, dlg);
                }
            });
            return cell;
        }
        int kRows = Math.max(1, (idx / 4) + 1);
        final View cell = makeCell(kid, iconPx, nameSp, lp, nameColor,
                idx / 4, idx % 4, kRows, 4);
        cell.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                if (editMode) {
                    folderChildMenu(kid, folder, pageIdx, dlg);
                    return;
                }
                try {
                    dlg.dismiss();
                } catch (Throwable t) {
                    // 不崩
                }
                launch(kid, false);
            }
        });
        cell.setOnLongClickListener(new OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                if (!editMode) {
                    try {
                        dlg.dismiss();
                    } catch (Throwable t) {
                        // 不崩
                    }
                    launch(kid, true);
                    return true;
                }
                try {
                    android.content.ClipData cd =
                            android.content.ClipData.newPlainText("xc-folder",
                                    String.valueOf(idx));
                    v.startDragAndDrop(cd,
                            new View.DragShadowBuilder(v), null, 0);
                } catch (Throwable t) {
                    // 起拖失败不崩
                }
                return true;
            }
        });
        // 拖拽不出容器窗口
        try {
            if (box != null) {
                box.setOnDragListener(new View.OnDragListener() {
                    @Override
                    public boolean onDrag(View v, android.view.DragEvent e) {
                        int a = e.getAction();
                        return a == android.view.DragEvent.ACTION_DRAG_STARTED
                                || a == android.view.DragEvent.ACTION_DROP;
                    }
                });
            }
        } catch (Throwable tSw) {
            // 不崩
        }
        cell.setOnDragListener(new View.OnDragListener() {
            @Override
            public boolean onDrag(View v, android.view.DragEvent e) {
                switch (e.getAction()) {
                    case android.view.DragEvent.ACTION_DRAG_STARTED:
                        return true;
                    case android.view.DragEvent.ACTION_DRAG_ENTERED:
                        v.setAlpha(0.45f);
                        return true;
                    case android.view.DragEvent.ACTION_DRAG_EXITED:
                    case android.view.DragEvent.ACTION_DRAG_ENDED:
                        v.setAlpha(1f);
                        return true;
                    case android.view.DragEvent.ACTION_DROP:
                        v.setAlpha(1f);
                        int from = -1;
                        try {
                            from = Integer.parseInt(e.getClipData()
                                    .getItemAt(0).getText().toString());
                        } catch (Throwable t) {
                            from = -1;
                        }
                        if (from >= 0 && from != idx) {
                            AppRepo.reorderFolder(folder.key, from, idx);
                            try {
                                fillFolderBox(box, folder, pageIdx, dlg);
                            } catch (Throwable t) {
                                // 重排失败不影响落盘
                            }
                            changed();
                        }
                        return true;
                }
                return false;
            }
        });
        return cell;
    }

    /** 底部透明名称栏 (所有格式统一: 名称压在图的底部) */
    private void addTileName(FrameLayout tile, String text, int nameSp) {
        try {
            final Context tc = tile.getContext();
            TextView tv = new TextView(tc);
            tv.setText(text == null ? "" : text);
            tv.setTextColor(0xFFFFFFFF);
            tv.setTextSize(Math.min(nameSp, 15));
            tv.setSingleLine(true);
            tv.setEllipsize(android.text.TextUtils.TruncateAt.END);
            tv.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
            tv.setPadding(dp(10), dp(5), dp(10), dp(5));
            tv.setBackgroundColor(0x73000000);
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.gravity = Gravity.BOTTOM;
            tile.addView(tv, lp);
        } catch (Throwable t) {
            // 名称画不上不影响格
        }
    }

    /** 夹内某项长按: 移出到本页 */
    /** v400: 容器窗开着时把主面板 (及其所在窗口) 高斯模糊 */
    private void setHostBlur(boolean on) {
        try {
            if (getContext() instanceof PanelActivity) {
                ((PanelActivity) getContext()).blurBehind(on);
            }
        } catch (Throwable t) {
            // 不崩
        }
    }

    private static boolean isHttpUri(android.net.Uri u) {
        try {
            String sc = u == null ? null : u.getScheme();
            return sc != null && (sc.equalsIgnoreCase("http") || sc.equalsIgnoreCase("https"));
        } catch (Throwable t) {
            return false;
        }
    }

    /** v362: 文件/音频项的「打开方式」—— 自绘应用清单, 选过就钉住。
     *  选中的打开者记进 Prefs.itemOpen(key), AppRepo.resolve 解析该项时
     *  补回显式组件, 以后每次点都用它 (备份恢复后也还在); 清单第一行
     *  「系统默认」= 取消钉选, 回到交系统按 mime 选。
     *  类型缺失时依次退让 (原类型 -> 内容解析出的 mime -> 通配 mime),
     *  保证清单里一定有候选。 */
    private void openWithItem(final AppRepo.Item it) {
        try {
            final Context tc = getContext();
            if (it.launch == null || it.launch.getData() == null) {
                Toast.makeText(tc, LangKit.t("打开失败"), Toast.LENGTH_SHORT).show();
                return;
            }
            final android.net.Uri data = it.launch.getData();
            final java.util.ArrayList<String> mimes = new java.util.ArrayList<String>();
            String cur = it.launch.getType();
            if (cur != null && cur.length() > 0 && !"*/*".equals(cur)) {
                mimes.add(cur);
            }
            try {
                String res = tc.getContentResolver().getType(data);
                if (res != null && res.length() > 0 && !mimes.contains(res)) {
                    mimes.add(res);
                }
            } catch (Throwable t0) {
                // 忽略
            }
            if (!mimes.contains("*/*")) {
                mimes.add("*/*");
            }
            // 用第一个有候选的 mime 列清单
            String bestMime = null;
            java.util.List<android.content.pm.ResolveInfo> list = null;
            for (String mt : mimes) {
                Intent probe = new Intent(Intent.ACTION_VIEW);
                probe.setDataAndType(data, mt);
                try {
                    java.util.List<android.content.pm.ResolveInfo> l = tc
                            .getPackageManager().queryIntentActivities(probe, 0);
                    if (l != null && l.size() > 0) {
                        list = l;
                        bestMime = mt;
                        break;
                    }
                } catch (Throwable t1) {
                    // 下一个
                }
            }
            if (list == null || bestMime == null) {
                Toast.makeText(tc, LangKit.t("打开失败"), Toast.LENGTH_SHORT).show();
                return;
            }
            final String mime = bestMime;
            // 钉过的打开者排在第一位并标注
            final java.util.ArrayList<String> names = new java.util.ArrayList<String>();
            final java.util.ArrayList<String> comps = new java.util.ArrayList<String>();
            names.add(LangKit.t("系统默认"));
            comps.add("");
            String pinned = "";
            try {
                pinned = com.xianchuang.Prefs.itemOpen(it.key);
            } catch (Throwable t2) {
                pinned = "";
            }
            final String pinComp = pinned == null ? "" : pinned;
            for (android.content.pm.ResolveInfo ri : list) {
                if (ri == null || ri.activityInfo == null) {
                    continue;
                }
                String pkg = ri.activityInfo.packageName;
                String act = ri.activityInfo.name;
                if (pkg == null || act == null) {
                    continue;
                }
                String comp = pkg + "/" + act;
                String nm = null;
                try {
                    nm = String.valueOf(ri.loadLabel(tc.getPackageManager()));
                } catch (Throwable t3) {
                    nm = pkg;
                }
                names.add(pinComp.equals(comp) ? "✓ " + nm : nm);
                comps.add(comp);
            }
            String curLabel = null;
            for (int i = 0; i < comps.size(); i++) {
                if (pinComp.length() > 0 && pinComp.equals(comps.get(i))) {
                    curLabel = names.get(i);
                    break;
                }
            }
            final String[] arr = names.toArray(new String[0]);
            new android.app.AlertDialog.Builder(tc)
                    .setTitle(curLabel != null
                            ? LangKit.f("打开方式 · 当前 {0}", curLabel.replace("✓ ", ""))
                            : LangKit.t("打开方式"))
                    .setItems(arr, new DialogInterface.OnClickListener() {
                        @Override
                        public void onClick(DialogInterface d, int which) {
                            try {
                                String comp = comps.get(which);
                                com.xianchuang.Prefs.setItemOpen(it.key, comp);
                                Intent out = new Intent(Intent.ACTION_VIEW);
                                out.setDataAndType(data, mime);
                                if (comp.length() > 0) {
                                    int sl = comp.indexOf('/');
                                    String pk = comp.substring(0, sl);
                                    String ac = comp.substring(sl + 1);
                                    if (ac.startsWith(".")) {
                                        ac = pk + ac;
                                    }
                                    out.setClassName(pk, ac);
                                }
                                out.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                                        | Intent.FLAG_GRANT_READ_URI_PERMISSION);
                                tc.startActivity(out);
                            } catch (Throwable t4) {
                                Toast.makeText(getContext(), LangKit.t("打开失败"),
                                        Toast.LENGTH_SHORT).show();
                            }
                        }
                    })
                    .show();
        } catch (Throwable t) {
            Toast.makeText(getContext(), LangKit.t("打开失败"),
                    Toast.LENGTH_SHORT).show();
        }
    }

    private void folderChildMenu(final AppRepo.Item kid,
                                 final AppRepo.Item folder, final int pageIdx,
                                 final android.app.AlertDialog dlg) {
        // v360: 容器内子项出的是它在页面上时那套菜单 (应用详情/改名/
        // 前景/转为容器/从容器移除), 不再只有一条「移出文件夹」
        showMenu(kid, pageIdx, folder, dlg);
    }

    /**
     * v360: 从本页挑项收进容器 —— 可多选, 底栏 取消 / 添加 (N)。
     * 行 = 名称 + 勾选圈, 点行切换; 添加时逐项收进去 (已在容器里的不再列)。
     */
    private void pickItemIntoFolder(final int pageIdx, final AppRepo.Item folder,
                                    final android.app.AlertDialog dlg) {
        final Context tc = getContext();
        java.util.List<AppRepo.Item> its = AppRepo.pageItems(tc, pageIdx,
                Prefs.matrixRows(), Prefs.matrixCols());
        final java.util.ArrayList<AppRepo.Item> cand =
                new java.util.ArrayList<AppRepo.Item>();
        java.util.List<AppRepo.Item> inside = AppRepo.folderItems(tc, folder.key);
        for (AppRepo.Item x : its) {
            if (x == null || x.kind == AppRepo.KIND_FOLDER) {
                continue;
            }
            boolean dup = false;
            for (AppRepo.Item y : inside) {
                if (y != null && y.key.equals(x.key)) {
                    dup = true;
                    break;
                }
            }
            if (dup) {
                continue;
            }
            cand.add(x);
        }
        if (cand.isEmpty()) {
            Toast.makeText(tc, LangKit.t("本页没有可收入的项"),
                    Toast.LENGTH_SHORT).show();
            return;
        }
        boolean dark = false;
        try {
            dark = Palette.isSystemDark(tc);
        } catch (Throwable t) {
            dark = false;
        }
        final int ink = dark ? 0xFFE6E9EE : 0xFF16191D;
        int acc = 0xFF3F86D6;
        try {
            acc = Palette.monetAccent(tc);
        } catch (Throwable t) {
            acc = 0xFF3F86D6;
        }
        final int accent = acc;
        final java.util.LinkedHashSet<Integer> picked =
                new java.util.LinkedHashSet<Integer>();
        // v361: 收容窗口按 "添加捷径" (AddPanel 应用页) 的排版重排 ——
        // 行 = 40dp 图标 + 名称 + 右端 ✓/○, 选中行铺淡强调色; 底栏
        // = 取消 (清勾选) / 添加 (N) 两枚药丸, 不再压在列表上的蒙版条
        final int subC = dark ? 0xFF9AA3AD : 0xFF7A848E;
        LinearLayout box = new LinearLayout(tc);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(4), dp(2), dp(4), dp(8));
        final java.util.ArrayList<TextView> marks =
                new java.util.ArrayList<TextView>();
        final java.util.ArrayList<View> rowViews =
                new java.util.ArrayList<View>();
        for (int i = 0; i < cand.size(); i++) {
            final int idx = i;
            AppRepo.Item x = cand.get(i);
            LinearLayout row = new LinearLayout(tc);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(12), dp(7), dp(12), dp(7));
            ImageView iv = new ImageView(tc);
            android.graphics.drawable.Drawable d = null;
            try {
                d = AppRepo.iconFor(tc, x, Prefs.iconStyle());
            } catch (Throwable t) {
                d = null;
            }
            if (d != null) {
                iv.setImageDrawable(d);
            }
            row.addView(iv, new LinearLayout.LayoutParams(dp(40), dp(40)));
            TextView nm = Widgets.text(tc,
                    x.label == null || x.label.length() == 0
                            ? LangKit.t("未命名项") : x.label,
                    14, ink, false);
            nm.setSingleLine(true);
            nm.setEllipsize(android.text.TextUtils.TruncateAt.END);
            nm.setPadding(dp(12), 0, dp(6), 0);
            row.addView(nm, new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            TextView mk = Widgets.text(tc, "○", 16, subC, false);
            mk.setPadding(dp(6), 0, dp(2), 0);
            row.addView(mk, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
            marks.add(mk);
            rowViews.add(row);
            row.setBackground(Widgets.roundBg(0, dp(10)));
            row.setOnClickListener(new OnClickListener() {
                @Override
                public void onClick(View v) {
                    boolean was = picked.contains(idx);
                    if (was) {
                        picked.remove(idx);
                        marks.get(idx).setText("○");
                        marks.get(idx).setTextColor(subC);
                    } else {
                        picked.add(idx);
                        marks.get(idx).setText("✓");
                        marks.get(idx).setTextColor(accent);
                    }
                    rowViews.get(idx).setBackground(Widgets.roundBg(
                            picked.contains(idx)
                                    ? (accent & 0x00FFFFFF) | 0x22000000 : 0,
                            dp(10)));
                    if (refreshPickAdd != null) {
                        refreshPickAdd.run();
                    }
                }
            });
            box.addView(row, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        // 列表高度封顶半屏, 超出在窗内滚动
        final int capH = Math.max(dp(150),
                tc.getResources().getDisplayMetrics().heightPixels / 2 - dp(78));
        ScrollView sv = new ScrollView(tc) {
            @Override
            protected void onMeasure(int widthSpec, int heightSpec) {
                super.onMeasure(widthSpec, MeasureSpec.makeMeasureSpec(
                        capH, MeasureSpec.AT_MOST));
            }
        };
        sv.addView(box, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        // 底栏: 取消 (清勾选) / 添加 (N), 与添加捷径 应用页 同一形制
        LinearLayout bar = new LinearLayout(tc);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(12), dp(7), dp(12), dp(7));
        final TextView cancelTv = Widgets.text(tc, LangKit.t("取消"), 14,
                subC, false);
        cancelTv.setPadding(dp(14), dp(7), dp(14), dp(7));
        cancelTv.setBackground(Widgets.roundBg(
                (subC & 0x00FFFFFF) | 0x14000000, dp(12)));
        final TextView addTv = Widgets.text(tc, LangKit.t("添加 (0)"), 14,
                0xFFFFFFFF, true);
        addTv.setPadding(dp(16), dp(7), dp(16), dp(7));
        addTv.setBackground(Widgets.roundBg(
                (subC & 0x00FFFFFF) | 0x22000000, dp(12)));
        LinearLayout.LayoutParams addLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        addLp.leftMargin = dp(10);
        bar.addView(cancelTv, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        bar.addView(addTv, addLp);
        LinearLayout rootCol = new LinearLayout(tc);
        rootCol.setOrientation(LinearLayout.VERTICAL);
        rootCol.addView(sv, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        rootCol.addView(bar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        final android.app.AlertDialog pd = new android.app.AlertDialog.Builder(tc,
                android.R.style.Theme_DeviceDefault_Dialog_NoActionBar)
                .setTitle(LangKit.t("收容"))
                .setView(rootCol)
                .create();
        cancelTv.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                if (picked.isEmpty()) {
                    try {
                        pd.dismiss();
                    } catch (Throwable t) {
                        // 不崩
                    }
                    return;
                }
                picked.clear();
                for (int i = 0; i < marks.size(); i++) {
                    marks.get(i).setText("○");
                    marks.get(i).setTextColor(subC);
                    rowViews.get(i).setBackground(Widgets.roundBg(0, dp(10)));
                }
                if (refreshPickAdd != null) {
                    refreshPickAdd.run();
                }
            }
        });
        addTv.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                if (picked.isEmpty()) {
                    return;
                }
                for (Integer k : picked) {
                    AppRepo.moveIntoFolder(tc, pageIdx, folder.key,
                            cand.get(k).key, Prefs.matrixRows(),
                            Prefs.matrixCols());
                }
                try {
                    fillFolderBox((LinearLayout) ((ViewGroup) dlg
                            .findViewById(android.R.id.content))
                            .getChildAt(0), folder, pageIdx, dlg);
                } catch (Throwable t) {
                    // 重排失败不影响已落盘
                }
                changed();
                try {
                    pd.dismiss();
                } catch (Throwable t) {
                    // 不崩
                }
            }
        });
        // 底栏 添加 (N) 文案与配色随勾选数刷新
        refreshPickAdd = new Runnable() {
            @Override
            public void run() {
                try {
                    int n = picked.size();
                    addTv.setText(n > 0 ? LangKit.f("添加 ({0})", n)
                            : LangKit.t("添加 (0)"));
                    addTv.setTextColor(n > 0 ? 0xFFFFFFFF
                            : (subC & 0x00FFFFFF) | 0x99000000);
                    addTv.setBackground(Widgets.roundBg(n > 0
                            ? (accent & 0x00FFFFFF) | 0xFF000000
                            : (subC & 0x00FFFFFF) | 0x22000000, dp(12)));
                } catch (Throwable t) {
                    // 不崩
                }
            }
        };
        pd.show();
        Palette.applyDialogSurface(pd);
        refreshPickAdd.run();
    }

    /** 容器项自己的选项 (改名/收项/解散/移除) */
    private void showFolderMenu(final AppRepo.Item it, final int pageIdx) {
        final Context tc = getContext();
        final String[] items = new String[]{
                LangKit.t("重命名容器"),
                LangKit.t("从本页收项"),
                LangKit.t("解散容器"),
                LangKit.t("从列表移除")};
        android.app.AlertDialog fd = new android.app.AlertDialog.Builder(tc,
                android.R.style.Theme_DeviceDefault_Dialog_NoActionBar)
                .setTitle(it.label == null ? LangKit.t("容器") : it.label)
                .setAdapter(Palette.dialogListAdapter(tc, items),
                        new DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(DialogInterface d, int w) {
                                String sel = items[w];
                                if (LangKit.t("重命名容器").equals(sel)) {
                                    renameFolder(it);
                                } else if (LangKit.t("从本页收项").equals(sel)) {
                                    pickItemIntoFolder(pageIdx, it, null);
                                } else if (LangKit.t("解散容器").equals(sel)) {
                                    AppRepo.dissolveFolder(pageIdx, it.key);
                                    changed();
                                } else {
                                    AppRepo.removeItem(tc, pageIdx, it.key,
                                            Prefs.matrixRows(),
                                            Prefs.matrixCols());
                                    changed();
                                }
                            }
                        }).show();
        // v360: 同一口径 —— 菜单列表也要亮底深字
        Palette.applyDialogSurface(fd);
    }

    /** 添加容器: 建一个空容器 (项由 拖拽 / 容器窗里的 "+" 收进去) */
    private void promptNewFolder(final int pageIdx, final AppRepo.Item toMove) {
        final Context tc = getContext();
        final EditText et = new EditText(tc);
        et.setSingleLine(true);
        et.setHint(LangKit.t("容器名"));
        et.setTextColor(Palette.isSystemDark(tc) ? 0xFFF2F5F9 : 0xFF16191D);
        // v360: 提示词用灰色 (原先跟随主题着色, 与正文同色分不清)
        et.setHintTextColor(Palette.isSystemDark(tc)
                ? 0xFF8E939B : 0xFF9AA0A6);
        android.app.AlertDialog nd = new android.app.AlertDialog.Builder(tc,
                android.R.style.Theme_DeviceDefault_Dialog_NoActionBar)
                .setTitle(LangKit.t("添加容器"))
                .setView(et)
                .setNegativeButton(LangKit.t("取消"), null)
                .setPositiveButton(LangKit.t("确定"),
                        new DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(DialogInterface d, int w) {
                                String nm = et.getText() == null ? ""
                                        : et.getText().toString().trim();
                                String key = AppRepo.createFolder(pageIdx, nm);
                                if (toMove != null) {
                                    AppRepo.moveIntoFolder(tc, pageIdx, key,
                                            toMove.key, Prefs.matrixRows(),
                                            Prefs.matrixCols());
                                }
                                changed();
                            }
                        }).show();
        // v360: 窗口底用常规弹窗底, 只把 取消/确定 选项上莫奈色
        Palette.applyDialogSurface(nd);
        monetDialogButtons(nd, tc);
    }

    /** 改名文件夹 */
    private void renameFolder(final AppRepo.Item it) {
        final Context tc = getContext();
        final String fid = it.key.startsWith("f:") ? it.key.substring(2) : it.key;
        final EditText et = new EditText(tc);
        et.setSingleLine(true);
        et.setText(Prefs.folderName(fid));
        et.setTextColor(Palette.isSystemDark(tc) ? 0xFFF2F5F9 : 0xFF16191D);
        // v361: 标题改 "修改名称"; 取消 / 确定 各一枚圆角蒙版 + 莫奈取色
        boolean darkR = false;
        try {
            darkR = Palette.isSystemDark(tc);
        } catch (Throwable t) {
            darkR = false;
        }
        final boolean darkRf = darkR;
        LinearLayout root = new LinearLayout(tc);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(8), dp(16), dp(6));
        root.addView(et, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        int accR = 0xFF3F86D6;
        try {
            accR = Palette.monetAccent(tc);
        } catch (Throwable t) {
            accR = 0xFF3F86D6;
        }
        LinearLayout rbar = new LinearLayout(tc);
        rbar.setOrientation(LinearLayout.HORIZONTAL);
        rbar.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        final TextView rCancel = Widgets.text(tc, LangKit.t("取消"), 14,
                accR, true);
        rCancel.setGravity(Gravity.CENTER);
        rCancel.setPadding(dp(16), dp(8), dp(16), dp(8));
        // v361: 蒙版撤除 —— 只留文字
        final TextView rOk = Widgets.text(tc, LangKit.t("确定"), 14,
                accR, true);
        rOk.setGravity(Gravity.CENTER);
        rOk.setPadding(dp(16), dp(8), dp(16), dp(8));

        rbar.addView(rCancel, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams rOkLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        rOkLp.leftMargin = dp(8);
        rbar.addView(rOk, rOkLp);
        LinearLayout.LayoutParams rbarLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        rbarLp.topMargin = dp(10);
        root.addView(rbar, rbarLp);
        final android.app.AlertDialog rd = new android.app.AlertDialog.Builder(tc,
                android.R.style.Theme_DeviceDefault_Dialog_NoActionBar)
                .setTitle(LangKit.t("修改名称"))
                .setView(root)
                .create();
        rCancel.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                try {
                    rd.dismiss();
                } catch (Throwable t) {
                    // 不崩
                }
            }
        });
        rOk.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                Prefs.folderName(fid, et.getText() == null ? ""
                        : et.getText().toString().trim());
                changed();
                try {
                    rd.dismiss();
                } catch (Throwable t) {
                    // 不崩
                }
            }
        });
        rd.show();
        Palette.applyDialogSurface(rd);
    }


    private void showMenu(final AppRepo.Item it) {
        showMenu(it, page);
    }

    private void showMenu(final AppRepo.Item it, int pageIdx) {
        showMenu(it, pageIdx, null, null);
    }

    /**
     * v360: 容器内子项在同一套菜单里编辑 —— 选项与该项在页面上时一致,
     * 只把末栏「从列表移除」换成「从容器移除」(只脱离容器, 不删页项)。
     *
     * @param inFolder 非空 = 该项此刻在容器里 (取值即容器项)
     * @param boxDlg   容器窗口 (移除后关掉它, 让页面重排出新布局)
     */
    private void showMenu(final AppRepo.Item it, int pageIdx,
                          final AppRepo.Item inFolder,
                          final android.app.AlertDialog boxDlg) {
        menuPage = pageIdx;
        // v360: 文件夹项 = 自己的一套选项 (夹子的名/收项/解散)
        if (it != null && it.kind == AppRepo.KIND_FOLDER) {
            showFolderMenu(it, pageIdx);
            return;
        }
        // v25: 菜单去 "应用信息" —— 修改名称/文本前景/选择前景/获取前景/
        // 清除前景 (应用与快捷方式同一套);
        // v39: 网址/浏览器书签项在 修改名称 下加 "替换网址"
        // v41: 网址/书签项的 修改名称 / 网址描述 / 替换网址 收进 "网址详情";
        // "从列表移除" 整体移除 (删除 = 编辑态长按拖入设定面板)
        // v46: 弹窗「搜索」方框与「舷窗—搜索」入口按反馈移除
        // v114: 按反馈 移除 "桌面捷径" 项 (v113 曾加 requestPinShortcut
        // 送桌面; 反馈指向的实为 添加窗口缺桌面快捷方式, 本项撤除)
        final String fk = AppRepo.fgKeyOf(it);
        final boolean hasUrl = AppRepo.isWebItem(it);
        java.util.ArrayList<String> rows = new java.util.ArrayList<String>();
        // v77: 应用详情 (系统应用信息面板) —— 置于 修改名称/网址详情 上层
        if (it.pkg != null && it.pkg.length() > 0) {
            rows.add(LangKit.t("应用详情"));
        }
        if (hasUrl) {
            rows.add(LangKit.t("网址详情"));
        } else {
            rows.add(LangKit.t("修改名称"));
        }
        // v398: 文件项 (导入的本地文件) 加「打开方式」—— 交给系统的选择器,
        // 由用户自己挑用哪个应用打开, 不再只有导入时钉死的那一个
        if (it.kind == AppRepo.KIND_INTENT && it.launch != null
                && it.launch.getData() != null && !hasUrl
                && !isHttpUri(it.launch.getData())) {
            rows.add(LangKit.t("打开方式"));
        }
        // v143: 撤 v141 的「信息流深链」入口 (反馈 "去掉添加的信息流深链")
        // v58: 已有前景 = 「清除前景」替换 文本/选择/获取前景 三项
        // (清除后三项入口回归); 无前景 = 三项前景入口
        // 前景: 已有前景 = 「清除前景」, 否则「选择前景」;
        // 「生成前景」整条撤除 (连出双重前景, 按反馈移除)
        if (AppRepo.hasForeground(it)) {
            rows.add(LangKit.t("清除前景"));
        } else {
            rows.add(LangKit.t("选择前景"));
        }
        // v360: 编辑态不再给「转为容器」—— 建容器改走列表末尾的 "+" 占位
        // (点它 = 添加捷径 / 添加容器)
        // v50: 恢复「从列表移除」选项栏 (删除不再走 拖入设定面板)
        // v360: 容器内的项改成「从容器移除」—— 只脱离容器
        rows.add(LangKit.t(inFolder == null ? "从列表移除" : "从容器移除"));
        final String[] items = rows.toArray(new String[rows.size()]);
        final String name = it.label != null && it.label.length() > 0
                ? it.label : LangKit.t("未命名项");
        // 自绘标题行: 名称 (v46: 搜索方框按反馈移除)
        final Context tc = getContext();
        LinearLayout titleRow = new LinearLayout(tc);
        titleRow.setOrientation(LinearLayout.HORIZONTAL);
        titleRow.setGravity(Gravity.CENTER_VERTICAL);
        titleRow.setPadding(dp(16), dp(2), dp(16), dp(2));
        final TextView nameTv = new TextView(tc);
        nameTv.setText(name);
        nameTv.setTextSize(17);
        nameTv.setSingleLine(true);
        nameTv.setEllipsize(android.text.TextUtils.TruncateAt.END);
        nameTv.setIncludeFontPadding(false);
        titleRow.addView(nameTv, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        final android.app.AlertDialog menuDlg = new android.app.AlertDialog.Builder(
                tc, android.R.style.Theme_DeviceDefault_Dialog_NoActionBar)
                .setCustomTitle(titleRow)
                // v75: setItems 行字色随 ROM 主题, 个别机型白字白底不可见
                // —— 改 setAdapter 自管行 (字色/字体逐次着色, 回收安全)
                .setAdapter(Palette.dialogListAdapter(tc, items),
                        new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int w) {
                        String sel = items[w];
                        if (LangKit.t("应用详情").equals(sel)) {
                            try {
                                android.content.Intent ai = new android.content.Intent(
                                        android.provider.Settings
                                                .ACTION_APPLICATION_DETAILS_SETTINGS,
                                        android.net.Uri.fromParts("package",
                                                it.pkg, null));
                                ai.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK);
                                tc.startActivity(ai);
                            } catch (Throwable tAi) {
                                Toast.makeText(tc,
                                        LangKit.t("无法打开应用详情"),
                                        Toast.LENGTH_SHORT).show();
                            }
                            try {
                                d.dismiss();
                            } catch (Throwable tDm0) {
                                // 不崩
                            }
                        } else if (LangKit.t("网址详情").equals(sel)) {
                            showWebDetails(it);
                        } else if (LangKit.t("打开方式").equals(sel)) {
                            try {
                                d.dismiss();
                            } catch (Throwable tDm4) {
                                // 不崩
                            }
                            openWithItem(it);
                        } else if (LangKit.t("修改名称").equals(sel)) {
                            renameItem(it);
                        } else if (LangKit.t("选择前景").equals(sel)) {
                            chooseForegroundFromUrl(it, fk);
                        } else if (LangKit.t("清除前景").equals(sel)) {
                            Prefs.foreground(fk, null);
                            AppRepo.clearIconCache();
                            changed();
                        } else if (LangKit.t("从容器移除").equals(sel)) {
                            // v360: 只从容器里摘出, 页项保留
                            try {
                                d.dismiss();
                            } catch (Throwable tDm2) {
                                // 不崩
                            }
                            AppRepo.ejectFromFolder(menuPage, inFolder.key,
                                    it.key);
                            // 摘空了就让它自己从面板消失
                            pruneEmptyFolders();
                            try {
                                if (boxDlg != null) {
                                    boxDlg.dismiss();
                                }
                            } catch (Throwable tDm3) {
                                // 不崩
                            }
                            changed();
                        } else if (LangKit.t("从列表移除").equals(sel)) {
                            // v50: 菜单删除 (与旧拖删同一提交链)
                            // v62: 先播 图标 裂开—破碎—碎片—消失 动画
                            // (约 1.15s), 动画收尾再走原提交链; 找不到
                            // 可见格子 (轮盘引擎/已滚出视口) 时直接删除
                            try {
                                d.dismiss();
                            } catch (Throwable tDm) {
                                // 不崩
                            }
                            // v78: 按反馈取消 "已移除 xx" 提示
                            playRemoveAnimation(tc, it, new Runnable() {
                                @Override
                                public void run() {
                                    AppRepo.removeItem(tc, menuPage, it.key,
                                            Prefs.matrixRows(),
                                            Prefs.matrixCols());
                                    // v78: 按反馈取消 "已移除 xx" 提示
                                    changed();
                                }
                            });
                        }
                    }
                })
                .create();
        menuDlg.show();
        // 标题行字色按弹窗实际底色 (与 applyDialogInkPublic 同口径)
        boolean darkV = false;
        try {
            darkV = Palette.isDialogDark(menuDlg);
        } catch (Throwable t) {
            darkV = false;
        }
        final boolean dark = darkV;
        nameTv.setTextColor(dark ? 0xFFF2F5F9 : 0xFF16191D);
        nameTv.setTypeface(FontKit.current(tc),
                android.graphics.Typeface.BOLD);
        // v52: 改名/描述/换址确认后即时回填仍开着的菜单标题
        registerDialogRefresher(menuDlg, new Runnable() {
            @Override
            public void run() {
                String fresh = AppRepo.liveLabelOf(it);
                nameTv.setText(fresh != null && fresh.length() > 0
                        ? fresh : LangKit.t("未命名项"));
            }
        });
        // v49: 名称栏与选项栏首字符纵向对齐 —— 各 ROM 弹窗列表项左内边距
        // 不一 (listPreferredItemPaddingLeft 随主题变), 固定 16dp 不保证
        // 对齐; 展示后实测首个选项的文字起点, 差值回填标题行内边距
        nameTv.post(new Runnable() {
            @Override
            public void run() {
                try {
                    android.widget.ListView lv = menuDlg.getListView();
                    if (lv == null || lv.getChildCount() <= 0) {
                        return;
                    }
                    View it0 = lv.getChildAt(0);
                    TextView tv0 = it0 instanceof TextView ? (TextView) it0
                            : null;
                    if (tv0 == null && it0 instanceof ViewGroup) {
                        ViewGroup vg = (ViewGroup) it0;
                        for (int i = 0; i < vg.getChildCount(); i++) {
                            View cv = vg.getChildAt(i);
                            if (cv instanceof TextView) {
                                tv0 = (TextView) cv;
                                break;
                            }
                        }
                    }
                    if (tv0 == null) {
                        return;
                    }
                    int[] a = new int[2];
                    int[] b = new int[2];
                    tv0.getLocationOnScreen(a);
                    nameTv.getLocationOnScreen(b);
                    int delta = (a[0] + tv0.getPaddingLeft())
                            - (b[0] + nameTv.getPaddingLeft());
                    if (delta != 0) {
                        int np = Math.max(dp(4),
                                titleRow.getPaddingLeft() + delta);
                        titleRow.setPadding(np, dp(2), dp(16), dp(2));
                    }
                } catch (Throwable tA) {
                    // 不崩
                }
            }
        });
    }

    /**
     * 网址详情 (v41): 网址/浏览器书签项的 修改名称 / 网址描述 (附带网址
     * 名称) / 替换网址 三项集中于此 (选项窗口不再平铺); v45: 修改名称
     * 移到最上 (网址描述之上)。
     */
    private void showWebDetails(final AppRepo.Item it) {
        final Context c = getContext();
        final String url = AppRepo.webUrlOf(it);
        if (url == null) {
            return;
        }
        final String name = it.label != null && it.label.length() > 0
                ? it.label : AppRepo.defaultWebName(url);
        final String desc = AppRepo.itemDescOf(it);
        LinearLayout root = new LinearLayout(c);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(14), dp(2), dp(14), dp(2));
        java.util.ArrayList<TextView> inkTitle = new java.util.ArrayList<TextView>();
        java.util.ArrayList<TextView> inkSub = new java.util.ArrayList<TextView>();
        root.addView(detailRow(c, LangKit.t("修改名称"), it.label != null ? it.label : "",
                new Runnable() {
                    @Override
                    public void run() {
                        renameItem(it);
                    }
                }, inkTitle, inkSub));
        // v52: 行副标题引用留存 (改名/描述确认后即时回填, 不再关掉重开)
        final TextView nameSub = inkSub.get(inkSub.size() - 1);
        root.addView(detailRow(c, LangKit.t("网址描述"),
                // v52: 不再把 网址名称 拼在描述最前 (旧版 "象棋：免费在线…"
                // 名称串进行首) —— 只显纯描述, 无描述时显示暂无提示
                desc.length() > 0 ? desc
                        : LangKit.t("暂无描述 (可手动填写)"),
                new Runnable() {
                    @Override
                    public void run() {
                        editWebDesc(it, name, url, desc);
                    }
                }, inkTitle, inkSub));
        final TextView descSub = inkSub.get(inkSub.size() - 1);
        root.addView(detailRow(c, LangKit.t("替换网址"),
                // v62: 显示用精简式 (去 https:// / www. / 尾 /; 追踪参数
                // 已在入库/启动链剥除)
                AppRepo.simplifyUrl(url), new Runnable() {
            @Override
            public void run() {
                replaceUrl(it);
            }
        }, inkTitle, inkSub));
        ScrollView sc = new ScrollView(c);
        sc.addView(root, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        final android.app.AlertDialog dlg = new android.app.AlertDialog.Builder(
                c, android.R.style.Theme_DeviceDefault_Dialog_NoActionBar)
                .setTitle(LangKit.t("网址详情"))
                .setView(sc)
                // v363: 去掉"关闭"选项 —— 点面板外/返回键收起
                .create();
        dlg.show();
        // v199: 标题上墨 (framework 标题 id 取不到时按文本兜底)
        Palette.applyDialogTitleInk(dlg, LangKit.t("网址详情"));
        // v41: 自绘行按弹窗实际底色取字色 (与 applyDialogInkPublic 同口径)
        boolean dark = false;
        try {
            dark = Palette.isDialogDark(dlg);
        } catch (Throwable t) {
            dark = false;
        }
        // v364: 三栏行标题/当前值 回常规字色 (莫奈取色改落到点开后的
        // 弹窗按钮 取消/重设/确认 上, 反馈 "应该是点开后的弹窗选项")
        for (TextView tv : inkTitle) {
            tv.setTextColor(dark ? 0xFFF2F5F9 : 0xFF16191D);
            tv.setTypeface(FontKit.current(c));
        }
        for (TextView tv : inkSub) {
            tv.setTextColor(dark ? 0xFF9AA3AD : 0xFF7A848E);
            tv.setTypeface(FontKit.current(c));
        }
        // v52: 改名/描述确认后即时回填仍开着的详情行 (下方菜单标题同步)
        registerDialogRefresher(dlg, new Runnable() {
            @Override
            public void run() {
                nameSub.setText(AppRepo.liveLabelOf(it));
                String d2 = AppRepo.itemDescOf(it);
                descSub.setText(d2 != null && d2.length() > 0 ? d2
                        : LangKit.t("暂无描述 (可手动填写)"));
            }
        });
    }

    /** 详情行: 属名 + 副标题 (当前值), 整行可点 */
    private View detailRow(Context c, String title, String sub, Runnable act,
                           java.util.ArrayList<TextView> inkTitle,
                           java.util.ArrayList<TextView> inkSub) {
        LinearLayout row = new LinearLayout(c);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(dp(10), dp(9), dp(10), dp(9));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(5);
        lp.bottomMargin = dp(2);
        row.setLayoutParams(lp);
        GradientDrawable g = new GradientDrawable();
        g.setColor(0x0D000000);
        g.setCornerRadius(dp(10));
        row.setBackground(g);
        TextView t1 = Widgets.text(c, title, 13.5f, 0xFF16191D, true);
        TextView t2 = Widgets.text(c, sub, 11, 0xFF7A848E, false);
        t2.setPadding(0, dp(3), 0, 0);
        row.addView(t1);
        row.addView(t2);
        inkTitle.add(t1);
        inkSub.add(t2);
        row.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                act.run();
            }
        });
        return row;
    }

    /**
     * 网址描述编辑 (v41; v64 移除 AI 生成): 手动填写/修改一句 ≤120 字描述,
     * 确认即落盘 (空 = 清除描述; v80 尾句号统一剥除)。
     */
    private void editWebDesc(final AppRepo.Item it, final String site,
                             final String url, final String curDesc) {
        final Context c = getContext();
        final android.widget.EditText et = new android.widget.EditText(c);
        et.setGravity(Gravity.TOP);
        et.setMinLines(2);
        et.setMaxLines(4);
        et.setInputType(android.text.InputType.TYPE_CLASS_TEXT
                | android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        et.setHint(LangKit.t("一句不超过 120 字的网站描述"));
        et.setText(curDesc == null ? "" : curDesc);
        et.setSelection(et.getText().length());
        LinearLayout root = new LinearLayout(c);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(8), dp(16), dp(2));
        root.addView(et, new LinearLayout.LayoutParams(
                LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        final TextView tip = Widgets.text(c,
                LangKit.t("手动填写一句不超过 120 字的网站描述"), 10.5f,
                0xFF7A848E, false);
        tip.setPadding(0, dp(6), 0, 0);
        root.addView(tip, new LinearLayout.LayoutParams(
                LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        final android.app.AlertDialog dlg = new android.app.AlertDialog.Builder(
                c, android.R.style.Theme_DeviceDefault_Dialog_NoActionBar)
                .setTitle(LangKit.f("网址描述 · {0}", site))
                .setView(root)
                .create();
        LinearLayout btns = new LinearLayout(c);
        btns.setOrientation(LinearLayout.HORIZONTAL);
        btns.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        blp.topMargin = dp(12);
        root.addView(btns, blp);
        btns.addView(dialogBtn(LangKit.t("取消"), new Runnable() {
            @Override
            public void run() {
                dlg.dismiss();
            }
        }));
        btns.addView(dialogBtn(LangKit.t("重设"), new Runnable() {
            @Override
            public void run() {
                // v363: 重设 = 移除旧文本 → 重新抓原文 (英文) → 翻译 → 回填
                // 过程不弹提示 (只有识别不出才提示)
                final String keep = et.getText().toString();
                et.setText("");
                AppRepo.resetWebDescAsync(c, it.key, url, new AppRepo.DescDone() {
                    @Override
                    public void done(final String desc) {
                        et.post(new Runnable() {
                            @Override
                            public void run() {
                                if (desc != null && desc.length() > 0) {
                                    et.setText(desc);
                                    et.setSelection(et.getText().length());
                                } else {
                                    et.setText(keep);
                                    et.setSelection(et.getText().length());
                                    tip.setText(LangKit.t("没识别出描述, 请手动填写"));
                                }
                                changed();
                                refreshOpenDialogs();
                            }
                        });
                    }
                });
            }
        }));
        btns.addView(dialogBtn(LangKit.t("确认"), new Runnable() {
            @Override
            public void run() {
                String s = et.getText().toString().trim();
                // v80: 尾句号统一剥除 (与自动识别同口径)
                s = AppRepo.trimTailPeriod(s);
                Prefs.setItemDesc(it.key, s.length() == 0 ? null : s);
                dlg.dismiss();
                changed();
                // v52: 仍开着的 网址详情行/菜单标题 即时回填新描述
                refreshOpenDialogs();
            }
        }));
        dlg.show();
        PageStrip.applyDialogInkPublic(dlg, et);
        try {
            boolean dark = Palette.isDialogDark(dlg);
            tip.setTextColor(dark ? 0xFF9AA3AD : 0xFF7A848E);
        } catch (Throwable t) {
            // 不崩
        }
    }

    /**
     * 替换网址 (v39): 保留 名称/图标/描述位置, 换指向网址; 成功后重新
     * 抓取该网站的 描述 + 图标。w: 网页项直接换 URL; i: 浏览器书签项
     * 保留意图其它字段, 只换 data。
     */
    private void replaceUrl(final AppRepo.Item it) {
        final String oldUrl = AppRepo.webUrlOf(it);
        if (oldUrl == null) {
            return;
        }
        final android.widget.EditText et = new android.widget.EditText(getContext());
        et.setSingleLine(true);
        et.setInputType(android.text.InputType.TYPE_TEXT_VARIATION_URI);
        et.setText(oldUrl);
        et.setSelection(et.getText().length());
        LinearLayout root = new LinearLayout(getContext());
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(8), dp(16), dp(2));
        root.addView(et, new LinearLayout.LayoutParams(
                LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        TextView tip = Widgets.text(getContext(),
                LangKit.t("保留名称与图标, 自动重新识别网站描述"), 11, 0xFF7A848E, false);
        tip.setPadding(0, dp(6), 0, 0);
        root.addView(tip, new LinearLayout.LayoutParams(
                LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        final android.app.AlertDialog dlg = new android.app.AlertDialog.Builder(
                getContext(), android.R.style.Theme_DeviceDefault_Dialog_NoActionBar)
                .setTitle(LangKit.t("替换网址"))
                .setView(root)
                .create();
        LinearLayout btns = new LinearLayout(getContext());
        btns.setOrientation(LinearLayout.HORIZONTAL);
        btns.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        blp.topMargin = dp(12);
        root.addView(btns, blp);
        btns.addView(dialogBtn(LangKit.t("取消"), new Runnable() {
            @Override
            public void run() {
                dlg.dismiss();
            }
        }));
        btns.addView(dialogBtn(LangKit.t("确认"), new Runnable() {
            @Override
            public void run() {
                String u = et.getText().toString().trim();
                if (u.length() == 0) {
                    Toast.makeText(getContext(), LangKit.t("请输入网址"),
                            Toast.LENGTH_SHORT).show();
                    return;
                }
                if (!u.startsWith("http://") && !u.startsWith("https://")) {
                    u = "https://" + u;
                }
                // v62: 精简网址 (剥追踪参数/尾斜杠)
                u = AppRepo.stripTracking(u);
                if (u.equals(oldUrl)) {
                    dlg.dismiss();
                    return;
                }
                String newKey;
                int bar = it.key.indexOf('|');
                String namePart = bar > 2
                        ? it.key.substring(2, bar)
                        : (it.label != null ? it.label : LangKit.t("网站"));
                namePart = namePart.replace('|', '/').replace('\n', ' ');
                if (it.kind == AppRepo.KIND_WEB) {
                    newKey = "w:" + namePart + "|" + u;
                } else {
                    try {
                        Intent ni = new Intent(it.launch);
                        ni.setData(Uri.parse(u));
                        newKey = "i:" + namePart + "|" + ni.toUri(0);
                    } catch (Throwable t) {
                        Toast.makeText(getContext(), LangKit.t("网址无法解析"),
                                Toast.LENGTH_SHORT).show();
                        return;
                    }
                }
                if (AppRepo.anyPageHas(newKey)) {
                    Toast.makeText(getContext(), LangKit.t("该网址已在列表中"),
                            Toast.LENGTH_SHORT).show();
                    return;
                }
                boolean ok = AppRepo.replaceItemKey(getContext(),
                        menuPage, it.key, newKey);
                if (!ok) {
                    Toast.makeText(getContext(), LangKit.t("替换失败 (或该网址已在本页)"),
                            Toast.LENGTH_SHORT).show();
                    return;
                }
                dlg.dismiss();
                // 图标 + 前景 跟着旧键名搬到新键名 —— 只换指向, 外观不动
                AppRepo.carryWebArtifacts(getContext(), it.key, newKey);
                AppRepo.invalidate();
                changed();
                refreshOpenDialogs();
                Toast.makeText(getContext(), LangKit.t("已替换网址"),
                        Toast.LENGTH_SHORT).show();
            }
        }));
        dlg.show();
        PageStrip.applyDialogInkPublic(dlg, et);
    }

    /**
     * 修改名称 (v25): 去 "清空" 项; 确认即落盘 —— 空文本也支持
     * (确认后只显图标不显名牌); "重设" = 恢复默认名。
     */
    private void renameItem(final AppRepo.Item it) {
        final android.widget.EditText et = new android.widget.EditText(getContext());
        et.setSingleLine(true);
        et.setHint(LangKit.t("留空 = 只显图标"));
        et.setText(it.label);
        et.setSelection(et.getText().length());
        LinearLayout root = new LinearLayout(getContext());
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(8), dp(16), dp(2));
        root.addView(et, new LinearLayout.LayoutParams(
                LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        LinearLayout btns = new LinearLayout(getContext());
        btns.setOrientation(LinearLayout.HORIZONTAL);
        btns.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        blp.topMargin = dp(12);
        root.addView(btns, blp);
        final android.app.AlertDialog dlg = new android.app.AlertDialog.Builder(
                getContext(), android.R.style.Theme_DeviceDefault_Dialog_NoActionBar)
                .setTitle(LangKit.t("修改名称"))
                .setView(root)
                .create();
        boolean hasOverride = false;
        try {
            hasOverride = Prefs.hasItemLabel(it.key);
        } catch (Throwable t) {
            // 不崩
        }
        // 重设: 已有改名时显示在最左 (恢复默认名)
        if (hasOverride) {
            btns.addView(dialogBtn(LangKit.t("重设"), new Runnable() {
                @Override
                public void run() {
                    Prefs.setItemLabel(it.key, null);
                    dlg.dismiss();
                    changed();
                    refreshOpenDialogs();
                }
            }));
        }
        btns.addView(dialogBtn(LangKit.t("取消"), new Runnable() {
            @Override
            public void run() {
                dlg.dismiss();
            }
        }));
        btns.addView(dialogBtn(LangKit.t("确认"), new Runnable() {
            @Override
            public void run() {
                // v25: 空文本也落盘 (名称支持空文本显示); 重设 = null
                Prefs.setItemLabel(it.key, et.getText().toString().trim());
                dlg.dismiss();
                changed();
                // v52: 仍开着的 菜单标题/网址详情行 即时回填新名
                refreshOpenDialogs();
            }
        }));
        dlg.show();
        // v26: 弹窗底色判暗 -> 输入框黑底白字恒可读 (修 暗色模式黑字不可见)
        PageStrip.applyDialogInkPublic(dlg, et);
    }

    /** 对话框按钮 (统一胶囊样式) */
    private TextView dialogBtn(String text, final Runnable act) {
        TextView tv = new TextView(getContext());
        tv.setText(text);
        tv.setTextSize(13);
        tv.setPadding(dp(12), dp(7), dp(12), dp(7));
        // v364: 弹窗按钮 (取消/重设/确认) 取莫奈色 —— 旧版恒系统蓝
        int acc = 0xFF3F86D6;
        try {
            acc = Palette.monetAccent(getContext());
        } catch (Throwable tA) {
            acc = 0xFF3F86D6;
        }
        tv.setTextColor(acc | 0xFF000000);
        GradientDrawable g = new GradientDrawable();
        g.setColor((acc & 0x00FFFFFF) | 0x1E000000);
        g.setCornerRadius(dp(10));
        tv.setBackground(g);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        lp.rightMargin = dp(8);
        tv.setLayoutParams(lp);
        tv.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                act.run();
            }
        });
        return tv;
    }

    /** 菜单作用的页 (轮盘编辑态复用同一套选项; 默认当前页) */
    private int menuPage;


    public void changed() {
        if (cb != null) {
            cb.onAppsChanged();
        }
    }

    /**
     * v360: 容器被清空 (最后一项被摘出/移走) 后自动从本页消失 —— 扫各页
     * 键表里的 f: 项, 没有子项的直接解散 (连同容器名一起清掉), 页面重排。
     * 只读 Prefs 的页键表, 不走 pageItems (后者对空页会补默认预设)。
     */
    private void pruneEmptyFolders() {
        try {
            Context c = getContext();
            int pages = Prefs.pageCount();
            for (int p = 0; p < pages; p++) {
                String spec = Prefs.pageItems(p);
                if (spec == null || spec.trim().length() == 0) {
                    continue;
                }
                for (String ln : spec.split("\n")) {
                    String k = ln == null ? "" : ln.trim();
                    if (!k.startsWith("f:")) {
                        continue;
                    }
                    java.util.List<AppRepo.Item> kids =
                            AppRepo.folderItems(c, k);
                    if (kids == null || kids.isEmpty()) {
                        AppRepo.dissolveFolder(p, k);
                    }
                }
            }
        } catch (Throwable t) {
            // 扫不动不影响本次刷新
        }
    }

    // ================= v52: 已开弹窗即时刷新 =================

    /** 仍开着的弹窗回填器 (改名/描述/换址确认后 refreshOpenDialogs)
     *  —— 菜单标题、网址详情行 即时反映新值, 不再要关掉重开 */
    private final java.util.ArrayList<Runnable> dialogRefreshers =
            new java.util.ArrayList<Runnable>();

    /** 登记回填器; 弹窗关闭 (任何途径) 自动注销 */
    private void registerDialogRefresher(final android.app.Dialog dlg,
                                         final Runnable r) {
        dialogRefreshers.add(r);
        dlg.setOnDismissListener(new DialogInterface.OnDismissListener() {
            @Override
            public void onDismiss(DialogInterface d) {
                dialogRefreshers.remove(r);
            }
        });
    }

    /** 回填所有仍开着的弹窗 (倒序, 异常项即弃) */
    private void refreshOpenDialogs() {
        for (int i = dialogRefreshers.size() - 1; i >= 0; i--) {
            Runnable r = dialogRefreshers.get(i);
            try {
                r.run();
            } catch (Throwable t) {
                dialogRefreshers.remove(i);
            }
        }
    }

    // ================= 编辑态拖动 (长按 = 拖起; 页内排序 / 分页栏跨页) =================

    private AppRepo.Item dragItem;
    private View dragCell;
    private ImageView dragGhost;
    private float dragPX;
    private float dragPY;

    /** 单格内图标本体 (递归找 ImageView; 幽灵与列表渲染同源, 不再是暗淡圆点) */
    private ImageView cellIconView(View root) {
        try {
            if (root instanceof ImageView) {
                return (ImageView) root;
            }
            if (root instanceof ViewGroup) {
                ViewGroup g = (ViewGroup) root;
                for (int i = 0; i < g.getChildCount(); i++) {
                    ImageView iv = cellIconView(g.getChildAt(i));
                    if (iv != null) {
                        return iv;
                    }
                }
            }
        } catch (Throwable t) {
            // 不崩
        }
        return null;
    }

    /** v360: 选项文字的莫奈色 (浅色底上过亮的强调色压深一档, 保证可读) */
    private int optionAccent(Context c) {
        int acc = 0xFF3F86D6;
        try {
            acc = Palette.monetAccent(c);
            if (Palette.luminance(acc) > 0.62f) {
                acc = Palette.deepen(acc, 0.78f, 0.92f);
            }
        } catch (Throwable t) {
            acc = 0xFF3F86D6;
        }
        return acc;
    }

    /** v360: 弹窗列表行 = 莫奈选项色 (窗口底仍是常规弹窗底) */
    private android.widget.ListAdapter monetListAdapter(final Context c,
                                                        final String[] items) {
        final int acc = optionAccent(c);
        return new android.widget.ArrayAdapter<String>(c,
                android.R.layout.simple_list_item_1, items) {
            @Override
            public View getView(int position, View convertView, ViewGroup parent) {
                View v = super.getView(position, convertView, parent);
                try {
                    TextView tv = (TextView) v.findViewById(
                            android.R.id.text1);
                    if (tv != null) {
                        tv.setTextColor(acc);
                    }
                } catch (Throwable t) {
                    // 不崩
                }
                return v;
            }
        };
    }

    /** v360: 弹窗底部按钮 = 莫奈选项色 */
    private void monetDialogButtons(android.app.AlertDialog d, Context c) {
        try {
            int acc = optionAccent(c);
            android.widget.Button pos = d.getButton(
                    android.app.AlertDialog.BUTTON_POSITIVE);
            if (pos != null) {
                pos.setTextColor(acc);
            }
            android.widget.Button neg = d.getButton(
                    android.app.AlertDialog.BUTTON_NEGATIVE);
            if (neg != null) {
                neg.setTextColor(acc);
            }
        } catch (Throwable t) {
            // 不崩
        }
    }

    /** v360: 容器标题行的小铅笔 (改容器名) —— 代码画的斜置笔形, 随墨色 */
    private Drawable pencilDrawable(int color) {
        try {
            int n = 48;
            android.graphics.Bitmap bm = android.graphics.Bitmap.createBitmap(
                    n, n, android.graphics.Bitmap.Config.ARGB_8888);
            android.graphics.Canvas cv = new android.graphics.Canvas(bm);
            android.graphics.Paint p = new android.graphics.Paint(
                    android.graphics.Paint.ANTI_ALIAS_FLAG);
            p.setColor(color);
            p.setStyle(android.graphics.Paint.Style.FILL);
            android.graphics.Path body = new android.graphics.Path();
            body.moveTo(13f, 36f);
            body.lineTo(31f, 18f);
            body.lineTo(37f, 24f);
            body.lineTo(19f, 42f);
            body.close();
            cv.drawPath(body, p);
            android.graphics.Path nib = new android.graphics.Path();
            nib.moveTo(13f, 36f);
            nib.lineTo(19f, 42f);
            nib.lineTo(9f, 45f);
            nib.close();
            cv.drawPath(nib, p);
            android.graphics.Path cap = new android.graphics.Path();
            cap.moveTo(31f, 18f);
            cap.lineTo(35f, 14f);
            cap.lineTo(41f, 20f);
            cap.lineTo(37f, 24f);
            cap.close();
            cv.drawPath(cap, p);
            return new android.graphics.drawable.BitmapDrawable(
                    getResources(), bm);
        } catch (Throwable t) {
            return null;
        }
    }

    /** v360: "+" 与容器 弹窗沿用莫奈取色 —— 在通用弹窗底色上再揉进强调色,
     *  与设定面板同色系 (原先中性灰, 与面板脱节) */
    private void applyMonetDialog(final android.app.Dialog d, final Context c) {
        Palette.applyDialogSurface(d);
        try {
            android.view.Window w = d.getWindow();
            if (w == null) {
                return;
            }
            int surf = Palette.monetContainer(c);
            int acc = Palette.monetAccent(c);
            boolean dark = Palette.isSystemDark(c);
            int tinted = Palette.blend(surf, acc, dark ? 0.22f : 0.30f);
            GradientDrawable g = new GradientDrawable();
            g.setColor(tinted);
            g.setCornerRadius(dp(16));
            w.setBackgroundDrawable(g);
        } catch (Throwable t) {
            // 不崩
        }
    }

    /** v360: 面板在屏幕上的矩形 (l,t,r,b); 取窗口根视图 = 面板本体 */
    private boolean panelRect(int[] out) {
        try {
            View root = getRootView();
            if (root == null || root.getWidth() <= 0 || root.getHeight() <= 0) {
                return false;
            }
            int[] loc = new int[2];
            root.getLocationOnScreen(loc);
            out[0] = loc[0];
            out[1] = loc[1];
            out[2] = loc[0] + root.getWidth();
            out[3] = loc[1] + root.getHeight();
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    /** v360: 把拖拽落点钳进面板, 拖到面板外也不移出/不顺位到外面 */
    private void clampToPanel() {
        int[] rc = new int[4];
        if (!panelRect(rc)) {
            return;
        }
        dragPX = Math.max(rc[0], Math.min(rc[2], dragPX));
        dragPY = Math.max(rc[1], Math.min(rc[3], dragPY));
    }

    /** 编辑态长按拖起: 图标本体幽灵随手指 (轻微浮动, 海拔高于面板恒可见);
     *  落点 = 设定面板 (删除) / 分页栏其他页签 (跨页) / 页内重排 */
    private void startDrag(final AppRepo.Item it, final View cell) {
        try {
            if (!(getContext() instanceof PanelActivity)) {
                return;
            }
            final PanelActivity act = (PanelActivity) getContext();
            // v40: 幽灵图 = 单格图标本体 (修 "拖拽的应用本体消失" —— 旧版
            // 幽灵海拔低于面板, 被半透明面板盖住只剩淡影)
            ImageView src = cellIconView(cell);
            Drawable d = src != null ? src.getDrawable() : null;
            if (d == null) {
                d = AppRepo.iconFor(getContext(), it, Prefs.iconStyle());
            }
            if (d == null) {
                return;
            }
            dragItem = it;
            dragCell = cell;
            // v27: 拖项手势优先于视口滚动 —— 挂起 ScrollView 的拦截
            try {
                vpScroll.requestDisallowInterceptTouchEvent(true);
            } catch (Throwable tig) {
                // 不崩
            }
            // v19: 拖拽本体离位 (原格隐藏, 幽灵随手指)
            cell.setAlpha(0.28f);
            cell.setVisibility(View.INVISIBLE);
            // v50: 幽灵尺寸 = 图标的实渲染宽 (与格内显示恒一致) —— 旧版
            // 回落值取 iconPx 原始档, 侧栏模式显示用 sideIconPx (更小),
            // 幽灵比格内图标大 ~1.4x ("拖拽的应用被放大" 观感的根因)
            int size = 0;
            if (src != null) {
                try {
                    size = src.getWidth();
                } catch (Throwable tWd) {
                    size = 0;
                }
            }
            if (size <= 0 && src != null && src.getLayoutParams() != null
                    && src.getLayoutParams().width > 0) {
                size = src.getLayoutParams().width;
            }
            if (size <= 0) {
                int iconPx = Math.max(dp(40), Math.round((dp(48)
                        + (dp(66) - dp(48)) * Prefs.ratioIcon() / 100f)));
                size = sideMode ? sideIconPx(iconPx) : iconPx;
            }
            dragGhost = act.beginDragGhost(d, size);
            int[] cl = new int[2];
            cell.getLocationOnScreen(cl);
            dragPX = cl[0] + cell.getWidth() / 2f;
            dragPY = cl[1] + cell.getHeight() / 2f;
            applyGhost();
            // v47: 拖拽幽灵不再放大 (原 1.06x 按反馈取消)
            // v40: 让位快照 + 缺口跟随交互
            snapSlots();
            cell.setOnTouchListener(new OnTouchListener() {
                @Override
                public boolean onTouch(View v, MotionEvent ev) {
                    int a = ev.getActionMasked();
                    if (a == MotionEvent.ACTION_MOVE) {
                        dragPX = ev.getRawX();
                        dragPY = ev.getRawY();
                        // v360: 拖拽不出面板 —— 幽灵与落点都钳在面板矩形内
                        clampToPanel();
                        applyGhost();
                        int hover = -1;
                        if (strip != null) {
                            hover = strip.pageIndexAtScreen(dragPX, dragPY);
                            strip.setHoverPage(hover == page ? -1 : hover);
                        }
                        // v47: 拖到分页栏不再弹放大镜, 由分页栏自身放大
                        // (PageStrip.setHoverPage 放大悬停页签)
                        // v40: 缺口跟随 —— 手指越过相邻格中心, 该格内容
                        // 平移让入缺口 (图二落图一本位), 网格布局恒保持
                        stepGapToward(dragPX, dragPY);
                        return true;
                    }
                    if (a == MotionEvent.ACTION_UP
                            || a == MotionEvent.ACTION_CANCEL) {
                        endDrag(a == MotionEvent.ACTION_UP);
                        return true;
                    }
                    return true;
                }
            });
        } catch (Throwable t) {
            endDrag(false);
        }
    }

    // v40: 让位交互快照 (视图 + 屏幕坐标 + 视图->数据映射)
    // 缺口跟随在 视图空间 进行 (纯几何, 不依赖数据映射);
    // 松手按最终缺口提交: 视图序读出数据序 -> 全量重写页项
    // (v76 起无镜像, 视图序 = 数据序)
    private View[] snapViews;
    private float[] snapX;
    private float[] snapY;
    private int[] snapData;      // 视图 k 所显数据序 (提交用)
    private int[] slotOf;        // 视图 k 的内容当前所在槽位 (视图序)
    private int gapV = -1;       // 缺口当前所在视图序 (拖项落点)
    private int snapDrag = -1;   // 拖项数据序
    /** v369: 末尾 "+添加" 占位格 —— 不参与让位/互换 (不是数据格) */
    private View addCellView;
    private int snapCount = 0;

    /** 拖拽起拍快照: 网格全部格视图 + 坐标 + 内容槽位表 */
    private void snapSlots() {
        try {
            java.util.ArrayList<View> vs = new java.util.ArrayList<View>();
            for (int r = 0; r < vpContent.getChildCount(); r++) {
                View row = vpContent.getChildAt(r);
                if (!(row instanceof ViewGroup)) {
                    continue;
                }
                ViewGroup g = (ViewGroup) row;
                for (int c = 0; c < g.getChildCount(); c++) {
                    vs.add(g.getChildAt(c));
                }
            }
            snapViews = vs.toArray(new View[vs.size()]);
            snapX = new float[snapViews.length];
            snapY = new float[snapViews.length];
            snapData = new int[snapViews.length];
            slotOf = new int[snapViews.length];
            gapV = -1;
            snapDrag = -1;
            snapCount = 0;
            int cols = Math.max(1, lastCols);
            for (int i = 0; i < snapViews.length; i++) {
                int[] sl = new int[2];
                snapViews[i].getLocationOnScreen(sl);
                snapX[i] = sl[0];
                snapY[i] = sl[1];
                // 视图 k (行主序) 所显数据序 (v77 七轮: 侧栏居右镜像时
                // 行内翻转, 其余恒等)
                int vr = i / cols;
                int vc = i % cols;
                snapData[i] = mirrored()
                        ? vr * cols + (cols - 1 - vc) : i;
                if (snapViews[i] == dragCell) {
                    gapV = i;
                    snapDrag = snapData[i];
                    slotOf[i] = -1;               // 拖项悬空 (幽灵随手指)
                } else {
                    slotOf[i] = i;
                }
                if (snapViews[i].getTag() != null) {
                    snapCount++;
                }
            }
        } catch (Throwable t) {
            snapViews = null;
        }
    }

    /** 槽位 s 的占用视图 (-1 = 缺口/无) */
    private int occupantOfSlot(int s) {
        if (slotOf == null) {
            return -1;
        }
        for (int v = 0; v < slotOf.length; v++) {
            if (slotOf[v] == s) {
                return v;
            }
        }
        return -1;
    }

    /** v67: 手指所在格 (格边界外扩 10dp; 多格重叠取中心最近; 无 = -1) */
    private int viewIndexAt(float rawX, float rawY) {
        if (snapViews == null) {
            return -1;
        }
        float pad = dp(10);
        int best = -1;
        long bd = Long.MAX_VALUE;
        for (int i = 0; i < snapViews.length; i++) {
            View v = snapViews[i];
            if (v == null) {
                continue;
            }
            if (rawX < snapX[i] - pad
                    || rawX > snapX[i] + v.getWidth() + pad
                    || rawY < snapY[i] - pad
                    || rawY > snapY[i] + v.getHeight() + pad) {
                continue;
            }
            float cx = snapX[i] + v.getWidth() / 2f;
            float cy = snapY[i] + v.getHeight() / 2f;
            long d = (long) ((rawX - cx) * (rawX - cx)
                    + (rawY - cy) * (rawY - cy));
            if (d < bd) {
                bd = d;
                best = i;
            }
        }
        return best;
    }

    /** 手指最近格 (全部格取屏幕中心最近; 空槽也算, 供追加到末尾) */
    private int nearestViewAt(float rawX, float rawY) {
        if (snapViews == null) {
            return -1;
        }
        int best = -1;
        long bd = Long.MAX_VALUE;
        for (int i = 0; i < snapViews.length; i++) {
            View v = snapViews[i];
            if (v == null || v == addCellView) {
                continue;
            }
            float cx = snapX[i] + v.getWidth() / 2f;
            float cy = snapY[i] + v.getHeight() / 2f;
            long d = (long) ((rawX - cx) * (rawX - cx)
                    + (rawY - cy) * (rawY - cy));
            if (d < bd) {
                bd = d;
                best = i;
            }
        }
        return best;
    }

    /**
     * 手指是否已越过目标格中心 (沿 缺口->目标 的主导轴; "图二中心到右侧
     * 部位" 触发): 横向差 >= 纵向差 = 横轴判定, 否则纵轴 —— 斜向拖动亦正确。
     */
    private boolean crossedCenter(int a, int b, float rawX, float rawY) {
        try {
            View va = snapViews[a];
            View vb = snapViews[b];
            float acx = snapX[a] + va.getWidth() / 2f;
            float acy = snapY[a] + va.getHeight() / 2f;
            float bcx = snapX[b] + vb.getWidth() / 2f;
            float bcy = snapY[b] + vb.getHeight() / 2f;
            float dx = bcx - acx;
            float dy = bcy - acy;
            if (Math.abs(dx) >= Math.abs(dy)) {
                float dir = dx >= 0f ? 1f : -1f;
                return (rawX - bcx) * dir >= 0f;
            }
            float dir = dy >= 0f ? 1f : -1f;
            return (rawY - bcy) * dir >= 0f;
        } catch (Throwable t) {
            return true;
        }
    }

    /** 视图 m 的内容平移到槽位 slot 的目标位 (动画让位) */
    private void animateViewTo(int m, int slot) {
        try {
            View cell = snapViews[m];
            View tgt = snapViews[slot];
            float tx = (snapX[slot] + tgt.getWidth() / 2f)
                    - (snapX[m] + cell.getWidth() / 2f);
            float ty = (snapY[slot] + tgt.getHeight() / 2f)
                    - (snapY[m] + cell.getHeight() / 2f);
            if (Math.abs(tx) > 1f || Math.abs(ty) > 1f) {
                cell.animate().translationX(tx).translationY(ty)
                        .setDuration(150)
                        .setInterpolator(new android.view.animation.
                                DecelerateInterpolator()).start();
            } else {
                cell.animate().translationX(0f).translationY(0f)
                        .setDuration(150).start();
            }
        } catch (Throwable t) {
            // 不崩
        }
    }

    /**
     * 缺口跟随 (v40 重做让位交互): 手指越过相邻格中心 -> 该格内容动画
     * 让入缺口, 缺口逐格跟到手指处 —— "图二落图一本位, 图三落图二本位";
     * 每次事件最多跨一格 (中心穿越判定), 网格布局恒保持 (不再整列搬空)。
     */
    private void stepGapToward(float rawX, float rawY) {
        try {
            if (snapViews == null || gapV < 0 || slotOf == null) {
                return;
            }
            // v67: 先按"手指落在哪一格"命中 (格边界外扩 10dp), 命中即
            // 直接以该格为目标 —— 修 "把仓鼠拖到脏腑左侧不触发让位":
            // 旧版只按最近中心 + 必须越过中心, 手指停在目标格左缘时
            // 最近点仍是原格/上一格, 让位不触发; 现在落在目标格范围内
            // (含左缘/行带) 即让位, 不再要求越过中心。
            int k = viewIndexAt(rawX, rawY);
            boolean inside = k >= 0;
            if (k < 0) {
                k = nearestViewAt(rawX, rawY);
            }
            if (k < 0 || k == gapV) {
                return;
            }
            // "+添加" 占位格本身不当落点: 手指压在它上面 = 不动 (它不是
            // 数据格, 让它当落点会把加号挤走); 但缺口沿路径经过它时,
            // 它照普通格一样往前让一格 —— 否则加号会挡住通往末行捷径的
            // 整条让位链 (拖到同行的蹴鞠时什么都不动)
            if (snapViews[k] == addCellView) {
                return;
            }
            // 未落在格内时仍沿用中心穿越判定 (图二中心到右侧部位)
            if (!inside && !crossedCenter(gapV, k, rawX, rawY)) {
                return;
            }
            // 缺口直接移到 k: 沿途槽位内容逐格让入旧缺口 (旋转一格),
            // 网格恒保持铺满, 无整列搬空
            // v371: "+添加" 格不参与让位, 也不占位序 —— 路径里直接跳过它,
            // 它后面的捷径一步跨过加号补进前一格, 加号自己原地不动
            int dir = k > gapV ? 1 : -1;
            java.util.ArrayList<Integer> path = new java.util.ArrayList<Integer>();
            for (int c = gapV + dir; ; c += dir) {
                if (c < 0 || c >= snapViews.length) {
                    break;
                }
                if (snapViews[c] != addCellView) {
                    path.add(c);
                }
                if (c == k) {
                    break;
                }
            }
            int cur = gapV;
            for (int i = 0; i < path.size(); i++) {
                int cand = path.get(i);
                int mover = occupantOfSlot(cand);
                if (mover >= 0 && snapViews[mover] != addCellView) {
                    slotOf[mover] = cur;
                    animateViewTo(mover, cur);
                }
                cur = cand;
            }
            gapV = k;
        } catch (Throwable t) {
            // 不崩
        }
    }

    /** 按最终缺口提交视觉重排 (视图序读出数据序; 一项不丢)。
     *  v51: 缺口未动但手指停在别的格上 = 与该格内容直接互换 (兑底路 ——
     *  修 "拖到图二右侧松手回弹": 中心穿越判定未触发时旧版什么都不
     *  提交, 松手即回原位); 停回原格 = 原样。
     *  v64: 提交表按 数据序 排列 —— 旧版按 视图序 追加, 侧栏居右
     *  (镜像) 时视图序 ≠ 数据序, 写回的排布被镜像再翻一次 = 松手回弹
     *  (真机 "侧栏拖拽排序失效"); 现按 snapData 把每个视图槽的内容
     *  归位到其数据序 (v76 起无镜像, 视图序 = 数据序, 结果不变)。 */
    private void commitVisualOrder(int pageIdx) {
        try {
            if (snapViews == null || snapData == null || gapV < 0
                    || snapDrag < 0) {
                return;
            }
            int n = snapViews.length;
            int[] cont = new int[n];
            java.util.Arrays.fill(cont, -1);
            int home = -1;
            for (int i = 0; i < n; i++) {
                if (snapViews[i] == dragCell) {
                    home = i;
                    break;
                }
            }
            boolean swapped = false;
            if (home >= 0 && gapV == home) {
                int hitCell = viewIndexAt(dragPX, dragPY);
                // 落在 "+添加" 上 = 原样 (不拿旁边的格顶替做互换)
                if (hitCell >= 0 && snapViews[hitCell] == addCellView) {
                    return;
                }
                int k = nearestViewAt(dragPX, dragPY);
                if (k >= 0 && k != home && snapViews[k] != addCellView) {
                    // 直接互换: 拖项 -> 落点格, 落点格内容 -> 原格
                    // (落点为空槽时 = 拖项移到该槽, 原格留空)
                    for (int s = 0; s < n; s++) {
                        if (s == k) {
                            cont[s] = snapDrag;
                        } else if (s == home) {
                            cont[s] = snapViews[k].getTag() != null
                                    ? snapData[k] : -1;
                        } else if (snapViews[s].getTag() != null) {
                            cont[s] = snapData[s];
                        }
                    }
                    swapped = true;
                    android.util.Log.i("Xianchuang", "dragCommit swap k=" + k);
                }
            }
            if (!swapped) {
                for (int s = 0; s < n; s++) {
                    if (s == gapV) {
                        cont[s] = snapDrag;
                        continue;
                    }
                    int m = occupantOfSlot(s);
                    if (m >= 0 && snapViews[m].getTag() != null) {
                        cont[s] = snapData[m];
                    }
                }
            }
            // 视图槽 s 显示数据序 snapData[s] —— 内容归位到数据序
            Integer[] byData = new Integer[n];
            for (int s = 0; s < n; s++) {
                if (cont[s] >= 0) {
                    byData[snapData[s]] = cont[s];
                }
            }
            java.util.ArrayList<Integer> order = new java.util.ArrayList<Integer>();
            for (int s = 0; s < n; s++) {
                if (byData[s] != null) {
                    order.add(byData[s]);
                }
            }
            android.util.Log.i("Xianchuang", "dragCommit gap=" + gapV
                    + " order=" + order.size());
            AppRepo.applyVisualOrder(getContext(), pageIdx, order);
        } catch (Throwable t) {
            android.util.Log.i("Xianchuang", "dragCommit fail " + t);
        }
    }

    /** 复位全部格子的让位位移 (拖动结束; 同时清快照) */
    private void resetNudges() {
        try {
            for (int r = 0; r < vpContent.getChildCount(); r++) {
                View row = vpContent.getChildAt(r);
                if (!(row instanceof ViewGroup)) {
                    continue;
                }
                ViewGroup g = (ViewGroup) row;
                for (int c = 0; c < g.getChildCount(); c++) {
                    View cell = g.getChildAt(c);
                    cell.animate().translationX(0f).translationY(0f)
                            .setDuration(80).start();
                }
            }
        } catch (Throwable t) {
            // 不崩
        } finally {
            snapViews = null;
            snapX = null;
            snapY = null;
            snapData = null;
            slotOf = null;
            gapV = -1;
            snapDrag = -1;
            snapCount = 0;
        }
    }

    private void applyGhost() {
        try {
            if (dragGhost == null) {
                return;
            }
            int[] rl = new int[2];
            ((View) dragGhost.getParent()).getLocationOnScreen(rl);
            dragGhost.setTranslationX(dragPX - rl[0]
                    - dragGhost.getLayoutParams().width / 2f);
            dragGhost.setTranslationY(dragPY - rl[1]
                    - dragGhost.getLayoutParams().height / 2f);
        } catch (Throwable t) {
            // 不崩
        }
    }

    /** 拖动结束: 落分页栏其他页签 = 跨页移动; 落网格或当前页签 =
     *  页内重排 (提交让位预览的同一缺口); 取消 = 原样。
     *  v50: 删除改走选项菜单 "从列表移除", 拖入设定面板删除不再存在 */
    /** v360: 松手落点下的文件夹键 (拖到夹子上 = 收进该夹); 无则 null */
    private String folderKeyAtScreen(float x, float y) {
        try {
            for (int r = 0; r < vpContent.getChildCount(); r++) {
                View row = vpContent.getChildAt(r);
                if (!(row instanceof ViewGroup)) {
                    continue;
                }
                ViewGroup g = (ViewGroup) row;
                for (int i = 0; i < g.getChildCount(); i++) {
                    View c = g.getChildAt(i);
                    Object tag = c.getTag();
                    if (!(tag instanceof String)) {
                        continue;
                    }
                    String k = (String) tag;
                    if (!k.startsWith("f:")) {
                        continue;
                    }
                    int[] loc = new int[2];
                    c.getLocationOnScreen(loc);
                    if (x >= loc[0] && x <= loc[0] + c.getWidth()
                            && y >= loc[1] && y <= loc[1] + c.getHeight()) {
                        return k;
                    }
                }
            }
        } catch (Throwable t) {
            // 命中失败 = 按普通重排
        }
        return null;
    }

    private void endDrag(boolean drop) {
        try {
            // v51: 提交判定改紧凑命中 (仅认页签胶囊本体) —— 页签栏容器
            // 空隙/贴边落点不再被误判成跨页 (应用列表右列落点的回弹源)
            int target = strip != null
                    ? strip.pageIndexAtScreenTight(dragPX, dragPY) : -1;
            if (strip != null) {
                strip.setHoverPage(-1);
            }
            // v48: 先按缺口提交重排 (commit 依赖 snap 映射, 必须在
            // resetNudges 清空快照之前) —— 修 "拖拽排序不生效"
            if (drop && dragItem != null) {
                // v360: 拖到某个夹子上 = 收进该夹 (不参与排序); 夹子本身
                // 拖到别的项上不算收, 照常排序/跨页
                String dropFolder = folderKeyAtScreen(dragPX, dragPY);
                boolean intoFolder = dropFolder != null
                        && !dragItem.key.startsWith("f:")
                        && !dropFolder.equals(dragItem.key);
                if (intoFolder) {
                    AppRepo.moveIntoFolder(getContext(), page, dropFolder,
                            dragItem.key, Prefs.matrixRows(),
                            Prefs.matrixCols());
                    Toast.makeText(getContext(),
                            LangKit.t("已收入容器"),
                            Toast.LENGTH_SHORT).show();
                    AppRepo.invalidate();
                    changed();
                    resetNudges();
                    return;
                }
                boolean crossMoved = false;
                if (target >= 0 && target != page) {
                    if (AppRepo.moveItemToPage(getContext(), page,
                            dragItem.key, target)) {
                        crossMoved = true;
                        Toast.makeText(getContext(),
                                LangKit.f("已移到 {0}", Prefs.pageName(target)),
                                Toast.LENGTH_SHORT).show();
                    }
                }
                if (!crossMoved) {
                    // v51: 跨页未发生 (未命中页签 / 移动失败) = 恒按缺口
                    // 提交页内重排 —— 不再出现静默不提交 (松手回弹)
                    commitVisualOrder(page);
                }
                AppRepo.invalidate();
                changed();
            }
            resetNudges();
        } catch (Throwable t) {
            // 不崩
        } finally {
            if (dragGhost != null && getContext() instanceof PanelActivity) {
                ((PanelActivity) getContext()).endDragGhost(dragGhost);
            }
            dragGhost = null;
            if (dragCell != null) {
                dragCell.setAlpha(1f);
                dragCell.setVisibility(View.VISIBLE);
                dragCell.setOnTouchListener(null);
                dragCell = null;
            }
            dragItem = null;
        }
    }

    /**
     * 选择前景 (v29 重构): 图标库 = 谷歌 Material Symbols 全库
     * (4133 枚默认变体, 与 fonts.google.com/icons 同源, jsDelivr 三路
     * 镜像下载缓存, 离线可复用), 不再以精选/品牌分源, 直接按内容类型
     * 分 14 类 (动植物/人物/自然风景/建筑场所/交通出行/通讯社交/影音
     * 娱乐/办公学习/设备硬件/生活家居/购物餐饮/运动健康/安全警示/
     * 符号形状) + 关键词搜索 + 本地图片; 点选即存矢量前景。
     * v53: 双源 —— 顶部新增 谷歌 / 卢西德 源切换 (卢西德 = lucide.dev,
     * ISC 开源线性图标 2271+ 枚, @iconify-json/lucide 同镜像链直取,
     * 线性风格 24x24, 无分类 = 全部 + 常用 两栏, 搜索同链路); 源档
     * 持久化 (dg_lib_src), 常用栏两源共用 (按矢量体存取, 无名冲突)。
     */
    /** v360: 图标前景库统一取莫奈强调色 (原先写死 #3F86D6 的蓝) */
    private int libAccent() {
        return Palette.monetAccent(getContext());
    }

    private void chooseForegroundFromUrl(final AppRepo.Item it, final String fk) {
        final Context c = getContext();
        final LinearLayout root = new LinearLayout(c);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(12), dp(8), dp(12), dp(4));
        final java.util.concurrent.atomic.AtomicInteger gen =
                new java.util.concurrent.atomic.AtomicInteger(0);
        final int[] mode = {0};
        // v53: 图标库源档 (0 = 谷歌 Material Symbols, 1 = 卢西德 Lucide)
        final int[] src = {Prefs.libSrc()};
        final android.app.AlertDialog[] dlgBox =
                new android.app.AlertDialog[1];
        // 预览网格 (纵向滚动) —— 先声明, 供各源标签引用
        final LinearLayout grid = new LinearLayout(c);
        grid.setOrientation(LinearLayout.VERTICAL);
        // v53: 源切换行 (谷歌 Material / 卢西德 Lucide)
        final LinearLayout srcRow = new LinearLayout(c);
        srcRow.setOrientation(LinearLayout.HORIZONTAL);
        srcRow.setPadding(0, dp(2), 0, dp(2));
        final android.widget.EditText box = new android.widget.EditText(c);
        box.setSingleLine(true);
        // v38: 搜索改中文 (图标库标签已中文化); v40: 同时命中英文原名
        // (品牌词如 youtube), 大小写不敏感
        // v43: 提示字样去掉品牌词示例, 只留中文示例词
        box.setHint(LangKit.t("关键词 (如 主页 / 星标 / 猫)"));
        box.setTextSize(14);
        // v76: 搜索框字色/提示色随弹窗亮暗 (旧恒白, 亮色机型不可见)
        box.setTextColor(dlgInk(c, dlgBox, 0xFF));
        box.setHintTextColor(dlgInk(c, dlgBox, 0x88));
        // v40: 回车搜索 —— 键盘搜索键/回车即触发 (不必点 "搜索" 钮)
        box.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
        box.setInputType(android.text.InputType.TYPE_CLASS_TEXT);
        // 类型分类行 (v29): 14 类芯片横滚 + v40 "常用" (应用列表已用作
        // 前景的图标); 搜索 = 下方关键词行
        // v54: 随源可重建 —— 谷歌 = 14 类 + 常用; 卢西德 = 全部 + 常用
        // + 15 类 (LucideLib 关键词规则分档); 芯片 -> mode 映射随源
        HorizontalScrollView tabsScroll = new HorizontalScrollView(c);
        tabsScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout tabs = new LinearLayout(c);
        tabs.setOrientation(LinearLayout.HORIZONTAL);
        final TextView[][] tbsHolder = {null};
        final Runnable[] rebuildTabs = new Runnable[1];
        rebuildTabs[0] = new Runnable() {
            @Override
            public void run() {
                tabs.removeAllViews();
                final boolean luc = src[0] == 1;
                // v54: 芯片标签与 mode 成对 (卢西德 = 全部/常用/15 类,
                // 类 mode = 100+类序)
                final java.util.ArrayList<String> names =
                        new java.util.ArrayList<String>();
                final java.util.ArrayList<Integer> modes =
                        new java.util.ArrayList<Integer>();
                if (luc) {
                    // v55: 取消 "全部" 分类 —— 卢西德 = 15 类 + 常用 (常用移到
                    // 最右侧); 全库 2271 枚按类全量可见 (官方 251 别名不进网格)
                    for (int i = 0; i < LucideLib.CAT_NAMES.length; i++) {
                        names.add(LangKit.t(LucideLib.CAT_NAMES[i]));
                        modes.add(100 + i);
                    }
                    names.add(LangKit.t("常用"));
                    modes.add(14);
                } else {
                    for (int i = 0; i < MsLib.CAT_NAMES.length; i++) {
                        names.add(LangKit.t(MsLib.CAT_NAMES[i]));
                        modes.add(i);
                    }
                    names.add(LangKit.t("常用"));
                    modes.add(MsLib.CAT_NAMES.length);
                }
                final TextView[] tbs = new TextView[names.size()];
                tbsHolder[0] = tbs;
                for (int i = 0; i < names.size(); i++) {
                    final int mi = modes.get(i);
                    TextView tv = Widgets.text(c, names.get(i),
                            13, libAccent(), true);
                    tv.setGravity(Gravity.CENTER);
                    tv.setPadding(dp(14), dp(7), dp(14), dp(7));
                    GradientDrawable g = new GradientDrawable();
                    g.setCornerRadius(dp(15));
                    g.setColor(0x00000000);
                    tv.setBackground(g);
                    LinearLayout.LayoutParams tlp =
                            new LinearLayout.LayoutParams(
                                    ViewGroup.LayoutParams.WRAP_CONTENT,
                                    ViewGroup.LayoutParams.WRAP_CONTENT);
                    tlp.rightMargin = dp(8);
                    tabs.addView(tv, tlp);
                    tbs[i] = tv;
                    tv.setOnClickListener(new OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            mode[0] = mi;
                            restyleForegroundTabs(tbs,
                                    names.indexOf(labelOfMode(luc, mi)));
                            fillForegroundGrid(grid, gen, mi, "", fk,
                                    dlgBox, src[0]);
                        }
                    });
                }
                restyleForegroundTabs(tbs, 0);
            }

            private String labelOfMode(boolean luc, int mi) {
                if (luc) {
                    if (mi == 14) {
                        return LangKit.t("常用");
                    }
                    int k = mi - 100;
                    return k >= 0 && k < LucideLib.CAT_NAMES.length
                            ? LangKit.t(LucideLib.CAT_NAMES[k])
                            : LangKit.t("常用");
                }
                return mi >= 0 && mi < MsLib.CAT_NAMES.length
                        ? LangKit.t(MsLib.CAT_NAMES[mi])
                        : LangKit.t("常用");
            }
        };
        rebuildTabs[0].run();
        // v53: 源切换行 (谷歌 Material / 卢西德 Lucide; 档位持久化)
        final TextView[] srcChips = new TextView[2];
        String[] srcNames = {LangKit.t("谷歌 Material"), LangKit.t("卢西德 Lucide")};
        for (int i = 0; i < 2; i++) {
            final int si = i;
            TextView tv = Widgets.text(c, srcNames[i], 13,
                    0xFF3F86D6, true);
            tv.setGravity(Gravity.CENTER);
            tv.setPadding(dp(14), dp(7), dp(14), dp(7));
            GradientDrawable g = new GradientDrawable();
            g.setCornerRadius(dp(15));
            g.setColor((libAccent() & 0x00FFFFFF) | 0x18000000);
            tv.setBackground(g);
            LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            tlp.rightMargin = dp(8);
            srcRow.addView(tv, tlp);
            srcChips[i] = tv;
            tv.setOnClickListener(new OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (src[0] == si) {
                        return;
                    }
                    src[0] = si;
                    Prefs.libSrc(si);
                    // v55: 卢西德无 "全部" 档 —— 切源回落首类 (100)
                    mode[0] = si == 1 ? 100 : 0;
                    restyleForegroundTabs(srcChips, si);
                    rebuildTabs[0].run();
                    fillForegroundGrid(grid, gen, mode[0], "", fk, dlgBox,
                            src[0]);
                }
            });
        }
        restyleForegroundTabs(srcChips, src[0]);
        // v40: 回车搜索 —— 键盘搜索键/回车即触发 (不必点 "搜索" 钮)
        box.setOnEditorActionListener(new android.widget.TextView.OnEditorActionListener() {
            @Override
            public boolean onEditorAction(android.widget.TextView tv, int actionId,
                                          android.view.KeyEvent ev) {
                if (actionId == android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH
                        || (ev != null && ev.getKeyCode()
                        == android.view.KeyEvent.KEYCODE_ENTER)) {
                    // 搜索模式: 无页签高亮 (下标越出芯片数即不点亮;
                    // v54 卢西德芯片多了, 恒传越界值 999)
                    mode[0] = src[0] == 1
                            ? 2 : MsLib.CAT_NAMES.length + 1;
                    if (tbsHolder[0] != null) {
                        restyleForegroundTabs(tbsHolder[0], 999);
                    }
                    fillForegroundGrid(grid, gen, mode[0],
                            box.getText().toString(), fk, dlgBox, src[0]);
                    return true;
                }
                return false;
            }
        });
        tabsScroll.addView(tabs, new HorizontalScrollView.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        // 关键词行 (搜索 = 本地名过滤全库, 离线可用)
        final LinearLayout searchRow = new LinearLayout(c);
        searchRow.setOrientation(LinearLayout.HORIZONTAL);
        searchRow.setGravity(Gravity.CENTER_VERTICAL);
        searchRow.setPadding(0, dp(4), 0, dp(4));
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        searchRow.addView(box, blp);
        TextView go = Widgets.text(c, LangKit.t("搜索"), 13, libAccent(), true);
        go.setGravity(Gravity.CENTER);
        go.setPadding(dp(14), dp(7), dp(14), dp(7));
        GradientDrawable gg = new GradientDrawable();
        gg.setCornerRadius(dp(15));
        gg.setColor((libAccent() & 0x00FFFFFF) | 0x22000000);
        go.setBackground(gg);
        LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        glp.leftMargin = dp(8);
        searchRow.addView(go, glp);
        go.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                mode[0] = src[0] == 1
                        ? 2 : MsLib.CAT_NAMES.length + 1;
                if (tbsHolder[0] != null) {
                    restyleForegroundTabs(tbsHolder[0], 999);
                }
                fillForegroundGrid(grid, gen, mode[0], box.getText().toString(),
                        fk, dlgBox, src[0]);
            }
        });
        android.widget.ScrollView sv = new android.widget.ScrollView(c);
        sv.addView(grid, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        // v54: 分片续显 —— 滚动近底自动续载下一片 (取网格 tag 回调)
        // v360: 改为滚动停下 140ms 才续载 (新滚动即取消) —— 甩动中不建视图,
        // 免得一口气筑百格把弹窗顶得闪一下
        final Runnable[] kick = {null};
        sv.setOnScrollChangeListener(
                new android.view.View.OnScrollChangeListener() {
            @Override
            public void onScrollChange(View v, final int x, final int y,
                                       int ox, int oy) {
                Object t = grid.getTag();
                if (!(t instanceof Runnable)) {
                    return;
                }
                try {
                    int far = y + v.getHeight() + dp(200);
                    if (far < grid.getHeight()) {
                        return;
                    }
                    final View vv = v;
                    if (kick[0] != null) {
                        vv.removeCallbacks(kick[0]);
                    }
                    kick[0] = new Runnable() {
                        @Override
                        public void run() {
                            Object t2 = grid.getTag();
                            if (t2 instanceof Runnable) {
                                ((Runnable) t2).run();
                            }
                        }
                    };
                    vv.postDelayed(kick[0], 140);
                } catch (Throwable t2) {
                    // 不崩
                }
            }
        });
        root.addView(srcRow, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(tabsScroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(searchRow, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(sv, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(330)));
        // 本地图片入口 (v25): SAF 选图 -> 描摹为矢量前景 (离线可用)
        TextView localBtn = Widgets.text(c, LangKit.t("本地图片 (相册/文件选图作前景)"),
                13, libAccent(), true);
        localBtn.setGravity(Gravity.CENTER);
        localBtn.setPadding(dp(10), dp(9), dp(10), dp(9));
        GradientDrawable lg = new GradientDrawable();
        lg.setCornerRadius(dp(12));
        lg.setColor((libAccent() & 0x00FFFFFF) | 0x18000000);
        localBtn.setBackground(lg);
        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        llp.topMargin = dp(6);
        llp.bottomMargin = dp(4);
        localBtn.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                if (dlgBox[0] != null) {
                    dlgBox[0].dismiss();
                }
                try {
                    ((PanelActivity) c).requestPickForegroundImage(fk);
                } catch (Throwable t) {
                    Toast.makeText(c, LangKit.t("无法打开文件选择器"), Toast.LENGTH_SHORT).show();
                }
            }
        });
        root.addView(localBtn, llp);
        // v317: 图标库弹窗里补回「文本前景」入口 (反馈: 文本前景没被
        // 放进图标前景库) —— 点了直接走文本前景 (打文本 + 选字体)
        int acc2 = Palette.monetAccent(c);
        TextView textBtn = Widgets.text(c, LangKit.t("文本前景"), 13, acc2, true);
        textBtn.setGravity(Gravity.CENTER);
        textBtn.setPadding(dp(10), dp(9), dp(10), dp(9));
        GradientDrawable tbg = new GradientDrawable();
        tbg.setCornerRadius(dp(12));
        tbg.setColor((acc2 & 0x00FFFFFF) | 0x18000000);
        textBtn.setBackground(tbg);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.topMargin = dp(4);
        tlp.bottomMargin = dp(2);
        textBtn.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                // 等弹窗这一帧画完再起文本前景的输入框
                v.post(new Runnable() {
                    @Override
                    public void run() {
                        textForeground(it, fk);
                    }
                });
            }
        });
        root.addView(textBtn, tlp);
        dlgBox[0] = new android.app.AlertDialog.Builder(
                c, android.R.style.Theme_DeviceDefault_Dialog_NoActionBar)
                .setTitle(LangKit.t("选择前景 · 图标库"))
                .setView(root)
                .setNegativeButton(LangKit.t("取消"), null)
                .create();
        dlgBox[0].show();
        // v360: 取消 钮同取强调色 (系统默认蓝与整窗不合)
        try {
            dlgBox[0].getButton(android.content.DialogInterface.BUTTON_NEGATIVE)
                    .setTextColor(libAccent());
        } catch (Throwable tBtn) {
            // 不崩
        }
        // v26 曾强制深色窗底 (亮色机型白字画白底); v74 改为 严格按手机
        // 亮/暗 —— 内容字色随 Palette.isDialogDark (系统口径) 出文
        Palette.applyDialogSurface(dlgBox[0]);
        // v55: 卢西德无 "全部" 档 —— 初始落首类 (100)
        fillForegroundGrid(grid, gen, src[0] == 1 ? 100 : 0, "", fk,
                dlgBox, src[0]);
    }

    /**
     * 常用栏 (v40): 应用列表已用作前景的图标 (去重, 附来源名) ——
     * 点选即复用; 空态提示到 项的 选择前景 里选一次即会收集。
     */
    private void fillUsedForegrounds(final LinearLayout grid,
                                     final java.util.concurrent.atomic.AtomicInteger gen,
                                     final int myGen, final String fk,
                                     final android.app.AlertDialog[] dlgBox) {
        final Context c = getContext();
        TextView tip = Widgets.text(c, LangKit.t("整理中…"), 12,
                dlgInk(c, dlgBox, 0x99), false);
        tip.setGravity(Gravity.CENTER);
        tip.setPadding(dp(6), dp(16), dp(6), dp(16));
        grid.addView(tip, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        new Thread(new Runnable() {
            @Override
            public void run() {
                final java.util.ArrayList<String[]> used = AppRepo.usedForegrounds();
                ((PanelActivity) c).runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (gen.get() != myGen) {
                            return;
                        }
                        grid.removeAllViews();
                        if (used.isEmpty()) {
                            TextView tip2 = Widgets.text(c,
                                    LangKit.t("还没有常用图标 —— 在应用列表项的 选择前景 里选过一次, 这里就会收集"),
                                    12, dlgInk(c, dlgBox, 0x99), false);
                            tip2.setGravity(Gravity.CENTER);
                            tip2.setPadding(dp(14), dp(16), dp(14), dp(16));
                            grid.addView(tip2, new LinearLayout.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                    ViewGroup.LayoutParams.WRAP_CONTENT));
                            return;
                        }
                        java.util.ArrayList<ImageView> cells =
                                new java.util.ArrayList<ImageView>();
                        java.util.ArrayList<String> svgs =
                                new java.util.ArrayList<String>();
                        java.util.ArrayList<String> labels =
                                new java.util.ArrayList<String>();
                        for (String[] u : used) {
                            labels.add(u[0]);
                            svgs.add(u[1]);
                        }
                        buildForegroundRows(grid, cells, svgs, null, labels,
                                fk, dlgBox);
                        loadForegroundPreviews(gen, myGen, cells, svgs, null);
                    }
                });
            }
        }).start();
    }

    /** 源标签选中态 (选中 = 蓝底胶囊) */
    private void restyleForegroundTabs(TextView[] tbs, int sel) {
        for (int i = 0; i < tbs.length; i++) {
            GradientDrawable g = new GradientDrawable();
            g.setCornerRadius(dp(15));
            g.setColor(i == sel ? (libAccent() & 0x00FFFFFF) | 0x2E000000 : 0x00000000);
            tbs[i].setBackground(g);
            tbs[i].setTextColor(i == sel ? 0xFFFFFFFF : (libAccent() & 0x00FFFFFF) | 0xAA000000);
        }
    }

    // ---------- 图标库 (v29): 谷歌 Material Symbols 全库, 按类型分类 ----------
    // 数据层 = MsLib (4133 枚默认变体 / 14 类); 下载缓存 =
    // @iconify-json/material-symbols icons.json (jsDelivr 三路镜像,
    // 一次缓存离线可复用); 选取 = 矢量体直存 (不再逐枚联网取图)。


    /**
     * 集合下载镜像表 (v44 重排 + 并行竞速): npmmirror (阿里 npm 镜像,
     * 国内直连快) 放最前, jsDelivr 三路 (cdn/fastly/gcore) 随后兜底 ——
     * 旧序 cdn.jsdelivr.net 在国内常被墙/慢, 三路串行回退动辄半分钟
     * ("图标库加载中" 等到天荒地老的根因)。
     */
    private static String[] collectionMirrors(String prefix) {
        return new String[]{
                "https://registry.npmmirror.com/@iconify-json/"
                        + prefix + "/latest/files/icons.json",
                "https://cdn.jsdelivr.net/npm/@iconify-json/"
                        + prefix + "/icons.json",
                "https://fastly.jsdelivr.net/npm/@iconify-json/"
                        + prefix + "/icons.json",
                "https://gcore.jsdelivr.net/npm/@iconify-json/"
                        + prefix + "/icons.json"
        };
    }

    /** 集合缓存文件 (一次下载, 反复使用) */
    private static File collectionCache(Context c, String prefix) {
        File d = new File(c.getFilesDir(), "icondb");
        if (!d.exists()) {
            d.mkdirs();
        }
        return new File(d, prefix + ".json");
    }

    /**
     * 集合名 -> 矢量体 (流式解析; query = 本地名过滤, only = 精选白名单,
     * cap = 结果上限)。返回 [名, 体, 宽, 高] 行。
     */
    private static java.util.ArrayList<String[]> parseCollection(
            File f, String query, int cap, java.util.HashSet<String> only) {
        java.util.ArrayList<String[]> out = new java.util.ArrayList<String[]>();
        try {
            java.io.FileInputStream in = new java.io.FileInputStream(f);
            android.util.JsonReader jr = new android.util.JsonReader(
                    new java.io.InputStreamReader(in,
                            java.nio.charset.StandardCharsets.UTF_8));
            float defW = 24f;
            float defH = 24f;
            String q = query == null ? "" : query.trim().toLowerCase();
            jr.beginObject();
            while (jr.hasNext()) {
                String sec = jr.nextName();
                if ("width".equals(sec)) {
                    defW = (float) jr.nextDouble();
                } else if ("height".equals(sec)) {
                    defH = (float) jr.nextDouble();
                } else if ("icons".equals(sec)) {
                    jr.beginObject();
                    while (jr.hasNext() && out.size() < cap) {
                        String nm = jr.nextName();
                        boolean hit;
                        if (only != null) {
                            // v55: 名集 + 关键词双门禁 (卢西德搜索排除官方别名)
                            hit = only.contains(nm)
                                    && (q.length() == 0
                                    || nm.toLowerCase().contains(q)
                                    || IconZh.of(nm).toLowerCase().contains(q));
                        } else {
                            // v40: 中文名 + 英文原名 双路命中, 大小写不敏感
                            // (品牌词如 youtube 直搜可命中)
                            String zh = IconZh.of(nm).toLowerCase();
                            hit = q.length() == 0 || zh.contains(q)
                                    || nm.toLowerCase().contains(q);
                        }
                        if (!hit) {
                            jr.skipValue();
                            continue;
                        }
                        float w = defW;
                        float h = defH;
                        String body = null;
                        jr.beginObject();
                        while (jr.hasNext()) {
                            String k = jr.nextName();
                            if ("body".equals(k)) {
                                body = jr.nextString();
                            } else if ("width".equals(k)) {
                                w = (float) jr.nextDouble();
                            } else if ("height".equals(k)) {
                                h = (float) jr.nextDouble();
                            } else {
                                jr.skipValue();
                            }
                        }
                        jr.endObject();
                        if (body != null && body.length() > 0) {
                            out.add(new String[]{nm, body,
                                    String.valueOf(w), String.valueOf(h)});
                        }
                    }
                    jr.endObject();
                } else {
                    jr.skipValue();
                }
            }
            jr.endObject();
            jr.close();
        } catch (Throwable t) {
            // 解析失败回落空
        }
        return out;
    }

    /**
     * v76: 前景弹窗墨色 (图标库网格名/提示/搜索框/页脚) —— 旧硬编码白墨
     * 在亮色系统下白字白底不可见 (v74 已知边界同源: applyDialogSurface
     * 已把弹窗底色按系统亮暗出纸, 内容字色却仍恒白); 现与 v75
     * dialogListAdapter 同口径: 暗色系统 = 浅墨, 亮色系统 = 深墨,
     * alpha 位由调用方随用途另配。
     */
    private static int dlgInk(Context c,
            android.app.AlertDialog[] dlgBox, int alpha) {
        boolean dark = true;
        try {
            dark = dlgBox != null && dlgBox[0] != null
                    ? Palette.isDialogDark(dlgBox[0])
                    : Palette.isSystemDark(c);
        } catch (Throwable t) {
            dark = true;
        }
        return (alpha << 24) | (dark ? 0xE6E9EE : 0x16191D);
    }

    /** 图标矢量体 -> 完整 svg 文本 (直存为前景, 免描摹不失真) */
    private static String bodyToSvg(String body, float w, float h) {
        return "<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 "
                + w + " " + h + "\">" + body + "</svg>";
    }

    /** 缓存文件有效性 (json 必以 { 开头; 旧版 403/截断残留一律重下) */
    private static boolean cacheValid(File f) {
        try {
            if (!f.exists() || f.length() < 64) {
                return false;
            }
            java.io.FileInputStream in = new java.io.FileInputStream(f);
            byte[] head = new byte[8];
            int n = in.read(head);
            in.close();
            for (int i = 0; i < n; i++) {
                if (head[i] == '{') {
                    return true;
                }
                if (head[i] != ' ' && head[i] != '\n' && head[i] != '\r'
                        && head[i] != '\t') {
                    return false;
                }
            }
            return false;
        } catch (Throwable t) {
            return false;
        }
    }

    /** 单镜像下载到临时档 (成功且校验通过返回 true; 竞速线程用) */
    private static boolean fetchMirror(File f, String url,
                                       java.util.concurrent.atomic.AtomicReference<File> won,
                                       Object lock) {
        File tmp = null;
        try {
            java.net.HttpURLConnection conn =
                    (java.net.HttpURLConnection) new java.net.URL(url)
                            .openConnection();
            conn.setConnectTimeout(8000);
            conn.setReadTimeout(20000);
            conn.setInstanceFollowRedirects(true);
            conn.setRequestProperty("User-Agent", "Mozilla/5.0 (Android)");
            int code = conn.getResponseCode();
            if (code != 200) {
                conn.disconnect();
                return false;
            }
            java.io.InputStream in = conn.getInputStream();
            tmp = new File(f.getParentFile(), f.getName()
                    + "." + Integer.toHexString(url.hashCode()) + ".tmp");
            java.io.FileOutputStream fo = new java.io.FileOutputStream(tmp);
            byte[] buf = new byte[16384];
            long total = 0;
            int n;
            while ((n = in.read(buf)) > 0 && total < 24L * 1024 * 1024) {
                fo.write(buf, 0, n);
                total += n;
            }
            in.close();
            fo.flush();
            fo.close();
            conn.disconnect();
            if (total < 64 || !cacheValid(tmp)) {
                tmp.delete();
                return false;
            }
            // 先到先得: 首个成功镜像落正档, 其余线程只清自己的临时档
            synchronized (lock) {
                if (won.get() != null) {
                    tmp.delete();
                    return true;
                }
                if (f.exists()) {
                    f.delete();
                }
                if (!tmp.renameTo(f)) {
                    return false;
                }
                won.set(f);
                return true;
            }
        } catch (Throwable t) {
            if (tmp != null) {
                tmp.delete();
            }
            return false;
        }
    }

    /** 缓存就绪 (缺网时后台下载一次; v44 = 全镜像并行竞速, 先到先用) */
    private static File ensureCollection(Context c, String prefix)
            throws Exception {
        File f = collectionCache(c, prefix);
        if (cacheValid(f)) {
            return f;
        }
        String[] urls = collectionMirrors(prefix);
        final java.util.concurrent.atomic.AtomicReference<File> won =
                new java.util.concurrent.atomic.AtomicReference<File>();
        final Object lock = new Object();
        java.util.ArrayList<Thread> ts = new java.util.ArrayList<Thread>();
        for (final String url : urls) {
            Thread t = new Thread(new Runnable() {
                @Override
                public void run() {
                    fetchMirror(f, url, won, lock);
                }
            });
            ts.add(t);
            t.start();
        }
        for (Thread t : ts) {
            try {
                t.join();
            } catch (InterruptedException ie) {
                Thread.currentThread().interrupt();
            }
        }
        if (won.get() != null && cacheValid(won.get())) {
            return won.get();
        }
        throw new java.io.IOException("hosts failed");
    }

    /**
     * 填充图标预览网格 (v29): 谷歌源 mode 0..13 = 类型分类 (Material
     * Symbols 白名单解析, 按库序回填) / mode 14 = 常用 (v40) / 其余 =
     * 搜索; v54 卢西德源 mode 0 = 全部 (全库不截断), mode >= 100 =
     * LucideLib 分类 (mode-100), 14 = 常用, 其余 = 搜索;
     * v54 全库改分片续显 (不再 "只显前 320 枚"), gen 失配 (切类/重搜)
     * 即中止旧任务。
     */
    private void fillForegroundGrid(final LinearLayout grid,
                                    final java.util.concurrent.atomic.AtomicInteger gen,
                                    final int mode, final String query,
                                    final String fk,
                                    final android.app.AlertDialog[] dlgBox,
                                    final int src) {
        final Context c = getContext();
        final int myGen = gen.incrementAndGet();
        grid.removeAllViews();
        grid.setTag(null);
        // v54: 卢西德源 (lucide.dev): mode 0 = 全部 (全库 2271 枚分片续显),
        // mode >= 100 = LucideLib 分类, 14 = 常用, 其余 = 搜索
        if (src == 1) {
            if (mode == 0) {
                // v55: 卢西德恒按 2271 枚名集过滤 (官方 251 别名不进网格)
                loadCollectionInto(grid, gen, myGen, "lucide", "",
                        fk, dlgBox, LucideLib.all(), 0, 0);
                return;
            }
            if (mode >= 100
                    && mode - 100 < LucideLib.CAT_NAMES.length) {
                // v54: 卢西德分类 (关键词规则分档, 按库序回填)
                loadCollectionInto(grid, gen, myGen, "lucide", "",
                        fk, dlgBox, LucideLib.set(mode - 100), 0, 2);
                return;
            }
            if (mode == 14) {
                fillUsedForegrounds(grid, gen, myGen, fk, dlgBox);
                return;
            }
        }
        if (src == 0 && mode >= 0 && mode < MsLib.CAT_NAMES.length) {
            // v54: 类型分类改 全量分片续显 (不再只显前 320 枚); 白名单
            // 解析 -> 按库序回填 (一次缓存, 离线复用)
            java.util.HashSet<String> only = MsLib.set(mode);
            loadCollectionInto(grid, gen, myGen, "material-symbols", "",
                    fk, dlgBox, only, 0, 1);
            return;
        }
        if (mode == MsLib.CAT_NAMES.length && src == 0) {
            // v40: 常用 —— 应用列表已用作前景的图标 (点选即复用)
            fillUsedForegrounds(grid, gen, myGen, fk, dlgBox);
            return;
        }
        // 搜索: 关键词本地过滤 (一次缓存全库, 离线即搜)
        TextView tip = Widgets.text(c, LangKit.t("搜索中…"), 12,
                dlgInk(c, dlgBox, 0x99), false);
        tip.setGravity(Gravity.CENTER);
        tip.setPadding(dp(6), dp(16), dp(6), dp(16));
        grid.addView(tip, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        final String q = query == null ? "" : query.trim();
        if (q.length() == 0) {
            tip.setText(LangKit.t("输入关键词后点搜索 (或按回车)"));
            return;
        }
        new Thread(new Runnable() {
            @Override
            public void run() {
                java.util.ArrayList<String[]> rows = null;
                String failWhy = null;
                try {
                    // v53: 搜索前缀随源 (谷歌 = material-symbols, 卢西德 = lucide)
                    File f = ensureCollection(c,
                            src == 1 ? "lucide" : "material-symbols");
                    // v55: 卢西德搜索同样只搜 2271 枚独立图形 (别名不搜)
                    rows = parseCollection(f, q, 120,
                            src == 1 ? LucideLib.all() : null);
                } catch (Throwable t) {
                    failWhy = String.valueOf(t);
                }
                // v40: 品牌图标源合并搜索 —— material-symbols 无品牌图标
                // (youtube/google 等), mdi 全量补充; 一次下载缓存, 离线可用
                // v53: mdi 合并只用于谷歌源 (卢西德只搜本源)
                if (src == 0) {
                try {
                    File f2 = ensureCollection(c, "mdi");
                    java.util.ArrayList<String[]> more = parseCollection(
                            f2, q, 80, null);
                    if (more != null && !more.isEmpty()) {
                        if (rows == null) {
                            rows = more;
                        } else {
                            java.util.HashSet<String> seen =
                                    new java.util.HashSet<String>();
                            for (String[] r : rows) {
                                seen.add(r[0]);
                            }
                            for (String[] r : more) {
                                if (seen.add(r[0])) {
                                    rows.add(r);
                                }
                            }
                            if (rows.size() > 150) {
                                rows = new java.util.ArrayList<String[]>(
                                        rows.subList(0, 150));
                            }
                        }
                    }
                } catch (Throwable t2) {
                    // 品牌源缺网不影响主源结果
                }
                }
                final java.util.ArrayList<String[]> out = rows;
                final String failReason = failWhy;
                ((PanelActivity) c).runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (gen.get() != myGen) {
                            return;
                        }
                        grid.removeAllViews();
                        if (out == null || out.isEmpty()) {
                            TextView tip2 = Widgets.text(c,
                                    out == null && failReason != null
                                            ? LangKit.f("搜索失败 ({0}); 首次联网后可离线搜索",
                                            shortNetErr(failReason))
                                            : LangKit.t("没有匹配的图标"),
                                    12, dlgInk(c, dlgBox, 0x99), false);
                            tip2.setGravity(Gravity.CENTER);
                            tip2.setPadding(dp(6), dp(16), dp(6), dp(16));
                            grid.addView(tip2, new LinearLayout.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                    ViewGroup.LayoutParams.WRAP_CONTENT));
                            return;
                        }
                        java.util.ArrayList<ImageView> cells =
                                new java.util.ArrayList<ImageView>();
                        java.util.ArrayList<String> svgs =
                                new java.util.ArrayList<String>();
                        java.util.ArrayList<String> labels =
                                new java.util.ArrayList<String>();
                        for (String[] r : out) {
                            labels.add(IconZh.of(r[0]));        // v38: 中文名
                            try {
                                svgs.add(bodyToSvg(r[1],
                                        Float.parseFloat(r[2]),
                                        Float.parseFloat(r[3])));
                            } catch (Throwable t) {
                                svgs.add(bodyToSvg(r[1], 24f, 24f));
                            }
                        }
                        buildForegroundRows(grid, cells, svgs, null, labels,
                                fk, dlgBox);
                        loadForegroundPreviews(gen, myGen, cells, svgs, null);
                    }
                });
            }
        }).start();
    }

    /** 网络异常短句 (v26: 提示真实原因, 不再笼统 "网络不可用") */
    private static String shortNetErr(String t) {
        if (t == null) {
            return LangKit.t("网络不可用");
        }
        if (t.contains("HTTP 403")) {
            return LangKit.t("源站拒绝 (403)");
        }
        if (t.contains("HTTP 4")) {
            return LangKit.f("源站 {0}", t.substring(t.indexOf("HTTP"),
                    Math.min(t.length(), t.indexOf("HTTP") + 8)));
        }
        if (t.contains("HTTP 5")) {
            return LangKit.f("源站故障 ({0})", t.substring(t.indexOf("HTTP"),
                    Math.min(t.length(), t.indexOf("HTTP") + 8)));
        }
        if (t.contains("timeout") || t.contains("TimedOut")
                || t.contains("connect timed")) {
            return LangKit.t("连接超时");
        }
        if (t.contains("UnknownHost") || t.contains("resolve")) {
            return LangKit.t("域名不可达");
        }
        if (t.contains("Network is unreachable")
                || t.contains("unreachable")) {
            return LangKit.t("网络不可用");
        }
        return t.length() > 42 ? t.substring(0, 42) : t;
    }

    /**
     * 图标取图 (v26): xc-iconify: 前缀 = Iconify 集合内图标 —— 先取本地
     * 缓存集合的矢量体 (全库开过的集合, 离线即可落前景), 未命中再走
     * API 三镜像; 其余 = 直接 URL。
     */
    private static byte[] fetchIconBytes(String ref) throws Exception {
        if (ref != null && ref.startsWith("xc-iconify:")) {
            String id = ref.substring("xc-iconify:".length());
            int k = id.indexOf(':');
            if (k <= 0 || k >= id.length() - 1) {
                throw new java.io.IOException("bad id");
            }
            String prefix = id.substring(0, k);
            String name = id.substring(k + 1);
            // 一) 本地缓存直取 (矢量体 -> svg 文本, 无需联网; 精确名命中)
            android.content.Context cc = appCtx();
            if (cc != null) {
                try {
                    File f = collectionCache(cc, prefix);
                    if (cacheValid(f)) {
                        java.util.HashSet<String> exact =
                                new java.util.HashSet<String>();
                        exact.add(name);
                        java.util.ArrayList<String[]> hits = parseCollection(
                                f, null, 4, exact);
                        if (!hits.isEmpty()) {
                            String svg = bodyToSvg(hits.get(0)[1],
                                    Float.parseFloat(hits.get(0)[2]),
                                    Float.parseFloat(hits.get(0)[3]));
                            return svg.getBytes(
                                    java.nio.charset.StandardCharsets.UTF_8);
                        }
                    }
                } catch (Throwable tCache) {
                    // 缓存路径失败回落网络
                }
            }
            // 二) API 三镜像
            String path = prefix + "/" + name + ".svg";
            String[] hosts = {"https://api.iconify.design/",
                    "https://api.simplesvg.com/",
                    "https://api.unisvg.com/"};
            java.io.IOException last = null;
            for (String h : hosts) {
                try {
                    return downloadBytes(h + path);
                } catch (java.io.IOException e) {
                    last = e;
                } catch (Throwable t) {
                    last = new java.io.IOException(String.valueOf(t));
                }
            }
            throw last != null ? last : new java.io.IOException("hosts failed");
        }
        return downloadBytes(ref);
    }

    /** 应用级 Context (缓存定位用; 网格挂上窗口即记录) */
    private static android.content.Context appCtx() {
        return instanceCtx;
    }

    /** 网格实例上下文 (onAttachedToWindow 记录, 静态取图线程用) */
    private static android.content.Context instanceCtx;

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        instanceCtx = getContext();
    }

    /**
     * 集合加载入区 (v54 分片续显): 后台线程 缓存就绪 -> 流式解析 (query
     * 本地过滤, 不再截断) -> 首片回填, 其余片由 页脚点按 / 滚动近底 自动
     * 续载 (2500+ 枚一次全建视图与位图会拖垮弹窗); only 非空 = 白名单
     * 模式 (分类), libKind = 排序库 (0 不排, 1 MsLib 谷歌库序,
     * 2 LucideLib 卢西德库序); gen 失配即弃。
     */
    private void loadCollectionInto(final LinearLayout area,
                                    final java.util.concurrent.atomic.AtomicInteger gen,
                                    final int myGen, final String prefix,
                                    final String query, final String fk,
                                    final android.app.AlertDialog[] dlgBox,
                                    final java.util.HashSet<String> only,
                                    final int cap, final int libKind) {
        final Context c = getContext();
        TextView tip = Widgets.text(c, libKind != 0
                ? LangKit.t("图标库加载中") : LangKit.t("全库加载中"), 12,
                dlgInk(c, dlgBox, 0x99), false);
        tip.setGravity(Gravity.CENTER);
        tip.setPadding(dp(6), dp(16), dp(6), dp(16));
        area.removeAllViews();
        area.addView(tip, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        new Thread(new Runnable() {
            @Override
            public void run() {
                java.util.ArrayList<String[]> rows = null;
                String failWhy = null;
                try {
                    File f = ensureCollection(c, prefix);
                    // v54: cap <= 0 = 全量解析 (不截断)
                    rows = parseCollection(f, only == null ? query : "",
                            cap > 0 ? cap : Integer.MAX_VALUE, only);
                    if (rows != null && libKind == 1 && rows.size() > 1) {
                        // v29: 谷歌类型分类按 MsLib 库序回填 (解析序 =
                        // JSON 序, 与分类内自然排序不同)
                        java.util.Collections.sort(rows,
                                new Comparator<String[]>() {
                            @Override
                            public int compare(String[] a, String[] b) {
                                int pa = MsLib.pos(a[0]);
                                int pb = MsLib.pos(b[0]);
                                return pa < pb ? -1 : (pa > pb ? 1 : 0);
                            }
                        });
                    } else if (rows != null && libKind == 2
                            && rows.size() > 1) {
                        // v54: 卢西德分类按 LucideLib 库序回填
                        java.util.Collections.sort(rows,
                                new Comparator<String[]>() {
                            @Override
                            public int compare(String[] a, String[] b) {
                                int pa = LucideLib.pos(a[0]);
                                int pb = LucideLib.pos(b[0]);
                                return pa < pb ? -1 : (pa > pb ? 1 : 0);
                            }
                        });
                    }
                    if ((rows == null || rows.isEmpty()) && f.exists()
                            && !cacheValid(f)) {
                        f.delete();
                    }
                    if (rows != null && rows.isEmpty() && (query == null
                            || query.trim().length() == 0) && only == null
                            && f.exists() && f.length() > 0) {
                        // 集合完整但一条都解析不出 = 档损坏, 删除缓存重下
                        f.delete();
                    }
                } catch (Throwable t) {
                    failWhy = String.valueOf(t);
                }
                final java.util.ArrayList<String[]> out = rows;
                final String failReason = failWhy;
                ((PanelActivity) c).runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (gen.get() != myGen) {
                            return;
                        }
                        area.removeAllViews();
                        if (out == null || out.isEmpty()) {
                            TextView tip2 = Widgets.text(c, failReason != null
                                    ? LangKit.f("图标库加载失败 ({0})",
                                    shortNetErr(failReason))
                                    : LangKit.t("没有匹配的图标"), 12,
                                    dlgInk(c, dlgBox, 0x99), false);
                            tip2.setGravity(Gravity.CENTER);
                            tip2.setPadding(dp(6), dp(16), dp(6), dp(16));
                            area.addView(tip2, new LinearLayout.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                    ViewGroup.LayoutParams.WRAP_CONTENT));
                            return;
                        }
                        // v54: 分片续显 —— 首片立建, 页脚提示 余量;
                        // 点页脚 或 滚动近底 (chooseForegroundFromUrl 的
                        // 滚动监听取 area.tag 回调) 续载下一片
                        final int total = out.size();
                        final int[] built = {0};
                        final int chunk = 96;
                        // v360: 行容器 + 固定高的页脚槽分开放 —— 续载只往
                        // 行容器里加, 页脚只在槽里改字, 弹窗内容高度恒定,
                        // 快速划动连翻数片时不再一缩一放 (整窗短暂消失)
                        final LinearLayout rowsBox = new LinearLayout(c);
                        rowsBox.setOrientation(LinearLayout.VERTICAL);
                        area.addView(rowsBox, new LinearLayout.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.WRAP_CONTENT));
                        final TextView foot = Widgets.text(c, "", 10.5f,
                                dlgInk(c, dlgBox, 0xAA), true);
                        foot.setGravity(Gravity.CENTER);
                        foot.setPadding(dp(6), dp(8), dp(6), dp(8));
                        final FrameLayout footBox = new FrameLayout(c);
                        footBox.addView(foot, new FrameLayout.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.WRAP_CONTENT,
                                Gravity.CENTER));
                        area.addView(footBox, new LinearLayout.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT, dp(34)));
                        final Runnable[] append = {null};
                        append[0] = new Runnable() {
                            @Override
                            public void run() {
                                if (gen.get() != myGen
                                        || built[0] >= total) {
                                    return;
                                }
                                final int end = Math.min(total,
                                        built[0] + chunk);
                                // v360: 一片内按每帧 12 枚切块建视图 ——
                                // 一次建 96 格 (解析 SVG + 挂预览) 会把主
                                // 线程压住好几帧, 划动中看起来就是闪一下
                                final Runnable[] step = {null};
                                step[0] = new Runnable() {
                                    @Override
                                    public void run() {
                                        if (gen.get() != myGen) {
                                            return;
                                        }
                                        int stop = Math.min(end,
                                                built[0] + 12);
                                        java.util.ArrayList<ImageView> cells =
                                                new java.util.ArrayList<ImageView>();
                                        java.util.ArrayList<String> svgs =
                                                new java.util.ArrayList<String>();
                                        java.util.ArrayList<String> labels =
                                                new java.util.ArrayList<String>();
                                        for (int i = built[0]; i < stop; i++) {
                                            String[] r = out.get(i);
                                            labels.add(IconZh.of(r[0]));
                                            try {
                                                svgs.add(bodyToSvg(r[1],
                                                        Float.parseFloat(r[2]),
                                                        Float.parseFloat(r[3])));
                                            } catch (Throwable t) {
                                                svgs.add(bodyToSvg(r[1], 24f, 24f));
                                            }
                                        }
                                        buildForegroundRows(rowsBox, cells,
                                                svgs, null, labels, fk, dlgBox);
                                        loadForegroundPreviews(gen, myGen,
                                                cells, svgs, null);
                                        built[0] = stop;
                                        if (built[0] < end) {
                                            foot.setText(LangKit.f(
                                                    "正在展开 {0} / {1}",
                                                    built[0], end));
                                            footBox.postDelayed(this, 16);
                                            return;
                                        }
                                        if (built[0] < total) {
                                            foot.setText(LangKit.f(
                                                    "已显示 {0} / 共 {1} 枚 · 上滑或点此继续加载",
                                                    built[0], total));
                                            footBox.setOnClickListener(
                                                    new OnClickListener() {
                                                @Override
                                                public void onClick(View v) {
                                                    append[0].run();
                                                }
                                            });
                                        } else {
                                            foot.setText(total > chunk
                                                    ? LangKit.f("已显示全部 {0} 枚", total)
                                                    : "");
                                            footBox.setOnClickListener(null);
                                        }
                                    }
                                };
                                step[0].run();
                            }
                        };
                        area.setTag(append[0]);
                        append[0].run();
                    }
                });
            }
        }).start();
    }

    /** 图标网格行构建 (每行 4 格: 预览图 + 名称; svg 有 = 直存, 否则按 url 取) */
    private void buildForegroundRows(LinearLayout grid,
                                     java.util.ArrayList<ImageView> cells,
                                     java.util.ArrayList<String> svgs,
                                     java.util.ArrayList<String> urls,
                                     java.util.ArrayList<String> labels,
                                     final String fk,
                                     final android.app.AlertDialog[] dlgBox) {
        int n = labels.size();
        for (int r0 = 0; r0 < n; r0 += 4) {
            LinearLayout row = new LinearLayout(getContext());
            row.setOrientation(LinearLayout.HORIZONTAL);
            for (int k = 0; k < 4; k++) {
                int i = r0 + k;
                LinearLayout cellL = new LinearLayout(getContext());
                cellL.setOrientation(LinearLayout.VERTICAL);
                cellL.setGravity(Gravity.CENTER);
                cellL.setPadding(dp(2), dp(4), dp(2), dp(4));
                ImageView iv = new ImageView(getContext());
                iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
                cellL.addView(iv, new LinearLayout.LayoutParams(dp(38), dp(38)));
                String label = i < labels.size() ? labels.get(i) : "";
                // v76: 网格名随弹窗亮暗出墨 (旧恒白墨, 亮色机型白字白底
                // —— 图标库前景名不可见的根因); 字体挂全局自设
                TextView tv = Widgets.text(getContext(), label, 9,
                        dlgInk(getContext(), dlgBox, 0xDD), false);
                try {
                    tv.setTypeface(FontKit.current(getContext()));
                } catch (Throwable t72) {
                    // 不崩
                }
                tv.setGravity(Gravity.CENTER);
                tv.setSingleLine(true);
                cellL.addView(tv, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT));
                final int fi = i;
                cellL.setOnClickListener(new OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        if (fi >= svgs.size()) {
                            return;
                        }
                        String svg = svgs.get(fi);
                        if (svg != null) {
                            if (dlgBox[0] != null) {
                                dlgBox[0].dismiss();
                            }
                            // v43: 图标库点选登记 (常用栏只收这类;
                            // 描摹/本地图片/云端获取不进常用栏)
                            // v66: 同时登记图标库前景名, 常用栏显示图标名
                            Prefs.addLibFav(svg, label);
                            setForegroundSvg(fk, svg);
                        } else if (urls != null && fi < urls.size()
                                && urls.get(fi) != null) {
                            if (dlgBox[0] != null) {
                                dlgBox[0].dismiss();
                            }
                            fetchForeground(urls.get(fi), fk);
                        }
                    }
                });
                row.addView(cellL, new LinearLayout.LayoutParams(0,
                        ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                if (i < labels.size()) {
                    cells.add(iv);
                }
            }
            grid.addView(row, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
        }
    }

    /** 前景落盘 (矢量直存): svg 可解析才入库 (免描摹, 矢量不失真) */
    private void setForegroundSvg(final String fk, final String svg) {
        try {
            if (SvgKit.parse(svg, 0xFFE6E9EE) == null) {
                Toast.makeText(getContext(), LangKit.t("该图标无法解析"), Toast.LENGTH_SHORT).show();
                return;
            }
            Prefs.foreground(fk, SvgKit.encode('v', svg));
            AppRepo.clearIconCache();
            changed();
            Toast.makeText(getContext(), LangKit.t("已设为前景"), Toast.LENGTH_SHORT).show();
        } catch (Throwable t) {
            Toast.makeText(getContext(), LangKit.t("设置失败"), Toast.LENGTH_SHORT).show();
        }
    }

    /** 预览图逐枚后台加载 (svg 直绘 / url 下载; gen 失配中止) */
    private void loadForegroundPreviews(
            final java.util.concurrent.atomic.AtomicInteger gen,
            final int myGen,
            final java.util.ArrayList<ImageView> cells,
            final java.util.ArrayList<String> svgs,
            final java.util.ArrayList<String> urls) {
        new Thread(new Runnable() {
            @Override
            public void run() {
                for (int i = 0; i < cells.size(); i++) {
                    if (gen.get() != myGen) {
                        return;
                    }
                    String xml = null;
                    try {
                        if (svgs != null && i < svgs.size()
                                && svgs.get(i) != null) {
                            xml = svgs.get(i);
                        } else if (urls != null && i < urls.size()
                                && urls.get(i) != null) {
                            byte[] data = fetchIconBytes(urls.get(i));
                            if (data != null) {
                                xml = new String(data,
                                        java.nio.charset.StandardCharsets.UTF_8);
                            }
                        }
                    } catch (Throwable t) {
                        xml = null;
                    }
                    if (xml == null) {
                        continue;
                    }
                    Bitmap b = null;
                    try {
                        b = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888);
                        Canvas cv = new Canvas(b);
                        // v76: 预览墨色随弹窗亮暗 (旧恒浅墨 E6E9EE, 亮色机型
                        // 图标近乎隐形) —— 与网格名/提示 同口径
                        if (!SvgKit.draw(cv, xml, 96,
                                Palette.isSystemDark(getContext())
                                        ? 0xFFE6E9EE : 0xFF3C434C)) {
                            b.recycle();
                            b = null;
                        }
                    } catch (Throwable t) {
                        b = null;
                    }
                    if (b == null) {
                        continue;
                    }
                    final ImageView iv = cells.get(i);
                    final android.graphics.drawable.BitmapDrawable d =
                            new android.graphics.drawable.BitmapDrawable(
                                    getContext().getResources(), b);
                    ((PanelActivity) getContext()).runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            if (gen.get() != myGen) {
                                return;
                            }
                            iv.setImageDrawable(d);
                        }
                    });
                }
            }
        }).start();
    }

    /** 云端图 -> 矢量前景: svg 直存 (免描摹), 非矢量回落位图描摹 */
    private void fetchForeground(final String url, final String fk) {
        final Context c = getContext();
        Toast.makeText(c, LangKit.t("正在获取云端图标…"), Toast.LENGTH_SHORT).show();
        new Thread(new Runnable() {
            @Override
            public void run() {
                String svg = null;
                try {
                    byte[] data = fetchIconBytes(url);
                    if (data != null) {
                        String xml = new String(data,
                                java.nio.charset.StandardCharsets.UTF_8);
                        if (xml.contains("<svg")) {
                            svg = xml;
                        }
                    }
                } catch (Throwable t) {
                    svg = null;
                }
                if (svg == null) {
                    // 非矢量 (位图) 回落描摹
                    try {
                        byte[] data = fetchIconBytes(url);
                        Bitmap b = data == null ? null
                                : android.graphics.BitmapFactory.decodeByteArray(
                                data, 0, data.length);
                        if (b != null) {
                            // v361: 云端位图动辄 256~1024px, 直接描摹的
                            // 逐像素轮廓会超长被丢弃; 先缩到 96px 再描
                            Bitmap small = b;
                            try {
                                int mx = Math.max(b.getWidth(), b.getHeight());
                                if (mx > 128) {
                                    float sc = 96f / mx;
                                    small = Bitmap.createScaledBitmap(b,
                                            Math.max(1, Math.round(b.getWidth() * sc)),
                                            Math.max(1, Math.round(b.getHeight() * sc)),
                                            true);
                                }
                            } catch (Throwable ts) {
                                small = b;
                            }
                            svg = SvgKit.trace(small);
                            if (small != b) {
                                try {
                                    small.recycle();
                                } catch (Throwable tr) {
                                    // 不崩
                                }
                            }
                            b.recycle();
                        }
                    } catch (Throwable t2) {
                        svg = null;
                    }
                }
                final String out = svg;
                ((PanelActivity) c).runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (out == null) {
                            Toast.makeText(c, LangKit.t("获取失败: 地址不可用或格式不支持"),
                                    Toast.LENGTH_SHORT).show();
                            return;
                        }
                        Prefs.foreground(fk, SvgKit.encode('v', out));
                        AppRepo.clearIconCache();
                        changed();
                        Toast.makeText(c, LangKit.t("已设为前景"), Toast.LENGTH_SHORT).show();
                    }
                });
            }
        }).start();
    }

    private static byte[] downloadBytes(String url) throws Exception {
        java.net.HttpURLConnection conn = (java.net.HttpURLConnection)
                new java.net.URL(url).openConnection();
        conn.setConnectTimeout(8000);
        conn.setReadTimeout(12000);
        conn.setInstanceFollowRedirects(true);
        conn.setRequestProperty("User-Agent", "Mozilla/5.0 (Android)");
        int code = conn.getResponseCode();
        if (code != 200) {
            conn.disconnect();
            throw new java.io.IOException("HTTP " + code);
        }
        java.io.InputStream in = conn.getInputStream();
        java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0 && bo.size() < 16 * 1024 * 1024) {
            bo.write(buf, 0, n);
        }
        in.close();
        conn.disconnect();
        return bo.toByteArray();
    }


    /** 获取前景 (v59 恢复 v41 行为): 未蒙形原图 -> SVG 描摹成矢量前景
     *  (后台线程) —— 图标背景透出页色, 前景形状染前景墨色 (#7FECAD);
     *  v45..v58 的 "整个图标原样作前景 (i:icon)" 真机无效: 原图自带
     *  底板, 染墨后整块实心 (观感 = 图标变成一坨纯色), 按反馈撤销 */
    /** 诊断位 (生成前景失败时回显): 1 = 该图标源画得出像素, 0 = 画不出。
     *  顺序: 未蒙形原图 / 系统图标 / 已蒙形图标 */
    private final int[] traceState = new int[]{0, 0, 0};



    /** 自适应图标的 foreground 层 (厂商画好的前景画); 非自适应/取不到返回 null */
    private Drawable adaptiveForeground(Drawable d) {
        try {
            if (android.os.Build.VERSION.SDK_INT < 26 || d == null) {
                return null;
            }
            Drawable cur = d;
            for (int i = 0; i < 4 && cur != null; i++) {
                if (cur instanceof android.graphics.drawable.AdaptiveIconDrawable) {
                    Drawable fg = ((android.graphics.drawable.AdaptiveIconDrawable) cur).getForeground();
                    if (fg != null) {
                        return fg;
                    }
                    return null;
                }
                if (cur instanceof android.graphics.drawable.LayerDrawable) {
                    android.graphics.drawable.LayerDrawable ld =
                            (android.graphics.drawable.LayerDrawable) cur;
                    Drawable found = null;
                    for (int k = 0; k < ld.getNumberOfLayers(); k++) {
                        Drawable sub = adaptiveForeground(ld.getDrawable(k));
                        if (sub != null) {
                            found = sub;
                            break;
                        }
                    }
                    return found;
                }
                if (cur instanceof android.graphics.drawable.DrawableWrapper) {
                    cur = ((android.graphics.drawable.DrawableWrapper) cur).getDrawable();
                    continue;
                }
                break;
            }
        } catch (Throwable t) {
        }
        return null;
    }

    /** 按不透明像素的包围盒裁掉四周留白, 再等比铺进 size 方图 (fit 为占比) 转 PNG。
     *  自适应图标的 foreground 层自带 108dp 画布, 图案只落在中间安全区,
     *  直接存会显得又小又偏; 裁掉留白后才是"图标前景"该有的分量。 */
    private byte[] trimPng(Bitmap src, int size, float fit) {
        try {
            int w = src.getWidth();
            int h = src.getHeight();
            int[] px = new int[w * h];
            src.getPixels(px, 0, w, 0, 0, w, h);
            int x0 = w;
            int y0 = h;
            int x1 = -1;
            int y1 = -1;
            for (int y = 0; y < h; y++) {
                for (int x = 0; x < w; x++) {
                    if ((px[y * w + x] >>> 24) < 24) {
                        continue;
                    }
                    if (x < x0) {
                        x0 = x;
                    }
                    if (x > x1) {
                        x1 = x;
                    }
                    if (y < y0) {
                        y0 = y;
                    }
                    if (y > y1) {
                        y1 = y;
                    }
                }
            }
            if (x1 < x0 || y1 < y0) {
                return null;
            }
            float bw = x1 - x0 + 1;
            float bh = y1 - y0 + 1;
            float box = size * fit;
            float sc = box / Math.max(bw, bh);
            float tw = bw * sc;
            float th = bh * sc;
            Bitmap out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
            Canvas cv = new Canvas(out);
            Paint p0 = new Paint(Paint.ANTI_ALIAS_FLAG
                    | Paint.FILTER_BITMAP_FLAG);
            cv.drawBitmap(src,
                    new android.graphics.Rect(x0, y0, x1 + 1, y1 + 1),
                    new android.graphics.RectF((size - tw) / 2f,
                            (size - th) / 2f, (size + tw) / 2f,
                            (size + th) / 2f), p0);
            java.io.ByteArrayOutputStream bo =
                    new java.io.ByteArrayOutputStream();
            out.compress(Bitmap.CompressFormat.PNG, 100, bo);
            out.recycle();
            return bo.toByteArray();
        } catch (Throwable t) {
            return null;
        }
    }

    /** 位图直接缩成 size 方图转 PNG (不去底板; logoPng 失败时的退路) */
    private byte[] plainPng(Bitmap src, int size) {
        try {
            int w = src.getWidth();
            int h = src.getHeight();
            float sc = size / (float) Math.max(w, h);
            int tw = Math.max(1, Math.round(w * sc));
            int th = Math.max(1, Math.round(h * sc));
            Bitmap out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
            Canvas cv = new Canvas(out);
            cv.drawBitmap(src, null, new android.graphics.RectF(
                    (size - tw) / 2f, (size - th) / 2f,
                    (size + tw) / 2f, (size + th) / 2f), null);
            java.io.ByteArrayOutputStream bo =
                    new java.io.ByteArrayOutputStream();
            out.compress(Bitmap.CompressFormat.PNG, 100, bo);
            out.recycle();
            return bo.toByteArray();
        } catch (Throwable t) {
            return null;
        }
    }

    /** 把图标按指定来源画进 px×px 位图; 画不出像素返回 null。
     *  来源: 0 未蒙形原图 / 1 系统图标 (现取一枚) / 2 已蒙形图标 */
    private Bitmap iconBitmapAt(final AppRepo.Item it, int srcKind, int px) {
        Context c = getContext();
        Drawable src = null;
        try {
            if (srcKind == 1) {
                src = AppRepo.rawAppIcon(c, it);
            } else if (srcKind == 2) {
                src = AppRepo.iconFor(c, it, Prefs.iconStyle());
            } else {
                src = AppRepo.rawIconFor(c, it);
            }
        } catch (Throwable t0) {
            src = null;
        }
        if (src == null) {
            return null;
        }
        Bitmap b = AppRepo.drawableToBitmap(src, px);
        if (b == null || !hasOpaque(b)) {
            if (b != null) {
                b.recycle();
            }
            return null;
        }
        if (srcKind >= 0 && srcKind < traceState.length) {
            traceState[srcKind] = 1;
        }
        return b;
    }

    /** 画布上是否有不透明像素 (alpha >= 40; 粗采样即可) */
    private boolean hasOpaque(Bitmap b) {
        try {
            int w = b.getWidth();
            int h = b.getHeight();
            for (int y = 0; y < h; y += 2) {
                for (int x = 0; x < w; x += 2) {
                    if ((b.getPixel(x, y) >>> 24) >= 40) {
                        return true;
                    }
                }
            }
        } catch (Throwable t) {
            // 不崩
        }
        return false;
    }

    /** 文本前景: 选择字体作为前景 (首字; v20 列出已导入的自设字体) */
    private void textForeground(final AppRepo.Item it, final String fk) {
        // v29: 文本前景 = 用户可填任意文本 (不再自动用名称首字) ——
        // 先弹文本输入 (留空 = 名称首字), 确认后再选字体
        final EditText et = new EditText(getContext());
        et.setSingleLine(true);
        et.setHint(LangKit.t("输入任意文本作前景 (留空 = 名称首字)"));
        String cur = null;
        try {
            cur = Prefs.foreground(fk);
        } catch (Throwable t) {
            cur = null;
        }
        if (cur != null && cur.startsWith("t:")) {
            String body = cur.substring(2);
            int bar = body.indexOf('|');
            if (bar >= 0) {
                et.setText(body.substring(bar + 1));
            }
        }
        et.setSelection(et.getText().length());
        LinearLayout root = new LinearLayout(getContext());
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(10), dp(16), dp(2));
        root.addView(et, new LinearLayout.LayoutParams(
                LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        android.app.AlertDialog tfDlg = new android.app.AlertDialog.Builder(
                getContext(), android.R.style.Theme_DeviceDefault_Dialog_NoActionBar)
                .setTitle(LangKit.t("文本前景 · 输入文本"))
                .setView(root)
                .setPositiveButton(LangKit.t("确定"),
                        new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int w) {
                        pickTextFont(it, fk, et.getText().toString());
                    }
                })
                .setNegativeButton(LangKit.t("取消"), null)
                .create();
        tfDlg.show();
        // v74: 弹窗严格按系统亮暗 + 全局字体
        Palette.applyDialogSurface(tfDlg);
    }

    /** 文本前景第二步: 选字体 (存 "t:<字体>|<文本>"; 留空回落首字) */
    private void pickTextFont(final AppRepo.Item it, final String fk,
                              final String text) {
        String[] imported = FontKit.importedNames();
        // v110: 预设回四档 系统/黑体/宋体/等宽 (等宽归位索引 3, monospace
        // 映射零包体; v108 楷体曾占用该索引, v109 取消后空置),
        // 自设字体仍从索引 4 起
        java.util.List<String> names = new java.util.ArrayList<String>();
        names.add(LangKit.t("系统"));
        names.add(LangKit.t("黑体"));
        names.add(LangKit.t("宋体"));
        names.add(LangKit.t("等宽"));
        for (int i = 0; i < imported.length; i++) {
            names.add(imported[i]);
        }
        names.add(LangKit.t("导入新字体"));
        final String[] disp = names.toArray(new String[names.size()]);
        android.app.AlertDialog.Builder b = new android.app.AlertDialog.Builder(
                getContext(), android.R.style.Theme_DeviceDefault_Dialog_NoActionBar);
        b.setTitle(LangKit.t("文本前景 · 选择字体"));
        // v75: setAdapter 自管行 (字色/字体恒定, 免 ROM 主题)
        b.setAdapter(Palette.dialogListAdapter(getContext(), disp),
                new DialogInterface.OnClickListener() {
            @Override
            public void onClick(DialogInterface d, int w) {
                if (w == disp.length - 1) {
                    ((PanelActivity) getContext()).requestPickFontFor(fk, text);
                    return;
                }
                // 显示列下标 -> Prefs 字体索引 (0..3 直映射, 其后 4+i)
                int fi = w <= 3 ? w : 4 + (w - 4);
                Prefs.foreground(fk, SvgKit.encode('t',
                        String.valueOf(fi) + "|" + (text == null ? "" : text)));
                AppRepo.clearIconCache();
                changed();
            }
        });
        b.setNegativeButton(LangKit.t("取消"), null);
        android.app.AlertDialog fDlg = b.create();
        fDlg.show();
        // v74: 弹窗严格按系统亮暗 + 全局字体
        Palette.applyDialogSurface(fDlg);
    }

    // ================= v62: 删除 图标 裂开—破碎—碎片—消失 动画 =================

    /** 递归找 tag 匹配的格子视图 (makeCell 以 it.flat() 作 tag) */
    private View findCellByTag(View root, String tag) {
        if (root == null) {
            return null;
        }
        if (tag != null && tag.equals(root.getTag())) {
            return root;
        }
        if (root instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) root;
            for (int i = 0; i < g.getChildCount(); i++) {
                View r = findCellByTag(g.getChildAt(i), tag);
                if (r != null) {
                    return r;
                }
            }
        }
        return null;
    }

    /** 递归找格子里的 ImageView (图标) */
    private ImageView findIconView(View root) {
        if (root instanceof ImageView) {
            return (ImageView) root;
        }
        if (root instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) root;
            for (int i = 0; i < g.getChildCount(); i++) {
                ImageView r = findIconView(g.getChildAt(i));
                if (r != null) {
                    return r;
                }
            }
        }
        return null;
    }

    /**
     * 删除动画入口 (v62): 找到该项可见格子的图标 → 快照位图 → 覆盖层
     * 播 裂开(裂纹生长+抖颤) → 破碎(顺裂纹裂开露缝) → 碎片(加速飞散+
     * 旋转) → 消失(alpha 归零) 四段, 结束回调走原提交链; 找不到可见
     * 图标 (轮盘引擎/滚出视口) 时立即回调 (行为与旧版一致)。
     */
    /** v78: 宿主主屏轮盘 (PanelRoot 装配; 轮盘引擎移除动画定位用) */

    private void playRemoveAnimation(final Context tc, final AppRepo.Item it,
                                     final Runnable onDone) {
        try {
            View cell = findCellByTag(this, it.flat());
            ImageView iv = cell != null ? findIconView(cell) : null;
            if (cell == null || iv == null || iv.getVisibility() != View.VISIBLE
                    || iv.getWidth() <= 0 || iv.getHeight() <= 0) {
                onDone.run();
                return;
            }
            Drawable dr = iv.getDrawable();
            if (dr == null) {
                onDone.run();
                return;
            }
            int w = iv.getWidth();
            int h2 = iv.getHeight();
            Bitmap bmp = Bitmap.createBitmap(Math.max(1, w), Math.max(1, h2),
                    Bitmap.Config.ARGB_8888);
            Canvas cv = new Canvas(bmp);
            dr.setBounds(0, 0, w, h2);
            dr.draw(cv);
            android.view.ViewGroup content = (android.view.ViewGroup)
                    cell.getRootView().findViewById(android.R.id.content);
            if (content == null) {
                onDone.run();
                return;
            }
            int[] loc = new int[2];
            iv.getLocationOnScreen(loc);
            int[] clo = new int[2];
            content.getLocationOnScreen(clo);
            float ox = loc[0] - clo[0];
            float oy = loc[1] - clo[1];
            // 图标让位 (碎片顶上), 行高不变 (提交后重排)
            iv.setVisibility(View.INVISIBLE);
            final ShatterView sv = new ShatterView(tc, bmp, ox, oy, onDone);
            content.addView(sv, new android.view.ViewGroup.LayoutParams(
                    android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                    android.view.ViewGroup.LayoutParams.MATCH_PARENT));
            try {
                iv.performHapticFeedback(
                        android.view.HapticFeedbackConstants.LONG_PRESS);
            } catch (Throwable tH) {
                // 不崩
            }
        } catch (Throwable t) {
            onDone.run();
        }
    }


    /**
     * 碎裂覆盖层 (v66): 图标快照按随机线递归切成 9..12 枚不规则凸多边形
     * 碎片; 三段:
     *   0..170ms   裂开 —— 整图微颤;
     *   170..300ms 破碎 —— 碎片整体微向下错位;
     *   300..1150ms 下坠 —— 每片受重力加速下落 (轻微横漂 + 随机自旋),
     *      55% 起 alpha 线性归零 = 朝下方掉下去消失;
     *   收尾 —— 移除覆盖层, 回调原删除提交链。
     *   v71: 裂纹放射线 (心点->周边 8 点, 呈“米”字) 移除 —— 只留
     *   不规则碎片本体裂开/下坠, 不再画任何线条。
     */
    private static final class ShatterView extends View {
        private static final long T_CRACK = 170;
        private static final long T_BREAK = 300;
        private static final long T_TOTAL = 1150;
        private final Bitmap bmp;
        private final float ox;
        private final float oy;
        private final long t0 = SystemClock.uptimeMillis();
        private final Paint bp = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final float[][] polys;    // 每碎片凸多边形 [x0,y0,x1,y1,...]
        private final float[] pcx;        // 碎片枢轴 (bitmap 坐标)
        private final float[] pcy;
        private final float[] vx;
        private final float[] vy;
        private final float[] rot;
        private final float[] vr;
        private final float[] dx;
        private final float[] dy;
        private final Runnable onDone;
        private boolean done;
        private final android.view.animation.Interpolator dec =
                new android.view.animation.DecelerateInterpolator(1.2f);

        ShatterView(Context c, Bitmap bitmap, float x, float y, Runnable done) {
            super(c);
            bmp = bitmap;
            ox = x;
            oy = y;
            onDone = done;
            float w = bmp.getWidth();
            float h = bmp.getHeight();
            float dScl = getResources().getDisplayMetrics().density;
            // —— 不规则碎片: 随机线递归二分 (每片都是凸多边形) ——
            java.util.ArrayList<float[]> ps = new java.util.ArrayList<float[]>();
            ps.add(new float[]{0, 0, w, 0, w, h, 0, h});
            int target = 9 + (int) (Math.random() * 4);
            int guard = 0;
            while (ps.size() < target && guard++ < 120) {
                int idx = (int) (Math.random() * ps.size());
                float[] p = ps.get(idx);
                float cx = 0, cy = 0;
                int n = p.length / 2;
                for (int i = 0; i < n; i++) {
                    cx += p[i * 2];
                    cy += p[i * 2 + 1];
                }
                cx /= n;
                cy /= n;
                double th = Math.random() * Math.PI;
                float la = (float) Math.cos(th);
                float lb = (float) Math.sin(th);
                float off = (float) (Math.random() * 0.34 - 0.17)
                        * Math.min(w, h);
                float lc = la * cx + lb * cy + off;
                float[] pa = clipHalf(p, la, lb, lc, true);
                float[] pb = clipHalf(p, la, lb, lc, false);
                float minA = w * h * 0.012f;
                if (pa != null && pb != null && polyArea(pa) > minA
                        && polyArea(pb) > minA) {
                    ps.remove(idx);
                    ps.add(pa);
                    ps.add(pb);
                }
            }
            int m = ps.size();
            polys = ps.toArray(new float[m][]);
            pcx = new float[m];
            pcy = new float[m];
            vx = new float[m];
            vy = new float[m];
            rot = new float[m];
            vr = new float[m];
            dx = new float[m];
            dy = new float[m];
            for (int i = 0; i < m; i++) {
                float[] p = polys[i];
                int n = p.length / 2;
                float sx = 0, sy = 0;
                for (int k = 0; k < n; k++) {
                    sx += p[k * 2];
                    sy += p[k * 2 + 1];
                }
                pcx[i] = sx / n;
                pcy[i] = sy / n;
                // 下坠: 初速向下 + 重力; 横漂/自旋轻微 (不再离心飞散)
                vy[i] = (0.015f + (float) Math.random() * 0.03f) * dScl;
                vx[i] = ((float) Math.random() - 0.5f) * 0.05f * dScl;
                vr[i] = ((float) Math.random() - 0.5f) * 0.12f;
                rot[i] = 0f;
                dx[i] = 0f;
                dy[i] = 0f;
            }
        }

        /** 半平面裁剪 (Sutherland-Hodgman): 保留 a*x+b*y <= c (less) 或 >= c */
        private static float[] clipHalf(float[] p, float a, float b, float c,
                                        boolean less) {
            java.util.ArrayList<Float> out = new java.util.ArrayList<Float>();
            int n = p.length / 2;
            for (int i = 0; i < n; i++) {
                int j = (i + 1) % n;
                float x1 = p[i * 2];
                float y1 = p[i * 2 + 1];
                float x2 = p[j * 2];
                float y2 = p[j * 2 + 1];
                float d1 = a * x1 + b * y1 - c;
                float d2 = a * x2 + b * y2 - c;
                boolean in1 = less ? d1 <= 0f : d1 >= 0f;
                boolean in2 = less ? d2 <= 0f : d2 >= 0f;
                if (in2) {
                    if (!in1) {
                        float t = d1 / (d1 - d2);
                        out.add(x1 + (x2 - x1) * t);
                        out.add(y1 + (y2 - y1) * t);
                    }
                    out.add(x2);
                    out.add(y2);
                } else if (in1) {
                    float t = d1 / (d1 - d2);
                    out.add(x1 + (x2 - x1) * t);
                    out.add(y1 + (y2 - y1) * t);
                }
            }
            if (out.size() < 6) {
                return null;
            }
            float[] r = new float[out.size()];
            for (int i = 0; i < r.length; i++) {
                r[i] = out.get(i);
            }
            return r;
        }

        /** 多边形面积 (shoelace) */
        private static float polyArea(float[] p) {
            float s = 0f;
            int n = p.length / 2;
            for (int i = 0; i < n; i++) {
                int j = (i + 1) % n;
                s += p[i * 2] * p[j * 2 + 1] - p[j * 2] * p[i * 2 + 1];
            }
            return Math.abs(s) * 0.5f;
        }

        @Override
        protected void onDraw(Canvas c) {
            long el = SystemClock.uptimeMillis() - t0;
            if (el > T_TOTAL + 40) {
                if (!done) {
                    done = true;
                    android.view.ViewGroup p0 =
                            (android.view.ViewGroup) getParent();
                    if (p0 != null) {
                        p0.removeView(this);
                    }
                    if (bmp != null && !bmp.isRecycled()) {
                        bmp.recycle();
                    }
                    if (onDone != null) {
                        onDone.run();
                    }
                }
                return;
            }
            if (el <= T_CRACK) {
                // —— 裂开: 整图微颤 (v71 裂纹线移除, 只颤不画线) ——
                float ph = el / (float) T_CRACK;
                float jit = (float) Math.sin(el * 0.09f) * dp(1.1f) * ph;
                c.save();
                c.translate(ox + jit, oy);
                bp.setAlpha(255);
                c.drawBitmap(bmp, 0, 0, bp);
                c.restore();
            } else if (el <= T_BREAK) {
                // —— 破碎: 碎片整体微向下错位 ——
                float ph = dec.getInterpolation(
                        (el - T_CRACK) / (float) (T_BREAK - T_CRACK));
                drawPieces(c, 255, ph * dp(2), false);
            } else {
                // —— 下坠 + 消失: 重力加速, 轻微横漂/自旋, 55% 起淡出 ——
                float ph = (el - T_BREAK) / (float) (T_TOTAL - T_BREAK);
                int al = 255;
                float fadeFrom = 0.55f;
                if (ph > fadeFrom) {
                    al = Math.round(255f * Math.max(0f,
                            1f - (ph - fadeFrom) / (1f - fadeFrom)));
                }
                drawPieces(c, al, dp(2), true);
            }
            postInvalidateOnAnimation();
        }

        /** 碎片绘制: 每片裁凸多边形画位图; advance = 是否推进下坠积分 */
        private void drawPieces(Canvas c, int alpha, float baseDy,
                                boolean advance) {
            float dScl = getResources().getDisplayMetrics().density;
            float grav = 0.00035f * dScl;
            for (int i = 0; i < polys.length; i++) {
                float[] p = polys[i];
                android.graphics.Path poly = new android.graphics.Path();
                int n = p.length / 2;
                poly.moveTo(p[0] - pcx[i], p[1] - pcy[i]);
                for (int k = 1; k < n; k++) {
                    poly.lineTo(p[k * 2] - pcx[i], p[k * 2 + 1] - pcy[i]);
                }
                poly.close();
                c.save();
                c.translate(ox + pcx[i] + dx[i], oy + pcy[i] + dy[i] + baseDy);
                c.rotate(rot[i]);
                c.clipPath(poly);
                bp.setAlpha(alpha);
                c.drawBitmap(bmp, -pcx[i], -pcy[i], bp);
                c.restore();
                if (advance) {
                    dx[i] += vx[i] * 16f;
                    dy[i] += vy[i] * 16f;
                    vy[i] += grav * 16f;
                    rot[i] += vr[i] * 16f;
                }
            }
        }

        /** 裂纹放射线 (米字) 已于 v71 移除 —— 本类不再画任何线条 */

        private float dp(float v) {
            return v * getResources().getDisplayMetrics().density;
        }
    }
}
