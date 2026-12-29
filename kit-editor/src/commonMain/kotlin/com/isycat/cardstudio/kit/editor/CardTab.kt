package com.isycat.cardstudio.kit.editor

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.KeyEvent
import com.isycat.cardstudio.kit.platform.Received
import com.isycat.cardstudio.kit.ui.PanelOrder
import com.isycat.cardstudio.kit.ui.PanelRoom
import com.isycat.cardstudio.kit.ui.PartFields
import com.isycat.cardstudio.kit.ui.PreviewView
import com.isycat.cardstudio.kit.ui.TabKey
import com.isycat.cardstudio.kit.ui.WhenLoaded
import com.isycat.cardstudio.kit.ui.cardKeys
import com.isycat.cardstudio.kit.ui.programMenu
import com.isycat.editormodule.Command
import com.isycat.editormodule.extension.DocumentContext
import com.isycat.editormodule.extension.DocumentSnapshot
import com.isycat.editormodule.extension.EditorDocument
import toolkit.files.FilePath
import toolkit.ui.MenuItem
import toolkit.ui.model.DocumentHistory

/**
 * Everything one open card's editor keeps while its tab is open: the card and its history ([editor]), what's done to it
 * ([actions]), and the view of it.
 */
abstract class CardSession<C : Any>(val context: DocumentContext, val prefs: CardPrefs, order: PanelOrder) {
    abstract val editor: CardDocument<C>
    abstract val actions: CardActions<C>

    /** Where each part of the card is edited in the panels. */
    abstract val fields: PartFields

    /** The panels, folded as they were left. */
    val panels = order.places(prefs[CardPrefs.PANELS])

    internal val panelRoom = PanelRoom(panels)

    internal val tab = TabKey()

    val view = PreviewView()

    /** Whether the preview has the keyboard, so Delete removes the picked picture rather than text. */
    var previewFocused by mutableStateOf(false)

    /** The editor's screen, shown once what the game draws with is loaded. */
    @Composable
    abstract fun Screen(modifier: Modifier)
}

/** A card file open in a tab of the program's. The program asks where to save it, writes its [snapshot] and undoes its steps. */
internal class CardTab<C : Any>(private val type: CardEditorType<C>, private val session: CardSession<C>) : EditorDocument {
    private val card get() = session.editor

    init {
        session.actions.tab = this
    }

    override val file: FilePath get() = card.file
    override val untitled: Boolean get() = card.untitled
    override val title: String get() = card.title
    override val icon: ImageVector get() = type.icon
    override val dirty: Boolean get() = card.dirty
    override val undo: DocumentHistory get() = card.history
    override val editor: String get() = type.id

    override fun snapshot(): DocumentSnapshot = card.snapshot()

    override fun crashCopy(): DocumentSnapshot = card.crashCopy()

    override fun perform(command: Command): Boolean = when (command) {
        Command.PASTE -> session.actions.paste()
        Command.DELETE -> session.previewFocused && session.actions.deletePicked()
        else -> false
    }

    /** Pictures, which go on the card, but for while it asks for one. */
    override val dropPatterns: List<String> get() = if (session.actions.choosing) emptyList() else type.pictureKinds.map { "*.$it" }

    override fun dropped(files: List<FilePath>): Boolean {
        session.actions.drop(Received(files = files))
        return true
    }

    override fun keyLeft(event: KeyEvent): Boolean = session.cardKeys(event)

    override fun commands(): List<MenuItem> = session.programMenu()

    @Composable
    override fun Content(modifier: Modifier) {
        WhenLoaded("the card designs", type, type.loaded, type::load) {
            LaunchedEffect(session) { session.actions.checkPictures() }
            session.Screen(modifier)
        }
    }
}
