package net.lumalyte.lg.interaction.commands.nexus

import com.mojang.brigadier.StringReader
import com.mojang.brigadier.arguments.StringArgumentType
import com.mojang.brigadier.context.CommandContext
import com.mojang.brigadier.suggestion.SuggestionsBuilder
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import io.papermc.paper.command.brigadier.CommandSourceStack
import net.lumalyte.lg.interaction.commands.GuildBanLookup
import net.lumalyte.lg.interaction.commands.GuildCommandHandlers
import net.lumalyte.lg.interaction.commands.GuildCommandCompletions
import org.bukkit.command.CommandSender
import org.bukkit.entity.Player
import org.junit.jupiter.api.Test
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.asCoroutineDispatcher
import java.util.UUID
import java.util.concurrent.Executor
import kotlin.test.assertEquals
import kotlin.test.assertFalse

/** REQ-NEXUS-CUTOVER-1: Nexus `/guild` suggestions reuse the shared ACF completion sources. */
class NexusGuildSuggestionsTest {
    private val completions = mockk<GuildCommandCompletions>()
    private val providers = nexusGuildSuggestionProviders(
        completions, Runnable::run, CoroutineScope(SupervisorJob()), Dispatchers.Unconfined,
    )

    @Test
    fun pendingInvitePolicyIsDeferredAndAClosedScopeReturnsNoSuggestions() {
        val id = UUID.randomUUID()
        val player = mockk<Player> { every { uniqueId } returns id }
        val source = mockk<CommandSourceStack> { every { sender } returns player }
        val ctx = mockk<CommandContext<CommandSourceStack>>().also { every { it.source } returns source }
        var policyCalled = false
        every { completions.snapshotPendingInvites(id) } returns {
            policyCalled = true
            listOf("Violet", "Amber")
        }
        var queued: Runnable? = null
        val queue = Executor { queued = it }
        val async = nexusGuildSuggestionProviders(
            completions, Runnable::run, CoroutineScope(SupervisorJob()), queue.asCoroutineDispatcher(),
        ).getValue(NexusGuildSuggestionKeys.PENDING_INVITES)
        val pending = async.getSuggestions(ctx, SuggestionsBuilder("vi", 0))
        assertFalse(policyCalled)
        assertFalse(pending.isDone)
        requireNotNull(queued).run()
        assertEquals(listOf("Violet"), pending.get().list.map { it.text })

        policyCalled = false
        val scope = CoroutineScope(SupervisorJob()).also { it.cancel() }
        val closed = nexusGuildSuggestionProviders(
            completions, Runnable::run, scope, Dispatchers.Unconfined,
        ).getValue(NexusGuildSuggestionKeys.PENDING_INVITES)
        assertEquals(0, closed.getSuggestions(ctx, SuggestionsBuilder("", 0)).get().list.size)
        assertFalse(policyCalled)
    }

    @Test
    fun banQueriesRunOnIoAndNamesResolveOnTheServerBeforePrefixFiltering() {
        val target = UUID.randomUUID()
        val player = mockk<Player>()
        val source = mockk<CommandSourceStack> { every { sender } returns player }
        val ctx = mockk<CommandContext<CommandSourceStack>>().also { every { it.source } returns source }
        val events = mutableListOf<String>()
        val io = ArrayDeque<Runnable>()
        val server = ArrayDeque<Runnable>()
        val scope = CoroutineScope(SupervisorJob())
        every { completions.snapshotBans(player) } returns GuildBanLookup(
            read = { events += "query"; listOf(target) },
            resolve = { ids -> events += "names"; assertEquals(listOf(target), ids); listOf("Alex", "Steve") },
        )
        val provider = nexusGuildSuggestionProviders(
            completions, Executor { server.add(it) }, scope, Executor { io.add(it) }.asCoroutineDispatcher(),
        ).getValue(NexusGuildSuggestionKeys.GUILD_BANS)

        val result = provider.getSuggestions(ctx, SuggestionsBuilder("g unban aL", 8))
        assertEquals(emptyList(), events)
        io.removeFirst().run()
        assertEquals(listOf("query"), events)
        assertFalse(result.isDone)
        server.removeFirst().run()
        assertEquals(listOf("Alex"), result.get().list.map { it.text })
        assertEquals(listOf("query", "names"), events)

        val late = provider.getSuggestions(ctx, SuggestionsBuilder("", 0))
        io.removeFirst().run()
        scope.cancel()
        server.removeFirst().run()
        assertEquals(emptyList(), late.get().list)
        assertEquals(listOf("query", "names", "query"), events)
    }

    private fun suggest(key: String, sender: CommandSender, typed: String = ""): Set<String> {
        val source = mockk<CommandSourceStack>().also { every { it.sender } returns sender }
        val context = mockk<CommandContext<CommandSourceStack>>().also { every { it.source } returns source }
        return providers.getValue(key).getSuggestions(context, SuggestionsBuilder(typed, 0)).get().list.map { it.text }.toSet()
    }

    @Test
    fun `home unlock permission alone cannot list home destinations through the shared literal`() {
        val player = mockk<Player>()
        every { player.hasPermission(any<String>()) } answers { firstArg<String>() == "lumaguilds.guild.sethome" }
        every { completions.accessibleHomes(player) } returns listOf("SecretBase")
        val dispatcher = guildDispatcher(mapOf(GuildCommandHandlers::class to mockk<GuildCommandHandlers>()), providers).dispatcher
        val source = mockk<CommandSourceStack> { every { sender } returns player }
        val parsed = dispatcher.parse("g home Se", source)
        assertEquals(emptyList(), dispatcher.getCompletionSuggestions(parsed).get().list.map { it.text })
        verify(exactly = 0) { completions.accessibleHomes(player) }
    }
    @Test
    fun `home unlock completion is scoped to sethome permission without exposing teleport completions`() {
        val player = mockk<Player>()
        every { player.hasPermission(any<String>()) } answers { firstArg<String>() == "lumaguilds.guild.sethome" }
        every { completions.accessibleHomes(player) } returns listOf("Secret Base", "Other Base")
        val dispatcher = guildDispatcher(mapOf(GuildCommandHandlers::class to mockk<GuildCommandHandlers>()), providers).dispatcher
        val source = mockk<CommandSourceStack> { every { sender } returns player }

        fun complete(command: String) = dispatcher.getCompletionSuggestions(dispatcher.parse(command, source))
            .get().list.map { it.text }

        assertEquals(listOf("Secret Base"), complete("g home unlock se"))
        assertEquals(emptyList(), complete("g home se"))
        verify(exactly = 1) { completions.accessibleHomes(player) }
    }

    @Test
    fun `home unlock provider never queries destinations with only teleport permission`() {
        val player = mockk<Player>()
        every { player.hasPermission(any<String>()) } answers { firstArg<String>() == "lumaguilds.guild.home" }
        every { completions.accessibleHomes(player) } returns listOf("Secret Base", "Other Base")
        val dispatcher = guildDispatcher(mapOf(GuildCommandHandlers::class to mockk<GuildCommandHandlers>()), providers).dispatcher
        val source = mockk<CommandSourceStack> { every { sender } returns player }

        fun complete(command: String) = dispatcher.getCompletionSuggestions(dispatcher.parse(command, source))
            .get().list.map { it.text }

        assertEquals(emptySet(), suggest(NexusGuildSuggestionKeys.HOME_UNLOCK_NAMES, player))
        verify(exactly = 0) { completions.accessibleHomes(player) }
        assertEquals(emptyList(), complete("g home unlock se"))
        assertEquals(emptyList(), complete("g home se"), "single-token home cannot parse a whitespace name")
        every { completions.accessibleHomes(player) } returns listOf("SecretBase")
        assertEquals(listOf("SecretBase"), complete("g home se"))
    }

    @Test
    fun `selected punctuation names round trip through advertised parser and preserve the next argument`() {
        val player = mockk<Player> { every { hasPermission(any<String>()) } returns true }
        val source = mockk<CommandSourceStack> { every { sender } returns player }
        val names = listOf("O'Brien", "A&B", "'Brien", "Iron-Wolves", "Two Words")
        every { completions.guilds() } returns names
        every { completions.allyGuilds(player) } returns names
        every { completions.accessibleHomes(player) } returns names
        every { completions.setHomeNames(player) } returns names
        val handlers = mockk<GuildCommandHandlers>(relaxed = true)
        val dispatcher = guildDispatcher(mapOf(GuildCommandHandlers::class to handlers), providers).dispatcher

        fun complete(input: String) =
            dispatcher.getCompletionSuggestions(dispatcher.parse(input, source)).get().list
        for ((route, suffix) in mapOf("truce" to "7", "allyhome" to "2", "home" to "confirm", "sethome" to "confirm")) {
            for (name in names.dropLast(1)) {
                val prefix = "g $route "
                val input = prefix + name.first()
                val selected = complete(input).single { it.text == StringArgumentType.escapeIfRequired(name) }.apply(input)
                val reader = StringReader(selected.removePrefix(prefix))
                assertEquals(name, StringArgumentType.string().parse(reader))
                assertFalse(reader.canRead())
                assertEquals(1, dispatcher.execute("$selected $suffix", source))
                when (route) {
                    "truce" -> verify { handlers.onTruce(player, name, 7) }
                    "allyhome" -> verify { handlers.onAllyHome(player, name, "2") }
                    "home" -> verify { handlers.onHome(player, name, "confirm") }
                    "sethome" -> verify { handlers.onSetHome(player, name, "confirm") }
                }
            }
            assertEquals(listOf("\"O'Brien\""), complete("g $route \"o").map { it.text })
            assertEquals(emptyList(), complete("g $route Two").map { it.text })
        }
        // Greedy routes already accept these names without quotes; introducing quotes would change the lookup value.
        assertEquals(listOf("O'Brien"), complete("g join O").map { it.text })
        assertEquals(listOf("Two Words"), complete("g join Tw").map { it.text })
    }

    @Test
    fun escapedNativePrefixStillCompletesTheExactHomeKey() {
        val player = mockk<Player> { every { hasPermission(any<String>()) } returns true }
        val names = listOf("Hill\\Camp", "Hill\"Camp")
        every { completions.setHomeNames(player) } returns names
        every { completions.accessibleHomes(player) } returns names
        val handlers = mockk<GuildCommandHandlers>(relaxed = true)
        val dispatcher = guildDispatcher(mapOf(GuildCommandHandlers::class to handlers), providers).dispatcher
        val source = mockk<CommandSourceStack> { every { sender } returns player }
        for (name in names) for (route in listOf("home", "sethome")) {
            val encoded = StringArgumentType.escapeIfRequired(name)
            val input = "g $route " + encoded.substringBefore("Camp")
            val picked = dispatcher.getCompletionSuggestions(dispatcher.parse(input, source)).get().list.single()
            assertEquals(encoded, picked.text)
            assertEquals(1, dispatcher.execute(picked.apply(input) + " confirm", source))
            if (route == "home") verify { handlers.onHome(player, name, "confirm") }
            else verify { handlers.onSetHome(player, name, "confirm") }
        }
    }

    @Test
    fun configuredModerationPrefixKeepsSingleTargetsAndGreedyMemberCompletionsDistinct() {
        val player = mockk<Player> { every { hasPermission(any<String>()) } returns true }
        val names = listOf(".Alex", "*Alex", "#NotConfigured")
        every { completions.guildMembers(player) } returns names
        every { completions.snapshotBans(player) } returns GuildBanLookup({ emptyList() }, { names })
        val scoped = nexusGuildSuggestionProviders(
            completions, Runnable::run, CoroutineScope(SupervisorJob()), Dispatchers.Unconfined, { "*" },
        )
        val handlers = mockk<GuildCommandHandlers>(relaxed = true)
        val definitions = guildRootDefinitions()
        registerModerationPlayerNameArgument { "*" }
        try {
            val dispatcher = registerCommandDefinitions(definitions, mapOf(GuildCommandHandlers::class to handlers), scoped).dispatcher
            val source = mockk<CommandSourceStack> { every { sender } returns player }
            for (route in listOf("ban", "unban")) {
                val input = "g $route *"
                val picked = dispatcher.getCompletionSuggestions(dispatcher.parse(input, source)).get().list.single()
                assertEquals("\"*Alex\"", picked.text)
                assertEquals(1, dispatcher.execute(picked.apply(input), source))
                assertEquals(1, dispatcher.execute("g $route *Alex", source))
                kotlin.test.assertFailsWith<com.mojang.brigadier.exceptions.CommandSyntaxException> {
                    dispatcher.execute("g $route #NotConfigured", source)
                }
            }
            verify(exactly = 2) { handlers.onBan(player, "*Alex", null) }
            verify(exactly = 2) { handlers.onUnban(player, "*Alex") }
            assertEquals(1, dispatcher.execute("g ban *Alex confirm", source))
            verify { handlers.onBan(player, "*Alex", "confirm") }
            assertEquals(listOf("*Alex"), dispatcher.getCompletionSuggestions(dispatcher.parse("g kick *", source)).get().list.map { it.text })
        } finally {
            registerModerationPlayerNameArgument()
        }
    }

    @Test
    fun `provider map covers exactly the keys referenced by guild routes`() {
        val referenced = guildRootDefinitions().flatMap { d -> d.subcommands.flatMap { it.suggestions.values } }.toSet()
        assertEquals(referenced, providers.keys)
        assertEquals(NexusGuildCommandParityTest.suggestionKeys.toSet(), providers.keys)
    }

    @Test
    fun `player scoped sources use the executing player and filter by typed prefix ignoring case`() {
        val player = mockk<Player>()
        every { completions.guildMembers(player) } returns listOf("Alex", "alfred", "Steve")
        assertEquals(setOf("Alex", "alfred"), suggest(NexusGuildSuggestionKeys.GUILD_MEMBERS, player, "AL"))
        verify(exactly = 1) { completions.guildMembers(player) }
    }

    @Test
    fun `player scoped sources are empty for console like ACF null player`() {
        val console = mockk<CommandSender>()
        listOf(
            NexusGuildSuggestionKeys.GUILD_MEMBERS, NexusGuildSuggestionKeys.PENDING_INVITES,
            NexusGuildSuggestionKeys.GUILD_BANS,
            NexusGuildSuggestionKeys.ALLY_GUILDS, NexusGuildSuggestionKeys.GUILD_HOMES,
            NexusGuildSuggestionKeys.GUILD_ACCESSIBLE_HOMES, NexusGuildSuggestionKeys.HOME_UNLOCK_NAMES,
            NexusGuildSuggestionKeys.UNLOCKED_EMOJIS,
        ).forEach { assertEquals(emptySet(), suggest(it, console), it) }
    }

    @Test
    fun `recent guild completions preserve scoped names and fixed choices`() {
        val player = mockk<Player>()
        every { completions.setHomeNames(player) } returns listOf("EastGate", "<name>")
        assertEquals(setOf("EastGate"), suggest(NexusGuildSuggestionKeys.SET_HOME_NAMES, player, "ea"))
        assertEquals(setOf("confirm"), suggest(NexusGuildSuggestionKeys.CONFIRM, player, "c"))
        assertEquals(setOf("1", "2"), suggest(NexusGuildSuggestionKeys.ALLY_SLOTS, player))
        assertEquals(setOf("2"), suggest(NexusGuildSuggestionKeys.SECOND_VAULT, player))
        assertEquals(
            net.lumalyte.lg.interaction.help.HelpTopics.all.map { it.slug }.toSet(),
            suggest(NexusGuildSuggestionKeys.HELP_TOPICS, player),
        )
    }

    @Test
    fun `help topics are offered through the public g alias`() {
        val player = mockk<Player>()
        every { player.hasPermission(any<String>()) } answers { firstArg<String>() == "lumaguilds.guild.help" }
        val dispatcher = guildDispatcher(mapOf(GuildCommandHandlers::class to mockk<GuildCommandHandlers>()), providers).dispatcher
        val source = mockk<CommandSourceStack> { every { sender } returns player }
        val parsed = dispatcher.parse("g help VA", source)
        assertEquals(listOf("vault"), dispatcher.getCompletionSuggestions(parsed).get().list.map { it.text })
    }

    @Test
    fun `global and static sources match ACF values`() {
        val player = mockk<Player>()
        every { completions.guilds() } returns listOf("Iron Order", "Knights")
        every { completions.allPlayers() } returns listOf("Steve")
        every { completions.guildsOrPlayers() } returns listOf("Iron Order", "Steve")
        every { completions.visiblePlayers(player) } returns listOf("Alex")
        assertEquals(setOf("Iron Order"), suggest(NexusGuildSuggestionKeys.GUILDS, player, "i"))
        assertEquals(setOf("Steve"), suggest(NexusGuildSuggestionKeys.ALL_PLAYERS, player))
        assertEquals(setOf("Iron Order", "Steve"), suggest(NexusGuildSuggestionKeys.GUILDS_OR_PLAYERS, player))
        assertEquals(setOf("Alex"), suggest(NexusGuildSuggestionKeys.PLAYERS, player))
        assertEquals(setOf("off"), suggest(NexusGuildSuggestionKeys.ON_OFF, player, "of"))
        assertEquals(setOf("on", "off", "toggle"), suggest(NexusGuildSuggestionKeys.ON_OFF_TOGGLE, player))
    }
}
