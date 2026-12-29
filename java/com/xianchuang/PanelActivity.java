package com.xianchuang;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.text.TextUtils;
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
import java.util.HashSet;
import java.util.Iterator;
import java.util.Locale;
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
    /** 系统 "应用程序捷径" 创建选择器 (添加意图快捷方式) */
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
    /**
     * v317: 从文本选择菜单 (PROCESS_TEXT) 进来 = 只做文本处理, 不亮主面板
     * —— 面板根视图全程不可见, 处理完/被压后台就自行收掉 (见
     * markTextEntryIfText / hideIfTextEntry / finishTextOnly)
     */
    private boolean procOnly;
    /** v408: 文本入口里小窗已落定 —— 面板留在后台托着小窗, 不跟着 finish
     *  (原来 onPause 里无条件 finish 文本会话, 面板任务一撤, 小窗跟着退) */
    private boolean windowKeep;
    /** v89: 旋转包装层 (面板/动作层/悬浮 + 的共同父层; 刚体旋转载体) */
    private FrameLayout rotWrap;
    private View scrim;
    private FrameLayout overlayLayer;
    private PanelRoot panel;
    private SettingsSheet sheet;
    private AddPanel addPanel;
    private String pendingFontPkg;
    /** 文本前景已填文本 (v29: 导入新字体后仍保留用户填写的文本) */
    private String pendingFontText;
    private int imeBottom;
    private boolean focusTyping;
    private boolean panelHidden;
    /** 自设底图选图归属页 (v31: -1 = 全局; 页 = 页覆写) */
    private int pendingPickScope = -1;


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
        // v223: 回 v135 —— 横屏恒置位 (横屏横条沿原物理边滑向竖屏底缘端,
        // 设定面板贴顶侧纵长窗), 竖屏侧栏沉底, 竖屏底部不沉
        // v286: 横屏不再强制置位 —— 与竖屏同口径 (只有 侧栏 方位沉底)
        // v307: 回 v269 dext 口径 —— 侧栏方位 或 横屏 都置位
        // (v286 曾只留 homePos!=0, 横屏居下时面板不沉, 设定面板压在它身上)
        return Prefs.homePos() != 0 || inLandscape();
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
                    if (sheet == null || !sheet.isOpen()) {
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
    /** v261: 结构变更的实际落点 (原 onPanelStructureChanged 方法体) */
    private boolean structPending;

    private void applyStructure() {
                // v269: 沉底语义先落, 再一次性 dock —— 旧序是先 requestRelayout
                // (按上一轮的 sink 排一次), 再 setSinkForSheet (换 sink 又排
                // 一次); 两次落位不同 = "切换选项后面板边跳一下再回来"。
                try {
                    panel.setSinkForSheet(sheetSinkMode());
                } catch (Throwable tS0) {
                    // 不崩
                }
                // v270: 撤 v269 的收敛补排 —— 多排一次与 320ms 二次结构
                // 刷新叠在一起, 反而多一次落位; 定位问题改由 PanelRoot
                // 的开面板期间锚定停靠边解决 (见 setSinkForSheet)
                panel.requestRelayout();
                if (sheet.isOpen()) {
                    sheet.refresh();
                    // v52: 方位/结构变化时设定面板恒保持最上层 —— 撤销
                    // panelOnTop 的临时抬升并把设定面板带回最前
                    keepSheetOnTop();
                    // v48: 引擎切换时重算设定面板几何 —— 轮盘 = 上部 62%
                    // (下部留给满尺寸沉底轮盘); 面板 = 主面板顶缘之上
                    {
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
                        // v300: 恢复布局落定后的重贴 —— v293 曾为"只走一步"
                        // 跳过它, 结果设定面板用的是 dock 之前的旧列宽, 带
                        // 宽算小 (右边留空、与主面板错位); 现恒补一次, 拿
                        // 到的就是本帧布局后的新列宽
                        relayoutSheetAfterDock();
                    }
                }
    }

    private void resizeSheetForPanelTop() {
        root.post(new Runnable() {
            @Override
            public void run() {
                try {
                    if (sheet == null || !sheet.isOpen()) {
                        return;
                    }
                    // v307: 回 v269 (反编译逐条还原) —— 面板隐藏 / 横屏
                    // 都是"顶缘之下全高"; 竖屏侧栏 / 底栏 按面板顶缘收高
                    int top = root.getPaddingTop();
                    int avail;
                    if (panelHidden) {
                        avail = root.getHeight() - top;
                    } else if (inLandscape() && panelIsFullBand()
                            && panel.displayRotation() != 1) {
                        // v308: 满宽底栏 → 设定面板只占栏上方那条横带
                        sheet.resize(fullBandSheetHeight());
                        return;
                    } else if (inLandscape()) {
                        // v317: 横屏高度也由"填满余处"统一算, 不再按面板顶缘
                        layoutSheetToFreeArea();
                        return;
                    } else {
                        int pt = panelTopEstimate();
                        if (pt <= dp(1)) {
                            pt = Math.max(dp(180), root.getHeight() / 4);
                        }
                        // v361: 与主页面板紧凑 —— 窗底 = 面板顶缘, 不留缝
                        avail = Math.max(dp(180), pt - top);
                    }
                    // v360l: 竖屏设定面板高度贴内容 —— 内容比可用高矮时
                    // 底缘收到内容底, 三个页签末尾都不再拖出一片面板底色
                    sheet.resizeToContent(Math.max(dp(160),
                            Math.min(avail, root.getHeight() - top)));
                } catch (Throwable t) {
                    // 不崩
                }
            }
        });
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
        CURRENT_ACT = new java.lang.ref.WeakReference<PanelActivity>(this);
        Prefs.init(this);
        Prefs.migratePageNames();
        Prefs.migrateRandomPageColors();
        Sfx.init(this);
        // 首启预设手机应用 (旧版行为: 默认 2行x4列 8 枚常用应用)
        AppRepo.ensurePreset(this);
        // v250: RSS 整体删除 —— 残留订阅数据/图标/面板项 一次性清掉
        try {
            purgeRssOnce();
        } catch (Throwable tR) {
            // 不崩
        }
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
                if (Prefs.homePos() != 0) {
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
        // v408: 已导入的音乐项按元数据标题改名 (去掉"艺术家 - ")
        AppRepo.ensureAudioTitlesAsync(this, new Runnable() {
            @Override
            public void run() {
                try {
                    panel.refreshModel();
                } catch (Throwable t) {
                    // 不崩
                }
            }
        });
        // v406: 面板启动补一轮网址项名称 (旧版写成裸域名/哔哩哔哩的项)
        AppRepo.ensureWebTitlesAsync(this, new Runnable() {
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
                    // (引擎预览已随轮盘删除)
                } catch (Throwable t) {
                    // 不崩
                }
            }

            /** v368: 拖动中 —— 只让主面板跟着重排/重绘, 不动设定面板几何
             *  (逐帧 resize 设定面板窗会在测量途中改子视图, 触发
             *   ViewGroup.resolvePadding 上的 NPE 崩溃) */
            @Override
            public void onPanelModelChangedLight() {
                try {
                    panel.refreshModel();
                } catch (Throwable tL0) {
                    // 不崩
                }
            }

            @Override
            public void onPanelStructureChangedLight() {
                try {
                    panel.requestRelayout();
                } catch (Throwable tL1) {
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
                    if (false) { // 轮盘引擎已删除
                        panel.setSinkForSheet(true);
                        // v92: 横竖屏同语 —— 高度贴内容 (横屏 = 沉底横条
                        // 贴底; 竖屏 = 沉底轮盘盘顶之上), 不再按窗口高拉满
                        // (轮盘引擎已删除)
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
        // v360 补回: 首启演示走 面板内教程层 (v192 口径: 不弹窗、不压面板,
        // 说明文本+引线直接画在真实面板上, 轻点翻页、翻完收起), 不再用
        // 老版 操作说明 弹窗 (反馈 "首次安装弹窗教程还是之前旧版的排版")
        if (demoRun) {
            root.post(new Runnable() {
                @Override
                public void run() {
                    try {
                        Runnable done = firstRun ? new Runnable() {
                            @Override
                            public void run() {
                                askOverlayPermission();
                            }
                        } : null;
                        PanelTutorial tut = new PanelTutorial(PanelActivity.this,
                                panel, panel == null ? null : panel.stripRef(),
                                done);
                        root.addView(tut, new FrameLayout.LayoutParams(-1, -1));
                        tut.bringToFront();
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
        resetTextSessionIfPanelIntent(getIntent());
        markTextEntryIfText(getIntent());
        handleProcessText(getIntent());
        // v376: 系统分享面板导入 (任意文件 / 链接)
        handleShareIntent(getIntent());
    }

    /** v308: 主面板是否为满宽底栏 (布局宽 = 满宽, 或 >= 屏宽 87%) */
    private boolean panelIsFullBand() {
        try {
            ViewGroup.LayoutParams vlp = panel.getLayoutParams();
            if (!(vlp instanceof FrameLayout.LayoutParams)) {
                return false;
            }
            int w0 = ((FrameLayout.LayoutParams) vlp).width;
            int rw = getResources().getDisplayMetrics().widthPixels;
            return w0 == ViewGroup.LayoutParams.MATCH_PARENT
                    || (w0 > 0 && w0 >= rw * 0.87f);
        } catch (Throwable t) {
            return false;
        }
    }

    /** v308: 满宽底栏时, 设定面板 = 另一条满宽横带 (屏高 - 栏高 - 4dp) */
    private int fullBandSheetHeight() {
        int rh = getResources().getDisplayMetrics().heightPixels;
        int ph = dp(200);
        try {
            ViewGroup.LayoutParams vlp = panel.getLayoutParams();
            if (vlp instanceof FrameLayout.LayoutParams) {
                int h0 = ((FrameLayout.LayoutParams) vlp).height;
                if (h0 > 0) {
                    ph = h0;
                }
            }
        } catch (Throwable t) {
            // 不崩
        }
        return Math.max(dp(160), rh - ph - dp(4));
    }

    /** v317: 主页面板实际占据的屏幕矩形 {left, top, right, bottom} ——
     *  实测优先 (刚体包裹后的真实几何), 量不出按布局参数 + gravity 推算 */
    private int[] panelRect() {
        int rw = getResources().getDisplayMetrics().widthPixels;
        int rh = getResources().getDisplayMetrics().heightPixels;
        int pw = panel.getWidth();
        int ph = panel.getHeight();
        int px = panel.getLeft();
        int py = panel.getTop();
        if (pw > 0 && ph > 0 && px >= 0 && py >= 0
                && px + pw <= rw + dp(2) && py + ph <= rh + dp(2)) {
            return new int[]{px, py, px + pw, py + ph};
        }
        int w = 0;
        int h = 0;
        int g = Gravity.TOP | Gravity.LEFT;
        try {
            ViewGroup.LayoutParams vlp = panel.getLayoutParams();
            if (vlp instanceof FrameLayout.LayoutParams) {
                FrameLayout.LayoutParams flp = (FrameLayout.LayoutParams) vlp;
                w = flp.width;
                h = flp.height;
                g = flp.gravity;
            }
        } catch (Throwable t) {
            // 不崩
        }
        if (w <= 0 || w >= rw) {
            w = rw;
        }
        if (h <= 0 || h >= rh) {
            h = rh;
        }
        int x;
        int gx = g & Gravity.HORIZONTAL_GRAVITY_MASK;
        if (gx == Gravity.RIGHT) {
            x = rw - w;
        } else if (gx == Gravity.CENTER_HORIZONTAL) {
            x = (rw - w) / 2;
        } else {
            x = 0;
        }
        int y;
        int gy = g & Gravity.VERTICAL_GRAVITY_MASK;
        if (gy == Gravity.BOTTOM) {
            y = rh - h;
        } else if (gy == Gravity.CENTER_VERTICAL) {
            y = (rh - h) / 2;
        } else {
            y = 0;
        }
        return new int[]{x, y, x + w, y + h};
    }

    /** v317: 横屏不再按"侧窗/横带"挑形态, 直接填满主页面板没占的那块屏幕
     *  余处 —— 左右上下四个剩余矩形取面积最大的一个, 窗贴该侧、尺寸即
     *  该矩形, 不留缝 (用户口径: 没占的余处要填满) */
    private void layoutSheetToFreeArea() {
        int rw = getResources().getDisplayMetrics().widthPixels;
        int rh = getResources().getDisplayMetrics().heightPixels;

        int[] r = panelRect();
        int x0 = Math.max(0, Math.min(rw, r[0]));
        int y0 = Math.max(0, Math.min(rh, r[1]));
        int x1 = Math.max(0, Math.min(rw, r[2]));
        int y1 = Math.max(0, Math.min(rh, r[3]));
        // v321: 撤 v320 的"上下对调" —— 那一版是照录屏画面临时推的,
        // 但录屏里窗与面板的方向与真机截屏相反 (录制方向被系统转过),
        // 按它推几何必然错。仍以截屏口径为准: 面板贴上缘 + 左缘 (居左)
        // 时, 设定面板占其右侧余处满高 (见下方面积最大判定)。
        long leftA = (long) x0 * rh;
        long rightA = (long) (rw - x1) * rh;
        long topA = (long) rw * y0;
        long bottomA = (long) rw * (rh - y1);
        if (rightA >= leftA && rightA >= topA && rightA >= bottomA) {
            sheet.setSheetWidth(Math.max(dp(120), rw - x1), Gravity.RIGHT, 0, 0);
            sheet.resize(rh);
        } else if (leftA >= topA && leftA >= bottomA) {
            sheet.setSheetWidth(Math.max(dp(120), x0), Gravity.LEFT, 0, 0);
            sheet.resize(rh);
        } else if (topA >= bottomA) {
            sheet.setSheetWidth(ViewGroup.LayoutParams.MATCH_PARENT,
                    Gravity.CENTER_HORIZONTAL, 0, 0);
            sheet.resize(Math.max(dp(120), y0));
        } else {
            sheet.setSheetWidth(ViewGroup.LayoutParams.MATCH_PARENT,
                    Gravity.BOTTOM, 0, 0);
            sheet.resize(Math.max(dp(120), rh - y1));
        }
    }

    /** v316: 横屏主面板是否贴上缘 (居上) —— 决定设定面板的形态:
     *  面板居上 → 设定面板占其对侧纵长窗 (满高, 图1);
     *  面板居下 → 设定面板居上, 满宽横带压在面板之上 */
    private boolean panelAtTopEdge() {
        try {
            ViewGroup.LayoutParams vlp = panel.getLayoutParams();
            if (vlp instanceof FrameLayout.LayoutParams) {
                int g = ((FrameLayout.LayoutParams) vlp).gravity
                        & Gravity.VERTICAL_GRAVITY_MASK;
                return g == Gravity.TOP;
            }
        } catch (Throwable t) {
            // 不崩
        }
        return false;
    }

    /** v316: 面板贴下缘时的"居上"横带高度 = 屏高 - 面板高 - 10dp */
    private int sheetTopBandHeight() {
        int rh = getResources().getDisplayMetrics().heightPixels;
        int ph = 0;
        try {
            ViewGroup.LayoutParams vlp = panel.getLayoutParams();
            if (vlp instanceof FrameLayout.LayoutParams) {
                int h0 = ((FrameLayout.LayoutParams) vlp).height;
                if (h0 > 0) {
                    ph = h0;
                }
            }
        } catch (Throwable t) {
            ph = 0;
        }
        if (ph <= 0) {
            ph = panel.getHeight();
        }
        if (ph <= 0) {
            ph = Math.round(rh * 0.32f);
        }
        // v361: 横带贴面板顶缘 (原 10dp 缝隙撤除)
        return Math.max(dp(160), rh - ph);
    }

    private void applySheetWidth() {
        try {
            // v307: 回 v269 (反编译逐条还原) —— 横屏 = 纵长窗贴 与主面板
            // 相对的一侧 (ROT_90 主面板在右 → 窗贴左, 否则反之),
            // 窗宽 = 屏宽 - 主面板宽 - 两侧 20dp, 下限 300dp, 外侧留 20dp;
            // 竖屏 = 满宽贴顶。v291-v305 的"竖向分带"整段撤除。
            if (inLandscape()) {
                // v317: 横屏 = 填满主页面板没占的屏幕余处 (见 layoutSheetToFreeArea)
                layoutSheetToFreeArea();
                return;
            }
            sheet.setSheetWidth(ViewGroup.LayoutParams.MATCH_PARENT,
                    Gravity.CENTER_HORIZONTAL, 0, 0);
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
            // v369: 页色卡片跟着当前页换色
            sheet.onCurrentPageChanged(Prefs.curTab());
        }
    }

    // ================= v136: 书签列表页 (列表胶囊入口) =================

    /** 书签页 (盖在面板内容区上, 视觉 = 应用列表整体替换) */
    private BookmarkPanel bookmarkPage;



    /** 书签页开着时重绘 (描述/图标后台落盘后) */
    public void refreshBookmarksIfOpen() {
        if (bookmarkPage != null) {
            bookmarkPage.refresh();
        }
    }


    /** + 号面板 (应用/快捷方式/网页) */
    /** v400: 主面板窗口整体高斯模糊 (容器弹窗打开时用, 关闭后撤除) */
    public void blurBehind(boolean on) {
        try {
            if (android.os.Build.VERSION.SDK_INT < 31) {
                return;
            }
            float r = 16f * getResources().getDisplayMetrics().density;
            android.graphics.RenderEffect eff = on
                    ? android.graphics.RenderEffect.createBlurEffect(
                            r, r, android.graphics.Shader.TileMode.CLAMP)
                    : null;
            // 主面板窗口
            android.view.Window w = getWindow();
            android.view.View dv = w == null ? null : w.getDecorView();
            if (dv != null) {
                dv.setRenderEffect(eff);
            }
            // 悬浮胶囊 (独立窗口)
            try {
                FloatCapsule cap = FloatCapsule.active;
                if (cap != null) {
                    cap.setRenderEffect(eff);
                }
            } catch (Throwable t0) {
                // 忽略
            }
        } catch (Throwable t) {
            // 不崩
        }
    }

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
                        i = Intent.createChooser(i, LangKit.t("创建捷径"));
                    }
                    startActivityForResult(i, REQ_CREATE_SHORTCUT);
                } catch (Throwable t) {
                    Toast.makeText(PanelActivity.this,
                            LangKit.t("无法打开创建捷径入口"), Toast.LENGTH_SHORT).show();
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

    /** v354: 本次 onPause 是"收成悬浮胶囊"的过渡 (此时才允许把面板藏掉) */
    private boolean toCapsule;

    /** v353: 当前实例 (故障上屏用) */
    private static java.lang.ref.WeakReference<PanelActivity> CURRENT_ACT = null;

    /** v353: 任意位置兜住的异常 → 交给活着的面板实例画到屏幕上 */
    static void reportFault(Throwable t) {
        try {
            PanelActivity a = CURRENT_ACT == null ? null : CURRENT_ACT.get();
            if (a != null) {
                a.showFault(t);
            }
        } catch (Throwable tt) {
            // 不崩
        }
    }

    /** v353: 把栈铺满屏幕 (面板一片空白时这是唯一可见通道; 可选中复制) */
    void showFault(Throwable t) {
        if (t == null) {
            return;
        }
        try {
            java.io.StringWriter sw = new java.io.StringWriter();
            t.printStackTrace(new java.io.PrintWriter(sw));
            String txt = sw.toString();
            if (txt.length() > 4200) {
                txt = txt.substring(0, 4200);
            }
            android.widget.TextView tv = new android.widget.TextView(this);
            tv.setText(txt);
            tv.setTextSize(9.5f);
            tv.setTypeface(android.graphics.Typeface.MONOSPACE);
            tv.setTextColor(0xFF241A1A);
            tv.setBackgroundColor(0xFFFDF3F2);
            tv.setPadding(dp(14), dp(64), dp(14), dp(14));
            tv.setTextIsSelectable(true);
            android.widget.ScrollView sv = new android.widget.ScrollView(this);
            sv.setBackgroundColor(0xFFFDF3F2);
            sv.addView(tv, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
            if (root != null) {
                View old = root.findViewWithTag("xc_fault");
                if (old != null) {
                    root.removeView(old);
                }
                sv.setTag("xc_fault");
                root.addView(sv, new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT));
                root.bringChildToFront(sv);
            }
        } catch (Throwable t2) {
            // 不崩
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        // v19 互斥: 面板窗口在前台时悬浮胶囊必须不存在 (永不双圈胶囊)
        // v352: 逐句兜底 —— 这里任何一句抛异常都会变成
        // "Unable to resume activity", Activity 在第一帧之前就死,
        // 表现就是 "面板打不开"。现在任一句失败只记异常 (繁项>最近异常
        // 可见), 其余照跑, 面板先出来再说。
        try {
            FloatCapsule.remove();
        } catch (Throwable t0) {
            PanelApp.noteCaught(t0);
            showFault(t0);
        }
        // v354: 面板回到前台必须可见 —— v19 的 "胶囊亮着就把面板 GONE"
        // 只在"正收成胶囊"那一刻成立; 一旦胶囊已清, 面板还留着 GONE,
        // 屏幕上就只剩一层遮罩 (表现: 悬浮胶囊在, 主页面板打不开)
        try {
            toCapsule = false;
            if (!panelHidden && panel != null) {
                panel.setVisibility(View.VISIBLE);
            }
        } catch (Throwable t5) {
            PanelApp.noteCaught(t5);
        }
        try {
            AppRepo.invalidate();
        } catch (Throwable t1) {
            PanelApp.noteCaught(t1);
            showFault(t1);
        }
        try {
            Palette.resetWallTint();
        } catch (Throwable t2) {
            PanelApp.noteCaught(t2);
            showFault(t2);
        }
        try {
            panel.refreshModel();
        } catch (Throwable t3) {
            PanelApp.noteCaught(t3);
            showFault(t3);
            try {
                panel.postInvalidate();
            } catch (Throwable t3b) {
                // 不崩
            }
        }
        try {
            hideSystemBars();
        } catch (Throwable t4) {
            PanelApp.noteCaught(t4);
            showFault(t4);
        }
    }

    /** v250: 一次性清除 RSS 遗留 (订阅表 / 缓存 / 图标 / 页项 / 名称覆盖) */
    private void purgeRssOnce() {
        if (Prefs.rb("dg_mig_v250_norss", false)) {
            return;
        }
        Prefs.setFlag("dg_mig_v250_norss");
        try {
            deleteSharedPreferences("xc_rss");
        } catch (Throwable t) {
            // 不崩
        }
        try {
            java.io.File d = new java.io.File(getFilesDir(), "xcrss");
            if (d.isDirectory()) {
                java.io.File[] fs = d.listFiles();
                if (fs != null) {
                    for (java.io.File one : fs) {
                        one.delete();
                    }
                }
                d.delete();
            }
        } catch (Throwable t) {
            // 不崩
        }
        try {
            for (int i = 0; i < Prefs.pageCount(); i++) {
                String v = Prefs.pageItems(i);
                if (v == null || v.indexOf("r:") < 0) {
                    continue;
                }
                StringBuilder sb = new StringBuilder();
                for (String ln : v.split("\n")) {
                    if (ln.startsWith("r:")) {
                        continue;
                    }
                    if (ln.length() == 0) {
                        continue;
                    }
                    if (sb.length() > 0) {
                        sb.append('\n');
                    }
                    sb.append(ln);
                }
                Prefs.pageItemsCommit(i, sb.toString());
            }
            // 名称覆盖/描述里属于 r: 项的一并清
            Prefs.removeByPrefix("dg_item_label_r:");
            Prefs.removeByPrefix("dg_item_desc_r:");
            AppRepo.invalidate();
        } catch (Throwable t) {
            // 不崩
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        // v317: 文本入口进来的面板不留后台 —— 压后台即收掉
        // v408: 例外 = 已经开出小窗: 面板任务要留着托住小窗, 不能 finish
        if (!windowKeep) {
            finishTextOnly();
        }
        // v19 互斥: 悬浮胶囊已亮出的场合, 面板窗口退后即不可再露出内容
        // (即使 finish 过渡未完成, 也不再出现面板在胶囊后露一圈的叠影)
        try {
            // v354: 仅"正收成悬浮胶囊"那一刻藏面板; 胶囊是上一轮残留
            // (前台服务托着进程, 胶囊可能跨会话还在) 时不许藏
            if (FloatCapsule.showing() && toCapsule) {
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
        resetTextSessionIfPanelIntent(intent);
        markTextEntryIfText(intent);
        handleProcessText(intent);
        handleShareIntent(intent);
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
                                        "已导入 {0} 项 (应用 {1} / 捷径 {2}), 图标 {3} 枚, 页色 {4} 页",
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
                Toast.makeText(this, LangKit.t("捷径数据为空"), Toast.LENGTH_SHORT).show();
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
            // v267: 与 添加窗口/捷径列表 同规 —— 目标页已满按空位顺延, 不再
            // 硬塞进目标页 (旧版只有本路径不看容量, 页1 满了也照塞, 排在
            // 后面的项反而被顺延到页5, 表现为 "同样添加, 一个进页1 一个跑走")
            int dst = page;
            try {
                dst = AppRepo.autoFlowPage(this, page, Prefs.matrixRows(),
                        Prefs.matrixCols());
            } catch (Throwable tDst) {
                dst = page;
            }
            String key = AppRepo.addCreatedShortcut(this, dst, name, launch,
                    bmp, iconRes);
            AppRepo.invalidate();
            if (key != null) {
                if (dst != page) {
                    Toast.makeText(this, LangKit.f("{0} 已满，已加入 {1}",
                            Prefs.pageName(page), Prefs.pageName(dst)),
                            Toast.LENGTH_LONG).show();
                } else {
                    Toast.makeText(this, LangKit.f("已添加 {0}", name),
                            Toast.LENGTH_SHORT).show();
                }
                if (dst == Prefs.curTab()) {
                    panel.highlightAdded(key);
                }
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
                Toast.makeText(this, LangKit.t("该捷径无法加入"), Toast.LENGTH_SHORT).show();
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
        // v303: 旋转后按新列宽重贴一次设定面板 (带宽依赖主面板宽, 旋转
        // 瞬间新旧不一, 不重贴就会与主面板错位/互换)
        relayoutSheetAfterDock();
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
                        relayoutSheetAfterDock();
                    }
                } catch (Throwable t) {
                    // 不崩
                }
            }
        });
    }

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
                toCapsule = true;
                FloatCapsule.show(getApplicationContext(),
                        Prefs.homePos(), Prefs.curTab());
                // v19: 胶囊亮出的同一帧把面板本体藏起, finish 过渡期间
                // 不再在胶囊后露出第二圈胶囊 (两圈胶囊根治)
                panel.setVisibility(View.GONE);
                Prefs.floatReopen(true);
                finishQuietly();
                return;
            } catch (Throwable t) {
                // 覆盖窗失败: 下面直接收起面板
            }
        }
        // v362: 没有「显示在其他应用上层」权限时没有胶囊可收, 也不再退成贴边
        // 折叠态 —— 点面板外面直接收起面板 (反馈: 未授权就该直接退出)
        finishQuietly();
    }

    private boolean landNoStatusBarHide() {
        try {
            return getResources().getConfiguration().orientation
                    == Configuration.ORIENTATION_LANDSCAPE;
        } catch (Throwable t) {
            return false;
        }
    }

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
            if (typing) {
                avail = rootH - top - ime - dp(8);
            } else if (inLandscape()) {
                // v89: 全屏横屏底部模式 = 对侧纵长窗纵向铺满
                // v99: 生效方位 (横屏侧栏互换出 底部排版 同口径)
                // v102: 横屏一律左右分栏 (与存储方位无关) —— 设定面板
                // 铺满左侧全高, 主面板让位到右缘
                avail = rootH - top;
            } else {
                // v53: 顶缘从布局参数推算 (弹窗键盘 insets 抖动不再误缩)
                int panelTop = panelTopEstimate();
                if (panelTop <= dp(1)) {
                    panelTop = Math.max(dp(180), rootH / 4);
                }
                avail = panelTop - top;
            }
            sheet.resizeToContent(
                    Math.max(dp(160), Math.min(avail, rootH - top)));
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
                                if (inLandscape()) {
                                    sheet.resize(root.getHeight()
                                            - t2);
                                    return;
                                }
                                int pt = panelTopEstimate();
                                if (pt <= dp(1)) {
                                    pt = Math.max(dp(180),
                                            root.getHeight() / 4);
                                }
                                sheet.resize(Math.max(dp(160),
                                        Math.min(pt - t2,
                                                root.getHeight() - t2)));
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

    private void askOverlayPermission() {
        try {
            if (Settings.canDrawOverlays(this)) {
                return;
            }
        } catch (Throwable t) {
            // 低于 6.0 恒可绘
        }
        // v417: 先讲清楚这是可选项 —— 不启用照样能用, 只是点面板外面
        // 不再收成悬浮胶囊, 直接收起面板
        try {
            new android.app.AlertDialog.Builder(this,
                    android.R.style.Theme_DeviceDefault_Dialog_NoActionBar)
                    .setTitle(LangKit.t("显示在其他应用上层"))
                    .setMessage(LangKit.t(
                            "不启用也没关系：面板照样能开、能点应用。只是点面板外面时，面板不会收成贴边的悬浮胶囊，而是直接收起。"))
                    .setPositiveButton(LangKit.t("去开启"),
                            new DialogInterface.OnClickListener() {
                                @Override
                                public void onClick(DialogInterface d, int w) {
                                    openOverlaySettings();
                                }
                            })
                    .setNegativeButton(LangKit.t("先不用"), null)
                    .show();
        } catch (Throwable t) {
            openOverlaySettings();
        }
    }

    /** 跳到系统的「显示在其他应用上层」页 */
    private void openOverlaySettings() {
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

    public void requestAddShortcut() {
        openAddPanel(Prefs.curTab());
    }

    private static boolean looksLikeUrl(String s) {
        if (s == null || s.length() < 4 || s.contains(" ") || s.contains("\n")) {
            return false;
        }
        int slash = s.indexOf('/');
        String host = slash >= 0 ? s.substring(0, slash) : s;
        return host.matches("[A-Za-z0-9.-]+\\.[A-Za-z]{2,}");
    }

    /**
     * v317: 文本入口判定 —— 选中文本调起舷窗时, 本次会话只走文本处理:
     * 主面板根视图藏起 (不闪一下面板), 处理完由 finishTextOnly 自行收掉
     */
    private void markTextEntryIfText(Intent intent) {
        try {
            if (root == null || intent == null) {
                return;
            }
            if (!Intent.ACTION_PROCESS_TEXT.equals(intent.getAction())) {
                return;
            }
            CharSequence cs = intent.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT);
            if (cs == null || cs.toString().trim().length() == 0) {
                return;
            }
            procOnly = true;
            hideIfTextEntry();
        } catch (Throwable t) {
            // 不崩
        }
    }

    /** v408: 面板被正常唤回 (非文本入口) 时, 把文本入口的隐身状态收掉 */
    private void resetTextSessionIfPanelIntent(Intent intent) {
        try {
            boolean isText = intent != null
                    && Intent.ACTION_PROCESS_TEXT.equals(intent.getAction());
            if (!isText && (procOnly || windowKeep)) {
                procOnly = false;
                windowKeep = false;
                if (root != null) {
                    root.setVisibility(View.VISIBLE);
                }
            }
        } catch (Throwable t) {
            // 不崩
        }
    }

    /** v317: 文本入口的会话里, 主面板恒不可见 (只剩 打开方式/提示) */
    private void hideIfTextEntry() {
        if (procOnly && root != null) {
            root.setVisibility(View.INVISIBLE);
        }
    }

    /** v317: 文本入口的会话收尾 —— 面板压后台/处理完即 finish */
    public void finishTextOnly() {
        if (procOnly) {
            finishQuietly();
        }
    }

    /** v376: 同一个分享 intent 只处理一次 (onCreate / onNewIntent 都会回调) */
    private android.content.Intent shareDone;

    /**
     * v376: 系统分享面板导入 —— 任意格式文件、链接都能从"分享"直接落到
     * 当前面板; 多个文件合成一个容器 (与面板容器同构) 放在面板上。
     */
    private void handleShareIntent(Intent intent) {
        try {
            if (intent == null) {
                return;
            }
            String act = intent.getAction();
            boolean one = Intent.ACTION_SEND.equals(act);
            boolean many = Intent.ACTION_SEND_MULTIPLE.equals(act);
            if (!one && !many) {
                return;
            }
            if (intent == shareDone) {
                return;
            }
            shareDone = intent;
            // ---- 收集文件 uri ----
            java.util.ArrayList<android.net.Uri> uris = new java.util.ArrayList<>();
            android.os.Parcelable extra = null;
            try {
                extra = intent.getParcelableExtra(Intent.EXTRA_STREAM);
            } catch (Throwable tP) {
                extra = null;
            }
            if (extra instanceof android.net.Uri) {
                uris.add((android.net.Uri) extra);
            } else if (extra instanceof java.util.List) {
                for (Object o : (java.util.List) extra) {
                    if (o instanceof android.net.Uri) {
                        uris.add((android.net.Uri) o);
                    }
                }
            }
            // v377: 有的分享方只填 ClipData 不填 EXTRA_STREAM, 再兜一次
            if (uris.isEmpty()) {
                try {
                    android.content.ClipData cd = intent.getClipData();
                    if (cd != null) {
                        for (int ci = 0; ci < cd.getItemCount(); ci++) {
                            android.net.Uri u = cd.getItemAt(ci) == null
                                    ? null : cd.getItemAt(ci).getUri();
                            if (u != null) {
                                uris.add(u);
                            }
                        }
                    }
                } catch (Throwable tC) {
                    // 忽略
                }
            }
            if (uris.isEmpty()) {
                try {
                    android.net.Uri d = intent.getData();
                    if (d != null && ("content".equals(d.getScheme())
                            || "file".equals(d.getScheme()))) {
                        uris.add(d);
                    }
                } catch (Throwable tD) {
                    // 忽略
                }
            }

            String text = "";
            try {
                CharSequence cs = intent.getCharSequenceExtra(Intent.EXTRA_TEXT);
                if (cs != null) {
                    text = cs.toString().trim();
                }
            } catch (Throwable tT) {
                text = "";
            }

            if (uris.isEmpty()) {
                // ---- 只有链接: 按网址本体进面板 ----
                String url = firstUrlIn(text);
                if (url == null) {
                    Toast.makeText(this, LangKit.t("分享的内容无法导入"),
                            Toast.LENGTH_SHORT).show();
                    return;
                }
                importSharedUrl(url);
                return;
            }

            // ---- 文件: 1 个直接放, 2 个以上收进一个容器 ----
            int rows = Prefs.matrixRows();
            int cols = Prefs.matrixCols();
            int dst = AppRepo.autoFlowPage(this, Prefs.curTab(), rows, cols);
            String folderKey = null;
            if (uris.size() >= 2) {
                try {
                    folderKey = AppRepo.createFolder(dst, LangKit.t("容器"));
                } catch (Throwable tF) {
                    folderKey = null;
                }
            }
            int ok = 0;
            for (android.net.Uri u : uris) {
                String key = addSharedFile(dst, u);
                if (key == null) {
                    continue;
                }
                ok++;
                if (folderKey != null) {
                    try {
                        AppRepo.moveIntoFolder(this, dst, folderKey, key, rows, cols);
                    } catch (Throwable tM) {
                        // 单个失败不影响其它项
                    }
                }
            }
            if (ok == 0) {
                Toast.makeText(this, LangKit.t("分享的内容无法导入"),
                        Toast.LENGTH_SHORT).show();
                return;
            }
            try {
                AppRepo.invalidate();
                if (Prefs.curTab() != dst) {
                    Prefs.curTab(dst);
                }
                panel.refreshModel();
                panel.requestRelayout();
            } catch (Throwable tR) {
                // 不崩
            }
            Toast.makeText(this,
                    folderKey != null
                            ? LangKit.f("已收进容器: {0} 个文件", ok)
                            : LangKit.f("已加入面板: {0}", ok),
                    Toast.LENGTH_SHORT).show();
        } catch (Throwable t) {
            reportFault(t);
        }
    }

    /** 分享文本里取第一个链接 (http/https/www 开头) */
    private String firstUrlIn(String text) {
        if (text == null || text.length() == 0) {
            return null;
        }
        for (String tok : text.split("[\\s\\n\\r\\t]+")) {
            String t = tok == null ? "" : tok.trim();
            while (t.endsWith(".") || t.endsWith(",") || t.endsWith(")")
                    || t.endsWith("。") || t.endsWith("，")) {
                t = t.substring(0, t.length() - 1);
            }
            if (t.startsWith("http://") || t.startsWith("https://")) {
                return t;
            }
            if (t.startsWith("www.")) {
                return "https://" + t;
            }
        }
        return null;
    }

    /** 一个分享进来的文件 = 面板上一个意图项 (ACTION_VIEW 打开原文件) */
    private String addSharedFile(int page, android.net.Uri uri) {
        try {
            if (uri == null) {
                return null;
            }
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
                name = "";
            }
            if (name == null || name.trim().length() == 0) {
                String seg = uri.getLastPathSegment();
                name = seg == null || seg.length() == 0
                        ? LangKit.t("文件") : seg;
            }
            String mime = null;
            try {
                mime = getContentResolver().getType(uri);
            } catch (Throwable tM) {
                mime = null;
            }
            if (mime == null || mime.length() == 0) {
                mime = "*/*";
            }
            // 长期读取授权: 成功则重启后也能打开; 失败不致命 (本次会话有效)
            try {
                if ("content".equals(uri.getScheme())) {
                    getContentResolver().takePersistableUriPermission(
                            uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
                }
            } catch (Throwable tPerm) {
                // 忽略
            }
            Intent view = new Intent(Intent.ACTION_VIEW);
            view.setDataAndType(uri, mime);
            view.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            // 名称走统一清污 (去掉 .mp3/.pdf 这类后缀)
            String label = AppRepo.cleanLabel(name);
            // v377: 走只做 addItem 的直落链 (addCreatedShortcut 取缩略图失败会
            // 整条返回 null, 真机上就表现为 "无法放置于面板")
            return AppRepo.addContentItem(this, page, label, view);
        } catch (Throwable t) {
            reportFault(t);
            return null;
        }
    }

    /** 分享进来的链接 = 面板上一条网址项 (本体归一并抓身份) */
    private void importSharedUrl(String raw) {
        try {
            String u = AppRepo.stripTracking(raw);
            u = AppRepo.siteOrigin(u);
            String name = AppRepo.defaultWebName(u);
            final String key = "w:" + name.replace('|', '/') + "|" + u;
            int dst = AppRepo.autoFlowPage(this, Prefs.curTab(),
                    Prefs.matrixRows(), Prefs.matrixCols());
            boolean ok = AppRepo.addItem(this, dst, key,
                    Prefs.matrixRows(), Prefs.matrixCols());
            AppRepo.invalidate();
            panel.refreshModel();
            Toast.makeText(this,
                    ok ? LangKit.f("已导入到舷窗: {0}", name)
                            : LangKit.t("该网址已在列表中"),
                    Toast.LENGTH_SHORT).show();
            final String url = u;
            AppRepo.fetchWebIdentityAsync(this, key, url, new Runnable() {
                @Override
                public void run() {
                    try {
                        panel.refreshModel();
                    } catch (Throwable t) {
                        // 不崩
                    }
                }
            });
        } catch (Throwable t) {
            reportFault(t);
        }
    }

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
                        // v317: 识别出捷径后不再亮出主页面板 (只留 全屏/
                        // 小窗 打开方式); 文本入口的会话藏面板, 挑完即走
                        hideIfTextEntry();
                        return;
                    }
                    Toast.makeText(this, LangKit.t("不是链接, 无法导入"), Toast.LENGTH_SHORT).show();
                    finishTextOnly();
                    return;
                }
            }
            // v62: 精简网址 —— 剥追踪参数/尾斜杠后入库与抓取 (启动链同剥)
            s = AppRepo.stripTracking(s);
            // v363: 深链 (站内文章/详情页, 带路径) 不再归一到本体建快捷键,
            // 而是作为书签收进书签栈 —— 反馈 "在 36氪 里选一篇文章再识别,
            // 识别成主站了"; 只有真正的网站本体才进主页面板
            if (!AppRepo.isSiteRootUrl(s)) {
                String bmName = AppRepo.defaultWebName(s);
                String bmKey = "w:" + bmName.replace('|', '/') + "|" + s;
                boolean fresh = AppRepo.addBookmark(this, bmKey);
                Toast.makeText(this,
                        fresh ? LangKit.f("已加入书签: {0}", bmName)
                                : LangKit.f("已在书签中: {0}", bmName),
                        Toast.LENGTH_SHORT).show();
                AppRepo.invalidate();
                refreshBookmarksIfOpen();
                final String bk = bmKey;
                final String bu = s;
                AppRepo.fetchWebIdentityAsync(this, bk, bu, new Runnable() {
                    @Override
                    public void run() {
                        try {
                            refreshBookmarksIfOpen();
                            panel.refreshModel();
                        } catch (Throwable t) {
                            // 不崩
                        }
                    }
                });
                finishTextOnly();
                return;
            }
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
                // v406: 已存在的项也要把名字纠正成页面真名
                AppRepo.retitleWebAsync(this, key, s, new Runnable() {
                    @Override
                    public void run() {
                        try {
                            panel.refreshModel();
                        } catch (Throwable t) {
                            // 不崩
                        }
                    }
                });
                finishTextOnly();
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
                finishTextOnly();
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
            // v317: 文本入口的会话到这就结束了, 面板自行收掉
            finishTextOnly();
        } catch (Throwable t) {
            Toast.makeText(this, LangKit.t("导入失败"), Toast.LENGTH_SHORT).show();
            finishTextOnly();
        }
    }

    /** v408: 把容器内的项 (可嵌套) 摊平进候选池 */
    private void addFolderKids(AppRepo.Item it, ArrayList<AppRepo.Item> pool,
                               java.util.HashSet<String> seen, int depth) {
        if (it == null || it.kind != AppRepo.KIND_FOLDER || depth > 3
                || it.key == null) {
            return;
        }
        List<AppRepo.Item> kids = null;
        try {
            kids = AppRepo.folderItems(this, it.key);
        } catch (Throwable t) {
            kids = null;
        }
        if (kids == null) {
            return;
        }
        for (AppRepo.Item k : kids) {
            if (k == null) {
                continue;
            }
            String lb = AppRepo.liveLabelOf(k);
            if (lb != null && lb.length() > 0
                    && seen.add(k.key + "\u0001" + lb)) {
                pool.add(k);
            }
            addFolderKids(k, pool, seen, depth + 1);
        }
    }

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
                        if (lb != null && lb.length() > 0
                                && seen.add(it.key + "\u0001" + lb)) {
                            pool.add(it);
                        }
                        // v408: 容器里的项也能被名字锁定 —— 原来只枚举面板
                        // 顶层格, 收进容器的捷径/文件/网址选不中
                        addFolderKids(it, pool, seen, 0);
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
            // v411: 只识别出一项也走同一块壁纸取色面板 (点击全屏 / 长按小窗)
            showPickThenOpen(picks);
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    /** v410: 同名项列表 —— 自绘一块面板 (底色同主页面板: 页色+壁纸取色+
     *  底图档, 同一明度), 只列图标与名称; 点击 = 全屏, 长按 = 小窗 */
    private void showPickThenOpen(final ArrayList<AppRepo.Item> picks) {
        // v317: 文本入口的会话里, 面板根视图让位给 同名项面板
        hideIfTextEntry();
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
            // 底色与主页面板同式: 页色 + 壁纸取色 + 该页底图档, 同一明度
            int page = 0;
            int pc = Palette.PAGE_COLORS[0];
            int rc = Palette.REF_PURPLE;
            BaseMapDrawable bmd = null;
            try {
                page = Prefs.curTab();
                pc = Prefs.pageColor(this, page);
                rc = PanelRoot.rightColorOf(this, pc, page);
                bmd = new BaseMapDrawable(pc, rc, dp(20));
                bmd.setContext(this);
                // v411: 去掉页色渐变区 —— 整块只有壁纸取色
                bmd.setSolidRight(true);
                bmd.setTheme(Prefs.effThemeMode(page));
                bmd.setSolidStyle(Prefs.effSolidTheme(page));
                bmd.setExtent(Prefs.effGradExtent(page));
                bmd.setMirrorZones(Prefs.homePos() == 2);
                bmd.setAlpha(Math.round(255f * Prefs.panelAlpha()));
            } catch (Throwable tB) {
                bmd = null;
            }
            int ink = Palette.labelOnBase(bmd != null ? bmd.effectiveRight() : rc);

            final android.app.Dialog dlg = new android.app.Dialog(this,
                    android.R.style.Theme_Translucent_NoTitleBar);
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            if (bmd != null) {
                card.setBackground(bmd);
            } else {
                android.graphics.drawable.GradientDrawable bg =
                        new android.graphics.drawable.GradientDrawable();
                bg.setColor((pc & 0x00FFFFFF) | 0xF2000000);
                bg.setCornerRadius(dp(20));
                card.setBackground(bg);
            }
            card.setPadding(0, dp(8), 0, dp(8));

            ScrollView sc = new ScrollView(this);
            sc.setVerticalScrollBarEnabled(false);
            sc.setClipChildren(false);
            LinearLayout list = new LinearLayout(this);
            list.setOrientation(LinearLayout.VERTICAL);
            for (int i = 0; i < show.size(); i++) {
                final AppRepo.Item pick = show.get(i);
                LinearLayout row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(dp(20), dp(8), dp(20), dp(8));
                ImageView iv = new ImageView(this);
                // v414: 图标底板 = 该项所在分页的页色 (与主页面板同式)
                android.graphics.drawable.Drawable d = null;
                int is2 = dp(48);
                try {
                    is2 = Math.round((dp(48) + (dp(66) - dp(48))
                            * Prefs.ratioIcon() / 100f));
                } catch (Throwable tR) {
                    is2 = dp(48);
                }
                try {
                    d = pickIconOnPage(pick, is2);
                } catch (Throwable tI) {
                    d = null;
                }
                if (d == null) {
                    try {
                        d = AppRepo.iconFor(this, pick, Prefs.iconStyle());
                    } catch (Throwable tI2) {
                        d = null;
                    }
                }
                iv.setImageDrawable(d);
                iv.setClickable(false);
                // v413: 图标尺寸跟主页面板一致 (48..66dp 按图标滑杆)
                int is = is2;
                row.addView(iv, new LinearLayout.LayoutParams(is, is));
                TextView tv = new TextView(this);
                tv.setText(names.get(i));
                // v413: 名称字号同主页面板 (9..20sp 按名称滑杆)
                float nsp = 16f;
                try {
                    nsp = 9 + (20 - 9) * Prefs.ratioName() / 100f;
                } catch (Throwable tR2) {
                    nsp = 16f;
                }
                tv.setTextSize(nsp);
                tv.setSingleLine(true);
                tv.setEllipsize(android.text.TextUtils.TruncateAt.END);
                tv.setIncludeFontPadding(false);
                tv.setTextColor(ink);
                tv.setClickable(false);
                tv.setTypeface(FontKit.current(this));
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                lp.leftMargin = dp(14);
                row.addView(tv, lp);
                LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT);
                rlp.topMargin = dp(2);
                list.addView(row, rlp);
                row.setClickable(true);
                row.setFocusable(true);
                row.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        // v412: 容器项 = 保留这块面板, 直接在面板上开容器窗口
                        if (pick.kind == AppRepo.KIND_FOLDER) {
                            openContainerOnPanel(pick);
                            return;
                        }
                        try {
                            dlg.dismiss();
                        } catch (Throwable tD) {
                            // 不崩
                        }
                        launchItemMode(pick, false);
                    }
                });
                row.setOnLongClickListener(new View.OnLongClickListener() {
                    @Override
                    public boolean onLongClick(View v) {
                        if (pick.kind == AppRepo.KIND_FOLDER) {
                            openContainerOnPanel(pick);
                            return true;
                        }
                        // v414: 先摘掉弹窗窗口, 下一帧再起小窗 —— 同一事务里
                        // 摘窗 + 加窗会撞句柄, 小窗起来立刻被收掉 (前台一闪)
                        if (procOnly) {
                            windowKeep = true;
                        }
                        try {
                            dlg.dismiss();
                        } catch (Throwable tD) {
                            // 不崩
                        }
                        final AppRepo.Item ff = pick;
                        new android.os.Handler(android.os.Looper.getMainLooper())
                                .postDelayed(new Runnable() {
                            @Override
                            public void run() {
                                launchFreeformPick(ff);
                            }
                        }, 140);
                        return true;
                    }
                });
            }
            sc.addView(list, new android.widget.FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
            // v412: 纵向长度随结果行数走 —— 不给权重, 内容多高面板多高
            card.addView(sc, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));

            dlg.setContentView(card);
            android.view.Window w = dlg.getWindow();
            if (w != null) {
                w.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0));
                w.addFlags(android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND);
                android.view.WindowManager.LayoutParams wlp = w.getAttributes();
                wlp.dimAmount = 0.35f;
                w.setAttributes(wlp);
            }
            dlg.show();
            if (w != null) {
                int sw = getResources().getDisplayMetrics().widthPixels;
                int sh = getResources().getDisplayMetrics().heightPixels;
                int wpx = Math.min(Math.round(sw * 0.62f), dp(420));
                int maxH = Math.round(sh * 0.66f);
                card.measure(View.MeasureSpec.makeMeasureSpec(wpx,
                                View.MeasureSpec.EXACTLY),
                        View.MeasureSpec.makeMeasureSpec(maxH,
                                View.MeasureSpec.AT_MOST));
                // v413: 不再留最小高度底盘 —— 一行就是一行高
                int hpx = Math.min(card.getMeasuredHeight(), maxH);
                w.setLayout(wpx, hpx);
            }
        } catch (Throwable t) {
            // 不崩
        }
    }

    /** v412: 文本入口里选中的是容器 —— 面板不让位, 直接把容器窗口开在面板上 */
    private void openContainerOnPanel(AppRepo.Item folder) {
        try {
            // v414: 不再把面板根视图拉出来 (文本会话里只会露一条黑底);
            // 容器窗口直接压在这块同名项面板上
            if (panel != null) {
                panel.grid().openFolderItem(folder);
            }
        } catch (Throwable t) {
            // 不崩
        }
    }

    /** v414: 弹窗里长按起小窗 —— 面板不压后台 (后台里刚起的小窗会被
     *  一起收掉), 失败回落全屏启动 */
    private void launchFreeformPick(AppRepo.Item it) {
        try {
            if (it == null) {
                return;
            }
            boolean ok = false;
            try {
                ok = it.kind == AppRepo.KIND_WEB
                        ? Freeform.openUrl(this, AppRepo.webLaunchUrlOf(it))
                        : Freeform.openItem(this, it);
            } catch (Throwable tF) {
                ok = false;
            }
            if (!ok) {
                AppRepo.launchItem(this, it);
            }
        } catch (Throwable t) {
            // 不崩
        }
    }

    /** v414: 该项所在分页号 (顶层项或容器内项; 都没找到 = 当前页) */
    private int pageIndexOf(AppRepo.Item it) {
        try {
            if (it == null || it.key == null) {
                return Prefs.curTab();
            }
            int rows = 0;
            int cols = 0;
            try {
                rows = Prefs.matrixRows();
                cols = Prefs.matrixCols();
            } catch (Throwable tR) {
                rows = 0;
                cols = 0;
            }
            int n = Prefs.pageCount();
            for (int p = 0; p < n; p++) {
                java.util.List<AppRepo.Item> l = null;
                try {
                    l = AppRepo.pageItems(this, p, rows, cols);
                } catch (Throwable tP) {
                    l = null;
                }
                if (l == null) {
                    continue;
                }
                for (AppRepo.Item x : l) {
                    if (x == null) {
                        continue;
                    }
                    if (it.key.equals(x.key)) {
                        return p;
                    }
                    if (x.kind == AppRepo.KIND_FOLDER && x.key != null) {
                        java.util.List<AppRepo.Item> kids = null;
                        try {
                            kids = AppRepo.folderItems(this, x.key);
                        } catch (Throwable tK) {
                            kids = null;
                        }
                        if (kids != null) {
                            for (AppRepo.Item k : kids) {
                                if (k != null && it.key.equals(k.key)) {
                                    return p;
                                }
                            }
                        }
                    }
                }
            }
        } catch (Throwable t) {
            // 不崩
        }
        return Prefs.curTab();
    }

    /** v415: 弹窗行图标 —— 直接走主页面板同一条合成链 (底板页色 =
     *  该项所在页, 蒙形/纹路/前景字或前景图标一并按面板口径画出)。
     *  做法: 合成期间把 当前页 暂设成该项所在页, 画完立刻还原。 */
    private android.graphics.drawable.Drawable pickIconOnPage(AppRepo.Item it,
                                                              int px) {
        int pg = -1;
        int old = -1;
        try {
            pg = pageIndexOf(it);
            old = Prefs.curTab();
            if (pg != old) {
                Prefs.curTab(pg);
            }
            android.graphics.drawable.Drawable d = AppRepo.iconFor(this, it,
                    Prefs.iconStyle(), 0, 0, 1, 1);
            if (d == null) {
                d = AppRepo.rawAppIcon(this, it);
            }
            return d;
        } catch (Throwable t) {
            return null;
        } finally {
            try {
                if (old >= 0 && pg >= 0 && old != pg) {
                    Prefs.curTab(old);
                }
            } catch (Throwable tR) {
                // 不崩
            }
        }
    }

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
            try {
                // 现口径: 网址按 URL 走, 其余交给 Freeform 统一解析清单
                ok = it.kind == AppRepo.KIND_WEB
                        ? Freeform.openUrl(this, AppRepo.webLaunchUrlOf(it))
                        : Freeform.openItem(this, it);
            } catch (Throwable tF) {
                ok = false;
            }
            if (!ok) {
                // v130: 兜底全屏启动 = 面板让位 (finish, 标准口径)
                AppRepo.launchItem(this, it);
                finishQuietly();
            } else {
                // v130: 小窗落定 → 面板退到后台而不销毁 (反馈 "不要模仿
                // search evo, 全屏应用不应被 重载/缩放")
                // v408: 文本入口会话同样不能销毁 __
                if (procOnly) {
                    windowKeep = true;
                }
                hideBehind();
            }
        } catch (Throwable t) {
            // 不崩
        }
    }


    private int dp(float v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }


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
            // v356: 撤销 v349 的"暂收/转回竖屏亮回" —— 用户要求回退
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





    public void floatAwayFromLaunch() {
        try {
            if (Prefs.homePos() != 0) {
                enterFloating();
                return;
            }
        } catch (Throwable unused) {
        }
        finishQuietly();
    }

    public void floatAfterSmallWindow() {
        try {
            if (Prefs.homePos() != 0) {
                enterFloating();
                return;
            }
        } catch (Throwable unused) {
        }
        hideBehind();
    }

    public void showOpenWayDialog(final AppRepo.Item item, boolean z) {
        // v317: 文本入口的会话里, 面板根视图让位给 打开方式 弹窗
        hideIfTextEntry();
        Drawable drawable;
        boolean z2;
        try {
            String liveLabelOf = AppRepo.liveLabelOf(item);
            if (liveLabelOf == null || liveLabelOf.length() == 0) {
                liveLabelOf = item.pkg != null ? item.pkg : item.key;
            }
            try {
                drawable = AppRepo.iconFor(this, item, Prefs.iconStyle());
            } catch (Throwable unused) {
                drawable = null;
            }
            LinearLayout linearLayout = new LinearLayout(this);
            linearLayout.setOrientation(0);
            linearLayout.setGravity(16);
            linearLayout.setPadding(dp(16.0f), dp(10.0f), dp(16.0f), dp(10.0f));
            ImageView imageView = new ImageView(this);
            imageView.setImageDrawable(drawable);
            int dp = dp(40.0f);
            linearLayout.addView(imageView, new LinearLayout.LayoutParams(dp, dp));
            TextView textView = new TextView(this);
            textView.setText(liveLabelOf);
            textView.setTextSize(17.0f);
            textView.setSingleLine(true);
            textView.setEllipsize(TextUtils.TruncateAt.END);
            textView.setIncludeFontPadding(false);
            LinearLayout.LayoutParams layoutParams = new LinearLayout.LayoutParams(0, -2, 1.0f);
            layoutParams.leftMargin = dp(12.0f);
            textView.setLayoutParams(layoutParams);
            linearLayout.addView(textView);
            TextView textView2 = new TextView(this);
            textView2.setText(LangKit.t("选择打开方式"));
            textView2.setTextSize(12.0f);
            LinearLayout.LayoutParams layoutParams2 = new LinearLayout.LayoutParams(-2, -2);
            layoutParams2.leftMargin = dp(8.0f);
            textView2.setLayoutParams(layoutParams2);
            linearLayout.addView(textView2);
            AlertDialog create = new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_NoActionBar).setCustomTitle(linearLayout).setAdapter(Palette.dialogListAdapter(this, new String[]{LangKit.t("全屏打开"), LangKit.t("小窗打开")}), new DialogInterface.OnClickListener() { // from class: com.xianchuang.PanelActivity.17
                @Override // android.content.DialogInterface.OnClickListener
                public void onClick(DialogInterface dialogInterface, int i) {
                    try {
                        dialogInterface.dismiss();
                    } catch (Throwable unused2) {
                    }
                    PanelActivity.this.launchItemMode(item, i == 1);
                }
            }).setNegativeButton(LangKit.t("取消"), (DialogInterface.OnClickListener) null).create();
            create.show();
            try {
                z2 = Palette.isDialogDark(create);
            } catch (Throwable unused2) {
                z2 = false;
            }
            textView.setTextColor(z2 ? -854535 : -15328995);
            textView.setTypeface(FontKit.current(this), 1);
            textView2.setTextColor(z2 ? -1712130567 : -1978263267);
            textView2.setTypeface(FontKit.current(this));
        } catch (Throwable unused3) {
            Toast.makeText(this, LangKit.t("打开失败"), 0).show();
        }
    }

    public void requestPickFontFor(String str) {
        requestPickFontFor(str, null);
    }

    public void requestPickFontFor(String str, String str2) {
        this.pendingFontPkg = str;
        this.pendingFontText = str2;
        pickFont(REQ_FONT_FG);
    }

    public void openSettings() {
        int max;
        int paddingTop = this.root.getPaddingTop();
        // v407: 先拍下列表位置, 再做展开/沉底等重排 —— 退出编辑态回到
        // 进设定面板时所在的那一行 (原来在这里拍得太晚, 重排已把滚动清零)
        try {
            this.panel.captureGridPos();
        } catch (Throwable unused0) {
        }
        FloatCapsule.remove();
        if (Prefs.homePos() != 0) {
            this.panel.setFloating(false);
            applyFloatingWindow();
            this.panel.expandSide();
            this.panel.setSinkForSheet(sheetSinkMode());
        }
        try {
            this.panel.setElevation(dp(6.0f));
        } catch (Throwable unused) {
        }
        if (this.panelHidden) {
            max = (this.root.getHeight() - paddingTop) - dp(8.0f);
        } else if (Prefs.homePos() == 0) {
            max = Math.max(dp(220.0f), (panelTopEstimate() - paddingTop) - dp(8.0f));
        } else {
            max = Math.max(dp(180.0f), (panelTopEstimate() - paddingTop) - dp(8.0f));
        }
        this.sheet.open(Math.max(dp(180.0f), max));
        this.panel.setEditMode(true);
        this.panel.setSinkForSheet(sheetSinkMode());
        applySheetWidth();
        relayoutSheetAfterDock();
        resizeSheetForPanelTop();
    }
}
