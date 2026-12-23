package com.isycat.cardstudio.kit.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.FlowRowScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/*
 * The pieces a game's symbol menu (a SymbolPicker's) is built from: the menu, its titled groups, and the icons and
 * letters in them, each saying what it is when pointed at, so the shorthand is learnt by using it.
 */

/** A [SymbolPicker]'s menu, [width] wide: [content] is its groups. */
@Composable
fun SymbolMenu(width: Dp, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.width(width).padding(horizontal = 12.dp, vertical = 4.dp), content = content)
}

/** A group of a [SymbolMenu]: its [title], then its icons ([MenuIcon]) or letters ([MenuLetter]) in rows. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MenuGroup(title: String, content: @Composable FlowRowScope.() -> Unit) {
    Text(title, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    FlowRow(
        Modifier.padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
        content = content,
    )
}

/** An icon to insert, called [name] (with what to type for it) in its tooltip. Wide icons get up to 2.2 times the room. */
@Composable
fun MenuIcon(name: String, icon: FieldIcon, onClick: () -> Unit) {
    val tint = MaterialTheme.colorScheme.onSurface
    val aspect = minOf(icon.aspect, MAX_ASPECT)
    Hover(name) {
        Box(
            Modifier
                .size(width = (MENU_ICON.value * maxOf(1f, aspect)).dp + 8.dp, height = MENU_ICON + 8.dp)
                .clip(RoundedCornerShape(6.dp))
                .clickable(onClick = onClick)
                .pointerHoverIcon(PointerIcon.Hand),
            contentAlignment = Alignment.Center,
        ) {
            Canvas(Modifier.size(width = (MENU_ICON.value * aspect).dp, height = MENU_ICON)) {
                val w = minOf(size.width, size.height * icon.aspect)
                val h = w / icon.aspect
                icon.draw(this, Rect(Offset((size.width - w) / 2, (size.height - h) / 2), Size(w, h)), tint)
            }
        }
    }
}

/** A letter to insert (one keyboards lack), drawn as itself in the icons' place, with [name] in its tooltip. */
@Composable
fun MenuLetter(letter: String, name: String, onClick: () -> Unit) {
    Hover(name) {
        Box(
            Modifier
                .size(MENU_ICON + 8.dp)
                .clip(RoundedCornerShape(6.dp))
                .clickable(onClick = onClick)
                .pointerHoverIcon(PointerIcon.Hand),
            contentAlignment = Alignment.Center,
        ) {
            Text(letter, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
        }
    }
}

private val MENU_ICON = 22.dp
private const val MAX_ASPECT = 2.2f
