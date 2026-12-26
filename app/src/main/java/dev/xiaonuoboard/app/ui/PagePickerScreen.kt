package dev.xiaonuoboard.app.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.xiaonuoboard.app.AppContainer
import dev.xiaonuoboard.app.ai.AiPipeline
import dev.xiaonuoboard.app.data.BitmapIO
import dev.xiaonuoboard.app.data.ColoringPage
import dev.xiaonuoboard.app.i18n.LocalAppStrings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val PICK_COLUMNS = 3
private const val PICK_ROWS = 3

private sealed interface PickerItem {
    data object Generate : PickerItem
    data object Import : PickerItem
    data class Page(val page: ColoringPage) : PickerItem
}

/**
 * Choose the picture to color: every saved AI/imported picture (filterable by reference character),
 * with "make a new picture" and "import image" side by side at the start. [currentPageId] (the
 * picture on the canvas this was opened from, if any) is outlined.
 */
@Composable
fun PagePickerScreen(
    container: AppContainer,
    currentPageId: String?,
    onBack: () -> Unit,
    onPick: (String) -> Unit,
    onGenerate: () -> Unit,
) {
    val s = LocalAppStrings.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val characters by container.characters.characters.collectAsState()
    val pages = remember { container.pages.customPages() }
    var filter by remember { mutableStateOf<String?>(null) }
    var pageIndex by remember(filter) { mutableIntStateOf(0) }
    var importing by remember { mutableStateOf(false) }
    var importStatus by remember { mutableStateOf<String?>(null) }

    val importDoc = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val currentStrings = s
        importing = true
        importStatus = currentStrings.settingsImportBusy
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
            importing = false
            page.onSuccess {
                importStatus = null
                onPick(it.id)
            }.onFailure {
                importStatus = currentStrings.settingsImportFailed(it.message)
            }
        }
    }

    val activeFilter = filter
    val shown = remember(pages, activeFilter) {
        if (activeFilter == null) pages else pages.filter { activeFilter in it.characterIds }
    }
    val items: List<PickerItem> = listOf(PickerItem.Generate, PickerItem.Import) + shown.map { PickerItem.Page(it) }
    val perPage = PICK_COLUMNS * PICK_ROWS
    val pageCount = maxOf(1, (items.size + perPage - 1) / perPage)
    val current = pageIndex.coerceIn(0, pageCount - 1)
    val slice = items.drop(current * perPage).take(perPage)

    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            EinkIconTextButton(s.back, leading = { tint -> KidIcons.BackArrow(tint, Modifier.size(28.dp)) }) { onBack() }
            Text(s.pickTitle, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.weight(1f))
        }
        importStatus?.let { Text(it, fontSize = 15.sp, fontWeight = FontWeight.Bold) }
        if (characters.isNotEmpty()) {
            CharacterStrip(
                container, characters, selected = listOfNotNull(activeFilter),
                leading = {
                    EinkButton(s.pickFilterAll, Modifier.width(72.dp).fillMaxHeight(), selected = activeFilter == null) { filter = null }
                },
            ) { c -> filter = if (activeFilter == c.id) null else c.id }
        }
        FixedGrid(slice, PICK_COLUMNS, PICK_ROWS, Modifier.weight(1f).fillMaxWidth()) { item, mod ->
            when (item) {
                PickerItem.Generate -> NewPictureCard(mod, enabled = !importing, onClick = onGenerate)
                PickerItem.Import -> ImportPictureCard(mod, enabled = !importing) {
                    runCatching { importDoc.launch(arrayOf("image/*")) }.onFailure { importStatus = s.charsPickerUnavailable }
                }
                is PickerItem.Page -> PickCard(item.page, isCurrent = item.page.id == currentPageId, enabled = !importing, modifier = mod) {
                    onPick(item.page.id)
                }
            }
        }
        if (activeFilter != null && shown.isEmpty()) {
            Text(s.pickEmptyFiltered, fontSize = 15.sp, fontWeight = FontWeight.Bold)
        }
        Pager(current, pageCount, shown.size) { pageIndex = it }
    }
}

@Composable
private fun PickCard(page: ColoringPage, isCurrent: Boolean, enabled: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier
            .background(Eink.White, Eink.Shape)
            .border(if (isCurrent) 5.dp else Eink.Border, Eink.Ink, Eink.Shape)
            .einkClick(enabled = enabled, onClick = onClick)
            .padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        // The colored picture when there is one (easier to recognise than line art).
        PageThumb(page, ref = page.refPath != null, modifier = Modifier.weight(1f).fillMaxWidth(), sample = 4)
        Text(page.title, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun NewPictureCard(modifier: Modifier, enabled: Boolean, onClick: () -> Unit) {
    val s = LocalAppStrings.current
    Column(
        modifier
            .background(Eink.Paper, Eink.Shape)
            .border(Eink.Border, Eink.Ink, Eink.Shape)
            .einkClick(enabled = enabled, onClick = onClick)
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        KidIcons.NewPage(Eink.Ink, Modifier.size(64.dp))
        Text(s.pickGenerateTitle, fontSize = 19.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
        Text(s.pickGenerateSubtitle, fontSize = 13.sp, color = Eink.Muted, maxLines = 2, textAlign = TextAlign.Center)
    }
}

@Composable
private fun ImportPictureCard(modifier: Modifier, enabled: Boolean, onClick: () -> Unit) {
    val s = LocalAppStrings.current
    Column(
        modifier
            .background(Eink.Paper, Eink.Shape)
            .border(Eink.Border, Eink.Ink, Eink.Shape)
            .einkClick(enabled = enabled, onClick = onClick)
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        KidIcons.RefPicture(Eink.Ink, Modifier.size(64.dp))
        Text(s.pickImportTitle, fontSize = 19.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
        Text(s.pickImportSubtitle, fontSize = 13.sp, color = Eink.Muted, maxLines = 2, textAlign = TextAlign.Center)
    }
}
