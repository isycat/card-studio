package com.isycat.cardstudio.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Scaffold
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.dp
import com.isycat.cardstudio.AppState
import com.isycat.cardstudio.io.ProjectIo
import com.isycat.cardstudio.ui.CardList
import com.isycat.cardstudio.ui.CardStudioTheme
import com.isycat.cardstudio.ui.DragGhostHost
import com.isycat.cardstudio.ui.ExportButton
import com.isycat.cardstudio.ui.ExportDialogHost
import com.isycat.cardstudio.ui.SettingsPanel
import com.isycat.cardstudio.ui.SheetPreview
import com.isycat.cardstudio.ui.StatusBar
import com.isycat.compose.components.LocalScrollKeys
import com.isycat.compose.components.ScrollKeys
import com.isycat.compose.components.StatusBubbleHost
import com.isycat.compose.components.clearFocusOnPress

/** The sheet's screen: its settings, the preview and the card list, with the status bar under them. */
@Composable
fun SheetScreen(actions: Actions, modifier: Modifier = Modifier) {
    val state = actions.state
    val scrollKeys = remember { ScrollKeys() }
    val focusManager = LocalFocusManager.current
    CardStudioTheme {
        CompositionLocalProvider(LocalScrollKeys provides scrollKeys) {
            Box(
                modifier.onKeyEvent { event ->
                    // Escape on anything focused that doesn't use it lets go of focus, then goes on to deselect the cards.
                    if (event.type == KeyEventType.KeyDown && event.key == Key.Escape) focusManager.clearFocus()
                    event.type == KeyEventType.KeyDown && scrollKeys.onKeyEvent(event)
                },
            ) {
                DragGhostHost {
                    Scaffold(bottomBar = { StatusBar(state, actions) }) { padding ->
                        Row(Modifier.fillMaxSize().padding(padding)) {
                            SettingsPanel(state, Modifier.width(320.dp).fillMaxHeight())
                            VerticalDivider()
                            SheetPreview(state, actions, actions.view, Modifier.weight(1f).fillMaxHeight())
                            VerticalDivider()
                            Column(Modifier.width(440.dp).fillMaxHeight()) {
                                CardList(state, actions, Modifier.weight(1f).fillMaxWidth())
                                HorizontalDivider()
                                ExportButton(state, actions, Modifier.fillMaxWidth().clearFocusOnPress().padding(12.dp))
                            }
                        }
                    }
                }
                StatusBubbleHost(actions.bubbles, Modifier.align(Alignment.Center))
            }
            actions.exportDialog?.let { ExportDialogHost(it) }
        }
    }
}
