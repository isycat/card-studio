@file:OptIn(ExperimentalForeignApi::class)

package com.isycat.cardstudio.modules.entry

import com.isycat.cardstudio.modules.Link
import com.isycat.cardstudio.modules.Receive
import com.isycat.cardstudio.modules.sendTo
import com.isycat.editormodule.extension.EditorExtension
import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.COpaquePointer
import kotlinx.cinterop.CPointer
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.readBytes
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.staticCFunction
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import toolkit.files.Preferences
import kotlin.concurrent.Volatile

/**
 * Starts the module that [extension] makes. A module's library calls it from the one function it exports:
 *
 *     @CName("ditto_module")
 *     fun module(target: COpaquePointer?, receive: COpaquePointer?) = openModule(target, receive) { PokemonModule() }
 *
 * [extra] offers the program more services than the module's documents. Everything else in the library is `internal`.
 */
fun openModule(
    target: COpaquePointer?,
    receive: COpaquePointer?,
    extra: (Link) -> Unit = {},
    extension: () -> EditorExtension,
): COpaquePointer? {
    if (receive == null || program != null) return null
    val scope = CoroutineScope(interfaceThread() + SupervisorJob())
    val link = Link(scope, sendTo(receive.reinterpret(), target))
    program = link
    readFonts()
    serve(link, scope, extension(), extra)
    val take: Receive =
        staticCFunction { _: COpaquePointer?, data: CPointer<ByteVar>?, size: Int -> program!!.received(data!!.readBytes(size)) }
    return take.reinterpret()
}

/** The program that loaded this library: there is one. */
@Volatile
private var program: Link? = null

internal actual fun preferencesAt(place: String): Preferences = Preferences(toolkit.files.FilePath.of(place))
