package net.lumalyte.lg.interaction.commands.nexus

import com.mojang.brigadier.context.CommandContext
import com.mojang.brigadier.suggestion.SuggestionsBuilder
import io.mockk.every
import io.mockk.mockk
import io.papermc.paper.command.brigadier.CommandSourceStack
import net.badgersmc.nexus.i18n.LangService
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer
import net.lumalyte.lg.application.persistence.PartyRepository
import net.lumalyte.lg.application.persistence.PlayerPartyPreferenceRepository
import net.lumalyte.lg.application.services.ChatService
import net.lumalyte.lg.application.services.ConfigService
import net.lumalyte.lg.application.services.GuildService
import net.lumalyte.lg.application.services.MemberService
import net.lumalyte.lg.application.services.PartyService
import net.lumalyte.lg.config.MainConfig
import net.lumalyte.lg.domain.entities.Guild
import net.lumalyte.lg.domain.entities.Member
import net.lumalyte.lg.domain.entities.Party
import net.lumalyte.lg.domain.entities.PlayerPartyPreference
import net.lumalyte.lg.domain.values.ChatChannel
import net.lumalyte.lg.domain.values.ChatVisibilitySettings
import net.lumalyte.lg.interaction.commands.PartyChatCommandDependencies
import net.lumalyte.lg.interaction.commands.PartyChatHandler
import org.bukkit.command.CommandSender
import org.bukkit.entity.Player
import org.junit.jupiter.api.Test
import java.time.Instant
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Current main party-chat behavior through the real Nexus Brigadier tree. */
class NexusPartyChatCommandParityTest {

    private data class Transcript(
        val messages: List<String>,
        val preference: UUID?,
        val routed: List<String>,
        val visibilityToggles: Int,
    )

    private class Fixture(partiesEnabled: Boolean) {
        val sent = mutableListOf<String>()
        val routed = mutableListOf<String>()
        var toggles = 0
        var partyVisible = true
        val guild = Guild(id = GUILD_ID, name = "Guild", createdAt = EPOCH)
        var guilds: Set<Guild> = setOf(guild)
        var parties: Set<Party> = emptySet()
        var routeSucceeds = true
        var onlineMembers: Set<UUID> = emptySet()
        var rankId: UUID? = null

        val player = mockk<Player>(relaxed = true).also { player ->
            every { player.uniqueId } returns PLAYER_ID
            every { player.sendMessage(any<Component>()) } answers {
                sent += PlainTextComponentSerializer.plainText().serialize(firstArg<Component>())
            }
        }
        private val lang = mockk<LangService>().also { lang ->
            every { lang.msg(any(), *anyVararg()) } answers {
                val placeholders = args.drop(1).flatMap { (it as? Array<*>)?.toList() ?: listOf(it) }
                Component.text(if (placeholders.isEmpty()) firstArg<String>() else "${firstArg<String>()}$placeholders")
            }
            every { lang.raw(any()) } answers { "raw:${firstArg<String>()}" }
        }
        private val chatService = mockk<ChatService>().also { chat ->
            every { chat.routePartyMessage(PLAYER_ID, any(), any()) } answers {
                assertTrue(parties.any { it.id == secondArg<UUID>() })
                routed += thirdArg<String>()
                routeSucceeds
            }
            every { chat.getVisibilitySettings(PLAYER_ID) } answers {
                ChatVisibilitySettings(PLAYER_ID, partyChatVisible = partyVisible)
            }
            every { chat.toggleChatVisibility(PLAYER_ID, ChatChannel.PARTY) } answers {
                toggles++
                partyVisible = !partyVisible
                partyVisible
            }
        }
        private val partyService = mockk<PartyService>().also { service ->
            every { service.getActivePartiesForGuild(any()) } answers {
                parties.filter { it.includesGuild(firstArg()) && it.isActive() }.toSet()
            }
            every { service.getOnlinePartyMembers(any()) } answers { onlineMembers }
        }
        private val guildService = mockk<GuildService>().also { service ->
            every { service.getPlayerGuilds(PLAYER_ID) } answers { guilds }
        }
        private val memberService = mockk<MemberService>().also { service ->
            every { service.getMember(PLAYER_ID, any()) } answers {
                rankId?.let { Member(PLAYER_ID, secondArg(), it, EPOCH) }
            }
        }
        private val partyRepository = mockk<PartyRepository>().also { repository ->
            every { repository.getById(any()) } answers { parties.find { it.id == firstArg<UUID>() } }
        }
        val preferences = FakePreferences()
        private val configService = mockk<ConfigService>().also { config ->
            every { config.loadConfig() } returns MainConfig(partiesEnabled = partiesEnabled)
        }

        val dependencies = PartyChatCommandDependencies(
            lang = lazyOf(lang),
            chatService = lazyOf(chatService),
            partyService = lazyOf(partyService),
            guildService = lazyOf(guildService),
            memberService = lazyOf(memberService),
            partyRepository = lazyOf(partyRepository),
            preferenceRepository = lazyOf(preferences),
            configService = lazyOf(configService),
            guildChatListener = lazyOf(mockk(relaxed = true)),
        )

        fun party(
            name: String?,
            banned: Boolean = false,
            muted: Boolean = false,
            restrictedTo: UUID? = null,
        ): Party = Party(
            id = UUID.nameUUIDFromBytes("party:$name".toByteArray()),
            name = name,
            guildIds = setOf(GUILD_ID, LEADER_ID),
            leaderId = LEADER_ID,
            createdAt = EPOCH,
            restrictedRoles = restrictedTo?.let(::setOf),
            mutedPlayers = if (muted) mapOf(PLAYER_ID to null) else emptyMap(),
            bannedPlayers = if (banned) setOf(PLAYER_ID) else emptySet(),
        ).also { parties = parties + it }

        fun prefer(party: Party) {
            preferences.stored[PLAYER_ID] = PlayerPartyPreference(PLAYER_ID, party.id, EPOCH)
        }

        fun transcript() = Transcript(sent.toList(), preferences.stored[PLAYER_ID]?.partyId, routed.toList(), toggles)
    }

    private class FakePreferences : PlayerPartyPreferenceRepository {
        val stored = mutableMapOf<UUID, PlayerPartyPreference>()
        var saveSucceeds = true
        var removeSucceeds = true

        override fun getByPlayerId(playerId: UUID) = stored[playerId]
        override fun save(preference: PlayerPartyPreference): Boolean {
            if (saveSucceeds) stored[preference.playerId] = preference
            return saveSucceeds
        }
        override fun removeByPlayerId(playerId: UUID): Boolean {
            if (removeSucceeds) stored.remove(playerId)
            return removeSucceeds
        }
        override fun getAll() = stored.values.toSet()
        override fun removeInvalidPreferences(validPartyIds: Set<UUID>) = 0
    }

    private fun Fixture.dispatcher(allowed: Boolean = true): Pair<com.mojang.brigadier.CommandDispatcher<CommandSourceStack>, CommandSourceStack> {
        val handler = PartyChatHandler(dependencies)
        val dispatcher = commandDispatcher(
            setOf("pc"),
            mapOf(PartyChatHandler::class to handler),
            mapOf(NexusPartyChatSuggestions.KEY to NexusPartyChatSuggestions.provider { handler }),
        ).dispatcher
        val source = mockk<CommandSourceStack>()
        every { source.sender } returns player
        every { source.executor } returns player
        every { player.hasPermission("lumaguilds.partychat") } returns allowed
        return dispatcher to source
    }

    @Test
    fun aliasesToggleAndSendGreedyMessagesWithoutSelectingPartyByName() {
        val fixture = Fixture(true)
        val actual = fixture.party("Raid")
        val (dispatcher, source) = fixture.dispatcher()
        assertEquals(1, dispatcher.execute("pc", source))
        assertEquals(actual.id, fixture.transcript().preference)
        assertEquals(1, dispatcher.execute("pchat Raid assemble now", source))
        assertEquals(listOf("Raid assemble now"), fixture.transcript().routed)
        assertEquals(1, dispatcher.execute("partychat switch global", source))
        assertEquals(null, fixture.transcript().preference)
    }

    @Test
    fun actionWordsAtTheStartOfOneOffMessagesAreDeliveredAsText() {
        val fixture = Fixture(true)
        fixture.party("Guard")
        val (dispatcher, source) = fixture.dispatcher()
        val messages = listOf("help me carry this", "clear the path", "toggle that lever")
        for (message in messages) assertEquals(1, dispatcher.execute("pc $message", source))
        assertEquals(messages, fixture.routed)
        assertEquals(null, fixture.transcript().preference)
    }

    @Test
    fun standaloneHelpHonorsDisabledParties() {
        val fixture = Fixture(false)
        val (dispatcher, source) = fixture.dispatcher()
        assertEquals(1, dispatcher.execute("pc help", source))
        assertEquals(
            listOf("command.migrated.party_chat.checkpartiesenabled.parties_are_disabled_on_this_server"),
            fixture.sent,
        )
    }

    @Test
    fun oneOffMessageDoesNotEnablePersistentPartyChat() {
        val fixture = Fixture(true)
        fixture.party("Guard")
        val (dispatcher, source) = fixture.dispatcher()
        dispatcher.execute("pc move to spawn", source)
        assertEquals(listOf("move to spawn"), fixture.transcript().routed)
        assertEquals(null, fixture.transcript().preference)
    }

    @Test
    fun muteClearsPreferenceAndTurningOnRestoresVisibility() {
        val fixture = Fixture(true)
        val party = fixture.party("Guard")
        fixture.prefer(party)
        val (dispatcher, source) = fixture.dispatcher()
        dispatcher.execute("pc mute", source)
        assertEquals(null, fixture.transcript().preference)
        assertTrue(!fixture.partyVisible)
        dispatcher.execute("pc on", source)
        assertEquals(party.id, fixture.transcript().preference)
        assertTrue(fixture.partyVisible)
    }

    @Test
    fun disabledPartyAndBannedMemberCannotSend() {
        for ((enabled, banned) in listOf(false to false, true to true)) {
            val fixture = Fixture(enabled)
            fixture.party("Guard", banned = banned)
            val (dispatcher, source) = fixture.dispatcher()
            dispatcher.execute("pc move to spawn", source)
            assertTrue(fixture.routed.isEmpty())
            assertTrue(fixture.sent.isNotEmpty())
        }
    }

    @Test
    fun switchCompletionReplacesOnlyTheTargetAndUsesThePlayersCurrentSharedParties() {
        val fixture = Fixture(true)
        val visible = fixture.party("Raid")
        val other = visible.copy(id = UUID.randomUUID(), name = "Raid elsewhere", guildIds = setOf(LEADER_ID))
        val internal = visible.copy(id = UUID.randomUUID(), name = "Raid internal", guildIds = setOf(GUILD_ID))
        fixture.parties = setOf(visible, internal, other)
        val (dispatcher, source) = fixture.dispatcher()
        val input = "pc switch Ra"
        val result = dispatcher.getCompletionSuggestions(dispatcher.parse(input, source)).get().list.single()
        assertEquals("Raid", result.text)
        assertEquals(input.indexOf("Ra"), result.range.start)
        assertEquals(input.length, result.range.end)
        assertEquals("pc switch Raid", result.apply(input))
        val global = "partychat switch gl"
        val globalResult = dispatcher.getCompletionSuggestions(dispatcher.parse(global, source)).get().list.single()
        assertEquals("partychat switch global", globalResult.apply(global))
    }

    @Test
    fun deniedSenderCannotDispatchOrGetSuggestions() {
        val fixture = Fixture(true)
        fixture.party("Guard")
        val (dispatcher, source) = fixture.dispatcher(false)
        val parsed = dispatcher.parse("pc o", source)
        assertTrue(dispatcher.getCompletionSuggestions(parsed).get().list.isEmpty())
        kotlin.test.assertFailsWith<com.mojang.brigadier.exceptions.CommandSyntaxException> {
            dispatcher.execute("pc on", source)
        }
        assertEquals(null, fixture.transcript().preference)
    }

    private companion object {
        val PLAYER_ID: UUID = UUID.nameUUIDFromBytes("player".toByteArray())
        val GUILD_ID: UUID = UUID.nameUUIDFromBytes("guild".toByteArray())
        val LEADER_ID: UUID = UUID.nameUUIDFromBytes("leader".toByteArray())
        val EPOCH: Instant = Instant.parse("2026-01-01T00:00:00Z")
    }
}
