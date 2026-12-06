package com.xianchuang;

import android.animation.ValueAnimator;
import android.content.Context;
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

    /** v47: 仅已创造前景 (v/t/i) 的项随 比例属·前景 缩放 */
    static float fgScaleFor(AppRepo.Item it) {
        try {
            return AppRepo.hasForeground(it) ? Prefs.fgScale() : 1f;
        } catch (Throwable t) {
            return 1f;
        }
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

        public PanelPreview(Context c) {
            super(c);
            setData(Prefs.curTab(), Prefs.matrixRows(), Prefs.matrixCols(),
                    Prefs.pageColor(c, Prefs.curTab()));
        }

        public void setData(int page, int rows, int cols, int color) {
            this.page = page;
            this.rows = Math.max(1, rows);
            this.cols = Math.max(1, cols);
            this.pageColor = color | 0xFF000000;
            try {
                items = AppRepo.pageItems(getContext(), page, this.rows, this.cols);
            } catch (Throwable t) {
                items = new ArrayList<AppRepo.Item>();
            }
            icons.clear();
            for (int i = 0; i < items.size(); i++) {
                Drawable d = null;
                try {
                    // v24: 拼图预览也按行列排版咬合
                    d = AppRepo.iconFor(getContext(), items.get(i),
                            Prefs.iconStyle(),
                            i / Math.max(1, cols), i % Math.max(1, cols),
                            rows, cols);
                } catch (Throwable t) {
                    d = null;
                }
                icons.add(d);
            }
            invalidate();
        }

        private float dp(float v) {
            return v * getResources().getDisplayMetrics().density;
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
                    rf.set(x + dp(2), y + dp(2), x + cell - dp(2), y + cell - dp(2));
                    p.setStyle(Paint.Style.FILL);
                    p.setColor(0x1AFFFFFF);
                    c.drawRoundRect(rf, dp(7), dp(7), p);
                    p.setStyle(Paint.Style.STROKE);
                    p.setStrokeWidth(dp(1));
                    p.setColor(0x33FFFFFF);
                    c.drawRoundRect(rf, dp(7), dp(7), p);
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

        public Wheel(Context c) {
            super(c);
            setFocusable(true);
            refreshPage();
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
            float[] saved = Prefs.wheelStretch();
            if (saved.length != items.size()) {
                float[] ns = new float[items.size()];
                for (int i = 0; i < items.size() && i < saved.length; i++) {
                    ns[i] = saved[i];
                }
                stretch = ns;
            } else {
                stretch = saved;
            }
            invalidate();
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
            return Math.min(getWidth(), getHeight() - dp(20)) * 0.44f;
        }

        /** v32: 九州/自设盘底只在 纯色 生效 (渐变 = 页色圆盘, 不再残留九州)
         *  v34: 七曜残留档 (0..6) 兑底默认 冀州 —— 轮盘纯色恒有九州底图 */
        private int solidCity() {
            try {
                if (Prefs.themeMode() != 1) {
                    return -1;
                }
                int city = CityKit.cityOf(Prefs.solidTheme());
                if (city >= 0) {
                    return city;
                }
                if (Prefs.solidTheme() == 7) {
                    return -1;                     // 自设图片盘底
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
         * (v42 反馈轮盘图标仍偏大, 整体再收一档), 放不下时取几何上限
         * (小屏预览区)。v43: 滑杆 60 档以上再加长 —— 拉到最右 = dp(72)
         * (x0.84 合成后约比 v42 最右大 9%), 60 档及以下保持原口径。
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

        /** v47: 仅已创造前景 (v/t/i) 的项随 比例属·前景 缩放 */
        private static float fgScaleFor(AppRepo.Item it) {
            try {
                return AppRepo.hasForeground(it) ? Prefs.fgScale() : 1f;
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

        private float centerY() {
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
            p.setStyle(Paint.Style.FILL);
            p.setColor((pageColor & 0x00FFFFFF) | 0xE6000000);
            c.drawCircle(cx, cy, Ro, p);
            if (city >= 0 && CityKit.drawDisk(getContext(), c, p, cx, cy, Ro,
                    city, pageColor, rightColor,
                    Prefs.wheelInnerPct() / 100f,
                    mapZoom, mapDir, mapAnchor, mapTilt)) {
                // 城景盘底已绘 (含内圈色罩)
            } else if (city < 0 && Prefs.themeMode() == 1
                    && Prefs.solidTheme() == 7
                    && CityKit.drawUserDisk(getContext(), c, p, cx, cy, Ro,
                    Prefs.solidImage(), pageColor, rightColor,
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

            // 刻线按规范朝向旋转 (只转刻线一层); 盘缠带/方块经 cellPos
            // 内的规范朝向旋转 —— v27 修双重旋转: 旧版画布整体再转一次,
            // 方块角 = 2 x 规范朝向, 与主屏轮盘 (单次旋转) 不同角度,
            // 即 "轮盘转动屏幕跟预览图不同步" 的根因; 现两层各转一次,
            // 与主屏静止画面 1:1 (v29: 当前刻正上方, 南在正上方)
            float rotP = canonRot();
            // v29: 南标 (与主屏同式; 预览区外圈系数不同, 位置略收)
            tp.setAntiAlias(true);
            tp.setTextAlign(Paint.Align.CENTER);
            tp.setTextSize(Math.max(9f, dp(9.5f)));
            tp.setColor(0xB3FFFFFF);
            tp.setFakeBoldText(false);
            c.drawText("南", cx, cy - Ro * 1.13f + dp(3.5f), tp);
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
            path.reset();
            boolean first = true;
            float[] routePts = new float[(items.size() + 1) * 2];
            int rpi = 0;
            for (int k = -1; k < items.size(); k++) {
                float[] pos = k < 0 ? new float[]{cx, cy}
                        : cellPos(cx, cy, Ro, k + 1,
                        k < stretch.length ? stretch[k] : 0f);
                routePts[rpi++] = pos[0];
                routePts[rpi++] = pos[1];
                if (first) {
                    path.moveTo(pos[0], pos[1]);
                    first = false;
                } else {
                    path.lineTo(pos[0], pos[1]);
                }
            }
            // v42: 管道样式 (样式属·管道; 0 关隘 = 旧默认, 1..5 走 CityKit.drawPipe)
            int pipe = Prefs.pipeStyle();
            if (pipe <= 0) {
                if (city >= 0) {
                    CityKit.drawRoute(c, p, path, routePts, block, pageColor, city);
                } else {
                    p.setStyle(Paint.Style.STROKE);
                    p.setStrokeCap(Paint.Cap.ROUND);
                    p.setStrokeJoin(Paint.Join.ROUND);
                    p.setColor((pageColor & 0x00FFFFFF) | 0x66000000);
                    // v27: 带宽随外圈缩放 (与主屏同式, 外圈滑杆缩小时带不残留粗旧宽)
                    p.setStrokeWidth(Ro * 0.085f);
                    c.drawPath(path, p);
                    p.setColor(Palette.deepen(pageColor, 0.55f, 0.62f) | 0xFF000000);
                    p.setStrokeWidth(Ro * 0.055f);
                    c.drawPath(path, p);
                    p.setStrokeCap(Paint.Cap.BUTT);
                }
            } else {
                CityKit.drawPipe(c, p, path, routePts, block, pageColor, city,
                        pipe);
            }
            for (int k = 0; k < items.size(); k++) {
                float[] pos = cellPos(cx, cy, Ro, k + 1,
                        k < stretch.length ? stretch[k] : 0f);
                Drawable d = k < icons.size() ? icons.get(k) : null;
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

        /** 盘缠带上第 idx 格中心 (0 = 中心; 含径向拉伸与规范朝向, v25) */
        private float[] cellPos(float cx, float cy, float R, int idx, float st) {
            float[] pt = cells[Math.max(0, Math.min(cells.length - 1, idx))];
            double d = Math.hypot(pt[0], pt[1]);
            float nx = d > 1e-4f ? (float) (pt[0] / d) : 0f;
            float ny = d > 1e-4f ? (float) (pt[1] / d) : 0f;
            double a = Math.toRadians(canonRot());
            float ca = (float) Math.cos(a);
            float sa = (float) Math.sin(a);
            float x = (pt[0] + nx * st) * ca - (pt[1] + ny * st) * sa;
            float y = (pt[0] + nx * st) * sa + (pt[1] + ny * st) * ca;
            return new float[]{cx + x * R, cy + y * R};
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
     * 吸附换页), 点刻 = 换页; 方块: 点 = 全屏, 长按 = 小窗, 编辑态
     * 点 = 选项窗口 / 长按 = 拖动排序 (页内 / 跨刻)。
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
        private List<AppRepo.Item> items = new ArrayList<AppRepo.Item>();
        private List<Drawable> icons = new ArrayList<Drawable>();
        /** 当前刻沿「己」带的方块心 (0 = 中心 +, 1..n = 方块) */
        private float[][] curCells = cellsOnCoil(2, 2.2f);
        /** 挼伸展 (归一化半径; 与设定面板预览共享, v24) */
        private float[] stretchN = new float[0];
        /** 拖动旋转累计角 (度; 松手吸附到规范朝向 —— 当前刻恰在正下方) */
        private float rot;
        /** 规范朝向动画 (松手后转到 "当前刻正下方") */
        private ValueAnimator rotAnim;
        private boolean rotating;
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

        public WheelPanel(Context c) {
            super(c);
            setFocusable(true);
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
                    } else if (listener != null) {
                        AppRepo.Item it = itemAt(downIdx);
                        if (it != null) {
                            listener.onLaunch(it, true);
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
            float[] saved = Prefs.wheelStretch();
            if (saved.length != items.size()) {
                float[] ns = new float[items.size()];
                for (int i = 0; i < items.size() && i < saved.length; i++) {
                    ns[i] = saved[i];
                }
                stretchN = ns;
            } else {
                stretchN = saved;
            }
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
            return Math.min(getWidth(), getHeight() - dp(34)) * 0.42f;
        }

        /** 外圈显示区域 (v26): 外圈半径 = 可用半径 x 外圈% (与预览同式) */
        private float outerR(float R) {
            return R * Prefs.wheelOuterPct() / 100f;
        }

        private float centerY() {
            if (sinkBottom) {
                return getHeight() - outerR(radius()) - dp(8);
            }
            return getHeight() / 2f + dp(8);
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
         * (v42 反馈轮盘图标仍偏大, 整体再收一档), 放不下时取几何上限
         * (小屏预览区)。v43: 滑杆 60 档以上再加长 —— 拉到最右 = dp(72)
         * (x0.84 合成后约比 v42 最右大 9%), 60 档及以下保持原口径。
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

        /** 盘缠带第 idx 格中心 (0 = 中心; 随旋转角 rot 转动; 含拉伸展;
         *  v26: 沿带半径用外圈半径 Ro —— 内外圈滑杆缩放整盘) */
        private float[] cellPos(int idx) {
            float cx = getWidth() / 2f;
            float cy = centerY();
            float R = outerR(radius());
            float[] pt = curCells[Math.max(0, Math.min(curCells.length - 1, idx))];
            double d = Math.hypot(pt[0], pt[1]);
            float nx = d > 1e-4f ? (float) (pt[0] / d) : 0f;
            float ny = d > 1e-4f ? (float) (pt[1] / d) : 0f;
            float st = idx >= 1 && idx - 1 < stretchN.length
                    ? stretchN[idx - 1] : 0f;
            double a = Math.toRadians(rot);
            float ca = (float) Math.cos(a);
            float sa = (float) Math.sin(a);
            float x = (pt[0] + nx * st) * ca - (pt[1] + ny * st) * sa;
            float y = (pt[0] + nx * st) * sa + (pt[1] + ny * st) * ca;
            return new float[]{cx + x * R, cy + y * R};
        }

        /** v32: 九州/自设盘底只在 纯色 生效 (渐变 = 页色圆盘, 不再残留九州)
         *  v34: 七曜残留档 (0..6) 兑底默认 冀州 —— 轮盘纯色恒有九州底图 */
        private int solidCity() {
            try {
                if (Prefs.themeMode() != 1) {
                    return -1;
                }
                int city = CityKit.cityOf(Prefs.solidTheme());
                if (city >= 0) {
                    return city;
                }
                if (Prefs.solidTheme() == 7) {
                    return -1;                     // 自设图片盘底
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
            float cx = getWidth() / 2f;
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
            p.setStyle(Paint.Style.FILL);
            p.setColor((pageColor & 0x00FFFFFF) | 0xF2000000);
            c.drawCircle(cx, cy, Ro, p);
            if (city >= 0 && CityKit.drawDisk(getContext(), c, p, cx, cy, Ro,
                    city, pageColor, rightColor,
                    Prefs.wheelInnerPct() / 100f,
                    mapZoom, mapDir, mapAnchor, mapTilt)) {
                // 城景盘底已绘 (含内圈色罩)
            } else if (city < 0 && Prefs.themeMode() == 1
                    && Prefs.solidTheme() == 7
                    && CityKit.drawUserDisk(getContext(), c, p, cx, cy, Ro,
                    Prefs.solidImage(), pageColor, rightColor,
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
            tp.setTextSize(Math.max(9f, dp(9.5f)));
            tp.setColor(0xB3FFFFFF);
            tp.setFakeBoldText(false);
            c.drawText("南", cx, cy - Ro * 1.22f + dp(3.5f), tp);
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
                tp.setTextSize(Math.max(9f, dp(10f)));
                tp.setColor(i == cur ? 0xFFFFFFFF : 0xCCFFFFFF);
                tp.setFakeBoldText(i == cur);
                c.drawText("刻" + (i + 1), lx, ly + dp(3.5f), tp);
                c.restore();
            }

            // 「己」字型盘缠带 (自中心盘缠, 随方块序连线; 深色粗带)
            // v29: 九州档 = 关隘->城池 分布路径 (与预览同式)
            path.reset();
            float[] routePts = new float[curCells.length * 2];
            for (int k = 0; k < curCells.length; k++) {
                float[] pos = cellPos(k);
                routePts[k * 2] = pos[0];
                routePts[k * 2 + 1] = pos[1];
                if (k == 0) {
                    path.moveTo(pos[0], pos[1]);
                } else {
                    path.lineTo(pos[0], pos[1]);
                }
            }
            // v42: 管道样式 (样式属·管道; 0 关隘 = 旧默认, 1..5 走 CityKit.drawPipe)
            int pipe = Prefs.pipeStyle();
            if (pipe <= 0) {
                if (city >= 0) {
                    CityKit.drawRoute(c, p, path, routePts, blockSize(),
                            pageColor, city);
                } else {
                    p.setStyle(Paint.Style.STROKE);
                    p.setStrokeCap(Paint.Cap.ROUND);
                    p.setStrokeJoin(Paint.Join.ROUND);
                    p.setColor((pageColor & 0x00FFFFFF) | 0x66000000);
                    p.setStrokeWidth(Ro * 0.085f);
                    c.drawPath(path, p);
                    p.setColor(Palette.deepen(pageColor, 0.55f, 0.62f) | 0xFF000000);
                    p.setStrokeWidth(Ro * 0.055f);
                    c.drawPath(path, p);
                    p.setStrokeCap(Paint.Cap.BUTT);
                }
            } else {
                CityKit.drawPipe(c, p, path, routePts, blockSize(),
                        pageColor, city, pipe);
            }

            // 方块 + 图标 (v25: 不再绘制序号数字)
            float block = blockSize();
            for (int k = 1; k < curCells.length; k++) {
                if (dragging && k == dragIdx + 1) {
                    continue;
                }
                float[] pos = cellPos(k);
                drawSquare(c, pos[0], pos[1], block,
                        k - 1 < icons.size() ? icons.get(k - 1) : null, true,
                        k - 1);
            }
            if (dragging) {
                Drawable d = dragIdx >= 0 && dragIdx < icons.size()
                        ? icons.get(dragIdx) : null;
                drawSquare(c, dragX, dragY, block * 1.12f, d, true, dragIdx);
            }

            // 中心 "+" (主面板保留: 点 = 添加, 长按 = 设定)
            // v32: 设定面板开启时中心显示扳手 (点 = 收起设定面板),
            // 与面板引擎编辑态分页栏扳手同语
            if (editMode) {
                Widgets.drawWrench(c, cx, cy, dp(21), 0xFFFFFFFF);
            } else {
                tp.setAntiAlias(true);
                tp.setTextAlign(Paint.Align.CENTER);
                tp.setTextSize(dp(17));
                tp.setColor(0xFFFFFFFF);
                c.drawText("+", cx, cy + dp(6), tp);
            }
        }

        private void drawSquare(Canvas c, float x, float y, float block,
                                Drawable d, boolean cur, int itemIdx) {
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
        }

        /** 屏幕点 -> 方块序 (0 基; -1 = 未命中) */
        private int squareAt(float px, float py) {
            float block = blockSize();
            float best = block * 0.75f;
            int out = -1;
            for (int k = 1; k < curCells.length; k++) {
                float[] pos = cellPos(k);
                float dd = (float) Math.hypot(px - pos[0], py - pos[1]);
                if (dd < best) {
                    best = dd;
                    out = k - 1;
                }
            }
            return out;
        }

        /** 屏幕点 -> 刻 (按角度, 含旋转) */
        private int tickAt(float px, float py) {
            float cx = getWidth() / 2f;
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
            float cx = getWidth() / 2f;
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
                        } else {
                            float delta = (float) ang - lastAng;
                            if (delta > 180f) {
                                delta -= 360f;
                            } else if (delta < -180f) {
                                delta += 360f;
                            }
                            rot += delta;
                            lastAng = (float) ang;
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
                        if (dist >= R * 0.80f && dist <= R * 1.15f) {
                            int pg = tickAt(ev.getX(), ev.getY());
                            if (pg >= 0) {
                                // 点刻: 该刻旋至正上方并切为当前刻 (v29 规范朝向)
                                if (pg != Prefs.curTab()) {
                                    Prefs.curTab(pg);
                                    if (listener != null) {
                                        listener.onPageChanged(pg);
                                    }
                                }
                                animateRot(canonRot());
                            }
                            return true;
                        }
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

        /** 拖动落点: 同刻 = 页内重排, 异刻 = 跨页移动 */
        private void endDrag(boolean drop) {
            dragging = false;
            try {
                AppRepo.Item it = itemAt(dragIdx);
                if (drop && it != null) {
                    int targetPage = tickAt(dragX, dragY);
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
