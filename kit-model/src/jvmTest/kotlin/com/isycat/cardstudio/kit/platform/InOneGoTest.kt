package com.isycat.cardstudio.kit.platform

import kotlin.coroutines.suspendCoroutine
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class InOneGoTest {
    @Test
    fun `makes what the work makes, past its pauses`() {
        val steps = mutableListOf<Int>()
        val made = inOneGo { pause ->
            repeat(3) {
                steps += it
                pause()
            }
            steps.sum()
        }
        assertEquals(listOf(0, 1, 2), steps)
        assertEquals(3, made)
    }

    @Test
    fun `passes on what the work throws`() {
        assertFailsWith<IllegalArgumentException> { inOneGo { pause -> pause().also { throw IllegalArgumentException() } } }
    }

    @Test
    fun `fails when the work suspends in another way`() {
        assertFailsWith<IllegalStateException> { inOneGo { suspendCoroutine<Unit> { } } }
    }
}
