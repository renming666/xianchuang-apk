package com.xianchuang;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.view.View;
import java.io.InputStream;

/**
 * 节气盘底 (v73): 二十四节气轮盘底图 —— 恢复 assets/term/01..24.webp
 * (720x720, 斜向渐变 + 柔光晕 + 母题柔影 + 细颗粒 + 暗角, 由
 * scripts/gen_terms_v62.py 生成), 按反馈取消 v66 起的程序化绘制,
 * 图像观感回退到旧 assets 版。
 *
 * v72 曾保留的 NAMES_EN/nameEnOf 二十四节气英文名代码保留 (不再
 * 用于滑块显示, v73 已按澄清回退「中文 · English」对照)。
 *
 * v63 缓存与解码管线 (轮盘引擎下滑动节气滑块 崩溃/ANR 的第三轮修复):
 * - v62 曾修 两处 (拖动重建风暴 / 单张缓存逐出即 recycle), 真机仍崩:
 *   主线程同步解码 720x720 webp 是残留根因 —— 转动/过渡逐帧
 *   termBitmapOf(t0/t1), 每个新节气序都要在主线程解码一次 (数十毫秒),
 *   快速拖转 + 双视图 (主屏轮盘/设定面板预览) 交替索引时主线程被解码
 *   淹没, 表现为 卡顿、"已拦截异常"、无响应 (ANR);
 * - 现改为 后台单线程池异步解码: 缓存命中 = 同帧返回; 未命中 = 立即
 *   返回 null (调用方画 纯色盘底垫层), 解码完成后 主线程逐个
 *   invalidate 已注册消费者 (Wheel/WheelPanel), 图像下一帧自然补上 ——
 *   主线程零解码, 崩溃/ANR 路径彻底拆除;
 * - 仅当 缓存全空 (进程首次使用节气底图) 时同步解码一次当前节气
 *   (首帧即有图, 避免开面板瞬间整块纯色闪一下), 之后恒异步;
 * - 真 LRU: LinkedHashMap(accessOrder=true) + removeEldestEntry (6 张,
 *   约 12MB), 逐出靠 GC (不手动 recycle, 杜绝 recycled-bitmap 竞态);
 * - 消费者注册: register(View) 挂 detach 自动注销 (不泄漏窗口)。
 */
public final class TermArt {

    /** 二十四节气名 (顺序 = assets 编号 - 1) */
    public static final String[] NAMES = {
            "立春", "雨水", "惊蛰", "春分", "清明", "谷雨",
            "立夏", "小满", "芒种", "夏至", "小暑", "大暑",
            "立秋", "处暑", "白露", "秋分", "寒露", "霜降",
            "立冬", "小雪", "大雪", "冬至", "小寒", "大寒"
    };

    public static final int COUNT = 24;

    /** 二十四节气英文名 (v72 引入, v73 起保留代码不用于显示) */
    public static final String[] NAMES_EN = {
            "Beginning of Spring", "Rain Water", "Awakening of Insects",
            "Spring Equinox", "Pure Brightness", "Grain Rain",
            "Beginning of Summer", "Grain Buds", "Grain in Ear",
            "Summer Solstice", "Minor Heat", "Major Heat",
            "Beginning of Autumn", "End of Heat", "White Dew",
            "Autumn Equinox", "Cold Dew", "Frost's Descent",
            "Beginning of Winter", "Minor Snow", "Major Snow",
            "Winter Solstice", "Minor Cold", "Major Cold"
    };

    /** 真 LRU 位图缓存 (访问序; 6 张驻留约 12MB; 不手动 recycle) */
    private static final java.util.LinkedHashMap<Integer, Bitmap> CACHE =
            new java.util.LinkedHashMap<Integer, Bitmap>(16, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(
                        java.util.Map.Entry<Integer, Bitmap> e) {
                    return size() > 6;
                }
            };

    /** 排队中/解码中的节气序 (防同序重复入队) */
    private static final java.util.HashSet<Integer> PENDING =
            new java.util.HashSet<Integer>();

    /** 后台解码线程池 (单线程, 解码天然串行) */
    private static final java.util.concurrent.ExecutorService POOL =
            java.util.concurrent.Executors.newSingleThreadExecutor();

    /** 失效消费者 (主屏轮盘/设定面板预览; 仅主线程增删) */
    private static final java.util.ArrayList<View> CONSUMERS =
            new java.util.ArrayList<View>();

    private TermArt() {
    }

    public static int clamp(int idx) {
        return idx < 0 ? 0 : (idx >= COUNT ? COUNT - 1 : idx);
    }

    /** 节气名 (v74: 经 LangKit 按语言出文 —— 日文和名/英文译名) */
    public static String nameOf(int idx) {
        return LangKit.t(NAMES[clamp(idx)]);
    }

    /** 节气英文名 (v72 引入; v73 起保留, 不再用于滑块显示) */
    public static String nameEnOf(int idx) {
        return NAMES_EN[clamp(idx)];
    }

    /** 节气名首字 (划块分段符号用) */
    public static String glyphOf(int idx) {
        String n = nameOf(idx);
        return n.length() > 0 ? n.substring(0, 1) : "·";
    }

    /** 注册失效消费者 (onDraw 取节气底图的视图); detach 自动注销 */
    public static void register(View v) {
        if (v == null) {
            return;
        }
        try {
            if (!CONSUMERS.contains(v)) {
                CONSUMERS.add(v);
            }
            v.addOnAttachStateChangeListener(
                    new View.OnAttachStateChangeListener() {
                        @Override
                        public void onViewAttachedToWindow(View v2) {
                            // 保留注册
                        }

                        @Override
                        public void onViewDetachedFromWindow(View v2) {
                            unregister(v2);
                        }
                    });
        } catch (Throwable t) {
            // 不崩
        }
    }

    /** 注销消费者 ( detach 自动; 手动调用亦安全) */
    public static void unregister(View v) {
        try {
            CONSUMERS.remove(v);
        } catch (Throwable t) {
            // 不崩
        }
    }

    /** 解码完成 → 主线程逐个 invalidate 消费者 (图像下一帧补上) */
    private static void postInvalidateConsumers() {
        try {
            new android.os.Handler(android.os.Looper.getMainLooper())
                    .post(new Runnable() {
                        @Override
                        public void run() {
                            for (int i = 0; i < CONSUMERS.size(); i++) {
                                try {
                                    CONSUMERS.get(i).invalidate();
                                } catch (Throwable t) {
                                    // 不崩
                                }
                            }
                        }
                    });
        } catch (Throwable t) {
            // 不崩
        }
    }

    /**
     * 节气底图 (assets/term/NN.webp): 缓存命中 = 同帧返回; 未命中 =
     * 触发后台异步解码并返回 null (调用方画 纯色盘底垫层, 解码完成后
     * 消费者被 invalidate 补绘); 缓存全空 = 同步解码一次 (首帧即有图)。
     * 失败返回 null。
     */
    public static Bitmap bitmap(Context c, int idx) {
        int i = clamp(idx);
        Bitmap hit;
        synchronized (CACHE) {
            hit = CACHE.get(i);
        }
        if (hit != null && !hit.isRecycled()) {
            return hit;
        }
        if (CACHE.isEmpty()) {
            // 进程首次使用: 同步解码一次当前节气 (首帧即有图);
            // 之后恒异步 (主线程零解码)
            Bitmap b = decodeSync(c, i);
            if (b != null) {
                synchronized (CACHE) {
                    CACHE.put(i, b);
                }
                return b;
            }
            return null;
        }
        decodeAsync(c, i);
        return null;
    }

    /** 异步入队 (同序去重; 线程池串行解码) */
    private static void decodeAsync(final Context c, final int i) {
        boolean added;
        synchronized (PENDING) {
            added = PENDING.add(i);
        }
        if (!added) {
            return;
        }
        POOL.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    Bitmap b = decodeSync(c, i);
                    if (b != null) {
                        synchronized (CACHE) {
                            CACHE.put(i, b);
                        }
                    }
                } catch (Throwable t) {
                    // 缺图/异常回落 null (调用方绘纯色盘)
                } finally {
                    synchronized (PENDING) {
                        PENDING.remove(i);
                    }
                    postInvalidateConsumers();
                }
            }
        });
    }

    /** 同步解码 (仅 首次 prime 与 后台线程调用) */
    private static Bitmap decodeSync(Context c, int idx) {
        InputStream in = null;
        try {
            in = c.getAssets().open(String.format(
                    java.util.Locale.US, "term/%02d.webp", idx + 1));
            return BitmapFactory.decodeStream(in);
        } catch (Throwable t) {
            return null;
        } finally {
            try {
                if (in != null) {
                    in.close();
                }
            } catch (Throwable t2) {
                // 不崩
            }
        }
    }
}
