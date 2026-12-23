package com.isycat.cardstudio.kit.editor

import androidx.compose.runtime.Composable
import com.isycat.cardstudio.generator.GeneratorMenuItem
import com.isycat.compose.ui.FileTypeFilter
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SessionGeneratorTest {
    private abstract class Session : CardEditorSession<String>

    private class Generator :
        SessionGenerator<String, Session>({
            error("Not shown in this test")
        }, { text -> text.removePrefix("card:").also { require(it != text) } }) {
        override val id = "com.example.cards"
        override val title = "Cards"
        override val cardFiles = FileTypeFilter("Cards", "card")

        @Composable
        override fun Icon() = Unit

        @Composable
        override fun WhenReady(content: @Composable () -> Unit) = content()

        @Composable
        override fun Screen(session: Session) = Unit
    }

    /** the card plugins' generators are the kit's. */
    @Test
    fun `before the tab is shown there's no session, and a card link waits for it`() {
        val generator = Generator()
        assertNull(generator.session)
        assertEquals(emptyList<GeneratorMenuItem>(), generator.menuItems)
        assertNull(generator.history)
        assertNull(generator.cardActions)
        assertTrue(generator.openLink("card:Mew"), "a card link is taken, to open once the tab is shown")
        assertFalse(generator.openLink("not a card"))
        assertEquals(listOf("card"), generator.cardFileExtensions, "the shell knows its card files before it's shown")
    }
}
