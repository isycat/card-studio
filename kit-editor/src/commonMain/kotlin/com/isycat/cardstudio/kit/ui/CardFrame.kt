package com.isycat.cardstudio.kit.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import com.isycat.cardstudio.kit.editor.CardActions
import com.isycat.cardstudio.kit.pictures.SiteLoading
import com.isycat.cardstudio.kit.pictures.sitePacksKnown
import com.isycat.compose.ditto.NoticeAction
import com.isycat.compose.ditto.NoticeBar
import com.isycat.compose.ditto.Tone

/** What frame a card is drawn with. */
sealed interface CardFrame {
    /** Its own, or none because the card leaves it out; or one still on its way. */
    data object Own : CardFrame

    /** Its frame exists, and [files] of it could not be found. */
    data class Missing(val files: List<String>) : CardFrame

    /** There is no picture of its frame, so it is drawn with the nearest one, [shown]. */
    data class Borrowed(val shown: String) : CardFrame
}

/** Says why the card is drawn with another [frame] than its own, or with none, and what can be done about it. */
@Composable
fun FramesNotice(actions: CardActions<*>, frame: CardFrame, modifier: Modifier = Modifier) {
    val loading by SiteLoading.state.collectAsState()
    val choose = if (actions.canChooseFrames) listOf(NoticeAction("Frames directory…", onClick = actions::chooseFrames)) else emptyList()
    when {
        !loading.reached -> NoticeBar(
            "The card frames can't be loaded: their storage can't be reached. Is this computer online?",
            modifier,
            tone = Tone.Warning,
            actions = listOf(NoticeAction("Try again", onClick = SiteLoading::retry)),
        )
        frame is CardFrame.Borrowed -> NoticeBar(
            "There is no picture of this frame, so the nearest one is shown: ${frame.shown}.",
            modifier,
            tone = Tone.Quiet,
        )
        frame is CardFrame.Missing && !sitePacksKnown -> NoticeBar(
            "This computer has no address to load card frames from, so the card is drawn without one.",
            modifier,
            tone = Tone.Warning,
            actions = choose,
        )
        frame is CardFrame.Missing -> NoticeBar(
            "The files of this frame could not be found (${frame.files.first()}), so the card is drawn without them.",
            modifier,
            tone = Tone.Warning,
        )
    }
}

/** What is said while card frames are on their way; null while none are. */
@Composable
internal fun framesLoading(): String? {
    val loading by SiteLoading.state.collectAsState()
    return "Loading card frames, ${loading.files} to go".takeIf { loading.files > 0 && loading.reached }
}
