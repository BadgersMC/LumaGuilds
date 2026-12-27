package net.lumalyte.lg.infrastructure.services

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class GuildInboxFilterTest {
    private val filter = GuildInboxFilter()

    @Test fun loopsCommandsAndSpoofingAreDroppedBeforeLookup() {
        assertNull(filter.accept("1", "a", true, false, "hello", 0))
        assertNull(filter.accept("2", "a", false, true, "hello", 0))
        listOf("", "   ", " /op me", "!command", "a\nb", "a\u202Eb", "\u00a7c", "a".repeat(257))
            .forEach { assertNull(filter.accept("3", "a", false, false, it, 0)) }
        assertEquals("hello", filter.accept("4", "a", false, false, " hello ", 0))
    }

    @Test fun duplicateDeliveriesAndBurstsAreDroppedPerSender() {
        assertEquals("one", filter.accept("1", "a", false, false, "one", 1))
        assertNull(filter.accept("2", "a", false, false, "two", 2))
        assertEquals("three", filter.accept("3", "b", false, false, "three", 2))
        assertNull(filter.accept("1", "a", false, false, "one", 2000))
        assertEquals("four", filter.accept("4", "a", false, false, "four", 2000))
    }
}
