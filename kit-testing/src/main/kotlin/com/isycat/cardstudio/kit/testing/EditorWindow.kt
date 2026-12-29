package com.isycat.cardstudio.kit.testing

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SkikoComposeUiTest
import androidx.compose.ui.test.click
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.rightClick
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import androidx.compose.ui.unit.Density
import com.isycat.cardstudio.kit.card.CardHitMap
import com.isycat.cardstudio.kit.editor.CardSession
import com.isycat.cardstudio.kit.ui.CardView
import com.isycat.cardstudio.kit.ui.OnCardEdit
import com.isycat.cardstudio.kit.ui.PREVIEW_TAG
import com.isycat.cardstudio.kit.ui.rect
import com.isycat.compose.ditto.Ditto
import com.isycat.compose.ditto.Edge
import org.jetbrains.skia.Image
import toolkit.ui.EditorTheme
import java.io.File

/** A card's editor in a window made for a test, looking as it does in a program's tab. */
@OptIn(ExperimentalTestApi::class)
@Suppress("TooManyFunctions") // One for each thing a test checks.
class EditorWindow<C : Any, S : Any> internal constructor(
    private val test: SkikoComposeUiTest,
    private val session: CardSession<C>,
    private val card: CardView<C, S>,
    private val inputMode: () -> InputMode,
) : ComposeUiTest by test {
    /** Waits until the card is drawn as it stands, and gives its scene. */
    fun drawn(): S {
        waitForIdle()
        waitUntil(timeoutMillis = DRAWN_MS) { !card.scenes.busy && card.scenes.scene != null && !session.view.card.isEmpty() }
        waitForIdle()
        return checkNotNull(card.scenes.scene)
    }

    /** Moves the pointer to the middle of [field] as it's printed on the card. */
    fun pointAt(field: String) {
        val at = placeOf(field)
        onNodeWithTag(PREVIEW_TAG).performMouseInput {
            moveTo(at - Offset(1f, 0f))
            moveTo(at)
        }
        waitForIdle()
    }

    /** Clicks the middle of [field] as it's printed on the card. */
    fun clickOnCard(field: String) {
        pointAt(field)
        onNodeWithTag(PREVIEW_TAG).performMouseInput {
            press()
            release()
        }
        waitForIdle()
    }

    /** Double clicks [field] where it's printed, and checks that what is typed then goes in its editor. */
    fun checkDoubleClick(field: String) {
        val at = placeOf(field)
        onNodeWithTag(PREVIEW_TAG).performMouseInput { doubleClick(at) }
        waitForIdle()
        check(session.editor.onCard.field == field) { "a double click on $field leaves ${session.editor.onCard.field} open" }
        val typed = focused().config.getOrNull(SemanticsProperties.EditableText)
        check(typed != null) { "a double click on $field leaves its editor without the keyboard" }
    }

    /** Presses the right button on the middle of [field] as it's printed on the card. */
    fun rightClickOnCard(field: String) {
        val at = placeOf(field)
        onNodeWithTag(PREVIEW_TAG).performMouseInput { rightClick(at) }
        waitForIdle()
    }

    /**
     * Opens each of [fields] where it's printed with a click, and closes it with the key that its hint names, Enter or
     * Escape. One without a hint, as a menu, is just closed.
     */
    fun opensEach(vararg fields: String) = fields.forEach { field ->
        val editing = session.editor.onCard
        clickOnCard(field)
        check(editing.field == field) { "a click on $field opened ${editing.field}" }
        val key = when {
            says(OnCardEdit.ENTER_FINISHES) -> Key.Enter
            says(OnCardEdit.ESCAPE_FINISHES) -> Key.Escape
            else -> null
        }
        if (key == null) editing.close() else press(key)
        waitForIdle()
        check(editing.field == null) { "$key doesn't finish $field, as its hint says" }
    }

    /** Opens the symbols that the first text field with a button for them, called [button], offers: beside its panel, whole in the window. */
    fun checkSymbolPicker(button: String) {
        onAllNodes(hasContentDescription(button)).onFirst().performClick()
        waitForIdle()
        val opener = onAllNodes(hasContentDescription(button)).onFirst().fetchSemanticsNode().boundsInRoot
        val search = focused().boundsInRoot
        val panel = onNodeWithTag(PREVIEW_TAG).fetchSemanticsNode().size.width - COLUMN_EDGE - session.panels.width(Edge.Right).value
        check(opener.left > panel) { "$button is at $opener, not in the panels at the right" }
        check(search.left > 0f && search.right <= panel) { "the symbols are at $search, not left of the panel at $panel" }
    }

    /** With both columns of panels as narrow as they go, the text fields too narrow to show a short value, by their text. */
    fun crampedFields(): List<String> {
        val places = session.panels
        dragEdge(Offset(COLUMN_EDGE + places.width(Edge.Left).value, EDGE_TOP), -FAR)
        val wide = onNodeWithTag(PREVIEW_TAG).fetchSemanticsNode().size.width
        dragEdge(Offset(wide - COLUMN_EDGE - places.width(Edge.Right).value, EDGE_TOP), FAR)
        check(places.width(Edge.Left) == places.width(Edge.Right)) { "the columns aren't both at their narrowest" }
        return onAllNodes(hasSetTextAction()).fetchSemanticsNodes().mapNotNull { node ->
            val text = node.config.getOrNull(SemanticsProperties.EditableText)?.text.orEmpty()
            if (node.size.width >= minOf(LEAST_FIELD, text.length * LETTER)) return@mapNotNull null
            val name = node.config.getOrNull(SemanticsProperties.ContentDescription)?.firstOrNull()
            "$name: $text, ${node.size.width} wide"
        }
    }

    /** After a click on the card, checks that Tab hides the panels and shows them, and that F6 goes through the card and the panels at each side. */
    fun checkPanelKeys() {
        drawn()
        // On the card, where no field is printed.
        val at = session.view.run { origin + Offset(card.width / 2, card.height * NO_FIELD) * scale }
        onNodeWithTag(PREVIEW_TAG).performMouseInput { click(at) }
        waitForIdle()
        for (hidden in listOf(true, false)) {
            press(Key.Tab)
            check(session.panels.hidden == hidden) { "Tab leaves the panels ${if (hidden) "shown" else "hidden"}" }
        }
        check(session.previewFocused) { "the card doesn't keep the keyboard" }
        val middle = onNodeWithTag(PREVIEW_TAG).fetchSemanticsNode().size.width / 2
        fun side() = if (session.previewFocused) "card" else focused().boundsInRoot.center.x.let { if (it < middle) "left" else "right" }
        // From the right the key goes on to the program, and comes back to the left.
        for (part in listOf("right", "left", "card")) {
            press(Key.F6)
            check(side() == part) { "F6 goes to ${side()}, not $part" }
            // Only then does what has the keyboard show its ring.
            check(inputMode() == InputMode.Keyboard) { "F6 shows no ring after a click" }
        }
    }

    /** Types in the field called [name] and presses Escape, which puts back what it said. */
    fun checkEscape(name: String) {
        fun field() = onAllNodes(hasSetTextAction() and hasContentDescription(name)).onFirst()

        fun said() = field().fetchSemanticsNode().config.getOrNull(SemanticsProperties.EditableText)?.text
        val before = said()
        field().performClick()
        field().performTextInput("xyz")
        waitForIdle()
        check(said() != before) { "$name takes no typing" }
        press(Key.Escape)
        check(said() == before) { "after Escape $name says ${said()}, not $before" }
    }

    /** Takes the panel of [key] off its column, and checks that its edge then sizes it alone. */
    fun checkFloatingEdge(key: String) {
        val places = session.panels

        fun panel() = checkNotNull(places.bounds(key)) { "$key isn't shown" }
        val heading = panel().topLeft + Offset(HEADING_GRIP, HEADING_GRIP)
        val middle = onNodeWithTag(PREVIEW_TAG).fetchSemanticsNode().size.width / 2
        drag(heading, Offset(middle - panel().center.x, FLOATS_DOWN))
        val columns = Edge.entries.associateWith(places::width)
        val before = panel()
        check(before.center.x.toInt() in middle - NEAR_MIDDLE..middle + NEAR_MIDDLE) { "$key doesn't float: $before" }
        drag(Offset(before.right + EDGE_OUTSIDE, before.center.y), Offset(EDGE_BY, 0f))
        check(panel().width > before.width) { "the edge of $key doesn't size it" }
        check(Edge.entries.associateWith(places::width) == columns) { "the edge of $key sizes a column too" }
    }

    private fun says(hint: String) = onAllNodes(hasText(hint)).fetchSemanticsNodes().isNotEmpty()

    private fun focused() = onAllNodes(isFocused()).fetchSemanticsNodes().last()

    private fun press(key: Key) {
        onAllNodes(isFocused()).onLast().performKeyInput { pressKey(key) }
        waitForIdle()
    }

    private fun dragEdge(from: Offset, by: Float) = drag(from, Offset(by, 0f))

    private fun drag(from: Offset, by: Offset) {
        onNodeWithTag(PREVIEW_TAG).performMouseInput {
            moveTo(from)
            press()
            repeat(DRAG_STEPS) { moveBy(by / DRAG_STEPS.toFloat()) }
            release()
        }
        waitForIdle()
    }

    /** Saves the window as it looks as `build/screenshots/[name].png`, for a person to look at. */
    fun screenshot(name: String) {
        drawn()
        // Panels, menus and pictures that open or load are given time to finish.
        mainClock.advanceTimeBy(ANIMATION_MS)
        waitForIdle()
        val picture = Image.makeFromBitmap(test.captureToImage().asSkiaBitmap())
        File("build/screenshots").apply { mkdirs() }.resolve("$name.png").writeBytes(checkNotNull(picture.encodeToData()).bytes)
    }

    private fun placeOf(field: String): Offset {
        val hits: CardHitMap = checkNotNull(card.preview(drawn()).hits) { "The card can't be edited where it's printed" }
        val box = checkNotNull(hits.of(field)) { "The card doesn't print $field" }
        return session.view.toScreen(box.rect()).center
    }

    private companion object {
        const val DRAWN_MS = 60_000L
        const val ANIMATION_MS = 600L

        /** From the window's edge to that of a column of panels, and from its top to a place on that edge. */
        const val COLUMN_EDGE = 13f
        const val EDGE_TOP = 100f
        const val FAR = 600f
        const val DRAG_STEPS = 4

        /** From a panel's corner to its heading, how far down it is taken, and how near the middle it is then. */
        const val HEADING_GRIP = 18f
        const val FLOATS_DOWN = 60f
        const val NEAR_MIDDLE = 40

        /** How far beside a floating panel its edge is taken hold of, and how far it is dragged. */
        const val EDGE_OUTSIDE = 3f
        const val EDGE_BY = 60f

        /** How far down a card there is art and no field. */
        const val NO_FIELD = 0.35f

        /** The least width that shows a card number, as 038/167, and what a letter of a shorter text takes. */
        const val LEAST_FIELD = 56
        const val LETTER = 8
    }
}

/** Runs [test] on [session]'s editor, shown in a window [width] by [height] dp; [card] is its card's view. */
@OptIn(ExperimentalTestApi::class)
fun <C : Any, S : Any> editorWindow(
    session: CardSession<C>,
    card: CardView<C, S>,
    width: Int = 1440,
    height: Int = 900,
    test: EditorWindow<C, S>.() -> Unit,
) = runSkikoComposeUiTest(Size(width.toFloat(), height.toFloat()), Density(1f)) {
    lateinit var mode: InputModeManager
    setContent {
        mode = LocalInputModeManager.current
        EditorTheme {
            Box(Modifier.fillMaxSize().background(Ditto.colors.surfaceLowest)) { session.Screen(Modifier.fillMaxSize()) }
        }
    }
    EditorWindow(this, session, card) { mode.inputMode }.apply { drawn() }.test()
}
