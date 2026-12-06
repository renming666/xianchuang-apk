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
    private int homePos;
    private boolean editMode;
    private boolean sideExpanded;
    /** 悬浮态: 侧栏折叠后半条胶囊贴边 (点屏幕外进入; 点胶囊展开) */
    private boolean floating;
    /** 设定面板开启时隐藏分页栏 "+" (改用悬浮 "+" 在面板右上角黄区) */
    private boolean plusSuppressed;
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
                    if (!Freeform.open(getContext(), it.pkg)) {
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

    /** 设定面板开启时隐藏分页栏 "+" (悬浮 "+" 由宿主绘制) */
    public void setPlusSuppressed(boolean s) {
        if (plusSuppressed != s) {
            plusSuppressed = s;
            dock();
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
        int cols = Math.max(1, homePos == 0 ? Prefs.matrixCols()
                : Prefs.matrixRows());
        int cnt = AppRepo.explicitCount(Prefs.curTab());
        return cnt > 0 ? Math.max(1, (int) Math.ceil(cnt / (float) cols))
                : Math.max(1, homePos == 0 ? Prefs.matrixRows()
                : Prefs.matrixCols());
    }

    private int dp(float v) {
        return Math.round(v * ctx.getResources().getDisplayMetrics().density);
    }

    private float dpf(float v) {
        return v * ctx.getResources().getDisplayMetrics().density;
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
            return homePos != 0 ? Prefs.matrixCols() : Prefs.matrixRows();
        } catch (Throwable t) {
            return 2;
        }
    }

    /** 网格列数 (v29: 共用行列属转置 —— 侧栏列 = 底栏行; 全程容错,
     *  异常回落 4) */
    private int gridCols() {
        try {
            return homePos != 0 ? Prefs.matrixRows() : Prefs.matrixCols();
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
            // v31 分页主题: 色域/底色/底图/分野 按当前页生效值 (页覆写优先,
            // 其余跟随全局) —— 每页可各用各的渐变/纯色底图
            base.setTheme(Prefs.effThemeMode(page));
            base.setSolidBitmap(loadSolidBitmap(Prefs.effSolidImage(page)));
            base.setSolidStyle(Prefs.effSolidTheme(page));
            base.setExtent(Prefs.effGradExtent(page));
            base.setPattern(Prefs.pattern());
            // v35: 侧栏居右 = 分区镜像 (页色居右、底色居左, 与居左成镜像视图)
            base.setMirrorZones(Prefs.homePos() == 2);
            base.setCorner(homePos == 0 ? dpf(18) : dpf(14));
            decorView.setModel(Prefs.decor(), base.effectivePage(),
                    base.effectiveRight(), base.extent(),
                    Prefs.homePos() == 2);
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
            if (lastTopPage != page || lastTopRows != gr || lastTopCols != gc) {
                grid.scrollToTop();
                lastTopPage = page;
                lastTopRows = gr;
                lastTopCols = gc;
            }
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
            int pos = Prefs.homePos();
            homePos = pos;
            // 引擎=轮盘: 面板铺满宿主, 整个视图替换为轮盘 (可旋转/点按)
            if (Prefs.engineMode() == 1) {
                lp.width = ViewGroup.LayoutParams.MATCH_PARENT;
                // v47: 轮盘视图恒满高 —— 沉底只移动盘心, 不再按剩余空间
                // 缩高 (旧版 "沉到底部却也缩小" 的根因: 视图变矮 ->
                // radius 变小); 满高 + sinkBottom 时盘底贴屏幕下缘,
                // 设定面板在上层遮住盘面上半部分, 露出的下半弧保持原尺寸
                lp.height = ViewGroup.LayoutParams.MATCH_PARENT;
                lp.gravity = Gravity.CENTER;
                wheel.setSinkBottom(sinkForSheet);
                setPadding(0, 0, 0, 0);
                contentRow.setVisibility(View.GONE);
                wheel.setVisibility(View.VISIBLE);
                wheel.setLayoutParams(new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT));
                setLayoutParams(lp);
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
            int w = getResources().getDisplayMetrics().widthPixels;
            int rootAvail = rootH > 0 ? rootH
                    : getResources().getDisplayMetrics().heightPixels;
            try {
                grid.setSideMode(pos != 0);
                grid.setMirror(pos == 2);
            } catch (Throwable t4) {
                // 不崩
            }
            if (pos == 0) {
                // ---- 底部模式: 结构先行 ----
                lp.width = ViewGroup.LayoutParams.MATCH_PARENT;
                lp.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
                setPadding(0, 0, 0, dp(8));
                contentRow.setOrientation(LinearLayout.VERTICAL);
                // v24: 左右贴屏幕边缘 (应用图标/名称紧挨边缘, 不再留显示位)
                contentRow.setPadding(0, dp(6), 0, dp(10));
                // 从侧栏居右切回底部: 恢复 分页栏在上、网格在下 的顺序
                try {
                    if (contentRow.getChildCount() == 2
                            && contentRow.getChildAt(0) == grid) {
                        View a = contentRow.getChildAt(0);
                        View b = contentRow.getChildAt(1);
                        ViewGroup.LayoutParams alp = a.getLayoutParams();
                        ViewGroup.LayoutParams blp = b.getLayoutParams();
                        contentRow.removeAllViews();
                        contentRow.addView(b, blp);
                        contentRow.addView(a, alp);
                    }
                } catch (Throwable tOrd) {
                    // 不崩
                }
                strip.setVisibility(View.VISIBLE);
                strip.setVertical(false);
                strip.setShowPlus(true);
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
                    // 9 页时 "+" 上移一行 (PageStrip relocate), 预算多留一层高;
                    // v25: 分页栏高按实测 (measure) 计入, 不再低估致末行名牌
                    // 被面板下缘遮挡
                    int stripTotal;
                    try {
                        strip.measure(View.MeasureSpec.makeMeasureSpec(
                                        getResources().getDisplayMetrics().widthPixels,
                                        View.MeasureSpec.EXACTLY),
                                View.MeasureSpec.makeMeasureSpec(0,
                                        View.MeasureSpec.UNSPECIFIED));
                        stripTotal = Math.max(stripBlockH(),
                                strip.getMeasuredHeight())
                                + (Prefs.pageCount() >= 9 ? dp(26) : 0);
                    } catch (Throwable t2) {
                        stripTotal = stripBlockH()
                                + (Prefs.pageCount() >= 9 ? dp(26) : 0);
                    }
                    int need = AppGridView.contentHeight(ctx, rows)
                            + stripTotal + dp(40);
                    int cap = rootAvail - dp(24);
                    if (w > rootAvail) {
                        // v45: 横屏底部面板厚度 = 25% 屏宽 (与竖屏底栏同占长边 25%)
                        h = Math.max(dp(120), Math.round(w * 0.25f));
                    } else {
                        h = Math.max(dp(150), Math.min(need, cap));
                    }
                } catch (Throwable t) {
                    h = bottomHeight();
                }
                lp.height = h;
            } else if (floating) {
                // v21: 窄条几何只用于悬浮态 (半露胶囊贴边) —— 折叠态
                // (点面板外先收成窄条) 已从 APK 移除, 侧栏非悬浮恒展开列表
                lp.width = sideRailW();
                lp.height = sideLength();
                lp.gravity = (pos == 1 ? Gravity.LEFT : Gravity.RIGHT)
                        | Gravity.CENTER_VERTICAL;
                setPadding(dp(4), dp(4), dp(4), dp(4));
                contentRow.setOrientation(LinearLayout.VERTICAL);
                contentRow.setPadding(dp(3), dp(4), dp(3), dp(4));
                strip.setVisibility(View.VISIBLE);
                strip.setVertical(true);
                strip.setShowPlus(false);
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
                boolean land = w > rootAvail;
                // v45: 横屏侧栏按 25% 屏宽 (与竖屏底栏同比例, 不再 74% 满宽)
                int baseW = land
                        ? Math.max(dp(120), Math.round(w * 0.25f))
                        : Math.round(w * 0.74f);
                if (!land && Prefs.labelPos() != 0) {
                    int needW = railW0 + dp(13) + Math.round(gridCols()
                            * (dpf(24) + iconPx0 + dpf(2)));
                    lp.width = Math.min(Math.round(w * 0.94f),
                            Math.max(baseW, needW));
                } else {
                    lp.width = baseW;
                }
                lp.gravity = (pos == 1 ? Gravity.LEFT : Gravity.RIGHT)
                        | (sinkForSheet ? Gravity.BOTTOM            // v38: 设定面板展开时沉底
                        : Gravity.CENTER_VERTICAL);
                // v25: 侧栏内边距收紧 (分页栏/列表间距更紧凑)
                setPadding(dp(3), dp(3), dp(3), dp(3));
                contentRow.setOrientation(LinearLayout.HORIZONTAL);
                contentRow.setPadding(dp(3), dp(4), dp(5), dp(6));
                strip.setVisibility(View.VISIBLE);
                strip.setVertical(true);
                strip.setShowPlus(!plusSuppressed);
                strip.setCollapsed(false);
                // v25: 侧栏分页栏更窄 (30..52dp, 间距更紧凑)
                int railW = dp(30 + Math.round(22 * pageRatio() / 100f));
                strip.setLayoutParams(new LinearLayout.LayoutParams(
                        railW, ViewGroup.LayoutParams.MATCH_PARENT));
                grid.setVisibility(View.VISIBLE);
                // v29: 侧栏格宽下发 (名称居左/右时图标按格宽自适应缩放,
                // 行内容水平拉伸填满面板)
                try {
                    grid.setSideCellW(Math.max(dp(40),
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
                int viewRows = gridRows();
                LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(0,
                        AppGridView.contentHeight(ctx, viewRows) + dp(4), 1f);
                glp.gravity = Gravity.CENTER_VERTICAL;
                if (pos == 2) {
                    glp.leftMargin = 0;
                    glp.rightMargin = dp(5);
                } else {
                    glp.leftMargin = dp(5);
                    glp.rightMargin = 0;
                }
                grid.setLayoutParams(glp);
                // 居左/居右 = 水平镜像: 居左分页栏贴屏幕左缘, 居右贴右缘
                // (v24 修: 此前从居右切回居左时子序未还原, 分页栏留在了中列)
                try {
                    if (contentRow.getChildCount() == 2) {
                        View first = contentRow.getChildAt(0);
                        View second = contentRow.getChildAt(1);
                        View wantFirst = pos == 2 ? grid : strip;
                        if (first != wantFirst) {
                            // 参数按视图本体取, 交换顺序不串参数
                            ViewGroup.LayoutParams gridLp =
                                    first == grid ? first.getLayoutParams()
                                            : second.getLayoutParams();
                            ViewGroup.LayoutParams stripLp =
                                    first == strip ? first.getLayoutParams()
                                            : second.getLayoutParams();
                            contentRow.removeAllViews();
                            contentRow.addView(wantFirst,
                                    wantFirst == grid ? gridLp : stripLp);
                            contentRow.addView(wantFirst == grid ? strip : grid,
                                    wantFirst == grid ? stripLp : gridLp);
                        }
                    }
                } catch (Throwable tm) {
                    // 不崩
                }
                // ---- 高度 (v26): 页签纵排所需 + 网格视口 (设定 行数) 取大者
                // —— 行数调节直接改变侧栏展开面板高度 (行调节恒生效);
                // 视口外页项仍由网格内建滚动到达 ----
                int h;
                try {
                    // v44: 编辑态 (设定面板开) 页签行上方 = 扳手 + 笔 两行,
                    // 旧式只预算一行 —— 9 页时末签溢出面板下缘被裁掉
                    // ("行列属 页 调到 9 分页栏不显示 页9" 的另一半根因)
                    int railRows = editMode ? dp(62) : dp(32);
                    int railNeed = railRows + Math.max(1, Prefs.pageCount())
                            * dp(33);
                    int gridNeed = AppGridView.contentHeight(ctx, viewRows)
                            + dp(16);
                    h = Math.max(railNeed, gridNeed) + dp(14);
                    h = Math.max(dp(150), Math.min(h, rootAvail - dp(24)));
                } catch (Throwable t) {
                    h = Math.min(sideLength(), rootAvail - dp(24));
                }
                lp.height = h;
                try {
                    strip.setRailBudget(h - dp(24));
                } catch (Throwable t2) {
                    strip.setRailBudget(h - dp(32));
                }
            }
            setLayoutParams(lp);
            // 悬浮态 (v16 回退 v14 效果): 半条胶囊平移出屏一半, 窗口不变,
            // 面板外触摸由宿主透明窗口处理 (不再缩窗/改 flags)
            try {
                if (floating && homePos != 0 && !sideExpanded) {
                    float half = sideRailW() / 2f;
                    setTranslationX(homePos == 1 ? -half : half);
                } else {
                    setTranslationX(0f);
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

    /** 面板高度贴合内容 (底部模式; v25 复用: 只补视口行的裁切亏空,
     *  不随溢出行拉伸 —— 溢出行靠网格内建滚动到达) */
    private void growToFit() {
        try {
            if (homePos != 0 || Prefs.engineMode() == 1) {
                return;
            }
            // 只补“视口行数对应的应得高度”与当前网格实高的差
            int rows = Math.max(1, Prefs.matrixRows());
            int want = AppGridView.contentHeight(ctx, rows);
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
