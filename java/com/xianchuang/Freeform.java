package com.xianchuang;

import android.app.ActivityOptions;
import android.content.Context;
import android.content.Intent;
import android.graphics.Rect;
import android.os.Bundle;

/**
 * 小窗 (freeform) 启动 (舷窗移植 v28 启动链, 全公开 API):
 *   ActivityOptions.makeBasic() + setLaunchBounds(62% 宽 x 66% 高, 左上停靠)
 *   -> toBundle() 直写 "android.activity.windowingMode"=5 (FREEFORM 序列化键)
 *   -> startActivity(intent, bundle); 失败逐级降级为普通启动。
 * v38: 每次长按都携带 freeform 选项 —— v36 的 FF_DONE 复用策略导致
 *   第二次起长按走普通启动 (小窗不生效), 与真实反馈相反。面板被 ROM
 *   小窗切换压入后台由 v36 断言 (onStop 600ms 原位拉回) 兑底, 不再
 *   用牺牲小窗选项换取面板驻留。
 */
public final class Freeform {

    private static final String KEY_WINDOWING_MODE = "android.activity.windowingMode";
    private static final int WINDOWING_MODE_FREEFORM = 5;

    private Freeform() {
    }

    /** 目标包名 (openIntent 推断; 网页/无组件意图 = null) */
    private static String pkgOf(Intent i) {
        if (i == null) {
            return null;
        }
        if (i.getPackage() != null && i.getPackage().length() > 0) {
            return i.getPackage();
        }
        if (i.getComponent() != null) {
            return i.getComponent().getPackageName();
        }
        return null;
    }

    public static boolean open(Context ctx, String pkg) {
        try {
            if (ctx == null || pkg == null) {
                return false;
            }
            Intent i = ctx.getPackageManager().getLaunchIntentForPackage(pkg);
            if (i != null) {
                if (i.getPackage() == null || i.getPackage().length() == 0) {
                    i.setPackage(pkg);
                }
                return openIntent(ctx, i);
            }
        } catch (Throwable t) {
            // 降级
        }
        return false;
    }

    public static boolean openIntent(Context ctx, Intent src) {
        if (ctx == null || src == null) {
            return false;
        }
        try {
            Intent base = new Intent(src);
            // 与历史小窗链同旗标: NEW_TASK | SINGLE_TOP | CLEAR_WHEN_TASK_RESET
            base.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                    | Intent.FLAG_ACTIVITY_SINGLE_TOP
                    | Intent.FLAG_ACTIVITY_CLEAR_WHEN_TASK_RESET);
            // v38: 每次长按恒先尝试完整 freeform 选项 (窗口模式 5 + 边界);
            // 已在 freeform 的任务再次携带选项 = 系统按边界复位/带回小窗,
            // 面板若被压入后台由 v36 断言原位拉回。
            try {
                ActivityOptions ao = ActivityOptions.makeBasic();
                ao.setLaunchBounds(launchBounds(ctx));
                Bundle b = ao.toBundle();
                if (b != null) {
                    b.putInt(KEY_WINDOWING_MODE, WINDOWING_MODE_FREEFORM);
                    ctx.startActivity(base, b);
                    return true;
                }
            } catch (Throwable t) {
                // 下一级
            }
            // 第 2 级: 普通 NEW_TASK 带回 (ROM 不支持 freeform 时兜底;
            // 长按恒有响应)
            ctx.startActivity(base);
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    /** 小窗几何: 62% 宽 x 66% 高, 左缘 3%, 顶留 8% (多窗共占同一左区) */
    public static Rect launchBounds(Context ctx) {
        android.util.DisplayMetrics dm = ctx.getResources().getDisplayMetrics();
        int w = dm.widthPixels;
        int h = dm.heightPixels;
        int bw = Math.round(w * 0.62f);
        int bh = Math.round(h * 0.66f);
        int l = Math.round(w * 0.03f);
        int t0 = Math.round(h * 0.08f);
        return new Rect(l, t0, l + bw, t0 + bh);
    }
}
