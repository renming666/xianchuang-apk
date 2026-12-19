package com.xianchuang;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.DashPathEffect;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PathEffect;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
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
            if (progress > 0.001f) {
                p.setColor(leftColor);
                rf2.set(tx0, cy - rad, Math.max(tx0 + rad * 2, split), cy + rad);
                c.drawRoundRect(rf2, rad, rad, p);
                if (split - tx0 > rad * 2) {
                    rf2.set(tx0 + rad, cy - rad, split, cy + rad);
                    c.drawRect(rf2, p);
                }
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
                // 选中槽底色
                if (on) {
                    p.setStyle(Paint.Style.FILL);
                    p.setColor((accent & 0x00FFFFFF) | 0x26000000);
                    rf.set(dp(getContext(), 6f), slotH * i + dp(getContext(), 5f),
                            w - dp(getContext(), 6f),
                            slotH * (i + 1) - dp(getContext(), 5f));
                    c.drawRoundRect(rf, dp(getContext(), 12f),
                            dp(getContext(), 12f), p);
                }
                // 竖排页签名 (逐字下排)
                String nm = names[i];
                p.setStyle(Paint.Style.FILL);
                p.setColor(on ? accent : sub);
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

    // ================= 竖排栏名 / 横向属名 =================

    public static TextView vLabel(Context c, String text, int color, float dp) {
        TextView tv = new TextView(c);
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
                items[i].setTextColor(on ? accent : fgOn);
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
            p.setColor(REF_BLUE);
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
                dy = by + bh + gap + dp(getContext(), 1);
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
            p.setColor(REF_BLUE);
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
                Bitmap out = StyleKit.transformSquare(b, shape, idx, 0);
                styleBadge = out != null ? out : b;
                badgeKey = key;
                return styleBadge;
            } catch (Throwable t) {
                return null;
            }
        }

        private int deepInk() {
            return Palette.deepen(pageColor, 0.62f, 0.9f);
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
            } else if (kind == 1) {
                if (idx <= 0) {
                    pStroke.setStyle(Paint.Style.STROKE);
                    pStroke.setStrokeWidth(dp(getContext(), 1.2f));
                    pStroke.setColor(dashInk());
                    pStroke.setPathEffect(new DashPathEffect(
                            new float[]{dp(getContext(), 4), dp(getContext(), 3)}, 0));
                    c.drawCircle(w / 2f, h / 2f, s * 0.36f, pStroke);
                    pStroke.setPathEffect(null);
                } else {
                    pStroke.setStyle(Paint.Style.STROKE);
                    pStroke.setStrokeWidth(dp(getContext(), 1.6f));
                    pStroke.setColor(chipInk(dark));
                    float tile = s * 0.78f;
                    float x0 = (w - tile) / 2f;
                    float y0 = (h - tile) / 2f;
                    Path path = new Path();
                    Glyphs.patternUnit(path, idx, x0, y0, tile);
                    c.drawPath(path, pStroke);
                }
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
        public SmearMask(int cardBg, boolean dark, float cornerPx,
                         boolean withRing, float ringPx) {
            this.corner = cornerPx;
            this.ring = withRing;
            this.ringW = ringPx;
            if (dark) {
                blobs = new int[]{0xFF24313C, 0xFF30495A, 0xFF416D89};
                base = Palette.blend(cardBg, 0xFF24313C, 0.62f);
            } else {
                blobs = new int[]{0xFFE1ECF3, 0xFFC1D9E8, 0xFFA1C5DC};
                base = Palette.blend(cardBg, 0xFFE1ECF3, 0.75f);
            }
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
                p.setColor(REF_BLUE);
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
                p.setColor(REF_BLUE);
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
