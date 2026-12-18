package net.lumalyte.lg.di.nexus

import io.mockk.every
import io.mockk.mockk
import net.badgersmc.nexus.core.NexusContext
import net.lumalyte.lg.application.persistence.GuildKillLog
import net.lumalyte.lg.application.services.KillService
import net.lumalyte.lg.application.services.MemberService
import net.lumalyte.lg.domain.entities.Kill
import net.lumalyte.lg.infrastructure.persistence.guilds.GuildKillLogSQL
import net.lumalyte.lg.infrastructure.persistence.guilds.RewardSqlTestFixture
import net.lumalyte.lg.infrastructure.persistence.storage.Storage
import org.junit.jupiter.api.Test
import java.time.Instant
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame

class NexusKillLogBindingsTest : RewardSqlTestFixture() {
    @Test
    fun `registered kill service keeps log history and records current guild attribution in that log`() {
        val storage = openStorage()
        migrateProductionSchema(storage)
        val killer = UUID.randomUUID()
        val victim = UUID.randomUUID()
        val attackerGuild = UUID.randomUUID()
        val victimGuild = UUID.randomUUID()
        val historic = Kill(
            killerId = killer, victimId = victim, killerGuildId = attackerGuild, victimGuildId = victimGuild,
            timestamp = Instant.parse("2020-01-01T00:00:00Z"), weapon = "IRON_SWORD",
        )
        // Prepopulate through the same SQL log type as the legacy runtime, before Nexus resolves any bean.
        GuildKillLogSQL(storage).record(historic)

        val context = NexusContext.create()
        try {
            context.registerBean("storage", Storage::class, storage)
            context.registerProgressionBindings()
            val service = context.getBean<KillService>()
            assertSame(service, context.getBean<KillService>())
            // Historical guild reads don't need a membership-service lookup.
            assertEquals(listOf(historic), service.getRecentGuildKills(attackerGuild, 10))

            var killerGuilds = setOf(attackerGuild)
            val membership = mockk<MemberService>()
            every { membership.getPlayerGuilds(killer) } answers { killerGuilds }
            every { membership.getPlayerGuilds(victim) } returns setOf(victimGuild)
            context.registerBean("memberService", MemberService::class, membership)

            val recorded = assertNotNull(service.recordKill(killer, victim, "DIAMOND_SWORD", null, null))
            assertEquals(attackerGuild, recorded.killerGuildId)
            assertEquals(victimGuild, recorded.victimGuildId)
            val stored = context.getBean<GuildKillLog>().recent(attackerGuild, 10)
            assertEquals(listOf(recorded.id, historic.id), stored.map { it.id })
            assertEquals(attackerGuild, stored.first().killerGuildId)
            assertEquals(victimGuild, stored.first().victimGuildId)
            assertEquals(2, service.getGuildKillStats(attackerGuild).totalKills)

            killerGuilds = setOf(attackerGuild, UUID.randomUUID())
            val playerStats = service.getPlayerKillStats(killer)
            assertNull(playerStats.guildId)
            assertEquals(2, playerStats.totalKills)
        } finally {
            context.close()
        }
    }
}
