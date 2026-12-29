package com.isycat.cardstudio.modules.loader

import androidx.compose.ui.geometry.Rect
import com.isycat.cardstudio.cards.PictureTile
import com.isycat.cardstudio.cards.PlacedPicture
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.Image
import kotlin.test.Test
import kotlin.test.assertEquals

/** Which places of a view the window is told to draw again as a card's pictures change. */
class ViewContentTest {
    private fun tile(x: Int) = PictureTile(Image.makeFromBitmap(Bitmap().apply { allocN32Pixels(30, 30) }), x, 0)
    private fun at(left: Float) = Rect(left, 0f, left + 30f, 30f)

    @Test
    fun anotherTileChangesItsPlaceAlone() {
        val (one, two, other) = listOf(tile(0), tile(30), tile(30))
        val before = listOf(PlacedPicture(listOf(one, two), 0f, 0f, 1f))
        assertEquals(emptyList(), changesBetween(before, before.map { it.copy() }))
        assertEquals(setOf(at(30f)), changesBetween(before, listOf(PlacedPicture(listOf(one, other), 0f, 0f, 1f))).toSet())
    }

    @Test
    fun aMovedPictureChangesWhereItWasAndIs() {
        val before = listOf(PlacedPicture(listOf(tile(0)), 0f, 0f, 1f))
        assertEquals(setOf(at(0f), at(100f)), changesBetween(before, listOf(before[0].copy(left = 100f))).toSet())
        assertEquals(setOf(at(0f)), changesBetween(before, emptyList()).toSet())
    }

    @Test
    fun picturesInAnotherOrderChangeAllOfThem() {
        val pictures = listOf(PlacedPicture(listOf(tile(0)), 0f, 0f, 1f), PlacedPicture(listOf(tile(0)), 10f, 0f, 1f))
        assertEquals(setOf(at(0f), at(10f)), changesBetween(pictures, pictures.reversed()).toSet())
    }
}
