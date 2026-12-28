package com.isycat.cardstudio.modules

import com.isycat.editormodule.services.MessageReader
import com.isycat.editormodule.services.MessageWriter
import com.isycat.editormodule.services.ServiceCalls
import com.isycat.editormodule.services.ServiceCodec
import com.isycat.editormodule.services.ServiceFailure
import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * One end of the connection between a program and a module it loaded: calls the services the other end [provide]s, and
 * answers calls to its own. [send] gives a message to the other end and may be called on any thread. Calls that arrive
 * run in [scope], started in the order they were made.
 */
class Link(private val scope: CoroutineScope, private val send: (ByteArray) -> Unit) {
    private class Provided<S : Any>(val codec: ServiceCodec<S>, val service: S) {
        suspend fun call(method: Int, request: ByteArray): ByteArray =
            MessageWriter().also { codec.dispatch(service, method, MessageReader(request), it) }.toBytes()
    }

    private val lock = SynchronizedObject()
    private val provided = HashMap<String, Provided<*>>()
    private val waiting = HashMap<Long, CancellableContinuation<ByteArray>>()
    private val running = HashMap<Long, Job>()
    private var next = 0L

    /** Answers the other end's calls to [codec]'s service with [service]. */
    fun <S : Any> provide(codec: ServiceCodec<S>, service: S) = synchronized(lock) { provided[codec.id] = Provided(codec, service) }

    /** The ids of the services this end provides. */
    val services: List<String> get() = synchronized(lock) { provided.keys.toList() }

    /** The other end's service of [codec]: a call to it throws IllegalArgumentException where the service did, and [ServiceFailure] for any other failure. */
    fun <S : Any> service(codec: ServiceCodec<S>): S =
        codec.client(ServiceCalls { method, request -> call(codec.id, codec.version, method, request) })

    /** Runs [calls], up to its first wait at once: calls made one after the other arrive in that order. [failed] hears why one failed. */
    fun post(failed: (Exception) -> Unit, calls: suspend () -> Unit) {
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                calls()
            } catch (stopped: CancellationException) {
                throw stopped
            } catch (@Suppress("TooGenericExceptionCaught") problem: Exception) {
                failed(problem)
            }
        }
    }

    private suspend fun call(service: String, version: Int, method: Int, request: ByteArray): ByteArray =
        suspendCancellableCoroutine { waiter ->
            val id = synchronized(lock) { (++next).also { waiting[it] = waiter } }
            waiter.invokeOnCancellation {
                if (synchronized(lock) { waiting.remove(id) } != null) say(CANCEL, id) {}
            }
            say(CALL, id) {
                string(service)
                int(version)
                int(method)
                bytes(request)
            }
        }

    private inline fun say(kind: Int, id: Long, write: MessageWriter.() -> Unit) = send(
        MessageWriter().apply {
            int(kind)
            long(id)
            write()
        }.toBytes(),
    )

    /** Takes [message], which the other end sent. Any thread may call it. */
    fun received(message: ByteArray) {
        val reader = MessageReader(message)
        val kind = reader.int()
        val id = reader.long()
        when (kind) {
            CALL -> answer(id, reader)
            CANCEL -> synchronized(lock) { running.remove(id) }?.cancel()
            else -> {
                val waiter = synchronized(lock) { waiting.remove(id) } ?: return
                when (kind) {
                    REPLY -> waiter.resume(reader.bytes())
                    REFUSED -> waiter.resumeWithException(IllegalArgumentException(reader.string()))
                    FAILED -> waiter.resumeWithException(ServiceFailure(reader.string(), reader.string()))
                    else -> waiter.resumeWithException(ServiceFailure("the message $kind is not known", ""))
                }
            }
        }
    }

    private fun service(name: String, version: Int): Provided<*> {
        val service = synchronized(lock) { provided[name] } ?: throw ServiceFailure("$name is not provided", "")
        val here = service.codec.version
        if (here != version) throw ServiceFailure("$name is version $here here and version $version there", "")
        return service
    }

    private fun answer(id: Long, call: MessageReader) {
        val name = call.string()
        val version = call.int()
        val method = call.int()
        val request = call.bytes()
        val job = scope.launch(start = CoroutineStart.LAZY) {
            try {
                val reply = service(name, version).call(method, request)
                say(REPLY, id) { bytes(reply) }
            } catch (stopped: CancellationException) {
                throw stopped
            } catch (refused: IllegalArgumentException) {
                say(REFUSED, id) { string(refused.message ?: "it was refused") }
            } catch (@Suppress("TooGenericExceptionCaught") problem: Throwable) {
                say(FAILED, id) {
                    string(problem.message ?: problem::class.simpleName.orEmpty())
                    string(problem.stackTraceToString())
                }
            } finally {
                synchronized(lock) { running.remove(id) }
            }
        }
        synchronized(lock) { running[id] = job }
        job.start()
    }

    private companion object {
        const val CALL = 0
        const val REPLY = 1

        /** The service threw IllegalArgumentException. */
        const val REFUSED = 2
        const val FAILED = 3
        const val CANCEL = 4
    }
}
