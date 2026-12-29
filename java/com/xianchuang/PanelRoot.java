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
    /** v408: 上次铺底色时的页 (判断是否"换页"→ 只有换页才走液态过渡) */
    private int lastColorPage = -1;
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
                // v137: 书签不再单占分页栏 —— 点 当前页签 即开 书签列表
                // (反馈 "在当前分页下点击当前分页就会打开该分页栏书签")
                // 侧栏折叠/悬浮态: 首次点仍只做展开, 展开后再点才换列表
                if (homePos != 0 && (floating || !sideExpanded)) {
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
                    return;
                }
                // v162: 撤除「再点当前页签 = 本页列表换成书签列表」入口
                // (书签列表整条线按反馈移除); 再点当前页签不再有任何动作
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

    /** 刚体旋转角: 设备逆时针 (ROTATION_90) = 内容在屏幕系顺时针转 90° */
    public int rigidDeg() {
        return displayRotation() == 1 ? 90 : 270;
    }

    /** 刚体停靠位 (旋转包装层在宿主根里的 gravity) */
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

    /** 旋转包装层透传复位 (刚体态按竖屏语义占位 + ±90°, 非刚体态满宽满高) */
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
                setTranslationX(0f);
                setTranslationY(0f);
                return;
            }
            android.util.DisplayMetrics dm = getResources()
                    .getDisplayMetrics();
            int dmW = dm.widthPixels;
            int dmH = dm.heightPixels;
            FrameLayout.LayoutParams plp =
                    (FrameLayout.LayoutParams) getLayoutParams();
            int pw = plp.width == ViewGroup.LayoutParams.MATCH_PARENT
                    ? Math.min(dmW, dmH) : plp.width;
            int ph = plp.height > 0 ? plp.height
                    : Math.max(dmW, dmH);
            if (pos == 0) {
                wlp.width = ph;
                wlp.height = ViewGroup.LayoutParams.MATCH_PARENT;
            } else {
                wlp.width = ph;
                wlp.height = pw;
            }
            wlp.gravity = rigidGravity(pos)
                    | (pos == 0 ? Gravity.TOP : Gravity.CENTER_HORIZONTAL);
            wrap.setLayoutParams(wlp);
            plp.gravity = Gravity.TOP | Gravity.LEFT;
            plp.width = pw;
            if (plp.height <= 0) {
                plp.height = ph;
            }
            setLayoutParams(plp);
            int deg = rigidDeg();
            wrap.setPivotX(0f);
            wrap.setPivotY(0f);
            wrap.setRotation(deg);
            wrap.setTranslationX(deg == 90 ? ph : 0f);
            wrap.setTranslationY(deg == 270 ? pw : 0f);
            setTranslationX(0f);
            setTranslationY(0f);
            wrap.setClipChildren(false);
            wrap.setClipToPadding(false);
        } catch (Throwable t) {
            // 不崩
        }
    }

    /** v362: 刚体底栏机制整体退役 (用户要求："取消刚体底栏固定面板
     *  机制") —— 旋转包装层不再转 ±90°, 不再按竖屏语义改占位; 面板
     *  布局永远按当前屏幕的实际朝向量算, 包装层恒透传 (满宽满高零旋转) */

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

    /** 设定面板开合时主面板让位/回位 */
    public void setSinkForSheet(boolean s) {
        if (sinkForSheet != s) {
            anchorLocked = false;
            sinkForSheet = s;
            dock();
        }
    }

    /** 横屏时停靠边朝顶还是朝底 (居右 ∧ 逆时针 或 居非右 ∧ 顺时针) */
    private boolean anchorTopForHome() {
        boolean rightHome = Prefs.homePos() == 2;
        boolean rot90 = displayRotation() == 1;
        return rightHome == rot90;
    }

    /** 新增项后滚到末行并高亮 */
    public void highlightAdded(String key) {
        refreshModel();
        grid.post(new Runnable() {
            @Override
            public void run() {
                grid.scrollToBottom();
            }
        });
    }

    /** 设定面板开启时主面板让位 (沉底/贴边) */
    private boolean sinkForSheet = false;
    /** 停靠边锚点已锁定 (切方位/旋转前失效) */
    private boolean anchorLocked = false;
    /** 锁定的锚点是否朝顶 (anchorTopForHome 的记忆值) */
    private boolean anchorTopLocked = false;

    /** 网格行数 (共用行列属转置: 侧栏行 = 底栏列, 全程容错回落 2) */
    private int gridRows() {
        try {
            return chromeSide ? Prefs.matrixCols() : Prefs.matrixRows();
        } catch (Throwable t) {
            return 2;
        }
    }

    /** 网格列数 (共用行列属转置: 侧栏列 = 底栏行, 容错回落 4) */
    private int gridCols() {
        try {
            return chromeSide ? Prefs.matrixRows() : Prefs.matrixCols();
        } catch (Throwable t) {
            return 4;
        }
    }

    /** 底部面板高 = 屏高 25% (下限 170dp; 横屏按长边口径) */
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

    /** 页色右侧色 (右缘底色): 自设色码优先, 否则壁纸取色 */
    public static int rightColorOf(android.content.Context c,
                                   int pageColor, int page) {
        try {
            if (Prefs.effRightSource(page) == 1) {
                long v = Palette.parseHexL(Prefs.effRightHex(page));
                if (v != -1) {
                    return (int) v;
                }
            }
        } catch (Throwable t) {
            // 不崩
        }
        return Palette.wallpaperTint(c, Palette.REF_PURPLE);
    }

    /** 把 contentRow 里的两个子项调成 (a, b) 顺序 */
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

    /** 编辑态 (供宿主/inner 读) */
    public boolean editMode() {
        return editMode;
    }

    public AppGridView grid() {
        return grid;
    }

    public boolean sinkForSheet() {
        return sinkForSheet;
    }

    /** dp → px */
    private int dp(float v) {
        return Math.round(v * ctx.getResources().getDisplayMetrics().density);
    }

    private float dpf(float v) {
        return v * ctx.getResources().getDisplayMetrics().density;
    }

    /** 设备旋转方向 (Surface.ROTATION_ 0/1/2/3; 取不到按 0) */
    public int displayRotation() {
        try {
            android.view.WindowManager wm = (android.view.WindowManager)
                    ctx.getSystemService(android.content.Context.WINDOW_SERVICE);
            return wm.getDefaultDisplay().getRotation();
        } catch (Throwable t) {
            return 0;
        }
    }

    /** v407: 开设定面板前拍下列表位置 (赶在展开/沉底等重排之前) */
    public void captureGridPos() {
        try {
            if (grid != null) {
                grid.captureScrollPos();
            }
        } catch (Throwable t) {
            // 不崩
        }
    }

    /** 编辑态 (分页栏/网格同开) —— 面板底色按编辑态压深 */
    public void setEditMode(boolean e) {
        if (editMode == e) {
            return;
        }
        editMode = e;
        grid.setEditMode(e);
        strip.setEditMode(e);
        grid.rebuild(Prefs.curTab(), pageColor, rightColor,
                gridRows(), gridCols());
        applyAlpha();
        invalidate();
    }

    /** 面板透明度 (编辑态最低 0.18) */
    private void applyAlpha() {
        float a = Prefs.panelAlpha();
        if (editMode) {
            a = Math.max(a, 0.18f);
        }
        a = Math.min(1f, a);
        a = Math.max(0f, a);
        try {
            base.setAlpha(Math.round(255f * a));
        } catch (Throwable t) {
            // 不崩
        }
        try {
            decorView.setAlpha(a);
        } catch (Throwable t) {
            // 不崩
        }
    }

    // ================= 结构刷新 =================

    private String structSig() {
        return Prefs.matrixRows() + "x" + Prefs.matrixCols() + "/"
                + Prefs.ratioIcon() + "/" + Prefs.ratioName() + "/"
                + Prefs.ratioPage() + "/" + Prefs.homePos() + "/"
                + Prefs.labelPos() + "/" + Prefs.pageCount() + "/"
                + Prefs.pageName(0) + "/" + AppRepo.explicitCount(Prefs.curTab())
                ;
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
            PanelActivity.reportFault(t);
            try {
                grid.rebuild(Prefs.curTab(), pageColor, rightColor, gridRows(), gridCols());
            } catch (Throwable t2) {
                PanelActivity.reportFault(t2);
            }
        }
    }

    private void refreshModelInner() {
        int page = Prefs.curTab();
        pageColor = Prefs.pageColor(ctx, page);
        rightColor = rightColorOf(ctx, pageColor, page);
        try {
            // 只有"切页"才做液态漫入; 从悬浮胶囊开面板/普通重排直接换色
            boolean pageChanged = lastColorPage >= 0 && lastColorPage != page;
            lastColorPage = page;
            if (pageChanged) {
                base.setColors(pageColor, rightColor);
            } else {
                base.setColorsInstant(pageColor, rightColor);
            }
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
                // v287: 没有横屏模式 —— 渐变镜像只随 侧栏居右, 不再按
                // 旋转方向翻 (旧口径: 横屏居下 按旋转方向, 是"横屏侧列"
                // 形态的遗物)
                gradMirror = Prefs.homePos() == 2;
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
            PanelActivity.reportFault(t);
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
            // v304: 互换用 本视图朝向 判 (isLandscape, 视图 Configuration),
            // 不用 Prefs.screenLandscape (Resources.getSystem) —— 旋转瞬间
            // 两者不同步时, 竖屏居左/右 会被当成 侧栏分支排一次, 面板就
            // 停不住原侧 (= "旋转后不能保持 / 与设定面板互换")
            // v311: 恢复 v269 —— 横屏按互换选排版类型 (竖屏侧列 → 横屏
            // 横条, 竖屏底栏 → 横屏全高列), 本节与 v269 反编译一致
            // v331: 回 v322 —— 横竖屏判定用 本视图 Configuration
            // (Prefs.effHomePos 读 Resources.getSystem, 横屏时可能仍回
            // portrait, 于是横屏拿不到横条排版, 只能在侧栏分支里排成竖列)
            // v362: 居下旋横屏 = 竖屏底栏那一条 (原物理底边) 作侧列排,
            // 内容正着排、水平显示
            // v362: 回 v317 口径 —— 生效方位交给 Prefs.effHomePos()
            // (竖屏 居下 在横屏以侧列呈现, 居左/居右 在横屏以满宽底栏
            // 呈现; 存储值仍恒竖屏方位), 与 v317 成品一致
            int pos = Prefs.effHomePos();
            homePos = Prefs.homePos();
            // 引擎=轮盘: 面板铺满宿主, 整个视图替换为轮盘 (可旋转/点按)
            // v90: 按反馈澄清 —— "横屏底部铺满" = 轮盘沉底铺满横屏屏幕
            // 底部 (满宽, 盘底贴下缘), 设定面板满宽在其上方 (v88 同语,
            // v89 左右分栏撤除); 横竖屏同语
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
            // v290: 撤 v288 的 "宽度按短边量" —— 横屏横条宽上限必须按
            // 实际屏宽 (v270 口径), 否则 竖屏侧栏旋横屏后 横条被钳到
            // 竖屏屏宽 (1080) 一整条变窄 (真机反馈: 横向宽度变窄)
            int w = dmW0;
            // v65: 可用高取 min(宿主根高, 屏高) —— 旋转瞬间 rootH 可能仍是
            // 竖屏的旧高 (onConfigurationChanged 早于根布局量定), 旧版按旧高
            // 量 侧栏视口/页签列, 横屏下部被屏幕裁掉 ("竖屏侧栏切横屏 分页栏
            // 排版受挤压, 下部显示不全"); 现以屏高封顶, 旋转后首帧即按新高度。
            // v290: 同步撤 v288 的 "高度按长边量" —— 回 v270 口径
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
            // v284: 横屏恒走 侧列 排版 —— 竖屏 居左/居右 旋到横屏后
            // 是"沉入竖屏底缘"的纵向侧列 (逆时针 -> 右缘 / 顺时针 ->
            // 左缘), 设定面板占对侧并铺满全高 (真机口径: "应该是沉入
            // 竖屏底缘, 侧列贴哪边, 设定面板就占另一边并铺满全高")。
            // v282/v283 曾把横屏 居左/居右 当 顶/底横条 + 满宽设定面板
            // 处理, 与真机预期不符。
            // v286: 横屏不再另开侧列分支 —— 与竖屏同一份排版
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
                // v212: 回 v203 —— 名称恒竖排名牌 (撤 v209/v211 的横屏
                // 单行水平名牌), 图标/名称方位全形态跟随 设置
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
            // v287: 撤除横屏悬浮态特判 (没有横屏模式, 形态只由方位定)
            if (!chromeSide) {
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
                    // v223: 撤 v214 的横屏 50% 屏高封顶 —— 回 v135 口径,
                    // 横条高按内容量定 (内容宽横条本就不满宽, 不会吃满屏)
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
                // v217: 按 v203 真机录屏 复刻 —— 竖屏侧栏存储 (居左/居右)
                // 旋到横屏时, 排版走 底部排版形态 (分页栏横排 + 网格 + 名称
                // 居下), 面板按内容取宽, 贴屏幕下缘; 设定面板占其上方。
                // v213 曾把这段当"死代码"整段删掉, 结果横屏只剩满宽底栏,
                // 跟 v203 视图不一致 (本次恢复, 停靠边统一取下缘)
                // v220: 底部模式 (含横屏) 恒满宽底栏 —— 撤 v217 恢复的
                // 内容宽贴边横条 (真机反馈 "底部模式旋转横屏不应该变成窄条")
                // v223: 回 v135 版式 —— 竖屏底部 = 满宽贴底; 横屏侧栏
                // 存储 = 底部排版横条 (按内容取宽) 贴原物理边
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
                    // v271: 横屏横条并入 竖屏底栏 的停靠口径 (按反馈
                    // "把横屏也放在竖屏的代码分支") —— 竖屏底栏的
                    // gravity 是常量 BOTTOM|CENTER_HORIZONTAL, 方位不参与
                    // 停靠, 所以怎么切都不跳; 本分支旧版却按
                    // (homePos == 2) == rot1 现算 TOP/BOTTOM (v123/v125
                    // 刚体互换: 居右=逆时针贴顶 / 居左=顺时针贴底), 于是
                    // 一改「主页」方位就把横条整条搬到对侧 (真机录屏:
                    // 顶缘 y85 ↔ 底缘 y346), 再被 320ms 二次结构刷新重排
                    // 一遍 = "切换选项后面板边跳动"。现改为恒贴底缘,
                    // 方位不再换边; 唯一保留的方位相关量是 开设定面板时
                    // 的水平让位 (sinkForSheet = 贴右/左缘), 那是避开
                    // 设定面板纵长窗所必需, 与竖向跳动无关。
                    // v282: 横屏停靠回归「刚体投影」—— 竖屏的左右缘对应
                    // 横屏的顶/底栏 (真机口径: "竖屏的左右缘对应横屏的顶
                    // 底栏")。竖屏 居左/居右 在横屏不是贴屏幕左右缘, 而是
                    // 贴 顶/底缘, 具体哪一缘由旋转方向决定:
                    //   逆时针 (ROTATION_90): 竖屏左缘 -> 横屏底缘,
                    //                         竖屏右缘 -> 横屏顶缘
                    //   顺时针           : 竖屏左缘 -> 横屏顶缘,
                    //                         竖屏右缘 -> 横屏底缘
                    // 即 居右 == 逆时针 -> 顶, 其余 -> 底 (与 v123/v125 的
                    // 刚体互换同式)。v280/v281 曾把它当屏幕左右缘处理, 真机
                    // 上"居左顺时针跑到右缘/居右逆时针跑到左缘"正是把
                    // 顶底误当成了左右。
                    // v283: 开设定面板时走 竖屏侧栏 同款"让位"机制 ——
                    // 面板沉到屏幕底缘, 设定面板满宽占其上方 (真机口径
                    // "主页面板应该像竖屏时触发让位机制, 设定面板应该全宽");
                    // 关面板才回 刚体投影 的停靠边 (居右==逆时针 -> 顶,
                    // 其余 -> 底)。
                    // v289: 回退 v270 停靠口径 —— 竖屏 居左/居右 在横屏的
                    // 横条贴 原物理边: 居右+逆时针 = 顶, 其余 = 底 (v271 曾
                    // 改恒贴底缘, 按反馈回退 v270)。
                    // v340: 按反馈 "旋转 270° 应该跟 90°/180° 一致 —— 面板
                    // 保持跟竖屏位置一样, 只把面板内的内容水平排" ——
                    // 横屏横条恒贴下缘 + 水平居中, 与旋转方向/主页方位
                    // 都无关 (= 竖屏底栏的停靠常量, 转过去位置不变)。
                    if (sinkForSheet) {
                        // v291: 开设定面板 = 分带 —— 主页面板沉到 竖屏底栏
                        // 的位置 (竖屏底缘在横屏的落点: 逆时针 = 右缘,
                        // 顺时针 = 左缘), 纵向占满全高; 设定面板占 竖屏顶栏
                        // (对侧) 全高铺满 (宿主 applySheetWidth 同口径)。
                        // v292: 高度仍按内容量取 (v291 曾 MATCH_PARENT,
                        // 应用列表被拉满整屏) —— 只挪位置, 不改厚度
                        // v301: 回 v270 —— 竖向 = 锚定端 (开面板那一下
                        // 取 居右+逆时针 ? 上缘 : 下缘, 之后锁住不重算),
                        // 横向 = 旋转方向 (ROT_90 贴右, 否则贴左);
                        // 设定面板恒占其对侧 (宿主 panelAtRightEdge 同式)
                        // v346: 回退 v317 —— 竖向 = 锚定端 (开面板那一下
                        // 取 居右+逆时针 ? 上缘 : 下缘), 横向 = 旋转方向
                        boolean top = anchorLocked ? anchorTopLocked
                                : anchorTopForHome();
                        // v302: 横向停靠边按 竖屏方位 (居左 = 左缘 / 居右 =
                        // 右缘), 顺时针/逆时针都不换边 —— v301 用旋转方向
                        // 会正好交叉 (居左顺时针跑到右缘)
                        // v315: 回 v269 —— 横向与竖向同时镜像:
                        // ROTATION_270 贴左 (图1), ROTATION_90 贴右;
                        // 设定面板恒占其对侧纵长窗
                        // v319: 回 v313 —— 水平也只由存储方位定
                        // (居左 = 左缘 / 居右 = 右缘), 不读旋转方向
                        // v339: 回退 v317 —— 横向随旋转 (ROT_90 贴右/否则贴左)
                        // v346: 回退 v317 —— 横向随旋转 (ROT_90 贴右/否则贴左)
                        int landSide = displayRotation() == 1
                                ? Gravity.RIGHT : Gravity.LEFT;
                        lp.gravity = (top ? Gravity.TOP : Gravity.BOTTOM)
                                | landSide;
                    } else {
                        boolean top2 = anchorLocked ? anchorTopLocked
                                : anchorTopForHome();
                        lp.gravity = (top2 ? Gravity.TOP : Gravity.BOTTOM)
                                | Gravity.CENTER_HORIZONTAL;
                    }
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
                // v287: 底部存储的悬浮窄条恒贴右 (无横屏分支)
                int fSide = homePos != 0 ? homePos : 2;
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
                // v284: 横屏一律 侧列 (含 竖屏 居左/居右 存储) —— 停靠边
                // 恒由旋转方向定: 逆时针贴右缘 / 顺时针贴左缘, 正好是
                // "竖屏底缘"在横屏的落点
                // v286: 撤 landBottom (横屏底部存储 -> 侧列全高) 与
                // landSideCol (横屏侧栏存储 -> 沉底侧列) 两套横屏专用
                // 形态 —— 横屏与竖屏同版式: 居下 = 满宽底栏, 居左/居右 =
                // 侧栏, 位置/高度/沉底联动全部走竖屏那套; 只有内容按
                // 横屏横向显示。两个标记恒 false, 保留变量以免大改分支。
                // v289: 回退 v270 —— 横屏 居下存储 = 全高侧列 (贴 逆时针
                // 右缘 / 顺时针 左缘, 纵向吃满)
                boolean landBottom = isLandscape();
                boolean landSideCol = false;
                if (landBottom) {
                    // v120: 撤 v97/v102/v114/v118/v119 的 横屏 sinkForSheet
                    // 让位右缘垂直居中 (反馈 "横屏时是主页面板居于左侧，
                    // 不是设定面板" —— 列贴左缘时开面板, 主面板横跳右缘居
                    // 中, 设定面板反而占据列的原侧): 列恒贴旋转方向
                    // 原侧 (v114 landBottom 停靠同式), 设定面板纵长窗改贴
                    // 列对侧 (applySheetWidth), 开面板前后主面板不再横跳
                    // v285: 侧栏存储 (landSideCol) 竖向沉底, 其余保持居中
                    // v327: 撤 v325/v326, 回 v323 —— 侧栏分支的边仍按旋转方向
                // (ROT_90 贴右 / 否则贴左), 不做任何对调
                // v331: 回 v322 —— 侧栏分支仍按旋转方向定边
                // (ROT_90 贴右 / 否则贴左)
                lp.gravity = (displayRotation() == 1 ? Gravity.RIGHT
                            : Gravity.LEFT)
                            | (landSideCol ? Gravity.BOTTOM
                                    : Gravity.CENTER_VERTICAL);
                } else {
                    // v123/v223: 本分支仅覆盖 竖屏侧栏 (pos = 存储方位);
                    // 竖屏开设定面板保持 v51 沉底联动
                    lp.gravity = (pos == 1 ? Gravity.LEFT : Gravity.RIGHT)
                            | (sinkForSheet ? Gravity.BOTTOM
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
                    // 与网格实际宽度同口径: 网格已给页签列让 18dp,
                    // 这里若仍按旧的 13dp 扣会让 sideCellW 虚大 —— 图标
                    // 按虚大格宽出图被裁, 名牌也被挤掉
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
                // 网格给页签列让位: 页签的圆角底/光晕会向网格侧溢出一块,
                // 只留 5dp 时最外列的图标与「添加」名牌会被压住 (真机反馈
                // "加号被分页栏压住/出框") —— 让 18dp, 最外列内容完整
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
                // v223: 回 v135 —— landBottom 全高列; 竖屏侧栏按内容
                // v285: 侧栏存储旋横屏 = 按内容量高 (沉底不撑满);
                // 竖屏居下旋横屏 = 全高列 (v135 口径不变)
                lp.height = (landBottom && !landSideCol)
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
            // v89: 旋转包装层透传复位 (刚体态已退役: rigidBody 恒 false)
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
            if (lp == null) {
                return;
            }
            // v224: lp.height 是 MATCH_PARENT (-1) 时不能做 "+= add" ——
            // 旧式把 -1 当数值累加, 结果写成 add-1 的绝对高 (十几 dp),
            // landBottom 全高列因此塌成一条细横条 (真机 "竖屏底部旋横屏
            // 后面板变窄条" 的根因); 满高态本就不需要补高, 直接跳过
            if (lp.height <= 0) {
                return;
            }
            int cap = (rootH > 0 ? rootH
                    : getResources().getDisplayMetrics().heightPixels) - dp(24);
            int cur = Math.max(lp.height, getHeight());
            int add = Math.min(deficit + dp(4), cap - cur);
            if (add > 0) {
                lp.height = cur + add;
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
