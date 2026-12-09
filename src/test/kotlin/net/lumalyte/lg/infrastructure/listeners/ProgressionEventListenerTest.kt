package net.lumalyte.lg.infrastructure.listeners

import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.isActive
import net.lumalyte.lg.application.persistence.BlockProvenanceRepository
import net.lumalyte.lg.application.persistence.MemberRepository
import net.lumalyte.lg.application.services.ConfigService
import net.lumalyte.lg.application.services.LeaderboardService
import net.lumalyte.lg.application.services.MemberService
import net.lumalyte.lg.application.services.PlaytimeActivityService
import net.lumalyte.lg.application.services.ProgressionService
import net.lumalyte.lg.config.MainConfig
import net.lumalyte.lg.domain.entities.Member
import net.lumalyte.lg.domain.values.ExperienceSource
import net.lumalyte.lg.infrastructure.services.AsyncTaskService
import net.lumalyte.lg.api.events.GuildExplorationMilestoneEvent
import org.bukkit.GameMode
import org.bukkit.NamespacedKey
import org.bukkit.advancement.Advancement
import org.bukkit.entity.ElderGuardian
import org.bukkit.entity.EntityType
import org.bukkit.entity.Player
import org.bukkit.event.entity.EntityDeathEvent
import org.bukkit.event.player.PlayerAdvancementDoneEvent
import org.bukkit.plugin.Plugin
import org.junit.jupiter.api.Test
import java.time.Instant
import java.util.UUID
import java.util.concurrent.Executor
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ProgressionEventListenerTest {
    private val guildId = UUID.randomUUID()
    private val playerId = UUID.randomUUID()
    private val rankId = UUID.randomUUID()

    @Test
    fun `elder guardian death reaches weekly boss award path`() {
        val fixture = fixture()
        try {
            val guardian = mockk<ElderGuardian> {
                every { killer } returns fixture.player
                every { type } returns EntityType.ELDER_GUARDIAN
            }
            val event = mockk<EntityDeathEvent> {
                every { entity } returns guardian
            }

            fixture.listener.onMobKill(event)

            verify(exactly = 1) {
                fixture.progressionService.awardPlayerActivity(
                    guildId,
                    playerId,
                    1,
                    ExperienceSource.ELDER_GUARDIAN_KILL,
                    eligible = true,
                )
            }
        } finally {
            fixture.close()
        }
    }

    @Test
    fun `vanilla adventure advancement reaches exploration award path`() {
        val fixture = fixture()
        try {
            val advancement = mockk<Advancement> {
                every { key } returns NamespacedKey.minecraft("adventure/adventuring_time")
            }
            val event = mockk<PlayerAdvancementDoneEvent> {
                every { player } returns fixture.player
                every { this@mockk.advancement } returns advancement
            }

            fixture.listener.onExplorationMilestone(event)

            verify(exactly = 1) {
                fixture.progressionService.awardPlayerActivity(
                    guildId,
                    playerId,
                    1,
                    ExperienceSource.EXPLORATION_MILESTONE,
                    eligible = true,
                )
            }
        } finally {
            fixture.close()
        }
    }

    @Test
    fun `external exploration milestone reaches the same capped award path`() {
        val fixture = fixture()
        try {
            val event = GuildExplorationMilestoneEvent(
                fixture.player,
                "EnthusiaAdvancements",
                "exploration:ancient_city",
            )

            fixture.listener.onExternalExplorationMilestone(event)

            verify(exactly = 1) {
                fixture.progressionService.awardPlayerActivity(
                    guildId,
                    playerId,
                    1,
                    ExperienceSource.EXPLORATION_MILESTONE,
                    eligible = true,
                )
            }
        } finally {
            fixture.close()
        }
    }

    @Test
    fun `non adventure vanilla advancement does not count as exploration`() {
        val fixture = fixture()
        try {
            val advancement = mockk<Advancement> {
                every { key } returns NamespacedKey.minecraft("story/mine_stone")
            }
            val event = mockk<PlayerAdvancementDoneEvent> {
                every { player } returns fixture.player
                every { this@mockk.advancement } returns advancement
            }

            fixture.listener.onExplorationMilestone(event)

            verify(exactly = 0) {
                fixture.progressionService.awardPlayerActivity(any(), any(), any(), any(), any())
            }
        } finally {
            fixture.close()
        }
    }

    @Test
    fun `flush is a child of the injected scope and shutdown drains pending XP without canceling siblings`() {
        val fixture = fixture()
        val owner = fixture.taskScope.coroutineContext[Job]!!
        try {
            assertTrue(owner.isActive)
            assertEquals(1, owner.children.count { it.isActive })
            fixture.listener.awardGuildExperienceByGuildId(guildId, 19, ExperienceSource.FISHING)
            verify(exactly = 0) {
                fixture.progressionService.awardExperience(guildId, 19, ExperienceSource.FISHING)
            }

            fixture.listener.shutdown()

            verify(exactly = 1) {
                fixture.progressionService.awardExperience(guildId, 19, ExperienceSource.FISHING)
            }
            assertTrue(owner.isActive, "Stopping one listener must not cancel the Nexus plugin scope")
            assertFalse(owner.children.any { it.isActive }, "The listener's periodic job must be stopped")
        } finally {
            fixture.close()
        }
    }

    @Test
    fun `shutdown force-drains pending XP even when the owning scope was canceled first`() {
        val fixture = fixture()
        try {
            fixture.listener.awardGuildExperienceByGuildId(guildId, 23, ExperienceSource.FISHING)
            fixture.taskScope.cancel()
            fixture.listener.shutdown()
            verify(exactly = 1) {
                fixture.progressionService.awardExperience(guildId, 23, ExperienceSource.FISHING)
            }
        } finally {
            fixture.close()
        }
    }

    /** REQ-255: only potions the stand brewed earn brewing XP, and only once. */
    @Test
    fun `brewing XP needs a potion the stand brewed`() {
        val fixture = fixture()
        try {
            val water = potion(brewed = false, claimed = false)
            fixture.listener.onBrewedPotionTaken(brewingClick(fixture.player, water))
            val claimed = potion(brewed = true, claimed = true)
            fixture.listener.onBrewedPotionTaken(brewingClick(fixture.player, claimed))
            verify(exactly = 0) { fixture.progressionService.awardPlayerActivity(any(), any(), any(), any(), any()) }

            val fresh = potion(brewed = true, claimed = false)
            fixture.listener.onBrewedPotionTaken(brewingClick(fixture.player, fresh))
            verify(exactly = 1) {
                fixture.progressionService.awardPlayerActivity(guildId, playerId, 1, ExperienceSource.BREWING, eligible = true)
            }
            verify(exactly = 1) { fresh.editMeta(any()) }
        } finally {
            fixture.listener.shutdown()
        }
    }

    private fun potion(brewed: Boolean, claimed: Boolean): org.bukkit.inventory.ItemStack {
        val data = mockk<org.bukkit.persistence.PersistentDataContainer> {
            every { has(match { it.key == "progression_brewed_unclaimed" }, any<org.bukkit.persistence.PersistentDataType<*, *>>()) } returns brewed
            every { has(match { it.key == "progression_brewing_xp_awarded" }, any<org.bukkit.persistence.PersistentDataType<*, *>>()) } returns claimed
        }
        return mockk(relaxed = true) {
            every { type } returns org.bukkit.Material.POTION
            every { amount } returns 1
            every { persistentDataContainer } returns data
        }
    }

    private fun brewingClick(player: Player, item: org.bukkit.inventory.ItemStack): org.bukkit.event.inventory.InventoryClickEvent {
        val inventory = mockk<org.bukkit.inventory.Inventory> { every { type } returns org.bukkit.event.inventory.InventoryType.BREWING }
        return mockk {
            every { whoClicked } returns player
            every { clickedInventory } returns inventory
            every { slot } returns 0
            every { currentItem } returns item
        }
    }

    private fun fixture(): Fixture {
        val progressionService = mockk<ProgressionService>(relaxed = true)
        val memberRepository = mockk<MemberRepository> {
            every { getAll() } returns setOf(Member(playerId, guildId, rankId, Instant.EPOCH))
        }
        val configService = object : ConfigService {
            override fun loadConfig(): MainConfig = MainConfig()
        }
        val asyncTaskService = mockk<AsyncTaskService>()
        every { asyncTaskService.runAsyncCallback<Unit>(any(), any(), any()) } answers {
            firstArg<() -> Unit>().invoke()
        }
        val plugin = mockk<Plugin>(relaxed = true) {
            every { name } returns "LumaGuilds"
        }
        val player = mockk<Player> {
            every { uniqueId } returns playerId
            every { gameMode } returns GameMode.SURVIVAL
        }
        val taskScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val listener = ProgressionEventListener(
            progressionService = progressionService,
            memberService = mockk<MemberService>(relaxed = true),
            memberRepository = memberRepository,
            configService = configService,
            asyncTaskService = asyncTaskService,
            leaderboardService = mockk<LeaderboardService>(relaxed = true),
            playtimeActivityService = object : PlaytimeActivityService {
                override fun isXpBlocked(playerId: UUID): Boolean = false
            },
            blockProvenanceRepository = mockk<BlockProvenanceRepository>(relaxed = true),
            plugin = plugin,
            virtualDispatcher = Dispatchers.Unconfined,
            taskScope = taskScope,
            provenanceOperations = BlockProvenanceOperationQueue(Executor { it.run() }),
            lunarClientService = { org.koin.core.context.GlobalContext.getOrNull()?.getOrNull<net.lumalyte.lg.application.services.apollo.LunarClientService>() },
        )
        return Fixture(listener, progressionService, player, taskScope)
    }

    private data class Fixture(
        val listener: ProgressionEventListener,
        val progressionService: ProgressionService,
        val player: Player,
        val taskScope: CoroutineScope,
    ) {
        fun close() {
            listener.shutdown()
            taskScope.cancel()
        }
    }
}
