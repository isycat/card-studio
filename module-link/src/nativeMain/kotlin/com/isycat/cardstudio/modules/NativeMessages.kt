@file:OptIn(ExperimentalForeignApi::class)

package com.isycat.cardstudio.modules

import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.CFunction
import kotlinx.cinterop.COpaquePointer
import kotlinx.cinterop.CPointer
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.invoke
import kotlinx.cinterop.usePinned

/** The one function a module's library exports ([ModuleEntry]). */
const val MODULE_ENTRY = "ditto_module"

/** `void receive(void *target, const char *data, int size)`: takes a message, which is read before it returns. */
typealias Receive = CPointer<CFunction<(COpaquePointer?, CPointer<ByteVar>?, Int) -> Unit>>

/**
 * `void *ditto_module(void *target, void *receive)`: starts the module, whose messages the program takes with [Receive]
 * `receive(target, …)`; the [Receive] the module takes the program's with, its target null.
 */
typealias ModuleEntry = CFunction<(COpaquePointer?, COpaquePointer?) -> COpaquePointer?>

/** Gives messages to [receive]. */
fun sendTo(receive: Receive, target: COpaquePointer?): (ByteArray) -> Unit = { message ->
    message.usePinned { receive(target, it.addressOf(0), message.size) }
}
