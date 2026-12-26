package com.isycat.cardstudio.kit.io

import toolkit.files.FilePath

/** The person's folder of the card plugins' settings and card frames, `~/.cardstudio`; null in the browser. */
expect val settingsFolder: FilePath?

/** The environment variable called [name], or null when it's not set, blank or in the browser. */
expect fun environmentVariable(name: String): String?

/** The file at [path] inside [folder]; null when there's none, when [path] leads out of the folder, and in the browser. */
expect fun fileInside(folder: FilePath, path: String): ByteArray?

/** Writes [bytes] as the file at [file], making its folders; nothing in the browser. */
expect fun writeFile(file: FilePath, bytes: ByteArray)
