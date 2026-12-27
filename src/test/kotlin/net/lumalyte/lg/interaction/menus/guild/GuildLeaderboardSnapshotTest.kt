package net.lumalyte.lg.interaction.menus.guild

import io.mockk.*
import net.lumalyte.lg.application.services.GuildService
import net.lumalyte.lg.application.services.MemberService
import net.lumalyte.lg.application.services.QuestService
import net.lumalyte.lg.domain.entities.Guild
import net.lumalyte.lg.domain.entities.Member
import org.bukkit.Bukkit
import org.bukkit.entity.Player
import org.bukkit.metadata.MetadataValue
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import java.time.Instant
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertTrue

internal class GuildLeaderboardSnapshotTest {
    private val guilds = mockk<GuildService>()
    private val members = mockk<MemberService>()
    private val quests = mockk<QuestService>()
    private val viewer = mockk<Player>()
    private fun guild(name: String, level: Int = 1) = Guild(UUID.randomUUID(), name, createdAt = Instant.EPOCH).copy(level = level)
    @AfterEach fun cleanup() = unmockkAll()

    @Test fun legacyOverflowCannotCrossAPrestigeBoundary() {
        val stale = guild("Alpha", 301)
        val next = guild("Zulu", 1)
        every { guilds.getAllGuilds() } returns setOf(stale, next)
        every { members.getMemberCount(any()) } returns 1
        every { quests.recordedWins() } returns mapOf(stale.id to 450)
        for (tier in 0..5) {
            val source = GuildLeaderboardSource(guilds, members, quests) {
                mapOf(stale.id to tier, next.id to tier + 1)
            }
            val rows = source.snapshot(viewer, 0, 0).rows
            assertEquals(listOf(next, stale), rows.map { it.guild })
            assertEquals(listOf(tier * 100 + 101, tier * 100 + 100), rows.map { it.score })
            if (tier > 0) assertTrue(rows.last().prestigeDetail(0, "Level").endsWith("Level 100"))
            assertEquals(2 to 2, source.levelStanding(stale.id))
            assertEquals(450, source.snapshot(viewer, 1, 0).rows.first().score)
        }
    }

    @Test fun prestigeAddsCompletedCyclesBeforePagingAndMatchesProgressionRank() {
        val capped = guild("Alpha", 100)
        val fresh = guild("Zulu", 1)
        val maxed = guild("Bravo", 100)
        val twice = guild("Charlie", 1)
        val other = guild("Delta", 99)
        every { guilds.getAllGuilds() } returns setOf(capped, fresh, maxed, twice, other)
        every { members.getMemberCount(any()) } returns 3
        val source = GuildLeaderboardSource(guilds, members, quests) {
            mapOf(fresh.id to 1, maxed.id to 1, twice.id to 2)
        }
        val rows = source.snapshot(viewer, 0, 0).rows
        assertEquals(listOf(twice, maxed, fresh, capped), rows.map { it.guild })
        assertEquals(listOf(201, 200, 101, 100), rows.map { it.score })
        assertEquals("I · Level 1", rows[2].prestigeDetail(0, "Level"))
        assertEquals("I", rows[2].prestigeDetail(1, "Level"))
        assertEquals(1, rows[2].prestige)
        assertEquals(1, rows[2].guild.level)
        assertEquals(3 to 5, source.levelStanding(fresh.id))
        assertEquals(other, source.snapshot(viewer, 0, 1).rows.single().guild)
    }

    @Test fun scoresUseDescendingOrderNameTiesAndClampedPages() {
        val all = (1..6).map { guild("Guild $it", if (it <= 2) 50 else 10 - it) }
        every { guilds.getAllGuilds() } returns all.reversed().toSet()
        every { members.getMemberCount(any()) } returns 4
        val first = GuildLeaderboardSource(guilds, members, quests).snapshot(viewer, 0, -9)
        assertEquals(all.take(4).map { it.id }, first.rows.map { it.guild.id })
        val last = GuildLeaderboardSource(guilds, members, quests).snapshot(viewer, 0, 999)
        assertEquals(1, last.page)
        assertEquals(2, last.pages)
        assertEquals(listOf(5, 6), last.rows.map { it.rank })
        verify(exactly = 0) { quests.recordedWins() }
    }

    @Test fun questWinsRefreshAndEmptyDirectoryHasSafeBounds() {
        val a = guild("A"); val b = guild("B")
        every { guilds.getAllGuilds() } returns setOf(a, b)
        every { members.getMemberCount(any()) } returns 1
        every { quests.recordedWins() } returnsMany listOf(mapOf(a.id to 3), mapOf(b.id to 8))
        assertEquals(a.id, GuildLeaderboardSource(guilds, members, quests).snapshot(viewer, 1, 0).rows.first().guild.id)
        assertEquals(b.id, GuildLeaderboardSource(guilds, members, quests).snapshot(viewer, 1, 0).rows.first().guild.id)
        every { guilds.getAllGuilds() } returns emptySet()
        val empty = GuildLeaderboardSource(guilds, members, quests).snapshot(viewer, 0, 999)
        assertEquals(0, empty.page); assertEquals(1, empty.pages); assertTrue(empty.rows.isEmpty())
    }

    @Test fun onlineRankingsDoNotRevealHiddenOrOfflineMembers() {
        mockkStatic(Bukkit::class)
        val guild = guild("Private")
        val ids = List(4) { UUID.randomUUID() }
        every { guilds.getAllGuilds() } returns setOf(guild)
        every { members.getMemberCount(guild.id) } returns ids.size
        every { members.getGuildMembers(guild.id) } returns ids.map {
            Member(it, guild.id, UUID.randomUUID(), Instant.EPOCH)
        }.toSet()
        ids.forEachIndexed { index, id ->
            val player = mockk<Player>()
            val staffMetadata = mockk<MetadataValue>()
            every { Bukkit.getPlayer(id) } returns player
            every { player.isOnline } returns (index != 2)
            every { viewer.canSee(player) } returns (index == 0 || index == 3)
            every { player.getMetadata(any()) } returns emptyList()
            every { player.getMetadata("enthusiastaff:hidden_presence") } returns listOf(staffMetadata)
            every { staffMetadata.asBoolean() } returns (index == 3)
        }
        assertEquals(1, GuildLeaderboardSource(guilds, members, quests) { mapOf(guild.id to 2) }.snapshot(viewer, 2, 0).rows.single().score)
    }
}
