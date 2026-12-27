package net.lumalyte.lg.infrastructure.services

import net.lumalyte.lg.application.services.captureNotices
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import io.mockk.verify
import io.mockk.every
import net.badgersmc.nexus.i18n.LangService
import net.lumalyte.lg.application.persistence.ExperienceAwardRepository
import net.lumalyte.lg.application.persistence.GuildRepository
import net.lumalyte.lg.application.persistence.MemberRepository
import net.lumalyte.lg.application.persistence.ProgressionRepository
import net.lumalyte.lg.application.services.ConfigService
import net.lumalyte.lg.application.services.PermanentExperienceService
import net.lumalyte.lg.application.services.PlaytimeActivityService
import net.lumalyte.lg.config.MainConfig
import net.lumalyte.lg.domain.entities.ExperienceAwardRequest
import net.lumalyte.lg.domain.entities.ExperienceAwardResult
import net.lumalyte.lg.domain.entities.ExperienceTransaction
import net.lumalyte.lg.domain.entities.GuildProgression
import net.lumalyte.lg.domain.values.ExperiencePolicy
import net.lumalyte.lg.domain.values.ExperienceSource
import net.lumalyte.lg.domain.values.PeriodWindow
import net.lumalyte.lg.api.events.GuildLevelChangedEvent
import net.lumalyte.lg.api.events.GuildLevelUpEvent
import org.bukkit.Bukkit
import org.bukkit.plugin.Plugin
import org.bukkit.plugin.PluginManager
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.UUID

private const val DISCORD_ROLE_LEVEL = 50
private const val AWARD_XP = 2_000
private const val BANK_ACTIVITY_XP = 10
private const val QUEST_REWARD_XP = 500

class ProgressionServiceBukkitAwardTest {
    @Test
    fun unlockedPerksPublishOnlyWhenPresent() {
        val service = io.mockk.spyk(serviceWith(RecordingRepository()))
        val guild = UUID.randomUUID()
        every { service.getPerksForLevel(10) } returns listOf(net.lumalyte.lg.domain.values.PerkType.ADDITIONAL_HOMES)
        every { service.getPerksForLevel(11) } returns emptyList()
        val notices = captureNotices {
            withCapturedLevelEvents {
                service.processLevelUp(guild, 10)
                service.processLevelUp(guild, 11)
            }
        }
        assertEquals(Triple(guild, "progress", "Upgrades unlocked: additional homes"), notices.single())
    }


    /** A non-level bank award must update cached menu reads. */
    @Test
    fun bankXpRefreshesCachedTotal() {
        val awards = RecordingRepository()
        val progression = mockk<ProgressionRepository>(relaxed = true)
        val guildId = UUID.randomUUID()
        val service = serviceWith(awards, progression)

        assertEquals(null, service.awardExperience(guildId, BANK_ACTIVITY_XP, ExperienceSource.BANK_DEPOSIT))

        assertEquals(BANK_ACTIVITY_XP, awards.requestedXp)
        verify(exactly = 1) { progression.refreshGuildProgression(guildId) }
    }

    /** Completing a quest publishes XP even when the guild stays at the same level. */
    @Test
    fun questXpRefreshesCachedTotal() {
        val awards = RecordingRepository()
        val progression = mockk<ProgressionRepository>(relaxed = true)
        val guildId = UUID.randomUUID()
        val service = serviceWith(awards, progression)

        assertTrue(
            service.awardUncappedSystemExperienceOnce(
                guildId,
                QUEST_REWARD_XP,
                ExperienceSource.WEEKLY_ACTIVITY,
                UUID.randomUUID(),
            ),
        )

        assertEquals(QUEST_REWARD_XP, awards.requestedXp)
        verify(exactly = 1) { progression.refreshGuildProgression(guildId) }
    }

    /** REQ-229: callers can tell a first payout from a repeated one. */
    @Test
    fun systemAwardReportsPaidNowThenAlreadyPaid() {
        val awards = RecordingRepository()
        val service = serviceWith(awards, mockk<ProgressionRepository>(relaxed = true))
        val guildId = UUID.randomUUID()
        assertEquals(net.lumalyte.lg.domain.values.SystemAward.PAID_NOW,
            service.awardSystemExperienceOnce(guildId, 500, ExperienceSource.GUILD_ADVANCEMENT, UUID.randomUUID()))
        awards.duplicate = true
        assertEquals(net.lumalyte.lg.domain.values.SystemAward.ALREADY_PAID,
            service.awardSystemExperienceOnce(guildId, 500, ExperienceSource.GUILD_ADVANCEMENT, UUID.randomUUID()))
    }

    /** REQ-227: advancement XP goes through the once-only ledger under its own source and payout ID. */
    @Test
    fun advancementXpUsesItsOwnSourceAndPayoutId() {
        val awards = RecordingRepository()
        val progression = mockk<ProgressionRepository>(relaxed = true)
        val guildId = UUID.randomUUID()
        val payout = UUID.randomUUID()
        val service = serviceWith(awards, progression)

        assertTrue(service.awardUncappedSystemExperienceOnce(guildId, 2_500, ExperienceSource.GUILD_ADVANCEMENT, payout))

        assertEquals(ExperienceSource.GUILD_ADVANCEMENT, awards.request?.source)
        assertEquals(payout, awards.request?.transactionId)
        assertEquals(2_500, awards.requestedXp)
    }

    @Test
    fun `legacy positive award delegates raw XP through capped permanent service`() {
        val awards = RecordingRepository()
        val config = MainConfig()
        val service = ProgressionServiceBukkit(
            progressionRepository = mockk<ProgressionRepository>(relaxed = true),
            guildRepository = mockk<GuildRepository>(relaxed = true),
            memberRepository = mockk<MemberRepository>(relaxed = true),
            configService = object : ConfigService {
                override fun loadConfig(): MainConfig = config
            },
            progressionConfigService = mockk(relaxed = true),
            plugin = mockk<Plugin>(relaxed = true),
            lang = mockk<LangService>(relaxed = true),
            permanentExperienceService = PermanentExperienceService(
                awards,
                object : PlaytimeActivityService {
                    override fun isXpBlocked(playerId: UUID): Boolean = false
                },
            ),
            experienceAwardRepository = awards,
        )
        val guildId = UUID.fromString("00000000-0000-0000-0000-000000000021")

        val leveledUp = service.awardExperience(guildId, 42, ExperienceSource.MOB_KILL)

        assertEquals(null, leveledUp)
        assertEquals(guildId, awards.request?.guildId)
        assertEquals(42, awards.request?.units)
        assertEquals(42, awards.requestedXp)
        assertEquals(6_000, awards.policy?.capXp)
    }

    @Test
    fun `atomic level-up result is returned to existing callers`() {
        val awards = RecordingRepository().apply { leveledUpTo = 2 }
        val service = serviceWith(awards)

        assertEquals(2, service.awardExperience(UUID.randomUUID(), 2_000, ExperienceSource.MOB_KILL))
    }

    /** A committed level award refreshes progression before publishing its event. */
    @Test
    fun awardPublishesLevelChange() {
        val awards = RecordingRepository().apply { leveledUpTo = DISCORD_ROLE_LEVEL }
        val progressionRepository = mockk<ProgressionRepository>(relaxed = true)
        val service = serviceWith(awards, progressionRepository)
        val guildId = UUID.randomUUID()
        withCapturedLevelEvents { pluginManager ->
            assertEquals(DISCORD_ROLE_LEVEL, service.awardExperience(guildId, AWARD_XP, ExperienceSource.MOB_KILL))
            verifyLevelChange(pluginManager, guildId)
            verify(exactly = 1) {
                pluginManager.callEvent(match { it is GuildLevelUpEvent && it.guildId == guildId && it.newLevel == DISCORD_ROLE_LEVEL })
            }
            verify(exactly = 1) { progressionRepository.refreshGuildProgression(guildId) }
        }
    }

    @Test
    fun questLevelUpPublishesNotificationEventOnce() {
        val awards = RecordingRepository().apply { leveledUpTo = DISCORD_ROLE_LEVEL }
        val service = serviceWith(awards)
        val guildId = UUID.randomUUID()
        withCapturedLevelEvents { pluginManager ->
            assertTrue(service.awardUncappedSystemExperienceOnce(
                guildId, QUEST_REWARD_XP, ExperienceSource.WEEKLY_ACTIVITY, UUID.randomUUID(),
            ))
            awards.duplicate = true
            assertTrue(service.awardUncappedSystemExperienceOnce(
                guildId, QUEST_REWARD_XP, ExperienceSource.WEEKLY_ACTIVITY, UUID.randomUUID(),
            ))
            verifyLevelChange(pluginManager, guildId)
            verify(exactly = 1) {
                pluginManager.callEvent(match { it is GuildLevelUpEvent && it.guildId == guildId && it.newLevel == DISCORD_ROLE_LEVEL })
            }
        }
    }

    /** A level penalty publishes the decrease for managed-role cleanup. */
    @Test
    fun reductionPublishesLevelChange() {
        val guildId = UUID.randomUUID()
        val progressionRepository = mockk<ProgressionRepository>(relaxed = true)
        every { progressionRepository.getGuildProgression(guildId) } returns
            GuildProgression(guildId, currentLevel = DISCORD_ROLE_LEVEL + 1)
        every { progressionRepository.saveGuildProgression(any()) } returns true
        val service = serviceWith(RecordingRepository(), progressionRepository)
        withCapturedLevelEvents { pluginManager ->
            assertEquals(DISCORD_ROLE_LEVEL, service.reduceLevel(guildId, 1, ExperienceSource.ADMIN_BONUS))
            verifyLevelChange(pluginManager, guildId)
        }
    }

    private fun withCapturedLevelEvents(action: (PluginManager) -> Unit) {
        val pluginManager = mockk<PluginManager>(relaxed = true)
        mockkStatic(Bukkit::class)
        try {
            every { Bukkit.isPrimaryThread() } returns true
            every { Bukkit.getPluginManager() } returns pluginManager
            action(pluginManager)
        } finally {
            unmockkStatic(Bukkit::class)
        }
    }

    private fun verifyLevelChange(pluginManager: PluginManager, guildId: UUID) {
        verify(exactly = 1) {
            pluginManager.callEvent(
                match { event ->
                    event is GuildLevelChangedEvent && event.guildId == guildId && event.newLevel == DISCORD_ROLE_LEVEL
                },
            )
        }
    }

    @Test
    fun `player activity preserves actor and configured units`() {
        val awards = RecordingRepository()
        val service = serviceWith(awards)
        val guildId = UUID.randomUUID()
        val actorId = UUID.randomUUID()

        service.awardPlayerActivity(guildId, actorId, 3, ExperienceSource.DIAMOND_ORE)

        assertEquals(actorId, awards.request?.actorId)
        assertEquals(3, awards.request?.units)
        assertEquals(60, awards.requestedXp)
        assertEquals("ORE", awards.policy?.pool)
    }

    @Test
    fun `weekly quest system award uses supplied id outside source caps`() {
        val awards = RecordingRepository()
        val service = serviceWith(awards)
        val transactionId = UUID.randomUUID()

        assertTrue(service.awardUncappedSystemExperienceOnce(
            UUID.randomUUID(),
            50_000,
            ExperienceSource.WEEKLY_ACTIVITY,
            transactionId,
        ))

        assertEquals(transactionId, awards.request?.transactionId)
        assertEquals(ExperienceSource.WEEKLY_ACTIVITY, awards.request?.source)
        assertEquals(false, awards.policy?.isCapped)
        assertEquals(50_000, awards.requestedXp)
    }

    @Suppress("DEPRECATION")
    @Test
    fun `daily cap reads configured shared-pool source policy`() {
        val service = serviceWith(RecordingRepository())
        assertEquals(18_000, service.getDailyCap(ExperienceSource.DIAMOND_ORE))
        assertEquals(0, service.getDailyCap(ExperienceSource.WEEKLY_ACTIVITY))
    }

    @Suppress("DEPRECATION")
    @Test
    fun `daily source facade reports only transactions from today`() {
        val guildId = UUID.randomUUID()
        val today = Instant.now()
        val progressionRepository = mockk<ProgressionRepository>(relaxed = true)
        io.mockk.every { progressionRepository.getExperienceTransactions(guildId, 1000) } returns listOf(
            ExperienceTransaction(guildId = guildId, amount = 125, source = ExperienceSource.ENDER_DRAGON_KILL, timestamp = today),
            ExperienceTransaction(guildId = guildId, amount = 500, source = ExperienceSource.ENDER_DRAGON_KILL, timestamp = today.minus(2, ChronoUnit.DAYS)),
        )
        val service = serviceWith(RecordingRepository(), progressionRepository)

        val daily = service.getDailySourceXp(guildId)

        assertEquals(125, daily[ExperienceSource.ENDER_DRAGON_KILL])
    }

    private fun serviceWith(
        awards: RecordingRepository,
        progressionRepository: ProgressionRepository = mockk(relaxed = true),
    ): ProgressionServiceBukkit {
        val config = MainConfig()
        return ProgressionServiceBukkit(
            progressionRepository = progressionRepository,
            guildRepository = mockk<GuildRepository>(relaxed = true),
            memberRepository = mockk<MemberRepository>(relaxed = true),
            configService = object : ConfigService {
                override fun loadConfig(): MainConfig = config
            },
            progressionConfigService = mockk(relaxed = true),
            plugin = mockk<Plugin>(relaxed = true),
            lang = mockk<LangService>(relaxed = true),
            permanentExperienceService = PermanentExperienceService(
                awards,
                object : PlaytimeActivityService {
                    override fun isXpBlocked(playerId: UUID): Boolean = false
                },
            ),
            experienceAwardRepository = awards,
        )
    }

    private class RecordingRepository : ExperienceAwardRepository {
        var request: ExperienceAwardRequest? = null
        var policy: ExperiencePolicy? = null
        var requestedXp: Int? = null
        var leveledUpTo: Int? = null
        var duplicate = false

        override fun awardAtomically(
            request: ExperienceAwardRequest,
            policy: ExperiencePolicy,
            requestedXp: Int,
            window: PeriodWindow?,
        ): ExperienceAwardResult {
            this.request = request
            this.policy = policy
            this.requestedXp = requestedXp
            if (duplicate) return ExperienceAwardResult.Duplicate
            return ExperienceAwardResult.Awarded(requestedXp, requestedXp, policy.isCapped, leveledUpTo)
        }
    }
}
