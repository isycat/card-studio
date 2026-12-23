package com.isycat.cardstudio.kit.io

/** The file at [path]; null where there are no files to name (the browser). */
expect fun localFile(path: String): LocalFile?

/** The file at [path] in [dir], made whole (`art/../x.png` is `x.png`); null where there are no files to name. */
expect fun localFile(dir: LocalFile, path: String): LocalFile?

/** [file]'s whole path, made whole: what a card stores to name it. */
expect fun wholePath(file: LocalFile): String

/** [file]'s canonical path (whole, links followed), or null when the system can't say. */
expect fun canonicalPath(file: LocalFile): String?

/** Whether this system takes [path] as a whole path rather than one relative to a folder. */
expect fun isAbsolutePath(path: String): Boolean
