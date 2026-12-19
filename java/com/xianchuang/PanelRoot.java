package com.xianchuang;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;

/**
 * 主页面板 (舷窗 v11):
 * - 结构 (与 v88 同构, 扁平两层, 网格不再可能被压成零高):
 *   PanelRoot(FrameLayout, 高 = 宿主可用高 1/4, 底图三层即面板背景)
 *     ├ 点缀层 (DecorView, MATCH_PARENT)
 *     └ contentRow(LinearLayout 纵向, MATCH_PARENT) = 分页栏 (WRAP) + 快捷方式栏 (weight 1);
 * - 底部模式: 高度恒锁定 宿主可用高 1/4 (不随切页/页项数变化, 切换分页栏
 *   不再拉高面板; 网格超出可视行数时滚动);
 * - 侧栏模式 (左/右): 窄条纵向长度 = 底部面板横向长度 (满屏宽), 居中贴边; 展开后
 *   = 窄条 + 网格, 网格行列转置 (底栏的行 = 侧栏的列);
 * - 编辑态 (设定面板开启) = 面板内缘一圈虚线框, 空槽显示 "+", 长按出菜单,
 *   分页栏 "+" 位改扳手 (点扳手 = 收起设定面板); 不透明度保底可见;
 * - 页色 = 各页随机色 (首读生成并落盘, 无位置固定色表);
 * - v18 视口恒定: 面板高按设定的 行x列 视口量定 (底部 1/4 起保底), 当前页
 *   页项超出视口时在应用列表内上划滚动 (网格自带位移滚动, 不套 ScrollView ——
 *   部分机型上 ScrollView 包 WRAP 网格的量算链会坍缩为 0, 直排量算模型在
 *   该类机型已验证恒可渲染, 故 v18 移除滚动容器改为网格内建滚动);
 * - 侧栏展开 = 全部页签完整可见 + 网格转置视口 (页签块高按纵向预算收缩);
 * - 引擎=轮盘: 面板底图/点缀不绘制, 颜色只铺轮盘圆内 (圈外不显示颜色);
 */
public final class PanelRoot extends FrameLayout {

    private final BaseMapDrawable base;
    private final DecorView decorView;
    private final LinearLayout contentRow;
    private final PageStrip strip;
    private final AppGridView grid;
    private final EngineViews.WheelPanel wheel;
    private final Context ctx;

    /** v44: 分页栏引用 (拖动放大镜取页签文字/页色用) */
    public PageStrip stripRef() {
        return strip;
    }

    private int rootH;
    /** v89: 宿主根宽 (弹层/自由窗口全屏判定用, 与 rootH 同源) */
    private int rootW;
    private int homePos;
    /** v89: 排版侧栏态 —— 恒随存储方位 (竖屏语义), 不再随朝向互换;
     *  横屏改为 整面板刚体旋转 (内容按竖屏语义布局, 整体转 ±90° 贴原
     *  物理边): 底部 4x2 转成侧看 2x4, 侧栏 2x4 转成侧看 4x2, 名称/图标
     *  随设备旋转方向躺倒 —— 整块面板即设备上的一块刚体 */
    private boolean chromeSide;
    private boolean editMode;
    private boolean sideExpanded;
    /** 悬浮态: 侧栏折叠后半条胶囊贴边 (点屏幕外进入; 点胶囊展开) */
    private boolean floating;
    private int pageColor;
    private int rightColor;
    private final Paint dashPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF dashRect = new RectF();

    public PanelRoot(Context c) {
        super(c);
        ctx = c;
        base = new BaseMapDrawable(Palette.PAGE_COLORS[0], Palette.REF_PURPLE, dpf(18));
        base.setContext(c.getApplicationContext());
        decorView = new DecorView(c);
        setBackground(base);
        setElevation(dp(6));
        contentRow = new LinearLayout(c);
        contentRow.setOrientation(LinearLayout.VERTICAL);
        // v47: 分页栏拖拽悬停放大不被行容器裁切
        contentRow.setClipChildren(false);
        contentRow.setClipToPadding(false);
        strip = new PageStrip(c, new PageStrip.Callbacks() {
            @Override
            public void onPageSelected(int idx) {
                refreshModel();
                try {
                    ((PanelActivity) getContext()).onPanelPageSwitched();
                } catch (Throwable t) {
                    // 不崩
                }
            }

            @Override
            public void onPageStructureChanged() {
                requestRelayout();
            }

            @Override
            public void onOpenSettings() {
                try {
                    ((PanelActivity) getContext()).openSettingsPanel();
                } catch (Throwable t) {
                    // 不崩
                }
            }

            @Override
            public void onAddPanel() {
                try {
                    ((PanelActivity) getContext()).openAddPanel(Prefs.curTab());
                } catch (Throwable t) {
                    // 不崩
                }
            }

            @Override
            public void onCurrentPillTapped() {
                if (homePos != 0) {
                    // v21: 点胶囊 = 退出悬浮并展开列表 (折叠态已移除,
                    // 不再在 展开 <-> 窄条 之间切换)
                    floating = false;
                    sideExpanded = true;
                    dock();
                    refreshModel();
                    try {
                        ((PanelActivity) getContext()).applyFloatingWindow();
                    } catch (Throwable t) {
                        // 不崩
                    }
                    try {
                        ((PanelActivity) getContext()).panelOnTop();
                    } catch (Throwable t) {
                        // 不崩
                    }
                }
            }

            @Override
            public void onPenTapped() {
                // v40: "笔" 符号 = 修改当前页名称/页色 (弹窗与设定面板同源)
                try {
                    ((PanelActivity) getContext()).openPageEditDialogs(
                            Prefs.curTab());
                } catch (Throwable t) {
                    // 不崩
                }
            }
        });
        grid = new AppGridView(c);
        grid.setStrip(strip);
        wheel = new EngineViews.WheelPanel(c);
        // v78: 轮盘引擎移除动画定位用 (AppGridView 按项查轮盘上的图标位)
        AppGridView.hostWheel = wheel;
        wheel.setListener(new EngineViews.WheelPanel.Listener() {
            @Override
            public void onPageChanged(int page) {
                Prefs.curTab(page);
                refreshModel();
                try {
                    ((PanelActivity) getContext()).onPanelPageSwitched();
                } catch (Throwable t) {
                    // 不崩
                }
            }

            @Override
            public void onAddRequested() {
                try {
                    ((PanelActivity) getContext()).openAddPanel(Prefs.curTab());
                } catch (Throwable t) {
                    // 不崩
                }
            }

            @Override
            public void onOpenSettings() {
                try {
                    ((PanelActivity) getContext()).openSettingsPanel();
                } catch (Throwable t) {
                    // 不崩
                }
            }

            @Override
            public void onLaunch(AppRepo.Item it, boolean freeform) {
                if (freeform) {
                    // v49: 网页/意图项同样走小窗链 —— 旧版只认 it.pkg
                    // (网页项 pkg 为空, Freeform.open 恒 false, 兜底
                    // launchItem = 全屏浏览器, "长按应用小窗打开的却是
                    // 全屏模式"); 应用项仍按包名, 全失败才普通启动
                    boolean ok = false;
                    if (it != null && it.kind == AppRepo.KIND_WEB) {
                        try {
                            // v62: 启动前剥追踪参数/尾斜杠 (存量项即时清洗)
                            android.content.Intent wi = new android.content.Intent(
                                    android.content.Intent.ACTION_VIEW,
                                    android.net.Uri.parse(
                                            AppRepo.webLaunchUrlOf(it)));
                            wi.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK);
                            ok = Freeform.openIntent(getContext(), wi);
                        } catch (Throwable tW) {
                            ok = false;
                        }
                    } else if (it != null && it.kind == AppRepo.KIND_INTENT
                            && it.launch != null) {
                        try {
                            android.content.Intent ii = new android.content.Intent(it.launch);
                            ii.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK);
                            ok = Freeform.openIntent(getContext(), ii);
                        } catch (Throwable tI) {
                            ok = false;
                        }
                    } else {
                        ok = Freeform.open(getContext(), it.pkg);
                    }
                    if (!ok) {
                        AppRepo.launchItem(getContext(), it);
                    }
                } else {
                    AppRepo.launchItem(getContext(), it);
                }
            }

            @Override
            public void onItemMenu(AppRepo.Item it, int page) {
                grid.itemMenuFor(it, page);
            }
        });
        wheel.setVisibility(View.GONE);
        contentRow.addView(strip, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        // v18: 网格直接入列 (直排量算模型, 真机已验证恒可渲染) —— 视口恒为
        // 设定 行x列, 超出视口的页项由网格自带的位移滚动显示 (上划)
        contentRow.addView(grid, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        FrameLayout.LayoutParams clp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT);
        clp.leftMargin = dp(8);
        clp.rightMargin = dp(8);
        clp.topMargin = dp(6);
        clp.bottomMargin = dp(8);
        // 层序: 底图(面板背景) -> 点缀 -> 内容行 (与 v88 同构: 直接两层)
        addView(decorView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        addView(contentRow, clp);
        addView(wheel, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        setClickable(true);
        setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                if (floating) {
                    floating = false;
                    if (homePos != 0) {
                        sideExpanded = true;
                        dock();
                        refreshModel();
                        try {
                            ((PanelActivity) getContext()).applyFloatingWindow();
                        } catch (Throwable t) {
                            // 不崩
                        }
                    } else {
                        dock();
                    }
                }
            }
        });
        dashPaint.setStyle(Paint.Style.STROKE);
        dashPaint.setStrokeWidth(Math.max(2f, dpf(1.4f)));
        dashPaint.setColor(0xB3FFFFFF);
        dashPaint.setPathEffect(new DashPathEffect(
                new float[]{dpf(7), dpf(5)}, 0));
        grid.setCallbacks(new AppGridView.Callbacks() {
            @Override
            public void onAppsChanged() {
                refreshModel();
            }
        });
    }

    /** 宿主可用高 (根布局量定): 底部模式面板高 = 其 1/4; 侧栏纵向长度 = 屏宽 */
    public void setRootHeight(int h) {
        if (h > 0 && h != rootH) {
            rootH = h;
            dock();
        }
    }

    /** v89: 宿主根宽 (与 setRootHeight 同源, 全屏判定用) */
    public void setRootWidth(int w) {
        if (w > 0 && w != rootW) {
            rootW = w;
            dock();
        }
    }

    // ================= v89 刚体旋转 =================

    /** 全屏横屏判定 (弹层桌面/自由窗口不参与刚体旋转 —— 窗口即虚拟
     *  竖屏, 面板在窗口内恒按窗口坐标系正立排布) */
    public boolean fullLandscape() {
        try {
            if (!isLandscape()) {
                return false;
            }
            android.util.DisplayMetrics dm = getResources()
                    .getDisplayMetrics();
            if (rootW > 0 && rootH > 0) {
                return rootW >= dm.widthPixels - dp(12)
                        && rootH >= dm.heightPixels - dp(12);
            }
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    /** v91: 按反馈撤除刚体旋转 —— 横屏改回 排版转置 + 文字/图标水平
     *  正立显示 (v88 同语), 旋转包装层退役恒透传 (面板/动作层/悬浮+
     *  挂载层级不变)。 */
    private boolean rigidBody() {
        return false;
    }

    /** 刚体旋转角: 设备逆时针 (ROTATION_90) = 内容在屏幕系顺时针转 90°;
     *  设备顺时针 (ROTATION_270) = 逆时针转 90° —— 面板作为设备上的一块
     *  刚体原位跟随 */
    public int rigidDeg() {
        return displayRotation() == 1 ? 90 : 270;
    }

    /** 刚体停靠位 (旋转包装层在宿主根里的 gravity): 面板恒贴原物理边
     *  —— 底部模式贴设备底边 (横屏屏幕系 = 左/右缘, 随旋转方向), 侧栏
     *  居右贴设备右缘 (横屏屏幕系 = 上/下缘), 居左反之 */
    private int rigidGravity(int pos) {
        boolean r90 = displayRotation() == 1;
        if (pos == 0) {
            return (r90 ? Gravity.RIGHT : Gravity.LEFT) | Gravity.TOP;
        }
        if (pos == 2) {
            return r90 ? Gravity.TOP : Gravity.BOTTOM;
        }
        return r90 ? Gravity.BOTTOM : Gravity.TOP;
    }

    /** v89: 旋转包装层 (宿主根里的直接子层) 刚体化 —— 子层内一切布局
     *  按竖屏语义 (尺寸 = 面板竖屏原尺寸), 包装层整体转 deg 后视觉上
     *  恰好覆盖其屏幕占位; 触摸坐标由系统逆变换, 手势/拖拽原样工作。
     *  面板引擎 / 竖屏 / 弹层窗口 = 包装层透传 (满宽满高, 零旋转)。 */
    private void applyRigidWrap(int pos) {
        try {
            ViewGroup wrap = (ViewGroup) getParent();
            if (!(wrap instanceof FrameLayout)) {
                return;
            }
            FrameLayout.LayoutParams wlp =
                    (FrameLayout.LayoutParams) wrap.getLayoutParams();
            if (wlp == null) {
                return;
            }
            if (!rigidBody()) {
                // 透传态: 恢复 满宽满高 + 零旋转 (面板引擎/竖屏/弹层窗口)
                if (wlp.width != ViewGroup.LayoutParams.MATCH_PARENT
                        || wlp.height != ViewGroup.LayoutParams.MATCH_PARENT
                        || wrap.getRotation() != 0f) {
                    wlp.width = ViewGroup.LayoutParams.MATCH_PARENT;
                    wlp.height = ViewGroup.LayoutParams.MATCH_PARENT;
                    wlp.gravity = Gravity.TOP | Gravity.LEFT;
                    wrap.setLayoutParams(wlp);
                    wrap.setRotation(0f);
                    wrap.setTranslationX(0f);
                    wrap.setTranslationY(0f);
                }
                // v89: 刚体校正平移清零 (刚体→竖屏/轮盘切换不残留)
                setTranslationX(0f);
                setTranslationY(0f);
                return;
            }
            android.util.DisplayMetrics dm = getResources()
                    .getDisplayMetrics();
            int dmW = dm.widthPixels;
            int dmH = dm.heightPixels;
            // 竖屏语义尺寸 = 本面板布局参数 (MATCH 以短边显式化)
            FrameLayout.LayoutParams plp =
                    (FrameLayout.LayoutParams) getLayoutParams();
            int pw = plp.width == ViewGroup.LayoutParams.MATCH_PARENT
                    ? Math.min(dmW, dmH) : plp.width;
            int ph = plp.height > 0 ? plp.height
                    : Math.max(dmW, dmH);
            // 包装层 = 转置占位: 宽 = 面板竖屏高, 高 = 面板竖屏宽
            if (pos == 0) {
                // 底部排版: 纵向铺满 (竖屏语义宽 = 短边 = 屏幕短边)
                wlp.width = ph;
                wlp.height = ViewGroup.LayoutParams.MATCH_PARENT;
            } else {
                // 侧栏排版: 横向铺满 (竖屏语义高 = 面板长 = 长边口径)
                wlp.width = ph;
                wlp.height = pw;
            }
            wlp.gravity = rigidGravity(pos)
                    | (pos == 0 ? Gravity.TOP : Gravity.CENTER_HORIZONTAL);
            wrap.setLayoutParams(wlp);
            // 面板本体在包装层内恒原点左上 (包装层内坐标 = 竖屏语义)
            plp.gravity = Gravity.TOP | Gravity.LEFT;
            plp.width = pw;
            if (plp.height <= 0) {
                plp.height = ph;
            }
            setLayoutParams(plp);
            // 刚体旋转: pivot(0,0) + 转角 + 校正平移都设在包装层上 ——
            // 面板本体无平移无旋转 (与动作层同基准), 旋转产生的负区由
            // 包装层平移恰好拉回其布局占位 (几何已模拟验证)
            int deg = rigidDeg();
            wrap.setPivotX(0f);
            wrap.setPivotY(0f);
            wrap.setRotation(deg);
            wrap.setTranslationX(deg == 90 ? ph : 0f);
            wrap.setTranslationY(deg == 270 ? pw : 0f);
            // 面板本体平移清零 (v89 误设面板平移致整面板飞出屏, v90 回退)
            setTranslationX(0f);
            setTranslationY(0f);
            // 旋转后内容越出包装层布局边界, 不裁切
            wrap.setClipChildren(false);
            wrap.setClipToPadding(false);
        } catch (Throwable t) {
            // 不崩
        }
    }

    public PageStrip pageStrip() {
        return strip;
    }

    public AppGridView grid() {
        return grid;
    }

    /** 编辑态: 空槽可加项, 长按出菜单, 内缘虚线框, "+" 位扳手 (点扳手 = 收起设定面板) */
    public void setEditMode(boolean e) {
        if (editMode == e) {
            return;
        }
        editMode = e;
        grid.setEditMode(e);
        strip.setEditMode(e);
        try {
            wheel.setEditMode(e);
        } catch (Throwable t) {
            // 不崩
        }
        grid.rebuild(Prefs.curTab(), pageColor, rightColor, gridRows(), gridCols());
        applyAlpha();
        invalidate();
    }

    public boolean editMode() {
        return editMode;
    }

    /** 添加后显示 (v18): 重排 + 网格滚到底部露出新项 (视口恒定行x列) */
    public void highlightAdded(String key) {
        refreshModel();
        try {
            grid.post(new Runnable() {
                @Override
                public void run() {
                    grid.scrollToBottom();
                }
            });
        } catch (Throwable t) {
            // 不崩
        }
    }

    /** 面板不透明度 (页色-主页; 编辑态背景保底 0.18 可见可恢复)
     *  v42: 曾加 明度属·轮盘 (lumWheel) 单独调轮盘 —— v43 按反馈移除
     *  (与 面板 滑杆效果重复): 轮盘不透明度随 面板 滑杆一体生效
     *  v45: 明度只淡 背景 (底图/点缀/轮盘盘底), 应用图标与路径保持满不透明
     *  —— 滑到最左 背景消失, 图标/路径仍在 (修 "明度最左全没") */
    private void applyAlpha() {
        float a = Prefs.panelAlpha();
        if (editMode) {
            a = Math.max(a, 0.18f);
        }
        a = Math.max(0f, Math.min(1f, a));
        try {
            base.setAlpha(Math.round(a * 255f));
        } catch (Throwable t) {
            // 不崩
        }
        try {
            decorView.setAlpha(a);
        } catch (Throwable t) {
            // 不崩
        }
        try {
            wheel.setBgAlpha(a);
        } catch (Throwable t) {
            // 不崩
        }
    }

    /** 侧栏是否展开 (快捷方式列表) */
    public boolean sideExpanded() {
        return sideExpanded;
    }

    /** 收起侧栏展开列表 (回到窄条悬浮; 打开设定面板前调用) */
    public void collapseSide() {
        if (sideExpanded) {
            sideExpanded = false;
            dock();
            refreshModel();
        }
    }

    /** 悬浮半胶囊 (侧栏折叠后贴边; 点胶囊重新展开) */
    public void setFloating(boolean f) {
        if (floating != f) {
            floating = f;
            dock();
        }
    }

    public boolean isFloating() {
        return floating;
    }

    /** 展开侧栏快捷方式列表 (打开设定面板时保持展开, 不折叠) */
    public void expandSide() {
        if (homePos != 0 && !sideExpanded) {
            sideExpanded = true;
            floating = false;
            dock();
            refreshModel();
            try {
                ((PanelActivity) getContext()).applyFloatingWindow();
            } catch (Throwable t) {
                // 不崩
            }
        }
    }

    /** contentRow 两子序规范化 (恒 [a,b]; 布局参数随视图本体走) */
    private void arrangeRow(View a, View b) {
        try {
            if (contentRow.getChildCount() == 2
                    && contentRow.getChildAt(0) == a
                    && contentRow.getChildAt(1) == b) {
                return;
            }
            LinearLayout.LayoutParams la = (LinearLayout.LayoutParams)
                    a.getLayoutParams();
            LinearLayout.LayoutParams lb = (LinearLayout.LayoutParams)
                    b.getLayoutParams();
            contentRow.removeAllViews();
            contentRow.addView(a, la);
            contentRow.addView(b, lb);
        } catch (Throwable t) {
            // 不崩
        }
    }

    /** 设定面板开启时面板是否沉底 (v38): 真则侧栏展开面板纵向下移到屏幕
     *  底部 (Gravity.BOTTOM), 设定面板展开范围扩大到几乎整屏; 关闭设定
     *  面板恢复居中。置位后立即重排 (dock)。 */
    private boolean sinkForSheet;

    public void setSinkForSheet(boolean s) {
        if (sinkForSheet != s) {
            sinkForSheet = s;
            dock();
        }
    }

    public boolean sinkForSheet() {
        return sinkForSheet;
    }

    // v40: 轮盘引擎 + 设定面板展开 = 轮盘沉到设定面板下方 (不再整屏铺开
    // 被面板盖住上半圈); wheelSinkTop = 轮盘区顶缘 (宿主坐标)
    private int wheelSinkTop = -1;

    public void setWheelSinkTop(int top) {
        if (wheelSinkTop != top) {
            wheelSinkTop = top;
            if (Prefs.engineMode() == 1) {
                dock();
            }
        }
    }

    /** 侧栏窄条纵向长度 (供宿主计算设定面板底缘; 不需已布局) */
    public int sideCollapsedLength() {
        return sideLength();
    }

    /**
     * 指定页右区色 (壁纸取色 / 自设; v31 页覆写优先, 其余跟随全局)。
     * v37: parseHexL long 口径 —— 旧 int ">= 0" 判定把不透明色 (恒负)
     * 当失败, 自设色 (含纯黑/纯白) 恒回退壁纸紫 = "底图不生效" 根源。
     */
    public static int rightColorOf(Context c, int pageColor, int page) {
        if (Prefs.effRightSource(page) == 1) {
            long v = Palette.parseHexL(Prefs.effRightHex(page));
            if (v != -1L) {
                return (int) v;
            }
        }
        // 壁纸 / 系统取色不可读时回落 v84 紫, 保留 蓝紫 默认观感
        return Palette.wallpaperTint(c, Palette.REF_PURPLE);
    }

    /** 新增分页 (配对随机色, 非黑非白); 上限 9 页
     *  v34: 该位原有数据 (减页前遗留) 不覆写 —— 减页再恢复应用不丢 */
    public static boolean addPage() {
        int n = Prefs.pageCount();
        if (n >= Prefs.PAGE_MAX) {
            return false;
        }
        Prefs.pageCount(n + 1);
        if (!Prefs.pageHasData(n)) {
            Prefs.pageColor(n, Palette.randomPageColor());
            Prefs.pageItems(n, "");
        }
        return true;
    }

    // ================= 停靠 (下/左侧/右侧; 高度随内容量定) =================

    /** 当前页显式项内容行数 (空页 = 行数; 显式 = ceil(项/列)) */
    private int contentRows() {
        int cols = Math.max(1, chromeSide ? Prefs.matrixRows()
                : Prefs.matrixCols());
        int cnt = AppRepo.explicitCount(Prefs.curTab());
        return cnt > 0 ? Math.max(1, (int) Math.ceil(cnt / (float) cols))
                : Math.max(1, chromeSide ? Prefs.matrixCols()
                : Prefs.matrixRows());
    }

    private int dp(float v) {
        return Math.round(v * ctx.getResources().getDisplayMetrics().density);
    }

    /** v88: 屏幕旋转方向 (Surface.ROTATION_90 = 设备逆时针转90°,
     *  ROTATION_270 = 顺时针; v89 用于刚体旋转角/停靠位判定) */
    public int displayRotation() {
        try {
            return ((android.view.WindowManager) ctx.getSystemService(
                    android.content.Context.WINDOW_SERVICE))
                    .getDefaultDisplay().getRotation();
        } catch (Throwable t) {
            return 0;
        }
    }

    private float dpf(float v) {
        return v * ctx.getResources().getDisplayMetrics().density;
    }

    /** v119: 横屏横条形态 (存储居左/右 → 底部排版横条) 停靠是否贴顶 ——
     *  判据与 dock() 停靠式同源: (居右 == 逆时针) = 贴顶, 否则贴底。
     *  设定面板满宽贴对侧 (上下叠置) 时宿主用。
     *  v124: 撤 上下叠置 (横屏统一 纵长窗贴列对侧), 宿主不再调用,
     *  留作停靠判据同源参考。 */
    public boolean stripDockTop() {
        return (Prefs.homePos() == 2) == (displayRotation() == 1);
    }

    // ================= 几何 =================

    /** 底部模式面板高 = 宿主可用高 1/4 (v20 保底加高: 170dp);
     *  v45: 横屏厚度 = 25% 屏宽 (与竖屏底栏同占长边 25%) */
    private int bottomHeight() {
        int h = rootH > 0 ? rootH
                : getResources().getDisplayMetrics().heightPixels;
        int w = getResources().getDisplayMetrics().widthPixels;
        if (w > h) {
            return Math.max(dp(120), Math.round(w * 0.25f));
        }
        return Math.max(dp(170), Math.round(h * 0.25f));
    }

    /** 侧栏纵向长度 = 底部面板横向长度 (满屏宽), 不超出宿主高 */
    private int sideLength() {
        int w = getResources().getDisplayMetrics().widthPixels;
        int h = rootH > 0 ? rootH
                : getResources().getDisplayMetrics().heightPixels;
        return Math.max(dp(180), Math.min(w, h - dp(32)));
    }

    /** 网格行数 (v29: 共用行列属转置 —— 侧栏行 = 底栏列, 底栏行 = 侧栏
     *  列, 即底栏 4x2 切侧栏后物理排版 = 2 行 x 4 列, 与行列属数字一致;
     *  全程容错, 异常回落 2) */
    private int gridRows() {
        try {
            return chromeSide ? Prefs.matrixCols() : Prefs.matrixRows();
        } catch (Throwable t) {
            return 2;
        }
    }

    /** 网格列数 (v29: 共用行列属转置 —— 侧栏列 = 底栏行; 全程容错,
     *  异常回落 4) */
    private int gridCols() {
        try {
            return chromeSide ? Prefs.matrixRows() : Prefs.matrixCols();
        } catch (Throwable t) {
            return 4;
        }
    }

    // ================= 结构刷新 =================

    private String structSig() {
        return Prefs.matrixRows() + "x" + Prefs.matrixCols() + "/"
                + Prefs.ratioIcon() + "/" + Prefs.ratioName() + "/"
                + Prefs.ratioPage() + "/" + Prefs.homePos() + "/"
                + Prefs.labelPos() + "/" + Prefs.pageCount() + "/"
                + Prefs.pageName(0) + "/" + AppRepo.explicitCount(Prefs.curTab())
                + "/" + Prefs.engineMode();
    }

    private String lastSig = "";

    /** v42: 滚动回顶判定 (切页/行列变化才回顶) */
    private int lastTopPage = -1;
    private int lastTopRows = -1;
    private int lastTopCols = -1;

    public void refreshModel() {
        try {
            refreshModelInner();
        } catch (Throwable t) {
            // 整体兜底: 任一环节异常不致崩溃, 网格仍尝试重排一次
            try {
                grid.rebuild(Prefs.curTab(), pageColor, rightColor, gridRows(), gridCols());
            } catch (Throwable t2) {
                // 不崩
            }
        }
    }

    private void refreshModelInner() {
        int page = Prefs.curTab();
        pageColor = Prefs.pageColor(ctx, page);
        rightColor = rightColorOf(ctx, pageColor, page);
        try {
            base.setColors(pageColor, rightColor);
            // v29: 侧栏窄条 (悬浮胶囊态) 恒全幅右区色; 展开列表/底部模式
            // 走横向渐变 —— 新开面板时侧栏即展开, sideExpanded 由 dock()
            // 先行置真, 不再出现 "侧栏没渐变, 胶囊色正常" 的旧况
            base.setSolidRight(homePos != 0 && floating && !sideExpanded);
            // v76: 悬浮羽化 —— 越远离屏幕边缘颜色越淡 + 圆头羽化羽纹
            // (仅悬浮窄条态; 贴缘方向随 居左/居右)
            base.setRailFeather(homePos != 0 && floating && !sideExpanded,
                    homePos == 1);
            // v31 分页主题: 色域/底色/底图/分野 按当前页生效值 (页覆写优先,
            // 其余跟随全局) —— 每页可各用各的渐变/纯色底图
            base.setTheme(Prefs.effThemeMode(page));
            base.setSolidBitmap(loadSolidBitmap(Prefs.effSolidImage(page)));
            base.setSolidStyle(Prefs.effSolidTheme(page));
            base.setExtent(Prefs.effGradExtent(page));
            base.setPattern(Prefs.pattern());
            // v35: 侧栏居右 = 分区镜像 (页色居右、底色居左, 与居左成镜像视图)
            // v133: 镜像改随 分页栏实际侧 (反馈 "竖屏面板底栏逆时针成横屏
            // 状态渐变应该从分页向应用列表延伸") —— landBottom 形态 (竖屏
            // 底部存储 → 横屏侧栏纵向全高列) 分页栏随旋转方向 (逆时针=
            // 右缘 / 顺时针=左缘, v91/v123 口径), 页色延伸区须贴向分页栏
            // 一侧、渐变向应用列表延伸; 旧判 按存储方位 (居下恒 false) =
            // 页色区钉死左缘, 逆时针时与右缘分页栏脱节 (页色压在列表远
            // 端, 分页栏侧反而没有渐变); 竖屏侧栏仍按存储方位 (居右=镜像,
            // v35 口径不变), 底部排版横条形态不受影响
            boolean gradMirror;
            try {
                gradMirror = (isLandscape() && Prefs.homePos() == 0)
                        ? displayRotation() == 1
                        : Prefs.homePos() == 2;
            } catch (Throwable tM) {
                gradMirror = Prefs.homePos() == 2;
            }
            base.setMirrorZones(gradMirror);
            base.setCorner(chromeSide ? dpf(14) : dpf(18));
            decorView.setModel(Prefs.decor(), base.effectivePage(),
                    base.effectiveRight(), base.extent(), gradMirror);
            // v77 七轮: 四象底图档下点缀改用亮阶色出墨 (可见)
            decorView.setSolidStyle(Prefs.effSolidTheme(page));
        } catch (Throwable t) {
            // 底图/点缀失败不阻断内容重建
        }
        // 引擎=轮盘: 主页面板视图完全替换为轮盘, 不构建分页栏/网格
        if (Prefs.engineMode() == 1) {
            try {
                dock();
                wheel.setThemeColors(base.effectivePage(),
                        base.effectiveRight());
                wheel.refreshPage();
            } catch (Throwable t) {
                // 不崩
            }
            // v34: 轮盘下 明度属·面板 (透明度) 同样生效 (旧版提前 return
            // 跳过 applyAlpha, 滑杆调节无效)
            applyAlpha();
            return;
        }
        // 结构先行: 停靠几何先就位 (方向/可见性), 网格再重建 (v12 顺序加固)
        try {
            dock();
        } catch (Throwable t) {
            // 不崩
        }
        try {
            strip.rebuild();
        } catch (Throwable t) {
            // 不崩
        }
        try {
            grid.rebuild(page, base.effectivePage(), base.effectiveRight(),
                    gridRows(), gridCols());
        } catch (Throwable t) {
            // 不崩
        }
        // v19 加固: 网格零子项 (整块空白) 时延后一帧按白字诊断重建一次,
        // 双保险 (分页栏量算修正 + 网格内建兜底) 之外的最后防线
        try {
            if (grid.getVisibility() == View.VISIBLE && grid.getChildCount() == 0) {
                grid.post(new Runnable() {
                    @Override
                    public void run() {
                        try {
                            grid.rebuild(Prefs.curTab(), pageColor, rightColor,
                                    gridRows(), gridCols());
                        } catch (Throwable t) {
                            // 不崩
                        }
                    }
                });
            }
        } catch (Throwable t) {
            // 不崩
        }
        // v42: 只在真正切页 (或行列变化) 后滚回顶部 —— 打开设定面板 (编辑态
        // 重建) / 删除应用后的同页重建不再回到顶行 (滚动位置由 AppGridView
        // rebuild 保留); 修 "滚动到底行后一开设定面板/删个应用就回顶"
        try {
            int gr = gridRows();
            int gc = gridCols();
            // v72: 顶栏切页不再回顶 —— 每页滚动位由 AppGridView 记忆/续接;
            // 只有 行列属变化 (内容整体重排) 才滚回顶部
            if (lastTopRows != gr || lastTopCols != gc) {
                grid.scrollToTop();
            }
            lastTopPage = page;
            lastTopRows = gr;
            lastTopCols = gc;
        } catch (Throwable t) {
            // 不崩
        }
        // v24: 面板高恒 = 行x列视口 + 分页栏 (设定滑杆只改分页栏高, 列表不动);
        // 超出行数的应用靠网格内建滚动到达下一行, 不再拉伸面板
        grid.setEditMode(editMode);
        applyAlpha();
        applyFont();
        // v25: 布局完成后若视口行 (含名牌) 仍被面板下缘裁切, 面板增高补齐
        // (底部文字恒完整露出; 超出上限仍由网格内建滚动到达)
        try {
            grid.post(new Runnable() {
                @Override
                public void run() {
                    growToFit();
                }
            });
        } catch (Throwable t) {
            // 不崩
        }
    }

    public void requestRelayout() {
        String sig = structSig();
        if (!sig.equals(lastSig)) {
            lastSig = sig;
        }
        dock();
        refreshModel();
    }

    /** 比例-分页 t (0..100): 底部 = 分页栏高度; 侧栏 = 分页栏宽度 (v12 语义) */
    private static int pageRatio() {
        int v = Prefs.ratioPage();
        return v < 0 ? 0 : (v > 100 ? 100 : v);
    }

    /** 底部模式分页栏高 (与 PageStrip 同式: 22..42dp, v24 解耦列表) */
    private int stripBlockH() {
        return dp(22 + Math.round(20 * pageRatio() / 100f));
    }

    /** 侧栏窄条宽 (比例-分页: 50..82dp; 默认 55 ≈ 68dp) */
    private int sideRailW() {
        return dp(50 + Math.round(32 * pageRatio() / 100f));
    }

    /** 侧栏窄条宽度 px (宿主计算设定/添加面板贴窄条旁宽度用) */
    public int sideRailWidthPx() {
        return sideRailW();
    }

    /** 侧栏展开分页栏宽 (44..74dp; 默认 55 ≈ 61dp) */
    private int sideRailWExpanded() {
        return dp(44 + Math.round(30 * pageRatio() / 100f));
    }

    // ================= 横屏轮盘贴右 (v72) =================

    private boolean isLandscape() {
        try {
            return getResources().getConfiguration().orientation
                    == android.content.res.Configuration.ORIENTATION_LANDSCAPE;
        } catch (Throwable t) {
            return false;
        }
    }

    /** v77 三轮: 宿主可用高 (min(rootH, 屏高) —— 与 dock() 的 rootAvail
     *  同源), 供设定面板 行列属/引擎预览图 做视口钳制: 横屏短边放不下
     *  配置行数时, 显示口径与主屏列表所见一致 (旋转后按新朝向现算) */
    public int rootAvailPx() {
        try {
            int dmH = getResources().getDisplayMetrics().heightPixels;
            // v89 刚体态: 面板竖屏语义高 = 长边 (显示口径与主屏列表一致)
            if (rigidBody()) {
                android.util.DisplayMetrics dm = getResources()
                        .getDisplayMetrics();
                return Math.max(dm.widthPixels, dmH);
            }
            return rootH > 0 ? Math.min(rootH, dmH) : dmH;
        } catch (Throwable t) {
            return 0;
        }
    }

    /** 横屏贴右窄列的固定可用半径 (与全屏横屏同尺寸, 不因列宽缩盘) */
    public float wheelSideRadiusPx() {
        android.util.DisplayMetrics dm = getResources().getDisplayMetrics();
        int h = rootH > 0 ? Math.min(rootH, dm.heightPixels)
                : dm.heightPixels;
        return Math.min(dm.widthPixels, h - dp(34)) * 0.42f;
    }

    /** 横屏贴右窄列宽 = 2.5 x 外圈半径 (容纳 1.22R 的刻名/南标) */
    public int wheelSideWidthPx() {
        float ro = wheelSideRadiusPx() * Prefs.wheelOuterPct() / 100f;
        return Math.max(dp(220), Math.round(2.5f * ro));
    }

    /** v89: 横屏轮盘分栏的设定面板宽 (短边 32%, 下限 300dp —— 与
     *  PanelActivity.applySheetWidth 同口径, 轮盘大块宽 = 全宽 - 此宽) */
    public int wheelLandscapeSheetWidthPx() {
        try {
            android.util.DisplayMetrics dm = getResources()
                    .getDisplayMetrics();
            int shortSide = Math.min(dm.widthPixels, dm.heightPixels);
            return Math.max(dp(300), Math.round(shortSide * 0.32f));
        } catch (Throwable t) {
            return dp(300);
        }
    }

    // ================= 停靠 (下/左侧/右侧) =================

    /**
     * 停靠 (v12 加强: 结构先行, 量算随后, 全程兜底) —— 方向/可见性/子项参数
     * 先行设置, 保证量算抛异常时网格也不会残留错误几何 (零宽/错向);
     * 底部高度与侧栏展开高度按内容量定, 失败回落安全值。
     */
    public void dock() {
        try {
            FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) getLayoutParams();
            if (lp == null) {
                return;
            }
            // v99: 生效方位 = Prefs.effHomePos() (v85 语义恢复接线,
            //  v97 曾撤): 横屏 底部↔侧栏互换 —— 竖屏底栏 横屏贴右缘
            //  侧栏 / 竖屏侧栏 横屏贴底栏 (反馈 "横屏底栏等于竖屏时的
            //  侧栏, 横屏侧栏等于竖屏底栏"); 存储值恒竖屏方位
            // v100: 排版回退 v95 —— 互换接线 (effHomePos) 只用于 选排版
            //  类型 (chromeSide/横竖屏形态), 面板字段 homePos 恢复 存储方位
            //  (v95 同语): 横条镜像/加号镜像/悬浮窄条贴靠 均按存储方位
            //  + 旋转方向判定 (v95 ③④⑤⑥ 口径, 见下方各分支)
            // v118: 按反馈 回退 v114 横屏口径 (撤 v115 直取 / v116 沉底 /
            //  v117 直取+沉底, 反馈 "横屏居左/右面板应该回退到v114版本")
            //  —— 排版类型恢复 effHomePos 互换: 横屏 居左/右存储 = 底部
            //  排版横条 贴原物理边, 居下存储 = 侧栏排版纵向全高; 存储值
            //  (homePos) 恒竖屏方位, 悬浮窄条/镜像 仍按存储方位判定
            int pos = Prefs.effHomePos();
            homePos = Prefs.homePos();
            // 引擎=轮盘: 面板铺满宿主, 整个视图替换为轮盘 (可旋转/点按)
            // v90: 按反馈澄清 —— "横屏底部铺满" = 轮盘沉底铺满横屏屏幕
            // 底部 (满宽, 盘底贴下缘), 设定面板满宽在其上方 (v88 同语,
            // v89 左右分栏撤除); 横竖屏同语
            if (Prefs.engineMode() == 1) {
                // v93: 按反馈回到 v86 排版 —— 设定面板不沉底、不往底部
                // 展开: 横屏+设定面板开启 = 轮盘贴右窄列 (面板本体 =
                // 右窄列, 纵向居中 —— 盘居 右侧中部 而非顶部), 设定面板
                // 占其左侧区域; 竖屏 (及横屏未开面板) = 满屏 + 沉底联动
                boolean sideWheel = sinkForSheet && fullLandscape();
                if (sideWheel) {
                    // v72: 横屏 + 设定面板开启 = 轮盘贴右窄列, 设定面板
                    // 在其左侧展开; 轮盘半径按屏高固定 (与全屏横屏同
                    // 尺寸, 不因列宽缩盘), 列宽 = 2.5 x 外圈半径
                    // (容纳 1.22R 的刻名/南标)
                    lp.width = wheelSideWidthPx();
                    lp.height = ViewGroup.LayoutParams.MATCH_PARENT;
                    lp.gravity = Gravity.END | Gravity.CENTER_VERTICAL;
                    wheel.setSinkBottom(false);
                    wheel.setSideRadius(wheelSideRadiusPx());
                } else {
                    lp.width = ViewGroup.LayoutParams.MATCH_PARENT;
                    // v47: 轮盘视图恒满高 —— 沉底只移动盘心, 不再按剩余
                    // 空间缩高 (旧版 "沉到底部却也缩小" 的根因: 视图变矮
                    // -> radius 变小); 满高 + sinkBottom 时盘底贴屏幕下缘,
                    // 设定面板在上层遮住盘面上半部分, 露出的下半弧保持
                    // 原尺寸
                    lp.height = ViewGroup.LayoutParams.MATCH_PARENT;
                    lp.gravity = Gravity.CENTER;
                    wheel.setSinkBottom(sinkForSheet);
                    wheel.setSideRadius(-1f);
                }
                // v93: v91/v92 的 盘心贴侧缘 (edgeSink) 与 面板上方区域
                // 上界 (topLimit) 随 v86 排版恢复一并退役 —— 盘恒居中
                wheel.setEdgeSink(0);
                wheel.setTopLimit(0);
                setPadding(0, 0, 0, 0);
                contentRow.setVisibility(View.GONE);
                wheel.setVisibility(View.VISIBLE);
                wheel.setLayoutParams(new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT));
                setLayoutParams(lp);
                // v89: 面板引擎不参与刚体旋转 —— 包装层透传复位
                applyRigidWrap(pos);
                setTranslationX(0f);
                // v17: 轮盘模式颜色只铺圆内 —— 面板底图 (页色渐变) 与点缀
                // 全部不绘制, 圈外不残留任何颜色
                try {
                    if (getBackground() != null) {
                        setBackground(null);
                    }
                    decorView.setVisibility(View.GONE);
                } catch (Throwable t) {
                    // 不崩
                }
                return;
            }
            wheel.setVisibility(View.GONE);
            contentRow.setVisibility(View.VISIBLE);
            // 非轮盘模式: 恢复面板底图与点缀
            try {
                if (getBackground() != base) {
                    setBackground(base);
                }
                decorView.setVisibility(View.VISIBLE);
            } catch (Throwable t) {
                // 不崩
            }
            int dmW0 = getResources().getDisplayMetrics().widthPixels;
            int dmH0 = getResources().getDisplayMetrics().heightPixels;
            // v91: 按反馈撤除刚体旋转 —— 横屏改回 排版转置 (竖屏底部
            // 4x2 → 横屏侧栏排版 2x4) + 图标/名称水平正立显示 (v88
            // 同语); 刚体壳退役恒透传 (rigidBody 恒 false)
            boolean rigid = false;
            int w = dmW0;
            // v65: 可用高取 min(宿主根高, 屏高) —— 旋转瞬间 rootH 可能仍是
            // 竖屏的旧高 (onConfigurationChanged 早于根布局量定), 旧版按旧高
            // 量 侧栏视口/页签列, 横屏下部被屏幕裁掉 ("竖屏侧栏切横屏 分页栏
            // 排版受挤压, 下部显示不全"); 现以屏高封顶, 旋转后首帧即按新高度。
            int rootAvail = rootH > 0 ? Math.min(rootH, dmH0) : dmH0;
            // v97: 撤除 v88/v91 转置模型 —— 横屏面板方位与竖屏一致
            // (居下 = 底部排版贴底 / 居左居右 = 侧栏排版贴左/右缘),
            // 排版类型不再随旋转交叉 (反馈 "横屏居左没有显示在竖屏
            // 居左的位置", 要求方位跨旋转不变)
            // v121: 曾改 横屏居左/右 恒走 侧栏排版贴存储方位缘
            // v123: 按反馈 "横屏的顶/底栏等于竖屏的左/右栏，并且我之前
            // 说过取消横屏状态再根据方位重新排版的行为，竖屏居左/右旋转
            // 至横屏位置不应该变（就像竖屏底部旋转至横屏）": 恢复 v114/
            // v119 刚体互换口径 —— 横屏 居左/右存储 = 底部排版横条 贴原
            // 物理边 (居右=逆时针贴顶/顺时针贴底, 居左反之), 居下存储 =
            // 侧栏排版纵向全高列随旋转方向 (landBottom); 旋转只换排版
            // 形态、物理停靠边不变 (与 竖屏底栏旋转成全高列 同一刚体语
            // 义); 撤 v121/v122 的 横屏按存储方位重排侧栏列
            // v124: 曾改 开设定面板改道 侧栏 landBottom 全高列 (跟底栏排版)
            // v125: 按反馈 "现在就差横屏居左/右打开设定面板应该是居左/
            // 右排版，不是底栏排版": 撤 v124 改道 —— 横屏 居左/右存储
            // 恒走 底部排版横条 贴原物理边 (v123 刚体互换口径不变,
            // 居左/右排版 = 竖屏左/右栏旋转后的形态, 非底栏的 landBottom
            // 列排版); 开设定面板 (sinkForSheet) 的沉底 = 横条沿原物理
            // 边滑向 竖屏底缘端 (竖屏 v51 沉底联动的刚体视图, 竖屏底部
            // = 横屏 逆时针右缘/顺时针左缘), 排版形态不换 (本分支内实
            // 现, 见下方 gravity); 关面板回 居中停靠式
            chromeSide = pos != 0;
            try {
                grid.setSideMode(chromeSide);
                // v76: 侧栏居右不再水平镜像 (旧版行序反转 + 拼图凹凸链倒向,
                // 按反馈取消) —— 图标恒按数据序左右排, 与底栏/侧栏居左一致
            } catch (Throwable t4) {
                // 不崩
            }
            // v95→v101: 名称位接线演变 —— v95 曾在 横屏底部模式 按旋转
            // 方向强制名称位 (rotLabelSide 1/2), v100 随排版回退恢复;
            // 真机反馈该强制令 设置的 名称方位 在该形态永不生效
            // ("方位属调节名称失效"), v101 撤除强制: 每次停靠恒
            // rotLabelSide = -1, 名称位全形态跟随 设置 (Prefs.labelPos)
            try {
                // v101: 撤除 横屏底部模式 按旋转方向强制名称位 (v95 ④,
                // v100 随排版回退恢复接线) —— 强制值 (逆时针=1/顺时针=2)
                // 使 设置里调 名称方位 (Prefs.labelPos) 在该形态下恒被
                // effLabelPos() 顶掉, 界面选了 居下/居左/居右 面板纹丝
                // 不动 (反馈 "横屏面板底部时 方位属调节名称失效");
                // 现名称位 恒跟随 设置 (rotLabelSide = -1, effLabelPos
                // 回落 Prefs.labelPos()), 全形态三选直接生效
                grid.setRotLabelSide(-1);
            } catch (Throwable tRL) {
                // 不崩
            }
            try {
                // v100: 排版回退 v95 —— 撤 v98 的 横屏名称水平显示
                // (horizLabel), 名称回 竖排名牌 (v101 起名称位全形态
                // 跟随 名称 设置, 无旋转强制)
                // v104: 回退 v103 恢复水平名牌 (反馈 "面板位置都变了,
                // 版本应该回退到v102") —— 名称回竖排名牌, 与 v102 全同
                grid.setHorizLabel(false);
            } catch (Throwable tHL) {
                // 不崩
            }
            // v96: 横屏面板居左/右 点面板外 = 悬浮胶囊 (与竖屏同语), 不再
            // 走面板自身的悬浮窄条 (v95 曾让该形态走折叠窄条, 反馈 "出现
            // 的是分页栏折叠面板, 与竖屏不同步"); 悬浮态统一由宿主
            // enterFloating (悬浮胶囊窗口) 承担, 本层不再单独兜底
            // v100: 回退 v95 ⑥ —— 横屏 + 侧栏存储 + 悬浮 = 走悬浮窄条分支
            // (与竖屏侧栏同语, 贴边纵向半露胶囊); v98 已取消横屏悬浮胶囊,
            // 该形态需面板自身窄条兜底, 否则悬浮态无形态可用
            if (!chromeSide && !(floating && isLandscape()
                    && Prefs.homePos() != 0)) {
                // ---- 底部排版: 横向页签 + 网格纵排 (结构先行) ----
                contentRow.setOrientation(LinearLayout.VERTICAL);
                // v54: 动作层移出面板 (宿主根层透明悬浮), 子序规范为
                // [分页栏, 网格]
                strip.setVisibility(View.VISIBLE);
                strip.setVertical(false);
                strip.setCollapsed(false);
                strip.setLayoutParams(new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT));
                grid.setVisibility(View.VISIBLE);
                LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
                glp.topMargin = dp(4);
                grid.setLayoutParams(glp);
                // ---- v18: 面板高恒按设定的 行x列 视口量定, 不再随页项数
                // 拉伸 —— 当前页项超出视口时网格内建滚动 (上划) ----
                // v21: 按实建行高量定 (名牌实测高计入) —— 末行名牌完整露出;
                // v24: 面板高计入分页栏实高, 比例-分页滑杆只改分页栏高度,
                // 应用列表区域不再被挤窄 (滑杆与列表彻底解耦)
                int h;
                try {
                    int rows = Math.max(1, Prefs.matrixRows());
                    // v25: 分页栏高按实测 (measure) 计入, 不再低估致末行名牌
                    // 被面板下缘遮挡
                    int stripTotal;
                    try {
                        strip.measure(View.MeasureSpec.makeMeasureSpec(
                                        w,
                                        View.MeasureSpec.EXACTLY),
                                View.MeasureSpec.makeMeasureSpec(0,
                                        View.MeasureSpec.UNSPECIFIED));
                        stripTotal = Math.max(stripBlockH(),
                                strip.getMeasuredHeight());
                    } catch (Throwable t2) {
                        stripTotal = stripBlockH();
                    }
                    // v54: 动作行移出面板 (面板高不再预留符号行), 只留
                    // 分页栏实高 + 上下呼吸
                    int need = AppGridView.contentHeight(ctx, rows)
                            // v127: 计入行间 6dp x (行数-1) —— contentHeight
                            // 只含 首行上距 4dp, 行间未计入, 图标满幅 (72dp)
                            // 时末行图标被视口下缘裁切; growToFit 仍兜底
                            // (分页栏实测高与预估差由补齐补足)
                            + Math.max(0, rows - 1) * dp(6)
                            + stripTotal + dp(44);
                    int cap = rootAvail - dp(24);
                    // v92: 去除 横屏 0.44 屏高 封顶 (旧口径为 底栏贴底时代
                    // 的厚度钳制, 现横屏侧栏模式 = 底部排版贴上/下横条,
                    // 高度按内容 2 行完整显示 —— 真机反馈 "应用列表少了
                    // 一行" 的根因之一); 统一封顶 = rootAvail - 24dp
                    h = Math.max(dp(150), Math.min(need, cap));
                    // v74: 被封顶时网格视口取整行 (顶/底缘不裁半行)
                    if (h < need) {
                        int rowH74 = AppGridView.rowHeightPx(ctx);
                        int vp74 = h - stripTotal - dp(28);
                        if (vp74 > rowH74) {
                            h = stripTotal
                                    + Math.max(1, vp74 / rowH74) * rowH74
                                    + dp(28);
                        }
                    }
                } catch (Throwable t) {
                    h = bottomHeight();
                }
                lp.height = h;
                // v100: 分支判据回 存储方位 (v95 同语) —— 本分支内 竖屏
                // 恒 底部存储 (满宽贴底), 横屏恒 侧栏存储 (底部排版横条
                // 贴上/下缘); v99 用 effPos 恒 0, 横条分支不可达
                if (homePos == 0) {
                    // v91: 恢复 v88 —— 底部排版竖屏满宽
                    lp.width = ViewGroup.LayoutParams.MATCH_PARENT;
                    lp.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
                    setPadding(0, 0, 0, dp(8));
                    // v24: 左右贴屏幕边缘 (应用图标/名称紧挨边缘, 不再留显示位)
                    contentRow.setPadding(0, dp(6), 0, dp(10));
                } else {
                    // v91: 横屏侧栏模式 = 底部排版 (4x2, 名称竖排正立)
                    // 贴原物理边 → 横屏屏幕上/下缘横条 (刚体停靠位):
                    // 居右 = 逆时针贴顶/顺时针贴底; 居左反之
                    int iconPx86 = Math.round(dpf(36)
                            + (dpf(72) - dpf(36)) * Prefs.ratioIcon() / 100f);
                    // v126: 按反馈 "横屏面板居左/右并且名称居左/右时，应该
                    // 拉伸面板到刚好使图标不受挤压的长度" —— 名称居左/右时
                    // 每格内容 = 名牌 24dp + 间距 2dp + 图标 (与 AppGridView
                    // 底部排版 namePlate 24dp + 2dp 间距同式), 旧 needW86
                    // 只计图标宽: 4 列 x 72dp 图标时格宽约 85dp < 内容 98dp,
                    // 图标压进相邻名牌/被格界裁切 (真机截图 打谱 图标右缘
                    // 被裁); 现把名牌宽计入, 面板拉伸到刚好容纳
                    // [名牌+图标]x列数 (名称居下口径不变, 仍只计图标+8dp)
                    int cellExtra86 = Prefs.labelPos() == 0
                            ? Math.round(dpf(8)) : Math.round(dpf(34));
                    int needW86 = Math.round(gridCols() * (iconPx86 + cellExtra86))
                            + dp(28);
                    // v93: 面板横向长度 = 竖屏侧栏面板纵向长度 (转置对称
                    // —— 转置前行数 = 此排版列数): 按 竖屏侧栏高度同式
                    // 量取后作宽度下限, 图标不再受挤压; 上限 = 全宽 - 40dp
                    int rowH93 = AppGridView.rowHeightPx(ctx);
                    int availSb93 = Math.max(dmW0, dmH0);
                    int capSb93 = Math.max(dp(90), (availSb93 - dp(60))
                            / rowH93 * rowH93 + dp(4));
                    int viewSb93 = Math.min(AppGridView.contentHeight(ctx,
                            gridCols()) + dp(4), capSb93);
                    int railSb93 = dp(6) + Math.max(1, Prefs.pageCount())
                            * dp(33);
                    int lenSb93 = Math.max(dp(150), Math.min(
                            Math.max(railSb93, viewSb93 + dp(8) + dp(14))
                                    + dp(10),
                            availSb93 - dp(24)));
                    lp.width = Math.min(w - dp(40),
                            Math.max(lenSb93, needW86));
                    boolean rot1 = displayRotation() == 1;
                    // v100: 回退 v95 停靠式 —— 居右 = 逆时针贴顶 / 顺时针
                    // 贴底; 居左反之 (贴原物理边); v96 曾改 只随旋转方向
                    // 不随 居左/居右 翻转, 按反馈回退
                    // v101: 设定面板开启 (sinkForSheet) 时 恒贴底缘让位
                    // —— v95 贴顶式 (居右+逆时针=TOP) 把横条送进设定面板
                    // 的地盘, 顶行被面板盖住、横条悬在半空不贴底 (反馈
                    // "从居下切换到居左/右时 主页面板没触发让位"; v51 沉底
                    // 联动在本分支缺席); 现开启时恒 BOTTOM (设定面板经
                    // resizeSheetForPanelTop 收在其上方, panelTopEstimate
                    // 按 BOTTOM 口径 rh-ph 恒自洽), 关闭后回 v95 停靠式
                    // v102: 设定面板开启时横条让位到右缘 (RIGHT | 居中) ——
                    // 反馈 "横屏居左/右打开设定面板, 主页面板应该移至右侧,
                    // 设定面板展开铺满左侧屏幕"; v101 的恒贴底 (设定面板在
                    // 其上方全宽) 是上下叠置, 非左右分栏; 现开启时恒右缘,
                    // 设定面板恒贴左纵长窗 (applySheetWidth), 关闭后回 v95
                    // 停靠式 (居右=逆时针贴顶/顺时针贴底, 居左反之)
                    // v118: 回退 v114 口径 (撤 v101/v116/v117 的 沉底贴底
                    // = 底部居中 Sink, 反馈 "把底部居中取消")
                    // v119: 恒停靠原物理边 (撤 v102/v114 的 sinkForSheet
                    // 让位右缘居中): 设定面板改 满宽贴对侧 (applySheetWidth
                    // 上下叠置), 横条原地贴边不再横跳
                    // v120: 曾改 开设定面板沉底贴存储侧角
                    // v123: 按反馈 "取消横屏状态再根据方位重新排版的行
                    // 为" 恢复 v119 恒停靠原物理边 —— 开/关设定面板横条
                    // 都不再挪位 (撤 v120 沉底让位), 设定面板恒满宽贴对
                    // 侧 (上下叠置, applySheetWidth + stripSheetAvail),
                    // 两面板位置恒定
                    // v124: 曾改 开设定面板改道 侧栏 landBottom 全高列
                    // v125: 按反馈 "打开设定面板应该是居左/右排版，不是
                    // 底栏排版": 本分支恢复覆盖 开面板态 —— 横条排版不
                    // 换 (居左/右排版), 开设定面板 = 横条沿原物理边滑向
                    // 竖屏底缘端 (竖屏底部 = 逆时针右缘/顺时针左缘, 竖
                    // 屏 v51 沉底联动的刚体视图; 撤 v124 的 landBottom
                    // 列改排), 关面板回 居中停靠式; 设定面板恒满宽贴竖
                    // 屏顶侧纵长窗 (applySheetWidth, 与沉底端对侧)
                    lp.gravity = (((homePos == 2) == rot1)
                            ? Gravity.TOP : Gravity.BOTTOM)
                            | (sinkForSheet
                            ? (rot1 ? Gravity.RIGHT : Gravity.LEFT)
                            : Gravity.CENTER_HORIZONTAL);
                    // v109: 分页栏 "+" 显示已取消 (两窗口入口 = 分页栏
                    // 划动手势, PageStrip 内实现), 各形态不再有加号安置问题
                    setPadding(dp(4), dp(6), dp(4), dp(10));
                    contentRow.setPadding(dp(3), dp(6), dp(3), dp(10));
                }
                // v54: 底部模式恢复 分野滑杆 值 (侧栏分支会把页色区覆写为
                // 分页栏自适应宽, 方位切回底部需还原)
                try {
                    base.setExtent(Prefs.effGradExtent(Prefs.curTab()));
                } catch (Throwable tE) {
                    // 不崩
                }
                // 子序规范 [分页栏, 网格] (v109: 动作层已随 "+" 取消撤除)
                arrangeRow(strip, grid);
            } else if (floating) {
                // v21: 窄条几何只用于悬浮态 (半露胶囊贴边) —— 折叠态
                // (点面板外先收成窄条) 已从 APK 移除, 侧栏非悬浮恒展开列表
                lp.width = sideRailW();
                lp.height = sideLength();
                // v100: 悬浮窄条贴靠侧回 v95 口径 —— 侧栏存储 = 存储方位;
                // 底部存储横屏 = 随旋转方向 (逆时针贴右 / 顺时针贴左,
                // 与 横屏底部模式 停靠同语); 竖屏底部恒右 (无左侧语义)
                int fSide = homePos != 0 ? homePos
                        : (isLandscape()
                        ? (displayRotation() == 1 ? 2 : 1) : 2);
                lp.gravity = (fSide == 1 ? Gravity.LEFT : Gravity.RIGHT)
                        | Gravity.CENTER_VERTICAL;
                setPadding(dp(4), dp(4), dp(4), dp(4));
                contentRow.setOrientation(LinearLayout.VERTICAL);
                contentRow.setPadding(dp(3), dp(4), dp(3), dp(4));
                strip.setVisibility(View.VISIBLE);
                strip.setVertical(true);
                strip.setCollapsed(true);
                strip.setLayoutParams(new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT));
                grid.setVisibility(View.GONE);
                strip.setRailBudget(sideLength() - dp(12));
            } else {
                // ---- 侧栏展开: 窄条 (纵排) + 网格 并排 ----
                // 结构先行: 方向/可见性/参数先设, 量算随后
                // v29: 展开态即登记 (sideExpanded 先行置真, 底图渐变不再
                // 等下一次刷新才生效 —— 修 "侧栏模式没显示渐变色" 根因)
                sideExpanded = true;
                // v21: 面板加宽 (0.62 -> 0.74 屏宽) —— 名称居左/居右的
                // 竖排名牌与图标并排需要更宽的网格区, 不再挤成一条
                // v29: 名称居左/居右时应用列表水平拉伸 —— 面板按
                // 「名牌+图标」实际需要展宽 (上限 0.94 屏宽), 列表不再
                // 溢出面板右缘 (真机反馈: 侧栏名称居左/右时列表溢出)
                int railW0 = dp(30 + Math.round(22 * pageRatio() / 100f));
                int iconPx0 = Math.round(dpf(36)
                        + (dpf(72) - dpf(36)) * Prefs.ratioIcon() / 100f);
                // v98: 面板几何跨旋转不变 (反馈 "旋转时面板应该固定") ——
                // 侧栏基宽恒按 短边 (竖屏屏宽) 口径量取, 撤 v45/v55 的
                // 横屏 0.32 长边分支: 旋转后面板尺寸与竖屏完全一致,
                // 不再随朝向跳变; 只有 名称/图标 显示方位随朝向切换
                int wShort = Math.min(dmW0, dmH0);
                int baseW = Math.max(dp(210), Math.round(wShort * 0.74f));
                // v61: 侧栏按列数拉伸展宽 (列数越多面板越宽, 各列恒保持
                // 自然宽) —— 旧上限 0.94w-52dp 在 4 列 (行列属新上限) 下
                // 放不下 [名牌+图标]x4, 格宽被压窄 → 图标裁成窄条; 现上限
                // = 全宽 - 动作列悬浮位 40dp, 面板尽可用宽拉伸; 名称居左/
                // 右按 名牌24dp+图标+2dp 量需, 名称居下仅 图标+4dp;
                // 横屏同样拉伸 (基宽不变, 不足处加宽)
                int needW;
                if (Prefs.labelPos() == 0) {
                    needW = railW0 + dp(10) + Math.round(gridCols()
                            * (iconPx0 + dpf(4)));
                } else {
                    needW = railW0 + dp(10) + Math.round(gridCols()
                            * (dpf(36) + iconPx0 + dpf(2)));
                }
                // v94: 竖屏侧栏面板宽随列数联动 (列表区域 "两分") —— 基
                // 准 = 两列 (v21 0.74w): 一列 = 一半, 三列 = 1.5 倍 (上限
                // 不变 = 全宽 - 40dp); needW (列数 x 自然列宽 + 分页栏) 仍
                // 作下限, 大图标/名称侧置时面板加宽到正好容纳, 不被压窄。
                // v96: "两分"按 列表区域 (网格) 计, 不按整面板计 —— 旧式
                // baseW x 列数/2 把分页栏宽也一并折半, 一列时网格区只剩
                // (半面板 - 分页栏) ≈ 35%, 内容贴死面板右缘 (反馈 "侧栏显示
                // 1 列时右缘太窄")。现: 网格区 = 两列网格区 x 列数/2, 面板
                // 宽 = 分页栏 + 13dp + 网格区 —— 一列时网格区恰为两列的
                // 一半, 内容两侧留白与两列一致。
                int listW2 = Math.max(dp(60), baseW - railW0 - dp(13));
                // v98: 两分/列数联动公式 横竖屏同式 (旧 land ? baseW 分支
                // 撤除) —— 旋转前后 面板宽/列宽 完全一致
                int baseW94 = railW0 + dp(13) + Math.round(listW2
                        * Math.max(1, gridCols()) / 2f);
                lp.width = Math.min(w - dp(40), Math.max(baseW94, needW));
                // v50: 侧栏面板位于屏幕侧边中部 (不再贴底缘) —— v48 的
                // "恒贴屏幕底缘" 按反馈改回垂直居中; 高度按内容量定,
                // 底部仍不折叠应用 (行调节恒生效, 溢出行网格内建滚动)
                // v51: 设定面板开启时 (sinkForSheet) 恢复沉底 —— 侧栏面板
                // 纵向下移到屏幕底缘, 沉于设定面板 (底栏) 之下, 关闭后
                // 回到侧边中部 (v50 改居中时误丢了 v38 的沉底联动)
                // v97: 横屏侧栏开设定面板 = 主面板让位到右缘 (延续 v86
                // "设定面板开 -> 主面板让位" 语义, 与横屏轮盘贴右同语),
                // 关闭后回 homePos 方位; 竖屏侧栏仍沉底 (v51)
                // v97: 方位与竖屏一致 (转置模型撤除) —— 居左=左缘/
                // 居右=右缘, 不再随旋转翻转
                // v100: 排版回退 v95 —— 恢复 横屏底部模式 (竖屏底部存储
                // → 横屏侧栏排版 2x4) 形态标记: 贴侧边纵向全高, 停靠/
                // 名称位/分页栏侧/加号 全随旋转方向 (v91-v96 机制在,
                // v97 恒 false 后全眠, 本版重新接线)
                // v118: landBottom 形态随 v114 口径恢复 (effHomePos 互换
                // 回归: 横屏底部存储 = 侧栏纵列随旋转方向; 侧栏存储横屏
                // 走横条分支, 本分支仅覆盖 竖屏侧栏 + 横屏底部存储)
                // v124: 曾改 开设定面板也按 landBottom 同式 (沉竖屏底缘列)
                // v125: 撤 —— 横屏 居左/右存储 开面板回 横条分支 (居左/
                // 右排版沿边沉底), 本分支仅覆盖 竖屏侧栏 + 横屏底部存
                // 储 (landBottom, v123 同式)
                boolean landBottom = isLandscape() && homePos == 0;
                if (landBottom) {
                    // v120: 撤 v97/v102/v114/v118/v119 的 横屏 sinkForSheet
                    // 让位右缘垂直居中 (反馈 "横屏时是主页面板居于左侧，
                    // 不是设定面板" —— 列贴左缘时开面板, 主面板横跳右缘居
                    // 中, 设定面板反而占据列的原侧): 全高列恒贴旋转方向
                    // 原侧 (v114 landBottom 停靠同式), 设定面板纵长窗改贴
                    // 列对侧 (applySheetWidth), 开面板前后主面板不再横跳
                    lp.gravity = (displayRotation() == 1 ? Gravity.RIGHT
                            : Gravity.LEFT) | Gravity.CENTER_VERTICAL;
                } else {
                    // v123: 本分支仅覆盖 竖屏侧栏 (pos = 存储方位) + 横屏
                    // 底部存储 (landBottom); 竖屏开设定面板保持 v51 沉底
                    // 联动, landBottom 恒贴旋转方向缘不挪位 (v120 同式)
                    lp.gravity = (pos == 1 ? Gravity.LEFT : Gravity.RIGHT)
                            | (sinkForSheet && !landBottom ? Gravity.BOTTOM
                            : Gravity.CENTER_VERTICAL);
                }

                // v25: 侧栏内边距收紧 (分页栏/列表间距更紧凑)
                setPadding(dp(3), dp(3), dp(3), dp(3));
                contentRow.setOrientation(LinearLayout.HORIZONTAL);
                contentRow.setPadding(dp(3), dp(4), dp(5), dp(6));
                strip.setVisibility(View.VISIBLE);
                strip.setVertical(true);
                // v109: 分页栏 "+" (列首/列尾 挂载史 v93..v106) 随 "+"
                // 显示取消一并退役 —— 两窗口入口 = 分页栏划动手势
                strip.setCollapsed(false);
                // v25: 侧栏分页栏更窄 (30..52dp, 间距更紧凑)
                // v54: 分页栏与 应用列表行x列视口 对齐 —— 同高居中 (不再
                // 整列吃满面板高), 页签列顶/底缘与网格窗口平齐
                int railW = dp(30 + Math.round(22 * pageRatio() / 100f));
                // v58: 视口高钳制在面板可用高内 —— 内容按 行列属 量出的
                // 高可超屏 (横屏短边), 旧版整块下移出面板 (页8/末行应用
                // 被屏幕裁掉, 观感 "侧栏整体向下偏移"); 现超限改 网格
                // 内建滚动, 页签列随视口收缩 (fitPillH), 页1/页8 完整可见
                int viewRows0 = gridRows();
                // v74: 视口行区按 整行数 x 实建行高 取整 —— 视口高恒为
                // 行高整数倍, 吸附滚动后 顶/底缘恒整行 (不再裁半行) ——
                // 应用列表上下缘 "顶栏/底栏" 遮挡观感的终解; 余空透底图
                int rowH74 = AppGridView.rowHeightPx(ctx);
                int availRows74 = Math.max(1, (rootAvail - dp(60)) / rowH74);
                // v92: 横屏底部模式 (侧栏排版贴侧边纵向全高) = 视口高按
                // 转置后全部行数取, 不再按 底部语义行高 钳制 —— 旧口径
                // (rootAvail-60)/底部行高 在横屏短边下 少一行 (真机反馈);
                // 面板恒全高, 全部行完整可见
                // v118: landBottom 形态随 v114 口径恢复
                int viewH = landBottom
                        ? AppGridView.contentHeight(ctx, viewRows0) + dp(4)
                        : Math.min(
                                AppGridView.contentHeight(ctx, viewRows0) + dp(4),
                                Math.max(dp(90), availRows74 * rowH74 + dp(4)));
                // v93: 页签列高钳制在面板可视内 (横屏底部模式视口高可能
                // 超出短边) —— 页签列/列尾加号不再被面板下缘裁掉 (页签
                // 全部完整可见); 网格视口仍按内容高 (4 行完整显示)
                // v131: 页签列高 = 视口高 与 页签所需 取大 —— 行数缩小
                // 后网格视口变短, 旧口径列高=视口高, 页签块高下限 22dp
                // 放不下全部页签, 列尾页签被裁 (反馈 "侧栏面板下, 当我
                // 把行数缩小, 分页栏分页数会减少": 行 4→1 实测 8 签只
                // 剩 4 签)。现列高下限 = 每签 33dp (fitPillH 下限 22dp
                // + 间距) + 6dp 头部, 页少时列底缘越过网格窗口下缘也恒
                // 全部页签完整可见 (面板高本就含 railNeed 下限, 列恒落
                // 在面板内; 上限 rootAvail-48dp 防极端短屏再溢出)
                int stripH93 = landBottom
                        ? Math.min(viewH, rootAvail - dp(20)) : viewH;
                int stripH131 = Math.max(stripH93,
                        Math.min(rootAvail - dp(48),
                                dp(6) + Math.max(1, Prefs.pageCount())
                                        * dp(33) - dp(24)));
                LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                        railW, stripH131);
                // v57: 页签列顶部内缩 8dp —— 面板圆角不再裁掉 页1 上缘
                slp.gravity = Gravity.TOP;
                slp.topMargin = dp(8);
                strip.setLayoutParams(slp);
                grid.setVisibility(View.VISIBLE);
                // v29: 侧栏格宽下发 (名称居左/右时图标按格宽自适应缩放,
                // 行内容水平拉伸填满面板)
                // v61: 下限 40dp -> 30dp —— 下限过大时 sideCellW 虚大于
                // 实际格宽, 图标按虚宽出图仍被单元格裁切; 下限仅防退化
                try {
                    grid.setSideCellW(Math.max(dp(30),
                            (lp.width - railW - dp(13))
                                    / Math.max(1, gridCols())));
                } catch (Throwable tCw) {
                    // 不崩
                }
                // v26: 侧栏网格视口 = 设定 行数 x 行高 (行调节恒生效) ——
                // 旧版 MATCH_PARENT 吃满整条高度, 页项再多也无溢出可滚,
                // 行数怎么调列表都纹丝不动 (真机反馈 "侧栏行调节不生效 /
                // 应用列表无法滚动" 的根因); 视口外行由网格内建滚动到达
                // v29: 侧栏网格视口 = 转置后行数 (行 = 底栏列) —— 与
                // 行列属侧栏显示一致, 编辑/显示/物理排版三方对齐
                int viewRows = viewRows0;
                LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(0,
                        viewH, 1f);
                glp.gravity = Gravity.TOP;
                glp.topMargin = dp(8);
                // v91: 恢复 v88 —— 名称位/分页栏侧随旋转方向: 横屏底位
                // 侧栏排版 逆时针 (ROTATION_90) = 分页栏在屏幕右缘、名称
                // 居左; 顺时针 = 分页栏在左缘、名称居右; 侧栏模式 = 存储方位
                // v99: 页签列贴屏幕缘 (生效方位侧) —— 无坐标分支已死
                // v100: 回退 v95 —— 横屏底部模式 = 分页栏随旋转方向;
                // 竖屏侧栏 = 存储方位 (pos 在竖屏 = 存储值)
                // v118: landBottom 恢复 (随旋转方向, v114 同语)
                // v123: 恢复 v100/v119 口径 —— 横屏底部模式 (landBottom)
                // 分页栏随旋转方向; 竖屏侧栏 = 存储方位 (pos 即存储值)
                boolean stripRight = landBottom
                        ? displayRotation() == 1 : pos == 2;
                if (stripRight) {
                    glp.leftMargin = 0;
                    glp.rightMargin = dp(5);
                } else {
                    glp.leftMargin = dp(5);
                    glp.rightMargin = 0;
                }
                grid.setLayoutParams(glp);
                // v54: 动作列悬浮在面板外缘 (宿主根层透明动作层), 子序按
                // 方位规范: 居左 = [分页栏, 网格], 居右 = [网格, 分页栏]
                arrangeRow(stripRight ? grid : strip,
                        stripRight ? strip : grid);
                // ---- 高度 (v26): 页签纵排所需 + 网格视口 (设定 行数) 取大者
                // —— 行数调节直接改变侧栏展开面板高度 (行调节恒生效);
                // 视口外页项仍由网格内建滚动到达 ----
                int h;
                try {
                    // v54: 动作列已移出面板, 面板高不再预留符号
                    // v58: 面板高随 钳制后的视口高 量定 (顶部内缩 8dp +
                    // 上下呼吸), 视口/页签列恒完整落在面板内
                    int railNeed = dp(6) + Math.max(1, Prefs.pageCount())
                            * dp(33);
                    h = Math.max(railNeed, viewH + dp(8) + dp(14)) + dp(10);
                    h = Math.max(dp(150), Math.min(h, rootAvail - dp(24)));
                } catch (Throwable t) {
                    h = Math.min(sideLength(), rootAvail - dp(24));
                }
                // v91: 横屏底部模式 = 侧栏排版贴侧边纵向全高 (上轮 铺满
                // 诉求) —— 高度恒 MATCH (网格视口仍按内容高钳制, 不足
                // 处网格内建滚动); 竖屏侧栏高度按内容 (v88)
                // v118: landBottom 恢复 (v114 同语)
                lp.height = landBottom
                        ? ViewGroup.LayoutParams.MATCH_PARENT : h;
                try {
                    // v54: 页签预算 = 视口高 (与列表窗口同高, 页签多时
                    // 自动收缩块高保全部可见); v93: 按钳制后的列高量取
                    // (列尾加号另在 fitPillH 内预留占位)
                    // v131: 预算随列高兜底 (stripH131) —— 行数缩小后
                    // 页签列不再按视口裁页, 全部页签恒完整可见
                    strip.setRailBudget(stripH131 - dp(8));
                } catch (Throwable t2) {
                    strip.setRailBudget(h - dp(24));
                }
                // v54: 页色分野自适应分页栏 —— 页色区宽度 = 分页栏列实宽
                // + 列表间距 (railW+13dp, 恰覆盖 面板内距3+内容距5+网格
                // 右距5), 区左缘与 网格右缘 对齐, 不再按 分野滑杆 固定
                // 比例摊开; 底部模式与自设底图不受影响 (切回底部恢复
                // 滑杆值)
                try {
                    int zoneW = railW + dp(13);
                    float railExt = Math.max(0.10f, Math.min(0.70f,
                            (float) zoneW / Math.max(1, lp.width)));
                    // v55: 侧栏分野滑杆恢复生效 —— 页色区宽 = max(分页栏
                    // 自适应宽, 分野滑杆值); 拖动滑杆可把页色向列表区延伸
                    // (旧版恒钉死分页栏宽, 滑杆拖动无任何反应)
                    float userExt = 0.10f;
                    try {
                        userExt = Prefs.effGradExtent(Prefs.curTab());
                    } catch (Throwable tU) {
                        userExt = 0.10f;
                    }
                    base.setExtent(Math.max(railExt,
                            Math.min(0.70f, userExt)));
                } catch (Throwable tE) {
                    // 不崩
                }
                // v109: 外缘动作列已随 "+" 取消撤除 (分页栏只剩页签列)
            }
            setLayoutParams(lp);
            // v89: 旋转包装层刚体化 (转置占位 + ±90° 贴原物理边; 非刚体态
            // 透传复位) —— 面板本体布局参数保持竖屏语义不动
            applyRigidWrap(pos);
            // 悬浮态 (v16 回退 v14 效果): 半条胶囊平移出屏一半, 窗口不变,
            // 面板外触摸由宿主透明窗口处理 (不再缩窗/改 flags)
            // v90: 刚体态包装层平移 = 校正 (+ 悬浮沿停靠边外法线叠加半
            // 出屏); 竖屏/弹层窗口平移面板本体 (v88 原样)
            try {
                ViewGroup wrap = (ViewGroup) getParent();
                if (rigidBody()) {
                    FrameLayout.LayoutParams plp2 =
                            (FrameLayout.LayoutParams) getLayoutParams();
                    float bx = rigidDeg() == 90 ? plp2.height : 0f;
                    float by = rigidDeg() == 270 ? plp2.width : 0f;
                    if (floating && homePos != 0 && !sideExpanded) {
                        float half = sideRailW() / 2f;
                        if ((rigidGravity(homePos) & Gravity.TOP) != 0) {
                            by -= half;
                        } else {
                            by += half;
                        }
                    }
                    if (wrap != null) {
                        wrap.setTranslationX(bx);
                        wrap.setTranslationY(by);
                    }
                    setTranslationX(0f);
                    setTranslationY(0f);
                } else {
                    if (wrap != null) {
                        wrap.setTranslationX(0f);
                        wrap.setTranslationY(0f);
                    }
                    if (floating && homePos != 0 && !sideExpanded) {
                        setTranslationX(homePos == 1
                                ? -sideRailW() / 2f : sideRailW() / 2f);
                    } else {
                        setTranslationX(0f);
                        setTranslationY(0f);
                    }
                }
            } catch (Throwable t) {
                // 不崩
            }
        } catch (Throwable tAll) {
            // 兜底: 至少恢复底部安全几何, 网格可见
            try {
                FrameLayout.LayoutParams lp2 =
                        (FrameLayout.LayoutParams) getLayoutParams();
                if (lp2 != null) {
                    lp2.width = ViewGroup.LayoutParams.MATCH_PARENT;
                    lp2.height = bottomHeight();
                    lp2.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
                    setLayoutParams(lp2);
                }
                contentRow.setOrientation(LinearLayout.VERTICAL);
                strip.setVisibility(View.VISIBLE);
                grid.setVisibility(View.VISIBLE);
            } catch (Throwable t2) {
                // 不崩
            }
        }
    }

    /** 自设底图图片缓存 (路径变更时重载) */
    private static Bitmap solidBmp;
    private static String solidBmpKey = "";

    private Bitmap loadSolidBitmap(String path) {
        try {
            if (path == null || path.length() == 0) {
                return null;
            }
            if (path.equals(solidBmpKey) && solidBmp != null) {
                return solidBmp;
            }
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(path, o);
            int sample = 1;
            while (o.outWidth / sample > 1440) {
                sample *= 2;
            }
            o.inJustDecodeBounds = false;
            o.inSampleSize = sample;
            Bitmap b = BitmapFactory.decodeFile(path, o);
            if (b != null) {
                solidBmpKey = path;
                solidBmp = b;
            }
            return b;
        } catch (Throwable t) {
            return null;
        }
    }

    /** 面板高度贴合内容 (v25 复用: 只补视口行的裁切亏空,
     *  不随溢出行拉伸 —— 溢出行靠网格内建滚动到达; v89 刚体态全高
     *  不再补高; v127 参与面扩至 横屏居左/右横条, 应得高含行间 6dp) */
    private void growToFit() {
        try {
            if (Prefs.engineMode() == 1 || fullLandscape()) {
                return;
            }
            // v127: 参与面 = 底部排版横条 (chromeSide=false: 竖屏底栏 +
            // 横屏居左/右横条) 与 landBottom 全高列 (chromeSide=true 且
            // 存储居下); 竖屏侧栏 (chromeSide=true 且存储居左/右) 维持
            // 原口径跳过; 悬浮窄条 (网格 GONE) 不参与 —— 旧口径
            // homePos != 0 一刀切 return, 横屏居左/右横条永不补齐,
            // 视口矮于内容时末行图标被下缘裁切 (反馈 "横屏状态我把图标
            // 调到最大，面板宽度也应该拉伸")
            if (chromeSide && homePos != 0) {
                return;
            }
            if (floating || grid.getVisibility() != View.VISIBLE) {
                return;
            }
            // 只补“视口行数对应的应得高度”与当前网格实高的差
            // v127: 应得高按实际行结构量 —— 行数取当前排版物理行数
            // gridRows(), 含 首行上距 4dp + 行高 x 行数 + 行间 6dp x
            // (行数-1); contentHeight 不含行间 6dp, 图标满幅时差值
            // 正好吃进末行图标 (底部/横条同语)
            int rowH127 = AppGridView.rowHeightPx(ctx);
            int rows127 = Math.max(1, gridRows());
            int want = rowH127 * rows127 + dp(4)
                    + Math.max(0, rows127 - 1) * dp(6);
            int deficit = want - grid.getHeight();
            if (deficit <= dp(2)) {
                return;
            }
            FrameLayout.LayoutParams lp =
                    (FrameLayout.LayoutParams) getLayoutParams();
            int cap = (rootH > 0 ? rootH
                    : getResources().getDisplayMetrics().heightPixels) - dp(24);
            int add = Math.min(deficit + dp(4), cap - lp.height);
            if (add > 0) {
                lp.height += add;
                setLayoutParams(lp);
            }
        } catch (Throwable t) {
            // 不崩
        }
    }

    /** 圆角轮廓裁剪面板本体 */
    public void applyOutline() {
        try {
            setOutlineProvider(new android.view.ViewOutlineProvider() {
                @Override
                public void getOutline(View view, android.graphics.Outline outline) {
                    outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(),
                            dpf(18));
                }
            });
            setClipToOutline(true);
        } catch (Throwable t) {
            // 不裁剪, 保可用
        }
    }

    /** 编辑态: 面板内缘一圈虚线框 (靠近边缘区域) */
    @Override
    protected void dispatchDraw(Canvas c) {
        super.dispatchDraw(c);
        if (editMode) {
            float in = dpf(4);
            dashRect.set(in, in, getWidth() - in, getHeight() - in);
            c.drawRoundRect(dashRect, dpf(15), dpf(15), dashPaint);
        }
    }

    private void applyFont() {
        FontKit.applyTree(contentRow);
    }
}
