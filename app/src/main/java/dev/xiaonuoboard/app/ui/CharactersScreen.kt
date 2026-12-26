package dev.xiaonuoboard.app.ui

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.xiaonuoboard.app.AppContainer
import dev.xiaonuoboard.app.ai.AiPipeline
import dev.xiaonuoboard.app.data.BitmapIO
import dev.xiaonuoboard.app.data.CanvasMode
import dev.xiaonuoboard.app.data.CharacterRepository
import dev.xiaonuoboard.app.data.ColoringPage
import dev.xiaonuoboard.app.data.PageSource
import dev.xiaonuoboard.app.data.RefCharacter
import dev.xiaonuoboard.app.i18n.LocalAppStrings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val CHAR_COLUMNS = 3
private const val CHAR_ROWS = 2

enum class DataManageTab { CHARACTERS, PICTURES }

/** A picked picture waiting for its name. */
private class PendingCharacter(val bitmap: Bitmap, val suggested: String)

/** Data management ("数据管理"): manage reference characters and generated/imported pictures. */
@Composable
fun CharactersScreen(
    container: AppContainer,
    tab: DataManageTab,
    onTabChange: (DataManageTab) -> Unit,
    onGeneratePicture: () -> Unit,
    onBack: () -> Unit,
) {
    val s = LocalAppStrings.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val characters by container.characters.characters.collectAsState()
    var pages by remember { mutableStateOf(container.pages.customPages()) }
    var pageIndex by remember { mutableIntStateOf(0) }
    var picPageIndex by remember { mutableIntStateOf(0) }
    var status by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var pending by remember { mutableStateOf<PendingCharacter?>(null) }
    var renaming by remember { mutableStateOf<RefCharacter?>(null) }

    // One picture → ask for its name. Several → import them all under their file names (rename later).
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) {
            val currentStrings = s
            busy = true
            status = currentStrings.charsImporting
            scope.launch {
                if (uris.size == 1) {
                    val loaded = withContext(Dispatchers.IO) {
                        BitmapIO.decodeUri(context, uris[0], maxDim = 2048)?.let { PendingCharacter(it, suggestName(context, uris[0])) }
                    }
                    busy = false
                    if (loaded == null) {
                        status = currentStrings.charsImportFailed(currentStrings.settingsImportDecodeError)
                    } else {
                        status = null
                        pending = loaded
                    }
                } else {
                    val imported = withContext(Dispatchers.IO) {
                        var count = 0
                        for (uri in uris) {
                            val bmp = BitmapIO.decodeUri(context, uri, maxDim = 2048)
                            if (bmp != null) {
                                val ok = runCatching {
                                    container.characters.add(container.characters.uniqueName(suggestName(context, uri)), bmp)
                                }.isSuccess
                                bmp.recycle()
                                if (ok) count++
                            }
                        }
                        count
                    }
                    busy = false
                    status = currentStrings.charsImported(imported)
                }
            }
        }
    }

    val importPicture = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val currentStrings = s
        busy = true
        status = currentStrings.settingsImportBusy
        scope.launch {
            val page = withContext(Dispatchers.Default) {
                runCatching {
                    val bmp = BitmapIO.decodeUri(context, uri) ?: error(currentStrings.settingsImportDecodeError)
                    val out = try { AiPipeline.importLocal(bmp, currentStrings) } finally { bmp.recycle() }
                    try {
                        val suffix = (System.currentTimeMillis() % 100000).toString()
                        container.pages.saveCustomPage(currentStrings.settingsImportTitle(suffix), out.line, out.ref, "imported", out.regions)
                    } finally {
                        out.line.recycle()
                        out.ref?.recycle()
                    }
                }
            }
            busy = false
            page.onSuccess {
                pages = container.pages.customPages()
                picPageIndex = 0
                status = currentStrings.dataPictureImported(it.title)
            }.onFailure {
                status = currentStrings.settingsImportFailed(it.message)
            }
        }
    }

    val perPage = CHAR_COLUMNS * CHAR_ROWS
    val pageCount = maxOf(1, (characters.size + perPage - 1) / perPage)
    val current = pageIndex.coerceIn(0, pageCount - 1)
    val slice = characters.drop(current * perPage).take(perPage)
    val picPageCount = maxOf(1, (pages.size + perPage - 1) / perPage)
    val picCurrent = picPageIndex.coerceIn(0, picPageCount - 1)
    val picSlice = pages.drop(picCurrent * perPage).take(perPage)

    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            EinkIconTextButton(s.back, leading = { tint -> KidIcons.BackArrow(tint, Modifier.size(28.dp)) }) { onBack() }
            Text(
                s.dataManageTitle,
                fontSize = 22.sp,
                fontWeight = FontWeight.ExtraBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (tab == DataManageTab.CHARACTERS) {
                EinkButton(s.charsAdd, selected = true, enabled = !busy, fontSize = 15) {
                    runCatching { pick.launch(arrayOf("image/*")) }.onFailure { status = s.charsPickerUnavailable }
                }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    EinkButton(s.pickImportTitle, enabled = !busy, fontSize = 15) {
                        runCatching { importPicture.launch(arrayOf("image/*")) }.onFailure { status = s.charsPickerUnavailable }
                    }
                    EinkButton(s.dataGeneratePicture, selected = true, enabled = !busy, fontSize = 15) {
                        onGeneratePicture()
                    }
                }
            }
        }
        EinkSegmented(
            options = listOf(
                DataManageTab.CHARACTERS to s.charsTitle(characters.size),
                DataManageTab.PICTURES to s.dataTabPictures(pages.size),
            ),
            selected = tab,
            fontSize = 15,
        ) {
            onTabChange(it)
            status = null
            if (it == DataManageTab.PICTURES) {
                pages = container.pages.customPages()
            }
        }
        status?.let { Text(it, fontSize = 15.sp, fontWeight = FontWeight.Bold) }
        if (tab == DataManageTab.CHARACTERS) {
            if (characters.isEmpty()) {
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Text(s.charsEmpty, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                }
            } else {
                FixedGrid(slice, CHAR_COLUMNS, CHAR_ROWS, Modifier.weight(1f).fillMaxWidth()) { c, mod ->
                    CharacterCard(container, c, mod) { renaming = c }
                }
                Pager(current, pageCount, characters.size) { pageIndex = it }
            }
        } else {
            if (pages.isEmpty()) {
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Text(s.dataPicturesEmpty, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                }
            } else {
                FixedGrid(picSlice, CHAR_COLUMNS, CHAR_ROWS, Modifier.weight(1f).fillMaxWidth()) { p, mod ->
                    PictureManageCard(p, mod) {
                        ThumbCache.invalidate("file:${p.linePath}")
                        p.refPath?.let { ThumbCache.invalidate("file:$it") }
                        container.artworks.works.value
                            .filter { it.pageId == p.id }
                            .forEach { art ->
                                for (m in CanvasMode.entries) {
                                    ThumbCache.invalidate("file:${container.artworks.thumbFile(art.id, m).absolutePath}")
                                }
                            }
                        container.artworks.deleteWhere { it.pageId == p.id }
                        container.pages.deleteCustomPage(p.id)
                        pages = container.pages.customPages()
                    }
                }
                Pager(picCurrent, picPageCount, pages.size) { picPageIndex = it }
            }
        }
    }

    pending?.let { p ->
        NameDialog(
            title = s.charsNameTitle,
            initial = p.suggested,
            preview = p.bitmap,
            validate = { n ->
                when {
                    n.isBlank() -> s.charsNameBlank
                    !container.characters.isNameAvailable(n) -> s.charsNameTaken
                    else -> null
                }
            },
            onDismiss = { pending = null },
            onConfirm = { name ->
                val currentStrings = s
                pending = null
                busy = true
                scope.launch {
                    val saved = withContext(Dispatchers.IO) { runCatching { container.characters.add(name, p.bitmap) } }
                    p.bitmap.recycle()
                    busy = false
                    status = saved.exceptionOrNull()?.let { currentStrings.charsImportFailed(it.message) }
                }
            },
        )
    }
    renaming?.let { c ->
        NameDialog(
            title = s.charsRename,
            initial = c.name,
            preview = null,
            validate = { n ->
                when {
                    n.isBlank() -> s.charsNameBlank
                    !container.characters.isNameAvailable(n, excludeId = c.id) -> s.charsNameTaken
                    else -> null
                }
            },
            onDismiss = { renaming = null },
            onConfirm = { name ->
                container.characters.rename(c.id, name)
                renaming = null
            },
        )
    }
}

@Composable
private fun PictureManageCard(page: ColoringPage, modifier: Modifier, onDelete: () -> Unit) {
    val s = LocalAppStrings.current
    var confirmDelete by remember(page.id) { mutableStateOf(false) }
    Column(
        modifier.background(Eink.White, Eink.Shape).border(Eink.Border, Eink.Ink, Eink.Shape).padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(Modifier.weight(1f).fillMaxWidth()) {
            PageThumb(page, ref = page.refPath != null, modifier = Modifier.fillMaxSize(), sample = 4)
            Box(
                Modifier.align(Alignment.TopStart)
                    .background(Eink.Ink, RoundedCornerShape(6.dp))
                    .padding(horizontal = 6.dp, vertical = 2.dp),
            ) {
                Text(
                    if (page.source == PageSource.IMPORTED) s.dataSourceImported else s.dataSourceAi,
                    color = Eink.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.ExtraBold,
                )
            }
        }
        Text(page.title, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        EinkButton(
            if (confirmDelete) s.galleryConfirmDelete else s.delete,
            Modifier.fillMaxWidth(),
            selected = confirmDelete,
            fontSize = 14,
            minHeight = 48.dp,
        ) {
            if (confirmDelete) {
                onDelete()
            } else {
                confirmDelete = true
            }
        }
    }
}

@Composable
private fun CharacterCard(container: AppContainer, c: RefCharacter, modifier: Modifier, onRename: () -> Unit) {
    val s = LocalAppStrings.current
    var confirmDelete by remember(c.id) { mutableStateOf(false) }
    Column(
        modifier.background(Eink.White, Eink.Shape).border(Eink.Border, Eink.Ink, Eink.Shape).padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        FileThumb(container.characters.imageFile(c.id), c.createdAt, Modifier.weight(1f).fillMaxWidth(), sample = 2)
        Text(c.name, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            EinkButton(s.charsRename, Modifier.weight(1f), fontSize = 14, minHeight = 48.dp) { onRename() }
            EinkButton(
                if (confirmDelete) s.galleryConfirmDelete else s.delete, Modifier.weight(1f),
                selected = confirmDelete, fontSize = 14, minHeight = 48.dp,
            ) {
                if (confirmDelete) {
                    ThumbCache.invalidate("file:${container.characters.imageFile(c.id).absolutePath}")
                    container.characters.delete(c.id)
                } else {
                    confirmDelete = true
                }
            }
        }
    }
}

@Composable
private fun NameDialog(
    title: String,
    initial: String,
    preview: Bitmap?,
    validate: (String) -> String?,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    val s = LocalAppStrings.current
    var name by remember { mutableStateOf(initial) }
    var error by remember { mutableStateOf<String?>(null) }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier.width(440.dp).background(Eink.White, Eink.Shape).border(3.dp, Eink.Ink, Eink.Shape).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(title, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
            if (preview != null) {
                Image(
                    preview.asImageBitmap(), contentDescription = null, contentScale = ContentScale.Fit,
                    modifier = Modifier.size(180.dp).border(Eink.Border, Eink.Ink),
                )
            }
            OutlinedTextField(
                value = name,
                onValueChange = { name = it.take(CharacterRepository.MAX_NAME_CHARS); error = null },
                singleLine = true,
                placeholder = { Text(s.charsNamePlaceholder) },
                modifier = Modifier.fillMaxWidth(),
            )
            error?.let { Text(it, fontSize = 15.sp, fontWeight = FontWeight.Bold) }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                EinkButton(s.cancel, Modifier.weight(1f)) { onDismiss() }
                EinkButton(s.ok, Modifier.weight(1f), selected = true) {
                    val problem = validate(name)
                    if (problem != null) error = problem else onConfirm(name.trim())
                }
            }
        }
    }
}

/** File name without extension, as the suggested character name. */
private fun suggestName(context: Context, uri: Uri): String {
    val display = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull().orEmpty()
    return display.substringBeforeLast('.').replace('_', ' ').trim().take(CharacterRepository.MAX_NAME_CHARS)
}
