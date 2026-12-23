package com.isycat.cardstudio.shell

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.isycat.compose.ui.TitleBarDefaults

/**
 * cardSTUDIO's theme, the one source for the desktop app and the web app: deep plum chrome with a lilac/lavender accent,
 * round panel corners, and all text in the bundled Roboto.
 */

// Accent: lilac / lavender.
val AccentLavender = Color(0xFFC9B1F1)

// Deep plum surfaces.
private val PlumBackground = Color(0xFF120F1A)
private val PlumSurfaceVariant = Color(0xFF282236)

private val SoftWhite = Color(0xFFEEE9F7)
private val Heather = Color(0xFFADA2C6) // muted secondary text

val CardStudioDarkColorScheme = darkColorScheme(
    primary = AccentLavender,
    onPrimary = Color(0xFF2B1650),
    primaryContainer = Color(0xFF3D2E63),
    onPrimaryContainer = Color(0xFFEADDFF),
    secondary = Color(0xFFDCCAF5),
    onSecondary = Color(0xFF2A1F3D),
    secondaryContainer = Color(0xFF3A3150), // selected chip / selected list row
    onSecondaryContainer = Color(0xFFEBDDFF),
    background = PlumBackground,
    onBackground = SoftWhite,
    // The side panes, the status bar and section headers are the background's colour, as is the title bar's tab in front,
    // so the tab runs on into what it shows . Raised things (menus, dialogs, overlays) take the surface containers below.
    surface = PlumBackground,
    onSurface = SoftWhite,
    surfaceVariant = PlumSurfaceVariant,
    onSurfaceVariant = Heather,
    outline = Color(0xFF7A6F92),
    outlineVariant = Color(0xFF3A3248),
    // Menus, dialogs and other raised surfaces use these; without them they'd fall back to Material's grey-purple.
    surfaceContainerLowest = Color(0xFF0E0B14),
    surfaceContainerLow = Color(0xFF17131F),
    surfaceContainer = Color(0xFF1F1A2A),
    surfaceContainerHigh = Color(0xFF262033),
    surfaceContainerHighest = Color(0xFF2E273D),
    surfaceBright = Color(0xFF342C44),
    surfaceDim = PlumBackground,
)

/**
 * The background of a viewport, the area around what a view shows (the print sheet's pages, a card maker's card): pure
 * black .
 */
val ViewportBackground = Color(0xFF000000)

/** How round the corners of the app's panels and cards are (the theme's medium shape), the splash screen's too. */
val PanelCornerRadius = 12.dp

private val CardStudioShapes = Shapes(medium = RoundedCornerShape(PanelCornerRadius))

/** The theme: the colours, the shapes, and every text style in the bundled Roboto ([TitleBarDefaults.fontFamily]). */
@Composable
fun ShellTheme(content: @Composable () -> Unit) {
    val typography = Typography().inFamily(TitleBarDefaults.fontFamily())
    MaterialTheme(colorScheme = CardStudioDarkColorScheme, shapes = CardStudioShapes, typography = typography, content = content)
}

/** Every one of these styles in [family]. */
fun Typography.inFamily(family: FontFamily): Typography = Typography(
    displayLarge = displayLarge.copy(fontFamily = family),
    displayMedium = displayMedium.copy(fontFamily = family),
    displaySmall = displaySmall.copy(fontFamily = family),
    headlineLarge = headlineLarge.copy(fontFamily = family),
    headlineMedium = headlineMedium.copy(fontFamily = family),
    headlineSmall = headlineSmall.copy(fontFamily = family),
    titleLarge = titleLarge.copy(fontFamily = family),
    titleMedium = titleMedium.copy(fontFamily = family),
    titleSmall = titleSmall.copy(fontFamily = family),
    bodyLarge = bodyLarge.copy(fontFamily = family),
    bodyMedium = bodyMedium.copy(fontFamily = family),
    bodySmall = bodySmall.copy(fontFamily = family),
    labelLarge = labelLarge.copy(fontFamily = family),
    labelMedium = labelMedium.copy(fontFamily = family),
    labelSmall = labelSmall.copy(fontFamily = family),
)
