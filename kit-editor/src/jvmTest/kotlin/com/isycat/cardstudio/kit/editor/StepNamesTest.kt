package com.isycat.cardstudio.kit.editor

import kotlin.test.Test
import kotlin.test.assertEquals

class StepNamesTest {
    @Test
    fun `the kit's own picture keys have their own names`() {
        assertEquals("Move picture", StepNames.of("art-move:2"))
        assertEquals("Resize picture", StepNames.of("art-scale:0"))
        assertEquals("Move picture", StepNames.of("art:1:x"))
        assertEquals("Rotate picture", StepNames.of("art:1:rotation"))
        assertEquals("Show or hide picture", StepNames.of("art:0:hidden"))
        assertEquals("Change picture opacity", StepNames.of("art:0:opacity"))
    }

    @Test
    fun `other keys become words, numbers left out`() {
        assertEquals("Change evolves from", StepNames.of("evolves-from"))
        assertEquals("Change design face icons", StepNames.of("design:faceIcons"))
        assertEquals("Change move offset", StepNames.of("move:3:offset"))
        assertEquals("Edit card", StepNames.of(null))
    }
}
