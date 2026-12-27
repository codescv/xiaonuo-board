package dev.xiaonuoboard.app.ui

import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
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
import dev.xiaonuoboard.app.AppContainer
import dev.xiaonuoboard.app.i18n.LocalAppStrings
import dev.xiaonuoboard.app.writing.WritingCard
import dev.xiaonuoboard.app.writing.WritingCardProgress
import dev.xiaonuoboard.app.writing.WritingIllustrationFormat
import dev.xiaonuoboard.app.writing.WritingPack
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val WRITING_COLUMNS = 4
private const val WRITING_ROWS = 3

/**
 * Home Tab 2 ("练习写字"): extensible pack selector (ships English Alphabet A–Z by default, plus
 * external zip pack import), Vector/PNG illustration comparison toggle, and a 4×3 paged card grid
 * showing each letter's illustration preview and best auto-grade score.
 */
@Composable
fun WritingTabScreen(
    container: AppContainer,
    modifier: Modifier = Modifier,
    onOpenCard: (packId: String, cardId: String) -> Unit,
) {
    val s = LocalAppStrings.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val packs by container.writingPacks.packs.collectAsState()
    val progressMap by container.writingProgress.progressByKey.collectAsState()
    val settings by container.settings.settings.collectAsState()

    var selectedPackId by remember(packs) { mutableStateOf(packs.firstOrNull()?.id.orEmpty()) }
    val activePack = packs.firstOrNull { it.id == selectedPackId } ?: packs.firstOrNull()
    var pageIndex by remember(activePack?.id) { mutableIntStateOf(0) }
    var importStatus by remember { mutableStateOf<String?>(null) }

    val importPackLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val curStrings = s
        scope.launch {
            val res = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openInputStream(uri)?.use { stream ->
                        container.writingPacks.importPackZip(stream)
                    } ?: error(curStrings.settingsImportDecodeError)
                }
            }
            res.onSuccess { imported ->
                selectedPackId = imported.id
                pageIndex = 0
                importStatus = curStrings.writingImportPackOk(imported.title)
            }.onFailure { err ->
                importStatus = curStrings.writingImportPackFailed(err.message)
            }
        }
    }

    val cards = activePack?.cards.orEmpty()
    val perPage = WRITING_COLUMNS * WRITING_ROWS
    val pageCount = maxOf(1, (cards.size + perPage - 1) / perPage)
    val current = pageIndex.coerceIn(0, pageCount - 1)
    val slice = cards.drop(current * perPage).take(perPage)
    val format = settings.writingIllustrationFormat

    Column(modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // Header
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            KidIcons.PaletteLogo(Eink.Ink, Modifier.size(48.dp))
            Column(Modifier.weight(1f)) {
                Text(s.writingTitle, fontSize = 26.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(s.writingSubtitle, fontSize = 15.sp, color = Eink.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            EinkButton(s.writingImportPack, fontSize = 14, minHeight = 48.dp) {
                runCatching { importPackLauncher.launch(arrayOf("application/zip", "application/octet-stream", "*/*")) }
                    .onFailure { importStatus = s.charsPickerUnavailable }
            }
        }

        // Pack selector + Vector / PNG comparison toggle
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                packs.forEach { pack ->
                    EinkButton(
                        text = s.writingPackCards(pack.title, pack.cards.size),
                        selected = pack.id == activePack?.id,
                        fontSize = 14,
                        minHeight = 46.dp,
                    ) {
                        selectedPackId = pack.id
                        pageIndex = 0
                        importStatus = null
                    }
                }
            }
            if (activePack?.supportsBothFormats == true) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    EinkButton(
                        text = s.writingFormatVector,
                        selected = format == WritingIllustrationFormat.VECTOR,
                        fontSize = 14,
                        minHeight = 46.dp,
                    ) {
                        container.settings.update { it.copy(writingIllustrationFormat = WritingIllustrationFormat.VECTOR) }
                    }
                    EinkButton(
                        text = s.writingFormatPng,
                        selected = format == WritingIllustrationFormat.PNG,
                        fontSize = 14,
                        minHeight = 46.dp,
                    ) {
                        container.settings.update { it.copy(writingIllustrationFormat = WritingIllustrationFormat.PNG) }
                    }
                }
            }
        }

        importStatus?.let { msg ->
            Text(msg, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }

        if (activePack != null) {
            FixedGrid(slice, WRITING_COLUMNS, WRITING_ROWS, Modifier.weight(1f).fillMaxWidth()) { card, mod ->
                val prog = progressMap[WritingCardProgress.progressKey(activePack.id, card.id)]
                WritingCardTile(
                    container = container,
                    pack = activePack,
                    card = card,
                    format = format,
                    progress = prog,
                    modifier = mod,
                    onClick = { onOpenCard(activePack.id, card.id) },
                )
            }
            Pager(current, pageCount, cards.size) { pageIndex = it }
        } else {
            Spacer(Modifier.weight(1f))
        }
    }
}

@Composable
private fun WritingCardTile(
    container: AppContainer,
    pack: WritingPack,
    card: WritingCard,
    format: WritingIllustrationFormat,
    progress: WritingCardProgress?,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val s = LocalAppStrings.current
    val cacheKey = "writing:${pack.id}:${card.id}:${format.storageKey}"
    @Suppress("ProduceStateDoesNotAssignValue")
    val thumb by produceState<Bitmap?>(ThumbCache.get(cacheKey), cacheKey) {
        value = ThumbCache.get(cacheKey) ?: withContext(Dispatchers.IO) {
            container.writingPacks.loadIllustrationBitmap(pack, card, format, sizePx = 160)?.also {
                ThumbCache.put(cacheKey, it)
            }
        }
    }

    Box(
        modifier
            .background(Eink.White, Eink.Shape)
            .border(Eink.Border, Eink.Ink, Eink.Shape)
            .einkClick(onClick = onClick)
            .padding(8.dp),
    ) {
        Column(
            Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = if (card.hasLower) "${card.upper}${card.lower}" else card.upper,
                fontSize = 32.sp,
                fontWeight = FontWeight.ExtraBold,
                maxLines = 1,
            )
            Box(Modifier.weight(1f).fillMaxWidth().padding(vertical = 2.dp), contentAlignment = Alignment.Center) {
                val bmp = thumb
                if (bmp != null && !bmp.isRecycled) {
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = card.word,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
            if (card.word.isNotBlank()) {
                Text(
                    card.word,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            val cnWord = card.subtitle.substringBefore(" · ").trim()
            if (cnWord.isNotBlank()) {
                Text(cnWord, fontSize = 12.sp, color = Eink.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }

        if (progress != null) {
            val badgeText = progress.bestScore?.let { s.writingScoreBadge(it) } ?: s.writingPracticedBadge
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .background(Eink.Ink, RoundedCornerShape(6.dp))
                    .padding(horizontal = 6.dp, vertical = 2.dp),
            ) {
                Text(badgeText, color = Eink.White, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold)
            }
        }
    }
}
