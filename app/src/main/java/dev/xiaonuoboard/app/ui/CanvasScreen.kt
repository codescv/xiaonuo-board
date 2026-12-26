package dev.xiaonuoboard.app.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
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
import dev.xiaonuoboard.app.data.ColoringPage
import dev.xiaonuoboard.app.data.GalleryExporter
import dev.xiaonuoboard.app.data.SaveTickGate
import dev.xiaonuoboard.app.eink.DiagLog
import dev.xiaonuoboard.app.eink.EinkMode
import dev.xiaonuoboard.app.eink.OnyxEinkBridge
import dev.xiaonuoboard.app.eink.RawDrawingGeometry
import dev.xiaonuoboard.app.engine.BrushSize
import dev.xiaonuoboard.app.engine.ColoringCanvasController
import dev.xiaonuoboard.app.engine.KaleidoPalette
import dev.xiaonuoboard.app.engine.PaletteExtractor
import dev.xiaonuoboard.app.engine.Tool
import dev.xiaonuoboard.app.i18n.LocalAppStrings
import dev.xiaonuoboard.app.ui.canvas.ColoringCanvasView
import kotlinx.coroutines.CancellationException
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

/** Everything needed to color one artwork, loaded off the main thread. */
private class CanvasSession(
    val page: ColoringPage,
    val controller: ColoringCanvasController,
    val lineOverlay: Bitmap,
    val ref: Bitmap?,
    val refThumb: Bitmap?,
    val recommended: List<Int>,
) {
    fun recycle() {
        lineOverlay.recycle()
        refThumb?.takeIf { it !== ref }?.recycle()
        ref?.recycle()
    }
}

@OptIn(FlowPreview::class)
@Composable
fun CanvasScreen(
    container: AppContainer,
    pageId: String,
    artworkId: String?,
    onArtworkCreated: (String) -> Unit,
    onBack: () -> Unit,
) {
    val str = LocalAppStrings.current
    val context = LocalContext.current
    val settings by container.settings.settings.collectAsState()
    val initialArtworkId = remember(pageId) { artworkId }
    // first = finished loading, second = session (null → failed)
    // Lint false positive: `value` is assigned in the producer below; the check does not see it.
    @Suppress("ProduceStateDoesNotAssignValue")
    val loaded by produceState<Pair<Boolean, CanvasSession?>>(false to null, pageId) {
        value = true to withContext(Dispatchers.Default) {
            initialArtworkId?.let { container.artworkSaver.awaitIdle(it) }
            runCatching { loadSession(container, pageId, initialArtworkId) }.getOrNull()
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
    // Every background job that reads session bitmaps; they are recycled only after all have finished.
    val ioJobs = remember(pageId) { JobTracker() }
    var currentArtworkId by remember(pageId) { mutableStateOf(initialArtworkId) }
    var tool by remember { mutableStateOf(controller.tool) }
    var brush by remember { mutableStateOf(controller.brushSize) }
    var color by remember { mutableIntStateOf(s.recommended.firstOrNull() ?: controller.color) }
    var ghost by remember { mutableStateOf(settings.ghostUnderlay) }
    var pipExpanded by remember { mutableStateOf(false) }
    var pipCollapsed by remember { mutableStateOf(false) }
    var zoom by remember { mutableFloatStateOf(1f) }
    var sizePopup by remember { mutableStateOf(false) }
    var crayonBounds by remember { mutableStateOf<UiRect?>(null) }
    var eraserBounds by remember { mutableStateOf<UiRect?>(null) }
    var canvasAreaBounds by remember { mutableStateOf<UiRect?>(null) }
    var confirmReset by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    /** Bumped for every toast, so showing the same text again restarts its timeout. */
    var messageSeq by remember { mutableIntStateOf(0) }
    fun showMessage(text: String) {
        message = text
        messageSeq++
    }
    var celebrated by remember { mutableStateOf(false) }
    /** Bumped on reset so an in-flight save's celebration from before the reset is dropped. */
    var resetCount by remember { mutableIntStateOf(0) }
    val saveTicks = remember { MutableStateFlow(0) }
    val saveGate = remember(controller) { SaveTickGate() }
    /** An auto-save fired mid-stroke; it is re-queued as soon as that stroke ends. */
    val saveDeferred = remember { AtomicBoolean(false) }
    var canvasView by remember { mutableStateOf<ColoringCanvasView?>(null) }
    val lifecycleOwner = LocalLifecycleOwner.current

    val zoomLabel = if (zoom > 1.01f) "${String.format(Locale.US, "%.1f", zoom)}×" else null
    // Every piece of Compose chrome UI outside the SurfaceView canvas. While BOOX TouchHelper is
    // in PEN_DRAWING (2), SurfaceFlinger freezes standard Activity window updates; whenever chrome
    // changes, notify the canvas so it briefly pauses PEN_DRAWING, refreshes rootView, and resumes.
    // The refresh is ALWAYS color-capable NORMAL (GU): with hardware acceleration the BOOX framework
    // tags the WHOLE host view (the whole window, including the area the SurfaceView canvas shows
    // through) with the requested waveform, and a 1-bit DU tag there re-drove committed color
    // strokes in black / white, so a stroke changed color as soon as another crayon was tapped.
    val chromeKey = listOf(
        ghost, pipExpanded, pipCollapsed, confirmReset, message,
        sizePopup, tool, brush, color, zoomLabel,
    )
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

    // Push UI state into the engine.
    controller.tool = tool
    controller.brushSize = brush
    controller.color = color
    controller.stayInsideLines = settings.stayInsideLines
    controller.stylusOnly = settings.stylusOnly

    /**
     * Auto-save. The UI thread only copies the paint IntArray (~2 ms); the progress scan, Bitmap
     * creation, compositing and PNG encoding run serialized per artwork (latest-wins) on
     * [AppContainer.appScope] (IO). A save that comes due while the child is mid-stroke is
     * deferred to the end of that stroke so it never steals UI-thread time from the pen.
     */
    fun saveNow(notifyNav: Boolean = true): Job? {
        val view = canvasView ?: return null
        if (view.isReleased) return null
        if (notifyNav && view.isStroking) {
            saveDeferred.set(true)
            DiagLog.log(DiagLog.SAVE, "autosave deferred (mid-stroke)")
            return null
        }
        saveDeferred.set(false)
        val snapT0 = System.nanoTime()
        val pixels = view.snapshotPixels()
        val snapshotNanos = System.nanoTime() - snapT0
        val existing = currentArtworkId
        val id = existing ?: container.artworks.create(s.page).id.also {
            currentArtworkId = it
            // Never touch navigation while the screen is being disposed (back already popped it).
            if (notifyNav) onArtworkCreated(it)
        }
        val revision = container.artworks.nextSaveRevision()
        saveGate.markSnapshotQueued(saveTicks.value)
        val mayCelebrate = notifyNav && !celebrated
        val resetsAtSnapshot = resetCount
        val celebrationText = str.canvasCelebration
        return ioJobs.track(container.artworkSaver.enqueue(id, revision) {
            val bgT0 = System.nanoTime()
            val progress = controller.progress(pixels)
            var snapshot: Bitmap? = null
            var composite: Bitmap? = null
            var thumb: Bitmap? = null
            val saved = try {
                snapshot = Bitmap.createBitmap(pixels, controller.width, controller.height, Bitmap.Config.ARGB_8888)
                composite = BitmapIO.composite(snapshot, s.lineOverlay)
                thumb = Bitmap.createScaledBitmap(composite, 300, 400, true)
                container.artworks.save(id, snapshot, thumb, progress, revision = revision)
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                saveGate.markSaveFailed()
                DiagLog.log(DiagLog.SAVE, "autosave FAILED: ${e.javaClass.simpleName}: ${e.message}")
                throw e
            } finally {
                // Large 1200×1600 buffers: free eagerly (3 GB device).
                if (thumb !== composite) thumb?.recycle()
                composite?.recycle()
                snapshot?.recycle()
            }
            if (saved) {
                saveGate.markSaveSucceeded()
                ThumbCache.invalidate("file:${container.artworks.thumbFile(id).absolutePath}")
                DiagLog.log(DiagLog.SAVE) {
                    "autosave rev=$revision snapshot(UI)=${DiagLog.ms(snapshotNanos)}ms bgSave=${DiagLog.ms(System.nanoTime() - bgT0)}ms " +
                        "progress=${"%.2f".format(Locale.US, progress)} final=${!notifyNav}"
                }
                if (mayCelebrate && progress >= 0.9f) {
                    container.appScope.launch(Dispatchers.Main) {
                        // The save outlives the screen: only celebrate if this canvas is still showing and
                        // the page was not cleared since the snapshot.
                        if (!celebrated && !view.isReleased && resetCount == resetsAtSnapshot) {
                            celebrated = true
                            showMessage(celebrationText)
                            container.sound.cheer()
                        }
                    }
                }
            } else {
                DiagLog.log(DiagLog.SAVE) {
                    "autosave skipped (stale/deleted) rev=$revision id=$id final=${!notifyNav}"
                }
            }
        })
    }

    // The inline reset confirmation expires on its own (it also suspends BOOX raw drawing).
    LaunchedEffect(confirmReset) {
        if (confirmReset) {
            delay(CONFIRM_RESET_TIMEOUT_MS)
            confirmReset = false
        }
    }
    LaunchedEffect(sizePopup) {
        if (sizePopup) {
            delay(SIZE_POPUP_TIMEOUT_MS)
            sizePopup = false
        }
    }
    LaunchedEffect(tool, color) { sizePopup = false }
    // Toasts clear themselves. Clearing one refreshes the chrome, which pauses the BOOX pen layer for
    // a moment, so it waits until the pen is idle (never in the middle of a coloring burst).
    LaunchedEffect(message, messageSeq) {
        if (message != null) {
            delay(MESSAGE_TIMEOUT_MS)
            while (canvasView?.isPenBusy == true) delay(MESSAGE_IDLE_POLL_MS)
            message = null
        }
    }
    // Activity paused (screen off, another app, system dialog…) → BOOX pen layer off until resumed.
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
            if (saveGate.shouldRunDisposeSave(saveTicks.value, canvasView?.isStroking == true)) {
                saveNow(notifyNav = false)
            }
            canvasView?.release()
            canvasView = null
            // Session bitmaps are freed only after every in-flight save / export (which composite
            // lineOverlay) has finished.
            container.appScope.launch {
                ioJobs.joinAll()
                s.recycle()
            }
        }
    }
    fun pickFromRef(fx: Float, fy: Float) {
        val ref = s.ref ?: return
        val x = (fx * ref.width).toInt().coerceIn(0, ref.width - 1)
        val y = (fy * ref.height).toInt().coerceIn(0, ref.height - 1)
        val c = ref.getPixel(x, y)
        val lum = (((c shr 16) and 0xFF) * 299 + ((c shr 8) and 0xFF) * 587 + (c and 0xFF) * 114) / 1000
        if (lum < 40) {
            showMessage(str.canvasEyedropperBlackLine)
        } else {
            val snapped = RawDrawingGeometry.hardwarePreviewColor(c, eraser = false)
            color = snapped
            showMessage(str.canvasEyedropperPicked(PaletteExtractor.toHex(snapped)))
            if (tool == Tool.ERASER) tool = Tool.CRAYON
        }
    }

    Column(Modifier.fillMaxSize()) {
        // ── Top toolbar (68dp, single row: big custom vector icons for kids) ──
        Row(
            Modifier.fillMaxWidth().height(68.dp).padding(horizontal = 6.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val m = Modifier.weight(1f).fillMaxHeight()
            EinkIconButton(m, onClick = { canvasView?.prepareForExit(rootView); onBack() }) { tint -> KidIcons.BackArrow(tint) }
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
                EinkButton(zoomLabel, m, fontSize = 15, minHeight = 48.dp) {
                    canvasView?.resetZoom()
                }
            }
            EinkIconButton(
                m,
                onClick = {
                    val view = canvasView ?: return@EinkIconButton
                    if (view.isReleased) return@EinkIconButton
                    saveNow()
                    val exportArtworkId = currentArtworkId
                    val pixels = view.snapshotPixels()
                    val currentStrings = str
                    val exportTitle = s.page.localizedTitle(currentStrings.language)
                    showMessage(currentStrings.canvasExportingPng)
                    ioJobs.track(container.appScope.launch {
                        val result = run {
                            var snapshot: Bitmap? = null
                            var out: Bitmap? = null
                            try {
                                snapshot = Bitmap.createBitmap(pixels, controller.width, controller.height, Bitmap.Config.ARGB_8888)
                                out = BitmapIO.composite(snapshot, s.lineOverlay)
                                val where = GalleryExporter.exportPng(context, out, "${exportTitle}_${System.currentTimeMillis()}", currentStrings)
                                exportArtworkId?.let { container.artworks.markExported(it) }
                                currentStrings.canvasExportSuccess(where)
                            } catch (e: Exception) {
                                currentStrings.exportFailed(e.message)
                            } finally {
                                out?.recycle()
                                snapshot?.recycle()
                            }
                        }
                        withContext(Dispatchers.Main) { showMessage(result) }
                    })
                },
            ) { tint -> KidIcons.SaveExport(tint) }
            if (confirmReset) {
                EinkButton(str.canvasConfirmReset, m, selected = true, fontSize = 15, minHeight = 48.dp) {
                    controller.reset(); confirmReset = false; celebrated = false; resetCount++
                }
            } else {
                EinkIconButton(m, onClick = { sizePopup = false; confirmReset = true }) { tint ->
                    KidIcons.ResetPage(tint, Modifier.size(34.dp))
                }
            }
        }
        // ── Canvas (left, never occluded) + right column: reference picture and all 16 crayons ──
        BoxWithConstraints(
            Modifier.weight(1f).fillMaxWidth().padding(horizontal = 6.dp)
                .onGloballyPositioned { canvasAreaBounds = it.boundsInWindow() },
        ) {
            // The page is fitted into the canvas view and centered; this is its drawn height, so the
            // right column can line up with the paper's top and bottom edges.
            val paperHeight = ((maxWidth - RIGHT_COLUMN_WIDTH - COLUMN_GAP) * (controller.height.toFloat() / controller.width))
                .coerceIn(0.dp, maxHeight)
            Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(COLUMN_GAP)) {
                // The canvas keeps one size: the right column is always there, and the enlarged
                // reference covers only the canvas.
                Box(Modifier.weight(1f).fillMaxHeight()) {
                    AndroidView(
                        // Before API 31 (BOOX Nova Air C runs Android 11 / API 30), SurfaceView
                        // punches its hole with an unbounded canvas.drawColor(0, PorterDuff.Mode.CLEAR).
                        // Compose's AndroidViewsHandler disables clipChildren, so without clipToBounds()
                        // that CLEAR erases everything drawn earlier in the window (the top toolbar).
                        // Mirrors androidx.media3.ui.compose.PlayerSurface.
                        modifier = Modifier.fillMaxSize().clipToBounds(),
                        factory = { ctx ->
                            // Saved paint is already loaded into the controller's buffer.
                            ColoringCanvasView(ctx, controller, s.lineOverlay).also { v ->
                                v.refBitmap = s.ref
                                v.ghostVisible = ghost
                                v.onFilled = { container.sound.fill() }
                                v.onZoomChanged = { zoom = it }
                                // Re-queue (debounced) an auto-save that was deferred because it came due mid-stroke.
                                v.onStrokeEnded = { if (saveDeferred.getAndSet(false)) saveTicks.value = saveTicks.value + 1 }
                                v.setHostResumed(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
                                canvasView = v
                            }
                        },
                        update = { v ->
                            if (v.ghostVisible != ghost) v.ghostVisible = ghost
                            // BOOX TouchHelper: armed for crayon / eraser only (never the bucket), and
                            // suspended while the enlarged reference, reset confirmation, or size popup is up.
                            v.syncToolState(tool, brush, color, suspendRaw = pipExpanded || confirmReset || sizePopup)
                        },
                    )
                    if (s.refThumb != null && pipExpanded) {
                        Column(
                            Modifier.align(Alignment.Center).fillMaxWidth()
                                .background(Eink.White, Eink.Shape).border(3.dp, Eink.Ink, Eink.Shape).padding(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Text(str.canvasRefExpandedTitle, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.weight(1f))
                                EinkButton(str.close, fontSize = 15) { pipExpanded = false }
                            }
                            // As large as fits: full width, or narrower when the area is not tall enough.
                            RefImage(s.ref ?: s.refThumb, Modifier.weight(1f, fill = false).aspectRatio(0.75f)) { fx, fy ->
                                pickFromRef(fx, fy); pipExpanded = false
                            }
                        }
                    }
                }
                // Reference picture + crayon panel: together exactly as tall as the paper, aligned with it.
                Column(
                    Modifier.width(RIGHT_COLUMN_WIDTH).height(paperHeight).align(Alignment.CenterVertically),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (s.refThumb != null) {
                        if (pipCollapsed) {
                            EinkIconButton(Modifier.fillMaxWidth(), onClick = { pipCollapsed = false }) { tint ->
                                KidIcons.RefPicture(tint)
                            }
                        } else {
                            Column(
                                Modifier
                                    .fillMaxWidth()
                                    .background(Eink.White, Eink.Shape)
                                    .border(Eink.Border, Eink.Ink, Eink.Shape)
                                    .padding(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                RefImage(s.refThumb, Modifier.fillMaxWidth().aspectRatio(0.75f)) { fx, fy -> pickFromRef(fx, fy) }
                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    EinkIconButton(Modifier.weight(1f), minHeight = 44.dp, onClick = { pipExpanded = true }) { tint ->
                                        KidIcons.Expand(tint)
                                    }
                                    EinkIconButton(
                                        Modifier.weight(1f),
                                        selected = ghost,
                                        minHeight = 44.dp,
                                        onClick = {
                                            ghost = !ghost
                                            container.settings.update { it.copy(ghostUnderlay = ghost) }
                                        },
                                    ) { tint -> KidIcons.Eye(ghost, tint) }
                                    EinkIconButton(Modifier.weight(1f), minHeight = 44.dp, onClick = { pipCollapsed = true }) { tint ->
                                        KidIcons.Collapse(tint)
                                    }
                                }
                            }
                        }
                    }
                    // All 16 crayons, two per row, in a panel that ends on the paper's bottom edge.
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .background(Eink.White, Eink.Shape)
                            .border(Eink.Border, Eink.Ink, Eink.Shape)
                            .padding(6.dp),
                    ) {
                        KaleidoPalette.CRAYONS.chunked(2).forEach { pair ->
                            Row(Modifier.fillMaxWidth().weight(1f), verticalAlignment = Alignment.CenterVertically) {
                                pair.forEach { c ->
                                    ColorDot(c.argb, selected = c.argb == color, modifier = Modifier.weight(1f)) { color = c.argb }
                                }
                            }
                        }
                    }
                }
            }
            if (sizePopup) {
                // Inline overlay (no Popup/Dialog window): BOOX raw drawing is suspended while open.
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
        }
        // ── Bottom row: the reference picture's own colors (all 16 crayons are in the right column) ──
        if (s.recommended.isNotEmpty()) {
            Row(
                Modifier.fillMaxWidth().padding(6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                s.recommended.forEach { c -> ColorDot(c, selected = c == color, modifier = Modifier.weight(1f)) { color = c } }
            }
        } else {
            Spacer(Modifier.height(6.dp))
        }
        // ── Toast strip: its own row under the colors, so a toast never covers the canvas or a control ──
        Box(
            Modifier.fillMaxWidth().height(TOAST_STRIP_HEIGHT).padding(horizontal = 6.dp),
            contentAlignment = Alignment.Center,
        ) {
            message?.let { msg ->
                Box(
                    Modifier.background(Eink.Ink, Eink.Shape).einkClick { message = null }
                        .padding(horizontal = 14.dp, vertical = 5.dp),
                ) {
                    Text(msg, color = Eink.White, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

private const val CONFIRM_RESET_TIMEOUT_MS = 5_000L
private const val SIZE_POPUP_TIMEOUT_MS = 5_000L
/** A toast clears itself after this long (and only once the pen is idle). */
private const val MESSAGE_TIMEOUT_MS = 4_000L
private const val MESSAGE_IDLE_POLL_MS = 200L
private val RIGHT_COLUMN_WIDTH = 156.dp
private val COLUMN_GAP = 8.dp
private val TOAST_STRIP_HEIGHT = 40.dp

@Composable
private fun RefImage(bmp: Bitmap, modifier: Modifier, onPick: (Float, Float) -> Unit) {
    val s = LocalAppStrings.current
    Box(
        modifier.border(Eink.Border, Eink.Ink, RoundedCornerShape(6.dp)).pointerInput(bmp) {
            detectTapGestures { o -> onPick(o.x / size.width, o.y / size.height) }
        },
    ) {
        Image(bmp.asImageBitmap(), contentDescription = s.cdRefImage, contentScale = ContentScale.FillBounds, modifier = Modifier.fillMaxSize())
    }
}

/** Crayon dot: selected state = thick ink ring + raised (offset up), readable on E-Ink at a glance. */
@Composable
private fun ColorDot(argb: Int, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val strings = LocalAppStrings.current
    val name = KaleidoPalette.CRAYONS.firstOrNull { it.argb == argb }?.name(strings) ?: PaletteExtractor.toHex(argb)
    val isSelected = selected
    Box(
        modifier
            .height(52.dp)
            .semantics {
                contentDescription = name
                this.selected = isSelected
            }
            .einkClick(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .offset(y = if (selected) (-4).dp else 0.dp)
                .size(if (selected) 44.dp else 38.dp)
                .background(Color(argb), CircleShape)
                .border(if (selected) 5.dp else 2.dp, Eink.Ink, CircleShape),
        )
    }
}

private fun loadSession(container: AppContainer, pageId: String, artworkId: String?): CanvasSession? {
    val ctx = container.appContext
    val page = container.pages.findPage(pageId) ?: return null
    val lineRaw = BitmapIO.loadPageBitmap(ctx, page, ref = false) ?: return null
    val line = BitmapIO.fitToCanvas(lineRaw)
    if (line !== lineRaw) lineRaw.recycle()
    val w = line.width
    val h = line.height
    val ink = BitmapIO.inkMask(line)
    line.recycle()
    val overlay = BitmapIO.inkOverlay(ink, w, h)
    val ref = BitmapIO.loadPageBitmap(ctx, page, ref = true)?.let { raw ->
        BitmapIO.fitToCanvas(raw, w, h).also { if (it !== raw) raw.recycle() }
    }
    val refThumb = ref?.let { Bitmap.createScaledBitmap(it, 300, 400, true) }
    val paintBmp = artworkId?.let { container.artworks.loadPaint(it) }
    val paintPixels = paintBmp?.takeIf { it.width == w && it.height == h }?.let { BitmapIO.pixels(it) }
    paintBmp?.recycle()
    val controller = ColoringCanvasController(w, h, ink, paintPixels)
    val extracted = ref?.let { PaletteExtractor.extract(BitmapIO.pixels(it), count = 6, stride = 5) }.orEmpty()
    // Bottom row = the reference picture's own colors exactly as extracted (not limited to the 16
    // crayons; in BOOX raw mode their live trace shows the nearest crayon until the repaint).
    val recommended = extracted.ifEmpty { page.palette }
    return CanvasSession(page, controller, overlay, ref, refThumb, recommended)
}
