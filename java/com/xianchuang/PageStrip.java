package com.xianchuang;

import android.animation.ValueAnimator;
import android.content.Context;
import android.content.DialogInterface;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.GradientDrawable;
import android.os.Vibrator;
import android.text.InputType;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

/**
 * 分页栏 (舷窗 v12, 两种排版同构):
 * - 底部面板 (顶栏) = 横排: 比例-分 = 分页栏高度 (22..42dp, v12 语义, 不再拉伸宽度);
 *   页签按面板横向区域权重均分, 全部可见;
 * - 侧栏窄条 = 纵排: 各页胶囊签竖排;
 * - 当前页 = 同色胶囊加粗白字 + 底部滑动指针 (无白框);
 * - 切换分页 = 指针 280ms 滑动 + 点击处水花环 + 本页三分损益音效 (t1..t9);
 * - 长按后拖动 = 换序 (v31: 页编辑弹窗已迁至设定面板 主题属分页栏);
 * - 编辑态 (设定面板开) = 单击 = 切页 (不再弹窗);
 * - 再点当前页签 = 展开/收拢 (侧栏窄条 <-> 完整面板)。
 * v109: 取消 "+" 显示 (列首/列尾/行尾/外层动作层/编辑态扳手 全部撤除,
 *   两窗口入口改由分页栏划动手势承担):
 *   - 纵排 (面板侧栏): 上划 = 打开设定面板 / 下划 = 打开添加应用窗口;
 *   - 横排 (面板底部): 左划 = 打开设定面板 / 右划 = 打开添加应用窗口;
 *   划动时手指划过的胶囊逐枚做液态果冻摆动 (挤压-回弹阻尼振荡),
 *   并随划过逐枚起 古代管弦—箜篌音效 (Sfx.orch, o1..o9, v110 重制)。
 * v110: 点击音效回退三分损益 —— v109 划动反馈判定过宽 (沿栏漂移 >10dp
 *   即起果冻+音效, 点击音被顶掉), 收紧为 沿栏主导且划程 >=16dp 才激活
 *   划动反馈; 轻漂点击 (<16dp 或横向漂移) 一律按点击处理, 三分损益
 *   点击音 (Sfx.page, t1..t9) + 水花 + 切页 全量恢复。
 */
public final class PageStrip extends FrameLayout {

    public interface Callbacks {
        void onPageSelected(int idx);

        void onPageStructureChanged();

        void onOpenSettings();

        void onAddPanel();

        void onCurrentPillTapped();

        /** v40: "笔" 符号点按 —— 修改当前页名称 / 页色 */
        void onPenTapped();
    }

    public static final int INDICATOR_BLUE = 0xFF5698C3;

    private final LinearLayout rail;
    private final Indicator indicator;
    private final Splash splash;
    private final Callbacks cb;
    private final Context ctx;
    private int pillH = 30;
    private int chipAlpha = 255;
    private TextView[] pills = new TextView[0];
    /** 纵向可用预算 px (PanelRoot 下发; 0 = 不限制) */
    private int railBudgetPx = 0;
    /** 拖项悬停页签 (落页高亮) */
    private int hoverPage = -1;
    /** true = 侧栏窄条纵排; false = 底部面板顶栏横排 */
    private boolean vertical = true;
    private boolean editMode;
    /** 侧栏折叠态 (窄条): 单击任意页签 = 展开到该页 */
    private boolean collapsed;

    /** 排版方向 (纵排 = 侧栏窄条 / 横排 = 底部顶栏); 变化即重建 */
    public void setVertical(boolean v) {
        if (vertical != v) {
            vertical = v;
            rebuild();
        }
    }

    /** 编辑态: 分页栏单击 = 切页 (v109 "+"/扳手位已撤, 两窗口入口 = 划动手势) */
    public void setEditMode(boolean e) {
        if (editMode != e) {
            editMode = e;
            rebuild();
        }
    }

    /** 侧栏折叠态标记 (窄条): 影响单击行为 */
    public void setCollapsed(boolean c) {
        if (collapsed != c) {
            collapsed = c;
            rebuild();
        }
    }

    /** 拖动换序状态
     *  v106: indHidden = 拖拽期间隐藏当前页指示 (侧栏抹痕云团+细蓝环 /
     *  底部指针杆) —— 拖拽时页签逐枚让位, 指示仍钉在原槽位不仅无意义,
     *  还被用户视为 "当前页线框" 干扰; 松手/取消即恢复 */
    private boolean indHidden;

    /** v106: 拖拽分页栏时隐藏/恢复当前页指示 (拖动开始置 true, 松手复位) */
    public void setIndicatorHidden(boolean h) {
        if (indHidden != h) {
            indHidden = h;
            indicator.setHidden(h);
        }
    }

    // 拖动换序状态
    private int downIdx = -1;
    private float downPos;
    private long downAt;
    private boolean moved;
    private boolean dragging;
    private boolean longPending;
    // v40: 页签拖入设定面板 = 删除模式
    private boolean pillDelete;
    // v30: 拖拽让位交互 —— 被拖页签跟手, 目标页签动画让入原位 (松手才提交)
    private View dragPill;
    private float pillDownX;
    private float pillDownY;
    private int hoverIdx = -1;
    private View[] pillViews;
    private float[] pillSlots;
    private final android.os.Handler handler = new android.os.Handler();
    private final Runnable longFire = new Runnable() {
        @Override
        public void run() {
            if (longPending && !moved && downIdx >= 0) {
                longPending = false;
                // 编辑态长按 = 进入拖动 (可换序); 页编辑改由 "笔" 符号触发
                dragging = true;
                // v106: 拖拽开始隐藏当前页指示 (线框不随拖拽跟手, 隐藏)
                setIndicatorHidden(true);
                try {
                    Vibrator vb = (Vibrator) ctx.getSystemService(
                            Context.VIBRATOR_SERVICE);
                    if (vb != null) {
                        vb.vibrate(24);
                    }
                } catch (Throwable t) {
                    // 无振动器不碍事
                }
                // v40: 拖动期间全部页签恒显胶囊 (签透明度调透明沉浸时,
                // 排序拖动也能看清每一枚), 松手恢复原透明度
                styleAllPills(true);
                snapPills();
            }
        }
    };

    public PageStrip(Context c, Callbacks callbacks) {
        super(c);
        ctx = c;
        cb = callbacks;
        rail = new LinearLayout(c);
        rail.setOrientation(LinearLayout.VERTICAL);
        rail.setGravity(Gravity.CENTER_HORIZONTAL);
        addView(rail, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT));
        indicator = new Indicator(c);
        indicator.setClickable(false);
        addView(indicator, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT));
        splash = new Splash(c);
        splash.setClickable(false);
        addView(splash, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT));
        setClipChildren(false);
    }

    private int dp(float v) {
        return Math.round(v * ctx.getResources().getDisplayMetrics().density);
    }

    /** 纵向可用预算 (PanelRoot 量定展开面板后下发; 页签过多时收缩块高保全部可见) */
    public void setRailBudget(int px) {
        railBudgetPx = px > 0 ? px : 0;
    }

    /**
     * 量算修正 (v19 底栏应用列表根治): 底部模式分页栏以 WRAP_CONTENT 参与
     * 纵排量算 —— 指示器/水花两层 MATCH_PARENT 孙层在 WRAP 量算下按
     * "父可用高" 取值, 令分页栏把面板整高吃满, 下方应用列表被挤成 0 高
     * (底栏列表全空、自 v3 加抹痕指针/水花层起损坏的根因)。
     * 现在 WRAP 情形只按页签行本体量高, 指示器/水花按该高度精确补齐;
     * EXACTLY (侧栏窄条/展开, 高度由宿主锁定) 走原路径不变。
     */
    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        if (MeasureSpec.getMode(hSpec) == MeasureSpec.EXACTLY) {
            super.onMeasure(wSpec, hSpec);
            return;
        }
        try {
            measureChildWithMargins(rail, wSpec, 0, hSpec, 0);
            int w = rail.getMeasuredWidth() + getPaddingLeft() + getPaddingRight();
            int h = rail.getMeasuredHeight() + getPaddingTop() + getPaddingBottom();
            setMeasuredDimension(resolveSize(getSuggestedMinimumWidth(), wSpec),
                    resolveSize(Math.max(h, getSuggestedMinimumHeight()), hSpec));
            int innerH = getMeasuredHeight() - getPaddingTop() - getPaddingBottom();
            int innerW = getMeasuredWidth() - getPaddingLeft() - getPaddingRight();
            measureChildWithMargins(indicator,
                    MeasureSpec.makeMeasureSpec(innerW, MeasureSpec.EXACTLY), 0,
                    MeasureSpec.makeMeasureSpec(Math.max(0, innerH),
                            MeasureSpec.EXACTLY), 0);
            measureChildWithMargins(splash,
                    MeasureSpec.makeMeasureSpec(innerW, MeasureSpec.EXACTLY), 0,
                    MeasureSpec.makeMeasureSpec(Math.max(0, innerH),
                            MeasureSpec.EXACTLY), 0);
        } catch (Throwable t) {
            super.onMeasure(wSpec, hSpec);
        }
    }

    /** 拖项悬停高亮 (目标页签放大) */
    public void setHoverPage(int idx) {
        if (idx == hoverPage) {
            return;
        }
        if (hoverPage >= 0 && hoverPage < pills.length && pills[hoverPage] != null) {
            pills[hoverPage].setScaleX(1f);
            pills[hoverPage].setScaleY(1f);
            pills[hoverPage].setAlpha(1f);
        }
        hoverPage = idx;
        if (idx >= 0 && idx < pills.length && pills[idx] != null) {
            // v47: 拖拽悬停 = 分页栏自身放大 (取消放大镜)
            pills[idx].setScaleX(1.22f);
            pills[idx].setScaleY(1.22f);
            pills[idx].setAlpha(1f);
        }
    }

    /** 重建分页栏 (纵排/横排均只剩页签本身; v109 符号已全部撤出) */
    public void rebuild() {
        try {
            for (ValueAnimator ja : jellyMap.values()) {
                ja.cancel();
            }
        } catch (Throwable t) {
            // 不崩
        }
        jellyMap.clear();
        rail.removeAllViews();
        rail.setOrientation(LinearLayout.VERTICAL);
        rail.setGravity(Gravity.CENTER_HORIZONTAL);
        int n = Prefs.pageCount();
        int cur = Prefs.curTab();
        // 比例-分页 (v12): 纵排 = 块高预算收缩; 横排 = 分页栏高度 22..42dp
        pillH = vertical ? fitPillH(n)
                : dp(22 + Math.round(20 * Math.max(0, Math.min(100,
                Prefs.ratioPage())) / 100f));
        // v74: 分页栏字号调大 (12 -> 14 / 9 页 10.5 -> 12)
        float textSp = vertical ? 14f : horizTextSp(n);
        chipAlpha = Math.round(255 * Math.max(0, Math.min(100,
                Prefs.lumPage())) / 100f);
        // v53: 加号/扳手 与 笔 移出分页栏 (独立动作层, 由 PanelRoot
        // 装配在 分页栏右上层 / 应用列表外侧) —— 分页栏只剩页签本身,
        // 横纵两排都不再内嵌符号
        // v109: 独立动作层一并撤除, 分页栏即全栏只剩页签
        pills = new TextView[n];
        for (int i = 0; i < n; i++) {
            pills[i] = makePill(i, cur, textSp);
        }
        if (vertical) {
            for (int i = 0; i < n; i++) {
                rail.addView(pills[i], pillLpV());
            }
        } else {
            try {
                rebuildHorizontal();
            } catch (Throwable t) {
                // 兜底: 简单一行 (签固定宽居中), 分页栏恒不空
                rail.removeAllViews();
                LinearLayout row = new LinearLayout(ctx);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                for (int i = 0; i < n; i++) {
                    row.addView(pills[i], pillLpH(dp(34)));
                }
                rail.addView(row, new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, dp(38)));
            }
        }
        // 指针对齐当前签 (布局后定位; 切页时滑动动画)
        post(new Runnable() {
            @Override
            public void run() {
                alignIndicator(!vertical && lastCur >= 0 && lastCur != cur);
            }
        });
        lastCur = cur;
    }

    private int lastCur = -1;

    /** "笔" 符号 (v40): 分页栏一旁, 点按 = 修改当前页名称/页色 */
    private View makePen() {
        Widgets.PenView w = new Widgets.PenView(ctx);
        w.setInk(0xFFFFFFFF);
        w.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                if (cb != null) {
                    cb.onPenTapped();
                }
            }
        });
        FrameLayout box = new FrameLayout(ctx);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(dp(26), dp(26),
                Gravity.CENTER);
        box.addView(w, lp);
        return box;
    }

    /**
     * 横排 (底部顶栏): 比例-分 = 分页栏高度 (块高在 rebuild 定, v12 语义);
     * v58: 页签按 面板横向区域 / 分页数 权重均分 (去掉 定宽/封顶/横向滚动
     * —— 旧 定宽+滚动 在 横屏/自由窗口 下会溢出裁边, 页1/页8 显示不全)。
     * v109: 行尾加号动作位已随 "+" 取消一并撤除, 整行只剩页签。
     */
    private void rebuildHorizontal() {
        int n = pills.length;
        int gap = dp(4);
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        for (int i = 0; i < n; i++) {
            LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(
                    0, pillH, 1f);
            plp.leftMargin = i == 0 ? 0 : gap / 2;
            plp.rightMargin = gap / 2;
            row.addView(pills[i], plp);
        }
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        hlp.topMargin = dp(2);
        hlp.bottomMargin = dp(5);
        hlp.leftMargin = dp(4);
        hlp.rightMargin = dp(4);
        rail.addView(row, hlp);
    }

    /** v53: 独立动作层 "笔" 符号 (页改名/页色; 是否入列由 PanelRoot 决定) */
    public View actionPen() {
        return makePen();
    }

    private LinearLayout.LayoutParams pillLpV() {
        // v25: 侧栏纵排间距收紧 (上下 4dp -> 2dp, 左右 4dp -> 2dp)
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, pillH);
        lp.topMargin = dp(2);
        lp.bottomMargin = dp(2);
        lp.leftMargin = dp(2);
        lp.rightMargin = dp(2);
        return lp;
    }

    private LinearLayout.LayoutParams pillLpH(int width) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                width, pillH);
        lp.topMargin = dp(2);
        return lp;
    }

    /**
     * 纵排胶囊块高: 有纵向预算时收缩块高 (最低 22dp) 保证全部页签完整可见。
     * v44 修 "行列属 页 调到 9 分页栏不显示 页9": 编辑态页签行上方有
     * 扳手 + 笔 两行 (各 30dp), 旧式只预留一行 —— 9 页时总高恰超预算
     * 一整行, 末签被面板下缘裁掉。按实际行数预留 (展开列表 = 扳手/加号
     * 一行 + 编辑态再多一行 笔)。
     */
    private int fitPillH(int n) {
        int h = dp(28);
        if (railBudgetPx > 0 && n > 0) {
            // v53: 分页栏只剩页签 (符号移出独立动作层), 不再预留符号行
            // v55: 页签块高 = 应用列表纵向长度 / 分页数 (不再 28dp 封顶)
            // —— 各分页自适应铺满应用列表纵向
            // v109: 列首/列尾加号位已随 "+" 取消撤除, 不再预留符号行
            int block = (railBudgetPx - dp(2)) / n - dp(4);
            h = Math.max(dp(22), block);
        }
        return h;
    }

    /** 横排字号 (v74 调大): 9 页及以上 12sp, 其余 14sp —— 保证 "页N"
     *  全名在收缩页签内可见, 日常页数字号更大更醒目 */
    private float horizTextSp(int n) {
        return n >= 9 ? 12f : 14f;
    }

    private TextView makePill(final int i, int cur, float textSp) {
        final TextView label = new TextView(ctx);
        // 侧栏模式 (纵排) 也显示页签名称 (此前误隐藏; v14 恢复显示)
        label.setText(Prefs.pageName(i));
        // v41: 页签文字挂全局字体 —— 分页栏 rebuild (开设定面板进编辑态 /
        // 结构变化) 在 PanelRoot.applyFont 之后新建 TextView, 不挂字体则
        // 文字回到系统默认 (拖动排序松手 refreshModel 才恢复); 现恒为自设字体
        label.setTypeface(FontKit.current(ctx));
        label.setTextSize(textSp);
        label.setGravity(Gravity.CENTER);
        label.setSingleLine(true);
        label.setPadding(dp(2), 0, dp(2), 0);
        final boolean isCur = i == cur;
        stylePill(label, i, isCur);
        label.setOnTouchListener(new OnTouchListener() {
            @Override
            public boolean onTouch(View v, MotionEvent ev) {
                return pillTouch(v, i, ev);
            }
        });
        return label;
    }

    /** 胶囊签外观: 全部 = 各自页色胶囊 + 白字; 当前页 = 加粗白字 (指针指示) */
    private void stylePill(TextView pill, int i, boolean isCur) {
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(pillH / 2f);
        int page = Prefs.pageColor(ctx, i);
        g.setColor((pillAlpha() << 24) | (page & 0x00FFFFFF));
        pill.setTextColor(0xFFFFFFFF);
        pill.getPaint().setFakeBoldText(isCur);
        pill.setBackground(g);
    }

    // v40: 拖动中全部页签恒显胶囊 (签透明/沉浸下排序拖动仍可见)
    private boolean pillOpaque;

    /** 拖动期间胶囊底透明度提升 (>=232), 平时 = 签透明度设定 */
    private int pillAlpha() {
        return pillOpaque ? Math.max(chipAlpha, 232) : chipAlpha;
    }

    /** 全部页签统一重刷胶囊底 (拖动加显 / 松手恢复) */
    private void styleAllPills(boolean opaque) {
        pillOpaque = opaque;
        try {
            int cur = Prefs.curTab();
            for (int i = 0; i < pills.length; i++) {
                if (pills[i] != null) {
                    stylePill(pills[i], i, i == cur);
                }
            }
        } catch (Throwable t) {
            // 不崩
        }
    }

    /**
     * 统一手势 (v11):
     * - 编辑态: 长按后拖动 = 换序; 单击 = 切页 (v31 不再弹页编辑弹窗);
     * - 非编辑态: 单击 = 选页 (再点当前页 = 展开/收拢);
     *   v109 划动手势 = 沿栏划过 (液态果冻 + 管弦音效), 划程超过阈值:
     *   纵排 上划 = 设定面板 / 下划 = 添加应用窗口;
     *   横排 左划 = 设定面板 / 右划 = 添加应用窗口。
     */
    private boolean pillTouch(View v, final int i, MotionEvent ev) {
        switch (ev.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downIdx = i;
                downPos = vertical ? ev.getRawY() : ev.getRawX();
                downAt = System.currentTimeMillis();
                moved = false;
                dragging = false;
                longPending = editMode;
                // v109: 划动手势起点 (反馈判定 + 划过胶囊记录)
                swipeX = ev.getRawX();
                swipeY = ev.getRawY();
                swipeJellyIdx = -1;
                // v110: 划动反馈未激活 (沿栏主导且 >=16dp 才激活)
                swipeEngaged = false;
                // v30: 让位交互登记 (被拖页签跟手, 目标页动画让位)
                dragPill = v;
                pillDownX = ev.getRawX();
                pillDownY = ev.getRawY();
                hoverIdx = -1;
                handler.removeCallbacks(longFire);
                if (editMode) {
                    handler.postDelayed(longFire, 420);
                }
                v.getParent().requestDisallowInterceptTouchEvent(true);
                return true;
            case MotionEvent.ACTION_MOVE: {
                float d = Math.abs((vertical ? ev.getRawY() : ev.getRawX())
                        - downPos);
                if (!moved && d > dp(10)) {
                    moved = true;
                    longPending = false;
                    handler.removeCallbacks(longFire);
                }
                // v110: 非编辑态划动 = 液态果冻 + 箜篌音效 (划过的胶囊逐枚
                // 触发); 反馈需沿栏方向主导且划程 >=16dp 才激活 (激活后
                // 持续到松手) —— 轻漂/横向漂移的点击不再被划动反馈劫持,
                // 点击回退三分损益音效
                if (!editMode && moved && !dragging) {
                    float sax = ev.getRawX() - swipeX;
                    float say = ev.getRawY() - swipeY;
                    float along = vertical ? say : sax;
                    float cross = vertical ? sax : say;
                    if (!swipeEngaged && Math.abs(along) >= dp(16)
                            && Math.abs(along) > Math.abs(cross)) {
                        swipeEngaged = true;
                    }
                    if (swipeEngaged) {
                        swipeFeedback(ev);
                    }
                }
                // 仅编辑态且长按已触发才拖动换序 (滑动本身不重排)
                if (moved && dragging && downIdx >= 0) {
                    // v40: 页签拖入设定面板 = 删除模式 (提示 + 不做让位)
                    boolean del = ctx instanceof PanelActivity
                            && ((PanelActivity) ctx).pointInSheet(ev.getRawX(),
                            ev.getRawY());
                    if (del != pillDelete) {
                        pillDelete = del;
                        if (ctx instanceof PanelActivity) {
                            ((PanelActivity) ctx).showDragDelete(del,
                                    ev.getRawX(), ev.getRawY());
                        }
                    }
                    if (dragPill != null) {
                        dragPill.setTranslationX(vertical ? 0f
                                : ev.getRawX() - pillDownX);
                        dragPill.setTranslationY(vertical
                                ? ev.getRawY() - pillDownY : 0f);
                    }
                    if (pillDelete) {
                        if (ctx instanceof PanelActivity) {
                            ((PanelActivity) ctx).showDragDelete(true,
                                    ev.getRawX(), ev.getRawY());
                        }
                        return true;
                    }
                    // v30: 让位交互 —— 页签本体跟手, 压到目标页中心时目标页
                    // 动画让入本位 (松手才提交 swapPages, 与图标拖拽同感)
                    int target = vertical ? pillIndexAt(ev.getRawY())
                            : pillIndexAtX(ev.getRawX());
                    if (target >= 0 && target != downIdx) {
                        if (target != hoverIdx) {
                            // v103: 让位目标变更时先把上一枚目标页签复位
                            // —— 旧式只叠加平移不复位, 连续下拖时途经的
                            // 页签逐枚堆到被拖页签原槽位 (视觉 "每往下拖
                            // 就有分页消失", 实为多枚叠在一处); 复位后每帧
                            // 只有一枚目标页签让位 (览落到游的初始位置)
                            if (hoverIdx >= 0 && pillViews != null
                                    && hoverIdx < pillViews.length
                                    && pillViews[hoverIdx] != null) {
                                pillViews[hoverIdx].animate()
                                        .translationX(0f).translationY(0f)
                                        .setDuration(120).start();
                            }
                            hoverIdx = target;
                            previewSwap(downIdx, target);
                        }
                    } else if (hoverIdx != -1) {
                        hoverIdx = -1;
                        resetSwapPreview();
                    }
                }
                return true;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                handler.removeCallbacks(longFire);
                longPending = false;
                boolean wasDrag = dragging;
                int committed = hoverIdx;
                boolean wasDelete = pillDelete && wasDrag;
                pillDelete = false;
                if (ctx instanceof PanelActivity) {
                    ((PanelActivity) ctx).showDragDelete(false, 0, 0);
                }
                // v40: 拖动结束恢复页签原透明度
                if (wasDrag) {
                    styleAllPills(false);
                    // v106: 松手恢复当前页指示 (先复位隐藏标记再重建, 让
                    // alignIndicator 重放定位/动画)
                    setIndicatorHidden(false);
                }
                dragging = false;
                hoverIdx = -1;
                dragPill = null;
                pillViews = null;
                pillSlots = null;
                int tapped = downIdx;
                downIdx = -1;
                if (wasDrag) {
                    // v40: 划到设定面板松手 = 删除该分页 (首页不可删);
                    // 否则松手才提交换序 (拖动中仅视觉让位); 提交后重建复位
                    if (wasDelete) {
                        String nm = Prefs.pageName(tapped);
                        if (Prefs.deletePage(tapped)) {
                            Toast.makeText(ctx,
                                    LangKit.f("已删除分页 {0}, 后续各页已前移", nm),
                                    Toast.LENGTH_SHORT).show();
                            if (cb != null) {
                                cb.onPageStructureChanged();
                            }
                            try {
                                ((PanelActivity) ctx).onPanelPageSwitched();
                            } catch (Throwable tS) {
                                // 设定面板未开则跳过
                            }
                            return true;
                        }
                        Toast.makeText(ctx, LangKit.t("该分页无法删除 (首页不可删)"),
                                Toast.LENGTH_SHORT).show();
                        rebuild();
                    } else if (committed >= 0 && tapped >= 0
                            && committed != tapped) {
                        swapPages(tapped, committed);
                    } else {
                        rebuild();
                    }
                }
                if (!wasDrag) {
                    // v109: 分页栏划动手势 (非编辑态) —— 沿栏划程超过阈值
                    // (>=34dp) 即开对应窗口: 纵排 上划/横排 左划 = 设定面板;
                    // 纵排 下划/横排 右划 = 添加应用窗口 (替代原 "+" 入口)
                    if (!editMode && moved
                            && ev.getActionMasked() == MotionEvent.ACTION_UP
                            && tapped >= 0) {
                        float ax = ev.getRawX() - swipeX;
                        float ay = ev.getRawY() - swipeY;
                        float along = vertical ? ay : ax;
                        float cross = vertical ? ax : ay;
                        if (Math.abs(along) >= dp(34)
                                && Math.abs(along) >= Math.abs(cross)) {
                            if (cb != null) {
                                if (along < 0) {
                                    cb.onOpenSettings();
                                } else {
                                    cb.onAddPanel();
                                }
                            }
                            return true;
                        }
                    }
                }
                if (!wasDrag
                        && ev.getActionMasked() == MotionEvent.ACTION_UP
                        && tapped >= 0
                        && (!moved || (!editMode && !swipeEngaged))) {
                    if (editMode) {
                        // v31: 编辑态单击不再弹 改名/页色 弹窗 (弹窗已迁至
                        // 设定面板 主题属分页栏); 单击 = 切页, 当前页不动作
                        if (Prefs.curTab() != tapped && cb != null) {
                            Prefs.curTab(tapped);
                            cb.onPageSelected(tapped);
                        }
                        return true;
                    }
                    // 点击: 切页 (再点当前页 = 展开/收拢); 音效 = 本页
                    // 三分损益五音 (t1..t9; v110 划动反馈不再劫持点击,
                    // 轻漂点击同样走本分支恢复点击音)
                    splashAt(v);
                    Sfx.page(ctx, tapped);
                    if (collapsed && !editMode) {
                        // 侧栏折叠态: 单击任意页签 = 展开快捷方式列表到该页
                        Prefs.curTab(tapped);
                        if (cb != null) {
                            cb.onCurrentPillTapped();
                        }
                    } else if (Prefs.curTab() == tapped) {
                        if (cb != null) {
                            cb.onCurrentPillTapped();
                        }
                    } else {
                        Prefs.curTab(tapped);
                        if (cb != null) {
                            cb.onPageSelected(tapped);
                        }
                    }
                } else if (wasDrag && cb != null) {
                    cb.onPageStructureChanged();
                }
                return true;
            default:
                return true;
        }
    }

    /** 屏幕 Y -> 胶囊签下标 (纵排; 子 0 = "+", 子 i+1 = 第 i 页) */
    /** 页签拖拽起拍 (v30): 快照页签视图与槽位坐标 (提交前仅视觉换位) */
    private void snapPills() {
        try {
            int n = Math.max(1, Prefs.pageCount());
            pillViews = new View[n];
            pillSlots = new float[n];
            if (vertical) {
                // v40: 直接取页签视图 (rail 可能含 "+/笔" 等额外子项)
                for (int i = 0; i < n; i++) {
                    View ch = pills[i];
                    pillViews[i] = ch;
                    pillSlots[i] = ch != null ? ch.getTop() : 0f;
                }
            } else {
                for (int i = 0; i < n && i < pills.length; i++) {
                    pillViews[i] = pills[i];
                    pillSlots[i] = pills[i] != null ? pills[i].getLeft() : 0f;
                }
            }
        } catch (Throwable t) {
            pillViews = null;
        }
    }

    /** 让位预览 (v30): 目标页签动画让入被拖页签的原槽位 (松手才提交) */
    private void previewSwap(int a, int b) {
        try {
            if (pillViews == null || a < 0 || b < 0
                    || a >= pillViews.length || b >= pillViews.length) {
                return;
            }
            View vb = pillViews[b];
            float d = pillSlots[a] - pillSlots[b];
            if (vb != null) {
                vb.animate().translationX(vertical ? 0f : d)
                        .translationY(vertical ? d : 0f)
                        .setDuration(140)
                        .setInterpolator(new android.view.animation.
                                DecelerateInterpolator()).start();
            }
        } catch (Throwable t) {
            // 不崩
        }
    }

    /** 复位让位预览 (回中/松手未换) */
    private void resetSwapPreview() {
        try {
            if (pillViews == null) {
                return;
            }
            for (View pv : pillViews) {
                if (pv != null && (pv.getTranslationX() != 0f
                        || pv.getTranslationY() != 0f)) {
                    pv.animate().translationX(0f).translationY(0f)
                            .setDuration(120).start();
                }
            }
        } catch (Throwable t) {
            // 不崩
        }
    }

    /** 页签拖拽起拍 (v30) */
    private void snapPills2() {
    }

    // ---- v109/v110: 分页栏划动手势 (液态果冻 + 箜篌音效 + 两窗口入口) ----
    /** 划动起点 (屏幕坐标) */
    private float swipeX;
    private float swipeY;
    /** 上一次果冻触发的胶囊下标 (-1 = 尚未触发) */
    private int swipeJellyIdx = -1;
    /** v110: 划动反馈是否已激活 (沿栏主导且划程 >=16dp; 激活后持续到松手;
     *  未激活的轻漂/横向漂移一律按点击处理, 三分损益点击音不再被顶掉) */
    private boolean swipeEngaged;
    /** 进行中的果冻动画 (按胶囊视图登记, 重建时统一取消) */
    private final java.util.HashMap<View, ValueAnimator> jellyMap =
            new java.util.HashMap<View, ValueAnimator>();

    /** 划过胶囊反馈: 命中页签逐枚果冻摆动 + 箜篌音效 (同枚不重复触发) */
    private void swipeFeedback(MotionEvent ev) {
        try {
            int idx = vertical ? pillIndexAt(ev.getRawY())
                    : pillIndexAtX(ev.getRawX());
            if (idx < 0 || idx >= pills.length || pills[idx] == null) {
                return;
            }
            if (idx != swipeJellyIdx) {
                swipeJellyIdx = idx;
                jelly(pills[idx]);
                Sfx.orch(ctx, idx);
            }
        } catch (Throwable t) {
            // 不崩
        }
    }

    /**
     * 液态果冻摆动: 挤压-回弹阻尼振荡 (scaleX/scaleY 反相, 体积近似
     * 守恒), 460ms 内衰减归位 —— 手指划过的胶囊 "果冻化" 的手感来源。
     */
    private void jelly(final View v) {
        try {
            ValueAnimator prev = jellyMap.get(v);
            if (prev != null) {
                prev.cancel();
                jellyMap.remove(v);
            }
            ValueAnimator a = ValueAnimator.ofFloat(0f, 1f);
            a.setDuration(460);
            a.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
                @Override
                public void onAnimationUpdate(ValueAnimator an) {
                    try {
                        float t = (Float) an.getAnimatedValue();
                        float decay = (float) Math.exp(-3.6 * t);
                        float wob = (float) Math.sin(t * Math.PI * 3.0);
                        v.setScaleX(1f + 0.30f * decay * wob);
                        v.setScaleY(1f - 0.24f * decay * wob);
                    } catch (Throwable t2) {
                        // 不崩
                    }
                }
            });
            a.addListener(new android.animation.AnimatorListenerAdapter() {
                @Override
                public void onAnimationEnd(android.animation.Animator an) {
                    try {
                        v.setScaleX(1f);
                        v.setScaleY(1f);
                    } catch (Throwable t2) {
                        // 不崩
                    }
                    jellyMap.remove(v);
                }
            });
            jellyMap.put(v, a);
            a.start();
        } catch (Throwable t) {
            // 不崩
        }
    }

    private int pillIndexAt(float rawY) {
        try {
            int[] ol = new int[2];
            rail.getLocationOnScreen(ol);
            float y = rawY - ol[1];
            int n = pills.length;
            if (n == 0 || pills[0] == null) {
                return -1;
            }
            // v40: 直接按页签视图纵向区间命中 (rail 可能含 "+/笔" 等额外子项)
            for (int i = 0; i < n; i++) {
                View p = pills[i];
                if (p == null) {
                    continue;
                }
                if (y < p.getBottom()) {
                    return i;
                }
            }
            return n - 1;
        } catch (Throwable t) {
            return -1;
        }
    }

    /** 屏幕 X -> 胶囊签下标 (横排: 签在 hs>row 内, 滚动后仍可命中) */
    private int pillIndexAtX(float rawX) {
        if (pills.length == 0 || pills[0] == null) {
            return -1;
        }
        android.view.ViewGroup row = (android.view.ViewGroup) pills[0].getParent();
        int[] rl = new int[2];
        row.getLocationOnScreen(rl);
        float x = rawX - rl[0];
        for (int i = 0; i < pills.length; i++) {
            TextView tv = pills[i];
            int left = tv.getLeft();
            int right = left + tv.getWidth();
            if (x >= left && x < right && tv.getWidth() > 0) {
                return i;
            }
        }
        return rawX >= rl[0] ? pills.length - 1 : 0;
    }

    /** 屏幕坐标 -> 页签下标 (快捷方式拖动落页命中; 沿轴 18dp 容差) */
    public int pageIndexAtScreen(float rawX, float rawY) {
        try {
            if (pills.length == 0 || pills[0] == null) {
                return -1;
            }
            int[] sl = new int[2];
            getLocationOnScreen(sl);
            // v35: 横向容差收窄 18dp -> 4dp —— 旧版沿伸入相邻应用列表列,
            // 侧栏居右时右列落点全部被分页栏热区吃掉 (拖动换位松手回弹 /
            // 误判跨页); 沿轴 (纵排上下 / 横排左右) 容差 18dp 保留
            float pad = dp(4);
            float padAxis = dp(18);
            if (rawX < sl[0] - pad || rawX > sl[0] + getWidth() + pad) {
                return -1;
            }
            if (vertical) {
                if (rawY < sl[1] - padAxis || rawY > sl[1] + getHeight()
                        + padAxis) {
                    return -1;
                }
                return pillIndexAt(rawY);
            }
            android.view.ViewGroup row = (android.view.ViewGroup)
                    pills[0].getParent();
            int[] rl = new int[2];
            row.getLocationOnScreen(rl);
            if (rawY < rl[1] - pad || rawY > rl[1] + row.getHeight() + pad) {
                return -1;
            }
            return pillIndexAtX(rawX);
        } catch (Throwable t) {
            return -1;
        }
    }

    /**
     * 屏幕坐标 -> 页签下标 (v51 紧凑命中: 仅认页签胶囊本体, 无 4dp/18dp
     * 容差) —— 拖拽松手的提交判定专用。旧版用带容差命中, 页签栏容器整列
     * (含胶囊间空隙) 都算热区, 应用列表右列贴边落点被误判成跨页, 跨页
     * 分支一旦不成立就什么都不提交 (松手回弹的直接来源之一)。
     */
    public int pageIndexAtScreenTight(float rawX, float rawY) {
        try {
            for (int i = 0; i < pills.length; i++) {
                android.widget.TextView tv = pills[i];
                if (tv == null || tv.getWidth() <= 0 || tv.getHeight() <= 0) {
                    continue;
                }
                int[] pl = new int[2];
                tv.getLocationOnScreen(pl);
                if (rawX >= pl[0] && rawX <= pl[0] + tv.getWidth()
                        && rawY >= pl[1] && rawY <= pl[1] + tv.getHeight()) {
                    return i;
                }
            }
            return -1;
        } catch (Throwable t) {
            return -1;
        }
    }

    /**
     * v44 放大镜取数: 页签文字与页色 (拖项悬停分页栏时, 拖动瞄点旁的
     * 局部放大镜显示被悬停页签的放大内容)。
     */
    public String pillTextAt(int idx) {
        return Prefs.pageName(idx);
    }

    public int pillColorAt(int idx) {
        return Prefs.pageColor(ctx, idx);
    }

    /** 交换两页数据 (名/色/页项), 当前页索引跟随; 原位刷新两枚胶囊签 (保触摸流) */
    private void swapPages(int a, int b) {
        if (a < 0 || b < 0 || a == b) {
            return;
        }
        String na = Prefs.pageName(a);
        String nb = Prefs.pageName(b);
        Prefs.pageName(a, nb);
        Prefs.pageName(b, na);
        int ca = Prefs.pageColor(ctx, a);
        int cb2 = Prefs.pageColor(ctx, b);
        Prefs.pageColor(a, cb2);
        Prefs.pageColor(b, ca);
        String ia = Prefs.pageItems(a);
        String ib = Prefs.pageItems(b);
        Prefs.pageItems(a, ib);
        Prefs.pageItems(b, ia);
        int cur = Prefs.curTab();
        if (cur == a) {
            Prefs.curTab(b);
        } else if (cur == b) {
            Prefs.curTab(a);
        }
        refreshPill(a);
        refreshPill(b);
    }

    /** 原位刷新一枚胶囊签 (文本/底色/重绑触摸下标; 签从 pills[] 取) */
    private void refreshPill(int pageIdx) {
        if (pageIdx < 0 || pageIdx >= pills.length || pills[pageIdx] == null) {
            return;
        }
        TextView tv = pills[pageIdx];
        boolean isCur = Prefs.curTab() == pageIdx;
        tv.setText(Prefs.pageName(pageIdx));
        stylePill(tv, pageIdx, isCur);
        final int idx = pageIdx;
        tv.setOnTouchListener(new OnTouchListener() {
            @Override
            public boolean onTouch(View v, MotionEvent ev) {
                return pillTouch(v, idx, ev);
            }
        });
        post(new Runnable() {
            @Override
            public void run() {
                alignIndicator(false);
            }
        });
    }

    private void splashAt(View v) {
        int[] cl = new int[2];
        int[] ol = new int[2];
        v.getLocationOnScreen(cl);
        getLocationOnScreen(ol);
        splash.fire(cl[0] - ol[0] + v.getWidth() / 2f,
                cl[1] - ol[1] + v.getHeight() / 2f);
    }

    /** 指针对齐当前签 (布局后调用; animate = 切页滑动) */
    private void alignIndicator(boolean animate) {
        int cur = Prefs.curTab();
        if (cur < 0 || cur >= pills.length || pills[cur] == null) {
            return;
        }
        TextView tv = pills[cur];
        if (tv.getWidth() <= 0) {
            return;
        }
        int[] cl = new int[2];
        int[] ol = new int[2];
        tv.getLocationOnScreen(cl);
        getLocationOnScreen(ol);
        float cx = cl[0] - ol[0] + tv.getWidth() / 2f;
        float bottom = cl[1] - ol[1] + tv.getHeight();
        float w = Math.max(dp(14), tv.getWidth() * 0.5f);
        if (vertical) {
            // 侧栏 = 当前签身后抹痕云团 (无指针杆)
            indicator.targetSmear(cl[0] - ol[0] + tv.getWidth() / 2f,
                    cl[1] - ol[1] + tv.getHeight() / 2f,
                    tv.getWidth() + dp(8), tv.getHeight() + dp(3), animate);
        } else {
            indicator.target(cx, bottom + dp(2.5f), w, dp(3), animate);
        }
    }

    /**
     * 当前页指示 (280ms 滑动): 底部 = 当前签下方圆角短杆; 侧栏 = 签身抹痕云团
     * (羽化径向渐变 + 细蓝环, 无指针杆)。
     */
    static final class Indicator extends View {
        private float tx = -1f;
        private float ty;
        private float tw;
        private float th;
        private float curX = -1f;
        private float curY;
        private boolean vert;
        private boolean smear;
        /** v106: 拖拽期间隐藏 (当前页线框/抹痕不跟手, 拖拽中不画) */
        private boolean hidden;
        private float sw;
        private float sh;
        private ValueAnimator anim;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

        Indicator(Context c) {
            super(c);
        }

        /** v106: 隐藏开关 (变化即取消动画并重绘; 复位后由宿主重放定位) */
        void setHidden(boolean h) {
            if (hidden != h) {
                hidden = h;
                if (h && anim != null) {
                    anim.cancel();
                }
                invalidate();
            }
        }

        void target(float cx, float cy, float w, float h, boolean animate) {
            vert = false;
            smear = false;
            tx = cx;
            ty = cy;
            tw = w;
            th = h;
            animateTo(animate);
        }

        void targetVertical(float cy, float cx, float w, float h, boolean animate) {
            vert = true;
            smear = false;
            tx = cx;
            ty = cy;
            tw = h;
            th = w;
            animateTo(animate);
        }

        /** 侧栏抹痕云团 (中心 = 当前签中心, 尺寸 = 签身 + 余量) */
        void targetSmear(float cx, float cy, float w, float h, boolean animate) {
            vert = false;
            smear = true;
            tx = cx;
            ty = cy;
            sw = w;
            sh = h;
            tw = w;
            th = h;
            animateTo(animate);
        }

        private void animateTo(boolean animate) {
            if (curX < 0 || !animate) {
                curX = tx;
                curY = ty;
                invalidate();
                return;
            }
            final float fromX = curX;
            final float fromY = curY;
            if (anim != null) {
                anim.cancel();
            }
            anim = ValueAnimator.ofFloat(0f, 1f);
            anim.setDuration(280);
            anim.setInterpolator(new DecelerateInterpolator(1.3f));
            anim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
                @Override
                public void onAnimationUpdate(ValueAnimator a) {
                    float t = (Float) a.getAnimatedValue();
                    curX = fromX + (tx - fromX) * t;
                    curY = fromY + (ty - fromY) * t;
                    invalidate();
                }
            });
            anim.start();
        }

        @Override
        protected void onDraw(Canvas c) {
            // v106: 拖拽中隐藏 (细蓝环 = 用户所称 "当前页线框")
            if (hidden || curX < 0 || tw <= 0) {
                return;
            }
            if (smear) {
                // 抹痕云团: 径向羽化 (中心蓝, 向外淡出) + 细蓝环
                float r = Math.max(sw, sh) * 0.62f;
                p.setShader(new android.graphics.RadialGradient(
                        curX, curY, Math.max(1f, r), new int[]{
                        (INDICATOR_BLUE & 0x00FFFFFF) | 0x59000000,
                        (INDICATOR_BLUE & 0x00FFFFFF) | 0x2E000000,
                        (INDICATOR_BLUE & 0x00FFFFFF)}, new float[]{
                        0f, 0.62f, 1f}, android.graphics.Shader.TileMode.CLAMP));
                p.setStyle(Paint.Style.FILL);
                c.drawRoundRect(curX - sw / 2f, curY - sh / 2f,
                        curX + sw / 2f, curY + sh / 2f,
                        sh / 2f, sh / 2f, p);
                p.setShader(null);
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(dpC(1.6f));
                p.setColor((INDICATOR_BLUE & 0x00FFFFFF) | 0x8C000000);
                c.drawRoundRect(curX - sw / 2f, curY - sh / 2f,
                        curX + sw / 2f, curY + sh / 2f,
                        sh / 2f, sh / 2f, p);
                p.setStyle(Paint.Style.FILL);
                return;
            }
            p.setColor(INDICATOR_BLUE);
            if (vert) {
                c.drawRoundRect(curX - th, curY - tw / 2f, curX, curY + tw / 2f,
                        th / 2f, th / 2f, p);
            } else {
                c.drawRoundRect(curX - tw / 2f, curY - th, curX + tw / 2f, curY,
                        th / 2f, th / 2f, p);
            }
        }

        private float dpC(float v) {
            return v * getResources().getDisplayMetrics().density;
        }

        @Override
        public boolean onTouchEvent(MotionEvent ev) {
            return false;
        }
    }

    /** 点击水花环 (扩散 + 渐变内圈淡出) */
    static final class Splash extends View {
        private float sx;
        private float sy;
        private float sr;
        private float st = 1f;
        private ValueAnimator anim;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

        Splash(Context c) {
            super(c);
        }

        void fire(float x, float y) {
            sx = x;
            sy = y;
            st = 0;
            if (anim != null) {
                anim.cancel();
            }
            anim = ValueAnimator.ofFloat(0f, 1f);
            anim.setDuration(520);
            anim.setInterpolator(new DecelerateInterpolator(0.6f));
            anim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
                @Override
                public void onAnimationUpdate(ValueAnimator a) {
                    st = (Float) a.getAnimatedValue();
                    sr = dpC(16) + dpC(78) * st;
                    invalidate();
                }
            });
            anim.start();
        }

        private int dpC(float v) {
            return Math.round(v * getResources().getDisplayMetrics().density);
        }

        @Override
        protected void onDraw(Canvas c) {
            if (st < 1f) {
                int a = (int) (0x77 * (1f - st));
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(Math.max(1f, dpC(2.2f) * (1f - st)));
                p.setColor((INDICATOR_BLUE & 0x00FFFFFF) | (a << 24));
                c.drawCircle(sx, sy, sr, p);
                p.setStyle(Paint.Style.FILL);
                p.setShader(new android.graphics.RadialGradient(sx, sy,
                        Math.max(1f, sr),
                        new int[]{(INDICATOR_BLUE & 0x00FFFFFF) | ((int) (0x55 * (1f - st)) << 24),
                                (INDICATOR_BLUE & 0x00FFFFFF) | 0},
                        new float[]{0f, 1f}, Shader.TileMode.CLAMP));
                c.drawCircle(sx, sy, sr, p);
                p.setShader(null);
            }
        }

        @Override
        public boolean onTouchEvent(MotionEvent ev) {
            return false;
        }
    }

    /** 弹窗输入框字色 (v26): v74 起底/字严格按系统亮暗 (isDialogDark 内
     *  已统一设 表面色/标题/正文/按钮), 这里再挂全局字体 */
    public static void applyDialogInkPublic(android.app.Dialog d,
                                            android.widget.EditText et) {
        try {
            boolean dark = Palette.isDialogDark(d);
            if (et != null) {
                et.setTextColor(dark ? 0xFFF2F5F9 : 0xFF16191D);
                et.setHintTextColor(dark ? 0xFF9AA3AD : 0xFF7A848E);
            }
            try {
                if (d.getWindow() != null) {
                    FontKit.applyTree(d.getWindow().getDecorView());
                }
            } catch (Throwable t2) {
                // 不崩
            }
        } catch (Throwable t) {
            // 不崩
        }
    }
}
