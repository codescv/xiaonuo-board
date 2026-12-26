package dev.xiaonuoboard.app

import dev.xiaonuoboard.app.eink.RawDrawingGeometry
import dev.xiaonuoboard.app.engine.KaleidoPalette
import dev.xiaonuoboard.app.engine.PaletteExtractor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PaletteExtractorTest {

    private fun image(vararg parts: Pair<Int, Int>): IntArray {
        val out = ArrayList<Int>()
        for ((color, n) in parts) repeat(n) { out += color }
        return out.toIntArray()
    }

    @Test
    fun returnsDominantColorsInFrequencyOrderIgnoringLinesAndPaper() {
        val red = 0xFFE61919.toInt()
        val blue = 0xFF0077B6.toInt()
        val yellow = 0xFFFFD600.toInt()
        val px = image(
            0xFFFFFFFF.toInt() to 50_000, // paper
            0xFF111111.toInt() to 20_000, // line art
            blue to 9_000,
            red to 6_000,
            yellow to 3_000,
        )
        val colors = PaletteExtractor.extract(px)
        assertEquals(listOf(blue, red, yellow), colors)
    }

    @Test
    fun mergesNearDuplicatesAndCapsAtSix() {
        val px = ArrayList<Int>()
        val sampleColors = listOf(
            0xFFE61919.toInt(),
            0xFFFF6F00.toInt(),
            0xFFFFD600.toInt(),
            0xFF38B000.toInt(),
            0xFF007F5F.toInt(),
            0xFF00B4D8.toInt(),
            0xFF0077B6.toInt(),
            0xFF2400FF.toInt(),
            0xFF9D4EDD.toInt(),
            0xFFFF006E.toInt(),
            0xFFFF70A6.toInt(),
            0xFFFFB58A.toInt(),
            0xFFA45A2A.toInt(),
        )
        sampleColors.forEachIndexed { i, c -> repeat(1000 + i * 10) { px += c } }
        // Near-duplicate of the most frequent color must not become its own entry.
        repeat(5000) { px += 0xFFE81B1B.toInt() }
        val colors = PaletteExtractor.extract(px.toIntArray(), count = 6)
        assertEquals(6, colors.size)
        for (i in colors.indices) for (j in i + 1 until colors.size) {
            assertTrue(PaletteExtractor.distance2(colors[i], colors[j]) >= 48 * 48)
        }
    }

    @Test
    fun transparentPixelsAreIgnored() {
        val px = image(0x00E61919 to 10_000, 0xFF38B000.toInt() to 10)
        assertEquals(listOf(0xFF38B000.toInt()), PaletteExtractor.extract(px))
    }

    @Test
    fun hexRoundTrip() {
        assertEquals("#E61919", PaletteExtractor.toHex(0xFFE61919.toInt()))
        assertEquals(0xFFE61919.toInt(), PaletteExtractor.parseHex("#e61919"))
        assertEquals(null, PaletteExtractor.parseHex("nope"))
    }

    @Test
    fun kaleidoPaletteHasSixteenDistinctCrayons() {
        assertEquals(16, KaleidoPalette.CRAYONS.size)
        assertEquals(16, KaleidoPalette.CRAYONS.map { it.argb }.toSet().size)
    }

    @Test
    fun crayonsAreExactlyBooxNotesSixteenColors() {
        assertEquals(RawDrawingGeometry.BOOX_HARDWARE_PALETTE, KaleidoPalette.CRAYONS.map { it.argb }.toSet())
        assertEquals(6, KaleidoPalette.DEFAULT_RECOMMENDED.size)
        assertTrue(KaleidoPalette.DEFAULT_RECOMMENDED.all { it in RawDrawingGeometry.BOOX_HARDWARE_PALETTE })
    }

    @Test
    fun quickRowKeepsSnappedColorsFirstAndTopsUpToSix() {
        val snapped = listOf(RawDrawingGeometry.HW_AQUA, RawDrawingGeometry.HW_GOLD_YELLOW, RawDrawingGeometry.HW_AQUA)
        val row = KaleidoPalette.quickRow(snapped)
        assertEquals(6, row.size)
        assertEquals(6, row.toSet().size)
        assertEquals(RawDrawingGeometry.HW_AQUA, row[0])
        assertEquals(RawDrawingGeometry.HW_GOLD_YELLOW, row[1])
        assertEquals(RawDrawingGeometry.HW_RED, row[2])
        assertEquals(KaleidoPalette.DEFAULT_RECOMMENDED, KaleidoPalette.quickRow(emptyList()))
    }
}
