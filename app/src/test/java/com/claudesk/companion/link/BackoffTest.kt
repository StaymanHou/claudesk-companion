package com.claudesk.companion.link

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals

class BackoffTest {
    @Test
    fun `1, 2, 4, 8, 16, then 30 s`() {
        val b = Backoff()
        assertEquals(listOf(1_000L, 2_000L, 4_000L, 8_000L, 16_000L, 30_000L, 30_000L, 30_000L), List(8) { b.next() })
    }

    @Test
    fun `reset starts again at 1 s`() {
        val b = Backoff()
        repeat(4) { b.next() }
        b.reset()
        assertEquals(1_000L, b.next())
    }
}
