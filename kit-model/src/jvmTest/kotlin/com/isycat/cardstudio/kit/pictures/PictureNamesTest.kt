package com.isycat.cardstudio.kit.pictures

import kotlin.test.Test
import kotlin.test.assertEquals

class PictureNamesTest {
    @Test
    fun `pictures are numbered as the Artwork list shows them, the top of the stack first`() {
        // Two pictures: the one added last is on top, listed first.
        assertEquals("Picture 1", pictureName(index = 1, count = 2))
        assertEquals("Picture 2", pictureName(index = 0, count = 2))
        assertEquals("Picture 1", pictureName(index = 0, count = 1))
    }
}
