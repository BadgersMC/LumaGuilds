package net.lumalyte.lg

import net.lumalyte.lg.infrastructure.persistence.storage.SqlDialect
import net.lumalyte.lg.infrastructure.services.LocalGuildWebhookKey
import net.lumalyte.lg.infrastructure.services.GuildWebhookStartupSettings
import net.lumalyte.lg.config.GuildEmojiCatalog
import co.aikar.commands.PaperCommandManager
import co.aikar.idb.Database
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.format.NamedTextColor
import net.lumalyte.lg.application.services.ConfigService
import net.lumalyte.lg.application.services.DailyWarCostsService
import net.lumalyte.lg.application.services.accessibleHomeNames
import net.lumalyte.lg.di.appModule
import net.lumalyte.lg.infrastructure.listeners.ProgressionEventListener
import net.lumalyte.lg.infrastructure.persistence.migrations.MariaDBMigrations
import net.lumalyte.lg.infrastructure.persistence.migrations.SQLiteMigrations
import net.lumalyte.lg.infrastructure.persistence.storage.MariaDBStorage
import net.lumalyte.lg.infrastructure.persistence.storage.SQLiteStorage
import net.lumalyte.lg.infrastructure.persistence.storage.Storage
import net.lumalyte.lg.infrastructure.persistence.storage.VirtualThreadMariaDBStorage
import net.lumalyte.lg.infrastructure.persistence.storage.VirtualThreadSQLiteStorage
import net.lumalyte.lg.infrastructure.placeholders.LumaGuildsExpansion
import net.lumalyte.lg.infrastructure.services.ConfigServiceBukkit
import net.lumalyte.lg.infrastructure.services.DailyWarCostsScheduler
import net.lumalyte.lg.infrastructure.services.LumaGuildsChannelProvider
import net.lumalyte.lg.infrastructure.services.LumaGuildsChannel
import net.lumalyte.lg.infrastructure.services.LumaGuildsChannelType
import net.lumalyte.lg.infrastructure.services.GuildWebhookRuntime
import net.lumalyte.lg.infrastructure.services.GuildWebhookRuntimeSlot
import net.lumalyte.lg.infrastructure.services.GuildDiscordWebhookDispatch
import net.lumalyte.lg.infrastructure.services.GuildWebhookHttpDelivery
import net.lumalyte.lg.domain.values.ChatChannelIds
import dev.rosewood.rosechat.RoseChat
import dev.rosewood.rosechat.api.staff.ChannelClassification
import net.lumalyte.lg.interaction.commands.*
import net.lumalyte.lg.interaction.commands.LumaGuildsCommand
import net.lumalyte.lg.interaction.listeners.*
import net.milkbowl.vault.chat.Chat
import org.bukkit.Bukkit
import org.bukkit.plugin.ServicePriority
import org.bukkit.plugin.java.JavaPlugin
import org.bukkit.scheduler.BukkitScheduler
import org.koin.core.context.GlobalContext.get
import org.koin.core.context.GlobalContext.startKoin
import java.io.File
import java.io.IOException
import java.sql.Connection
import java.sql.DriverManager
import java.sql.SQLException

/**
 * The entry point for the Luma Guilds plugin.
 */
class LumaGuilds : JavaPlugin() {
    @Volatile
    internal lateinit var guildEmojiCatalog: GuildEmojiCatalog
        private set

    private lateinit var commandManager: PaperCommandManager
    var metadata: Chat? = null // Nullable - only initialized if Vault plugin exists
    private lateinit var scheduler: BukkitScheduler
    lateinit var pluginScope: CoroutineScope
    private lateinit var dailyWarCostsScheduler: DailyWarCostsScheduler
    private lateinit var bankInterestScheduler: net.lumalyte.lg.infrastructure.services.BankInterestScheduler
    private lateinit var qualifiedRecruitScheduler: net.lumalyte.lg.infrastructure.services.QualifiedRecruitScheduler
    private var experienceTransactionCleanupScheduler: net.lumalyte.lg.infrastructure.services.ExperienceTransactionCleanupScheduler? = null
    private var chapterRolloverScheduler: net.lumalyte.lg.infrastructure.services.ChapterRolloverScheduler? = null
    private var liteBansStrikeHookRegistered = false
    private var enthusiaStaffStrikeFeed: AutoCloseable? = null
    private var guildWebhookRuntimeSlot: GuildWebhookRuntimeSlot? = null
    private var webhookManagement: net.lumalyte.lg.infrastructure.services.GuildWebhookManagement? = null
    private var inviteBlockLifecycle: net.lumalyte.lg.application.services.DurableInviteBlockService? = null
    internal lateinit var vaultProtectionListener: net.lumalyte.lg.infrastructure.listeners.VaultProtectionListener
    internal var enabledAtMillis: Long = 0L
        private set
    private val componentLogger = getComponentLogger()

    private fun recordCompletedGuildSale(sale: java.util.UUID, guild: java.util.UUID) {
        get().get<net.lumalyte.lg.infrastructure.services.GuildAchievementRuntime>()
            .shared(guild, "GUILD_SHOP_SALE", receipt = "market:$sale")
    }


    /** Initializes persistence, services and optional integrations before registering player-facing listeners. */
    override fun onEnable() {
        enabledAtMillis = System.currentTimeMillis()

        // Initialize PluginKeys with plugin instance (must be first)
        net.lumalyte.lg.common.PluginKeys.initialize(this)

        initConfig()

        // Check if claims are enabled BEFORE initializing database
        val claimsEnabled = config.getBoolean("claims_enabled", true)

        // Create storage based on config (SQLite or MariaDB)
        val storage = createStorage(claimsEnabled)

        // Initialize database with migrations
        initDatabase(storage, claimsEnabled)

        pluginScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        scheduler = server.scheduler
        initialiseVaultDependency()
        initialisePlaceholderAPI()
        commandManager = PaperCommandManager(this)

        // Enable case-insensitive command completion and parsing
        commandManager.enableUnstableAPI("help")

        // Start Koin with modular architecture
        startKoin { modules(appModule(this@LumaGuilds, storage, claimsEnabled)) }

        // Repair the production invariant that every live guild has reward/prestige state.
        // This is idempotent and only inserts accounts that are completely missing.
        try {
            val reconciled = get().get<net.lumalyte.lg.infrastructure.persistence.guilds.RewardOwnershipRepositorySQL>()
                .reconcileMissingGuildAccounts()
            if (reconciled > 0) {
                logColored("✓ Initialized Chapter 2 reward/prestige state for $reconciled existing guild(s)")
            }
        } catch (error: Exception) {
            logger.log(
                java.util.logging.Level.SEVERE,
                "Failed to reconcile missing guild reward/prestige accounts; affected guilds will remain unavailable until repaired",
                error,
            )
        }

        // Register GuildLookup in Bukkit's ServicesManager so EnthusiaMarket
        // (and other plugins) can query guild membership, permissions, and
        // bank balances via the public API.
        val guildLookup = net.lumalyte.lg.api.GuildLookupImpl(
            get().get<net.lumalyte.lg.application.services.GuildService>(),
            get().get<net.lumalyte.lg.application.services.MemberService>(),
            get().get<net.lumalyte.lg.application.services.RankService>(),
            get().get<net.lumalyte.lg.application.services.BankService>(),
            get().get<net.lumalyte.lg.application.services.RelationService>()
        )
        Bukkit.getServicesManager().register(
            net.lumalyte.lg.api.GuildLookup::class.java,
            guildLookup,
            this,
            ServicePriority.Normal
        )
        logColored("✓ GuildLookup registered in ServicesManager for cross-plugin integration")

        net.lumalyte.lg.infrastructure.services.registerGuildShopXpApi(
            this, get().get(), get().get(), get().get(), completedSale = ::recordCompletedGuildSale,
        )
        logColored("✓ GuildShopXpApi v2 registered in ServicesManager for Market purchases")

        val guildVisualLookup = net.lumalyte.lg.api.GuildVisualLookupImpl(
            get().get<net.lumalyte.lg.application.services.GuildService>(),
            get().get<net.lumalyte.lg.application.services.MemberService>(),
            get().get<net.lumalyte.lg.application.services.RankService>()
        )
        Bukkit.getServicesManager().register(
            net.lumalyte.lg.api.GuildVisualLookup::class.java,
            guildVisualLookup,
            this,
            ServicePriority.Normal
        )
        logColored("✓ GuildVisualLookup registered in ServicesManager for cross-plugin integration")
        Bukkit.getServicesManager().register(
            net.lumalyte.lg.api.GuildMenuTitleLookup::class.java,
            net.lumalyte.lg.infrastructure.services.GuildMenuTitleLookupBukkit(get().get(), get().get()),
            this,
            ServicePriority.Normal,
        )
        Bukkit.getServicesManager().register(
            net.lumalyte.lg.api.GuildPrestigePerkLookup::class.java,
            net.lumalyte.lg.api.GuildPrestigePerkLookupImpl(get().get()),
            this,
            ServicePriority.Normal,
        )
        logColored("✓ GuildPrestigePerkLookup registered in ServicesManager for Market stall caps")
        Bukkit.getServicesManager().register(
            net.lumalyte.lg.api.GuildAllianceLookup::class.java,
            net.lumalyte.lg.api.GuildAllianceLookupImpl(get().get()),
            this,
            ServicePriority.Normal,
        )

        // REQ-121: EnthusiaHolidays grants holiday menu themes through this API.
        Bukkit.getServicesManager().register(
            net.lumalyte.lg.api.GuildCosmeticUnlocks::class.java,
            net.lumalyte.lg.api.GuildCosmeticUnlocksImpl(
                get().get<net.lumalyte.lg.application.services.GuildCosmeticUnlockService>()
            ),
            this,
            ServicePriority.Normal
        )
        logColored("✓ GuildCosmeticUnlocks registered in ServicesManager for cross-plugin integration")

        // EnthusiaFriends' Block Everywhere blocks guild invites through this API.
        val durableInviteBlocks = get().get<net.lumalyte.lg.application.services.DurableInviteBlockService>()
        inviteBlockLifecycle = durableInviteBlocks
        net.lumalyte.lg.infrastructure.services.registerGuildInviteBlocks(
            this,
            storage.dialect,
            get().get<net.lumalyte.lg.application.services.InviteBlockService>(),
            durableInviteBlocks,
        )
        logColored("✓ GuildInviteBlocks registered in ServicesManager")

        // Initialize Apollo AFTER Koin is started (requires Koin DI)
        initialiseApolloIntegration()

        // Initialize GuildInvitationManager with the repository from Koin
        net.lumalyte.lg.infrastructure.services.GuildInvitationManager.initialize(
            get().get<net.lumalyte.lg.application.persistence.GuildInvitationRepository>(),
            get().get<net.lumalyte.lg.application.services.InviteBlockService>(),
        )
        // REQ-194: no invites to players banned from the guild.
        val guildBans = get().get<net.lumalyte.lg.application.services.GuildBanService>()
        net.lumalyte.lg.infrastructure.services.GuildInvitationManager.guildBans = guildBans::isBanned
        // Reads enforce the deadline immediately. Sweep old rows at startup and every 15 minutes.
        server.scheduler.runTaskTimer(this, Runnable {
            net.lumalyte.lg.infrastructure.services.GuildInvitationManager.cleanupOldInvites()
        }, 20L, 15L * 60 * 20)

        // Initialize Gold Balance Button
        net.lumalyte.lg.application.utilities.GoldBalanceButton.initialize(this, get().get())

        // Start vault auto-save service
        val vaultAutoSaveService = get().get<net.lumalyte.lg.infrastructure.vault.VaultAutoSaveService>()
        vaultAutoSaveService.start()

        // Start vault backup service (auto-backup every 60 minutes by default)
        val vaultBackupService = get().get<net.lumalyte.lg.application.services.VaultBackupService>()
        vaultBackupService.startAutoBackup(intervalMinutes = 60)
        logColored("✓ Vault auto-backup started (interval: 60 minutes)")

        // Restore vault chests and holograms on server startup
        val vaultService = get().get<net.lumalyte.lg.application.services.GuildVaultService>()
        val hologramService = get().get<net.lumalyte.lg.infrastructure.services.VaultHologramService>()

        // Restore physical chest blocks at saved locations
        val restoredChests = vaultService.restoreAllVaultChests()

        // Start hologram service and recreate all holograms
        hologramService.start()
        hologramService.recreateAllHolograms()
        // REQ-246: second vaults come back after a restart with their chests and holograms.
        try {
            get().get<net.lumalyte.lg.infrastructure.services.SecondVaultService>().start()
        } catch (e: Exception) {
            logColored("❌ Failed to restore second vaults: ${e.message}")
        }

        // Configure command completions (ACF handles this automatically)
        configureCommandCompletions()

        // Log configuration summary now that Koin is initialized
        logConfigurationSummary()

        if (claimsEnabled) {
            registerClaimCommands()
            registerClaimEvents()
            logColored("✓ Claims system enabled")
        } else {
            logColored("⚠ Claims system disabled - all claim features unavailable")
        }

        registerNonClaimCommands()
        val webhookSlot = get().get<GuildWebhookRuntimeSlot>()
        guildWebhookRuntimeSlot = webhookSlot
        val webhooks = GuildWebhookStartupSettings.resolve(
            System::getenv, config.getBoolean("discord-webhooks.enabled", false),
        ) { localGuildWebhookKey(storage) }
        if (webhooks.setup || webhooks.delivery) {
            val cipher = net.lumalyte.lg.infrastructure.services.GuildWebhookCredentialCipher
                .fromBase64(webhooks.key)
            if (cipher == null) {
                logger.warning("Guild webhook setup preview disabled: missing or invalid external key.")
            } else {
                val platforms = get().get<net.lumalyte.lg.application.services.PlatformDetectionService>()
                val management = net.lumalyte.lg.infrastructure.services.GuildWebhookManagement(
                    this, storage, cipher, platforms::isBedrockPlayer,
                    deliveryActive = { webhooks.delivery && webhookSlot.ingress()?.isAvailable() == true },
                    activityRouteChanged = { guild -> webhookSlot.ingress()?.activityRouteChanged(guild) },
                )
                webhookManagement = management
                server.pluginManager.registerEvents(management, this)
                server.pluginManager.registerEvents(
                    net.lumalyte.lg.infrastructure.listeners.GuildWebhookActivityListener(
                        publish = { guild, text ->
                            webhookSlot.ingress()?.committedActivity(guild, text)
                        },
                        cachedPlayerName = { player -> Bukkit.getPlayer(player)?.name },
                    ),
                    this,
                )
                commandManager.registerCommand(GuildWebhookCommand(management, get().get(), get().get(), get().get()))
            }
        }

        registerNonClaimEvents(claimsEnabled)
        if (webhooks.delivery) scheduleGuildWebhookDelivery(storage, webhookSlot, webhooks)

        // Repair Guild.level drift from XP (one-shot at startup; cheap if already in sync).
        try {
            val progressionService = get().get<net.lumalyte.lg.application.services.ProgressionService>()
            val synced = progressionService.syncGuildLevels()
            if (synced > 0) {
                logColored("✓ Synced $synced guild level(s) from stored XP")
            }
        } catch (e: Exception) {
            logger.warning("Failed to sync guild levels from XP: ${e.message}")
        }

        // Initialize daily war costs scheduler
        initDailyWarCostsScheduler()

        // Initialize bank interest scheduler (interest accrual + audit pruning)
        initBankInterestScheduler()

        // Award recruit XP only after a member has remained for seven days.
        initQualifiedRecruitScheduler()

        // Initialize experience transaction cleanup scheduler
        initExperienceTransactionCleanupScheduler()

        // Initialize relation maintenance scheduler (truce expiry + stale-request cleanup)
        initRelationMaintenanceScheduler()

        chapterRolloverScheduler = net.lumalyte.lg.infrastructure.services.ChapterRolloverScheduler(
            this,
            storage,
            net.lumalyte.lg.infrastructure.services.ChapterRatedWarReconciliationGate(
                get().get<net.lumalyte.lg.application.persistence.WarRepository>(),
                get().get<net.lumalyte.lg.infrastructure.services.SeasonalEloCoordinator>(),
            ),
        ).also { it.start() }

        // Start Web API (read-only JSON endpoint for the website)
        try {
            get().get<net.lumalyte.lg.infrastructure.web.WebApiServer>().start()
        } catch (e: Exception) {
            logger.warning("Failed to start Web API server: ${e.message}")
        }

        // Fancy startup message
        displayFancyStartupMessage()
    }

    fun initConfig() {
        // Save default config if it doesn't exist
        saveDefaultConfig()
        val emojis = dataFolder.resolve(GuildEmojiCatalog.FILE)
        if (!emojis.exists()) saveResource(GuildEmojiCatalog.FILE, false)
        guildEmojiCatalog = emojis.bufferedReader(Charsets.UTF_8).use(GuildEmojiCatalog::load)
        net.lumalyte.lg.infrastructure.services.ConfigCompatibilityMigrator.migrate(dataFolder, logger)
        reloadConfig()
    }

    /**
     * Creates the appropriate storage instance based on configuration.
     * Returns either SQLiteStorage or MariaDBStorage with virtual thread support.
     */
    private fun createStorage(claimsEnabled: Boolean): Storage<Database> {
        val databaseType = config.getString("database_type", "sqlite")?.lowercase() ?: "sqlite"
        val useVirtualThreads = config.getBoolean("database.use_virtual_threads", true)

        return when (databaseType) {
            "mariadb", "mysql" -> {
                logColored("🔌 Connecting to MariaDB database...")
                val host = config.getString("mariadb.host", "localhost") ?: "localhost"
                val port = config.getInt("mariadb.port", 3306)
                val database = config.getString("mariadb.database", "lumaguilds") ?: "lumaguilds"
                val username = config.getString("mariadb.username", "root") ?: "root"
                val password = config.getString("mariadb.password", "password") ?: "password"

                // Virtual threads allow much higher pool sizes
                val maxPoolSize = config.getInt("mariadb.pool.maximum_pool_size", if (useVirtualThreads) 50 else 10)
                val minIdle = config.getInt("mariadb.pool.minimum_idle", if (useVirtualThreads) 10 else 2)
                val connectionTimeout = config.getLong("mariadb.pool.connection_timeout", 30000)
                val idleTimeout = config.getLong("mariadb.pool.idle_timeout", 600000)
                val maxLifetime = config.getLong("mariadb.pool.max_lifetime", 1800000)

                try {
                    val storage = if (useVirtualThreads) {
                        logColored("⚡ Using virtual threads for database operations")
                        VirtualThreadMariaDBStorage(
                            host = host,
                            port = port,
                            database = database,
                            username = username,
                            password = password,
                            maxPoolSize = maxPoolSize,
                            minIdle = minIdle,
                            connectionTimeout = connectionTimeout,
                            idleTimeout = idleTimeout,
                            maxLifetime = maxLifetime
                        )
                    } else {
                        MariaDBStorage(
                            host = host,
                            port = port,
                            database = database,
                            username = username,
                            password = password,
                            maxPoolSize = maxPoolSize,
                            minIdle = minIdle,
                            connectionTimeout = connectionTimeout,
                            idleTimeout = idleTimeout,
                            maxLifetime = maxLifetime
                        )
                    }
                    logColored("✓ Successfully connected to MariaDB at $host:$port/$database")
                    storage
                } catch (e: SQLException) {
                    logColored("❌ Failed to connect to MariaDB: ${e.message}")
                    e.printStackTrace()
                    throw RuntimeException("Failed to initialize MariaDB storage - database connection error", e)
                } catch (e: IllegalArgumentException) {
                    logColored("❌ Invalid MariaDB configuration: ${e.message}")
                    e.printStackTrace()
                    throw RuntimeException("Failed to initialize MariaDB storage - invalid configuration", e)
                } catch (e: NoSuchMethodError) {
                    logColored("⚠ Virtual threads not available - falling back to platform threads")
                    logColored("Virtual threads are unavailable on this Java runtime")
                    MariaDBStorage(
                        host = host,
                        port = port,
                        database = database,
                        username = username,
                        password = password,
                        maxPoolSize = 10,
                        minIdle = 2,
                        connectionTimeout = connectionTimeout,
                        idleTimeout = idleTimeout,
                        maxLifetime = maxLifetime
                    )
                }
            }
            else -> {
                logColored("💾 Using SQLite database...")
                try {
                    val storage = if (useVirtualThreads) {
                        logColored("⚡ Using virtual threads for database operations")
                        VirtualThreadSQLiteStorage(dataFolder)
                    } else {
                        SQLiteStorage(dataFolder)
                    }
                    val databaseFile = File(dataFolder, "lumaguilds.db")
                    logColored("✓ SQLite database initialized at ${databaseFile.absolutePath}")
                    storage
                } catch (e: SQLException) {
                    logColored("❌ Failed to initialize SQLite database: ${e.message}")
                    e.printStackTrace()
                    throw RuntimeException("Failed to initialize SQLite storage - database error", e)
                } catch (e: IOException) {
                    logColored("❌ Failed to create SQLite database file: ${e.message}")
                    e.printStackTrace()
                    throw RuntimeException("Failed to initialize SQLite storage - file system error", e)
                } catch (e: NoSuchMethodError) {
                    logColored("⚠ Virtual threads not available - falling back to platform threads")
                    logColored("Virtual threads are unavailable on this Java runtime")
                    SQLiteStorage(dataFolder)
                }
            }
        }
    }

    private fun logConfigurationSummary() {
        val configService = ConfigServiceBukkit(this.config)
        val config = configService.loadConfig()

        // Basic config info
        logColored("📋 Configuration loaded: ${this.config.getKeys(false).size} top-level keys")

        // Claims system status
        val claimsStatus = if (config.claimsEnabled) {
            "✓ Claims system enabled"
        } else {
            "⚠ Claims system disabled"
        }
        logColored(claimsStatus)

        // Guild system info
        logColored("🏰 Guild system: Max ${config.guild.maxGuildCount} guilds, Max ${config.guild.maxMembersPerGuild} members/guild")

        // Progression system info
        logColored("📈 Progression: XP rate ${config.progression.playerKillXp} (player kills), ${config.progression.cropBreakXp} (crops)")

        // War system info
        logColored("⚔️ War system: Kill-based objectives, High-stakes wagering")
    }

    /**
     * Initializes the database with migrations based on storage type.
     * For SQLite: uses SQLiteMigrations
     * For MariaDB: uses MariaDBMigrations
     */
    fun initDatabase(storage: Storage<Database>, claimsEnabled: Boolean) {
        // Ensure the plugin data folder exists
        if (!dataFolder.exists()) {
            dataFolder.mkdirs()
            logger.info("Created plugin data folder: ${dataFolder.absolutePath}")
        }

        try {
            when (storage) {
                is SQLiteStorage, is VirtualThreadSQLiteStorage -> {
                    logColored("🔄 Running SQLite migrations...")

                    try {
                        // Use the storage's HikariCP connection to ensure schema changes are visible
                        storage.connection.getConnection().use { connection ->
                            val migrator = SQLiteMigrations(this, connection, claimsEnabled)
                            migrator.migrate()
                        }
                        logColored("✓ SQLite migrations completed successfully")
                    } catch (e: SQLException) {
                        logColored("❌ Failed to run SQLite migrations: ${e.message}")
                        e.printStackTrace()
                        throw RuntimeException("Failed to run SQLite migrations - database error", e)
                    }
                }
                is MariaDBStorage, is VirtualThreadMariaDBStorage -> {
                    logColored("🔄 Running MariaDB migrations...")
                    // Get MariaDB connection details from config for migration
                    val host = config.getString("mariadb.host", "localhost") ?: "localhost"
                    val port = config.getInt("mariadb.port", 3306)
                    val database = config.getString("mariadb.database", "lumaguilds") ?: "lumaguilds"
                    val username = config.getString("mariadb.username", "root") ?: "root"
                    val password = config.getString("mariadb.password", "password") ?: "password"

                    val jdbcUrl = "jdbc:mariadb://$host:$port/$database?useSSL=false&allowPublicKeyRetrieval=true"
                    var migrationConnection: Connection? = null
                    try {
                        migrationConnection = DriverManager.getConnection(jdbcUrl, username, password)
                        val migrator = MariaDBMigrations(this, migrationConnection)
                        migrator.migrate()
                        logColored("✓ MariaDB migrations completed successfully")
                    } finally {
                        migrationConnection?.let {
                            try {
                                if (!it.isClosed) {
                                    it.close()
                                }
                            } catch (e: SQLException) {
                                logColored("❌ Failed to close migration connection: ${e.message}")
                            }
                        }
                    }
                }
                else -> {
                    logColored("⚠ Unknown storage type: ${storage::class.simpleName}")
                }
            }
        } catch (e: RuntimeException) {
            // Re-throw RuntimeException from migration failures
            throw e
        } catch (e: SQLException) {
            logColored("❌ Unexpected database error during initialization: ${e.message}")
            e.printStackTrace()
            throw RuntimeException("Failed to initialize database - unexpected SQL error", e)
        }
    }

    /**
     * Displays a fancy startup message with gradient coloring and occasional secret meme text.
     */
    private fun displayFancyStartupMessage() {
        // 10% chance for secret meme :>)
        if ((0..9).random() == 0) {
            // Use the hidden system validator for secret messages
            try {
                val validator = net.lumalyte.lg.infrastructure.hidden.SystemValidator(pluginMeta.version)
                validator.validateAndDisplaySecretMessage()
            } catch (e: Exception) {
                // Fallback to regular message if hidden class fails
                displayGradientText()
            }
            return
        }

        // Main fancy gradient text
        displayGradientText()
    }

    /**
     * Parses a priority string into an EventPriority enum value.
     * Valid values: LOWEST, LOW, NORMAL, HIGH, HIGHEST, MONITOR
     * Defaults to NORMAL if invalid.
     */
    private fun parsePriority(priorityString: String): org.bukkit.event.EventPriority {
        return when (priorityString.uppercase()) {
            "LOWEST" -> org.bukkit.event.EventPriority.LOWEST
            "LOW" -> org.bukkit.event.EventPriority.LOW
            "NORMAL" -> org.bukkit.event.EventPriority.NORMAL
            "HIGH" -> org.bukkit.event.EventPriority.HIGH
            "HIGHEST" -> org.bukkit.event.EventPriority.HIGHEST
            "MONITOR" -> org.bukkit.event.EventPriority.MONITOR
            else -> {
                componentLogger.warn(Component.text("⚠ Invalid event priority '$priorityString', defaulting to NORMAL").color(NamedTextColor.YELLOW))
                org.bukkit.event.EventPriority.NORMAL
            }
        }
    }

    /**
     * Logs a message with proper console colors using Paper's component logger.
     */
    private fun logColored(message: String) {
        val component = when {
            message.contains("✓") || message.contains("Enabled") -> Component.text(message).color(NamedTextColor.GREEN)
            message.contains("⚠") || message.contains("disabled") -> Component.text(message).color(NamedTextColor.YELLOW)
            message.contains("❌") || message.contains("Failed") -> Component.text(message).color(NamedTextColor.RED)
            message.contains("🏰") || message.contains("Guild") -> Component.text(message).color(NamedTextColor.AQUA)
            message.contains("📈") || message.contains("Progression") -> Component.text(message).color(NamedTextColor.LIGHT_PURPLE)
            message.contains("⚔️") || message.contains("War") -> Component.text(message).color(NamedTextColor.GOLD)
            message.contains("♥") || message.contains("Made with") -> Component.text(message).color(NamedTextColor.LIGHT_PURPLE)
            else -> Component.text(message)
        }
        componentLogger.info(component)
    }

    /**
     * Strips console control characters from logged messages to prevent issues with
     * external logging systems (Discord bots, log files, etc.)
     *
     * Based on: https://www.spigotmc.org/threads/solved-issues-with-colored-console-output.558614/
     * Removes DEL character (\u007F) and ANSI escape sequences that cause issues in external systems.
     */
    private fun stripConsoleControlChars(message: String): String {
        return message
            // Remove DEL character followed by color codes (primary issue from forum post)
            .replace(Regex("(?i)\\u007F[0-9A-FK-ORX]"), "")
            // Remove ANSI escape sequences (additional cleanup)
            .replace(Regex("\\u001B\\[[0-9;]*m"), "")
            // Remove other common control characters
            .replace(Regex("[\\u0000-\\u001F\\u007F-\\u009F]"), "")
    }

    /**
     * Displays the main gradient-colored startup text with one color per line.
     * Creates a Vice City-style aesthetic.
     */
    private fun displayGradientText() {
        // Simple ASCII art for LumaGuilds
        val asciiLines = listOf(
            " _                                ____         _  _      _      ",
            "| |     _   _  _ __ ___    __ _  / ___| _   _ (_)| |  __| | ___ ",
            "| |    | | | || '_ ` _ \\  / _` || |  _ | | | || || | / _` |/ __|",
            "| |___ | |_| || | | | | || (_| || |_| || |_| || || || (_| |\\__ \\",
            "|_____| \\__,_||_| |_| |_| \\__,_| \\____| \\__,_||_||_| \\__,_||___/"
        )

        // Gradient colors from cyan to magenta (one color per line)
        // ANSI 256-color codes: 51 (cyan) -> 201 (magenta)
        val lineColors = listOf(51, 123, 165, 177, 201)

        // Apply one color per line
        asciiLines.forEachIndexed { index, line ->
            val colorCode = lineColors[index]
            server.consoleSender.sendMessage("\u001B[38;5;${colorCode}m$line\u001B[0m")
        }

        // Simple text messages
        logColored("✨ LumaGuilds v${description.version} has been Enabled!")
        logColored("Enhanced guild system with parties, progression, and wars!")
        logColored("Made with ♥ by BadgersMC & mizarc")
    }


    /**
     * Test method to preview the startup messages (can be called from console for testing)
     */
    fun previewStartupMessages() {
        logger.info("=== PREVIEWING STARTUP MESSAGES ===")
        displayFancyStartupMessage()
        logger.info("=== END PREVIEW ===")
    }

    /**
     * Test method to preview the secret easter egg (for developers only)
     */
    fun previewSecretEasterEgg() {
        logger.info("=== PREVIEWING SECRET EASTER EGG ===")
        try {
            val validator = net.lumalyte.lg.infrastructure.hidden.SystemValidator(pluginMeta.version)
            validator.validateAndDisplaySecretMessage()
        } catch (e: Exception) {
            logger.warning("Could not load secret easter egg: ${e.message}")
        }
        logger.info("=== END SECRET PREVIEW ===")
    }


    private fun initialiseVaultDependency() {
        if (Bukkit.getPluginManager().getPlugin("Vault") != null) {
            server.servicesManager.getRegistration(Chat::class.java)?.let { metadata = it.provider }
            logger.info(Chat::class.java.toString())
        }
    }

    /**
     * Registers the PlaceholderAPI expansion if PlaceholderAPI is available.
     */
    private fun initialisePlaceholderAPI() {
        if (Bukkit.getPluginManager().getPlugin("PlaceholderAPI") != null) {
            try {
                val expansion = LumaGuildsExpansion()
                if (expansion.register()) {
                    logColored("✓ Successfully registered LumaGuilds PlaceholderAPI expansion!")
                    logColored("Available placeholders: %lumaguilds_guild_name%, %lumaguilds_guild_tag%, etc.")
                } else {
                    logColored("❌ Failed to register LumaGuilds PlaceholderAPI expansion!")
                }
            } catch (e: Exception) {
                // Broad exception handling acceptable here - optional integration shouldn't crash plugin
                // Can fail due to: NoClassDefFoundError, LinkageError, version incompatibilities
                logger.severe("Error registering PlaceholderAPI expansion: ${e.message}")
                e.printStackTrace()
            }
        } else {
            logColored("⚠ PlaceholderAPI not found. LumaGuilds placeholders will not be available.")
        }
    }

    /**
     * Initializes Apollo (Lunar Client) integration if available.
     * Provides enhanced features for Lunar Client users through Apollo API.
     */
    private fun initialiseApolloIntegration() {
        if (!config.getBoolean("apollo.enabled", true)) {
            logColored("⚠ Apollo integration disabled in config")
            return
        }

        if (Bukkit.getPluginManager().getPlugin("Apollo-Bukkit") != null) {
            try {
                val lunarClientService = get().getOrNull<net.lumalyte.lg.application.services.apollo.LunarClientService>()
                if (lunarClientService != null && lunarClientService.isApolloAvailable()) {
                    logColored("✓ Successfully initialized Apollo (Lunar Client) integration!")
                    logColored("Enhanced features available for Lunar Client users")

                    // Log enabled features and start services
                    if (config.getBoolean("apollo.teams.enabled", true)) {
                        logColored("  ⭐ Teams Module: Guild members visible on minimap/HUD")

                        // Start GuildTeamService
                        val guildTeamService = get().getOrNull<net.lumalyte.lg.infrastructure.services.apollo.GuildTeamService>()
                        guildTeamService?.start()

                        // Register GuildTeamListener
                        val guildTeamListener = get().getOrNull<net.lumalyte.lg.infrastructure.listeners.apollo.GuildTeamListener>()
                        if (guildTeamListener != null) {
                            server.pluginManager.registerEvents(guildTeamListener, this)
                        }
                    }
                    if (config.getBoolean("apollo.waypoints.enabled", true)) {
                        logColored("  📍 Waypoints Module: Guild home navigation")
                    }
                    if (config.getBoolean("apollo.beams.enabled", true)) {
                        logColored("  ⚡ Beams Module: Vault location markers")
                    }
                    if (config.getBoolean("apollo.borders.enabled", true)) {
                        logColored("  🔲 Borders Module: War territory visualization")
                    }
                    if (config.getBoolean("apollo.notifications.enabled", true)) {
                        logColored("  📢 Notifications Module: Rich guild event alerts")

                        // Register GuildNotificationListener
                        val notificationListener = get().getOrNull<net.lumalyte.lg.infrastructure.listeners.apollo.GuildNotificationListener>()
                        if (notificationListener != null) {
                            server.pluginManager.registerEvents(notificationListener, this)
                        }
                    }
                    if (config.getBoolean("apollo.richpresence.enabled", true)) {
                        logColored("  👥 Rich Presence Module: Discord/Launcher guild status")

                        // Register GuildRichPresenceListener
                        val richPresenceListener = get().getOrNull<net.lumalyte.lg.infrastructure.listeners.apollo.GuildRichPresenceListener>()
                        if (richPresenceListener != null) {
                            server.pluginManager.registerEvents(richPresenceListener, this)
                        }
                    }
                } else {
                    logColored("⚠ Apollo API not responding - features disabled")
                }
            } catch (e: Exception) {
                // Broad exception handling acceptable here - optional integration shouldn't crash plugin
                // Can fail due to: NoClassDefFoundError, LinkageError, API version mismatch
                logger.severe("Error initializing Apollo integration: ${e.message}")
                e.printStackTrace()
            }
        } else {
            logColored("⚠ Apollo-Bukkit plugin not found. Lunar Client features unavailable.")
            logColored("  Install Apollo-Bukkit from https://modrinth.com/plugin/lunar-client-apollo")
        }
    }

    /**
     * Configures basic command completions using ACF's built-in system.
     * ACF automatically handles tab completion through @CommandCompletion annotations
     * on command methods, providing case-insensitive completion out of the box.
     */
    private fun configureCommandCompletions() {
        // ACF handles tab completion automatically through @CommandCompletion annotations
        // Register custom async completions for dynamic data

        // Register custom player name completion for all online players
        commandManager.commandCompletions.registerAsyncCompletion("allplayers") { context ->
            Bukkit.getOnlinePlayers().map { it.name }
        }

        commandManager.commandCompletions.registerAsyncCompletion("guildmembers") { context ->
            val player = context.player ?: return@registerAsyncCompletion emptyList()
            val guildService = get().get<net.lumalyte.lg.application.services.GuildService>()
            val memberService = get().get<net.lumalyte.lg.application.services.MemberService>()
            val guilds = guildService.getPlayerGuilds(player.uniqueId)
            if (guilds.isEmpty()) return@registerAsyncCompletion emptyList()
            val guild = guilds.first()
            memberService.getGuildMembers(guild.id)
                .filter { it.playerId != player.uniqueId }
                .mapNotNull { Bukkit.getOfflinePlayer(it.playerId).name }
        }

        // REQ-194: /g unban offers the guild's banned players.
        commandManager.commandCompletions.registerAsyncCompletion("guildbans") { context ->
            val player = context.player ?: return@registerAsyncCompletion emptyList()
            val guild = get().get<net.lumalyte.lg.application.services.GuildService>()
                .getPlayerGuilds(player.uniqueId).firstOrNull() ?: return@registerAsyncCompletion emptyList()
            get().get<net.lumalyte.lg.application.services.GuildBanService>().bans(guild.id)
                .mapNotNull { Bukkit.getOfflinePlayer(it.playerId).name }
                .ifEmpty { listOf("<player>") }
        }

        // REQ-189: /g sethome offers the guild's existing homes (to move one) and a hint for a new name.
        commandManager.commandCompletions.registerAsyncCompletion("sethomenames") { context ->
            val player = context.player ?: return@registerAsyncCompletion listOf("<name>")
            val guildService = get().get<net.lumalyte.lg.application.services.GuildService>()
            val guild = guildService.getPlayerGuilds(player.uniqueId).firstOrNull()
                ?: return@registerAsyncCompletion listOf("<name>")
            guildService.getHomes(guild.id).homeNames.sorted() + "<name>"
        }

        // REQ-189: /g help topics.
        commandManager.commandCompletions.registerCompletion("helptopics") { _ ->
            net.lumalyte.lg.interaction.help.HelpTopics.all.map { it.slug }
        }

        commandManager.commandCompletions.registerAsyncCompletion("guilds") { _ ->
            val guildService = get().get<net.lumalyte.lg.application.services.GuildService>()
            net.lumalyte.lg.utils.GuildResolver.suggestions(guildService)
        }

        // Pending invites for the executing player (used by /g decline, /g join in closed guilds)
        commandManager.commandCompletions.registerAsyncCompletion("pendinginvites") { context ->
            val player = context.player ?: return@registerAsyncCompletion emptyList()
            net.lumalyte.lg.infrastructure.services.GuildInvitationManager.getInvites(player.uniqueId)
                .map { (_, guildName) -> net.lumalyte.lg.utils.ColorCodeUtils.stripAllFormatting(guildName).trim() }
                .filter { it.isNotBlank() }
                .distinct()
                .sorted()
        }

        // Guilds OR online player names — used by /g info, which supports both.
        commandManager.commandCompletions.registerAsyncCompletion("guildsorplayers") { _ ->
            val guildService = get().get<net.lumalyte.lg.application.services.GuildService>()
            val guildNames = net.lumalyte.lg.utils.GuildResolver.suggestions(guildService)
            val playerNames = Bukkit.getOnlinePlayers().mapNotNull { it.name }
            (guildNames + playerNames).distinct().sorted()
        }

        // Ally guilds whose ally-home the executing player can teleport to.
        // Includes the player's OWN guild (gated by canUseOwnAllyHome) plus every active ALLY
        // that has an ally-home set and passes canUseAllyHome (rank perm + inbound whitelist).
        commandManager.commandCompletions.registerAsyncCompletion("allyguilds") { context ->
            val player = context.player ?: return@registerAsyncCompletion emptyList()
            val guildService = get().get<net.lumalyte.lg.application.services.GuildService>()
            val guilds = guildService.getPlayerGuilds(player.uniqueId)
            if (guilds.isEmpty()) return@registerAsyncCompletion emptyList()
            val sourceGuild = guilds.first()
            val results = mutableListOf<String>()
            // Own guild's ally-home, when set and the player's rank may use it.
            if (sourceGuild.allyHome != null &&
                guildService.canUseOwnAllyHome(player.uniqueId, sourceGuild.id)) {
                results.add(sourceGuild.name)
            }
            guildService.getAllyHomeEntries(sourceGuild.id)
                .filter { e -> e.guildId?.let { guildService.canUseAllyHome(player.uniqueId, sourceGuild.id, it, e.slot) } == true }
                .mapTo(results) { it.guildName }
            results.distinct().sorted()
        }

        commandManager.commandCompletions.registerAsyncCompletion("guildhomes") { context ->
            val player = context.player ?: return@registerAsyncCompletion emptyList()
            val guildService = get().get<net.lumalyte.lg.application.services.GuildService>()
            val guilds = guildService.getPlayerGuilds(player.uniqueId)
            if (guilds.isEmpty()) return@registerAsyncCompletion emptyList()
            val guild = guilds.first()
            guildService.getHomes(guild.id).homeNames.toList()
        }

        // Current membership/rank caches are read on the server thread, like the home command.
        commandManager.commandCompletions.registerCompletion("guildaccessiblehomes") { context ->
            val player = context.player ?: return@registerCompletion emptyList()
            val service = get().get<net.lumalyte.lg.application.services.GuildService>()
            val guild = service.getPlayerGuilds(player.uniqueId).firstOrNull()
            if (guild == null) emptyList() else service.accessibleHomeNames(player.uniqueId, guild.id)
        }

        // Register unlocked emojis completion (shows only emojis the player has permission to use)
        commandManager.commandCompletions.registerAsyncCompletion("unlockedemojis") { context ->
            val player = context.player ?: return@registerAsyncCompletion emptyList()
            val nexoEmojiService = get().get<net.lumalyte.lg.infrastructure.services.NexoEmojiService>()

            // Get emoji names player has permission for and format as :emojiname:
            val guildId = get().get<net.lumalyte.lg.application.services.GuildService>()
                .getPlayerGuilds(player.uniqueId).firstOrNull()?.id
            nexoEmojiService.getPlayerUnlockedEmojis(player, guildId).map { emojiName ->
                ":$emojiName:"
            }
        }

        // Register parties completion (shows available parties for the player)
        // REQ-221: the player's guild party, by name (or "party" when it has none).
        commandManager.commandCompletions.registerAsyncCompletion("guildparty") { context ->
            val player = context.player ?: return@registerAsyncCompletion emptyList()
            val partyService = get().get<net.lumalyte.lg.application.services.PartyService>()
            val guildService = get().get<net.lumalyte.lg.application.services.GuildService>()
            guildService.getPlayerGuilds(player.uniqueId).flatMap { partyService.getActivePartiesForGuild(it.id) }
                .filter { !it.isPrivateParty() }
                .map { it.name ?: "party" }
                .distinct()
        }
    }

    /**
     * Registers claim-related commands.
     */
    private fun registerClaimCommands() {
        commandManager.registerCommand(ClaimListCommand())
        commandManager.registerCommand(ClaimCommand())
        commandManager.registerCommand(InfoCommand())
        commandManager.registerCommand(RenameCommand())
        commandManager.registerCommand(DescriptionCommand())
        commandManager.registerCommand(PartitionsCommand())
        commandManager.registerCommand(AddFlagCommand())
        commandManager.registerCommand(RemoveFlagCommand())
        commandManager.registerCommand(TrustListCommand())
        commandManager.registerCommand(TrustCommand())
        commandManager.registerCommand(TrustAllCommand())
        commandManager.registerCommand(UntrustCommand())
        commandManager.registerCommand(UntrustAllCommand())
        commandManager.registerCommand(RemoveCommand())
        commandManager.registerCommand(ClaimOverrideCommand())
        commandManager.registerCommand(ClaimMenuCommand())
    }

    /**
     * Registers non-claim commands (guilds, etc.).
     */
    private fun registerNonClaimCommands() {
        val guildCommands = GuildCommand()
        commandManager.registerCommand(guildCommands)
        val partyChatCommand = PartyChatCommand()
        commandManager.registerCommand(partyChatCommand)
        commandManager.registerCommand(net.lumalyte.lg.interaction.commands.PartyCommand(partyChatCommand))
        commandManager.registerCommand(QuickGuildChatCommand(guildCommands))
        commandManager.registerCommand(QuickAllyChatCommand(guildCommands))
        commandManager.registerCommand(QuickModChatCommand())
        commandManager.registerCommand(QuickAnnounceCommand())
        commandManager.registerCommand(
            net.lumalyte.lg.interaction.commands
                .FullscreenAnnounceCommand(),
        )

        // Register LumaGuilds admin command
        getCommand("lumaguilds")?.setExecutor(LumaGuildsCommand())
        getCommand("lumaguilds")?.tabCompleter = LumaGuildsCommand()

        // Register Bedrock cache stats command
        getCommand("bedrockcachestats")?.setExecutor(BedrockCacheStatsCommand())

        // Register Vault Rollback admin command
        val vaultRollbackCommand = net.lumalyte.lg.interaction.commands.admin.VaultRollbackCommand(
            get().get(),
            get().get()
        )
        getCommand("vaultrollback")?.setExecutor(vaultRollbackCommand)
        getCommand("vaultrollback")?.tabCompleter = vaultRollbackCommand

        // Register Bank Credit admin command
        val bankCreditCommand = net.lumalyte.lg.interaction.commands.admin.BankCreditCommand(
            get().get()
        )
        getCommand("bankcredit")?.setExecutor(bankCreditCommand)
        getCommand("bankcredit")?.tabCompleter = bankCreditCommand

        // Register Remove Vault admin command
        val removeVaultCommand = net.lumalyte.lg.interaction.commands.admin.RemoveVaultCommand(
            get().get(),
            get().get()
        )
        getCommand("removevault")?.setExecutor(removeVaultCommand)
        getCommand("removevault")?.tabCompleter = removeVaultCommand

        logColored("✓ Admin commands registered (/lumaguilds, /bellclaims, /vaultrollback, /bankcredit, /removevault)")
        logColored("✓ Bedrock cache stats command registered (/bedrockcachestats)")
    }

    /**
     * Registers claim-related listeners.
     */
    private fun registerClaimEvents() {
        server.pluginManager.registerEvents(BlockLaunchListener(this), this)
        server.pluginManager.registerEvents(ClaimAnchorListener(), this)
        server.pluginManager.registerEvents(ClaimDestructionListener(), this)
        server.pluginManager.registerEvents(EditToolListener(), this)
        server.pluginManager.registerEvents(EditToolVisualisingListener(this), this)
        server.pluginManager.registerEvents(HarvestReplantListener(), this)
        server.pluginManager.registerEvents(MoveToolListener(), this)
        server.pluginManager.registerEvents(PartitionUpdateListener(), this)
        server.pluginManager.registerEvents(PlayerClaimProtectionListener(), this)
        server.pluginManager.registerEvents(ClaimPvpProtectionListener(), this)
        server.pluginManager.registerEvents(ToolRemovalListener(), this)
        server.pluginManager.registerEvents(WorldClaimProtectionListener(), this)
        server.pluginManager.registerEvents(CloseInventoryListener(), this)
        server.pluginManager.registerEvents(net.lumalyte.lg.interaction.listeners.MenuDragProtectionListener(), this)
    }

    /**
     * Registers non-claim listeners.
     */
    private fun registerNonClaimEvents(claimsEnabled: Boolean) {
        // Use the DI instance of ChatInputListener to avoid duplicate instances
        val chatInputListener = get().get<ChatInputListener>()
        server.pluginManager.registerEvents(chatInputListener, this)

        val config = get().get<ConfigService>().loadConfig()

        // Guild chat is owned by RoseChat's LumaGuildsChannel hook. The /g chat command
        // delegates to GuildChatListener.toggleGuildChat which switches the player's
        // RoseChat channel — no AsyncChatEvent interception needed here. The listener
        // is still resolved from DI so the GuildCommand injection remains valid.
        get().get<net.lumalyte.lg.interaction.listeners.GuildChatListener>()
        logColored("✓ /g chat wired to RoseChat guild channel")

        // Register party chat listener with configurable priority (auto-routes messages to party after /pc switch)
        val partyChatListener = PartyChatListener()
        val priority = parsePriority(config.party.partyChatListenerPriority)
        server.pluginManager.registerEvent(
            io.papermc.paper.event.player.AsyncChatEvent::class.java,
            partyChatListener,
            priority,
            { _, event -> partyChatListener.onPlayerChat(event as io.papermc.paper.event.player.AsyncChatEvent) },
            this,
            false // ignoreCancelled=false: run even if RoseChat/other plugins already cancelled
        )
        @Suppress("DEPRECATION")
        server.pluginManager.registerEvent(
            org.bukkit.event.player.AsyncPlayerChatEvent::class.java,
            partyChatListener,
            org.bukkit.event.EventPriority.LOWEST,
            { _, event -> partyChatListener.onLegacyChat(event as org.bukkit.event.player.AsyncPlayerChatEvent) },
            this,
            false,
        )
        logColored("✓ Party chat auto-routing registered (priority: ${config.party.partyChatListenerPriority})")

        server.pluginManager.registerEvents(BannerSelectionListener(), this)
        server.pluginManager.registerEvents(BannerFuelPreventionListener(), this)
        server.pluginManager.registerEvents(
            get().get<net.lumalyte.lg.infrastructure.listeners.WarBannerListener>(),
            this,
        )
        server.pluginManager.registerEvents(
            get().get<net.lumalyte.lg.infrastructure.listeners.SpawnBannerListener>(),
            this,
        )
        val spawnBannerService = get().get<net.lumalyte.lg.infrastructure.services.SpawnBannerServiceBukkit>()
        val mastery = get().get<net.lumalyte.lg.infrastructure.services.GuildAchievementRuntime>()
        get().get<net.lumalyte.lg.infrastructure.services.GuildLeaderboardProjectionService>().start(onMasteryRanks = { ranks ->
            if (server.onlinePlayers.isNotEmpty()) ranks.forEach { (guildId, rank) ->
                mastery.shared(guildId, "GUILD_LEADERBOARD_RANK", rank.toString(), absolute = true)
            }
        }) { changed ->
            changed.forEach { key ->
                spawnBannerService.refreshLeaderboard(key.type, key.period)
            }
        }
        spawnBannerService.start()
        server.pluginManager.registerEvents(net.lumalyte.lg.interaction.listeners.GuildVaultCraftingPreventionListener(), this)
        server.pluginManager.registerEvents(GuildVaultFuelPreventionListener(), this)

        // REQ-289: bannerman (the guild banner on members' backs) is removed. Its listener and tick task are no
        // longer started; the sweep still clears any banner displays an older build left in the world.
        get().get<net.lumalyte.lg.infrastructure.bukkit.bannerman.BannermanRenderService>().sweepOrphans()

        // Register progression event listener
        val progressionEventListener = get().get<ProgressionEventListener>()
        server.pluginManager.registerEvents(progressionEventListener, this)

        // REQ-154: credit members for their guild's prestiges when they join.
        server.pluginManager.registerEvents(
            get().get<net.lumalyte.lg.infrastructure.listeners.PrestigeCreditJoinListener>(), this,
        )

        val questProgressListener = get().get<net.lumalyte.lg.infrastructure.listeners.QuestProgressListener>()
        server.pluginManager.registerEvents(questProgressListener, this)
        try {
            get().get<net.lumalyte.lg.infrastructure.services.WeeklyQuestCoordinator>().start(this)
            logColored("✓ Weekly quest coordinator started")
        } catch (e: Exception) {
            logColored("❌ Failed to start weekly quest coordinator: ${e.message}")
        }

        // REQ-208: end the old single-guild parties (Guild_Chat, Officer_Chat, Leader_Chat).
        try {
            val ended = get().get<net.lumalyte.lg.application.services.PrivatePartyRetirement>().run()
            if (ended > 0) logColored("✓ Ended $ended single-guild parties; guild chat now uses /g chat")
        } catch (e: Exception) {
            logColored("❌ Failed to end single-guild parties: ${e.message}")
        }

        // Register vault protection listener
        vaultProtectionListener = net.lumalyte.lg.infrastructure.listeners.VaultProtectionListener()
        server.pluginManager.registerEvents(vaultProtectionListener, this)
        server.pluginManager.registerEvents(get().get<net.lumalyte.lg.infrastructure.listeners.SecondVaultListener>(), this)

        // Register vault inventory listener (for gold button and real-time sync)
        val vaultInventoryListener = get().get<net.lumalyte.lg.interaction.listeners.VaultInventoryListener>()
        server.pluginManager.registerEvents(vaultInventoryListener, this)

        // Register player session cleanup listener
        val recruitmentListener = get().get<net.lumalyte.lg.infrastructure.listeners.GuildRecruitmentListener>()
        server.pluginManager.registerEvents(recruitmentListener, this)
        recruitmentListener.start()
        get().get<net.lumalyte.lg.infrastructure.services.GuildAchievementRuntime>().start()
        get().get<net.lumalyte.lg.infrastructure.services.HallPreviewService>().start()
        get().get<net.lumalyte.lg.infrastructure.services.HallStatueService>().start()
        server.pluginManager.registerEvents(net.lumalyte.lg.infrastructure.listeners.PlayerSessionListener(), this)

        // Register war kill tracking listener
        server.pluginManager.registerEvents(net.lumalyte.lg.infrastructure.listeners.WarKillTrackingListener(), this)
        server.pluginManager.registerEvents(
            net.lumalyte.lg.infrastructure.listeners.GuildAllianceMomentListener(get().get(), get().get(), get().get()),
            this,
        )
        server.pluginManager.registerEvents(
            net.lumalyte.lg.infrastructure.listeners.DiplomacyWarListener(get().get<net.lumalyte.lg.application.services.DiplomacyLog>()),
            this,
        )
        // REQ-199: every player kill goes to the kill log behind guild statistics.
        server.pluginManager.registerEvents(
            net.lumalyte.lg.infrastructure.listeners.GuildKillLogListener(this, get().get<net.lumalyte.lg.application.services.KillService>()),
            this,
        )
        server.pluginManager.registerEvents(net.lumalyte.lg.infrastructure.listeners.CombatAntiGriefListener(), this)
        val warService = get().get<net.lumalyte.lg.application.services.WarService>()
        val recoveredKillVictories = warService.reconcilePendingKillVictories()
        if (recoveredKillVictories > 0) {
            logColored("✓ Recovered $recoveredKillVictories decisive war kill(s) after restart")
        }
        server.scheduler.runTaskTimer(
            this,
            Runnable {
                try {
                    val processed = warService.processExpiredWars()
                    if (processed > 0) {
                        logger.info("War maintenance processed $processed expired/recoverable record(s)")
                    }
                } catch (error: Exception) {
                    logger.log(java.util.logging.Level.SEVERE, "War maintenance failed", error)
                }
            },
            20L * 60L,
            20L * 60L,
        )

        // Close stale guild menus, clean up channels, and despawn bannerman displays when a guild is disbanded
        val guildDisbandedListener = get().get<net.lumalyte.lg.infrastructure.listeners.GuildDisbandedListener>()
        server.pluginManager.registerEvents(guildDisbandedListener, this)

        // Register emoji grant listener and reconcile all plugin-managed permissions.
        val emojiGrantListener = get().get<net.lumalyte.lg.infrastructure.listeners.GuildEmojiGrantListener>()
        server.pluginManager.registerEvents(emojiGrantListener, this)
        // LuckPerms console commands fail while worlds are still loading, so wait for the first tick.
        server.scheduler.runTask(this, Runnable {
            val emojiResult = get().get<net.lumalyte.lg.infrastructure.services.GuildEmojiGrantService>().reconcileAll()
            if (!emojiResult.successful) {
                logger.warning("Emoji permission reconciliation completed with ${emojiResult.failed} failure(s)")
            }
        })

        // Optional DiscordSRV guild-role integration. The listener is always registered;
        // the service is a no-op unless discord.guild_roles.enabled is explicitly enabled.
        val discordRoleListener = get().get<net.lumalyte.lg.infrastructure.listeners.GuildDiscordRoleListener>()
        server.pluginManager.registerEvents(discordRoleListener, this)
        val discordRoleConfig = get().get<net.lumalyte.lg.application.services.ConfigService>()
            .loadConfig().discordGuildRoles
        if (discordRoleConfig.enabled) {
            get().get<net.lumalyte.lg.application.services.DiscordAccountLinkSubscription>().subscribe()
            val discordGateway = get().get<net.lumalyte.lg.application.services.DiscordGuildRoleGateway>()
            val discordRoleService = get().get<net.lumalyte.lg.application.services.GuildDiscordRoleService>()
            if (!discordGateway.isAvailable()) {
                logger.info("DiscordSRV is not ready yet; guild-role reconciliation will run when DiscordReadyEvent fires")
            } else {
                discordRoleService
                    .reconcileAll()
                    .whenComplete { result, error ->
                        if (error != null) {
                            logger.warning("Discord guild-role startup reconciliation failed: ${error.message}")
                        } else {
                            logColored(
                                "✓ Discord guild roles reconciled: " +
                                    "${result.guildsReconciled} guild(s), " +
                                    "${result.rolesCreated} role(s) created, " +
                                    "${result.memberRolesApplied} member role(s) applied, " +
                                    "${result.failures} failure(s)"
                            )
                        }
                    }
            }

            // Repair missed grants/revocations after transient DiscordSRV/JDA outages without
            // requiring a server restart or unrelated guild activity.
            server.scheduler.runTaskTimer(this, Runnable {
                if (!discordGateway.isAvailable()) return@Runnable
                discordRoleService.reconcileAll().whenComplete { result, error ->
                    if (error != null) {
                        logger.warning("Discord guild-role periodic reconciliation failed: ${error.message}")
                    } else if (result.failures > 0) {
                        logger.warning(
                            "Discord guild-role periodic reconciliation completed with " +
                                "${result.failures} failure(s)"
                        )
                    }
                }
            }, 20L * 60L, 20L * 60L * 5L)
        }

        // REQ-299: a server with guild roles off can delete the roles it created, once Discord is ready.
        if (!discordRoleConfig.enabled && discordRoleConfig.removeOnDisable) {
            val gateway = get().get<net.lumalyte.lg.application.services.DiscordGuildRoleGateway>()
            val service = get().get<net.lumalyte.lg.application.services.GuildDiscordRoleService>()
            var tries = 0
            lateinit var task: org.bukkit.scheduler.BukkitTask
            task = server.scheduler.runTaskTimer(this, Runnable {
                if (++tries > 40) { task.cancel(); logger.warning("Discord never became ready; managed guild roles were not removed"); return@Runnable }
                if (!gateway.isAvailable()) return@Runnable
                task.cancel()
                service.removeAllManaged().whenComplete { result, error ->
                    if (error != null) logger.warning("Removing managed Discord guild roles failed: ${error.message}")
                    else logColored("✓ Removed this server's Discord guild roles (${result.failures} failure(s))")
                }
            }, 20L * 15L, 20L * 15L)
        }
        // REQ-298: Discord roles for guild prestige. Awards are recorded whenever enabled; Discord is
        // caught up at startup (or when DiscordSRV becomes ready), on account links, and every 30 minutes.
        server.pluginManager.registerEvents(
            get().get<net.lumalyte.lg.infrastructure.listeners.PrestigeDiscordRoleListener>(), this)
        if (get().get<net.lumalyte.lg.application.services.ConfigService>().loadConfig().discordPrestigeRoles.enabled) {
            get().get<net.lumalyte.lg.application.services.DiscordAccountLinkSubscription>().subscribe()
            val prestigeRoles = get().get<net.lumalyte.lg.application.services.PrestigeDiscordRoleService>()
            val catchUp = Runnable {
                prestigeRoles.reconcileAll().whenComplete { changed, error ->
                    if (error != null) logger.warning("Prestige Discord role sync failed: ${error.message}")
                    else if (changed > 0) logColored("✓ Prestige Discord roles: $changed role change(s)")
                }
            }
            server.scheduler.runTaskLater(this, catchUp, 20L * 30L)
            server.scheduler.runTaskTimer(this, catchUp, 20L * 60L * 30L, 20L * 60L * 30L)
        }

        // Public Discord guild profiles are independent of Discord role syncing:
        // every LumaGuilds guild is browseable, even when guild_roles is disabled.
        get().get<net.lumalyte.lg.application.services.DiscordGuildProfileSubscription>().subscribe()

        // Clean up RoseChat channels when guild status changes.
        // LumaGuilds can enable BEFORE RoseChat despite `depend: [RoseChat]`
        // (observed on the Fuji test server: RoseChat enabled ~4 minutes later),
        // so an `isPluginEnabled("RoseChat")` guard alone would silently skip
        // the provider registration and guild/ally/modchat channels would never
        // load. Mirror the LiteBans pattern: wire immediately when RoseChat is
        // already enabled, otherwise register on its PluginEnableEvent.
        val wireRoseChatHook = {
            val roseChatCleanupListener = get().get<net.lumalyte.lg.infrastructure.listeners.RoseChatCleanupListener>()
            server.pluginManager.registerEvents(roseChatCleanupListener, this)
            server.pluginManager.registerEvents(
                get().get<net.lumalyte.lg.infrastructure.listeners.GuildChatReconnectListener>(), this
            )
            logColored("✓ RoseChat integration registered for chat cleanup")

            // Enforce guild mutes on the live RoseChat message path (players
            // already seated in a guild channel when a mute lands).
            val guildMuteChatListener = get().get<net.lumalyte.lg.infrastructure.listeners.GuildMuteChatListener>()
            server.pluginManager.registerEvents(guildMuteChatListener, this)
            // Hide blocked players' guild, ally and mod channel messages from the players who blocked them.
            server.pluginManager.registerEvents(
                get().get<net.lumalyte.lg.infrastructure.listeners.InviteBlockChatListener>(), this
            )

            // Register RoseChat ChannelProvider so guild/ally/modchat channels
            // resolve from channels.yml. A delayed reload re-reads the config
            // now that the provider exists (RoseChat's first attempt at startup
            // found no provider and skipped the guild sections).
            registerRoseChatChannels()
        }
        when {
            server.pluginManager.isPluginEnabled("RoseChat") -> wireRoseChatHook()
            server.pluginManager.getPlugin("RoseChat") != null -> {
                // RoseChat loaded but not yet enabled (reverse load order) — wire when it enables.
                server.pluginManager.registerEvents(
                    net.lumalyte.lg.infrastructure.listeners.RoseChatEnableListener { wireRoseChatHook() },
                    this,
                )
            }
        }

        // Session-only bypass must be cleared on logout even when claims are disabled.
        server.pluginManager.registerEvents(
            net.lumalyte.lg.interaction.listeners.AdminOverrideListener(
                get().get(), get().getOrNull<net.lumalyte.lg.application.services.GuildRolePermissionResolver>(),
            ),
            this,
        )

        // Guild Strikes — prefer the provider-neutral EnthusiaStaff lifecycle feed.
        server.pluginManager.registerEvents(
            net.lumalyte.lg.infrastructure.enthusiastaff.EnthusiaStaffEnableListener {
                registerEnthusiaStaffStrikeFeed()
            },
            this,
        )
        if (server.pluginManager.isPluginEnabled("EnthusiaStaff")) {
            registerEnthusiaStaffStrikeFeed()
        } else {
            logger.info("EnthusiaStaff not yet enabled - Guild Strikes feed will wire when it enables")
        }

        // Guild Strikes — LiteBans hook (softdepend; only registers when LiteBans is present).
        // LumaGuilds can enable BEFORE LiteBans (observed on Fuji: +22s), so we also
        // listen for LiteBans' PluginEnableEvent and wire the hook when it arrives.
        val liteBansHook = net.lumalyte.lg.infrastructure.litebans.LiteBansEnableListener {
            registerLiteBansStrikeHook()
        }
        server.pluginManager.registerEvents(liteBansHook, this)
        if (net.lumalyte.lg.infrastructure.litebans.LiteBansEnableListener.liteBansPresent(server) &&
            server.pluginManager.isPluginEnabled("LiteBans")
        ) {
            // LiteBans already enabled (reverse load order) — wire immediately;
            // the enable listener covers the case where it enables later.
            registerLiteBansStrikeHook()
        } else {
            logger.info("LiteBans not yet enabled - Guild Strikes hook will wire when it enables")
        }

        // Register NexoItemProvider listener — fires on NexoItemsLoadedEvent
        net.lumalyte.lg.utils.NexoItemProvider.register(this)

        // Vanilla icons for Bedrock players and Vanilla-style guilds; plain titles for Bedrock
        runCatching {
            net.lumalyte.lg.infrastructure.services.MenuIconAdapter(
                this,
                get().get<net.lumalyte.lg.application.services.PlatformDetectionService>(),
                get().get<net.lumalyte.lg.application.services.GuildService>(),
                bedrockConfig = { get().get<net.lumalyte.lg.application.services.ConfigService>().loadConfig().bedrock },
            ).register()
        }.onFailure { logger.warning("Menu icon adapter not started: ${it.message}") }
    }

    /**
     * Wires the Guild Strikes listener into LiteBans and kicks off the one-shot
     * backfill. Safe to call multiple times: the method keeps an explicit
     * registration guard, and the backfill is additionally deduped by LiteBans
     * entry id. Wrapped in try/catch (including LinkageError, which
     * Bukkit can throw on class-load of a plugin dependency) so a LiteBans API
     * hiccup can never take down LumaGuilds.
     */
    private fun registerEnthusiaStaffStrikeFeed() {
        if (enthusiaStaffStrikeFeed != null || liteBansStrikeHookRegistered) return
        try {
            val feed = net.lumalyte.lg.infrastructure.enthusiastaff.EnthusiaStaffStrikeFeed(
                plugin = this,
                guildService = get().get(),
                strikeService = get().get(),
                membershipHistoryRepository = get().get(),
                configProvider = { get().get() },
            )
            if (!feed.start()) {
                logger.info("EnthusiaStaff lifecycle API is not available yet; Guild Strikes feed remains unwired")
                return
            }
            enthusiaStaffStrikeFeed = feed
            logColored("✓ Guild Strikes hooked into EnthusiaStaff punishment lifecycle")
        } catch (e: LinkageError) {
            logger.warning("Failed to load EnthusiaStaff Guild Strikes API: ${e.message}")
        } catch (e: Exception) {
            logger.warning("Failed to register EnthusiaStaff Guild Strikes feed: ${e.message}")
        }
    }

    private fun registerLiteBansStrikeHook() {
        if (liteBansStrikeHookRegistered || enthusiaStaffStrikeFeed != null) return

        try {
            val strikeService = get().get<net.lumalyte.lg.application.services.StrikeService>()
            val guildService = get().get<net.lumalyte.lg.application.services.GuildService>()
            val membershipHistoryRepository =
                get().get<net.lumalyte.lg.application.persistence.MembershipHistoryRepository>()
            val configProvider = { get().get<net.lumalyte.lg.config.StrikesConfig>() }

            // Construct LiteBans-bound classes only after LiteBans is actually enabled.
            // Keeping these classes out of the core Koin graph is what makes LiteBans
            // a true optional dependency at JVM class-loading time.
            val listener = net.lumalyte.lg.infrastructure.litebans.LiteBansStrikeListener(
                plugin = this,
                guildService = guildService,
                strikeService = strikeService,
                membershipHistoryRepository = membershipHistoryRepository,
                configProvider = configProvider,
            )
            litebans.api.Events.get().register(listener)
            liteBansStrikeHookRegistered = true
            logColored("✓ Guild Strikes hooked into LiteBans (punishments tracked per guild)")

            // One-shot backfill of pre-existing LiteBans punishments
            // (async, idempotent — deduped by LiteBans entry id).
            Bukkit.getScheduler().runTaskAsynchronously(this, Runnable {
                try {
                    val result = net.lumalyte.lg.infrastructure.litebans.StrikeBackfillService(
                        strikeService = strikeService,
                        membershipHistoryRepository = membershipHistoryRepository,
                        guildService = guildService,
                        configProvider = configProvider,
                    ).run()
                    logColored(
                        "✓ Guild Strikes backfill: ${result.recorded} recorded, " +
                            "${result.attributed} attributed, ${result.skippedUnattributable} skipped (unattributable)",
                    )
                } catch (e: LinkageError) {
                    logger.warning("Guild Strikes backfill unavailable (LiteBans API incompatible): ${e.message}")
                } catch (e: Exception) {
                    logger.warning("Guild Strikes backfill failed: ${e.message}")
                }
            })
        } catch (e: LinkageError) {
            // Class-load failure of a LiteBans API class (e.g. NoClassDefFoundError) —
            // not an Exception, so it needs its own catch to keep the plugin alive.
            logger.warning("Failed to register LiteBans strike listener (LiteBans API incompatible): ${e.message}")
        } catch (e: Exception) {
            logger.warning("Failed to register LiteBans strike listener: ${e.message}")
        }
    }

    /**
     * Registers [LumaGuildsChannelProvider] with RoseChat and schedules a
     * delayed reload so the guild channels defined in `channels.yml` are
     * created. Called inside the `isPluginEnabled("RoseChat")` block in
     * [registerNonClaimEvents].
     */
    private fun registerRoseChatChannels() {
        try {
            val channelManager = dev.rosewood.rosechat.api.RoseChatAPI.getInstance().channelManager
            channelManager.register(LumaGuildsChannelProvider())

            // One-tick delay: RoseChat has already tried to load channels at
            // startup and found no registered LumaGuilds provider. Now that the
            // provider exists, re-read channels.yml.
            Bukkit.getScheduler().runTaskLater(this, Runnable {
                try {
                    channelManager.reload()
                    logColored("✓ LumaGuilds RoseChat channels registered (guild, guild-ally, guild-modchat)")
                } catch (e: Exception) {
                    logger.warning("Failed to reload RoseChat channels after provider registration: ${e.message}")
                }
            }, 1L)
        } catch (e: NoClassDefFoundError) {
            logColored("⚠ RoseChat API classes unavailable — guild channels not registered")
        } catch (e: Exception) {
            logger.warning("Failed to register LumaGuilds RoseChat channels: ${e.message}")
        }
    }

    /**
     * Initializes the bank interest scheduler (interest accrual + audit-log pruning).
     */
    private fun initBankInterestScheduler() {
        try {
            val bankAutomationService = get().get<net.lumalyte.lg.application.services.BankAutomationService>()
            bankInterestScheduler = net.lumalyte.lg.infrastructure.services.BankInterestScheduler(this, bankAutomationService)
            bankInterestScheduler.start()
            val gold = get().get<net.lumalyte.lg.application.services.GuildGoldService>()
            val bankXp = get().get<net.lumalyte.lg.application.services.BankDepositXpDeliveryService>()
            server.scheduler.runTaskTimer(this, Runnable {
                try {
                    gold.reconcilePending(System.currentTimeMillis() - 300_000L)
                } catch (error: Exception) {
                    logger.severe("Guild gold recovery failed; unfinished transfers remain held: ${error.message}")
                }
                // Already-credited deposits must still drain if another currency transfer is held or fails.
                try {
                    bankXp.drain()
                } catch (error: Exception) {
                    logger.warning("Bank XP delivery remains queued: ${error.message}")
                }
                try {
                    bankXp.retryCache()
                } catch (error: Exception) {
                    logger.warning("Bank XP cache publication remains queued: ${error.message}")
                }
            }, 1L, 1_200L)
            logColored("✓ Bank interest scheduler started")
        } catch (e: Exception) {
            // Broad exception handling acceptable - scheduler failure shouldn't prevent plugin load
            logColored("❌ Failed to initialize bank interest scheduler: ${e.message}")
        }
    }

    private fun initQualifiedRecruitScheduler() {
        try {
            qualifiedRecruitScheduler = net.lumalyte.lg.infrastructure.services.QualifiedRecruitScheduler(
                this,
                get().get(),
            )
            qualifiedRecruitScheduler.start()
            logColored("✓ Qualified recruit scheduler started")
        } catch (e: Exception) {
            logColored("❌ Failed to initialize qualified recruit scheduler: ${e.message}")
        }
    }

    /**
     * Initializes the daily war costs scheduler.
     */
    private fun initDailyWarCostsScheduler() {
        try {
            val dailyWarCostsService = get().get<DailyWarCostsService>()
            dailyWarCostsScheduler = DailyWarCostsScheduler(this, dailyWarCostsService)
            dailyWarCostsScheduler.startDailyScheduler()
            logColored("✓ Daily war costs scheduler started")
        } catch (e: Exception) {
            // Broad exception handling acceptable - scheduler failure shouldn't prevent plugin load
            logColored("❌ Failed to initialize daily war costs scheduler: ${e.message}")
            e.printStackTrace()
        }
    }

    /**
     * Initializes the experience transaction cleanup scheduler.
     * Reads `progression.transaction_retention_days` and
     * `progression.transaction_cleanup_interval_hours` from config.
     */
    private fun initExperienceTransactionCleanupScheduler() {
        try {
            val configService = get().get<net.lumalyte.lg.application.services.ConfigService>()
            val progression = configService.loadConfig().progression
            val repo = get().get<net.lumalyte.lg.application.persistence.ProgressionRepository>()
            experienceTransactionCleanupScheduler = net.lumalyte.lg.infrastructure.services.ExperienceTransactionCleanupScheduler(
                this,
                repo,
                progression.transactionRetentionDays,
                progression.transactionCleanupIntervalHours
            ).also { it.start() }
            logColored("✓ Experience transaction cleanup scheduler started")
        } catch (e: Exception) {
            // Broad exception handling acceptable - scheduler failure shouldn't prevent plugin load
            logColored("❌ Failed to initialize experience transaction cleanup scheduler: ${e.message}")
            e.printStackTrace()
        }
    }

    /**
     * Initializes the periodic relation maintenance task.
     *
     * Runs on the main thread (the relation service fires Bukkit events on truce expiry, which
     * must not happen off-thread) every 5 minutes after a 1-minute startup delay. It expires due
     * truces (reverting them to enemy) and clears stale/orphaned relation rows so they can no
     * longer block new ally/truce requests.
     */
    private fun initRelationMaintenanceScheduler() {
        try {
            val relationService = get().get<net.lumalyte.lg.application.services.RelationService>()
            val intervalTicks = 20L * 60L * 5L // every 5 minutes
            val initialDelayTicks = 20L * 60L  // first run after 1 minute
            server.scheduler.runTaskTimer(this, Runnable {
                try {
                    val expired = relationService.processExpiredRelations()
                    val cleaned = relationService.cleanupStaleRelations()
                    if (expired > 0 || cleaned > 0) {
                        logger.info("Relation maintenance: expired=$expired, cleaned=$cleaned")
                    }
                } catch (e: Exception) {
                    logger.warning("Relation maintenance run failed: ${e.message}")
                }
            }, initialDelayTicks, intervalTicks)
            logColored("✓ Relation maintenance scheduler started")
        } catch (e: Exception) {
            // Broad exception handling acceptable - scheduler failure shouldn't prevent plugin load
            logColored("❌ Failed to initialize relation maintenance scheduler: ${e.message}")
            e.printStackTrace()
        }
    }

    /**
     * Manually triggers daily war costs (for testing/admin use).
     */
    fun triggerDailyWarCosts(): Int {
        return try {
            val dailyWarCostsService = get().get<DailyWarCostsService>()
            val affectedGuilds = dailyWarCostsService.applyDailyWarCosts()
            logColored("✓ Manual daily war costs applied to $affectedGuilds guilds")
            affectedGuilds
        } catch (e: Exception) {
            // Broad exception handling acceptable - manual trigger shouldn't crash server
            logColored("❌ Failed to apply daily war costs: ${e.message}")
            e.printStackTrace()
            0
        }
    }

    /**
     * Public service getters for external plugins (ARM-Guilds-Bridge, etc.)
     * These methods provide access to LumaGuilds services via Koin dependency injection
     */
    fun getGuildService(): net.lumalyte.lg.application.services.GuildService {
        return get().get()
    }

    fun getGuildVaultService(): net.lumalyte.lg.application.services.GuildVaultService {
        return get().get()
    }

    fun getMemberService(): net.lumalyte.lg.application.services.MemberService {
        return get().get()
    }

    fun getRankService(): net.lumalyte.lg.application.services.RankService {
        return get().get()
    }

    fun getRelationService(): net.lumalyte.lg.application.services.RelationService {
        return get().get()
    }

    fun getPhysicalCurrencyService(): net.lumalyte.lg.application.services.PhysicalCurrencyService {
        return get().get()
    }

    private fun localGuildWebhookKey(storage: Storage<Database>): String? {
        if (storage.dialect != SqlDialect.SQLITE) {
            logger.warning("Guild webhook local key mode requires the single-server SQLite backend.")
            return null
        }
        return try {
            LocalGuildWebhookKey.loadOrCreate(dataFolder.toPath()) {
                storage.connection.connection.use { connection ->
                    connection.prepareStatement("SELECT 1 FROM guild_discord_webhook_routes LIMIT 1").use { query ->
                        query.executeQuery().use { !it.next() }
                    }
                }
            }
        } catch (_: Exception) {
            logger.warning("Guild webhook local key unavailable. Check owner-only permissions or restore the original key.")
            null
        }
    }

    /**
     * Let the paired RoseChat provider and classifier initialize before checking channel types.
     * Never claim the moderation bridge or guess that an unknown channel is private.
     */
    private fun scheduleGuildWebhookDelivery(
        storage: Storage<Database>,
        slot: GuildWebhookRuntimeSlot,
        webhooks: GuildWebhookStartupSettings,
    ) {
        val key = webhooks.key
        val expectedBridge = webhooks.classifierOwner
        if (expectedBridge.isNullOrBlank() || net.lumalyte.lg.infrastructure.services.GuildWebhookCredentialCipher.fromBase64(key) == null) {
            logger.warning("Guild webhook delivery disabled: no valid external key or approved private classifier configured.")
            return
        }
        server.scheduler.runTaskLater(this, Runnable {
            try {
                val rose = server.pluginManager.getPlugin("RoseChat") as? RoseChat
                val type = dev.rosewood.rosechat.hook.channel.rosechat.RoseChatChannel::class.java
                type.getDeclaredMethod("captureRenderedPrivateChatAdmission", dev.rosewood.rosechat.hook.channel.rosechat.RoseChatChannel.AcceptedPrivateChat::class.java)
                type.getDeclaredMethod("requiresPrivateLocalOnly")
                val staff = rose?.staffService
                val manager = dev.rosewood.rosechat.api.RoseChatAPI.getInstance().channelManager
                val required = mapOf(
                    ChatChannelIds.GUILD to LumaGuildsChannelType.GUILD,
                    ChatChannelIds.MODCHAT to LumaGuildsChannelType.MODCHAT,
                    ChatChannelIds.ADMINCHAT to LumaGuildsChannelType.ADMINCHAT,
                    ChatChannelIds.ALLY to LumaGuildsChannelType.ALLY,
                )
                if (rose != null && staff != null && required.all { (id, channelType) ->
                    (manager.getChannel(id) as? LumaGuildsChannel)?.channelType == channelType
                }) {
                    val runtime = GuildWebhookRuntime.open(true, key, { storage.connection.connection }, {
                        rose.isEnabled && staff.bridgeOwner.orElse(null) == expectedBridge &&
                            required.keys.all { staff.classifyChannel(it) == ChannelClassification.PRIVATE }
                    }, { GuildDiscordWebhookDispatch(GuildWebhookHttpDelivery()) })
                    if (runtime != null && slot.install(runtime)) {
                        runtime.ingress.primeActivityRoutes()
                        val management = webhookManagement
                        if (management != null && server.pluginManager.isPluginEnabled("DiscordSRV")) {
                            try {
                                val inbox = net.lumalyte.lg.infrastructure.services.DiscordSrvGuildInbox(
                                    this, rose, management.inbox, { storage.connection.connection },
                                    get().get(), get().get(), runtime.ingress::isAvailable,
                                    net.lumalyte.lg.infrastructure.services.CompanionServices(get().get(), get().get(), get().get()),
                                )
                                management.provider = inbox
                                inbox.start()
                                logger.info("Checking dedicated Discord guild bot configuration.")
                            } catch (_: LinkageError) {
                                logger.warning("Discord guild inbox unavailable. Check DiscordSRV compatibility.")
                            } catch (_: Exception) {
                                logger.warning("Discord guild inbox unavailable. Check DiscordSRV startup.")
                            }
                        }
                        logger.info("Guild webhook delivery is enabled for explicitly opted-in guild streams.")
                        return@Runnable
                    }
                }
            } catch (_: Exception) {
                // Never log exception details here; integrations could include credentials.
            } catch (_: LinkageError) {
                // Incompatible RoseChat releases retain normal Guilds features with no webhook delivery.
            }
            logger.warning("Guild webhook delivery disabled: paired RoseChat channels or private classifier unavailable.")
        }, 40L)
    }

    override fun onDisable() {
        guildWebhookRuntimeSlot?.close()
        guildWebhookRuntimeSlot = null
        webhookManagement?.close()
        webhookManagement = null
        // A migration failure aborts onEnable before pluginScope/Koin exist.
        // Bukkit may still invoke onDisable; there are no runtime services to tear down.
        if (!::pluginScope.isInitialized) {
            logColored("🛑 LumaGuilds disabled before runtime startup")
            return
        }
        runCatching { org.koin.core.context.GlobalContext.getOrNull()?.getOrNull<net.lumalyte.lg.infrastructure.services.GuildAchievementRuntime>()?.stop() }
        runCatching { org.koin.core.context.GlobalContext.getOrNull()?.getOrNull<net.lumalyte.lg.infrastructure.services.HallPreviewService>()?.stop() }
        runCatching { org.koin.core.context.GlobalContext.getOrNull()?.getOrNull<net.lumalyte.lg.infrastructure.services.HallStatueService>()?.stop() }
        // This irreversible gate must run before unrelated cleanup can throw or services are unregistered.
        inviteBlockLifecycle?.close()
        inviteBlockLifecycle = null
        get().getOrNull<net.lumalyte.lg.infrastructure.listeners.ChatDestinationIndicator>()?.close()
        enthusiaStaffStrikeFeed?.close()
        enthusiaStaffStrikeFeed = null
        Bukkit.getServicesManager().unregisterAll(this)
        try {
            get().getOrNull<net.lumalyte.lg.application.services.DiscordAccountLinkSubscription>()?.unsubscribe()
        } catch (e: Exception) {
            logger.warning("Failed to unsubscribe DiscordSRV account-link listener: ${e.message}")
        }
        try {
            get().getOrNull<net.lumalyte.lg.application.services.DiscordGuildProfileSubscription>()?.unsubscribe()
        } catch (e: Exception) {
            logger.warning("Failed to unregister DiscordSRV guild profile commands: ${e.message}")
        }
        try {
            get().getOrNull<net.lumalyte.lg.infrastructure.services.WeeklyQuestCoordinator>()?.stop()
        } catch (e: Exception) {
            logger.warning("Failed to stop weekly quest coordinator: ${e.message}")
        }
        try {
            get().getOrNull<net.lumalyte.lg.infrastructure.services.GuildLeaderboardProjectionService>()?.stop()
        } catch (e: Exception) {
            logger.warning("Failed to stop guild leaderboard projection task: ${e.message}")
        }
        try {
            get().getOrNull<net.lumalyte.lg.infrastructure.services.SpawnBannerServiceBukkit>()?.stop()
        } catch (e: Exception) {
            logger.warning("Failed to stop spawn banner refresh task: ${e.message}")
        }
        try {
            get().getOrNull<ProgressionEventListener>()?.shutdown()
        } catch (e: Exception) {
            logger.warning("Failed to flush progression XP batches: ${e.message}")
        }
        try {
            get().getOrNull<net.lumalyte.lg.application.services.FormCacheService>()?.shutdown()
        } catch (e: Exception) {
            logger.warning("Failed to shutdown Bedrock form cache executor: ${e.message}")
        }
        try {
            get().getOrNull<net.lumalyte.lg.application.services.GuildRolePermissionResolver>()?.shutdown()
        } catch (e: Exception) {
            logger.warning("Failed to shutdown guild role permission resolver: ${e.message}")
        }
        try {
            net.lumalyte.lg.interaction.menus.bedrock.FormStateManager.shutdown()
        } catch (e: Exception) {
            logger.warning("Failed to shutdown Bedrock form state manager: ${e.message}")
        }

        // Stop Web API first so it stops accepting new requests
        try {
            get().getOrNull<net.lumalyte.lg.infrastructure.web.WebApiServer>()?.stop()
        } catch (e: Exception) {
            logger.warning("Failed to stop Web API server: ${e.message}")
        }

        // Stop Apollo services
        try {
            val guildTeamService = get().getOrNull<net.lumalyte.lg.infrastructure.services.apollo.GuildTeamService>()
            guildTeamService?.stop()
        } catch (e: Exception) {
            // Broad exception handling acceptable - shutdown should be resilient
            logger.warning("Failed to stop guild team service: ${e.message}")
        }

        // REQ-244: write any open second vaults before shutting down.
        runCatching { get().getOrNull<net.lumalyte.lg.infrastructure.services.SecondVaultService>()?.stop() }
            .onFailure { logger.warning("Failed to save second vaults: ${it.message}") }

        // Stop vault auto-save service (this will flush all pending writes)
        try {
            get().getOrNull<net.lumalyte.lg.infrastructure.vault.VaultAutoSaveService>()?.stop()
        } catch (e: Exception) {
            logger.warning("Failed to stop vault auto-save service: ${e.message}")
        }

        // Stop vault backup service
        try {
            get().getOrNull<net.lumalyte.lg.application.services.VaultBackupService>()?.stopAutoBackup()
        } catch (e: Exception) {
            logger.warning("Failed to stop vault backup service: ${e.message}")
        }

        // Stop vault hologram service
        try {
            get().getOrNull<net.lumalyte.lg.infrastructure.services.VaultHologramService>()?.stop()
        } catch (e: Exception) {
            logger.warning("Failed to stop vault hologram service: ${e.message}")
        }

        // Despawn all bannerman displays
        try {
            get().getOrNull<net.lumalyte.lg.infrastructure.bukkit.bannerman.BannermanRenderService>()?.despawnAll()
        } catch (_: Exception) {
            // Koin may not have completed startup; nothing to clean up.
        }

        // Stop the daily war costs scheduler
        if (::dailyWarCostsScheduler.isInitialized) {
            dailyWarCostsScheduler.stopDailyScheduler()
        }

        // Stop the bank interest scheduler
        if (::bankInterestScheduler.isInitialized) {
            bankInterestScheduler.stop()
        }

        if (::qualifiedRecruitScheduler.isInitialized) {
            qualifiedRecruitScheduler.stop()
        }

        // Stop the experience transaction cleanup scheduler
        experienceTransactionCleanupScheduler?.stop()
        chapterRolloverScheduler?.stop()

        // Shutdown virtual thread executor
        try {
            val virtualExecutor = get().getOrNull<java.util.concurrent.ExecutorService>(
                org.koin.core.qualifier.named("VirtualThreadExecutor")
            )
            virtualExecutor?.shutdown()
            // Wait up to 5 seconds for termination
            if (virtualExecutor?.awaitTermination(5, java.util.concurrent.TimeUnit.SECONDS) == false) {
                virtualExecutor.shutdownNow()
            }
        } catch (e: Exception) {
            logger.warning("Failed to shutdown virtual thread executor: ${e.message}")
        }

        // Cancel any remaining plugin scope tasks
        if (::pluginScope.isInitialized) {
            pluginScope.cancel()
        }

        logColored("🛑 LumaGuilds disabled")
    }
}
