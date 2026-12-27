package com.isycat.cardstudio.kit.ui

import androidx.compose.foundation.Canvas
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
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.isycat.compose.ditto.Ditto
import com.isycat.compose.ditto.Text
import com.isycat.compose.ditto.Tooltip
import com.isycat.compose.ditto.pressable

/*
 * The pieces a game's symbol menu (a SymbolPicker's) is built from: the menu, its titled groups, and the icons and
 * letters in them, each saying what it is when pointed at, so the shorthand is learnt by using it.
 */

/** A [SymbolPicker]'s menu, [width] wide: [content] is its groups. */
@Composable
fun SymbolMenu(width: Dp, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.width(width).padding(horizontal = 6.dp, vertical = 4.dp), content = content)
}

/** A group of a [SymbolMenu]: its [title], then its icons ([MenuIcon]) or letters ([MenuLetter]) in rows. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MenuGroup(title: String, content: @Composable FlowRowScope.() -> Unit) {
    Text(title, style = Ditto.type.heading, color = Ditto.colors.onSurfaceVariant)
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
    val tint = Ditto.colors.onSurface
    val aspect = minOf(icon.aspect, MAX_ASPECT)
    Tooltip(name) {
        Box(
            Modifier
                .size(width = (MENU_ICON.value * maxOf(1f, aspect)).dp + 8.dp, height = MENU_ICON + 8.dp)
                .pressable(RoundedCornerShape(6.dp), onClick = onClick),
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
    Tooltip(name) {
        Box(
            Modifier
                .size(MENU_ICON + 8.dp)
                .pressable(RoundedCornerShape(6.dp), onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            Text(letter, style = Ditto.type.title, color = Ditto.colors.onSurface)
        }
    }
}

private val MENU_ICON = 22.dp
private const val MAX_ASPECT = 2.2f
