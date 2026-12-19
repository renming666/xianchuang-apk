package com.xianchuang;

import android.app.Activity;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

/**
 * 舷窗宿主 (v8):
 * - 全屏弹层 Activity (状态栏隐藏, 沉浸弹层观感); 点外部/返回关闭;
 *   助手应用 (ASSIST) 入口 (主屏幕应用已取消);
 * - 首次启动自动弹出 "显示在其他应用顶层" 授权页;
 * - 主页面板 (高度 = 根布局可用高 1/4, 宿主量定后下发; 无高度爬升过渡) +
 *   设定面板 (底部模式全宽; 侧栏模式拉窄置于窄条旁, 两侧留等宽间隙);
 * - + 号面板 (应用/快捷方式/网页) 浮层; 编辑态随设定面板开关;
 * - 输入框聚焦 / 软键盘弹出期间 隐藏主页面板 (设定面板扩展至全高, +面板上移);
 * - 快捷设置磁贴 (XcTileService): 系统快捷设置栏可添加 "舷窗" (点按弹出面板);
 *   注: 反射拉起系统快捷设置在部分 ROM 会令系统界面崩溃, 已移除;
 *   v133: 面板获焦点时反射 collapsePanels 收拢展开的通知栏 (横屏生效)。
 */
public class PanelActivity extends Activity {

    private static final int REQ_FONT = 42;
    private static final int REQ_FONT_FG = 43;
    private static final int REQ_IMAGE = 44;
    /** 系统 "应用程序快捷方式" 创建选择器 (添加意图快捷方式) */
    private static final int REQ_CREATE_SHORTCUT = 45;
    private static final int REQ_STORAGE = 46;
    private static final int REQ_BACKUP = 48;
    private static final int REQ_RESTORE = 49;
    /** 本地图片作前景 (v25; SAF 选图 -> 描摹矢量) */
    private static final int REQ_FG_IMAGE = 50;
    /** 导入旧启动器备份 (v28, SAF) */
    private static final int REQ_LEGACY = 51;
    /** 待设前景的项键 (REQ_FG_IMAGE 回执用) */
    private String pendingFgKey;
    private static final String EXTRA_INTENT = "android.intent.extra.shortcut.INTENT";
    private static final String EXTRA_NAME = "android.intent.extra.shortcut.NAME";
    private static final String EXTRA_ICON = "android.intent.extra.shortcut.ICON";
    private static final String EXTRA_ICON_RES = "android.intent.extra.shortcut.ICON_RESOURCE";

    private FrameLayout root;
    /** v89: 旋转包装层 (面板/动作层/悬浮 + 的共同父层; 刚体旋转载体) */
    private FrameLayout rotWrap;
    private View scrim;
    private FrameLayout overlayLayer;
    private PanelRoot panel;
    private SettingsSheet sheet;
    /** v45: 轮盘沉底布局监听已挂 (避免每次开设定面板重复挂) */
    private boolean wheelSinkHook;
    private AddPanel addPanel;
    private String pendingFontPkg;
    /** 文本前景已填文本 (v29: 导入新字体后仍保留用户填写的文本) */
    private String pendingFontText;
    private int imeBottom;
    private boolean focusTyping;
    private boolean panelHidden;
    /** 自设底图选图归属页 (v31: -1 = 全局; 页 = 页覆写) */
    private int pendingPickScope = -1;

    /** 设定面板是否开启 */
    public boolean settingsOpen() {
        return sheet != null && sheet.isOpen();
    }

    /** 主页面板提到最上层 (展开快捷方式列表覆盖设定面板; 弹层保持原有层序) */
    public void panelOnTop() {
        try {
            // 海拔制层序: 展开列表时面板临时高于设定面板 (10dp), 关闭设定面板时还原
            panel.setElevation(dp(16));
            panel.bringToFront();
            if (overlayLayer.getVisibility() == View.VISIBLE) {
                overlayLayer.setElevation(dp(18));
                overlayLayer.bringToFront();
            }
            if (addPanel != null) {
                addPanel.bringToFront();
            }
        } catch (Throwable t) {
            // 不崩
        }
    }

    // v52: 设定面板保持最上层 + 高度贴面板顶缘 (方位切换/引擎往返后
    // 不再被面板盖住、不再裁掉方位选项、不再缩水)

    /** 撤销 panelOnTop 的临时抬升 (面板 16dp > 设定面板 10dp) 并把设定
     *  面板带回最前 —— 设定面板开着时它恒在最上层 (方位属切换/滑杆
     *  调节后同样归位) */
    private void keepSheetOnTop() {
        try {
            panel.setElevation(dp(6));
        } catch (Throwable t) {
            // 不崩
        }
        try {
            sheet.bringToFront();
        } catch (Throwable t2) {
            // 不崩
        }
    }

    /** v60: 当前是否横屏 —— 竖屏侧栏回 v38/v52 (面板沉底 + 设定面板
     *  满宽上层); 横屏侧栏保留 v59 贴边纵长窗, 两套行为按朝向各取其好 */
    private boolean inLandscape() {
        try {
            return getResources().getConfiguration().orientation
                    == Configuration.ORIENTATION_LANDSCAPE;
        } catch (Throwable t) {
            return false;
        }
    }

    /** v89: 全屏横屏判定 (弹层桌面/自由窗口不参与刚体旋转) */
    private boolean fullLandscape() {
        try {
            if (!inLandscape()) {
                return false;
            }
            android.util.DisplayMetrics dm = getResources()
                    .getDisplayMetrics();
            return root.getWidth() >= dm.widthPixels - dp(12)
                    && root.getHeight() >= dm.heightPixels - dp(12);
        } catch (Throwable t) {
            return false;
        }
    }

    /** v60: 设定面板打开时的面板沉底开关 —— 轮盘引擎恒沉底 (v40);
     *  竖屏侧栏沉底 (v38/v52 联动恢复); 横屏侧栏不沉底 (v59 贴边纵长窗)
     *  v97: 横屏侧栏改 让位到右缘 (v86 语义) —— 侧栏开关不再分朝向
     *  v102: 横屏开设定面板一律让位到右缘 (与存储方位无关) —— 旧式按
     *  存储方位判定, 横屏 主页=居下 时恒 false, 主面板停在旋转停靠边
     *  (逆时针贴右/顺时针贴左), 顺时针时与贴左的设定面板叠压 (反馈
     *  "横屏居左/右打开设定面板, 主页面板应该移至右侧, 设定面板展开
     *  铺满左侧屏幕"); 现横屏恒沉位, 竖屏语义不变 (底部模式不沉底) */
    private boolean sheetSinkMode() {
        return Prefs.engineMode() == 1 || Prefs.homePos() != 0
                || inLandscape();
    }

    /** v60: 面板重排 (底部↔侧栏/方位切换) 后, 等 dock 布局落定 再按新
     *  面板宽重贴设定面板 —— 切换瞬间 panel.getWidth() 还是切换前旧宽
     *  (底部 = 满宽), applySheetWidth 当场取旧值会把 横屏纵长窗 钳到
     *  220dp 下限 = "切换侧栏模式后设定面板排版挤压"; post 落在遍历
     *  屏障之后, 拿到的恒是本帧布局完成的新宽 (布局参数宽 dock 同帧
     *  已写, 与 applySheetWidth 的 lp 优先同口径, 双保险)。 */
    private void relayoutSheetAfterDock() {
        if (sheet == null || !sheet.isOpen()) {
            return;
        }
        root.post(new Runnable() {
            @Override
            public void run() {
                try {
                    if (sheet == null || !sheet.isOpen()
                            || Prefs.engineMode() == 1) {
                        return;
                    }
                    applySheetWidth();
                    keepSheetOnTop();
                    resizeSheetForPanelTop();
                } catch (Throwable t) {
                    // 不崩
                }
            }
        });
    }

    /** 布局完成后按主面板实际顶缘重算设定面板高度: dock() 的 setLayout
     *  请求在本帧尾才落, 当场取 panel.getTop() 拿到的是重排前的旧值 ——
     *  引擎往返后旧顶=全屏顶(0), 兜底塌成 1/4 屏 = "切回面板引擎后面板
     *  收缩"; 方位切换则高度滞后一拍 (居右时方位选项被裁, 切回居下后
     *  卡在旧高不恢复)。post 排在遍历屏障之后, 拿到的恒是本帧布局完成
     *  的新顶缘。 */
    private void resizeSheetForPanelTop() {
        root.post(new Runnable() {
            @Override
            public void run() {
                try {
                    if (sheet == null || !sheet.isOpen()
                            || Prefs.engineMode() == 1) {
                        return;
                    }
                    int top = root.getPaddingTop();
                    int avail;
                    if (panelHidden) {
                        avail = root.getHeight() - top - dp(8);
                    } else if (inLandscape()) {
                        // v59: 横屏侧栏 = 设定面板贴应用列表侧边, 纵向铺满
                        // (不再按面板顶缘收缩 —— 面板与设定面板并排)
                        // v99: 按生效方位判定 (互换回归 v85, 竖屏底栏
                        // 横屏呈侧栏时同样并排)
                        // v102: 横屏一律左右分栏 (与存储方位无关) ——
                        // 主面板让位到右缘, 设定面板铺满左侧全高
                        // v118: 回退 v114 口径 (撤 v117 横竖屏同语沉底;
                        // 反馈 "横屏居左/右面板应该回退到v114版本")
                        // v119: 分流 —— 横条形态 = 上下叠置, 高度收在
                        // 横条对侧; 存储居下 (全高列) 保持铺满
                        // v120: 分流保留, 语义更新 —— 存储居左/右 (横条
                        // 形态) 横条沉底 (dock 同步), 设定面板满宽自顶
                        // 收到横条上缘 (与竖屏底栏同构); 存储居下 (全高
                        // 列贴原侧) 保持铺满 (纵长窗贴列对侧)
                        // v122: 横屏两形态统一 —— 居左/右列 原地不动 +
                        // 设定面板对侧纵长窗 (v114 左右分栏, 撤沉底+满
                        // 宽顶拼接), 可用高恒铺满 (与 landBottom 同式)
                        // v123: 恢复 v119 分流 —— 存储居左/右 (横条形态)
                        // 可用高 = 根高 - 顶距 - 横条占高 - 缝隙 (上下叠
                        // 置, stripSheetAvail); 存储居下铺满
                        // v124: 曾改 主面板沉竖屏底缘全高列 (landBottom 同式)
                        // v125: 横屏统一铺满 —— 主面板 = 居左/右排版横条
                        // 沿边沉向竖屏底缘端 (撤列改排), 设定面板贴竖屏
                        // 顶侧纵长窗, 纵向铺满
                        avail = root.getHeight() - top - dp(8);
                    } else if (Prefs.homePos() != 0) {
                        // v60: 竖屏侧栏回 v38/v52 —— 沉底面板之上 (面板
                        // sink=BOTTOM → 顶缘 = 沉底位); 与底部同口径
                        int pt = panelTopEstimate();
                        if (pt <= dp(1)) {
                            pt = Math.max(dp(180), root.getHeight() / 4);
                        }
                        avail = Math.max(dp(180), pt - top - dp(8));
                    } else {
                        // v53: 顶缘从布局参数推算 (页色等纯换色变更不再收缩)
                        int pt = panelTopEstimate();
                        if (pt <= dp(1)) {
                            pt = Math.max(dp(180), root.getHeight() / 4);
                        }
                        avail = Math.max(dp(180), pt - top - dp(8));
                    }
                    sheet.resize(Math.max(dp(160),
                            Math.min(avail, root.getHeight() - top)));
                } catch (Throwable t) {
                    // 不崩
                }
            }
        });
    }

    /** v119: 横屏横条形态 设定面板上下叠置可用高 = 根高 - 顶距 -
     *  横条占高 - 缝隙 (横条贴顶/贴底同式: 贴顶时面板自 top 收到横条
     *  上缘, 贴底时面板底缘贴屏底、顶缘收到横条下缘)。
     *  v120: 横条开设定面板恒沉底 (存储方位侧 + 底缘, dock 同步),
     *  设定面板满宽自顶拼接, 本式即 面板底缘收到横条上缘 - 12dp。 */
    private int stripSheetAvail(int top) {
        int rh = root.getHeight();
        return Math.max(dp(180),
                rh - top - stripHeightEstimate() - dp(12));
    }

    /** v119: 主面板横条占高估算 (布局参数宽高 dock 同帧已写, 恒新于
     *  实测; 量不出回落实测, 再回落 屏高 22%) */
    private int stripHeightEstimate() {
        try {
            ViewGroup.LayoutParams vlp = panel.getLayoutParams();
            if (vlp instanceof FrameLayout.LayoutParams) {
                int h = ((FrameLayout.LayoutParams) vlp).height;
                if (h > 0) {
                    return h;
                }
            }
        } catch (Throwable t) {
            // 不崩
        }
        int h = panel.getHeight();
        if (h > 0) {
            return h;
        }
        return Math.round(getResources().getDisplayMetrics()
                .heightPixels * 0.22f);
    }

    /**
     * v53: 主页面板期望顶缘 (从布局参数推算, 不依赖本帧布局是否完成)。
     * dock() 的 setLayout 请求要到帧尾才落, 期间 getTop() 恒是重排前的
     * 旧值 —— 改页色等纯换色变更触发的重算曾把过期顶缘当新值, 设定面板
     * 高度被错误收缩 (落到 1/4 屏兜底)。期望顶缘由 lp.gravity/height 决定:
     * BOTTOM = 高-h; CENTER_VERTICAL = (高-h)/2; 其余 = 0。lp 恒比布局新,
     * (dock 每次先写 lp 再等布局), 因此该值恒是当前意图的顶缘。
     */
    private int panelTopEstimate() {
        try {
            ViewGroup.LayoutParams vlp = panel.getLayoutParams();
            if (vlp instanceof FrameLayout.LayoutParams) {
                FrameLayout.LayoutParams flp = (FrameLayout.LayoutParams) vlp;
                int rh = root.getHeight();
                int ph = flp.height;
                if (ph >= 0 && rh > 0) {
                    int g = flp.gravity;
                    if ((g & Gravity.BOTTOM) != 0) {
                        return rh - ph;
                    }
                    if ((g & Gravity.CENTER_VERTICAL) != 0) {
                        return Math.max(0, (rh - ph) / 2);
                    }
                    return 0;
                }
            }
        } catch (Throwable t) {
            // 不崩
        }
        return panel.getTop();
    }

    /** 主页面板顶缘 y (根坐标系; 弹层避让用) */
    public int panelTopPx() {
        try {
            if (panel.getVisibility() == View.VISIBLE && panel.getHeight() > 0) {
                return panel.getTop();
            }
            return root.getHeight() - root.getPaddingTop();
        } catch (Throwable t) {
            return Integer.MAX_VALUE;
        }
    }

    /** 编辑态拖动幽灵 (主页面板拖动排序/跨页的跟随图标) */
    public ImageView beginDragGhost(android.graphics.drawable.Drawable d, int sizePx) {
        ImageView iv = new ImageView(this);
        iv.setImageDrawable(d);
        // v40: 幽灵海拔高于 面板(6dp)/设定面板(10dp)/添加窗口 —— 拖拽本体
        // 恒可见 (旧版海拔 0 被半透明面板盖住只剩淡影 = "应用本体消失")
        iv.setElevation(dp(26));
        iv.setAlpha(1f);
        root.addView(iv, new FrameLayout.LayoutParams(sizePx, sizePx,
                Gravity.TOP | Gravity.LEFT));
        return iv;
    }

    /** v44: 拖项悬停分页栏的局部放大镜 (拖动瞄点旁的圆形凸透镜,
     *  内显被悬停页签的放大内容 = 页色胶囊 + 页名) */
    private FrameLayout dragLoupe;
    private TextView dragLoupeText;
    private int dragLoupeFor = -1;

    /**
     * v44 拖动放大镜: 应用拖到分页栏时, 拖动瞄点上方显示一枝放大镜 ——
     * 圆形玻璃 (页色渐变芯 + 描边) 内放足页名, 跟手指平移; 离开分页栏 /
     * 进入删除热区 / 松手即隐。
     */
    public void showDragLoupe(boolean show, float rawX, float rawY, int pageIdx) {
        try {
            if (show && pageIdx >= 0) {
                if (dragLoupe == null) {
                    dragLoupe = new FrameLayout(this);
                    dragLoupe.setElevation(dp(27));
                    dragLoupeText = Widgets.text(this, "", 15, 0xFFFFFFFF, true);
                    dragLoupeText.setGravity(Gravity.CENTER);
                    dragLoupeText.setTypeface(FontKit.current(this));
                    dragLoupeText.setSingleLine(true);
                    dragLoupe.addView(dragLoupeText, new FrameLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT));
                    root.addView(dragLoupe, new FrameLayout.LayoutParams(
                            dp(76), dp(76), Gravity.TOP | Gravity.LEFT));
                }
                // 芯色 = 悬停页页色, 名称随悬停页签切换 (局部放大镜内容)
                int core = 0xFF37474F;
                String nm = "";
                try {
                    if (panel != null && panel.stripRef() != null) {
                        core = panel.stripRef().pillColorAt(pageIdx);
                        nm = panel.stripRef().pillTextAt(pageIdx);
                    }
                } catch (Throwable t) {
                    core = 0xFF37474F;
                }
                android.graphics.drawable.GradientDrawable core2 =
                        new android.graphics.drawable.GradientDrawable();
                core2.setShape(android.graphics.drawable.GradientDrawable.OVAL);
                core2.setColor((0xE6 << 24) | (core & 0x00FFFFFF));
                core2.setStroke(dp(2), PageStrip.INDICATOR_BLUE);
                dragLoupe.setBackground(core2);
                if (dragLoupeText != null) {
                    dragLoupeText.setText(nm);
                }
                dragLoupeFor = pageIdx;
                dragLoupe.setVisibility(View.VISIBLE);
                dragLoupe.bringToFront();
                int[] rl = new int[2];
                root.getLocationOnScreen(rl);
                dragLoupe.setTranslationX(rawX - rl[0] - dp(38));
                dragLoupe.setTranslationY(rawY - rl[1] - dp(100));
            } else if (dragLoupe != null) {
                dragLoupe.setVisibility(View.GONE);
                dragLoupeFor = -1;
            }
        } catch (Throwable t) {
            // 不崩
        }
    }

    /** v40: 屏幕点是否落在设定面板内 (页签拖入删除热区; v50 起仅
     *  分页签拖入删除分页使用 —— 应用删除改走选项菜单) */
    public boolean pointInSheet(float rawX, float rawY) {
        try {
            if (sheet == null || !sheet.isOpen()) {
                return false;
            }
            int[] sl = new int[2];
            sheet.getLocationOnScreen(sl);
            return rawX >= sl[0] && rawX <= sl[0] + sheet.getWidth()
                    && rawY >= sl[1] && rawY <= sl[1] + sheet.getHeight();
        } catch (Throwable t) {
            return false;
        }
    }

    /** v40: 拖动划入设定面板的删除提示 (跟随手指的小红签;
     *  v50 起仅分页签删除使用) */
    public void showDragDelete(boolean show, float rawX, float rawY) {
        try {
            if (show) {
                if (dragDeleteHint == null) {
                    dragDeleteHint = Widgets.text(this, LangKit.t("删除"), 13,
                            0xFFFFFFFF, true);
                    dragDeleteHint.setGravity(Gravity.CENTER);
                    android.graphics.drawable.GradientDrawable g =
                            new android.graphics.drawable.GradientDrawable();
                    g.setColor(0xE6D64545);
                    g.setCornerRadius(dp(15));
                    dragDeleteHint.setBackground(g);
                    dragDeleteHint.setElevation(dp(28));
                    root.addView(dragDeleteHint, new FrameLayout.LayoutParams(
                            dp(64), dp(30), Gravity.TOP | Gravity.LEFT));
                }
                dragDeleteHint.setVisibility(View.VISIBLE);
                int[] rl = new int[2];
                root.getLocationOnScreen(rl);
                dragDeleteHint.setTranslationX(rawX - rl[0] - dp(32));
                dragDeleteHint.setTranslationY(rawY - rl[1] - dp(44));
                dragDeleteHint.bringToFront();
            } else if (dragDeleteHint != null) {
                dragDeleteHint.setVisibility(View.GONE);
            }
        } catch (Throwable t) {
            // 不崩
        }
    }

    private TextView dragDeleteHint;

    /** 拖动结束统一收镜 (endDrag 调) */
    public void hideDragLoupe() {
        showDragLoupe(false, 0, 0, -1);
    }

    /** v77 三轮: 主面板当前可用高 (供设定面板 行列属/引擎预览图 视口
     *  钳制, 与 dock() 同源) —— 旋转后设定面板按新朝向重开, 此值随
     *  rootH 落定自动切换, 横屏短边口径与主屏列表所见一致 */
    public int panelRootAvailPx() {
        try {
            return panel != null ? panel.rootAvailPx() : 0;
        } catch (Throwable t) {
            return 0;
        }
    }

    /** v40: "笔" 符号入口 —— 修改当前页名称/页色 (弹窗与设定面板同源) */
    public void openPageEditDialogs(final int page) {
        try {
            String[] items = {LangKit.t("改名"), LangKit.t("页色")};
            android.app.AlertDialog pgDlg = new android.app.AlertDialog.Builder(this,
                    android.R.style.Theme_DeviceDefault_Dialog_NoActionBar)
                    .setTitle(Prefs.pageName(page))
                    // v75: setAdapter 自管行 (字色/字体恒定, 免 ROM 主题)
                    .setAdapter(Palette.dialogListAdapter(this, items),
                            new android.content.DialogInterface.OnClickListener() {
                        @Override
                        public void onClick(android.content.DialogInterface d, int w) {
                            if (sheet != null) {
                                if (w == 0) {
                                    sheet.showPageRename(page);
                                } else {
                                    sheet.showPageColor(page);
                                }
                            }
                        }
                    })
                    .setNegativeButton(LangKit.t("取消"), null)
                    .create();
            pgDlg.show();
            // v74: 弹窗严格按系统亮暗 + 全局字体
            Palette.applyDialogSurface(pgDlg);
        } catch (Throwable t) {
            Toast.makeText(this, LangKit.t("无法打开页编辑"), Toast.LENGTH_SHORT).show();
        }
    }

    public void endDragGhost(ImageView iv) {
        try {
            root.removeView(iv);
        } catch (Throwable t) {
            // 已移除
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Prefs.init(this);
        Prefs.migratePageNames();
        Prefs.migrateRandomPageColors();
        Sfx.init(this);
        // 首启预设手机应用 (旧版行为: 默认 2行x4列 8 枚常用应用)
        AppRepo.ensurePreset(this);
        // v45: 字体预设移除 奶酪 (旧索引 4) —— v43/v44 自设字体索引一次性 -1
        Prefs.migrateV45();
        // v41 一次性迁移: 旧版末页 "只多一行" 的溢出项 (侧栏/底部面板行数比
        // 设定多 1) 按容量守恒重排 —— 放不下自动新建一页承接
        if (!Prefs.rb("dg_cap_v41", false)) {
            Prefs.setFlag("dg_cap_v41");
            AppRepo.spillOverflow(this, 0);
        }
        // v59 一次性迁移: v45..v58 「获取前景」写入的 i:icon (整个图标
        // 原样作前景, 真机染墨后 = 一坨纯色) 全部清除 —— 获取前景已恢复
        // v41 矢量描摹, 清后由用户对需要的前景重新获取一次
        if (!Prefs.rb("dg_mig_v59_ifg", false)) {
            Prefs.setFlag("dg_mig_v59_ifg");
            try {
                java.util.ArrayList<String> kill =
                        new java.util.ArrayList<String>();
                for (java.util.Map.Entry<String, ?> e
                        : Prefs.allPrefs().entrySet()) {
                    String k = e.getKey();
                    if (k != null && k.startsWith("dg_fg_")
                            && !k.equals("dg_fg_ink")
                            && !k.equals("dg_fg_ratio")
                            && e.getValue() instanceof String
                            && ((String) e.getValue()).startsWith("i:")) {
                        kill.add(k);
                    }
                }
                for (String k : kill) {
                    Prefs.foreground(k.substring("dg_fg_".length()), null);
                }
            } catch (Throwable t) {
                // 不崩
            }
        }
        // 隐藏状态栏 (全屏), 导航栏透明
        getWindow().setFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN,
                WindowManager.LayoutParams.FLAG_FULLSCREEN);
        // v50: 窗口延伸进状态栏/挖孔区 —— 透明弹层桌面 (Popup Launcher 等)
        // 的通用做法: FLAG_LAYOUT_NO_LIMITS + 挖孔切边模式, 窗口不再被
        // 状态栏 inset 顶推, 打开面板时顶部不再残留黑带 (配合沉浸隐藏
        // 状态栏, 面板/设定面板可铺到屏幕物理上缘)
        try {
            getWindow().setFlags(
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS);
        } catch (Throwable tNL) {
            // 旧系统忽略
        }
        if (Build.VERSION.SDK_INT >= 28) {
            try {
                WindowManager.LayoutParams wlp = getWindow().getAttributes();
                wlp.layoutInDisplayCutoutMode = WindowManager.LayoutParams
                        .LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
                getWindow().setAttributes(wlp);
            } catch (Throwable tCO) {
                // 旧系统忽略
            }
        }
        // v102: 窗口框架不因系统栏出现而收缩/下移 (fit-insets 置零) ——
        // 横屏开小窗时 ROM 会显示状态栏 (小窗为非全屏窗口, 系统栏随焦点
        // 窗口重现), 旧式窗口框架随状态栏出现而整体下移 (面板顶缘被顶下
        // 一条状态栏高 = 观感 "状态栏被拉出"); 置零后窗口框架恒整屏,
        // 状态栏即使出现也只覆盖不推移
        if (Build.VERSION.SDK_INT >= 30) {
            try {
                WindowManager.LayoutParams wlp =
                        getWindow().getAttributes();
                wlp.setFitInsetsTypes(0);
                wlp.setFitInsetsSides(0);
                getWindow().setAttributes(wlp);
            } catch (Throwable tFI) {
                // 旧系统忽略
            }
        }
        getWindow().setStatusBarColor(Color.TRANSPARENT);
        getWindow().setNavigationBarColor(Color.TRANSPARENT);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        root = new FrameLayout(this);
        root.setBackgroundColor(Color.TRANSPARENT);
        setContentView(root);
        try {
            overridePendingTransition(0, 0);
        } catch (Throwable t) {
            // 旧系统忽略
        }
        hideSystemBars();
        // v76: 预测性返回 (targetSdk 36+ 默认启用) 下注册回调, 返回手势
        // 先经 handleBack (设定面板开 = 只关设定面板)
        registerBackCallback();

        // 面板外屏幕变暗蒙版 (透明窗口下系统 dim 无效, 根层自绘)
        // v55: 启动面板/轮盘时暗化屏幕背景 (底部/轮盘/侧栏展开都暗;
        // 侧栏悬浮态不暗 —— 悬浮时清零); 蒙版不拦截触摸 (面板外点击
        // 仍走根层点击收起/切悬浮)
        scrim = new View(this);
        scrim.setBackgroundColor(0x52000000);
        scrim.setClickable(false);
        scrim.setFocusable(false);
        scrim.setAlpha(0f);
        root.addView(scrim, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        scrim.animate().alpha(1f).setDuration(160).start();

        root.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            @Override
            public WindowInsets onApplyWindowInsets(View v, WindowInsets ins) {
                int bottom = ins.getSystemWindowInsetBottom();
                // v46: 全面屏显示 —— 不再按状态栏 inset 顶推内容, 面板/
                // 设定面板铺到屏幕物理边缘 (状态栏隐藏; 不留黑边)
                v.setPadding(0, 0, 0, 0);
                imeBottom = bottom;
                applyInputState();
                // v102: 小窗开启期间 (ffScope) 状态栏被 ROM 重新显示时,
                // 立即重申隐藏请求 (小窗启动会让系统栏随焦点窗口重现,
                // 面板顶缘被顶下 = 观感 "横屏开小窗下拉状态栏"; 重申后
                // 状态栏收回, 面板顶缘回原位)
                // v118: 仅竖屏重申 —— 横屏已取消隐藏状态栏设定 (反馈
                // "打开小窗会退出面板（应该取消横屏隐藏状态栏设定）"),
                // 不再与小窗争抢状态栏
                if (ffScope && !landNoStatusBarHide()
                        && Build.VERSION.SDK_INT >= 30) {
                    try {
                        if (ins.isVisible(WindowInsets.Type.statusBars())) {
                            android.view.WindowInsetsController ctl =
                                    getWindow().getInsetsController();
                            if (ctl != null) {
                                ctl.hide(WindowInsets.Type.statusBars());
                            }
                        }
                    } catch (Throwable tSB) {
                        // 不崩
                    }
                }
                return ins.consumeSystemWindowInsets();
            }
        });
        // 焦点进入输入框 = 输入中 (主页面板隐藏)
        root.getViewTreeObserver().addOnGlobalFocusChangeListener(
                new android.view.ViewTreeObserver.OnGlobalFocusChangeListener() {
                    @Override
                    public void onGlobalFocusChanged(View oldFocus, View newFocus) {
                        focusTyping = newFocus instanceof EditText && newFocus.getWindowToken()
                                == root.getWindowToken();
                        applyInputState();
                    }
                });

        root.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (addPanel != null) {
                    closeAddPanel();
                    return;
                }
                if (sheet != null && sheet.isOpen()) {
                    sheet.close();
                    return;
                }
                if (inLandscape()) {
                    // v98: 横屏取消所有悬浮状态胶囊 —— 点面板外一律收起
                    // (不再进入悬浮胶囊/贴边悬浮; v97 的 横屏任意方位出
                    // 悬浮球 / 胶囊随方位落位 均按反馈撤除)
                    finishQuietly();
                    return;
                }
                if (Prefs.homePos() != 0) {
                    // v21: 侧栏只有 展开 / 悬浮 两态 —— 点屏幕边缘立即进入
                    // 悬浮 (半露胶囊), 不再有 "先收成窄条" 的折叠态
                    // v96: 横屏同样走悬浮胶囊 (与竖屏同步) —— v95 曾在横屏
                    // 改走面板自身折叠窄条 (反馈 "出现的是分页栏折叠面板,
                    // 与竖屏不同步"), 现撤除该分支, 横竖屏同语
                    // (v98: 横屏分支已撤, 仅竖屏侧栏保留悬浮胶囊)
                    enterFloating();
                    return;
                }
                finishQuietly();
            }
        });
        // v55: 侧栏展开态同样暗化 (悬浮态由 enterFloating 清零)

        panel = new PanelRoot(this);
        // v89: 旋转包装层 —— 面板/动作层/悬浮 + 都挂这层; 竖屏 = 透传
        // (满宽满高, 与直接挂 root 等价), 全屏横屏 = 包装层按竖屏语义占位
        // 并整体转 ±90° 贴原物理边 (刚体), 层内坐标系恒为竖屏语义
        rotWrap = new FrameLayout(this);
        rotWrap.setClipChildren(false);
        rotWrap.setClipToPadding(false);
        root.addView(rotWrap, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        FrameLayout.LayoutParams plp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                Math.round(getResources().getDisplayMetrics().heightPixels * 0.25f),
                Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        rotWrap.addView(panel, plp);
        panel.applyOutline();
        // v109: 面板外缘动作层 (加号/扳手) 已随 分页栏 "+" 显示取消一并
        // 撤除 —— 两窗口入口 = 分页栏划动手势 (PageStrip 内实现)
        // v39: 旧版加入的网址/浏览器书签项若尚无网站描述, 后台补抓一轮
        // (每台机一次; 上限 24 项; 只补描述不动既有图标)
        AppRepo.ensureWebDescsAsync(this, new Runnable() {
            @Override
            public void run() {
                try {
                    panel.refreshModel();
                } catch (Throwable t) {
                    // 不崩
                }
            }
        });

        sheet = new SettingsSheet(this, new SettingsSheet.Host() {
            @Override
            public void onSheetClosed() {
                // 设定面板关闭: 面板海拔还原 (展开列表覆盖态解除)
                panel.setElevation(dp(6));
                panel.setEditMode(false);
                // v38: 面板从沉底态恢复居中 (侧栏模式)
                panel.setSinkForSheet(false);
                // 形状/风格改动后强制全量重绘图标 (避免缓存旧形状)
                try {
                    AppRepo.invalidate();
                    panel.refreshModel();
                } catch (Throwable t) {
                    // 不崩
                }
            }

            @Override
            public void onPanelModelChanged() {
                panel.refreshModel();
                // v52: 设定面板开着恒保持最上层 (撤销 panelOnTop 抬升),
                // 布局后按面板实际顶缘重算高度 (比例·分页 等滑杆也改面板高)
                // v63: 几何重贴 try-catch 兑底 (轮盘引擎下滑块松手重建链
                // 上任何几何异常都不再影响面板主体)
                if (sheet.isOpen()) {
                    try {
                        keepSheetOnTop();
                        resizeSheetForPanelTop();
                    } catch (Throwable tSg) {
                        // 不崩
                    }
                }
                // v27: 繁项页引擎预览实时跟随 (主屏与预览图 1:1 同步;
                // 内圈/外圈/分页 滑杆拖动时预览立即重绘, 不再等页签重建)
                try {
                    sheet.refreshEnginePreview();
                } catch (Throwable t) {
                    // 不崩
                }
            }

            @Override
            public void onPanelStructureChanged() {
                panel.requestRelayout();
                if (sheet.isOpen()) {
                    sheet.refresh();
                    // v52: 方位/结构变化时设定面板恒保持最上层 —— 撤销
                    // panelOnTop 的临时抬升并把设定面板带回最前
                    keepSheetOnTop();
                    // v48: 引擎切换时重算设定面板几何 —— 轮盘 = 上部 62%
                    // (下部留给满尺寸沉底轮盘); 面板 = 主面板顶缘之上
                    if (Prefs.engineMode() == 1) {
                        panel.setSinkForSheet(true);
                        // v92: 横竖屏同语 —— 高度贴内容 (横屏 = 沉底横条
                        // 贴底; 竖屏 = 沉底轮盘盘顶之上), 不再按窗口高拉满
                        sheet.resizeToContent(wheelSheetAvail());
                        applySheetWidth();
                    } else {
                        // v52: 侧栏方位的沉底联动恒保持 (旧版此处一律置
                        // false, 滑杆/方位一动侧栏就浮回中部, v51 的沉底
                        // 只在刚开设定面板那一下生效); 底部模式不读此位
                        // v60: 沉底 = 轮盘引擎 + 竖屏侧栏 (回 v38/v52);
                        // 横屏侧栏保留 v59 不沉底贴边纵长窗
                        panel.setSinkForSheet(sheetSinkMode());
                        // v52: 高度改布局完成后按面板实际顶缘重算 —— 旧版
                        // 当场取 getTop() 是重排前的旧值 (引擎往返后是全屏
                        // 旧顶, 落 1/4 屏兜底 = "切回面板引擎面板收缩";
                        // 方位切换则高度滞后一拍, 方位选项被裁/不恢复)
                        resizeSheetForPanelTop();
                        // v59: 侧栏模式重算设定面板贴边 (方位切换后贴新侧)
                        applySheetWidth();
                        // v60: 布局落定后按新面板宽重贴 —— 修 底部→侧栏
                        // 切换后设定面板挤压成窄条 (切换瞬间实测宽是旧值)
                        relayoutSheetAfterDock();
                    }
                }
            }

            @Override
            public void requestPickFont() {
                pickFont(REQ_FONT);
            }

            @Override
            public void requestPickFontFor(String pkg) {
                pendingFontPkg = pkg;
                pendingFontText = null;
                pickFont(REQ_FONT_FG);
            }

            @Override
            public void toast(String s) {
                Toast.makeText(PanelActivity.this, s, Toast.LENGTH_SHORT).show();
            }

            @Override
            public void requestStorage() {
                if (Build.VERSION.SDK_INT < 29) {
                    try {
                        requestPermissions(new String[]{
                                android.Manifest.permission.WRITE_EXTERNAL_STORAGE},
                                REQ_STORAGE);
                    } catch (Throwable t) {
                        // 不崩
                    }
                }
            }

            @Override
            public void requestBackup() {
                PanelActivity.this.requestBackupFile();
            }

            @Override
            public void requestRestore() {
                PanelActivity.this.requestRestoreFile();
            }

            @Override
            public void requestPickImageFor(int page) {
                // v31: 自设底图选图按作用域落盘 (-1 = 全局, 页 = 页覆写)
                pendingPickScope = page;
                requestPickImageFile();
            }

            @Override
            public void requestImportLegacy() {
                PanelActivity.this.requestPickLegacyBackup();
            }

            @Override
            public void requestAddShortcut() {
                PanelActivity.this.openAddPanel(Prefs.curTab());
            }
        });
        FrameLayout.LayoutParams slp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        sheet.setVisibility(View.GONE);
        sheet.setClickable(true);
        root.addView(sheet, slp);

        overlayLayer = new FrameLayout(this);
        // 海拔高于主页面板 (面板 6dp): 数字弹窗/选页弹层不再被面板盖住 (v12 主修)
        overlayLayer.setElevation(dp(14));
        overlayLayer.setVisibility(View.GONE);
        root.addView(overlayLayer, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));

        // 根布局量定后面板高度 = 可用高 1/4 (一次锁定, 无爬升过渡)
        root.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
            @Override
            public void onLayoutChange(View v, int l, int t, int r, int b,
                                       int ol, int ot, int or, int ob) {
                int h = b - t - v.getPaddingTop();
                if (h > 0) {
                    panel.setRootHeight(h);
                }
                // v89: 根宽同步 (弹层/自由窗口全屏判定用)
                int w = r - l;
                if (w > 0) {
                    panel.setRootWidth(w);
                }
                // v62: 小窗让位手势区 (根布局尺寸变化后重贴排除矩形)
                applyGestureScope();
            }
        });

        panel.post(new Runnable() {
            @Override
            public void run() {
                panel.setRootHeight(root.getHeight() - root.getPaddingTop());
                panel.refreshModel();
                panel.dock();
            }
        });

        // v128: 新用户首次启动 自动加载 说明属可视化视图 (反馈 "新用户
        // 首次启动apk时自动加载说明属可视化视图"); v129: 按反馈 "首次
        // 安装打开弹出的说明应该显示全部页（不只显示点击页）" —— 手势
        // 传 -1 = 六页全展示 (点击/长按/划动 各两页)。dg_demo_done
        // 一次性标记 (本机状态, 不进备份档); 演示窗关闭后再续 悬浮权限
        // 首启链, 两窗不叠
        final boolean firstRun = !Prefs.firstLaunchDone();
        if (firstRun) {
            Prefs.firstLaunchDone(true);
        }
        final boolean demoRun = !Prefs.demoAutoDone();
        if (demoRun) {
            Prefs.demoAutoDone(true);
        }
        if (demoRun) {
            root.post(new Runnable() {
                @Override
                public void run() {
                    try {
                        SettingsSheet.showHelpDemo(PanelActivity.this, -1,
                                firstRun ? new Runnable() {
                                    @Override
                                    public void run() {
                                        askOverlayPermission();
                                    }
                                } : null);
                    } catch (Throwable t) {
                        // 不崩; 演示失败时 首启权限链照走
                        if (firstRun) {
                            askOverlayPermission();
                        }
                    }
                }
            });
        } else if (firstRun) {
            root.post(new Runnable() {
                @Override
                public void run() {
                    askOverlayPermission();
                }
            });
        }
        // 从悬浮胶囊点开: 移除胶囊并直接展开应用栏
        FloatCapsule.remove();
        if (Prefs.floatReopen()) {
            Prefs.floatReopen(false);
            root.post(new Runnable() {
                @Override
                public void run() {
                    panel.expandSide();
                    // 悬浮胶囊 "+" 进入: 展开后直达添加窗口 (v17)
                    try {
                        if (getIntent() != null
                                && getIntent().getBooleanExtra("xc_add", false)) {
                            openAddPanel(Prefs.curTab());
                        }
                    } catch (Throwable t) {
                        // 不崩
                    }
                }
            });
        }
        // 文本选择菜单 "导入到舷窗" (ACTION_PROCESS_TEXT)
        handleProcessText(getIntent());
    }

    /** 悬浮窗口几何 (v16 回退): 不再缩窗/改 flags —— 显示回到 v14 效果;
     *  真穿透由悬浮胶囊窗口承担 (见 enterFloating) */
    public void applyFloatingWindow() {
        try {
            getWindow().setLayout(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT);
            WindowManager.LayoutParams a = getWindow().getAttributes();
            a.gravity = Gravity.CENTER;
            a.flags &= ~WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL;
            getWindow().setAttributes(a);
        } catch (Throwable t) {
            // 不崩
        }
    }

    /**
     * 进入悬浮 (v16): 有悬浮权限 = 面板收进独立悬浮胶囊窗口 (SYSTEM_ALERT_WINDOW,
     * FLAG_NOT_TOUCH_MODAL) —— 胶囊外触摸直达下层应用, 面板本体退出屏幕 (沉浸);
     * 点胶囊重新展开面板, 长按胶囊关闭悬浮。
     * 无悬浮权限 = 回退 v14 显示 (半胶囊平移贴边, 点外部保持悬浮)。
     */
    private void enterFloating() {
        // v98: 横屏取消所有悬浮状态胶囊 —— 横屏下不再收胶囊/贴边,
        // 一律直接收起面板 (反馈 "横屏状态下取消所有悬浮状态胶囊显示")
        if (inLandscape()) {
            finishQuietly();
            return;
        }
        boolean overlay = false;
        try {
            overlay = Settings.canDrawOverlays(this);
        } catch (Throwable t) {
            overlay = false;
        }
        if (overlay) {
            try {
                FloatCapsule.show(getApplicationContext(),
                        Prefs.homePos(), Prefs.curTab());
                // v19: 胶囊亮出的同一帧把面板本体藏起, finish 过渡期间
                // 不再在胶囊后露出第二圈胶囊 (两圈胶囊根治)
                panel.setVisibility(View.GONE);
                Prefs.floatReopen(true);
                finishQuietly();
                return;
            } catch (Throwable t) {
                // 覆盖窗失败回落贴边
            }
        }
        try {
            panel.setFloating(true);
            // v55: 侧栏悬浮态不暗化屏幕背景
            if (scrim != null) {
                scrim.animate().alpha(0f).setDuration(120).start();
            }
            Toast.makeText(this, LangKit.t("授予悬浮窗权限后, 面板可收成胶囊并让出屏幕"),
                    Toast.LENGTH_SHORT).show();
        } catch (Throwable t) {
            // 不崩
        }
    }

    /**
     * 悬浮胶囊窗口 (v20 重写): 独立 overlay 贴屏幕侧缘, 面板本体退出屏幕
     * (FLAG_NOT_TOUCH_MODAL, 胶囊外触摸直达下层应用)。
     * 折叠态 = 各分页胶囊只在侧栏出露一半 (贴屏侧平直, 屏内弧, 无大半圆
     * 背景容器); 点胶囊 = 打开与非悬浮展开完全一致的应用列表面板 (同一面板),
     * 展开到该页; 长按胶囊 = 关闭悬浮。不再有胶囊内展开态/应用列表/"+"。
     */
    /** v77 四轮: 悬浮胶囊羽化页签 —— 非选中 = 丝状羽束拼成的半胶囊,
     *  选中 = 原始全实心半胶囊 + 当前页白环。仅悬浮胶囊页签使用。
     *  v77 五轮: 实心 = 从屏幕边缘处向丝状渐变过渡 —— 实心部渐变终点
     *  浓度与丝根 (0xC8) 严格一致, 全链 屏缘0xFF -> 丝根0xC8 -> 丝中
     *  0x74 -> 丝尖0x2E 单调衰减无跳变, 实心部平滑汇入丝束。
     *  v77 六轮: 整枚胶囊全部由丝构成 (不再 "实心矩形 + 放射丝" 两段
     *  式 —— 真机观感 = 一列实心方块): 丝从屏幕边缘直边起, 丝根粗
     *  (相邻丝根重叠连片成贴屏实心边, 越靠近屏幕边缘线越粗), 向屏内
     *  渐细渐淡, 丝尖全部落在圆头外缘弧上 (180° 方位均匀覆盖拼成
     *  圆头); 同色只有透明度变化, 全丝共用一只轴向渐变。 */
    private static final class FeatherPillDrawable extends
            android.graphics.drawable.Drawable {
        private final int color;
        /** v97: 贴屏边 —— 0=左缘 / 1=右缘 / 2=底缘 (横排胶囊) */
        private final int edge;
        private final boolean sel;
        private final float den;
        private final android.graphics.Paint p =
                new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.RectF rf = new android.graphics.RectF();

        /** v97: edge 0=左贴屏 / 1=右贴屏 / 2=底贴屏 (替代原 left 布尔) */
        FeatherPillDrawable(int color, int edgeSide, boolean selected) {
            this.color = color | 0xFF000000;
            edge = edgeSide;
            sel = selected;
            den = android.content.res.Resources.getSystem()
                    .getDisplayMetrics().density;
        }

        private float dp(float v) {
            return v * den;
        }

        @Override
        public void draw(android.graphics.Canvas c) {
            android.graphics.Rect b = getBounds();
            if (b == null || b.width() <= 0 || b.height() <= 0) {
                return;
            }
            float w = b.width();
            float h = b.height();
            float rr = Math.min(w, h) * 0.5f;
            float[] radii = edge == 2
                    ? new float[]{rr, rr, rr, rr, 0, 0, 0, 0}
                    : edge == 0
                    ? new float[]{0, 0, rr, rr, rr, rr, 0, 0}
                    : new float[]{rr, rr, 0, 0, 0, 0, rr, rr};
            rf.set(0, 0, w, h);
            android.graphics.Path path = new android.graphics.Path();
            path.addRoundRect(rf, radii, android.graphics.Path.Direction.CW);
            int cl = color & 0x00FFFFFF;
            // v77 七轮: 选中的当前胶囊 = 原始实心半胶囊 (整枚填满, 不裂丝
            // 不渐变), 不要描边 (白环按反馈移除, 恢复之前实心半个胶囊效果)
            if (sel) {
                p.setShader(null);
                p.setStyle(android.graphics.Paint.Style.FILL);
                p.setColor(color);
                c.drawPath(path, p);
                return;
            }
            // v77 六轮: 整枚胶囊 = 一束丝 —— 丝从屏幕边缘直边起 (丝根
            // 最粗, 相邻丝根重叠连片成实心边, 越靠近屏幕边缘线越粗),
            // 向屏内延伸渐细渐淡, 丝尖全部落在圆头外缘弧上 (180° 方位
            // 均匀覆盖, 拼在一起凑成完整圆头); 同色, 只有透明度变化
            // (贴屏缘最浓 -> 弧侧渐隐); 不再四/五轮的 "实心矩形 +
            // 放射丝" 两段式 (真机观感 = 一列实心方块)
            if (edge == 2) {
                // v97: 底部落位 = 竖向镜像 —— 丝根沿底缘直边排布 (根粗
                // 相邻重叠成实心边), 向上延伸渐细渐淡, 丝尖全部落在顶缘
                // 圆头外缘弧上 (半圆 0..180° 方位均匀覆盖); 同色只有
                // 透明度变化, 全丝共用一只轴向渐变 (贴屏缘最浓 -> 弧侧渐隐)
                float capCy = rr;
                float cx = w * 0.5f;
                p.setShader(new android.graphics.LinearGradient(
                        0, h, 0, 0,
                        new int[]{cl | 0xFF000000, cl | 0x2E000000},
                        new float[]{0f, 1f},
                        android.graphics.Shader.TileMode.CLAMP));
                int nB = 41;                      // 无数条丝
                float gapB = w / (float) (nB - 1);
                float rootWB = gapB * 2.0f;
                for (int i = 0; i < nB; i++) {
                    float rootX = rootWB / 2f + (w - rootWB)
                            * i / (float) (nB - 1);
                    double angB = Math.toRadians(
                            180.0 * i / (double) (nB - 1));
                    float tipX = cx + (float) Math.cos(angB) * rr;
                    float tipY = capCy - (float) Math.sin(angB) * rr;
                    android.graphics.Path sp = new android.graphics.Path();
                    sp.moveTo(rootX - rootWB / 2f, h);
                    sp.lineTo(rootX + rootWB / 2f, h);
                    sp.lineTo(tipX, tipY);
                    sp.close();
                    c.drawPath(sp, p);
                }
                p.setShader(null);
                return;
            }
            float dir = edge == 0 ? 1f : -1f;     // 丝延伸方向 (屏内侧)
            float capCx = edge == 0 ? w - rr : rr; // 圆头圆心
            float cy = h * 0.5f;
            float edgeX = edge == 0 ? 0f : w;     // 屏缘直边 (丝根所在)
            p.setShader(null);
            p.setStyle(android.graphics.Paint.Style.FILL);
            // 全局轴向透明度渐变: 贴屏缘 0xFF (最浓) -> 弧最远点 0x2E
            // (渐隐) —— 越靠近屏幕边缘颜色越深, 全丝共用一只 shader
            float farX = capCx + dir * rr;
            p.setShader(new android.graphics.LinearGradient(
                    edgeX, 0, farX, 0,
                    new int[]{cl | 0xFF000000, cl | 0x2E000000},
                    new float[]{0f, 1f},
                    android.graphics.Shader.TileMode.CLAMP));
            int n = 41;                           // 无数条丝
            float gap = h / (float) (n - 1);      // 丝根间距
            float rootW = gap * 2.0f;             // 丝根宽 > 间距 => 相邻丝根
                                                  // 重叠连片成贴屏实心边
            for (int i = 0; i < n; i++) {
                float rootY = rootW / 2f + (h - rootW)
                        * i / (float) (n - 1);    // 丝根沿屏缘直边均匀排布
                double ang = Math.toRadians(
                        -90.0 + 180.0 * i / (double) (n - 1));
                float tipX = capCx + dir
                        * (float) Math.cos(ang) * rr;   // 丝尖全部落在
                float tipY = cy + (float) Math.sin(ang) * rr; // 圆头外缘弧上
                // 三角丝: 根部在屏缘直边上展开 rootW (最粗), 向屏内线性
                // 收窄, 尖端收成点落在弧上 (渐细渐淡)
                android.graphics.Path sp = new android.graphics.Path();
                sp.moveTo(edgeX, rootY - rootW / 2f);
                sp.lineTo(edgeX, rootY + rootW / 2f);
                sp.lineTo(tipX, tipY);
                sp.close();
                c.drawPath(sp, p);
            }
            p.setShader(null);
        }

        @Override
        public void setAlpha(int a) {
        }

        @Override
        public void setColorFilter(android.graphics.ColorFilter cf) {
        }

        @Override
        public int getOpacity() {
            return android.graphics.PixelFormat.TRANSLUCENT;
        }
    }

    static final class FloatCapsule extends FrameLayout {
        private static FloatCapsule active;
        private static WindowManager wm;

        /** v97: 胶囊随 homePos 落位 —— 0=底部 (横排页签) / 1=左 / 2=右 */
        final int side;
        int page;
        final LinearLayout pillCol;

        FloatCapsule(android.content.Context c, int sideIdx, int pageIdx) {
            super(c);
            side = sideIdx;
            page = pageIdx;
            pillCol = new LinearLayout(c);
            pillCol.setOrientation(side == 0 ? LinearLayout.HORIZONTAL
                    : LinearLayout.VERTICAL);
            pillCol.setGravity(side == 0 ? Gravity.CENTER_HORIZONTAL
                    : Gravity.CENTER_VERTICAL);
            addView(pillCol, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    side == 0 ? Gravity.CENTER_HORIZONTAL
                            : Gravity.CENTER_VERTICAL));
            setClickable(true);
            setLongClickable(true);
            setOnLongClickListener(new OnLongClickListener() {
                @Override
                public boolean onLongClick(View v) {
                    // 长按胶囊 = 关闭悬浮
                    remove();
                    return true;
                }
            });
            setOnClickListener(new OnClickListener() {
                @Override
                public void onClick(View v) {
                    // 空白处点按: 保持悬浮 (只留胶囊, 无展开态)
                }
            });
        }

        @Override
        protected void onConfigurationChanged(
                android.content.res.Configuration newConfig) {
            super.onConfigurationChanged(newConfig);
            // v98: 旋转到横屏 = 已挂胶囊一并取消 (反馈 "横屏状态下取消
            // 所有悬浮状态胶囊显示"); 胶囊窗口比 Activity 活得久,
            // 由胶囊视图自身监听配置变化收尾
            try {
                if (newConfig != null && newConfig.orientation
                        == android.content.res.Configuration
                        .ORIENTATION_LANDSCAPE) {
                    post(new Runnable() {
                        @Override
                        public void run() {
                            remove();
                        }
                    });
                }
            } catch (Throwable t) {
                // 不崩
            }
        }

        private int dp(float v) {
            return Math.round(v * getResources().getDisplayMetrics().density);
        }

        /** 折叠高 = 全部页签竖排 (上限 62% 屏高) */
        private int collapsedH() {
            int n = Math.max(1, Prefs.pageCount());
            return Math.min(n * dp(34) + dp(10),
                    Math.round(getResources().getDisplayMetrics().heightPixels
                            * 0.62f));
        }

        /** v97: 底部落位折叠宽 = 全部页签横排 (上限 62% 屏宽) */
        private int collapsedW() {
            int n = Math.max(1, Prefs.pageCount());
            return Math.min(n * dp(34) + dp(10),
                    Math.round(getResources().getDisplayMetrics().widthPixels
                            * 0.62f));
        }

        /** 半露胶囊宽 (窗口宽 = 胶囊出露的一半) */
        private int railW() {
            return dp(30);
        }

        /** 页签签 (v20 半露胶囊: 贴屏侧平直, 屏内侧全弧; 页色底, 当前页白环) */
        private View dockPill(final int i) {
            TextView t = new TextView(getContext());
            t.setText("");
            t.setContentDescription(Prefs.pageName(i));
            // v77: 羽化页签 (贴屏缘实色 -> 圆头侧渐淡 + 羽纹); 当前页白环
            // v97: 底部落位 = 横排签 (贴底缘平直); 居左/右沿用原朝向
            t.setBackground(new FeatherPillDrawable(
                    Prefs.pageColor(getContext(), i),
                    side == 0 ? 2 : (side == 1 ? 0 : 1), i == page));
            LinearLayout.LayoutParams lp = side == 0
                    ? new LinearLayout.LayoutParams(dp(26),
                    ViewGroup.LayoutParams.MATCH_PARENT)
                    : new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(26));
            if (side == 0) {
                lp.leftMargin = dp(4);
                lp.rightMargin = dp(4);
            } else {
                lp.topMargin = dp(4);
                lp.bottomMargin = dp(4);
            }
            t.setOnClickListener(new OnClickListener() {
                @Override
                public void onClick(View v) {
                    // 点胶囊 = 打开与非悬浮展开一致的应用列表面板 (展开到该页)
                    openPanelAt(i);
                }
            });
            return t;
        }

        private void rebuildPills() {
            pillCol.removeAllViews();
            int n = Prefs.pageCount();
            for (int i = 0; i < n; i++) {
                pillCol.addView(dockPill(i));
            }
            invalidate();
        }

        /** 打开面板 (同一面板, 与非悬浮展开一致), 展开到点中的页 */
        private void openPanelAt(int i) {
            android.content.Context app = getContext().getApplicationContext();
            remove();
            try {
                Prefs.curTab(i);
                Prefs.floatReopen(true);
                Intent it = new Intent(app, PanelActivity.class);
                it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                app.startActivity(it);
            } catch (Throwable t) {
                // 不崩
            }
        }

        /** 悬浮窗口 LayoutParams (v77 七轮抽出: 自愈重挂复用同一几何;
         *  v97: 随 homePos 落位 —— 居下=底缘横排 / 居左=左缘 / 居右=右缘) */
        private static WindowManager.LayoutParams floatLp(FloatCapsule v) {
            WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                    v.side == 0 ? v.collapsedW() : v.railW(),
                    v.side == 0 ? v.railW() : v.collapsedH(),
                    Build.VERSION.SDK_INT >= 26
                            ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                            : WindowManager.LayoutParams.TYPE_PHONE,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                            | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                            | WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH,
                    android.graphics.PixelFormat.TRANSLUCENT);
            lp.gravity = v.side == 0
                    ? Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL
                    : (v.side == 1 ? Gravity.LEFT : Gravity.RIGHT)
                    | Gravity.CENTER_VERTICAL;
            lp.x = 0;
            lp.y = 0;
            return lp;
        }

        /** 显示悬浮胶囊 (半露折叠态; 先移除旧实例) */
        static void show(android.content.Context app, int sideIdx,
                         int pageIdx) {
            // v98: 横屏取消所有悬浮状态胶囊 —— 横屏下不再挂胶囊 (旧实例
            // 若在, 一并移除); 竖屏行为不变
            try {
                if (app.getResources().getConfiguration().orientation
                        == android.content.res.Configuration
                        .ORIENTATION_LANDSCAPE) {
                    remove();
                    return;
                }
            } catch (Throwable t0) {
                // 不崩
            }
            remove();
            try {
                wm = (WindowManager) app.getSystemService(
                        android.content.Context.WINDOW_SERVICE);
                final FloatCapsule v = new FloatCapsule(app, sideIdx, pageIdx);
                v.rebuildPills();
                wm.addView(v, floatLp(v));
                active = v;
                // v77 七轮: 悬浮恒定 —— 部分_rom 全屏应用 (沉浸/游戏模式)
                // 会静默移除 overlay 窗口 (打开全屏应用悬浮就没了);
                // 胶囊非主动脱离窗口时延迟重挂, 用户主动关闭时不重挂
                v.addOnAttachStateChangeListener(
                        new View.OnAttachStateChangeListener() {
                    @Override
                    public void onViewAttachedToWindow(View vw) {
                    }

                    @Override
                    public void onViewDetachedFromWindow(View vw) {
                        if (active != vw || wm == null) {
                            return;                 // 主动移除, 不重挂
                        }
                        vw.postDelayed(new Runnable() {
                            @Override
                            public void run() {
                                if (active != v || wm == null
                                        || v.getParent() != null) {
                                    return;
                                }
                                try {
                                    wm.addView(v, floatLp(v));
                                } catch (Throwable t) {
                                    // 重挂失败保持沉默
                                }
                            }
                        }, 400);
                    }
                });
            } catch (Throwable t) {
                active = null;
            }
        }

        /** 移除悬浮胶囊 (面板重新打开/关闭悬浮时) */
        static void remove() {
            try {
                if (active != null && wm != null) {
                    wm.removeView(active);
                }
            } catch (Throwable t) {
                // 已移除
            }
            active = null;
        }

        /** 胶囊是否亮着 (v19 面板/胶囊互斥用) */
        static boolean showing() {
            return active != null;
        }
    }
    /** v118: 横屏判定 (取消横屏隐藏状态栏设定的统一口径; 异常回落竖屏) */
    private boolean landNoStatusBarHide() {
        try {
            return getResources().getConfiguration().orientation
                    == Configuration.ORIENTATION_LANDSCAPE;
        } catch (Throwable t) {
            return false;
        }
    }

    /** 隐藏状态栏 (全屏沉浸, 状态栏不再显示), 导航栏保持透明.
     *  v118: 按反馈 "打开小窗会退出面板（应该取消横屏隐藏状态栏设定）"
     *  —— 横屏不再隐藏状态栏 (SYSTEM_UI_FLAG_FULLSCREEN 旗标不置、
     *  FLAG_FULLSCREEN 窗口级请求清除, insets hide 只含导航栏): 沉浸
     *  重申链与小窗 (freeform 非全屏窗口) 不再互相争抢状态栏, ROM
     *  不再因沉浸冲突顶出面板; 竖屏沉浸不变 */
    private void hideSystemBars() {
        boolean land = landNoStatusBarHide();
        try {
            int flags = View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                    | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                    | (land ? 0 : View.SYSTEM_UI_FLAG_FULLSCREEN)
                    | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                    | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                    | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY;
            root.setSystemUiVisibility(flags);
            getWindow().getDecorView().setSystemUiVisibility(flags);
        } catch (Throwable t) {
            // 旧系统忽略
        }
        // v118: FLAG_FULLSCREEN 窗口级请求同按朝向 —— 横屏清除 (状态栏
        // 不再隐藏), 竖屏补回 (onCreate 恒置, 此处按当前朝向校正)
        try {
            if (land) {
                getWindow().clearFlags(
                        WindowManager.LayoutParams.FLAG_FULLSCREEN);
            } else {
                getWindow().addFlags(
                        WindowManager.LayoutParams.FLAG_FULLSCREEN);
            }
        } catch (Throwable tF) {
            // 旧系统忽略
        }
        // API 30+: WindowInsetsController 真沉浸 (竖屏 状态栏/导航栏全隐,
        // 手势临时显示); v118 横屏只隐导航栏, 状态栏不再请求隐藏
        if (Build.VERSION.SDK_INT >= 30) {
            try {
                getWindow().setDecorFitsSystemWindows(false);
                android.view.WindowInsetsController ctl =
                        getWindow().getInsetsController();
                if (ctl != null) {
                    ctl.hide(land
                            ? android.view.WindowInsets.Type.navigationBars()
                            : (android.view.WindowInsets.Type.statusBars()
                            | android.view.WindowInsets.Type.navigationBars()));
                    ctl.setSystemBarsBehavior(
                            android.view.WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
                }
            } catch (Throwable t) {
                // 旧 ROM 忽略
            }
        }
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) {
            hideSystemBars();
            // v133: 面板获得焦点时收拢展开的通知栏 (反馈 "展开/收拢状态栏
            // 权限对横屏不起效") —— 竖屏沉浸重申 (hideSystemBars 隐状态栏)
            // 顺带收拢通知栏; 横屏 v118 起不再隐状态栏, 磁贴/助手拉起面板
            // 后 ROM 也不随 startActivityAndCollapse 自动收拢, 展开的通知
            // 栏悬在面板上不落 (反馈视频 08:48 横屏面板上快捷设置悬停);
            // 现按 EXPAND_STATUS_BAR 权限反射 StatusBarManager.collapsePanels
            // 统一收拢 (只收拢展开的通知栏面板, 不请求隐藏状态栏本身, 与
            // v118 横屏不隐状态栏口径不冲突; 通知栏未展开时为空操作)
            collapseShadeIfOpen();
        }
    }

    /**
     * v133: 收拢展开的通知栏/快捷设置面板 (EXPAND_STATUS_BAR, 普通权限).
     * 反射 StatusBarManager.collapsePanels —— 只把正展开的通知栏面板收起,
     * 与 v118 "横屏不隐藏状态栏" 口径无关 (不请求隐藏状态栏, 不与小窗
     * 争抢系统栏); 通知栏未展开时系统侧为空操作, 不影响正常使用。
     * 反射失败 (ROM 禁反射/无此服务) 静默跳过, 恒不崩 —— 与已撤除的
     * "反射拉起系统快捷设置" (expandSettingsPanel, 令部分 ROM 系统界面
     * 崩溃) 不同: 收拢仅把已展开面板收起, 无界面重建路径。
     */
    private void collapseShadeIfOpen() {
        try {
            Object sb = getSystemService("statusbar");
            if (sb == null) {
                return;
            }
            java.lang.reflect.Method m = sb.getClass()
                    .getMethod("collapsePanels");
            m.invoke(sb);
        } catch (Throwable t) {
            // ROM 禁反射 / 服务缺失: 跳过 (维持旧观感, 不崩)
        }
    }

    /**
     * 输入状态: 输入框聚焦 (活动窗口内) 且软键盘真实可见 => 主页面板隐藏,
     * 设定面板扩到全高; 否则恢复主页面板与设定面板几何。
     * v31: 输入态收紧为 活动窗口焦点 + 真实键盘 —— 选项弹窗 (独立窗口)
     * 引起的键盘/insets 不再把设定面板撑成全屏; 侧栏模式不再恒全高,
     * 非输入态恒按主面板顶缘定高 (设定面板不再展开覆盖侧栏面板)。
     */
    private void applyInputState() {
        int rootH = root.getHeight();
        int top = root.getPaddingTop();
        // 键盘已让窗口缩小 (adjustResize 生效) 时不再重复扣除键盘高度
        boolean resized = rootH < getResources().getDisplayMetrics().heightPixels
                - dp(60);
        int ime = resized ? 0 : imeBottom;
        // v31: 输入态须同时满足 焦点在本窗口输入框 + 键盘真实可见
        // (焦点在弹窗独立窗口 = 非输入态; 残留 IME insets = 非输入态)
        boolean typing = focusTyping && (resized || imeBottom > dp(60));
        if (typing != panelHidden) {
            panelHidden = typing;
            panel.setVisibility(typing ? View.GONE : View.VISIBLE);
            if (!typing) {
                panel.requestRelayout();
            }
        }
        // 变暗蒙版: 输入中面板隐藏 -> 变暗减淡; 面板可见 -> 恢复全暗
        if (scrim != null) {
            scrim.animate().alpha(typing ? 0.15f : 1f).setDuration(220).start();
        }
        // 设定面板高度: 输入中 = 键盘之上全高; 平时 = 主面板之上 (双引擎同式);
        // 面板顶缘不可用时回落 1/4 高估算 (v16 防御保留)
        if (sheet != null && sheet.isOpen()) {
            int avail;
            if (Prefs.engineMode() == 1) {
                // v90: 横竖屏同语 = 盘顶口径 (v89 分栏口径撤除)
                avail = wheelSheetAvail();
            } else if (typing) {
                avail = rootH - top - ime - dp(8);
            } else if (inLandscape()) {
                // v89: 全屏横屏底部模式 = 对侧纵长窗纵向铺满
                // v99: 生效方位 (横屏侧栏互换出 底部排版 同口径)
                // v102: 横屏一律左右分栏 (与存储方位无关) —— 设定面板
                // 铺满左侧全高, 主面板让位到右缘
                avail = rootH - top - dp(8);
            } else {
                // v53: 顶缘从布局参数推算 (弹窗键盘 insets 抖动不再误缩)
                int panelTop = panelTopEstimate();
                if (panelTop <= dp(1)) {
                    panelTop = Math.max(dp(180), rootH / 4);
                }
                avail = panelTop - top - dp(8);
            }
            sheet.resizeToContent(Prefs.engineMode() == 1
                    ? wheelSheetAvail()
                    : Math.max(dp(160), Math.min(avail, rootH - top)));
            // v31: 非输入态恢复后, 侧栏面板重新布局完成前顶缘可能未就位 ——
            // 布局后按实际顶缘再校正一次 (设定面板恒停在侧栏面板上方)
            if (!typing) {
                root.post(new Runnable() {
                    @Override
                    public void run() {
                        try {
                            if (sheet != null && sheet.isOpen()
                                    && !panelHidden) {
                                int t2 = root.getPaddingTop();
                                if (Prefs.engineMode() == 1) {
                                    // v49: 轮盘设定面板恒到盘顶 (同 openSettings)
                                    // v76: 高度贴内容 (上限 = 盘顶)
                                    // v90: 横竖屏同语 (v89 分栏口径撤除)
                                    sheet.resizeToContent(wheelSheetAvail());
                                } else {
                                    // v53: 顶缘从布局参数推算
                                    // v89: 全屏横屏底部模式 = 刚体面板贴侧边
                                    // 全高, 设定面板对侧纵长窗不按顶缘收缩
                                    // v102: 横屏一律左右分栏 (与存储方位
                                    // 无关) —— 设定面板铺满左侧全高
                                    if (inLandscape()) {
                                        sheet.resize(root.getHeight()
                                                - t2 - dp(8));
                                        return;
                                    }
                                    int pt = panelTopEstimate();
                                    if (pt <= dp(1)) {
                                        pt = Math.max(dp(180),
                                                root.getHeight() / 4);
                                    }
                                    sheet.resize(Math.max(dp(160),
                                            Math.min(pt - t2 - dp(8),
                                                    root.getHeight() - t2)));
                                }
                            }
                        } catch (Throwable t) {
                            // 不崩
                        }
                    }
                });
            }
        }
        // + 面板: 整体抬到键盘之上
        if (addPanel != null) {
            addPanel.setImeInset(ime);
        }
    }

    /** 首启: 自动弹出 "显示在其他应用顶层" 授权页 */
    private void askOverlayPermission() {
        try {
            if (Settings.canDrawOverlays(this)) {
                return;
            }
        } catch (Throwable t) {
            // 低于 6.0 恒可绘
        }
        try {
            Intent i = new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:" + getPackageName()));
            startActivity(i);
        } catch (Throwable t) {
            try {
                startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION));
            } catch (Throwable t2) {
                // 无此页面: 忽略
            }
        }
    }

    private void pickFont(int req) {
        try {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("*/*");
            i.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{
                    "font/*", "application/octet-stream", "application/x-font-ttf"});
            startActivityForResult(i, req);
        } catch (Throwable t) {
            // 无文件选择器
        }
    }

    /** 备份: SAF 选择保存位置 (含图标 base64) */
    public void requestBackupFile() {
        try {
            Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("application/json");
            i.putExtra(Intent.EXTRA_TITLE, "xuanchuangbackup.json");
            startActivityForResult(i, REQ_BACKUP);
        } catch (Throwable t) {
            Toast.makeText(this, LangKit.t("无法打开文件选择器"), Toast.LENGTH_SHORT).show();
        }
    }

    /** 恢复: SAF 选择备份文件 (含图标) */
    public void requestRestoreFile() {
        try {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("application/json");
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivityForResult(i, REQ_RESTORE);
        } catch (Throwable t) {
            Toast.makeText(this, LangKit.t("无法打开文件选择器"), Toast.LENGTH_SHORT).show();
        }
    }

    /** 纯色自设底图: 从系统文件选择图片 (SAF, v22) */
    public void requestPickImageFile() {
        try {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("image/*");
            startActivityForResult(i, REQ_IMAGE);
        } catch (Throwable t) {
            Toast.makeText(this, LangKit.t("无法打开文件选择器"), Toast.LENGTH_SHORT).show();
        }
    }

    /** 导入旧启动器备份 (v28): SAF 选档 (任意类型, gzip XML 档) */
    public void requestPickLegacyBackup() {
        try {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("*/*");
            startActivityForResult(i, REQ_LEGACY);
        } catch (Throwable t) {
            Toast.makeText(this, LangKit.t("无法打开文件选择器"), Toast.LENGTH_SHORT).show();
        }
    }

    /** 本地图片作前景 (v25): SAF 选图 -> 描摹为矢量前景 (离线可用);
     *  v32: 加 svg mime 提示, 透明 png 与 svg 均可选可选 */
    public void requestPickForegroundImage(String fk) {
        pendingFgKey = fk == null ? "" : fk;
        try {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("image/*");
            i.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{
                    "image/png", "image/jpeg", "image/webp",
                    "image/svg+xml", "image/x-svg", "text/plain"});
            startActivityForResult(i, REQ_FG_IMAGE);
        } catch (Throwable t) {
            Toast.makeText(this, LangKit.t("无法打开文件选择器"), Toast.LENGTH_SHORT).show();
        }
    }

    /** 引擎轮盘黑块 1: 添加快捷方式到当前页 */
    public void requestAddShortcut() {
        openAddPanel(Prefs.curTab());
    }

    /** 无 scheme 文本是否像网址 (example.com / example.com/path) */
    private static boolean looksLikeUrl(String s) {
        if (s == null || s.length() < 4 || s.contains(" ") || s.contains("\n")) {
            return false;
        }
        int slash = s.indexOf('/');
        String host = slash >= 0 ? s.substring(0, slash) : s;
        return host.matches("[A-Za-z0-9.-]+\\.[A-Za-z]{2,}");
    }

    /** 文本选择菜单导入: 链接 -> 当前页网页项 */
    private void handleProcessText(Intent intent) {
        try {
            if (intent == null || !Intent.ACTION_PROCESS_TEXT.equals(intent.getAction())) {
                return;
            }
            CharSequence cs = intent.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT);
            if (cs == null) {
                return;
            }
            String s = cs.toString().trim();
            if (s.length() == 0) {
                return;
            }
            if (!s.startsWith("http://") && !s.startsWith("https://")) {
                if (s.startsWith("www.") || looksLikeUrl(s)) {
                    s = "https://" + s;
                } else {
                    // v81: 选中文本与 面板项/已装应用 的名称匹配时,
                    // 直接锁定并弹 全屏/小窗 打开方式 (应用/快捷方式
                    // /意图/网址项均可; 不中再按原提示)
                    if (openAppByName(s)) {
                        return;
                    }
                    Toast.makeText(this, LangKit.t("不是链接, 无法导入"), Toast.LENGTH_SHORT).show();
                    return;
                }
            }
            // v62: 精简网址 —— 剥追踪参数/尾斜杠后入库与抓取 (启动链同剥)
            s = AppRepo.stripTracking(s);
            // v135: 识别网站本体 —— 从站内导入的深链 (带路径/参数) 归一到
            // scheme://host 本体, 作为本体书签入库 (反馈 "识别不出本体,
            // 未添加为本体书签"); 同站不同深链恒去重到同一本体项
            s = AppRepo.siteOrigin(s);
            String name = AppRepo.defaultWebName(s);
            String key = "w:" + name.replace('|', '/') + "|" + s;
            // v135: 同站既有深链项归一为本体项 —— 旧版 (v134 及更早) 从站内
            // 导入的深链项与本体项键不同, 会在列表里留下 深链+本体 两项;
            // 现按 origin 匹配旧 w: 项并替换为本体键 (名称/描述随键迁移),
            // 同站恒只留一项本体书签
            int oldPage = -1;
            String oldKey = null;
            for (int p = 0; p < Prefs.pageCount(); p++) {
                List<AppRepo.Item> its = AppRepo.pageItems(this, p,
                        Prefs.matrixRows(), Prefs.matrixCols());
                if (its == null) {
                    continue;
                }
                for (AppRepo.Item it : its) {
                    if (it == null || it.key == null
                            || !it.key.startsWith("w:")) {
                        continue;
                    }
                    String wu = AppRepo.webUrlOf(it);
                    if (wu != null && s.equals(AppRepo.siteOrigin(wu))) {
                        oldPage = p;
                        oldKey = it.key;
                        break;
                    }
                }
                if (oldKey != null) {
                    break;
                }
            }
            if (oldKey != null && oldKey.equals(key)) {
                // 本体项已在任一页: 不重复添加 (addItem 只按目标页去重)
                Toast.makeText(this, LangKit.t("该网址已在列表中"),
                        Toast.LENGTH_SHORT).show();
                return;
            }
            if (oldKey != null
                    && AppRepo.replaceItemKey(this, oldPage, oldKey, key)) {
                AppRepo.invalidate();
                panel.refreshModel();
                Toast.makeText(this, LangKit.f("已导入到舷窗: {0}", name),
                        Toast.LENGTH_SHORT).show();
                AppRepo.fetchWebIdentityAsync(this, key, s, new Runnable() {
                    @Override
                    public void run() {
                        try {
                            panel.refreshModel();
                        } catch (Throwable t) {
                            // 不崩
                        }
                    }
                });
                return;
            }
            // v113: 页满自动顺延 (与添加窗口同规)
            int dst = AppRepo.autoFlowPage(this, Prefs.curTab(),
                    Prefs.matrixRows(), Prefs.matrixCols());
            boolean ok = AppRepo.addItem(this, dst, key,
                    Prefs.matrixRows(), Prefs.matrixCols());
            if (!ok) {
                Toast.makeText(this, LangKit.t("该网址已在列表中"),
                        Toast.LENGTH_SHORT).show();
                return;
            }
            AppRepo.invalidate();
            panel.refreshModel();
            if (dst != Prefs.curTab()) {
                Toast.makeText(this, LangKit.f("{0} 已满，已加入 {1}",
                        Prefs.pageName(Prefs.curTab()),
                        Prefs.pageName(dst)) + " · "
                        + LangKit.f("已导入到舷窗: {0}", name),
                        Toast.LENGTH_LONG).show();
            } else {
                Toast.makeText(this, LangKit.f("已导入到舷窗: {0}", name),
                        Toast.LENGTH_SHORT).show();
            }
            // v39: 后台抓取该网站 描述 (meta description, 无则 <title>)
            // + 图标 (页面 icon link -> /favicon.ico -> 谷歌 s2 镜像),
            // 描述显示在名称下; 落盘后自动刷新
            final PanelActivity act = this;
            AppRepo.fetchWebIdentityAsync(this, key, s, new Runnable() {
                @Override
                public void run() {
                    try {
                        act.panel.refreshModel();
                        Toast.makeText(act, LangKit.t("已识别网站描述"),
                                Toast.LENGTH_SHORT).show();
                    } catch (Throwable t) {
                        // 不崩
                    }
                }
            });
        } catch (Throwable t) {
            Toast.makeText(this, LangKit.t("导入失败"), Toast.LENGTH_SHORT).show();
        }
    }

    // ---------- v81: 文本选择菜单 应用名锁定 ----------

    /**
     * v81: 选中文本与 面板项/已装应用 名称匹配时, 直接锁定并弹
     * 全屏/小窗 打开方式。
     * 匹配池 = 面板显式项 (应用/快捷方式/意图/网址) + 全部已装应用;
     * 精确同名优先, 其次包含匹配; 单候选直弹打开方式, 多候选先选。
     * 命中返回 true (已处理), 未命中返回 false (继续走网址/提示链)。
     */
    private boolean openAppByName(String text) {
        try {
            String q = text == null ? "" : text.trim();
            if (q.length() == 0) {
                return false;
            }
            ArrayList<AppRepo.Item> pool = new ArrayList<AppRepo.Item>();
            java.util.HashSet<String> seen = new java.util.HashSet<String>();
            // 路一: 面板各页显式项 (用户 "应用列表" 内的 应用/快捷方式)
            try {
                int pc = Prefs.pageCount();
                for (int p = 0; p < pc; p++) {
                    List<AppRepo.Item> its = AppRepo.pageItems(this, p,
                            Prefs.matrixRows(), Prefs.matrixCols());
                    if (its == null) {
                        continue;
                    }
                    for (AppRepo.Item it : its) {
                        if (it == null) {
                            continue;
                        }
                        String lb = AppRepo.liveLabelOf(it);
                        if (lb == null || lb.length() == 0) {
                            continue;
                        }
                        if (seen.add(it.key + "\u0001" + lb)) {
                            pool.add(it);
                        }
                    }
                }
            } catch (Throwable t1) {
                // 面板枚举失败仍可用 已装应用 匹配
            }
            // 路二: 全部已装应用 (面板未加入的也能被名字锁定)
            try {
                List<AppRepo.App> apps = AppRepo.apps(this);
                if (apps != null) {
                    for (AppRepo.App a : apps) {
                        if (a == null || a.pkg == null || a.label == null
                                || a.label.length() == 0) {
                            continue;
                        }
                        String k = "a:" + a.pkg;
                        if (seen.add(k + "\u0001" + a.label)) {
                            pool.add(new AppRepo.Item(AppRepo.KIND_APP,
                                    k, a.pkg, null, a.label, null,
                                    a.launch, a));
                        }
                    }
                }
            } catch (Throwable t2) {
                // 不崩
            }
            if (pool.isEmpty()) {
                return false;
            }
            // 匹配: 精确同名优先 (忽略大小写); 否则包含匹配 (双向)
            String ql = q.toLowerCase(java.util.Locale.ROOT);
            ArrayList<AppRepo.Item> exact = new ArrayList<AppRepo.Item>();
            ArrayList<AppRepo.Item> fuzzy = new ArrayList<AppRepo.Item>();
            for (AppRepo.Item it : pool) {
                String lb = AppRepo.liveLabelOf(it);
                if (lb == null || lb.length() == 0) {
                    continue;
                }
                if (lb.equalsIgnoreCase(q)) {
                    exact.add(it);
                    continue;
                }
                String l = lb.toLowerCase(java.util.Locale.ROOT);
                if (l.contains(ql)
                        || (ql.contains(l) && l.length() >= 2)) {
                    fuzzy.add(it);
                }
            }
            ArrayList<AppRepo.Item> picks =
                    exact.size() > 0 ? exact : fuzzy;
            if (picks.isEmpty()) {
                return false;
            }
            if (picks.size() == 1) {
                showOpenWayDialog(picks.get(0), false);
            } else {
                showPickThenOpen(picks);
            }
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    /** v81: 多候选列表 (图标+名) —— 选中后弹 全屏/小窗 打开方式;
     *  v130: v129 双载 (标签检索复用) 随标签机制一并撤除, 合回单载 */
    private void showPickThenOpen(final ArrayList<AppRepo.Item> picks) {
        String title = LangKit.t("在舷窗中找到多个同名项");
        try {
            final ArrayList<AppRepo.Item> show = new ArrayList<AppRepo.Item>();
            final ArrayList<String> names = new ArrayList<String>();
            for (AppRepo.Item it : picks) {
                String lb = AppRepo.liveLabelOf(it);
                if (lb == null || lb.length() == 0) {
                    lb = it.pkg != null ? it.pkg : it.key;
                }
                show.add(it);
                names.add(lb);
            }
            LinearLayout titleRow = new LinearLayout(this);
            titleRow.setOrientation(LinearLayout.HORIZONTAL);
            titleRow.setGravity(Gravity.CENTER_VERTICAL);
            titleRow.setPadding(dp(16), dp(10), dp(16), dp(4));
            TextView tv0 = new TextView(this);
            tv0.setText(title);
            tv0.setTextSize(16);
            tv0.setSingleLine(true);
            tv0.setEllipsize(android.text.TextUtils.TruncateAt.END);
            titleRow.addView(tv0, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
            android.app.AlertDialog dlg = new android.app.AlertDialog.Builder(
                    this, android.R.style.Theme_DeviceDefault_Dialog_NoActionBar)
                    .setCustomTitle(titleRow)
                    .setAdapter(Palette.dialogListAdapter(this,
                            names.toArray(new String[0])),
                            new android.content.DialogInterface.OnClickListener() {
                                @Override
                                public void onClick(android.content.DialogInterface d,
                                                    int w) {
                                    try {
                                        d.dismiss();
                                    } catch (Throwable tD) {
                                        // 不崩
                                    }
                                    if (w >= 0 && w < show.size()) {
                                        showOpenWayDialog(show.get(w), true);
                                    }
                                }
                            })
                    .setNegativeButton(LangKit.t("取消"), null)
                    .create();
            dlg.show();
            boolean dark = false;
            try {
                dark = Palette.isDialogDark(dlg);
            } catch (Throwable tDk) {
                dark = false;
            }
            tv0.setTextColor(dark ? 0xFFF2F5F9 : 0xFF16191D);
            tv0.setTypeface(FontKit.current(this),
                    android.graphics.Typeface.BOLD);
        } catch (Throwable t) {
            // 不崩
        }
    }

    /**
     * v81: 打开方式窗口 (锁定项) —— 标题 = 图标+名称, 行 =
     * 全屏打开 / 小窗打开; 小窗走 Freeform 链 (与长按同链),
     * 全失败兜底全屏。
     */
    private void showOpenWayDialog(final AppRepo.Item it,
                                   final boolean fromPick) {
        try {
            String lb = AppRepo.liveLabelOf(it);
            if (lb == null || lb.length() == 0) {
                lb = it.pkg != null ? it.pkg : it.key;
            }
            Drawable ic = null;
            try {
                ic = AppRepo.iconFor(this, it, Prefs.iconStyle());
            } catch (Throwable tIc) {
                ic = null;
            }
            LinearLayout titleRow = new LinearLayout(this);
            titleRow.setOrientation(LinearLayout.HORIZONTAL);
            titleRow.setGravity(Gravity.CENTER_VERTICAL);
            titleRow.setPadding(dp(16), dp(10), dp(16), dp(10));
            ImageView iv = new ImageView(this);
            iv.setImageDrawable(ic);
            int isz = dp(40);
            titleRow.addView(iv, new LinearLayout.LayoutParams(isz, isz));
            TextView tv = new TextView(this);
            tv.setText(lb);
            tv.setTextSize(17);
            tv.setSingleLine(true);
            tv.setEllipsize(android.text.TextUtils.TruncateAt.END);
            tv.setIncludeFontPadding(false);
            LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            tlp.leftMargin = dp(12);
            tv.setLayoutParams(tlp);
            titleRow.addView(tv);
            TextView sub = new TextView(this);
            sub.setText(LangKit.t("选择打开方式"));
            sub.setTextSize(12);
            LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            slp.leftMargin = dp(8);
            sub.setLayoutParams(slp);
            titleRow.addView(sub);
            String[] ops = {LangKit.t("全屏打开"), LangKit.t("小窗打开")};
            final android.app.AlertDialog dlg = new android.app.AlertDialog.Builder(
                    this, android.R.style.Theme_DeviceDefault_Dialog_NoActionBar)
                    .setCustomTitle(titleRow)
                    .setAdapter(Palette.dialogListAdapter(this, ops),
                            new android.content.DialogInterface.OnClickListener() {
                                @Override
                                public void onClick(android.content.DialogInterface d,
                                                    int w) {
                                    try {
                                        d.dismiss();
                                    } catch (Throwable tD) {
                                        // 不崩
                                    }
                                    launchItemMode(it, w == 1);
                                }
                            })
                    .setNegativeButton(LangKit.t("取消"), null)
                    .create();
            dlg.show();
            boolean dark = false;
            try {
                dark = Palette.isDialogDark(dlg);
            } catch (Throwable tDk) {
                dark = false;
            }
            tv.setTextColor(dark ? 0xFFF2F5F9 : 0xFF16191D);
            tv.setTypeface(FontKit.current(this),
                    android.graphics.Typeface.BOLD);
            sub.setTextColor(dark ? 0x99F2F5F9 : 0x8A16191D);
            sub.setTypeface(FontKit.current(this));
        } catch (Throwable t) {
            Toast.makeText(this, LangKit.t("打开失败"), Toast.LENGTH_SHORT).show();
        }
    }

    /**
     * v81: 统一打开方式 (与 PanelRoot.onLaunch 同链):
     * 全屏 = launchItem; 小窗 = Freeform 链 (网页/意图项同样支持,
     * 应用按包名), 全失败兜底全屏。
     */
    private void launchItemMode(AppRepo.Item it, boolean freeform) {
        try {
            if (it == null) {
                return;
            }
            if (!freeform) {
                AppRepo.launchItem(this, it);
                return;
            }
            boolean ok = false;
            if (it.kind == AppRepo.KIND_WEB) {
                try {
                    Intent wi = new Intent(Intent.ACTION_VIEW,
                            Uri.parse(AppRepo.webLaunchUrlOf(it)));
                    wi.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    ok = Freeform.openIntent(this, wi);
                } catch (Throwable tW) {
                    ok = false;
                }
            } else if (it.kind == AppRepo.KIND_INTENT
                    && it.launch != null) {
                try {
                    Intent ii = new Intent(it.launch);
                    ii.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    ok = Freeform.openIntent(this, ii);
                } catch (Throwable tI) {
                    ok = false;
                }
            } else {
                ok = Freeform.open(this, it.pkg);
            }
            if (!ok) {
                // v130: 兜底全屏启动 = 面板让位 (finish, 标准口径)
                AppRepo.launchItem(this, it);
                finishQuietly();
            } else {
                // v130: 小窗落定 → 面板退到后台而不销毁 (反馈 "不要模仿
                // search evo, 全屏应用不应被 重载/缩放")
                hideBehind();
            }
        } catch (Throwable t) {
            // 不崩
        }
    }

    /** 文本前景 自定义字体 (SAF) */
    public void requestPickFontFor(String pkg) {
        requestPickFontFor(pkg, null);
    }

    /** 文本前景字体导入 (v29: 带上已填文本, 导入后不丢) */
    public void requestPickFontFor(String pkg, String text) {
        pendingFontPkg = pkg;
        pendingFontText = text;
        pickFont(REQ_FONT_FG);
    }

    private int dp(float v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    /**
     * 设定面板开启几何 (v13): 顶 = 屏顶; 底部模式 = 全宽; 侧栏模式 = 贴窄条旁
     * 变窄 (不遮挡分页栏, 与图示红框一致); 侧栏展开列表先收拢 (与收起时同一排版);
     * 进入编辑态。
     */
    private void openSettings() {
        int top = root.getPaddingTop();
        // v19 互斥: 面板窗口内不存悬浮胶囊 (双圈胶囊根治)
        FloatCapsule.remove();
        if (Prefs.homePos() != 0) {
            // 侧栏: 保持应用栏展开不折叠
            panel.setFloating(false);
            applyFloatingWindow();
            panel.expandSide();
            // v60: 竖屏侧栏恢复 v38/v52 沉底联动 (开设定面板 → 面板沉底,
            // 设定面板满宽显示在上层; 撤销 v59 贴边纵长窗在竖屏的应用 ——
            // 竖屏下纵长窗宽被旧面板宽钳小 = 排版挤压, 且面板不再沉底);
            // 横屏侧栏保留 v59 贴边纵长窗 (面板保持侧边居中, 不沉底)
            // v118: 回退 v114 口径 —— 横屏开设定面板 = 主面板让位右缘 +
            // 设定面板贴左纵长窗 (不再横竖屏同语沉底)
            panel.setSinkForSheet(sheetSinkMode());
            // v21: 设定面板开启时 "+" 不再从分页栏上层移到应用列表
            // (分页栏 "+" 原位保留, 不显示悬浮 "+")
        }
        // 面板海拔复位: 展开列表时 panelOnTop 会临时抬到 16dp, 若不还原
        // 会压在设定面板 (10dp) 上, 表现为页签盖在设定面板之上
        try {
            panel.setElevation(dp(6));
        } catch (Throwable t) {
            // 不崩
        }
        int avail;
        if (Prefs.engineMode() == 1) {
            // v93: 按反馈回到 v86 排版 —— 横屏 = 设定面板贴轮盘窄列
            // 左侧纵向铺满 (不沉底不展开); 竖屏 = 展开到 沉底轮盘盘顶
            if (fullLandscape()) {
                avail = root.getHeight() - top - dp(8);
            } else {
                avail = wheelSheetAvail();
            }
        } else if (panelHidden) {
            avail = root.getHeight() - top - dp(8);
        } else if (inLandscape()) {
            // v59: 横屏侧栏 —— 设定面板贴应用列表侧边, 纵向铺满可用高
            // (与侧边居中的应用栏并排, 不再只占列表上方)
            // v102: 横屏一律左右分栏 (与存储方位无关) —— 主面板让位到
            // 右缘, 设定面板铺满左侧全高 (旧式 主页=居下 时按面板顶缘
            // 收缩, 与右缘主面板上下错位)
            // v118: 回退 v114 口径 (撤 v117 横竖屏同语沉底)
            // v119: 分流 —— 存储居左/右 (横条形态) = 上下叠置, 可用高
            // 收到横条对侧 (横条贴顶 = 面板自顶收到横条上方, 横条贴底
            // = 面板自底收到横条下方); 存储居下 (全高列) 保持铺满
            // v120: 分流保留, 语义更新 —— 存储居左/右 = 横条沉底 (存储
            // 方位侧 + 底缘), 设定面板满宽自顶收到横条上缘 (跟底栏同
            // 构); 存储居下 = 全高列贴原侧, 面板铺满 (纵长窗贴列对侧)
            // v122: 横屏两形态统一 —— 居左/右列 原地不动 + 设定面板对
            // 侧纵长窗 (v114 左右分栏), 可用高恒铺满 (与 landBottom 同
            // 式, stripSheetAvail 上下叠置口径随沉底一并退役)
            // v123: 恢复 v119 分流 —— 存储居左/右 (横条形态) 上下叠置
            // 可用高 (stripSheetAvail); 存储居下铺满
            // v124: 曾改 主面板沉竖屏底缘全高列 (landBottom 同式)
            // v125: 横屏统一铺满 —— 主面板 = 居左/右排版横条沿边沉向
            // 竖屏底缘端 (撤列改排), 设定面板贴竖屏顶侧纵长窗, 纵向铺满
            avail = Math.max(dp(180), root.getHeight() - top - dp(8));
        } else if (Prefs.homePos() == 0) {
            // 底部模式: 设定面板只占主面板之上, 不覆盖主面板
            // v53: 顶缘从布局参数推算 (面板刚展开/重排时 getTop 过期)
            avail = Math.max(dp(220), panelTopEstimate() - top - dp(8));
        } else {
            // v60: 竖屏侧栏回 v38/v52 —— 设定面板在 沉底面板 之上 (红框
            // 区) 满宽上层显示; 顶缘按布局参数推算 (sink=BOTTOM → 沉底位)
            avail = Math.max(dp(180), panelTopEstimate() - top - dp(8));
        }
        sheet.open(Math.max(dp(180), avail));
        // v76: 轮盘引擎竖屏 —— 高度贴内容 (不再拉到盘顶; 旧版面板底部
        // 大片空白带盖住盘顶与 刻1 刻名, 轮盘恒沉底, 收矮后完整露出);
        // v93: 横屏 = 左侧纵长窗纵向铺满 (不再收矮, v86 同语)
        if (Prefs.engineMode() == 1 && !fullLandscape()) {
            sheet.resizeToContent(wheelSheetAvail());
        }
        panel.setEditMode(true);
        // v52: 打开时按方位对齐沉底位 (v60: 轮盘引擎 + 竖屏侧栏沉底;
        // 横屏侧栏保留 v59 不沉底贴边纵长窗)
        panel.setSinkForSheet(sheetSinkMode());
        // v125: 开设定面板 sink 置位 (主面板沿边沉底) 后再贴 设定面
        // 板纵长窗宽 (按横条长; 竖屏顶侧对侧), 再 post 一帧布局落定
        // 后重贴兜底
        applySheetWidth();
        relayoutSheetAfterDock();
        // v40: 轮盘引擎下打开设定面板 —— 轮盘沉到设定面板下方 (不再整屏
        // 铺开被面板盖住上半圈); 关闭设定面板由 onSheetClosed 复位
        try {
            if (Prefs.engineMode() == 1) {
                panel.setSinkForSheet(true);
                // v93: 回到 v86 —— 横屏贴右窄列布局 (面板在左, 轮盘在
                // 右) 不再把轮盘压到设定面板下方; 竖屏保持 盘顶贴设定
                // 面板底缘 (v40 联动)
                if (fullLandscape()) {
                    applySheetWidth();
                } else if (!wheelSinkHook) {
                    wheelSinkHook = true;
                    sheet.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
                        @Override
                        public void onLayoutChange(View v, int l, int t, int r,
                                                    int b, int ol, int ot,
                                                    int or2, int ob) {
                            updateWheelSinkTop();
                        }
                    });
                    updateWheelSinkTop();
                    root.post(new Runnable() {
                        @Override
                        public void run() {
                            updateWheelSinkTop();
                        }
                    });
                }
            }
        } catch (Throwable tW) {
            // 不崩
        }
        // v52: 面板顶缘可能尚未布局完成 (编辑态增高/引擎往返/方位切换)
        // —— 布局后按实际顶缘重算设定面板高度 (底部/侧栏同一口径)
        resizeSheetForPanelTop();
    }

    /**
     * v49: 轮盘设定面板高度 = 沉底轮盘盘顶 (面板底缘贴盘顶, 铺满轮盘上边
     * 屏幕)。与 WheelPanel 同式: R = min(宽, 高-34dp) x 0.42,
     * Ro = R x 外圈%, 盘顶 = 高 - 2Ro - 8dp; 高度取 DisplayMetrics 实际
     * 屏高 —— 旧版取 root.getHeight() 的 62%, 窗口尺寸未就位时该值偏小
     * (实测只展开 23%~35%), 盘顶上方留出大片空隙。
     */
    private int wheelSheetAvail() {
        try {
            android.util.DisplayMetrics dm = getResources()
                    .getDisplayMetrics();
            // v93: 回到 v86 —— 竖屏口径恒定 (横屏左纵长窗不再走此钳制,
            // 竖屏 = 沉底轮盘盘顶, 面板在上)
            int H = dm.heightPixels;
            int W = dm.widthPixels;
            float R = Math.min(W, H - dp(34)) * 0.42f;
            float Ro = R * Prefs.wheelOuterPct() / 100f;
            int discTop = Math.round(H - 2f * Ro - dp(8));
            // v77: 南标画在盘顶上方 (cy - 1.22Ro) —— 设定面板底缘再让出
            // 南标带宽 (0.24Ro + 字高), 南 不再被设定面板遮挡
            int south = Math.round(Ro * 0.24f) + dp(20);
            return Math.max(dp(220), discTop - south + dp(6));
        } catch (Throwable t) {
            return Math.max(dp(220), Math.round(
                    getResources().getDisplayMetrics().heightPixels * 0.62f));
        }
    }

    /** v45: 轮盘沉底位置 = 设定面板底缘 (布局/键盘变化后重算);
     *  v93: 回到 v86 —— 仅竖屏消费 (横屏贴右窄列不再把轮盘压到
     *  面板下方), 横屏不再改写 */
    private void updateWheelSinkTop() {
        try {
            if (Prefs.engineMode() != 1 || sheet == null || !sheet.isOpen()
                    || fullLandscape()) {
                return;
            }
            int[] sl = new int[2];
            sheet.getLocationOnScreen(sl);
            int bottom = sl[1] + sheet.getHeight();
            if (bottom > 0) {
                panel.setWheelSinkTop(bottom + dp(6));
            }
        } catch (Throwable t) {
            // 不崩
        }
    }

    /** 设定面板宽度/贴边: 底部 = 全宽; v59: 侧栏 = 贴应用列表侧边的
     *  纵长窗 (面板保持侧边居中, 设定面板占其余宽度, 不再满宽盖列表).
     *  v118: 回退 v114 口径 —— 横屏恢复 左右分栏 (主面板让位右缘,
     *  设定面板贴左纵长窗), 竖屏仍 满宽上层 (轮盘引擎横屏分支不变)
     *  v119: 横屏分流 —— 存储居左/右 (横条形态) 改 上下叠置 (反馈
     *  "打开设定面板应该跟竖屏一样显示在两侧，不应该显示在中部"):
     *  主面板横条恒贴原物理边 (dock 同步), 设定面板满宽贴对侧
     *  (横条贴顶 = 面板贴底, 横条贴底 = 面板贴顶), 与竖屏 沉底横条+
     *  满宽面板 同构; 存储居下 (横屏侧栏全高列 landBottom) 仍 左右
     *  分栏 (左纵长窗, v114 口径)
     *  v120: 按反馈 "退回到v114版本…改成跟底栏一样的打开设定面板只
     *  沉底，不居中" + "横屏时是主页面板居于左侧，不是设定面板" ——
     *  存储居左/右 (横条形态) = 横条沉入屏幕底缘、贴存储方位侧
     *  (dock 同步), 设定面板满宽收在其上方 (TOP 拼接, 与竖屏 沉底
     *  底栏 + 满宽设定面板 同构); 存储居下 (landBottom 全高列) = 列
     *  恒贴旋转方向原侧 (dock 已撤让位横跳), 设定面板纵长窗改贴 列
     *  对侧 (列贴右 = 面板贴左, 列贴左 = 面板贴右, 撤 v114 恒贴左)
     *  v124: 曾改 横屏统一 纵长窗贴列对侧 (主面板沉竖屏底缘全高列)
     *  v125: 按反馈 "打开设定面板应该是居左/右排版，不是底栏排版" ——
     *  居左/右存储 开面板 主面板保持 居左/右排版横条 沿原物理边滑向
     *  竖屏底缘端 (撤 landBottom 列改排, dock 同步), 设定面板贴 竖屏
     *  顶侧纵长窗 (与沉底端对侧: 逆时针窗贴左/顺时针窗贴右, 全高铺
     *  满, 窗宽 = 全宽 - 横条长 - 20dp); 竖屏 (底栏满宽贴底 / 侧栏
     *  沉底满宽上层) 口径不变 */
    private void applySheetWidth() {
        try {
            // v93: 横屏轮盘+设定面板 = 回到 v72/v86 排版 —— 轮盘贴右
            // 窄列, 设定面板占其左侧区域 (不沉底不展开, 纵向铺满);
            // 竖屏保持 满宽在上 (轮盘沉底, v88 同语)
            if (Prefs.engineMode() == 1 && fullLandscape()) {
                int w = getResources().getDisplayMetrics().widthPixels;
                int gap = dp(10);
                int sheetW = Math.max(dp(300),
                        w - panel.wheelSideWidthPx() - gap * 2);
                sheet.setSheetWidth(sheetW, Gravity.START, gap, gap);
                return;
            }
            if (inLandscape()) {
                // v125: 横屏统一 纵长窗贴 竖屏顶侧 —— 主面板 (居左/右
                // 排版横条, dock 同步: 开面板沿原物理边滑向竖屏底缘端,
                // 撤 v124 landBottom 列改排) 在对侧, 设定面板贴竖屏顶
                // 侧 (逆时针贴左/顺时针贴右); 窗宽按主面板 lp 宽 (横条
                // 长) 取, 与沉底端留 20dp 缝
                // v60: 面板宽优先取 布局参数宽 (dock 同帧已写, 恒新于实测
                // 宽 —— 底部→侧栏 切换瞬间实测宽还是底部满宽旧值, 纵长窗
                // 宽 = max(220dp, 全宽-满宽-20) 被钳到下限 = 排版挤压);
                // lp 非定宽再回落实测宽, 仍无则 窄条+网格 估算宽 (32% 屏宽)
                int w = getResources().getDisplayMetrics().widthPixels;
                int panelW = -1;
                ViewGroup.LayoutParams vlp = panel.getLayoutParams();
                if (vlp instanceof FrameLayout.LayoutParams) {
                    int lw = ((FrameLayout.LayoutParams) vlp).width;
                    if (lw > 0 && lw < w) {
                        panelW = lw;
                    }
                }
                if (panelW <= 0) {
                    panelW = panel.getWidth() > 0 ? panel.getWidth()
                            : Math.round(w * 0.32f);
                }
                int gap = dp(10);
                int sheetW = Math.max(dp(300), w - panelW - gap * 2);
                boolean colRight = panel.displayRotation() == 1;
                sheet.setSheetWidth(sheetW,
                        colRight ? Gravity.START : Gravity.END,
                        colRight ? gap : 0, colRight ? 0 : gap);
            } else {
                // 底部 = 满宽; v60: 竖屏侧栏回 v38/v52 = 满宽上层
                // (沉底面板之上)
                sheet.setSheetWidth(ViewGroup.LayoutParams.MATCH_PARENT,
                        Gravity.CENTER_HORIZONTAL, 0, 0);
            }
        } catch (Throwable t) {
            // 不崩
        }
    }

    public void addOverlay(View v) {
        overlayLayer.removeAllViews();
        overlayLayer.addView(v, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        overlayLayer.setVisibility(View.VISIBLE);
    }

    public void removeOverlay(String tag) {
        overlayLayer.removeAllViews();
        overlayLayer.setVisibility(View.GONE);
    }

    /** 扳手 / 长按 "+": 设定面板开 -> 收起; 关 -> 打开 (编辑态联动) */
    public void openSettingsPanel() {
        if (sheet != null && sheet.isOpen()) {
            sheet.close();
            return;
        }
        openSettings();
    }

    /** 主面板切页联动: 设定面板开着时刷新 (样式芯片/滑杆随页变色) */
    public void onPanelPageSwitched() {
        if (sheet != null && sheet.isOpen()) {
            sheet.refresh();
        }
    }

    /** + 号面板 (应用/快捷方式/网页) */
    public void openAddPanel(int page) {
        if (addPanel != null) {
            return;
        }
        // v19 互斥: 面板窗口内不存悬浮胶囊 (双圈胶囊根治)
        FloatCapsule.remove();
        try {
            panel.setFloating(false);
            applyFloatingWindow();
        } catch (Throwable t) {
            // 不崩
        }
        addPanel = new AddPanel(this, new AddPanel.Host() {
            @Override
            public void onAdded(String key) {
                try {
                    AppRepo.invalidate();
                    panel.setVisibility(View.VISIBLE);
                    panel.highlightAdded(key);
                    // 加强力度: 立即 + 延时两轮刷新, 保证底部模式列表立即变化
                    root.postDelayed(new Runnable() {
                        @Override
                        public void run() {
                            try {
                                panel.refreshModel();
                            } catch (Throwable t) {
                                // 不崩
                            }
                        }
                    }, 350);
                    if (sheet.isOpen()) {
                        sheet.refresh();
                    }
                } catch (Throwable t) {
                    Toast.makeText(PanelActivity.this,
                            LangKit.f("列表刷新失败: {0}", t),
                            Toast.LENGTH_SHORT).show();
                    try {
                        panel.refreshModel();
                    } catch (Throwable t2) {
                        // 不崩
                    }
                }
            }

            @Override
            public void onClose() {
                root.post(new Runnable() {
                    @Override
                    public void run() {
                        closeAddPanel();
                    }
                });
            }

            @Override
            public void onCreateShortcutFrom(String pkg, String cls) {
                try {
                    Intent i = new Intent("android.intent.action.CREATE_SHORTCUT");
                    if (pkg != null && cls != null) {
                        i.setClassName(pkg, cls);
                    } else {
                        i = Intent.createChooser(i, LangKit.t("创建快捷方式"));
                    }
                    startActivityForResult(i, REQ_CREATE_SHORTCUT);
                } catch (Throwable t) {
                    Toast.makeText(PanelActivity.this,
                            LangKit.t("无法打开创建快捷方式入口"), Toast.LENGTH_SHORT).show();
                }
            }
        }, page);
        root.addView(addPanel, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        // 侧栏模式: 添加窗口贴窄条旁变窄, 不遮挡分页栏 (v13)
        // v59: 横屏再钳到竖长列宽 (与 AddPanel 竖长窗同宽, 不再横宽扁窗)
        try {
            // v99: 生效方位判定 (横屏互换出侧栏时同样收窄竖长列)
            // v123: 恢复 v99/v120 口径 (居左/右横屏互换出底部横条, 撤
            // v121 的列对侧收窄; 居下横屏 = landBottom 全高列 互换出
            // 侧栏 → 收窄贴对侧)
            if (Prefs.effHomePos() != 0) {
                android.util.DisplayMetrics dmA = getResources()
                        .getDisplayMetrics();
                int w = dmA.widthPixels;
                int railW = panel.sideRailWidthPx();
                int gap = dp(12);
                int sheetW = Math.max(dp(200), w - railW - gap * 2);
                if (dmA.widthPixels > dmA.heightPixels) {
                    sheetW = Math.min(sheetW,
                            Math.max(dp(280),
                                    Math.round(dmA.heightPixels * 0.58f)));
                }
                addPanel.setSheetSide(sheetW,
                        Prefs.effHomePos() == 1 ? Gravity.END : Gravity.START,
                        gap);
            }
        } catch (Throwable t) {
            // 不崩
        }
        addPanel.show();
        addPanel.setImeInset(imeBottom);
        // 侧栏展开列表时: 添加窗口必须盖在快捷方式列表之上 (面板 16dp -> 窗口 20dp)
        try {
            addPanel.setElevation(dp(20));
            addPanel.bringToFront();
        } catch (Throwable t) {
            // 不崩
        }
    }

    private void closeAddPanel() {
        if (addPanel == null) {
            return;
        }
        try {
            InputMethodManager im = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
            if (im != null && addPanel != null) {
                im.hideSoftInputFromWindow(addPanel.getWindowToken(), 0);
            }
        } catch (Throwable t) {
            // 忽略
        }
        try {
            root.removeView(addPanel);
        } catch (Throwable t) {
            // 已移除
        }
        addPanel = null;
    }

    @Override
    protected void onResume() {
        super.onResume();
        // v19 互斥: 面板窗口在前台时悬浮胶囊必须不存在 (永不双圈胶囊)
        FloatCapsule.remove();
        AppRepo.invalidate();
        Palette.resetWallTint();
        panel.refreshModel();
        hideSystemBars();
    }

    @Override
    protected void onPause() {
        super.onPause();
        // v19 互斥: 悬浮胶囊已亮出的场合, 面板窗口退后即不可再露出内容
        // (即使 finish 过渡未完成, 也不再出现面板在胶囊后露一圈的叠影)
        try {
            if (FloatCapsule.showing()) {
                panel.setVisibility(View.GONE);
            }
        } catch (Throwable t) {
            // 不崩
        }
    }

    // ---------- v59 小窗优先 (撤销 v36 的 onStop 原位拉回) ----------
    // v36 断言: 小窗启动后面板若 onStop 被压后台, 600ms 后原位拉回 ——
    // 该拉回让面板重新抢到前台焦点, 此后 系统级左右划/导航手势 的
    // 作用域落在主页面板而非小窗 (真机视频: 小窗拖动中面板反复盖回)。
    // v59 按反馈反转为 小窗优先: 面板不再自动抢回前台, 左/右划等手势
    // 恒作用在小窗; 面板被收进后台时用 悬浮胶囊/助手入口 重新唤回。
    // 面板被 finish (用户点外部/返回主动关) 照旧尊重, 不回拉。

    /** v62: 小窗开启中 (本面板存活期; 再经 胶囊/助手 唤回时解除) */
    private boolean ffScope;

    /**
     * v62: 小窗划动作用域恒在小窗 —— 旧观感 "小窗贴屏缘时划动作用在
     * 小窗, 稍离屏缘后作用域又回到面板" 的根源: 边缘横划落在面板窗口
     * 内时被面板作为返回手势消费 (小窗未覆盖屏缘 = 划动落到面板)。
     * 现小窗开启期间, 面板根视图声明 左/右屏缘 手势排除区
     * (setSystemGestureExclusionRects) —— 边缘横划不再被面板消费,
     * 系统手势/触摸恒落向焦点窗口 (小窗), 与小窗贴不贴缘无关。
     * (系统配额: 每侧最多认可 200dp 排除高, 超出部分尽力而为。)
     * 解除时机: 面板经 胶囊/助手/图标 再次唤回 (onNewIntent) 或退出。
     */
    private void applyGestureScope() {
        try {
            if (Build.VERSION.SDK_INT < 29 || root == null) {
                return;
            }
            if (!ffScope) {
                if (root.getSystemGestureExclusionRects() != null
                        && !root.getSystemGestureExclusionRects().isEmpty()) {
                    root.setSystemGestureExclusionRects(
                            java.util.Collections.<android.graphics.Rect>emptyList());
                }
                return;
            }
            int w = root.getWidth();
            int h = root.getHeight();
            if (w <= 0 || h <= 0) {
                return;
            }
            int band = Math.min(dp(28), Math.max(1, w / 4));
            java.util.List<android.graphics.Rect> rects =
                    new java.util.ArrayList<android.graphics.Rect>();
            rects.add(new android.graphics.Rect(0, 0, band, h));
            rects.add(new android.graphics.Rect(w - band, 0, w, h));
            root.setSystemGestureExclusionRects(rects);
        } catch (Throwable t) {
            // 不崩
        }
    }

    /** 小窗启动挂钩 (AppGridView.launch 的 freeform 分支调用; v59 起仅
     *  保留调用点, 不再挂起任何断言)。
     *  v112/v113: 曾记下首个小窗应用供 再长按进入分屏 (tryLaunchSplit);
     *  v114: 按反馈 取消分屏模式, 记忆链整体撤除, 本方法回归纯挂钩 ——
     *  仅声明 小窗作用域 (手势让位) + 重申沉浸, 长按恒开标准小窗。 */
    public void noteFreeformLaunch() {
        // v59: 小窗优先 —— 不再自动拉回面板
        // v62: 小窗开启期间让出 屏幕左/右缘 手势区 (划动作用域恒小窗)
        ffScope = true;
        applyGestureScope();
        // v102: 小窗启动后重申沉浸 (延时多次) —— ROM 在小窗出现时把系统栏
        // 随焦点窗口重新显示, 面板顶缘被顶下一条状态栏高 (观感 "横屏开
        // 小窗下拉状态栏"); 立即/延时重申隐藏, 状态栏收回后窗口框架
        // 不再下移 (配合 fit-insets 置零)
        // v118: 重申链改按朝向分流 —— 横屏不再触状态栏 (只隐导航栏;
        // 取消横屏隐藏状态栏设定, 反馈 "打开小窗会退出面板"), 争抢消除
        reassertImmersiveAfterFreeform();
    }

    /** v102: 小窗启动后重申沉浸隐藏系统栏 (0/200/600/1200ms 四次;
     *  v117 延时加密 2500/4000ms; v118 横屏仅重申导航栏 —— 状态栏
     *  不再请求隐藏; v127 撤 v117 延时加密 回 0/200/600/1200ms ——
     *  v117 小窗链两项调整随 "小窗会退出问题出自v117" 一并回退,
     *  1.2s 后不再打扰小窗窗口的焦点/系统栏) */
    private void reassertImmersiveAfterFreeform() {
        try {
            hideSystemBars();
            if (root == null) {
                return;
            }
            int[] delays = {200, 600, 1200};
            for (int d : delays) {
                root.postDelayed(new Runnable() {
                    @Override
                    public void run() {
                        try {
                            hideSystemBars();
                        } catch (Throwable t) {
                            // 不崩
                        }
                    }
                }, d);
            }
        } catch (Throwable t) {
            // 不崩
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        // ASSIST 再触发 = 面板已在前台: 保持现状; 移除悬浮胶囊
        FloatCapsule.remove();
        // v62: 面板被用户主动唤回 = 作用域交还面板 (解除小窗让位)
        if (ffScope) {
            ffScope = false;
            applyGestureScope();
        }
        if (Prefs.floatReopen()) {
            Prefs.floatReopen(false);
            root.post(new Runnable() {
                @Override
                public void run() {
                    panel.expandSide();
                    // 悬浮胶囊 "+" 进入: 展开后直达添加窗口 (v17)
                    try {
                        if (intent != null
                                && intent.getBooleanExtra("xc_add", false)) {
                            openAddPanel(Prefs.curTab());
                        }
                    } catch (Throwable t) {
                        // 不崩
                    }
                }
            });
        }
        handleProcessText(intent);
    }

    @Override
    public void onBackPressed() {
        // v76: 预测性返回 (targetSdk 36+ 默认启用) 不再回调本方法, 统一走
        // handleBack (OnBackInvokedCallback 同入口, 见 onCreate 注册)
        handleBack();
    }

    /** 返回统一处理 (onBackPressed / OnBackInvokedCallback 共用):
     *  优先级 添加窗口 > 整块蒙版 > 设定面板 > 收面板; v76 起 设定面板
     *  开启时返回手势 (左/右划) 只关设定面板, 不再整块面板一齐退出 ——
     *  旧况根因: targetSdk 36+ 预测性返回默认启用后, 未注册
     *  OnBackInvokedCallback 的应用 onBackPressed 不再被回调, 系统直接
     *  结束 Activity (整块面板退出), 设定面板分支形同虚设。 */
    private void handleBack() {
        if (addPanel != null) {
            addPanel.dismiss();
            return;
        }
        if (overlayLayer.getVisibility() == View.VISIBLE) {
            removeOverlay("matrix");
            return;
        }
        if (sheet != null && sheet.isOpen()) {
            sheet.close();
            return;
        }
        // 侧栏模式: 返回手势一次性退出 (不再先折叠)
        if (Prefs.homePos() != 0) {
            FloatCapsule.remove();
            finishQuietly();
            return;
        }
        finishQuietly();
    }

    /** v76: 预测性返回回调 (API 33+; targetSdk 36+ 必须注册才有机会
     *  在收面板前拦截返回手势); 字段存 Object 免得 API<33 机型加载
     *  PanelActivity 时硬验 android.window 类型 */
    private Object backCb;

    private void registerBackCallback() {
        if (Build.VERSION.SDK_INT < 33) {
            return;
        }
        try {
            final android.window.OnBackInvokedCallback cb =
                    new android.window.OnBackInvokedCallback() {
                @Override
                public void onBackInvoked() {
                    handleBack();
                }
            };
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                    android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT,
                    cb);
            backCb = cb;
        } catch (Throwable t) {
            backCb = null;
        }
    }

    @Override
    protected void onDestroy() {
        // v76: 解除预测性返回回调 (防泄漏)
        try {
            if (backCb != null && Build.VERSION.SDK_INT >= 33) {
                getOnBackInvokedDispatcher().unregisterOnBackInvokedCallback(
                        (android.window.OnBackInvokedCallback) backCb);
            }
        } catch (Throwable t) {
            // 不崩
        }
        backCb = null;
        super.onDestroy();
    }

    /**
     * v130: 小窗启动后 面板退到后台而不销毁 —— v129 的 finishQuietly 在
     * 小窗落定的同一事务里移除面板任务, 桌面式窗口管理的 ROM 会因任务
     * 移除触发重排, 背后全屏应用被 重新加载/缩放 (反馈 "不要模仿
     * search evo, search evo 在全屏应用打开小窗同样会使全屏应用重新
     * 加载，并使全屏应用缩放")。moveTaskToBack = 面板离开屏幕而任务
     * 保留 (与 ROM 小窗切换把面板压入后台同路径, v59 起面板本就不再
     * 抢回前台), 全屏应用保持不重载不缩放; 面板经 悬浮胶囊/助手/磁贴
     * 唤回原实例 (onNewIntent)。
     */
    public void hideBehind() {
        try {
            moveTaskToBack(true);
        } catch (Throwable t) {
            // 不崩 —— 面板驻留原位 (不 finish, 免触发任务移除重排)
        }
    }

    public void finishQuietly() {
        try {
            finish();
            overridePendingTransition(0, 0);
        } catch (Throwable t) {
            // 不崩
        }
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == REQ_BACKUP) {
            if (res != RESULT_OK || data == null || data.getData() == null) {
                return;
            }
            try {
                String json = AppRepo.backupJsonWithIcons(this);
                java.io.OutputStream os = getContentResolver()
                        .openOutputStream(data.getData());
                if (os == null) {
                    Toast.makeText(this, LangKit.t("备份失败: 无法写入"), Toast.LENGTH_SHORT).show();
                    return;
                }
                os.write(json.getBytes(java.nio.charset.Charset.forName("UTF-8")));
                os.flush();
                os.close();
                Toast.makeText(this, LangKit.t("已备份 (含图标)"), Toast.LENGTH_SHORT).show();
            } catch (Throwable t) {
                Toast.makeText(this,
                        LangKit.f("备份失败: {0}", t.getMessage()),
                        Toast.LENGTH_SHORT).show();
            }
            return;
        }
        if (req == REQ_RESTORE) {
            if (res != RESULT_OK || data == null || data.getData() == null) {
                return;
            }
            try {
                java.io.InputStream in = getContentResolver()
                        .openInputStream(data.getData());
                if (in == null) {
                    Toast.makeText(this, LangKit.t("恢复失败: 无法读取"), Toast.LENGTH_SHORT).show();
                    return;
                }
                java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) > 0) {
                    bo.write(buf, 0, n);
                }
                in.close();
                String json = new String(bo.toByteArray(),
                        java.nio.charset.Charset.forName("UTF-8"));
                int k = Prefs.importJson(json);
                AppRepo.importIconsJson(this, json);
                // v20: 恢复后全链路生效 (取色/字体缓存/图标缓存/停靠几何)
                Palette.resetWallTint();
                FontKit.reset();
                AppRepo.invalidate();
                if (sheet != null && sheet.isOpen()) {
                    sheet.refresh();
                }
                panel.requestRelayout();
                Toast.makeText(this,
                        LangKit.f("已恢复 {0} 项 (含图标与设定)", k),
                        Toast.LENGTH_SHORT).show();
            } catch (Throwable t) {
                Toast.makeText(this,
                        LangKit.f("恢复失败: {0}", t.getMessage()),
                        Toast.LENGTH_SHORT).show();
            }
            return;
        }
        if (req == REQ_LEGACY) {
            if (res != RESULT_OK || data == null || data.getData() == null) {
                return;
            }
            try {
                java.io.InputStream in = getContentResolver()
                        .openInputStream(data.getData());
                if (in == null) {
                    Toast.makeText(this, LangKit.t("旧档无法读取"), Toast.LENGTH_SHORT).show();
                    return;
                }
                java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) > 0) {
                    bo.write(buf, 0, n);
                }
                in.close();
                final byte[] bytes = bo.toByteArray();
                Toast.makeText(this, LangKit.t("正在解析旧档…"), Toast.LENGTH_SHORT).show();
                final byte[][] bytesBox = {bytes};
                new Thread(new Runnable() {
                    @Override
                    public void run() {
                        final AppRepo.LegacyImportResult r =
                                AppRepo.importLegacyBackup(PanelActivity.this,
                                        bytesBox[0]);
                        runOnUiThread(new Runnable() {
                            @Override
                            public void run() {
                                if (r == null) {
                                    Toast.makeText(PanelActivity.this,
                                            LangKit.t("不是可识别的旧启动器备份 (需 gzip 压缩 XML 档)"),
                                            Toast.LENGTH_LONG).show();
                                    return;
                                }
                                AppRepo.invalidate();
                                panel.requestRelayout();
                                // v39: 旧档导入的网址/书签项补抓网站描述
                                AppRepo.ensureWebDescsAsync(PanelActivity.this,
                                        new Runnable() {
                                    @Override
                                    public void run() {
                                        try {
                                            panel.refreshModel();
                                        } catch (Throwable t) {
                                            // 不崩
                                        }
                                    }
                                }, true);
                                if (sheet != null && sheet.isOpen()) {
                                    sheet.refresh();
                                }
                                String msg = LangKit.f(
                                        "已导入 {0} 项 (应用 {1} / 快捷方式 {2}), 图标 {3} 枚, 页色 {4} 页",
                                        r.apps + r.shortcuts, r.apps,
                                        r.shortcuts, r.icons, r.pages);
                                if (r.skipped > 0) {
                                    msg += LangKit.f(", 跳过 {0} 项", r.skipped);
                                }
                                if (r.note != null && r.note.length() > 0) {
                                    msg += " · " + r.note;
                                }
                                Toast.makeText(PanelActivity.this, msg,
                                        Toast.LENGTH_LONG).show();
                            }
                        });
                    }
                }).start();
            } catch (Throwable t) {
                Toast.makeText(this,
                        LangKit.f("导入失败: {0}", t.getMessage()),
                        Toast.LENGTH_SHORT).show();
            }
            return;
        }
        if (req == REQ_IMAGE) {
            if (res != RESULT_OK || data == null || data.getData() == null) {
                return;
            }
            try {
                java.io.InputStream in = getContentResolver()
                        .openInputStream(data.getData());
                if (in == null) {
                    Toast.makeText(this, LangKit.t("图片无法读取"), Toast.LENGTH_SHORT).show();
                    return;
                }
                // v98: 自设底图改唯一文件名 (solid_bg_<时间戳>.png) ——
                // 旧口径恒写 solid_bg.png 覆写, 路径不变 → loadSolidBitmap
                // 路径缓存命中旧图, 多次自设 主页面板背景图不改变 (反馈);
                // 路径变更后缓存自然失效, 新图立即生效; 旧文件由
                // PanelApp 启动清理回收
                java.io.File f = new java.io.File(getFilesDir(),
                        "solid_bg_" + System.currentTimeMillis() + ".png");
                java.io.OutputStream os = new java.io.FileOutputStream(f);
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) > 0) {
                    os.write(buf, 0, n);
                }
                os.flush();
                os.close();
                in.close();
                // v31: 按发起作用域落盘 (全局档 / 页覆写档)
                // v85: 自设选图成功同时切纯色档 —— 色域栏已移除,
                // 不再依赖用户先点 纯色 (渐变档下选图即换自设底图)
                if (pendingPickScope >= 0) {
                    Prefs.pgSolidImage(pendingPickScope, f.getAbsolutePath());
                    Prefs.pgThemeMode(pendingPickScope, 1);
                    Prefs.pgSolidTheme(pendingPickScope, 7);
                } else {
                    Prefs.solidImage(f.getAbsolutePath());
                    Prefs.themeMode(1);
                    Prefs.solidTheme(7);
                }
                AppRepo.invalidate();
                panel.refreshModel();
                if (sheet != null && sheet.isOpen()) {
                    sheet.refresh();
                }
                Toast.makeText(this, LangKit.t("已设为自设底图"), Toast.LENGTH_SHORT).show();
            } catch (Throwable t) {
                Toast.makeText(this,
                        LangKit.f("图片读取失败: {0}", t.getMessage()),
                        Toast.LENGTH_SHORT).show();
            }
            return;
        }
        if (req == REQ_FG_IMAGE) {
            if (res != RESULT_OK || data == null || data.getData() == null) {
                return;
            }
            final String fk = pendingFgKey == null ? "" : pendingFgKey;
            pendingFgKey = null;
            Toast.makeText(this, LangKit.t("正在转换前景…"), Toast.LENGTH_SHORT).show();
            final Uri uri = data.getData();
            new Thread(new Runnable() {
                @Override
                public void run() {
                    // v32: svg 文件直存矢量前景 (免描摹不失真);
                    // 透明 png 走 alpha 剪影描摹 (SvgKit.trace v32)
                    String svg = null;
                    try {
                        String name = "";
                        try {
                            android.database.Cursor cur = getContentResolver()
                                    .query(uri, null, null, null, null);
                            if (cur != null) {
                                int ci = cur.getColumnIndex(
                                        android.provider.OpenableColumns.DISPLAY_NAME);
                                if (cur.moveToFirst() && ci >= 0) {
                                    name = String.valueOf(cur.getString(ci));
                                }
                                cur.close();
                            }
                        } catch (Throwable tN) {
                            // 名称拿不到按内容嗅探兑底
                        }
                        java.io.ByteArrayOutputStream buf =
                                new java.io.ByteArrayOutputStream();
                        java.io.InputStream in0 = getContentResolver()
                                .openInputStream(uri);
                        if (in0 == null) {
                            throw new IllegalStateException(LangKit.t("流不可读"));
                        }
                        byte[] rb = new byte[8192];
                        int rn;
                        while ((rn = in0.read(rb)) > 0) {
                            buf.write(rb, 0, rn);
                        }
                        try {
                            in0.close();
                        } catch (Throwable tC) {
                            // 不崩
                        }
                        byte[] all = buf.toByteArray();
                        String head = new String(all, 0, Math.min(all.length,
                                256), "UTF-8").trim().toLowerCase();
                        boolean isSvg = name.toLowerCase().endsWith(".svg")
                                || head.startsWith("<svg")
                                || head.startsWith("<?xml")
                                || head.startsWith("<html");
                        if (isSvg) {
                            String xml = new String(all, "UTF-8").trim();
                            if (SvgKit.isValid(xml)) {
                                svg = xml;
                            } else {
                                svg = null;
                            }
                        } else {
                            android.graphics.BitmapFactory.Options o =
                                    new android.graphics.BitmapFactory.Options();
                            o.inJustDecodeBounds = true;
                            android.graphics.BitmapFactory.decodeByteArray(
                                    all, 0, all.length, o);
                            int sample = 1;
                            while (o.outWidth / sample > 256
                                    || o.outHeight / sample > 256) {
                                sample *= 2;
                            }
                            o.inJustDecodeBounds = false;
                            o.inPreferredConfig =
                                    android.graphics.Bitmap.Config.ARGB_8888;
                            o.inSampleSize = sample;
                            android.graphics.Bitmap b =
                                    android.graphics.BitmapFactory.decodeByteArray(
                                            all, 0, all.length, o);
                            if (b != null) {
                                svg = SvgKit.trace(b);
                                b.recycle();
                            }
                        }
                    } catch (Throwable t) {
                        svg = null;
                    }
                    final String out = svg;
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            if (out == null) {
                                Toast.makeText(PanelActivity.this,
                                        LangKit.t("图片无法识别为前景"), Toast.LENGTH_SHORT).show();
                                return;
                            }
                            if (fk.length() > 0) {
                                Prefs.foreground(fk, SvgKit.encode('s', out));
                            }
                            AppRepo.invalidate();
                            panel.refreshModel();
                            Toast.makeText(PanelActivity.this, LangKit.t("已设为前景"),
                                    Toast.LENGTH_SHORT).show();
                        }
                    });
                }
            }).start();
            return;
        }
        if (req == REQ_CREATE_SHORTCUT) {
            if (res != RESULT_OK || data == null) {
                return;
            }
            handleCreatedShortcut(data);
            return;
        }
        if (res != RESULT_OK || data == null || data.getData() == null) {
            return;
        }
        if (req == REQ_FONT) {
            // v20: 每次导入追加一款新自设字体 (以文件名显示为新选项) 并切换
            if (FontKit.importFrom(this, data.getData())) {
                AppRepo.invalidate();
                panel.refreshModel();
                if (sheet.isOpen()) {
                    sheet.refresh();
                }
                Toast.makeText(this, LangKit.t("已导入字体并切换"), Toast.LENGTH_SHORT).show();
            }
        } else if (req == REQ_FONT_FG) {
            // v20: 导入即追加一款新自设字体 (不再替换首档), 前景指向新索引
            int slot = FontKit.importGet(this, data.getData(), false);
            if (slot >= 0) {
                if (pendingFontPkg != null && pendingFontPkg.length() > 0) {
                    Prefs.foreground(pendingFontPkg, SvgKit.encode('t',
                            String.valueOf(4 + slot) + "|"
                                    + (pendingFontText == null
                                            ? "" : pendingFontText)));
                }
                pendingFontPkg = null;
                pendingFontText = null;
                AppRepo.invalidate();
                panel.refreshModel();
                if (sheet.isOpen()) {
                    sheet.refresh();
                }
                Toast.makeText(this, LangKit.t("已导入并设为文本前景"), Toast.LENGTH_SHORT).show();
            } else {
                Toast.makeText(this, LangKit.t("字体文件无法读取"), Toast.LENGTH_SHORT).show();
            }
        }
    }

    @Override
    public void onRequestPermissionsResult(int req, String[] perms, int[] results) {
        super.onRequestPermissionsResult(req, perms, results);
        if (req == REQ_STORAGE) {
            boolean ok = results != null && results.length > 0
                    && results[0] == android.content.pm.PackageManager.PERMISSION_GRANTED;
            Toast.makeText(this, ok ? LangKit.t("已授权, 请再次点击 备份") : LangKit.t("未授权, 无法写入 Download"),
                    Toast.LENGTH_SHORT).show();
        }
    }

    /** 创建协议快捷方式回执: 意图 + 名 + 图标 -> 落当前页 + 网格高亮 (与参照一致) */
    private void handleCreatedShortcut(Intent data) {
        try {
            android.os.Bundle ext = data.getExtras();
            if (ext == null) {
                Toast.makeText(this, LangKit.t("快捷方式数据为空"), Toast.LENGTH_SHORT).show();
                return;
            }
            Intent launch = null;
            try {
                launch = (Intent) ext.getParcelable(EXTRA_INTENT);
            } catch (Throwable t) {
                launch = null;
            }
            String name = ext.getString(EXTRA_NAME);
            android.graphics.Bitmap bmp = null;
            try {
                bmp = (android.graphics.Bitmap) ext.getParcelable(EXTRA_ICON);
            } catch (Throwable t) {
                bmp = null;
            }
            Object iconRes = null;
            try {
                iconRes = ext.getParcelable(EXTRA_ICON_RES);
            } catch (Throwable t) {
                iconRes = null;
            }
            int page = addPanel != null ? addPanel.page() : Prefs.curTab();
            String key = AppRepo.addCreatedShortcut(this, page, name, launch,
                    bmp, iconRes);
            AppRepo.invalidate();
            if (key != null) {
                Toast.makeText(this, LangKit.f("已添加 {0}", name),
                        Toast.LENGTH_SHORT).show();
                panel.highlightAdded(key);
                // v39: 浏览器书签 (http/https 意图) 后台识别网站描述
                // (保留浏览器给的图标, 只补描述)
                try {
                    if (launch != null && launch.getData() != null) {
                        String u = launch.getData().toString();
                        if (u.startsWith("http://") || u.startsWith("https://")) {
                            AppRepo.fetchWebIdentityAsync(this, key, u,
                                    new Runnable() {
                                @Override
                                public void run() {
                                    try {
                                        panel.refreshModel();
                                    } catch (Throwable t) {
                                        // 不崩
                                    }
                                }
                            }, false);
                        }
                    }
                } catch (Throwable tI) {
                    // 识别失败不阻断添加
                }
            } else {
                Toast.makeText(this, LangKit.t("该快捷方式无法加入"), Toast.LENGTH_SHORT).show();
            }
            if (addPanel != null) {
                addPanel.dismiss();
            }
        } catch (Throwable t) {
            Toast.makeText(this, LangKit.t("添加失败"), Toast.LENGTH_SHORT).show();
        }
    }

    /** 网格刷新 (v39: 网站描述抓取完成回调; 添加窗口已关闭后仍可刷新) */
    public void refreshGrid() {
        try {
            panel.refreshModel();
        } catch (Throwable t) {
            // 不崩
        }
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        // v115: 旋转后重隐系统栏 —— 部分 ROM 旋转时把系统栏重新显示
        // (反馈 "横屏打开小窗会拉起状态栏", 横屏面板状态下状态栏也可见);
        // 旋转不发焦点变化回调, 需在此重申沉浸
        // v118: 横屏不再隐藏状态栏 (取消横屏隐藏状态栏设定), 重申仅
        // 竖屏触状态栏; 导航栏横竖屏均随 hideSystemBars 口径
        hideSystemBars();
        // v42: 取消竖屏锁定 —— 横屏打开舷窗不再把整屏转为竖排; 旋转后按新
        // 尺寸重排 (configChanges 已声明 orientation, 不重建 Activity);
        // uiMode 变化同样重排
        // v65: 旋转瞬间 root.getHeight() 可能仍是旧朝向的高, 且 requestRelayout
        // 的结构签名不含朝向会直接跳过 —— 现先按当前值重排一次, 再等根布局
        // 落定后回读新高度强制重排 (修 竖屏侧栏切横屏 分页栏下部显示不全)
        panel.setRootHeight(root.getHeight() - root.getPaddingTop());
        panel.requestRelayout();
        // v99: 小窗整体回退 v97 口径 —— 旋转不再重发边界, 任何时刻都
        // 不因旋转自动拉起小窗 (反馈 "横屏下会自动打开小窗, 小窗回退到
        // 之前版本"); Freeform.lastFreeformIntent 一并退役
        if (sheet.isOpen()) {
            openSettings();
        }
        root.post(new Runnable() {
            @Override
            public void run() {
                try {
                    panel.setRootHeight(root.getHeight() - root.getPaddingTop());
                    panel.refreshModel();
                    // v77: 布局落定后按新朝向重开设定面板 (竖屏侧栏开面板
                    // 转横屏 —— 旧面板按竖屏口径量高, 下部未全部展开)
                    if (sheet.isOpen()) {
                        openSettings();
                    }
                } catch (Throwable t) {
                    // 不崩
                }
            }
        });
    }
}
