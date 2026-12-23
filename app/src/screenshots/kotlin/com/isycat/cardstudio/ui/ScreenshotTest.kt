package com.isycat.cardstudio.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SkikoComposeUiTest
import androidx.compose.ui.test.filterToOne
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.isPopup
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.rightClick
import androidx.compose.ui.test.runSkikoComposeUiTest
import androidx.compose.ui.unit.Density
import com.isycat.cardstudio.core.Fill
import com.isycat.cardstudio.core.LayerSettings
import com.isycat.cardstudio.core.LayerTag
import com.isycat.cardstudio.core.PageFrame
import com.isycat.cardstudio.core.Spacing
import com.isycat.cardstudio.core.SpacingMode
import com.isycat.cardstudio.core.areas
import com.isycat.compose.ui.TitleBarTags
import com.isycat.compose.ui.TitleBarWindow
import kotlinx.coroutines.CoroutineScope
import java.io.File
import java.nio.file.Files
import javax.imageio.ImageIO
import kotlin.test.Test

/**
 * Renders the main screens with full-size synthetic cards into `build/screenshots`, for reviewing how a change looks.
 * Run with `gradlew :app:screenshots`; the normal test run skips these.
 */
@OptIn(ExperimentalTestApi::class)
class ScreenshotTest {
    private val dir = File(System.getProperty("cardstudio.screenshotDir") ?: "build/screenshots").apply { mkdirs() }

    /** One screen: [arrange] fills the state before it's shown, [act] works the UI after. */
    private fun shoot(
        name: String,
        widthDp: Int = 1400,
        heightDp: Int = 900,
        scene: Scene = Scene(),
        arrange: Scene.() -> Unit = {},
        settleAfter: Boolean = true,
        act: SkikoComposeUiTest.(Scene) -> Unit = {},
    ) = runSkikoComposeUiTest(Size(widthDp * DENSITY, heightDp * DENSITY), Density(DENSITY)) {
        scene.apply(arrange)
        setContent { CardStudioTheme { SheetScreen(scene.actions) } }
        settle()
        act(scene)
        if (settleAfter) settle()
        ImageIO.write(captureToImage().toAwtImage(), "png", File(dir, "$name.png"))
    }

    private fun SkikoComposeUiTest.settle() {
        repeat(SETTLE_ROUNDS) {
            waitForIdle()
            waitUntil(timeoutMillis = PREVIEW_TIMEOUT_MS) { !Previews.busy && !ProcessedPreviews.busy }
            mainClock.advanceTimeBy(ANIMATION_MS)
        }
        waitForIdle()
    }

    @Test
    fun `01 empty, with recent projects`() =
        shoot("01-empty", scene = Scene(recent = listOf("Mega Absol deck", "Gold foil test", "Japanese promos")))

    @Test
    fun `02 sheet`() = shoot("02-sheet", arrange = { deck() })

    @Test
    fun `03 one card selected among mixed sizes`() = shoot("03-selected-mixed-sizes", arrange = {
        deck(smaller = true)
        state.toggleSelected(state.cards[4].id)
    })

    @Test
    fun `04 zoomed in with minimap`() = shoot("04-zoomed-minimap", arrange = { deck() }, act = { it.view.zoom(ZOOM) })

    @Test
    fun `06 maths in a millimetre field`() = shoot("06-maths-custom-page", arrange = {
        deck(cards = 4)
        state.frame = PageFrame.custom(200.0, 150.0)
    }, act = { onNodeWithTag("spacing-x").performTextReplacement("63.5+4") })

    @Test
    fun `07 short window scrolls the side panel`() = shoot("07-short-window", heightDp = 620, arrange = {
        deck(cards = 3)
        state.frame = PageFrame.custom(200.0, 150.0)
    })

    @Test
    fun `08 right-click menu on a card`() = shoot("08-sheet-menu", arrange = { deck() }, act = {
        onNodeWithTag("sheet").performMouseInput { rightClick(center) }
        onNodeWithText("Reload all").assertExists()
    })

    @Test
    fun `09 a pitch smaller than the card overlaps cards`() = shoot("09-overlap", arrange = {
        deck(cards = 6)
        state.spacing = Spacing(20.0, 60.0, SpacingMode.PERIOD)
    })

    @Test
    fun `10 a pitch too small to lay out`() = shoot("10-pitch-too-small", arrange = {
        deck(cards = 4)
        state.spacing = Spacing(0.0, 95.0, SpacingMode.PERIOD)
    })

    @Test
    fun `11 a sum kept in a field after Enter`() = shoot("11-sum-kept", arrange = { deck(cards = 4) }, act = {
        onNodeWithTag("spacing-x").performTextReplacement("63.5 + 4")
        onNodeWithTag("spacing-x").performKeyInput { pressKey(Key.Enter) }
    })

    @Test
    fun `12 a selected card forced to a size`() = shoot("12-card-size", arrange = {
        deck(cards = 6)
        state.toggleSelected(state.cards[1].id)
    }, act = { onNodeWithTag("card-width").performTextReplacement("50") })

    @Test
    fun `13 fill gaps`() = shoot("13-fill", arrange = {
        deck(cards = 6)
        state.fill = Fill()
    })

    @Test
    fun `14 fill gaps, zoomed in where four cards meet`() = shoot("14-fill-zoomed", arrange = {
        deck(cards = 6)
        state.fill = Fill()
    }, act = { scene ->
        val areas = scene.state.layout!!.areas(scene.state.cards.map { it.sheetCard }, page = 0).sortedBy { it.cardIndex }
        scene.view.centreOn(Offset((areas[0].right + areas[1].left) / 2f, (areas[0].bottom + areas[3].top) / 2f))
        scene.view.zoom(FILL_ZOOM)
    })

    @Test
    fun `15 rulers at the page's corner`() = shoot("15-rulers-corner", arrange = { deck(cards = 6) }, act = { scene ->
        scene.view.centreOn(Offset.Zero)
        scene.view.zoom(ZOOM)
    })

    @Test
    fun `16 saved bubble`() = shoot("16-saved-bubble", arrange = { deck(cards = 6) }, settleAfter = false, act = { scene ->
        scene.actions.bubbles.show("Saved", Icons.Rounded.Check)
        mainClock.advanceTimeBy(BUBBLE_MS)
        waitForIdle()
    })

    @Test
    fun `18 measuring the gap between two cards`() = shoot("18-measure", arrange = { deck(cards = 6) }, act = { scene ->
        val layout = scene.state.layout!!
        val (first, second) = layout.placements
        scene.view.centreOn(Offset(second.xPx.toFloat(), second.yPx + 300f))
        scene.view.zoom(ZOOM)
        scene.view.measure.toggle()
        scene.view.measure.begin(Offset(first.xPx + layout.slot.widthPx.toFloat(), second.yPx + 300f))
        scene.view.measure.extend(Offset(second.xPx.toFloat(), second.yPx + 300f))
    })

    @Test
    fun `19 the page under the rulers' corner`() = shoot("19-ruler-corner-over-page", arrange = { deck(cards = 6) }, act = { scene ->
        scene.view.zoom(ZOOM)
        scene.view.pan(Offset(5f, 5f) - scene.view.origin)
    })

    @Test
    fun `23 several cards selected`() = shoot("23-several-selected", arrange = {
        deck(cards = 6)
        state.cards.take(3).forEach { state.toggleSelected(it.id) }
    })

    @Test
    fun `24 exporting`() = shoot("24-exporting", scene = Scene(scope = CoroutineScope(HeldDispatcher())), arrange = {
        deck(cards = 6)
        actions.exportAll()
    })

    @Test
    fun `25 a card's menu with several cards selected`() = shoot("25-card-menu-several", arrange = {
        deck(cards = 6)
        state.cards.take(3).forEach { state.toggleSelected(it.id) }
    }, act = { onAllNodesWithContentDescription("More")[0].performClick() })

    /** A card with art, two frames merged on one tag (the top one at 60%), and a white mask fading out. */
    private fun Scene.layered() {
        deck(cards = 6)
        val card = state.cards[0]
        state.addLayer(card.id, Art.white, LayerTag.WHITE)
        state.addLayer(card.id, Art.foil, LayerTag("Gold foil"))
        val layers = state.cards[0].layers
        val top = layers.indexOfLast { it.tag.name == "Gold foil" }
        state.setLayerSettings(card.id, top, layers[top].settings.copy(opacity = 0.6))
        state.toggleSelected(card.id)
    }

    /** several layers share a tag, each with opacity and dithering; the side panel sets them. */
    @Test
    fun `26 layer settings`() = shoot("26-layer-settings", arrange = { layered() })

    /** dithering turns the white mask's fade into dots, 0.1 mm by default. */
    @Test
    fun `27 a dithered white layer, zoomed in`() = shoot("27-dithered-white", arrange = { layered() }, act = { scene ->
        onNodeWithTag("layer-chip-White").performClick()
        onNodeWithContentDescription("White paper").performClick()
        onNodeWithContentDescription("Grey paper").performClick()
        val placement = scene.state.layout!!.placements[0]
        scene.view.centreOn(Offset(placement.xPx + 1400f, placement.yPx + 3400f))
        scene.view.zoom(DITHER_ZOOM)
    })

    /** exporters within 1 of the top priority split the export button. */
    @Test
    fun `28 a split export button`() = shoot("28-export-split", arrange = {
        deck(cards = 6)
        val cardList = examplePlugin().let { plugins.exporters.single().exporter }
        priorities.set(cardList, 0.0)
    })

    @Test
    fun `29 the export menu`() = shoot("29-export-menu", arrange = {
        deck(cards = 6)
        examplePlugin()
    }, act = { onNodeWithContentDescription("More ways to export").performClick() })

    /** layers are ordered by dragging the chips above the preview. */
    @Test
    fun `31 dragging a layer chip`() = shoot("31-chip-drag", arrange = { layered() }, settleAfter = false, act = {
        onNodeWithTag("layer-chip-Color").performMouseInput {
            moveTo(center)
            press()
            repeat(CHIP_DRAG_STEPS) { moveBy(Offset(-CHIP_DRAG_STEP, 0f)) }
        }
        waitForIdle()
    })

    /** A deck with white and depth layers, and the eufyMake export on the button. */
    private fun Scene.forEufyMake() {
        layered()
        val card = state.cards[1]
        state.addLayer(card.id, Art.white, LayerTag.DEPTH)
        val depth = state.cards[1].layers.indexOfFirst { it.tag == LayerTag.DEPTH }
        state.setLayerSettings(card.id, depth, LayerSettings(depthMm = 0.5))
        examplePlugin()
        eufyMakeExportPlugin()
    }

    /** the eufyMake export takes the export button (high priority). */
    @Test
    fun `32 the eufyMake export on the button`() = shoot("32-eufymake-button", arrange = { forEufyMake() })

    /** the eufyMake export asks for its settings first, with sane defaults. */
    @Test
    fun `33 the eufyMake export's settings`() = shoot("33-eufymake-dialog", arrange = { forEufyMake() }, act = {
        onNodeWithText("Export to eufyMake").performClick()
        waitUntil(timeoutMillis = PREVIEW_TIMEOUT_MS) { onAllNodesWithTag("eufymake-dialog").fetchSemanticsNodes().isNotEmpty() }
    })

    /** The layered deck with settings for every card: White's dots at 0.15 mm, gold foil at 80% (card 1's top one has 60%). */
    private fun Scene.withTagSettings() {
        layered()
        state.setTagSettings(LayerTag.WHITE, LayerSettings(ditherDotMm = 0.15))
        state.setTagSettings(state.tags.single { it.name == "Gold foil" }, LayerSettings(opacity = 0.8))
    }

    /** "We need to be able to set layer settings for the whole project", per tag under Layers. */
    @Test
    fun `34 a tag's settings for every card`() = shoot("34-tag-settings", heightDp = TALL_DP, arrange = { withTagSettings() }, act = {
        // Scrolled to the end with the wheel, as clicks under the panel's bottom fade scroll it instead.
        fun toTheEnd() = onRoot().performMouseInput {
            moveTo(Offset(PANEL_X, centerY))
            repeat(PANEL_SCROLLS) { scroll(PANEL_SCROLL) }
        }
        toTheEnd()
        // The lower tag first, as opening a tag moves the ones under it.
        onNodeWithTag("tag-row-Gold foil").performClick()
        waitForIdle()
        onNodeWithTag("tag-row-White").performClick()
        waitForIdle()
        toTheEnd()
    })

    /** "per-card layer settings should override per-project layer settings". */
    @Test
    fun `35 a card's own settings over its tags'`() = shoot("35-card-own-settings", arrange = { withTagSettings() }, act = {
        // The row after the hint, so the hint sits clear of the panel's bottom fade.
        onNodeWithText("Size").performScrollTo()
    })

    /** with only the White layer shown, the paper dims right down so the white ink can be seen. */
    @Test
    fun `37 only the white layer, on dimmed paper`() = shoot("37-white-only", arrange = { layered() }, act = { scene ->
        scene.state.usedTags.filter { !it.isMask }.forEach { onNodeWithTag("layer-chip-${it.name}").performClick() }
        onNodeWithTag("layer-chip-White").performClick()
    })

    /** The page under the top ruler's start but below the left one's: the corner blends from one to the other. */
    @Test
    fun `38 the rulers' corner half on the page`() = shoot("38-ruler-corner-mixed", arrange = { deck(cards = 6) }, act = { scene ->
        scene.view.zoom(ZOOM)
        scene.view.pan(Offset(-40f, 60f) - scene.view.origin)
    })

    /** "When fill gaps is on, a value of 0 should still fill corners". Cards touching, no margin. */
    @Test
    fun `39 fill gaps at 0 between touching cards`() = shoot("39-fill-zero-touching", arrange = {
        deck(cards = 6)
        val card = state.layout!!.slot
        state.spacing = Spacing(card.widthMm, card.heightMm, SpacingMode.PERIOD)
        state.fill = Fill(0.0)
    }, act = { scene ->
        val areas = scene.state.layout!!.areas(scene.state.cards.map { it.sheetCard }, page = 0).sortedBy { it.cardIndex }
        scene.view.centreOn(Offset(areas[0].right.toFloat(), areas[0].bottom.toFloat()))
        scene.view.zoom(FILL_ZOOM)
    })

    private companion object {
        const val DENSITY = 1.25f
        const val SETTLE_ROUNDS = 3
        const val PREVIEW_TIMEOUT_MS = 60_000L
        const val ANIMATION_MS = 600L
        const val ZOOM = 5f
        const val FILL_ZOOM = 12f
        const val DITHER_ZOOM = 6f
        const val CHIP_DRAG_STEPS = 7
        const val CHIP_DRAG_STEP = 15f
        const val TALL_DP = 1100
        const val PANEL_SCROLLS = 10
        const val PANEL_SCROLL = 20f
        const val PANEL_X = 290f
        const val SHORTCUTS_DP = 1500
        const val BUBBLE_MS = 500L
    }
}
