package com.isycat.cardstudio.kit.ui

import com.isycat.cardstudio.kit.testing.TextFieldTracking
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals

/** Every text field in the kit tells [TextFieldFocus] when it has focus ([textFieldFocus]). */
class TextFieldTrackingTest {
    @Test
    fun `every text field in the kit tracks its focus`() {
        assertEquals(emptyList(), TextFieldTracking.untracked(TextFieldTracking.sources(File("src"))))
    }
}
