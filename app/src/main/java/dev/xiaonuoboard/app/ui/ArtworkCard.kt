package dev.xiaonuoboard.app.ui

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.xiaonuoboard.app.AppContainer
import dev.xiaonuoboard.app.data.Artwork
import dev.xiaonuoboard.app.data.BitmapIO
import dev.xiaonuoboard.app.data.CanvasMode
import dev.xiaonuoboard.app.data.GalleryExporter
import dev.xiaonuoboard.app.engine.CanvasSpec
import dev.xiaonuoboard.app.i18n.LocalAppStrings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date

/** Gallery card: coloring/drawing thumbnail(s), title #copy, status, continue coloring / continue drawing / export PNG / delete. */
@Composable
fun ArtworkCard(
    container: AppContainer,
    art: Artwork,
    modifier: Modifier,
    onContinueColoring: () -> Unit,
    onContinueDrawing: () -> Unit,
) {
    val s = LocalAppStrings.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var message by remember(art.id) { mutableStateOf<String?>(null) }
    var confirmDelete by remember(art.id) { mutableStateOf(false) }
    val fmt = remember(s.language) { SimpleDateFormat(s.galleryDatePattern, s.language.toLocale()) }
    val displayTitle = art.pageTitle
    val coloringThumb = container.artworks.thumbFile(art.id, CanvasMode.COLORING)
    val drawingThumb = container.artworks.thumbFile(art.id, CanvasMode.DRAWING)
    val (hasColoring, hasDrawing) = remember(art.id, art.updatedAt, art.hasDrawing) {
        coloringThumb.exists() to drawingThumb.exists()
    }

    Column(
        modifier.background(Eink.White, Eink.Shape).border(Eink.Border, Eink.Ink, Eink.Shape).padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (hasColoring && hasDrawing) {
            Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(
                    Modifier.weight(1f).fillMaxHeight()
                        .border(1.dp, Eink.Muted, RoundedCornerShape(6.dp))
                        .einkClick(onClick = onContinueColoring),
                ) {
                    FileThumb(coloringThumb, art.updatedAt, Modifier.fillMaxSize())
                    if (art.completed) {
                        StarBadge(s.badgeCompleted, Modifier.align(Alignment.TopStart), fontSize = 12)
                    } else {
                        Box(Modifier.align(Alignment.TopStart).background(Eink.Ink, RoundedCornerShape(6.dp)).padding(horizontal = 5.dp, vertical = 2.dp)) {
                            Text(s.galleryInProgress((art.progress * 100).toInt()), color = Eink.White, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold)
                        }
                    }
                }
                Box(
                    Modifier.weight(1f).fillMaxHeight()
                        .border(1.dp, Eink.Muted, RoundedCornerShape(6.dp))
                        .einkClick(onClick = onContinueDrawing),
                ) {
                    FileThumb(drawingThumb, art.updatedAt, Modifier.fillMaxSize())
                    Box(Modifier.align(Alignment.TopStart).background(Eink.Ink, RoundedCornerShape(6.dp)).padding(horizontal = 5.dp, vertical = 2.dp)) {
                        Text(s.badgeDrawing, color = Eink.White, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold)
                    }
                }
            }
        } else if (hasDrawing) {
            Box(Modifier.weight(1f).fillMaxWidth().einkClick(onClick = onContinueDrawing)) {
                FileThumb(drawingThumb, art.updatedAt, Modifier.fillMaxSize())
                Box(Modifier.align(Alignment.TopStart).background(Eink.Ink, RoundedCornerShape(6.dp)).padding(horizontal = 6.dp, vertical = 2.dp)) {
                    Text(s.badgeDrawing, color = Eink.White, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold)
                }
            }
        } else {
            Box(Modifier.weight(1f).fillMaxWidth().einkClick(onClick = onContinueColoring)) {
                FileThumb(coloringThumb, art.updatedAt, Modifier.fillMaxSize())
                if (art.completed) {
                    StarBadge(s.badgeCompleted, Modifier.align(Alignment.TopStart), fontSize = 13)
                } else {
                    Box(Modifier.align(Alignment.TopStart).background(Eink.Ink, RoundedCornerShape(6.dp)).padding(horizontal = 6.dp, vertical = 2.dp)) {
                        Text(s.galleryInProgress((art.progress * 100).toInt()), color = Eink.White, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold)
                    }
                }
            }
        }
        Text("$displayTitle #${art.copyNo}", fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(
            message ?: (fmt.format(Date(art.updatedAt)) + if (art.exported) s.galleryStatusExported else s.galleryStatusAutosaved),
            fontSize = 13.sp, color = Eink.Muted, maxLines = 1,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            EinkButton(s.galleryContinue, modifier = Modifier.weight(1f), fontSize = 14, minHeight = 48.dp) { onContinueColoring() }
            EinkButton(s.galleryContinueDrawing, modifier = Modifier.weight(1f), fontSize = 14, minHeight = 48.dp) { onContinueDrawing() }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            EinkButton(s.galleryExportPng, modifier = Modifier.weight(1f), fontSize = 14, minHeight = 48.dp) {
                val currentStrings = s
                scope.launch {
                    message = currentStrings.galleryExporting
                    message = withContext(Dispatchers.IO) {
                        try {
                            container.artworkSaver.awaitIdle(art.id)
                            val hasColorLayer = container.artworks.hasLayer(art.id, CanvasMode.COLORING)
                            val hasDrawLayer = container.artworks.hasLayer(art.id, CanvasMode.DRAWING)
                            val modesToExport = buildList {
                                if (hasColorLayer || !hasDrawLayer) add(CanvasMode.COLORING)
                                if (hasDrawLayer) add(CanvasMode.DRAWING)
                            }
                            val exported = ArrayList<String>(modesToExport.size)
                            for (m in modesToExport) {
                                var bmp: Bitmap? = null
                                try {
                                    bmp = renderArtwork(container, art, m) ?: error(currentStrings.galleryMissingFile)
                                    val suffix = if (m == CanvasMode.DRAWING) "_draw" else ""
                                    exported += GalleryExporter.exportPng(
                                        context,
                                        bmp,
                                        "${displayTitle}_${art.copyNo}_${art.updatedAt}$suffix",
                                        currentStrings,
                                    )
                                } finally {
                                    bmp?.recycle()
                                }
                            }
                            container.artworks.markExported(art.id)
                            val summary = if (exported.size > 1) {
                                "Pictures/${GalleryExporter.ALBUM} (×${exported.size})"
                            } else {
                                exported.first()
                            }
                            currentStrings.galleryExported(summary)
                        } catch (e: Exception) {
                            currentStrings.exportFailed(e.message)
                        }
                    }
                }
            }
            EinkButton(if (confirmDelete) s.galleryConfirmDelete else s.delete, selected = confirmDelete, modifier = Modifier.weight(1f), fontSize = 14, minHeight = 48.dp) {
                if (confirmDelete) {
                    container.artworks.delete(art.id)
                    for (m in CanvasMode.entries) {
                        ThumbCache.invalidate("file:${container.artworks.thumbFile(art.id, m).absolutePath}")
                    }
                } else {
                    confirmDelete = true
                }
            }
        }
    }
}

/** Full-resolution composite (white + paint + optional line art) of one layer of a saved artwork. */
fun renderArtwork(container: AppContainer, art: Artwork, mode: CanvasMode = CanvasMode.COLORING): Bitmap? {
    if (mode == CanvasMode.DRAWING) {
        val paint = container.artworks.loadPaint(art.id, CanvasMode.DRAWING)
            ?: Bitmap.createBitmap(CanvasSpec.WIDTH, CanvasSpec.HEIGHT, Bitmap.Config.ARGB_8888)
        return try {
            BitmapIO.composite(paint, null)
        } finally {
            paint.recycle()
        }
    }
    val page = container.pages.findPage(art.pageId) ?: return null
    val raw = BitmapIO.loadPageBitmap(page, ref = false) ?: return null
    val line = BitmapIO.fitToCanvas(raw)
    if (line !== raw) raw.recycle()
    val w = line.width
    val h = line.height
    val ink = BitmapIO.inkMask(line)
    line.recycle()
    val overlay = BitmapIO.inkOverlay(ink, w, h)
    val paint = container.artworks.loadPaint(art.id, CanvasMode.COLORING) ?: Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    return try {
        BitmapIO.composite(paint, overlay)
    } finally {
        paint.recycle()
        overlay.recycle()
    }
}
