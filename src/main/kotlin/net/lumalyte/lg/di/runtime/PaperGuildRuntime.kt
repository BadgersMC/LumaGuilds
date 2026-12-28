package net.lumalyte.lg.di.runtime

import co.aikar.idb.Database
import kotlinx.coroutines.ExecutorCoroutineDispatcher
import net.lumalyte.lg.LumaGuilds
import net.lumalyte.lg.api.GuildMenuTitleLookup
import net.lumalyte.lg.api.GuildPrestigePerkLookup
import net.lumalyte.lg.api.GuildPrestigePerkLookupImpl
import net.lumalyte.lg.di.nexus.GuildNexusFoundation
import net.lumalyte.lg.infrastructure.services.GuildMenuTitleLookupBukkit
import net.lumalyte.lg.infrastructure.persistence.storage.Storage
import net.lumalyte.lg.infrastructure.services.GuildWebhookStartupSettings
import net.lumalyte.lg.infrastructure.services.GuildWebhookCredentialCipher
import net.lumalyte.lg.infrastructure.services.GuildWebhookManagement
import net.lumalyte.lg.infrastructure.services.LocalGuildWebhookKey
import org.bukkit.Bukkit
import org.bukkit.event.HandlerList
import org.bukkit.plugin.ServicePriority
import java.util.concurrent.ExecutorService
import java.util.concurrent.TimeUnit
import java.util.logging.Level

/** The active runtime: one Nexus context, its typed graph and the storage it was built on. */
internal class ActiveGuildRuntime(
    val foundation: GuildNexusFoundation,
    val graph: GuildRuntimeGraph,
    val storage: Storage<Database>,
)

/**
 * Paper implementation of [GuildRuntimeSteps], replacing the Koin/ACF startup in LumaGuilds.kt.
 *
 * All steps run on the server thread during enable/disable. Bukkit timers remain synchronous
 * where they were synchronous; Nexus-managed coroutine work uses the context's virtual-thread
 * dispatcher. Every acquisition records its release on the [RuntimeShutdown].
 */
internal class PaperGuildRuntime(
    private val plugin: LumaGuilds,
    private val claimsEnabled: Boolean,
    private val commands: GuildCommandRegistration,
) : GuildRuntimeSteps<Storage<Database>, ActiveGuildRuntime> {
    private val logger get() = plugin.logger

    override fun verifyCommandParity() = commands.verify(claimsEnabled)

    override fun prepareConfiguration() {
        plugin.initConfig()
        check(plugin.config.getBoolean("claims_enabled", true) == claimsEnabled) {
            "Claims mode changed while initializing configuration; refusing to open guild storage"
        }
    }

    override fun openStorage(): Storage<Database> = plugin.createStorage(claimsEnabled)

    override fun migrate(storage: Storage<Database>) = plugin.initDatabase(storage, claimsEnabled)

    override fun closeStorage(storage: Storage<Database>) {
        storage.connection.close()
        plugin.logColored("✓ Guild storage closed")
    }

    override fun activate(storage: Storage<Database>): ActiveGuildRuntime {
        val foundation = GuildNexusFoundation.prepare(plugin, storage, claimsEnabled)
        return ActiveGuildRuntime(foundation, NexusGuildRuntimeGraph(foundation.context, claimsEnabled), storage)
    }

    override fun closeContext(context: ActiveGuildRuntime) {
        val executor = (context.foundation.context.dispatchers?.virtualThread as? ExecutorCoroutineDispatcher)
            ?.executor as? ExecutorService
        context.foundation.close()
        // NexusContext.close() requests shutdown without waiting; bound the wait like the legacy executor.
        if (executor != null && !executor.awaitTermination(5, TimeUnit.SECONDS)) {
            logger.warning("Nexus virtual-thread work did not finish within 5 seconds; interrupting remaining tasks")
            executor.shutdownNow()
        }
    }

    override fun publishServices(context: ActiveGuildRuntime, shutdown: RuntimeShutdown) {
        val graph = context.graph
        reconcileRewardAccounts(graph)
        shutdown.register(ShutdownStage.SERVICES, "Bukkit services") { Bukkit.getServicesManager().unregisterAll(plugin) }
        publishGuildServices(plugin, graph, context.storage.dialect, shutdown)
        logColored("✓ Guild service APIs registered in ServicesManager")
    }

    override fun registerIntegrations(context: ActiveGuildRuntime, shutdown: RuntimeShutdown) {
        val graph = context.graph
        // First listener registrations (Apollo) happen here; release every plugin listener in TASKS.
        shutdown.register(ShutdownStage.TASKS, "remaining Bukkit tasks") { plugin.server.scheduler.cancelTasks(plugin) }
        shutdown.register(ShutdownStage.TASKS, "Bukkit listeners") { HandlerList.unregisterAll(plugin) }
        registerPlaceholderExpansion(graph, shutdown)
        registerApollo(graph, shutdown)
        net.lumalyte.lg.infrastructure.services.GuildInvitationManager.initialize(
            graph.guildInvitationRepository,
            context.foundation.context.getBean<net.lumalyte.lg.application.services.GuildBanService>(),
            graph.inviteBlockService,
            notificationProvider = { graph.guildNotificationService },
        )
        net.lumalyte.lg.application.utilities.GoldBalanceButton.initialize(plugin, graph.configService)
    }

    override fun registerListeners(context: ActiveGuildRuntime, shutdown: RuntimeShutdown) {
        val slot = net.lumalyte.lg.infrastructure.services.GuildWebhookRuntimeSlot()
        shutdown.register(ShutdownStage.TASKS, "Guild webhook delivery") { slot.close() }
        GuildListenerRegistration(plugin, context.graph, shutdown, slot).register(claimsEnabled)
        // Companion activity has independent opt-in routes. The webhook slot stays empty until enabled.
        plugin.server.pluginManager.registerEvents(
            net.lumalyte.lg.infrastructure.listeners.GuildWebhookActivityListener(
                publish = { guild, text -> slot.ingress()?.committedActivity(guild, text) },
                cachedPlayerName = { id -> if (Bukkit.isPrimaryThread()) Bukkit.getPlayer(id)?.name else null },
            ), plugin,
        )
        registerWebhooks(context, shutdown, slot)
        val beans = context.foundation.context
        plugin.server.pluginManager.registerEvents(beans.getBean<net.lumalyte.lg.infrastructure.listeners.SecondVaultListener>(), plugin)
        plugin.server.pluginManager.registerEvents(beans.getBean<net.lumalyte.lg.infrastructure.listeners.PrestigeDiscordRoleListener>(), plugin)
        plugin.server.pluginManager.registerEvents(beans.getBean<net.lumalyte.lg.infrastructure.listeners.PrestigeCreditJoinListener>(), plugin)
    }

    private fun registerWebhooks(
        context: ActiveGuildRuntime,
        shutdown: RuntimeShutdown,
        slot: net.lumalyte.lg.infrastructure.services.GuildWebhookRuntimeSlot,
    ) {
        val settings = GuildWebhookStartupSettings.resolve(
            System::getenv, plugin.config.getBoolean("discord-webhooks.enabled", false),
        ) {
            if (context.storage.dialect != net.lumalyte.lg.infrastructure.persistence.storage.SqlDialect.SQLITE) {
                null
            } else try {
                LocalGuildWebhookKey.loadOrCreate(plugin.dataFolder.toPath()) {
                    context.storage.connection.connection.use { connection ->
                        connection.prepareStatement("SELECT 1 FROM guild_discord_webhook_routes LIMIT 1").use { query ->
                            query.executeQuery().use { !it.next() }
                        }
                    }
                }
            } catch (_: Exception) {
                plugin.logger.warning("Check webhook key ownership and permissions or restore the original key.")
                null
            }
        }
        if (!settings.setup && !settings.delivery) return
        val cipher = GuildWebhookCredentialCipher.fromBase64(settings.key)
        if (cipher == null) {
            plugin.logger.warning("Guild webhook setup disabled. A valid webhook key is required.")
            return
        }
        val beans = context.foundation.context
        val handlers = beans.getBean<net.lumalyte.lg.interaction.commands.GuildCommandHandlers>()
        val platforms = beans.getBean<net.lumalyte.lg.application.services.PlatformDetectionService>()
        if (settings.delivery) {
            plugin.server.scheduler.runTaskLater(plugin, Runnable {
                try {
                    val connect = { context.storage.connection.connection }
                    if (startPrivateRelay(plugin, settings, slot, connect) { rose, active ->
                        val management = handlers.webhookManagement ?: return@startPrivateRelay
                        management.tryStartInbox(
                            System.getenv("LUMAGUILDS_DISCORD_INBOX_ENABLED"),
                            available = { active() && plugin.server.pluginManager.isPluginEnabled("DiscordSRV") },
                            create = {
                                val members = context.graph.memberService
                                net.lumalyte.lg.infrastructure.services.DiscordSrvGuildInbox(
                                    plugin, rose, management.inbox, connect, members, beans.getBean(), active,
                                    net.lumalyte.lg.infrastructure.services.CompanionServices(
                                        members, beans.getBean(), beans.getBean(),
                                    ),
                                )
                            },
                            unavailable = { plugin.logger.warning("Guild inbox unavailable. Check DiscordSRV and bot configuration.") },
                        )
                    }) {
                        plugin.logger.info("Guild webhook delivery enabled for opted-in streams.")
                        return@Runnable
                    }
                } catch (_: LinkageError) {
                    // The installed RoseChat may lack the accepted private message hook.
                } catch (_: Exception) {
                    // Provider exceptions may contain credentials.
                }
                plugin.logger.warning("Guild webhook delivery disabled. Check RoseChat channels and the private classifier.")
            }, 40L)
        }
        if (!settings.setup) return
        val management = GuildWebhookManagement(
            plugin, context.storage, cipher, platforms::isBedrockPlayer,
            deliveryActive = { slot.ingress()?.isAvailable() == true },
            activityRouteChanged = { guild -> slot.ingress()?.activityRouteChanged(guild) },
        )
        shutdown.register(ShutdownStage.TASKS, "Guild webhook settings") {
            handlers.webhookManagement = null
            management.close()
        }
        plugin.server.pluginManager.registerEvents(management, plugin)
        handlers.webhookManagement = management
    }

    override fun registerCommands(context: ActiveGuildRuntime, shutdown: RuntimeShutdown) {
        commands.register(plugin, context, claimsEnabled)
    }

    override fun startSchedules(context: ActiveGuildRuntime, shutdown: RuntimeShutdown) {
        GuildScheduleRegistration(plugin, context.graph, context.storage, shutdown).start()
        val beans = context.foundation.context
        val questBars =
            net.lumalyte.lg.interaction.menus.QuestBossBars(
                plugin,
                context.graph.questService,
                context.graph.memberService,
                context.graph.lang,
            )
        shutdown.register(ShutdownStage.INTEGRATIONS, "Quest boss bars") { questBars.close() }
        questBars.start()
        val secondVault = beans.getBean<net.lumalyte.lg.infrastructure.services.SecondVaultService>()
        startOptionalSecondVault(shutdown, secondVault::start, secondVault::stop) { failure ->
            logger.log(Level.SEVERE, "Failed to restore second guild vaults", failure)
        }
        val statues = beans.getBean<net.lumalyte.lg.infrastructure.services.HallStatueService>()
        shutdown.register(ShutdownStage.INTEGRATIONS, "Hall statues") { statues.stop() }
        statues.start()
        val preview = beans.getBean<net.lumalyte.lg.infrastructure.services.HallPreviewService>()
        shutdown.register(ShutdownStage.INTEGRATIONS, "Hall previews") { preview.stop() }
        plugin.server.pluginManager.registerEvents(preview, plugin)
        runCatching { beans.getBean<net.lumalyte.lg.application.services.PrivatePartyRetirement>().run() }
            .onFailure { logger.log(Level.WARNING, "Could not retire old single-guild parties", it) }
        if (context.graph.configService.loadConfig().discordPrestigeRoles.enabled) {
            val roles = beans.getBean<net.lumalyte.lg.application.services.PrestigeDiscordRoleService>()
            val task = plugin.server.scheduler.runTaskTimer(plugin, Runnable {
                roles.reconcileAll().whenComplete { _, error ->
                    if (error != null) logger.log(Level.WARNING, "Prestige Discord reconciliation failed", error)
                }
            }, 1L, 30L * 60 * 20)
            shutdown.register(ShutdownStage.TASKS, "prestige Discord reconciliation") { task.cancel() }
        }
    }

    private fun reconcileRewardAccounts(graph: GuildRuntimeGraph) {
        // Idempotent repair: every live guild must have reward/prestige state before APIs publish.
        try {
            val reconciled = graph.rewardOwnershipRepository.reconcileMissingGuildAccounts()
            if (reconciled > 0) logColored("✓ Initialized Chapter 2 reward/prestige state for $reconciled existing guild(s)")
        } catch (error: Exception) {
            logger.log(
                Level.SEVERE,
                "Failed to reconcile missing guild reward/prestige accounts; affected guilds will remain unavailable until repaired",
                error,
            )
        }
    }

    private fun registerPlaceholderExpansion(graph: GuildRuntimeGraph, shutdown: RuntimeShutdown) {
        if (Bukkit.getPluginManager().getPlugin("PlaceholderAPI") == null) {
            logColored("⚠ PlaceholderAPI not found. LumaGuilds placeholders will not be available.")
            return
        }
        try {
            val expansion = graph.lumaGuildsExpansion ?: return
            if (expansion.register()) {
                shutdown.register(ShutdownStage.INTEGRATIONS, "PlaceholderAPI expansion") { expansion.unregister() }
                logColored("✓ Successfully registered LumaGuilds PlaceholderAPI expansion!")
                logColored("Available placeholders: %lumaguilds_guild_name%, %lumaguilds_guild_tag%, etc.")
            } else {
                logColored("❌ Failed to register LumaGuilds PlaceholderAPI expansion!")
            }
        } catch (e: Exception) {
            // Optional integration: NoClassDefFoundError/LinkageError or API mismatch must not stop startup.
            logger.log(Level.SEVERE, "Error registering PlaceholderAPI expansion: ${e.message}", e)
        } catch (e: LinkageError) {
            logger.log(Level.SEVERE, "PlaceholderAPI expansion classes unavailable: ${e.message}", e)
        }
    }

    private fun registerApollo(graph: GuildRuntimeGraph, shutdown: RuntimeShutdown) {
        val config = plugin.config
        if (!config.getBoolean("apollo.enabled", true)) {
            logColored("⚠ Apollo integration disabled in config")
            return
        }
        if (Bukkit.getPluginManager().getPlugin("Apollo-Bukkit") == null) {
            logColored("⚠ Apollo-Bukkit plugin not found. Lunar Client features unavailable.")
            logColored("  Install Apollo-Bukkit from https://modrinth.com/plugin/lunar-client-apollo")
            return
        }
        try {
            val lunarClientService = graph.lunarClientService
            if (lunarClientService == null || !lunarClientService.isApolloAvailable()) {
                logColored("⚠ Apollo API not responding - features disabled")
                return
            }
            logColored("✓ Successfully initialized Apollo (Lunar Client) integration!")
            logColored("Enhanced features available for Lunar Client users")
            val events = plugin.server.pluginManager
            if (config.getBoolean("apollo.teams.enabled", true)) {
                logColored("  ⭐ Teams Module: Guild members visible on minimap/HUD")
                graph.guildTeamService?.let { teams ->
                    teams.start()
                    shutdown.register(ShutdownStage.INTEGRATIONS, "Apollo team service") { teams.stop() }
                }
                graph.guildTeamListener?.let { events.registerEvents(it, plugin) }
            }
            if (config.getBoolean("apollo.waypoints.enabled", true)) logColored("  📍 Waypoints Module: Guild home navigation")
            if (config.getBoolean("apollo.beams.enabled", true)) logColored("  ⚡ Beams Module: Vault location markers")
            if (config.getBoolean("apollo.borders.enabled", true)) logColored("  🔲 Borders Module: War territory visualization")
            if (config.getBoolean("apollo.notifications.enabled", true)) {
                logColored("  📢 Notifications Module: Rich guild event alerts")
                graph.guildNotificationListener?.let { events.registerEvents(it, plugin) }
            }
            if (config.getBoolean("apollo.richpresence.enabled", true)) {
                logColored("  👥 Rich Presence Module: Discord/Launcher guild status")
                graph.guildRichPresenceListener?.let { events.registerEvents(it, plugin) }
            }
        } catch (e: Exception) {
            logger.log(Level.SEVERE, "Error initializing Apollo integration: ${e.message}", e)
        } catch (e: LinkageError) {
            logger.log(Level.SEVERE, "Apollo integration classes unavailable: ${e.message}", e)
        }
    }

    private fun logColored(message: String) = plugin.logColored(message)
}

/**
 * Publishes LumaGuilds' external Bukkit service contracts from the active graph's singletons.
 * The durable invite-block gate is released first on shutdown, before services unregister.
 */
internal fun publishGuildServices(
    plugin: LumaGuilds,
    graph: GuildRuntimeGraph,
    dialect: net.lumalyte.lg.infrastructure.persistence.storage.SqlDialect,
    shutdown: RuntimeShutdown,
) {
    val services = plugin.server.servicesManager
    services.register(
        net.lumalyte.lg.api.GuildLookup::class.java,
        net.lumalyte.lg.api.GuildLookupImpl(
            graph.guildService, graph.memberService, graph.rankService, graph.bankService, graph.relationService,
        ),
        plugin,
        ServicePriority.Normal,
    )
    net.lumalyte.lg.infrastructure.services.registerGuildShopXpApi(
        plugin,
        graph.guildShopXpRepository,
        graph.configService,
        graph.progressionService,
        completedSale = { sale, guild -> graph.guildAchievementRuntime.shared(guild, "GUILD_SHOP_SALE", receipt = "market:$sale") },
    )
    services.register(
        net.lumalyte.lg.api.GuildVisualLookup::class.java,
        net.lumalyte.lg.api.GuildVisualLookupImpl(graph.guildService, graph.memberService, graph.rankService),
        plugin,
        ServicePriority.Normal,
    )
    services.register(
        net.lumalyte.lg.api.GuildAllianceLookup::class.java,
        net.lumalyte.lg.api.GuildAllianceLookupImpl(graph.relationRepository),
        plugin,
        ServicePriority.Normal,
    )
    // REQ-121: EnthusiaHolidays grants holiday menu themes through this API.
    services.register(
        net.lumalyte.lg.api.GuildCosmeticUnlocks::class.java,
        net.lumalyte.lg.api.GuildCosmeticUnlocksImpl(graph.guildCosmeticUnlockService),
        plugin,
        ServicePriority.Normal,
    )
    // EnthusiaMarket uses these for themed menus and prestige-based guild stall capacity.
    services.register(
        GuildMenuTitleLookup::class.java,
        GuildMenuTitleLookupBukkit(graph.guildService, graph.platformDetectionService),
        plugin,
        ServicePriority.Normal,
    )
    services.register(
        GuildPrestigePerkLookup::class.java,
        GuildPrestigePerkLookupImpl(graph.guildPrestigePerks),
        plugin,
        ServicePriority.Normal,
    )
    // EnthusiaFriends' Block Everywhere blocks guild invites through this API.
    val durableInviteBlocks = graph.durableInviteBlockService
    shutdown.register(ShutdownStage.GATES, "durable invite blocks") { durableInviteBlocks.close() }
    net.lumalyte.lg.infrastructure.services.registerGuildInviteBlocks(
        plugin, dialect, graph.inviteBlockService, durableInviteBlocks,
    )
}
