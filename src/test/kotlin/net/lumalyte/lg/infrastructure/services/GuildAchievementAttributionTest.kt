package net.lumalyte.lg.infrastructure.services

import io.mockk.*
import net.lumalyte.lg.api.events.GuildWarEndEvent
import net.lumalyte.lg.api.events.GuildWarKillEvent
import net.lumalyte.lg.application.persistence.MemberRepository
import net.lumalyte.lg.application.persistence.ProgressionRepository
import net.lumalyte.lg.application.services.GuildStallInfo
import net.lumalyte.lg.application.services.GuildStallReadService
import net.lumalyte.lg.application.services.StallReadResult
import net.lumalyte.lg.domain.achievements.GuildXpOutbox
import net.lumalyte.lg.domain.entities.Member
import net.lumalyte.lg.domain.values.MemberPlaytimeStore
import net.lumalyte.lg.domain.values.SystemAward
import org.bukkit.Bukkit
import org.bukkit.NamespacedKey
import org.bukkit.persistence.PersistentDataType
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.mockbukkit.mockbukkit.MockBukkit
import java.time.Instant
import java.util.UUID
import java.util.concurrent.CompletableFuture
import kotlin.test.*

internal class GuildAchievementAttributionTest {
    private val server = MockBukkit.mock()
    private val plugin = spyk(MockBukkit.createMockPlugin("LumaGuilds"))
    private val player = spyk(server.addPlayer())
    private val first = UUID(0, 1)
    private val second = UUID(0, 2)
    private var memberships = setOf(first, second)
    private val members = mockk<MemberRepository>()
    private val progression = mockk<ProgressionRepository>()
    private val stalls = mockk<GuildStallReadService>()
    private val payments = mutableListOf<Pair<UUID, UUID>>()
    private val runtime: GuildAchievementRuntime
    private val listener: GuildAchievementListener

    init {
        every { plugin.getResource("guild-achievements.json") } answers {
            javaClass.classLoader.getResourceAsStream("guild-achievements.json")
        }
        every { player.isOnline } returns true
        every { player.saveData() } just Runs
        every { members.getGuildsByPlayer(player.uniqueId) } answers { memberships }
        // A stale roster can still return the player: authorization is the current membership check.
        every { members.getByGuild(any()) } answers {
            setOf(Member(player.uniqueId, firstArg(), UUID.randomUUID(), Instant.EPOCH))
        }
        every { progression.getGuildProgression(any()) } returns null
        every { stalls.read(any(), any()) } returns CompletableFuture.completedFuture(StallReadResult.Unavailable)
        mockkStatic(Bukkit::class)
        every { Bukkit.getPlayer(player.uniqueId) } returns player
        runtime = GuildAchievementRuntime(plugin, members, progression, stalls,
            guildXp = { guild, _, tx -> payments += guild to tx; SystemAward.PAID_NOW },
            outbox = mockk<GuildXpOutbox> {
                every { stage(any()) } answers { firstArg() }
                every { acknowledge(any()) } just Runs
                every { page(any(), any()) } returns emptyList()
            },
            playtimeStore = MemberPlaytimeStore.InMemory())
        listener = GuildAchievementListener(runtime)
    }

    @AfterEach fun close() { unmockkAll(); MockBukkit.unmock() }
    private fun paid(guild: UUID, node: String) = guild to GuildAchievementRuntime.payoutId(guild, node)
    private fun seed(progress: String) {
        player.persistentDataContainer.set(NamespacedKey("lumaguilds", "guild_achievements_v1"), PersistentDataType.STRING,
            """{"schema":1,"progress":{$progress},"rewarded":[],"receipts":[],"tracked":null}""")
    }

    @Test fun `war kill listener keeps killer guild and refuses stale explicit context instead of substituting a guild`() {
        seed(""""bounty_hunter":49""")
        val event = GuildWarKillEvent(UUID.randomUUID(), player.uniqueId, UUID.randomUUID(), second, UUID.randomUUID())
        memberships = setOf(first)
        listener.kill(event)
        assertEquals(49, runtime.read(player)!!.progress["bounty_hunter"])
        assertTrue(payments.isEmpty())
        memberships = setOf(first, second)
        listener.kill(event)
        assertEquals(50, runtime.read(player)!!.progress["bounty_hunter"])
        assertEquals(listOf(paid(second, "bounty_hunter")), payments)
    }

    @Test fun `shared war win credits the named guild once and ignores stale members even with an old roster`() {
        val event = GuildWarEndEvent(UUID.randomUUID(), second, first, second, first)
        memberships = setOf(first)
        listener.won(event)
        assertNull(runtime.read(player)!!.progress["to_the_victor"])
        memberships = setOf(first, second)
        repeat(2) { listener.won(event) }
        assertEquals(listOf(paid(second, "to_the_victor")), payments)
        assertEquals(1, runtime.read(player)!!.progress["seasoned_campaigners"])
    }

    @Test fun `ambient shop has no first-guild default and a single membership works`() {
        runtime.signal(player, "SHOP_CREATED")
        assertNull(runtime.read(player)!!.progress["open_for_business"])
        assertTrue(runtime.track(player, "open_for_business"), "personal tracking stays available to multi-guild members")
        memberships = setOf(second)
        runtime.signal(player, "SHOP_CREATED")
        assertEquals(listOf(paid(second, "open_for_business")), payments)
    }

    @Test fun `queued actions cannot infer a later guild or reroute a stale explicit origin`() {
        every { Bukkit.isPrimaryThread() } returns false
        runtime.signal(player, "SHOP_CREATED")
        runtime.signal(player, "SHOP_CREATED", guildId = second)
        memberships = setOf(first)
        every { Bukkit.isPrimaryThread() } returns true
        server.scheduler.performOneTick()
        assertNull(runtime.read(player)!!.progress["open_for_business"])
        assertTrue(payments.isEmpty())
    }

    @Test fun `friendly fire resolves only one shared guild`() {
        val other = UUID.randomUUID()
        every { members.getGuildsByPlayer(other) } returns setOf(second, UUID(0, 3))
        assertEquals(second, runtime.commonGuild(player.uniqueId, other))
        every { members.getGuildsByPlayer(other) } returns setOf(first, second)
        assertNull(runtime.commonGuild(player.uniqueId, other))
        memberships = emptySet()
        assertNull(runtime.commonGuild(player.uniqueId, other))
    }

    @Test fun `stall callback validates current exact membership including a multi-guild viewer`() {
        val owned = StallReadResult.Available(listOf(
            GuildStallInfo("stall", "region", "world", "OWNED", 1, 60, null, null, null, emptyList())))
        fun readStall(after: Set<UUID>) {
            val future = CompletableFuture<StallReadResult>()
            every { stalls.read(second, player.uniqueId) } returns future
            memberships = setOf(first, second)
            runtime.refreshStallOwnership(player, second)
            memberships = after
            future.complete(owned)
            server.scheduler.performOneTick()
        }
        readStall(setOf(first))
        assertTrue(payments.isEmpty())
        readStall(setOf(first, second))
        readStall(setOf(first, second))
        assertEquals(listOf(paid(second, "prime_real_estate")), payments)
    }

    @Test fun `standing refresh checks both guilds without paying a milestone to an unqualified one`() {
        every { progression.getGuildProgression(second) } returns mockk { every { currentLevel } returns 10 }
        repeat(2) { runtime.initialize(player) }
        assertTrue(paid(second, "expanding_the_empire") in payments)
        assertFalse(payments.any { it.first == first })
        assertEquals(payments.distinct(), payments)
        verify { stalls.read(first, player.uniqueId); stalls.read(second, player.uniqueId) }
    }

    @Test fun `historic pending personal claim without provenance is not assigned to current guild`() {
        seed(""""bounty_hunter":50""")
        memberships = setOf(first)
        runtime.initialize(player)
        assertTrue("bounty_hunter" in runtime.read(player)!!.rewarded)
        assertFalse(payments.any { it.second == paid(first, "bounty_hunter").second })
    }
}
