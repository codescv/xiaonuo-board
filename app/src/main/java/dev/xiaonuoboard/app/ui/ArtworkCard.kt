package dev.xiaonuoboard.app.ui

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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

/** Gallery card: thumbnail, title #copy, status, continue coloring / continue drawing / export PNG / delete. */
@Composable
fun ArtworkCard(
    container: AppContainer,
    art: Artwork,
    modifier: Modifier,
    onOpen: () -> Unit,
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

    Column(
        modifier.background(Eink.White, Eink.Shape).border(Eink.Border, Eink.Ink, Eink.Shape).padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(Modifier.weight(1f).fillMaxWidth().einkClick(onClick = onOpen)) {
            FileThumb(container.artworks.thumbFile(art.id), art.updatedAt, Modifier.fillMaxSize())
            if (art.mode == CanvasMode.DRAWING) {
                Box(Modifier.align(Alignment.TopStart).background(Eink.Ink, RoundedCornerShape(6.dp)).padding(horizontal = 6.dp, vertical = 2.dp)) {
                    Text(s.badgeDrawing, color = Eink.White, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold)
                }
            } else if (art.completed) {
                StarBadge(s.badgeCompleted, Modifier.align(Alignment.TopStart), fontSize = 13)
            } else {
                Box(Modifier.align(Alignment.TopStart).background(Eink.Ink, RoundedCornerShape(6.dp)).padding(horizontal = 6.dp, vertical = 2.dp)) {
                    Text(s.galleryInProgress((art.progress * 100).toInt()), color = Eink.White, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold)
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
                        var bmp: Bitmap? = null
                        try {
                            container.artworkSaver.awaitIdle(art.id)
                            bmp = renderArtwork(container, art) ?: error(currentStrings.galleryMissingFile)
                            val where = GalleryExporter.exportPng(context, bmp, "${displayTitle}_${art.copyNo}_${art.updatedAt}", currentStrings)
                            container.artworks.markExported(art.id)
                            currentStrings.galleryExported(where)
                        } catch (e: Exception) {
                            currentStrings.exportFailed(e.message)
                        } finally {
                            bmp?.recycle()
                        }
                    }
                }
            }
            EinkButton(if (confirmDelete) s.galleryConfirmDelete else s.delete, selected = confirmDelete, modifier = Modifier.weight(1f), fontSize = 14, minHeight = 48.dp) {
                if (confirmDelete) {
                    container.artworks.delete(art.id)
                    ThumbCache.invalidate("file:${container.artworks.thumbFile(art.id).absolutePath}")
                } else {
                    confirmDelete = true
                }
            }
        }
    }
}

/** Full-resolution composite (white + paint + optional line art) of a saved artwork for export. */
fun renderArtwork(container: AppContainer, art: Artwork): Bitmap? {
    if (art.mode == CanvasMode.DRAWING) {
        val paint = container.artworks.loadPaint(art.id)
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
    val paint = container.artworks.loadPaint(art.id) ?: Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    return try {
        BitmapIO.composite(paint, overlay)
    } finally {
        paint.recycle()
        overlay.recycle()
    }
}
