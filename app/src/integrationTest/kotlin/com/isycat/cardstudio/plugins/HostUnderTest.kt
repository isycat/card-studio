package com.isycat.cardstudio.plugins

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import com.isycat.cardstudio.host.StudioServices
import com.isycat.cardstudio.studioModules
import com.isycat.cardstudio.studioProgram
import com.isycat.editormodule.frame.EditorWindow
import com.isycat.editormodule.frame.LayerWindows
import com.isycat.editormodule.frame.SystemDialogs
import com.isycat.editormodule.host.EditorSession
import com.isycat.editormodule.host.HostDocuments
import com.isycat.editormodule.host.InputRouter
import com.isycat.editormodule.host.SessionHome
import toolkit.ui.EditorTheme
import toolkit.ui.LocalColors
import toolkit.ui.LocalInterfaceSize
import toolkit.ui.LocalTextFocus
import toolkit.ui.TextFocus
import toolkit.ui.WindowControls

/**
 * cardSTUDIO's whole window content as the editor host draws it in the app (the title bar's tabs, the new tab, the
 * documents), with its own program, modules and colours, for UI tests: what a test clicks is what the person clicks.
 * With [controls], the tab bar is the window's title bar, as on Windows: the program's icon and name first, the window
 * buttons last. [onState] gets the host's documents and its key router once made. Nothing is kept between runs.
 */
@Composable
fun HostUnderTest(
    services: StudioServices,
    controls: WindowControls? = null,
    onState: (HostDocuments, InputRouter) -> Unit = { _, _ -> },
) {
    val program = remember { studioProgram(services) }
    val scope = rememberCoroutineScope()
    val session = remember {
        EditorSession(program, studioModules(services), scope, SystemDialogs, SessionHome.NOTHING, onQuit = {})
    }
    val state = session.documents
    val keys = remember(state) { InputRouter(state, TextFocus(), {}) }
    SideEffect { onState(state, keys) }
    val colors = checkNotNull(program.colors) { "cardSTUDIO gives the host its colours" }
    CompositionLocalProvider(LocalInterfaceSize provides 1f, LocalColors provides colors, LocalTextFocus provides keys.text) {
        EditorTheme {
            EditorWindow(
                state,
                program,
                LayerWindows,
                keys,
                composeKeys = true,
                search = {},
                searching = false,
                onSearched = {},
                controls = controls,
            )
        }
    }
}
