package com.isycat.cardstudio.kit.card

import toolkit.files.FilePath

/** How a game keeps its cards ([C]) in files: its codec. */
interface CardFiles<C> {
    /** [card] with every picture path that's relative to [folder] (written by hand, or by an older version) made whole. */
    fun withWholePaths(card: C, folder: FilePath): C

    /** [card] as its file's text: only what differs from a new card. */
    fun encode(card: C): String

    /** The card in [text], as its file has it, from any version. Fails with the reason when it can't be read. */
    fun decode(text: String): C
}
