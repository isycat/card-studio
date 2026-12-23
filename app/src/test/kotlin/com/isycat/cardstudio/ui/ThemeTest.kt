package com.isycat.cardstudio.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.SystemFontFamily
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** fonts are bundled (Roboto), never the system's. */
@OptIn(ExperimentalTestApi::class)
class ThemeTest {
    @Test
    fun `every text style in the theme is in the bundled font`() = runComposeUiTest {
        var styles = emptyList<TextStyle>()
        setContent {
            CardStudioTheme {
                val t = MaterialTheme.typography
                styles = listOf(
                    t.displayLarge, t.displayMedium, t.displaySmall, t.headlineLarge, t.headlineMedium, t.headlineSmall,
                    t.titleLarge, t.titleMedium, t.titleSmall, t.bodyLarge, t.bodyMedium, t.bodySmall,
                    t.labelLarge, t.labelMedium, t.labelSmall,
                )
            }
        }
        waitForIdle()
        assertEquals(15, styles.size)
        assertTrue(styles.all { it.fontFamily != null && it.fontFamily !is SystemFontFamily }, "a style uses a system font")
    }
}
