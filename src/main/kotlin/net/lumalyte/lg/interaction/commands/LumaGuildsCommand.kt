package net.lumalyte.lg.interaction.commands

import net.badgersmc.nexus.i18n.LangService
import net.lumalyte.lg.LumaGuilds
import net.lumalyte.lg.application.services.AdminOverrideService
import net.lumalyte.lg.application.services.GuildRolePermissionResolver
import net.lumalyte.lg.application.services.GuildService
import net.lumalyte.lg.application.services.MemberService
import net.lumalyte.lg.application.services.ProgressionService
import net.lumalyte.lg.application.services.WarService
import net.lumalyte.lg.interaction.menus.MenuFactory
import net.lumalyte.lg.interaction.menus.MenuNavigator
import net.lumalyte.lg.utils.GuildResolver
import net.lumalyte.lg.domain.entities.SpawnBannerCategory
import net.lumalyte.lg.domain.values.ExperienceSource
import net.lumalyte.lg.infrastructure.services.SpawnBannerServiceBukkit
import net.lumalyte.lg.infrastructure.persistence.migrations.ChapterAdminRecoverySQL
import net.lumalyte.lg.infrastructure.persistence.migrations.DatabaseMigrationUtility
import net.lumalyte.lg.infrastructure.persistence.migrations.SQLiteChapterBackupService
import net.lumalyte.lg.domain.achievements.WinterFellOpeningXp
import net.lumalyte.lg.infrastructure.persistence.guilds.WinterFellXpReceipts
import net.lumalyte.lg.infrastructure.persistence.storage.SqlDialect
import net.lumalyte.lg.infrastructure.persistence.storage.Storage
import co.aikar.idb.Database
import org.bukkit.Bukkit
import org.bukkit.command.Command
import org.bukkit.command.CommandExecutor
import org.bukkit.command.CommandSender
import org.bukkit.command.TabCompleter
import org.bukkit.entity.Player
import java.io.File
import java.time.Instant
import java.util.UUID
import java.util.logging.Level
import org.bukkit.plugin.java.JavaPlugin
import kotlin.io.path.exists

/**
 * Explicit collaborators for [LumaGuildsCommand] (REQ-NEXUS-DI-1..3). Required services are lazy and resolve on
 * first use; optional lookups are typed providers invoked at each use, matching the former optional lookups.
 */
internal data class LumaGuildsCommandDependencies(
    val lang: Lazy<LangService>,
    val guildService: Lazy<GuildService>,
    val bank: Lazy<net.lumalyte.lg.application.services.BankService>,
    val gold: Lazy<net.lumalyte.lg.application.services.GuildGoldService>,
    val adminOverrideService: Lazy<AdminOverrideService>,
    val storage: Lazy<Storage<Database>>,
    val spawnBannerService: Lazy<SpawnBannerServiceBukkit>,
    val warService: Lazy<WarService>,
    val progressionService: Lazy<ProgressionService>,
    val memberService: Lazy<MemberService>,
    val menuFactory: Lazy<MenuFactory>,
    val progressionConfigService: Lazy<net.lumalyte.lg.infrastructure.services.ProgressionConfigService>,
    val guildEmojiGrantService: Lazy<net.lumalyte.lg.infrastructure.services.GuildEmojiGrantService>,
    /** Registered only when claims are enabled; null otherwise. Invoked on every override toggle. */
    val guildRolePermissionResolver: () -> GuildRolePermissionResolver?,
    /** Live progression listener, if registered; invoked on every config reload. */
    val progressionEventListener: () -> net.lumalyte.lg.infrastructure.listeners.ProgressionEventListener?,
    val weeklyQuestCoordinator: Lazy<net.lumalyte.lg.infrastructure.services.WeeklyQuestCoordinator>,
    val hallPedestals: Lazy<net.lumalyte.lg.application.persistence.HallPedestalRepository>,
    val hallStatues: Lazy<net.lumalyte.lg.infrastructure.services.HallStatueService>,
    val rewardCatalog: Lazy<net.lumalyte.lg.domain.rewards.RewardCatalog>,
    val prestigeStaffService: Lazy<net.lumalyte.lg.application.services.PrestigeStaffService>,
    val prestigeFanfare: Lazy<net.lumalyte.lg.application.services.PrestigeFanfare>,
    val guildMoments: Lazy<net.lumalyte.lg.infrastructure.services.GuildMomentPresenter>,
)

/**
 * Main LumaGuilds command handler for administrative functions
 */
internal class LumaGuildsCommand(
    private val dependencies: LumaGuildsCommandDependencies,
    private val xpWorker: (Runnable) -> Unit = { task ->
        Bukkit.getScheduler().runTaskAsynchronously(JavaPlugin.getPlugin(LumaGuilds::class.java), task)
    },
    private val xpReply: (Runnable) -> Unit = { task ->
        Bukkit.getScheduler().runTask(JavaPlugin.getPlugin(LumaGuilds::class.java), task)
    },
) : CommandExecutor, TabCompleter {

    private val lang: LangService by dependencies.lang
    private val guildService: GuildService by dependencies.guildService
    private val adminOverrideService: AdminOverrideService by dependencies.adminOverrideService
    private val storage: Storage<Database> by dependencies.storage
    private val spawnBannerService: SpawnBannerServiceBukkit by dependencies.spawnBannerService
    private val warService: WarService by dependencies.warService
    private val progressionService: ProgressionService by dependencies.progressionService
    private val memberService: MemberService by dependencies.memberService
    private val menuFactory: MenuFactory by dependencies.menuFactory
    private val ownerTransfer by lazy { GuildOwnerTransferCommand(guildService, memberService) }
    private val bankCredit by lazy { GuildBankCreditCommand(guildService, dependencies.bank.value, dependencies.gold.value) }
    private val ownerRecovery by lazy { GuildOwnerRecoveryCommand(memberService, lang) }
    // REQ-275: Hall of Prestige pedestals.
    private val hallStaff by lazy {
        HallStaffCommand(
            pedestals = { dependencies.hallPedestals.value },
            refresh = { dependencies.hallStatues.value.refreshSoon(retryFailed = true) },
            plans = {
                dependencies.hallStatues.value.currentPlans()
                    .map { it.pedestal.slot to "${it.guildName} (${net.lumalyte.lg.domain.values.PrestigeNumeral.of(it.prestige)})" }
            },
            lang = lang,
        )
    }
    private val prestigeStaff by lazy {
        val catalog = dependencies.rewardCatalog.value
        PrestigeStaffCommand(
            { dependencies.prestigeStaffService.value }, guildService, lang, rewardName = { catalog.find(it)?.name ?: it },
            preview = { player, tier, guild ->
                dependencies.prestigeFanfare.value.preview(player, tier, guild)
            },
            ownGuildName = { player -> guildService.getPlayerGuilds(player).firstOrNull()?.name },
        )
    }

    // REQ-305: replace an impossible weekly quest.
    private val questStaff by lazy {
        QuestStaffCommand(dependencies.weeklyQuestCoordinator.value, lang)
    }

    private val sounds by lazy {
        val plugin = JavaPlugin.getPlugin(LumaGuilds::class.java)
        val presenter = dependencies.guildMoments.value
        GuildSoundsCommand(
            lang,
            play = { player, entry -> presenter.play(player, entry.cues) },
            later = { ticks, task -> Bukkit.getScheduler().runTaskLater(plugin, Runnable(task), ticks) },
            stop = { player, entry ->
                entry.cues.forEach { player.stopSound(net.kyori.adventure.sound.SoundStop.named(net.kyori.adventure.key.Key.key(it.sound))) }
            },
        )
    }

    // Resolved on each access and nullable: GuildRolePermissionResolver is only registered when
    // claims are enabled. Resolving it eagerly would crash the override command on claims-disabled servers.
    private val guildRolePermissionResolverProvider = dependencies.guildRolePermissionResolver
    private val guildRolePermissionResolver: GuildRolePermissionResolver?
        get() = guildRolePermissionResolverProvider()
    private val progressionConfigService: net.lumalyte.lg.infrastructure.services.ProgressionConfigService by dependencies.progressionConfigService
    private val guildEmojiGrantService: net.lumalyte.lg.infrastructure.services.GuildEmojiGrantService by dependencies.guildEmojiGrantService
    private val progressionEventListener = dependencies.progressionEventListener

    override fun onCommand(sender: CommandSender, command: Command, label: String, args: Array<out String>): Boolean {
        if (args.isEmpty()) {
            showHelp(sender)
            return true
        }

        when (args[0].lowercase()) {
            "reload" -> handleReload(sender)
            "progressionreload" -> handleProgressionReload(sender)
            "xp" -> handleXp(sender, args)
            "winterfellxp" -> openingXp(sender, args)
            "disband" -> handleDisband(sender, args)
            "migrate" -> handleMigrate(sender, args)
            "chapter" -> handleChapter(sender, args)
            "override", "bypass" -> handleOverride(sender)
            "admin" -> handleAdmin(sender, args)
            "bank" -> if (sender is org.bukkit.command.ConsoleCommandSender && sender === Bukkit.getConsoleSender()) {
                bankCredit.execute(sender, args)
            }
            "owner" -> if (args.getOrNull(1).equals("transfer", ignoreCase = true)) {
                if (sender is org.bukkit.command.ConsoleCommandSender && sender === Bukkit.getConsoleSender()) {
                    ownerTransfer.execute(sender, args)
                }
            } else {
                ownerRecovery.execute(sender, args)
            }
            "prestige" -> prestigeStaff.execute(sender, args)
            "sounds" -> sounds.execute(sender, args)
            "hall" -> hallStaff.execute(sender, args)
            "quests", "quest" -> questStaff.execute(sender, args)
            "spawnbanner" -> handleSpawnBanner(sender, args)
            "warcutover" -> handleWarCutover(sender, args)
            "help" -> showHelp(sender)
            else -> {
                sender.sendMessage(lang.msg("admin.migrated.luma_guilds.command.unknown_subcommand", "args" to args[0]))
                showHelp(sender)
            }
        }

        return true
    }

    /** Private, fixed-policy reconciliation only. No tab suggestion, player path or automatic grant. */
    private fun openingXp(sender: CommandSender, args: Array<out String>) {
        if (sender !is org.bukkit.command.ConsoleCommandSender || sender !== Bukkit.getConsoleSender()) return
        val confirm = try {
            when {
                args.size == 2 && args[1] == "preview" -> null
                args.size == 5 && args[1] == "settle" -> WinterFellOpeningXp.Confirmation(
                    UUID.fromString(args[2]), UUID.fromString(args[3]), args[4].toInt(),
                )
                else -> throw IllegalArgumentException()
            }
        } catch (_: IllegalArgumentException) {
            sender.sendMessage("Use winterfellxp preview, then settle <event UUID> <guild UUID> <quoted supplement>.")
            return
        }
        val held = "WinterFell XP held or unconfirmed. Check both receipts; never substitute xp give."
        val plugin = Bukkit.getPluginManager().getPlugin("EnthusiaKOTH")
        if (plugin == null || !plugin.isEnabled) {
            sender.sendMessage(held)
            return
        }
        try {
            val read = plugin.javaClass.getMethod("winterFellOpeningProofV1")
            val store = storage
            val service = progressionService
            xpWorker(Runnable {
                val message = try {
                    val result = WinterFellOpeningXp.verifyOrSettle(
                        confirm,
                        proof = { WinterFellOpeningXp.parse(read.invoke(plugin) as Map<*, *>) },
                        receipts = { p -> store.connection.connection.use { WinterFellXpReceipts.read(it, p) } },
                        award = service::awardSystemExperienceOnce,
                    )
                    val status = if (result.paid) "confirmed" else "preview only"
                    "WinterFell XP $status: event=${result.proof.event} guild=${result.proof.guild} " +
                        "native=${result.proof.native} supplement=${result.supplement} slot=${WinterFellOpeningXp.slot} total=50000"
                } catch (_: Exception) {
                    held
                }
                replyXp(WinterFellOpeningXp.slot, Runnable { sender.sendMessage(message) })
            })
        } catch (_: Exception) {
            sender.sendMessage(held)
        }
    }

    /**
     * Grant permanent guild XP through the authoritative Chapter 2 award path.
     */
    private fun handleXp(sender: CommandSender, args: Array<out String>) {
        if (sender is Player && !sender.hasPermission("lumaguilds.admin.xp")) {
            sender.sendMessage(lang.msg("admin.migrated.luma_guilds.handlexp.no_permission"))
            return
        }

        val amount = parseXpAmount(sender, args) ?: return
        val guildName = args.slice(2 until args.lastIndex).joinToString(" ")
        prepareXp(sender, guildName, amount)
    }

    private fun prepareXp(sender: CommandSender, guildName: String, amount: Int) {
        // The repository's guild-name lookup is an in-memory, main-thread cache.
        val guild = net.lumalyte.lg.utils.GuildResolver.resolveGuildByName(guildName, guildService)
        if (guild == null) {
            sender.sendMessage(lang.msg("admin.migrated.luma_guilds.handlexp.guild_not_found", "guild" to guildName))
            return
        }
        val grant = XpGrant(guild.id, guild.name, amount, UUID.randomUUID())
        try {
            xpWorker(Runnable { grantXp(sender, grant) })
        } catch (error: Exception) {
            reportXpError(error, grant.transactionId)
            sender.sendMessage(lang.msg("admin.migrated.luma_guilds.handlexp.unavailable"))
        }
    }

    private fun parseXpAmount(sender: CommandSender, args: Array<out String>): Int? {
        if (args.size < 4 || !args[1].equals("give", ignoreCase = true)) {
            sender.sendMessage(lang.msg("admin.migrated.luma_guilds.handlexp.usage"))
            return null
        }

        val amount = args.last().toIntOrNull()
        if (amount == null || amount <= 0) {
            sender.sendMessage(lang.msg("admin.migrated.luma_guilds.handlexp.invalid_amount", "amount" to args.last()))
            return null
        }
        return amount
    }

    private data class XpGrant(val guildId: UUID, val guildName: String, val amount: Int, val transactionId: UUID)

    private fun grantXp(sender: CommandSender, grant: XpGrant) {
        try {
            val awarded = progressionService.awardUncappedSystemExperienceOnce(
                grant.guildId, grant.amount, ExperienceSource.ADMIN_BONUS, grant.transactionId,
            )
            replyXpAward(sender, awarded, grant)
        } catch (error: Exception) {
            reportXpError(error, grant.transactionId)
            replyXp(grant.transactionId, Runnable {
                sender.sendMessage(lang.msg(
                    "admin.migrated.luma_guilds.handlexp.uncertain", "transaction" to grant.transactionId.toString(),
                ))
            })
        }
    }

    private fun replyXpAward(sender: CommandSender, awarded: Boolean, grant: XpGrant) {
        replyXp(grant.transactionId, Runnable {
            val message = if (awarded) {
                lang.msg(
                    "admin.migrated.luma_guilds.handlexp.success", "amount" to grant.amount,
                    "guild" to grant.guildName, "transaction" to grant.transactionId.toString(),
                )
            } else {
                lang.msg("admin.migrated.luma_guilds.handlexp.failed", "amount" to grant.amount, "guild" to grant.guildName)
            }
            sender.sendMessage(message)
        })
    }

    private fun replyXp(transactionId: UUID, task: Runnable) {
        try {
            xpReply(task)
        } catch (error: Exception) {
            // A shutdown can reject the reply after a committed award. Never retry it.
            Bukkit.getLogger().log(Level.WARNING, "Could not deliver guild XP result for transaction $transactionId", error)
        }
    }

    private fun reportXpError(error: Exception, transactionId: UUID) {
        Bukkit.getLogger().log(
            Level.WARNING, "Guild XP transaction $transactionId failed; check ledger before retrying", error,
        )
    }

    /**
     * Handle force disbanding a guild (for admin emergency use)
     */
    private fun handleDisband(sender: CommandSender, args: Array<out String>) {
        // Check permissions - only console or ops can disband guilds
        if (sender is Player && !sender.isOp) {
            sender.sendMessage(lang.msg("admin.migrated.luma_guilds.handledisband.you_don_t_have_permission_to_disband"))
            return
        }

        if (args.size < 2) {
            sender.sendMessage(lang.msg("admin.migrated.luma_guilds.handledisband.usage_bellclaims_disband_guild_name"))
            return
        }

        // Check if this is a confirmation (last arg is "confirm")
        val isConfirmation = args.size > 2 && args[args.size - 1].equals("confirm", ignoreCase = true)

        // Extract guild name (excluding "confirm" if present)
        val guildName = if (isConfirmation) {
            args.slice(1 until args.size - 1).joinToString(" ")
        } else {
            args.drop(1).joinToString(" ")
        }

        val guild = net.lumalyte.lg.utils.GuildResolver.resolveGuildByName(guildName, guildService)

        if (guild == null) {
            sender.sendMessage(lang.msg("admin.migrated.luma_guilds.handledisband.guild_not_found", "guild" to guildName))
            return
        }

        if (!isConfirmation) {
            // Show confirmation prompt
            sender.sendMessage(lang.msg("admin.migrated.luma_guilds.handledisband.warning_you_are_about_to_force_disband", "guild" to guild.name))
            sender.sendMessage(lang.msg("admin.migrated.luma_guilds.handledisband.this_will_remove_all_members_and_delete"))
            sender.sendMessage(lang.msg("admin.migrated.luma_guilds.handledisband.run_the_command_again_within_10_seconds"))
            sender.sendMessage(lang.msg("admin.migrated.luma_guilds.handledisband.bellclaims_disband_confirm", "guild" to guild.name))
            return
        }

        // Perform the disband using console/system UUID
        val systemUuid = java.util.UUID.fromString("00000000-0000-0000-0000-000000000000")
        val success = guildService.disbandGuild(guild.id, systemUuid)

        if (success) {
            sender.sendMessage(lang.msg("admin.migrated.luma_guilds.handledisband.guild_has_been_forcefully_disbanded", "guild" to guild.name))
            sender.sendMessage(lang.msg("admin.migrated.luma_guilds.handledisband.all_members_have_been_removed_from_the"))
        } else {
            sender.sendMessage(lang.msg("admin.migrated.luma_guilds.handledisband.failed_to_disband_guild", "guild" to guild.name))
            sender.sendMessage(lang.msg("admin.migrated.luma_guilds.handledisband.check_server_console_for_errors"))
        }
    }

    /**
     * Handle plugin reload (for development)
     */
    private fun handleReload(sender: CommandSender) {
        // Check permissions - only console or ops can reload
        if (sender is Player && !sender.isOp) {
            sender.sendMessage(lang.msg("admin.migrated.luma_guilds.handlereload.you_don_t_have_permission_to_reload"))
            return
        }

        try {
            // Get the plugin instance
            val plugin = sender.server.pluginManager.getPlugin("LumaGuilds") as? LumaGuilds
            if (plugin == null) {
                sender.sendMessage(lang.msg("admin.migrated.luma_guilds.handlereload.lumaguilds_plugin_not_found"))
                return
            }

            // Reload the configuration
            plugin.reloadConfig()
            sender.sendMessage(lang.msg("admin.migrated.luma_guilds.handlereload.reloading_lumaguilds_configuration"))

            // Reinitialize config and services
            plugin.initConfig()

            val emojiResult = guildEmojiGrantService.reconcileAll()
            if (!emojiResult.successful) {
                sender.sendMessage("LumaGuilds emoji permissions reconciled with ${emojiResult.failed} failure(s); check console.")
            }

            // Refresh cached configs in listeners
            plugin.vaultProtectionListener.refreshConfig()
            progressionEventListener()?.refreshCaches()

            // Note: We don't reinitialize the entire plugin as that would require
            // stopping and restarting schedulers, recreating Koin context, etc.
            // For development, config reload should be sufficient.

            if (emojiResult.successful) {
                sender.sendMessage(lang.msg("admin.migrated.luma_guilds.handlereload.lumaguilds_configuration_reloaded_successfully"))
                sender.sendMessage(lang.msg("admin.migrated.luma_guilds.handlereload.some_changes_may_require_a_full_server"))
            }

        } catch (e: Exception) {
            // Command handler - catching all exceptions to prevent command crash
            sender.sendMessage(lang.msg("admin.migrated.luma_guilds.handlereload.failed_to_reload_plugin", "reason" to e.message))
            sender.sendMessage(lang.msg("admin.migrated.luma_guilds.handlereload.you_may_need_to_restart_the_server"))
        }
    }

    /**
     * Handle progression config reload
     */
    private fun handleProgressionReload(sender: CommandSender) {
        // Check permissions - only console or ops can reload
        if (sender is Player && !sender.isOp) {
            sender.sendMessage(lang.msg("admin.migrated.luma_guilds.handleprogressionreload.you_don_t_have_permission_to_reload"))
            return
        }

        try {
            sender.sendMessage(lang.msg("admin.migrated.luma_guilds.handleprogressionreload.reloading_progression_yml_configuration"))

            // Reload the progression configuration
            progressionConfigService.reloadProgressionConfig()
            progressionEventListener()?.refreshCaches()

            sender.sendMessage(lang.msg("admin.migrated.luma_guilds.handleprogressionreload.progression_configuration_reloaded_successfully"))
            sender.sendMessage(lang.msg("admin.migrated.luma_guilds.handleprogressionreload.changes_to_level_rewards_and_xp_sources"))
            sender.sendMessage(lang.msg("admin.migrated.luma_guilds.handleprogressionreload.existing_guild_levels_and_xp_are_unaffected"))

        } catch (e: Exception) {
            // Command handler - catching all exceptions to prevent command crash
            sender.sendMessage(lang.msg("admin.migrated.luma_guilds.handleprogressionreload.failed_to_reload_progression_config", "reason" to e.message))
            sender.sendMessage(lang.msg("admin.migrated.luma_guilds.handleprogressionreload.check_your_progression_yml_file_for_errors"))
        }
    }

    /**
     * Handle admin override toggle
     */
    private fun handleOverride(sender: CommandSender) {
        // Only players can use this command
        if (sender !is Player) {
            sender.sendMessage(lang.msg("admin.migrated.luma_guilds.handleoverride.only_players_can_use_this_command"))
            return
        }

        // Check permissions
        if (!sender.hasPermission("lumaguilds.admin.bypass") && !sender.hasPermission("bellclaims.admin")) {
            sender.sendMessage(lang.msg("admin.migrated.luma_guilds.handleoverride.you_don_t_have_permission_to_use"))
            return
        }

        // Toggle the override state
        val newState = adminOverrideService.toggleOverride(sender.uniqueId)

        // Invalidate the claim-permission cache so changes apply immediately. Resolver is
        // null on claims-disabled servers; the override still toggles for guild-level checks.
        guildRolePermissionResolver?.invalidatePlayerCache(sender.uniqueId)

        // Send appropriate message based on new state
        if (newState) {
            sender.sendMessage(lang.msg("admin.migrated.luma_guilds.handleoverride.admin_guild_override_enabled"))
            sender.sendMessage(lang.msg("admin.migrated.luma_guilds.handleoverride.you_now_have_owner_permissions_in_all"))
        } else {
            sender.sendMessage(lang.msg("admin.migrated.luma_guilds.handleoverride.admin_guild_override_disabled"))
            sender.sendMessage(lang.msg("admin.migrated.luma_guilds.handleoverride.you_no_longer_have_owner_permissions_in"))
        }
    }

    private fun canInspectGuild(sender: Player): Boolean =
        sender.hasPermission("lumaguilds.admin.view") || sender.hasPermission("bellclaims.admin")

    /** Browse another guild as staff without changing the member's actual guild. */
    private fun handleAdmin(sender: CommandSender, args: Array<out String>) {
        if (sender !is Player) {
            sender.sendMessage("Admin guild inspection requires an in-game player; console repair commands are separate.")
            return
        }
        if (!canInspectGuild(sender)) {
            sender.sendMessage("You do not have permission to inspect guilds.")
            return
        }
        when (args.getOrNull(1)?.lowercase()) {
            "view" -> handleAdminView(sender, args)
            "exit" -> handleAdminExit(sender)
            else -> sender.sendMessage("Usage: /lumaguilds admin <view <guild>|exit>")
        }
    }

    private fun handleAdminView(sender: Player, args: Array<out String>) {
        if (!adminOverrideService.hasOverride(sender.uniqueId)) {
            sender.sendMessage("Enable /lumaguilds bypass before inspecting another guild.")
            return
        }
        val guildName = args.drop(2).joinToString(" ").trim()
        if (guildName.isEmpty()) {
            sender.sendMessage("Usage: /lumaguilds admin view <guild>")
            return
        }
        val guild = GuildResolver.resolveGuildByName(guildName, guildService)
        if (guild == null) {
            sender.sendMessage("Guild not found: $guildName")
            return
        }
        adminOverrideService.setViewedGuild(sender.uniqueId, guild.id)
        sender.sendMessage("Inspecting ${guild.name} in admin bypass. Your guild membership has not changed.")
        val navigator = MenuNavigator(sender)
        navigator.openMenu(menuFactory.createGuildControlPanelMenu(navigator, sender, guild))
    }

    private fun handleAdminExit(sender: Player) {
        adminOverrideService.clearViewedGuild(sender.uniqueId)
        sender.closeInventory()
        sender.sendMessage("Admin guild inspection closed. Bypass remains ${if (adminOverrideService.hasOverride(sender.uniqueId)) "enabled" else "disabled"}.")
    }

    /**
     * Handle database migration from SQLite to MariaDB
     */
    private fun handleMigrate(sender: CommandSender, args: Array<out String>) {
        // Check permissions - only console or ops can migrate
        if (sender is Player && !sender.isOp) {
            sender.sendMessage(lang.msg("admin.migrated.luma_guilds.handlemigrate.you_don_t_have_permission_to_migrate"))
            return
        }

        // This legacy copier is incomplete. Deny both preview and confirm before
        // reading credentials, scheduling work or touching either database.
        if (!DatabaseMigrationUtility.MIGRATION_ENABLED) {
            sender.sendMessage(lang.msg("admin.migrated.luma_guilds.handlemigrate.migration_disabled_incomplete_schema"))
            return
        }

        // Check if this is a confirmation
        val isConfirmation = args.size > 1 && args[1].equals("confirm", ignoreCase = true)

        if (!isConfirmation) {
            // Show confirmation prompt
            sender.sendMessage(lang.msg("admin.migrated.luma_guilds.handlemigrate.warning_database_migration_sqlite_mariadb"))
            sender.sendMessage(lang.msg("admin.migrated.luma_guilds.handlemigrate.this_will_copy_all_data_from_sqlite"))
            sender.sendMessage(lang.msg("command.common.blank_line"))
            sender.sendMessage(lang.msg("admin.migrated.luma_guilds.handlemigrate.prerequisites"))
            sender.sendMessage(lang.msg("admin.migrated.luma_guilds.handlemigrate.1_mariadb_must_be_configured_in_config"))
            sender.sendMessage(lang.msg("admin.migrated.luma_guilds.handlemigrate.2_mariadb_must_be_running_and_accessible"))
            sender.sendMessage(lang.msg("admin.migrated.luma_guilds.handlemigrate.3_the_mariadb_database_schema_must_be"))
            sender.sendMessage(lang.msg("admin.migrated.luma_guilds.handlemigrate.start_server_with_database_type_mariadb_first"))
            sender.sendMessage(lang.msg("command.common.blank_line"))
            sender.sendMessage(lang.msg("admin.migrated.luma_guilds.handlemigrate.warning_this_will_delete_all_existing_data"))
            sender.sendMessage(lang.msg("command.common.blank_line"))
            sender.sendMessage(lang.msg("admin.migrated.luma_guilds.handlemigrate.run_the_command_again_to_confirm"))
            sender.sendMessage(lang.msg("admin.migrated.luma_guilds.handlemigrate.bellclaims_migrate_confirm"))
            return
        }

        // Get plugin instance
        val plugin = Bukkit.getPluginManager().getPlugin("LumaGuilds") as? LumaGuilds
        if (plugin == null) {
            sender.sendMessage(lang.msg("admin.migrated.luma_guilds.handlereload.lumaguilds_plugin_not_found"))
            return
        }

        // Get MariaDB configuration
        val config = plugin.config
        val host = config.getString("mariadb.host", "localhost") ?: "localhost"
        val port = config.getInt("mariadb.port", 3306)
        val database = config.getString("mariadb.database", "lumaguilds") ?: "lumaguilds"
        val username = config.getString("mariadb.username", "root") ?: "root"
        val password = config.getString("mariadb.password", "password") ?: "password"

        // Get SQLite file
        val sqliteFile = File(plugin.dataFolder, "lumaguilds.db")
        if (!sqliteFile.exists()) {
            sender.sendMessage(lang.msg("admin.migrated.luma_guilds.handlemigrate.sqlite_database_not_found", "absolute_path" to sqliteFile.absolutePath))
            sender.sendMessage(lang.msg("admin.migrated.luma_guilds.handlemigrate.cannot_migrate_no_source_database"))
            return
        }

        sender.sendMessage(lang.msg("admin.migrated.luma_guilds.handlemigrate.starting_database_migration"))
        sender.sendMessage(lang.msg("admin.migrated.luma_guilds.handlemigrate.from_sqlite", "sqlite_file" to sqliteFile.name))
        sender.sendMessage(lang.msg("admin.migrated.luma_guilds.handlemigrate.to_mariadb", "host" to host, "port" to port, "database" to database))
        sender.sendMessage(lang.msg("command.common.blank_line"))
        sender.sendMessage(lang.msg("admin.migrated.luma_guilds.handlemigrate.do_not_stop_the_server_during_migration"))

        // Run migration asynchronously to avoid blocking
        Bukkit.getScheduler().runTaskAsynchronously(plugin, Runnable {
            try {
                val migrator = DatabaseMigrationUtility(
                    plugin = plugin,
                    sqliteFile = sqliteFile,
                    mariadbHost = host,
                    mariadbPort = port,
                    mariadbDatabase = database,
                    mariadbUsername = username,
                    mariadbPassword = password
                )

                val report = migrator.migrate()

                // Print report to console (synchronously)
                Bukkit.getScheduler().runTask(plugin, Runnable {
                    report.printReport(plugin.logger)

                    if (report.success) {
                        sender.sendMessage(lang.msg("admin.migrated.luma_guilds.handlemigrate.migration_completed_successfully"))
                        sender.sendMessage(lang.msg("admin.migrated.luma_guilds.handlemigrate.migrated_tables_with_total_rows", "size" to report.migratedTables.size, "total_rows" to report.totalRows))
                        sender.sendMessage(lang.msg("command.common.blank_line"))
                        sender.sendMessage(lang.msg("admin.migrated.luma_guilds.handlemigrate.next_steps"))
                        sender.sendMessage(lang.msg("admin.migrated.luma_guilds.handlemigrate.1_verify_the_data_in_mariadb"))
                        sender.sendMessage(lang.msg("admin.migrated.luma_guilds.handlemigrate.2_update_config_yml_database_type_mariadb"))
                        sender.sendMessage(lang.msg("admin.migrated.luma_guilds.handlemigrate.3_restart_the_server"))
                        sender.sendMessage(lang.msg("admin.migrated.luma_guilds.handlemigrate.4_test_thoroughly_before_going_to_production"))
                        sender.sendMessage(lang.msg("command.common.blank_line"))
                        sender.sendMessage(lang.msg("admin.migrated.luma_guilds.handlemigrate.your_sqlite_database_is_still_intact_as"))
                    } else {
                        sender.sendMessage(lang.msg("admin.migrated.luma_guilds.handlemigrate.migration_failed"))
                        sender.sendMessage(lang.msg("admin.migrated.luma_guilds.handlemigrate.check_server_console_for_details"))
                        if (report.errors.isNotEmpty()) {
                            sender.sendMessage(lang.msg("admin.migrated.luma_guilds.handlemigrate.errors"))
                            report.errors.forEach { error ->
                                sender.sendMessage(lang.msg("admin.migrated.luma_guilds.handlemigrate.blank_line", "error" to error))
                            }
                        }
                    }
                })

            } catch (e: Exception) {
            // Command handler - catching all exceptions to prevent command crash
                Bukkit.getScheduler().runTask(plugin, Runnable {
                    sender.sendMessage(lang.msg("admin.migrated.luma_guilds.handlemigrate.migration_failed_with_exception", "reason" to e.message))
                    plugin.logger.severe("Migration exception: ${e.message}")
                    e.printStackTrace()
                })
            }
        })
    }

    private fun handleChapter(sender: CommandSender, args: Array<out String>) {
        if (sender is Player && !sender.isOp && !sender.hasPermission("bellclaims.admin")) {
            sender.sendMessage(lang.msg("admin.migrated.luma_guilds.handlechapter.no_permission"))
            return
        }
        if (args.size < 3) {
            sender.sendMessage(lang.msg("admin.migrated.luma_guilds.handlechapter.usage"))
            return
        }

        val action = args[1].lowercase()
        val chapterId = args[2]

        fun withAdmin(block: (ChapterAdminRecoverySQL) -> Unit) {
            storage.connection.connection.use { connection ->
                block(ChapterAdminRecoverySQL(connection))
            }
        }

        try {
            when (action) {
                "status" -> withAdmin { admin ->
                    val status = admin.status(chapterId)
                    sender.sendMessage(lang.msg(
                        "admin.migrated.luma_guilds.handlechapter.status",
                        "chapter" to status.chapterName,
                        "chapter_id" to status.chapterId,
                        "phase" to status.phase,
                        "ends_at" to (status.endsAt?.let { Instant.ofEpochMilli(it).toString() } ?: "unset"),
                        "backup_id" to (status.backupId ?: "none"),
                        "backup_verified" to status.backupVerified,
                        "restore_verified" to status.restoreVerified,
                        "error" to (status.lastError ?: "none"),
                    ))
                }
                "postpone" -> {
                    if (args.size < 4) {
                        sender.sendMessage(lang.msg("admin.migrated.luma_guilds.handlechapter.postpone_usage"))
                        return
                    }
                    val newEnd = parseChapterTime(args[3])
                    if (newEnd == null) {
                        sender.sendMessage(lang.msg("admin.migrated.luma_guilds.handlechapter.invalid_time"))
                        return
                    }
                    withAdmin { admin ->
                        val status = admin.postpone(chapterId, newEnd, System.currentTimeMillis())
                        sender.sendMessage(lang.msg(
                            "admin.migrated.luma_guilds.handlechapter.postponed",
                            "chapter_id" to chapterId,
                            "ends_at" to Instant.ofEpochMilli(requireNotNull(status.endsAt)).toString(),
                        ))
                    }
                }
                "retry" -> withAdmin { admin ->
                    val status = admin.retry(chapterId, System.currentTimeMillis())
                    sender.sendMessage(lang.msg(
                        "admin.migrated.luma_guilds.handlechapter.retry_requested",
                        "chapter_id" to chapterId,
                        "phase" to status.phase,
                    ))
                }
                "force" -> {
                    if (args.size < 4 || args[3] != "CONFIRM") {
                        sender.sendMessage(lang.msg("admin.migrated.luma_guilds.handlechapter.force_confirm"))
                        return
                    }
                    withAdmin { admin ->
                        val status = admin.forceDue(chapterId, args[3], System.currentTimeMillis())
                        sender.sendMessage(lang.msg(
                            "admin.migrated.luma_guilds.handlechapter.force_due",
                            "chapter_id" to chapterId,
                            "phase" to status.phase,
                        ))
                    }
                }
                "backup" -> {
                    if (storage.dialect != SqlDialect.SQLITE) {
                        sender.sendMessage(lang.msg("admin.migrated.luma_guilds.handlechapter.sqlite_only"))
                        return
                    }
                    val plugin = Bukkit.getPluginManager().getPlugin("LumaGuilds") as? LumaGuilds
                    if (plugin == null) {
                        sender.sendMessage(lang.msg("admin.migrated.luma_guilds.handlereload.lumaguilds_plugin_not_found"))
                        return
                    }
                    val backupId = args.getOrNull(3)
                        ?: "${chapterId}-${System.currentTimeMillis()}"
                    sender.sendMessage(lang.msg(
                        "admin.migrated.luma_guilds.handlechapter.backup_started",
                        "backup_id" to backupId,
                    ))
                    Bukkit.getScheduler().runTaskAsynchronously(plugin, Runnable {
                        val result = runCatching {
                            storage.connection.connection.use { connection ->
                                try {
                                    SQLiteChapterBackupService(
                                        connection,
                                        plugin.dataFolder.toPath().resolve("chapter-backups"),
                                    ).createVerifiedBackup(chapterId, backupId, System.currentTimeMillis())
                                } catch (error: Exception) {
                                    runCatching {
                                        ChapterAdminRecoverySQL(connection).recordFailure(
                                            chapterId = chapterId,
                                            error = error.message ?: error.javaClass.simpleName,
                                            transitionToken = backupId,
                                            now = System.currentTimeMillis(),
                                        )
                                    }.onFailure { recoveryError ->
                                        plugin.logger.severe(
                                            "Failed to persist chapter backup failure for $chapterId: ${recoveryError.message}"
                                        )
                                    }
                                    throw error
                                }
                            }
                        }
                        Bukkit.getScheduler().runTask(plugin, Runnable {
                            result.onSuccess { evidence ->
                                sender.sendMessage(lang.msg(
                                    "admin.migrated.luma_guilds.handlechapter.backup_verified",
                                    "backup_id" to evidence.backupId,
                                    "path" to evidence.storageRef,
                                    "sha256" to evidence.sha256,
                                ))
                            }.onFailure { error ->
                                sender.sendMessage(lang.msg(
                                    "admin.migrated.luma_guilds.handlechapter.failed",
                                    "reason" to (error.message ?: error.javaClass.simpleName),
                                ))
                            }
                        })
                    })
                }
                else -> sender.sendMessage(lang.msg("admin.migrated.luma_guilds.handlechapter.usage"))
            }
        } catch (error: Exception) {
            sender.sendMessage(lang.msg(
                "admin.migrated.luma_guilds.handlechapter.failed",
                "reason" to (error.message ?: error.javaClass.simpleName),
            ))
        }
    }

    private fun parseChapterTime(value: String): Long? =
        value.toLongOrNull() ?: runCatching { Instant.parse(value).toEpochMilli() }.getOrNull()

    private fun handleWarCutover(sender: CommandSender, args: Array<out String>) {
        if (sender is Player && !sender.isOp && !sender.hasPermission("bellclaims.admin")) {
            sender.sendMessage(lang.msg("admin.migrated.luma_guilds.handlewarcutover.no_permission"))
            return
        }
        if (args.size < 2 || args[1] != "CONFIRM") {
            sender.sendMessage(lang.msg("admin.migrated.luma_guilds.handlewarcutover.warning"))
            sender.sendMessage(lang.msg("admin.migrated.luma_guilds.handlewarcutover.confirm"))
            return
        }

        val report = warService.resetChapterCutoverState(sender.name)
        sender.sendMessage(
            lang.msg(
                "admin.migrated.luma_guilds.handlewarcutover.completed",
                "wars" to report.canceledWars,
                "declarations" to report.rejectedDeclarations,
                "peace" to report.clearedPeaceAgreements,
            )
        )
        if (report.failedRecordIds.isNotEmpty()) {
            sender.sendMessage(
                lang.msg(
                    "admin.migrated.luma_guilds.handlewarcutover.failed_records",
                    "count" to report.failedRecordIds.size,
                    "ids" to report.failedRecordIds.joinToString(", "),
                )
            )
        }
    }

    private fun handleSpawnBanner(sender: CommandSender, args: Array<out String>) {
        if (sender is Player && !sender.isOp && !sender.hasPermission("bellclaims.admin")) {
            sender.sendMessage(lang.msg("spawn_banner.feedback.no_permission"))
            return
        }
        if (args.size < 2) {
            sender.sendMessage(lang.msg("spawn_banner.feedback.usage"))
            return
        }

        when (args[1].lowercase()) {
            "refresh" -> {
                val refreshed = spawnBannerService.refreshAll()
                sender.sendMessage(lang.msg("spawn_banner.feedback.refreshed", "count" to refreshed))
                return
            }
            "list" -> {
                val states = spawnBannerService.all()
                if (states.isEmpty()) {
                    sender.sendMessage(lang.msg("spawn_banner.feedback.list_empty"))
                    return
                }
                sender.sendMessage(lang.msg("spawn_banner.feedback.list_header", "count" to states.size))
                states.forEach { state ->
                    val guild = spawnBannerService.currentGuild(state)
                    val world = Bukkit.getWorld(state.worldId)?.name ?: state.worldId.toString().take(8)
                    sender.sendMessage(lang.msg(
                        "spawn_banner.feedback.list_entry",
                        "category" to state.category.commandName,
                        "rank" to state.rank,
                        "world" to world,
                        "x" to state.x,
                        "y" to state.y,
                        "z" to state.z,
                        "guild" to (guild?.name ?: "-"),
                    ))
                }
                return
            }
        }

        if (sender !is Player) {
            sender.sendMessage(lang.msg("spawn_banner.feedback.player_required"))
            return
        }
        val rank = args[1].toIntOrNull()
        if (rank == null || rank < 1) {
            sender.sendMessage(lang.msg("spawn_banner.feedback.invalid_rank"))
            return
        }
        val category = args.getOrNull(2)?.let(SpawnBannerCategory::parse)
        if (category == null) {
            sender.sendMessage(lang.msg(
                "spawn_banner.feedback.invalid_category",
                "categories" to SpawnBannerCategory.entries.joinToString(", ") { it.commandName },
            ))
            return
        }

        val item = spawnBannerService.createItem(rank, category)
        sender.inventory.addItem(item).values.forEach { leftover ->
            sender.world.dropItemNaturally(sender.location, leftover)
        }
        sender.sendMessage(lang.msg(
            "spawn_banner.feedback.given",
            "rank" to rank,
            "category" to category.commandName,
        ))
    }

    /**
     * Show help message
     */
    private fun showHelp(sender: CommandSender) {
        sender.sendMessage(lang.msg("admin.migrated.luma_guilds.showhelp.lumaguilds_admin_commands"))
        sender.sendMessage(lang.msg("admin.migrated.luma_guilds.showhelp.bellclaims_reload_reload_plugin_configuration_op_only"))
        sender.sendMessage(lang.msg("admin.migrated.luma_guilds.showhelp.bellclaims_progressionreload_reload_progression_yml_op_only"))
        sender.sendMessage(lang.msg("admin.migrated.luma_guilds.showhelp.xp_give"))
        if (sender.hasPermission(GuildOwnerRecoveryCommand.PERMISSION)) {
            sender.sendMessage(lang.msg("admin.owner_recovery.help"))
        }
        sender.sendMessage(lang.msg("admin.migrated.luma_guilds.showhelp.bellclaims_disband_guild_confirm_force_disband_a"))
        sender.sendMessage(lang.msg("admin.migrated.luma_guilds.showhelp.bellclaims_migrate_confirm_migrate_sqlite_mariadb_op"))
        sender.sendMessage(lang.msg("admin.migrated.luma_guilds.showhelp.chapter_admin_controls"))
        sender.sendMessage(lang.msg("admin.migrated.luma_guilds.showhelp.bellclaims_override_toggle_admin_override_mode_admin"))
        sender.sendMessage("/lumaguilds bypass — toggle staff bypass; /lumaguilds admin view <guild> — inspect without joining")
        sender.sendMessage(lang.msg("spawn_banner.feedback.help"))
        if (sender.hasPermission(PrestigeStaffCommand.PERMISSION)) {
            sender.sendMessage(lang.msg("admin.prestige.help"))
        }
        if (sender.hasPermission(HallStaffCommand.PERMISSION)) {
            sender.sendMessage(lang.msg("admin.hall.help"))
        }
        if (sender.hasPermission(QuestStaffCommand.PERMISSION)) {
            sender.sendMessage(lang.msg("admin.quests.help"))
        }
        sender.sendMessage(lang.msg("admin.migrated.luma_guilds.showhelp.warcutover"))
        sender.sendMessage(lang.msg("admin.sounds.help"))
        sender.sendMessage(lang.msg("admin.migrated.luma_guilds.showhelp.bellclaims_help_show_this_help"))
        sender.sendMessage(lang.msg("admin.migrated.luma_guilds.showhelp.reload_commands_are_for_development_some_changes"))
        sender.sendMessage(lang.msg("admin.migrated.luma_guilds.showhelp.disband_is_for_emergency_use_only_removes"))
        sender.sendMessage(lang.msg("admin.migrated.luma_guilds.showhelp.migrate_transfers_all_data_from_sqlite_to"))
        sender.sendMessage(lang.msg("admin.migrated.luma_guilds.showhelp.override_grants_owner_permissions_in_all_guilds"))
    }

    // REQ-189: values or a <hint> for every argument; see LumaGuildsCompletions.
    override fun onTabComplete(sender: CommandSender, command: Command, alias: String, args: Array<out String>): MutableList<String> =
        completions(sender).complete(args.toList()).toMutableList()

    private fun completions(sender: CommandSender) = LumaGuildsCompletions(
        allowed = { permission ->
            if (permission == LumaGuildsCompletions.OP) sender !is Player || sender.isOp else sender.hasPermission(permission)
        },
        guildNames = { net.lumalyte.lg.utils.GuildResolver.suggestions(guildService) },
        prestige = { name -> prestigeFacts(name) },
    )

    // Tab completion runs on every keypress; keep each guild's facts for a few seconds
    // so it does not read the database each time.
    private val prestigeFactsCache =
        java.util.concurrent.ConcurrentHashMap<UUID, Pair<Long, LumaGuildsCompletions.PrestigeFacts>>()

    private fun prestigeFacts(name: String): LumaGuildsCompletions.PrestigeFacts? {
        val guild = net.lumalyte.lg.utils.GuildResolver.resolveGuildByName(name, guildService) ?: return null
        val now = System.currentTimeMillis()
        prestigeFactsCache[guild.id]?.takeIf { it.first > now }?.let { return it.second }
        return readPrestigeFacts(guild.id)?.also {
            if (prestigeFactsCache.size > FACTS_CACHE_LIMIT) prestigeFactsCache.clear()
            prestigeFactsCache[guild.id] = (now + FACTS_CACHE_MILLIS) to it
        }
    }

    private fun readPrestigeFacts(guildId: UUID): LumaGuildsCompletions.PrestigeFacts? {
        val guild = guildService.getGuild(guildId) ?: return null
        val staff = runCatching { dependencies.prestigeStaffService.value }.getOrNull() ?: return null
        val info = runCatching { staff.info(guild.id) }.getOrNull() ?: return null
        return LumaGuildsCompletions.PrestigeFacts(
            count = info.prestigeCount,
            rewardChoices = runCatching { staff.grantChoices(guild.id).map { it.id } }.getOrDefault(emptyList()),
            tiers = info.history.map { it.tier },
        )
    }

    private companion object {
        const val FACTS_CACHE_MILLIS = 5_000L
        const val FACTS_CACHE_LIMIT = 200
    }
}
