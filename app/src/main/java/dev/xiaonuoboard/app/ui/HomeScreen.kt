package dev.xiaonuoboard.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import dev.xiaonuoboard.app.data.Artwork
import dev.xiaonuoboard.app.i18n.LocalAppStrings
import dev.xiaonuoboard.app.update.UpdateUiState

private const val HOME_COLUMNS = 2
private const val HOME_ROWS = 2 // paged grid: no scrolling → no E-Ink smearing

/** Parallel top-level Home tabs: Coloring/Drawing, Writing Practice, and Parent-Locked Settings. */
enum class HomeTab { COLORING, WRITING, SETTINGS }

/**
 * Home Tab 1 ("涂色 / 画画"): the child's works (a "new work" card first, then every saved work),
 * plus the entry point to Data Management. Settings lives in the 3rd bottom tab (parent-locked).
 */
@Composable
fun HomeScreen(
    container: AppContainer,
    modifier: Modifier = Modifier,
    onNewWork: () -> Unit,
    onContinueColoring: (Artwork) -> Unit,
    onContinueDrawing: (Artwork) -> Unit,
    onOpenCharacters: () -> Unit,
) {
    val s = LocalAppStrings.current
    val works by container.artworks.works.collectAsState()
    var pageIndex by remember { mutableIntStateOf(0) }
    // null = the "new work" card, always first.
    val items: List<Artwork?> = listOf<Artwork?>(null) + works
    val perPage = HOME_COLUMNS * HOME_ROWS
    val pageCount = maxOf(1, (items.size + perPage - 1) / perPage)
    val current = pageIndex.coerceIn(0, pageCount - 1)
    val slice = items.drop(current * perPage).take(perPage)

    Column(modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // Header (custom vector icons only — zero emoji; settings moved to bottom 3rd tab)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            KidIcons.PaletteLogo(Eink.Ink, Modifier.size(48.dp))
            Column(Modifier.weight(1f)) {
                Text(s.appName, fontSize = 26.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(s.homeSubtitle, fontSize = 15.sp, color = Eink.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            EinkIconTextButton(
                s.homeCharacters,
                leading = { tint -> KidIcons.Person(tint, Modifier.size(28.dp)) },
            ) { onOpenCharacters() }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            KidIcons.GalleryFrame(Eink.Ink, Modifier.size(28.dp))
            Text(s.homeWorksTitle(works.size), fontSize = 19.sp, fontWeight = FontWeight.ExtraBold)
        }
        FixedGrid(slice, HOME_COLUMNS, HOME_ROWS, Modifier.weight(1f).fillMaxWidth()) { item, mod ->
            if (item == null) {
                NewWorkCard(mod, onNewWork)
            } else {
                ArtworkCard(
                    container,
                    item,
                    mod,
                    onContinueColoring = { onContinueColoring(item) },
                    onContinueDrawing = { onContinueDrawing(item) },
                )
            }
        }
        Pager(current, pageCount, works.size) { pageIndex = it }
    }
}

/** Fixed 3-tab bottom bar shared across Home's parallel tabs (Coloring/Drawing, Writing, Settings). */
@Composable
fun HomeBottomTabs(
    selected: HomeTab,
    hasUpdate: Boolean,
    onSelect: (HomeTab) -> Unit,
) {
    val s = LocalAppStrings.current
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, bottom = 12.dp, top = 4.dp)
            .height(74.dp)
            .background(Eink.White, Eink.Shape)
            .border(Eink.Border, Eink.Ink, Eink.Shape)
            .padding(5.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        HomeTabItem(
            label = s.homeTabColoring,
            isSelected = selected == HomeTab.COLORING,
            modifier = Modifier.weight(1f),
            icon = { tint -> KidIcons.PaletteLogo(tint, Modifier.size(28.dp)) },
            onClick = { onSelect(HomeTab.COLORING) },
        )
        HomeTabItem(
            label = s.homeTabWriting,
            isSelected = selected == HomeTab.WRITING,
            modifier = Modifier.weight(1f),
            icon = { tint -> KidIcons.TabWriting(tint, Modifier.size(28.dp)) },
            onClick = { onSelect(HomeTab.WRITING) },
        )
        HomeTabItem(
            label = if (hasUpdate) "${s.homeTabSettings} · ${s.homeUpdateBadge}" else s.homeTabSettings,
            isSelected = selected == HomeTab.SETTINGS,
            modifier = Modifier.weight(1f),
            icon = { tint ->
                Row(horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (hasUpdate) KidIcons.UpdateArrow(tint, Modifier.size(24.dp))
                    else KidIcons.Gear(tint, Modifier.size(26.dp))
                    KidIcons.ParentLock(tint, Modifier.size(18.dp))
                }
            },
            onClick = { onSelect(HomeTab.SETTINGS) },
        )
    }
}

@Composable
private fun HomeTabItem(
    label: String,
    isSelected: Boolean,
    modifier: Modifier,
    icon: @Composable (androidx.compose.ui.graphics.Color) -> Unit,
    onClick: () -> Unit,
) {
    val fg = if (isSelected) Eink.White else Eink.Ink
    Column(
        modifier
            .fillMaxSize()
            .background(if (isSelected) Eink.Ink else Eink.White, RoundedCornerShape(9.dp))
            .einkClick(onClick = onClick)
            .padding(vertical = 4.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
    ) {
        icon(fg)
        Text(label, color = fg, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** First card: start a new work (choose a picture or make one). */
@Composable
private fun NewWorkCard(modifier: Modifier, onClick: () -> Unit) {
    val s = LocalAppStrings.current
    Column(
        modifier
            .background(Eink.Paper, Eink.Shape)
            .border(Eink.Border, Eink.Ink, Eink.Shape)
            .einkClick(onClick = onClick)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        KidIcons.NewPage(Eink.Ink, Modifier.size(80.dp))
        Text(s.homeNewWorkTitle, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
        Text(s.homeNewWorkSubtitle, fontSize = 14.sp, color = Eink.Muted, maxLines = 2, textAlign = TextAlign.Center)
    }
}

@Composable
fun Pager(current: Int, pageCount: Int, total: Int, onPage: (Int) -> Unit) {
    val s = LocalAppStrings.current
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        EinkIconTextButton(
            s.pagerPrev,
            enabled = current > 0,
            modifier = Modifier.weight(1f),
            leading = { tint -> KidIcons.Chevron(pointsLeft = true, tint = tint) },
        ) { onPage(current - 1) }
        Text(s.pagerInfo(current + 1, pageCount, total), fontSize = 16.sp, fontWeight = FontWeight.Bold)
        EinkIconTextButton(
            s.pagerNext,
            enabled = current < pageCount - 1,
            modifier = Modifier.weight(1f),
            trailing = { tint -> KidIcons.Chevron(pointsLeft = false, tint = tint) },
        ) { onPage(current + 1) }
    }
}

/** Inverted ink badge with a vector star. */
@Composable
fun StarBadge(text: String, modifier: Modifier = Modifier, fontSize: Int = 14) {
    Row(
        modifier.background(Eink.Ink, RoundedCornerShape(6.dp)).padding(horizontal = 6.dp, vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        KidIcons.Star(Eink.White, Modifier.size((fontSize + 2).dp))
        Text(text, color = Eink.White, fontSize = fontSize.sp, fontWeight = FontWeight.ExtraBold)
    }
}
