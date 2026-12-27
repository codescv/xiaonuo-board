package dev.xiaonuoboard.app.writing

import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Pure-JVM handwriting auto-grader for hollow-letter tracing sheets.
 *
 * Uses a 1/2-scale target map ([WritingTargetMap], `600×800` for a `1200×1600` canvas) built from
 * the exact same [WritingGlyphs] paths rendered onto the sheet, so grading is pixel-accurate,
 * deterministic, fast (~5 ms), and fully JVM-unit-testable.
 */
class WritingTargetMap(
    val fullWidth: Int,
    val fullHeight: Int,
    val scaleDiv: Int = 2,
) {
    val width: Int = fullWidth / scaleDiv
    val height: Int = fullHeight / scaleDiv

    /**
     * Per-pixel zone code:
     *  - [ZONE_OUTSIDE] = 0 (blank practice margin outside any hollow letter)
     *  - [ZONE_CHANNEL] = 1 (inside a traceable hollow letter channel + kid tolerance)
     *  - [ZONE_HALO]    = 2 (soft tolerance band just outside the hollow border)
     *  - [ZONE_FREE]    = 3 (blank free-writing zone on Row 3 right side — never penalized!)
     *  - [ZONE_IGNORE]  = 4 (top-right word/illustration card — ignored by grading)
     */
    val zones: ByteArray = ByteArray(width * height)
    val slots: MutableList<LetterSlot> = ArrayList()
    var freeWriteRect: IntRect? = null

    data class IntRect(val left: Int, val top: Int, val right: Int, val bottom: Int) {
        val area: Int get() = max(0, right - left) * max(0, bottom - top)
    }

    data class Checkpoint(val x: Int, val y: Int)

    data class LetterSlot(
        val id: Int,
        val isDemo: Boolean,
        val bounds: IntRect,
        val checkpoints: List<Checkpoint>,
        val channelRadius: Float,
    )

    fun markRect(fullLeft: Float, fullTop: Float, fullRight: Float, fullBottom: Float, zone: Byte, overwrite: Boolean = true) {
        val x0 = floor(fullLeft / scaleDiv).toInt().coerceIn(0, width)
        val y0 = floor(fullTop / scaleDiv).toInt().coerceIn(0, height)
        val x1 = ceil(fullRight / scaleDiv).toInt().coerceIn(0, width)
        val y1 = ceil(fullBottom / scaleDiv).toInt().coerceIn(0, height)
        if (zone == ZONE_FREE) {
            freeWriteRect = IntRect(x0, y0, x1, y1)
        }
        for (y in y0 until y1) {
            val row = y * width
            for (x in x0 until x1) {
                val idx = row + x
                if (overwrite || zones[idx] == ZONE_OUTSIDE) {
                    zones[idx] = zone
                }
            }
        }
    }

    /**
     * Registers one traceable hollow glyph slot in full-canvas coordinates and stamps its hollow
     * channel + near-halo masks onto [zones].
     */
    fun addGlyphSlot(
        glyph: WritingGlyphs.Glyph,
        originX: Float,
        originY: Float,
        scale: Float,
        outerStrokeWidth: Float,
        isDemo: Boolean,
    ) {
        val channelR = ((outerStrokeWidth * 0.56f) / scaleDiv).coerceAtLeast(3f)
        val haloR = channelR + (14f / scaleDiv)
        val checkpoints = ArrayList<Checkpoint>()

        var minX = width
        var minY = height
        var maxX = 0
        var maxY = 0

        for (stroke in glyph.strokes) {
            val dense = stroke.sampleUniform(step = 3.5f)
            for (pt in dense) {
                val sx = (originX + pt.x * scale) / scaleDiv
                val sy = (originY + pt.y * scale) / scaleDiv
                stampDisk(sx, sy, haloR, ZONE_HALO, onlyIfOutside = true)
            }
            for (pt in dense) {
                val sx = (originX + pt.x * scale) / scaleDiv
                val sy = (originY + pt.y * scale) / scaleDiv
                stampDisk(sx, sy, channelR, ZONE_CHANNEL, onlyIfOutside = false)
            }
            val cpPts = stroke.sampleUniform(step = 11f)
            for (pt in cpPts) {
                val cx = ((originX + pt.x * scale) / scaleDiv).roundToInt().coerceIn(0, width - 1)
                val cy = ((originY + pt.y * scale) / scaleDiv).roundToInt().coerceIn(0, height - 1)
                checkpoints += Checkpoint(cx, cy)
                minX = min(minX, cx)
                minY = min(minY, cy)
                maxX = max(maxX, cx)
                maxY = max(maxY, cy)
            }
        }
        if (checkpoints.isEmpty()) return
        val pad = ceil(haloR + 4f).toInt()
        val rect = IntRect(
            (minX - pad).coerceIn(0, width),
            (minY - pad).coerceIn(0, height),
            (maxX + pad + 1).coerceIn(0, width),
            (maxY + pad + 1).coerceIn(0, height),
        )
        slots += LetterSlot(
            id = slots.size,
            isDemo = isDemo,
            bounds = rect,
            checkpoints = checkpoints,
            channelRadius = channelR,
        )
    }

    /** Fallback slot registration when a character is not in [WritingGlyphs] (e.g. external Hanzi packs). */
    fun addBoxSlot(fullLeft: Float, fullTop: Float, fullRight: Float, fullBottom: Float, isDemo: Boolean) {
        val x0 = floor(fullLeft / scaleDiv).toInt().coerceIn(0, width - 1)
        val y0 = floor(fullTop / scaleDiv).toInt().coerceIn(0, height - 1)
        val x1 = ceil(fullRight / scaleDiv).toInt().coerceIn(x0 + 1, width)
        val y1 = ceil(fullBottom / scaleDiv).toInt().coerceIn(y0 + 1, height)
        markRect(fullLeft, fullTop, fullRight, fullBottom, ZONE_CHANNEL, overwrite = true)
        val cps = ArrayList<Checkpoint>(16)
        for (gy in 1..4) {
            for (gx in 1..4) {
                cps += Checkpoint(x0 + (x1 - x0) * gx / 5, y0 + (y1 - y0) * gy / 5)
            }
        }
        val r = (min(x1 - x0, y1 - y0) * 0.2f).coerceAtLeast(6f)
        slots += LetterSlot(slots.size, isDemo, IntRect(x0, y0, x1, y1), cps, r)
    }

    private fun stampDisk(cx: Float, cy: Float, radius: Float, zone: Byte, onlyIfOutside: Boolean) {
        val r2 = radius * radius
        val x0 = floor(cx - radius).toInt().coerceIn(0, width - 1)
        val x1 = ceil(cx + radius).toInt().coerceIn(0, width - 1)
        val y0 = floor(cy - radius).toInt().coerceIn(0, height - 1)
        val y1 = ceil(cy + radius).toInt().coerceIn(0, height - 1)
        for (y in y0..y1) {
            val dy = y - cy
            val dy2 = dy * dy
            val row = y * width
            for (x in x0..x1) {
                val dx = x - cx
                if (dx * dx + dy2 <= r2) {
                    val idx = row + x
                    val cur = zones[idx]
                    if (cur == ZONE_IGNORE || cur == ZONE_FREE) continue
                    if (!onlyIfOutside || cur == ZONE_OUTSIDE) {
                        zones[idx] = zone
                    }
                }
            }
        }
    }

    companion object {
        const val ZONE_OUTSIDE: Byte = 0
        const val ZONE_CHANNEL: Byte = 1
        const val ZONE_HALO: Byte = 2
        const val ZONE_FREE: Byte = 3
        const val ZONE_IGNORE: Byte = 4
    }
}

enum class WritingFeedbackKind {
    EMPTY,
    EXCELLENT,
    GREAT,
    GOOD_PRACTICE_MORE,
    STAY_INSIDE_MORE,
    TRACE_FULL_STROKES,
    KEEP_TRYING,
}

data class WritingGradeResult(
    val empty: Boolean,
    val score: Int,
    val stars: Int,
    /** Percentage 0..100 of strokes staying cleanly inside the hollow letter channels. */
    val neatnessPct: Int,
    /** Percentage 0..100 of stroke checkpoints traced on attempted letters. */
    val coveragePct: Int,
    val attemptedSlots: Int,
    val totalPracticeSlots: Int,
    val practicedFreeWrite: Boolean,
    val feedback: WritingFeedbackKind,
)

object WritingGrader {
    private const val MIN_TOTAL_PAINT_PX = 40
    private const val MIN_SLOT_PAINT_PX = 18
    private const val MIN_FREE_WRITE_PX = 50
    private const val MAX_FREE_WRITE_FILL_RATIO = 0.45f

    /** Evaluates full-resolution [paintPixels] (`ARGB_8888`) against [target]. */
    fun grade(paintPixels: IntArray, target: WritingTargetMap): WritingGradeResult {
        val tw = target.width
        val th = target.height
        val div = target.scaleDiv
        val fw = target.fullWidth

        // Downsample paint occupancy into tw × th boolean grid (true if any pixel in the 2×2 block is painted).
        val painted = BooleanArray(tw * th)
        var guidedTotal = 0
        var guidedInside = 0
        var guidedHalo = 0
        var freeWritePx = 0

        for (y in 0 until th) {
            val fy0 = y * div
            val rowOff = y * tw
            for (x in 0 until tw) {
                val fx0 = x * div
                var hasInk = false
                outer@ for (dy in 0 until div) {
                    val fRow = (fy0 + dy) * fw + fx0
                    for (dx in 0 until div) {
                        if ((paintPixels[fRow + dx] ushr 24) >= 0x40) {
                            hasInk = true
                            break@outer
                        }
                    }
                }
                if (!hasInk) continue
                val idx = rowOff + x
                painted[idx] = true
                when (target.zones[idx]) {
                    WritingTargetMap.ZONE_CHANNEL -> {
                        guidedTotal++
                        guidedInside++
                    }
                    WritingTargetMap.ZONE_HALO -> {
                        guidedTotal++
                        guidedHalo++
                    }
                    WritingTargetMap.ZONE_OUTSIDE -> {
                        guidedTotal++
                    }
                    WritingTargetMap.ZONE_FREE -> {
                        freeWritePx++
                    }
                    // ZONE_IGNORE: ignore accidental touches on top-right picture card
                }
            }
        }

        val practiceSlots = target.slots.filter { !it.isDemo }
        val totalPractice = practiceSlots.size.coerceAtLeast(1)

        if (guidedTotal + freeWritePx < MIN_TOTAL_PAINT_PX) {
            return WritingGradeResult(
                empty = true,
                score = 0,
                stars = 0,
                neatnessPct = 0,
                coveragePct = 0,
                attemptedSlots = 0,
                totalPracticeSlots = totalPractice,
                practicedFreeWrite = false,
                feedback = WritingFeedbackKind.EMPTY,
            )
        }

        var attemptedPracticeCount = 0
        var evaluatedCount = 0
        var coverageSum = 0f
        var slotNeatnessSum = 0f

        for (slot in target.slots) {
            val b = slot.bounds
            var slotPaint = 0
            var slotInside = 0
            var slotHalo = 0
            var slotOutside = 0
            for (y in b.top until b.bottom) {
                val row = y * tw
                for (x in b.left until b.right) {
                    val idx = row + x
                    if (!painted[idx]) continue
                    val z = target.zones[idx]
                    if (z == WritingTargetMap.ZONE_FREE || z == WritingTargetMap.ZONE_IGNORE) continue
                    slotPaint++
                    when (z) {
                        WritingTargetMap.ZONE_CHANNEL -> slotInside++
                        WritingTargetMap.ZONE_HALO -> slotHalo++
                        else -> slotOutside++
                    }
                }
            }
            if (slotPaint < MIN_SLOT_PAINT_PX) continue

            // Coverage: fraction of checkpoints hit within generous channel radius.
            val hitR = max(4f, slot.channelRadius * 1.15f)
            val hitRi = ceil(hitR).toInt()
            val hitR2 = hitR * hitR
            var hits = 0
            for (cp in slot.checkpoints) {
                var hit = false
                val x0 = (cp.x - hitRi).coerceIn(0, tw - 1)
                val x1 = (cp.x + hitRi).coerceIn(0, tw - 1)
                val y0 = (cp.y - hitRi).coerceIn(0, th - 1)
                val y1 = (cp.y + hitRi).coerceIn(0, th - 1)
                loop@ for (y in y0..y1) {
                    val dy = (y - cp.y).toFloat()
                    val dy2 = dy * dy
                    val row = y * tw
                    for (x in x0..x1) {
                        if (!painted[row + x]) continue
                        val dx = (x - cp.x).toFloat()
                        if (dx * dx + dy2 <= hitR2) {
                            hit = true
                            break@loop
                        }
                    }
                }
                if (hit) hits++
            }
            val cov = if (slot.checkpoints.isEmpty()) 1f else hits.toFloat() / slot.checkpoints.size
            // Weight soft halo lightly (kids' strokes slightly kiss the outline border).
            val denom = slotInside + 0.30f * slotHalo + 1.0f * slotOutside
            val neat = if (denom <= 0f) 0f else (slotInside + 0.15f * slotHalo) / denom

            evaluatedCount++
            if (!slot.isDemo) attemptedPracticeCount++
            coverageSum += cov
            slotNeatnessSum += neat.coerceIn(0f, 1f)
        }

        val freeArea = target.freeWriteRect?.area?.coerceAtLeast(1) ?: 1
        val freeFillRatio = freeWritePx.toFloat() / freeArea
        val practicedFreeWrite = freeWritePx >= MIN_FREE_WRITE_PX && freeFillRatio <= MAX_FREE_WRITE_FILL_RATIO

        val globalNeatness = if (guidedTotal > 0) {
            ((guidedInside + 0.35f * guidedHalo) / guidedTotal.toFloat()).coerceIn(0f, 1f)
        } else if (practicedFreeWrite) {
            0.85f
        } else {
            0f
        }

        val avgCoverage = if (evaluatedCount > 0) (coverageSum / evaluatedCount).coerceIn(0f, 1f) else 0f
        val avgSlotNeatness = if (evaluatedCount > 0) (slotNeatnessSum / evaluatedCount).coerceIn(0f, 1f) else globalNeatness
        val blendedNeatness = (0.55f * avgSlotNeatness + 0.45f * globalNeatness).coerceIn(0f, 1f)

        // Finishing >= 65% of practice slots earns full completion credit so young kids aren't
        // harshly penalized if they stop after 10+ neat letters; finishing fewer scales smoothly.
        val completionTarget = max(1f, totalPractice * 0.65f)
        val completionCredit = (attemptedPracticeCount.toFloat() / completionTarget).coerceIn(0f, 1f)

        val quality = 0.52f * avgCoverage + 0.48f * blendedNeatness
        var rawScore = (quality * 0.80f + completionCredit * 0.20f) * 100f
        if (practicedFreeWrite) rawScore += 4f

        // Anti-scribble guard: painting wildly across the whole page can never achieve a high score.
        if (globalNeatness < 0.35f) {
            rawScore = min(rawScore, 20f + globalNeatness * 90f)
        } else if (globalNeatness < 0.55f) {
            rawScore = min(rawScore, 68f)
        }

        // Only free-writing with zero traced letters still gets a kind starter score.
        if (evaluatedCount == 0 && practicedFreeWrite) {
            rawScore = 65f
        }

        val score = rawScore.roundToInt().coerceIn(10, 100)
        val stars = when {
            score >= 88 -> 3
            score >= 65 -> 2
            else -> 1
        }
        val neatPct = (blendedNeatness * 100f).roundToInt().coerceIn(0, 100)
        val covPct = (avgCoverage * 100f).roundToInt().coerceIn(0, 100)

        val feedback = when {
            score >= 92 -> WritingFeedbackKind.EXCELLENT
            score >= 80 && attemptedPracticeCount < (totalPractice * 0.5f) -> WritingFeedbackKind.GOOD_PRACTICE_MORE
            score >= 80 -> WritingFeedbackKind.GREAT
            neatPct + 12 < covPct -> WritingFeedbackKind.STAY_INSIDE_MORE
            covPct + 12 < neatPct -> WritingFeedbackKind.TRACE_FULL_STROKES
            attemptedPracticeCount < (totalPractice * 0.4f) && neatPct >= 75 -> WritingFeedbackKind.GOOD_PRACTICE_MORE
            else -> WritingFeedbackKind.KEEP_TRYING
        }

        return WritingGradeResult(
            empty = false,
            score = score,
            stars = stars,
            neatnessPct = neatPct,
            coveragePct = covPct,
            attemptedSlots = attemptedPracticeCount,
            totalPracticeSlots = totalPractice,
            practicedFreeWrite = practicedFreeWrite,
            feedback = feedback,
        )
    }
}
