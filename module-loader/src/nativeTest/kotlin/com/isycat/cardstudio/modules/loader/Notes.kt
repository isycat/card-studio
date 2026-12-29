package com.isycat.cardstudio.modules.loader

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import com.isycat.cardstudio.cards.Card
import com.isycat.cardstudio.cards.CardFileType
import com.isycat.cardstudio.cards.CardLayer
import com.isycat.cardstudio.cards.FileQuestions
import com.isycat.cardstudio.cards.LocalPictureStage
import com.isycat.cardstudio.cards.PictureTile
import com.isycat.cardstudio.cards.PlacedPicture
import com.isycat.compose.ditto.NoticeAction
import com.isycat.compose.ditto.Text
import com.isycat.editormodule.extension.DocumentContext
import com.isycat.editormodule.extension.DocumentSnapshot
import com.isycat.editormodule.extension.EditorDocument
import com.isycat.editormodule.extension.EditorExtension
import com.isycat.editormodule.extension.EditorExtensionHost
import com.isycat.editormodule.extension.EditorModuleApi
import com.isycat.editormodule.extension.TextSnapshot
import kotlinx.coroutines.launch
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.Image
import toolkit.files.FilePath
import toolkit.files.FileStore
import toolkit.ui.MenuItem
import toolkit.ui.Notice
import toolkit.ui.TextInput
import toolkit.ui.model.DocumentHistory
import toolkit.ui.model.HistoryStep

/** A module for the tests: a note is a text, and as a card one row with a pixel for each letter. */
internal class NotesModule : EditorExtension {
    override val id = "notes"
    override val name = "Notes"
    override val apiVersion = EditorModuleApi.VERSION

    override fun install(host: EditorExtensionHost) = host.files(NoteType)
}

internal object NoteType : CardFileType {
    override val id = "note"
    override val name = "Note"
    override val extensions = listOf("note")
    override val icon = ImageVector.Builder("note", 24.dp, 24.dp, 24f, 24f).apply {
        path(fill = SolidColor(Color.Red)) {
            moveTo(1f, 2f)
            lineToRelative(3f, 4f)
            close()
        }
    }.build()

    override fun new(context: DocumentContext): EditorDocument = NoteDocument(context, null, "")

    override suspend fun open(context: DocumentContext, file: FilePath): EditorDocument? {
        val text = context.files.read(file).decodeToString()
        require(text != "broken") { "${file.name} is broken" }
        return if (text == "other") null else NoteDocument(context, file, text)
    }

    override suspend fun cards(files: FileStore, file: FilePath): List<Card> {
        val text = files.read(file)
        return listOf(Card("front", listOf(TextLayer(text))))
    }

    private class TextLayer(private val text: ByteArray) : CardLayer {
        override val tag = CardLayer.COLOR
        override val widthPx = text.size
        override val heightPx = 1
        override suspend fun pixels() = ByteArray(text.size * 4) { text[it / 4] }
    }
}

/** Each step of its history is a text that it was. */
internal class NoteDocument(private val context: DocumentContext, file: FilePath?, text: String) : EditorDocument {
    private var texts by mutableStateOf(listOf(text))
    private var at by mutableStateOf(0)
    private var saved by mutableStateOf(0)
    override var file by mutableStateOf(file)
        private set

    override val untitled get() = file == null
    override val title get() = file?.name ?: "New note"
    override val dirty get() = at != saved
    override val dropPatterns = listOf("*.txt")

    private inner class Step(val depth: Int) : HistoryStep {
        override val name get() = "Write ${texts[depth]}"
    }

    override val undo = object : DocumentHistory {
        override val canUndo get() = at > 0
        override val canRedo get() = at < texts.lastIndex
        override val savedAt get() = saved
        override val history get() = (1..at).map(::Step)
        override val future get() = (at + 1..texts.lastIndex).map(::Step)
        override val nextUndo get() = history.lastOrNull()
        override val nextRedo get() = future.firstOrNull()
        override val undoLabel get() = "Undo"
        override val redoLabel get() = "Redo"
        override fun undo() = nextUndo.also { if (canUndo) at-- }
        override fun redo() = nextRedo.also { if (canRedo) at++ }
        override fun jumpTo(depth: Int) {
            at = depth
        }
    }

    private fun write(text: String) {
        texts = texts.take(at + 1) + text
        at++
    }

    override fun snapshot(): DocumentSnapshot {
        val then = at
        return TextSnapshot(texts[at]) {
            file = it
            saved = then
        }
    }

    override fun commands() = listOf(
        MenuItem(
            "Write",
            children = listOf(
                MenuItem("A") {
                    write("A")
                },
                MenuItem("B", enabled = !texts[at].startsWith("B")) { write("B") },
            ),
        ),
        MenuItem("Tell") { context.tell(Notice("Written", actions = listOf(NoticeAction("Again") { write("again") })), this) },
        MenuItem("Export") {
            context.scope.launch {
                val questions = context.service(FileQuestions::class) ?: return@launch
                try {
                    questions.save("Export", "Text", FilePath.of("/note.txt")) { context.files.write(it, "exported".encodeToByteArray()) }
                } catch (problem: IllegalArgumentException) {
                    context.log.error("not exported: ${problem.message}")
                }
            }
        },
    )

    override fun dropped(files: List<FilePath>): Boolean {
        write(files.joinToString { it.name })
        return true
    }

    @Composable
    override fun Content(modifier: Modifier) = NoteContent(modifier) { pressed += it }

    companion object {
        /** Where the last views were pressed. */
        val pressed = ArrayList<Offset>()

        /** Where the picture under a note is, and how large its pixels. */
        var picture by mutableStateOf<Pair<Offset, Float>?>(null)

        /** How often a note was drawn. */
        var drawn = 0
    }
}

/** Two halves in two colours, which overlap the words. */
private val halves = listOf(Color.Blue, Color.Green).mapIndexed { half, color ->
    val bitmap = Bitmap()
    bitmap.allocN32Pixels(HALF, HALF)
    bitmap.erase(color.toArgb())
    bitmap.setImmutable()
    PictureTile(Image.makeFromBitmap(bitmap), half * HALF, 0)
}
private const val HALF = 30

private fun placedPicture() = NoteDocument.picture?.let { (at, scale) -> listOf(PlacedPicture(halves, at.x, at.y, scale)) }.orEmpty()

/** Stripes a pixel wide and words: what shows any scaling of the picture. */
@Composable
internal fun NoteContent(modifier: Modifier, pressed: (Offset) -> Unit = {}) {
    val stage = LocalPictureStage.current
    if (stage != null) LaunchedEffect(stage) { snapshotFlow { placedPicture() }.collect(stage::show) }
    var written by remember { mutableStateOf("") }
    Column(
        modifier.pointerInput(Unit) { detectTapGestures { pressed(it) } }.drawBehind {
            if (stage != null) NoteDocument.drawn++ else placedPicture().forEach { it.drawOn(this) }
        },
    ) {
        Canvas(Modifier.size(40.dp, 10.dp)) {
            for (x in 0..<size.width.toInt() step 2) drawRect(Color.Red, Offset(x.toFloat(), 0f), Size(1f, size.height))
        }
        Text("Note")
        TextInput(written, { written = it }, Modifier.size(60.dp, 24.dp))
    }
}
