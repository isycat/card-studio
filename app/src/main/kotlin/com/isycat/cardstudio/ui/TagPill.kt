package com.isycat.cardstudio.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.dp
import com.isycat.cardstudio.core.LayerTag
import com.isycat.cardstudio.shell.AccentLavender
import com.isycat.compose.components.HoverTooltip
import kotlin.math.absoluteValue

// Custom tags take one of these by name, so a tag keeps its colour between runs.
private val CustomTagColors =
    listOf(Color(0xFFA6E3C8), Color(0xFFF2C6A6), Color(0xFFA6D8F2), Color(0xFFE8E0A0), Color(0xFFF2A6A6), Color(0xFFC8B6F2))

/** Each tag's colour, picked to read on the plum chrome. */
val LayerTag.color: Color
    get() = when (this) {
        LayerTag.COLOR -> AccentLavender
        LayerTag.OVERLAY -> Color(0xFFF2A6D4)
        LayerTag.WHITE -> Color(0xFFF4F1FA)
        LayerTag.DEPTH -> Color(0xFF9AB0D9)
        else -> CustomTagColors[name.lowercase().hashCode().absoluteValue % CustomTagColors.size]
    }

/** A small dot in a tag's colour. */
@Composable
fun TagDot(tag: LayerTag, modifier: Modifier = Modifier) {
    Box(modifier.size(8.dp).background(tag.color, CircleShape))
}

/**
 * A small pill naming a layer's tag. With [onChange] it opens a menu of [tags] to retag the layer, ending in a field
 * that makes a new tag ([onCreate]) and picks it.
 */
@Composable
fun TagPill(
    tag: LayerTag,
    modifier: Modifier = Modifier,
    tooltip: String? = null,
    tags: List<LayerTag> = emptyList(),
    onCreate: (String) -> LayerTag? = { null },
    onChange: ((LayerTag) -> Unit)? = null,
) {
    var open by remember { mutableStateOf(false) }
    val pill = @Composable {
        Surface(
            shape = RoundedCornerShape(50),
            color = tag.color.copy(alpha = 0.16f),
            border = BorderStroke(1.dp, tag.color.copy(alpha = 0.8f)),
            modifier = if (onChange != null) Modifier.clickable { open = true } else Modifier,
        ) {
            Text(
                tag.name,
                color = tag.color,
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
            )
        }
    }
    Box(modifier) {
        if (tooltip != null) HoverTooltip(tooltip = { Tooltip(tooltip) }) { pill() } else pill()
        if (onChange != null) {
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                tags.forEach { option ->
                    MenuItem(option.name, close = { open = false }, color = option.color, leadingIcon = { TagDot(option) }) {
                        onChange(option)
                    }
                }
                HorizontalDivider()
                NewTagField(
                    Modifier.padding(horizontal = 12.dp, vertical = 8.dp).width(200.dp),
                    onCreate = { name ->
                        onCreate(name)?.let {
                            open = false
                            onChange(it)
                        }
                    },
                )
            }
        }
    }
}

/** A field for naming a new tag; Enter makes it. */
@Composable
fun NewTagField(modifier: Modifier = Modifier, label: String = "New tag", onCreate: (String) -> Unit) {
    var name by remember { mutableStateOf("") }
    OutlinedTextField(
        value = name,
        onValueChange = { name = it },
        label = { Text(label) },
        placeholder = { Text("Name, then Enter") },
        singleLine = true,
        textStyle = MaterialTheme.typography.bodyMedium,
        modifier =
        modifier.onPreviewKeyEvent { event ->
            val enter = event.type == KeyEventType.KeyDown && (event.key == Key.Enter || event.key == Key.NumPadEnter)
            if (enter && name.isNotBlank()) {
                onCreate(name)
                name = ""
            }
            enter
        },
    )
}
