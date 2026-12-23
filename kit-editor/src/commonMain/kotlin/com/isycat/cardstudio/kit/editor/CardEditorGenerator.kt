package com.isycat.cardstudio.kit.editor

import com.isycat.cardstudio.generator.Generator
import com.isycat.cardstudio.generator.GeneratorDocument

/**
 * A [Generator] that's a card editor: its documents are the cards the editor has open, which it shows, saves and closes
 * through the editor's [cardActions], as it says which have unsaved work. A card plugin's generator only says where
 * those are.
 */
interface CardEditorGenerator : Generator {
    /** The editor's actions, once the tab has been shown and its editor made; null before. */
    val cardActions: CardActions<*>?

    override val hasUnsavedChanges: Boolean get() = cardActions?.anyUnsaved == true

    override val documentName: String? get() = cardActions?.frontName

    override suspend fun saveChanges(): Boolean = cardActions?.saveAllForClose() ?: true

    override val documents: List<GeneratorDocument> get() = cardActions?.documents.orEmpty()

    override val frontDocument: String? get() = cardActions?.frontDocument

    override fun showDocument(id: String) {
        cardActions?.showDocument(id)
    }

    /**
     * A blank card beside the others, as the editor starts with ([CardActions.newBlankCard]); before the editor is made,
     * the blank card it starts with is that new document.
     */
    override fun newDocument() {
        cardActions?.newBlankCard()
    }

    override fun closeDocument(id: String) {
        cardActions?.closeDocument(id)
    }

    override suspend fun saveDocument(id: String): Boolean = cardActions?.saveDocument(id) ?: true
}
