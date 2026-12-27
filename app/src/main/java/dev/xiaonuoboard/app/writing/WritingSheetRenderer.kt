package dev.xiaonuoboard.app.writing

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.graphics.Typeface
import dev.xiaonuoboard.app.engine.CanvasSpec
import dev.xiaonuoboard.app.i18n.AppStrings
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/**
 * Renders **Scheme A (经典四线三格字帖风)** for any [WritingCard] at 1200×1600 (`3:4`):
 *  - [underlay]: soft four-line guides, dashed centerlines, green start dots, and free-write hint
 *    drawn *under* the child's ink so strokes never get hidden by guides.
 *  - [overlay]: crisp hollow letter outer contours (interiors cleared transparent!) + top-right
 *    illustration & word box drawn *over* the child's ink so contours stay razor-sharp on E-Ink.
 *  - [targetMap]: exact 1/2-scale geometric target map for [WritingGrader].
 */
object WritingSheetRenderer {

    class RenderedSheet(
        val underlay: Bitmap,
        val overlay: Bitmap,
        val targetMap: WritingTargetMap,
    ) {
        fun recycle() {
            underlay.recycle()
            overlay.recycle()
        }
    }

    private val STROKE_BADGE_COLORS = intArrayOf(
        0xFF1E88E5.toInt(), // 1: blue
        0xFFE52421.toInt(), // 2: red
        0xFF2EAD3E.toInt(), // 3: green
        0xFFFF8F00.toInt(), // 4: orange
        0xFF8E24AA.toInt(), // 5: purple
    )

    fun render(
        pack: WritingPack,
        card: WritingCard,
        illustration: Bitmap?,
        strings: AppStrings,
    ): RenderedSheet {
        val w = CanvasSpec.WIDTH // 1200
        val h = CanvasSpec.HEIGHT // 1600
        val underlay = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val overlay = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val uCanvas = Canvas(underlay)
        val oCanvas = Canvas(overlay)
        val target = WritingTargetMap(w, h, scaleDiv = 2)

        val marginX = 34f
        val topY = 26f
        val showcaseBottom = 438f

        // ---------------- 1. Top Showcase: Left Demo Box + Right Word/Illustration Box ----------------
        val demoRect = RectF(marginX, topY, 668f, showcaseBottom)
        val wordRect = RectF(692f, topY, w - marginX, showcaseBottom)

        // Ignore accidental strokes on the top-right picture card when auto-grading.
        target.markRect(wordRect.left - 8f, wordRect.top - 8f, wordRect.right + 8f, wordRect.bottom + 8f, WritingTargetMap.ZONE_IGNORE)

        drawTopDemoBox(uCanvas, oCanvas, demoRect, card, target, strings)
        drawTopWordBox(oCanvas, wordRect, card, illustration)

        // ---------------- 2. Three Standard Four-Line Practice Rows ----------------
        val rowsTop = showcaseBottom + 24f
        val rowsBottom = h - 24f
        val rowGap = 20f
        val rowTotalH = (rowsBottom - rowsTop - rowGap * 2f) / 3f

        val row1Top = rowsTop
        val row2Top = rowsTop + rowTotalH + rowGap
        val row3Top = rowsTop + (rowTotalH + rowGap) * 2f

        val upperChar = card.upper.trim()
        val lowerChar = card.lower.trim()

        // Row 1: Uppercase repeated 5× (first 2 guided, last 3 pure hollow)
        drawPracticeRow(
            uCanvas, oCanvas, target,
            rowRect = RectF(marginX, row1Top, w - marginX, row1Top + rowTotalH),
            leftLabel = strings.writingRowUpper(upperChar),
            rightLabel = strings.writingRowGuidedHint,
            items = List(5) { idx -> RowItem(upperChar, guided = idx < 2) },
            hasFreeZone = false,
            freeHint = "",
        )

        if (card.hasLower) {
            // Row 2: Lowercase repeated 6× (first 2 guided, last 4 pure hollow)
            drawPracticeRow(
                uCanvas, oCanvas, target,
                rowRect = RectF(marginX, row2Top, w - marginX, row2Top + rowTotalH),
                leftLabel = strings.writingRowLower(lowerChar),
                rightLabel = strings.writingRowMidlineHint,
                items = List(6) { idx -> RowItem(lowerChar, guided = idx < 2) },
                hasFreeZone = false,
                freeHint = "",
            )
            // Row 3: Uppercase+Lowercase pairs (2 pairs = 4 letters) on left + free-write zone on right
            drawPracticeRow(
                uCanvas, oCanvas, target,
                rowRect = RectF(marginX, row3Top, w - marginX, row3Top + rowTotalH),
                leftLabel = strings.writingRowCombo(upperChar + lowerChar),
                rightLabel = strings.writingRowFreeHint,
                items = listOf(
                    RowItem(upperChar, guided = false, pairWithNext = true),
                    RowItem(lowerChar, guided = false),
                    RowItem(upperChar, guided = false, pairWithNext = true),
                    RowItem(lowerChar, guided = false),
                ),
                hasFreeZone = true,
                freeHint = strings.writingTryYourself(upperChar + lowerChar),
            )
        } else {
            // Single-case cards (e.g. future Number / Hanzi packs): Row 2 pure hollow 5×, Row 3 2× + free zone
            drawPracticeRow(
                uCanvas, oCanvas, target,
                rowRect = RectF(marginX, row2Top, w - marginX, row2Top + rowTotalH),
                leftLabel = strings.writingRowPracticeMore(upperChar),
                rightLabel = "",
                items = List(5) { RowItem(upperChar, guided = false) },
                hasFreeZone = false,
                freeHint = "",
            )
            drawPracticeRow(
                uCanvas, oCanvas, target,
                rowRect = RectF(marginX, row3Top, w - marginX, row3Top + rowTotalH),
                leftLabel = strings.writingRowFreeSection(upperChar),
                rightLabel = strings.writingRowFreeHint,
                items = List(2) { RowItem(upperChar, guided = false) },
                hasFreeZone = true,
                freeHint = strings.writingTryYourself(upperChar),
            )
        }

        return RenderedSheet(underlay, overlay, target)
    }

    private data class RowItem(val text: String, val guided: Boolean, val pairWithNext: Boolean = false)

    private fun drawTopDemoBox(
        uCanvas: Canvas,
        oCanvas: Canvas,
        rect: RectF,
        card: WritingCard,
        target: WritingTargetMap,
        strings: AppStrings,
    ) {
        // RGB_565-neutral soft background on underlay; crisp border + header badge on overlay
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFF7F7F7.toInt(); style = Paint.Style.FILL }
        uCanvas.drawRoundRect(rect, 20f, 20f, bgPaint)

        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF111111.toInt(); style = Paint.Style.STROKE; strokeWidth = 4f
        }
        oCanvas.drawRoundRect(rect, 20f, 20f, borderPaint)

        // Header pill tag
        val tagPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF111111.toInt(); style = Paint.Style.FILL }
        val tagTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE; textSize = 22f; typeface = Typeface.DEFAULT_BOLD
        }
        val tagText = strings.writingDemoBadge
        val tagW = tagTextPaint.measureText(tagText) + 32f
        val tagRect = RectF(rect.left + 20f, rect.top + 16f, rect.left + 20f + tagW, rect.top + 54f)
        oCanvas.drawRoundRect(tagRect, 10f, 10f, tagPaint)
        oCanvas.drawText(tagText, tagRect.left + 16f, tagRect.bottom - 10f, tagTextPaint)

        val upperGlyph = WritingGlyphs.get(card.upper)
        val lowerGlyph = if (card.hasLower) WritingGlyphs.get(card.lower) else null

        val gLeft = rect.left + 24f
        val gRight = rect.right - 24f
        val demoAvailW = (gRight - gLeft) - 84f
        val heightScale = 2.02f
        val normTotal = when {
            upperGlyph != null && lowerGlyph != null -> upperGlyph.advance + lowerGlyph.advance + 38f
            upperGlyph != null -> upperGlyph.advance
            else -> 96f
        }
        val scale = minOf(heightScale, demoAvailW / normTotal)
        val capY = rect.top + 108f + (heightScale - scale) * 38f
        val midY = capY + WritingGlyphs.X_MID * scale
        val baseY = capY + WritingGlyphs.BASELINE * scale
        val descY = (capY + WritingGlyphs.DESC_BOTTOM * scale).coerceAtMost(rect.bottom - 18f)
        drawFourLines(uCanvas, gLeft, gRight, capY, midY, baseY, descY)

        val outerW = (20f * scale).coerceIn(30f, 42f)
        val borderThick = 4.4f

        if (upperGlyph != null && lowerGlyph != null) {
            val totalAdv = normTotal * scale
            val startX = rect.centerX() - totalAdv / 2f
            drawHollowGlyph(uCanvas, oCanvas, upperGlyph, startX, capY, scale, outerW, borderThick, guided = true, showStrokeNumbers = true)
            target.addGlyphSlot(upperGlyph, startX, capY, scale, outerW, isDemo = true)

            val lowerX = startX + (upperGlyph.advance + 38f) * scale
            drawHollowGlyph(uCanvas, oCanvas, lowerGlyph, lowerX, capY, scale, outerW * 0.90f, borderThick, guided = true, showStrokeNumbers = true)
            target.addGlyphSlot(lowerGlyph, lowerX, capY, scale, outerW * 0.90f, isDemo = true)
        } else if (upperGlyph != null) {
            val startX = rect.centerX() - (upperGlyph.advance * scale) / 2f
            drawHollowGlyph(uCanvas, oCanvas, upperGlyph, startX, capY, scale, outerW, borderThick, guided = true, showStrokeNumbers = true)
            target.addGlyphSlot(upperGlyph, startX, capY, scale, outerW, isDemo = true)
        } else {
            drawFallbackTextGlyph(oCanvas, card.upper, rect.centerX(), baseY, baseY - capY, 4.5f)
            target.addBoxSlot(rect.left + 80f, capY, rect.right - 80f, baseY, isDemo = true)
        }
    }

    private fun drawTopWordBox(
        oCanvas: Canvas,
        rect: RectF,
        card: WritingCard,
        illustration: Bitmap?,
    ) {
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; style = Paint.Style.FILL }
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF111111.toInt(); style = Paint.Style.STROKE; strokeWidth = 4f
        }
        oCanvas.drawRoundRect(rect, 20f, 20f, fillPaint)
        oCanvas.drawRoundRect(rect, 20f, 20f, borderPaint)

        // Illustration in upper 62% of the card
        val illusSize = 216f
        val illusLeft = rect.centerX() - illusSize / 2f
        val illusTop = rect.top + 22f
        val illusDst = RectF(illusLeft, illusTop, illusLeft + illusSize, illusTop + illusSize)
        if (illustration != null && !illustration.isRecycled) {
            val bmpPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            val bw = illustration.width.toFloat()
            val bh = illustration.height.toFloat()
            if (bw > 0f && bh > 0f) {
                val s = minOf(illusDst.width() / bw, illusDst.height() / bh)
                val dw = bw * s
                val dh = bh * s
                val fitted = RectF(
                    illusDst.centerX() - dw / 2f,
                    illusDst.centerY() - dh / 2f,
                    illusDst.centerX() + dw / 2f,
                    illusDst.centerY() + dh / 2f,
                )
                oCanvas.drawBitmap(illustration, null, fitted, bmpPaint)
            }
        }

        // Bold word with highlighted red underlined initial letter(s)
        val word = card.word.trim()
        if (word.isNotEmpty()) {
            val wordY = rect.top + 322f
            val wordPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                textSize = if (word.length <= 7) 76f else 62f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                color = 0xFF111111.toInt()
            }
            val hiPaint = Paint(wordPaint).apply { color = 0xFFE52421.toInt() }
            val prefixLen = card.highlightPrefixLen.coerceIn(0, word.length)
            val head = word.substring(0, prefixLen)
            val tail = word.substring(prefixLen)
            val headW = wordPaint.measureText(head)
            val tailW = wordPaint.measureText(tail)
            val startX = rect.centerX() - (headW + tailW) / 2f
            if (head.isNotEmpty()) {
                oCanvas.drawText(head, startX, wordY, hiPaint)
                val ulPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = 0xFFE52421.toInt(); strokeWidth = 6f; strokeCap = Paint.Cap.ROUND
                }
                oCanvas.drawLine(startX + 2f, wordY + 12f, startX + headW - 2f, wordY + 12f, ulPaint)
            }
            if (tail.isNotEmpty()) {
                oCanvas.drawText(tail, startX + headW, wordY, wordPaint)
            }
        }

        // Subtitle below word
        if (card.subtitle.isNotBlank()) {
            val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                textSize = 27f
                color = 0xFF555555.toInt()
                typeface = Typeface.DEFAULT_BOLD
                textAlign = Paint.Align.CENTER
            }
            oCanvas.drawText(card.subtitle, rect.centerX(), rect.bottom - 24f, subPaint)
        }
    }

    private fun drawPracticeRow(
        uCanvas: Canvas,
        oCanvas: Canvas,
        target: WritingTargetMap,
        rowRect: RectF,
        leftLabel: String,
        rightLabel: String,
        items: List<RowItem>,
        hasFreeZone: Boolean,
        freeHint: String,
    ) {
        // Row title strip above the four-line box
        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 22f; color = 0xFF424142.toInt(); typeface = Typeface.DEFAULT_BOLD
        }
        uCanvas.drawText(leftLabel, rowRect.left + 8f, rowRect.top + 22f, labelPaint)
        if (rightLabel.isNotBlank()) {
            val rPaint = Paint(labelPaint).apply { textAlign = Paint.Align.RIGHT; color = 0xFF636563.toInt() }
            uCanvas.drawText(rightLabel, rowRect.right - 8f, rowRect.top + 22f, rPaint)
        }

        val box = RectF(rowRect.left, rowRect.top + 32f, rowRect.right, rowRect.bottom)
        val boxBorder = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFC6C7C6.toInt(); style = Paint.Style.STROKE; strokeWidth = 2.5f
        }
        uCanvas.drawRoundRect(box, 14f, 14f, boxBorder)

        val gLeft = box.left + 18f
        val gRight = box.right - 18f
        val divX = if (hasFreeZone) box.left + box.width() * 0.62f else gRight
        val traceLeft = gLeft + 18f
        val traceRight = if (hasFreeZone) divX - 20f else gRight - 18f
        val availW = (traceRight - traceLeft).coerceAtLeast(100f)

        // Compute scale clamped by BOTH vertical box height AND horizontal row width so even wide
        // letters (W, M, m) and Row 3 Aa pairs never clip the box border or cross the free-write divider.
        val glyphs = items.map { WritingGlyphs.get(it.text) }
        val totalNormAdv = glyphs.sumOf { (it?.advance ?: 82f).toDouble() }.toFloat().coerceAtLeast(1f)
        val pairCount = items.count { it.pairWithNext }
        val normalGaps = max(0, items.size - 1 - pairCount)
        val pairGap = 10f
        val minNormalGap = 22f
        val strokePad = 36f
        val heightScale = ((box.height() - 56f) / WritingGlyphs.DESC_BOTTOM).coerceIn(1.2f, 1.95f)
        val widthScale = ((availW - pairCount * pairGap - normalGaps * minNormalGap - strokePad) / totalNormAdv).coerceAtLeast(0.95f)
        val scale = minOf(heightScale, widthScale)

        val outerW = (18f * scale).coerceIn(22f, 34f)
        val borderThick = 3.6f

        val totalV = WritingGlyphs.DESC_BOTTOM * scale
        val capY = box.top + ((box.height() - totalV) / 2f).coerceAtLeast(24f)
        val midY = capY + WritingGlyphs.X_MID * scale
        val baseY = capY + WritingGlyphs.BASELINE * scale
        val descY = (capY + WritingGlyphs.DESC_BOTTOM * scale).coerceAtMost(box.bottom - 12f)
        drawFourLines(uCanvas, gLeft, gRight, capY, midY, baseY, descY)

        // Distribute remaining horizontal space evenly across normalGaps so letters stay cleanly centered.
        val innerLeft = traceLeft + outerW * 0.5f
        val innerRight = traceRight - outerW * 0.5f
        val innerW = (innerRight - innerLeft).coerceAtLeast(100f)
        val totalGlyphW = totalNormAdv * scale
        val stepGap = if (normalGaps > 0) {
            ((innerW - totalGlyphW - pairCount * pairGap) / normalGaps).coerceIn(minNormalGap, 110f)
        } else {
            0f
        }
        val usedWidth = totalGlyphW + pairCount * pairGap + normalGaps * stepGap
        var cursorX = innerLeft + ((innerW - usedWidth) / 2f).coerceAtLeast(0f)

        for (i in items.indices) {
            val item = items[i]
            val g = glyphs[i]
            val adv = (g?.advance ?: 82f) * scale
            if (g != null) {
                val strokeW = if (item.text.firstOrNull()?.isLowerCase() == true) outerW * 0.90f else outerW
                drawHollowGlyph(uCanvas, oCanvas, g, cursorX, capY, scale, strokeW, borderThick, guided = item.guided, showStrokeNumbers = false)
                target.addGlyphSlot(g, cursorX, capY, scale, strokeW, isDemo = false)
            } else {
                drawFallbackTextGlyph(oCanvas, item.text, cursorX + adv / 2f, baseY, baseY - capY, borderThick)
                target.addBoxSlot(cursorX, capY, cursorX + adv, baseY, isDemo = false)
            }
            cursorX += adv + if (item.pairWithNext) pairGap else stepGap
        }

        if (hasFreeZone) {
            val divPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xFFA5A6A5.toInt()
                style = Paint.Style.STROKE
                strokeWidth = 3f
                pathEffect = DashPathEffect(floatArrayOf(10f, 10f), 0f)
            }
            uCanvas.drawLine(divX, box.top + 16f, divX, box.bottom - 16f, divPaint)

            val hintPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xFFC6C7C6.toInt()
                textSize = 30f
                typeface = Typeface.DEFAULT_BOLD
                textAlign = Paint.Align.CENTER
            }
            uCanvas.drawText(freeHint, (divX + box.right) / 2f, (midY + baseY) / 2f + 10f, hintPaint)

            // Mark the free-writing zone so strokes here are rewarded and never penalized.
            target.markRect(divX + 6f, box.top + 6f, box.right - 6f, box.bottom - 6f, WritingTargetMap.ZONE_FREE, overwrite = true)
        }
    }

    private fun drawFourLines(canvas: Canvas, left: Float, right: Float, capY: Float, midY: Float, baseY: Float, descY: Float) {
        // RGB_565-neutral grays so BOOX SurfaceView renders pure neutral lines with zero color tint.
        val topPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFA5A6A5.toInt(); strokeWidth = 2.2f }
        val midPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF848684.toInt(); strokeWidth = 2.4f
            pathEffect = DashPathEffect(floatArrayOf(12f, 10f), 0f)
        }
        val basePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF212121.toInt(); strokeWidth = 3.2f }
        val descPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFC6C7C6.toInt(); strokeWidth = 1.8f }

        canvas.drawLine(left, capY, right, capY, topPaint)
        canvas.drawLine(left, midY, right, midY, midPaint)
        canvas.drawLine(left, baseY, right, baseY, basePaint)
        canvas.drawLine(left, descY, right, descY, descPaint)
    }

    /**
     * Draws one hollow glyph into an offscreen layer so:
     *  - Pass 1 draws thick black outer stroke;
     *  - Pass 2 clears (`PorterDuff.Mode.CLEAR`) the inner tracing channel completely transparent!
     *  - Underlay receives optional pale dashed centerline + green start dot (drawn *under* child ink).
     *  - Overlay receives the crisp hollow contour + optional numbered stroke-order badges.
     */
    private fun drawHollowGlyph(
        uCanvas: Canvas,
        oCanvas: Canvas,
        glyph: WritingGlyphs.Glyph,
        originX: Float,
        originY: Float,
        scale: Float,
        outerStrokeWidth: Float,
        borderThickness: Float,
        guided: Boolean,
        showStrokeNumbers: Boolean,
    ) {
        val paths = glyph.strokes.map { stroke ->
            Path().apply {
                val p0 = stroke.points.first()
                moveTo(originX + p0.x * scale, originY + p0.y * scale)
                for (i in 1 until stroke.points.size) {
                    val p = stroke.points[i]
                    lineTo(originX + p.x * scale, originY + p.y * scale)
                }
            }
        }

        // Draw hollow outline on an isolated saveLayer on oCanvas so CLEAR only cuts our own black stroke,
        // never erasing unrelated parts of overlay!
        val pad = outerStrokeWidth + 32f
        val saveBounds = RectF(
            originX - pad,
            originY - pad,
            originX + glyph.advance * scale + pad,
            originY + WritingGlyphs.DESC_BOTTOM * scale + pad,
        )
        val saveCount = oCanvas.saveLayer(saveBounds, null)
        val outerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF111111.toInt()
            style = Paint.Style.STROKE
            strokeWidth = outerStrokeWidth
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        val innerClearPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = max(4f, outerStrokeWidth - borderThickness * 2f)
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
        }
        for (p in paths) oCanvas.drawPath(p, outerPaint)
        for (p in paths) oCanvas.drawPath(p, innerClearPaint)
        oCanvas.restoreToCount(saveCount)

        if (guided) {
            val dashPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xFF848684.toInt()
                style = Paint.Style.STROKE
                strokeWidth = if (showStrokeNumbers) 3.2f else 2.6f
                strokeCap = Paint.Cap.ROUND
                pathEffect = DashPathEffect(floatArrayOf(9f, 9f), 0f)
            }
            for (p in paths) uCanvas.drawPath(p, dashPaint)

            if (!showStrokeNumbers && glyph.strokes.isNotEmpty()) {
                val st = glyph.strokes.first().start
                val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = 0xFF2EAD3E.toInt(); style = Paint.Style.FILL
                }
                uCanvas.drawCircle(originX + st.x * scale, originY + st.y * scale, 7f, dotPaint)
            }
        }

        if (showStrokeNumbers) {
            val placed = ArrayList<Pair<Float, Float>>()
            val badgeR = 16f
            val badgeFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
            val badgeText = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE; textSize = 20f; typeface = Typeface.DEFAULT_BOLD; textAlign = Paint.Align.CENTER
            }
            glyph.strokes.forEachIndexed { idx, stroke ->
                val dir = stroke.startDirection()
                // Offset badge slightly behind/beside start point so consecutive strokes starting at the same vertex (like A) don't collide.
                var bx = originX + stroke.start.x * scale - dir.x * (outerStrokeWidth * 0.58f)
                var by = originY + stroke.start.y * scale - dir.y * (outerStrokeWidth * 0.58f)
                for ((px, py) in placed) {
                    val dx = bx - px
                    val dy = by - py
                    if (dx * dx + dy * dy < (badgeR * 2.2f) * (badgeR * 2.2f)) {
                        bx += badgeR * 2.3f
                    }
                }
                placed += bx to by
                val color = STROKE_BADGE_COLORS[idx % STROKE_BADGE_COLORS.size]
                badgeFill.color = color
                oCanvas.drawCircle(bx, by, badgeR, badgeFill)
                oCanvas.drawText((idx + 1).toString(), bx, by + 7f, badgeText)

                // Draw small direction arrow along stroke 1
                if (idx == 0 && stroke.points.size >= 2) {
                    val ax = originX + stroke.start.x * scale + dir.x * 26f
                    val ay = originY + stroke.start.y * scale + dir.y * 26f
                    val ex = ax + dir.x * 34f
                    val ey = ay + dir.y * 34f
                    val arrowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        this.color = color; style = Paint.Style.STROKE; strokeWidth = 4.5f; strokeCap = Paint.Cap.ROUND
                    }
                    uCanvas.drawLine(ax, ay, ex, ey, arrowPaint)
                    val ang = atan2(ey - ay, ex - ax).toDouble()
                    val headLen = 13.0
                    val p1x = (ex - headLen * cos(ang - 0.55)).toFloat()
                    val p1y = (ey - headLen * sin(ang - 0.55)).toFloat()
                    val p2x = (ex - headLen * cos(ang + 0.55)).toFloat()
                    val p2y = (ey - headLen * sin(ang + 0.55)).toFloat()
                    uCanvas.drawLine(ex, ey, p1x, p1y, arrowPaint)
                    uCanvas.drawLine(ex, ey, p2x, p2y, arrowPaint)
                }
            }
        }
    }

    /** Fallback hollow text outline for external packs containing characters outside [WritingGlyphs] (e.g. Hanzi). */
    private fun drawFallbackTextGlyph(canvas: Canvas, text: String, centerX: Float, baseY: Float, heightPx: Float, strokeW: Float) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF111111.toInt()
            style = Paint.Style.STROKE
            strokeWidth = strokeW
            textSize = heightPx * 1.05f
            typeface = Typeface.DEFAULT_BOLD
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText(text, centerX, baseY, paint)
    }
}
