package net.lumalyte.lg.di.nexus

import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import io.mockk.verify
import net.badgersmc.nexus.core.NexusContext
import net.badgersmc.nexus.i18n.LangService
import net.kyori.adventure.sound.Sound
import net.kyori.adventure.text.Component
import net.kyori.adventure.title.Title
import net.lumalyte.lg.LumaGuilds
import net.lumalyte.lg.application.persistence.GuildRepository
import net.lumalyte.lg.application.persistence.MemberRepository
import net.lumalyte.lg.application.persistence.WarNotificationRepository
import net.lumalyte.lg.application.services.WarNotificationService
import net.lumalyte.lg.domain.entities.Guild
import net.lumalyte.lg.domain.entities.Member
import net.lumalyte.lg.domain.entities.War
import net.lumalyte.lg.domain.entities.WarNotification
import net.lumalyte.lg.domain.entities.WarNotificationKind
import net.lumalyte.lg.domain.entities.WarStatus
import net.lumalyte.lg.infrastructure.persistence.migrations.WarNotificationSchema
import net.lumalyte.lg.infrastructure.persistence.storage.Storage
import net.lumalyte.lg.infrastructure.persistence.storage.VirtualThreadSQLiteStorage
import net.lumalyte.lg.infrastructure.services.ToastSender
import org.bukkit.Bukkit
import org.bukkit.Server
import org.bukkit.entity.Player
import org.bukkit.scheduler.BukkitScheduler
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import java.time.Instant
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class NexusWarPresentationTest {
    @TempDir lateinit var directory: Path

    private val first = Guild(id = UUID.randomUUID(), name = "Raiders", createdAt = Instant.EPOCH)
    private val second = Guild(id = UUID.randomUUID(), name = "Defenders", createdAt = Instant.EPOCH)
    private val guilds = mockk<GuildRepository>()
    private val members = mockk<MemberRepository>()
    private val toasts = mockk<ToastSender>()

    private fun player(online: Boolean = true) = mockk<Player>(relaxed = true) {
        every { isOnline } returns online
        every { uniqueId } returns UUID.randomUUID()
    }

    private fun member(player: Player, guild: Guild): Member =
        Member(player.uniqueId, guild.id, UUID.randomUUID(), Instant.EPOCH)

    private fun withNotificationGraph(block: (NexusContext) -> Unit) {
        val storage = VirtualThreadSQLiteStorage(directory.toFile())
        val context = NexusContext.create()
        mockkStatic(Bukkit::class)
        try {
            storage.connection.connection.use { WarNotificationSchema.create(it, mariaDb = false) }
            every { Bukkit.isPrimaryThread() } returns true
            val testScheduler = mockk<BukkitScheduler>(relaxed = true)
            val testServer = mockk<Server> { every { scheduler } returns testScheduler }
            val plugin = mockk<LumaGuilds> { every { server } returns testServer }
            val lang = mockk<LangService> {
                every { msg(any(), *anyVararg()) } answers { Component.text(firstArg<String>()) }
            }
            every { guilds.getById(first.id) } returns first
            every { guilds.getById(second.id) } returns second
            context.registerBean("plugin", LumaGuilds::class, plugin)
            context.registerBean("storage", Storage::class, storage)
            context.registerBean("langService", LangService::class, lang)
            context.registerBean("guildRepository", GuildRepository::class, guilds)
            context.registerBean("memberRepository", MemberRepository::class, members)
            context.registerBean("toastSender", ToastSender::class, toasts)
            context.registerWarBindings()
            block(context)
        } finally {
            unmockkStatic(Bukkit::class)
            try {
                context.close()
            } finally {
                storage.connection.close()
            }
        }
    }

    @Test
    fun peacePresentsOnceToOnlineMembersOfBothGuilds() = withNotificationGraph { context ->
        val raider = player()
        val defender = player()
        val offline = player(online = false)
        every { members.getByGuild(first.id) } returns setOf(member(raider, first), member(offline, first))
        every { members.getByGuild(second.id) } returns setOf(member(defender, second), member(raider, second))
        for (recipient in listOf(raider, defender, offline)) {
            val id = recipient.uniqueId
            every { Bukkit.getPlayer(id) } returns recipient
        }

        context.getBean<WarNotificationService>().warEnded(
            War(declaringGuildId = first.id, defendingGuildId = second.id,
                status = WarStatus.ENDED, peaceTerms = "Truce accepted"),
        )

        val chat = Component.text("notification.moments.peace.chat")
        for (recipient in listOf(raider, defender)) {
            verify(exactly = 1) {
                recipient.sendMessage(chat)
                recipient.showTitle(match<Title> { it.title() == Component.text("notification.moments.peace.title") })
                recipient.playSound(any<Sound>())
            }
        }
        verify(exactly = 0) { offline.sendMessage(chat) }
    }

    @Test
    fun deliveryUsesWarMomentAndCompletesPendingNotificationOnce() = withNotificationGraph { context ->
        val defender = player()
        val defenderId = defender.uniqueId
        every { Bukkit.getPlayer(defenderId) } returns defender
        val pending = context.getBean<WarNotificationRepository>()
        val notification = WarNotification(
            id = UUID.randomUUID(), playerId = defender.uniqueId,
            kind = WarNotificationKind.DECLARATION_RECEIVED, eventId = UUID.randomUUID(),
            ownGuildId = second.id, opponentGuildId = first.id, opponentName = first.name,
            durationSeconds = 86_400L,
        )
        assertTrue(pending.add(notification))
        assertEquals(listOf(notification), pending.getPending(defender.uniqueId))

        val service = context.getBean<WarNotificationService>()
        repeat(2) { service.deliverUnread(defender.uniqueId) }

        verify(exactly = 1) {
            defender.sendMessage(Component.text("notification.moments.declared.chat"))
            defender.showTitle(match<Title> { it.title() == Component.text("notification.moments.declared.title") })
        }
        verify(exactly = 0) { toasts.show(any(), any(), any(), any(), any(), any()) }
        assertTrue(pending.getPending(defender.uniqueId).isEmpty())
    }
}
