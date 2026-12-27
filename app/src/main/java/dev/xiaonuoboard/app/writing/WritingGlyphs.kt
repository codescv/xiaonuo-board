package dev.xiaonuoboard.app.writing

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sin

/**
 * Pure-Kotlin school-handwriting vector glyphs (`A`–`Z`, single-story `a`–`z`, `0`–`9`).
 *
 * Coordinate system:
 *  - `CAP_TOP = 0f`   (top ascender / uppercase line)
 *  - `X_MID = 44f`    (dashed English midline / x-height)
 *  - `BASELINE = 100f` (bold baseline)
 *  - `DESC_BOTTOM = 132f` (descender line for `g j p q y`)
 *
 * Each glyph consists of ordered strokes (`List<GlyphStroke>`) stored as dense polylines so:
 *  1. Hollow tracing channels render seamlessly via 2-pass stroke expansion (outer black + inner CLEAR).
 *  2. Stroke-order badges (`1`, `2`, `3`…) and start arrows align identically to the stroke paths.
 *  3. [WritingGrader] samples exact checkpoints directly from the same pure-JVM geometry.
 */
object WritingGlyphs {
    const val CAP_TOP = 0f
    const val X_MID = 44f
    const val BASELINE = 100f
    const val DESC_BOTTOM = 132f

    data class Pt(val x: Float, val y: Float)

    data class GlyphStroke(val points: List<Pt>) {
        val start: Pt get() = points.first()
        val end: Pt get() = points.last()

        /** Normalized initial direction vector for placing directional arrows / non-overlapping badges. */
        fun startDirection(): Pt {
            val s = points.first()
            for (i in 1 until points.size) {
                val dx = points[i].x - s.x
                val dy = points[i].y - s.y
                val len = hypot(dx, dy)
                if (len > 1f) return Pt(dx / len, dy / len)
            }
            return Pt(0f, 1f)
        }

        /** Uniformly samples points spaced roughly every [step] units along the stroke. */
        fun sampleUniform(step: Float): List<Pt> {
            if (points.size <= 1) return points
            val out = ArrayList<Pt>()
            out += points.first()
            var acc = 0f
            for (i in 1 until points.size) {
                val a = points[i - 1]
                val b = points[i]
                val segLen = hypot(b.x - a.x, b.y - a.y)
                if (segLen < 0.001f) continue
                var d = step - acc
                while (d <= segLen) {
                    val t = d / segLen
                    out += Pt(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t)
                    d += step
                }
                acc = segLen - (d - step)
            }
            val last = points.last()
            val tail = out.last()
            if (hypot(last.x - tail.x, last.y - tail.y) > step * 0.35f) out += last
            return out
        }
    }

    data class Glyph(
        val char: Char,
        val advance: Float,
        val strokes: List<GlyphStroke>,
    )

    private fun line(x0: Float, y0: Float, x1: Float, y1: Float): GlyphStroke =
        GlyphStroke(listOf(Pt(x0, y0), Pt(x1, y1)))

    private fun poly(vararg coords: Float): GlyphStroke {
        val pts = ArrayList<Pt>(coords.size / 2)
        var i = 0
        while (i + 1 < coords.size) {
            pts += Pt(coords[i], coords[i + 1])
            i += 2
        }
        return GlyphStroke(pts)
    }

    /** Samples an elliptical arc from [startDeg] sweeping [sweepDeg] (0° = +X, 90° = +Y downward). */
    private fun arcPts(cx: Float, cy: Float, rx: Float, ry: Float, startDeg: Float, sweepDeg: Float, steps: Int = 24): List<Pt> {
        val n = max(4, steps)
        val out = ArrayList<Pt>(n + 1)
        for (i in 0..n) {
            val deg = startDeg + sweepDeg * (i.toFloat() / n)
            val rad = deg * (PI / 180.0)
            out += Pt((cx + rx * cos(rad)).toFloat(), (cy + ry * sin(rad)).toFloat())
        }
        return out
    }

    private fun arc(cx: Float, cy: Float, rx: Float, ry: Float, startDeg: Float, sweepDeg: Float, steps: Int = 24): GlyphStroke =
        GlyphStroke(arcPts(cx, cy, rx, ry, startDeg, sweepDeg, steps))

    private fun join(vararg parts: List<Pt>): GlyphStroke {
        val out = ArrayList<Pt>()
        for (part in parts) {
            for (pt in part) {
                if (out.isEmpty() || hypot(pt.x - out.last().x, pt.y - out.last().y) > 0.25f) {
                    out += pt
                }
            }
        }
        return GlyphStroke(out)
    }

    private fun quadPts(x0: Float, y0: Float, cx: Float, cy: Float, x1: Float, y1: Float, steps: Int = 16): List<Pt> {
        val out = ArrayList<Pt>(steps + 1)
        for (i in 0..steps) {
            val t = i.toFloat() / steps
            val u = 1f - t
            out += Pt(u * u * x0 + 2 * u * t * cx + t * t * x1, u * u * y0 + 2 * u * t * cy + t * t * y1)
        }
        return out
    }

    private fun cubicPts(
        x0: Float, y0: Float,
        c1x: Float, c1y: Float,
        c2x: Float, c2y: Float,
        x1: Float, y1: Float,
        steps: Int = 20,
    ): List<Pt> {
        val out = ArrayList<Pt>(steps + 1)
        for (i in 0..steps) {
            val t = i.toFloat() / steps
            val u = 1f - t
            val x = u * u * u * x0 + 3 * u * u * t * c1x + 3 * u * t * t * c2x + t * t * t * x1
            val y = u * u * u * y0 + 3 * u * u * t * c1y + 3 * u * t * t * c2y + t * t * t * y1
            out += Pt(x, y)
        }
        return out
    }

    private val glyphs: Map<Char, Glyph> by lazy { buildMap { buildAll(this) } }

    fun get(ch: Char): Glyph? = glyphs[ch]
    fun get(text: String): Glyph? = text.trim().firstOrNull()?.let { glyphs[it] }
    fun supportedChars(): Set<Char> = glyphs.keys

    private fun buildAll(m: MutableMap<Char, Glyph>) {
        fun add(ch: Char, adv: Float, vararg s: GlyphStroke) {
            m[ch] = Glyph(ch, adv, s.toList())
        }

        // ==================== UPPERCASE A–Z (y = 0..100) ====================
        add('A', 96f,
            line(48f, 0f, 12f, 100f),
            line(48f, 0f, 84f, 100f),
            line(25f, 68f, 71f, 68f),
        )
        add('B', 86f,
            line(16f, 0f, 16f, 100f),
            join(
                listOf(Pt(16f, 0f), Pt(48f, 0f)),
                arcPts(48f, 24f, 24f, 24f, -90f, 180f, 18),
                listOf(Pt(16f, 48f)),
            ),
            join(
                listOf(Pt(16f, 48f), Pt(50f, 48f)),
                arcPts(50f, 74f, 26f, 26f, -90f, 180f, 18),
                listOf(Pt(16f, 100f)),
            ),
        )
        add('C', 86f,
            arc(50f, 50f, 36f, 50f, -40f, -280f, 32),
        )
        add('D', 88f,
            line(16f, 0f, 16f, 100f),
            join(
                listOf(Pt(16f, 0f), Pt(38f, 0f)),
                arcPts(38f, 50f, 38f, 50f, -90f, 180f, 26),
                listOf(Pt(16f, 100f)),
            ),
        )
        add('E', 80f,
            line(18f, 0f, 18f, 100f),
            line(18f, 0f, 68f, 0f),
            line(18f, 48f, 60f, 48f),
            line(18f, 100f, 68f, 100f),
        )
        add('F', 76f,
            line(18f, 0f, 18f, 100f),
            line(18f, 0f, 68f, 0f),
            line(18f, 48f, 58f, 48f),
        )
        add('G', 92f,
            join(
                arcPts(50f, 50f, 36f, 50f, -38f, -296f, 32),
                listOf(Pt(84f, 56f), Pt(54f, 56f)),
            ),
        )
        add('H', 88f,
            line(16f, 0f, 16f, 100f),
            line(72f, 0f, 72f, 100f),
            line(16f, 48f, 72f, 48f),
        )
        add('I', 64f,
            line(32f, 0f, 32f, 100f),
            line(14f, 0f, 50f, 0f),
            line(14f, 100f, 50f, 100f),
        )
        add('J', 76f,
            join(
                listOf(Pt(52f, 0f), Pt(52f, 70f)),
                arcPts(32f, 70f, 20f, 30f, 0f, 175f, 18),
            ),
            line(26f, 0f, 68f, 0f),
        )
        add('K', 86f,
            line(18f, 0f, 18f, 100f),
            line(72f, 0f, 20f, 54f),
            line(34f, 44f, 74f, 100f),
        )
        add('L', 76f,
            line(18f, 0f, 18f, 100f),
            line(18f, 100f, 68f, 100f),
        )
        add('M', 102f,
            line(14f, 0f, 14f, 100f),
            poly(14f, 0f, 51f, 68f, 88f, 0f),
            line(88f, 0f, 88f, 100f),
        )
        add('N', 88f,
            line(16f, 0f, 16f, 100f),
            line(16f, 0f, 72f, 100f),
            line(72f, 0f, 72f, 100f),
        )
        add('O', 92f,
            arc(46f, 50f, 34f, 50f, -90f, -360f, 36),
        )
        add('P', 84f,
            line(18f, 0f, 18f, 100f),
            join(
                listOf(Pt(18f, 0f), Pt(46f, 0f)),
                arcPts(46f, 27f, 26f, 27f, -90f, 180f, 20),
                listOf(Pt(18f, 54f)),
            ),
        )
        add('Q', 94f,
            arc(46f, 50f, 34f, 50f, -90f, -360f, 36),
            line(54f, 70f, 82f, 102f),
        )
        add('R', 86f,
            line(18f, 0f, 18f, 100f),
            join(
                listOf(Pt(18f, 0f), Pt(46f, 0f)),
                arcPts(46f, 26f, 26f, 26f, -90f, 180f, 20),
                listOf(Pt(18f, 52f)),
            ),
            line(46f, 52f, 74f, 100f),
        )
        add('S', 82f,
            GlyphStroke(
                cubicPts(68f, 16f, 56f, -4f, 14f, 0f, 16f, 26f, 18) +
                    cubicPts(16f, 26f, 18f, 52f, 72f, 48f, 70f, 76f, 18).drop(1) +
                    cubicPts(70f, 76f, 68f, 104f, 24f, 106f, 12f, 86f, 16).drop(1),
            ),
        )
        add('T', 84f,
            line(42f, 0f, 42f, 100f),
            line(10f, 0f, 74f, 0f),
        )
        add('U', 88f,
            join(
                listOf(Pt(16f, 0f), Pt(16f, 68f)),
                arcPts(44f, 68f, 28f, 32f, 180f, -180f, 20),
                listOf(Pt(72f, 0f)),
            ),
        )
        add('V', 90f,
            line(12f, 0f, 45f, 100f),
            line(78f, 0f, 45f, 100f),
        )
        add('W', 112f,
            poly(10f, 0f, 32f, 100f, 56f, 28f, 80f, 100f, 102f, 0f),
        )
        add('X', 86f,
            line(14f, 0f, 72f, 100f),
            line(72f, 0f, 14f, 100f),
        )
        add('Y', 86f,
            line(14f, 0f, 43f, 50f),
            line(72f, 0f, 43f, 50f),
            line(43f, 50f, 43f, 100f),
        )
        add('Z', 84f,
            poly(14f, 0f, 70f, 0f, 14f, 100f, 70f, 100f),
        )

        // ==================== LOWERCASE a–z (school handwriting; xMid=44, base=100, desc=132) ====================
        add('a', 76f,
            arc(36f, 72f, 24f, 28f, -55f, -360f, 30),
            line(60f, 44f, 60f, 100f),
        )
        add('b', 78f,
            line(16f, 0f, 16f, 100f),
            arc(40f, 72f, 24f, 28f, 180f, 360f, 30),
        )
        add('c', 70f,
            arc(40f, 72f, 26f, 28f, -38f, -284f, 26),
        )
        add('d', 78f,
            arc(38f, 72f, 24f, 28f, 0f, -360f, 30),
            line(62f, 0f, 62f, 100f),
        )
        add('e', 74f,
            join(
                listOf(Pt(14f, 70f), Pt(62f, 70f)),
                arcPts(38f, 72f, 24f, 28f, -4f, -312f, 30),
            ),
        )
        add('f', 58f,
            join(
                arcPts(44f, 18f, 16f, 18f, -30f, -150f, 16),
                listOf(Pt(28f, 100f)),
            ),
            line(12f, 44f, 50f, 44f),
        )
        add('g', 78f,
            arc(38f, 72f, 24f, 28f, 0f, -360f, 30),
            join(
                listOf(Pt(62f, 44f), Pt(62f, 108f)),
                arcPts(39f, 108f, 23f, 24f, 0f, 165f, 18),
            ),
        )
        add('h', 76f,
            line(16f, 0f, 16f, 100f),
            join(
                listOf(Pt(16f, 68f)),
                arcPts(39f, 68f, 23f, 24f, 180f, 180f, 18),
                listOf(Pt(62f, 100f)),
            ),
        )
        add('i', 42f,
            line(21f, 44f, 21f, 100f),
            line(21f, 18f, 21f, 22f),
        )
        add('j', 52f,
            join(
                listOf(Pt(34f, 44f), Pt(34f, 108f)),
                arcPts(18f, 108f, 16f, 24f, 0f, 165f, 16),
            ),
            line(34f, 18f, 34f, 22f),
        )
        add('k', 74f,
            line(16f, 0f, 16f, 100f),
            line(60f, 44f, 18f, 74f),
            line(32f, 64f, 62f, 100f),
        )
        add('l', 42f,
            line(21f, 0f, 21f, 100f),
        )
        add('m', 108f,
            line(14f, 44f, 14f, 100f),
            join(
                listOf(Pt(14f, 66f)),
                arcPts(34f, 66f, 20f, 22f, 180f, 180f, 16),
                listOf(Pt(54f, 100f)),
            ),
            join(
                listOf(Pt(54f, 66f)),
                arcPts(74f, 66f, 20f, 22f, 180f, 180f, 16),
                listOf(Pt(94f, 100f)),
            ),
        )
        add('n', 76f,
            line(16f, 44f, 16f, 100f),
            join(
                listOf(Pt(16f, 68f)),
                arcPts(39f, 68f, 23f, 24f, 180f, 180f, 18),
                listOf(Pt(62f, 100f)),
            ),
        )
        add('o', 76f,
            arc(38f, 72f, 25f, 28f, -90f, -360f, 30),
        )
        add('p', 78f,
            line(16f, 44f, 16f, 132f),
            arc(40f, 72f, 24f, 28f, 180f, 360f, 30),
        )
        add('q', 78f,
            arc(38f, 72f, 24f, 28f, 0f, -360f, 30),
            line(62f, 44f, 62f, 132f),
        )
        add('r', 60f,
            line(18f, 44f, 18f, 100f),
            join(
                listOf(Pt(18f, 68f)),
                arcPts(38f, 68f, 20f, 24f, 180f, 115f, 16),
            ),
        )
        add('s', 68f,
            GlyphStroke(
                cubicPts(56f, 54f, 48f, 40f, 14f, 42f, 15f, 58f, 14) +
                    cubicPts(15f, 58f, 16f, 74f, 58f, 70f, 57f, 86f, 14).drop(1) +
                    cubicPts(57f, 86f, 56f, 102f, 20f, 104f, 12f, 90f, 14).drop(1),
            ),
        )
        add('t', 56f,
            join(
                listOf(Pt(28f, 10f), Pt(28f, 84f)),
                arcPts(42f, 84f, 14f, 16f, 180f, -110f, 12),
            ),
            line(12f, 44f, 48f, 44f),
        )
        add('u', 76f,
            join(
                listOf(Pt(16f, 44f), Pt(16f, 76f)),
                arcPts(38f, 76f, 22f, 24f, 180f, -180f, 18),
                listOf(Pt(60f, 44f)),
            ),
            line(60f, 44f, 60f, 100f),
        )
        add('v', 72f,
            line(12f, 44f, 36f, 100f),
            line(60f, 44f, 36f, 100f),
        )
        add('w', 98f,
            poly(10f, 44f, 28f, 100f, 49f, 54f, 70f, 100f, 88f, 44f),
        )
        add('x', 72f,
            line(14f, 44f, 58f, 100f),
            line(58f, 44f, 14f, 100f),
        )
        add('y', 74f,
            line(14f, 44f, 38f, 98f),
            line(62f, 44f, 22f, 132f),
        )
        add('z', 70f,
            poly(14f, 44f, 58f, 44f, 14f, 100f, 58f, 100f),
        )

        // ==================== DIGITS 0–9 (ready for future Number packs) ====================
        add('0', 84f,
            arc(42f, 50f, 28f, 50f, -90f, -360f, 32),
        )
        add('1', 64f,
            poly(22f, 18f, 38f, 0f, 38f, 100f),
        )
        add('2', 82f,
            join(
                arcPts(41f, 26f, 26f, 26f, 195f, 195f, 20),
                quadPts(64f, 38f, 48f, 66f, 14f, 100f, 14),
                listOf(Pt(70f, 100f)),
            ),
        )
        add('3', 80f,
            join(
                arcPts(40f, 24f, 24f, 24f, 210f, 240f, 18),
                arcPts(40f, 74f, 26f, 26f, -90f, 245f, 20),
            ),
        )
        add('4', 84f,
            poly(54f, 0f, 12f, 68f, 74f, 68f),
            line(54f, 0f, 54f, 100f),
        )
        add('5', 82f,
            join(
                listOf(Pt(64f, 0f), Pt(20f, 0f), Pt(16f, 46f)),
                arcPts(42f, 70f, 26f, 30f, -135f, 290f, 22),
            ),
        )
        add('6', 82f,
            join(
                arcPts(46f, 34f, 30f, 34f, -35f, -165f, 18),
                arcPts(42f, 70f, 26f, 30f, 180f, -360f, 28),
            ),
        )
        add('7', 80f,
            poly(14f, 0f, 68f, 0f, 30f, 100f),
        )
        add('8', 82f,
            arc(41f, 24f, 22f, 24f, 90f, -360f, 24),
            arc(41f, 74f, 26f, 26f, -90f, 360f, 26),
        )
        add('9', 82f,
            arc(40f, 30f, 25f, 28f, 0f, -360f, 28),
            join(
                listOf(Pt(65f, 30f), Pt(65f, 68f)),
                arcPts(39f, 68f, 26f, 32f, 0f, 145f, 16),
            ),
        )
    }
}
