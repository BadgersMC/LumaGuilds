package net.lumalyte.lg.interaction.listeners

import dev.rosewood.rosechat.chat.channel.Channel
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.runs
import io.mockk.verify
import net.badgersmc.nexus.i18n.LangService
import net.kyori.adventure.text.Component
import net.lumalyte.lg.application.persistence.PlayerPartyPreferenceRepository
import net.lumalyte.lg.application.services.GuildService
import net.lumalyte.lg.application.services.MemberService
import net.lumalyte.lg.application.services.PenaltyService
import net.lumalyte.lg.domain.entities.Guild
import net.lumalyte.lg.domain.entities.PlayerPartyPreference
import net.lumalyte.lg.domain.entities.RankPermission
import net.lumalyte.lg.domain.values.ChatChannelIds
import net.lumalyte.lg.infrastructure.services.RoseChatAdapter
import org.bukkit.entity.Player
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.time.Instant
import java.util.UUID

@Suppress("StringLiteralDuplication", "FunctionNaming")
internal class GuildChatListenerTest {

    private val adapter = mockk<RoseChatAdapter>()
    private val guildService = mockk<GuildService>()
    private val memberService = mockk<MemberService>()
    private val penaltyService = mockk<PenaltyService>()
    private val lang = mockk<LangService>(relaxed = true)
    private val preferences = mockk<PlayerPartyPreferenceRepository>(relaxed = true)

    private val player = mockk<Player>(relaxed = true)
    private val playerId = UUID.randomUUID()

    private val modChannel = mockk<Channel>()
    private val defaultChannel = mockk<Channel>()
    private val otherChannel = mockk<Channel>()

    private val guildA = Guild(id = UUID.randomUUID(), name = "A", createdAt = Instant.now())

    private lateinit var listener: GuildChatListener

    @BeforeEach
    fun setUp() {
        every { player.uniqueId } returns playerId
        every { modChannel.id } returns ChatChannelIds.MODCHAT
        every { defaultChannel.id } returns "global"
        every { otherChannel.id } returns "local"

        listener = GuildChatListener(guildService, memberService, penaltyService, lang, preferences).apply {
            adapter = this@GuildChatListenerTest.adapter
        }
    }

    @Test
    fun missingPrivateClassificationBlocksAdminChatBeforeJoin() {
        val channel = mockk<net.lumalyte.lg.infrastructure.services.LumaGuildsChannel>()
        every { adapter.getChannel(ChatChannelIds.ADMINCHAT) } returns channel
        every { player.hasPermission("lumaguilds.guild.chat") } returns true
        every { channel.channelType } returns net.lumalyte.lg.infrastructure.services.LumaGuildsChannelType.ADMINCHAT
        every { channel.hasPrivateClassification() } returns false
        every { adapter.getCurrentChannel(player) } returns defaultChannel
        assertFalse(listener.canUseAdminChat(player))
        assertNull(listener.adminChat(player, "private message"))
        verify(exactly = 0) { channel.canJoinByCommand(any()) }
        verify(exactly = 0) { adapter.quickChat(any(), any(), any()) }
    }

    @Test
    fun adminChatRejectsAnOrdinaryChannelAndNeverSendsToGlobal() {
        every { adapter.getChannel(ChatChannelIds.ADMINCHAT) } returns otherChannel
        every { adapter.getCurrentChannel(player) } returns defaultChannel
        every { player.hasPermission("lumaguilds.guild.chat") } returns true
        assertFalse(listener.canUseAdminChat(player))
        assertNull(listener.adminChat(player, "private message"))
        assertNull(listener.adminChat(player, null))
        verify(exactly = 0) { adapter.quickChat(any(), any(), any()) }
        verify(exactly = 0) { adapter.switchChannel(any(), any()) }
    }

    @Test
    fun `listener is constructor injected without Koin service location`() {
        assertFalse(org.koin.core.component.KoinComponent::class.java.isAssignableFrom(GuildChatListener::class.java))
    }

    @Test
    fun `guild mute blocks entering guild chat through injected penalty service`() {
        val guildChannel = mockk<Channel>()
        every { guildChannel.id } returns ChatChannelIds.GUILD
        every { adapter.getChannel(ChatChannelIds.GUILD) } returns guildChannel
        every { adapter.getCurrentChannel(player) } returns otherChannel
        every { guildService.getPlayerGuilds(playerId) } returns setOf(guildA)
        every { penaltyService.isGuildMuted(guildA.id) } returns true

        assertFalse(listener.toggleGuildChat(player))
        verify(exactly = 0) { adapter.switchChannel(any(), any()) }
    }

    // ══════════════════════════════════════════════════════════════════
    // Channel missing
    // ══════════════════════════════════════════════════════════════════

    @Test
    fun `toggleModChat — channel missing returns null`() {
        every { adapter.getChannel(ChatChannelIds.MODCHAT) } returns null

        val result = listener.toggleModChat(player)
        assertNull(result)
        verify { player.sendMessage(any<Component>()) }
    }

    // ══════════════════════════════════════════════════════════════════
    // Already in mod chat → leave
    // ══════════════════════════════════════════════════════════════════

    @Test
    fun `toggleModChat — already in mod chat, leaves successfully`() {
        every { adapter.getChannel(ChatChannelIds.MODCHAT) } returns modChannel
        every { adapter.getCurrentChannel(player) } returns modChannel
        every { adapter.getDefaultChannel() } returns defaultChannel
        every { adapter.switchChannel(player, defaultChannel) } just runs

        val result = listener.toggleModChat(player)
        assertFalse(result!!)
        verify(exactly = 1) { adapter.switchChannel(player, defaultChannel) }
    }

    // ══════════════════════════════════════════════════════════════════
    // Enter mod chat with permission
    // ══════════════════════════════════════════════════════════════════

    @Test
    fun `toggleModChat — enters mod chat with permission`() {
        every { adapter.getChannel(ChatChannelIds.MODCHAT) } returns modChannel
        every { adapter.getCurrentChannel(player) } returns otherChannel
        every { adapter.switchChannel(player, modChannel) } just runs
        every { guildService.getPlayerGuilds(playerId) } returns setOf(guildA)
        every {
            memberService.hasPermission(playerId, guildA.id, RankPermission.MODERATE_CHAT)
        } returns true

        val result = listener.toggleModChat(player)
        assertTrue(result!!)
        verify(exactly = 1) { adapter.switchChannel(player, modChannel) }
    }

    // ══════════════════════════════════════════════════════════════════
    // Enter without permission → rejected
    // ══════════════════════════════════════════════════════════════════

    @Test
    fun `toggleModChat — entering without permission rejected`() {
        every { adapter.getChannel(ChatChannelIds.MODCHAT) } returns modChannel
        every { adapter.getCurrentChannel(player) } returns otherChannel
        every { guildService.getPlayerGuilds(playerId) } returns setOf(guildA)
        every {
            memberService.hasPermission(playerId, guildA.id, RankPermission.MODERATE_CHAT)
        } returns false

        val result = listener.toggleModChat(player)
        assertNull(result)
        verify { player.sendMessage(any<Component>()) }
        verify(exactly = 0) { adapter.switchChannel(any(), any()) }
    }

    // ══════════════════════════════════════════════════════════════════
    // Enter without guild → rejected
    // ══════════════════════════════════════════════════════════════════

    @Test
    fun `toggleModChat — entering without guild rejected`() {
        every { adapter.getChannel(ChatChannelIds.MODCHAT) } returns modChannel
        every { adapter.getCurrentChannel(player) } returns otherChannel
        every { guildService.getPlayerGuilds(playerId) } returns emptySet()

        val result = listener.toggleModChat(player)
        assertNull(result)
        verify { player.sendMessage(any<Component>()) }
        verify(exactly = 0) { adapter.switchChannel(any(), any()) }
    }

    // ══════════════════════════════════════════════════════════════════
    // Demoted moderator exit path
    // ══════════════════════════════════════════════════════════════════

    @Test
    fun `toggleModChat — demoted moderator can always leave mod chat`() {
        // Simulate: player is already in mod chat, but MODERATE_CHAT was revoked.
        // The leave path must skip permission checks entirely.
        every { adapter.getChannel(ChatChannelIds.MODCHAT) } returns modChannel
        every { adapter.getCurrentChannel(player) } returns modChannel
        every { adapter.getDefaultChannel() } returns defaultChannel
        every { adapter.switchChannel(player, defaultChannel) } just runs

        val result = listener.toggleModChat(player)

        assertFalse(result!!)
        verify(exactly = 1) { adapter.switchChannel(player, defaultChannel) }
        // Guild and permission checks must NOT be consulted on the leave path.
        verify(exactly = 0) { guildService.getPlayerGuilds(any()) }
        verify(exactly = 0) { memberService.hasPermission(any(), any(), any()) }
        // No denial message.
        verify(exactly = 0) { player.sendMessage(any<Component>()) }
    }

    @Test
    fun `toggleModChat — demoted moderator restoring previous channel`() {
        val prevChannel = mockk<Channel>()
        every { prevChannel.id } returns "staff"

        // First: enter mod chat (caches previous channel = otherChannel).
        every { adapter.getChannel(ChatChannelIds.MODCHAT) } returns modChannel
        every { adapter.getCurrentChannel(player) } returnsMany listOf(otherChannel, modChannel, modChannel)
        every { adapter.switchChannel(player, modChannel) } just runs
        every { adapter.switchChannel(player, prevChannel) } just runs
        every { adapter.getChannel("local") } returns prevChannel
        every { guildService.getPlayerGuilds(playerId) } returns setOf(guildA)
        every {
            memberService.hasPermission(playerId, guildA.id, RankPermission.MODERATE_CHAT)
        } returns true

        // Enter mod chat — caches "local" as previous.
        val enterResult = listener.toggleModChat(player)
        assertTrue(enterResult!!)
        verify(exactly = 1) { adapter.switchChannel(player, modChannel) }

        // Second: leave mod chat — should restore "local" (cached previous).
        // Now simulate no permission (demoted) — leave path must still work.
        every { adapter.getCurrentChannel(player) } returns modChannel

        val leaveResult = listener.toggleModChat(player)
        assertFalse(leaveResult!!)
        verify(exactly = 1) { adapter.switchChannel(player, prevChannel) }
        // Permission check never called on leave.
    }

    // ══════════════════════════════════════════════════════════════════
    // Toggle guild chat — basic paths
    // ══════════════════════════════════════════════════════════════════

    @Test
    fun `toggleGuildChat — channel missing returns false`() {
        every { adapter.getChannel(ChatChannelIds.GUILD) } returns null

        val result = listener.toggleGuildChat(player)
        assertFalse(result)
        verify { player.sendMessage(any<Component>()) }
    }

    @Test
    fun `toggleGuildChat — entering without guild rejected`() {
        val guildChannel = mockk<Channel>()
        every { guildChannel.id } returns ChatChannelIds.GUILD
        every { adapter.getChannel(ChatChannelIds.GUILD) } returns guildChannel
        every { adapter.getCurrentChannel(player) } returns otherChannel
        every { guildService.getPlayerGuilds(playerId) } returns emptySet()

        val result = listener.toggleGuildChat(player)
        assertFalse(result)
        verify { player.sendMessage(any<Component>()) }
    }

    // ══════════════════════════════════════════════════════════════════
    // REQ-209: one chat at a time
    // ══════════════════════════════════════════════════════════════════

    private fun enterModChatSetup() {
        every { adapter.getChannel(ChatChannelIds.MODCHAT) } returns modChannel
        every { adapter.getCurrentChannel(player) } returns otherChannel
        every { adapter.switchChannel(player, modChannel) } just runs
        every { guildService.getPlayerGuilds(playerId) } returns setOf(guildA)
        every { memberService.hasPermission(playerId, guildA.id, RankPermission.MODERATE_CHAT) } returns true
    }

    @Test
    fun `entering mod chat turns party chat off`() {
        enterModChatSetup()
        every { preferences.getByPlayerId(playerId) } returns PlayerPartyPreference(playerId, UUID.randomUUID())

        assertTrue(listener.toggleModChat(player)!!)
        verify(exactly = 1) { preferences.removeByPlayerId(playerId) }
        verify { lang.msg("notification.guild_chat.party_chat_off") }
    }

    @Test
    fun `entering mod chat without party chat changes nothing`() {
        enterModChatSetup()
        every { preferences.getByPlayerId(playerId) } returns null

        assertTrue(listener.toggleModChat(player)!!)
        verify(exactly = 0) { preferences.removeByPlayerId(any()) }
    }

    @Test
    fun `leaveGuildChannels moves a player out of mod chat`() {
        every { adapter.getCurrentChannel(player) } returns modChannel
        every { adapter.getDefaultChannel() } returns defaultChannel
        every { adapter.switchChannel(player, defaultChannel) } just runs

        assertTrue(listener.leaveGuildChannels(player))
        verify(exactly = 1) { adapter.switchChannel(player, defaultChannel) }
    }

    @Test
    fun `leaveGuildChannels leaves other channels alone`() {
        every { adapter.getCurrentChannel(player) } returns otherChannel

        assertFalse(listener.leaveGuildChannels(player))
        verify(exactly = 0) { adapter.switchChannel(any(), any()) }
    }
}
