package com.isycat.cardstudio.kit.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.isycat.cardstudio.kit.editor.CardActions
import com.isycat.compose.ditto.NoticeAction
import com.isycat.compose.ditto.NoticeBar
import com.isycat.compose.ditto.Tone

/** Says that the card is drawn without its frame, and asks for the frames' folder where one can be chosen. */
@Composable
fun FramesNotice(actions: CardActions<*>, modifier: Modifier = Modifier) = NoticeBar(
    "No card frames found, so the card is drawn without one.",
    modifier,
    tone = Tone.Warning,
    actions = if (actions.canChooseFrames) listOf(NoticeAction("Frames directory…", onClick = actions::chooseFrames)) else emptyList(),
)
