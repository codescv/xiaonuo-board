package dev.xiaonuoboard.app.writing

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import java.io.ByteArrayInputStream
import java.util.Locale
import javax.xml.parsers.DocumentBuilderFactory
import org.w3c.dom.Element
import org.w3c.dom.Node
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Lightweight, zero-dependency SVG parser & renderer for flat-color E-Ink illustrations bundled in
 * writing packs (`.svg`). Supports `<svg viewBox>`, `<g transform>`, `<path>`, `<circle>`,
 * `<ellipse>`, `<rect>`, `<line>`, `<polygon>`, `<polyline>`, plus `fill`, `stroke`, `stroke-width`,
 * `stroke-linecap`, `stroke-linejoin`, `opacity`.
 *
 * The XML/geometry parsing ([parse]) is pure JVM so every bundled SVG is verified by unit tests.
 */
object SimpleSvgRenderer {

    data class Style(
        val fill: Int? = 0xFF000000.toInt(),
        val stroke: Int? = null,
        val strokeWidth: Float = 1f,
        val lineCap: String = "butt",
        val lineJoin: String = "miter",
        val opacity: Float = 1f,
    )

    sealed interface Shape {
        val style: Style
        val translateX: Float
        val translateY: Float
        val scaleX: Float
        val scaleY: Float
        val rotateDeg: Float
        val rotateCx: Float
        val rotateCy: Float
    }

    data class PathShape(
        val d: String,
        override val style: Style,
        override val translateX: Float = 0f,
        override val translateY: Float = 0f,
        override val scaleX: Float = 1f,
        override val scaleY: Float = 1f,
        override val rotateDeg: Float = 0f,
        override val rotateCx: Float = 0f,
        override val rotateCy: Float = 0f,
    ) : Shape

    data class CircleShape(
        val cx: Float,
        val cy: Float,
        val r: Float,
        override val style: Style,
        override val translateX: Float = 0f,
        override val translateY: Float = 0f,
        override val scaleX: Float = 1f,
        override val scaleY: Float = 1f,
        override val rotateDeg: Float = 0f,
        override val rotateCx: Float = 0f,
        override val rotateCy: Float = 0f,
    ) : Shape

    data class EllipseShape(
        val cx: Float,
        val cy: Float,
        val rx: Float,
        val ry: Float,
        override val style: Style,
        override val translateX: Float = 0f,
        override val translateY: Float = 0f,
        override val scaleX: Float = 1f,
        override val scaleY: Float = 1f,
        override val rotateDeg: Float = 0f,
        override val rotateCx: Float = 0f,
        override val rotateCy: Float = 0f,
    ) : Shape

    data class RectShape(
        val x: Float,
        val y: Float,
        val w: Float,
        val h: Float,
        val rx: Float,
        val ry: Float,
        override val style: Style,
        override val translateX: Float = 0f,
        override val translateY: Float = 0f,
        override val scaleX: Float = 1f,
        override val scaleY: Float = 1f,
        override val rotateDeg: Float = 0f,
        override val rotateCx: Float = 0f,
        override val rotateCy: Float = 0f,
    ) : Shape

    data class LineShape(
        val x1: Float,
        val y1: Float,
        val x2: Float,
        val y2: Float,
        override val style: Style,
        override val translateX: Float = 0f,
        override val translateY: Float = 0f,
        override val scaleX: Float = 1f,
        override val scaleY: Float = 1f,
        override val rotateDeg: Float = 0f,
        override val rotateCx: Float = 0f,
        override val rotateCy: Float = 0f,
    ) : Shape

    data class PolyShape(
        val points: List<Pair<Float, Float>>,
        val closed: Boolean,
        override val style: Style,
        override val translateX: Float = 0f,
        override val translateY: Float = 0f,
        override val scaleX: Float = 1f,
        override val scaleY: Float = 1f,
        override val rotateDeg: Float = 0f,
        override val rotateCx: Float = 0f,
        override val rotateCy: Float = 0f,
    ) : Shape

    data class SvgDocument(
        val viewMinX: Float,
        val viewMinY: Float,
        val viewWidth: Float,
        val viewHeight: Float,
        val shapes: List<Shape>,
    )

    private data class Transform(
        val tx: Float = 0f,
        val ty: Float = 0f,
        val sx: Float = 1f,
        val sy: Float = 1f,
        val rot: Float = 0f,
        val rcx: Float = 0f,
        val rcy: Float = 0f,
    )

    /** Pure-JVM XML parser for a standalone SVG string. */
    fun parse(svgText: String): SvgDocument {
        val factory = DocumentBuilderFactory.newInstance().apply {
            // Hardened XML parsing: disallow external entities / DTDs for untrusted imported packs.
            runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
            runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
            runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
            isExpandEntityReferences = false
        }
        val doc = factory.newDocumentBuilder().parse(ByteArrayInputStream(svgText.toByteArray(Charsets.UTF_8)))
        val root = doc.documentElement
        var vx = 0f
        var vy = 0f
        var vw = root.getAttribute("width").toFloatLen(140f)
        var vh = root.getAttribute("height").toFloatLen(140f)
        val vb = root.getAttribute("viewBox").trim()
        if (vb.isNotEmpty()) {
            val nums = parseNumbers(vb)
            if (nums.size >= 4 && nums[2] > 0f && nums[3] > 0f) {
                vx = nums[0]; vy = nums[1]; vw = nums[2]; vh = nums[3]
            }
        }
        val shapes = ArrayList<Shape>()
        walk(root, Style(), Transform(), shapes)
        return SvgDocument(vx, vy, vw, vh, shapes)
    }

    private fun walk(el: Element, inherited: Style, parentTf: Transform, out: MutableList<Shape>) {
        val style = mergeStyle(el, inherited)
        val tf = combineTransform(parentTf, parseTransform(el.getAttribute("transform")))
        when (el.tagName.lowercase(Locale.US)) {
            "path" -> {
                val d = el.getAttribute("d")
                if (d.isNotBlank()) out += PathShape(d, style, tf.tx, tf.ty, tf.sx, tf.sy, tf.rot, tf.rcx, tf.rcy)
            }
            "circle" -> {
                val r = el.getAttribute("r").toFloatLen(0f)
                if (r > 0f) {
                    out += CircleShape(
                        el.getAttribute("cx").toFloatLen(0f),
                        el.getAttribute("cy").toFloatLen(0f),
                        r,
                        style,
                        tf.tx, tf.ty, tf.sx, tf.sy, tf.rot, tf.rcx, tf.rcy,
                    )
                }
            }
            "ellipse" -> {
                val rx = el.getAttribute("rx").toFloatLen(0f)
                val ry = el.getAttribute("ry").toFloatLen(0f)
                if (rx > 0f && ry > 0f) {
                    out += EllipseShape(
                        el.getAttribute("cx").toFloatLen(0f),
                        el.getAttribute("cy").toFloatLen(0f),
                        rx, ry,
                        style,
                        tf.tx, tf.ty, tf.sx, tf.sy, tf.rot, tf.rcx, tf.rcy,
                    )
                }
            }
            "rect" -> {
                val w = el.getAttribute("width").toFloatLen(0f)
                val h = el.getAttribute("height").toFloatLen(0f)
                if (w > 0f && h > 0f) {
                    val rx = el.getAttribute("rx").toFloatLen(0f)
                    val ry = el.getAttribute("ry").toFloatLen(rx)
                    out += RectShape(
                        el.getAttribute("x").toFloatLen(0f),
                        el.getAttribute("y").toFloatLen(0f),
                        w, h, rx, ry,
                        style,
                        tf.tx, tf.ty, tf.sx, tf.sy, tf.rot, tf.rcx, tf.rcy,
                    )
                }
            }
            "line" -> {
                out += LineShape(
                    el.getAttribute("x1").toFloatLen(0f),
                    el.getAttribute("y1").toFloatLen(0f),
                    el.getAttribute("x2").toFloatLen(0f),
                    el.getAttribute("y2").toFloatLen(0f),
                    style,
                    tf.tx, tf.ty, tf.sx, tf.sy, tf.rot, tf.rcx, tf.rcy,
                )
            }
            "polygon", "polyline" -> {
                val nums = parseNumbers(el.getAttribute("points"))
                val pts = ArrayList<Pair<Float, Float>>(nums.size / 2)
                var i = 0
                while (i + 1 < nums.size) {
                    pts += nums[i] to nums[i + 1]
                    i += 2
                }
                if (pts.size >= 2) {
                    out += PolyShape(
                        pts,
                        closed = el.tagName.equals("polygon", ignoreCase = true),
                        style = style,
                        translateX = tf.tx, translateY = tf.ty, scaleX = tf.sx, scaleY = tf.sy,
                        rotateDeg = tf.rot, rotateCx = tf.rcx, rotateCy = tf.rcy,
                    )
                }
            }
            "svg", "g" -> {
                val children = el.childNodes
                for (i in 0 until children.length) {
                    val n = children.item(i)
                    if (n.nodeType == Node.ELEMENT_NODE) walk(n as Element, style, tf, out)
                }
            }
        }
    }

    private fun mergeStyle(el: Element, base: Style): Style {
        val styleAttr = el.getAttribute("style")
        val css = if (styleAttr.isNotBlank()) {
            styleAttr.split(';').mapNotNull { kv ->
                val idx = kv.indexOf(':')
                if (idx <= 0) null else kv.substring(0, idx).trim().lowercase(Locale.US) to kv.substring(idx + 1).trim()
            }.toMap()
        } else {
            emptyMap()
        }
        fun attr(name: String): String = el.getAttribute(name).ifBlank { css[name].orEmpty() }.trim()

        val fillRaw = attr("fill")
        val fill = when {
            fillRaw.isEmpty() -> base.fill
            fillRaw.equals("none", ignoreCase = true) -> null
            else -> parseColor(fillRaw) ?: base.fill
        }
        val strokeRaw = attr("stroke")
        val stroke = when {
            strokeRaw.isEmpty() -> base.stroke
            strokeRaw.equals("none", ignoreCase = true) -> null
            else -> parseColor(strokeRaw) ?: base.stroke
        }
        val swRaw = attr("stroke-width")
        val sw = if (swRaw.isNotEmpty()) swRaw.toFloatLen(base.strokeWidth) else base.strokeWidth
        val cap = attr("stroke-linecap").ifEmpty { base.lineCap }
        val join = attr("stroke-linejoin").ifEmpty { base.lineJoin }
        val opRaw = attr("opacity")
        val op = if (opRaw.isNotEmpty()) (opRaw.toFloatOrNull() ?: 1f).coerceIn(0f, 1f) * base.opacity else base.opacity
        return Style(fill = fill, stroke = stroke, strokeWidth = sw, lineCap = cap, lineJoin = join, opacity = op)
    }

    private fun parseTransform(raw: String): Transform {
        if (raw.isBlank()) return Transform()
        var tx = 0f; var ty = 0f; var sx = 1f; var sy = 1f; var rot = 0f; var rcx = 0f; var rcy = 0f
        val regex = Regex("([a-zA-Z]+)\\(([^)]*)\\)")
        for (m in regex.findAll(raw)) {
            val fn = m.groupValues[1].lowercase(Locale.US)
            val nums = parseNumbers(m.groupValues[2])
            when (fn) {
                "translate" -> {
                    tx += nums.getOrElse(0) { 0f }
                    ty += nums.getOrElse(1) { 0f }
                }
                "scale" -> {
                    val x = nums.getOrElse(0) { 1f }
                    sx *= x
                    sy *= nums.getOrElse(1) { x }
                }
                "rotate" -> {
                    rot += nums.getOrElse(0) { 0f }
                    if (nums.size >= 3) {
                        rcx = nums[1]; rcy = nums[2]
                    }
                }
            }
        }
        return Transform(tx, ty, sx, sy, rot, rcx, rcy)
    }

    private fun combineTransform(parent: Transform, child: Transform): Transform = Transform(
        tx = parent.tx + child.tx * parent.sx,
        ty = parent.ty + child.ty * parent.sy,
        sx = parent.sx * child.sx,
        sy = parent.sy * child.sy,
        rot = parent.rot + child.rot,
        rcx = if (child.rot != 0f) child.rcx else parent.rcx,
        rcy = if (child.rot != 0f) child.rcy else parent.rcy,
    )

    internal fun parseColor(raw: String): Int? {
        val s = raw.trim().lowercase(Locale.US)
        if (s.startsWith("#")) {
            val hex = s.substring(1)
            val rgb = when (hex.length) {
                3 -> {
                    val r = hex[0].digitToIntOrNull(16) ?: return null
                    val g = hex[1].digitToIntOrNull(16) ?: return null
                    val b = hex[2].digitToIntOrNull(16) ?: return null
                    (0xFF shl 24) or ((r * 17) shl 16) or ((g * 17) shl 8) or (b * 17)
                }
                6 -> {
                    val v = hex.toLongOrNull(16) ?: return null
                    (0xFF000000L or v).toInt()
                }
                8 -> hex.toLongOrNull(16)?.toInt() ?: return null
                else -> null
            }
            return rgb
        }
        return NAMED_COLORS[s]
    }

    private val NAMED_COLORS = mapOf(
        "black" to 0xFF000000.toInt(),
        "white" to 0xFFFFFFFF.toInt(),
        "red" to 0xFFE52421.toInt(),
        "green" to 0xFF2EAD3E.toInt(),
        "blue" to 0xFF1E88E5.toInt(),
        "yellow" to 0xFFFFD600.toInt(),
        "orange" to 0xFFFF8F00.toInt(),
        "purple" to 0xFF8E24AA.toInt(),
        "pink" to 0xFFF06292.toInt(),
        "brown" to 0xFF7B4B2A.toInt(),
        "gray" to 0xFF888888.toInt(),
        "grey" to 0xFF888888.toInt(),
        "cyan" to 0xFF00ACC1.toInt(),
    )

    private fun String.toFloatLen(default: Float): Float =
        trim().removeSuffix("px").removeSuffix("pt").toFloatOrNull() ?: default

    private val NUM_REGEX = Regex("[-+]?(?:\\d+\\.?\\d*|\\.\\d+)(?:[eE][-+]?\\d+)?")

    internal fun parseNumbers(s: String): List<Float> =
        NUM_REGEX.findAll(s).mapNotNull { it.value.toFloatOrNull() }.toList()

    /** Renders [doc] into [dst] on an Android [Canvas], preserving aspect ratio centered inside [dst]. */
    fun draw(doc: SvgDocument, canvas: Canvas, dst: RectF) {
        if (doc.viewWidth <= 0f || doc.viewHeight <= 0f) return
        val scale = minOf(dst.width() / doc.viewWidth, dst.height() / doc.viewHeight)
        val dx = dst.left + (dst.width() - doc.viewWidth * scale) / 2f - doc.viewMinX * scale
        val dy = dst.top + (dst.height() - doc.viewHeight * scale) / 2f - doc.viewMinY * scale

        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }

        canvas.save()
        canvas.translate(dx, dy)
        canvas.scale(scale, scale)
        for (shape in doc.shapes) {
            val hasTf = shape.translateX != 0f || shape.translateY != 0f ||
                shape.scaleX != 1f || shape.scaleY != 1f || shape.rotateDeg != 0f
            if (hasTf) {
                canvas.save()
                canvas.translate(shape.translateX, shape.translateY)
                if (shape.rotateDeg != 0f) canvas.rotate(shape.rotateDeg, shape.rotateCx, shape.rotateCy)
                if (shape.scaleX != 1f || shape.scaleY != 1f) canvas.scale(shape.scaleX, shape.scaleY)
            }
            val st = shape.style
            val alpha = (st.opacity * 255f).toInt().coerceIn(0, 255)
            val path = toAndroidPath(shape)
            if (st.fill != null && shape !is LineShape) {
                fillPaint.color = st.fill
                fillPaint.alpha = (Color.alpha(st.fill) * alpha) / 255
                canvas.drawPath(path, fillPaint)
            }
            if (st.stroke != null && st.strokeWidth > 0f) {
                strokePaint.color = st.stroke
                strokePaint.alpha = (Color.alpha(st.stroke) * alpha) / 255
                strokePaint.strokeWidth = st.strokeWidth
                strokePaint.strokeCap = when (st.lineCap.lowercase(Locale.US)) {
                    "round" -> Paint.Cap.ROUND
                    "square" -> Paint.Cap.SQUARE
                    else -> Paint.Cap.BUTT
                }
                strokePaint.strokeJoin = when (st.lineJoin.lowercase(Locale.US)) {
                    "round" -> Paint.Join.ROUND
                    "bevel" -> Paint.Join.BEVEL
                    else -> Paint.Join.MITER
                }
                canvas.drawPath(path, strokePaint)
            }
            if (hasTf) canvas.restore()
        }
        canvas.restore()
    }

    /** Rasterizes an SVG string into a crisp ARGB_8888 [Bitmap] of size [widthPx] × [heightPx]. */
    fun renderToBitmap(svgText: String, widthPx: Int, heightPx: Int): Bitmap {
        val doc = parse(svgText)
        val bmp = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
        draw(doc, Canvas(bmp), RectF(0f, 0f, widthPx.toFloat(), heightPx.toFloat()))
        return bmp
    }

    private fun toAndroidPath(shape: Shape): Path = when (shape) {
        is PathShape -> parsePathData(shape.d)
        is CircleShape -> Path().apply { addCircle(shape.cx, shape.cy, shape.r, Path.Direction.CW) }
        is EllipseShape -> Path().apply {
            addOval(RectF(shape.cx - shape.rx, shape.cy - shape.ry, shape.cx + shape.rx, shape.cy + shape.ry), Path.Direction.CW)
        }
        is RectShape -> Path().apply {
            val r = RectF(shape.x, shape.y, shape.x + shape.w, shape.y + shape.h)
            if (shape.rx > 0f || shape.ry > 0f) addRoundRect(r, shape.rx, shape.ry, Path.Direction.CW)
            else addRect(r, Path.Direction.CW)
        }
        is LineShape -> Path().apply { moveTo(shape.x1, shape.y1); lineTo(shape.x2, shape.y2) }
        is PolyShape -> Path().apply {
            moveTo(shape.points[0].first, shape.points[0].second)
            for (i in 1 until shape.points.size) lineTo(shape.points[i].first, shape.points[i].second)
            if (shape.closed) close()
        }
    }

    private val PATH_TOKEN_REGEX = Regex("[MmLlHhVvCcSsQqTtAaZz]|[-+]?(?:\\d+\\.?\\d*|\\.\\d+)(?:[eE][-+]?\\d+)?")

    /** Parses standard SVG `d` path commands into an Android [Path]. */
    internal fun parsePathData(d: String): Path {
        val path = Path()
        val tokens = PATH_TOKEN_REGEX.findAll(d).map { it.value }.toList()
        var i = 0
        var cmd = ' '
        var cx = 0f; var cy = 0f
        var sx = 0f; var sy = 0f
        var lastCtrlX = 0f; var lastCtrlY = 0f
        var lastCmd = ' '

        fun hasNum(): Boolean = i < tokens.size && !(tokens[i].length == 1 && tokens[i][0].isLetter())
        fun nextNum(): Float = if (i < tokens.size) tokens[i++].toFloatOrNull() ?: 0f else 0f

        while (i < tokens.size) {
            val tok = tokens[i]
            if (tok.length == 1 && tok[0].isLetter()) {
                cmd = tok[0]
                i++
            } else if (cmd == ' ') {
                i++
                continue
            }
            when (cmd) {
                'M', 'm' -> {
                    var first = true
                    while (hasNum()) {
                        val x = nextNum() + if (cmd == 'm') cx else 0f
                        val y = nextNum() + if (cmd == 'm') cy else 0f
                        if (first) {
                            path.moveTo(x, y); sx = x; sy = y; first = false
                        } else {
                            path.lineTo(x, y)
                        }
                        cx = x; cy = y
                    }
                    lastCmd = cmd
                    cmd = if (cmd == 'M') 'L' else 'l'
                }
                'L', 'l' -> {
                    while (hasNum()) {
                        val x = nextNum() + if (cmd == 'l') cx else 0f
                        val y = nextNum() + if (cmd == 'l') cy else 0f
                        path.lineTo(x, y); cx = x; cy = y
                    }
                    lastCmd = cmd
                }
                'H', 'h' -> {
                    while (hasNum()) {
                        val x = nextNum() + if (cmd == 'h') cx else 0f
                        path.lineTo(x, cy); cx = x
                    }
                    lastCmd = cmd
                }
                'V', 'v' -> {
                    while (hasNum()) {
                        val y = nextNum() + if (cmd == 'v') cy else 0f
                        path.lineTo(cx, y); cy = y
                    }
                    lastCmd = cmd
                }
                'C', 'c' -> {
                    while (hasNum()) {
                        val bx = if (cmd == 'c') cx else 0f
                        val by = if (cmd == 'c') cy else 0f
                        val x1 = nextNum() + bx; val y1 = nextNum() + by
                        val x2 = nextNum() + bx; val y2 = nextNum() + by
                        val x = nextNum() + bx; val y = nextNum() + by
                        path.cubicTo(x1, y1, x2, y2, x, y)
                        lastCtrlX = x2; lastCtrlY = y2; cx = x; cy = y
                    }
                    lastCmd = cmd
                }
                'S', 's' -> {
                    while (hasNum()) {
                        val bx = if (cmd == 's') cx else 0f
                        val by = if (cmd == 's') cy else 0f
                        val x1 = if (lastCmd in "CcSs") 2f * cx - lastCtrlX else cx
                        val y1 = if (lastCmd in "CcSs") 2f * cy - lastCtrlY else cy
                        val x2 = nextNum() + bx; val y2 = nextNum() + by
                        val x = nextNum() + bx; val y = nextNum() + by
                        path.cubicTo(x1, y1, x2, y2, x, y)
                        lastCtrlX = x2; lastCtrlY = y2; cx = x; cy = y
                        lastCmd = cmd
                    }
                }
                'Q', 'q' -> {
                    while (hasNum()) {
                        val bx = if (cmd == 'q') cx else 0f
                        val by = if (cmd == 'q') cy else 0f
                        val x1 = nextNum() + bx; val y1 = nextNum() + by
                        val x = nextNum() + bx; val y = nextNum() + by
                        path.quadTo(x1, y1, x, y)
                        lastCtrlX = x1; lastCtrlY = y1; cx = x; cy = y
                    }
                    lastCmd = cmd
                }
                'T', 't' -> {
                    while (hasNum()) {
                        val bx = if (cmd == 't') cx else 0f
                        val by = if (cmd == 't') cy else 0f
                        val x1 = if (lastCmd in "QqTt") 2f * cx - lastCtrlX else cx
                        val y1 = if (lastCmd in "QqTt") 2f * cy - lastCtrlY else cy
                        val x = nextNum() + bx; val y = nextNum() + by
                        path.quadTo(x1, y1, x, y)
                        lastCtrlX = x1; lastCtrlY = y1; cx = x; cy = y
                        lastCmd = cmd
                    }
                }
                'A', 'a' -> {
                    while (hasNum()) {
                        val rx = abs(nextNum())
                        val ry = abs(nextNum())
                        val rot = nextNum()
                        val largeArc = nextNum() != 0f
                        val sweep = nextNum() != 0f
                        val x = nextNum() + if (cmd == 'a') cx else 0f
                        val y = nextNum() + if (cmd == 'a') cy else 0f
                        arcToBezier(path, cx.toDouble(), cy.toDouble(), x.toDouble(), y.toDouble(), rx.toDouble(), ry.toDouble(), rot.toDouble(), largeArc, sweep)
                        cx = x; cy = y
                    }
                    lastCmd = cmd
                }
                'Z', 'z' -> {
                    path.close(); cx = sx; cy = sy; lastCmd = cmd
                }
                else -> i++
            }
        }
        return path
    }

    /** Standard SVG elliptical arc to polyline approximation (accurate to <0.5px for E-Ink icons). */
    private fun arcToBezier(
        path: Path,
        x0: Double, y0: Double,
        x1: Double, y1: Double,
        rxIn: Double, ryIn: Double,
        angleDeg: Double,
        largeArc: Boolean,
        sweep: Boolean,
    ) {
        if (rxIn == 0.0 || ryIn == 0.0 || (x0 == x1 && y0 == y1)) {
            path.lineTo(x1.toFloat(), y1.toFloat())
            return
        }
        val phi = Math.toRadians(angleDeg)
        val cosPhi = cos(phi)
        val sinPhi = sin(phi)
        val dx2 = (x0 - x1) / 2.0
        val dy2 = (y0 - y1) / 2.0
        val x1p = cosPhi * dx2 + sinPhi * dy2
        val y1p = -sinPhi * dx2 + cosPhi * dy2
        var rx = abs(rxIn)
        var ry = abs(ryIn)
        val lambda = (x1p * x1p) / (rx * rx) + (y1p * y1p) / (ry * ry)
        if (lambda > 1.0) {
            val s = sqrt(lambda)
            rx *= s; ry *= s
        }
        val rx2 = rx * rx; val ry2 = ry * ry
        val x1p2 = x1p * x1p; val y1p2 = y1p * y1p
        val num = (rx2 * ry2 - rx2 * y1p2 - ry2 * x1p2).coerceAtLeast(0.0)
        val den = (rx2 * y1p2 + ry2 * x1p2).coerceAtLeast(1e-9)
        val sign = if (largeArc == sweep) -1.0 else 1.0
        val coef = sign * sqrt(num / den)
        val cxp = coef * (rx * y1p / ry)
        val cyp = coef * (-ry * x1p / rx)
        val cx = cosPhi * cxp - sinPhi * cyp + (x0 + x1) / 2.0
        val cy = sinPhi * cxp + cosPhi * cyp + (y0 + y1) / 2.0

        fun angleBetween(ux: Double, uy: Double, vx: Double, vy: Double): Double {
            val dot = ux * vx + uy * vy
            val len = hypot(ux, uy) * hypot(vx, vy)
            val cosV = (dot / len.coerceAtLeast(1e-9)).coerceIn(-1.0, 1.0)
            val ang = acos(cosV)
            return if (ux * vy - uy * vx < 0.0) -ang else ang
        }

        val ux = (x1p - cxp) / rx
        val uy = (y1p - cyp) / ry
        val vx = (-x1p - cxp) / rx
        val vy = (-y1p - cyp) / ry
        val theta1 = angleBetween(1.0, 0.0, ux, uy)
        var dTheta = angleBetween(ux, uy, vx, vy)
        if (!sweep && dTheta > 0.0) dTheta -= 2.0 * PI
        if (sweep && dTheta < 0.0) dTheta += 2.0 * PI

        val segments = ceil(abs(dTheta) / (PI / 18.0)).toInt().coerceIn(4, 48)
        for (k in 1..segments) {
            val th = theta1 + dTheta * (k.toDouble() / segments)
            val ex = rx * cos(th)
            val ey = ry * sin(th)
            val px = cosPhi * ex - sinPhi * ey + cx
            val py = sinPhi * ex + cosPhi * ey + cy
            path.lineTo(px.toFloat(), py.toFloat())
        }
    }
}
