package com.isycat.cardstudio.host

import androidx.compose.ui.graphics.Color
import com.isycat.cardstudio.shell.AccentLavender
import com.isycat.cardstudio.shell.CardStudioDarkColorScheme
import toolkit.ui.EditorColors

// The title bar's grey, as cardSTUDIO's own title bar had it (app/review/pane-colour.png).
private val TITLE_BAR = Color(0xFF1F2026)

// The title bar's neutral greys, as cardSTUDIO's own title bar had them (compose-lib TitleBarDefaults.colors): text,
// unselected tabs, tab icons and hints, and what is under the pointer.
private val TEXT = Color(0xFFE4E6EC)
private val TEXT_SECONDARY = Color(0xFFA3A7B3)
private val TEXT_MUTED = Color(0xFF8B8F9C)
private val HOVER = Color(0xFF2A2C35)

// Disabled controls and menu items, the title bar's grey.
private val TEXT_DISABLED = Color(0xFF5A5E6A)

// Filled accent controls: a deeper lavender than the accent.
private val ACCENT_STRONG = Color(0xFF9F86D9)

/**
 * The editor host's colours in cardSTUDIO's theme ([CardStudioDarkColorScheme]): plum surfaces with the lavender accent,
 * and the title bar's neutral greys as before the host. No blue anywhere. The window and side panes are the theme's background, as the tab in
 * front is.
 */
val StudioColors: EditorColors = CardStudioDarkColorScheme.let { scheme ->
    EditorColors(
        window = scheme.background,
        panel = scheme.background,
        panelRaised = scheme.surfaceContainer,
        header = TITLE_BAR,
        field = scheme.surfaceContainerLowest,
        fieldHover = scheme.surfaceContainerLow,
        border = scheme.outlineVariant,
        borderStrong = scheme.outline,
        hover = HOVER,
        pressed = scheme.surfaceBright,
        text = TEXT,
        textSecondary = TEXT_SECONDARY,
        textMuted = TEXT_MUTED,
        textDisabled = TEXT_DISABLED,
        accent = AccentLavender,
        accentStrong = ACCENT_STRONG,
        selection = scheme.secondaryContainer,
        selectionInactive = scheme.surfaceVariant,
        focus = AccentLavender,
        // The host's own blue would show here; cardSTUDIO has none.
        prefab = AccentLavender,
    )
}
