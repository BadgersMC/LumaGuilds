package net.lumalyte.lg.infrastructure.services

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals

internal class GuildAdvancementPlaytimeRoundingTest {
    @Test fun `partial hours from different members combine before flooring`() {
        assertEquals(1, GuildAchievementRuntime.playHours(listOf(36_000L, 36_000L)))
        assertEquals(0, GuildAchievementRuntime.playHours(listOf(35_999L, 36_000L)))
        assertEquals(1_000, GuildAchievementRuntime.playHours(listOf(71_964_000L, 36_000L)))
        assertEquals(100_000, GuildAchievementRuntime.playHours(listOf(7_199_964_000L, 36_000L)))
    }

    @Test fun `negative snapshots do not subtract valid progress and huge values saturate safely`() {
        assertEquals(0, GuildAchievementRuntime.playHours(emptyList()))
        assertEquals(1, GuildAchievementRuntime.playHours(listOf(Long.MIN_VALUE, 72_000L)))
        val tickLimit = Int.MAX_VALUE.toLong() * 72_000L
        assertEquals(Int.MAX_VALUE - 1, GuildAchievementRuntime.playHours(listOf(tickLimit - 2L, 1L)))
        assertEquals(Int.MAX_VALUE, GuildAchievementRuntime.playHours(listOf(tickLimit - 2L, 2L)))
        assertEquals(Int.MAX_VALUE, GuildAchievementRuntime.playHours(listOf(tickLimit - 2L, Long.MAX_VALUE)))
    }
}
