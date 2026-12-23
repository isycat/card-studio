package com.isycat.cardstudio.kit.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.DrawScope
import com.isycat.cardstudio.kit.card.CardHitMap
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class FieldAtTest {
    // A card with a name slot across its title bar, a cost slot at the bar's right end, and a rarity mark in the frame.
    private val scene = object : PreviewScene {
        override val size = Size(100f, 140f)
        override val cornerShare = 0f
        override val hits = CardHitMap(
            listOf(
                CardHitMap.Field("name", "Name", 5f, 5f, 95f, 15f),
                CardHitMap.Field("cost", "Mana cost", 75f, 5f, 95f, 15f),
                CardHitMap.Field("rarity", "Rarity", 45f, 130f, 55f, 138f),
            ),
        )

        override fun partAt(at: Offset): PreviewPart? = null

        override fun boundsOf(key: String): Rect? = null

        override fun draw(scope: DrawScope, layer: String?) = Unit
    }

    // A battlefield's rules, printed twice: upside down at the top, upright at the foot. The scene's own box for the rules
    // is the upright one's ink.
    private val twice = object : PreviewScene {
        override val size = Size(140f, 100f)
        override val cornerShare = 0f
        val top = CardHitMap.Field("rules", "Rules", 10f, 5f, 130f, 25f)
        val foot = CardHitMap.Field("rules", "Rules", 10f, 75f, 130f, 95f)
        override val hits = CardHitMap(listOf(top, foot))

        override fun partAt(at: Offset): PreviewPart? = null

        override fun boundsOf(key: String): Rect? = null

        override fun printedBox(key: String): Rect? = Rect(12f, 80f, 90f, 90f).takeIf { key == "rules" }

        override fun draw(scope: DrawScope, layer: String?) = Unit
    }

    @Test
    fun `a field printed twice is outlined at the copy that's pointed at`() {
        val upsideDown = twice.fieldAt(Offset(50f, 15f), null)!!
        assertEquals(Rect(10f, 5f, 130f, 25f), twice.printedBoxAt(upsideDown))
    }

    @Test
    fun `where the scene's own box is the copy pointed at, its ink is outlined`() {
        val upright = twice.fieldAt(Offset(50f, 85f), null)!!
        assertEquals(Rect(12f, 80f, 90f, 90f), twice.printedBoxAt(upright))
    }

    @Test
    fun `the editor opened on one copy stays at that copy`() {
        val editing = PreviewEditing()
        editing.edit("rules", Rect(10f, 5f, 130f, 25f))
        assertEquals(Rect(10f, 5f, 130f, 25f), editing.box)
        editing.edit(null)
        assertNull(editing.box)
    }

    @Test
    fun `a field wins over its own text, which is smaller than its slot`() {
        val text = PreviewPart("name", Rect(5f, 7f, 30f, 13f))
        assertEquals("name", scene.fieldAt(Offset(10f, 10f), text)?.id)
    }

    @Test
    fun `an empty field is found by its slot alone`() {
        assertEquals("cost", scene.fieldAt(Offset(85f, 10f), null)?.id)
    }

    @Test
    fun `a mark in the frame wins over the frame beneath it`() {
        val frame = PreviewPart("frame", Rect(0f, 0f, 100f, 140f))
        assertEquals("rarity", scene.fieldAt(Offset(50f, 134f), frame)?.id)
    }

    @Test
    fun `a picture smaller than the field, placed over it, is picked instead`() {
        val picture = PreviewPart("art:0", Rect(8f, 6f, 20f, 14f))
        assertNull(scene.fieldAt(Offset(10f, 10f), picture))
    }

    @Test
    fun `a field smaller than the picture under it is edited`() {
        val picture = PreviewPart("art:0", Rect(0f, 0f, 100f, 140f))
        assertEquals("cost", scene.fieldAt(Offset(85f, 10f), picture)?.id)
    }
}
