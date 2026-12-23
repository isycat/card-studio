package com.isycat.cardstudio.kit.dev

import androidx.compose.runtime.remember
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.isycat.cardstudio.plugin.MicroApp
import java.io.File

/**
 * A plugin's `gradlew :plugin:run`: the microapp [app] makes, in a window of its own inside a stand-in for cardSTUDIO,
 * keeping its settings where the app would (`~/.cardstudio/plugins/<id>`).
 */
fun runInStandIn(app: () -> MicroApp) = application {
    val microApp = remember { app() }
    val host = remember { DevHost(File(System.getProperty("user.home"), ".cardstudio/plugins/${microApp.id}").apply { mkdirs() }) }
    Window(
        onCloseRequest = ::exitApplication,
        title = "cardSTUDIO: ${microApp.title} (stand-in)",
        state = rememberWindowState(width = 1500.dp, height = 950.dp),
        onKeyEvent = { shellKey(microApp, it) },
    ) {
        DevTheme { DevShell(microApp, host) }
    }
}
