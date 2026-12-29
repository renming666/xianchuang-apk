package com.xianchuang;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.DashPathEffect;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PathEffect;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.text.Layout;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * 舷窗设定面板自绘控件 (v11):
 * - DualTrackSlider: 20 点分段轨道 (左右两端点向内贴滑杆边缘), 滑块 = 宽长圆杆
 *   (宽度盖住所在圆点, 相邻两点紧挨滑杆两侧边缘);
 * - TabBar: 页签栏 + 滑动指针 (无水花);
 * - SmearMask: 选中选项框 = 参照抹痕 1:1 (浅色模式淡蓝云团 / 深色模式深蓝云团
 *   + #5698C3 粗外环);
 * - HomeBlock / NameBlock: 方位预览 (灰框恒色正方体 / 蓝块 = 图标位, 虚线 = 名称);
 * - WrenchView: 扳手符号 (编辑态 "+" 位); PreviewChip: 色域 / 底色 预览芯片;
 * - SegRow: 多段选择; DashBar / DashLineH: 虚线隔离。
 */
public final class Widgets {

    private Widgets() {
    }

    /** 参照主蓝 (外环 / 方位蓝条 / 页签指针) */
    public static final int REF_BLUE = 0xFF5698C3;
    /** 参照灰框 (方位预览正方体) */
    public static final int REF_FRAME = 0xFF9AA3AD;

    // ================= 16 节分段滑杆 =================

    public static final int SLIDER_SEGS = 20;

    /** 滑杆点数 (v77 七轮: 20 -> 16, 首尾两点向内贴滑杆两侧边缘) */
    public static final int SLIDER_DOTS = 16;

    /**
     * 20 节分段滑杆 (每节 5%):
     * - 左段杆面 = 壁纸取色, 右段杆面 = 系统主题色 (均对面板底色做最小对比度校正);
     * - 20 点: 首尾两点自轨道两缘向内缩进 (滑块宽 = 点距, 滑块恒盖住所在点,
     *   相邻两点紧挨滑块两侧);
     * - 滑块 = 竖向宽圆杆 (壁纸色 + 描边, 触碰变白), 恒绘制。
     */
    public static final class DualTrackSlider extends View {

        private float progress = 0.6f;
        private int leftColor = 0xFF832FFB;
        private int rightColor = 0xFFE3E6EA;
        private int outline = 0x80808080;
        private OnProgress listener;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rf = new RectF();
        private final RectF rf2 = new RectF();
        private boolean touching;
        /** v262: 本次按下是否已通知过 (抬手时补一次 fromUser=false, 供"拖动
         *  结束才出弹幕"用; 程序设定值走的 setProgress(fire=false) 不触发) */
        private boolean dragNotified;
        /** 拖动触觉: 上次吸附圆点序 (跨点振动一次, v25) */
        private int lastDot = -1;

        public interface OnProgress {
            void onProgress(float v, boolean fromUser);
        }

        public DualTrackSlider(Context c) {
            super(c);
            setLayerType(LAYER_TYPE_SOFTWARE, null);
        }

        public void setProgress(float v, boolean fire) {
            // 存取均吸附到圆点点位 (19 段): 滑块中心恒正对圆点圆心 (载入/拖动一致)
            float q = Math.round(Math.max(0f, Math.min(1f, v))
                    * (SLIDER_DOTS - 1)) / (float) (SLIDER_DOTS - 1);
            progress = q;
            invalidate();
            if (fire && listener != null) {
                listener.onProgress(progress, false);
            }
        }

        public float getProgress() {
            return progress;
        }

        /**
         * left = 左段杆面色 (壁纸取色), right = 右段杆面色 (系统主题色),
         * card = 面板底色 (用于对比度校正与描边色)。
         */
        public void setColors(int left, int right, int card) {
            leftColor = ensureContrast(left, card, 0.22f);
            rightColor = ensureContrast(right, card, 0.16f);
            int edge = Palette.fgOn(card);
            outline = Palette.withAlpha(edge, 0x70);
            invalidate();
        }

        /** 与底色亮度差不足时向相反方向推开 (恒可辨) */
        public static int ensureContrast(int color, int bg, float minDiff) {
            float lb = Palette.luminance(bg);
            float lc = Palette.luminance(color);
            if (Math.abs(lc - lb) >= minDiff) {
                return color | 0xFF000000;
            }
            boolean lighten = lb < 0.5f;
            int out = color;
            for (int i = 0; i < 12; i++) {
                out = lighten ? Palette.lighten(out, 0.10f) : Palette.deepen(out, 0.86f, 0.9f);
                lc = Palette.luminance(out);
                if (Math.abs(lc - lb) >= minDiff) {
                    break;
                }
            }
            return out | 0xFF000000;
        }

        public void setListener(OnProgress l) {
            listener = l;
        }

        private float trackHalf() {
            return Math.max(6f, getHeight() * 0.14f);
        }

        private float padX() {
            return trackHalf() * 1.8f;
        }

        /** 圆点内缩 (首尾两点向内贴滑杆两侧边缘) */
        private float dotInset(float span) {
            float thumb0 = span / (SLIDER_DOTS - 1);
            return thumb0 * 0.5f + dp(getContext(), 2.5f);
        }

        @Override
        protected void onDraw(Canvas c) {
            float w = getWidth();
            float h = getHeight();
            float rad = trackHalf();
            float cy = h / 2f;
            float tx0 = padX();
            float tx1 = w - padX();
            float span = Math.max(1, tx1 - tx0);
            float inset = dotInset(span);
            float dSpan = Math.max(1, span - inset * 2);
            float split = tx0 + inset + dSpan * progress;
            float stroke = Math.max(1.5f, rad * 0.16f);
            // 外描边 (整条轨道)
            p.setStyle(Paint.Style.FILL);
            p.setColor(outline);
            rf.set(tx0 - stroke, cy - rad - stroke, tx1 + stroke, cy + rad + stroke);
            c.drawRoundRect(rf, rad + stroke, rad + stroke, p);
            // 右段杆面 = 系统主题色 (完整轨道)
            p.setColor(rightColor);
            rf.set(tx0, cy - rad, tx1, cy + rad);
            c.drawRoundRect(rf, rad, rad, p);
            // 左段杆面 = 壁纸取色 (实心至滑块)
            // v405: 滑块滑到最左 (progress = 0) 时左段仍要填色 —— 之前用
            // progress > 0.001f 兜掉整段, 滑块左边剩一截没色的杆头 (反馈
            // "即便把滑块滑到最左侧, 滑块左边滑杆应该填充颜色")。现恒画,
            // 末端保底 rad*2 宽, 杆头恒是左段色。
            p.setColor(leftColor);
            rf2.set(tx0, cy - rad, Math.max(tx0 + rad * 2, split), cy + rad);
            c.drawRoundRect(rf2, rad, rad, p);
            if (split - tx0 > rad * 2) {
                rf2.set(tx0 + rad, cy - rad, split, cy + rad);
                c.drawRect(rf2, p);
            }
            // 16 个点 (v77 七轮: 20 -> 16; 滑块右侧点 = 壁纸取色填充,
            // 左侧点 = 壁纸色上的可读前景墨)
            float dotR = Math.max(1.6f, rad * 0.28f);
            int dotCol = Palette.fgOn(leftColor);
            for (int i = 0; i < SLIDER_DOTS; i++) {
                float x = tx0 + inset + dSpan * i / (float) (SLIDER_DOTS - 1);
                // v77 七轮: 滑块右侧圆点用壁纸色 (leftColor) 填充
                boolean rightOfThumb = i > progress * (SLIDER_DOTS - 1) + 0.5f;
                p.setColor(rightOfThumb ? leftColor : dotCol);
                p.setAlpha(0xE0);
                c.drawCircle(x, cy, dotR, p);
                p.setAlpha(255);
            }
            // 滑块 = 竖向宽圆杆: 宽 = 点距 - 点径, 恒盖住所在点 (相邻两点贴其两缘)
            float pitch = dSpan / (float) (SLIDER_DOTS - 1);
            float tw = Math.max(dp(getContext(), 13f),
                    Math.min(dp(getContext(), 26f), pitch - dotR * 2f - dp(getContext(), 1f)));
            float th = Math.min(h - 6f, Math.max(rad * 4.6f, dp(getContext(), 30)));
            p.setColor(touching ? Color.WHITE : leftColor);
            rf.set(split - tw / 2, cy - th / 2, split + tw / 2, cy + th / 2);
            c.drawRoundRect(rf, tw / 2f, tw / 2f, p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(Math.max(1.5f, rad * 0.22f));
            p.setColor(outline);
            c.drawRoundRect(rf, tw / 2f, tw / 2f, p);
            p.setStyle(Paint.Style.FILL);
        }

        @Override
        public boolean onTouchEvent(MotionEvent ev) {
            float w = getWidth();
            float tx0 = padX();
            float tx1 = w - padX();
            float span = Math.max(1, tx1 - tx0);
            float inset = dotInset(span);
            float v = (ev.getX() - tx0 - inset) / Math.max(1, span - inset * 2);
            // 吸附到圆点点位 (19 段): 滑块中心恒对准圆点中心, 不停在两点半途
            v = Math.round(v * (SLIDER_DOTS - 1)) / (float) (SLIDER_DOTS - 1);
            v = Math.max(0f, Math.min(1f, v));
            switch (ev.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    touching = true;
                    dragNotified = true;
                    lastDot = Math.round(v * (SLIDER_DOTS - 1));
                    getParent().requestDisallowInterceptTouchEvent(true);
                    setProgress(v, false);
                    // 触觉反馈: 按下滑杆轻振一下 (v25)
                    performHapticFeedback(
                            android.view.HapticFeedbackConstants.CLOCK_TICK);
                    if (listener != null) {
                        listener.onProgress(progress, true);
                    }
                    return true;
                case MotionEvent.ACTION_MOVE:
                    setProgress(v, false);
                    // 触觉反馈: 吸附点变化 (跨过圆点) 时轻振 (v25)
                    int dot = Math.round(progress * (SLIDER_DOTS - 1));
                    if (dot != lastDot) {
                        lastDot = dot;
                        performHapticFeedback(
                                android.view.HapticFeedbackConstants.CLOCK_TICK);
                    }
                    if (listener != null) {
                        listener.onProgress(progress, true);
                    }
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    touching = false;
                    invalidate();
                    // v262: 抬手补一次 fromUser=false —— 调用侧据此认定
                    // "拖动已停止", 竖排弹幕只在此刻打出
                    if (dragNotified) {
                        dragNotified = false;
                        if (listener != null) {
                            listener.onProgress(progress, false);
                        }
                    }
                    return true;
                default:
                    return true;
            }
        }
    }

    // ================= 页签栏 (指针, 无水花) =================

    /** 页签栏: 选中项下方滑动指针 (260ms); 点击切换页签 (无水花, 与参照一致) */
    public static final class TabBar extends View {

        public interface OnTab {
            void onTab(int idx, boolean fromUser);
        }

        private final String[] names;
        private int sel;
        private int fg;
        private int sub;
        private int accent;
        private float pointerX;        // 指针中心 (动画值)
        private float pointerFrom;
        private float pointerTo;
        private float animT = 1f;
        private ValueAnimator pointerAnim;
        private OnTab listener;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rf = new RectF();
        private final float textSp;
        /** v45: 竖排 (设定面板左侧栏; 三页签纵向排列 + 圆角线框) */
        private final boolean vertical;
        /** v136: 牌匾形制 —— 设定面板三面板名 (金书深木), 添加入口不启用 */


        public TabBar(Context c, String[] tabs, int cur, int fgColor,
                      int subColor, int accentColor) {
            this(c, tabs, cur, fgColor, subColor, accentColor, false);
        }

        public TabBar(Context c, String[] tabs, int cur, int fgColor,
                      int subColor, int accentColor, boolean vertical) {
            super(c);
            names = tabs;
            sel = cur;
            fg = fgColor;
            sub = subColor;
            accent = accentColor;
            textSp = 16f;
            pointerX = -1;
            this.vertical = vertical;
        }

        public void setOnTab(OnTab l) {
            listener = l;
        }

        public void setColors(int fgColor, int subColor, int accentColor) {
            fg = fgColor;
            sub = subColor;
            accent = accentColor;
            invalidate();
        }

        public void select(int idx, boolean animate) {
            if (idx < 0 || idx >= names.length) {
                return;
            }
            sel = idx;
            requestPointer(animate);
            invalidate();
        }

        private float slotCenter(int idx) {
            return getWidth() * (idx + 0.5f) / names.length;
        }

        @Override
        protected void onSizeChanged(int w, int h, int ow, int oh) {
            super.onSizeChanged(w, h, ow, oh);
            if (w > 0 && animT >= 1f) {
                pointerX = slotCenter(sel);
                invalidate();
            }
        }

        private void requestPointer(boolean animate) {
            float to = slotCenter(sel);
            if (pointerX < 0 || !animate) {
                pointerX = to;
                animT = 1f;
                invalidate();
                return;
            }
            pointerFrom = pointerX;
            pointerTo = to;
            animT = 0f;
            if (pointerAnim != null) {
                pointerAnim.cancel();
            }
            pointerAnim = ValueAnimator.ofFloat(0f, 1f);
            pointerAnim.setDuration(260);
            pointerAnim.setInterpolator(new DecelerateInterpolator(1.4f));
            pointerAnim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
                @Override
                public void onAnimationUpdate(ValueAnimator a) {
                    animT = (Float) a.getAnimatedValue();
                    pointerX = pointerFrom + (pointerTo - pointerFrom) * animT;
                    invalidate();
                }
            });
            pointerAnim.start();
        }

        @Override
        protected void onDraw(Canvas c) {
            if (vertical) {
                drawVertical(c);
                return;
            }
            float w = getWidth();
            float h = getHeight();
            float cy = h * 0.46f;
            p.setAntiAlias(true);
            p.setTextAlign(Paint.Align.CENTER);
            // v74: 页签栏文字挂全局字体 (旧版 Paint 直绘恒系统字体,
            // 设定面板左侧三页签不受 全局字体 生效影响)
            p.setTypeface(FontKit.current(getContext()));
            p.setTextSize(textSp * getResources().getDisplayMetrics().scaledDensity);
            for (int i = 0; i < names.length; i++) {
                boolean on = i == sel;
                p.setColor(on ? accent : sub);
                p.setFakeBoldText(on);
                c.drawText(names[i], slotCenter(i), cy - (p.descent() + p.ascent()) / 2f, p);
            }
            p.setFakeBoldText(false);
            // 指针: 选中项下方圆角短杆 (滑动)
            if (pointerX >= 0) {
                float pw = w / names.length * 0.42f;
                float py = h - dp(getContext(), 7);
                p.setColor(accent);
                rf.set(pointerX - pw / 2f, py - dp(getContext(), 2.4f),
                        pointerX + pw / 2f, py);
                c.drawRoundRect(rf, dp(getContext(), 2), dp(getContext(), 2), p);
            }
        }

        /** v45: 竖排页签栏 —— 左侧栏三页签纵向排列, 外围圆角线框 */
        private void drawVertical(Canvas c) {
            float w = getWidth();
            float h = getHeight();
            if (w <= 0 || h <= 0) {
                return;
            }
            p.setAntiAlias(true);
            // v72: 取消页签栏外围边框 —— 不再画四圆角外的线, 只保留
            // 圆角底板与选中槽 (用户澄清: 要去掉的是面板四圆角外的边)
            float slotH = h / Math.max(1, names.length);
            p.setTextAlign(Paint.Align.CENTER);
            // v74: 竖排页签名同样挂全局字体
            p.setTypeface(FontKit.current(getContext()));
            p.setTextSize(textSp * getResources().getDisplayMetrics().scaledDensity);
            float lineH = p.getTextSize() * 1.08f;
            for (int i = 0; i < names.length; i++) {
                boolean on = i == sel;
                float cy = slotH * (i + 0.5f);
                // v360: 选中槽改由页签徽记绘制 (三档各一种形制), 画完
                // 名字整体下移徽记报上来的量 —— 与 v317 补丁线的版面一致
                if (on) {
                    cy += TabIconThumb.draw(c, p, getContext(), i,
                            dp(getContext(), 6f), slotH * i + dp(getContext(), 4f),
                            w - dp(getContext(), 6f),
                            slotH * (i + 1) - dp(getContext(), 4f), accent);
                }
                // 竖排页签名 (逐字下排)
                String nm = names[i];
                p.setStyle(Paint.Style.FILL);
                // v196: 当前签的字与其它页签同色 —— 选中只由线框表达,
                // 不再让字自己变色 (反馈 "当前选项线框文本应与其它选项一致")
                p.setColor(sub);
                p.setFakeBoldText(on);
                float y0 = cy - (nm.length() - 1) * lineH / 2f;
                for (int k = 0; k < nm.length(); k++) {
                    float ty = y0 + k * lineH;
                    c.drawText(String.valueOf(nm.charAt(k)), w / 2f,
                            ty - (p.descent() + p.ascent()) / 2f, p);
                }
                p.setFakeBoldText(false);
                // v46: 切换页签不再绘制选中指针 (仅保留选中槽底色/字色)
            }
        }

        // ================= v136: 牌匾形制 (金书深木) =================






        @Override
        public boolean onTouchEvent(MotionEvent ev) {
            if (ev.getActionMasked() == MotionEvent.ACTION_DOWN) {
                int idx;
                if (vertical) {
                    idx = (int) Math.min(names.length - 1, Math.max(0,
                            (int) (ev.getY() / (getHeight()
                                    / (float) names.length))));
                } else {
                    idx = (int) Math.min(names.length - 1,
                            Math.max(0, (int) (ev.getX()
                                    / (getWidth() / (float) names.length))));
                }
                boolean changed = idx != sel;
                select(idx, true);
                if (listener != null) {
                    listener.onTab(idx, changed);
                }
                return true;
            }
            if (ev.getActionMasked() == MotionEvent.ACTION_UP
                    || ev.getActionMasked() == MotionEvent.ACTION_CANCEL) {
                performClick();
                return true;
            }
            return true;
        }

        @Override
        public boolean performClick() {
            super.performClick();
            return true;
        }
    }

    // ================= v136: 光影帷幔 (样式属底) =================


    // ================= 属名题头: 束腰木匾 (v143) =================

    /**
     * 属名题头 (反馈 "牌匾复刻图示这种风格, 并且在牌匾两端像之前那样铺满
     * 虚线" —— 附图手绘: 匾身方阔, 两端各鼓出一个半圆耳, 上下沿收腰
     * 内凹, 匾面中部题字, 左右两端以密排虚线铺满)。
     *
     * 形制: 圆角方体 ∪ 两端半圆耳 − 上下浅弧 (束腰); 深木底自暖至沉,
     * 外缘深木包边 + 内嵌细金线; 题字仍用衬线阴刻 (深影/浅金高光/金面),
     * 字外左右以 2.2dp 断 1.8dp 的细金虚线密排满至匾边。
     */
    public static final class SectionHead extends View {
        private final String name;
        private final float textSp;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.Typeface serif;

        // v365: 彩墨不再取莫奈色 —— 固定七色 (洋红/青/紫/黄绿/橘/蓝/翠);
        // v366: 彩墨改由设定面板内容区整片铺 (SettingsSheet.InkContent),
        // 题头只留文字, 这里的两组色板给内容区取色用
        static final int[] INKS_DARK = {
                0xFFF0468F, 0xFF37D3E6, 0xFFA96BF0, 0xFFB7EE4C,
                0xFFFF9A3C, 0xFF5B8CFF, 0xFF2FBF7A
        };
        static final int[] INKS_LIGHT = {
                0xFFE02C82, 0xFF0FA3B8, 0xFF7C3FD0, 0xFF86B818,
                0xFFDF6E1E, 0xFF3A6BE0, 0xFF1E9E63
        };

        public SectionHead(Context c, String n, int inkColor, float sp) {
            super(c);
            name = n == null ? "" : n;
            textSp = sp;
            serif = android.graphics.Typeface.create("serif",
                    android.graphics.Typeface.BOLD);
        }

        private int dp(float v) {
            return Math.max(1, Math.round(v
                    * getResources().getDisplayMetrics().density));
        }

        @Override
        protected void onMeasure(int wSpec, int hSpec) {
            int w = MeasureSpec.getSize(wSpec);
            if (MeasureSpec.getMode(wSpec) == MeasureSpec.UNSPECIFIED) {
                w = dp(240);
            }
            setMeasuredDimension(w, dp(50));
        }

        /** 属名正文宽 (内容区据此在题头一带加密墨核) */
        float textW() {
            p.setTypeface(serif);
            p.setTextSize(textSp * 1.16f
                    * getResources().getDisplayMetrics().scaledDensity);
            p.setLetterSpacing(0.08f);
            float tw = p.measureText(name);
            p.setLetterSpacing(0f);
            return tw;
        }

        /** 属名下的冰晶流苏: 穗头一道霜线, 下面垂一排冰锥 ——
         *  每枚是带棱面的晶体 (左受光 / 右背光 / 中线棱), 长短不齐,
         *  锥尖转透, 通体冷色 */
        private void drawIceTassel(Canvas c, float cx, float baseY, float tw,
                                   float h, boolean dark) {
            long seed = 0x51ED270B0A1F3C5DL;
            for (int i = 0; i < name.length(); i++) {
                seed = seed * 1000003L + (name.charAt(i) + 41) * 0x9E3779B1L;
            }
            java.util.Random rnd = new java.util.Random(seed);
            // 三套冰色: 冰青 / 钢蓝 / 雾蓝紫  {受光, 中调, 背光}
            int[][] tones = {
                    {0xFFDDF2F8, 0xFF9FD3E2, 0xFF35606F},
                    {0xFFDEEAF8, 0xFFA6C2E0, 0xFF35506B},
                    {0xFFE4E6F6, 0xFFB2B6DC, 0xFF3B3F5E}
            };
            int[] tn = tones[rnd.nextInt(tones.length)];
            float half = tw / 2f + dp(3.5f);
            float left = Math.max(dp(4), cx - half);
            float right = Math.min(getWidth() - dp(4), cx + half);
            if (right - left < dp(6)) {
                return;
            }
            float top = baseY + dp(2.0f);
            int aLit = dark ? 0xB4 : 0x86;
            int aMid = dark ? 0x9C : 0x76;
            int aDark = dark ? 0xA8 : 0x7C;
            p.setStyle(Paint.Style.FILL);
            p.setShader(null);
            // 霜线: 流苏头 (两道, 上亮下暗)
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeWidth(dp(1.3f));
            p.setColor((tn[0] & 0x00FFFFFF) | ((dark ? 0x86 : 0x64) << 24));
            c.drawLine(left + dp(1f), top, right - dp(1f), top, p);
            p.setStrokeWidth(dp(0.8f));
            p.setColor((tn[2] & 0x00FFFFFF) | ((dark ? 0x5C : 0x46) << 24));
            c.drawLine(left + dp(2.5f), top + dp(1.5f), right - dp(2.5f),
                    top + dp(1.5f), p);
            p.setStyle(Paint.Style.FILL);

            float step = dp(3.0f);
            int n = Math.max(3, Math.round((right - left) / step));
            float maxLen = Math.min(dp(19f),
                    Math.max(dp(6f), h - top - dp(1.5f)));
            for (int i = 0; i < n; i++) {
                float f = n == 1 ? 0.5f : i / (float) (n - 1);
                float x = left + (right - left) * f
                        + (rnd.nextFloat() - 0.5f) * dp(0.8f);
                // v360ak: 冰晶崖壁 —— 回到「中部长、两端略短」的克制幅度
                // (上轮两端收到 0.16 太狠), 两端约为中段七成
                float centre = 1f - Math.abs(f - 0.5f) * 2f;
                if (centre < 0f) {
                    centre = 0f;
                }
                float len = maxLen * (0.70f + 0.30f * centre)
                        * (0.90f + 0.14f * rnd.nextFloat());
                len = Math.min(len, maxLen);
                if (len < dp(2f)) {
                    continue;
                }
                float hw = dp(0.85f) + rnd.nextFloat() * dp(0.75f);
                float neck = top + len * (0.52f + rnd.nextFloat() * 0.12f);
                float tipY = top + len;
                // 晶体轮廓: 上宽下尖, 腰上收一刀 (冰锥的折面)
                Path body = new Path();
                body.moveTo(x - hw, top);
                body.lineTo(x + hw, top);
                body.lineTo(x + hw * 0.56f, neck);
                body.lineTo(x, tipY);
                body.lineTo(x - hw * 0.56f, neck);
                body.close();
                p.setColor((tn[1] & 0x00FFFFFF) | (aMid << 24));
                c.drawPath(body, p);
                // 左受光面
                Path lit = new Path();
                lit.moveTo(x - hw, top);
                lit.lineTo(x, top);
                lit.lineTo(x, tipY);
                lit.lineTo(x - hw * 0.56f, neck);
                lit.close();
                p.setColor((tn[0] & 0x00FFFFFF) | (aLit << 24));
                c.drawPath(lit, p);
                // 右背光面
                Path shade = new Path();
                shade.moveTo(x, top);
                shade.lineTo(x + hw, top);
                shade.lineTo(x + hw * 0.56f, neck);
                shade.lineTo(x, tipY);
                shade.close();
                p.setColor((tn[2] & 0x00FFFFFF) | (aDark << 24));
                c.drawPath(shade, p);
                // 中线棱 + 锥尖高光
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeCap(Paint.Cap.ROUND);
                p.setStrokeWidth(dp(0.55f));
                p.setColor((0xFFFFFF & 0x00FFFFFF)
                        | ((dark ? 0x74 : 0x50) << 24));
                c.drawLine(x, top + dp(0.5f), x, tipY - dp(0.8f), p);
                p.setStrokeWidth(dp(0.5f));
                p.setColor((tn[0] & 0x00FFFFFF) | ((dark ? 0x5A : 0x40) << 24));
                c.drawLine(x - hw * 0.5f, neck, x - hw * 0.18f, tipY - dp(1.2f), p);
                p.setStyle(Paint.Style.FILL);
                // 穗头小冰珠
                if (rnd.nextInt(3) == 0) {
                    Path bead = new Path();
                    float bs = dp(0.75f);
                    bead.moveTo(x, top - bs);
                    bead.lineTo(x + bs, top);
                    bead.lineTo(x, top + bs);
                    bead.lineTo(x - bs, top);
                    bead.close();
                    p.setColor((tn[0] & 0x00FFFFFF) | ((dark ? 0x9A : 0x6E) << 24));
                    c.drawPath(bead, p);
                }
            }
            p.setStrokeCap(Paint.Cap.BUTT);
        }

        @Override
        protected void onDraw(Canvas c) {
            float w = getWidth();
            float h = getHeight();
            if (w < 24 || h < 8) {
                return;
            }
            p.setTypeface(serif);
            p.setTextSize(textSp * 1.16f
                    * getResources().getDisplayMetrics().scaledDensity);
            p.setTextAlign(Paint.Align.CENTER);
            p.setFakeBoldText(true);
            p.setLetterSpacing(0.08f);
            float tw = p.measureText(name);
            float cy = h * 0.40f;
            float baseY = cy - (p.descent() + p.ascent()) / 2f;
            float cx = w / 2f;
            boolean dark = Palette.isSystemDark(getContext());
            int ink = dark ? 0xFFEFF2F5 : 0xFF101317;

            // v378: 属名下的冰晶流苏 —— 仍是垂下来的流苏, 但每根改成
            // 带棱面的冰锥晶体 (左受光 / 右背光 / 中线棱 / 锥尖转透),
            // 穗头一道霜线, 色调按属名取冰青·钢蓝·雾蓝紫三套之一
            drawIceTassel(c, cx, baseY, tw, h, dark);

            // 字: 浓墨主体 + 一道极淡反光 (轻斜, 手写感)
            int save = c.save();
            c.rotate(-1.2f, cx, cy);
            c.skew(-0.035f, 0f);
            p.setLetterSpacing(0.08f);
            p.setColor((ink & 0x00FFFFFF) | 0xF2000000);
            c.drawText(name, cx, baseY, p);
            p.setColor(0x33FFFFFF);
            c.drawText(name, cx - dp(0.9f), baseY - dp(1.0f), p);
            p.setLetterSpacing(0f);
            c.restoreToCount(save);
            p.setFakeBoldText(false);
        }
    }

    // ================= 竖排栏名 / 横向属名 =================

    public static TextView vLabel(Context c, String text, int color, float dp) {
        TextView tv = new InkLabel(c);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < text.length(); i++) {
            if (i > 0) {
                sb.append('\n');
            }
            sb.append(text.charAt(i));
        }
        tv.setText(sb.toString());
        tv.setTextColor(color);
        tv.setTextSize(dp);
        tv.setGravity(Gravity.CENTER);
        tv.setLineSpacing(0, 0.92f);
        tv.setIncludeFontPadding(false);
        return tv;
    }

    // ================= v375: 各属竖排标题的液态波浪纹 =================

    /** 竖排行名 (主页/名称/风格/形状…) 沿文字铺一层液态波浪纹:
     *  左半主色、右半辅色, 中间是两色的邻近色波浪窄带过渡;
     *  墨只留在字的周围 (以字形为模板), 贴字处深、离字越远越浅,
     *  整体降饱和 + 低透明。每枚标签按名字取色, 互不相同。 */
    public static final class InkLabel extends TextView {
        private final Paint q = new Paint(Paint.ANTI_ALIAS_FLAG);
        private Bitmap bm;
        private int bmKey;

        public InkLabel(Context c) {
            super(c);
        }

        private float dpx(float v) {
            return v * getResources().getDisplayMetrics().density;
        }

        @Override
        protected void onDraw(Canvas c) {
            drawInk(c);
            super.onDraw(c);
        }

        private void drawInk(Canvas c) {
            CharSequence cs = getText();
            Layout ly = getLayout();
            if (cs == null || cs.length() == 0 || ly == null) {
                return;
            }
            int lines = ly.getLineCount();
            if (lines == 0) {
                return;
            }
            float w = getWidth();
            float h = getHeight();
            if (w < 4 || h < 4) {
                return;
            }
            float top = ly.getLineTop(0);
            float bot = ly.getLineBottom(lines - 1);
            float tw = 0f;
            for (int i = 0; i < lines; i++) {
                tw = Math.max(tw, ly.getLineWidth(i));
            }
            if (tw <= 0f) {
                return;
            }
            float cx = w / 2f;
            float pad = dpx(8f);
            float x0 = Math.max(-pad, cx - tw / 2f - pad);
            float x1 = Math.min(w + pad, cx + tw / 2f + pad);
            float y0 = Math.max(-dpx(2f), top - dpx(5f));
            float y1 = Math.min(h + dpx(2f), bot + dpx(5f));
            float iw = x1 - x0;
            float ih = y1 - y0;
            if (iw < dpx(6) || ih < dpx(6)) {
                return;
            }
            int key = (Math.round(iw) * 131 + Math.round(ih) * 17
                    + Math.round(x0 * 7) + Math.round(y0 * 5)
                    + cs.toString().hashCode()
                    + (Palette.isSystemDark(getContext()) ? 7 : 0));
            if (bm == null || bmKey != key) {
                int bw = Math.max(4, Math.round(iw));
                int bh = Math.max(4, Math.round(ih));
                Bitmap nb = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888);
                paintInk(new Canvas(nb), bw, bh, cs.toString(), x0, y0);
                if (bm != null) {
                    bm.recycle();
                }
                bm = nb;
                bmKey = key;
            }
            c.drawBitmap(bm, x0, y0, null);
        }

        /** 位图内先铺两色波浪场, 再用字形 (带软晕) 做 DST_IN 模板,
         *  墨就被裁在字的周围, 贴字浓、离字淡 */
        private void paintInk(Canvas c, float w, float h, String name,
                              float ox, float oy) {
            boolean dark = Palette.isSystemDark(getContext());
            long seed = 0x2545F4914F6CDD1DL;
            for (int i = 0; i < name.length(); i++) {
                seed = seed * 1000003L + (name.charAt(i) + 29) * 0x9E3779B1L;
            }
            java.util.Random rnd = new java.util.Random(seed);
            int[] src = (dark ? SectionHead.INKS_DARK
                    : SectionHead.INKS_LIGHT).clone();
            for (int i = src.length - 1; i > 0; i--) {
                int j = rnd.nextInt(i + 1);
                int t = src[i];
                src[i] = src[j];
                src[j] = t;
            }
            int ca = soften(src[0], 0.70f, 0.98f);
            int cb = soften(src[1], 0.70f, 0.98f);
            if (hueGap(ca, cb) < 26f) {
                cb = soften(src[2], 0.70f, 0.98f);
            }
            float amp = dpx(1.5f) + rnd.nextFloat() * dpx(1.3f);
            float lam = Math.max(dpx(16), h / (2.1f + rnd.nextFloat() * 1.5f));
            float ph = rnd.nextFloat() * 6.283f;
            float bx = w * (0.44f + rnd.nextFloat() * 0.14f);
            int bands = 4 + rnd.nextInt(2);
            float bw = Math.min(w * 0.34f, dpx(5.4f));
            int alphaMain = dark ? 0x9E : 0x88;

            q.setStyle(Paint.Style.FILL);
            q.setShader(null);
            q.setXfermode(null);
            q.setColor((ca & 0x00FFFFFF) | (alphaMain << 24));
            c.drawRect(0, 0, Math.max(0f, bx - bw * 0.5f), h, q);
            for (int i = 0; i < bands; i++) {
                float nb = bx - bw * 0.5f + bw * (i + 0.5f) / bands;
                int col;
                if (i == bands / 2) {
                    col = Palette.blend(ca, cb, 0.5f) | 0xFF000000;
                } else {
                    col = (i % 2 == 0) ? hueNear(ca, 14f) : hueNear(cb, -14f);
                }
                float phb = ph + i * 0.78f;
                Path pth = new Path();
                pth.moveTo(nb, -dpx(1));
                for (float y = 0; y <= h + dpx(1); y += dpx(2)) {
                    pth.lineTo(nb + (float) Math.sin(y / lam * 6.283f + phb) * amp, y);
                }
                pth.lineTo(nb + bw / bands + dpx(0.8f), h + dpx(1));
                for (float y = h + dpx(1); y >= -dpx(1); y -= dpx(2)) {
                    pth.lineTo(nb + bw / bands + dpx(0.8f)
                            + (float) Math.sin(y / lam * 6.283f + phb) * amp, y);
                }
                pth.close();
                int a = (int) (alphaMain * (0.66f + 0.28f * rnd.nextFloat()));
                q.setColor((col & 0x00FFFFFF) | (Math.min(255, a) << 24));
                c.drawPath(pth, q);
            }
            q.setColor((cb & 0x00FFFFFF) | (alphaMain << 24));
            c.drawRect(Math.min(w, bx + bw * 0.5f), 0, w, h, q);

            // 字形模板: 字按八向各拓一圈再软化, 贴字处近实、往外渐虚,
            // 只保留字周围这一圈墨
            Layout ly = getLayout();
            if (ly == null) {
                return;
            }
            int bw2 = Math.max(1, Math.round(w));
            int bh2 = Math.max(1, Math.round(h));
            Bitmap mk = Bitmap.createBitmap(bw2, bh2, Bitmap.Config.ALPHA_8);
            Canvas mc = new Canvas(mk);
            Paint tp = new Paint(getPaint());
            tp.setStyle(Paint.Style.FILL);
            tp.setShader(null);
            tp.setColor(0xFFFFFFFF);
            tp.setAlpha(255);
            tp.setFakeBoldText(true);
            tp.setMaskFilter(new android.graphics.BlurMaskFilter(dpx(3.4f),
                    android.graphics.BlurMaskFilter.Blur.NORMAL));
            mc.translate(-ox, -oy);
            float ex = dpx(1.5f);
            float[] off = {0f, 0f, ex, 0f, -ex, 0f, 0f, ex, 0f, -ex,
                    ex * 0.72f, ex * 0.72f, -ex * 0.72f, ex * 0.72f,
                    ex * 0.72f, -ex * 0.72f, -ex * 0.72f, -ex * 0.72f};
            for (int oi = 0; oi < off.length; oi += 2) {
                for (int i = 0; i < ly.getLineCount(); i++) {
                    CharSequence ln = ly.getText().subSequence(
                            ly.getLineStart(i), ly.getLineEnd(i));
                    if (ln.length() == 0) {
                        continue;
                    }
                    mc.drawText(ln, 0, ln.length(),
                            ly.getLineLeft(i) + off[oi],
                            ly.getLineBaseline(i) + off[oi + 1], tp);
                }
            }
            tp.setMaskFilter(null);
            Paint op = new Paint(Paint.ANTI_ALIAS_FLAG);
            op.setXfermode(new android.graphics.PorterDuffXfermode(
                    android.graphics.PorterDuff.Mode.DST_IN));
            c.drawBitmap(mk, 0, 0, op);
            op.setXfermode(null);
            mk.recycle();
        }

        private int soften(int col, float satMul, float valMul) {
            float[] hsv = new float[3];
            Color.colorToHSV(col, hsv);
            hsv[1] = Math.min(1f, hsv[1] * satMul);
            hsv[2] = Math.min(1f, hsv[2] * valMul);
            return Color.HSVToColor(hsv);
        }

        private float hue(int col) {
            float[] hsv = new float[3];
            Color.colorToHSV(col, hsv);
            return hsv[0];
        }

        private float hueGap(int a, int b) {
            float g = Math.abs(hue(a) - hue(b));
            return g > 180f ? (360f - g) : g;
        }

        private int hueNear(int col, float deg) {
            float[] hsv = new float[3];
            Color.colorToHSV(col, hsv);
            hsv[0] = (hsv[0] + deg + 360f) % 360f;
            hsv[1] = Math.min(1f, hsv[1] * 0.96f);
            return Color.HSVToColor(hsv);
        }
    }

    // ================= 竖向虚线隔离 =================

    public static final class DashBar extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

        public DashBar(Context c, int color) {
            super(c);
            p.setColor(color);
            p.setStrokeWidth(dp(c, 1.2f));
            PathEffect e = new DashPathEffect(new float[]{dp(c, 4), dp(c, 3.4f)}, 0);
            p.setPathEffect(e);
        }

        @Override
        protected void onDraw(Canvas c) {
            float cx = getWidth() / 2f;
            c.drawLine(cx, dp(getContext(), 6), cx,
                    getHeight() - dp(getContext(), 6), p);
        }
    }

    // ================= 横向虚线 (名称预览 / 属名两侧) =================

    public static final class DashLineH extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

        public DashLineH(Context c, int color) {
            super(c);
            p.setColor(color);
            p.setStrokeWidth(dp(c, 1.4f));
            p.setPathEffect(new DashPathEffect(
                    new float[]{dp(c, 4.4f), dp(c, 3.2f)}, 0));
        }

        @Override
        protected void onDraw(Canvas c) {
            float cy = getHeight() / 2f;
            c.drawLine(dp(getContext(), 3), cy,
                    getWidth() - dp(getContext(), 3), cy, p);
        }
    }

    // ================= 多段选择行 =================

    public static final class SegRow extends LinearLayout {
        public interface OnPick {
            void onPick(int idx);
        }

        private final TextView[] items;
        private final String[] names;
        private android.graphics.Typeface[] faces;
        private int sel;
        private int fgOn;
        private int accent;
        private OnPick pick;

        public SegRow(Context c, String[] n, int cur, int fg, int sub, int acc) {
            super(c);
            names = n;
            sel = cur;
            fgOn = fg;
            accent = acc;
            setOrientation(HORIZONTAL);
            items = new TextView[n.length];
            for (int i = 0; i < n.length; i++) {
                TextView tv = new TextView(c);
                tv.setText(n[i]);
                tv.setTextSize(14);
                tv.setGravity(Gravity.CENTER);
                tv.setPadding(dp(c, 14), dp(c, 7), dp(c, 14), dp(c, 7));
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
                lp.rightMargin = dp(c, 8);
                addView(tv, lp);
                final int idx = i;
                tv.setOnClickListener(new OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        sel = idx;
                        restyle();
                        if (pick != null) {
                            pick.onPick(idx);
                        }
                    }
                });
                items[i] = tv;
            }
            restyle();
        }

        public void setOnPick(OnPick l) {
            pick = l;
        }

        /**
         * v134: 每项独立字体 (null 项保持当前字体) —— 字体属 各字体名称
         * 按各自字体渲染 (反馈 "字数属各字体名称应该按照各字体渲染,
         * 而不再是当前字体（除了"自设"名称）"): 系统/黑体/宋体/等宽/
         * 各自设字体名 各按其字体出字, 末位 "自设…" 保持当前字体。
         * v135: 改字体锁 (FontKit.FACE_LOCK) —— applyTree 整树覆盖当前
         * 字体时跳过带锁项, 不再依赖 "即时贴 + post 回贴" 的时序 (post
         * 回贴会让 宋体/黑体 等名在每次面板刷新时先被抹成当前字体再贴回,
         * 肉眼可见 "宋体每次刷新会变" 的闪变, 反馈)。
         */
        public void setItemFaces(android.graphics.Typeface[] f) {
            faces = f;
            applyFaces();
        }

        private void applyFaces() {
            if (faces == null) {
                return;
            }
            for (int i = 0; i < items.length && i < faces.length; i++) {
                if (faces[i] != null) {
                    try {
                        items[i].setTag(FontKit.FACE_LOCK);
                        items[i].setTypeface(faces[i]);
                    } catch (Throwable t) {
                        // 不崩
                    }
                }
            }
        }

        public void restyle() {
            for (int i = 0; i < items.length; i++) {
                boolean on = i == sel;
                // v197: 选中项的字与其它项同色 —— 选中只靠抹痕底 + 加粗表达
                items[i].setTextColor(fgOn);
                items[i].getPaint().setFakeBoldText(on);
                items[i].setBackground(roundBg(on
                        ? (accent & 0x00FFFFFF) | 0x1E000000
                        : 0x00000000, dp(getContext(), 12)));
            }
            applyFaces();
        }
    }

    // ================= 方位预览方块 =================

    /**
     * 主页预览: 正方形灰框 (恒色) + 实心蓝条 (1:1 复刻参照图示):
     * - 居下 = 宽横条贴底 (内高约 36%, 满内宽) —— 方块纵向拉长;
     * - 居左/居右 = 细竖条贴边 (内宽约 15%, 内高约 70% 居中) —— 方块横向缩短;
     * 选中态由外环 + 蒙版抹痕承担, 灰框不随选项变色。
     */
    public static final class HomeBlock extends View {
        private final int pos;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rf = new RectF();

        public HomeBlock(Context c, int pos) {
            super(c);
            this.pos = pos;
        }

        public void setSel(boolean s) {
            invalidate();
        }

        @Override
        protected void onDraw(Canvas c) {
            float w = getWidth();
            float h = getHeight();
            float m = dp(getContext(), 6);
            p.setStrokeWidth(dp(getContext(), 2));
            p.setStyle(Paint.Style.STROKE);
            p.setColor(REF_FRAME);
            rf.set(m, m, w - m, h - m);
            c.drawRoundRect(rf, dp(getContext(), 7), dp(getContext(), 7), p);
            p.setStyle(Paint.Style.FILL);
            p.setColor(Palette.monetAccent(getContext()));
            float bw = dp(getContext(), 9);
            float inset = dp(getContext(), 3.5f);
            if (pos == 0) {
                // 居下: 宽横条贴底, 内高 36% (纵向拉长, 与图示一致)
                float inner = h - m * 2 - inset * 2;
                float bh2 = inner * 0.36f;
                rf.set(m + inset, h - m - inset - bh2, w - m - inset, h - m - inset);
            } else if (pos == 1) {
                // 居左: 细竖条贴左缘, 内高 70% 居中 (横向缩短)
                float inner = h - m * 2 - inset * 2;
                float bh2 = inner * 0.70f;
                float cy = h / 2f;
                rf.set(m + inset, cy - bh2 / 2f, m + inset + bw, cy + bh2 / 2f);
            } else {
                // 居右: 细竖条贴右缘, 内高 70% 居中
                float inner = h - m * 2 - inset * 2;
                float bh2 = inner * 0.70f;
                float cy = h / 2f;
                rf.set(w - m - inset - bw, cy - bh2 / 2f, w - m - inset,
                        cy + bh2 / 2f);
            }
            c.drawRoundRect(rf, dp(getContext(), 3), dp(getContext(), 3), p);
        }
    }

    /**
     * 名称预览 (方位属 名称行, 与参照一致, 预览图保持原样):
     * - 蓝色实心方块 = 图标位 (恒显示), 虚线 = 名称;
     * - 居下 = 图标在上 + 名称虚线在下; 居左 = 名称虚线在左 + 图标在右;
     *   居右 = 图标在左 + 名称虚线在右。
     *   (居左/居右的实际行为应用于侧栏展开列表排版, 见 AppGridView。)
     */
    public static final class NameBlock extends View {
        private final int pos;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rf = new RectF();

        public NameBlock(Context c, int pos) {
            super(c);
            this.pos = pos;
        }

        public void setSel(boolean s) {
            invalidate();
        }

        @Override
        protected void onDraw(Canvas c) {
            float w = getWidth();
            float h = getHeight();
            p.setPathEffect(null);
            float bw = dp(getContext(), 20);
            float bh = dp(getContext(), 20);
            float dashW = dp(getContext(), 14);
            float gap = dp(getContext(), 4);
            float bx;
            float by;
            float dx;
            float dy;
            if (pos == 0) {
                bx = (w - bw) / 2f;
                by = dp(getContext(), 3);
                dx = (w - dashW) / 2f;
                // v196: 居下时图标块与名称三线段的纵向间距再拉开一档
                dy = by + bh + gap + dp(getContext(), 4);
            } else if (pos == 1) {
                // 名称居左: 图标 (蓝块) 在右, 名称虚线在左
                bx = w - dp(getContext(), 3) - bw;
                by = (h - bh) / 2f;
                dx = bx - gap - dashW;
                dy = h / 2f;
            } else {
                // 名称居右: 图标 (蓝块) 在左, 名称虚线在右
                bx = dp(getContext(), 3);
                by = (h - bh) / 2f;
                dx = bx + bw + gap;
                dy = h / 2f;
            }
            rf.set(bx, by, bx + bw, by + bh);
            float cr = dp(getContext(), 4);
            p.setStyle(Paint.Style.FILL);
            p.setColor(Palette.monetAccent(getContext()));
            c.drawRoundRect(rf, cr, cr, p);
            p.setColor(REF_FRAME);
            p.setStrokeWidth(dp(getContext(), 1.8f));
            // 名称 = 三条短虚线段 (第三条也画完整线段, 不再残留一个点)
            float seg = dp(getContext(), 4f);
            float gapSeg = dp(getContext(), 3f);
            float total = seg * 3 + gapSeg * 2;
            float sx;
            float sy;
            if (pos == 0) {
                sx = (w - total) / 2f;
                sy = dy;
            } else {
                sx = dx + (dashW - total) / 2f;
                sy = dy;
            }
            p.setPathEffect(null);
            for (int k = 0; k < 3; k++) {
                float x0 = sx + k * (seg + gapSeg);
                c.drawLine(x0, sy, x0 + seg, sy, p);
            }
            p.setPathEffect(null);
        }
    }

    // ================= 图形预览芯片 (风格 / 形状 / 纹路 / 宿象) =================

    /**
     * 通用图形芯片 (样式属):
     * - 风格/形状芯片本体 = 页色填充 (随主页面板分页切换变色);
     * - 纹路/点缀芯片 = 固定墨色 (图示版, 不随页色);
     * - 风格徽章走真实 StyleKit 管线 (所见即所得);
     * - 选中蒙版/抹痕由选项框的 SmearMask 承担。
     */
    public static final class GlyphChip extends View {
        private final int kind;      // 0 形状 / 1 纹路 / 2 宿象 / 3 风格
        private final int idx;
        private boolean sel;
        private int dark;
        private int pageColor;
        private final Paint pFill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint pStroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rf = new RectF();
        private Bitmap styleBadge;
        private String badgeKey;

        public GlyphChip(Context c, int kind, int idx, boolean sel, int dark,
                         int pageColor) {
            super(c);
            this.kind = kind;
            this.idx = idx;
            this.sel = sel;
            this.dark = dark;
            this.pageColor = pageColor | 0xFF000000;
            pStroke.setStyle(Paint.Style.STROKE);
            pStroke.setStrokeCap(Paint.Cap.ROUND);
            pStroke.setStrokeJoin(Paint.Join.ROUND);
            pFill.setStyle(Paint.Style.FILL);
        }

        public void setState(boolean selected, int darkMode, int pageClr) {
            sel = selected;
            dark = darkMode;
            pageColor = pageClr | 0xFF000000;
            invalidate();
        }

        /** 风格徽章: 当前形状 + 页色底 -> StyleKit 全管线重绘 (惰性缓存) */
        private Bitmap badge(int s) {
            int shape = Prefs.iconStyle();
            String key = s + "|" + idx + "|" + shape + "|" + pageColor;
            if (styleBadge != null && key.equals(badgeKey)) {
                return styleBadge;
            }
            try {
                Bitmap b = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888);
                Canvas c = new Canvas(b);
                Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
                p.setColor(pageColor);
                c.drawPath(StyleKit.shapePath(shape, s), p);
                // v166: 风格栏只出页色形状, 不叠任何图标前景 (按反馈)
                Bitmap out = StyleKit.transformSquare(b, shape, idx, 0);
                styleBadge = out != null ? out : b;
                badgeKey = key;
                return styleBadge;
            } catch (Throwable t) {
                return null;
            }
        }


        @Override
        protected void onDraw(Canvas c) {
            float w = getWidth();
            float h = getHeight();
            pFill.setShader(null);
            pStroke.setShader(null);
            pStroke.setPathEffect(null);
            float s = Math.min(w, h) * 0.72f;
            float ox = (w - s) / 2f;
            float oy = (h - s) / 2f;
            if (kind == 3) {
                Bitmap b = badge(Math.round(s));
                if (b != null) {
                    c.drawBitmap(b, ox, oy, pFill);
                }
                return;
            }
            if (kind == 0) {
                Path p = new Path();
                Glyphs.shapePath(p, s, idx);
                Matrix m = new Matrix();
                m.postTranslate(ox, oy);
                p.transform(m);
                pFill.setColor(pageColor);
                c.drawPath(p, pFill);
                pStroke.setStyle(Paint.Style.STROKE);
                pStroke.setStrokeWidth(dp(getContext(), 1f));
                pStroke.setColor(Palette.deepen(pageColor, 0.78f, 0.9f));
                c.drawPath(p, pStroke);
                // v98: 瓦当 (旧 16) 移除 —— 芯片端面纹线分支随之退役,
                // 拼图前移至 16 (芯片与真实图标管线同源, 无需特判)
            } else {
                if (idx < 0) {
                    pStroke.setStyle(Paint.Style.STROKE);
                    pStroke.setStrokeWidth(dp(getContext(), 1.2f));
                    pStroke.setColor(dashInk());
                    pStroke.setPathEffect(new DashPathEffect(
                            new float[]{dp(getContext(), 4), dp(getContext(), 3)}, 0));
                    c.drawCircle(w / 2f, h / 2f, s * 0.32f, pStroke);
                    pStroke.setPathEffect(null);
                } else {
                    pFill.setColor(chipInk(dark));
                    pStroke.setStyle(Paint.Style.STROKE);
                    pStroke.setStrokeCap(Paint.Cap.ROUND);
                    pStroke.setColor(chipInk(dark));
                    DecorEngine.drawGlyph(c, idx, w / 2f, h / 2f, s * 0.92f,
                            chipInk(dark), pStroke, pFill);
                }
            }
        }

        private int dashInk() {
            return dark == 1 ? 0xFF8A949E : 0xFF9AA3AD;
        }
    }

    /** 纹路/点缀芯片固定墨色 (图示版: 浅面板深墨 / 深面板浅墨) */
    public static int chipInk(int dark) {
        return dark == 1 ? 0xFFC2CBD4 : 0xFF3C4650;
    }

    // ================= 果冻边角入场 (v134) =================

    /**
     * v134: 两弹窗 (设定面板/添加快捷方式窗口) 果冻边角入场 —— 反馈
     * "面板分页栏划动打开的两弹窗增加果冻边角入场动画":
     * - 边角: 临时 GradientDrawable 背景, 四角圆度按 90° 相位差 追逐
     *   振荡 (sin 正半周才圆), 幅度指数衰减, 归位时圆度->0 恢复原
     *   背景轮廓 (原背景为方角, 圆度衰减到 0 平滑落位不跳变);
     * - 本体: 沿附着轴 (面板贴顶 = pivot 顶缘, 贴底 = pivot 底缘)
     *   挤压-回弹 (scaleY 正弦, scaleX 反相, 体积近似守恒), 与
     *   分页栏胶囊果冻 (PageStrip.jelly) 同手感;
     * - 结束恒恢复 原背景与 1:1 缩放; 任何异常不崩不影响打开。
     */
    public static void jellyIn(final View v, final int color,
                               final boolean pivotTop, long ms) {
        try {
            final android.graphics.drawable.Drawable base = v.getBackground();
            final android.graphics.drawable.GradientDrawable jelly =
                    new android.graphics.drawable.GradientDrawable();
            jelly.setColor(color);
            if (base != null) {
                v.setBackground(jelly);
            }
            android.animation.ValueAnimator a =
                    android.animation.ValueAnimator.ofFloat(0f, 1f);
            a.setDuration(ms);
            a.addUpdateListener(
                    new android.animation.ValueAnimator.AnimatorUpdateListener() {
                @Override
                public void onAnimationUpdate(
                        android.animation.ValueAnimator an) {
                    try {
                        float t = (Float) an.getAnimatedValue();
                        float decay = (float) Math.exp(-3.4 * t);
                        float w = v.getWidth();
                        float h = v.getHeight();
                        // 本体果冻: 附着轴挤压-回弹, 横轴反相
                        float wob = (float) Math.sin(t * Math.PI * 2.6);
                        v.setPivotX(w * 0.5f);
                        v.setPivotY(pivotTop ? 0f : h);
                        v.setScaleY(1f + 0.042f * decay * wob);
                        v.setScaleX(1f - 0.026f * decay * wob);
                        // 边角果冻: 四角圆度异相追逐, 衰减归方
                        float r0 = dp(v.getContext(), 20);
                        float[] radii = new float[8];
                        for (int i = 0; i < 4; i++) {
                            float ph = (float) (t * Math.PI * 4.0
                                    + i * Math.PI / 2.0);
                            float ri = Math.max(0f,
                                    r0 * decay * (float) Math.sin(ph));
                            radii[i * 2] = ri;
                            radii[i * 2 + 1] = ri;
                        }
                        jelly.setCornerRadii(radii);
                        jelly.invalidateSelf();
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
                        if (base != null) {
                            v.setBackground(base);
                        }
                    } catch (Throwable t3) {
                        // 不崩
                    }
                }
            });
            a.start();
        } catch (Throwable t) {
            // 不崩
        }
    }

    // ================= 选中抹痕 (参照 1:1: 浅/深两套) =================

    /**
     * 选中选项框 (参照复刻): 粗蓝外环 (#5698C3) + 环内云团抹痕 ——
     * 浅色模式: 淡蓝云团 (#E1ECF3 -> #C1D9E8 -> #A1C5DC, 左浅右深);
     * 深色模式: 深蓝云团 (#24313C -> #30495A -> #416D89)。
     * 三枚羽化圆叠加成笔抹痕, 裁进圆角; 外环压在最上。
     */
    /**
     * v246: 手电筒光柱 (单束, 只向正左) —— 以 src 视图左侧中点为灯头,
     * 向整排最左打出一道 由窄到宽的锥形光柱; 三层同形不同宽度的锥体
     * 叠画, 外缘自然变软。选中格自身改用 抹痕 承担 "当前选择"。
     * 无 Path/Shader 缓存压力：单锥仅 3 点, 每帧现建代价可忽略。
     */
    public static final class RadialGlow
            extends android.graphics.drawable.Drawable {
        private final View src;
        private final int color;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path cone = new Path();
        private final Rect rect = new Rect();

        public RadialGlow(View src, int color) {
            this.src = src;
            this.color = color | 0xFF000000;
        }

        @Override
        public void draw(Canvas c) {
            try {
                rect.set(getBounds());
                if (rect.isEmpty() || src == null || src.getWidth() <= 0) {
                    return;
                }
                float x0 = src.getLeft();
                float x1 = rect.left;
                if (x1 >= x0 - 2f) {
                    // 选中格已是最左: 没有左侧空间, 不出光柱
                    return;
                }
                float cy = src.getTop() + src.getHeight() / 2f;
                int clear = color & 0x00FFFFFF;
                // v247: 光柱竖直范围铺满整排页名 (最外层 = 整排高),
                // 内两层收窄做亮轴 -> 全排页名都泡在光里, 不是一条细缝
                float[] wide = {0.50f, 0.42f, 0.26f};
                int[] alpha = {0x24, 0x30, 0x5E};
                for (int i = 0; i < wide.length; i++) {
                    float hh = Math.max(4f, rect.height() * wide[i]);
                    cone.reset();
                    cone.moveTo(x0, cy - Math.max(2f, hh * 0.10f));
                    cone.lineTo(x1, cy - hh);
                    cone.lineTo(x1, cy + hh);
                    cone.lineTo(x0, cy + Math.max(2f, hh * 0.10f));
                    cone.close();
                    p.setShader(new LinearGradient(x0, cy, x1, cy,
                            new int[]{clear | (alpha[i] << 24), clear | (alpha[i] << 24),
                                    clear | 0x00000000},
                            new float[]{0f, 0.55f, 1f},
                            Shader.TileMode.CLAMP));
                    c.drawPath(cone, p);
                }
                // 灯头近场小光晕
                p.setShader(new RadialGradient(x0, cy, Math.max(10f,
                        rect.height() * 0.22f),
                        new int[]{clear | 0x5A000000, clear | 0x00000000},
                        new float[]{0f, 1f}, Shader.TileMode.CLAMP));
                c.drawCircle(x0, cy, Math.max(10f, rect.height() * 0.22f), p);
            } catch (Throwable t) {
                // 绘制失败不影响文字
            }
        }

        @Override
        public void setAlpha(int alpha) {
            // 亮度由色表决定
        }

        @Override
        public void setColorFilter(android.graphics.ColorFilter cf) {
            // 固定色
        }

        @Override
        public int getOpacity() {
            return android.graphics.PixelFormat.TRANSLUCENT;
        }
    }

    public static final class SmearMask extends
            android.graphics.drawable.Drawable {
        private final int base;
        private final int[] blobs;
        private final boolean ring;
        private final float corner;
        private final float ringW;
        private final float[] cx = {0.30f, 0.56f, 0.82f};
        private final float[] cy = {0.40f, 0.56f, 0.66f};
        private final float[] cr = {0.60f, 0.50f, 0.44f};
        // v72: 绘制对象缓存 —— 旧版每帧新建 Paint/Path/RectF + 4 枚
        // RadialGradient, 设定面板滚动/滑杆重绘时成为卡顿源; 现按尺寸
        // 建一次, 之后复用 (Drawable 尺寸不变即零分配)
        private Paint p;
        private Path clip;
        private final RectF rf = new RectF();
        private float cw;
        private float ch;
        private final Shader[] sh = new Shader[4];

        /** @param cardBg 面板底色  @param dark 深色面板  @param cornerPx 圆角 px
         *  @param withRing 是否画外环  @param ringPx 外环宽 px */
        /** v192: 指定强调色 (0 = 用莫奈默认色) */
        private final int acc;

        public SmearMask(int cardBg, boolean dark, float cornerPx,
                         boolean withRing, float ringPx) {
            this(cardBg, dark, cornerPx, withRing, ringPx, 0);
        }

        /**
         * v192: 抹痕可按调用方给的强调色出团 ([翻译属] 芯片等) —— 三团色
         * 由该色按亮暗各调一档 (暗: 向墨底压, 亮: 向纸白提), 外环同色。
         */
        public SmearMask(int cardBg, boolean dark, float cornerPx,
                         boolean withRing, float ringPx, int accentColor) {
            this.corner = cornerPx;
            this.ring = withRing;
            this.ringW = ringPx;
            this.acc = accentColor == 0 ? 0 : (accentColor | 0xFF000000);
            int b0;
            int b1;
            int b2;
            if (accentColor == 0) {
                // v178: 抹痕改 莫奈取色 —— 三团色由壁纸派生的强调色算
                b0 = Palette.monetBlob(dark, 0);
                b1 = Palette.monetBlob(dark, 1);
                b2 = Palette.monetBlob(dark, 2);
            } else {
                int a = accentColor | 0xFF000000;
                int to = dark ? 0xFF0B1016 : 0xFFFFFFFF;
                b0 = Palette.blend(a, to, dark ? 0.40f : 0.70f) | 0xFF000000;
                b1 = Palette.blend(a, to, dark ? 0.30f : 0.56f) | 0xFF000000;
                b2 = Palette.blend(a, to, dark ? 0.20f : 0.42f) | 0xFF000000;
            }
            blobs = new int[]{b0, b1, b2};
            base = Palette.blend(cardBg, b0, dark ? 0.62f : 0.75f);
        }

        /** 无外环变体 (芯片选中底) */
        public SmearMask(int cardBg, boolean dark) {
            this(cardBg, dark, 0, false, 0);
        }

        private Shader blobShader(float x, float y, float r, int color) {
            return new RadialGradient(x, y, Math.max(1f, r), new int[]{
                    color, (color & 0x00FFFFFF)}, new float[]{0.40f, 1f},
                    Shader.TileMode.CLAMP);
        }

        @Override
        public void draw(Canvas c) {
            Rect b = getBounds();
            float w = b.width();
            float h = b.height();
            if (w < 4 || h < 4) {
                return;
            }
            if (p == null) {
                p = new Paint(Paint.ANTI_ALIAS_FLAG);
                clip = new android.graphics.Path();
            }
            if (w != cw || h != ch) {
                cw = w;
                ch = h;
                float d = Math.max(w, h);
                for (int i = 0; i < 3; i++) {
                    sh[i] = blobShader(w * cx[i], h * cy[i], d * cr[i],
                            blobs[i]);
                }
                sh[3] = blobShader(w * 0.18f, h * 0.78f, d * 0.40f, blobs[0]);
                rf.set(0, 0, w, h);
                clip.reset();
                float cr0 = corner > 0 ? corner : Math.min(w, h) * 0.28f;
                clip.addRoundRect(rf, cr0, cr0,
                        android.graphics.Path.Direction.CW);
            }
            int save = c.save();
            c.clipPath(clip);
            p.setShader(null);
            p.setColor(base | 0xFF000000);
            c.drawRect(0, 0, w, h, p);
            // 云团: 左浅 -> 右深 (参照笔抹痕方向)
            for (int i = 0; i < 3; i++) {
                p.setShader(sh[i]);
                c.drawCircle(w * cx[i], h * cy[i],
                        Math.max(1f, Math.max(w, h) * cr[i]), p);
            }
            // 轻微第二层 (左下角再抹一笔, 浅色更明显)
            p.setShader(sh[3]);
            c.drawCircle(w * 0.18f, h * 0.78f,
                    Math.max(1f, Math.max(w, h) * 0.40f), p);
            p.setShader(null);
            c.restoreToCount(save);
            if (ring) {
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(ringW);
                // v179: 抹痕外环改 莫奈强调色 (统一取色); v192: 指定色优先
                p.setColor(acc != 0 ? acc : Palette.monetAccent(null));
                c.drawRoundRect(new RectF(ringW / 2, ringW / 2, w - ringW / 2,
                        h - ringW / 2), corner > 0 ? corner
                        : Math.min(w, h) * 0.28f,
                        corner > 0 ? corner : Math.min(w, h) * 0.28f, p);
                p.setStyle(Paint.Style.FILL);
            }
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

    // ================= 扳手符号 (编辑态 "+" 位) =================

    /** 扳手绘制 (v32 公开): 45° 开口扳手 —— WrenchView 与轮盘中心共用 */
    public static void drawWrench(Canvas c, float cx, float cy, float size,
                                  int color) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        RectF rf = new RectF();
        float s = size * 0.78f;
        p.setColor(color);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeWidth(s * 0.15f);
        int save = c.save();
        c.rotate(-45f, cx, cy);
        // 头: 开口环 (顶部留 56° 缺口)
        float hr = s * 0.19f;
        float hy = cy - s * 0.26f;
        rf.set(cx - hr, hy - hr, cx + hr, hy + hr);
        c.drawArc(rf, -62f, 244f, false, p);
        // 柄: 自头心向下
        c.drawLine(cx, hy + hr * 0.2f, cx, cy + s * 0.40f, p);
        // 开口两颊
        float jaw = hr * 0.72f;
        c.drawLine(cx - jaw, hy - hr * 0.62f, cx - jaw, hy - hr * 1.22f, p);
        c.drawLine(cx + jaw, hy - hr * 0.62f, cx + jaw, hy - hr * 1.22f, p);
        c.restoreToCount(save);
    }

    /** 扳手: 45° 开口扳手 (开口环头 + 直柄); v32 绘制走 drawWrench 共用 */
    public static final class WrenchView extends View {
        private int ink = 0xFFFFFFFF;

        public WrenchView(Context c) {
            super(c);
        }

        public void setInk(int c) {
            ink = c;
            invalidate();
        }

        @Override
        protected void onDraw(Canvas c) {
            float s = Math.min(getWidth(), getHeight());
            drawWrench(c, getWidth() / 2f, getHeight() / 2f, s, ink);
        }
    }

    // ================= 笔符号 (v40 编辑态分页栏一旁: 改名/页色) =================

    /** 笔绘制: 45° 铅笔 —— 笔杆双线 + 笔尖三角 + 尾部隔段 (PenView 共用) */
    public static void drawPen(Canvas c, float cx, float cy, float size,
                               int color) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        float s = size * 0.80f;
        p.setColor(color);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeJoin(Paint.Join.ROUND);
        p.setStrokeWidth(Math.max(1f, s * 0.085f));
        int save = c.save();
        c.rotate(45f, cx, cy);
        // 笔杆: 竖置圆角杆 (尾在中上, 尖在中下)
        float bw = s * 0.34f;
        float top = cy - s * 0.42f;
        float bot = cy + s * 0.30f;
        c.drawLine(cx - bw / 2f, top, cx - bw / 2f, bot, p);
        c.drawLine(cx + bw / 2f, top, cx + bw / 2f, bot, p);
        // 笔尖: 三角 (从杆底收拢到尖点)
        c.drawLine(cx - bw / 2f, bot, cx, cy + s * 0.46f, p);
        c.drawLine(cx + bw / 2f, bot, cx, cy + s * 0.46f, p);
        // 尾部隔段 (橡皮箍)
        float band = cy - s * 0.24f;
        c.drawLine(cx - bw / 2f, band, cx + bw / 2f, band, p);
        c.restoreToCount(save);
    }

    /** 笔符号视图 (v40): 编辑态分页栏一旁, 点按 = 修改名称/页色 */
    public static final class PenView extends View {
        private int ink = 0xFFFFFFFF;

        public PenView(Context c) {
            super(c);
        }

        public void setInk(int c) {
            ink = c;
            invalidate();
        }

        @Override
        protected void onDraw(Canvas c) {
            float s = Math.min(getWidth(), getHeight());
            drawPen(c, getWidth() / 2f, getHeight() / 2f, s, ink);
        }
    }

    // ================= 色域 / 底色 预览芯片 =================

    /**
     * 预览芯片 (主题属):
     *  0 渐变色 (v107: 左 底色/壁纸色 -> 右 页色, 免着色器切片渐变) /
     *  1 纯色 (页色) / 2 底图-自设未选图 (山形导入图标 + 右下角一支笔,
     *  页色->右区色 底) / 3 自定义色 (调节面板图标) /
     *  4 (v107) 自设未选图 = 白色中性块, 不随页色/分页变; 已选图由
     *  previewCell 直接换 ImageThumbView 显示真图 (轮盘 底图·自设 同语)。
     */
    public static final class PreviewChip extends View {
        private final int kind;
        private int pageColor;
        private int rightColor;
        private int dark;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rf = new RectF();

        public PreviewChip(Context c, int kind, int page, int right, int dark) {
            super(c);
            this.kind = kind;
            this.pageColor = page | 0xFF000000;
            this.rightColor = right | 0xFF000000;
            this.dark = dark;
        }

        @Override
        protected void onDraw(Canvas c) {
            float w = getWidth();
            float h = getHeight();
            // v106: 选图/弹窗回归的过渡帧可能以 0 尺寸/未完成量算入画
            // (曾表现为 渐变色预览变白 = 选中格抹痕底透出) —— 尺寸退化
            // 时不画, 请求重排并延时重绘自愈
            if (w < 4f || h < 4f) {
                requestLayout();
                postInvalidateDelayed(120);
                return;
            }
            float r = dp(getContext(), 9);
            rf.set(0, 0, w, h);
            p.setStyle(Paint.Style.FILL);
            p.setShader(null);
            if (kind == 1) {
                // 纯色 = 页色实心
                p.setColor(pageColor);
                c.drawRoundRect(rf, r, r, p);
            } else if (kind == 3) {
                // 自定义色 = 中性块 (调节面板图标另绘)
                p.setColor(dark == 1 ? 0xFF3A4654 : 0xFFE6EBF1);
                c.drawRoundRect(rf, r, r, p);
            } else if (kind == 4) {
                // v107 面板 自设·未选图 = 白色中性块: 不随页色/分页切换变
                // 色 (原 页色实心, 切页跟着变 = 反馈), 与 渐变色档 同为中性
                // 观感; 选图后 previewCell 直接换 ImageThumbView 显示真图
                p.setColor(dark == 1 ? 0xFF3A4654 : 0xFFE9EDF2);
                c.drawRoundRect(rf, r, r, p);
            } else {
                // v107 免着色器 垂直切片渐变: Shader 路径在部分机型上整块
                // 不入画 (曾表现 渐变色预览变白 = 选中格抹痕底透出, v106
                // 三层自愈未断根), 切片实色绘制不依赖 Shader, 恒可见。
                // kind 0 渐变色 = 左 底色(壁纸取色/自设色) -> 右 页色
                // (v107 按反馈调转: 原 页色->右区色);
                // kind 2 底图·自设未选图 = 维持 原 页色->右区色 底。
                int ca = kind == 0 ? rightColor : pageColor;
                int cb = kind == 0 ? pageColor : rightColor;
                Path clip = new Path();
                clip.addRoundRect(rf, r, r, Path.Direction.CW);
                int sv = c.save();
                c.clipPath(clip);
                int n = Math.max(8, Math.min(24, Math.round(w / 4f)));
                for (int i = 0; i < n; i++) {
                    float x0 = w * i / n;
                    float x1 = w * (i + 1) / n;
                    p.setColor(lerpColor(ca, cb, (i + 0.5f) / n));
                    c.drawRect(x0, 0, x1, h, p);
                }
                c.restoreToCount(sv);
            }
            if (kind == 2) {
                // 壁纸图标: 远山 + 日
                p.setColor(0xCCFFFFFF);
                c.drawCircle(w * 0.70f, h * 0.34f, Math.min(w, h) * 0.10f, p);
                android.graphics.Path mtn = new android.graphics.Path();
                mtn.moveTo(w * 0.08f, h * 0.78f);
                mtn.lineTo(w * 0.40f, h * 0.42f);
                mtn.lineTo(w * 0.62f, h * 0.78f);
                mtn.close();
                c.drawPath(mtn, p);
                p.setColor(0x99FFFFFF);
                mtn.reset();
                mtn.moveTo(w * 0.42f, h * 0.78f);
                mtn.lineTo(w * 0.66f, h * 0.52f);
                mtn.lineTo(w * 0.92f, h * 0.78f);
                mtn.close();
                c.drawPath(mtn, p);
                // 右下角一支笔 (斜向, 笔尖朝左下)
                int save = c.save();
                c.rotate(-45f, w * 0.74f, h * 0.74f);
                p.setColor(0xFFF4F7FA);
                rf.set(w * 0.70f, h * 0.40f, w * 0.78f, h * 0.82f);
                c.drawRoundRect(rf, w * 0.03f, w * 0.03f, p);
                p.setColor(dark == 1 ? 0xFF2E3A48 : 0xFF5A6A7A);
                rf.set(w * 0.70f, h * 0.34f, w * 0.78f, h * 0.42f);
                c.drawRoundRect(rf, w * 0.03f, w * 0.03f, p);
                android.graphics.Path tip = new android.graphics.Path();
                tip.moveTo(w * 0.70f, h * 0.82f);
                tip.lineTo(w * 0.74f, h * 0.90f);
                tip.lineTo(w * 0.78f, h * 0.82f);
                tip.close();
                p.setColor(0xFFE8C98A);
                c.drawPath(tip, p);
                c.restoreToCount(save);
            } else if (kind == 3) {
                // 调节面板图标: 两条横轨 + 旋钮
                p.setColor(dark == 1 ? 0xFFC5CED8 : 0xFF4A5664);
                p.setStrokeWidth(Math.max(2f, h * 0.07f));
                p.setStrokeCap(Paint.Cap.ROUND);
                c.drawLine(w * 0.18f, h * 0.34f, w * 0.82f, h * 0.34f, p);
                c.drawLine(w * 0.18f, h * 0.66f, w * 0.82f, h * 0.66f, p);
                p.setStyle(Paint.Style.FILL);
                p.setColor(Palette.monetAccent(getContext()));
                c.drawCircle(w * 0.40f, h * 0.34f, h * 0.11f, p);
                c.drawCircle(w * 0.66f, h * 0.66f, h * 0.11f, p);
                p.setStyle(Paint.Style.FILL);
            }
            // 内缘细描边
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(1.5f);
            p.setColor(dark == 1 ? 0x33FFFFFF : 0x22000000);
            rf.set(0.75f, 0.75f, w - 0.75f, h - 0.75f);
            c.drawRoundRect(rf, r, r, p);
            p.setStyle(Paint.Style.FILL);
        }

        /** v107: sRGB 线性插值 (切片渐变用; 恒不透明) */
        private static int lerpColor(int a, int b, float t) {
            if (t <= 0f) {
                return a | 0xFF000000;
            }
            if (t >= 1f) {
                return b | 0xFF000000;
            }
            int ar = (a >> 16) & 0xFF;
            int ag = (a >> 8) & 0xFF;
            int ab = a & 0xFF;
            int br = (b >> 16) & 0xFF;
            int bg = (b >> 8) & 0xFF;
            int bb = b & 0xFF;
            return 0xFF000000
                    | (Math.round(ar + (br - ar) * t) << 16)
                    | (Math.round(ag + (bg - ag) * t) << 8)
                    | Math.round(ab + (bb - ab) * t);
        }
    }

    // ================= 杂项 =================

    public static int dp(Context c, float v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }


    public static android.graphics.drawable.GradientDrawable roundBg(
            int color, float radius) {
        android.graphics.drawable.GradientDrawable g =
                new android.graphics.drawable.GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(radius);
        return g;
    }

    public static TextView text(Context c, String s, float sizeSp, int color,
                                 boolean bold) {
        TextView tv = new TextView(c);
        tv.setText(s);
        tv.setTextSize(sizeSp);
        tv.setTextColor(color);
        tv.getPaint().setFakeBoldText(bold);
        return tv;
    }
}
