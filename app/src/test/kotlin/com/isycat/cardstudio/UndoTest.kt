package com.isycat.cardstudio

import com.isycat.cardstudio.core.ImageSource
import com.isycat.cardstudio.core.LayerImage
import com.isycat.cardstudio.core.LayerTag
import com.isycat.cardstudio.core.PageFrame
import java.awt.image.BufferedImage
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** "we also need undo/redo"; it "*must* react to adding/deleting layers, cards". */
class UndoTest {
    private var clock = 0L
    private val state = AppState(classify = { LayerTag.COLOR }, now = { clock })

    private fun image(name: String) = LayerImage(ImageSource.FromFile(File(name)), BufferedImage(200, 280, BufferedImage.TYPE_INT_ARGB))

    private val names: List<String> get() = state.cards.map { card -> card.layers.joinToString("+") { it.image.source.label } }

    @Test
    fun `each step is named for what it did, and keeps its name through undo and redo`() {
        state.addCards(listOf(image("a"), image("b")))
        assertEquals("Add cards", state.undoName)
        val id = state.cards[0].id
        state.setMm(Measure.SPACING_X, 6.0)
        assertEquals("Change horizontal spacing", state.undoName)
        state.rotatePage()
        assertEquals("Rotate page", state.undoName)
        state.step("Tag image as Gold foil") { state.createTag("Gold foil")?.also { state.setTag(id, 0, it) } }
        assertEquals("Tag image as Gold foil", state.undoName, "a step is named as a whole, not by its first edit")
        state.removeCards(setOf(id))
        assertEquals("Remove card", state.undoName)

        state.undo()
        assertEquals("Remove card", state.redoName)
        assertEquals("Tag image as Gold foil", state.undoName)
        state.redo()
        assertEquals("Remove card", state.undoName)
    }

    @Test
    fun `every kind of edit gives its step a name of its own`() {
        val recorded = mutableListOf<String>()
        state.onHistoryRecorded = { recorded += it }
        state.addCards(listOf(image("a")))
        val id = state.cards[0].id
        state.addLayer(id, image("a2"))
        state.moveLayer(id, 1, -1)
        state.setTag(id, 0, LayerTag.WHITE)
        state.removeLayer(id, 0)
        state.duplicateCard(id)
        state.moveCardTo(0, 1)
        state.resizeCards(setOf(id), widthPx = 100)
        state.resetCardSize(setOf(id))
        state.frame = PageFrame.DEFAULT.rotated()
        state.createTag("Gold foil")
        state.deleteTag(state.customTags.single())
        assertEquals(
            listOf(
                "Add card", "Add image", "Move image", "Tag image as White", "Remove image", "Duplicate card", "Move card", "Resize card",
                "Reset card size", "Change page", "Create tag Gold foil", "Delete tag Gold foil",
            ),
            recorded,
        )
        assertTrue(recorded.none { it == "Edit" })
    }

    @Test
    fun `adding and removing cards is undone and redone`() {
        state.addCards(listOf(image("a"), image("b")))
        val ids = state.cards.map { it.id }
        state.removeCards(setOf(ids[0]))
        assertEquals(listOf("b"), names)

        state.undo()
        assertEquals(listOf("a", "b"), names)
        assertEquals(ids, state.cards.map { it.id }, "the card comes back as itself")
        state.undo()
        assertEquals(emptyList(), names)
        assertFalse(state.canUndo)

        state.redo()
        assertEquals(listOf("a", "b"), names)
        state.redo()
        assertEquals(listOf("b"), names)
        assertFalse(state.canRedo)
    }

    @Test
    fun `adding and removing layers is undone and redone`() {
        state.addCards(listOf(image("a")))
        val id = state.cards[0].id
        state.addLayer(id, image("a2"))
        state.removeLayer(id, 0)
        assertEquals(listOf("a2"), names)

        state.undo()
        assertEquals(listOf("a+a2"), names)
        state.undo()
        assertEquals(listOf("a"), names)
        state.redo()
        state.redo()
        assertEquals(listOf("a2"), names)
    }

    @Test
    fun `a layer's new tag, made for it, is undone with it`() {
        state.addCards(listOf(image("a")))
        val id = state.cards[0].id
        state.step { state.createTag("Gold foil")?.also { state.setTag(id, 0, it) } }

        state.undo()
        assertEquals(LayerTag.COLOR, state.cards[0].layers[0].tag)
        assertEquals(emptyList(), state.customTags)
    }

    @Test
    fun `keystrokes in one field are undone together, and a pause starts a new step`() {
        val start = state.spacing.xMm
        state.setMm(Measure.SPACING_X, 6.0)
        clock += 100
        state.setMm(Measure.SPACING_X, 63.0, "63")
        clock += 100
        state.setMm(Measure.SPACING_X, 67.5, "63+4.5")
        clock += 10_000
        state.setMm(Measure.SPACING_X, 70.0)

        state.undo()
        assertEquals(67.5, state.spacing.xMm)
        assertEquals("63+4.5", state.formula(Measure.SPACING_X), "the sum comes back with its value")
        state.undo()
        assertEquals(start, state.spacing.xMm)
    }

    @Test
    fun `typing in another field is its own step`() {
        state.setMm(Measure.SPACING_X, 70.0)
        state.setMm(Measure.SPACING_Y, 95.0)
        state.undo()
        assertEquals(70.0, state.spacing.xMm)
    }

    @Test
    fun `a card dragged past several others is one step`() {
        state.addCards(listOf(image("a"), image("b"), image("c")))
        state.beginStep()
        state.moveCardTo(0, 1)
        state.moveCardTo(1, 2)
        state.endStep()
        assertEquals(listOf("b", "c", "a"), names)

        state.undo()
        assertEquals(listOf("a", "b", "c"), names)
    }

    @Test
    fun `a new edit after undoing can't be redone over`() {
        state.addCards(listOf(image("a")))
        state.frame = PageFrame.US_LETTER
        state.undo()
        state.addCards(listOf(image("b")))
        assertFalse(state.canRedo)
        assertEquals(PageFrame.DEFAULT, state.frame)
    }

    @Test
    fun `undoing back to what was saved leaves nothing unsaved`() {
        state.addCards(listOf(image("a")))
        state.saved(File("deck.cshproj"), state.currentRevision)
        state.frame = PageFrame.US_LETTER
        assertTrue(state.dirty)

        state.undo()
        assertFalse(state.dirty)
        state.redo()
        assertTrue(state.dirty)
        state.undo()
        state.undo()
        assertTrue(state.dirty, "before the save is unsaved too")
    }

    @Test
    fun `undo keeps the selection of cards that are still there`() {
        state.addCards(listOf(image("a")))
        state.addCards(listOf(image("b")))
        state.selectAll()
        state.undo()
        assertEquals(setOf(state.cards[0].id), state.selected)
    }

    @Test
    fun `reloaded images stay reloaded through undo and redo`() {
        val fresh = image("a")
        val reloading = AppState(reloadLayer = { fresh }, classify = { LayerTag.COLOR }, now = { clock })
        reloading.addCards(listOf(image("a")))
        reloading.frame = PageFrame.US_LETTER
        reloading.reloadAll()

        reloading.undo()
        assertSame(fresh, reloading.cards[0].layers[0].image)
        reloading.undo()
        reloading.redo()
        assertSame(fresh, reloading.cards[0].layers[0].image)
    }

    @Test
    fun `opening a project forgets what could be undone`() {
        state.addCards(listOf(image("a")))
        state.newProject()
        assertFalse(state.canUndo)
        assertFalse(state.dirty)
    }

    @Test
    fun `a change that changes nothing isn't a step`() {
        state.frame = state.frame
        state.anchor = state.anchor
        assertFalse(state.canUndo)
        assertFalse(state.dirty)
    }
}
