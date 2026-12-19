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
            return sideMode && Prefs.homePos() == 2;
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

    /** 侧栏格宽下发 (PanelRoot 停靠时按面板宽 - 分页栏宽 / 列数算好) */
    public void setSideCellW(int px) {
        sideCellW = px;
    }

    /** 侧栏名称居左/右时的图标尺寸 (格宽 - 名牌 24dp - 间隙; 下限 22dp) */
    private int sideIconPx(int iconPx) {
        if (sideCellW <= 0) {
            return iconPx;
        }
        int w = sideCellW - dp(26);   // v68: 回退竖排名牌 (名牌 24dp + 间隙)
        return Math.max(dp(22), Math.min(iconPx, w));
    }

    public void setEditMode(boolean e) {
        editMode = e;
    }

    private int dp(float v) {
        return Math.round(v * getContext().getResources()
                .getDisplayMetrics().density);
    }

    public void rebuild(int pageIdx, int baseColorIn, int wallColorIn) {
        rebuild(pageIdx, baseColorIn, wallColorIn, Prefs.matrixRows(),
                Prefs.matrixCols());
    }

    /**
     * 重排网格 (切页/行列/比例/方位 变化调用):
     * - 显式页项 = 全量展示 (超出 行x列 可视窗口则滚动);
     * - 自动切片页 = 行x列 容量;
     * - rows/cols 由宿主给定 (侧栏模式行列转置: 底栏的行 = 侧栏的列)。
     */
    public void rebuild(int pageIdx, int baseColorIn, int wallColorIn,
                        int rows, int cols) {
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
        baseColor = baseColorIn;
        wallColor = wallColorIn;
        lastRows = rows;
        lastCols = cols;
        // v27: 行容器清空 (ScrollView 本体保留)
        vpContent.removeAllViews();
        try {
            int iconPx = Math.round((dp(36) + (dp(72) - dp(36))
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
            int contentRows;
            if (spec.length() == 0) {
                // 自动切片页: 容量 = 行x列, 恰好铺满视口
                contentRows = rows;
            } else {
                // v17: 视口恒为设定 行x列 —— 页项不足留空槽, 超出视口的页项
                // 仍全部构建 (在滚动容器内, 上划可见), 面板高不再拉伸
                contentRows = Math.max(rows,
                        Math.max(1, (int) Math.ceil(items.size()
                                / (float) Math.max(1, cols))));
            }
            // 空页提示置顶 (先于空槽行, 白字固定色 —— 深浅底上都可见)
            if (items.isEmpty()) {
                TextView hint = Widgets.text(getContext(),
                        LangKit.t("未读取到应用"), 11,
                        0xCCFFFFFF, false);
                hint.setGravity(Gravity.CENTER);
                hint.setPadding(dp(10), dp(12), dp(10), dp(12));
                vpContent.addView(hint, new LayoutParams(
                        LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
            }
            int built = 0;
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
                        items.size() - r * cols));
                LinearLayout row = new LinearLayout(getContext());
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                // v41: 行不裁切 —— 让位平移的格可越过行界显示 (vpContent 同)
                row.setClipChildren(false);
                row.setClipToPadding(false);
                LayoutParams rlp = new LayoutParams(
                        LayoutParams.MATCH_PARENT,
                        fixedRowH > 0 ? fixedRowH : LayoutParams.WRAP_CONTENT);
                // v25: 侧栏紧凑 (行距 3dp); 底部不变 (4/6dp)
                int vGap = sideMode ? dp(3) : dp(6);
                rlp.topMargin = r == 0 ? (items.isEmpty() ? dp(6)
                        : (sideMode ? dp(2) : dp(4))) : vGap;
                vpContent.addView(row, rlp);
                for (int cIdx = 0; cIdx < cols; cIdx++) {
                    // v77 七轮: 侧栏居右 = 行内镜像 (数据序右起, 与居左
                    // 成镜像视图; 居右切居左时 第一行第二个 变 第一行
                    // 第一个); 拼图 v94 起恒 左凹右凸 (镜像不再影响形态)
                    // v78: 拼图 pos 用 行内视觉序 (cIdx - 本行首项视觉列)
                    // —— 镜像末行的首项视觉列 > 0, 旧版直接用 cIdx 会钳
                    // 错格; v94 后坐标参数不再参与形态, 保留传参兼容
                    int slot = cIdx;
                    int firstVis = mirrored() ? (cols - rowItems) : 0;
                    int posInRow = Math.max(0, cIdx - firstVis);
                    int i = mirrored()
                            ? r * cols + (cols - 1 - cIdx) : r * cols + slot;
                    try {
                        View cell = makeCell(i < items.size() ? items.get(i) : null,
                                iconPx, nameSp, labelPos, nameColor,
                                r, posInRow, contentRows, rowItems);
                        LayoutParams clp = new LayoutParams(0,
                                fixedRowH > 0 ? LayoutParams.MATCH_PARENT
                                        : LayoutParams.WRAP_CONTENT, 1f);
                        // v24: 贴屏幕边缘 —— 边缘不再留显示位;
                        // v25: 侧栏列间距减半 (更紧凑)
                        int hGap = sideMode ? dp(1) : dp(2);
                        clp.leftMargin = cIdx == 0 ? 0 : hGap;
                        clp.rightMargin = cIdx == cols - 1 ? 0 : hGap;
                        row.addView(cell, clp);
                        built++;
                    } catch (Throwable t) {
                        // v19: 单格构建失败不再跳格留空洞 —— 补字牌兜底格
                        AppRepo.lastItemsError = "cell:" + t;
                        try {
                            View fb = makeFallbackCell(
                                    i < items.size() ? items.get(i) : null,
                                    nameColor);
                            row.addView(fb, new LayoutParams(0,
                                    fixedRowH > 0 ? LayoutParams.MATCH_PARENT
                                            : LayoutParams.WRAP_CONTENT, 1f));
                            built++;
                        } catch (Throwable t2) {
                            // 不崩
                        }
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
        // v42: 同页重排后恢复滚动位置 (布局完成后夹紧到可达范围); 切页 = 回顶
        lastRebuildPage = pageIdx;
        lastRebuildRows = rows;
        lastRebuildCols = cols;
        // v72: 切页恒显式落位 —— 无记忆的新页也要回到顶部 (ScrollView
        // 不会因内容重建自动归零); 同页重排仅在原有位置时恢复
        if (!samePage || keepY > 0) {
            final int ky = keepY;
            vpScroll.post(new Runnable() {
                @Override
                public void run() {
                    try {
                        int max = Math.max(0, vpContent.getHeight()
                                - vpScroll.getHeight());
                        vpScroll.scrollTo(0, Math.max(0, Math.min(max, ky)));
                    } catch (Throwable t) {
                        // 不崩
                    }
                }
            });
        }
    }

    /** 网格可视高 (行 x 行高 + 首行余量; 供面板高度贴合) */
    public static int visibleHeight(Context c, int rows) {
        int iconPx = Math.round((dp2(c, 36) + (dp2(c, 72) - dp2(c, 36))
                * Prefs.ratioIcon() / 100f));
        int nameSp = Math.round((9 + (20 - 9) * Prefs.ratioName() / 100f));
        int namePx = Math.round(nameSp * c.getResources().getDisplayMetrics().scaledDensity);
        int rowH = iconPx + namePx + dp2(c, 5);
        return rows * rowH + dp2(c, 4);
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

    /** 内容高 (px; 供面板按内容贴合) */
    public int contentHeightPx() {
        return vpContent == null ? 0 : vpContent.getHeight();
    }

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
        boolean narrowSide = sideMode && sideCellW > 0 && sideCellW < dp(48);
        if (sideMode && sideCellW > 0) {
            ivSz = (labelPos == 1 || labelPos == 2) && !narrowSide
                    ? sideIconPx(iconPx)
                    : Math.max(dp(22), Math.min(iconPx, sideCellW - dp(8)));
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
            try {
                // v80: 首字牌兜底同样贯通拼图坐标 (与网格行列咬合)
                cellIcon = AppRepo.letterDrawable(getContext(), it.label,
                        jr, jc, jrows, jcols);
            } catch (Throwable t2) {
                cellIcon = null;
            }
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
                    : new LinearLayout.LayoutParams(dp(24), ivSz));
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
                    : new LinearLayout.LayoutParams(dp(24), ivSz));
        } else if (labelPos == 1 && !noLabel && !(sideMode && narrowSide)) {
            // 名称居左 (底部): 窄名牌在左 + 图标在右
            // v61: 侧栏极窄格 (narrowSide) 不走此分支 —— 名牌已隐, 只显图标
            // v98: 横屏名牌水平单行 (宽自适应, 不再固定 24dp 竖排)
            View plate = namePlate(it, nameSp, iconPx);
            LinearLayout.LayoutParams plp = horizLabel
                    ? new LinearLayout.LayoutParams(
                            LayoutParams.WRAP_CONTENT, iconPx)
                    : new LinearLayout.LayoutParams(dp(24), iconPx);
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
                    : new LinearLayout.LayoutParams(dp(24), iconPx));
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
                // v62: 启动前剥追踪参数/尾斜杠 (存量项即时清洗)
                Intent i = new Intent(Intent.ACTION_VIEW,
                        Uri.parse(AppRepo.webLaunchUrlOf(it)));
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                if (freeform) {
                    Freeform.openIntent(getContext(), i);
                } else {
                    getContext().startActivity(i);
                }
                closePanel(act, freeform);
                return;
            }
            if (it.kind == AppRepo.KIND_SHORTCUT) {
                // v113: 小窗请求时改走 意图链 (携带窗口选项) —— 快捷
                // 方式项先解析 清单/宿主意图, 拿到即 Freeform.openIntent;
                // 解析不到或失败 回落 startShortcut (全屏, 恒有响应)
                if (freeform) {
                    Intent si = freeformIntentOf(it);
                    if (si != null && Freeform.openIntent(getContext(), si)) {
                        closePanel(act, true);
                        return;
                    }
                }
                if (!AppRepo.startShortcut(getContext(), it.pkg, it.shortId)) {
                    Toast.makeText(getContext(), LangKit.t("无法打开该快捷方式"),
                            Toast.LENGTH_SHORT).show();
                }
                closePanel(act, false);
                return;
            }
            if (it.kind == AppRepo.KIND_INTENT) {
                if (it.launch != null) {
                    Intent i = new Intent(it.launch);
                    i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    if (freeform) {
                        Freeform.openIntent(getContext(), i);
                    } else {
                        getContext().startActivity(i);
                    }
                }
                closePanel(act, freeform);
                return;
            }
            if (freeform) {
                // v130: Freeform.open 内部降级 (ROM 不支持 freeform) 走
                // 普通全屏启动 —— 此时按全屏口径 finish; 成功小窗则退后台
                boolean ff = Freeform.open(getContext(), it.pkg);
                if (!ff) {
                    it.launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    getContext().startActivity(it.launch);
                }
                closePanel(act, ff);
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
                act.hideBehind();
            } else {
                act.finishQuietly();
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
        VerticalLabel vl = new VerticalLabel(getContext(), it.label, sizePx,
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

    private void showMenu(final AppRepo.Item it) {
        showMenu(it, page);
    }

    private void showMenu(final AppRepo.Item it, int pageIdx) {
        menuPage = pageIdx;
        // v25: 菜单去 "应用信息" —— 修改名称/文本前景/选择前景/获取前景/
        // 清除前景 (应用与快捷方式同一套);
        // v39: 网址/浏览器书签项在 修改名称 下加 "替换网址"
        // v41: 网址/书签项的 修改名称 / 网址描述 / 替换网址 收进 "网址详情";
        // "从列表移除" 整体移除 (删除 = 编辑态长按拖入设定面板)
        // v46: 弹窗「搜索」方框与「舷窗—搜索」入口按反馈移除
        // v114: 按反馈 移除 "桌面快捷方式" 项 (v113 曾加 requestPinShortcut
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
        // v58: 已有前景 = 「清除前景」替换 文本/选择/获取前景 三项
        // (清除后三项入口回归); 无前景 = 三项前景入口
        if (AppRepo.hasForeground(it)) {
            rows.add(LangKit.t("清除前景"));
        } else {
            rows.add(LangKit.t("文本前景"));
            rows.add(LangKit.t("选择前景"));
            rows.add(LangKit.t("获取前景"));
        }
        // v50: 恢复「从列表移除」选项栏 (删除不再走 拖入设定面板)
        rows.add(LangKit.t("从列表移除"));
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
                        } else if (LangKit.t("修改名称").equals(sel)) {
                            renameItem(it);
                        } else if (LangKit.t("文本前景").equals(sel)) {
                            textForeground(it, fk);
                        } else if (LangKit.t("选择前景").equals(sel)) {
                            chooseForegroundFromUrl(it, fk);
                        } else if (LangKit.t("获取前景").equals(sel)) {
                            createForeground(it, fk);
                        } else if (LangKit.t("清除前景").equals(sel)) {
                            Prefs.foreground(fk, null);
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
                .setNegativeButton(LangKit.t("关闭"), null)
                .create();
        dlg.show();
        // v41: 自绘行按弹窗实际底色取字色 (与 applyDialogInkPublic 同口径)
        boolean dark = false;
        try {
            dark = Palette.isDialogDark(dlg);
        } catch (Throwable t) {
            dark = false;
        }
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
        TextView tip = Widgets.text(c,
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
        btns.addView(dialogBtn(LangKit.t("清除"), new Runnable() {
            @Override
            public void run() {
                Prefs.setItemDesc(it.key, null);
                dlg.dismiss();
                changed();
                refreshOpenDialogs();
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
                AppRepo.invalidate();
                changed();
                refreshOpenDialogs();
                final String fk = newKey;
                final String fu = u;
                AppRepo.fetchWebIdentityAsync(getContext(), fk, fu,
                        new Runnable() {
                            @Override
                            public void run() {
                                try {
                                    changed();
                                } catch (Throwable t) {
                                    // 不崩
                                }
                            }
                        });
                Toast.makeText(getContext(), LangKit.t("已替换网址, 正在识别网站描述"),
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
        tv.setTextColor(0xFF3F86D6);
        GradientDrawable g = new GradientDrawable();
        g.setColor(0x1E5698C3);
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

    /** 供轮盘编辑态复用: 对任意页的项弹出同一套完整选项窗口 */
    public void itemMenuFor(final AppRepo.Item it, int pageIdx) {
        showMenu(it, pageIdx);
    }

    public void changed() {
        if (cb != null) {
            cb.onAppsChanged();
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
                int iconPx = Math.max(dp(40), Math.round((dp(36)
                        + (dp(72) - dp(36)) * Prefs.ratioIcon() / 100f)));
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
            if (v == null) {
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
            // 未落在格内时仍沿用中心穿越判定 (图二中心到右侧部位)
            if (!inside && !crossedCenter(gapV, k, rawX, rawY)) {
                return;
            }
            // 缺口直接移到 k: 沿途槽位内容逐格让入旧缺口 (旋转一格),
            // 网格恒保持铺满, 无整列搬空
            int dir = k > gapV ? 1 : -1;
            int cur = gapV;
            while (cur != k) {
                int cand = cur + dir;
                if (cand < 0 || cand >= snapViews.length) {
                    break;
                }
                int mover = occupantOfSlot(cand);
                if (mover >= 0) {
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
                int k = nearestViewAt(dragPX, dragPY);
                if (k >= 0 && k != home) {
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
                            13, 0xFF3F86D6, true);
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
            g.setColor(0x183F86D6);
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
        TextView go = Widgets.text(c, LangKit.t("搜索"), 13, 0xFF3F86D6, true);
        go.setGravity(Gravity.CENTER);
        go.setPadding(dp(14), dp(7), dp(14), dp(7));
        GradientDrawable gg = new GradientDrawable();
        gg.setCornerRadius(dp(15));
        gg.setColor(0x223F86D6);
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
        sv.setOnScrollChangeListener(
                new android.view.View.OnScrollChangeListener() {
            @Override
            public void onScrollChange(View v, int x, int y, int ox, int oy) {
                Object t = grid.getTag();
                if (!(t instanceof Runnable)) {
                    return;
                }
                try {
                    int far = y + v.getHeight() + dp(200);
                    if (far >= grid.getHeight()) {
                        ((Runnable) t).run();
                    }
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
                13, 0xFF3F86D6, true);
        localBtn.setGravity(Gravity.CENTER);
        localBtn.setPadding(dp(10), dp(9), dp(10), dp(9));
        GradientDrawable lg = new GradientDrawable();
        lg.setCornerRadius(dp(12));
        lg.setColor(0x183F86D6);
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
        dlgBox[0] = new android.app.AlertDialog.Builder(
                c, android.R.style.Theme_DeviceDefault_Dialog_NoActionBar)
                .setTitle(LangKit.t("选择前景 · 图标库"))
                .setView(root)
                .setNegativeButton(LangKit.t("取消"), null)
                .create();
        dlgBox[0].show();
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
            g.setColor(i == sel ? 0x2E3F86D6 : 0x00000000);
            tbs[i].setBackground(g);
            tbs[i].setTextColor(i == sel ? 0xFFFFFFFF : 0xAA3F86D6);
        }
    }

    // ---------- 图标库 (v29): 谷歌 Material Symbols 全库, 按类型分类 ----------
    // 数据层 = MsLib (4133 枚默认变体 / 14 类); 下载缓存 =
    // @iconify-json/material-symbols icons.json (jsDelivr 三路镜像,
    // 一次缓存离线可复用); 选取 = 矢量体直存 (不再逐枚联网取图)。

    /** 集合 JSON 直链 (v26: 逐集合独立包; v44 直链也换国内快源) */
    private static String collectionUrl(String prefix) {
        return "https://registry.npmmirror.com/@iconify-json/"
                + prefix + "/latest/files/icons.json";
    }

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
                        final TextView[] footer = {null};
                        final int chunk = 96;
                        final Runnable[] append = {null};
                        append[0] = new Runnable() {
                            @Override
                            public void run() {
                                if (gen.get() != myGen
                                        || built[0] >= total) {
                                    return;
                                }
                                if (footer[0] != null) {
                                    area.removeView(footer[0]);
                                    footer[0] = null;
                                }
                                int end = Math.min(total, built[0] + chunk);
                                java.util.ArrayList<ImageView> cells =
                                        new java.util.ArrayList<ImageView>();
                                java.util.ArrayList<String> svgs =
                                        new java.util.ArrayList<String>();
                                java.util.ArrayList<String> labels =
                                        new java.util.ArrayList<String>();
                                for (int i = built[0]; i < end; i++) {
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
                                buildForegroundRows(area, cells, svgs,
                                        null, labels, fk, dlgBox);
                                loadForegroundPreviews(gen, myGen, cells,
                                        svgs, null);
                                built[0] = end;
                                if (built[0] < total) {
                                    TextView ft = Widgets.text(c,
                                            LangKit.f("已显示 {0} / 共 {1} 枚 · 上滑或点此继续加载",
                                                    built[0], total),
                                            10.5f, dlgInk(c, dlgBox, 0xAA), true);
                                    ft.setGravity(Gravity.CENTER);
                                    ft.setPadding(dp(6), dp(10), dp(6),
                                            dp(12));
                                    ft.setOnClickListener(
                                            new OnClickListener() {
                                        @Override
                                        public void onClick(View v) {
                                            append[0].run();
                                        }
                                    });
                                    footer[0] = ft;
                                    area.addView(ft, new LinearLayout.LayoutParams(
                                            ViewGroup.LayoutParams.MATCH_PARENT,
                                            ViewGroup.LayoutParams.WRAP_CONTENT));
                                } else if (total > chunk) {
                                    TextView ft = Widgets.text(c,
                                            LangKit.f("已显示全部 {0} 枚", total),
                                            10.5f, dlgInk(c, dlgBox, 0x77), false);
                                    ft.setGravity(Gravity.CENTER);
                                    ft.setPadding(dp(6), dp(10), dp(6),
                                            dp(12));
                                    footer[0] = ft;
                                    area.addView(ft, new LinearLayout.LayoutParams(
                                            ViewGroup.LayoutParams.MATCH_PARENT,
                                            ViewGroup.LayoutParams.WRAP_CONTENT));
                                }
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
                            svg = SvgKit.trace(b);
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

    /** 单/多路径 SVG -> 位图 (描摹用; 解析 path 的 d 属性) */
    private static Bitmap svgToBitmap(byte[] data, int size) {
        try {
            String xml = new String(data, java.nio.charset.StandardCharsets.UTF_8);
            java.util.ArrayList<String> ds = new java.util.ArrayList<String>();
            // 逐个 <path> 解析: 跳过 fill="none" 的占位矩形 (Google 图标首路径)
            java.util.regex.Matcher pm = java.util.regex.Pattern
                    .compile("<path[^>]*>")
                    .matcher(xml);
            while (pm.find()) {
                String tag = pm.group();
                if (tag.contains("fill=\"none\"")
                        || tag.contains("fill='none'")) {
                    continue;
                }
                java.util.regex.Matcher dm = java.util.regex.Pattern
                        .compile("d\\s*=\\s*[\"\']([^\"\']+)[\"\']")
                        .matcher(tag);
                if (dm.find()) {
                    ds.add(dm.group(1));
                }
            }
            if (ds.isEmpty()) {
                return null;
            }
            android.graphics.Path path = new android.graphics.Path();
            for (String d : ds) {
                SvgKit.parsePath(d, path);
            }
            android.graphics.RectF b = new android.graphics.RectF();
            path.computeBounds(b, true);
            if (b.isEmpty()) {
                return null;
            }
            Bitmap bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
            Canvas cv = new Canvas(bmp);
            float sc = size * 0.9f / Math.max(1f, Math.max(b.width(), b.height()));
            cv.translate((size - b.width() * sc) / 2f - b.left * sc,
                    (size - b.height() * sc) / 2f - b.top * sc);
            cv.scale(sc, sc);
            Paint pt = new Paint(Paint.ANTI_ALIAS_FLAG);
            pt.setColor(0xFF000000);
            pt.setStyle(Paint.Style.FILL);
            cv.drawPath(path, pt);
            return bmp;
        } catch (Throwable t) {
            return null;
        }
    }

    /** 获取前景 (v59 恢复 v41 行为): 未蒙形原图 -> SVG 描摹成矢量前景
     *  (后台线程) —— 图标背景透出页色, 前景形状染前景墨色 (#7FECAD);
     *  v45..v58 的 "整个图标原样作前景 (i:icon)" 真机无效: 原图自带
     *  底板, 染墨后整块实心 (观感 = 图标变成一坨纯色), 按反馈撤销 */
    private void createForeground(final AppRepo.Item it, final String fk) {
        Toast.makeText(getContext(), LangKit.t("正在转换为矢量前景…"),
                Toast.LENGTH_SHORT).show();
        final Context c = getContext();
        new Thread(new Runnable() {
            @Override
            public void run() {
                String svg = null;
                try {
                    int size = 96;
                    Bitmap b = Bitmap.createBitmap(size, size,
                            Bitmap.Config.ARGB_8888);
                    Canvas cv = new Canvas(b);
                    Drawable src = null;
                    try {
                        // 用未蒙形原图描摹 (蒙形图标四角透明, 抠底洪泛剔
                        // 不掉图标底板, 前景会变成实心圆)
                        src = AppRepo.rawIconFor(c, it);
                    } catch (Throwable t0) {
                        src = null;
                    }
                    if (src == null) {
                        try {
                            src = AppRepo.iconFor(c, it, Prefs.iconStyle());
                        } catch (Throwable t1) {
                            src = null;
                        }
                    }
                    if (src != null) {
                        Drawable m = src.mutate();
                        m.setBounds(0, 0, size, size);
                        m.draw(cv);
                        svg = SvgKit.trace(b);
                    }
                    b.recycle();
                } catch (Throwable t) {
                    svg = null;
                }
                final String out = svg;
                ((PanelActivity) c).runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (out == null) {
                            Toast.makeText(c, LangKit.t("该图标无法转换为矢量"),
                                    Toast.LENGTH_SHORT).show();
                            return;
                        }
                        Prefs.foreground(fk, SvgKit.encode('v', out));
                        // 清图标渲染缓存 (v58 同款: 立即重绘新前景)
                        AppRepo.invalidateIcons();
                        changed();
                    }
                });
            }
        }).start();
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
    public static EngineViews.WheelPanel hostWheel;

    private void playRemoveAnimation(final Context tc, final AppRepo.Item it,
                                     final Runnable onDone) {
        try {
            View cell = findCellByTag(this, it.flat());
            ImageView iv = cell != null ? findIconView(cell) : null;
            if (cell == null || iv == null || iv.getVisibility() != View.VISIBLE
                    || iv.getWidth() <= 0 || iv.getHeight() <= 0) {
                // v78: 轮盘引擎 —— 网格 cell 不存在, 改用轮盘上该项的
                // 图标位快照播放同一碎裂动画 (此前轮盘下直接删除无动画)
                if (playWheelRemoveAnimation(tc, it, onDone)) {
                    return;
                }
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

    /** v78: 轮盘引擎移除动画 —— 用轮盘上该项的图标位快照播放碎裂动画;
     *  定位失败 (项不在盘上/宿主未装配) 返回 false 由调用方直接删除 */
    private boolean playWheelRemoveAnimation(final Context tc,
                                             final AppRepo.Item it,
                                             final Runnable onDone) {
        try {
            if (Prefs.engineMode() != 1 || hostWheel == null) {
                return false;
            }
            int wIdx = -1;
            try {
                java.util.List<AppRepo.Item> its = AppRepo.pageItems(tc,
                        Prefs.curTab(), Prefs.matrixRows(), Prefs.matrixCols());
                for (int i = 0; i < its.size(); i++) {
                    if (it.flat().equals(its.get(i).flat())) {
                        wIdx = i;
                        break;
                    }
                }
            } catch (Throwable tIdx) {
                wIdx = -1;
            }
            if (wIdx < 0) {
                return false;
            }
            float[] q = hostWheel.itemIconRect(wIdx);
            if (q == null || q[2] <= 1f) {
                return false;
            }
            Drawable dr = AppRepo.iconFor(tc, it, Prefs.iconStyle());
            if (dr == null) {
                return false;
            }
            int side = Math.max(8, (int) (q[2] * 2f));
            Bitmap bmp = Bitmap.createBitmap(side, side,
                    Bitmap.Config.ARGB_8888);
            Canvas cv = new Canvas(bmp);
            dr.setBounds(0, 0, side, side);
            dr.draw(cv);
            android.view.ViewGroup content = (android.view.ViewGroup)
                    getRootView().findViewById(android.R.id.content);
            if (content == null) {
                return false;
            }
            int[] clo = new int[2];
            content.getLocationOnScreen(clo);
            float ox = q[0] - q[2] - clo[0];
            float oy = q[1] - q[2] - clo[1];
            final ShatterView sv = new ShatterView(tc, bmp, ox, oy, onDone);
            content.addView(sv, new android.view.ViewGroup.LayoutParams(
                    android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                    android.view.ViewGroup.LayoutParams.MATCH_PARENT));
            try {
                performHapticFeedback(
                        android.view.HapticFeedbackConstants.LONG_PRESS);
            } catch (Throwable tH) {
                // 不崩
            }
            return true;
        } catch (Throwable t) {
            return false;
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
