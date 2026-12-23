package com.isycat.cardstudio.kit.platform

import kotlin.coroutines.Continuation
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.coroutines.intrinsics.COROUTINE_SUSPENDED
import kotlin.coroutines.intrinsics.startCoroutineUninterceptedOrReturn

/**
 * What [work] makes, without pausing, for where it needn't be split up: [work] is given a pause that does nothing, and may
 * not suspend in any other way.
 */
fun <T> inOneGo(work: suspend (pause: suspend () -> Unit) -> T): T {
    val pause: suspend () -> Unit = {}
    val made = suspend { work(pause) }.startCoroutineUninterceptedOrReturn(Continuation(EmptyCoroutineContext) {})
    check(made !== COROUTINE_SUSPENDED) { "The work suspended" }
    @Suppress("UNCHECKED_CAST")
    return made as T
}
