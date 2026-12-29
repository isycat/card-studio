package com.isycat.cardstudio.kit.io

import com.isycat.cardstudio.kit.pictures.SiteLoading
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.runTest
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class SiteLoadingTest {
    @AfterTest
    fun online() = SiteLoading.reached(true)

    @Test
    fun `what is needed of the packs fails while they can't be reached, and does not wait for ever`() = runTest {
        assertEquals("frame", SiteLoading.needed { "frame" })
        SiteLoading.reached(false)
        val failed = assertFailsWith<IllegalStateException> { SiteLoading.needed { awaitCancellation() } }
        assertEquals(true, "can't be reached" in failed.message.orEmpty())
    }
}
