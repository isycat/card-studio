package com.isycat.cardstudio.kit.card

import com.isycat.cardstudio.kit.io.LocalFile

/** How a game keeps its cards ([C]) in files: its codec. */
interface CardFiles<C> {
    /** The card in [file]. Fails with the reason when it can't be read. */
    fun read(file: LocalFile): C

    /** Writes [card] to [file]. */
    fun write(card: C, file: LocalFile)

    /** [card] with every picture path that's relative to [cardDir] (written by hand, or by an older version) made whole. */
    fun withWholePaths(card: C, cardDir: LocalFile): C

    /** [card] as its file's text: only what differs from a new card. */
    fun encode(card: C): String

    /** The card in [text], as its file has it, from any version. Fails with the reason when it can't be read. */
    fun decode(text: String): C
}
