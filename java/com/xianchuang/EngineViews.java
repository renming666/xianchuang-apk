package com.xianchuang;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.view.MotionEvent;
import android.view.View;

import java.util.ArrayList;
import java.util.List;

/**
 * 引擎属视图 (舷窗 v20):
 * - PanelPreview: 面板预览 = 8 个分页色 + 行x列 方块 (按实际行列数排版);
 * - Wheel / WheelPanel: 己字型盘缠轮盘 (v20 按手绘图 1:1 重绘): 连续方形
 *   螺旋带从中心点盘绕向外约两圈, 两端圆帽, 应用方块沿带等弧长粘连 ——
 *   不再是只有数字方向粘连线的九宫格; 轮盘禁旋转 (v10), 圆周按分页数
 *   等分为 "刻", 点刻 = 换页; 面板视图: 长按中心 "+" = 开设定面板,
 *   点中心 "+" = 添加, 点方块 = 启动; 不再绘制数字与右上角齿轮。
 */
public final class EngineViews {

    private EngineViews() {
    }

    /** v65: 轮盘图标不再整体随 比例属·前景 缩放 —— 前景占比已在
     *  AppRepo 合成体内只缩前景图形 (v60 语义: 页色底板恒满幅), 此处
     *  再乘会连带整枚图标/底板一起缩 (真机 "调节前景会连带图标变化");
     *  现恒 1f, 图标外框恒定, 只有合成体内的前景层随滑杆缩放。 */
    static float fgScaleFor(AppRepo.Item it) {
        return 1f;
    }

    /** 面板预览: 8 个分页色 + 行x列 方块 (实际行列) */
    public static final class PanelPreview extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rf = new RectF();
        private int page;
        private int rows = 2;
        private int cols = 4;
        private int pageColor = 0xFF5698C3;
        private List<AppRepo.Item> items = new ArrayList<AppRepo.Item>();
        private List<Drawable> icons = new ArrayList<Drawable>();
        /** v78: 侧栏居右镜像 (预览图与主屏列表同向) */
        private boolean mirror;

        /** v76: 页签胶囊点按回调 (引擎属面板预览图 = 改名/页色入口;
         *  主题属的 “笔” 已按反馈移除, 编辑改在预览图进行) */
        public interface ChipListener {
            void onChipTap(int page);
        }

        /** v77: 页签行尾 “笔” (改名 / 页色, 目标 = 当前页) */
        public interface PenListener {
            void onPenTap();
        }

        private ChipListener chipListener;
        private PenListener penListener;

        public void setChipListener(ChipListener l) {
            chipListener = l;
            setClickable(l != null);
        }

        public void setPenListener(PenListener l) {
            penListener = l;
            setClickable(true);
        }

        /** 页签行尾 “笔” 命中 (几何与 onDraw 同源, 含 dp(5) 触达放宽) */
        private boolean penAt(float x, float y) {
            float w = getWidth();
            float pad = dp(8);
            float topH = dp(16);
            int pc = Math.min(9, Prefs.pageCount());
            float chip = Math.min(dp(18), (w - pad * 2)
                    / Math.max(1, pc) - dp(3));
            float totalW = pc * chip + Math.max(0, pc - 1) * dp(3);
            float cx0 = (w - totalW) / 2f;
            float px0 = cx0 + totalW + dp(6);
            if (px0 + dp(12) > w - pad) {
                return false;
            }
            return x >= px0 - dp(5) && x <= px0 + dp(13)
                    && y >= pad - dp(5) && y <= pad + topH + dp(5);
        }

        public PanelPreview(Context c) {
            super(c);
            setData(Prefs.curTab(), Prefs.matrixRows(), Prefs.matrixCols(),
                    Prefs.pageColor(c, Prefs.curTab()));
        }

        public void setData(int page, int rows, int cols, int color) {
            // v85: 预览图恒显示 底部视图排版 (不再随 侧栏居右镜像同步)
            setData(page, rows, cols, color, false);
        }

        /** v78: mirror = 侧栏居右镜像 —— 预览图与主屏应用列表同向
         *  (主屏居右时行内数据序右起, 预览图此前恒左起 = 两图不一致);
         *  图标按视觉序生成, 拼图凹凸用 行内视觉序 (与主屏同口径) */
        public void setData(int page, int rows, int cols, int color,
                            boolean mirrorIn) {
            this.page = page;
            this.rows = Math.max(1, rows);
            this.cols = Math.max(1, cols);
            this.pageColor = color | 0xFF000000;
            this.mirror = mirrorIn;
            try {
                items = AppRepo.pageItems(getContext(), page, this.rows, this.cols);
            } catch (Throwable t) {
                items = new ArrayList<AppRepo.Item>();
            }
            icons.clear();
            for (int r = 0; r < this.rows; r++) {
                int rowItems = Math.max(0, Math.min(this.cols,
                        items.size() - r * this.cols));
                int firstVis = mirror ? (this.cols - rowItems) : 0;
                for (int q = 0; q < this.cols; q++) {
                    int visIdx = r * this.cols + q;
                    int dataIdx = mirror
                            ? r * this.cols + (this.cols - 1 - q)
                            : visIdx;
                    Drawable d = null;
                    try {
                        if (dataIdx >= 0 && dataIdx < items.size()) {
                            int posInRow = Math.max(0, q - firstVis);
                            d = AppRepo.iconFor(getContext(),
                                    items.get(dataIdx), Prefs.iconStyle(),
                                    r, posInRow, this.rows, rowItems);
                        }
                    } catch (Throwable t) {
                        d = null;
                    }
                    icons.add(d);
                }
            }
            invalidate();
        }

        /** 命中的页签胶囊 (未命中 = -1; 几何与 onDraw 同源, 含 dp(5) 触达放宽;
         *  v76: 引擎属面板预览图 = 改名/页色入口) */
        private int chipAt(float x, float y) {
            float w = getWidth();
            float pad = dp(8);
            float topH = dp(16);
            int pc = Math.min(9, Prefs.pageCount());
            float chip = Math.min(dp(18), (w - pad * 2)
                    / Math.max(1, pc) - dp(3));
            float totalW = pc * chip + Math.max(0, pc - 1) * dp(3);
            float cx0 = (w - totalW) / 2f;
            if (y < pad - dp(5) || y > pad + topH + dp(5)) {
                return -1;
            }
            int i = (int) Math.floor((x - cx0) / (chip + dp(3)));
            if (i < 0 || i >= pc) {
                return -1;
            }
            float cx = cx0 + i * (chip + dp(3));
            return (x >= cx - dp(2) && x <= cx + chip + dp(2)) ? i : -1;
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            if (e.getActionMasked() == MotionEvent.ACTION_UP) {
                if (penListener != null && penAt(e.getX(), e.getY())) {
                    penListener.onPenTap();
                    return true;
                }
                if (chipListener != null) {
                    int i = chipAt(e.getX(), e.getY());
                    if (i >= 0) {
                        chipListener.onChipTap(i);
                        return true;
                    }
                }
            }
            return super.onTouchEvent(e);
        }

        private float dp(float v) {
            return v * getResources().getDisplayMetrics().density;
        }

        /** v77: 预览墨色 (空槽描边/笔) 随设定面板亮暗出墨 —— 旧硬编码白墨
         *  在亮色面板上白笔白底不可见 */
        private int ink = 0xFFE6E9EE;

        public void setInk(int c) {
            ink = c | 0xFF000000;
            invalidate();
        }

        @Override
        protected void onDraw(Canvas c) {
            float w = getWidth();
            float h = getHeight();
            float pad = dp(8);
            float topH = dp(16);
            // v44: 页签数与主面板同口径 (1..9, 旧式最多 8 与行列属 页=9 不一致)
            int pc = Math.min(9, Prefs.pageCount());
            float chip = Math.min(dp(18), (w - pad * 2) / Math.max(1, pc) - dp(3));
            // 分页色胶囊行: 顶部居中 (v19 红框区), 应用列表网格在其下不再被胶囊叠盖
            float cy0 = pad;
            float gridTop = pad + topH + dp(6);
            // 行x列 方块 (占满预览区)
            float availW = w - pad * 2;
            float availH = h - gridTop - pad;
            float cellW = availW / cols;
            float cellH = availH / rows;
            float cell = Math.min(cellW, cellH);
            float gx = pad + (availW - cell * cols) / 2f;
            float gy = gridTop + (availH - cell * rows) / 2f;
            for (int r = 0; r < rows; r++) {
                for (int q = 0; q < cols; q++) {
                    int idx = r * cols + q;
                    float x = gx + q * cell;
                    float y = gy + r * cell;
                    // v85: 预览图图标取消线框 (不再画 格位圆角底/描边)
                    if (idx < icons.size() && icons.get(idx) != null) {
                        Drawable d = icons.get(idx);
                        int ins = Math.round(cell * 0.18f);
                        d.setBounds((int) (x + ins), (int) (y + ins),
                                (int) (x + cell - ins), (int) (y + cell - ins));
                        d.draw(c);
                    }
                    // v20: 空槽不再画 "+" (设定面板下空列表不显 +)
                }
            }
            // 分页色胶囊行: 顶部居中 (v19 图示红框区)
            float totalW = pc * chip + Math.max(0, pc - 1) * dp(3);
            float cx0 = (w - totalW) / 2f;
            for (int i = 0; i < pc; i++) {
                float x = cx0 + i * (chip + dp(3));
                rf.set(x, cy0, x + chip, cy0 + topH);
                p.setStyle(Paint.Style.FILL);
                p.setColor(Prefs.pageColor(getContext(), i));
                c.drawRoundRect(rf, dp(4), dp(4), p);
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(i == page ? dp(2) : dp(1));
                p.setColor(i == page ? 0xFF3F86D6 : 0x66808080);
                c.drawRoundRect(rf, dp(4), dp(4), p);
            }
            // v77 三轮: 页签行尾 “笔” 复刻 主题属分页栏的标准 45° 铅笔
            // (Widgets.drawPen, 与 v75 scopePen / 主面板分页栏一旁 笔 同源)
            // —— 旧 细斜线+点 过于纤细, 按反馈替换
            float px0 = cx0 + totalW + dp(6);
            float pyC = cy0 + topH / 2f;
            if (px0 + dp(14) <= w - pad) {
                Widgets.drawPen(c, px0 + dp(8), pyC, dp(20), ink);
                p.setStyle(Paint.Style.STROKE);
            }
        }
    }

    /**
     * 己字型盘缠底图 (v20): 连续方形螺旋采样线。
     * 参数方程: 角 θ 随 t 从 0 走 turns 圈, 方形半宽 w = 0.10 + 0.55t,
     * 点距中心 r = w / max(|cosθ|,|sinθ|) —— 直边 + 方角, 由内向外盘缠;
     * 角点最远 = 0.65*1.414 = 0.92 (圆内, 不溢出圈外)。
     */
    static float[][] coilPath(int samples, float turns) {
        float[][] out = new float[Math.max(8, samples)][];
        int n = out.length;
        for (int i = 0; i < n; i++) {
            float t = n == 1 ? 0f : i / (float) (n - 1);
            double th = t * turns * 2.0 * Math.PI;
            float w = 0.10f + 0.55f * t;
            double ca = Math.cos(th);
            double sa = Math.sin(th);
            float r = w / (float) Math.max(Math.abs(ca), Math.abs(sa));
            out[i] = new float[]{(float) (ca * r), (float) (sa * r)};
        }
        return out;
    }

    /** 沿盘缠带等弧长取 n 个方块心 (含带首 = 中心 "+" 位) */
    static float[][] cellsOnCoil(int n, float turns) {
        n = Math.max(1, n);
        float[][] dense = coilPath(720, turns);
        float[] cum = new float[dense.length];
        float total = 0f;
        for (int i = 1; i < dense.length; i++) {
            float dx = dense[i][0] - dense[i - 1][0];
            float dy = dense[i][1] - dense[i - 1][1];
            total += (float) Math.sqrt(dx * dx + dy * dy);
            cum[i] = total;
        }
        float[][] out = new float[n][];
        int k = 0;
        for (int i = 0; i < n; i++) {
            float target = total * i / (float) n;
            while (k < cum.length - 2 && cum[k + 1] < target) {
                k++;
            }
            out[i] = dense[k];
        }
        return out;
    }

    /** 盘缠带方块间距 (归一化): 供方块尺寸推算 */
    static float coilPitch(float turns) {
        float[][] dense = coilPath(360, turns);
        float total = 0f;
        for (int i = 1; i < dense.length; i++) {
            float dx = dense[i][0] - dense[i - 1][0];
            float dy = dense[i][1] - dense[i - 1][1];
            total += (float) Math.sqrt(dx * dx + dy * dy);
        }
        return total / 23f;
    }

    private static void drawCoilBand(Canvas c, Paint p, float[][] dense,
                                     float cx, float cy, float R,
                                     int pageColor) {
        Path rp = new Path();
        boolean first = true;
        for (float[] pt : dense) {
            float x = cx + pt[0] * R;
            float y = cy + pt[1] * R;
            if (first) {
                rp.moveTo(x, y);
                first = false;
            } else {
                rp.lineTo(x, y);
            }
        }
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeJoin(Paint.Join.ROUND);
        p.setColor((pageColor & 0x00FFFFFF) | 0x66000000);
        p.setStrokeWidth(R * 0.085f);
        c.drawPath(rp, p);
        p.setColor(Palette.deepen(pageColor, 0.55f, 0.62f) | 0xFF000000);
        p.setStrokeWidth(R * 0.055f);
        c.drawPath(rp, p);
        p.setStrokeCap(Paint.Cap.BUTT);
    }

    /**
     * 设定面板轮盘预览 (v21 重制): 每个分页 = 圆周一枚刻, 刻下沿半径排方块
     * (方块数 = 该页应用数, 从 1 编号); 支持「挼一下」——
     * 拖拽方块沿半径拉伸/压缩, 方块之间的连线随之变长/变短/变形。
     * v25: 整盘按规范朝向绘制 (当前刻恒在正下方, 与主屏轮盘完全一致)。
     */
    public static final class Wheel extends View {
        public interface Listener {
            void onPageChanged(int page);

            void onAddRequested();

            /** v62: 挼动伸展落盘后回调 (主屏轮盘即时刷新) */
            default void onStretchSaved() {
            }
        }

        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint tp = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rf = new RectF();
        private final Path path = new Path();
        private Listener listener;
        private int pageColor = 0xFF5698C3;
        private int rightColor = 0xFF7B4FA0;
        private List<AppRepo.Item> items = new ArrayList<AppRepo.Item>();
        private List<Drawable> icons = new ArrayList<Drawable>();
        /** 每方块径向拉伸量 (归一化半径; 挼一下, 落盘供主屏轮盘同步) */
        private float[] stretch = new float[0];
        private int dragIdx = -1;
        private float dragRad0;
        private float dragStretch0;
        // v30: 盘缠圈数/方块随九州变化 (切州布局随之改变)
        private float[][] coil = coilPath(600, 2.2f);
        private float[][] cells = cellsOnCoil(2, 2.2f);
        private float coilTurns = 2.2f;
        private float coilBlock = 1f;
        /** v78: 每项图标绘制几何 [x, y, half] (视图坐标; 移除动画定位用) */
        private float[][] mItemRects;

        public Wheel(Context c) {
            super(c);
            setFocusable(true);
            // v63: 节气底图异步解码完成后本视图自动重绘 (主线程零解码)
            TermArt.register(this);
            refreshPage();
        }

        /** v78: 第 idx 项 (0 起) 图标的屏幕中心与半宽 —— 轮盘引擎
         *  移除应用动画定位用; 未绘制/越界返回 null */
        public float[] itemIconRect(int idx) {
            try {
                if (mItemRects == null || idx < 0 || idx >= mItemRects.length
                        || mItemRects[idx] == null) {
                    return null;
                }
                int[] loc = new int[2];
                getLocationOnScreen(loc);
                float[] r = mItemRects[idx];
                return new float[]{loc[0] + r[0], loc[1] + r[1], r[2]};
            } catch (Throwable t) {
                return null;
            }
        }

        public void setListener(Listener l) {
            listener = l;
        }

        public void setThemeColors(int page, int right) {
            pageColor = page | 0xFF000000;
            rightColor = right | 0xFF000000;
            invalidate();
        }

        /** 只载入当前刻 (页) 的项, 沿「己」字型盘缠带排版 (v22) */
        public void refreshPage() {
            try {
                pageColor = Prefs.pageColor(getContext(), Prefs.curTab());
            } catch (Throwable t) {
                pageColor = 0xFF5698C3;
            }
            items = new ArrayList<AppRepo.Item>();
            icons = new ArrayList<Drawable>();
            try {
                items = AppRepo.pageItems(getContext(), Prefs.curTab(),
                        Prefs.matrixRows(), Prefs.matrixCols());
            } catch (Throwable t) {
                items = new ArrayList<AppRepo.Item>();
            }
            for (AppRepo.Item it : items) {
                Drawable d = null;
                try {
                    d = AppRepo.iconFor(getContext(), it, Prefs.iconStyle());
                } catch (Throwable t) {
                    d = null;
                }
                icons.add(d);
            }
            // v32: 盘缠圈数/方块尺寸随九州的变化只在 纯色 生效
            coilTurns = CityKit.coilTurns(solidCity());
            coilBlock = CityKit.blockScale(solidCity());
            coil = coilPath(600, coilTurns);
            cells = cellsOnCoil(items.size() + 1, coilTurns);
            // v24: 挼动伸展落盘, 与主屏轮盘共享 (预览修改即主屏生效)
            // v62: 同主屏 —— 按本刻方块数 比例重采样 (其他刻跟挼好的
            // 排版一致, 不再只抄前缀)
            stretch = resampleStretch(Prefs.wheelStretch());
            invalidate();
        }

        /** 挼伸展比例重采样 (v62, 与 WheelPanel 同式) */
        private float[] resampleStretch(float[] saved) {
            int n = items.size();
            if (saved == null || saved.length == 0 || n <= 0) {
                return new float[Math.max(0, n)];
            }
            if (saved.length == n) {
                return saved;
            }
            float[] ns = new float[n];
            for (int i = 0; i < n; i++) {
                float t = n == 1 ? 0f : (float) i / (n - 1);
                float x = t * (saved.length - 1);
                int i0 = (int) x;
                if (i0 > saved.length - 1) {
                    i0 = saved.length - 1;
                }
                int i1 = Math.min(saved.length - 1, i0 + 1);
                float f = x - i0;
                ns[i] = saved[i0] * (1f - f) + saved[i1] * f;
            }
            return ns;
        }

        private float dp(float v) {
            return v * getResources().getDisplayMetrics().density;
        }

        private int ticks() {
            return Math.max(1, Math.min(9, Prefs.pageCount()));
        }

        /** 规范朝向 (v29): 南在正上方 —— 当前刻恰在正上方 (12 点方向),
         *  以正上方定当前所在刻 (旧版当前刻在正下方, 按反馈调转) */
        private float canonRot() {
            int cur = Math.max(0, Math.min(ticks() - 1, Prefs.curTab()));
            float step = 360f / Math.max(1, ticks());
            return ((-cur * step) % 360f + 360f) % 360f;
        }

        private float radius() {
            // v77 二轮: 预览排版退回 v75 —— 半径 = 短边(扣 20dp) x 0.44,
            // 盘心下偏 4dp; v77 一轮的 0.48x 满短边口径按反馈撤销
            // (v76 起预览区出现多余空白的退回口径, 与 v75 效果一致)
            return Math.min(getWidth(), getHeight() - dp(20)) * 0.44f;
        }

        /** v32: 九州/自设盘底只在 纯色 生效 (渐变 = 页色圆盘, 不再残留九州)
         *  v34: 七曜残留档 (0..6) 兑底默认 冀州 —— 轮盘纯色恒有九州底图
         *  v63: 九州选项 (chip + 九州划块) 已从设定面板移除; 旧档遗留的
         *  底图值 (8..16/0..6) 仍按此回落渲染, 点 节气/自设 即可切离 */
        private int solidCity() {
            try {
                int pg = Math.max(0, Math.min(ticks() - 1, Prefs.curTab()));
                if (Prefs.effThemeMode(pg) != 1) {
                    return -1;
                }
                int st = Prefs.effSolidTheme(pg);
                int city = CityKit.cityOf(st);
                if (city >= 0) {
                    return city;
                }
                if (st == 7) {
                    return -1;                     // 自设图片盘底
                }
                if (st == 17) {
                    return -1;                     // v55: 节气盘底 (非九州)
                }
                return 0;                          // 其余档 (七曜残留) 默认 冀州
            } catch (Throwable t) {
                return -1;
            }
        }

        /** 外圈显示区域 (v26): 外圈半径 = 可用半径 x 外圈% */
        private float outerR(float R) {
            return R * Prefs.wheelOuterPct() / 100f;
        }

        /**
         * 比例属·图标 (v41 与面板引擎同口径): 轮盘图标直径 = 面板图标
         * dp(34..72) x 滑杆档位 (默认 60 档 = 53.2dp, 两引擎同尺寸);
         * 轮盘图标直径 = 2.52 x 方块 x 前景占比, 故 方块 = 面板图标 / 2.52,
         * 再以盘缠几何间距 (coilPitch x Ro x 0.68 / Ro x 0.20, 九州系数)
         * 为上限 —— 方块不压带、不互相重叠; 几何放得下时取 面板 x 0.84
         * (v51 按反馈整体再调小些, 主屏与设定面板预览同口径; v48 曾取
         * 1.0 与面板同口径), 放不下时取几何上限 (小屏预览区)。v43:
         * 滑杆 60 档以上再加长 —— 拉到最右 = dp(72), 60 档及以下保持
         * 原口径。
         */
        private float iconFactor() {
            try {
                int city = solidCity();
                float R = outerR(radius());
                float base = Math.min(coilPitch(CityKit.coilTurns(city)) * R * 0.68f,
                        R * 0.20f) * CityKit.blockScale(city);
                if (base <= 1f) {
                    return 1f;
                }
                float r = Prefs.ratioIcon();
                float dpv = r <= 60f
                        ? 36f + (56f - 36f) * (r / 60f)
                        : 56f + (76f - 56f) * ((r - 60f) / 40f);
                float iconPx = dp(dpv);
                return Math.min(1f, (iconPx * 0.84f / 2.52f) / base);
            } catch (Throwable t) {
                return 1f;
            }
        }

        /** v65: 恒 1f —— 前景占比已在合成体内只缩前景, 不再整体缩放 */
        private static float fgScaleFor(AppRepo.Item it) {
            return 1f;
        }

        /** 比例属·前景 (v34): 图标在方块内的占比缩放;
         *  v43: 全档调节 0.30..1.30 (v40 的 ≤1.0 钳制移除) —— 基础应用
         *  图标同样随滑杆放大; drawBlock 侧另有 0.4..1.3 同口径钳制 */
        private float fgScaleSafe() {
            try {
                return Prefs.fgScale();
            } catch (Throwable t) {
                return 1f;
            }
        }

        private float centerY() {
            // v77 二轮: 预览排版退回 v75 —— 盘心 = 高度一半 + 4dp
            return getHeight() / 2f + dp(4);
        }

        @Override
        protected void onDraw(Canvas c) {
            float cx = getWidth() / 2f;
            float cy = centerY();
            float R = radius();
            // v26 内外圈/分页显示区域: 外圈 = 盘底半径, 内圈 = 右区色圆半径,
            // 分页 = 刻线内端半径 (三者独立可调, 与主屏轮盘同式)
            float Ro = outerR(R);
            int tk = ticks();
            int cur = Math.max(0, Math.min(tk - 1, Prefs.curTab()));

            // 盘底 + 内圈 + 外环 (不随转)
            // v29: 九州档 (solidTheme 8..16) 盘底 = 裁圆地形图 + 压暗垫层
            // v31: 自设档 (solidTheme 7) + 已导入图片 = 裁圆用户图片盘底
            // v32: 九州/自设盘底只在 纯色 生效 (渐变盘底 = 页色圆盘)
            int city = solidCity();
            // v37: 分界/刻尺 栏移除后取景恒为中性默认 (Prefs 内固定:
            // 中/盘心 + 1x 全貌 + 0 度平视 = 整张底图平铺盘面)
            float mapZoom;
            try {
                mapZoom = Prefs.mapZoomFactor();
            } catch (Throwable tZ) {
                mapZoom = 1f;
            }
            float zoomV = Prefs.mapZoomNorm();
            int mapRegion = Prefs.mapRegion();
            float mapDir = Prefs.mapRegionDirDeg(mapRegion);
            float mapAnchor = Prefs.mapRegionAnchor(mapRegion);
            float mapTilt;
            try {
                mapTilt = Prefs.mapTiltDeg();
            } catch (Throwable tT) {
                mapTilt = 0f;
            }
            // v46: 预览盘底跟随明度属·面板 (saveLayerAlpha, 地形同淡)
            float bgA = Prefs.panelAlpha();
            int diskLayer = -1;
            if (bgA < 0.999f) {
                diskLayer = c.saveLayerAlpha(0, 0, getWidth(), getHeight(),
                        Math.max(0, Math.min(255, Math.round(bgA * 255f))));
            }
            // v55: 节气盘底 (纯色·节气) —— 节气底图裁圆铺满 (预览同式)
            Bitmap termBmp = null;
            try {
                int tpg = Math.max(0, Math.min(ticks() - 1, Prefs.curTab()));
                if (Prefs.effThemeMode(tpg) == 1
                        && Prefs.effSolidTheme(tpg) == 17) {
                    termBmp = TermArt.bitmap(getContext(),
                            Prefs.effTermIdx(tpg));
                }
            } catch (Throwable tTrm) {
                termBmp = null;
            }
            if (termBmp != null) {
                Path cp = new Path();
                cp.addCircle(cx, cy, Ro, Path.Direction.CW);
                int saveTerm = c.save();
                c.clipPath(cp);
                float bw = termBmp.getWidth();
                float bh = termBmp.getHeight();
                float sc = Math.max(2f * Ro / bw, 2f * Ro / bh);
                RectF dst = new RectF(cx - bw * sc / 2f, cy - bh * sc / 2f,
                        cx + bw * sc / 2f, cy + bh * sc / 2f);
                Paint bp = new Paint(Paint.ANTI_ALIAS_FLAG
                        | Paint.FILTER_BITMAP_FLAG);
                c.drawBitmap(termBmp, null, dst, bp);
                c.restoreToCount(saveTerm);
            } else {
                p.setStyle(Paint.Style.FILL);
                p.setColor((pageColor & 0x00FFFFFF) | 0xE6000000);
                c.drawCircle(cx, cy, Ro, p);
            }
            if (city >= 0 && CityKit.drawDisk(getContext(), c, p, cx, cy, Ro,
                    city, pageColor, rightColor,
                    Prefs.wheelInnerPct() / 100f,
                    mapZoom, mapDir, mapAnchor, mapTilt)) {
                // 城景盘底已绘 (含内圈色罩)
            } else if (city < 0 && Prefs.effThemeMode(
                    Math.max(0, Math.min(ticks() - 1, Prefs.curTab()))) == 1
                    && Prefs.effSolidTheme(Math.max(0,
                    Math.min(ticks() - 1, Prefs.curTab()))) == 7
                    && CityKit.drawUserDisk(getContext(), c, p, cx, cy, Ro,
                    Prefs.effSolidImage(Math.max(0,
                            Math.min(ticks() - 1, Prefs.curTab()))),
                    pageColor, rightColor,
                    Prefs.wheelInnerPct() / 100f)) {
                // 自设图片盘底已绘 (含内圈色罩)
            } else {
                p.setStyle(Paint.Style.FILL);
                p.setColor((rightColor & 0x00FFFFFF) | 0x2E000000);
                c.drawCircle(cx, cy, Ro * Prefs.wheelInnerPct() / 100f, p);
            }
            if (diskLayer >= 0) {
                c.restoreToCount(diskLayer);
            }
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(dp(1.4f));
            p.setColor(0x66FFFFFF);
            c.drawCircle(cx, cy, Ro, p);

            // v50: 只有刻线随规范朝向旋转; 盘缠带/方块/管道经 cellPos
            // 绘制, 恒保持规范朝向不再旋转 (与主屏轮盘 v50 同口径) ——
            // 图标与连线静止, 环转只作用于刻线一层
            // (v29: 当前刻正上方, 南在正上方)
            float rotP = canonRot();
            // v29: 南标 (与主屏同式; 预览区外圈系数不同, 位置略收)
            tp.setAntiAlias(true);
            tp.setTextAlign(Paint.Align.CENTER);
            tp.setTypeface(FontKit.current(getContext()));
            tp.setTextSize(Math.max(9f, dp(9.5f)));
            tp.setColor(0xB3FFFFFF);
            tp.setFakeBoldText(false);
            c.drawText(LangKit.t("南"), cx, cy - Ro * 1.13f + dp(3.5f), tp);
            c.save();
            c.rotate(rotP, cx, cy);
            for (int i = 0; i < tk; i++) {
                double a = Math.toRadians(i * (360f / Math.max(1, tk)) - 90);
                p.setStrokeWidth(i == cur ? dp(3f) : dp(1.4f));
                p.setColor(i == cur ? 0xFFFFFFFF : 0x88FFFFFF);
                c.drawLine(cx + (float) Math.cos(a) * Ro
                                * Prefs.wheelTickPct() / 100f,
                        cy + (float) Math.sin(a) * Ro
                                * Prefs.wheelTickPct() / 100f,
                        cx + (float) Math.cos(a) * Ro * 0.99f,
                        cy + (float) Math.sin(a) * Ro * 0.99f, p);
            }
            c.restore();

            // v37: 盘底刻尺标记 (短线/三节刻度/此山中·一方天地·窥见全貌档名)
            // 随 刻尺栏 移除一并删除

            // 「己」字型盘缠带 (v23: 深色粗带随挼动变形, 不再画白线)
            // v29: 九州档 = 关隘->城池 分布路径 (古道虚线 + 中点路标)
            // v30: 盘缠圈数/方块尺寸随九州变化
            float pitch = coilPitch(coilTurns);
            // v34: 方块尺寸随 比例属·图标 缩放 (轮盘同一口径, 默认 1.0)
            float block = Math.min(pitch * Ro * 0.68f, Ro * 0.20f)
                    * coilBlock * iconFactor();
            // v86: 盘缠带/管道路径按反馈彻底移除 —— 预览与主屏同口径,
            // 图标之间不再连线 (v42 管道 → v85 默认盘缠带 → v86 全不画)
            for (int k = 0; k < items.size(); k++) {
                float[] pos = cellPos(cx, cy, Ro, k + 1,
                        k < stretch.length ? stretch[k] : 0f);
                Drawable d = k < icons.size() ? icons.get(k) : null;
                // v78: 记录每项图标的绘制几何 (移除动画定位用)
                if (mItemRects == null || mItemRects.length != items.size()) {
                    mItemRects = new float[items.size()][];
                }
                float sHalf = block * 1.26f;
                try {
                    sHalf *= Math.max(0.4f, Math.min(1.3f,
                            fgScaleFor(items.get(k))));
                } catch (Throwable tSg) {
                    // 保持默认
                }
                mItemRects[k] = new float[]{pos[0], pos[1], sHalf};
                if (city >= 0) {
                    // 九州档: 方块换为 关隘/山地/城池 独特形状
                    // (v34: 图标占比随 比例属·前景)
                    CityKit.drawBlock(c, p, pos[0], pos[1], block,
                            CityKit.roleOf(k), d, 0, true,
                            fgScaleFor(items.get(k)));
                } else {
                    // v34: 非九州底图无白底方块 —— 图标直接落于盘面
                    // (前景占比 = 比例属·前景; v37: 轮盘图标整体再扩大三倍
                    //  0.42 -> 1.26, 按 "屏幕上的图标至少扩大三倍" 反馈)
                    if (d != null) {
                        float s = Math.max(0.4f, Math.min(1.3f,
                                fgScaleFor(items.get(k))));
                        float half = block * 1.26f * s;
                        d.setBounds((int) (pos[0] - half),
                                (int) (pos[1] - half),
                                (int) (pos[0] + half),
                                (int) (pos[1] + half));
                        d.draw(c);
                    }
                }
                // 序号 (从方块 1 开始; 预览保留序号供挼定位)
                tp.setAntiAlias(true);
                tp.setTextAlign(Paint.Align.CENTER);
                tp.setTextSize(block * 0.30f);
                tp.setColor(0xFFFFFFFF);
                float bx = pos[0] - block * 0.30f;
                float by = pos[1] + block * 0.30f;
                p.setStyle(Paint.Style.FILL);
                p.setColor(0xFF3F86D6);
                c.drawCircle(bx, by, block * 0.19f, p);
                c.drawText(String.valueOf(k + 1), bx, by + block * 0.105f, tp);
            }
            // v23: 预览图不再绘制中心 "+" 与顶部页名 (红框区域移除)
        }

        /** 盘缠带上第 idx 格中心 (0 = 中心; 含径向拉伸);
         *  v50: 与主屏轮盘同口径 —— 方块不再随规范朝向旋转 (只有刻线随
         *  环转), 且径向钳制在圈内 (图标半宽 + 管道半宽 + 2dp 让出),
         *  伸展/图标档位再大也不溢出圈外 */
        private float[] cellPos(float cx, float cy, float R, int idx, float st) {
            float[] pt = cells[Math.max(0, Math.min(cells.length - 1, idx))];
            double d = Math.hypot(pt[0], pt[1]);
            float nx = d > 1e-4f ? (float) (pt[0] / d) : 0f;
            float ny = d > 1e-4f ? (float) (pt[1] / d) : 0f;
            float x = pt[0] + nx * st;
            float y = pt[1] + ny * st;
            // v50: 圈内钳制 (与主屏同一让位式)
            if (idx >= 1 && d > 1e-4f) {
                float margin = Math.max(iconHalfFor(idx - 1),
                        R * 0.085f * 0.5f) + dp(2);
                float nd = (float) Math.hypot(x, y);
                float maxD = (R - margin) / R;
                if (maxD < 0.10f) {
                    maxD = 0.10f;
                }
                if (nd > maxD) {
                    x = x / nd * maxD;
                    y = y / nd * maxD;
                }
            }
            return new float[]{cx + x * R, cy + y * R};
        }

        /** v50: 预览盘第 itemIdx 项的图标半宽 (与主屏 iconHalfFor 同式) */
        private float iconHalfFor(int itemIdx) {
            float s = 1f;
            try {
                if (itemIdx >= 0 && itemIdx < items.size()) {
                    s = Math.max(0.4f, Math.min(1.3f,
                            fgScaleFor(items.get(itemIdx))));
                }
            } catch (Throwable t) {
                s = 1f;
            }
            float pitch = coilPitch(coilTurns);
            float block = Math.min(pitch * R0() * 0.68f, R0() * 0.20f)
                    * coilBlock * iconFactor();
            return block * 1.26f * s;
        }

        /** 预览外圈半径 (iconHalfFor 取当前布局盘径用) */
        private float R0() {
            try {
                return outerR(radius());
            } catch (Throwable t) {
                return 1f;
            }
        }

        /**
         * 挼一下: 拖拽方块沿半径拉伸/压缩 (连线随之变形); v24 — 盘外边缘
         * 与空白盘面不再拦截触摸, 面板可照常上下滚动; 伸展落盘供主屏轮盘同步。
         */
        @Override
        public boolean onTouchEvent(MotionEvent ev) {
            float cx = getWidth() / 2f;
            float cy = centerY();
            // v27: 挼动命中与绘制同半径 (外圈缩放后触点同步)
            float Ro = outerR(radius());
            float pitch = coilPitch(coilTurns);
            float block = Math.min(pitch * Ro * 0.68f, Ro * 0.20f)
                    * coilBlock;
            double dist = Math.hypot(ev.getX() - cx, ev.getY() - cy);
            switch (ev.getActionMasked()) {
                case MotionEvent.ACTION_DOWN: {
                    if (dist > Ro * 1.02f) {
                        // 盘外 (边缘环/刻名/四角): 不拦截, 交回父容器滚动面板
                        return false;
                    }
                    dragIdx = -1;
                    float best = Math.max(block * 0.8f, dp(18));
                    for (int k = 0; k < items.size(); k++) {
                        float[] pos = cellPos(cx, cy, Ro, k + 1,
                                k < stretch.length ? stretch[k] : 0f);
                        float dd = (float) Math.hypot(ev.getX() - pos[0],
                                ev.getY() - pos[1]);
                        if (dd < best) {
                            best = dd;
                            dragIdx = k;
                            dragRad0 = (float) Math.hypot(ev.getX() - cx,
                                    ev.getY() - cy);
                            dragStretch0 = k < stretch.length ? stretch[k] : 0f;
                        }
                    }
                    if (dragIdx < 0) {
                        // 空白盘面: 同样交回滚动 (只有按中方块才进入挼动)
                        return false;
                    }
                    try {
                        getParent().requestDisallowInterceptTouchEvent(true);
                    } catch (Throwable t) {
                        // 不崩
                    }
                    return true;
                }
                case MotionEvent.ACTION_MOVE: {
                    if (dragIdx >= 0 && dragIdx < stretch.length) {
                        float rad = (float) Math.hypot(ev.getX() - cx,
                                ev.getY() - cy);
                        float ns = dragStretch0
                                + (rad - dragRad0) / Math.max(1f, Ro);
                        ns = Math.max(-0.20f, Math.min(0.28f, ns));
                        stretch[dragIdx] = ns;
                        invalidate();
                    }
                    return true;
                }
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    if (dragIdx >= 0) {
                        Prefs.wheelStretch(stretch);
                        // v62: 挼动落盘即时同步主屏 (预览修改即主屏生效)
                        if (listener != null) {
                            listener.onStretchSaved();
                        }
                    }
                    dragIdx = -1;
                    return true;
                default:
                    return true;
            }
        }
    }

    /** 引擎模式卡片 (面板/轮盘; 图示复刻: 左日历面板, 右 S 形方块) */
    public static final class ModeCard extends View {
        private final int mode;
        private boolean selected;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rf = new RectF();

        public ModeCard(Context c, int mode) {
            super(c);
            this.mode = mode;
        }

        public void setSelected(boolean s) {
            if (selected != s) {
                selected = s;
                invalidate();
            }
        }

        private float dp(float v) {
            return v * getResources().getDisplayMetrics().density;
        }

        @Override
        protected void onDraw(Canvas c) {
            float w = getWidth();
            float h = getHeight();
            rf.set(dp(2), dp(2), w - dp(2), h - dp(2));
            p.setStyle(Paint.Style.FILL);
            p.setColor(selected ? 0x1A3F86D6 : 0x0A000000);
            c.drawRoundRect(rf, dp(12), dp(12), p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(selected ? dp(2.2f) : dp(1));
            p.setColor(selected ? 0xFF3F86D6 : 0x33808080);
            c.drawRoundRect(rf, dp(12), dp(12), p);
            p.setStyle(Paint.Style.FILL);
            p.setColor(0xFF3F86D6);
            float pad = dp(14);
            if (mode == 0) {
                // 面板: 顶部条 + 三个圆 + 4x2 网格
                float top = dp(18);
                rf.set(pad, top, w - pad, top + dp(16));
                c.drawRoundRect(rf, dp(7), dp(7), p);
                p.setColor(0xFFFFFFFF);
                for (int i = 0; i < 3; i++) {
                    float cx = pad + (w - pad * 2) * (i + 0.5f) / 3f;
                    c.drawCircle(cx, top + dp(8), dp(3.2f), p);
                }
                p.setColor(0xFF3F86D6);
                rf.set(pad, top + dp(22), w - pad, h - pad);
                c.drawRoundRect(rf, dp(8), dp(8), p);
                p.setColor(0x66FFFFFF);
                p.setStrokeWidth(dp(1.4f));
                float gw = rf.width();
                float gh = rf.height();
                for (int i = 1; i < 4; i++) {
                    float x = rf.left + gw * i / 4f;
                    c.drawLine(x, rf.top, x, rf.bottom, p);
                }
                c.drawLine(rf.left, rf.top + gh / 2f, rf.right, rf.top + gh / 2f, p);
            } else {
                // 轮盘 (v20 己字型盘缠复刻): 连续带中心起 -> 外缠, 方块沿带粘连
                float[][] pts = cellsOnCoil(9, 2.2f);
                float span = 0.92f;                     // 带最外归一化半径
                float scale = Math.min(w - pad * 2, h - pad * 2)
                        / (span * 2f);
                float bs = coilPitch(2.2f) * scale * 0.68f;
                float ox = w / 2f;
                float oy = h / 2f;
                // 盘旋粘连带 (圆帽描线, 两端圆弧)
                Path rp = new Path();
                boolean first = true;
                float[][] dens = coilPath(240, 2.2f);
                for (float[] pt : dens) {
                    float x = ox + pt[0] * scale;
                    float y = oy + pt[1] * scale;
                    if (first) {
                        rp.moveTo(x, y);
                        first = false;
                    } else {
                        rp.lineTo(x, y);
                    }
                }
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeCap(Paint.Cap.ROUND);
                p.setStrokeJoin(Paint.Join.ROUND);
                p.setStrokeWidth(bs * 0.30f);
                p.setColor(0x400F55B0);
                c.drawPath(rp, p);
                p.setStrokeCap(Paint.Cap.BUTT);
                p.setStyle(Paint.Style.FILL);
                p.setColor(0xFF3F86D6);
                for (float[] pt : pts) {
                    float x = ox + pt[0] * scale;
                    float y = oy + pt[1] * scale;
                    rf.set(x - bs / 2f, y - bs / 2f, x + bs / 2f, y + bs / 2f);
                    c.drawRoundRect(rf, bs * 0.18f, bs * 0.18f, p);
                }
            }
        }
    }

    /**
     * 主页面板轮盘视图 (v23): 与设定面板预览对齐 —— 只显示当前刻的
     * 「己」字型盘缠视图 (当前页应用沿带从 1 编号); 圆周保留全部刻
     * (标签 = 刻N, 沿半径方向 / 与外圈垂直, 不再横排), 顶部页名移除;
     * 中心 "+" 点 = 添加, 长按 = 开设定面板; 拖动盘面 = 旋转 (松手按刻
     * 吸附换页), 点刻线 = 换页 (v83: 刻名不再响应点击切换);
     * 方块: 点 = 全屏, 长按 = 小窗 (v83: 前景先浮动再开窗), 编辑态
     * 点 = 选项窗口 / 长按 = 拖动排序 (页内 / 跨刻);
     * v83: 四季交替季气改跨刻触发 —— 扫掠路径上任一四立刻被经过或
     * 落定即浮 (大寒拖到雨水同样浮春气);
     * v84: 季气只有逆时针 (节气序前进) 的净转动跨过四立刻才浮,
     * 顺时针反扫不浮; 盘一转动气即散; 四季气流统一淡雾色减淡。
     */
    public static final class WheelPanel extends View {
        public interface Listener {
            void onPageChanged(int page);

            void onAddRequested();

            void onOpenSettings();

            void onLaunch(AppRepo.Item it, boolean freeform);

            void onItemMenu(AppRepo.Item it, int page);
        }

        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint tp = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rf = new RectF();
        private final Path path = new Path();
        private final android.os.Handler h = new android.os.Handler();
        private Listener listener;
        private int pageColor = 0xFF5698C3;
        private int rightColor = 0xFF7B4FA0;
        private boolean editMode;
        /** v45: 盘底不透明度 (明度属只淡盘底, 图标/管道不随淡) */
        private float bgAlpha = 1f;
        /** v45: 设定面板开启时轮盘沉底 (盘底贴屏幕下缘) */
        private boolean sinkBottom;
        /** v72: 横屏侧贴模式下的固定可用半径 (0 = 按视图尺寸自适应);
         *  轮盘贴右窄列时仍保持与全屏横屏同尺寸, 不因列宽变小而缩盘 */
        private float sideRadius = -1f;

        public void setSideRadius(float r) {
            if (sideRadius != r) {
                sideRadius = r;
                invalidate();
            }
        }
        private List<AppRepo.Item> items = new ArrayList<AppRepo.Item>();
        private List<Drawable> icons = new ArrayList<Drawable>();
        /** 当前刻沿「己」带的方块心 (0 = 中心 +, 1..n = 方块) */
        private float[][] curCells = cellsOnCoil(2, 2.2f);
        /** v78: 每项图标绘制几何 [x, y, half] (视图坐标; 移除动画定位用) */
        private float[][] mItemRects;

        /** v78: 第 idx 项 (0 起) 图标的屏幕中心与半宽 —— 轮盘引擎
         *  移除应用动画定位用; 未绘制/越界返回 null */
        public float[] itemIconRect(int idx) {
            try {
                if (mItemRects == null || idx < 0 || idx >= mItemRects.length
                        || mItemRects[idx] == null) {
                    return null;
                }
                int[] loc = new int[2];
                getLocationOnScreen(loc);
                float[] r = mItemRects[idx];
                return new float[]{loc[0] + r[0], loc[1] + r[1], r[2]};
            } catch (Throwable t) {
                return null;
            }
        }
        /** 挼伸展 (归一化半径; 与设定面板预览共享, v24) */
        private float[] stretchN = new float[0];
        /** v85: 盘缠带路点缓冲 (提升为字段, onDraw 不再每帧分配) */
        private float[] routePts;
        /** 拖动旋转累计角 (度; 松手吸附到规范朝向 —— 当前刻恰在正下方) */
        private float rot;
        /** 规范朝向动画 (松手后转到 "当前刻正下方") */
        private ValueAnimator rotAnim;
        private boolean rotating;
        /** v73: 触感基准刻 (拖转过刻/吸附落位时与它比对, 变化即轻震) */
        private int tickHaptic = Integer.MIN_VALUE;

        /** v71: 盘旋转中 (拖转或吸附动画) —— 盘上方块/图标暂隐,
         * 停转 (吸附到位) 后整批复现; 拖转打断动画时 rotAnim 取消,
         * isRunning() 同步为 false, 不留空窗 */
        private boolean spinning() {
            return rotating || (rotAnim != null && rotAnim.isRunning());
        }
        // ---------- v62: 盘色过渡渐变 (转动时盘色向下一刻颜色无限接近) ----------
        /** 最近一次入画的刻 (页); 切刻时以它为起点启动盘色过渡动画 */
        private int shownTab = -1;
        /** 盘色过渡: 起点/终点刻与进度 (0..1); rotAnim/拖动期间按转角插值 */
        private int colFromTick = -1;
        private int colToTick = -1;
        /** 过渡起点色 (拖转 = 松手插值色; 点刻/外部切页 = 旧刻页色) */
        private int colFromColor = 0xFF5698C3;
        private float colFrac = 0f;
        private ValueAnimator colAnim;
        /** 拖动松手瞬间按转角插出的盘色 (作为过渡起点, 颜色不跳变) */
        private float pendingFrom = Float.NaN;
        private float lastAng;
        private boolean moved;
        private boolean longFired;
        private boolean centerHit;
        private int downIdx = -1;
        private float downX;
        private float downY;
        /** 编辑态拖动排序 */
        private boolean dragging;
        private int dragIdx = -1;
        private float dragX;
        private float dragY;

        // ---------- v82: 四立季气·气流化 (轮盘停稳后浮现季节意境) ----------
        // v82 反馈整改: 四季交替不再用 星点/花瓣/叶片/寒晶 的星星点点,
        // 统一改为 连续气流表现 —— 四季只以气流的强弱、急缓区分:
        //   立春 生发之气: 柔缓细流自盘下方缓升 (春意盎然);
        //   立夏 长养之气: 蒸气自盘底地面冒起, 湿润较急 (地上冒蒸气);
        //   立秋 肃杀之气: 最急最烈, 长气流自盘上缘斜切而下 (秋风扫落);
        //   立冬 闭藏之气: 最缓最沉, 宽而淡的寒气自上缓沉横漂 (凛冽潜藏);
        // 绘制 = 拖尾流线 (头亮尾隐, 沿程透明度渐变), 全程无粒子圆点。
        // v84 反馈整改: 触发只有逆时针 (节气序前进) 的净转动跨过四立
        // 才浮, 顺时针反扫不浮 (修「停在小雪浮立春气流」); 盘一转动气
        // 即散 (上一手的余播不再漂到非交替刻); 四季颜色统一为一种淡
        // 雾色, 与节气底图的对比强度大幅减弱 (若有若无) —— 强弱/急缓
        // 仍以 流数/速度/宽度/拖尾 区分。
        /** v95: 气流统一淡白色 (按反馈 "节气交替动画统一用淡白色";
         *  v84 的淡雾色 E9F1EC 撤除) —— 四季气流同色, 只以强弱/急缓区分 */
        private static final int MOOD_MIST = 0xFFFAFAF7;
        /** v84: 气流整体淡度 (绘制透明度统一乘减, 对比柔) */
        private static final float MOOD_FAINT = 0.30f;
        /** 最近一次落位刻 (同刻吸附不重播; 换刻回落到四立再浮) */
        private int moodLastTick = 0;
        /** v83: 本次手势起转角 (ACTION_DOWN 记录; 季气跨刻扫掠判定起点) */
        private float moodRot0;
        /** 活动中的季气气流动画 (null = 无) */
        private MoodFx mood;
        private final Paint moodP = new Paint(Paint.ANTI_ALIAS_FLAG);

        // ---------- v83: 方块长按小窗 前景浮动 (与主屏面板长按同语) ----------
        /** v83: 浮动中的方块项序 (-1 = 无) 与起始时刻 */
        private int wobIdx = -1;
        private long wobT0;

        public WheelPanel(Context c) {
            super(c);
            setFocusable(true);
            // v63: 节气底图异步解码完成后本视图自动重绘 (主线程零解码)
            TermArt.register(this);
            // v81: 季气防重播基准 = 开局当前刻 (首次吸附不误播)
            try {
                moodLastTick = Prefs.curTab();
            } catch (Throwable tM) {
                moodLastTick = 0;
            }
            refreshPage();
        }

        private final Runnable longFire = new Runnable() {
            @Override
            public void run() {
                if (moved) {
                    return;
                }
                longFired = true;
                performHapticFeedback(
                        android.view.HapticFeedbackConstants.LONG_PRESS);
                if (centerHit) {
                    if (listener != null) {
                        listener.onOpenSettings();
                    }
                } else if (downIdx >= 0) {
                    if (editMode) {
                        startDrag();
                    } else {
                        // v83: 长按小窗与主屏面板同语 —— 方块前景先浮动
                        // (绕图标心左右轻摆 260ms), 摆动中再开小窗
                        final AppRepo.Item it = itemAt(downIdx);
                        if (it != null) {
                            startWobble(downIdx);
                            h.postDelayed(new Runnable() {
                                @Override
                                public void run() {
                                    if (listener != null) {
                                        listener.onLaunch(it, true);
                                    }
                                }
                            }, 200);
                        }
                    }
                }
            }
        };

        public void setListener(Listener l) {
            listener = l;
        }

        public void setEditMode(boolean e) {
            editMode = e;
            invalidate();
        }

        public void setThemeColors(int page, int right) {
            pageColor = page | 0xFF000000;
            rightColor = right | 0xFF000000;
            invalidate();
        }

        public void refreshPage() {
            try {
                pageColor = Prefs.pageColor(getContext(), Prefs.curTab());
            } catch (Throwable t) {
                pageColor = 0xFF5698C3;
            }
            items = new ArrayList<AppRepo.Item>();
            icons = new ArrayList<Drawable>();
            try {
                items = AppRepo.pageItems(getContext(), Prefs.curTab(),
                        Prefs.matrixRows(), Prefs.matrixCols());
            } catch (Throwable t) {
                items = new ArrayList<AppRepo.Item>();
            }
            for (AppRepo.Item it : items) {
                Drawable d = null;
                try {
                    d = AppRepo.iconFor(getContext(), it, Prefs.iconStyle());
                } catch (Throwable t) {
                    d = null;
                }
                icons.add(d);
            }
            // v30: 盘缠圈数随九州变化 (切州后方块/线段布局随之改变)
            // v32: 圈数随九州只在 纯色 生效
            curCells = cellsOnCoil(items.size() + 1,
                    CityKit.coilTurns(solidCity()));
            // v24: 挼伸展与设定面板预览共享 (预览挼过, 主屏轮盘即生效);
            // v25: 朝向归范 —— 重排/切页后盘面静止朝向恒 = 当前刻正下方
            // (与预览图一致; 拖动/点刻松手时 animateRot 亦落同值)
            rot = canonRot();
            // v62: 挼伸展按比例重采样到本刻方块数 (原来只抄前缀 ——
            // 刻间应用数不同时, 外圈方块的伸展量错位到内圈, 视觉上
            // "其他刻不跟挼好的排版一致"); 现按位置比例线性插值,
            // 每刻都跟随同一径向伸展曲线 (与挼过的刻一致)
            stretchN = resampleStretch(Prefs.wheelStretch());
            // v62: 盘色过渡 —— 切刻 (拖转松手/点刻/外部切页) 时启动
            // 起点色→目标色 减速动画 (起点 = 拖动松手瞬间的插值色,
            // 颜色不跳变); 同刻重建 (增删应用/重排) 不触发
            int curNow = Math.max(0, Math.min(ticks() - 1,
                    Prefs.curTab()));
            if (shownTab >= 0 && curNow != shownTab) {
                startColorTransition(shownTab, curNow);
            }
            shownTab = curNow;
            invalidate();
        }

        /** 规范朝向 (v29): 南在正上方 —— 当前刻恰在正上方 (12 点方向),
         *  以正上方定当前所在刻 (与预览图同一个式; 旧版在正下方, 按反馈调转) */
        private float canonRot() {
            int tk = ticks();
            int cur = Math.max(0, Math.min(tk - 1, Prefs.curTab()));
            float step = 360f / Math.max(1, tk);
            return ((-cur * step) % 360f + 360f) % 360f;
        }

        // ---------- v62: 盘色过渡渐变 + 挼伸展重采样 ----------

        /** 任意刻的页色 (钳制; 异常回落默认蓝) */
        private int pageColorOf(int n) {
            try {
                return (Prefs.pageColor(getContext(), n) & 0x00FFFFFF)
                        | 0xFF000000;
            } catch (Throwable t) {
                return 0xFF5698C3;
            }
        }

        /** 任意刻的节气盘底图 (非节气刻 = null; TermArt 6 张真 LRU,
         *  v63 异步解码: 未命中返回 null (纯色垫层) + 解码完自动重绘,
         *  主线程零解码 —— 拖转/过渡逐帧取图不再被 720x720 webp 解码
         *  淹没) */
        private Bitmap termBitmapOf(int n) {
            try {
                int pg = Math.max(0, Math.min(ticks() - 1, n));
                if (Prefs.effThemeMode(pg) == 1
                        && Prefs.effSolidTheme(pg) == 17) {
                    return TermArt.bitmap(getContext(),
                            Prefs.effTermIdx(pg));
                }
            } catch (Throwable t) {
                // 回落 null
            }
            return null;
        }

        /** 颜色线性插值 (含 alpha 通道) */
        private static int lerpColor(int a, int b, float t) {
            if (t < 0f) {
                t = 0f;
            } else if (t > 1f) {
                t = 1f;
            }
            int aa = (a >>> 24) & 0xFF;
            int ba = (b >>> 24) & 0xFF;
            int ar = (a >> 16) & 0xFF;
            int br = (b >> 16) & 0xFF;
            int ag = (a >> 8) & 0xFF;
            int bg = (b >> 8) & 0xFF;
            int ab = a & 0xFF;
            int bb = b & 0xFF;
            int oa = Math.round(aa + (ba - aa) * t);
            int or2 = Math.round(ar + (br - ar) * t);
            int og = Math.round(ag + (bg - ag) * t);
            int ob = Math.round(ab + (bb - ab) * t);
            return (oa << 24) | (or2 << 16) | (og << 8) | ob;
        }

        /** 拖转松手瞬间按转角插出的盘色 (作为过渡动画起点, 颜色不跳变) */
        private float rotLerpDiskColor() {
            int tk = ticks();
            float step = 360f / Math.max(1, tk);
            float u = -rot / step;
            u = ((u % tk) + tk) % tk;
            int n0 = ((int) Math.floor(u)) % tk;
            int n1 = (n0 + 1) % tk;
            float f = u - (float) Math.floor(u);
            return lerpColor(pageColorOf(n0), pageColorOf(n1), f);
        }

        /** 切刻盘色过渡: 起点色 (拖转 = 松手插值色; 点刻/外部切页 = 旧刻
         *  页色) → 目标色, 减速曲线 420ms —— "向下一刻颜色无限接近" */
        private void startColorTransition(int oldT, int newT) {
            colFromTick = oldT;
            colToTick = newT;
            // 起点色: 拖转松手 = 松手瞬间插值色 (pendingFrom); 点刻/外部
            // 切页 = 旧刻页色 —— 颜色从当前画面连续收敛, 不跳变
            colFromColor = Float.isNaN(pendingFrom)
                    ? pageColorOf(oldT) : (int) pendingFrom;
            pendingFrom = Float.NaN;
            if (colAnim != null) {
                colAnim.cancel();
                colAnim = null;
            }
            colFrac = 0f;
            colAnim = ValueAnimator.ofFloat(0f, 1f);
            colAnim.setDuration(420);
            colAnim.setInterpolator(new android.view.animation.
                    DecelerateInterpolator(1.8f));
            colAnim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
                @Override
                public void onAnimationUpdate(ValueAnimator a) {
                    colFrac = (Float) a.getAnimatedValue();
                    invalidate();
                }
            });
            colAnim.addListener(new android.animation.AnimatorListenerAdapter() {
                @Override
                public void onAnimationEnd(android.animation.Animator a) {
                    colFrac = 1f;
                    colAnim = null;
                    invalidate();
                }
            });
            colAnim.start();
        }

        /**
         * 挼伸展重采样 (v62): 全局伸展曲线按 本刻方块数 等比采样 ——
         * 与挼过的刻同一径向轮廓 (端点保持, 中间线性插值), 刻间应用
         * 数不同时其他刻仍跟挼好的排版一致; 空曲线/同长 = 原样。
         */
        private float[] resampleStretch(float[] saved) {
            int n = items.size();
            if (saved == null || saved.length == 0 || n <= 0) {
                return new float[Math.max(0, n)];
            }
            if (saved.length == n) {
                return saved;
            }
            float[] ns = new float[n];
            for (int i = 0; i < n; i++) {
                float t = n == 1 ? 0f : (float) i / (n - 1);
                float x = t * (saved.length - 1);
                int i0 = (int) x;
                if (i0 > saved.length - 1) {
                    i0 = saved.length - 1;
                }
                int i1 = Math.min(saved.length - 1, i0 + 1);
                float f = x - i0;
                ns[i] = saved[i0] * (1f - f) + saved[i1] * f;
            }
            return ns;
        }

        /** 旋转动画到目标角 (最短路径; v25 静止画面恒与预览图一致) */
        private void animateRot(float to) {
            if (rotAnim != null) {
                rotAnim.cancel();
                rotAnim = null;
            }
            float from = rot;
            float delta = ((to - from) % 360f + 360f) % 360f;
            if (delta > 180f) {
                delta -= 360f;
            }
            final float target = from + delta;
            rotAnim = ValueAnimator.ofFloat(from, target);
            rotAnim.setDuration(240);
            rotAnim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
                @Override
                public void onAnimationUpdate(ValueAnimator a) {
                    rot = (Float) a.getAnimatedValue();
                    invalidate();
                }
            });
            // v73: 吸附落位触感 —— 动画自然结束 (非拖转打断) 时轻震一档,
            // 点刻/松手吸附转到对应刻度都有落位反馈; 拖转打断 (跟手优先)
            // 不震, 同步触感基准避免复转首个过刻误震
            final boolean[] snapCancel = {false};
            rotAnim.addListener(new android.animation.AnimatorListenerAdapter() {
                @Override
                public void onAnimationCancel(
                        android.animation.Animator a) {
                    snapCancel[0] = true;
                }

                @Override
                public void onAnimationEnd(android.animation.Animator a) {
                    tickHaptic = Math.round((-rot)
                            / (360f / Math.max(1, ticks())));
                    if (!snapCancel[0]) {
                        performHapticFeedback(
                                android.view.HapticFeedbackConstants
                                        .CLOCK_TICK);
                        // v83: 停稳浮现季气气流 —— 触发改按扫掠路径判定:
                        // 自起刻 (ACTION_DOWN 转角) 到落定转角的路径上,
                        // 任一四立交替刻被经过或落定即浮对应季气 (大寒拖
                        // 到雨水跨过立春同样浮春气); 同刻吸附落定仍不重播;
                        // v84: 只有逆时针 (节气序前进) 的净转动触发,
                        // 顺时针反扫不浮; 盘转即散 (拖动/点刻时已清)
                        try {
                            int tkNow = Math.max(0, Math.min(ticks() - 1,
                                    Prefs.curTab()));
                            if (tkNow != moodLastTick) {
                                int season = moodSeasonCrossed();
                                moodLastTick = tkNow;
                                if (season >= 0) {
                                    startMood(season);
                                }
                            }
                        } catch (Throwable tMood) {
                            // 不影响吸附落位
                        }
                    }
                }
            });
            rotAnim.start();
        }

        private AppRepo.Item itemAt(int idx) {
            return idx >= 0 && idx < items.size() ? items.get(idx) : null;
        }

        private float dp(float v) {
            return v * getResources().getDisplayMetrics().density;
        }

        private int ticks() {
            return Math.max(1, Math.min(9, Prefs.pageCount()));
        }

        private float radius() {
            if (sideRadius > 0f) {
                return sideRadius;
            }
            // v92: topSink > 0 = 盘区下界 (横屏设定面板顶缘) —— 半径按
            // 盘区 (0..topSink) 高度量定, 盘完整落在设定面板上方
            int lim = topSink > 0 ? topSink : getHeight();
            return Math.min(getWidth(), lim - dp(34)) * 0.42f;
        }

        /** 外圈显示区域 (v26): 外圈半径 = 可用半径 x 外圈% (与预览同式) */
        private float outerR(float R) {
            return R * Prefs.wheelOuterPct() / 100f;
        }

        private float centerY() {
            float Ro = outerR(radius());
            if (sinkBottom) {
                // 竖屏: 盘底贴屏幕下缘 (设定面板在上, v88 同语)
                return getHeight() - Ro - dp(8);
            }
            if (topSink > 0) {
                // v92: 横屏 = 设定面板贴屏幕底部, 轮盘不沉底 —— 盘在
                // 面板上方区域 (顶 = topSink) 内居中
                return topSink / 2f + dp(8);
            }
            return getHeight() / 2f + dp(8);
        }

        /** v92: 轮盘区下界 (横屏设定面板顶缘, 宿主坐标; 0 = 无) ——
         *  盘在设定面板上方区域内排布 (不沉底) */
        private int topSink;

        public void setTopLimit(int top) {
            if (top != topSink) {
                topSink = top;
                requestLayout();
                invalidate();
            }
        }

        /** v91: 盘心横向偏移 —— 横屏+设定面板开 = 盘贴屏幕侧缘
         *  (1 = 贴右缘, 2 = 贴左缘, 0 = 居中) */
        private int edgeSink;

        public void setEdgeSink(int mode) {
            if (mode != edgeSink) {
                edgeSink = mode;
                invalidate();
            }
        }

        private float centerX() {
            float Ro = outerR(radius());
            if (edgeSink == 1) {
                return getWidth() - Ro - dp(8);
            }
            if (edgeSink == 2) {
                return Ro + dp(8);
            }
            return getWidth() / 2f;
        }
        /** v45: 盘底不透明度 (仅背景, 图标/刻线/管道保持满不透明) */
        public void setBgAlpha(float a) {
            float v = a < 0f ? 0f : (a > 1f ? 1f : a);
            if (v != bgAlpha) {
                bgAlpha = v;
                invalidate();
            }
        }

        /** v45: 轮盘沉底 (设定面板开启时盘底贴屏幕下缘) */
        public void setSinkBottom(boolean s) {
            if (s != sinkBottom) {
                sinkBottom = s;
                invalidate();
            }
        }

        /**
         * 比例属·图标 (v41 与面板引擎同口径): 轮盘图标直径 = 面板图标
         * dp(34..72) x 滑杆档位 (默认 60 档 = 53.2dp, 两引擎同尺寸);
         * 轮盘图标直径 = 2.52 x 方块 x 前景占比, 故 方块 = 面板图标 / 2.52,
         * 再以盘缠几何间距 (coilPitch x Ro x 0.68 / Ro x 0.20, 九州系数)
         * 为上限 —— 方块不压带、不互相重叠; 几何放得下时取 面板 x 0.84
         * (v51 按反馈整体再调小些, 主屏与设定面板预览同口径; v48 曾取
         * 1.0 与面板同口径), 放不下时取几何上限 (小屏预览区)。v43:
         * 滑杆 60 档以上再加长 —— 拉到最右 = dp(72), 60 档及以下保持
         * 原口径。
         */
        private float iconFactor() {
            try {
                int city = solidCity();
                float R = outerR(radius());
                float base = Math.min(coilPitch(CityKit.coilTurns(city)) * R * 0.68f,
                        R * 0.20f) * CityKit.blockScale(city);
                if (base <= 1f) {
                    return 1f;
                }
                float r = Prefs.ratioIcon();
                float dpv = r <= 60f
                        ? 36f + (56f - 36f) * (r / 60f)
                        : 56f + (76f - 56f) * ((r - 60f) / 40f);
                float iconPx = dp(dpv);
                return Math.min(1f, (iconPx * 0.84f / 2.52f) / base);
            } catch (Throwable t) {
                return 1f;
            }
        }

        /** 比例属·前景 (v34): 图标在方块内的占比缩放;
         *  v43: 全档调节 0.30..1.30 (v40 的 ≤1.0 钳制移除) —— 基础应用
         *  图标同样随滑杆放大; drawBlock 侧另有 0.4..1.3 同口径钳制 */
        private float fgScaleSafe() {
            try {
                return Prefs.fgScale();
            } catch (Throwable t) {
                return 1f;
            }
        }

        /** 盘缠带第 idx 格中心 (0 = 中心; 含拉伸展);
         *  v50: 图标/管道不再随旋转角 rot 转动 —— 只有刻线/刻名随环转,
         *  盘缠带与方块恒保持规范朝向; 且径向钳制在圈内: 方块心距不超过
         *  圈半径 - max(图标半宽, 管道半宽) - 2dp, 任何伸展/任何 比例·图标
         *  档位下图标与管道都不溢出圈外 (v26: 沿带半径用外圈半径 Ro) */
        private float[] cellPos(int idx) {
            float cx = centerX();
            float cy = centerY();
            float R = outerR(radius());
            float[] pt = curCells[Math.max(0, Math.min(curCells.length - 1, idx))];
            double d = Math.hypot(pt[0], pt[1]);
            float nx = d > 1e-4f ? (float) (pt[0] / d) : 0f;
            float ny = d > 1e-4f ? (float) (pt[1] / d) : 0f;
            float st = idx >= 1 && idx - 1 < stretchN.length
                    ? stretchN[idx - 1] : 0f;
            float x = pt[0] + nx * st;
            float y = pt[1] + ny * st;
            // v50: 圈内钳制 (碰不到圈缘: 图标/管道各自的半宽都让出)
            if (idx >= 1 && d > 1e-4f) {
                float margin = Math.max(iconHalfFor(idx - 1),
                        R * 0.085f * 0.5f) + dp(2);
                float nd = (float) Math.hypot(x, y);
                float maxD = (R - margin) / R;
                if (maxD < 0.10f) {
                    maxD = 0.10f;
                }
                if (nd > maxD) {
                    x = x / nd * maxD;
                    y = y / nd * maxD;
                }
            }
            return new float[]{cx + x * R, cy + y * R};
        }

        /** v50: 盘上第 itemIdx 项的图标半宽 (与 drawSquare 同口径:
         *  方块 x 1.26 x 前景占比, 占比 0.4..1.3 钳制) —— 圈内钳制用 */
        private float iconHalfFor(int itemIdx) {
            float s = 1f;
            try {
                if (itemIdx >= 0 && itemIdx < items.size()) {
                    s = Math.max(0.4f, Math.min(1.3f,
                            fgScaleFor(items.get(itemIdx))));
                }
            } catch (Throwable t) {
                s = 1f;
            }
            return blockSize() * 1.26f * s;
        }

        /** v32: 九州/自设盘底只在 纯色 生效 (渐变 = 页色圆盘, 不再残留九州)
         *  v34: 七曜残留档 (0..6) 兑底默认 冀州 —— 轮盘纯色恒有九州底图
         *  v63: 九州选项 (chip + 九州划块) 已从设定面板移除; 旧档遗留的
         *  底图值 (8..16/0..6) 仍按此回落渲染, 点 节气/自设 即可切离 */
        private int solidCity() {
            try {
                int pg = Math.max(0, Math.min(ticks() - 1, Prefs.curTab()));
                if (Prefs.effThemeMode(pg) != 1) {
                    return -1;
                }
                int st = Prefs.effSolidTheme(pg);
                int city = CityKit.cityOf(st);
                if (city >= 0) {
                    return city;
                }
                if (st == 7) {
                    return -1;                     // 自设图片盘底
                }
                if (st == 17) {
                    return -1;                     // v55: 节气盘底 (非九州)
                }
                return 0;                          // 其余档 (七曜残留) 默认 冀州
            } catch (Throwable t) {
                return -1;
            }
        }

        private float blockSize() {
            // v30: 方块尺寸随九州变化; v32 只在 纯色 生效
            // v34: 方块尺寸随 比例属·图标 缩放 (默认 1.0)
            int city = solidCity();
            float R = outerR(radius());
            return Math.min(coilPitch(CityKit.coilTurns(city)) * R
                    * 0.68f, R * 0.20f) * CityKit.blockScale(city)
                    * iconFactor();
        }

        @Override
        protected void onDraw(Canvas c) {
            float cx = centerX();
            float cy = centerY();
            float R = radius();
            // v26 内外圈/分页显示区域: 外圈 = 盘底/整盘缩放, 内圈 = 右区色
            // 圆半径 (占外圈%), 分页 = 刻线内端半径 (占外圈%) —— 三滑杆
            // 独立可调, 设定面板预览与主屏轮盘同式
            float Ro = outerR(R);
            int tk = ticks();
            int cur = Math.max(0, Math.min(tk - 1, Prefs.curTab()));

            // 盘底: 页色铺圆内, 右区色内环 (主题属 + 内圈滑杆生效); 圈外透明
            // v29: 九州档盘底 = 裁圆地形图 + 压暗垫层 (与预览同式)
            // v31: 自设档 + 已导入图片 = 裁圆用户图片盘底 (与主屏同式)
            // v32: 九州/自设盘底只在 纯色 生效 (渐变盘底 = 页色圆盘)
            int city = solidCity();
            // v37: 取景恒为中性默认 (中/盘心 + 1x + 0 度平视, Prefs 内固定)
            float mapZoom;
            try {
                mapZoom = Prefs.mapZoomFactor();
            } catch (Throwable tZ) {
                mapZoom = 1f;
            }
            int mapRegion = Prefs.mapRegion();
            float mapDir = Prefs.mapRegionDirDeg(mapRegion);
            float mapAnchor = Prefs.mapRegionAnchor(mapRegion);
            float mapTilt;
            try {
                mapTilt = Prefs.mapTiltDeg();
            } catch (Throwable tT) {
                mapTilt = 0f;
            }
            // v46: 盘底整体透明度用 saveLayerAlpha —— 旧版只给 pageColor
            // 画笔设 alpha, 九州地形/自设图片用独立画笔绘制, 明度滑杆
            // 对盘底完全无效; 图层 alpha 连同地形一起淡出, 图标/刻线/管道不淡
            int diskLayer = -1;
            if (bgAlpha < 0.999f) {
                diskLayer = c.saveLayerAlpha(0, 0, getWidth(), getHeight(),
                        Math.max(0, Math.min(255,
                                Math.round(bgAlpha * 255f))));
            }
            // v62: 盘色过渡状态 —— 拖转中按转角在 floor/ceil 两刻颜色间
            // 连续插值 (转多少色变多少, 无限接近下一刻色); 切刻动画期间
            // 从起点色到目标色减速收敛 (420ms); 静止 = 当前刻色。
            // 节气盘底同步双图交叉淡化。
            int t0 = cur;
            int t1 = cur;
            float tf = 0f;
            if (rotating) {
                float step = 360f / Math.max(1, tk);
                float u = -rot / step;
                u = ((u % tk) + tk) % tk;
                t0 = ((int) Math.floor(u)) % tk;
                t1 = (t0 + 1) % tk;
                tf = u - (float) Math.floor(u);
            } else if (colAnim != null) {
                t0 = Math.max(0, Math.min(tk - 1, colFromTick));
                t1 = Math.max(0, Math.min(tk - 1, colToTick));
                tf = colFrac;
            }
            int dcol;
            if (rotating) {
                dcol = lerpColor(pageColorOf(t0), pageColorOf(t1), tf);
            } else {
                dcol = lerpColor(colFromColor, pageColorOf(t1), tf);
            }
            // v55: 节气盘底 (纯色·节气) —— 24 节气极简底图裁圆铺满,
            // 不再被页色 95% 色罩盖住; v62: 过渡中双图交叉淡化
            Bitmap bmpA = termBitmapOf(t0);
            Bitmap bmpB = t1 != t0 ? termBitmapOf(t1) : null;
            // 颜色层恒打底 (无图 = 纯色盘; 有图 = 淡化过渡的垫底)
            p.setStyle(Paint.Style.FILL);
            p.setColor((dcol & 0x00FFFFFF) | 0xF2000000);
            c.drawCircle(cx, cy, Ro, p);
            if (bmpA != null || bmpB != null) {
                android.graphics.Path cp = new android.graphics.Path();
                cp.addCircle(cx, cy, Ro, android.graphics.Path.Direction.CW);
                int saveTerm = c.save();
                c.clipPath(cp);
                Paint bp = new Paint(Paint.ANTI_ALIAS_FLAG
                        | Paint.FILTER_BITMAP_FLAG);
                boolean fading = bmpB != null;
                if (bmpA != null) {
                    int alA = fading ? Math.round((1f - tf) * 255f) : 255;
                    if (alA > 0) {
                        float bw = bmpA.getWidth();
                        float bh = bmpA.getHeight();
                        float sc = Math.max(2f * Ro / bw, 2f * Ro / bh);
                        RectF dst = new RectF(cx - bw * sc / 2f,
                                cy - bh * sc / 2f, cx + bw * sc / 2f,
                                cy + bh * sc / 2f);
                        bp.setAlpha(alA);
                        c.drawBitmap(bmpA, null, dst, bp);
                    }
                }
                if (bmpB != null) {
                    int alB = Math.round(tf * 255f);
                    if (alB > 0) {
                        float bw = bmpB.getWidth();
                        float bh = bmpB.getHeight();
                        float sc = Math.max(2f * Ro / bw, 2f * Ro / bh);
                        RectF dst = new RectF(cx - bw * sc / 2f,
                                cy - bh * sc / 2f, cx + bw * sc / 2f,
                                cy + bh * sc / 2f);
                        bp.setAlpha(alB);
                        c.drawBitmap(bmpB, null, dst, bp);
                    }
                }
                c.restoreToCount(saveTerm);
            }
            if (city >= 0 && CityKit.drawDisk(getContext(), c, p, cx, cy, Ro,
                    city, dcol, rightColor,
                    Prefs.wheelInnerPct() / 100f,
                    mapZoom, mapDir, mapAnchor, mapTilt)) {
                // 城景盘底已绘 (含内圈色罩; v62 色罩随过渡色渐变)
            } else if (city < 0 && Prefs.effThemeMode(
                    Math.max(0, Math.min(ticks() - 1, Prefs.curTab()))) == 1
                    && Prefs.effSolidTheme(Math.max(0,
                    Math.min(ticks() - 1, Prefs.curTab()))) == 7
                    && CityKit.drawUserDisk(getContext(), c, p, cx, cy, Ro,
                    Prefs.effSolidImage(Math.max(0,
                            Math.min(ticks() - 1, Prefs.curTab()))),
                    dcol, rightColor,
                    Prefs.wheelInnerPct() / 100f)) {
                // 自设图片盘底已绘 (含内圈色罩)
            } else {
                p.setStyle(Paint.Style.FILL);
                p.setColor((rightColor & 0x00FFFFFF) | 0x2E000000);
                c.drawCircle(cx, cy, Ro * Prefs.wheelInnerPct() / 100f, p);
            }
            if (diskLayer >= 0) {
                c.restoreToCount(diskLayer);
            }
            // 外环 + 刻线 + 刻名 (刻N, 沿半径方向 / 与外圈垂直)
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(dp(1.6f));
            p.setColor(0x66FFFFFF);
            c.drawCircle(cx, cy, Ro, p);
            // v29: 南标 —— 南在正上方 (地形图式方位), 正上方定当前刻
            tp.setAntiAlias(true);
            tp.setTextAlign(Paint.Align.CENTER);
            tp.setTypeface(FontKit.current(getContext()));
            tp.setTextSize(Math.max(9f, dp(9.5f)));
            tp.setColor(0xB3FFFFFF);
            tp.setFakeBoldText(false);
            c.drawText(LangKit.t("南"), cx, cy - Ro * 1.22f + dp(3.5f), tp);
            for (int i = 0; i < tk; i++) {
                float deg = i * (360f / Math.max(1, tk)) + rot;
                double ang = Math.toRadians(deg - 90);
                float x0 = cx + (float) Math.cos(ang) * Ro
                        * Prefs.wheelTickPct() / 100f;
                float y0 = cy + (float) Math.sin(ang) * Ro
                        * Prefs.wheelTickPct() / 100f;
                float x1 = cx + (float) Math.cos(ang) * Ro * 0.99f;
                float y1 = cy + (float) Math.sin(ang) * Ro * 0.99f;
                p.setStrokeWidth(i == cur ? dp(3.2f) : dp(1.5f));
                p.setColor(i == cur ? 0xFFFFFFFF : 0x88FFFFFF);
                c.drawLine(x0, y0, x1, y1, p);
                // 刻名: 严格沿半径方向 (与外圈垂直); 左半圈垂直镜像 ——
                // 名牌不倒置, 右半圈沿半径外读, 底部刻名如竖排汉字直读
                float lx = cx + (float) Math.cos(ang) * Ro * 1.10f;
                float ly = cy + (float) Math.sin(ang) * Ro * 1.10f;
                float nd = ((deg % 360f) + 360f) % 360f;
                c.save();
                c.rotate(nd > 90f && nd < 270f ? deg - 180f : deg, lx, ly);
                tp.setAntiAlias(true);
                tp.setTextAlign(Paint.Align.CENTER);
                tp.setTypeface(FontKit.current(getContext()));
                tp.setTextSize(Math.max(9f, dp(10f)));
                tp.setColor(i == cur ? 0xFFFFFFFF : 0xCCFFFFFF);
                tp.setFakeBoldText(i == cur);
                // v58: 节气盘底 = 刻名换节气名 (逐刻取对应节气序;
                // 刻N 与节气名同为两字, 字号照旧)
                String lbl = LangKit.f("刻{0}", i + 1);
                try {
                    if (Prefs.effThemeMode(i) == 1
                            && Prefs.effSolidTheme(i) == 17) {
                        lbl = TermArt.nameOf(Prefs.effTermIdx(i));
                    } else {
                        // v77: 面板分页自定义名同步轮盘刻名 (未用 24 节气时;
                        // 默认页名 页N/ペ一N/oneN 仍显示 刻N)
                        String pn = Prefs.pageName(i);
                        if (pn != null && pn.length() > 0
                                && !Prefs.isDefaultPageName(pn)) {
                            lbl = pn;
                        }
                    }
                } catch (Throwable tTrm2) {
                    // 保底 刻N
                }
                c.drawText(lbl, lx, ly + dp(3.5f), tp);
                c.restore();
            }

            // v86: 盘缠带/管道路径按反馈彻底移除 —— 图标之间不再连线
            // (v42 管道 → v85 默认盘缠带 → v86 全不画); 九州旧档的
            // 关隘路径一并停绘 (city 档仅影响方块尺寸/圈数)

            // 方块 + 图标 (v25: 不再绘制序号数字)
            // v71: 盘旋转中 (拖转/吸附动画) 方块与图标整体暂隐 ——
            // 转动时图标固定不随转, 与刻线错位且遮挡盘底过渡; 停转
            // (吸附到位) 后整批复现 (中心 + 不受影响)
            float block = blockSize();
            if (!spinning()) {
                for (int k = 1; k < curCells.length; k++) {
                    if (dragging && k == dragIdx + 1) {
                        continue;
                    }
                    float[] pos = cellPos(k);
                    drawSquare(c, pos[0], pos[1], block,
                            k - 1 < icons.size() ? icons.get(k - 1) : null,
                            true, k - 1);
                }
                if (dragging) {
                    Drawable d = dragIdx >= 0 && dragIdx < icons.size()
                            ? icons.get(dragIdx) : null;
                    drawSquare(c, dragX, dragY, block * 1.12f, d, true,
                            dragIdx);
                }
            }

            // 中心 "+" (主面板保留: 点 = 添加, 长按 = 设定)
            // v32: 设定面板开启时中心显示扳手 (点 = 收起设定面板),
            // 与面板引擎编辑态分页栏扳手同语
            // v72: 盘旋转中 (拖转/吸附动画) 中心符号与盘面一同暂隐
            if (!spinning()) {
                if (editMode) {
                    Widgets.drawWrench(c, cx, cy, dp(21), 0xFFFFFFFF);
                } else {
                    tp.setAntiAlias(true);
                    tp.setTextAlign(Paint.Align.CENTER);
                    tp.setTypeface(FontKit.current(getContext()));
                    tp.setTextSize(dp(17));
                    tp.setColor(0xFFFFFFFF);
                    c.drawText("+", cx, cy + dp(6), tp);
                }
            }

            // v82: 四立季气·气流 (最上层叠加, 不拦触摸) —— 盘转停稳后
            // 扫掠路径跨过或落定四立交替刻时, 有一股对应季节的意态之气
            // 随强弱急缓自盘面生起 (全程无星点粒子; v83 跨刻触发)
            drawMood(c);
            // v83: 前景浮动进行中 —— 逐帧驱动重绘
            if (wobIdx >= 0) {
                postInvalidateOnAnimation();
            }
        }

        /** v83: 启动方块前景浮动 (长按小窗; 与主屏面板晃动同形同长) */
        private void startWobble(int idx) {
            wobIdx = idx;
            wobT0 = android.view.animation.AnimationUtils
                    .currentAnimationTimeMillis();
            postInvalidateOnAnimation();
        }

        /** v83: 浮动角度 (关键帧 0/9/-7/5/-3/0 与主屏面板一致, 分段线性) */
        private static float wobAngleAt(float t) {
            float[] ks = {0f, 9f, -7f, 5f, -3f, 0f};
            float x = Math.max(0f, Math.min(1f, t)) * (ks.length - 1);
            int i = (int) x;
            if (i >= ks.length - 1) {
                return ks[ks.length - 1];
            }
            float f = x - i;
            return ks[i] + (ks[i + 1] - ks[i]) * f;
        }

        private void drawSquare(Canvas c, float x, float y, float block,
                                Drawable d, boolean cur, int itemIdx) {
            // v78: 记录项图标绘制几何 [x, y, half] (移除动画定位用)
            try {
                if (itemIdx >= 0 && itemIdx < items.size()) {
                    if (mItemRects == null || mItemRects.length != items.size()) {
                        mItemRects = new float[items.size()][];
                    }
                    float sR = Math.max(0.4f, Math.min(1.3f,
                            fgScaleFor(items.get(itemIdx))));
                    mItemRects[itemIdx] = new float[]{x, y, block * 1.26f * sR};
                }
            } catch (Throwable tRect) {
                // 不影响绘制
            }
            // v83: 长按小窗前景浮动 —— 浮动中的方块整体绕图标心轻摆
            // (与主屏面板长按小窗的图标晃动同语); 播完自动清
            boolean wob = itemIdx >= 0 && itemIdx == wobIdx;
            float wobA = 0f;
            if (wob) {
                float wt = (android.view.animation.AnimationUtils
                        .currentAnimationTimeMillis() - wobT0) / 260f;
                if (wt >= 1f) {
                    wobIdx = -1;
                    wob = false;
                } else {
                    wobA = wobAngleAt(wt);
                    if (wobA != 0f) {
                        c.save();
                        c.rotate(wobA, x, y);
                    }
                }
            }
            try {
                // v29: 九州档方块按序换为 城池/关隘/山地 独特形状 (图标仍在形心)
                // v32: 只在 纯色 生效 (渐变恒普通方块)
                if (solidCity() >= 0) {
                    CityKit.drawBlock(c, p, x, y, block,
                            itemIdx >= 0 ? CityKit.roleOf(itemIdx) : CityKit.ROLE_CITY,
                            d, 0, cur, itemIdx >= 0 && itemIdx < items.size()
                                    ? fgScaleFor(items.get(itemIdx)) : 1f);
                    return;
                }
                // v34: 非九州底图无白底方块 —— 图标直接落于盘面
                // (前景占比 = 比例属·前景; v37: 图标再扩大三倍 0.42 -> 1.26)
                if (d != null) {
                    float s = Math.max(0.4f, Math.min(1.3f,
                            itemIdx >= 0 && itemIdx < items.size()
                                    ? fgScaleFor(items.get(itemIdx)) : 1f));
                    float half = block * 1.26f * s;
                    d.setBounds((int) (x - half), (int) (y - half),
                            (int) (x + half), (int) (y + half));
                    d.draw(c);
                }
            } finally {
                if (wob && wobA != 0f) {
                    c.restore();
                }
            }
        }

        // ---------- v82: 四立季气·气流化 ----------
        /** v82: 节气序 -> 季节 (0 立春 / 1 立夏 / 2 立秋 / 3 立冬;
         *  非四立 = -1 —— 只有四季交替点浮现季气, 其余 20 节不浮) */
        private static int moodSeasonOf(int termIdx) {
            switch (termIdx) {
                case 0:
                    return 0;
                case 6:
                    return 1;
                case 12:
                    return 2;
                case 18:
                    return 3;
                default:
                    return -1;
            }
        }

        /** v83: 季气跨刻扫掠判定 —— 以本手势净转角 (rot - moodRot0, 连续
         *  帧恒正确, 不受 refreshPage 回卷置角影响) 折算刻位位移, 自落定
         *  刻位向起刻回扫 (含落定刻自身, 不含起刻), 取最靠近落定的四立
         *  刻季节 (一转跨多季 = 最近经过的交替点); 未跨到四立 = -1;
         *  v84: 只有逆时针 (节气序前进, du > 0) 的净转动触发 —— 顺时针
         *  反扫即使跨过四立刻 (如惊蛰倒转回小雪) 也不浮上一季气流 */
        private int moodSeasonCrossed() {
            try {
                int tk = ticks();
                if (tk <= 0) {
                    return -1;
                }
                float step = 360f / tk;
                float u0 = -moodRot0 / step;
                float du = -(rot - moodRot0) / step;
                // v84: 逆时针净转动才触发 (du = 净刻位位移, 逆时针为正)
                if (du <= 0f) {
                    return -1;
                }
                int k0 = (int) Math.round(u0);
                int j = (int) Math.round(du);
                int dj = du >= 0f ? -1 : 1;
                for (int g = 0; g <= tk * 6 + 8; g++) {
                    if (j == 0) {
                        break;
                    }
                    int t = ((k0 + j) % tk + tk) % tk;
                    int s = moodSeasonOf(Prefs.effTermIdx(t));
                    if (s >= 0) {
                        return s;
                    }
                    j += dj;
                }
            } catch (Throwable tC) {
                // 不崩
            }
            return -1;
        }

        /** v82: 季气气流 (相对盘心比例坐标; 速度/宽度/摆幅为 px,
         *  拖尾时长为 ms —— 无任何粒子圆点) */
        private static final class MoodFx {
            static final int DUR = 3600;
            final long t0 = android.view.animation.AnimationUtils
                    .currentAnimationTimeMillis();
            final int season;
            final int n;
            final float[] x0;   // 起点 x (相对盘心, R 比例)
            final float[] y0;   // 起点 y (相对盘心, R 比例; 1.0 = 盘底地面)
            final float[] vy;   // 纵速 px/ms (负 = 升, 正 = 沉)
            final float[] vx;   // 横漂 px/ms
            final float[] w;    // 流线头部半宽 px (强弱之一)
            final float[] bend; // 弧弯总量 px (恒向侧扫, 气呈弧线)
            final float[] flut; // 微颤幅 px (立夏随升幅渐开成卷)
            final float[] swf;  // 颤频 rad/ms (急缓之一: 秋高频急切)
            final float[] ph;   // 出现延迟 (占 DUR 比例)
            final float[] amp;  // 流透明度系数 (强弱之一)
            final float[] ln;   // 拖尾时长 ms (急缓之形: 秋长冬更绵)
            final int[] col;

            MoodFx(int season, int n) {
                this.season = season;
                this.n = n;
                x0 = new float[n];
                y0 = new float[n];
                vy = new float[n];
                vx = new float[n];
                w = new float[n];
                bend = new float[n];
                flut = new float[n];
                swf = new float[n];
                ph = new float[n];
                amp = new float[n];
                ln = new float[n];
                col = new int[n];
            }
        }

        /** v82: 启动季气气流 (按季节定 强弱/急缓; 盘面尺寸未知时不播) */
        private void startMood(int season) {
            try {
                if (getWidth() <= 0f || getHeight() <= 0f) {
                    return;
                }
                float R = radius();
                if (R <= 0f) {
                    return;
                }
                java.util.Random rnd = new java.util.Random();
                // 流数 = 强弱之一 (夏蒸最密 / 秋风次之 / 春柔 / 冬疏)
                int n;
                if (season == 1) {
                    n = 13;
                } else if (season == 2) {
                    n = 9;
                } else if (season == 3) {
                    n = 7;
                } else {
                    n = 11;
                }
                MoodFx fx = new MoodFx(season, n);
                for (int i = 0; i < n; i++) {
                    float x0;
                    float y0;
                    float vy;
                    float vx;
                    float w;
                    float bend;
                    float flut;
                    float swf;
                    float ln;
                    float amp;
                    switch (season) {
                        case 1:
                            // 立夏·长养之气 (地上冒蒸气): 湿润较急 ——
                            // 蒸气柱自盘底地面升起, 边升边展边卷
                            x0 = rnd.nextFloat() * 1.5f - 0.75f;
                            y0 = 0.98f + rnd.nextFloat() * 0.14f;
                            vy = -dp(0.085f + rnd.nextFloat() * 0.04f);
                            vx = dp((rnd.nextFloat() * 2f - 1f) * 0.008f);
                            w = dp(1.6f + rnd.nextFloat() * 1.4f);
                            bend = dp((rnd.nextFloat() * 2f - 1f)
                                    * (9f + rnd.nextFloat() * 9f));
                            flut = dp(6f + rnd.nextFloat() * 6f);
                            swf = 0.006f + rnd.nextFloat() * 0.004f;
                            ln = 700f + rnd.nextFloat() * 200f;
                            amp = 0.5f + rnd.nextFloat() * 0.35f;
                            break;
                        case 2:
                            // 立秋·肃杀之气 (最急最烈): 长气流自盘上缘
                            // 斜切而下, 颤频高、拖尾利落 (秋风扫落)
                            x0 = rnd.nextFloat() * 1.7f - 0.85f;
                            y0 = -(1.15f + rnd.nextFloat() * 0.3f);
                            vy = dp(0.11f + rnd.nextFloat() * 0.05f);
                            vx = dp((rnd.nextFloat() < 0.5f ? -1f : 1f)
                                    * (0.03f + rnd.nextFloat() * 0.03f));
                            w = dp(1.8f + rnd.nextFloat() * 1.6f);
                            bend = dp((rnd.nextFloat() < 0.5f ? -1f : 1f)
                                    * (16f + rnd.nextFloat() * 18f));
                            flut = dp(3f + rnd.nextFloat() * 3f);
                            swf = 0.010f + rnd.nextFloat() * 0.006f;
                            ln = 550f + rnd.nextFloat() * 200f;
                            amp = 0.7f + rnd.nextFloat() * 0.3f;
                            break;
                        case 3:
                            // 立冬·闭藏之气 (最缓最沉): 宽而淡的寒气自盘面
                            // 上缘沉入盘面缓沉横漂, 弧缓颤微、拖尾绵长
                            x0 = rnd.nextFloat() * 1.7f - 0.85f;
                            y0 = -(0.5f + rnd.nextFloat() * 0.35f);
                            vy = dp(0.045f + rnd.nextFloat() * 0.03f);
                            vx = dp((rnd.nextFloat() * 2f - 1f) * 0.016f);
                            w = dp(2.6f + rnd.nextFloat() * 1.6f);
                            bend = dp((rnd.nextFloat() * 2f - 1f)
                                    * (10f + rnd.nextFloat() * 14f));
                            flut = dp(2f + rnd.nextFloat() * 3f);
                            swf = 0.003f + rnd.nextFloat() * 0.003f;
                            ln = 1000f + rnd.nextFloat() * 300f;
                            amp = 0.26f + rnd.nextFloat() * 0.18f;
                            break;
                        default:
                            // 立春·生发之气 (柔缓): 细流自盘下方缓升,
                            // 弧缓颤微、速度中缓 (春意盎然)
                            x0 = rnd.nextFloat() * 1.4f - 0.7f;
                            y0 = 0.3f + rnd.nextFloat() * 0.4f;
                            vy = -dp(0.07f + rnd.nextFloat() * 0.035f);
                            vx = dp((rnd.nextFloat() * 2f - 1f) * 0.01f);
                            w = dp(1.2f + rnd.nextFloat() * 1.1f);
                            bend = dp((rnd.nextFloat() * 2f - 1f)
                                    * (10f + rnd.nextFloat() * 14f));
                            flut = dp(3f + rnd.nextFloat() * 3f);
                            swf = 0.004f + rnd.nextFloat() * 0.004f;
                            ln = 700f + rnd.nextFloat() * 200f;
                            amp = 0.45f + rnd.nextFloat() * 0.25f;
                            break;
                    }
                    fx.x0[i] = x0;
                    fx.y0[i] = y0;
                    fx.vy[i] = vy;
                    fx.vx[i] = vx;
                    fx.w[i] = w;
                    fx.bend[i] = bend;
                    fx.flut[i] = flut;
                    fx.swf[i] = swf;
                    fx.ln[i] = ln;
                    fx.amp[i] = amp;
                    fx.ph[i] = rnd.nextFloat() * 0.30f;
                    // v84: 四季同色 (统一淡雾色)
                    fx.col[i] = MOOD_MIST;
                }
                mood = fx;
                postInvalidateOnAnimation();
            } catch (Throwable t) {
                // 不崩
            }
        }

        /** v82: 季气绘制 (onDraw 末尾叠加; 拖尾流线 头亮尾隐 ——
         *  播完自动清, 帧间连续重绘) */
        private void drawMood(Canvas c) {
            MoodFx fx = mood;
            if (fx == null) {
                return;
            }
            try {
                long now = android.view.animation.AnimationUtils
                        .currentAnimationTimeMillis();
                float t = (now - fx.t0) / (float) MoodFx.DUR;
                if (t >= 1f) {
                    mood = null;
                    return;
                }
                float cx = centerX();
                float cy = centerY();
                float R = radius();
                float hLim = getHeight() + dp(60);
                // 包络: 0..0.14 渐入, 0.72..1 渐出
                float env;
                if (t < 0.14f) {
                    env = t / 0.14f;
                } else if (t > 0.72f) {
                    env = Math.max(0f, (1f - t) / 0.28f);
                } else {
                    env = 1f;
                }
                // 立夏: 盘底"地气"湿垫 (蒸气自地面冒起的底衬, 放射渐变)
                if (fx.season == 1 && env > 0.02f) {
                    drawGroundMist(c, cx, cy + outerR(R) * 1.02f, R, env);
                }
                moodP.setStyle(Paint.Style.STROKE);
                moodP.setStrokeCap(Paint.Cap.ROUND);
                int SEG = 12;
                for (int i = 0; i < fx.n; i++) {
                    float tau = t * MoodFx.DUR - fx.ph[i] * MoodFx.DUR;
                    if (tau <= 50f) {
                        continue;
                    }
                    float e0 = env * fx.amp[i];
                    if (e0 <= 0.02f) {
                        continue;
                    }
                    float headY = cy + fx.y0[i] * R + fx.vy[i] * tau;
                    if (headY < -dp(70) || headY > hLim) {
                        continue;
                    }
                    float phase = i * 1.83f;
                    float lx = 0f;
                    float ly = 0f;
                    for (int j = 0; j <= SEG; j++) {
                        float tj = tau - fx.ln[i] * (j / (float) SEG);
                        if (tj < 0f) {
                            tj = 0f;
                        }
                        // 弧弯随行进渐侧扫 (气呈弧线) + 微颤 (立夏随升幅
                        // 渐开成卷); 流宽随升高渐展 (蒸气越升越散)
                        float tauTot = MoodFx.DUR * (1f - fx.ph[i]);
                        float frac = Math.max(0f, Math.min(1f,
                                tj / tauTot));
                        float flj = fx.flut[i];
                        float wgj = 1f;
                        if (fx.season == 1) {
                            float rf = Math.max(0f, Math.min(1f,
                                    (-fx.vy[i] * tj) / (R * 1.7f)));
                            flj = fx.flut[i] * (0.3f + 0.7f * rf);
                            wgj = 0.55f + 0.75f * rf;
                        }
                        float swx = fx.bend[i] * frac * frac
                                + flj * (float) Math.sin(
                                        tj * fx.swf[i] + phase);
                        float xj = cx + fx.x0[i] * R + fx.vx[i] * tj + swx;
                        float yj = cy + fx.y0[i] * R + fx.vy[i] * tj;
                        if (j > 0) {
                            // 沿程透明度: 头亮尾隐 (拖尾流线, 非粒子);
                            // v84: 整体乘 MOOD_FAINT —— 与节气底图对比柔,
                            // 淡淡若有若无
                            float k = 1f - j / (float) SEG;
                            float wj = fx.w[i] * wgj * (0.4f + 0.6f * k);
                            int a = Math.round(255f * e0
                                    * (0.16f + 0.84f * k * k) * MOOD_FAINT);
                            if (a > 6) {
                                int cRgb = fx.col[i] & 0xFFFFFF;
                                // 气晕层 (宽而淡) + 气芯层 (细而亮)
                                moodP.setStrokeWidth(wj * 3.1f);
                                moodP.setColor(
                                        ((a * 26) / 100) << 24 | cRgb);
                                c.drawLine(lx, ly, xj, yj, moodP);
                                moodP.setStrokeWidth(wj);
                                moodP.setColor(
                                        ((a * 82) / 100) << 24 | cRgb);
                                c.drawLine(lx, ly, xj, yj, moodP);
                            }
                        }
                        lx = xj;
                        ly = yj;
                    }
                }
                postInvalidateOnAnimation();
            } catch (Throwable t) {
                mood = null;
            }
        }

        /** v82: 立夏地面湿气垫 (放射渐变椭圆, 蒸气"自地面冒起"的底衬) */
        private void drawGroundMist(Canvas c, float cx, float gy, float R,
                                    float env) {
            moodP.setStyle(Paint.Style.FILL);
            // v84: 地气垫随气流统一淡雾色并减淡 (四季颜色一致)
            int cRgb = MOOD_MIST & 0xFFFFFF;
            for (int k = 0; k < 3; k++) {
                float mw = R * (0.6f + k * 0.22f);
                float mh = mw * (0.07f + k * 0.03f);
                float my = gy - R * 0.02f * k;
                int a = Math.round(13f * env * (1f - k * 0.22f));
                if (a <= 3) {
                    continue;
                }
                moodP.setShader(new android.graphics.RadialGradient(
                        0f, 0f, mw,
                        (a << 24) | cRgb, (a / 4) << 24 | cRgb,
                        android.graphics.Shader.TileMode.CLAMP));
                c.save();
                c.translate(cx, my);
                c.scale(1f, mh / mw);
                c.drawCircle(0f, 0f, mw, moodP);
                c.restore();
            }
            moodP.setShader(null);
        }

        /** 屏幕点 -> 方块序 (0 基; -1 = 未命中) */
        private int squareAt(float px, float py) {
            // v85: 命中半径 = 该项图标实际半宽 (方块 x 1.26 x 前景占比)
            // —— 旧版按 方块 x 0.75 判定, 图标外圈 (背板) 点击/长按
            // 无响应, 只有前景中心能触发; 现整图标 (含背板) 可触发
            float best = Float.MAX_VALUE;
            int out = -1;
            for (int k = 1; k < curCells.length; k++) {
                float[] pos = cellPos(k);
                float dd = (float) Math.hypot(px - pos[0], py - pos[1]);
                float lim = iconHalfFor(k - 1);
                if (dd < lim && dd < best) {
                    best = dd;
                    out = k - 1;
                }
            }
            return out;
        }

        /** 屏幕点 -> 刻 (按角度, 含旋转) */
        private int tickAt(float px, float py) {
            float cx = centerX();
            float cy = centerY();
            double deg = Math.toDegrees(Math.atan2(py - cy, px - cx)) + 90f - rot;
            int tk = ticks();
            int idx = (int) Math.round(deg / (360f / Math.max(1, tk))) % tk;
            if (idx < 0) {
                idx += tk;
            }
            return idx;
        }

        @Override
        public boolean onTouchEvent(MotionEvent ev) {
            float cx = centerX();
            float cy = centerY();
            // v26: 触摸判定一律按外圈半径 (盘面缩放后命中同步)
            float R = outerR(radius());
            float dx = ev.getX() - cx;
            float dy = ev.getY() - cy;
            double dist = Math.hypot(dx, dy);
            switch (ev.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    downX = ev.getX();
                    downY = ev.getY();
                    moved = false;
                    longFired = false;
                    rotating = false;
                    // v83: 季气跨刻扫掠判定起点 = 按下时的盘面转角
                    moodRot0 = rot;
                    centerHit = dist < R * 0.14f;
                    downIdx = centerHit ? -1 : squareAt(ev.getX(), ev.getY());
                    h.removeCallbacks(longFire);
                    if (centerHit || downIdx >= 0) {
                        h.postDelayed(longFire, 420);
                    }
                    getParent().requestDisallowInterceptTouchEvent(true);
                    return true;
                case MotionEvent.ACTION_MOVE:
                    if (Math.abs(ev.getX() - downX) > dp(8)
                            || Math.abs(ev.getY() - downY) > dp(8)) {
                        moved = true;
                        h.removeCallbacks(longFire);
                        // 拖动中打断规范朝向动画 (跟手优先)
                        if (rotAnim != null) {
                            rotAnim.cancel();
                            rotAnim = null;
                        }
                        // v84: 盘一转, 动气即散 —— 上一手势的季气气流
                        // 不再带着余播漂到非交替刻 (修 小雪显立春气)
                        mood = null;
                    }
                    if (dragging) {
                        dragX = ev.getX();
                        dragY = ev.getY();
                        invalidate();
                        return true;
                    }
                    if (!centerHit && downIdx < 0 && moved && dist > R * 0.2f) {
                        // 拖动盘面 = 旋转 (贴屏幕边缘亦可)
                        double ang = Math.toDegrees(Math.atan2(dy, dx));
                        if (!rotating) {
                            rotating = true;
                            lastAng = (float) ang;
                            // v73: 触感基准 = 起拖时的当前刻 (正上方刻)
                            tickHaptic = Math.round((-rot)
                                    / (360f / Math.max(1, ticks())));
                        } else {
                            float delta = (float) ang - lastAng;
                            if (delta > 180f) {
                                delta -= 360f;
                            } else if (delta < -180f) {
                                delta += 360f;
                            }
                            rot += delta;
                            lastAng = (float) ang;
                            // v73: 转动到对应刻度 = 触感反馈 —— 正上方刻
                            // 序与基准比对, 每过一刻轻震一档 (拨轮/棘轮手感)
                            float stpH = 360f / Math.max(1, ticks());
                            int iT = Math.round((-rot) / stpH);
                            if (iT != tickHaptic) {
                                tickHaptic = iT;
                                performHapticFeedback(
                                        android.view.HapticFeedbackConstants
                                                .CLOCK_TICK);
                            }
                            invalidate();
                        }
                    }
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    h.removeCallbacks(longFire);
                    if (dragging) {
                        endDrag(ev.getActionMasked() == MotionEvent.ACTION_UP);
                        return true;
                    }
                    if (rotating && moved) {
                        rotating = false;
                        int tk = ticks();
                        float step = 360f / Math.max(1, tk);
                        // v62: 先捕获松手瞬间的插值色 (rot 尚未吸附),
                        // 作为切刻盘色过渡的起点 —— 颜色随转动连续收敛,
                        // 不再跳变
                        pendingFrom = rotLerpDiskColor();
                        // v29: 以正上方为准 (南在正上方) —— 落在盘顶 (12 点
                        // 方向) 的刻 = 当前刻, 随转随切
                        int iTop = (int) Math.round((-rot) / step);
                        int target = ((iTop % tk) + tk) % tk;
                        if (target != Prefs.curTab()) {
                            Prefs.curTab(target);
                            if (listener != null) {
                                listener.onPageChanged(target);
                            }
                        }
                        // v25: 吸附到规范朝向 (动画 240ms) —— 静止画面与
                        // 设定面板预览图完全一致 (v29: 当前刻正上方)
                        animateRot(canonRot());
                        pendingFrom = Float.NaN;
                        return true;
                    }
                    if (!moved && !longFired) {
                        if (centerHit) {
                            if (listener != null) {
                                if (editMode) {
                                    // v32: 编辑态中心扳手 = 收起设定面板
                                    listener.onOpenSettings();
                                } else {
                                    listener.onAddRequested();
                                }
                            }
                            return true;
                        }
                        if (downIdx >= 0) {
                            AppRepo.Item it = itemAt(downIdx);
                            if (it == null) {
                                return true;
                            }
                            if (editMode) {
                                if (listener != null) {
                                    listener.onItemMenu(it, Prefs.curTab());
                                }
                            } else if (listener != null) {
                                listener.onLaunch(it, false);
                            }
                            return true;
                        }
                        // v85: 刻尺点击不再切换刻度 —— 点刻线/刻名环都不换页
                        // (v83 曾保留点刻线切换, 按反馈一并禁止); 换页只随
                        // 拖转吸附; 编辑态拖拽跨刻落点带 (0.80R..1.15R) 不变
                    }
                    return true;
                default:
                    return true;
            }
        }

        private void startDrag() {
            dragging = true;
            dragIdx = downIdx;
            dragX = downX;
            dragY = downY;
            invalidate();
        }

        /** 拖动落点: 外环刻带 (与点刻同带宽) = 跨页移动, 盘内 = 页内重排。
         *  v49: 旧版对任意落点都按角度算刻 —— 盘内排序松手时角度稍偏就
         *  误判 "跨刻", moveItemToPage 把图标静默移去别的页 ("拖拽排序后
         *  原图标消失" 的根因); 现只有落在 刻环带 (0.80R..1.15R) 才判
         *  跨页, 盘内重排永不丢项。 */
        private void endDrag(boolean drop) {
            dragging = false;
            try {
                AppRepo.Item it = itemAt(dragIdx);
                if (drop && it != null) {
                    float cx = centerX();
                    float cy = centerY();
                    float R = outerR(radius());
                    double dist = Math.hypot(dragX - cx, dragY - cy);
                    boolean rimBand = dist >= R * 0.80f
                            && dist <= R * 1.15f;
                    int targetPage = rimBand
                            ? tickAt(dragX, dragY) : Prefs.curTab();
                    if (targetPage != Prefs.curTab()) {
                        AppRepo.moveItemToPage(getContext(), Prefs.curTab(),
                                it.key, targetPage);
                    } else {
                        int idx = 0;
                        float best = Float.MAX_VALUE;
                        for (int k = 1; k < curCells.length; k++) {
                            float[] pos = cellPos(k);
                            float dd = (float) Math.hypot(dragX - pos[0],
                                    dragY - pos[1]);
                            if (dd < best) {
                                best = dd;
                                idx = k - 1;
                            }
                        }
                        if (dragX > 0 && dragY > 0 && best > blockSize() * 3f) {
                            idx = items.size();
                        }
                        AppRepo.reorderItem(getContext(), Prefs.curTab(),
                                it.key, idx);
                    }
                    AppRepo.invalidate();
                    if (listener != null) {
                        listener.onPageChanged(Prefs.curTab());
                    }
                }
            } catch (Throwable t) {
                // 不崩
            } finally {
                dragIdx = -1;
                invalidate();
            }
        }
    }
}
