package net.lumalyte.lg.interaction.commands

import com.mojang.brigadier.suggestion.SuggestionProvider
import io.mockk.every
import io.mockk.mockk
import io.papermc.paper.command.brigadier.CommandSourceStack
import net.badgersmc.nexus.i18n.LangHost
import net.badgersmc.nexus.i18n.LangService
import net.badgersmc.nexus.i18n.Locale
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.TextComponent
import net.kyori.adventure.text.format.NamedTextColor
import net.kyori.adventure.text.event.ClickEvent
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer
import net.lumalyte.lg.application.persistence.MembershipHistoryRepository
import net.lumalyte.lg.application.services.BankService
import net.lumalyte.lg.application.services.ConfigService
import net.lumalyte.lg.application.services.GuildService
import net.lumalyte.lg.application.services.GuildHomeActivationService
import net.lumalyte.lg.application.services.HomeActivationCostResult
import net.lumalyte.lg.application.services.MemberService
import net.lumalyte.lg.application.services.VaultBackupService
import net.lumalyte.lg.domain.entities.DepartureReason
import net.lumalyte.lg.domain.entities.Guild
import net.lumalyte.lg.domain.entities.GuildHome
import net.lumalyte.lg.domain.entities.GuildHomes
import net.lumalyte.lg.domain.entities.Member
import net.lumalyte.lg.domain.entities.MembershipHistory
import net.lumalyte.lg.domain.entities.RankPermission
import net.lumalyte.lg.config.MainConfig
import net.lumalyte.lg.domain.values.Position3D
import net.lumalyte.lg.infrastructure.i18n.LumaGuildsLang
import net.lumalyte.lg.infrastructure.i18n.LocaleSourceScanner
import net.lumalyte.lg.interaction.commands.admin.BankCreditCommand
import net.lumalyte.lg.interaction.commands.admin.VaultRollbackCommand
import net.lumalyte.lg.interaction.commands.nexus.NexusGuildCommandParityTest
import net.lumalyte.lg.interaction.commands.nexus.guildDispatcher
import net.lumalyte.lg.interaction.testListenerGuildCommandDependencies
import net.lumalyte.lg.utils.GuildHomeSafety
import org.bukkit.command.Command
import org.bukkit.Location
import org.bukkit.Material
import org.bukkit.plugin.Plugin
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.dsl.module
import org.mockbukkit.mockbukkit.MockBukkit
import org.mockbukkit.mockbukkit.ServerMock
import org.mockbukkit.mockbukkit.command.MessageTarget
import org.mockbukkit.mockbukkit.entity.PlayerMock
import java.io.File
import java.nio.file.Path
import java.time.Instant
import java.util.UUID

class CommandLocalizationTest {

    @TempDir
    lateinit var dataFolder: Path

    private lateinit var server: ServerMock
    private lateinit var player: PlayerMock
    private lateinit var permissionPlugin: Plugin
    private lateinit var command: Command
    private lateinit var bankService: BankService
    private lateinit var guildService: GuildService
    private lateinit var homeActivationService: GuildHomeActivationService
    private lateinit var memberService: MemberService
    private lateinit var configService: ConfigService
    private lateinit var lang: LangService

    private val plainText = PlainTextComponentSerializer.plainText()

    @BeforeEach
    fun setUp() {
        server = MockBukkit.mock()
        player = server.addPlayer("Ada")
        permissionPlugin = mockk(relaxed = true) {
            every { isEnabled } returns true
        }
        command = mockk(relaxed = true)
        bankService = mockk(relaxed = true)
        guildService = mockk(relaxed = true)
        homeActivationService = mockk {
            every { isActive(any(), any()) } returns true
            every { persistLocation(any(), any(), any(), any(), any(), any(), any()) } answers {
                val persist = arg<() -> Boolean>(6)
                if (persist()) HomeActivationCostResult.Applied(0)
                else HomeActivationCostResult.ActivationFailed(compensated = true)
            }
        }
        memberService = mockk(relaxed = true)
        configService = mockk(relaxed = true) {
            every { loadConfig() } returns MainConfig()
        }
        lang = LangService(
            object : LangHost {
                override val dataFolder: File = this@CommandLocalizationTest.dataFolder.toFile()
                override val resourceClassLoader: ClassLoader = LumaGuildsLang::class.java.classLoader
            },
            Locale("en_US"),
            LumaGuildsLang::class.java,
        )
        stopKoin()
        startKoin {
            modules(module {
                single { lang }
                single { guildService }
                single { homeActivationService }
                single { memberService }
                single { bankService }
                single { configService }
            })
        }
    }

    @AfterEach
    fun tearDown() {
        stopKoin()
        MockBukkit.unmock()
    }

    @Test
    fun `permission denial renders localized plain text`() {
        BankCreditCommand(bankService,
            lang = lazy { org.koin.core.context.GlobalContext.get().get<net.badgersmc.nexus.i18n.LangService>() },
        ).onCommand(player, command, "bankcredit", emptyArray())

        assertEquals(
            "You don't have permission to use this command",
            localized("admin.common.no_permission"),
        )
        assertEquals(
            listOf("You don't have permission to use this command"),
            player.renderedMessages(),
        )
    }

    @Test
    fun `player-only denial renders localized plain text`() {
        val backups = mockk<VaultBackupService>(relaxed = true)

        VaultRollbackCommand(guildService, backups,
            lang = lazy { org.koin.core.context.GlobalContext.get().get<net.badgersmc.nexus.i18n.LangService>() },
        )
            .onCommand(server.consoleSender, command, "vaultrollback", emptyArray())

        assertEquals(
            "This command can only be used by players",
            localized("admin.common.player_only"),
        )
        assertEquals(
            listOf("This command can only be used by players"),
            server.consoleSender.renderedMessages(),
        )
    }

    @Test fun `progression shortcut opens source details for own guild`() {
        val guild = guild("Test")
        every { guildService.getPlayerGuilds(player.uniqueId) } returns setOf(guild)
        val factory = mockk<net.lumalyte.lg.interaction.menus.MenuFactory>()
        val screen = mockk<net.lumalyte.lg.interaction.menus.Menu>(relaxed = true)
        every { factory.createGuildProgressionMenu(any(), player, guild, true) } returns screen
        org.koin.core.context.loadKoinModules(module { single { factory } })
        GuildCommandHandlers(net.lumalyte.lg.interaction.testListenerGuildCommandDependencies()).onProgression(player)
        io.mockk.verify(exactly = 1) { screen.open() }
    }

    @Test fun `progression shortcut denies guildless players`() {
        every { guildService.getPlayerGuilds(player.uniqueId) } returns emptySet()
        GuildCommandHandlers(net.lumalyte.lg.interaction.testListenerGuildCommandDependencies()).onProgression(player)
        assertEquals(listOf(localized("command.migrated.guild.rename.you_are_not_in_a_guild")), player.renderedMessages())
    }

    @Test
    fun `guild history distinguishes past bans and kicks without exposing management notes`() {
        val guild = guild("Starlight")
        val target = server.addPlayer("Bea")
        val history = mockk<MembershipHistoryRepository>()
        val kicked = MembershipHistory(
            UUID.randomUUID(), target.uniqueId, guild.id, Instant.EPOCH, Instant.EPOCH.plusSeconds(60), DepartureReason.KICKED,
        )
        val banned = kicked.copy(
            id = UUID.randomUUID(), joinedAt = Instant.EPOCH.plusSeconds(90),
            departedAt = Instant.EPOCH.plusSeconds(120), departureReason = DepartureReason.BANNED,
        )
        every { history.getByPlayer(target.uniqueId) } returns listOf(kicked, banned)
        every { guildService.getGuild(guild.id) } returns guild
        player.addAttachment(permissionPlugin, "lumaguilds.guild.history", true)
        val dispatch = historyDispatcher(history)

        assertEquals(1, dispatch("g history Bea"))

        val rows = player.renderedMessages().filter { guild.name in it }
        assertEquals(listOf("Kicked", "Banned"), rows.map { it.substringAfterLast(' ') })
        io.mockk.verify(exactly = 0) { history.notes(any(), any()) }
        io.mockk.verify(exactly = 0) { history.removedBy(any(), any()) }
    }

    @Test
    fun `roster notes require current membership and member management on every dispatch`() {
        val guild = guild("Starlight")
        val stint = UUID.randomUUID()
        val history = mockk<MembershipHistoryRepository>()
        val member = Member(player.uniqueId, guild.id, UUID.randomUUID(), Instant.EPOCH)
        every { guildService.getPlayerGuilds(player.uniqueId) } returns setOf(guild)
        every { memberService.getMember(player.uniqueId, guild.id) } returns member
        every { memberService.hasPermission(player.uniqueId, guild.id, RankPermission.MANAGE_MEMBERS) } returns true
        every { history.note(guild.id, stint, player.uniqueId, "Reviewed by manager") } returns true
        val dispatch = historyDispatcher(history)

        assertEquals(1, dispatch("guild rosternote $stint Reviewed by manager"))
        every { memberService.hasPermission(player.uniqueId, guild.id, RankPermission.MANAGE_MEMBERS) } returns false
        assertEquals(1, dispatch("g rosternote $stint After demotion"))
        every { memberService.hasPermission(player.uniqueId, guild.id, RankPermission.MANAGE_MEMBERS) } returns true
        every { memberService.getMember(player.uniqueId, guild.id) } returns null
        assertEquals(1, dispatch("g rosternote $stint After leaving"))

        io.mockk.verify(exactly = 1) { history.note(guild.id, stint, player.uniqueId, "Reviewed by manager") }
        io.mockk.verify(exactly = 1) { history.note(any(), any(), any(), any()) }
    }

    private fun historyDispatcher(history: MembershipHistoryRepository): (String) -> Int {
        val handlers = GuildCommandHandlers(testListenerGuildCommandDependencies().copy(historyRepository = lazyOf(history)))
        val suggestions = NexusGuildCommandParityTest.suggestionKeys.associateWith {
            SuggestionProvider<CommandSourceStack> { _, builder -> builder.buildFuture() }
        }
        val dispatcher = guildDispatcher(mapOf(GuildCommandHandlers::class to handlers), suggestions).dispatcher
        val source = mockk<CommandSourceStack> { every { sender } returns player }
        return { dispatcher.execute(it, source) }
    }

    @Test
    fun `successful guild balance action renders guild and balance replacements`() {
        val guild = guild("Starlight")
        every { guildService.getPlayerGuilds(player.uniqueId) } returns setOf(guild)
        every { bankService.getBalance(guild.id) } returns 12_345

        net.lumalyte.lg.interaction.testListenerGuildCommand().onBalance(player, null)

        assertEquals(
            "[LumaGuilds] Starlight's balance: $12,345",
            localized(
                "command.guild.balance.success",
                "guild" to guild.name,
                "balance" to "12,345",
            ),
        )
        assertEquals(
            listOf("[LumaGuilds] Starlight's balance: $12,345"),
            player.renderedMessages(),
        )
    }

    @Test
    fun `bank failure renders localized failure feedback`() {
        player.addAttachment(permissionPlugin, "lumaguilds.admin.bank.credit", true)
        val target = server.addPlayer("Grace")
        every { bankService.depositPlayer(target.uniqueId, 75, any()) } returns false

        BankCreditCommand(bankService,
            lang = lazy { org.koin.core.context.GlobalContext.get().get<net.badgersmc.nexus.i18n.LangService>() },
        )
            .onCommand(player, command, "bankcredit", arrayOf(target.name, "75"))

        assertEquals(
            "✗ Failed to credit player",
            localized("admin.bank_credit.failure"),
        )
        assertEquals(
            listOf(
                "Crediting 75 coins to Grace...",
                "✗ Failed to credit player",
                "Check server logs for details (Vault economy may be unavailable)",
            ),
            player.renderedMessages(),
        )
    }

    @Test
    fun `war permission failure renders localized feedback`() {
        val guild = guild("Starlight")
        every { guildService.getPlayerGuilds(player.uniqueId) } returns setOf(guild)
        every {
            memberService.hasPermission(player.uniqueId, guild.id, RankPermission.DECLARE_WAR)
        } returns false

        net.lumalyte.lg.interaction.testListenerGuildCommand().onWar(player)

        assertEquals(
            "You don't have permission to manage wars for your guild.",
            localized("command.guild.war.no_permission"),
        )
        assertEquals(
            listOf(
                "You don't have permission to manage wars for your guild.",
                "You need the DECLARE_WAR permission to access war management.",
            ),
            player.renderedMessages(),
        )
    }

    @Test
    fun `successful admin result renders amount player and balance replacements`() {
        player.addAttachment(permissionPlugin, "lumaguilds.admin.bank.credit", true)
        val target = server.addPlayer("Grace")
        every { bankService.depositPlayer(target.uniqueId, 75, any()) } returns true
        every { bankService.getPlayerBalance(target.uniqueId) } returns 1_250

        BankCreditCommand(bankService,
            lang = lazy { org.koin.core.context.GlobalContext.get().get<net.badgersmc.nexus.i18n.LangService>() },
        )
            .onCommand(player, command, "bankcredit", arrayOf(target.name, "75"))

        assertEquals(
            "✓ Successfully credited 75 coins to Grace",
            localized(
                "admin.bank_credit.success",
                "amount" to 75,
                "player" to target.name,
            ),
        )
        assertEquals(
            listOf(
                "Crediting 75 coins to Grace...",
                "✓ Successfully credited 75 coins to Grace",
                "New balance: 1250 coins",
            ),
            player.renderedMessages(),
        )
        assertEquals(
            listOf("✓ You have been credited 75 coins by an administrator"),
            target.renderedMessages(),
        )
    }

    @Test
    fun `unknown help topic keeps the localized help command clickable`() {
        net.lumalyte.lg.interaction.testListenerGuildCommand().onHelp(player, "missing")

        val message = requireNotNull(player.nextComponentMessage())
        assertEquals(
            "/g help",
            message.findRunCommandClick("/g help")?.clickEvent()?.textValue(),
        )
    }

    @Test
    fun `unknown help topic renders hostile MiniMessage literally without attacker event`() {
        val hostileTopic = "<click:run_command:'/op Ada'>pwn</click>"

        net.lumalyte.lg.interaction.testListenerGuildCommand().onHelp(player, hostileTopic)

        val message = requireNotNull(player.nextComponentMessage())
        assertEquals(true, hostileTopic in plainText.serialize(message))
        assertEquals(null, message.findRunCommandClick("/op Ada"))
        assertEquals(
            "/g help",
            message.findRunCommandClick("/g help")?.clickEvent()?.textValue(),
        )
    }

    @Test
    fun `unsafe home feedback translates typed safety issue and confirmation`() {
        val allowed = net.lumalyte.lg.interaction.testListenerGuildCommand().checkHomeSafety(
            player,
            Location(null, 0.0, 64.0, 0.0),
            "/guild home confirm",
        )

        assertEquals(false, allowed)
        assertEquals(
            listOf(
                "[Warning] That home looks unsafe: Invalid world or location.",
                "Type /guild home confirm within 10s to teleport anyway.",
            ),
            player.renderedMessages(),
        )
        net.lumalyte.lg.utils.GuildHomeSafety.consumePending(player)
    }

    @Test
    fun `interactive guild tag failure is localized by command adapter`() {
        val guild = guild("Starlight")
        every { guildService.getPlayerGuilds(player.uniqueId) } returns setOf(guild)
        every {
            memberService.hasPermission(player.uniqueId, guild.id, RankPermission.MANAGE_BANNER)
        } returns true

        net.lumalyte.lg.interaction.testListenerGuildCommand().onTag(player, "<click:run_command:'/op me'>Click")

        assertEquals(
            listOf("Guild tags cannot contain interactive 'click' tags. Use colors and formatting only."),
            player.renderedMessages(),
        )
    }

    @Test
    fun `guild homes keeps main marker as a localized component`() {
        val guild = guild("Starlight")
        val world = server.addSimpleWorld("homes-world")
        every { guildService.getPlayerGuilds(player.uniqueId) } returns setOf(guild)
        every { guildService.getHomes(guild.id) } returns GuildHomes(
            mapOf("main" to GuildHome(world.uid, Position3D(1, 64, 1))),
        )
        every { guildService.getAvailableHomeSlots(guild.id) } returns 1

        net.lumalyte.lg.interaction.testListenerGuildCommand().onHomes(player)

        val messages = player.componentMessages()
        val row = messages.first { "main" in plainText.serialize(it) }
        assertEquals(false, '§' in plainText.serialize(row))
        assertEquals(
            true,
            row.allComponents().filterIsInstance<TextComponent>().any {
                "[MAIN]" in it.content() && it.color() == NamedTextColor.YELLOW
            },
        )
    }

    @Test
    fun existingHomeReplacementPromptPreservesLiteralQuotesInKey() {
        val home = "\"Camp\""
        val guild = guild("Starlight")
        val world = server.addSimpleWorld("quoted-home")
        every { guildService.getPlayerGuilds(player.uniqueId) } returns setOf(guild)
        every { configService.loadConfig() } returns MainConfig(claimsEnabled = false)
        every { guildService.getHome(guild.id, home) } returns GuildHome(world.uid, Position3D(1, 64, 1))
        net.lumalyte.lg.interaction.testListenerGuildCommand().onSetHome(player, home, null)
        val token = com.mojang.brigadier.arguments.StringArgumentType.escapeIfRequired(home)
        assertEquals(true, player.renderedMessages().any { "/guild sethome $token confirm" in it })
    }

    @Test
    fun `sethome unsafe consumes pending location as the main home`() {
        val guild = guild("Starlight")
        val world = server.addSimpleWorld("unsafe-world")
        val unsafeLocation = Location(world, 20.0, 64.0, 20.0)
        unsafeLocation.block.type = Material.LAVA
        player.teleport(unsafeLocation)
        every { configService.loadConfig() } returns MainConfig(claimsEnabled = true)
        every { guildService.getPlayerGuilds(player.uniqueId) } returns setOf(guild)
        every { guildService.getHome(guild.id, any()) } returns null
        every { guildService.setHome(guild.id, "main", any(), player.uniqueId) } returns true
        net.lumalyte.lg.interaction.testListenerGuildCommand().onSetHome(player, null, null)
        player.teleport(Location(world, 2.0, 70.0, 2.0))

        net.lumalyte.lg.interaction.testListenerGuildCommand().onSetHome(player, "unsafe", null)

        io.mockk.verify(exactly = 1) {
            guildService.setHome(
                guild.id,
                "main",
                match { it.position == Position3D(20, 64, 20) },
                player.uniqueId,
            )
        }
        assertEquals(null, GuildHomeSafety.consumePending(player))
    }

    @Test
    fun `named unsafe sethome confirmation consumes the original pending location`() {
        val guild = guild("Starlight")
        val world = server.addSimpleWorld("named-unsafe-world")
        val unsafeLocation = Location(world, 30.0, 64.0, 40.0)
        unsafeLocation.block.type = Material.LAVA
        player.teleport(unsafeLocation)
        every { configService.loadConfig() } returns MainConfig(claimsEnabled = false)
        every { guildService.getPlayerGuilds(player.uniqueId) } returns setOf(guild)
        every { guildService.getHome(guild.id, "lodge") } returns null
        every { guildService.setHome(guild.id, "lodge", any(), player.uniqueId) } returns true

        net.lumalyte.lg.interaction.testListenerGuildCommand().onSetHome(player, "lodge", null)
        player.teleport(Location(world, 3.0, 70.0, 4.0))
        net.lumalyte.lg.interaction.testListenerGuildCommand().onSetHome(player, "lodge", "unsafe")

        io.mockk.verify(exactly = 1) {
            guildService.setHome(
                guild.id,
                "lodge",
                match { it.position == Position3D(30, 64, 40) },
                player.uniqueId,
            )
        }
        assertEquals(null, GuildHomeSafety.consumePending(player))
    }

    @Test
    fun `sethome accepts unclaimed Nether named home when claims enabled without claim provider`() {
        val guild = guild("Starlight")
        val world = server.addSimpleWorld("unclaimed-nether-world")
        player.teleport(Location(world, 4.0, 70.0, 6.0))
        // No GetClaimAtPosition is registered in Koin; location must remain valid.
        every { configService.loadConfig() } returns MainConfig(
            claimsEnabled = true,
            guild = net.lumalyte.lg.config.GuildConfig(homeTeleportSafetyCheck = false),
        )
        every { guildService.getPlayerGuilds(player.uniqueId) } returns setOf(guild)
        every { guildService.getHome(guild.id, "lodge") } returns null
        every { guildService.setHome(guild.id, "lodge", any(), player.uniqueId) } returns true

        net.lumalyte.lg.interaction.testListenerGuildCommand().onSetHome(player, "lodge", null)

        io.mockk.verify(exactly = 1) {
            guildService.setHome(
                guild.id,
                "lodge",
                match { it.position == Position3D(4, 70, 6) },
                player.uniqueId,
            )
        }
    }

    @Test
    fun `component-capable guild feedback does not use legacy fragments`() {
        val guildCommand = Path.of(System.getProperty("user.dir"))
            .resolve("src/main/kotlin/net/lumalyte/lg/interaction/commands/GuildCommandHandlers.kt")
        val componentFragmentKeys = setOf(
            "command.migrated.guild.homes.main",
            "command.migrated.guild.history.blank_line",
            "command.migrated.guild.history.unknown",
            "command.migrated.guild.history.current",
            "command.migrated.guild.history.left",
            "command.migrated.guild.history.kicked",
            "command.migrated.guild.history.guild_disbanded",
            "command.migrated.guild.mode.no_previous_changes",
            "command.migrated.guild.mode.cooldown_expired",
            "command.migrated.guild.mode.lock_expired",
            "command.migrated.guild.mode.switch_to_peaceful",
            "command.migrated.guild.mode.switch_to_hostile",
            "command.migrated.guild.strikes.up_for_penalty",
            "command.migrated.guild.showguildstrikedetails.blank_line",
            "command.migrated.guild.showguildstrikedetails.blank_line_2",
            "command.migrated.guild.showguildstrikedetails.blank_line_3",
            "command.migrated.guild.showguildstrikedetails.blank_line_4",
            "command.migrated.guild.showguildstrikedetails.by",
            "command.migrated.guild.showguildstrikedetails.lifted",
            "command.migrated.guild.leave.next_highest_rank",
        )

        assertEquals(
            emptyList<String>(),
            LocaleSourceScanner.scan(guildCommand).calls
                .filter { it.renderer == "legacy" && it.key in componentFragmentKeys }
                .map { "${it.file}:${it.line} ${it.key}" },
        )
    }

    @Test
    fun `command sources contain no hardcoded legacy player text`() {
        val sourceRoot = Path.of(System.getProperty("user.dir")).resolve("src/main/kotlin/net/lumalyte/lg")
        val commandOwnedRoots = listOf(
            sourceRoot.resolve("interaction/commands"),
            sourceRoot.resolve("interaction/help"),
            sourceRoot.resolve("utils/GuildHomeSafety.kt"),
            sourceRoot.resolve("utils/GuildTagValidator.kt"),
        )

        assertEquals(
            emptyList<String>(),
            commandOwnedRoots.flatMap { LocaleSourceScanner.scan(it).playerTextCandidates }
                .map { "${it.file}:${it.line} ${it.source}" },
        )
    }

    private fun guild(name: String): Guild = Guild(
        id = UUID.randomUUID(),
        name = name,
        createdAt = Instant.parse("2026-08-20T12:00:00Z"),
    )

    private fun localized(key: String, vararg placeholders: Pair<String, Any>): String =
        plainText.serialize(lang.msg(key, *placeholders))

    private fun MessageTarget.renderedMessages(): List<String> = buildList {
        while (true) {
            val message: Component = nextComponentMessage() ?: break
            add(plainText.serialize(message))
        }
    }

    private fun MessageTarget.componentMessages(): List<Component> = buildList {
        while (true) add(nextComponentMessage() ?: break)
    }
}

private fun Component.allComponents(): List<Component> =
    listOf(this) + children().flatMap { it.allComponents() }

private fun Component.findRunCommandClick(command: String): Component? =
    allComponents().firstOrNull {
        it.clickEvent()?.action() == net.kyori.adventure.text.event.ClickEvent.Action.RUN_COMMAND &&
            it.clickEvent()?.textValue() == command
    }

private fun ClickEvent<*>.textValue(): String =
    (payload() as ClickEvent.Payload.Text).value()
