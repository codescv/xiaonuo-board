package dev.xiaonuoboard.app

import dev.xiaonuoboard.app.eink.RawDrawingGeometry
import dev.xiaonuoboard.app.eink.TraceBounds
import dev.xiaonuoboard.app.engine.BrushSize
import dev.xiaonuoboard.app.engine.DirtyRect
import dev.xiaonuoboard.app.engine.KaleidoPalette
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** View-local coordinate conventions of the BOOX TouchHelper pen layer. */
class RawDrawingGeometryTest {

    @Test
    fun overlayWindowRectsBecomeClippedViewLocalExcludes() {
        // Canvas view sits at (12, 140) in the window and is 800×1000.
        val limit = DirtyRect(0, 0, 800, 1000)
        val refButton = DirtyRect(12 + 730, 140 + 6, 12 + 794, 140 + 70) // top-right overlay button
        val toast = DirtyRect(12 + 300, 140 + 950, 12 + 500, 140 + 1010) // sticks out below the canvas
        val toolbar = DirtyRect(0, 0, 900, 120) // entirely above the canvas
        val ex = RawDrawingGeometry.windowToLocalExcludes(listOf(refButton, toast, toolbar), 12, 140, limit)
        assertEquals(listOf(DirtyRect(730, 6, 794, 70), DirtyRect(300, 950, 500, 1000)), ex)
    }

    @Test
    fun excludesAreClippedToAPartiallyVisibleLimit() {
        val limit = DirtyRect(0, 200, 800, 1000) // top 200 px scrolled off / clipped
        val ex = RawDrawingGeometry.windowToLocalExcludes(listOf(DirtyRect(0, 0, 100, 300)), 0, 0, limit)
        assertEquals(listOf(DirtyRect(0, 200, 100, 300)), ex)
    }

    @Test
    fun traceWidthFollowsBrushEraserAndZoom() {
        val r = BrushSize.MEDIUM.radius
        assertEquals(r * 2f * 0.5f, RawDrawingGeometry.traceWidthPx(r, eraser = false, viewScale = 0.5f), 1e-4f)
        assertEquals(r * 1.5f * 2f * 1.5f, RawDrawingGeometry.traceWidthPx(r, eraser = true, viewScale = 1.5f), 1e-4f)
    }

    @Test
    fun traceRefreshRectCoversEveryTracePixel() {
        val t = TraceBounds()
        assertNull(t.refreshRect(10f, 6f))
        t.add(100.4f, 200.6f)
        t.add(50.2f, 260.1f)
        t.add(80f, 190f)
        val r = t.refreshRect(strokeWidth = 10f, pad = 6f)!!
        // x ∈ [50.2, 100.4], y ∈ [190, 260.1], ± (5 + 6)
        assertTrue(r.left <= 39 && r.top <= 179 && r.right >= 112 && r.bottom >= 272)
        assertEquals(DirtyRect(39, 179, 113, 273), r)
        t.reset()
        assertTrue(t.isEmpty)
        t.add(5f, 5f)
        assertEquals(DirtyRect(-1, -1, 12, 12), t.refreshRect(2f, 5f))
    }

    @Test
    fun emptyExcludesAreSentAsAClearingSentinel() {
        // An empty list would be a no-op in onyxsdk-pen 1.5.9 and leave the previous overlay excluded.
        assertEquals(listOf(RawDrawingGeometry.CLEAR_EXCLUDES), RawDrawingGeometry.touchHelperExcludes(emptyList()))
        val s = RawDrawingGeometry.CLEAR_EXCLUDES
        assertTrue("zero area (skips Onyx's empty-region log)", s.isEmpty)
        assertTrue("far off screen", s.right < 0 && s.bottom < 0)
        val one = listOf(DirtyRect(1, 2, 3, 4))
        assertEquals(one, RawDrawingGeometry.touchHelperExcludes(one))
    }

    @Test
    fun hardwarePreviewColorUsesBooxNotesVividPaletteAndWhiteForEraser() {
        // Eraser always previews in white regardless of selected color.
        assertEquals(RawDrawingGeometry.HW_WHITE, RawDrawingGeometry.hardwarePreviewColor(0xFFE61919.toInt(), eraser = true))
        assertEquals(RawDrawingGeometry.HW_WHITE, RawDrawingGeometry.hardwarePreviewColor(0xFF000000.toInt(), eraser = true))
        assertEquals(RawDrawingGeometry.HW_WHITE, RawDrawingGeometry.hardwarePreviewColor(0xFF3C3C6C.toInt(), eraser = true))

        // Every verified BOOX Notes hardware color (complete 16-color native palette) is an exact fixed point.
        assertEquals(16, RawDrawingGeometry.BOOX_HARDWARE_PALETTE.size)
        for (hw in RawDrawingGeometry.BOOX_HARDWARE_PALETTE) {
            assertEquals(
                "BOOX Notes color #${Integer.toHexString(hw)} must map to itself",
                hw,
                RawDrawingGeometry.hardwarePreviewColor(hw, eraser = false),
            )
        }

        // Problematic Bluey / Elsa / Kaleido colors map accurately onto BOOX Notes' 16 native colors:
        // - Near-white pale tints (#D4E9F9, #D3E9F9, #F4F2DD, #FCF7D4) map to light gray (#C0C0C0), never blue.
        // - Mid/warm grays (#8D99AE) map to mid gray (#808080).
        // - Dark charcoal/slate (#3B3E63, #3C3C6C, #24243C) map to black (#000000), never blue.
        // - True saturated blues (#000084, #283878, #2400FF) stay navy blue (#000084).
        // - Reds (#F44442, #FD7874, #FC3C3C) map to BOOX Notes' native red (#FF6163); orange-reds (#FC846C) to #FF4400.
        // - Bright lemon yellows (#FDF152, #FCFC54) map to #F0FF00; warm gold yellows (#EDCB72, #FFD600) to #FFAA00.
        // - True purples (#9D4EDD) map to #9338BE; hot pinks/magentas (#FC6CB4) to #EE00FF.
        assertEquals(RawDrawingGeometry.HW_BLACK, RawDrawingGeometry.hardwarePreviewColor(0xFF111111.toInt(), eraser = false))
        assertEquals(RawDrawingGeometry.HW_MID_GRAY, RawDrawingGeometry.hardwarePreviewColor(0xFF8D99AE.toInt(), eraser = false))
        assertEquals(RawDrawingGeometry.HW_LIGHT_GRAY, RawDrawingGeometry.hardwarePreviewColor(0xFFD4E9F9.toInt(), eraser = false))
        assertEquals(RawDrawingGeometry.HW_LIGHT_GRAY, RawDrawingGeometry.hardwarePreviewColor(0xFFD3E9F9.toInt(), eraser = false))
        assertEquals(RawDrawingGeometry.HW_LIGHT_GRAY, RawDrawingGeometry.hardwarePreviewColor(0xFFF4F2DD.toInt(), eraser = false))
        assertEquals(RawDrawingGeometry.HW_LIGHT_GRAY, RawDrawingGeometry.hardwarePreviewColor(0xFFFCF7D4.toInt(), eraser = false))
        assertEquals(RawDrawingGeometry.HW_BLACK, RawDrawingGeometry.hardwarePreviewColor(0xFF3C3C24.toInt(), eraser = false))
        assertEquals(RawDrawingGeometry.HW_BLACK, RawDrawingGeometry.hardwarePreviewColor(0xFF3B3E63.toInt(), eraser = false))
        assertEquals(RawDrawingGeometry.HW_BLACK, RawDrawingGeometry.hardwarePreviewColor(0xFF3C3C6C.toInt(), eraser = false))
        assertEquals(RawDrawingGeometry.HW_BLACK, RawDrawingGeometry.hardwarePreviewColor(0xFF24243C.toInt(), eraser = false))
        assertEquals(RawDrawingGeometry.HW_NAVY_BLUE, RawDrawingGeometry.hardwarePreviewColor(0xFF283878.toInt(), eraser = false))
        assertEquals(RawDrawingGeometry.HW_GOLD_YELLOW, RawDrawingGeometry.hardwarePreviewColor(0xFFE4CC6C.toInt(), eraser = false))
        assertEquals(RawDrawingGeometry.HW_GOLD_YELLOW, RawDrawingGeometry.hardwarePreviewColor(0xFFEDCB72.toInt(), eraser = false))
        assertEquals(RawDrawingGeometry.HW_GOLD_YELLOW, RawDrawingGeometry.hardwarePreviewColor(0xFFFFD600.toInt(), eraser = false))
        assertEquals(RawDrawingGeometry.HW_LEMON_YELLOW, RawDrawingGeometry.hardwarePreviewColor(0xFFFDF152.toInt(), eraser = false))
        assertEquals(RawDrawingGeometry.HW_SKY_BLUE, RawDrawingGeometry.hardwarePreviewColor(0xFF80DBFA.toInt(), eraser = false))
        assertEquals(RawDrawingGeometry.HW_SKY_BLUE, RawDrawingGeometry.hardwarePreviewColor(0xFF54CCFC.toInt(), eraser = false))
        assertEquals(RawDrawingGeometry.HW_AQUA, RawDrawingGeometry.hardwarePreviewColor(0xFFBADFEE.toInt(), eraser = false))
        assertEquals(RawDrawingGeometry.HW_AQUA, RawDrawingGeometry.hardwarePreviewColor(0xFFCCE4FC.toInt(), eraser = false))
        assertEquals(RawDrawingGeometry.HW_RED, RawDrawingGeometry.hardwarePreviewColor(0xFFF44442.toInt(), eraser = false))
        assertEquals(RawDrawingGeometry.HW_RED, RawDrawingGeometry.hardwarePreviewColor(0xFFFD7874.toInt(), eraser = false))
        assertEquals(RawDrawingGeometry.HW_RED, RawDrawingGeometry.hardwarePreviewColor(0xFFFC3C3C.toInt(), eraser = false))
        assertEquals(RawDrawingGeometry.HW_ORANGE_RED, RawDrawingGeometry.hardwarePreviewColor(0xFFFC846C.toInt(), eraser = false))
        assertEquals(RawDrawingGeometry.HW_PURPLE, RawDrawingGeometry.hardwarePreviewColor(0xFF9D4EDD.toInt(), eraser = false))
        assertEquals(RawDrawingGeometry.HW_VIOLET, RawDrawingGeometry.hardwarePreviewColor(0xFFFC6CB4.toInt(), eraser = false))
        // Zero-alpha input is still returned opaque in the matching vivid BOOX color.
        assertEquals(RawDrawingGeometry.HW_SKY_BLUE, RawDrawingGeometry.hardwarePreviewColor(0x000077B6, eraser = false))
    }

    @Test
    fun everyCrayonIsABooxNotesColorSoLiveInkEqualsCommittedPaint() {
        assertEquals(RawDrawingGeometry.BOOX_HARDWARE_PALETTE, KaleidoPalette.CRAYONS.map { it.argb }.toSet())
        for (crayon in KaleidoPalette.CRAYONS) {
            assertEquals(
                "${crayon.id} live preview must equal committed paint color",
                crayon.argb,
                RawDrawingGeometry.hardwarePreviewColor(crayon.argb, eraser = false),
            )
        }
    }

    @Test
    fun booxHardwarePaletteMatchesExact16NativeNotesColorsOpaque() {
        val expected16 = setOf(
            0xFF000000.toInt(),
            0xFF404040.toInt(),
            0xFF808080.toInt(),
            0xFFC0C0C0.toInt(),
            0xFFFFFFFF.toInt(),
            0xFFFF6163.toInt(),
            0xFFFF4400.toInt(),
            0xFFFFAA00.toInt(),
            0xFFF0FF00.toInt(),
            0xFF00B036.toInt(),
            0xFF008000.toInt(),
            0xFF00F0FF.toInt(),
            0xFF00AAFF.toInt(),
            0xFF000084.toInt(),
            0xFF9338BE.toInt(),
            0xFFEE00FF.toInt(),
        )
        assertEquals(expected16, RawDrawingGeometry.BOOX_HARDWARE_PALETTE)
        for (c in RawDrawingGeometry.BOOX_HARDWARE_PALETTE) {
            assertEquals("must be fully opaque", 0xFF, (c ushr 24) and 0xFF)
        }
    }

    @Test
    fun interiorRawMissCandidateFiltersBezelEdgesAndShortTaps() {
        val w = 1382
        val h = 1515
        // Real interior stroke → valid TouchHelper health probe.
        assertTrue(RawDrawingGeometry.isInteriorRawMissCandidate(600f, 700f, w, h, travelPx = 80f))
        assertTrue(RawDrawingGeometry.isInteriorRawMissCandidate(48f, 48f, w, h, travelPx = 24f))
        // Short tap / hover bounce (< 24px) → ignored.
        assertFalse(RawDrawingGeometry.isInteriorRawMissCandidate(600f, 700f, w, h, travelPx = 0f))
        assertFalse(RawDrawingGeometry.isInteriorRawMissCandidate(600f, 700f, w, h, travelPx = 23.9f))
        // Left / right BOOX SideSlideInputConsumer bezel zones (< 48px) → ignored even with long drag.
        assertFalse(RawDrawingGeometry.isInteriorRawMissCandidate(15f, 700f, w, h, travelPx = 200f))
        assertFalse(RawDrawingGeometry.isInteriorRawMissCandidate(w - 20f, 700f, w, h, travelPx = 200f))
        // Top / bottom edges (< 48px) → ignored.
        assertFalse(RawDrawingGeometry.isInteriorRawMissCandidate(600f, 12f, w, h, travelPx = 200f))
        assertFalse(RawDrawingGeometry.isInteriorRawMissCandidate(600f, h - 10f, w, h, travelPx = 200f))
        // Zero-sized view → ignored.
        assertFalse(RawDrawingGeometry.isInteriorRawMissCandidate(100f, 100f, 0, h, travelPx = 100f))
    }
}
