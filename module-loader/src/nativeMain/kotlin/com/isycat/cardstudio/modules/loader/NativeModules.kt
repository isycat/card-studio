@file:OptIn(ExperimentalForeignApi::class)

package com.isycat.cardstudio.modules.loader

import com.isycat.cardstudio.modules.Link
import com.isycat.cardstudio.modules.MODULE_ENTRY
import com.isycat.cardstudio.modules.ModuleEntry
import com.isycat.cardstudio.modules.Receive
import com.isycat.cardstudio.modules.sendTo
import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.COpaquePointer
import kotlinx.cinterop.CPointer
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.StableRef
import kotlinx.cinterop.asStableRef
import kotlinx.cinterop.invoke
import kotlinx.cinterop.readBytes
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.staticCFunction
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import toolkit.files.FileKind
import toolkit.files.FilePath
import toolkit.files.NativeFileStore
import toolkit.files.programDirectory
import toolkit.libraries.NativeLibraries
import toolkit.libraries.NativeLibrary
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.time.Duration.Companion.seconds

/**
 * The modules in [directory], each a directory of its own that holds the module's library, `module`, as the system names
 * libraries (`module.dll`, `libmodule.so`), and what goes with it. The program's main asks for them, before it opens its
 * window. One that does not load is left out, and [failed] hears which and why.
 *
 * [fonts] is the directory that holds the interface's fonts, `fonts` and `ditto-fonts`: the program's own, or another
 * where the program carries them inside its file.
 */
fun loadModules(directory: FilePath, fonts: FilePath? = programDirectory(), failed: (FilePath, Exception) -> Unit): List<LoadedModule> =
    runBlocking {
        val files = NativeFileStore(EmptyCoroutineContext)
        if (files.kind(directory) != FileKind.DIRECTORY) return@runBlocking emptyList()
        files.entries(directory).filter { it.kind == FileKind.DIRECTORY }.sortedBy { it.path.name }.mapNotNull { entry ->
            val library = entry.path.resolve(NativeLibraries.fileName("module"))
            if (files.kind(library) != FileKind.FILE) return@mapNotNull null
            try {
                withTimeout(ANSWERS_WITHIN) { loadModule(library, fonts) }
            } catch (slow: TimeoutCancellationException) {
                failed(library, IllegalStateException("it did not answer", slow))
                null
            } catch (@Suppress("TooGenericExceptionCaught") problem: Exception) {
                failed(library, problem)
                null
            }
        }
    }

/** The module whose library is [library]. It stays loaded until the program ends. [fonts] as in [loadModules]. */
suspend fun loadModule(library: FilePath, fonts: FilePath? = programDirectory()): LoadedModule {
    val entry =
        NativeLibrary.load(library).function(MODULE_ENTRY)
            ?: throw IllegalArgumentException("${library.name} is no module: it has no $MODULE_ENTRY")
    var send: ((ByteArray) -> Unit)? = null
    val link = Link(CoroutineScope(interfaceThread + SupervisorJob())) { checkNotNull(send).invoke(it) }
    val receive: Receive = staticCFunction { target: COpaquePointer?, data: CPointer<ByteVar>?, size: Int ->
        target!!.asStableRef<Link>().get().received(data!!.readBytes(size))
    }
    val answers = entry.reinterpret<ModuleEntry>().invoke(StableRef.create(link).asCPointer(), receive.reinterpret())
        ?: throw IllegalArgumentException("${library.name} did not start")
    send = sendTo(answers.reinterpret(), null)
    return LoadedModule.of(link, fonts)
}

private val ANSWERS_WITHIN = 20.seconds

/** The program's interface thread, on which it answers what the modules ask. */
internal expect val interfaceThread: CoroutineDispatcher
