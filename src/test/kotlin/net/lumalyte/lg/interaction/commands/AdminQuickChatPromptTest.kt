package net.lumalyte.lg.interaction.commands

import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.runs
import io.mockk.slot
import io.mockk.verify
import net.lumalyte.lg.application.services.GuildService
import net.lumalyte.lg.domain.entities.Guild
import net.lumalyte.lg.infrastructure.services.GuildWebhookManagement
import net.lumalyte.lg.infrastructure.services.RecruitmentInputActions
import net.lumalyte.lg.infrastructure.services.RecruitmentPresentation
import net.lumalyte.lg.interaction.listeners.GuildChatListener
import net.lumalyte.lg.interaction.testListenerGuildCommandDependencies
import org.bukkit.entity.Player
import org.bukkit.plugin.Plugin
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import java.time.Instant
import java.util.UUID
import kotlin.test.assertFalse
import kotlin.test.assertTrue

internal class AdminQuickChatPromptTest {
    @Test
    fun delayedReplyCannotFollowAnAdminToAnotherGuild(@TempDir directory: Path) {
        val plugin = mockk<Plugin> { every { dataFolder } returns directory.toFile() }
        val player = mockk<Player> {
            every { uniqueId } returns UUID.randomUUID()
            every { isOnline } returns true
        }
        val original = Guild(UUID.randomUUID(), "Original", createdAt = Instant.EPOCH)
        var current = original
        var authorized = true
        val guilds = mockk<GuildService> {
            every { getPlayerGuilds(player.uniqueId) } answers { setOf(current) }
        }
        val chats = mockk<GuildChatListener> {
            every { canUseAdminChat(player) } answers { authorized }
            every { adminChat(player, any()) } returns true
        }
        val handler = GuildCommandHandlers(testListenerGuildCommandDependencies().copy(
            guildService = lazyOf(guilds), guildChatListener = lazyOf(chats),
        ))
        val form = slot<RecruitmentInputActions>()
        GuildWebhookManagement(plugin, mockk(), mockk(), { false }).use { management ->
            handler.webhookManagement = management
            mockkObject(RecruitmentPresentation) {
                every { RecruitmentPresentation.supportsDialog(player) } returns true
                every { RecruitmentPresentation.input(player, any(), capture(form)) } just runs

                handler.onAdminChat(player, "quick")
                val pending = form.captured
                assertTrue(pending.valid())
                current = Guild(UUID.randomUUID(), "Other", createdAt = Instant.EPOCH)
                // Even a delayed callback that skips Java dialog validation must fail closed.
                pending.accept("Original guild only")
                verify(exactly = 0) { chats.adminChat(player, any()) }
                assertFalse(pending.valid())

                handler.onAdminChat(player, "quick")
                authorized = false
                form.captured.accept("Revoked")
                verify(exactly = 0) { chats.adminChat(player, any()) }

                authorized = true
                handler.onAdminChat(player, "quick")
                current = current.copy(name = "Renamed")
                assertTrue(form.captured.valid())
                form.captured.accept("Current guild only")
                verify(exactly = 1) { chats.adminChat(player, "Current guild only") }
            }
        }
    }
}
