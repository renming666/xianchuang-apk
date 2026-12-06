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
 * - 编辑态 (设定面板开启): 单击 = 选项菜单 (应用信息/修改名称/文本前景/
 *   获取前景/清除前景; 网址项另有 网址详情 = 修改名称/网址描述(AI 生成)/
 *   替换网址; v41 起 "从列表移除" 移除 —— 删除走长按拖入设定面板), 长按 =
 *   拖动 (页内重排 / 拖到分页栏跨页);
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
    /** 侧栏模式标记 (v18: 居左 = 纯竖排名牌, 居右 = 纯图标) */
    private boolean sideMode;
    /** 侧栏居右: 网格水平镜像 (与居左对称) */
    private boolean mirror;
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
        int w = sideCellW - dp(26);
        return Math.max(dp(22), Math.min(iconPx, w));
    }

    /** 侧栏居右 = 网格水平镜像 */
    public void setMirror(boolean m) {
        if (mirror != m) {
            mirror = m;
        }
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
        // v42: 同页重排 (编辑态切换/增删项/让位提交) 保留滚动位置 —— 只有
        // 真正切页才回顶 (宿主 scrollToTop); 修 "滚动到底行后打开设定面板/
        // 删除应用 又回到顶行"
        int keepY = vpScroll.getScrollY();
        boolean samePage = pageIdx == lastRebuildPage
                && rows == lastRebuildRows && cols == lastRebuildCols;
        if (!samePage) {
            keepY = 0;
        }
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
            int labelPos = Prefs.labelPos();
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
                        "未读取到应用", 11,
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
                    int slot = mirror ? (cols - 1 - cIdx) : cIdx;
                    int i = r * cols + slot;
                    try {
                        View cell = makeCell(i < items.size() ? items.get(i) : null,
                                iconPx, nameSp, labelPos, nameColor,
                                r, cIdx, contentRows, cols);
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
                    diag = "页项 " + AppRepo.specLineCount(pageIdx) + " 条 · 解析 "
                            + items.size() + " 条 · 应用 " + AppRepo.apps(getContext()).size()
                            + " 个 · " + rows + "x" + cols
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
                        "未读取到应用 (点 + 添加)", 11, 0xCCFFFFFF, false);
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
                        "列表为空" + (AppRepo.lastItemsError.length() > 0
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
        if (keepY > 0) {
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
            labelPos = Prefs.labelPos();
        } catch (Throwable t) {
            labelPos = 0;
        }
        // 名牌实测高: 文字行高 (约 1.32x 字号, 含字体上下留白) + 上下内边距 5dp
        int plateH = Math.round(namePx * 1.32f) + dp2(c, 5);
        int cellH = labelPos == 0 ? iconPx + plateH : iconPx;
        // 格 padding 上下各 2dp + 行间距 6dp
        return cellH + dp2(c, 4) + dp2(c, 6);
    }

    /** 网格内容高 (行数 x 实建行高 + 首行余量) */
    public static int contentHeight(Context c, int rows) {
        return Math.max(1, rows) * rowHeightPx(c) + dp2(c, 4);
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
        int ivSz = iconPx;
        if (sideMode && (labelPos == 1 || labelPos == 2)) {
            ivSz = sideIconPx(iconPx);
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
                cellIcon = AppRepo.letterDrawable(getContext(), it.label);
            } catch (Throwable t2) {
                cellIcon = null;
            }
        }
        iv.setImageDrawable(cellIcon);
        // v43: 前景占比落到显示层 (应用列表与轮盘同口径 0.4..1.3);
        // v47: 仅已创造前景 (v/t/i) 的项随 比例属·前景 缩放 ——
        // 无前景的基础应用/首字牌不缩放 (前景调节对其保持不起作用)
        try {
            if (AppRepo.hasForeground(it)) {
                float fs = Prefs.fgScale();
                if (fs > 1.001f || fs < 0.999f) {
                    float s = Math.max(0.4f, Math.min(1.3f, fs));
                    iv.setPivotX(ivSz / 2f);
                    iv.setPivotY(ivSz / 2f);
                    iv.setScaleX(s);
                    iv.setScaleY(s);
                }
            }
        } catch (Throwable tS) {
            // 不崩
        }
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
        } else if (labelPos == 1 && sideMode && !noLabel) {
            // 侧栏展开列表 · 名称居左 (v23): 窄竖排名牌 + 图标 (白板图示排版)
            View plate = namePlate(it, nameSp, ivSz);
            cell.addView(plate, new LinearLayout.LayoutParams(
                    dp(24), ivSz));
            cell.addView(iconCol, new LinearLayout.LayoutParams(
                    ivSz, ivSz));
        } else if (labelPos == 2 && sideMode && !noLabel) {
            // 侧栏展开列表 · 名称居右 (v23): 图标 + 窄竖排名牌
            cell.addView(iconCol, new LinearLayout.LayoutParams(
                    ivSz, ivSz));
            View plate = namePlate(it, nameSp, ivSz);
            cell.addView(plate, new LinearLayout.LayoutParams(
                    dp(24), ivSz));
        } else if (labelPos == 1 && !noLabel) {
            // 名称居左 (底部): 窄竖排名牌在左 + 图标在右
            View plate = namePlate(it, nameSp, iconPx);
            LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(
                    dp(24), iconPx);
            plp.rightMargin = dp(6);
            cell.addView(plate, plp);
            cell.addView(iconCol, new LinearLayout.LayoutParams(
                    LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT));
        } else if (labelPos == 2 && !noLabel) {
            // 名称居右 (底部): 图标在左 + 窄竖排名牌在右
            cell.addView(iconCol, new LinearLayout.LayoutParams(
                    LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT));
            LinearLayout.LayoutParams iclp =
                    (LinearLayout.LayoutParams) iconCol.getLayoutParams();
            iclp.rightMargin = dp(6);
            View plate = namePlate(it, nameSp, iconPx);
            cell.addView(plate, new LinearLayout.LayoutParams(
                    dp(24), iconPx));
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

    /** 启动: 小窗 = freeform; v20: 长按小窗不再退出面板 (任意方位模式);
     *  v36: 小窗启动挂起面板断言 —— 若 ROM 小窗模式切换把面板压到后台,
     *  onStop 后自动拉回 (长按两次开小窗不再退出主页面板) */
    private void launch(AppRepo.Item it, boolean freeform) {
        // 小窗浮在面板旁, 面板保持开启 (v20: 底部/侧栏一致)
        boolean keepPanel = freeform;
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
                Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(it.url));
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                if (freeform) {
                    Freeform.openIntent(getContext(), i);
                } else {
                    getContext().startActivity(i);
                }
                if (!keepPanel) {
                    act.finishQuietly();
                }
                return;
            }
            if (it.kind == AppRepo.KIND_SHORTCUT) {
                if (!AppRepo.startShortcut(getContext(), it.pkg, it.shortId)) {
                    Toast.makeText(getContext(), "无法打开该快捷方式",
                            Toast.LENGTH_SHORT).show();
                }
                if (!keepPanel) {
                    act.finishQuietly();
                }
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
                if (!keepPanel) {
                    act.finishQuietly();
                }
                return;
            }
            if (freeform) {
                if (!Freeform.open(getContext(), it.pkg)) {
                    it.launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    getContext().startActivity(it.launch);
                }
            } else {
                it.launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                getContext().startActivity(it.launch);
            }
            if (!keepPanel) {
                act.finishQuietly();
            }
        } catch (Throwable t) {
            Toast.makeText(getContext(), "打开失败", Toast.LENGTH_SHORT).show();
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
     * 竖排名牌方块 (名称在左/右, v22 重做): 圆角方块 = 壁纸取色, 文字
     * 直立自上而下逐字堆叠 (真正的纵向显示, 不再整行旋转 90°);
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
        VerticalLabel vl = new VerticalLabel(getContext(), it.label, sizePx,
                Palette.labelOnBase(wallColor | 0xFF000000));
        plate.addView(vl, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        return plate;
    }

    /** 竖排文字 (字符直立, 自上而下; 超长中段省略保首末字) */
    private static final class VerticalLabel extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final String text;
        private final float sizePx;
        private final int color;

        VerticalLabel(Context c, String t, float sizePx, int color) {
            super(c);
            text = t == null ? "" : t;
            this.sizePx = sizePx;
            this.color = color;
        }

        @Override
        protected void onDraw(Canvas c) {
            int w = getWidth();
            int h = getHeight();
            if (w <= 0 || h <= 0 || text.length() == 0) {
                return;
            }
            p.setTextAlign(Paint.Align.CENTER);
            p.setTextSize(sizePx);
            // v34: 竖排名牌同用全局字体 (含自设) —— 修 应用列表不渲染字体
            p.setTypeface(FontKit.current(getContext()));
            p.setColor(color);
            float step = sizePx * 1.08f;
            int max = Math.max(1, (int) ((h - step * 0.2f) / step));
            int[] cps = text.codePoints().toArray();
            String s;
            if (cps.length > max) {
                // v32: 取消省略号 —— 整字截断即可 (不再补 "…")
                StringBuilder sb = new StringBuilder();
                for (int i = 0; i < max && i < cps.length; i++) {
                    sb.appendCodePoint(cps[i]);
                }
                s = sb.toString();
            } else {
                s = text;
            }
            int[] out = s.codePoints().toArray();
            float total = out.length * step;
            float y = (h - total) / 2f + step / 2f
                    - (p.descent() + p.ascent()) / 2f;
            for (int cp : out) {
                c.drawText(new String(Character.toChars(cp)), w / 2f, y, p);
                y += step;
            }
        }
    }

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
        final String fk = AppRepo.fgKeyOf(it);
        final boolean hasUrl = AppRepo.isWebItem(it);
        java.util.ArrayList<String> rows = new java.util.ArrayList<String>();
        if (hasUrl) {
            rows.add("网址详情");
        } else {
            rows.add("修改名称");
        }
        rows.add("文本前景");
        rows.add("选择前景");
        rows.add("获取前景");
        rows.add("清除前景");
        final String[] items = rows.toArray(new String[rows.size()]);
        final String name = it.label != null && it.label.length() > 0
                ? it.label : "未命名项";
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
                .setItems(items, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int w) {
                        String sel = items[w];
                        if ("网址详情".equals(sel)) {
                            showWebDetails(it);
                        } else if ("修改名称".equals(sel)) {
                            renameItem(it);
                        } else if ("文本前景".equals(sel)) {
                            textForeground(it, fk);
                        } else if ("选择前景".equals(sel)) {
                            chooseForegroundFromUrl(it, fk);
                        } else if ("获取前景".equals(sel)) {
                            createForeground(it, fk);
                        } else if ("清除前景".equals(sel)) {
                            Prefs.foreground(fk, null);
                            changed();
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
        root.addView(detailRow(c, "修改名称", it.label != null ? it.label : "",
                new Runnable() {
                    @Override
                    public void run() {
                        renameItem(it);
                    }
                }, inkTitle, inkSub));
        root.addView(detailRow(c, "网址描述",
                desc.length() > 0 ? name + "：" + desc
                        : name + "：暂无描述 (可手动填写或 AI 生成)",
                new Runnable() {
                    @Override
                    public void run() {
                        editWebDesc(it, name, url, desc);
                    }
                }, inkTitle, inkSub));
        root.addView(detailRow(c, "替换网址", url, new Runnable() {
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
                .setTitle("网址详情")
                .setView(sc)
                .setNegativeButton("关闭", null)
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
     * 网址描述编辑 (v41): 手动修改 + "AI 分析并生成" —— 调用 繁项 › AI 接口
     * 配置的 OpenAI 兼容接口, 抓取网页文本摘录后生成一句 ≤48 字描述,
     * 填入输入框 (可再修改), 确认即落盘 (空 = 清除描述)。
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
        et.setHint("一句不超过 48 字的网站描述");
        et.setText(curDesc == null ? "" : curDesc);
        et.setSelection(et.getText().length());
        LinearLayout root = new LinearLayout(c);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(8), dp(16), dp(2));
        root.addView(et, new LinearLayout.LayoutParams(
                LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        TextView tip = Widgets.text(c,
                "AI 生成需在 设定 › 繁项 › AI 接口 填写接口地址与模型", 10.5f,
                0xFF7A848E, false);
        tip.setPadding(0, dp(6), 0, 0);
        root.addView(tip, new LinearLayout.LayoutParams(
                LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        final android.app.AlertDialog dlg = new android.app.AlertDialog.Builder(
                c, android.R.style.Theme_DeviceDefault_Dialog_NoActionBar)
                .setTitle("网址描述 · " + site)
                .setView(root)
                .create();
        LinearLayout btns = new LinearLayout(c);
        btns.setOrientation(LinearLayout.HORIZONTAL);
        btns.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        blp.topMargin = dp(12);
        root.addView(btns, blp);
        // 自引用 (按钮内回调要改自身透明度): 经单元素数组转发
        final TextView[] aiRef = new TextView[1];
        TextView aiBtn = dialogBtn("AI 分析并生成", new Runnable() {
            @Override
            public void run() {
                if (!AiKit.configured()) {
                    Toast.makeText(c, "请先在 设定 › 繁项 › AI 接口 配置",
                            Toast.LENGTH_SHORT).show();
                    return;
                }
                if (aiRef[0] != null) {
                    aiRef[0].setAlpha(0.5f);
                }
                Toast.makeText(c, "AI 正在分析网页并生成描述…",
                        Toast.LENGTH_SHORT).show();
                AiKit.describeUrl(c, url, site, et.getText().toString().trim(),
                        new AiKit.Callback() {
                            @Override
                            public void onDone(final String text) {
                                if (aiRef[0] != null) {
                                    aiRef[0].setAlpha(1f);
                                }
                                if (text != null && text.trim().length() > 0) {
                                    et.setText(text.trim());
                                    et.setSelection(et.getText().length());
                                    Toast.makeText(c, "已生成, 可修改后点确认",
                                            Toast.LENGTH_SHORT).show();
                                } else {
                                    Toast.makeText(c, "AI 未返回描述",
                                            Toast.LENGTH_SHORT).show();
                                }
                            }

                            @Override
                            public void onFail(String msg) {
                                if (aiRef[0] != null) {
                                    aiRef[0].setAlpha(1f);
                                }
                                Toast.makeText(c, "AI 生成失败: " + msg,
                                        Toast.LENGTH_LONG).show();
                            }
                        });
            }
        });
        aiRef[0] = aiBtn;
        aiBtn.setTextColor(0xFF2E7D5B);
        btns.addView(aiBtn);
        btns.addView(dialogBtn("取消", new Runnable() {
            @Override
            public void run() {
                dlg.dismiss();
            }
        }));
        btns.addView(dialogBtn("清除", new Runnable() {
            @Override
            public void run() {
                Prefs.setItemDesc(it.key, null);
                dlg.dismiss();
                changed();
            }
        }));
        btns.addView(dialogBtn("确认", new Runnable() {
            @Override
            public void run() {
                String s = et.getText().toString().trim();
                Prefs.setItemDesc(it.key, s.length() == 0 ? null : s);
                dlg.dismiss();
                changed();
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
                "保留名称与图标, 自动重新识别网站描述", 11, 0xFF7A848E, false);
        tip.setPadding(0, dp(6), 0, 0);
        root.addView(tip, new LinearLayout.LayoutParams(
                LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        final android.app.AlertDialog dlg = new android.app.AlertDialog.Builder(
                getContext(), android.R.style.Theme_DeviceDefault_Dialog_NoActionBar)
                .setTitle("替换网址")
                .setView(root)
                .create();
        LinearLayout btns = new LinearLayout(getContext());
        btns.setOrientation(LinearLayout.HORIZONTAL);
        btns.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        blp.topMargin = dp(12);
        root.addView(btns, blp);
        btns.addView(dialogBtn("取消", new Runnable() {
            @Override
            public void run() {
                dlg.dismiss();
            }
        }));
        btns.addView(dialogBtn("确认", new Runnable() {
            @Override
            public void run() {
                String u = et.getText().toString().trim();
                if (u.length() == 0) {
                    Toast.makeText(getContext(), "请输入网址",
                            Toast.LENGTH_SHORT).show();
                    return;
                }
                if (!u.startsWith("http://") && !u.startsWith("https://")) {
                    u = "https://" + u;
                }
                if (u.equals(oldUrl)) {
                    dlg.dismiss();
                    return;
                }
                String newKey;
                int bar = it.key.indexOf('|');
                String namePart = bar > 2
                        ? it.key.substring(2, bar)
                        : (it.label != null ? it.label : "网站");
                namePart = namePart.replace('|', '/').replace('\n', ' ');
                if (it.kind == AppRepo.KIND_WEB) {
                    newKey = "w:" + namePart + "|" + u;
                } else {
                    try {
                        Intent ni = new Intent(it.launch);
                        ni.setData(Uri.parse(u));
                        newKey = "i:" + namePart + "|" + ni.toUri(0);
                    } catch (Throwable t) {
                        Toast.makeText(getContext(), "网址无法解析",
                                Toast.LENGTH_SHORT).show();
                        return;
                    }
                }
                if (AppRepo.anyPageHas(newKey)) {
                    Toast.makeText(getContext(), "该网址已在列表中",
                            Toast.LENGTH_SHORT).show();
                    return;
                }
                boolean ok = AppRepo.replaceItemKey(getContext(),
                        menuPage, it.key, newKey);
                if (!ok) {
                    Toast.makeText(getContext(), "替换失败 (或该网址已在本页)",
                            Toast.LENGTH_SHORT).show();
                    return;
                }
                dlg.dismiss();
                AppRepo.invalidate();
                changed();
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
                Toast.makeText(getContext(), "已替换网址, 正在识别网站描述",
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
        et.setHint("留空 = 只显图标");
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
                .setTitle("修改名称")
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
            btns.addView(dialogBtn("重设", new Runnable() {
                @Override
                public void run() {
                    Prefs.setItemLabel(it.key, null);
                    dlg.dismiss();
                    changed();
                }
            }));
        }
        btns.addView(dialogBtn("取消", new Runnable() {
            @Override
            public void run() {
                dlg.dismiss();
            }
        }));
        btns.addView(dialogBtn("确认", new Runnable() {
            @Override
            public void run() {
                // v25: 空文本也落盘 (名称支持空文本显示); 重设 = null
                Prefs.setItemLabel(it.key, et.getText().toString().trim());
                dlg.dismiss();
                changed();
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

    // ================= 编辑态拖动 (长按 = 拖起; 排序 / 跨页 / 划到设定面板删除) =================

    private AppRepo.Item dragItem;
    private View dragCell;
    private ImageView dragGhost;
    private float dragPX;
    private float dragPY;
    private boolean dragDelete;    // v40: 幽灵划入设定面板 = 删除模式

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
            int size = src != null && src.getLayoutParams() != null
                    && src.getLayoutParams().width > 0
                    ? src.getLayoutParams().width
                    : Math.max(dp(40), Math.round((dp(36) + (dp(72) - dp(36))
                    * Prefs.ratioIcon() / 100f)));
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
                        // v40: 划入设定面板 = 删除模式 (提示 + 不做让位)
                        boolean del = act.pointInSheet(dragPX, dragPY);
                        if (del != dragDelete) {
                            dragDelete = del;
                            act.showDragDelete(del, dragPX, dragPY);
                        }
                        if (dragDelete) {
                            act.showDragDelete(true, dragPX, dragPY);
                            if (strip != null) {
                                strip.setHoverPage(-1);
                            }
                            return true;
                        }
                        act.showDragDelete(false, 0, 0);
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
    // 缺口跟随在 视图空间 进行 (纯几何, 不依赖数据映射, 镜像/转置天然正确);
    // 松手按最终缺口提交: 视图序读出数据序 -> 全量重写页项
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
                // 视图 k (行主序) 所显数据序: 镜像时列序反转
                int vc = i % cols;
                int dc = mirror ? (cols - 1 - vc) : vc;
                snapData[i] = (i - vc) + dc;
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
            int k = nearestViewAt(rawX, rawY);
            if (k < 0 || k == gapV) {
                return;
            }
            // 中心穿越判定: 手指越过目标格中心才让位 (图二中心到右侧部位)
            if (!crossedCenter(gapV, k, rawX, rawY)) {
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

    /** 按最终缺口提交视觉重排 (视图序读出数据序; 一项不丢) */
    private void commitVisualOrder(int pageIdx) {
        try {
            if (snapViews == null || snapData == null || gapV < 0
                    || snapDrag < 0) {
                return;
            }
            java.util.ArrayList<Integer> order = new java.util.ArrayList<Integer>();
            for (int s = 0; s < snapViews.length; s++) {
                if (s == gapV) {
                    order.add(snapDrag);
                    continue;
                }
                int m = occupantOfSlot(s);
                if (m >= 0 && snapViews[m].getTag() != null) {
                    order.add(snapData[m]);
                }
            }
            AppRepo.applyVisualOrder(getContext(), pageIdx, order);
        } catch (Throwable t) {
            // 不崩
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
            dragDelete = false;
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

    /** 拖动结束: 划到设定面板 = 删除; 落分页栏其他页签 = 跨页移动;
     *  落网格或当前页签 = 页内重排 (提交让位预览的同一缺口);
     *  取消 = 原样 */
    private void endDrag(boolean drop) {
        try {
            boolean del = dragDelete;
            int target = strip != null
                    ? strip.pageIndexAtScreen(dragPX, dragPY) : -1;
            if (strip != null) {
                strip.setHoverPage(-1);
            }
            try {
                if (getContext() instanceof PanelActivity) {
                    ((PanelActivity) getContext()).showDragDelete(false, 0, 0);
                    // v44: 收局部放大镜
                }
            } catch (Throwable tH) {
                // 不崩
            }
            resetNudges();
            if (drop && dragItem != null) {
                if (del) {
                    // v40: 划到设定面板松手 = 从列表删除
                    AppRepo.removeItem(getContext(), page, dragItem.key,
                            Prefs.matrixRows(), Prefs.matrixCols());
                    Toast.makeText(getContext(),
                            "已移除 " + (dragItem.label != null
                                    && dragItem.label.length() > 0
                                    ? dragItem.label : "项"),
                            Toast.LENGTH_SHORT).show();
                } else if (target >= 0 && target != page) {
                    if (AppRepo.moveItemToPage(getContext(), page,
                            dragItem.key, target)) {
                        Toast.makeText(getContext(),
                                "已移到 " + Prefs.pageName(target),
                                Toast.LENGTH_SHORT).show();
                    }
                } else {
                    // v40: 落网格 / 当前页签 / 分页栏邻域 = 按缺口提交重排
                    commitVisualOrder(page);
                }
                AppRepo.invalidate();
                changed();
            }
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
     */
    private void chooseForegroundFromUrl(final AppRepo.Item it, final String fk) {
        final Context c = getContext();
        final LinearLayout root = new LinearLayout(c);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(12), dp(8), dp(12), dp(4));
        final java.util.concurrent.atomic.AtomicInteger gen =
                new java.util.concurrent.atomic.AtomicInteger(0);
        final int[] mode = {0};
        final android.app.AlertDialog[] dlgBox =
                new android.app.AlertDialog[1];
        // 预览网格 (纵向滚动) —— 先声明, 供各源标签引用
        final LinearLayout grid = new LinearLayout(c);
        grid.setOrientation(LinearLayout.VERTICAL);
        final android.widget.EditText box = new android.widget.EditText(c);
        box.setSingleLine(true);
        // v38: 搜索改中文 (图标库标签已中文化); v40: 同时命中英文原名
        // (品牌词如 youtube), 大小写不敏感
        // v43: 提示字样去掉品牌词示例, 只留中文示例词
        box.setHint("关键词 (如 主页 / 星标 / 猫)");
        box.setTextSize(14);
        box.setTextColor(0xFFFFFFFF);
        box.setHintTextColor(0x88FFFFFF);
        // v40: 回车搜索 —— 键盘搜索键/回车即触发 (不必点 "搜索" 钮)
        box.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
        box.setInputType(android.text.InputType.TYPE_CLASS_TEXT);
        // 类型分类行 (v29): 14 类芯片横滚 + v40 "常用" (应用列表已用作
        // 前景的图标); 搜索 = 下方关键词行
        HorizontalScrollView tabsScroll = new HorizontalScrollView(c);
        tabsScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout tabs = new LinearLayout(c);
        tabs.setOrientation(LinearLayout.HORIZONTAL);
        final int tabN = MsLib.CAT_NAMES.length + 1;   // v40: + "常用"
        final TextView[] tbs = new TextView[tabN];
        for (int i = 0; i < tabN; i++) {
            final int mi = i;
            TextView tv = Widgets.text(c, i < MsLib.CAT_NAMES.length
                    ? MsLib.CAT_NAMES[i] : "常用", 13,
                    0xFF3F86D6, true);
            tv.setGravity(Gravity.CENTER);
            tv.setPadding(dp(14), dp(7), dp(14), dp(7));
            GradientDrawable g = new GradientDrawable();
            g.setCornerRadius(dp(15));
            g.setColor(0x00000000);
            tv.setBackground(g);
            LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            tlp.rightMargin = dp(8);
            tabs.addView(tv, tlp);
            tbs[i] = tv;
            tv.setOnClickListener(new OnClickListener() {
                @Override
                public void onClick(View v) {
                    mode[0] = mi;
                    restyleForegroundTabs(tbs, mi);
                    fillForegroundGrid(grid, gen, mi, "", fk, dlgBox);
                }
            });
        }
        restyleForegroundTabs(tbs, 0);
        // v40: 回车搜索 —— 键盘搜索键/回车即触发 (不必点 "搜索" 钮)
        box.setOnEditorActionListener(new android.widget.TextView.OnEditorActionListener() {
            @Override
            public boolean onEditorAction(android.widget.TextView tv, int actionId,
                                          android.view.KeyEvent ev) {
                if (actionId == android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH
                        || (ev != null && ev.getKeyCode()
                        == android.view.KeyEvent.KEYCODE_ENTER)) {
                    mode[0] = MsLib.CAT_NAMES.length + 1;   // 搜索模式
                    restyleForegroundTabs(tbs, MsLib.CAT_NAMES.length + 1);
                    fillForegroundGrid(grid, gen, mode[0],
                            box.getText().toString(), fk, dlgBox);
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
        TextView go = Widgets.text(c, "搜索", 13, 0xFF3F86D6, true);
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
                mode[0] = MsLib.CAT_NAMES.length + 1;
                restyleForegroundTabs(tbs, MsLib.CAT_NAMES.length + 1);
                fillForegroundGrid(grid, gen, mode[0], box.getText().toString(),
                        fk, dlgBox);
            }
        });
        android.widget.ScrollView sv = new android.widget.ScrollView(c);
        sv.addView(grid, new FrameLayout.LayoutParams(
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
        TextView localBtn = Widgets.text(c, "本地图片 (相册/文件选图作前景)",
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
                    Toast.makeText(c, "无法打开文件选择器", Toast.LENGTH_SHORT).show();
                }
            }
        });
        root.addView(localBtn, llp);
        dlgBox[0] = new android.app.AlertDialog.Builder(
                c, android.R.style.Theme_DeviceDefault_Dialog_NoActionBar)
                .setTitle("选择前景 · 图标库")
                .setView(root)
                .setNegativeButton("取消", null)
                .create();
        dlgBox[0].show();
        // v26: 图标库弹窗内容恒白字 (标签/名称/提示), 窗底强制深色自洽 ——
        // 亮色机型不再白字画白底
        try {
            dlgBox[0].getWindow().setBackgroundDrawableResource(
                    android.R.color.background_dark);
        } catch (Throwable t) {
            // 旧机型无此色回落主题底
        }
        fillForegroundGrid(grid, gen, 0, "", fk, dlgBox);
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
        TextView tip = Widgets.text(c, "整理中…", 12, 0x99FFFFFF, false);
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
                                    "还没有常用图标 —— 在应用列表项的 选择前景 里选过一次, 这里就会收集",
                                    12, 0x99FFFFFF, false);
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
                            hit = only.contains(nm);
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
     * 填充图标预览网格 (v29): mode 0..13 = 类型分类 (Material Symbols
     * 白名单解析, 按库序回填) / mode 14 = 常用 (v40, 应用列表已用作前景
     * 的图标) / mode 15 = 搜索 (全库缓存本地名过滤 + v40 合并 mdi 品牌源);
     * gen 失配 (切类/重搜) 即中止旧任务。
     */
    private void fillForegroundGrid(final LinearLayout grid,
                                    final java.util.concurrent.atomic.AtomicInteger gen,
                                    final int mode, final String query,
                                    final String fk,
                                    final android.app.AlertDialog[] dlgBox) {
        final Context c = getContext();
        final int myGen = gen.incrementAndGet();
        grid.removeAllViews();
        if (mode >= 0 && mode < MsLib.CAT_NAMES.length) {
            // 类型分类: 集合缓存 -> 白名单解析 -> 按库序回填 (一次缓存,
            // 离线复用; 大类只显前 320 枚, 关键词可缩小范围)
            java.util.HashSet<String> only = MsLib.set(mode);
            loadCollectionInto(grid, gen, myGen, "material-symbols", "",
                    fk, dlgBox, only, 320, mode);
            return;
        }
        if (mode == MsLib.CAT_NAMES.length) {
            // v40: 常用 —— 应用列表已用作前景的图标 (点选即复用)
            fillUsedForegrounds(grid, gen, myGen, fk, dlgBox);
            return;
        }
        // 搜索: 关键词本地过滤 (一次缓存全库, 离线即搜)
        TextView tip = Widgets.text(c, "搜索中…", 12, 0x99FFFFFF, false);
        tip.setGravity(Gravity.CENTER);
        tip.setPadding(dp(6), dp(16), dp(6), dp(16));
        grid.addView(tip, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        final String q = query == null ? "" : query.trim();
        if (q.length() == 0) {
            tip.setText("输入关键词后点搜索 (或按回车)");
            return;
        }
        new Thread(new Runnable() {
            @Override
            public void run() {
                java.util.ArrayList<String[]> rows = null;
                String failWhy = null;
                try {
                    File f = ensureCollection(c, "material-symbols");
                    rows = parseCollection(f, q, 120, null);
                } catch (Throwable t) {
                    failWhy = String.valueOf(t);
                }
                // v40: 品牌图标源合并搜索 —— material-symbols 无品牌图标
                // (youtube/google 等), mdi 全量补充; 一次下载缓存, 离线可用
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
                                            ? "搜索失败 ("
                                            + shortNetErr(failReason)
                                            + "); 首次联网后可离线搜索"
                                            : "没有匹配的图标",
                                    12, 0x99FFFFFF, false);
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
            return "网络不可用";
        }
        if (t.contains("HTTP 403")) {
            return "源站拒绝 (403)";
        }
        if (t.contains("HTTP 4")) {
            return "源站 " + t.substring(t.indexOf("HTTP"),
                    Math.min(t.length(), t.indexOf("HTTP") + 8));
        }
        if (t.contains("HTTP 5")) {
            return "源站故障 (" + t.substring(t.indexOf("HTTP"),
                    Math.min(t.length(), t.indexOf("HTTP") + 8)) + ")";
        }
        if (t.contains("timeout") || t.contains("TimedOut")
                || t.contains("connect timed")) {
            return "连接超时";
        }
        if (t.contains("UnknownHost") || t.contains("resolve")) {
            return "域名不可达";
        }
        if (t.contains("Network is unreachable")
                || t.contains("unreachable")) {
            return "网络不可用";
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
     * 集合加载入区 (后台线程): 缓存就绪 -> 流式解析 (query 本地过滤) ->
     * 网格回填; only 非空 = 白名单模式 (v29 类型分类), orderCat >= 0 =
     * 按 MsLib 库序回填; cap = 结果上限 (超限在末尾提示用关键词缩小)。
     */
    private void loadCollectionInto(final LinearLayout area,
                                    final java.util.concurrent.atomic.AtomicInteger gen,
                                    final int myGen, final String prefix,
                                    final String query, final String fk,
                                    final android.app.AlertDialog[] dlgBox) {
        loadCollectionInto(area, gen, myGen, prefix, query, fk, dlgBox,
                null, 120, -1);
    }

    private void loadCollectionInto(final LinearLayout area,
                                    final java.util.concurrent.atomic.AtomicInteger gen,
                                    final int myGen, final String prefix,
                                    final String query, final String fk,
                                    final android.app.AlertDialog[] dlgBox,
                                    final java.util.HashSet<String> only,
                                    final int cap, final int orderCat) {
        final Context c = getContext();
        TextView tip = Widgets.text(c, orderCat >= 0
                ? "图标库加载中" : "全库加载中", 12, 0x99FFFFFF, false);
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
                    rows = parseCollection(f, only == null ? query : "",
                            cap, only);
                    // v29: 类型分类按 MsLib 库序回填 (解析序 = JSON 序,
                    // 与分类内自然排序不同)
                    if (rows != null && orderCat >= 0 && rows.size() > 1) {
                        java.util.Collections.sort(rows,
                                new Comparator<String[]>() {
                            @Override
                            public int compare(String[] a, String[] b) {
                                int pa = MsLib.pos(a[0]);
                                int pb = MsLib.pos(b[0]);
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
                                    ? "图标库加载失败 (" + shortNetErr(failReason)
                                    + ")" : "没有匹配的图标", 12, 0x99FFFFFF,
                                    false);
                            tip2.setGravity(Gravity.CENTER);
                            tip2.setPadding(dp(6), dp(16), dp(6), dp(16));
                            area.addView(tip2, new LinearLayout.LayoutParams(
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
                                svgs.add(bodyToSvg(r[1], Float.parseFloat(r[2]),
                                        Float.parseFloat(r[3])));
                            } catch (Throwable t) {
                                svgs.add(bodyToSvg(r[1], 24f, 24f));
                            }
                        }
                        buildForegroundRows(area, cells, svgs, null, labels,
                                fk, dlgBox);
                        // v29: 大类截断提示 (cap 320)
                        if (out.size() >= cap) {
                            TextView more = Widgets.text(c,
                                    "已显示前 " + cap + " 枚 · 可用上方关键词缩小范围",
                                    10.5f, 0x88FFFFFF, false);
                            more.setGravity(Gravity.CENTER);
                            more.setPadding(dp(6), dp(8), dp(6), dp(12));
                            area.addView(more, new LinearLayout.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                    ViewGroup.LayoutParams.WRAP_CONTENT));
                        }
                        loadForegroundPreviews(gen, myGen, cells, svgs, null);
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
                TextView tv = Widgets.text(getContext(), label, 9,
                        0xDDFFFFFF, false);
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
                            Prefs.addLibFav(svg);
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
                Toast.makeText(getContext(), "该图标无法解析", Toast.LENGTH_SHORT).show();
                return;
            }
            Prefs.foreground(fk, SvgKit.encode('v', svg));
            changed();
            Toast.makeText(getContext(), "已设为前景", Toast.LENGTH_SHORT).show();
        } catch (Throwable t) {
            Toast.makeText(getContext(), "设置失败", Toast.LENGTH_SHORT).show();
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
                        if (!SvgKit.draw(cv, xml, 96, 0xFFE6E9EE)) {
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
        Toast.makeText(c, "正在获取云端图标…", Toast.LENGTH_SHORT).show();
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
                            Toast.makeText(c, "获取失败: 地址不可用或格式不支持",
                                    Toast.LENGTH_SHORT).show();
                            return;
                        }
                        Prefs.foreground(fk, SvgKit.encode('v', out));
                        changed();
                        Toast.makeText(c, "已设为前景", Toast.LENGTH_SHORT).show();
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

    /** 获取前景 (v45): 把整个应用/项图标原样作为前景 (不再描摹成矢量) ——
     *  存 "i:icon", 渲染层按形状裁形后满幅绘制原图 (页色垫底, 透明处透底) */
    private void createForeground(final AppRepo.Item it, final String fk) {
        try {
            Drawable d = AppRepo.rawIconFor(getContext(), it);
            if (d == null) {
                Toast.makeText(getContext(), "该图标无法获取", Toast.LENGTH_SHORT).show();
                return;
            }
        } catch (Throwable t) {
            Toast.makeText(getContext(), "该图标无法获取", Toast.LENGTH_SHORT).show();
            return;
        }
        Prefs.foreground(fk, "i:icon");
        AppRepo.invalidateIcons();
        changed();
        Toast.makeText(getContext(), "已将整个应用图标设为前景",
                Toast.LENGTH_SHORT).show();
    }

    /** 文本前景: 选择字体作为前景 (首字; v20 列出已导入的自设字体) */
    private void textForeground(final AppRepo.Item it, final String fk) {
        // v29: 文本前景 = 用户可填任意文本 (不再自动用名称首字) ——
        // 先弹文本输入 (留空 = 名称首字), 确认后再选字体
        final EditText et = new EditText(getContext());
        et.setSingleLine(true);
        et.setHint("输入任意文本作前景 (留空 = 名称首字)");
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
        new android.app.AlertDialog.Builder(
                getContext(), android.R.style.Theme_DeviceDefault_Dialog_NoActionBar)
                .setTitle("文本前景 · 输入文本")
                .setView(root)
                .setPositiveButton("确定",
                        new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int w) {
                        pickTextFont(it, fk, et.getText().toString());
                    }
                })
                .setNegativeButton("取消", null)
                .show();
    }

    /** 文本前景第二步: 选字体 (存 "t:<字体>|<文本>"; 留空回落首字) */
    private void pickTextFont(final AppRepo.Item it, final String fk,
                              final String text) {
        String[] imported = FontKit.importedNames();
        // v45: 预设只留 系统/黑体/宋体/等宽, 自设字体从索引 4 起
        String[] names = new String[5 + imported.length];
        names[0] = "系统";
        names[1] = "黑体";
        names[2] = "宋体";
        names[3] = "等宽";
        for (int i = 0; i < imported.length; i++) {
            names[4 + i] = imported[i];
        }
        names[names.length - 1] = "导入新字体";
        android.app.AlertDialog.Builder b = new android.app.AlertDialog.Builder(
                getContext(), android.R.style.Theme_DeviceDefault_Dialog_NoActionBar);
        b.setTitle("文本前景 · 选择字体");
        b.setItems(names, new DialogInterface.OnClickListener() {
            @Override
            public void onClick(DialogInterface d, int w) {
                if (w == names.length - 1) {
                    ((PanelActivity) getContext()).requestPickFontFor(fk, text);
                    return;
                }
                Prefs.foreground(fk, SvgKit.encode('t',
                        String.valueOf(w) + "|" + (text == null ? "" : text)));
                changed();
            }
        });
        b.setNegativeButton("取消", null);
        b.show();
    }
}
