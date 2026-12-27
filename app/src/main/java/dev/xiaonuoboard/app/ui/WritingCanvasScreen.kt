package dev.xiaonuoboard.app.ui

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Rect as UiRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import dev.xiaonuoboard.app.AppContainer
import dev.xiaonuoboard.app.data.BitmapIO
import dev.xiaonuoboard.app.data.SaveTickGate
import dev.xiaonuoboard.app.eink.BooxSdkMode
import dev.xiaonuoboard.app.eink.DiagLog
import dev.xiaonuoboard.app.eink.EinkMode
import dev.xiaonuoboard.app.eink.OnyxEinkBridge
import dev.xiaonuoboard.app.engine.BrushSize
import dev.xiaonuoboard.app.engine.CanvasSpec
import dev.xiaonuoboard.app.engine.ColoringCanvasController
import dev.xiaonuoboard.app.engine.KaleidoPalette
import dev.xiaonuoboard.app.engine.Tool
import dev.xiaonuoboard.app.i18n.AppStrings
import dev.xiaonuoboard.app.i18n.LocalAppStrings
import dev.xiaonuoboard.app.ui.canvas.ColoringCanvasView
import dev.xiaonuoboard.app.writing.WritingCard
import dev.xiaonuoboard.app.writing.WritingFeedbackKind
import dev.xiaonuoboard.app.writing.WritingGradeResult
import dev.xiaonuoboard.app.writing.WritingGrader
import dev.xiaonuoboard.app.writing.WritingIllustrationFormat
import dev.xiaonuoboard.app.writing.WritingPack
import dev.xiaonuoboard.app.writing.WritingSheetRenderer
import dev.xiaonuoboard.app.writing.WritingTargetMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.roundToInt

/** Loaded writing worksheet session (Scheme A 4-line sheet + grading target map). */
private class WritingSession(
    val pack: WritingPack,
    val card: WritingCard,
    val cardIndex: Int,
    val controller: ColoringCanvasController,
    val sheet: WritingSheetRenderer.RenderedSheet,
) {
    val targetMap: WritingTargetMap get() = sheet.targetMap
    fun recycle() = sheet.recycle()
}

/** 8 vivid BOOX Notes colors that match hardware preview 1:1 on Kaleido 3. */
private val WRITING_PEN_COLOR_IDS = listOf(
    "black", "red", "navy_blue", "green", "orange", "purple", "sky_blue", "orange_red",
)

/**
 * Full-width handwriting practice canvas (Scheme A · 经典四线三格字帖风) with BOOX SDK hardware
 * direct writing, Vector/PNG illustration comparison toggle, auto-save, and one-tap Auto-Grading.
 */
@OptIn(FlowPreview::class)
@Composable
fun WritingCanvasScreen(
    container: AppContainer,
    packId: String,
    cardId: String,
    onOpenCard: (String) -> Unit,
    onBack: () -> Unit,
) {
    val str = LocalAppStrings.current
    val settings by container.settings.settings.collectAsState()
    val format = settings.writingIllustrationFormat

    @Suppress("ProduceStateDoesNotAssignValue")
    val loaded by produceState<Pair<Boolean, WritingSession?>>(false to null, packId, cardId, format) {
        value = true to withContext(Dispatchers.Default) {
            runCatching { loadWritingSession(container, packId, cardId, format, str) }.getOrNull()
        }
    }

    val s = loaded.second
    if (s == null) {
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
            Text(if (loaded.first) str.canvasLoadError else str.canvasLoading, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            if (loaded.first) {
                Spacer(Modifier.height(16.dp))
                EinkButton(str.backArrow) { onBack() }
            }
        }
        return
    }

    val controller = s.controller
    val rootView = LocalView.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val ioJobs = remember(packId, cardId, format) { JobTracker() }
    val writingColors = remember {
        WRITING_PEN_COLOR_IDS.mapNotNull { id -> KaleidoPalette.CRAYONS.firstOrNull { it.id == id } }
    }

    var tool by remember { mutableStateOf(Tool.CRAYON) }
    var brush by remember { mutableStateOf(BrushSize.MEDIUM) }
    var color by remember { mutableIntStateOf(writingColors.first().argb) }
    var zoom by remember { mutableFloatStateOf(1f) }
    var sizePopup by remember { mutableStateOf(false) }
    var confirmReset by remember { mutableStateOf(false) }
    var gradeResult by remember { mutableStateOf<WritingGradeResult?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var messageSeq by remember { mutableIntStateOf(0) }
    var crayonBounds by remember { mutableStateOf<UiRect?>(null) }
    var eraserBounds by remember { mutableStateOf<UiRect?>(null) }
    var canvasAreaBounds by remember { mutableStateOf<UiRect?>(null) }
    val saveTicks = remember(controller) { MutableStateFlow(0) }
    val saveGate = remember(controller) { SaveTickGate() }
    val saveDeferred = remember(controller) { AtomicBoolean(false) }
    var canvasView by remember(controller) { mutableStateOf<ColoringCanvasView?>(null) }

    fun showMessage(text: String) {
        message = text
        messageSeq++
    }

    val zoomLabel = if (zoom > 1.01f) "${String.format(Locale.US, "%.1f", zoom)}×" else null
    val chromeKey = listOf(confirmReset, gradeResult, message, sizePopup, tool, brush, color, zoomLabel, format)
    var chromeMounted by remember(s) { mutableStateOf(false) }
    LaunchedEffect(s, chromeKey) {
        if (!chromeMounted) {
            chromeMounted = true
            OnyxEinkBridge.setViewDefaultMode(rootView, EinkMode.NORMAL)
            OnyxEinkBridge.refreshHostUi(rootView, EinkMode.NORMAL)
            return@LaunchedEffect
        }
        val view = canvasView
        if (view != null && !view.isReleased) {
            view.notifyChromeUiChanged(rootView)
        } else {
            OnyxEinkBridge.refreshHostUi(rootView, EinkMode.NORMAL)
        }
    }

    controller.tool = tool
    controller.brushSize = brush
    controller.color = color
    controller.stayInsideLines = false
    controller.stylusOnly = settings.stylusOnly

    fun saveNow(force: Boolean = false): Job? {
        val view = canvasView ?: return null
        if (view.isReleased) return null
        if (!force && view.isStroking) {
            saveDeferred.set(true)
            return null
        }
        saveDeferred.set(false)
        val pixels = view.snapshotPixels()
        saveGate.markSnapshotQueued(saveTicks.value)
        return ioJobs.track(container.appScope.launch {
            var bmp: Bitmap? = null
            try {
                bmp = Bitmap.createBitmap(pixels, controller.width, controller.height, Bitmap.Config.ARGB_8888)
                container.writingProgress.savePaint(s.pack.id, s.card.id, bmp)
                saveGate.markSaveSucceeded()
            } catch (e: Exception) {
                saveGate.markSaveFailed()
                DiagLog.log(DiagLog.SAVE, "writing save failed: ${e.message}")
            } finally {
                bmp?.recycle()
            }
        })
    }

    fun runAutoGrade() {
        val view = canvasView ?: return
        if (view.isReleased) return
        sizePopup = false
        confirmReset = false
        saveNow(force = true)
        val pixels = view.snapshotPixels()
        val target = s.targetMap
        val pId = s.pack.id
        val cId = s.card.id
        ioJobs.track(container.appScope.launch(Dispatchers.Default) {
            val res = WritingGrader.grade(pixels, target)
            if (!res.empty) {
                container.writingProgress.recordGrade(pId, cId, res.score, res.stars)
            }
            withContext(Dispatchers.Main) {
                if (!view.isReleased) {
                    if (res.empty) {
                        showMessage(str.writingGradeEmpty)
                    } else {
                        gradeResult = res
                    }
                }
            }
        })
    }

    LaunchedEffect(confirmReset) {
        if (confirmReset) {
            delay(5_000L)
            confirmReset = false
        }
    }
    LaunchedEffect(sizePopup) {
        if (sizePopup) {
            delay(5_000L)
            sizePopup = false
        }
    }
    LaunchedEffect(tool, color) { sizePopup = false }
    LaunchedEffect(message, messageSeq) {
        if (message != null) {
            delay(4_000L)
            while (canvasView?.isPenBusy == true) delay(200L)
            message = null
        }
    }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> canvasView?.setHostResumed(true)
                Lifecycle.Event.ON_PAUSE -> canvasView?.setHostResumed(false)
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(controller) {
        controller.onCommitted = { saveTicks.value = saveTicks.value + 1 }
        saveTicks.drop(1).debounce(600).collect { tick ->
            if (saveGate.shouldRunDebouncedSave(tick)) saveNow()
        }
    }
    DisposableEffect(controller) {
        onDispose {
            controller.onCommitted = null
            canvasView?.prepareForExit(rootView)
            if (saveGate.shouldRunDisposeSave(saveTicks.value, canvasView?.isStroking == true)) {
                saveNow(force = true)
            }
            canvasView?.release()
            canvasView = null
            OnyxEinkBridge.setSdkMode(BooxSdkMode.OFF)
            container.appScope.launch {
                ioJobs.joinAll()
                s.recycle()
            }
        }
    }

    val prevCard = s.pack.cards.getOrNull(s.cardIndex - 1)
    val nextCard = s.pack.cards.getOrNull(s.cardIndex + 1)

    Column(Modifier.fillMaxSize()) {
        // ── Top Toolbar ──
        Row(
            Modifier.fillMaxWidth().height(68.dp).padding(horizontal = 6.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val m = Modifier.weight(1f).fillMaxHeight()
            EinkIconButton(m, onClick = { canvasView?.prepareForExit(rootView); onBack() }) { tint -> KidIcons.BackArrow(tint) }

            // Auto-Grade button (prominent)
            EinkIconTextButton(
                text = str.writingGradeButton,
                modifier = Modifier.weight(1.45f).fillMaxHeight(),
                selected = true,
                fontSize = 15,
                minHeight = 48.dp,
                leading = { tint -> KidIcons.GradeCheck(tint, Modifier.size(24.dp)) },
            ) { runAutoGrade() }

            // Vector / PNG format switch right in the canvas bar so user can compare on the same letter
            if (s.pack.supportsBothFormats) {
                EinkButton(
                    text = if (format == WritingIllustrationFormat.VECTOR) str.writingFormatVector else str.writingFormatPng,
                    modifier = Modifier.weight(1.25f).fillMaxHeight(),
                    fontSize = 14,
                    minHeight = 48.dp,
                ) {
                    val nextFmt = if (format == WritingIllustrationFormat.VECTOR) {
                        WritingIllustrationFormat.PNG
                    } else {
                        WritingIllustrationFormat.VECTOR
                    }
                    canvasView?.prepareForExit(rootView)
                    val pendingSave = if (saveGate.shouldRunDisposeSave(saveTicks.value, canvasView?.isStroking == true)) {
                        saveNow(force = true)
                    } else {
                        null
                    }
                    container.appScope.launch {
                        pendingSave?.join()
                        withContext(Dispatchers.Main) {
                            container.settings.update { it.copy(writingIllustrationFormat = nextFmt) }
                        }
                    }
                }
            }

            EinkIconButton(
                m.onGloballyPositioned { crayonBounds = it.boundsInWindow() },
                selected = tool == Tool.CRAYON,
                onClick = {
                    if (tool == Tool.CRAYON) sizePopup = !sizePopup
                    else {
                        tool = Tool.CRAYON
                        sizePopup = false
                    }
                },
            ) { tint -> KidIcons.Crayon(tint) }

            EinkIconButton(
                m.onGloballyPositioned { eraserBounds = it.boundsInWindow() },
                selected = tool == Tool.ERASER,
                onClick = {
                    if (tool == Tool.ERASER) sizePopup = !sizePopup
                    else {
                        tool = Tool.ERASER
                        sizePopup = false
                    }
                },
            ) { tint -> KidIcons.Eraser(tint) }

            EinkIconButton(
                m,
                onClick = { if (controller.undo() == null) showMessage(str.canvasNothingToUndo) },
            ) { tint -> KidIcons.Undo(tint) }

            if (zoomLabel != null) {
                EinkButton(zoomLabel, m, fontSize = 14, minHeight = 48.dp) {
                    canvasView?.resetZoom()
                }
            }

            if (confirmReset) {
                EinkButton(str.canvasConfirmReset, m, selected = true, fontSize = 14, minHeight = 48.dp) {
                    controller.reset()
                    confirmReset = false
                    gradeResult = null
                }
            } else {
                EinkIconButton(m, onClick = { sizePopup = false; confirmReset = true }) { tint ->
                    KidIcons.ResetPage(tint, Modifier.size(34.dp))
                }
            }
        }

        // ── Full-Width Writing Sheet (BOOX SDK FULL hardware direct writing) ──
        Box(
            Modifier.weight(1f).fillMaxWidth().padding(horizontal = 6.dp)
                .onGloballyPositioned { canvasAreaBounds = it.boundsInWindow() },
        ) {
            AndroidView(
                modifier = Modifier.fillMaxSize().clipToBounds(),
                factory = { ctx ->
                    OnyxEinkBridge.setSdkMode(BooxSdkMode.FULL)
                    ColoringCanvasView(ctx, controller, s.sheet.overlay, s.sheet.underlay).also { v ->
                        v.onZoomChanged = { zoom = it }
                        v.onStrokeEnded = { if (saveDeferred.getAndSet(false)) saveTicks.value = saveTicks.value + 1 }
                        v.setHostResumed(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
                        canvasView = v
                    }
                },
                update = { v ->
                    v.syncToolState(
                        tool = tool,
                        brush = brush,
                        color = color,
                        suspendRaw = confirmReset || sizePopup || gradeResult != null,
                    )
                },
            )

            // Brush size inline popup (BOOX raw drawing suspended while open)
            if (sizePopup) {
                Box(Modifier.matchParentSize().einkClick { sizePopup = false })
                val anchor = if (tool == Tool.ERASER) eraserBounds else crayonBounds
                val area = canvasAreaBounds
                val dotSizes = listOf(BrushSize.THIN to 11.dp, BrushSize.MEDIUM to 19.dp, BrushSize.THICK to 27.dp)
                Row(
                    Modifier
                        .align(Alignment.TopStart)
                        .padding(top = 4.dp)
                        .offset {
                            val popupW = 220.dp.roundToPx()
                            val rawX = if (anchor != null && area != null) {
                                (anchor.center.x - area.left - popupW / 2f).roundToInt()
                            } else {
                                0
                            }
                            val maxX = if (area != null) (area.width - popupW).roundToInt().coerceAtLeast(0) else 0
                            IntOffset(rawX.coerceIn(0, maxX), 0)
                        }
                        .background(Eink.White, Eink.Shape)
                        .border(Eink.Border, Eink.Ink, Eink.Shape)
                        .padding(6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    dotSizes.forEach { (b, dp) ->
                        EinkIconButton(
                            Modifier.width(64.dp).height(56.dp),
                            selected = brush == b,
                            minHeight = 48.dp,
                            onClick = { brush = b; sizePopup = false },
                        ) { tint -> KidIcons.BrushDot(dp, tint, b.label(str)) }
                    }
                }
            }

            // Auto-Grade Result Card Overlay (inline so no Dialog window clashes with BOOX EPD)
            gradeResult?.let { res ->
                Box(
                    Modifier
                        .matchParentSize()
                        .background(Color(0x55FFFFFF))
                        .einkClick { gradeResult = null },
                    contentAlignment = Alignment.Center,
                ) {
                    GradeResultCard(
                        result = res,
                        cardLabel = if (s.card.hasLower) "${s.card.upper} / ${s.card.lower}" else s.card.upper,
                        hasNext = nextCard != null,
                        onContinue = { gradeResult = null },
                        onNext = {
                            gradeResult = null
                            nextCard?.let { nc ->
                                canvasView?.prepareForExit(rootView)
                                onOpenCard(nc.id)
                            }
                        },
                    )
                }
            }
        }

        // ── Bottom Strip: Prev Card | 8 BOOX Pen Colors | Next Card ──
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            EinkButton(
                text = "‹",
                enabled = prevCard != null,
                modifier = Modifier.width(54.dp),
                fontSize = 22,
                minHeight = 48.dp,
            ) {
                prevCard?.let { pc ->
                    canvasView?.prepareForExit(rootView)
                    if (saveGate.shouldRunDisposeSave(saveTicks.value, canvasView?.isStroking == true)) saveNow(force = true)
                    onOpenCard(pc.id)
                }
            }
            Row(
                Modifier
                    .weight(1f)
                    .background(Eink.White, Eink.Shape)
                    .border(Eink.Border, Eink.Ink, Eink.Shape)
                    .padding(horizontal = 6.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                writingColors.forEach { c ->
                    val isSel = c.argb == color
                    val label = c.name(str)
                    Box(
                        Modifier
                            .weight(1f)
                            .height(48.dp)
                            .semantics {
                                contentDescription = label
                                selected = isSel
                            }
                            .einkClick { color = c.argb; tool = Tool.CRAYON },
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            Modifier
                                .offset(y = if (isSel) (-3).dp else 0.dp)
                                .size(if (isSel) 40.dp else 34.dp)
                                .background(Color(c.argb), CircleShape)
                                .border(if (isSel) 5.dp else 2.dp, Eink.Ink, CircleShape),
                        )
                    }
                }
            }
            EinkButton(
                text = "›",
                enabled = nextCard != null,
                modifier = Modifier.width(54.dp),
                fontSize = 22,
                minHeight = 48.dp,
            ) {
                nextCard?.let { nc ->
                    canvasView?.prepareForExit(rootView)
                    if (saveGate.shouldRunDisposeSave(saveTicks.value, canvasView?.isStroking == true)) saveNow(force = true)
                    onOpenCard(nc.id)
                }
            }
        }

        // ── Toast strip ──
        Box(
            Modifier.fillMaxWidth().height(34.dp).padding(horizontal = 6.dp),
            contentAlignment = Alignment.Center,
        ) {
            message?.let { msg ->
                Box(
                    Modifier.background(Eink.Ink, Eink.Shape).einkClick { message = null }
                        .padding(horizontal = 14.dp, vertical = 4.dp),
                ) {
                    Text(msg, color = Eink.White, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
private fun GradeResultCard(
    result: WritingGradeResult,
    cardLabel: String,
    hasNext: Boolean,
    onContinue: () -> Unit,
    onNext: () -> Unit,
) {
    val s = LocalAppStrings.current
    val feedbackText = when (result.feedback) {
        WritingFeedbackKind.EMPTY -> s.writingGradeEmpty
        WritingFeedbackKind.EXCELLENT -> s.writingGradeFeedbackExcellent
        WritingFeedbackKind.GREAT -> s.writingGradeFeedbackGreat
        WritingFeedbackKind.GOOD_PRACTICE_MORE -> s.writingGradeFeedbackGoodMore
        WritingFeedbackKind.STAY_INSIDE_MORE -> s.writingGradeFeedbackStayInside
        WritingFeedbackKind.TRACE_FULL_STROKES -> s.writingGradeFeedbackFullStrokes
        WritingFeedbackKind.KEEP_TRYING -> s.writingGradeFeedbackKeepTrying
    }
    Column(
        Modifier
            .width(440.dp)
            .background(Eink.White, Eink.Shape)
            .border(3.dp, Eink.Ink, Eink.Shape)
            .einkClick { /* consume tap inside card */ }
            .padding(22.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("${s.writingGradeTitle} · $cardLabel", fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
        Text(s.writingGradePoints(result.score), fontSize = 52.sp, fontWeight = FontWeight.ExtraBold)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            for (i in 1..3) {
                if (i <= result.stars) {
                    KidIcons.Star(Eink.Ink, Modifier.size(38.dp))
                } else {
                    KidIcons.StarOutline(Eink.Ink, Modifier.size(38.dp))
                }
            }
        }
        Column(
            Modifier
                .fillMaxWidth()
                .background(Eink.Paper, RoundedCornerShape(10.dp))
                .border(1.5.dp, Eink.Ink, RoundedCornerShape(10.dp))
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(s.writingGradeNeatness(result.neatnessPct), fontSize = 16.sp, fontWeight = FontWeight.Bold)
            Text(s.writingGradeCoverage(result.coveragePct), fontSize = 16.sp, fontWeight = FontWeight.Bold)
            Text(s.writingGradeAttempted(result.attemptedSlots, result.totalPracticeSlots), fontSize = 16.sp, fontWeight = FontWeight.Bold)
            if (result.practicedFreeWrite) {
                Text(s.writingGradeFreeBonus, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
            }
        }
        Text(feedbackText, fontSize = 17.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            EinkButton(s.writingContinueBtn, Modifier.weight(1f), selected = !hasNext, fontSize = 16) { onContinue() }
            if (hasNext) {
                EinkButton(s.writingNextCard, Modifier.weight(1f), selected = true, fontSize = 16) { onNext() }
            }
        }
    }
}

private fun loadWritingSession(
    container: AppContainer,
    packId: String,
    cardId: String,
    format: WritingIllustrationFormat,
    strings: AppStrings,
): WritingSession? {
    val pair = container.writingPacks.findCard(packId, cardId) ?: return null
    val (pack, card) = pair
    val cardIdx = pack.cards.indexOfFirst { it.id == card.id }.coerceAtLeast(0)
    val illus = container.writingPacks.loadIllustrationBitmap(pack, card, format, sizePx = 300)
    val sheet = try {
        WritingSheetRenderer.render(pack, card, illus, strings)
    } finally {
        illus?.recycle()
    }
    val w = CanvasSpec.WIDTH
    val h = CanvasSpec.HEIGHT
    val paintBmp = container.writingProgress.loadPaint(pack.id, card.id)
    val paintPixels = paintBmp?.takeIf { it.width == w && it.height == h }?.let { BitmapIO.pixels(it) }
    paintBmp?.recycle()
    val controller = ColoringCanvasController(w, h, BooleanArray(w * h), paintPixels, closeRadius = 0)
    return WritingSession(pack, card, cardIdx, controller, sheet)
}
