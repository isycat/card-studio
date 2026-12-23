package com.isycat.cardstudio.kit.platform

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class RecentlyUsedTest {
    @Test
    fun `the entry used longest ago is let go`() {
        val kept = RecentlyUsed<String, Int>(2)
        kept["a"] = 1
        kept["b"] = 2
        assertEquals(1, kept["a"])
        kept["c"] = 3
        assertFalse(kept.containsKey("b"), "b was used longest ago")
        assertTrue(kept.containsKey("a"))
        assertEquals(3, kept.getOrPut("c") { 4 })
        assertEquals(2, kept.size)
    }
}
