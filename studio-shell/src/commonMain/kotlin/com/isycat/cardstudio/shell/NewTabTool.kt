package com.isycat.cardstudio.shell

import androidx.compose.runtime.Composable

/** A tool the new tab offers: its [id] (for tests), its [title] and [icon] as its tabs show them, and what picking it does. */
class NewTabTool(val id: String, val title: String, val icon: @Composable () -> Unit, val onPick: () -> Unit)
