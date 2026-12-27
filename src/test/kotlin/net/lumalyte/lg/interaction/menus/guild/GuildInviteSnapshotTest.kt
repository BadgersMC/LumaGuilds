package net.lumalyte.lg.interaction.menus.guild

import io.mockk.*
import net.badgersmc.nexus.i18n.LangService
import net.lumalyte.lg.application.persistence.GuildInvitationRepository
import net.lumalyte.lg.application.services.GuildService
import net.lumalyte.lg.application.services.MemberService
import net.lumalyte.lg.domain.entities.Guild
import net.lumalyte.lg.domain.entities.GuildInvitation
import net.lumalyte.lg.infrastructure.services.GuildInvitationManager
import net.lumalyte.lg.interaction.menus.MenuNavigator
import net.lumalyte.lg.interaction.menus.bedrock.BedrockGuildInviteConfirmationMenu
import net.lumalyte.lg.interaction.menus.bedrock.bedrockWorkerLegacyDependencies
import org.junit.jupiter.api.*
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.dsl.module
import org.mockbukkit.mockbukkit.MockBukkit
import java.time.Instant
import java.util.UUID
import kotlin.test.assertEquals

class GuildInviteSnapshotTest {
    @AfterEach fun cleanup() {
        GuildInvitationManager.initialize(mockk(relaxed = true), mockk(relaxed = true))
        stopKoin()
        MockBukkit.unmock()
    }

    @Test fun javaRechecksSnapshot() = verifySnapshot(false)
    @Test fun bedrockRechecksSnapshot() = verifySnapshot(true)

    private fun verifySnapshot(bedrock: Boolean) {
        val server = MockBukkit.mock()
        val actor = server.addPlayer()
        val target = server.addPlayer()
        val guild = Guild(UUID.randomUUID(), "Old", createdAt = Instant.EPOCH)
        val nav = mockk<MenuNavigator>(relaxed = true)
        val guilds = mockk<GuildService>()
        val members = mockk<MemberService>(relaxed = true)
        val lang = mockk<LangService>(relaxed = true)
        val repository = mockk<GuildInvitationRepository>()
        val writes = mutableListOf<GuildInvitation>()
        every { repository.add(capture(writes)) } returns false
        every { guilds.getGuild(guild.id) } returns guild.copy(name = "Renamed")
        GuildInvitationManager.initialize(repository, mockk(relaxed = true))
        stopKoin()
        startKoin { modules(module { single { members }; single { guilds }; single { lang } }) }
        val menu = if (bedrock) BedrockGuildInviteConfirmationMenu(
            nav, actor, guild, target, server.logger, bedrockWorkerLegacyDependencies()
        ) else GuildInviteConfirmationMenu(nav, actor, guild, target, javaALegacyMenuServices())
        val confirm = menu.javaClass.getDeclaredMethod("sendInvite").apply { isAccessible = true }
        confirm.invoke(menu)
        assertEquals(0, writes.size)
        every { members.hasPermission(actor.uniqueId, guild.id, any()) } returns true
        confirm.invoke(menu)
        assertEquals("Renamed", writes.single().guildName)
    }
}
