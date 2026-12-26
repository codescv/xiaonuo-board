package dev.xiaonuoboard.app.ui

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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.xiaonuoboard.app.AppContainer
import dev.xiaonuoboard.app.data.ColoringPage
import dev.xiaonuoboard.app.i18n.LocalAppStrings

private const val PICK_COLUMNS = 3
private const val PICK_ROWS = 2

/**
 * Choose the picture to color: every saved AI picture (filterable by reference character), with
 * "make a new picture" as the first card. [currentPageId] (the picture on the canvas this was
 * opened from, if any) is outlined.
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
    val characters by container.characters.characters.collectAsState()
    val pages = remember { container.pages.customPages() }
    var filter by remember { mutableStateOf<String?>(null) }
    var pageIndex by remember(filter) { mutableIntStateOf(0) }
    val activeFilter = filter
    val shown = remember(pages, activeFilter) {
        if (activeFilter == null) pages else pages.filter { activeFilter in it.characterIds }
    }
    // null = the "make a new picture" card, always first.
    val items: List<ColoringPage?> = listOf<ColoringPage?>(null) + shown
    val perPage = PICK_COLUMNS * PICK_ROWS
    val pageCount = maxOf(1, (items.size + perPage - 1) / perPage)
    val current = pageIndex.coerceIn(0, pageCount - 1)
    val slice = items.drop(current * perPage).take(perPage)

    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            EinkIconTextButton(s.back, leading = { tint -> KidIcons.BackArrow(tint, Modifier.size(28.dp)) }) { onBack() }
            Text(s.pickTitle, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.weight(1f))
        }
        if (characters.isNotEmpty()) {
            CharacterStrip(
                container, characters, selected = listOfNotNull(activeFilter),
                leading = {
                    EinkButton(s.pickFilterAll, Modifier.width(72.dp).fillMaxHeight(), selected = activeFilter == null) { filter = null }
                },
            ) { c -> filter = if (activeFilter == c.id) null else c.id }
        }
        FixedGrid(slice, PICK_COLUMNS, PICK_ROWS, Modifier.weight(1f).fillMaxWidth()) { item, mod ->
            if (item == null) {
                NewPictureCard(mod, onGenerate)
            } else {
                PickCard(item, isCurrent = item.id == currentPageId, modifier = mod) { onPick(item.id) }
            }
        }
        if (activeFilter != null && shown.isEmpty()) {
            Text(s.pickEmptyFiltered, fontSize = 15.sp, fontWeight = FontWeight.Bold)
        }
        Pager(current, pageCount, shown.size) { pageIndex = it }
    }
}

@Composable
private fun PickCard(page: ColoringPage, isCurrent: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier
            .background(Eink.White, Eink.Shape)
            .border(if (isCurrent) 5.dp else Eink.Border, Eink.Ink, Eink.Shape)
            .einkClick(onClick = onClick)
            .padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        // The colored picture when there is one (easier to recognise than line art).
        PageThumb(page, ref = page.refPath != null, modifier = Modifier.weight(1f).fillMaxWidth(), sample = 4)
        Text(page.title, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun NewPictureCard(modifier: Modifier, onClick: () -> Unit) {
    val s = LocalAppStrings.current
    Column(
        modifier
            .background(Eink.Paper, Eink.Shape)
            .border(Eink.Border, Eink.Ink, Eink.Shape)
            .einkClick(onClick = onClick)
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        KidIcons.NewPage(Eink.Ink, Modifier.size(64.dp))
        Text(s.pickGenerateTitle, fontSize = 19.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
        Text(s.pickGenerateSubtitle, fontSize = 13.sp, color = Eink.Muted, maxLines = 2, textAlign = TextAlign.Center)
    }
}
