package dev.xiaonuoboard.app.engine

import dev.xiaonuoboard.app.i18n.AppI18n
import dev.xiaonuoboard.app.i18n.AppStrings

/**
 * Extracts the dominant "recommended" crayon colors from a reference (colored) image.
 *
 * Pixels are quantized to 4 bits/channel (4096 bins — exactly the Kaleido Plus color depth),
 * near-black line pixels, near-white paper and transparent pixels are ignored, and the most
 * populated bins are returned (averaged to their true mean color) while skipping colors that
 * are perceptually too close to an already chosen one.
 */
object PaletteExtractor {

    fun extract(argb: IntArray, count: Int = 6, stride: Int = 1, minDistance: Int = 48): List<Int> {
        val hist = IntArray(4096)
        val sumR = LongArray(4096)
        val sumG = LongArray(4096)
        val sumB = LongArray(4096)
        var i = 0
        val step = stride.coerceAtLeast(1)
        while (i < argb.size) {
            val c = argb[i]
            i += step
            val a = c ushr 24
            if (a < 128) continue
            val r = (c shr 16) and 0xFF
            val g = (c shr 8) and 0xFF
            val b = c and 0xFF
            val max = maxOf(r, g, b)
            val min = minOf(r, g, b)
            if (max < 60) continue                      // line art / near black
            if (min > 235) continue                     // paper / near white
            if (max - min < 12 && max > 200) continue   // light grey paper noise
            val bin = ((r shr 4) shl 8) or ((g shr 4) shl 4) or (b shr 4)
            hist[bin]++
            sumR[bin] += r.toLong()
            sumG[bin] += g.toLong()
            sumB[bin] += b.toLong()
        }
        val order = (0 until 4096).filter { hist[it] > 0 }.sortedByDescending { hist[it] }
        val chosen = ArrayList<Int>(count)
        val minD2 = minDistance * minDistance
        for (bin in order) {
            val n = hist[bin]
            val color = (0xFF shl 24) or
                ((sumR[bin] / n).toInt() shl 16) or
                ((sumG[bin] / n).toInt() shl 8) or
                (sumB[bin] / n).toInt()
            if (chosen.none { distance2(it, color) < minD2 }) chosen += color
            if (chosen.size == count) break
        }
        return chosen
    }

    fun distance2(a: Int, b: Int): Int {
        val dr = ((a shr 16) and 0xFF) - ((b shr 16) and 0xFF)
        val dg = ((a shr 8) and 0xFF) - ((b shr 8) and 0xFF)
        val db = (a and 0xFF) - (b and 0xFF)
        // Weighted "redmean-ish" distance is overkill here; plain RGB works for flat crayon colors.
        return dr * dr + dg * dg + db * db
    }

    fun toHex(color: Int): String = String.format("#%06X", color and 0xFFFFFF)

    fun parseHex(hex: String): Int? {
        val s = hex.trim().removePrefix("#")
        if (s.length != 6) return null
        return s.toLongOrNull(16)?.let { (0xFF000000 or it).toInt() }
    }
}

/**
 * The 16 crayon colors, matching BOOX built-in Notes' complete preset pen palette in panel order.
 * Because the BOOX firmware pen layer can only draw these 16 colors, restricting crayons to them
 * keeps the live stylus trace identical to the committed paint color.
 */
object KaleidoPalette {
    data class Crayon(val id: String, val argb: Int) {
        fun name(strings: AppStrings = AppI18n.strings()): String = strings.crayonName(id)
    }

    val CRAYONS: List<Crayon> = listOf(
        // Row 1 (panel order)
        Crayon("black", 0xFF000000.toInt()),
        Crayon("dark_gray", 0xFF404040.toInt()),
        Crayon("mid_gray", 0xFF808080.toInt()),
        Crayon("light_gray", 0xFFC0C0C0.toInt()),
        Crayon("white", 0xFFFFFFFF.toInt()),
        Crayon("red", 0xFFFF6163.toInt()),
        Crayon("green", 0xFF00B036.toInt()),
        Crayon("navy_blue", 0xFF000084.toInt()),
        // Row 2 (panel order)
        Crayon("aqua", 0xFF00F0FF.toInt()),
        Crayon("violet", 0xFFEE00FF.toInt()),
        Crayon("orange", 0xFFFFAA00.toInt()),
        Crayon("lemon", 0xFFF0FF00.toInt()),
        Crayon("dark_green", 0xFF008000.toInt()),
        Crayon("purple", 0xFF9338BE.toInt()),
        Crayon("sky_blue", 0xFF00AAFF.toInt()),
        Crayon("orange_red", 0xFFFF4400.toInt()),
    )

    val DEFAULT_RECOMMENDED: List<Int> = listOf(
        0xFFFF6163.toInt(), // red
        0xFFFFAA00.toInt(), // orange
        0xFFF0FF00.toInt(), // lemon
        0xFF00B036.toInt(), // green
        0xFF00AAFF.toInt(), // sky_blue
        0xFF9338BE.toInt(), // purple
    )

    /** Keeps snapped reference colors in order, removes duplicates, and tops up to [count]. */
    fun quickRow(snapped: List<Int>, count: Int = 6): List<Int> =
        (snapped + DEFAULT_RECOMMENDED).distinct().take(count)
}
