package dev.xiaonuoboard.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.xiaonuoboard.app.AppContainer
import dev.xiaonuoboard.app.data.RefCharacter

private val STRIP_HEIGHT = 88.dp

/**
 * One row of reference-character chips (picture + name), paged with arrows instead of scrolling.
 * [leading] is drawn before the chips (e.g. an "All" filter button).
 */
@Composable
fun CharacterStrip(
    container: AppContainer,
    characters: List<RefCharacter>,
    selected: Collection<String>,
    modifier: Modifier = Modifier,
    perPage: Int = 5,
    leading: (@Composable RowScope.() -> Unit)? = null,
    onTap: (RefCharacter) -> Unit,
) {
    var page by remember { mutableIntStateOf(0) }
    val pageCount = maxOf(1, (characters.size + perPage - 1) / perPage)
    val current = page.coerceIn(0, pageCount - 1)
    val slice = characters.drop(current * perPage).take(perPage)
    Row(
        modifier.fillMaxWidth().height(STRIP_HEIGHT),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        leading?.invoke(this)
        slice.forEach { c ->
            CharacterChip(container, c, selected = c.id in selected, modifier = Modifier.weight(1f).fillMaxHeight()) { onTap(c) }
        }
        repeat(perPage - slice.size) { Spacer(Modifier.weight(1f)) }
        if (pageCount > 1) {
            EinkIconButton(Modifier.width(48.dp).fillMaxHeight(), enabled = current > 0, onClick = { page = current - 1 }) { tint ->
                KidIcons.Chevron(pointsLeft = true, tint = tint)
            }
            EinkIconButton(Modifier.width(48.dp).fillMaxHeight(), enabled = current < pageCount - 1, onClick = { page = current + 1 }) { tint ->
                KidIcons.Chevron(pointsLeft = false, tint = tint)
            }
        }
    }
}

/** A character's picture and name; inverted when [selected]. */
@Composable
fun CharacterChip(
    container: AppContainer,
    character: RefCharacter,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val isSelected = selected
    val name = character.name
    Column(
        modifier
            .semantics {
                contentDescription = name
                this.selected = isSelected
            }
            .background(if (selected) Eink.Ink else Eink.White, Eink.Shape)
            .border(Eink.Border, Eink.Ink, Eink.Shape)
            .einkClick(onClick = onClick)
            .padding(4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        FileThumb(container.characters.imageFile(character.id), character.createdAt, Modifier.weight(1f).fillMaxWidth(), sample = 4)
        Text(
            name, color = if (selected) Eink.White else Eink.Ink, fontSize = 13.sp,
            fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
    }
}
