package com.xianchuang;

import android.app.Activity;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.PixelFormat;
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
 *   注: 反射拉起系统快捷设置在部分 ROM 会令系统界面崩溃, 已移除。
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
    /** 侧栏设定面板开启时的悬浮 "+" (面板右上角黄区) */
    private android.widget.TextView floatPlus;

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

    /** v40: 屏幕点是否落在设定面板内 (应用/页签拖入删除热区) */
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

    /** v40: 拖动划入设定面板的删除提示 (跟随手指的小红签) */
    public void showDragDelete(boolean show, float rawX, float rawY) {
        try {
            if (show) {
                if (dragDeleteHint == null) {
                    dragDeleteHint = Widgets.text(this, "删除", 13,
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

    /** 拖动结束统一收镜 (endDrag 调) */
    public void hideDragLoupe() {
        showDragLoupe(false, 0, 0, -1);
    }

    /** v40: "笔" 符号入口 —— 修改当前页名称/页色 (弹窗与设定面板同源) */
    public void openPageEditDialogs(final int page) {
        try {
            String[] items = {"改名", "页色"};
            new android.app.AlertDialog.Builder(this,
                    android.R.style.Theme_DeviceDefault_Dialog_NoActionBar)
                    .setTitle(Prefs.pageName(page))
                    .setItems(items, new android.content.DialogInterface.OnClickListener() {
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
                    .setNegativeButton("取消", null)
                    .show();
        } catch (Throwable t) {
            Toast.makeText(this, "无法打开页编辑", Toast.LENGTH_SHORT).show();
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
        // 隐藏状态栏 (全屏), 导航栏透明
        getWindow().setFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN,
                WindowManager.LayoutParams.FLAG_FULLSCREEN);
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

        // 面板外屏幕变暗蒙版 (透明窗口下系统 dim 无效, 根层自绘);
        // 与窗口同步闪现 (无过渡动画, 与参照底包一致)
        scrim = new View(this);
        scrim.setBackgroundColor(0x00000000);
        scrim.setClickable(false);
        scrim.setAlpha(1f);
        root.addView(scrim, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));

        root.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            @Override
            public WindowInsets onApplyWindowInsets(View v, WindowInsets ins) {
                int bottom = ins.getSystemWindowInsetBottom();
                // v46: 全面屏显示 —— 不再按状态栏 inset 顶推内容, 面板/
                // 设定面板铺到屏幕物理边缘 (状态栏隐藏; 不留黑边)
                v.setPadding(0, 0, 0, 0);
                imeBottom = bottom;
                applyInputState();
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
                    // v21: 侧栏只有 展开 / 悬浮 两态 —— 点屏幕边缘立即进入
                    // 悬浮 (半露胶囊), 不再有 "先收成窄条" 的折叠态
                    enterFloating();
                    return;
                }
                finishQuietly();
            }
        });
        // 侧栏模式: 与屏幕共存, 不压暗整屏 (只保留面板本体)
        try {
            if (Prefs.homePos() != 0) {
                scrim.setBackgroundColor(0x00000000);
            }
        } catch (Throwable t) {
            // 不崩
        }

        panel = new PanelRoot(this);
        FrameLayout.LayoutParams plp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                Math.round(getResources().getDisplayMetrics().heightPixels * 0.25f),
                Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        root.addView(panel, plp);
        panel.applyOutline();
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
                panel.setPlusSuppressed(false);
                showFloatPlus(false);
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

        if (!Prefs.firstLaunchDone()) {
            Prefs.firstLaunchDone(true);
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
        boolean overlay = false;
        try {
            overlay = Settings.canDrawOverlays(this);
        } catch (Throwable t) {
            overlay = false;
        }
        if (overlay) {
            try {
                FloatCapsule.show(getApplicationContext(),
                        Prefs.homePos() == 1, Prefs.curTab());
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
            Toast.makeText(this, "授予悬浮窗权限后, 面板可收成胶囊并让出屏幕",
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
    static final class FloatCapsule extends FrameLayout {
        private static FloatCapsule active;
        private static WindowManager wm;

        final boolean left;
        int page;
        final LinearLayout pillCol;

        FloatCapsule(android.content.Context c, boolean leftSide, int pageIdx) {
            super(c);
            left = leftSide;
            page = pageIdx;
            pillCol = new LinearLayout(c);
            pillCol.setOrientation(LinearLayout.VERTICAL);
            pillCol.setGravity(Gravity.CENTER_VERTICAL);
            addView(pillCol, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    Gravity.CENTER_VERTICAL));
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

        /** 半露胶囊宽 (窗口宽 = 胶囊出露的一半) */
        private int railW() {
            return dp(30);
        }

        /** 页签签 (v20 半露胶囊: 贴屏侧平直, 屏内侧全弧; 页色底, 当前页白环) */
        private View dockPill(final int i) {
            TextView t = new TextView(getContext());
            t.setText("");
            t.setContentDescription(Prefs.pageName(i));
            android.graphics.drawable.GradientDrawable g =
                    new android.graphics.drawable.GradientDrawable();
            float rr = dp(13);
            if (left) {
                // 屏幕左缘: 弧在右 (朝屏内, 贴屏侧平直 = 半露)
                g.setCornerRadii(new float[]{0, 0, rr, rr, rr, rr, 0, 0});
            } else {
                // 屏幕右缘: 弧在左 (朝屏内)
                g.setCornerRadii(new float[]{rr, rr, 0, 0, 0, 0, rr, rr});
            }
            g.setColor(Prefs.pageColor(getContext(), i));
            if (i == page) {
                g.setStroke(dp(2), 0xAAFFFFFF);
            }
            t.setBackground(g);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(26));
            lp.topMargin = dp(4);
            lp.bottomMargin = dp(4);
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

        /** 显示悬浮胶囊 (半露折叠态; 先移除旧实例) */
        static void show(android.content.Context app, boolean leftSide,
                         int pageIdx) {
            remove();
            try {
                wm = (WindowManager) app.getSystemService(
                        android.content.Context.WINDOW_SERVICE);
                FloatCapsule v = new FloatCapsule(app, leftSide, pageIdx);
                WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                        v.railW(), v.collapsedH(),
                        Build.VERSION.SDK_INT >= 26
                                ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                                : WindowManager.LayoutParams.TYPE_PHONE,
                        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                                | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                                | WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH,
                        android.graphics.PixelFormat.TRANSLUCENT);
                lp.gravity = (leftSide ? Gravity.LEFT : Gravity.RIGHT)
                        | Gravity.CENTER_VERTICAL;
                lp.x = 0;
                lp.y = 0;
                v.rebuildPills();
                wm.addView(v, lp);
                active = v;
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
    /** 隐藏状态栏 (全屏沉浸, 状态栏不再显示), 导航栏保持透明 */
    private void hideSystemBars() {
        try {
            int flags = View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                    | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                    | View.SYSTEM_UI_FLAG_FULLSCREEN
                    | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                    | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                    | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY;
            root.setSystemUiVisibility(flags);
            getWindow().getDecorView().setSystemUiVisibility(flags);
        } catch (Throwable t) {
            // 旧系统忽略
        }
        // API 30+: WindowInsetsController 真沉浸 (状态栏/导航栏全隐, 手势临时显示)
        if (Build.VERSION.SDK_INT >= 30) {
            try {
                getWindow().setDecorFitsSystemWindows(false);
                android.view.WindowInsetsController ctl =
                        getWindow().getInsetsController();
                if (ctl != null) {
                    ctl.hide(android.view.WindowInsets.Type.statusBars()
                            | android.view.WindowInsets.Type.navigationBars());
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
                // v47: 轮盘设定面板展开到上部 62% (下部留满尺寸沉底轮盘)
                avail = Math.max(dp(220), Math.round(rootH * 0.62f));
            } else if (typing) {
                avail = rootH - top - ime - dp(8);
            } else {
                int panelTop = panel.getTop();
                if (panelTop <= dp(1)) {
                    panelTop = Math.max(dp(180), rootH / 4);
                }
                avail = panelTop - top - dp(8);
            }
            sheet.resize(Math.max(dp(160), Math.min(avail, rootH - top)));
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
                                    // v47: 轮盘设定面板上部 62% (下部留轮盘)
                                    sheet.resize(Math.max(dp(160),
                                            Math.round(root.getHeight() * 0.62f)));
                                } else {
                                    int pt = panel.getTop();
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
            Toast.makeText(this, "无法打开文件选择器", Toast.LENGTH_SHORT).show();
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
            Toast.makeText(this, "无法打开文件选择器", Toast.LENGTH_SHORT).show();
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
            Toast.makeText(this, "无法打开文件选择器", Toast.LENGTH_SHORT).show();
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
            Toast.makeText(this, "无法打开文件选择器", Toast.LENGTH_SHORT).show();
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
            Toast.makeText(this, "无法打开文件选择器", Toast.LENGTH_SHORT).show();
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
                    Toast.makeText(this, "不是链接, 无法导入", Toast.LENGTH_SHORT).show();
                    return;
                }
            }
            String name = AppRepo.defaultWebName(s);
            String key = "w:" + name.replace('|', '/') + "|" + s;
            AppRepo.addItem(this, Prefs.curTab(), key,
                    Prefs.matrixRows(), Prefs.matrixCols());
            AppRepo.invalidate();
            panel.refreshModel();
            Toast.makeText(this, "已导入到舷窗: " + name, Toast.LENGTH_SHORT).show();
            // v39: 后台抓取该网站 描述 (meta description, 无则 <title>)
            // + 图标 (页面 icon link -> /favicon.ico -> 谷歌 s2 镜像),
            // 描述显示在名称下; 落盘后自动刷新
            final PanelActivity act = this;
            AppRepo.fetchWebIdentityAsync(this, key, s, new Runnable() {
                @Override
                public void run() {
                    try {
                        act.panel.refreshModel();
                        Toast.makeText(act, "已识别网站描述",
                                Toast.LENGTH_SHORT).show();
                    } catch (Throwable t) {
                        // 不崩
                    }
                }
            });
        } catch (Throwable t) {
            Toast.makeText(this, "导入失败", Toast.LENGTH_SHORT).show();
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
            // 侧栏: 保持应用栏展开不折叠; 设定面板放在应用栏上方红框区
            panel.setFloating(false);
            applyFloatingWindow();
            panel.expandSide();
            // v38: 设定面板展开时面板暂沉入侧底部 (纵向下移到底部),
            // 展开范围扩大到几乎整屏; 关闭时恢复居中
            panel.setSinkForSheet(true);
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
            // v47: 轮盘设定面板展开到上部 62% (对应红框区域), 下部留给
            // 满尺寸沉底轮盘; 不再全幅遮住轮盘, 也不再缩小
            avail = Math.max(dp(220), Math.round(root.getHeight() * 0.62f));
        } else if (panelHidden) {
            avail = root.getHeight() - top - dp(8);
        } else if (Prefs.homePos() == 0) {
            // 底部模式: 设定面板只占主面板之上, 不覆盖主面板
            avail = Math.max(dp(220), panel.getTop() - top - dp(8));
        } else {
            // 侧栏模式: 设定面板在展开应用栏之上 (红框区), 不遮挡应用栏
            avail = Math.max(dp(180), panel.getTop() - top - dp(8));
        }
        sheet.open(Math.max(dp(180), avail));
        applySheetWidth();
        panel.setEditMode(true);
        // v40: 轮盘引擎下打开设定面板 —— 轮盘沉到设定面板下方 (不再整屏
        // 铺开被面板盖住上半圈); 关闭设定面板由 onSheetClosed 复位
        try {
            if (Prefs.engineMode() == 1) {
                panel.setSinkForSheet(true);
                if (!wheelSinkHook) {
                    wheelSinkHook = true;
                    sheet.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
                        @Override
                        public void onLayoutChange(View v, int l, int t, int r,
                                                    int b, int ol, int ot,
                                                    int or2, int ob) {
                            updateWheelSinkTop();
                        }
                    });
                }
                updateWheelSinkTop();
                root.post(new Runnable() {
                    @Override
                    public void run() {
                        updateWheelSinkTop();
                    }
                });
            }
        } catch (Throwable tW) {
            // 不崩
        }
        // v21: 侧栏/轮盘设定面板都不再显示悬浮 "+" (轮盘模式下它曾落到
        // 屏幕右上角; 侧栏模式下它曾从分页栏上层移到应用列表)
        showFloatPlus(false);
        // 侧栏展开后面板顶缘可能尚未布局完成: 布局后按实际顶缘重算设定面板高度
        if (Prefs.homePos() != 0) {
            root.post(new Runnable() {
                @Override
                public void run() {
                    try {
                        if (sheet != null && sheet.isOpen()) {
                            int t = root.getPaddingTop();
                            int avail2 = Math.max(dp(180), panel.getTop() - t - dp(8));
                            sheet.resize(avail2);
                        }
                    } catch (Throwable t) {
                        // 不崩
                    }
                }
            });
        }
    }

    /** v45: 轮盘沉底位置 = 设定面板底缘 (布局/键盘变化后重算) */
    private void updateWheelSinkTop() {
        try {
            if (Prefs.engineMode() != 1 || sheet == null || !sheet.isOpen()) {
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

    /** 设定面板宽度/贴边 (v13): 侧栏 = 贴窄条旁 (不遮挡分页栏); 底部 = 全宽 */
    private void applySheetWidth() {
        try {
            int w = getResources().getDisplayMetrics().widthPixels;
            if (Prefs.homePos() != 0) {
                // 侧栏设定面板: 位于展开应用栏上方, 横向满宽 (红框区)
                sheet.setSheetWidth(ViewGroup.LayoutParams.MATCH_PARENT,
                        Gravity.CENTER_HORIZONTAL, 0, 0);
            } else {
                sheet.setSheetWidth(ViewGroup.LayoutParams.MATCH_PARENT,
                        Gravity.CENTER_HORIZONTAL, 0, 0);
            }
        } catch (Throwable t) {
            // 不崩
        }
    }

    /** 悬浮 "+" (侧栏设定面板开启时, 面板右上角黄区) */
    private void showFloatPlus(boolean show) {
        try {
            if (show) {
                if (floatPlus == null) {
                    floatPlus = Widgets.text(this, "+", 24, Color.WHITE, true);
                    floatPlus.setGravity(Gravity.CENTER);
                    floatPlus.setTextSize(26);
                    android.graphics.drawable.GradientDrawable g =
                            new android.graphics.drawable.GradientDrawable();
                    g.setColor(0xFF3F86D6);
                    g.setCornerRadius(dp(23));
                    floatPlus.setBackground(g);
                    floatPlus.setElevation(dp(24));
                    floatPlus.setOnClickListener(new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            openAddPanel(Prefs.curTab());
                        }
                    });
                    root.addView(floatPlus, new FrameLayout.LayoutParams(
                            dp(46), dp(46), Gravity.TOP | Gravity.LEFT));
                }
                floatPlus.setVisibility(View.VISIBLE);
                floatPlus.bringToFront();
                root.post(new Runnable() {
                    @Override
                    public void run() {
                        try {
                            int x;
                            if (Prefs.homePos() == 1) {
                                x = panel.getRight() + dp(8);
                            } else {
                                x = panel.getLeft() - dp(54);
                            }
                            x = Math.max(0, Math.min(root.getWidth() - dp(46), x));
                            int y = Math.max(dp(4), panel.getTop() + dp(8));
                            floatPlus.setX(x);
                            floatPlus.setY(y);
                            floatPlus.bringToFront();
                        } catch (Throwable t) {
                            // 不崩
                        }
                    }
                });
            } else if (floatPlus != null) {
                floatPlus.setVisibility(View.GONE);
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
            showFloatPlus(false);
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
                    Toast.makeText(PanelActivity.this, "列表刷新失败: " + t,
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
                        i = Intent.createChooser(i, "创建快捷方式");
                    }
                    startActivityForResult(i, REQ_CREATE_SHORTCUT);
                } catch (Throwable t) {
                    Toast.makeText(PanelActivity.this,
                            "无法打开创建快捷方式入口", Toast.LENGTH_SHORT).show();
                }
            }
        }, page);
        root.addView(addPanel, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        // 侧栏模式: 添加窗口贴窄条旁变窄, 不遮挡分页栏 (v13)
        try {
            if (Prefs.homePos() != 0) {
                int w = getResources().getDisplayMetrics().widthPixels;
                int railW = panel.sideRailWidthPx();
                int gap = dp(12);
                int sheetW = Math.max(dp(200), w - railW - gap * 2);
                addPanel.setSheetSide(sheetW,
                        Prefs.homePos() == 1 ? Gravity.END : Gravity.START, gap);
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
        // 添加窗口关闭: 侧栏设定面板仍开着时恢复悬浮 "+"
        try {
            if (sheet != null && sheet.isOpen() && Prefs.homePos() != 0) {
                showFloatPlus(true);
            }
        } catch (Throwable t) {
            // 不崩
        }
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

    // ---------- v36 小窗断言 (应用列表长按两次开小窗不退主页面板) ----------
    // 根源: 部分 ROM 的小窗模式, 对已在前台的小窗任务再次携带 freeform
    // 选项启动 (或小窗模式整体切换) 会把弹层主页面板一并压到后台 ——
    // 视频现象 = 第二次长按后只剩壁纸与小窗。对策: 小窗启动时挂起断言
    // (3 秒内有效); 期间面板若 onStop (被压到后台), 600ms 后原位拉回。
    // 面板被 finish (用户点外部/返回主动关) 不回拉 —— 尊重用户关闭。
    private static final android.os.Handler sFfWatch =
            new android.os.Handler(android.os.Looper.getMainLooper());
    private static boolean sFfArmed;

    /** 小窗启动挂起断言 (AppGridView.launch 的 freeform 分支调用) */
    public void noteFreeformLaunch() {
        sFfArmed = true;
        sFfWatch.removeCallbacksAndMessages(null);
        sFfWatch.postDelayed(new Runnable() {
            @Override
            public void run() {
                sFfArmed = false;          // 3s 未 onStop = 面板未被收, 撤防
            }
        }, 3000);
    }

    @Override
    protected void onStop() {
        super.onStop();
        if (!sFfArmed) {
            return;
        }
        sFfArmed = false;
        sFfWatch.removeCallbacksAndMessages(null);
        sFfWatch.postDelayed(new Runnable() {
            @Override
            public void run() {
                try {
                    if (isFinishing() || isDestroyed() || hasWindowFocus()) {
                        return;            // 用户主动关 / 已回前台: 不处理
                    }
                    // 面板仍存活但被压到后台: 原位带回 (singleTask 直上前台)
                    Intent i = new Intent(PanelActivity.this,
                            PanelActivity.class);
                    i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                            | Intent.FLAG_ACTIVITY_SINGLE_TOP
                            | Intent.FLAG_ACTIVITY_NO_ANIMATION);
                    startActivity(i);
                    overridePendingTransition(0, 0);
                } catch (Throwable t) {
                    // 不崩
                }
            }
        }, 600);
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        // ASSIST 再触发 = 面板已在前台: 保持现状; 移除悬浮胶囊
        FloatCapsule.remove();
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
                    Toast.makeText(this, "备份失败: 无法写入", Toast.LENGTH_SHORT).show();
                    return;
                }
                os.write(json.getBytes(java.nio.charset.Charset.forName("UTF-8")));
                os.flush();
                os.close();
                Toast.makeText(this, "已备份 (含图标)", Toast.LENGTH_SHORT).show();
            } catch (Throwable t) {
                Toast.makeText(this, "备份失败: " + t.getMessage(), Toast.LENGTH_SHORT).show();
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
                    Toast.makeText(this, "恢复失败: 无法读取", Toast.LENGTH_SHORT).show();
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
                Toast.makeText(this, "已恢复 " + k + " 项 (含图标与设定)",
                        Toast.LENGTH_SHORT).show();
            } catch (Throwable t) {
                Toast.makeText(this, "恢复失败: " + t.getMessage(), Toast.LENGTH_SHORT).show();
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
                    Toast.makeText(this, "旧档无法读取", Toast.LENGTH_SHORT).show();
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
                Toast.makeText(this, "正在解析旧档…", Toast.LENGTH_SHORT).show();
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
                                            "不是可识别的旧启动器备份 (需 gzip 压缩 XML 档)",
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
                                String msg = "已导入 " + (r.apps + r.shortcuts)
                                        + " 项 (应用 " + r.apps + " / 快捷方式 "
                                        + r.shortcuts + "), 图标 " + r.icons
                                        + " 枚, 页色 " + r.pages + " 页";
                                if (r.skipped > 0) {
                                    msg += ", 跳过 " + r.skipped + " 项";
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
                Toast.makeText(this, "导入失败: " + t.getMessage(),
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
                    Toast.makeText(this, "图片无法读取", Toast.LENGTH_SHORT).show();
                    return;
                }
                java.io.File f = new java.io.File(getFilesDir(), "solid_bg.png");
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
                if (pendingPickScope >= 0) {
                    Prefs.pgSolidImage(pendingPickScope, f.getAbsolutePath());
                    Prefs.pgSolidTheme(pendingPickScope, 7);
                } else {
                    Prefs.solidImage(f.getAbsolutePath());
                    Prefs.solidTheme(7);
                }
                AppRepo.invalidate();
                panel.refreshModel();
                if (sheet != null && sheet.isOpen()) {
                    sheet.refresh();
                }
                Toast.makeText(this, "已设为自设底图", Toast.LENGTH_SHORT).show();
            } catch (Throwable t) {
                Toast.makeText(this, "图片读取失败: " + t.getMessage(),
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
            Toast.makeText(this, "正在转换前景…", Toast.LENGTH_SHORT).show();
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
                            throw new IllegalStateException("流不可读");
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
                                        "图片无法识别为前景", Toast.LENGTH_SHORT).show();
                                return;
                            }
                            if (fk.length() > 0) {
                                Prefs.foreground(fk, SvgKit.encode('s', out));
                            }
                            AppRepo.invalidate();
                            panel.refreshModel();
                            Toast.makeText(PanelActivity.this, "已设为前景",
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
                Toast.makeText(this, "已导入字体并切换", Toast.LENGTH_SHORT).show();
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
                Toast.makeText(this, "已导入并设为文本前景", Toast.LENGTH_SHORT).show();
            } else {
                Toast.makeText(this, "字体文件无法读取", Toast.LENGTH_SHORT).show();
            }
        }
    }

    @Override
    public void onRequestPermissionsResult(int req, String[] perms, int[] results) {
        super.onRequestPermissionsResult(req, perms, results);
        if (req == REQ_STORAGE) {
            boolean ok = results != null && results.length > 0
                    && results[0] == android.content.pm.PackageManager.PERMISSION_GRANTED;
            Toast.makeText(this, ok ? "已授权, 请再次点击 备份" : "未授权, 无法写入 Download",
                    Toast.LENGTH_SHORT).show();
        }
    }

    /** 创建协议快捷方式回执: 意图 + 名 + 图标 -> 落当前页 + 网格高亮 (与参照一致) */
    private void handleCreatedShortcut(Intent data) {
        try {
            android.os.Bundle ext = data.getExtras();
            if (ext == null) {
                Toast.makeText(this, "快捷方式数据为空", Toast.LENGTH_SHORT).show();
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
                Toast.makeText(this, "已添加 " + name, Toast.LENGTH_SHORT).show();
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
                Toast.makeText(this, "该快捷方式无法加入", Toast.LENGTH_SHORT).show();
            }
            if (addPanel != null) {
                addPanel.dismiss();
            }
        } catch (Throwable t) {
            Toast.makeText(this, "添加失败", Toast.LENGTH_SHORT).show();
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
        // v42: 取消竖屏锁定 —— 横屏打开舷窗不再把整屏转为竖排; 旋转后按新
        // 尺寸重排 (configChanges 已声明 orientation, 不重建 Activity);
        // uiMode 变化同样重排
        panel.setRootHeight(root.getHeight() - root.getPaddingTop());
        panel.requestRelayout();
        if (sheet.isOpen()) {
            openSettings();
        }
    }
}
