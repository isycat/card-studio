package com.isycat.cardstudio

import com.isycat.cardstudio.core.Anchor
import com.isycat.cardstudio.core.AxisAnchor
import com.isycat.cardstudio.core.CardSize
import com.isycat.cardstudio.core.Fill
import com.isycat.cardstudio.core.ImageSource
import com.isycat.cardstudio.core.LayerImage
import com.isycat.cardstudio.core.LayerSettings
import com.isycat.cardstudio.core.LayerTag
import com.isycat.cardstudio.core.PageFrame
import com.isycat.cardstudio.core.Spacing
import com.isycat.cardstudio.core.SpacingMode
import com.isycat.cardstudio.core.Units
import java.awt.image.BufferedImage
import java.io.File
import java.io.IOException
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AppStateTest {
    private fun image(name: String, w: Int = 200, h: Int = 280) =
        LayerImage(ImageSource.FromFile(File(name)), BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB))

    @Test
    fun `cards report their shared size and layers`() {
        val state = AppState()
        state.addCards(listOf(image("a"), image("b")))
        state.addLayer(state.cards[0].id, image("a2"))

        // Blank images read as overlays; card 1's two share the tag, merged in order.
        assertEquals(listOf(LayerTag.OVERLAY), state.usedTags)
        assertEquals(listOf("a", "a2"), state.cards[0].layers(LayerTag.OVERLAY).map { it.image.source.label })
        assertEquals(200, state.slot?.widthPx)
        assertTrue(state.layout!!.fits)
    }

    /** a card file's cards join the project, and its layers can join a card, with their tags. */
    @Test
    fun `cards from card files keep their tags, made in the project when it lacks them`() {
        val state = AppState()
        state.addCards(listOf(image("a")))
        val foil = LayerTag("gold foil")
        val imported = Card(0, listOf(CardLayer(image("absol"), LayerTag.COLOR), CardLayer(image("shine"), foil, tagSetByUser = true)))

        state.importCards(listOf(imported))
        assertEquals(2, state.cards.size)
        assertEquals(listOf(LayerTag.COLOR, foil), state.cards[1].layers.map { it.tag })
        assertEquals(listOf(foil), state.customTags)
        assertTrue(state.cards[1].id != state.cards[0].id)

        state.addLayer(state.cards[0].id, image("shine 2"), LayerTag("Gold Foil"), tagSetByUser = true)
        assertEquals(foil, state.cards[0].layers.last().tag, "matched by name, whatever the case")
        assertTrue(state.cards[0].layers.last().tagSetByUser)
        state.addLayer(state.cards[0].id, image("shine 3"), foil)
        assertEquals(foil, state.cards[0].layers.last().tag, "a tag the card already has is shared, on top")
        assertEquals(listOf("shine 2", "shine 3"), state.cards[0].layers(foil).map { it.image.source.label })
    }

    /** cards of different sizes are a valid sheet, not an error. */
    @Test
    fun `cards of different sizes are laid out in slots the size of the largest`() {
        val state = AppState()
        state.addCards(listOf(image("a"), image("b", w = 100, h = 300)))
        assertEquals(2, state.distinctSizes.size)
        assertEquals(CardSize(200, 300), state.slot)
        assertTrue(state.layout!!.fits)
        assertEquals(CardSize(200, 300), state.layout!!.slot)
    }

    @Test
    fun `switching what spacing measures keeps the cards where they are`() {
        val state = AppState()
        state.addCards(listOf(image("a"), image("b")))
        val before = state.layout!!.placements
        state.setSpacingMode(SpacingMode.BETWEEN)
        assertEquals(SpacingMode.BETWEEN, state.spacing.mode)
        assertEquals(before, state.layout!!.placements)
    }

    /** "the maths should stay here, not disappear, and should be in the saved project file". */
    @Test
    fun `a typed sum stays with its measure until the value is changed some other way`() {
        val state = AppState()
        state.saved(File("deck.cshproj"), state.currentRevision)
        state.setMm(Measure.SPACING_X, 67.5, "63.5+4")
        assertEquals(67.5, state.spacing.xMm)
        assertEquals("63.5+4", state.formula(Measure.SPACING_X))
        assertEquals(mapOf(Measure.SPACING_X to "63.5+4"), state.project.formulas)
        assertTrue(state.dirty)

        state.setSpacingMode(SpacingMode.BETWEEN)
        assertNull(state.formula(Measure.SPACING_X), "the sum no longer works out to the converted gap")
        assertEquals(emptyMap(), state.project.formulas)
    }

    /** "We need to be able to force the size of a card in mm or px". */
    @Test
    fun `a card can be forced to a size, keeping its proportions unless told otherwise`() {
        val state = AppState()
        state.addCards(listOf(image("a"), image("b")))
        val first = setOf(state.cards[0].id)

        state.resizeCards(first, widthPx = 100)
        assertEquals(CardSize(100, 140), state.cards[0].size)
        assertEquals(CardSize(200, 280), state.cards[0].natural)
        assertEquals(listOf(CardSize(100, 140), null), state.project.cardSizes)
        assertEquals(CardSize(200, 280), state.slot, "the slot still fits the largest card")

        state.resizeCards(first, heightPx = 300, keepProportions = false)
        assertEquals(CardSize(100, 300), state.cards[0].size)
        assertEquals(CardSize(200, 300), state.slot)

        state.resizeCards(first, widthPx = 200, heightPx = 280)
        assertNull(state.cards[0].forcedSize, "forcing a card to its own size clears the override")

        state.resizeCards(first, widthPx = 50)
        state.resetCardSize(first)
        assertNull(state.cards[0].forcedSize)
    }

    /** "a single toggle with 1 setting visible when enabled (margin, default 1mm)". */
    @Test
    fun `fill is off until turned on, with a 1 mm margin that can be typed as a sum`() {
        val state = AppState()
        assertNull(state.fill)
        state.fill = Fill()
        assertEquals(1.0, state.mm(Measure.FILL_MARGIN))

        state.setMm(Measure.FILL_MARGIN, 1.5, "1+0.5")
        assertEquals(Fill(1.5), state.project.fill)
        assertEquals(mapOf(Measure.FILL_MARGIN to "1+0.5"), state.project.formulas)
    }

    @Test
    fun `turning the page takes the width and height sums along`() {
        val state = AppState()
        state.frame = PageFrame.custom(200.0, 150.0)
        state.setMm(Measure.PAGE_WIDTH, 210.0, "200+10")
        state.rotatePage()
        assertEquals(PageFrame.custom(150.0, 210.0), state.frame)
        assertEquals("200+10", state.formula(Measure.PAGE_HEIGHT))
        assertNull(state.formula(Measure.PAGE_WIDTH))
    }

    @Test
    fun `the anchor moves the cards, marks the project changed and is saved with it`() {
        val state = AppState()
        // A full-size card, so the grid has room to move towards the corner.
        state.addCards(listOf(image("a", CardSize.REFERENCE.widthPx, CardSize.REFERENCE.heightPx)))
        state.saved(File("deck.cshproj"), state.currentRevision)
        val centred = state.layout!!.placements.single()
        state.anchor = Anchor(AxisAnchor.START, AxisAnchor.START)
        assertTrue(state.dirty)
        // The grid's first cell meets the corner: the card sits half a gap in from it.
        val halfGap = Units.mmToPxRounded(state.spacing.gapXMm(state.layout!!.slot) / 2)
        assertEquals(halfGap, state.layout!!.placements.single().xPx)
        assertTrue(centred.xPx > halfGap)
        assertEquals(state.anchor, state.project.anchor)
    }

    @Test
    fun `reload selected only touches selected cards and keeps pasted layers`() {
        val reloaded = mutableListOf<String>()
        val state =
            AppState(reloadLayer = {
                reloaded += it.source.label
                it
            })
        state.addCards(listOf(image("a"), image("b")))
        state.addLayer(state.cards[0].id, LayerImage(ImageSource.Pasted(), BufferedImage(200, 280, BufferedImage.TYPE_INT_ARGB)))
        state.toggleSelected(state.cards[0].id)

        state.reloadSelected()

        assertEquals(listOf("a"), reloaded)
        assertEquals("Reloaded 1 image", state.status)
    }

    @Test
    fun `reload failures keep the old image and are reported`() {
        val state = AppState(reloadLayer = { throw IOException("gone") })
        state.addCards(listOf(image("a")))
        val before = state.cards[0].layers[0]

        state.reloadAll()

        assertEquals(before, state.cards[0].layers[0])
        assertEquals("Couldn't reload 1: a: gone", state.status)
    }

    @Test
    fun `duplicate, move and remove cards`() {
        val state = AppState()
        state.addCards(listOf(image("a"), image("b")))
        val (a, b) = state.cards.map { it.id }
        state.duplicateCard(a)
        state.moveCard(b, -1)
        assertEquals(listOf("a", "b", "a"), state.cards.map { it.layers[0].image.source.label })

        state.selectAll()
        state.removeCards(setOf(b))
        assertEquals(2, state.cards.size)
        assertTrue(b !in state.selected)
    }

    @Test
    fun `cards can be dragged to any position`() {
        val state = AppState()
        state.addCards(listOf(image("a"), image("b"), image("c"), image("d")))
        state.moveCardTo(0, 2)
        assertEquals(listOf("b", "c", "a", "d"), state.cards.map { it.layers[0].image.source.label })
        state.moveCardTo(3, 0)
        assertEquals(listOf("d", "b", "c", "a"), state.cards.map { it.layers[0].image.source.label })
    }

    @Test
    fun `layers can be reordered and removed`() {
        val state = AppState()
        state.addCards(listOf(image("a")))
        val id = state.cards[0].id
        state.addLayer(id, image("a2"))
        state.moveLayer(id, 1, -1)
        assertEquals(listOf("a2", "a"), state.cards[0].layers.map { it.image.source.label })
        state.removeLayer(id, 0)
        assertEquals(listOf("a"), state.cards[0].layers.map { it.image.source.label })
    }

    @Test
    fun `export writes one png per tag across all cards`() {
        val tags = mapOf("a" to LayerTag.COLOR, "b" to LayerTag.COLOR, "b-depth" to LayerTag.DEPTH)
        val state = taggedState(tags)
        state.frame = PageFrame.custom(30.0, 30.0)
        state.spacing = Spacing.gap(3.0)
        state.addCards(listOf(typed("a"), typed("b")))
        state.addLayer(state.cards[1].id, typed("b-depth"))
        val dir = Files.createTempDirectory("export").toFile()

        val files = state.export(dir)

        assertEquals(listOf("color.png", "depth.png"), files.map { it.name })
    }

    @Test
    fun `new layers are placed by tag, an overlay above the colour layer`() {
        val state = taggedState(mapOf("art" to LayerTag.COLOR, "frame" to LayerTag.OVERLAY, "depth" to LayerTag.DEPTH))
        state.addCards(listOf(typed("depth")))
        val id = state.cards[0].id
        state.addLayer(id, typed("frame"))
        state.addLayer(id, typed("art"))

        assertEquals(listOf(LayerTag.COLOR, LayerTag.OVERLAY, LayerTag.DEPTH), state.cards[0].layers.map { it.tag })
    }

    @Test
    fun `retagging onto a tag the card already has stacks them, in the card's order`() {
        val state = taggedState(mapOf("art" to LayerTag.COLOR, "depth" to LayerTag.DEPTH, "frame" to LayerTag.OVERLAY))
        state.addCards(listOf(typed("art")))
        val id = state.cards[0].id
        state.addLayer(id, typed("depth"))
        state.addLayer(id, typed("frame"))
        assertEquals(listOf(LayerTag.COLOR, LayerTag.OVERLAY, LayerTag.DEPTH), state.cards[0].layers.map { it.tag })

        state.setTag(id, 2, LayerTag.COLOR)

        assertEquals(listOf(LayerTag.COLOR, LayerTag.COLOR, LayerTag.OVERLAY), state.cards[0].layers.map { it.tag })
        assertEquals(listOf("art", "depth"), state.cards[0].layers(LayerTag.COLOR).map { it.image.source.label })
        assertTrue(state.cards[0].layers[1].tagSetByUser)
    }

    /** several layers can share a tag, merged in order, each with its own settings. */
    @Test
    fun `layers of one tag move among themselves, not past other tags`() {
        val state = taggedState(mapOf("a" to LayerTag.COLOR, "b" to LayerTag.COLOR, "frame" to LayerTag.OVERLAY))
        state.addCards(listOf(typed("a")))
        val id = state.cards[0].id
        state.addLayer(id, typed("b"))
        state.addLayer(id, typed("frame"))
        val card = { state.cards[0] }
        assertEquals(0..1, state.sameTagRange(card(), 0))

        state.moveLayer(id, 1, -1)
        assertEquals(listOf("b", "a", "frame"), card().layers.map { it.image.source.label })
        state.moveLayer(id, 1, 1)
        assertEquals(listOf("b", "a", "frame"), card().layers.map { it.image.source.label }, "the overlay stays on top")

        state.setLayerSettings(id, 0, LayerSettings(opacity = 0.5))
        assertEquals(0.5, card().layers[0].settings.opacity)
        assertEquals(LayerSettings.NONE, card().layers[1].settings)
        state.undo()
        assertEquals(LayerSettings.NONE, card().layers[0].settings)
    }

    /** layers are ordered by dragging the preview's chips; every card restacks to match. */
    @Test
    fun `moving a tag restacks every card and undoes in one step`() {
        val state = taggedState(mapOf("art" to LayerTag.COLOR, "frame" to LayerTag.OVERLAY, "white" to LayerTag.WHITE))
        state.addCards(listOf(typed("art")))
        val id = state.cards[0].id
        state.addLayer(id, typed("frame"))
        state.addLayer(id, typed("white"))

        assertEquals(listOf("white", "art", "frame"), state.cards[0].layers.map { it.image.source.label }, "white under colour")
        state.moveTag(LayerTag.COLOR, LayerTag.WHITE)

        assertEquals(listOf(LayerTag.COLOR, LayerTag.WHITE, LayerTag.OVERLAY, LayerTag.DEPTH), state.tags)
        assertEquals(listOf("art", "white", "frame"), state.cards[0].layers.map { it.image.source.label })
        assertEquals(listOf("Color", "White", "Overlay", "Depth"), state.project.layerOrder)
        state.addLayer(id, typed("white"), LayerTag.WHITE)
        assertEquals(LayerTag.WHITE, state.cards[0].layers[2].tag, "a new layer stacks with its tag, in the new order")

        state.undo()
        state.undo()
        assertEquals(LayerTag.BUILT_IN, state.tags)
        assertEquals(emptyList(), state.project.layerOrder, "the default order isn't stored")
    }

    /** "it should be white under color under depth". */
    @Test
    fun `custom tags stack over the inks and under the depth map, even in an order of the user's own`() {
        val state = AppState()
        val foil = state.createTag("Gold foil")!!
        assertEquals(listOf(LayerTag.WHITE, LayerTag.COLOR, LayerTag.OVERLAY, foil, LayerTag.DEPTH), state.tags)

        state.moveTag(LayerTag.COLOR, LayerTag.WHITE)
        val gloss = state.createTag("Gloss")!!
        assertEquals(listOf(LayerTag.COLOR, LayerTag.WHITE, LayerTag.OVERLAY, foil, gloss, LayerTag.DEPTH), state.tags)
    }

    @Test
    fun `the export merges a tag's layers with their processing, and depth against the tallest`() {
        val state = taggedState(mapOf("art" to LayerTag.COLOR, "d1" to LayerTag.DEPTH, "d2" to LayerTag.DEPTH))
        state.addCards(listOf(typed("art")))
        val id = state.cards[0].id
        state.addLayer(id, typed("d1"))
        state.addLayer(id, typed("d2"))
        state.setLayerSettings(id, 2, LayerSettings(depthMm = 0.6))

        assertEquals(0.6, state.tallestDepthMm)
        val prints = state.sheetLayer(LayerTag.DEPTH).prints.single()
        assertEquals(listOf(0.5, 1.0), prints.map { it.processing.brightness })
    }

    /** "per-card layer settings should override per-project layer settings". */
    @Test
    fun `a tag's settings apply to every card's layers that don't have their own`() {
        val state = taggedState(mapOf("art" to LayerTag.COLOR, "d1" to LayerTag.DEPTH, "d2" to LayerTag.DEPTH))
        state.addCards(listOf(typed("art"), typed("art")))
        val (first, second) = state.cards.map { it.id }
        state.setTagSettings(LayerTag.COLOR, LayerSettings(opacity = 0.5, dither = true))
        state.setLayerSettings(second, 0, LayerSettings(opacity = 0.8))

        assertEquals(listOf(0.5, 0.8), state.sheetLayer(LayerTag.COLOR).prints.map { it.single().processing.opacity })
        assertEquals(listOf(true, true), state.cards.map { state.applied(it.layers[0]).dither }, "the card keeps the tag's dithering")
        assertEquals(0.5, state.applied(LayerTag.COLOR).opacity)
        assertEquals(LayerSettings.NONE, state.cards.first { it.id == first }.layers[0].settings, "the card's own are left unset")

        state.addLayer(first, typed("d1"))
        state.addLayer(second, typed("d2"))
        state.setTagSettings(LayerTag.DEPTH, LayerSettings(depthMm = 0.6))
        state.setLayerSettings(second, 1, LayerSettings(depthMm = 0.3))
        assertEquals(0.6, state.tallestDepthMm)
        assertEquals(listOf(1.0, 0.5), state.sheetLayer(LayerTag.DEPTH).prints.map { it.single().processing.brightness })

        state.undo()
        state.undo()
        state.undo()
        state.undo()
        state.undo()
        assertEquals(LayerSettings(opacity = 0.5, dither = true), state.settingsFor(LayerTag.COLOR))
        state.undo()
        assertEquals(emptyMap(), state.tagSettings)
        assertEquals(1.0, state.applied(LayerTag.COLOR).opacity, "back to the default")
    }

    @Test
    fun `a tag's settings follow it when it's renamed, go when it's deleted, and are kept in the project`() {
        val state = AppState()
        val foil = state.createTag("Foil")!!
        state.setTagSettings(foil, LayerSettings(opacity = 0.4))
        state.setTagSettings(foil, LayerSettings(opacity = 0.45))
        state.undo()
        assertEquals(emptyMap(), state.tagSettings, "settings typed one after another undo together")
        state.redo()

        state.renameTag(foil, "Gold foil")
        val gold = state.tags.single { it.name == "Gold foil" }
        assertEquals(mapOf(gold to LayerSettings(opacity = 0.45)), state.project.tagSettings)

        val reopened = AppState().apply { open(state.project, file = null) }
        assertEquals(LayerSettings(opacity = 0.45), reopened.settingsFor(gold))

        state.setTagSettings(gold, LayerSettings.NONE)
        assertEquals(emptyMap(), state.tagSettings, "a tag with nothing set has no entry")
        state.undo()
        state.deleteTag(gold)
        assertEquals(emptyMap(), state.tagSettings)
    }

    @Test
    fun `custom tags can be made, renamed and deleted once unused`() {
        val state = AppState()
        state.addCards(listOf(image("a")))
        val foil = state.createTag("Foil")!!
        assertEquals(foil, state.createTag("foil"), "names are unique regardless of case")
        state.setTag(state.cards[0].id, 0, foil)

        state.deleteTag(foil)
        assertEquals(listOf(foil), state.customTags, "a tag in use isn't deleted")
        assertTrue(state.renameTag(foil, "Gold foil"))
        assertEquals(LayerTag("Gold foil"), state.cards[0].layers[0].tag)
        assertFalse(state.renameTag(LayerTag("Gold foil"), "color"), "can't take a built-in tag's name")

        state.removeLayer(state.cards[0].id, 0)
        state.deleteTag(LayerTag("Gold foil"))
        assertEquals(emptyList(), state.customTags)
    }

    @Test
    fun `edits make the project dirty and saving makes it clean`() {
        val state = AppState()
        assertFalse(state.dirty)
        state.addCards(listOf(image("a")))
        assertTrue(state.dirty)
        val revision = state.currentRevision
        state.saved(File("deck.cshproj"), revision)
        assertFalse(state.dirty)
        assertEquals("deck", state.projectName)
        state.spacing = state.spacing.copy(yMm = 9.0)
        assertTrue(state.dirty)
    }

    @Test
    fun `one image can be reloaded on its own`() {
        val reloaded = mutableListOf<String>()
        val state =
            AppState(reloadLayer = {
                reloaded += it.source.label
                it
            })
        state.addCards(listOf(image("a"), image("b")))
        state.addLayer(state.cards[0].id, image("a2"))

        state.reloadImage(state.cards[0].id, 1)

        assertEquals(listOf("a2"), reloaded)
    }

    @Test
    fun `reloading keeps each image's tag`() {
        var detected = LayerTag.COLOR
        val state = AppState(reloadLayer = { it }, classify = { detected })
        state.addCards(listOf(image("a")))
        detected = LayerTag.DEPTH

        state.reloadAll()

        assertEquals(LayerTag.COLOR, state.cards[0].layers[0].tag)
    }

    private val names = mutableMapOf<BufferedImage, String>()

    private fun typed(name: String) = image(name).also { names[it.image] = name }

    private fun taggedState(tags: Map<String, LayerTag>) = AppState(classify = { tags.getValue(names.getValue(it)) })
}
