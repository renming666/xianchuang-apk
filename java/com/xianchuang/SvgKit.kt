package com.xianchuang

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.util.LruCache
import org.w3c.dom.Element
import org.w3c.dom.Node
import org.xml.sax.InputSource
import java.io.StringReader
import java.util.ArrayList
import java.util.HashMap
import java.util.Locale
import javax.xml.parsers.DocumentBuilderFactory

/**
 * SVG 前景工具 (舷窗 三前景):
 * - parse: 极简 SVG 解析 (path/circle/rect/ellipse/polygon/line + g transform)
 *   -> 多层 (Path, 色) 渲染, 供 "获取前景" (Iconify 云端 SVG) 使用;
 * - trace: 位图 -> SVG (边缘连通抠底 + 3 色聚类 + 轮廓描摹 + RDP 简化),
 *   即 "创造前景" (把原始图标转换为 svg);
 * - textSvg: 文本前景 (自定义字体首字 -> 矢量)。
 */
object SvgKit {

    /** 一层图形 */
    class Shape(
        @JvmField val path: Path,
        @JvmField val color: Int,
        @JvmField val stroke: Boolean,
        @JvmField val strokeWidth: Float
    )

    /** 解析结果 */
    class Svg(
        @JvmField val w: Float,
        @JvmField val h: Float,
        @JvmField val shapes: ArrayList<Shape>
    )

    private val CACHE = LruCache<String, Svg>(24)

    // ================= 解析 =================

    @JvmStatic
    fun parse(xml: String?, defaultColor: Int): Svg? {
        if (xml == null) return null
        val key = "$defaultColor|$xml"
        val hit = CACHE.get(key)
        if (hit != null) {
            return hit
        }
        var out: Svg? = null
        try {
            val f = DocumentBuilderFactory.newInstance()
            f.isNamespaceAware = false
            f.isValidating = false
            val doc = f.newDocumentBuilder().parse(
                InputSource(StringReader(xml))
            )
            val root = doc.documentElement
            val vb = viewbox(root)
            val shapes = ArrayList<Shape>()
            walk(root, Matrix(), defaultColor, false, 1f, shapes, vb)
            if (shapes.isEmpty()) {
                throw Exception("empty")
            }
            out = Svg(vb[2], vb[3], shapes)
            CACHE.put(key, out)
        } catch (t: Throwable) {
            out = null
        }
        return out
    }

    @JvmStatic
    fun isValid(xml: String?): Boolean = parse(xml, 0xFF000000.toInt()) != null

    private fun viewbox(root: Element): FloatArray {
        val vb = floatArrayOf(0f, 0f, 24f, 24f)
        val s = root.getAttribute("viewBox")
        if (s == null || s.trim().isEmpty()) {
            val w = root.getAttribute("width")
            val h = root.getAttribute("height")
            try {
                vb[2] = w.replace(Regex("[^0-9.]"), "").toFloat()
                vb[3] = h.replace(Regex("[^0-9.]"), "").toFloat()
            } catch (t: Throwable) {
                // 默认 24
            }
            return vb
        }
        val p = s.trim().split(Regex("[ ,]+"))
        try {
            vb[0] = p[0].toFloat()
            vb[1] = p[1].toFloat()
            vb[2] = p[2].toFloat()
            vb[3] = p[3].toFloat()
        } catch (t: Throwable) {
            // 保持默认
        }
        return vb
    }

    private fun walk(
        el: Element, m: Matrix, inherit: Int, strokeInh: Boolean,
        swInh: Float, out: ArrayList<Shape>, vb: FloatArray
    ) {
        val children = el.childNodes
        for (i in 0 until children.length) {
            val n = children.item(i)
            if (n !is Element) {
                continue
            }
            val c = n
            var tag = c.tagName.lowercase(Locale.US)
            val ci = tag.indexOf(':')
            if (ci >= 0) {
                tag = tag.substring(ci + 1)
            }
            val cm = Matrix(m)
            val tr = c.getAttribute("transform")
            if (tr != null && tr.isNotEmpty()) {
                cm.postConcat(parseTransform(tr))
            }
            if (tag == "g" || tag == "svg" || tag == "symbol" || tag == "a") {
                walk(
                    c, cm, colorAttr(c, inherit, "fill"),
                    if ("none" == c.getAttribute("stroke")) strokeInh else strokeInh,
                    swInh, out, vb
                )
                continue
            }
            val p = Path()
            var ok = false
            if (tag == "path") {
                val d = c.getAttribute("d")
                ok = d != null && parsePath(d, p)
            } else if (tag == "circle") {
                val cx = f(c, "cx", 0f)
                val cy = f(c, "cy", 0f)
                val r = f(c, "r", 0f)
                if (r > 0) {
                    p.addCircle(cx, cy, r, Path.Direction.CW)
                    ok = true
                }
            } else if (tag == "ellipse") {
                val cx = f(c, "cx", 0f)
                val cy = f(c, "cy", 0f)
                val rx = f(c, "rx", 0f)
                val ry = f(c, "ry", 0f)
                if (rx > 0 && ry > 0) {
                    p.addOval(
                        RectF(cx - rx, cy - ry, cx + rx, cy + ry),
                        Path.Direction.CW
                    )
                    ok = true
                }
            } else if (tag == "rect") {
                val x = f(c, "x", 0f)
                val y = f(c, "y", 0f)
                val w = f(c, "width", 0f)
                val h = f(c, "height", 0f)
                val rx = f(c, "rx", 0f)
                val ry = f(c, "ry", rx)
                if (w > 0 && h > 0) {
                    if (rx > 0 || ry > 0) {
                        p.addRoundRect(
                            RectF(x, y, x + w, y + h), rx, ry,
                            Path.Direction.CW
                        )
                    } else {
                        p.addRect(RectF(x, y, x + w, y + h), Path.Direction.CW)
                    }
                    ok = true
                }
            } else if (tag == "polygon" || tag == "polyline") {
                ok = parsePoints(c.getAttribute("points"), p, tag == "polygon")
            } else if (tag == "line") {
                p.moveTo(f(c, "x1", 0f), f(c, "y1", 0f))
                p.lineTo(f(c, "x2", 0f), f(c, "y2", 0f))
                ok = true
            }
            if (!ok) {
                continue
            }
            var fr = c.getAttribute("fill-rule")
            if (fr == null || fr.isEmpty()) {
                fr = c.getAttribute("fillRule")
            }
            if (fr != null && fr.lowercase(Locale.US).contains("evenodd")) {
                p.fillType = Path.FillType.EVEN_ODD
            }
            val fill = colorAttr(c, inherit, "fill")
            val stroke = c.getAttribute("stroke")
            var isStroke = false
            var sc = fill
            if (stroke != null && stroke.isNotEmpty() && "none" != stroke) {
                isStroke = true
                sc = parseColor(stroke, fill)
            } else if ("none" == c.getAttribute("fill")) {
                isStroke = true
            }
            var sw = swInh
            val sws = c.getAttribute("stroke-width")
            if (sws != null && sws.isNotEmpty()) {
                try {
                    sw = sws.replace(Regex("[^0-9.]"), "").toFloat()
                } catch (t: Throwable) {
                    // 继承
                }
            }
            if (!isStroke && "none" == c.getAttribute("fill") &&
                (stroke == null || stroke.isEmpty())
            ) {
                continue
            }
            p.transform(cm)
            var opacity = 1f
            var op = c.getAttribute("opacity")
            if (op == null || op.isEmpty()) {
                op = c.getAttribute("fill-opacity")
            }
            if (op != null && op.isNotEmpty()) {
                try {
                    opacity = op.toFloat()
                } catch (t: Throwable) {
                    // 1
                }
            }
            out.add(
                Shape(
                    p, Palette.withAlpha(sc, (255 * opacity).toInt()),
                    isStroke, sw
                )
            )
        }
    }

    private fun colorAttr(c: Element, inherit: Int, name: String): Int {
        val v = c.getAttribute(name)
        if (v == null || v.isEmpty()) {
            return inherit
        }
        if ("currentColor" == v) {
            return inherit
        }
        return parseColor(v, inherit)
    }

    /** "#RGB" / "#RRGGBB" / "rgb(r,g,b)" / 常用色名 */
    @JvmStatic
    fun parseColor(s: String?, fallback: Int): Int {
        if (s == null) {
            return fallback
        }
        val t = s.trim()
        val hx = Palette.parseHexL(t)
        if (hx != -1L) {
            return hx.toInt()
        }
        if (t.startsWith("rgb(")) {
            val p = t.substring(4).replace(Regex("[^0-9,]"), "").split(",")
            if (p.size >= 3) {
                try {
                    return Color.rgb(
                        p[0].trim().toInt(),
                        p[1].trim().toInt(),
                        p[2].trim().toInt()
                    )
                } catch (e: Throwable) {
                    return fallback
                }
            }
        }
        if (t == "none") {
            return fallback
        }
        val n = t.lowercase(Locale.US)
        if (n == "white") {
            return 0xFFFFFFFF.toInt()
        }
        if (n == "black") {
            return 0xFF000000.toInt()
        }
        if (n == "red") {
            return 0xFFFF0000.toInt()
        }
        if (n == "gray" || n == "grey") {
            return 0xFF808080.toInt()
        }
        return fallback
    }

    private fun f(c: Element, name: String, def: Float): Float {
        val v = c.getAttribute(name)
        if (v == null || v.isEmpty()) {
            return def
        }
        try {
            return v.replace(Regex("[^0-9.\\-]"), "").toFloat()
        } catch (t: Throwable) {
            return def
        }
    }

    private fun parseTransform(tr: String): Matrix {
        val m = Matrix()
        var i = 0
        while (i < tr.length) {
            val a = tr.indexOf('(', i)
            val b = tr.indexOf(')', i)
            if (a < 0 || b < 0) {
                break
            }
            val fn = tr.substring(i, a).trim().lowercase(Locale.US)
            val args = tr.substring(a + 1, b).replace(Regex("[^0-9.\\- ,]"), "")
                .trim().split(Regex("[ ,]+"))
            val v = FloatArray(args.size)
            for (k in args.indices) {
                try {
                    v[k] = args[k].toFloat()
                } catch (t: Throwable) {
                    v[k] = 0f
                }
            }
            val step = Matrix()
            if (fn == "translate") {
                step.setTranslate(v[0], if (v.size > 1) v[1] else 0f)
            } else if (fn == "scale") {
                step.setScale(v[0], if (v.size > 1) v[1] else v[0])
            } else if (fn == "rotate" && v.size >= 3) {
                step.setRotate(v[0], v[1], v[2])
            } else if (fn == "rotate") {
                step.setRotate(v[0])
            } else if (fn == "matrix" && v.size >= 6) {
                step.setValues(
                    floatArrayOf(
                        v[0], v[2], v[4], v[1], v[3], v[5],
                        0f, 0f, 1f
                    )
                )
            }
            m.postConcat(step)
            i = b + 1
        }
        return m
    }

    // ================= 路径数据 =================

    @JvmStatic
    fun parsePath(d: String, p: Path): Boolean {
        try {
            var i = 0
            val n = d.length
            var cmd = ' '
            var cx = 0f
            var cy = 0f
            var sx = 0f
            var sy = 0f
            var lastCx = 0f
            var lastCy = 0f
            while (i < n) {
                val ch = d[i]
                if (ch == ' ' || ch == ',' || ch == '\n' || ch == '\r' || ch == '\t') {
                    i++
                    continue
                }
                if (ch.isLetter()) {
                    cmd = ch
                    i++
                    if (cmd == 'Z' || cmd == 'z') {
                        p.close()
                        cx = sx
                        cy = sy
                    }
                    continue
                }
                when (cmd) {
                    'M' -> {
                        val v = nums(d, 2, i)
                        i = v[2].toInt()
                        cx = v[0]
                        cy = v[1]
                        p.moveTo(cx, cy)
                        sx = cx
                        sy = cy
                        cmd = 'L'
                    }

                    'm' -> {
                        val v = nums(d, 2, i)
                        i = v[2].toInt()
                        cx += v[0]
                        cy += v[1]
                        p.moveTo(cx, cy)
                        sx = cx
                        sy = cy
                        cmd = 'l'
                    }

                    'L' -> {
                        val v = nums(d, 2, i)
                        i = v[2].toInt()
                        cx = v[0]
                        cy = v[1]
                        p.lineTo(cx, cy)
                    }

                    'l' -> {
                        val v = nums(d, 2, i)
                        i = v[2].toInt()
                        cx += v[0]
                        cy += v[1]
                        p.lineTo(cx, cy)
                    }

                    'H' -> {
                        val v = nums(d, 1, i)
                        i = v[1].toInt()
                        cx = v[0]
                        p.lineTo(cx, cy)
                    }

                    'h' -> {
                        val v = nums(d, 1, i)
                        i = v[1].toInt()
                        cx += v[0]
                        p.lineTo(cx, cy)
                    }

                    'V' -> {
                        val v = nums(d, 1, i)
                        i = v[1].toInt()
                        cy = v[0]
                        p.lineTo(cx, cy)
                    }

                    'v' -> {
                        val v = nums(d, 1, i)
                        i = v[1].toInt()
                        cy += v[0]
                        p.lineTo(cx, cy)
                    }

                    'C' -> {
                        val v = nums(d, 6, i)
                        i = v[6].toInt()
                        p.cubicTo(v[0], v[1], v[2], v[3], v[4], v[5])
                        cx = v[4]
                        cy = v[5]
                        lastCx = v[2]
                        lastCy = v[3]
                    }

                    'c' -> {
                        val v = nums(d, 6, i)
                        i = v[6].toInt()
                        p.cubicTo(cx + v[0], cy + v[1], cx + v[2], cy + v[3], cx + v[4], cy + v[5])
                        lastCx = cx + v[2]
                        lastCy = cy + v[3]
                        cx += v[4]
                        cy += v[5]
                    }

                    'S' -> {
                        val v = nums(d, 4, i)
                        i = v[4].toInt()
                        val r1x = 2 * cx - lastCx
                        val r1y = 2 * cy - lastCy
                        p.cubicTo(r1x, r1y, v[0], v[1], v[2], v[3])
                        lastCx = v[0]
                        lastCy = v[1]
                        cx = v[2]
                        cy = v[3]
                    }

                    's' -> {
                        val v = nums(d, 4, i)
                        i = v[4].toInt()
                        val r1x = 2 * cx - lastCx
                        val r1y = 2 * cy - lastCy
                        p.cubicTo(r1x, r1y, cx + v[0], cy + v[1], cx + v[2], cy + v[3])
                        lastCx = cx + v[0]
                        lastCy = cy + v[1]
                        cx += v[2]
                        cy += v[3]
                    }

                    'Q' -> {
                        val v = nums(d, 4, i)
                        i = v[4].toInt()
                        p.quadTo(v[0], v[1], v[2], v[3])
                        lastCx = v[0]
                        lastCy = v[1]
                        cx = v[2]
                        cy = v[3]
                    }

                    'q' -> {
                        val v = nums(d, 4, i)
                        i = v[4].toInt()
                        p.quadTo(cx + v[0], cy + v[1], cx + v[2], cy + v[3])
                        lastCx = cx + v[0]
                        lastCy = cy + v[1]
                        cx += v[2]
                        cy += v[3]
                    }

                    'T' -> {
                        val v = nums(d, 2, i)
                        i = v[2].toInt()
                        val qx = 2 * cx - lastCx
                        val qy = 2 * cy - lastCy
                        p.quadTo(qx, qy, v[0], v[1])
                        lastCx = qx
                        lastCy = qy
                        cx = v[0]
                        cy = v[1]
                    }

                    't' -> {
                        val v = nums(d, 2, i)
                        i = v[2].toInt()
                        val qx = 2 * cx - lastCx
                        val qy = 2 * cy - lastCy
                        p.quadTo(qx, qy, cx + v[0], cy + v[1])
                        lastCx = qx
                        lastCy = qy
                        cx += v[0]
                        cy += v[1]
                    }

                    'A', 'a' -> {
                        val v = nums(d, 7, i)
                        i = v[7].toInt()
                        val rel = cmd == 'a'
                        arcTo(
                            p, cx, cy, v[0], v[1], v[2], v[3] != 0f, v[4] != 0f,
                            if (rel) cx + v[5] else v[5], if (rel) cy + v[6] else v[6]
                        )
                        cx = if (rel) cx + v[5] else v[5]
                        cy = if (rel) cy + v[6] else v[6]
                    }

                    else -> {
                        // 未知指令: 跳过一个数字避免死循环
                        val v = nums(d, 1, i)
                        i = v[1].toInt()
                    }
                }
            }
            return true
        } catch (t: Throwable) {
            return true
        }
    }

    private fun parsePoints(pts: String?, p: Path, close: Boolean): Boolean {
        if (pts == null) {
            return false
        }
        val arr = pts.trim().split(Regex("[ ,]+"))
        val v = ArrayList<Float>()
        for (s in arr) {
            if (s.isEmpty()) {
                continue
            }
            try {
                v.add(s.toFloat())
            } catch (t: Throwable) {
                // 跳过
            }
        }
        if (v.size < 4) {
            return false
        }
        p.moveTo(v[0], v[1])
        var i = 2
        while (i + 1 < v.size) {
            p.lineTo(v[i], v[i + 1])
            i += 2
        }
        if (close) {
            p.close()
        }
        return true
    }

    /** 读 k 个数字, 返回 [v0..vk-1, 新索引] */
    private fun nums(d: String, k: Int, i0: Int): FloatArray {
        val out = FloatArray(k + 1)
        var got = 0
        var i = i0
        val n = d.length
        while (got < k && i < n) {
            val ch = d[i]
            if (ch == ' ' || ch == ',' || ch == '\n' || ch == '\r' || ch == '\t') {
                i++
                continue
            }
            var j = i
            if (ch == '-' || ch == '+') {
                j++
            }
            var dot = false
            while (j < n) {
                val c = d[j]
                if (c in '0'..'9') {
                    j++
                } else if (c == '.' && !dot) {
                    dot = true
                    j++
                } else if ((c == 'e' || c == 'E') && j + 1 < n) {
                    j += if (d[j + 1] == '-' || d[j + 1] == '+') 2 else 1
                } else {
                    break
                }
            }
            if (j == i) {
                break
            }
            try {
                out[got++] = d.substring(i, j).toFloat()
            } catch (t: Throwable) {
                out[got++] = 0f
            }
            i = j
        }
        while (got < k) {
            out[got++] = 0f
        }
        out[k] = i.toFloat()
        return out
    }

    /** SVG 弧 -> 三次贝塞尔近似 (端点参数化) */
    private fun arcTo(
        p: Path, x0: Float, y0: Float, rx0: Float, ry0: Float,
        phiDeg: Float, largeArc: Boolean, sweep: Boolean,
        x1: Float, y1: Float
    ) {
        var rx = rx0
        var ry = ry0
        if (rx == 0f || ry == 0f) {
            p.lineTo(x1, y1)
            return
        }
        val phi = Math.toRadians(phiDeg.toDouble())
        val cosp = Math.cos(phi)
        val sinp = Math.sin(phi)
        val dx = (x0 - x1) / 2.0
        val dy = (y0 - y1) / 2.0
        val x1p = cosp * dx + sinp * dy
        val y1p = -sinp * dx + cosp * dy
        var rx2 = (rx * rx).toDouble()
        var ry2 = (ry * ry).toDouble()
        val lambda = x1p * x1p / rx2 + y1p * y1p / ry2
        if (lambda > 1) {
            val s = Math.sqrt(lambda)
            rx = (rx * s).toFloat()
            ry = (ry * s).toFloat()
            rx2 = (rx * rx).toDouble()
            ry2 = (ry * ry).toDouble()
        }
        val num = rx2 * ry2 - rx2 * y1p * y1p - ry2 * x1p * x1p
        val den = rx2 * y1p * y1p + ry2 * x1p * x1p
        var co = Math.sqrt(Math.max(0.0, num / Math.max(1e-9, den)))
        if (largeArc == sweep) {
            co = -co
        }
        val cxp = co * rx * y1p / ry
        val cyp = -co * ry * x1p / rx
        val cx = cosp * cxp - sinp * cyp + (x0 + x1) / 2.0
        val cy = sinp * cxp + cosp * cyp + (y0 + y1) / 2.0
        val th1 = Math.atan2((y1p - cyp) / ry, (x1p - cxp) / rx)
        val th2 = Math.atan2((-y1p - cyp) / ry, (-x1p - cxp) / rx)
        var dth = th2 - th1
        if (!sweep && dth > 0) {
            dth -= 2 * Math.PI
        } else if (sweep && dth < 0) {
            dth += 2 * Math.PI
        }
        val seg = Math.max(1, Math.ceil(Math.abs(dth) / (Math.PI / 2)).toInt())
        for (i in 1..seg) {
            val a1 = th1 + dth * (i - 1) / seg
            val a2 = th1 + dth * i / seg
            val t = Math.tan((a2 - a1) / 4) * 4.0 / 3.0
            val p1x = cx + rx * (Math.cos(a1) - t * Math.sin(a1)) * cosp -
                    ry * (Math.sin(a1) + t * Math.cos(a1)) * sinp
            val p1y = cy + rx * (Math.cos(a1) - t * Math.sin(a1)) * sinp +
                    ry * (Math.sin(a1) + t * Math.cos(a1)) * cosp
            val p2x = cx + rx * (Math.cos(a2) + t * Math.sin(a2)) * cosp -
                    ry * (Math.sin(a2) - t * Math.cos(a2)) * sinp
            val p2y = cy + rx * (Math.cos(a2) + t * Math.sin(a2)) * sinp +
                    ry * (Math.sin(a2) - t * Math.cos(a2)) * cosp
            val ex = cx + rx * Math.cos(a2) * cosp - ry * Math.sin(a2) * sinp
            val ey = cy + rx * Math.cos(a2) * sinp + ry * Math.sin(a2) * cosp
            p.cubicTo(
                p1x.toFloat(), p1y.toFloat(), p2x.toFloat(), p2y.toFloat(),
                ex.toFloat(), ey.toFloat()
            )
        }
    }

    // ================= 渲染 =================

    /** 把 SVG 画进 (0,0,size,size) 的正方形 (按 viewBox 等比居中) */
    @JvmStatic
    fun draw(c: Canvas, xml: String?, size: Float, defaultColor: Int): Boolean {
        val s = parse(xml, defaultColor) ?: return false
        if (size <= 0 || s.w <= 0 || s.h <= 0) {
            return false
        }
        val k = size / Math.max(s.w, s.h)
        val ox = (size - s.w * k) / 2f
        val oy = (size - s.h * k) / 2f
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        for (i in 0 until s.shapes.size) {
            val sh = s.shapes[i]
            val m = Matrix()
            m.setScale(k, k)
            m.postTranslate(ox, oy)
            val path = Path(sh.path)
            path.transform(m)
            p.style = if (sh.stroke) Paint.Style.STROKE else Paint.Style.FILL
            p.color = sh.color
            p.strokeWidth = if (sh.stroke) Math.max(1f, sh.strokeWidth * k) else 0f
            c.drawPath(path, p)
        }
        return true
    }

    /**
     * v62: 单色强制绘制 —— 所有形状 (含内嵌 fill/stroke 色的描摹路径)
     * 恒用指定色画出。获取前景/创造前景 的描摹 SVG 内嵌 k-means 三色,
     * 旧 draw() 只把 defaultColor 给无色形状 → 前景色不是统一的
     * 前景墨色 (#7FECAD); 现矢量前景 ('v') 恒染墨, 与 文本前景/整图
     * 染墨 (v58) 同语 —— 前景色统一 = 页色底板 + 墨色图形。
     */
    @JvmStatic
    fun drawMono(c: Canvas, xml: String?, size: Float, color: Int): Boolean {
        val s = parse(xml, color) ?: return false
        if (size <= 0 || s.w <= 0 || s.h <= 0) {
            return false
        }
        val k = size / Math.max(s.w, s.h)
        val ox = (size - s.w * k) / 2f
        val oy = (size - s.h * k) / 2f
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        for (i in 0 until s.shapes.size) {
            val sh = s.shapes[i]
            val m = Matrix()
            m.setScale(k, k)
            m.postTranslate(ox, oy)
            val path = Path(sh.path)
            path.transform(m)
            p.style = if (sh.stroke) Paint.Style.STROKE else Paint.Style.FILL
            p.color = color
            p.strokeWidth = if (sh.stroke) Math.max(1f, sh.strokeWidth * k) else 0f
            c.drawPath(path, p)
        }
        return true
    }

    // ================= 位图 -> SVG (创造前景) =================

    /**
     * 位图描摹成 SVG: 边缘洪泛抠底 (容差 46) -> 不透明掩膜 -> 3 色 k-means ->
     * 逐色轮廓 (像素质边链接) -> RDP 简化 -> <path fill-rule="evenodd">。
     * v32: 透明底位图 (透明 PNG/导出图标) alpha 即剪影 —— 透明像素占
     * 比 >= 12% 时直接按 alpha 取前景, 不再边缘洪泛/不再弃贴边块
     * (修 透明png 导入后 "图片无法识别为前景"/挖空主体)。
     */
    @JvmStatic
    fun trace(src: Bitmap?): String? {
        if (src == null) {
            return null
        }
        try {
            val w = src.width
            val h = src.height
            val n = w * h
            val px = IntArray(n)
            src.getPixels(px, 0, w, 0, 0, w, h)
            // v32: alpha 剪影判定 (透明像素采样统计)
            var transN = 0
            for (i in 0 until n) {
                if (px[i] ushr 24 < 40) {
                    transN++
                }
            }
            val alphaCut = transN >= n * 0.12f
            if (alphaCut) {
                return traceAlpha(px, w, h)
            }
            // 抠底 1: 边缘基准色 = 四边像素 众数 (粗量化), 不再取均值 (渐变底亦可剔)
            val hist = IntArray(4096)
            var m = 0
            for (x in 0 until w) {
                for (c in intArrayOf(px[x], px[(h - 1) * w + x])) {
                    if (c ushr 24 < 40) {
                        continue
                    }
                    hist[qkey(c)]++
                    m++
                }
            }
            for (y in 0 until h) {
                for (c in intArrayOf(px[y * w], px[y * w + w - 1])) {
                    if (c ushr 24 < 40) {
                        continue
                    }
                    hist[qkey(c)]++
                    m++
                }
            }
            var br = 0
            var bgc = 0
            var bb = 0
            if (m > 0) {
                var best = 0
                var bestN = -1
                for (k in 0 until 4096) {
                    if (hist[k] > bestN) {
                        bestN = hist[k]
                        best = k
                    }
                }
                br = ((best shr 8) and 0xF) * 17
                bgc = ((best shr 4) and 0xF) * 17
                bb = (best and 0xF) * 17
            }
            // 抠底 2: 自四边洪泛 (入队即标记, 队列容量 = 像素数), 容差 60
            val TOL2 = 60 * 60
            val bgMask = BooleanArray(n)
            val seen = BooleanArray(n)
            val queue = IntArray(n)
            var qh = 0
            var qt = 0
            for (x in 0 until w) {
                qt = push(queue, qt, x, seen)
                qt = push(queue, qt, (h - 1) * w + x, seen)
            }
            for (y in 0 until h) {
                qt = push(queue, qt, y * w, seen)
                qt = push(queue, qt, y * w + w - 1, seen)
            }
            while (qh < qt) {
                val idx = queue[qh++]
                val c = px[idx]
                val isBg: Boolean
                if (c ushr 24 < 40) {
                    isBg = true
                } else {
                    val dr = ((c shr 16) and 0xFF) - br
                    val dg = ((c shr 8) and 0xFF) - bgc
                    val db = (c and 0xFF) - bb
                    isBg = dr * dr + dg * dg + db * db <= TOL2
                }
                if (!isBg) {
                    continue
                }
                bgMask[idx] = true
                val x = idx % w
                val y = idx / w
                if (x > 0) {
                    qt = push(queue, qt, idx - 1, seen)
                }
                if (x < w - 1) {
                    qt = push(queue, qt, idx + 1, seen)
                }
                if (y > 0) {
                    qt = push(queue, qt, idx - w, seen)
                }
                if (y < h - 1) {
                    qt = push(queue, qt, idx + w, seen)
                }
            }
            var fg = BooleanArray(n)
            var fgN = 0
            for (i in 0 until n) {
                if (px[i] ushr 24 >= 120 && !bgMask[i]) {
                    fg[i] = true
                    fgN++
                }
            }
            if (fgN < 12) {
                for (i in 0 until n) {
                    fg[i] = px[i] ushr 24 >= 120
                }
                fgN = count(fg)
                if (fgN < 12) {
                    return null
                }
            }
            // 抠底 3: 只保留 中央主体 -- 不贴四边的连通块 若面积可观, 则丢弃贴边块 (残底)
            fg = keepCentral(fg, w, h)
            fgN = count(fg)
            if (fgN < 12) {
                return null
            }
            return clusterLayers(px, fg, fgN, w, h)
        } catch (t: Throwable) {
            return null
        }
    }

    /** v361: 只描「图案」, 不描底板 —— 应用图标多是「主色圆盘 + 图形」,
     *  整幅描摹出来的前景就是一块实心形 (反馈"生成不了正常的前景")。
     *  这里先取全图主色当底板色, 把与主色接近的像素判为底板剔除, 剩下的
     *  (图形本身) 才描成矢量; 主色块占比过小/过大 (根本不是"底板+图形"
     *  结构) 时返回 null, 交给常规描摹。 */
    @JvmStatic
    fun traceLogo(src: Bitmap?): String? {
        if (src == null) {
            return null
        }
        try {
            val w = src.width
            val h = src.height
            val n = w * h
            val px = IntArray(n)
            src.getPixels(px, 0, w, 0, 0, w, h)
            val hist = IntArray(4096)
            var opaque = 0
            for (i in 0 until n) {
                if (px[i] ushr 24 >= 120) {
                    hist[qkey(px[i])]++
                    opaque++
                }
            }
            if (opaque < 12) {
                return null
            }
            var best = 0
            var bestN = -1
            for (k in 0 until 4096) {
                if (hist[k] > bestN) {
                    bestN = hist[k]
                    best = k
                }
            }
            val br = ((best shr 8) and 0xF) * 17
            val bgc = ((best shr 4) and 0xF) * 17
            val bb = (best and 0xF) * 17
            val tol2 = 72 * 72
            var fg = BooleanArray(n)
            var fgN = 0
            for (i in 0 until n) {
                if (px[i] ushr 24 < 120) {
                    continue
                }
                val dr = ((px[i] shr 16) and 0xFF) - br
                val dg = ((px[i] shr 8) and 0xFF) - bgc
                val db = (px[i] and 0xFF) - bb
                if (dr * dr + dg * dg + db * db > tol2) {
                    fg[i] = true
                    fgN++
                }
            }
            // 图案太少 (纯色底) 或太多 (没有底板结构) 都不走这条
            if (fgN < opaque * 0.04f || fgN > opaque * 0.90f) {
                return null
            }
            fg = keepCentral(fg, w, h)
            fgN = count(fg)
            if (fgN < 18) {
                return null
            }
            return clusterLayers(px, fg, fgN, w, h)
        } catch (t: Throwable) {
            return null
        }
    }

    /** v361: 图标图案 -> PNG (原色, 透明底, 方图居中) —— 不再转矢量,
     *  直接用图标自己的像素当前景。应用图标多是「主色底板 + 图形」:
     *  先把主色块剔掉, 只留图案 (占比过小/过大时退回整枚), 再按图案
     *  包围盒等比缩进方图居中。 */
    @JvmStatic
    fun logoPng(src: Bitmap?, outSize: Int): ByteArray? {
        if (src == null || outSize <= 0) {
            return null
        }
        try {
            val w = src.width
            val h = src.height
            val n = w * h
            val px = IntArray(n)
            src.getPixels(px, 0, w, 0, 0, w, h)
            val hist = IntArray(4096)
            var opaque = 0
            for (i in 0 until n) {
                if (px[i] ushr 24 >= 120) {
                    hist[qkey(px[i])]++
                    opaque++
                }
            }
            if (opaque < 16) {
                return null
            }
            var best = 0
            var bestN = -1
            for (k in 0 until 4096) {
                if (hist[k] > bestN) {
                    bestN = hist[k]
                    best = k
                }
            }
            val br = ((best shr 8) and 0xF) * 17
            val bgc = ((best shr 4) and 0xF) * 17
            val bb = (best and 0xF) * 17
            val tol2 = 72 * 72
            val mask = BooleanArray(n)
            var mn = 0
            for (i in 0 until n) {
                if (px[i] ushr 24 < 120) {
                    continue
                }
                val dr = ((px[i] shr 16) and 0xFF) - br
                val dg = ((px[i] shr 8) and 0xFF) - bgc
                val db = (px[i] and 0xFF) - bb
                if (dr * dr + dg * dg + db * db > tol2) {
                    mask[i] = true
                    mn++
                }
            }
            if (mn < opaque * 0.04f || mn > opaque * 0.92f) {
                // 没有"底板+图形"结构 —— 整枚图标就是图案
                for (i in 0 until n) {
                    mask[i] = px[i] ushr 24 >= 120
                }
                mn = count(mask)
            }
            if (mn < 16) {
                return null
            }
            var x0 = w
            var y0 = h
            var x1 = -1
            var y1 = -1
            for (y in 0 until h) {
                for (x in 0 until w) {
                    if (mask[y * w + x]) {
                        if (x < x0) x0 = x
                        if (x > x1) x1 = x
                        if (y < y0) y0 = y
                        if (y > y1) y1 = y
                    }
                }
            }
            if (x1 < x0 || y1 < y0) {
                return null
            }
            val cw = x1 - x0 + 1
            val ch = y1 - y0 + 1
            val scale = outSize.toFloat() / Math.max(cw, ch)
            val tw = Math.max(1, (cw * scale).toInt())
            val th = Math.max(1, (ch * scale).toInt())
            val ox = (outSize - tw) / 2
            val oy = (outSize - th) / 2
            val buf = IntArray(outSize * outSize)
            for (y in 0 until th) {
                for (x in 0 until tw) {
                    val sx = (x0 + (x + 0.5f) / scale).toInt().coerceIn(0, cw - 1)
                    val sy = (y0 + (y + 0.5f) / scale).toInt().coerceIn(0, ch - 1)
                    val si = sy * w + sx
                    if (mask[si]) {
                        buf[(oy + y) * outSize + (ox + x)] = px[si]
                    }
                }
            }
            val out = Bitmap.createBitmap(outSize, outSize, Bitmap.Config.ARGB_8888)
            out.setPixels(buf, 0, outSize, 0, 0, outSize, outSize)
            val bo = java.io.ByteArrayOutputStream()
            out.compress(Bitmap.CompressFormat.PNG, 100, bo)
            out.recycle()
            return bo.toByteArray()
        } catch (t: Throwable) {
            return null
        }
    }

    /** 透明底描摹 (v32): alpha 即剪影 -> 3 色 k-means -> 逐色轮廓; 贴边
     *  主体不弃 (透明度已定义剪影) */
    private fun traceAlpha(px: IntArray, w: Int, h: Int): String? {
        try {
            val n = w * h
            val fg = BooleanArray(n)
            var fgN = 0
            for (i in 0 until n) {
                if (px[i] ushr 24 >= 120) {
                    fg[i] = true
                    fgN++
                }
            }
            if (fgN < 12) {
                for (i in 0 until n) {
                    fg[i] = px[i] ushr 24 >= 40
                }
                fgN = count(fg)
                if (fgN < 12) {
                    return null
                }
            }
            return clusterLayers(px, fg, fgN, w, h)
        } catch (t: Throwable) {
            return null
        }
    }

    /** 3 色 k-means + 逐色轮廓输出 (trace / traceAlpha 共用) */
    private fun clusterLayers(px: IntArray, fg: BooleanArray, fgN: Int, w: Int, h: Int): String? {
        try {
            val n = w * h
            val K = 3
            val samples = ArrayList<IntArray>()
            val step = Math.max(1, Math.sqrt(fgN / 6000.0).toInt())
            var y = 0
            while (y < h) {
                var x = 0
                while (x < w) {
                    val i = y * w + x
                    if (fg[i]) {
                        samples.add(
                            intArrayOf(
                                (px[i] shr 16) and 0xFF,
                                (px[i] shr 8) and 0xFF, px[i] and 0xFF
                            )
                        )
                    }
                    x += step
                }
                y += step
            }
            val sn = samples.size
            if (sn == 0) {
                return null
            }
            val centers = Array(K) { samples[((it + 0.5) * sn / K).toInt()].clone() }
            val lab = IntArray(sn)
            for (it in 0 until 8) {
                for (s in 0 until sn) {
                    lab[s] = nearest(samples[s], centers)
                }
                val sum = Array(K) { LongArray(3) }
                val cnt = IntArray(K)
                for (s in 0 until sn) {
                    val c = samples[s]
                    val k = lab[s]
                    sum[k][0] += c[0].toLong()
                    sum[k][1] += c[1].toLong()
                    sum[k][2] += c[2].toLong()
                    cnt[k]++
                }
                for (k in 0 until K) {
                    if (cnt[k] > 0) {
                        centers[k] = intArrayOf(
                            (sum[k][0] / cnt[k]).toInt(),
                            (sum[k][1] / cnt[k]).toInt(), (sum[k][2] / cnt[k]).toInt()
                        )
                    }
                }
            }
            val area = IntArray(K)
            val label = IntArray(n)
            for (i in 0 until n) {
                if (!fg[i]) {
                    continue
                }
                val k = nearest(
                    intArrayOf(
                        (px[i] shr 16) and 0xFF, (px[i] shr 8) and 0xFF,
                        px[i] and 0xFF
                    ), centers
                )
                label[i] = k
                area[k]++
            }
            val order = Array(K) { it }
            java.util.Arrays.sort(order, Comparator { a, b -> area[b] - area[a] })
            val sb = StringBuilder()
            sb.append("<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 ")
                .append(w).append(' ').append(h).append("\">")
            // 第 0 层 = 全主体剪影 (主色)
            appendLayer(sb, fg, w, h, centers[order[0]])
            for (oi in 1 until K) {
                val k = order[oi]
                if (area[k] < fgN * 0.03) {
                    continue
                }
                val mk = BooleanArray(n)
                for (i in 0 until n) {
                    mk[i] = fg[i] && label[i] == k
                }
                appendLayer(sb, mk, w, h, centers[k])
            }
            sb.append("</svg>")
            // v361: 上限从 60k 抬到 240k —— 逐像素轮廓的 <path> 很长,
            // 细节图标 (整圆底 + 弧线 + 抗锯齿边) 在 96px 下轻易破 60k,
            // 结果被整条丢弃, 反馈"图标前景无法生成"; 真要再大由调用方
            // 降分辨率重试 (AppGridView.createForeground)
            return if (sb.length > 240000) null else sb.toString()
        } catch (t: Throwable) {
            return null
        }
    }

    private fun qkey(c: Int): Int =
        ((c shr 20) and 0xF) shl 8 or ((c shr 12) and 0xF) shl 4 or ((c shr 4) and 0xF)

    private fun push(q: IntArray, qt0: Int, idx: Int, mask: BooleanArray): Int {
        var qt = qt0
        if (mask[idx]) {
            return qt
        }
        mask[idx] = true     // 入队即标记 (队列容量恒够)
        q[qt++] = idx
        return qt
    }

    private fun count(m: BooleanArray): Int {
        var n = 0
        for (b in m) {
            if (b) {
                n++
            }
        }
        return n
    }

    /**
     * 只保留中央主体: 4 邻域连通块标记; 若存在 不贴边 且 面积 >= 总面积 8% 的块,
     * 则丢弃所有贴边块 (残底 / 边框), 否则全部保留。
     */
    fun keepCentral(fg: BooleanArray, w: Int, h: Int): BooleanArray {
        val n = w * h
        val comp = IntArray(n)
        java.util.Arrays.fill(comp, -1)
        val sizes = ArrayList<Int>()
        val touches = ArrayList<Boolean>()
        val queue = IntArray(n)
        for (s in 0 until n) {
            if (!fg[s] || comp[s] >= 0) {
                continue
            }
            val id = sizes.size
            var qh = 0
            var qt = 0
            queue[qt++] = s
            comp[s] = id
            var size = 0
            var touch = false
            while (qh < qt) {
                val idx = queue[qh++]
                size++
                val x = idx % w
                val y = idx / w
                if (x == 0 || y == 0 || x == w - 1 || y == h - 1) {
                    touch = true
                }
                if (x > 0 && fg[idx - 1] && comp[idx - 1] < 0) {
                    comp[idx - 1] = id
                    queue[qt++] = idx - 1
                }
                if (x < w - 1 && fg[idx + 1] && comp[idx + 1] < 0) {
                    comp[idx + 1] = id
                    queue[qt++] = idx + 1
                }
                if (y > 0 && fg[idx - w] && comp[idx - w] < 0) {
                    comp[idx - w] = id
                    queue[qt++] = idx - w
                }
                if (y < h - 1 && fg[idx + w] && comp[idx + w] < 0) {
                    comp[idx + w] = id
                    queue[qt++] = idx + w
                }
            }
            sizes.add(size)
            touches.add(touch)
        }
        var total = 0
        for (sz in sizes) {
            total += sz
        }
        var hasCentral = false
        for (i in sizes.indices) {
            if (!touches[i] && sizes[i] >= total * 0.08) {
                hasCentral = true
                break
            }
        }
        if (!hasCentral) {
            return fg
        }
        // 丢弃碎屑 (面积 < 0.4% 的碎块)
        val minKeep = Math.max(6, (total * 0.004).toInt())
        val out = BooleanArray(n)
        for (i in 0 until n) {
            val c = comp[i]
            if (c >= 0 && !touches[c] && sizes[c] >= minKeep) {
                out[i] = true
            }
        }
        return out
    }

    private fun nearest(c: IntArray, centers: Array<IntArray>): Int {
        var best = 0
        var bd = Long.MAX_VALUE
        for (k in centers.indices) {
            val dr = (c[0] - centers[k][0]).toLong()
            val dg = (c[1] - centers[k][1]).toLong()
            val db = (c[2] - centers[k][2]).toLong()
            val d = dr * dr + dg * dg + db * db
            if (d < bd) {
                bd = d
                best = k
            }
        }
        return best
    }

    private fun appendLayer(sb: StringBuilder, mask: BooleanArray, w: Int, h: Int, rgb: IntArray) {
        val loops = contours(mask, w, h)
        if (loops.isEmpty()) {
            return
        }
        sb.append("<path fill=\"#")
            .append(String.format("%02X%02X%02X", rgb[0], rgb[1], rgb[2]))
            .append("\" fill-rule=\"evenodd\" d=\"")
        for (loop in loops) {
            sb.append('M').append(fmt(loop[0])).append(' ').append(fmt(loop[1]))
            var i = 2
            while (i + 1 < loop.size) {
                sb.append('L').append(fmt(loop[i])).append(' ').append(fmt(loop[i + 1]))
                i += 2
            }
            sb.append("Z")
        }
        sb.append("\"/>")
    }

    private fun fmt(v: Float): String {
        var s = String.format(Locale.US, "%.1f", v)
        if (s.endsWith(".0")) {
            s = s.substring(0, s.length - 2)
        }
        return s
    }

    /** 像素边界轮廓: 前景像素四边 (邻接背景) 的有向边链接成闭合环 */
    private fun contours(mask: BooleanArray, w: Int, h: Int): ArrayList<FloatArray> {
        val out = ArrayList<FloatArray>()
        val stride = w + 1
        val starts = HashMap<Long, ArrayList<LongArray>>()
        for (y in 0 until h) {
            for (x in 0 until w) {
                if (!mask[y * w + x]) {
                    continue
                }
                // 顶边: (x,y)->(x+1,y) 若上邻为背景
                if (y == 0 || !mask[(y - 1) * w + x]) {
                    addEdge(starts, x.toLong(), y.toLong(), (x + 1).toLong(), y.toLong(), stride)
                }
                if (x == w - 1 || !mask[y * w + x + 1]) {
                    addEdge(starts, (x + 1).toLong(), y.toLong(), (x + 1).toLong(), (y + 1).toLong(), stride)
                }
                if (y == h - 1 || !mask[(y + 1) * w + x]) {
                    addEdge(starts, (x + 1).toLong(), (y + 1).toLong(), x.toLong(), (y + 1).toLong(), stride)
                }
                if (x == 0 || !mask[y * w + x - 1]) {
                    addEdge(starts, x.toLong(), (y + 1).toLong(), x.toLong(), y.toLong(), stride)
                }
            }
        }
        // 链接
        for (e in ArrayList(starts.entries)) {
            while (e.value.isNotEmpty()) {
                val first = e.value.removeAt(e.value.size - 1)
                val sx = first[0]
                val sy = first[1]
                var loop = FloatArray(512)
                var len = 0
                loop = put(loop, len++, sx)
                loop = put(loop, len++, sy)
                var cx = sx
                var cy = sy
                var dx = (first[2] - first[0]).toInt()
                var dy = (first[3] - first[1]).toInt()
                var nx = first[2]
                var ny = first[3]
                var guard = 0
                while (guard++ < 200000) {
                    cx = nx
                    cy = ny
                    if (cx == sx && cy == sy) {
                        break
                    }
                    if (len + 2 >= loop.size) {
                        val b = FloatArray(loop.size * 2)
                        System.arraycopy(loop, 0, b, 0, len)
                        loop = b
                    }
                    loop = put(loop, len++, cx)
                    loop = put(loop, len++, cy)
                    val key = cy * stride + cx
                    val cands = starts[key]
                    if (cands == null || cands.isEmpty()) {
                        break
                    }
                    var pick = 0
                    if (cands.size > 1) {
                        var bestCross = Long.MIN_VALUE
                        for (i in cands.indices) {
                            val cd = cands[i]
                            val cross = dx.toLong() * (cd[3] - cd[1]) -
                                    dy.toLong() * (cd[2] - cd[0])
                            if (cross > bestCross) {
                                bestCross = cross
                                pick = i
                            }
                        }
                    }
                    val nxt = cands.removeAt(pick)
                    if (cands.isEmpty()) {
                        starts.remove(key)
                    }
                    dx = (nxt[2] - nxt[0]).toInt()
                    dy = (nxt[3] - nxt[1]).toInt()
                    nx = nxt[2]
                    ny = nxt[3]
                }
                var loopF = FloatArray(len)
                System.arraycopy(loop, 0, loopF, 0, len)
                loopF = simplify(loopF, 0.85f)
                if (loopF.size >= 8) {
                    out.add(loopF)
                }
            }
        }
        return out
    }

    private fun put(a: FloatArray, i: Int, v: Long): FloatArray {
        a[i] = v.toFloat()
        return a
    }

    private fun addEdge(
        starts: HashMap<Long, ArrayList<LongArray>>,
        x0: Long, y0: Long, x1: Long, y1: Long, stride: Int
    ) {
        val key = y0 * stride + x0
        var l = starts[key]
        if (l == null) {
            l = ArrayList(2)
            starts[key] = l
        }
        l.add(longArrayOf(x0, y0, x1, y1))
    }

    /** Douglas-Peucker (闭合环: 以首点为锚拆两段) */
    private fun simplify(pts: FloatArray, eps: Float): FloatArray {
        val n = pts.size / 2
        if (n <= 4) {
            return pts
        }
        val keep = BooleanArray(n)
        keep[0] = true
        keep[n - 1] = true
        rdp(pts, keep, 0, n - 1, eps)
        var cnt = 0
        for (i in 0 until n) {
            if (keep[i]) {
                cnt++
            }
        }
        val out = FloatArray(cnt * 2)
        var o = 0
        for (i in 0 until n) {
            if (keep[i]) {
                out[o++] = pts[i * 2]
                out[o++] = pts[i * 2 + 1]
            }
        }
        return out
    }

    private fun rdp(pts: FloatArray, keep: BooleanArray, a: Int, b: Int, eps: Float) {
        if (b <= a + 1) {
            return
        }
        val ax = pts[a * 2]
        val ay = pts[a * 2 + 1]
        val bx = pts[b * 2]
        val by = pts[b * 2 + 1]
        val dx = bx - ax
        val dy = by - ay
        val len2 = dx * dx + dy * dy
        var best = -1f
        var bi = -1
        for (i in a + 1 until b) {
            val px = pts[i * 2] - ax
            val py = pts[i * 2 + 1] - ay
            val d: Float
            if (len2 < 1e-6) {
                d = Math.hypot(px.toDouble(), py.toDouble()).toFloat()
            } else {
                var t = (px * dx + py * dy) / len2
                if (t < 0) {
                    t = 0f
                } else if (t > 1) {
                    t = 1f
                }
                d = Math.hypot((px - dx * t).toDouble(), (py - dy * t).toDouble()).toFloat()
            }
            if (d > best) {
                best = d
                bi = i
            }
        }
        if (best > eps && bi > 0) {
            keep[bi] = true
            rdp(pts, keep, a, bi, eps)
            rdp(pts, keep, bi, b, eps)
        }
    }

    // ================= 文本前景 =================


    /** 前景存储前缀: v 描摹 / s 云端 / t 文本 */
    @JvmStatic
    fun encode(kind: Char, body: String?): String = "$kind:$body"
}
