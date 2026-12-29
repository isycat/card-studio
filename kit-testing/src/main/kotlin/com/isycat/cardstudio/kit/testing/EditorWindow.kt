package com.isycat.cardstudio.kit.testing

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SkikoComposeUiTest
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.rightClick
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import androidx.compose.ui.unit.Density
import com.isycat.cardstudio.kit.card.CardHitMap
import com.isycat.cardstudio.kit.editor.CardSession
import com.isycat.cardstudio.kit.ui.CardView
import com.isycat.cardstudio.kit.ui.PREVIEW_TAG
import com.isycat.cardstudio.kit.ui.rect
import com.isycat.compose.ditto.Ditto
import org.jetbrains.skia.Image
import toolkit.ui.EditorTheme
import java.io.File

/** A card's editor in a window made for a test, looking as it does in a program's tab. */
@OptIn(ExperimentalTestApi::class)
class EditorWindow<C : Any, S : Any> internal constructor(
    private val test: SkikoComposeUiTest,
    private val session: CardSession<C>,
    private val card: CardView<C, S>,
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

    /** Presses the right button on the middle of [field] as it's printed on the card. */
    fun rightClickOnCard(field: String) {
        val at = placeOf(field)
        onNodeWithTag(PREVIEW_TAG).performMouseInput { rightClick(at) }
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
    setContent {
        EditorTheme {
            Box(Modifier.fillMaxSize().background(Ditto.colors.surfaceLowest)) { session.Screen(Modifier.fillMaxSize()) }
        }
    }
    EditorWindow(this, session, card).apply { drawn() }.test()
}
