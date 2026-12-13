package com.xianchuang;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.util.LruCache;

import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

import javax.xml.parsers.DocumentBuilderFactory;

import org.xml.sax.InputSource;
import java.io.StringReader;

/**
 * SVG 前景工具 (舷窗 三前景):
 * - parse: 极简 SVG 解析 (path/circle/rect/ellipse/polygon/line + g transform)
 *   -> 多层 (Path, 色) 渲染, 供 "获取前景" (Iconify 云端 SVG) 使用;
 * - trace: 位图 -> SVG (边缘连通抠底 + 3 色聚类 + 轮廓描摹 + RDP 简化),
 *   即 "创造前景" (把原始图标转换为 svg);
 * - textSvg: 文本前景 (自定义字体首字 -> 矢量)。
 */
public final class SvgKit {

    private SvgKit() {
    }

    /** 一层图形 */
    public static final class Shape {
        public final Path path;
        public final int color;
        public final boolean stroke;
        public final float strokeWidth;

        Shape(Path p, int color, boolean stroke, float sw) {
            this.path = p;
            this.color = color;
            this.stroke = stroke;
            this.strokeWidth = sw;
        }
    }

    /** 解析结果 */
    public static final class Svg {
        public final float w;
        public final float h;
        public final ArrayList<Shape> shapes;

        Svg(float w, float h, ArrayList<Shape> s) {
            this.w = w;
            this.h = h;
            this.shapes = s;
        }
    }

    private static final LruCache<String, Svg> CACHE = new LruCache<String, Svg>(24);

    // ================= 解析 =================

    public static Svg parse(String xml, int defaultColor) {
        String key = defaultColor + "|" + xml;
        Svg hit = CACHE.get(key);
        if (hit != null) {
            return hit;
        }
        Svg out = null;
        try {
            DocumentBuilderFactory f = DocumentBuilderFactory.newInstance();
            f.setNamespaceAware(false);
            f.setValidating(false);
            Document doc = f.newDocumentBuilder().parse(
                    new InputSource(new StringReader(xml)));
            Element root = doc.getDocumentElement();
            float[] vb = viewbox(root);
            ArrayList<Shape> shapes = new ArrayList<Shape>();
            walk(root, new Matrix(), defaultColor, false, 1f, shapes, vb);
            if (shapes.isEmpty()) {
                throw new Exception("empty");
            }
            out = new Svg(vb[2], vb[3], shapes);
            CACHE.put(key, out);
        } catch (Throwable t) {
            out = null;
        }
        return out;
    }

    public static boolean isValid(String xml) {
        return parse(xml, 0xFF000000) != null;
    }

    private static float[] viewbox(Element root) {
        float[] vb = {0f, 0f, 24f, 24f};
        String s = root.getAttribute("viewBox");
        if (s == null || s.trim().length() == 0) {
            String w = root.getAttribute("width");
            String h = root.getAttribute("height");
            try {
                vb[2] = Float.parseFloat(w.replaceAll("[^0-9.]", ""));
                vb[3] = Float.parseFloat(h.replaceAll("[^0-9.]", ""));
            } catch (Throwable t) {
                // 默认 24
            }
            return vb;
        }
        String[] p = s.trim().split("[ ,]+");
        try {
            vb[0] = Float.parseFloat(p[0]);
            vb[1] = Float.parseFloat(p[1]);
            vb[2] = Float.parseFloat(p[2]);
            vb[3] = Float.parseFloat(p[3]);
        } catch (Throwable t) {
            // 保持默认
        }
        return vb;
    }

    private static void walk(Element el, Matrix m, int inherit, boolean strokeInh,
                             float swInh, ArrayList<Shape> out, float[] vb) {
        NodeList children = el.getChildNodes();
        for (int i = 0; i < children.getLength(); i++) {
            Node n = children.item(i);
            if (!(n instanceof Element)) {
                continue;
            }
            Element c = (Element) n;
            String tag = c.getTagName().toLowerCase(Locale.US);
            int ci = tag.indexOf(':');
            if (ci >= 0) {
                tag = tag.substring(ci + 1);
            }
            Matrix cm = new Matrix(m);
            String tr = c.getAttribute("transform");
            if (tr != null && tr.length() > 0) {
                cm.postConcat(parseTransform(tr));
            }
            if (tag.equals("g") || tag.equals("svg") || tag.equals("symbol")
                    || tag.equals("a")) {
                walk(c, cm, colorAttr(c, inherit, "fill"), "none".equals(c.getAttribute("stroke"))
                        ? strokeInh : strokeInh, swInh, out, vb);
                continue;
            }
            Path p = new Path();
            boolean ok = false;
            if (tag.equals("path")) {
                String d = c.getAttribute("d");
                ok = d != null && parsePath(d, p);
            } else if (tag.equals("circle")) {
                float cx = f(c, "cx", 0), cy = f(c, "cy", 0), r = f(c, "r", 0);
                if (r > 0) {
                    p.addCircle(cx, cy, r, Path.Direction.CW);
                    ok = true;
                }
            } else if (tag.equals("ellipse")) {
                float cx = f(c, "cx", 0), cy = f(c, "cy", 0);
                float rx = f(c, "rx", 0), ry = f(c, "ry", 0);
                if (rx > 0 && ry > 0) {
                    p.addOval(new RectF(cx - rx, cy - ry, cx + rx, cy + ry),
                            Path.Direction.CW);
                    ok = true;
                }
            } else if (tag.equals("rect")) {
                float x = f(c, "x", 0), y = f(c, "y", 0);
                float w = f(c, "width", 0), h = f(c, "height", 0);
                float rx = f(c, "rx", 0), ry = f(c, "ry", rx);
                if (w > 0 && h > 0) {
                    if (rx > 0 || ry > 0) {
                        p.addRoundRect(new RectF(x, y, x + w, y + h), rx, ry,
                                Path.Direction.CW);
                    } else {
                        p.addRect(new RectF(x, y, x + w, y + h), Path.Direction.CW);
                    }
                    ok = true;
                }
            } else if (tag.equals("polygon") || tag.equals("polyline")) {
                ok = parsePoints(c.getAttribute("points"), p, tag.equals("polygon"));
            } else if (tag.equals("line")) {
                p.moveTo(f(c, "x1", 0), f(c, "y1", 0));
                p.lineTo(f(c, "x2", 0), f(c, "y2", 0));
                ok = true;
            }
            if (!ok) {
                continue;
            }
            String fr = c.getAttribute("fill-rule");
            if (fr == null || fr.length() == 0) {
                fr = c.getAttribute("fillRule");
            }
            if (fr != null && fr.toLowerCase(Locale.US).contains("evenodd")) {
                p.setFillType(Path.FillType.EVEN_ODD);
            }
            int fill = colorAttr(c, inherit, "fill");
            String stroke = c.getAttribute("stroke");
            boolean isStroke = false;
            int sc = fill;
            if (stroke != null && stroke.length() > 0 && !"none".equals(stroke)) {
                isStroke = true;
                sc = parseColor(stroke, fill);
            } else if ("none".equals(c.getAttribute("fill"))) {
                isStroke = true;
            }
            float sw = swInh;
            String sws = c.getAttribute("stroke-width");
            if (sws != null && sws.length() > 0) {
                try {
                    sw = Float.parseFloat(sws.replaceAll("[^0-9.]", ""));
                } catch (Throwable t) {
                    // 继承
                }
            }
            if (!isStroke && "none".equals(c.getAttribute("fill"))
                    && (stroke == null || stroke.length() == 0)) {
                continue;
            }
            p.transform(cm);
            float opacity = 1f;
            String op = c.getAttribute("opacity");
            if (op == null || op.length() == 0) {
                op = c.getAttribute("fill-opacity");
            }
            if (op != null && op.length() > 0) {
                try {
                    opacity = Float.parseFloat(op);
                } catch (Throwable t) {
                    // 1
                }
            }
            out.add(new Shape(p, Palette.withAlpha(sc, (int) (255 * opacity)),
                    isStroke, sw));
        }
    }

    private static int colorAttr(Element c, int inherit, String name) {
        String v = c.getAttribute(name);
        if (v == null || v.length() == 0) {
            return inherit;
        }
        if ("currentColor".equals(v)) {
            return inherit;
        }
        return parseColor(v, inherit);
    }

    /** "#RGB" / "#RRGGBB" / "rgb(r,g,b)" / 常用色名 */
    public static int parseColor(String s, int fallback) {
        if (s == null) {
            return fallback;
        }
        String t = s.trim();
        long hx = Palette.parseHexL(t);
        if (hx != -1L) {
            return (int) hx;
        }
        if (t.startsWith("rgb(")) {
            String[] p = t.substring(4).replaceAll("[^0-9,]", "").split(",");
            if (p.length >= 3) {
                try {
                    return Color.rgb(Integer.parseInt(p[0].trim()),
                            Integer.parseInt(p[1].trim()),
                            Integer.parseInt(p[2].trim()));
                } catch (Throwable e) {
                    return fallback;
                }
            }
        }
        if (t.equals("none")) {
            return fallback;
        }
        String n = t.toLowerCase(Locale.US);
        if (n.equals("white")) {
            return 0xFFFFFFFF;
        }
        if (n.equals("black")) {
            return 0xFF000000;
        }
        if (n.equals("red")) {
            return 0xFFFF0000;
        }
        if (n.equals("gray") || n.equals("grey")) {
            return 0xFF808080;
        }
        return fallback;
    }

    private static float f(Element c, String name, float def) {
        String v = c.getAttribute(name);
        if (v == null || v.length() == 0) {
            return def;
        }
        try {
            return Float.parseFloat(v.replaceAll("[^0-9.\\-]", ""));
        } catch (Throwable t) {
            return def;
        }
    }

    private static Matrix parseTransform(String tr) {
        Matrix m = new Matrix();
        int i = 0;
        while (i < tr.length()) {
            int a = tr.indexOf('(', i);
            int b = tr.indexOf(')', i);
            if (a < 0 || b < 0) {
                break;
            }
            String fn = tr.substring(i, a).trim().toLowerCase(Locale.US);
            String[] args = tr.substring(a + 1, b).replaceAll("[^0-9.\\- ,]", "")
                    .trim().split("[ ,]+");
            float[] v = new float[args.length];
            for (int k = 0; k < args.length; k++) {
                try {
                    v[k] = Float.parseFloat(args[k]);
                } catch (Throwable t) {
                    v[k] = 0;
                }
            }
            Matrix step = new Matrix();
            if (fn.equals("translate")) {
                step.setTranslate(v[0], v.length > 1 ? v[1] : 0);
            } else if (fn.equals("scale")) {
                step.setScale(v[0], v.length > 1 ? v[1] : v[0]);
            } else if (fn.equals("rotate") && v.length >= 3) {
                step.setRotate(v[0], v[1], v[2]);
            } else if (fn.equals("rotate")) {
                step.setRotate(v[0]);
            } else if (fn.equals("matrix") && v.length >= 6) {
                step.setValues(new float[]{v[0], v[2], v[4], v[1], v[3], v[5],
                        0, 0, 1});
            }
            m.postConcat(step);
            i = b + 1;
        }
        return m;
    }

    // ================= 路径数据 =================

    public static boolean parsePath(String d, Path p) {
        try {
            int i = 0;
            int n = d.length();
            char cmd = ' ';
            float cx = 0, cy = 0, sx = 0, sy = 0, lastCx = 0, lastCy = 0;
            while (i < n) {
                char ch = d.charAt(i);
                if (ch == ' ' || ch == ',' || ch == '\n' || ch == '\r' || ch == '\t') {
                    i++;
                    continue;
                }
                if (Character.isLetter(ch)) {
                    cmd = ch;
                    i++;
                    if (cmd == 'Z' || cmd == 'z') {
                        p.close();
                        cx = sx;
                        cy = sy;
                    }
                    continue;
                }
                switch (cmd) {
                    case 'M': {
                        float[] v = nums(d, 2, i);
                        i = (int) v[2];
                        cx = v[0];
                        cy = v[1];
                        p.moveTo(cx, cy);
                        sx = cx;
                        sy = cy;
                        cmd = 'L';
                        break;
                    }
                    case 'm': {
                        float[] v = nums(d, 2, i);
                        i = (int) v[2];
                        cx += v[0];
                        cy += v[1];
                        p.moveTo(cx, cy);
                        sx = cx;
                        sy = cy;
                        cmd = 'l';
                        break;
                    }
                    case 'L': {
                        float[] v = nums(d, 2, i);
                        i = (int) v[2];
                        cx = v[0];
                        cy = v[1];
                        p.lineTo(cx, cy);
                        break;
                    }
                    case 'l': {
                        float[] v = nums(d, 2, i);
                        i = (int) v[2];
                        cx += v[0];
                        cy += v[1];
                        p.lineTo(cx, cy);
                        break;
                    }
                    case 'H': {
                        float[] v = nums(d, 1, i);
                        i = (int) v[1];
                        cx = v[0];
                        p.lineTo(cx, cy);
                        break;
                    }
                    case 'h': {
                        float[] v = nums(d, 1, i);
                        i = (int) v[1];
                        cx += v[0];
                        p.lineTo(cx, cy);
                        break;
                    }
                    case 'V': {
                        float[] v = nums(d, 1, i);
                        i = (int) v[1];
                        cy = v[0];
                        p.lineTo(cx, cy);
                        break;
                    }
                    case 'v': {
                        float[] v = nums(d, 1, i);
                        i = (int) v[1];
                        cy += v[0];
                        p.lineTo(cx, cy);
                        break;
                    }
                    case 'C': {
                        float[] v = nums(d, 6, i);
                        i = (int) v[6];
                        p.cubicTo(v[0], v[1], v[2], v[3], v[4], v[5]);
                        cx = v[4];
                        cy = v[5];
                        lastCx = v[2];
                        lastCy = v[3];
                        break;
                    }
                    case 'c': {
                        float[] v = nums(d, 6, i);
                        i = (int) v[6];
                        p.cubicTo(cx + v[0], cy + v[1], cx + v[2], cy + v[3],
                                cx + v[4], cy + v[5]);
                        lastCx = cx + v[2];
                        lastCy = cy + v[3];
                        cx += v[4];
                        cy += v[5];
                        break;
                    }
                    case 'S': {
                        float[] v = nums(d, 4, i);
                        i = (int) v[4];
                        float r1x = 2 * cx - lastCx;
                        float r1y = 2 * cy - lastCy;
                        p.cubicTo(r1x, r1y, v[0], v[1], v[2], v[3]);
                        lastCx = v[0];
                        lastCy = v[1];
                        cx = v[2];
                        cy = v[3];
                        break;
                    }
                    case 's': {
                        float[] v = nums(d, 4, i);
                        i = (int) v[4];
                        float r1x = 2 * cx - lastCx;
                        float r1y = 2 * cy - lastCy;
                        p.cubicTo(r1x, r1y, cx + v[0], cy + v[1],
                                cx + v[2], cy + v[3]);
                        lastCx = cx + v[0];
                        lastCy = cy + v[1];
                        cx += v[2];
                        cy += v[3];
                        break;
                    }
                    case 'Q': {
                        float[] v = nums(d, 4, i);
                        i = (int) v[4];
                        p.quadTo(v[0], v[1], v[2], v[3]);
                        lastCx = v[0];
                        lastCy = v[1];
                        cx = v[2];
                        cy = v[3];
                        break;
                    }
                    case 'q': {
                        float[] v = nums(d, 4, i);
                        i = (int) v[4];
                        p.quadTo(cx + v[0], cy + v[1], cx + v[2], cy + v[3]);
                        lastCx = cx + v[0];
                        lastCy = cy + v[1];
                        cx += v[2];
                        cy += v[3];
                        break;
                    }
                    case 'T': {
                        float[] v = nums(d, 2, i);
                        i = (int) v[2];
                        float qx = 2 * cx - lastCx;
                        float qy = 2 * cy - lastCy;
                        p.quadTo(qx, qy, v[0], v[1]);
                        lastCx = qx;
                        lastCy = qy;
                        cx = v[0];
                        cy = v[1];
                        break;
                    }
                    case 't': {
                        float[] v = nums(d, 2, i);
                        i = (int) v[2];
                        float qx = 2 * cx - lastCx;
                        float qy = 2 * cy - lastCy;
                        p.quadTo(qx, qy, cx + v[0], cy + v[1]);
                        lastCx = qx;
                        lastCy = qy;
                        cx += v[0];
                        cy += v[1];
                        break;
                    }
                    case 'A':
                    case 'a': {
                        float[] v = nums(d, 7, i);
                        i = (int) v[7];
                        boolean rel = cmd == 'a';
                        arcTo(p, cx, cy, v[0], v[1], v[2], v[3] != 0, v[4] != 0,
                                rel ? cx + v[5] : v[5], rel ? cy + v[6] : v[6]);
                        cx = rel ? cx + v[5] : v[5];
                        cy = rel ? cy + v[6] : v[6];
                        break;
                    }
                    default:
                        // 未知指令: 跳过一个数字避免死循环
                        float[] v = nums(d, 1, i);
                        i = (int) v[1];
                        break;
                }
            }
            return true;
        } catch (Throwable t) {
            return true;
        }
    }

    private static boolean parsePoints(String pts, Path p, boolean close) {
        if (pts == null) {
            return false;
        }
        String[] arr = pts.trim().split("[ ,]+");
        ArrayList<Float> v = new ArrayList<Float>();
        for (String s : arr) {
            if (s.length() == 0) {
                continue;
            }
            try {
                v.add(Float.parseFloat(s));
            } catch (Throwable t) {
                // 跳过
            }
        }
        if (v.size() < 4) {
            return false;
        }
        p.moveTo(v.get(0), v.get(1));
        for (int i = 2; i + 1 < v.size(); i += 2) {
            p.lineTo(v.get(i), v.get(i + 1));
        }
        if (close) {
            p.close();
        }
        return true;
    }

    /** 读 k 个数字, 返回 [v0..vk-1, 新索引] */
    private static float[] nums(String d, int k, int i) {
        float[] out = new float[k + 1];
        int got = 0;
        int n = d.length();
        while (got < k && i < n) {
            char ch = d.charAt(i);
            if (ch == ' ' || ch == ',' || ch == '\n' || ch == '\r' || ch == '\t') {
                i++;
                continue;
            }
            int j = i;
            if (ch == '-' || ch == '+') {
                j++;
            }
            boolean dot = false;
            while (j < n) {
                char c = d.charAt(j);
                if (c >= '0' && c <= '9') {
                    j++;
                } else if (c == '.' && !dot) {
                    dot = true;
                    j++;
                } else if ((c == 'e' || c == 'E') && j + 1 < n) {
                    j += (d.charAt(j + 1) == '-' || d.charAt(j + 1) == '+') ? 2 : 1;
                } else {
                    break;
                }
            }
            if (j == i) {
                break;
            }
            try {
                out[got++] = Float.parseFloat(d.substring(i, j));
            } catch (Throwable t) {
                out[got++] = 0;
            }
            i = j;
        }
        while (got < k) {
            out[got++] = 0;
        }
        out[k] = i;
        return out;
    }

    /** SVG 弧 -> 三次贝塞尔近似 (端点参数化) */
    private static void arcTo(Path p, float x0, float y0, float rx, float ry,
                              float phiDeg, boolean largeArc, boolean sweep,
                              float x1, float y1) {
        if (rx == 0 || ry == 0) {
            p.lineTo(x1, y1);
            return;
        }
        double phi = Math.toRadians(phiDeg);
        double cosp = Math.cos(phi), sinp = Math.sin(phi);
        double dx = (x0 - x1) / 2.0, dy = (y0 - y1) / 2.0;
        double x1p = cosp * dx + sinp * dy;
        double y1p = -sinp * dx + cosp * dy;
        double rx2 = rx * rx, ry2 = ry * ry;
        double lambda = x1p * x1p / rx2 + y1p * y1p / ry2;
        if (lambda > 1) {
            double s = Math.sqrt(lambda);
            rx *= s;
            ry *= s;
            rx2 = rx * rx;
            ry2 = ry * ry;
        }
        double num = rx2 * ry2 - rx2 * y1p * y1p - ry2 * x1p * x1p;
        double den = rx2 * y1p * y1p + ry2 * x1p * x1p;
        double co = Math.sqrt(Math.max(0, num / Math.max(1e-9, den)));
        if (largeArc == sweep) {
            co = -co;
        }
        double cxp = co * rx * y1p / ry;
        double cyp = -co * ry * x1p / rx;
        double cx = cosp * cxp - sinp * cyp + (x0 + x1) / 2.0;
        double cy = sinp * cxp + cosp * cyp + (y0 + y1) / 2.0;
        double th1 = Math.atan2((y1p - cyp) / ry, (x1p - cxp) / rx);
        double th2 = Math.atan2((-y1p - cyp) / ry, (-x1p - cxp) / rx);
        double dth = th2 - th1;
        if (!sweep && dth > 0) {
            dth -= 2 * Math.PI;
        } else if (sweep && dth < 0) {
            dth += 2 * Math.PI;
        }
        int seg = Math.max(1, (int) Math.ceil(Math.abs(dth) / (Math.PI / 2)));
        for (int i = 1; i <= seg; i++) {
            double a1 = th1 + dth * (i - 1) / seg;
            double a2 = th1 + dth * i / seg;
            double t = Math.tan((a2 - a1) / 4) * 4.0 / 3.0;
            double p1x = cx + rx * (Math.cos(a1) - t * Math.sin(a1)) * cosp
                    - ry * (Math.sin(a1) + t * Math.cos(a1)) * sinp;
            double p1y = cy + rx * (Math.cos(a1) - t * Math.sin(a1)) * sinp
                    + ry * (Math.sin(a1) + t * Math.cos(a1)) * cosp;
            double p2x = cx + rx * (Math.cos(a2) + t * Math.sin(a2)) * cosp
                    - ry * (Math.sin(a2) - t * Math.cos(a2)) * sinp;
            double p2y = cy + rx * (Math.cos(a2) + t * Math.sin(a2)) * sinp
                    + ry * (Math.sin(a2) - t * Math.cos(a2)) * cosp;
            double ex = cx + rx * Math.cos(a2) * cosp - ry * Math.sin(a2) * sinp;
            double ey = cy + rx * Math.cos(a2) * sinp + ry * Math.sin(a2) * cosp;
            p.cubicTo((float) p1x, (float) p1y, (float) p2x, (float) p2y,
                    (float) ex, (float) ey);
        }
    }

    // ================= 渲染 =================

    /** 把 SVG 画进 (0,0,size,size) 的正方形 (按 viewBox 等比居中) */
    public static boolean draw(Canvas c, String xml, float size, int defaultColor) {
        Svg s = parse(xml, defaultColor);
        if (s == null || size <= 0 || s.w <= 0 || s.h <= 0) {
            return false;
        }
        float k = size / Math.max(s.w, s.h);
        float ox = (size - s.w * k) / 2f;
        float oy = (size - s.h * k) / 2f;
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        for (int i = 0; i < s.shapes.size(); i++) {
            Shape sh = s.shapes.get(i);
            Matrix m = new Matrix();
            m.setScale(k, k);
            m.postTranslate(ox, oy);
            Path path = new Path(sh.path);
            path.transform(m);
            p.setStyle(sh.stroke ? Paint.Style.STROKE : Paint.Style.FILL);
            p.setColor(sh.color);
            p.setStrokeWidth(sh.stroke ? Math.max(1f, sh.strokeWidth * k) : 0f);
            c.drawPath(path, p);
        }
        return true;
    }

    /**
     * v62: 单色强制绘制 —— 所有形状 (含内嵌 fill/stroke 色的描摹路径)
     * 恒用指定色画出。获取前景/创造前景 的描摹 SVG 内嵌 k-means 三色,
     * 旧 draw() 只把 defaultColor 给无色形状 → 前景色不是统一的
     * 前景墨色 (#7FECAD); 现矢量前景 ('v') 恒染墨, 与 文本前景/整图
     * 染墨 (v58) 同语 —— 前景色统一 = 页色底板 + 墨色图形。
     */
    public static boolean drawMono(Canvas c, String xml, float size, int color) {
        Svg s = parse(xml, color);
        if (s == null || size <= 0 || s.w <= 0 || s.h <= 0) {
            return false;
        }
        float k = size / Math.max(s.w, s.h);
        float ox = (size - s.w * k) / 2f;
        float oy = (size - s.h * k) / 2f;
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        for (int i = 0; i < s.shapes.size(); i++) {
            Shape sh = s.shapes.get(i);
            Matrix m = new Matrix();
            m.setScale(k, k);
            m.postTranslate(ox, oy);
            Path path = new Path(sh.path);
            path.transform(m);
            p.setStyle(sh.stroke ? Paint.Style.STROKE : Paint.Style.FILL);
            p.setColor(color);
            p.setStrokeWidth(sh.stroke ? Math.max(1f, sh.strokeWidth * k) : 0f);
            c.drawPath(path, p);
        }
        return true;
    }

    // ================= 位图 -> SVG (创造前景) =================

    /**
     * 位图描摹成 SVG: 边缘洪泛抠底 (容差 46) -> 不透明掩膜 -> 3 色 k-means ->
     * 逐色轮廓 (像素质边链接) -> RDP 简化 -> <path fill-rule="evenodd">。
     * v32: 透明底位图 (透明 PNG/导出图标) alpha 即剪影 —— 透明像素占
     * 比 >= 12% 时直接按 alpha 取前景, 不再边缘洪泛/不再弃贴边块
     * (修 透明png 导入后 "图片无法识别为前景"/挖空主体)。
     */
    public static String trace(Bitmap src) {
        if (src == null) {
            return null;
        }
        try {
            int w = src.getWidth();
            int h = src.getHeight();
            int n = w * h;
            int[] px = new int[n];
            src.getPixels(px, 0, w, 0, 0, w, h);
            // v32: alpha 剪影判定 (透明像素采样统计)
            int transN = 0;
            for (int i = 0; i < n; i++) {
                if ((px[i] >>> 24) < 40) {
                    transN++;
                }
            }
            boolean alphaCut = transN >= n * 0.12f;
            if (alphaCut) {
                return traceAlpha(px, w, h);
            }
            // 抠底 1: 边缘基准色 = 四边像素 众数 (粗量化), 不再取均值 (渐变底亦可剔)
            int[] hist = new int[4096];
            int m = 0;
            for (int x = 0; x < w; x++) {
                int[] e = {px[x], px[(h - 1) * w + x]};
                for (int c : e) {
                    if ((c >>> 24) < 40) {
                        continue;
                    }
                    hist[qkey(c)]++;
                    m++;
                }
            }
            for (int y = 0; y < h; y++) {
                int[] e = {px[y * w], px[y * w + w - 1]};
                for (int c : e) {
                    if ((c >>> 24) < 40) {
                        continue;
                    }
                    hist[qkey(c)]++;
                    m++;
                }
            }
            int br = 0, bgc = 0, bb = 0;
            if (m > 0) {
                int best = 0, bestN = -1;
                for (int k = 0; k < 4096; k++) {
                    if (hist[k] > bestN) {
                        bestN = hist[k];
                        best = k;
                    }
                }
                br = ((best >> 8) & 0xF) * 17;
                bgc = ((best >> 4) & 0xF) * 17;
                bb = (best & 0xF) * 17;
            }
            // 抠底 2: 自四边洪泛 (入队即标记, 队列容量 = 像素数), 容差 60
            final int TOL2 = 60 * 60;
            boolean[] bgMask = new boolean[n];
            boolean[] seen = new boolean[n];
            int[] queue = new int[n];
            int qh = 0, qt = 0;
            for (int x = 0; x < w; x++) {
                qt = push(queue, qt, x, seen);
                qt = push(queue, qt, (h - 1) * w + x, seen);
            }
            for (int y = 0; y < h; y++) {
                qt = push(queue, qt, y * w, seen);
                qt = push(queue, qt, y * w + w - 1, seen);
            }
            while (qh < qt) {
                int idx = queue[qh++];
                int c = px[idx];
                boolean isBg;
                if ((c >>> 24) < 40) {
                    isBg = true;
                } else {
                    int dr = ((c >> 16) & 0xFF) - br;
                    int dg = ((c >> 8) & 0xFF) - bgc;
                    int db = (c & 0xFF) - bb;
                    isBg = dr * dr + dg * dg + db * db <= TOL2;
                }
                if (!isBg) {
                    continue;
                }
                bgMask[idx] = true;
                int x = idx % w;
                int y = idx / w;
                if (x > 0) {
                    qt = push(queue, qt, idx - 1, seen);
                }
                if (x < w - 1) {
                    qt = push(queue, qt, idx + 1, seen);
                }
                if (y > 0) {
                    qt = push(queue, qt, idx - w, seen);
                }
                if (y < h - 1) {
                    qt = push(queue, qt, idx + w, seen);
                }
            }
            boolean[] fg = new boolean[n];
            int fgN = 0;
            for (int i = 0; i < n; i++) {
                if ((px[i] >>> 24) >= 120 && !bgMask[i]) {
                    fg[i] = true;
                    fgN++;
                }
            }
            if (fgN < 12) {
                for (int i = 0; i < n; i++) {
                    fg[i] = (px[i] >>> 24) >= 120;
                }
                fgN = count(fg);
                if (fgN < 12) {
                    return null;
                }
            }
            // 抠底 3: 只保留 中央主体 -- 不贴四边的连通块 若面积可观, 则丢弃贴边块 (残底)
            fg = keepCentral(fg, w, h);
            fgN = count(fg);
            if (fgN < 12) {
                return null;
            }
            return clusterLayers(px, fg, fgN, w, h);
        } catch (Throwable t) {
            return null;
        }
    }

    /** 透明底描摹 (v32): alpha 即剪影 -> 3 色 k-means -> 逐色轮廓; 贴边
     *  主体不弃 (透明度已定义剪影) */
    private static String traceAlpha(int[] px, int w, int h) {
        try {
            int n = w * h;
            boolean[] fg = new boolean[n];
            int fgN = 0;
            for (int i = 0; i < n; i++) {
                if ((px[i] >>> 24) >= 120) {
                    fg[i] = true;
                    fgN++;
                }
            }
            if (fgN < 12) {
                for (int i = 0; i < n; i++) {
                    fg[i] = (px[i] >>> 24) >= 40;
                }
                fgN = count(fg);
                if (fgN < 12) {
                    return null;
                }
            }
            return clusterLayers(px, fg, fgN, w, h);
        } catch (Throwable t) {
            return null;
        }
    }

    /** 3 色 k-means + 逐色轮廓输出 (trace / traceAlpha 共用) */
    private static String clusterLayers(int[] px, boolean[] fg, int fgN,
                                        int w, int h) {
        try {
            int n = w * h;
            int K = 3;
            ArrayList<int[]> samples = new ArrayList<int[]>();
            int step = Math.max(1, (int) Math.sqrt(fgN / 6000.0));
            for (int y = 0; y < h; y += step) {
                for (int x = 0; x < w; x += step) {
                    int i = y * w + x;
                    if (fg[i]) {
                        samples.add(new int[]{(px[i] >> 16) & 0xFF,
                                (px[i] >> 8) & 0xFF, px[i] & 0xFF});
                    }
                }
            }
            int[][] centers = new int[K][];
            int sn = samples.size();
            for (int k = 0; k < K; k++) {
                centers[k] = samples.get((int) ((k + 0.5) * sn / K)).clone();
            }
            int[] lab = new int[sn];
            for (int it = 0; it < 8; it++) {
                for (int s = 0; s < sn; s++) {
                    lab[s] = nearest(samples.get(s), centers);
                }
                long[][] sum = new long[K][3];
                int[] cnt = new int[K];
                for (int s = 0; s < sn; s++) {
                    int[] c = samples.get(s);
                    int k = lab[s];
                    sum[k][0] += c[0];
                    sum[k][1] += c[1];
                    sum[k][2] += c[2];
                    cnt[k]++;
                }
                for (int k = 0; k < K; k++) {
                    if (cnt[k] > 0) {
                        centers[k] = new int[]{(int) (sum[k][0] / cnt[k]),
                                (int) (sum[k][1] / cnt[k]), (int) (sum[k][2] / cnt[k])};
                    }
                }
            }
            final int[] area = new int[K];
            int[] label = new int[n];
            for (int i = 0; i < n; i++) {
                if (!fg[i]) {
                    continue;
                }
                int k = nearest(new int[]{(px[i] >> 16) & 0xFF, (px[i] >> 8) & 0xFF,
                        px[i] & 0xFF}, centers);
                label[i] = k;
                area[k]++;
            }
            Integer[] order = new Integer[K];
            for (int k = 0; k < K; k++) {
                order[k] = k;
            }
            java.util.Arrays.sort(order, new java.util.Comparator<Integer>() {
                @Override
                public int compare(Integer a, Integer b) {
                    return area[b] - area[a];
                }
            });
            StringBuilder sb = new StringBuilder();
            sb.append("<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 ")
                    .append(w).append(' ').append(h).append("\">");
            // 第 0 层 = 全主体剪影 (主色)
            appendLayer(sb, fg, w, h, centers[order[0]]);
            for (int oi = 1; oi < K; oi++) {
                int k = order[oi];
                if (area[k] < fgN * 0.03) {
                    continue;
                }
                boolean[] mk = new boolean[n];
                for (int i = 0; i < n; i++) {
                    mk[i] = fg[i] && label[i] == k;
                }
                appendLayer(sb, mk, w, h, centers[k]);
            }
            sb.append("</svg>");
            return sb.length() > 60000 ? null : sb.toString();
        } catch (Throwable t) {
            return null;
        }
    }

    private static int qkey(int c) {
        return ((c >> 20) & 0xF) << 8 | ((c >> 12) & 0xF) << 4 | ((c >> 4) & 0xF);
    }

    private static int push(int[] q, int qt, int idx, boolean[] mask) {
        if (mask[idx]) {
            return qt;
        }
        mask[idx] = true;     // 入队即标记 (队列容量恒够)
        q[qt++] = idx;
        return qt;
    }

    private static int count(boolean[] m) {
        int n = 0;
        for (boolean b : m) {
            if (b) {
                n++;
            }
        }
        return n;
    }

    /**
     * 只保留中央主体: 4 邻域连通块标记; 若存在 不贴边 且 面积 >= 总面积 8% 的块,
     * 则丢弃所有贴边块 (残底 / 边框), 否则全部保留。
     */
    static boolean[] keepCentral(boolean[] fg, int w, int h) {
        int n = w * h;
        int[] comp = new int[n];
        java.util.Arrays.fill(comp, -1);
        ArrayList<Integer> sizes = new ArrayList<Integer>();
        ArrayList<Boolean> touches = new ArrayList<Boolean>();
        int[] queue = new int[n];
        for (int s = 0; s < n; s++) {
            if (!fg[s] || comp[s] >= 0) {
                continue;
            }
            int id = sizes.size();
            int qh = 0, qt = 0;
            queue[qt++] = s;
            comp[s] = id;
            int size = 0;
            boolean touch = false;
            while (qh < qt) {
                int idx = queue[qh++];
                size++;
                int x = idx % w;
                int y = idx / w;
                if (x == 0 || y == 0 || x == w - 1 || y == h - 1) {
                    touch = true;
                }
                if (x > 0 && fg[idx - 1] && comp[idx - 1] < 0) {
                    comp[idx - 1] = id;
                    queue[qt++] = idx - 1;
                }
                if (x < w - 1 && fg[idx + 1] && comp[idx + 1] < 0) {
                    comp[idx + 1] = id;
                    queue[qt++] = idx + 1;
                }
                if (y > 0 && fg[idx - w] && comp[idx - w] < 0) {
                    comp[idx - w] = id;
                    queue[qt++] = idx - w;
                }
                if (y < h - 1 && fg[idx + w] && comp[idx + w] < 0) {
                    comp[idx + w] = id;
                    queue[qt++] = idx + w;
                }
            }
            sizes.add(size);
            touches.add(touch);
        }
        int total = 0;
        for (int sz : sizes) {
            total += sz;
        }
        boolean hasCentral = false;
        for (int i = 0; i < sizes.size(); i++) {
            if (!touches.get(i) && sizes.get(i) >= total * 0.08) {
                hasCentral = true;
                break;
            }
        }
        if (!hasCentral) {
            return fg;
        }
        // 丢弃碎屑 (面积 < 0.4% 的碎块)
        int minKeep = Math.max(6, (int) (total * 0.004));
        boolean[] out = new boolean[n];
        for (int i = 0; i < n; i++) {
            int c = comp[i];
            if (c >= 0 && !touches.get(c) && sizes.get(c) >= minKeep) {
                out[i] = true;
            }
        }
        return out;
    }

    private static int nearest(int[] c, int[][] centers) {
        int best = 0;
        long bd = Long.MAX_VALUE;
        for (int k = 0; k < centers.length; k++) {
            long dr = c[0] - centers[k][0];
            long dg = c[1] - centers[k][1];
            long db = c[2] - centers[k][2];
            long d = dr * dr + dg * dg + db * db;
            if (d < bd) {
                bd = d;
                best = k;
            }
        }
        return best;
    }

    private static void appendLayer(StringBuilder sb, boolean[] mask, int w, int h,
                                    int[] rgb) {
        ArrayList<float[]> loops = contours(mask, w, h);
        if (loops.isEmpty()) {
            return;
        }
        sb.append("<path fill=\"#")
                .append(String.format("%02X%02X%02X", rgb[0], rgb[1], rgb[2]))
                .append("\" fill-rule=\"evenodd\" d=\"");
        for (float[] loop : loops) {
            sb.append('M').append(fmt(loop[0])).append(' ').append(fmt(loop[1]));
            for (int i = 2; i + 1 < loop.length; i += 2) {
                sb.append('L').append(fmt(loop[i])).append(' ').append(fmt(loop[i + 1]));
            }
            sb.append("Z");
        }
        sb.append("\"/>");
    }

    private static String fmt(float v) {
        String s = String.format(Locale.US, "%.1f", v);
        if (s.endsWith(".0")) {
            s = s.substring(0, s.length() - 2);
        }
        return s;
    }

    /** 像素边界轮廓: 前景像素四边 (邻接背景) 的有向边链接成闭合环 */
    private static ArrayList<float[]> contours(boolean[] mask, int w, int h) {
        ArrayList<float[]> out = new ArrayList<float[]>();
        int stride = w + 1;
        HashMap<Long, ArrayList<long[]>> starts = new HashMap<Long, ArrayList<long[]>>();
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                if (!mask[y * w + x]) {
                    continue;
                }
                // 顶边: (x,y)->(x+1,y) 若上邻为背景
                if (y == 0 || !mask[(y - 1) * w + x]) {
                    addEdge(starts, x, y, x + 1, y, stride);
                }
                if (x == w - 1 || !mask[y * w + x + 1]) {
                    addEdge(starts, x + 1, y, x + 1, y + 1, stride);
                }
                if (y == h - 1 || !mask[(y + 1) * w + x]) {
                    addEdge(starts, x + 1, y + 1, x, y + 1, stride);
                }
                if (x == 0 || !mask[y * w + x - 1]) {
                    addEdge(starts, x, y + 1, x, y, stride);
                }
            }
        }
        // 链接
        for (Map.Entry<Long, ArrayList<long[]>> e : new ArrayList<Map.Entry<Long, ArrayList<long[]>>>(
                starts.entrySet())) {
            while (!e.getValue().isEmpty()) {
                long[] first = e.getValue().remove(e.getValue().size() - 1);
                long sx = first[0], sy = first[1];
                float[] loop = new float[512];
                int len = 0;
                loop = put(loop, len++, sx);
                loop = put(loop, len++, sy);
                long cx = sx, cy = sy;
                int dx = (int) (first[2] - first[0]);
                int dy = (int) (first[3] - first[1]);
                long nx = first[2], ny = first[3];
                int guard = 0;
                while (guard++ < 200000) {
                    cx = nx;
                    cy = ny;
                    if (cx == sx && cy == sy) {
                        break;
                    }
                    if (len + 2 >= loop.length) {
                        float[] b = new float[loop.length * 2];
                        System.arraycopy(loop, 0, b, 0, len);
                        loop = b;
                    }
                    loop = put(loop, len++, cx);
                    loop = put(loop, len++, cy);
                    long key = cy * stride + cx;
                    ArrayList<long[]> cands = starts.get(key);
                    if (cands == null || cands.isEmpty()) {
                        break;
                    }
                    int pick = 0;
                    if (cands.size() > 1) {
                        long bestCross = Long.MIN_VALUE;
                        for (int i = 0; i < cands.size(); i++) {
                            long[] cd = cands.get(i);
                            long cross = (long) dx * (cd[3] - cd[1])
                                    - (long) dy * (cd[2] - cd[0]);
                            if (cross > bestCross) {
                                bestCross = cross;
                                pick = i;
                            }
                        }
                    }
                    long[] nxt = cands.remove(pick);
                    if (cands.isEmpty()) {
                        starts.remove(key);
                    }
                    dx = (int) (nxt[2] - nxt[0]);
                    dy = (int) (nxt[3] - nxt[1]);
                    nx = nxt[2];
                    ny = nxt[3];
                }
                float[] loopF = new float[len];
                System.arraycopy(loop, 0, loopF, 0, len);
                loopF = simplify(loopF, 0.85f);
                if (loopF.length >= 8) {
                    out.add(loopF);
                }
            }
        }
        return out;
    }

    private static float[] put(float[] a, int i, long v) {
        a[i] = v;
        return a;
    }

    private static void addEdge(HashMap<Long, ArrayList<long[]>> starts,
                                long x0, long y0, long x1, long y1, int stride) {
        long key = y0 * stride + x0;
        ArrayList<long[]> l = starts.get(key);
        if (l == null) {
            l = new ArrayList<long[]>(2);
            starts.put(key, l);
        }
        l.add(new long[]{x0, y0, x1, y1});
    }

    /** Douglas-Peucker (闭合环: 以首点为锚拆两段) */
    private static float[] simplify(float[] pts, float eps) {
        int n = pts.length / 2;
        if (n <= 4) {
            return pts;
        }
        boolean[] keep = new boolean[n];
        keep[0] = true;
        keep[n - 1] = true;
        rdp(pts, keep, 0, n - 1, eps);
        int cnt = 0;
        for (int i = 0; i < n; i++) {
            if (keep[i]) {
                cnt++;
            }
        }
        float[] out = new float[cnt * 2];
        int o = 0;
        for (int i = 0; i < n; i++) {
            if (keep[i]) {
                out[o++] = pts[i * 2];
                out[o++] = pts[i * 2 + 1];
            }
        }
        return out;
    }

    private static void rdp(float[] pts, boolean[] keep, int a, int b, float eps) {
        if (b <= a + 1) {
            return;
        }
        float ax = pts[a * 2], ay = pts[a * 2 + 1];
        float bx = pts[b * 2], by = pts[b * 2 + 1];
        float dx = bx - ax, dy = by - ay;
        float len2 = dx * dx + dy * dy;
        float best = -1;
        int bi = -1;
        for (int i = a + 1; i < b; i++) {
            float px = pts[i * 2] - ax, py = pts[i * 2 + 1] - ay;
            float d;
            if (len2 < 1e-6) {
                d = (float) Math.hypot(px, py);
            } else {
                float t = (px * dx + py * dy) / len2;
                if (t < 0) {
                    t = 0;
                } else if (t > 1) {
                    t = 1;
                }
                d = (float) Math.hypot(px - dx * t, py - dy * t);
            }
            if (d > best) {
                best = d;
                bi = i;
            }
        }
        if (best > eps && bi > 0) {
            keep[bi] = true;
            rdp(pts, keep, a, bi, eps);
            rdp(pts, keep, bi, b, eps);
        }
    }

    // ================= 文本前景 =================

    /** 文本 -> SVG (指定字体渲染首字, 再描摹) */
    public static String textSvg(String ch, Typeface tf, int color) {
        try {
            int size = 96;
            Bitmap b = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(b);
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            p.setColor(Color.WHITE);
            p.setTypeface(tf);
            p.setTextSize(size * 0.78f);
            p.setTextAlign(Paint.Align.CENTER);
            c.drawText(ch, size / 2f, size / 2f - (p.descent() + p.ascent()) / 2f, p);
            String svg = trace(b);
            b.recycle();
            if (svg == null) {
                return null;
            }
            return svg.replace("#FFFFFF",
                    String.format("#%06X", color & 0xFFFFFF));
        } catch (Throwable t) {
            return null;
        }
    }

    /** 前景存储前缀: v 描摹 / s 云端 / t 文本 */
    public static String encode(char kind, String body) {
        return kind + ":" + body;
    }
}
