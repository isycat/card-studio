package com.isycat.cardstudio.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ArithmeticTest {
    @Test
    fun `sums, products and brackets`() {
        assertEquals(67.5, Arithmetic.evaluate("63.5+4"))
        assertEquals(93.9, Arithmetic.evaluate(" 89.9 + 4 "))
        assertEquals(40.75, Arithmetic.evaluate("(210 - 3*63.5) / 2 + 31"))
        assertEquals(-2.0, Arithmetic.evaluate("-(1+1)"))
        assertEquals(7.0, Arithmetic.evaluate("2×3+2÷2"))
        assertEquals(3.5, Arithmetic.evaluate("3,5"))
    }

    @Test
    fun `incomplete or invalid input has no value`() {
        listOf("", "63.5+", "(1+2", "1/0", "abc", "1..2", "2 3").forEach { assertNull(Arithmetic.evaluate(it), it) }
    }

    @Test
    fun `plain numbers aren't expressions`() {
        assertFalse(Arithmetic.isExpression("63.5"))
        assertTrue(Arithmetic.isExpression("63.5+4"))
    }
}
