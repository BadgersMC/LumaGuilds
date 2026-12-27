package net.lumalyte.lg.di

import net.lumalyte.lg.LumaGuilds
import net.lumalyte.lg.application.actions.claim.ConvertClaimToGuild
import net.lumalyte.lg.infrastructure.placeholders.LumaGuildsExpansion
import net.lumalyte.lg.application.actions.claim.CreateClaim
import net.lumalyte.lg.application.actions.claim.GetClaimAtPosition
import net.lumalyte.lg.application.actions.claim.IsNewClaimLocationValid
import net.lumalyte.lg.application.actions.claim.IsPlayerActionAllowed
import net.lumalyte.lg.application.actions.claim.IsWorldActionAllowed
import net.lumalyte.lg.application.actions.claim.ListPlayerClaims
import net.lumalyte.lg.application.actions.claim.anchor.BreakClaimAnchor
import net.lumalyte.lg.application.actions.claim.anchor.GetClaimAnchorAtPosition
import net.lumalyte.lg.application.actions.claim.anchor.MoveClaimAnchor
import net.lumalyte.lg.application.actions.claim.flag.DisableAllClaimFlags
import net.lumalyte.lg.application.actions.claim.flag.DisableClaimFlag
import net.lumalyte.lg.application.actions.claim.flag.DoesClaimHaveFlag
import net.lumalyte.lg.application.actions.claim.flag.EnableAllClaimFlags
import net.lumalyte.lg.application.actions.claim.flag.EnableClaimFlag
import net.lumalyte.lg.application.actions.claim.flag.GetClaimFlags
import net.lumalyte.lg.application.actions.claim.metadata.GetClaimBlockCount
import net.lumalyte.lg.application.actions.claim.metadata.GetClaimDetails
import net.lumalyte.lg.application.actions.claim.metadata.UpdateClaimDescription
import net.lumalyte.lg.application.actions.claim.metadata.UpdateClaimIcon
import net.lumalyte.lg.application.actions.claim.metadata.UpdateClaimName
import net.lumalyte.lg.application.actions.claim.partition.CanRemovePartition
import net.lumalyte.lg.application.actions.claim.partition.CreatePartition
import net.lumalyte.lg.application.actions.claim.partition.GetClaimPartitions
import net.lumalyte.lg.application.actions.claim.partition.GetPartitionByPosition
import net.lumalyte.lg.application.actions.claim.partition.RemovePartition
import net.lumalyte.lg.application.actions.claim.partition.ResizePartition
import net.lumalyte.lg.application.actions.claim.permission.GetClaimPermissions
import net.lumalyte.lg.application.actions.claim.permission.GetClaimPlayerPermissions
import net.lumalyte.lg.application.actions.claim.permission.GetPlayersWithPermissionInClaim
import net.lumalyte.lg.application.actions.claim.permission.GrantAllClaimWidePermissions
import net.lumalyte.lg.application.actions.claim.permission.GrantAllPlayerClaimPermissions
import net.lumalyte.lg.application.actions.claim.permission.GrantClaimWidePermission
import net.lumalyte.lg.application.actions.claim.permission.GrantGuildMembersClaimPermissions
import net.lumalyte.lg.application.actions.claim.permission.GrantPlayerClaimPermission
import net.lumalyte.lg.application.actions.claim.permission.RevokeAllClaimWidePermissions
import net.lumalyte.lg.application.actions.claim.permission.RevokeAllPlayerClaimPermissions
import net.lumalyte.lg.application.actions.claim.permission.RevokeClaimWidePermission
import net.lumalyte.lg.application.actions.claim.permission.RevokePlayerClaimPermission
import net.lumalyte.lg.application.actions.claim.transfer.AcceptTransferRequest
import net.lumalyte.lg.application.actions.claim.transfer.CanPlayerReceiveTransferRequest
import net.lumalyte.lg.application.actions.claim.transfer.DoesPlayerHaveTransferRequest
import net.lumalyte.lg.application.actions.claim.transfer.OfferPlayerTransferRequest
import net.lumalyte.lg.application.actions.claim.transfer.WithdrawPlayerTransferRequest
import net.lumalyte.lg.application.actions.player.DoesPlayerHaveClaimOverride
import net.lumalyte.lg.application.actions.player.GetRemainingClaimBlockCount
import net.lumalyte.lg.application.actions.player.IsPlayerInClaimMenu
import net.lumalyte.lg.application.actions.player.RegisterClaimMenuOpening
import net.lumalyte.lg.application.actions.player.ToggleClaimOverride
import net.lumalyte.lg.application.actions.player.UnregisterClaimMenuOpening
import net.lumalyte.lg.application.actions.player.tool.GetClaimIdFromMoveTool
import net.lumalyte.lg.application.actions.player.tool.GivePlayerClaimTool
import net.lumalyte.lg.application.actions.player.tool.GivePlayerMoveTool
import net.lumalyte.lg.application.actions.player.tool.IsItemClaimTool
import net.lumalyte.lg.application.actions.player.tool.IsItemMoveTool
import net.lumalyte.lg.application.actions.player.tool.SyncToolVisualization
import net.lumalyte.lg.application.actions.player.visualisation.ClearSelectionVisualisation
import net.lumalyte.lg.application.actions.player.visualisation.ClearVisualisation
import net.lumalyte.lg.application.actions.player.visualisation.DisplaySelectionVisualisation
import net.lumalyte.lg.application.actions.player.visualisation.DisplayVisualisation
import net.lumalyte.lg.application.actions.player.visualisation.GetVisualisedClaimBlocks
import net.lumalyte.lg.application.actions.player.visualisation.GetVisualiserMode
import net.lumalyte.lg.application.actions.player.visualisation.IsPlayerVisualising
import net.lumalyte.lg.application.actions.player.visualisation.RefreshVisualisation
import net.lumalyte.lg.application.actions.player.visualisation.ScheduleClearVisualisation
import net.lumalyte.lg.application.actions.player.visualisation.ToggleVisualiserMode
import net.lumalyte.lg.application.persistence.ClaimFlagRepository
import net.lumalyte.lg.application.persistence.ClaimPermissionRepository
import net.lumalyte.lg.application.persistence.ClaimRepository
import net.lumalyte.lg.application.persistence.ClaimTransferRequestRepository
import net.lumalyte.lg.application.persistence.PartitionRepository
import net.lumalyte.lg.application.persistence.PlayerAccessRepository
import net.lumalyte.lg.application.persistence.PlayerStateRepository
import net.lumalyte.lg.application.services.ClaimManagementAuthorizer
import net.lumalyte.lg.application.services.ConfigService

import net.lumalyte.lg.application.services.BedrockLocalizationService
import net.lumalyte.lg.application.services.FormCacheService
import net.lumalyte.lg.application.services.PlayerMetadataService
import net.lumalyte.lg.application.services.ToolItemService
import net.lumalyte.lg.application.services.VisualisationService
import net.lumalyte.lg.application.services.WorldManipulationService
import net.lumalyte.lg.application.services.scheduling.SchedulerService

import net.lumalyte.lg.application.services.GuildService
import net.lumalyte.lg.application.services.LfgService
import net.lumalyte.lg.application.services.RankService
import net.lumalyte.lg.application.services.MemberService
import net.lumalyte.lg.application.services.RelationService
import net.lumalyte.lg.application.services.GuildRolePermissionResolver
import net.lumalyte.lg.application.services.PartyService
import net.lumalyte.lg.application.services.ChatService
import net.lumalyte.lg.application.persistence.GuildRepository
import net.lumalyte.lg.application.persistence.RankRepository
import net.lumalyte.lg.application.persistence.MemberRepository
import net.lumalyte.lg.application.persistence.RelationRepository
import net.lumalyte.lg.application.persistence.PartyRepository
import net.lumalyte.lg.application.persistence.GuildInvitationRepository
import net.lumalyte.lg.application.persistence.PartyRequestRepository
import net.lumalyte.lg.application.persistence.PlayerPartyPreferenceRepository
import net.lumalyte.lg.application.persistence.ChatSettingsRepository
import net.lumalyte.lg.application.persistence.BankRepository
import net.lumalyte.lg.application.persistence.ProgressionRepository
import net.lumalyte.lg.application.services.BankService
import net.lumalyte.lg.application.services.ModeService
import net.lumalyte.lg.application.services.PlaytimeActivityService
import net.lumalyte.lg.application.services.ProgressionService
import net.lumalyte.lg.application.services.GuildBannerService
import net.lumalyte.lg.application.persistence.GuildBannerRepository
import net.lumalyte.lg.application.services.AuditService
import net.lumalyte.lg.application.persistence.AuditRepository
import net.lumalyte.lg.application.services.CombatService
import net.lumalyte.lg.application.services.VisualisationPerformanceService
import net.lumalyte.lg.application.services.KillService
import net.lumalyte.lg.application.services.WarService
import net.lumalyte.lg.application.persistence.KillRepository
import net.lumalyte.lg.application.persistence.LeaderboardRepository
import net.lumalyte.lg.application.services.LeaderboardService

import net.lumalyte.lg.infrastructure.services.GuildServiceBukkit
import net.lumalyte.lg.infrastructure.services.LfgServiceBukkit
import net.lumalyte.lg.infrastructure.services.RankServiceBukkit
import net.lumalyte.lg.infrastructure.services.MemberServiceBukkit
import net.lumalyte.lg.infrastructure.services.RelationServiceBukkit
import net.lumalyte.lg.infrastructure.services.GuildRolePermissionResolverBukkit
import net.lumalyte.lg.infrastructure.services.NexoEmojiService
import net.lumalyte.lg.infrastructure.services.PartyServiceBukkit
import net.lumalyte.lg.infrastructure.services.ChatServiceBukkit
import net.lumalyte.lg.infrastructure.services.BankServiceBukkit
import net.lumalyte.lg.infrastructure.services.ModeServiceBukkit
import net.lumalyte.lg.infrastructure.services.PlaytimeActivityServiceBukkit
import net.lumalyte.lg.infrastructure.services.ProgressionServiceBukkit
import net.lumalyte.lg.infrastructure.services.CombatServiceBukkit
import net.lumalyte.lg.infrastructure.services.GuildBannerServiceBukkit
import net.lumalyte.lg.infrastructure.services.AuditServiceBukkit
import net.lumalyte.lg.infrastructure.services.KillServiceBukkit
import net.lumalyte.lg.infrastructure.services.LeaderboardServiceBukkit
import net.lumalyte.lg.infrastructure.services.WarServiceBukkit
import net.lumalyte.lg.infrastructure.services.FloodgatePlatformDetectionService
import net.lumalyte.lg.application.services.PlatformDetectionService
import net.lumalyte.lg.infrastructure.services.BedrockLocalizationServiceFloodgate
import net.lumalyte.lg.infrastructure.services.FormCacheServiceGuava
import net.lumalyte.lg.infrastructure.services.FormValidationServiceImpl
import net.lumalyte.lg.application.services.FormValidationService
import net.lumalyte.lg.interaction.listeners.AdminOverrideListener
import net.lumalyte.lg.interaction.listeners.ChatInputListener
import net.lumalyte.lg.infrastructure.listeners.ProgressionEventListener
import net.lumalyte.lg.infrastructure.persistence.guilds.GuildRepositorySQLite
import net.lumalyte.lg.infrastructure.persistence.guilds.RankRepositorySQLite
import net.lumalyte.lg.infrastructure.persistence.guilds.MemberRepositorySQLite
import net.lumalyte.lg.infrastructure.persistence.guilds.RelationRepositorySQLite
import net.lumalyte.lg.infrastructure.persistence.guilds.PartyRepositorySQLite
import net.lumalyte.lg.infrastructure.persistence.guilds.GuildInvitationRepositorySQLite
import net.lumalyte.lg.infrastructure.persistence.guilds.PartyRequestRepositorySQLite
import net.lumalyte.lg.infrastructure.persistence.guilds.PlayerPartyPreferenceRepositorySQLite
import net.lumalyte.lg.infrastructure.persistence.guilds.ChatSettingsRepositorySQLite
import net.lumalyte.lg.infrastructure.persistence.guilds.BankRepositorySQLite
import net.lumalyte.lg.infrastructure.persistence.guilds.ProgressionRepositorySQLite
import net.lumalyte.lg.infrastructure.persistence.guilds.GuildBannerRepositorySQLite
import net.lumalyte.lg.infrastructure.persistence.AuditRepositorySQLite
import net.lumalyte.lg.infrastructure.persistence.guilds.KillRepositorySQLite
import net.lumalyte.lg.infrastructure.persistence.guilds.LeaderboardRepositorySQLite
import net.lumalyte.lg.application.persistence.MembershipHistoryRepository
import net.lumalyte.lg.infrastructure.persistence.guilds.MembershipHistoryRepositorySQLite
import net.lumalyte.lg.infrastructure.persistence.claims.ClaimFlagRepositorySQLite
import net.lumalyte.lg.infrastructure.persistence.claims.ClaimPermissionRepositorySQLite
import net.lumalyte.lg.infrastructure.persistence.claims.ClaimRepositorySQLite
import net.lumalyte.lg.infrastructure.persistence.claims.ClaimTransferRequestRepositorySQL
import net.lumalyte.lg.infrastructure.persistence.claims.PlayerAccessRepositorySQLite
import net.lumalyte.lg.infrastructure.persistence.partitions.PartitionRepositorySQLite
import net.lumalyte.lg.infrastructure.persistence.players.PlayerStateRepositoryMemory
import co.aikar.idb.Database
import net.lumalyte.lg.infrastructure.persistence.storage.Storage
import net.lumalyte.lg.infrastructure.services.ConfigServiceBukkit

import net.lumalyte.lg.infrastructure.services.playerMetadataService
import net.lumalyte.lg.infrastructure.services.ToolItemServiceBukkit
import net.lumalyte.lg.infrastructure.services.VisualisationServiceBukkit
import net.lumalyte.lg.infrastructure.services.VisualisationPerformanceServiceBukkit
import net.lumalyte.lg.infrastructure.services.WorldManipulationServiceBukkit
import net.lumalyte.lg.infrastructure.services.scheduling.SchedulerServiceBukkit
import net.badgersmc.nexus.i18n.LangService
import net.badgersmc.nexus.i18n.LangHost
import net.lumalyte.lg.infrastructure.i18n.LocaleCompatibilityMigrator
import net.badgersmc.nexus.i18n.Locale
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asCoroutineDispatcher
import org.bukkit.configuration.file.FileConfiguration
import org.bukkit.plugin.Plugin
import org.bukkit.plugin.java.JavaPlugin
import org.koin.core.module.dsl.singleOf
import org.koin.core.qualifier.named
import org.koin.dsl.module
import org.koin.dsl.onClose
import java.io.File
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * Core module - Plugin instance, configuration, storage, and foundational services
 */
fun coreModule(plugin: LumaGuilds, storage: Storage<*>, scope: CoroutineScope) = module {
    // Plugin dependencies
    single<Plugin> { plugin }
    single<LumaGuilds> { plugin }
    single<JavaPlugin> { plugin }
    single<File> { plugin.dataFolder }
    single<FileConfiguration> { plugin.config }
    single<CoroutineScope> { scope }
    single<java.util.logging.Logger> { get<LumaGuilds>().logger }

    // Virtual thread executors (Java 21+)
    // IMPORTANT: Lazy creation to avoid polluting main thread context during plugin load
    // This prevents interference with other plugins (e.g., LuckPerms' ByteBuddy initialization)
    single<ExecutorService>(named("VirtualThreadExecutor")) {
        try {
            // Use virtual threads if available (Java 21+)
            val executor = Executors.newVirtualThreadPerTaskExecutor()
            plugin.logger.info("Virtual threads enabled for async operations")
            executor
        } catch (e: NoSuchMethodError) {
            // Fallback to cached thread pool for older Java versions
            plugin.logger.warning("Virtual threads not available - falling back to platform threads")
            Executors.newCachedThreadPool { runnable ->
                Thread(runnable).apply {
                    isDaemon = true
                    name = "lumaguilds-async-${threadId()}"
                }
            }
        }
    } onClose { it?.shutdownNow() }

    // Virtual thread dispatcher for Kotlin coroutines
    single<CoroutineDispatcher>(named("VirtualDispatcher")) {
        get<ExecutorService>(named("VirtualThreadExecutor")).asCoroutineDispatcher()
    }

    // Keep IO dispatcher for compatibility
    single<CoroutineDispatcher>(named("IODispatcher")) { Dispatchers.IO }

    // Storage
    @Suppress("UNCHECKED_CAST")
    single<Storage<Database>> { storage as Storage<Database> }

    // Core services
    single<ConfigService> { ConfigServiceBukkit { get<LumaGuilds>().config } }
    single { get<ConfigService>().loadConfig() }
    single<PlayerMetadataService> {
        playerMetadataService(plugin.server, get(), get<CoroutineDispatcher>(named("VirtualDispatcher")))
    }

    // Utilities
    single<LangService> {
        LocaleCompatibilityMigrator.migrate(plugin.dataFolder, plugin.logger)
        LangService(LangHost.of(plugin), Locale("en_US"), net.lumalyte.lg.infrastructure.i18n.LumaGuildsLang::class.java)
    }
    single<PlatformDetectionService> { FloodgatePlatformDetectionService(get<LumaGuilds>().logger) }
    single<BedrockLocalizationService> { BedrockLocalizationServiceFloodgate(get()) }
    single<FormCacheService> {
        val config = get<ConfigService>().loadConfig()
        FormCacheServiceGuava(
            maxCacheSize = config.bedrock.formCacheSize,
            cacheExpirationMinutes = config.bedrock.formCacheExpirationMinutes,
            logger = get()
        )
    }
    single<FormValidationService> { FormValidationServiceImpl(get()) }

    // Menu utilities
    single { net.lumalyte.lg.utils.MenuItemBuilder(get(), get()) }

    // Menu factory
    single<net.lumalyte.lg.interaction.menus.MenuFactory> {
        val legacyScope = this
        net.lumalyte.lg.interaction.menus.MenuFactory(
            get(), get(), get(), get(),
            // Explicit Bedrock form collaborators; same Koin singletons the base-class fallback resolved.
            bedrockDependencyProvider = { factory ->
                net.lumalyte.lg.interaction.menus.bedrock.BedrockMenuDependencies(
                    menuFactory = factory,
                    localization = legacyScope.get<net.lumalyte.lg.application.services.BedrockLocalizationService>(),
                    plugin = legacyScope.get<Plugin>(),
                    lang = legacyScope.get<LangService>(),
                    cache = legacyScope.get<net.lumalyte.lg.application.services.FormCacheService>(),
                    validation = legacyScope.get<net.lumalyte.lg.application.services.FormValidationService>(),
                    config = legacyScope.get<ConfigService>(),
                )
            },
            menuServicesProvider = { factory -> legacyScope.legacyMenuServices(factory) },
        ).apply {
            // Retain the production Koin graph, resolving claim services only when the Java menu opens.
            bindClaimTrustMenuDependencies {
                net.lumalyte.lg.interaction.menus.management.ClaimTrustMenuDependencies(
                    lang = legacyScope.get<LangService>(),
                    getPlayersWithPermissionInClaim = legacyScope.get<GetPlayersWithPermissionInClaim>(),
                    getClaimPlayerPermissions = legacyScope.get<GetClaimPlayerPermissions>(),
                )
            }
            bindClaimPlayerMenuDependencies {
                net.lumalyte.lg.interaction.menus.management.ClaimPlayerMenuDependencies(
                    lang = legacyScope.get<LangService>(),
                    getPlayersWithPermissionInClaim = legacyScope.get<GetPlayersWithPermissionInClaim>(),
                    childMenuServices = { menuServices },
                )
            }
        }
    }
}

/**
 * Claims module - Claim system repositories, services, and actions
 * Only loaded when claims are enabled
 */
fun claimsModule() = module {
    // Repositories
    single<ClaimFlagRepository> { ClaimFlagRepositorySQLite(get()) }
    single<ClaimPermissionRepository> { ClaimPermissionRepositorySQLite(get()) }
    single<ClaimRepository> { ClaimRepositorySQLite(get()) }
    single<ClaimTransferRequestRepository> { ClaimTransferRequestRepositorySQL(get()) }
    single<PartitionRepository> { PartitionRepositorySQLite(get()) }
    single<PlayerAccessRepository> { PlayerAccessRepositorySQLite(get()) }
    single<PlayerStateRepository> { PlayerStateRepositoryMemory() }

    // Services
    single<VisualisationService> { VisualisationServiceBukkit() }
    single<VisualisationPerformanceService> { VisualisationPerformanceServiceBukkit() }
    single<WorldManipulationService> { WorldManipulationServiceBukkit() }
    single<SchedulerService> { SchedulerServiceBukkit(get()) }
    single<ToolItemService> { ToolItemServiceBukkit(get(), get()) }
    singleOf(::ClaimManagementAuthorizer)

    // Claim actions
    singleOf(::CreateClaim)
    single<ConvertClaimToGuild> { ConvertClaimToGuild(get(), get(), get()) }
    singleOf(::GetClaimAtPosition)
    singleOf(::IsNewClaimLocationValid)
    singleOf(::IsPlayerActionAllowed)
    singleOf(::IsWorldActionAllowed)
    singleOf(::ListPlayerClaims)

    // Claim anchor actions
    singleOf(::BreakClaimAnchor)
    singleOf(::GetClaimAnchorAtPosition)
    singleOf(::MoveClaimAnchor)

    // Claim flag actions
    singleOf(::DisableAllClaimFlags)
    singleOf(::DisableClaimFlag)
    singleOf(::DoesClaimHaveFlag)
    singleOf(::EnableAllClaimFlags)
    singleOf(::EnableClaimFlag)
    singleOf(::GetClaimFlags)

    // Claim metadata actions
    singleOf(::GetClaimBlockCount)
    singleOf(::GetClaimDetails)
    singleOf(::UpdateClaimDescription)
    singleOf(::UpdateClaimIcon)
    singleOf(::UpdateClaimName)

    // Claim partition actions
    singleOf(::CanRemovePartition)
    singleOf(::CreatePartition)
    singleOf(::GetClaimPartitions)
    singleOf(::GetPartitionByPosition)
    singleOf(::RemovePartition)
    singleOf(::ResizePartition)

    // Claim permission actions
    singleOf(::GetClaimPermissions)
    singleOf(::GetClaimPlayerPermissions)
    singleOf(::GetPlayersWithPermissionInClaim)
    singleOf(::GrantAllClaimWidePermissions)
    singleOf(::GrantAllPlayerClaimPermissions)
    singleOf(::GrantClaimWidePermission)
    singleOf(::GrantGuildMembersClaimPermissions)
    singleOf(::GrantPlayerClaimPermission)
    singleOf(::RevokeAllClaimWidePermissions)
    singleOf(::RevokeAllPlayerClaimPermissions)
    singleOf(::RevokeClaimWidePermission)
    singleOf(::RevokePlayerClaimPermission)

    // Claim transfer actions
    singleOf(::AcceptTransferRequest)
    singleOf(::CanPlayerReceiveTransferRequest)
    singleOf(::DoesPlayerHaveTransferRequest)
    singleOf(::OfferPlayerTransferRequest)
    singleOf(::WithdrawPlayerTransferRequest)

    // Player claim actions
    singleOf(::DoesPlayerHaveClaimOverride)
    singleOf(::GetRemainingClaimBlockCount)
    singleOf(::IsPlayerInClaimMenu)
    singleOf(::RegisterClaimMenuOpening)
    singleOf(::UnregisterClaimMenuOpening)
    singleOf(::ToggleClaimOverride)

    // Player tool actions
    singleOf(::GetClaimIdFromMoveTool)
    singleOf(::GivePlayerClaimTool)
    singleOf(::GivePlayerMoveTool)
    singleOf(::IsItemClaimTool)
    singleOf(::IsItemMoveTool)
    singleOf(::SyncToolVisualization)

    // Player visualisation actions
    singleOf(::ClearSelectionVisualisation)
    singleOf(::ClearVisualisation)
    singleOf(::DisplaySelectionVisualisation)
    singleOf(::DisplayVisualisation)
    singleOf(::GetVisualisedClaimBlocks)
    singleOf(::GetVisualiserMode)
    singleOf(::IsPlayerVisualising)
    singleOf(::RefreshVisualisation)
    singleOf(::ScheduleClearVisualisation)
    singleOf(::ToggleVisualiserMode)

    // Listeners (claims-dependent)
    single<net.lumalyte.lg.interaction.listeners.AdminOverrideListener> {
        net.lumalyte.lg.interaction.listeners.AdminOverrideListener(get(), get())
    }
}

/**
 * Guild system module - Core guild functionality, ranks, members, and relations
 */
fun guildsModule() = module {
    // Repositories
    single<GuildRepository> {
        GuildRepositorySQLite(get()) {
            net.lumalyte.lg.domain.values.ProgressionCurve.from(get<ConfigService>().loadConfig().progression)
                .experienceForNextLevel(1)
        }
    }
    single<net.lumalyte.lg.application.persistence.GuildHomeActivationRepository> {
        net.lumalyte.lg.infrastructure.persistence.guilds.GuildHomeActivationRepositorySQL(get())
    }
    single<net.lumalyte.lg.application.persistence.GuildHomeAccessRepository> {
        net.lumalyte.lg.infrastructure.persistence.guilds.GuildHomeAccessGrantRepositorySQL(get())
    }
    single<RankRepository> { RankRepositorySQLite(get()) }
    single<net.lumalyte.lg.application.persistence.RankClaimPermissionProfileRepository> {
        net.lumalyte.lg.infrastructure.persistence.guilds.RankClaimPermissionProfileRepositorySQL(get())
    }
    single<MemberRepository> { MemberRepositorySQLite(get()) }
    single<RelationRepository> { RelationRepositorySQLite(get()) }
    single<GuildInvitationRepository> { GuildInvitationRepositorySQLite(get()) }
    single<net.lumalyte.lg.application.persistence.AllyHomeAccessRepository> {
        net.lumalyte.lg.infrastructure.persistence.guilds.AllyHomeAccessRepositorySQL(get())
    }
    single<net.lumalyte.lg.application.persistence.InviteBlockRepository> {
        net.lumalyte.lg.infrastructure.persistence.guilds.InviteBlockRepositorySQL(get())
    }
    single {
        net.lumalyte.lg.infrastructure.services.InviteBlockServiceImpl(get(), get(), get())
    }
    single<net.lumalyte.lg.application.services.InviteBlockService> {
        get<net.lumalyte.lg.infrastructure.services.InviteBlockServiceImpl>()
    }
    single<net.lumalyte.lg.application.services.DurableInviteBlockService> {
        get<net.lumalyte.lg.infrastructure.services.InviteBlockServiceImpl>()
    }
    single { net.lumalyte.lg.application.services.InvitationStatisticsService(get()) }
    single<GuildBannerRepository> { GuildBannerRepositorySQLite(get()) }
    single<AuditRepository> { AuditRepositorySQLite(get()) }
    single<MembershipHistoryRepository> { MembershipHistoryRepositorySQLite(get()) }

    // Services
    single<net.lumalyte.lg.application.persistence.GuildCosmeticUnlockRepository> {
        net.lumalyte.lg.infrastructure.persistence.guilds.GuildCosmeticUnlockRepositorySQLite(get())
    }
    single {
        val plugin = get<LumaGuilds>()
        net.lumalyte.lg.application.services.GuildCosmeticUnlockService(get(), get(), emojiCatalog = { plugin.guildEmojiCatalog })
    }
    single<GuildService> {
        GuildServiceBukkit(
            get(), get(), get(), get(), get(), get(), get(), get(), get(), get(), get(), get(), get(),
            allyHomeAccess = get(),
            prestigePerks = getOrNull(),
            guildBans = get(),
            homeAccess = get(),
            configServiceProvider = { get<ConfigService>() },
            rewardServiceProvider = { get<net.lumalyte.lg.application.services.GuildRewardService>() },
            progressionServiceProvider = { get<ProgressionService>() },
            onBannermanBannerChanged = { guildId ->
                get<net.lumalyte.lg.infrastructure.bukkit.bannerman.BannermanListeners>()
                    .onGuildBannerChanged(guildId)
            },
        )
    }
    single<RankService> {
        RankServiceBukkit(
            get(), get(), get(), get(), get(),
            invalidateClaimPermissionCacheForPlayer = { playerId ->
                getOrNull<net.lumalyte.lg.application.services.GuildRolePermissionResolver>()
                    ?.invalidatePlayerCache(playerId)
            },
            invalidateClaimPermissionCacheForGuild = { guildId ->
                getOrNull<net.lumalyte.lg.application.services.GuildRolePermissionResolver>()
                    ?.invalidateGuildCache(guildId)
            },
            adminOverrideService = get(),
        )
    }
    single<MemberService> {
        MemberServiceBukkit(
            get(), get(), get(), get(), get(), get(), get(), get(),
            invalidateClaimPermissionCache = { playerId ->
                getOrNull<net.lumalyte.lg.application.services.GuildRolePermissionResolver>()
                    ?.invalidatePlayerCache(playerId)
            },
            guildTeamProvider = { getOrNull<net.lumalyte.lg.infrastructure.services.apollo.GuildTeamService>() },
            guildWaypointProvider = { getOrNull<net.lumalyte.lg.infrastructure.services.apollo.GuildWaypointService>() },
            guildNotificationProvider = { getOrNull<net.lumalyte.lg.infrastructure.services.apollo.GuildNotificationService>() },
            // REQ-190: level-based member capacity.
            memberCapacity = { get<ConfigService>().loadConfig() },
            prestigeCount = { guildId ->
                org.koin.core.context.GlobalContext.get()
                    .getOrNull<net.lumalyte.lg.application.services.GuildPrestigeStandings>()
                    ?.standing(guildId)?.tier
            },
            capacityFloors = get(),
            guildBans = get(),
        )
    }
    // REQ-194: guild bans.
    single<net.lumalyte.lg.application.persistence.GuildBanRepository> {
        net.lumalyte.lg.infrastructure.persistence.guilds.GuildBanRepositorySQL(get())
    }
    single<net.lumalyte.lg.application.services.GuildBanService> {
        val members = get<MemberService>()
        val ranks = get<net.lumalyte.lg.application.persistence.RankRepository>()
        net.lumalyte.lg.application.services.GuildBanServiceImpl(
            get(), members,
            rankPriority = { player, guild -> members.getPlayerRankId(player, guild)?.let { ranks.getById(it)?.priority } },
            removeInvites = { player, guild -> net.lumalyte.lg.infrastructure.services.GuildInvitationManager.removeInvite(player, guild) },
        )
    }
    single<net.lumalyte.lg.application.persistence.MemberCapacityFloors> {
        // The first start with REQ-190 records every existing guild's member count.
        net.lumalyte.lg.infrastructure.persistence.guilds.MemberCapacityFloorsSQL(get()).also { it.snapshotOnce() }
    }
    // REQ-203: diplomacy history.
    single<net.lumalyte.lg.application.persistence.DiplomacyHistory> {
        net.lumalyte.lg.infrastructure.persistence.guilds.DiplomacyHistorySQL(get())
    }
    single { net.lumalyte.lg.application.services.DiplomacyLog(get()) }
    single<RelationService> { RelationServiceBukkit(get(), get(), get(), get()) }
    single<LfgService> { LfgServiceBukkit(get(), get(), get(), get(), get(), get(), get(), get(), get(), get()) }
    single<GuildBannerService> { GuildBannerServiceBukkit(get(), get()) }
    single<AuditService> { AuditServiceBukkit(get()) }
    single<NexoEmojiService> {
        val guilds = get<net.lumalyte.lg.application.persistence.GuildRepository>()
        NexoEmojiService(get(), get<net.lumalyte.lg.application.services.GuildCosmeticUnlockService>()) { guilds.getById(it) }
    }
    single<net.lumalyte.lg.application.services.AdminOverrideService> {
        net.lumalyte.lg.infrastructure.services.AdminOverrideServiceImpl()
    }

    // Bannerman services
    single<net.lumalyte.lg.infrastructure.bukkit.bannerman.BannermanRenderService> {
        net.lumalyte.lg.infrastructure.bukkit.bannerman.BannermanRenderService(get<LumaGuilds>())
    }
    single<net.lumalyte.lg.infrastructure.bukkit.bannerman.BannermanListeners> {
        net.lumalyte.lg.infrastructure.bukkit.bannerman.BannermanListeners(get<LumaGuilds>(), get(), get(), get())
    }

    // Guild Strikes (EnthusiaStaff lifecycle + legacy LiteBans compatibility)
    single<net.lumalyte.lg.application.persistence.StrikeRepository> {
        net.lumalyte.lg.infrastructure.persistence.guilds.StrikeRepositorySQLite(get())
    }
    single<net.lumalyte.lg.application.persistence.PenaltyRepository> {
        net.lumalyte.lg.infrastructure.persistence.guilds.PenaltyRepositorySQLite(get())
    }
    // StrikesConfig is captured ONCE per Koin graph. ConfigService.loadConfig()
    // rebuilds the whole config tree on every call, and StrikeService.recordStrike
    // runs per backfill row — a lambda would rebuild it hundreds of times per run.
    single<net.lumalyte.lg.config.StrikesConfig> {
        get<ConfigService>().loadConfig().strikes
    }
    single<net.lumalyte.lg.application.services.StrikeService> {
        net.lumalyte.lg.application.services.StrikeService(
            repository = get(),
            configProvider = { get<net.lumalyte.lg.config.StrikesConfig>() }
        )
    }
    single<net.lumalyte.lg.application.services.PenaltyService> {
        net.lumalyte.lg.application.services.PenaltyService(
            penaltyRepository = get(),
            progressionService = get(),
            guildService = get(),
            configProvider = { get<net.lumalyte.lg.config.StrikesConfig>() }
        )
    }
    // LiteBans-bound listener/backfill classes are intentionally NOT registered
    // in the always-loaded Koin graph. Their class hierarchy references the
    // optional LiteBans API, so resolving their KClass here would make LiteBans
    // a hard runtime dependency. LumaGuilds constructs them lazily only after
    // confirming LiteBans is enabled; see registerLiteBansStrikeHook().
}

/**
 * Guild systems requiring claims module - Role permissions resolver
 * Only loaded when claims are enabled
 */
fun guildClaimsIntegrationModule() = module {
    single<GuildRolePermissionResolver> {
        GuildRolePermissionResolverBukkit(
            get(), get(), get(), get(), get(), get(),
            taskScope = get<CoroutineScope>(),
            cleanupDispatcher = get<CoroutineDispatcher>(named("VirtualDispatcher")),
        )
    }
}

/**
 * Social module - Party system, chat, and LFG
 */
fun socialModule() = module {
    single { net.lumalyte.lg.infrastructure.listeners.GuildRecruitmentNotifications(get(), get(), get(), get(), get()) }
    single { net.lumalyte.lg.infrastructure.listeners.GuildRecruitmentDiscovery(get(), get(), get(), get()) }
    single { net.lumalyte.lg.infrastructure.listeners.GuildRecruitmentListener(get(), get(), get(), get(), get(), get(), get(), get(), get(), get()) }
    single<net.lumalyte.lg.application.persistence.GuildRecruitmentRepository> {
        net.lumalyte.lg.infrastructure.persistence.guilds.GuildRecruitmentRepositorySQL(get())
    }
    single<net.lumalyte.lg.application.persistence.RecruitmentDirectoryRepository> {
        net.lumalyte.lg.infrastructure.persistence.guilds.RecruitmentDirectoryRepositorySQL(get(), get())
    }
    single<net.lumalyte.lg.application.services.GuildRecruitmentEligibility> {
        val bans = get<net.lumalyte.lg.application.services.GuildBanService>()
        net.lumalyte.lg.infrastructure.services.GuildRecruitmentEligibilityBukkit(get(), get(), guildBanned = bans::isBanned)
    }
    single {
        val config = get<ConfigService>()
        val eligibility = get<net.lumalyte.lg.application.services.GuildRecruitmentEligibility>()
        val listings = net.lumalyte.lg.application.services.GuildRecruitmentListings(
            get(), get(), get(), maximumMembers = { config.loadConfig().guild.maxMembersPerGuild },
        )
        val rules = net.lumalyte.lg.application.services.GuildRecruitmentRules(
            { config.loadConfig().recruitment.policy() }, eligibility::allows,
        )
        net.lumalyte.lg.application.services.GuildRecruitmentService(get(), listings, get(), get(), get(), rules)
    }
    single<net.lumalyte.lg.application.persistence.GuildOnboardingRepository> {
        net.lumalyte.lg.infrastructure.persistence.guilds.GuildOnboardingRepositorySQL(get())
    }
    // Repositories
    single<PartyRepository> { PartyRepositorySQLite(get()) }
    single<PlayerPartyPreferenceRepository> { PlayerPartyPreferenceRepositorySQLite(get()) }
    single<PartyRequestRepository> { PartyRequestRepositorySQLite(get()) }
    single<ChatSettingsRepository> {
        ChatSettingsRepositorySQLite(get(), get<ConfigService>().loadConfig().chat.defaultChannelVisibility)
    }
    single<net.lumalyte.lg.application.persistence.GuildChatRankSettingsRepository> {
        net.lumalyte.lg.infrastructure.persistence.guilds.GuildChatRankSettingsRepositorySQL(get())
    }
    single { net.lumalyte.lg.application.services.GuildChatRankSettingsService(get(), get()) }
    single<net.lumalyte.lg.application.persistence.GuildChatReconnectSettingsRepository> {
        net.lumalyte.lg.infrastructure.persistence.guilds.GuildChatReconnectSettingsRepositorySQL(get())
    }
    single { net.lumalyte.lg.application.services.GuildChatReconnectSettingsService(get(), get()) }
    single {
        net.lumalyte.lg.infrastructure.listeners.GuildChatReconnectListener(get(), get(), get())
    }


    // Services
    single<PartyService> { PartyServiceBukkit(get(), get(), get(), get(), get()) }
    single<ChatService> { ChatServiceBukkit(get(), get(), get(), get(), get(), get(), get(), get(), get(), get(), get(), get(), get()) }

    // Listeners
    single<ChatInputListener> { ChatInputListener(get()) }
    single<net.lumalyte.lg.interaction.listeners.GuildChatListener> {
        net.lumalyte.lg.interaction.listeners.GuildChatListener(get(), get(), get(), get(), get())
    }
    single { net.lumalyte.lg.application.services.PrivatePartyRetirement(get(), get()) }
    single<net.lumalyte.lg.infrastructure.listeners.GuildDisbandedListener> {
        net.lumalyte.lg.infrastructure.listeners.GuildDisbandedListener(get(), get(), get(), get())
    }
    single<net.lumalyte.lg.infrastructure.services.GuildEmojiGrantService> {
        net.lumalyte.lg.infrastructure.services.GuildEmojiGrantService(get(), get(), get())
    }
    single<net.lumalyte.lg.application.persistence.EmojiGrantRepository> {
        net.lumalyte.lg.infrastructure.persistence.guilds.EmojiGrantRepositorySQLite(get())
    }
    single<net.lumalyte.lg.application.services.EmojiPermissionGateway> {
        net.lumalyte.lg.infrastructure.services.LuckPermsEmojiPermissionGateway()
    }
    single {
        net.lumalyte.lg.application.services.GuildEmojiGrantReconciler(get(), get(), get(), get())
    }
    single<net.lumalyte.lg.infrastructure.listeners.GuildEmojiGrantListener> {
        net.lumalyte.lg.infrastructure.listeners.GuildEmojiGrantListener(get())
    }

    single<net.lumalyte.lg.application.persistence.GuildDiscordRoleRepository> {
        net.lumalyte.lg.infrastructure.persistence.guilds.GuildDiscordRoleRepositorySQL(get())
    }
    single<net.lumalyte.lg.application.services.DiscordGuildRoleGateway> {
        if (org.bukkit.Bukkit.getPluginManager().getPlugin("DiscordSRV") != null) {
            net.lumalyte.lg.infrastructure.services.DiscordSrvGuildRoleGateway()
        } else {
            net.lumalyte.lg.infrastructure.services.UnavailableDiscordGuildRoleGateway()
        }
    }
    single {
        net.lumalyte.lg.application.services.GuildDiscordRoleService(get(), get(), get(), get(), get(), get(), get())
    }
    single<net.lumalyte.lg.infrastructure.listeners.GuildDiscordRoleListener> {
        net.lumalyte.lg.infrastructure.listeners.GuildDiscordRoleListener(get())
    }
    // REQ-298: Discord roles for guild prestige tiers.
    single<net.lumalyte.lg.application.persistence.PrestigeRoleAwardRepository> {
        net.lumalyte.lg.infrastructure.persistence.guilds.PrestigeRoleAwardRepositorySQL(get())
    }
    single {
        net.lumalyte.lg.application.services.PrestigeDiscordRoleService(
            get(), get(), get(), getOrNull<net.lumalyte.lg.application.persistence.PrestigeAdministration>(),
            get(), get(), get(), get(),
            get<java.util.concurrent.ExecutorService>(named("VirtualThreadExecutor")),
        ) { _, path -> net.lumalyte.lg.infrastructure.services.PrestigeRoleIcons.load(org.bukkit.Bukkit.getWorldContainer(), path) }
    }
    single { net.lumalyte.lg.infrastructure.listeners.PrestigeDiscordRoleListener(get()) }
    single<net.lumalyte.lg.application.services.DiscordAccountLinkSubscription> {
        if (org.bukkit.Bukkit.getPluginManager().getPlugin("DiscordSRV") != null) {
            net.lumalyte.lg.infrastructure.services.DiscordSrvAccountLinkSubscription(
                get(),
                get(),
                get<java.util.concurrent.ExecutorService>(named("VirtualThreadExecutor")),
            )
        } else {
            net.lumalyte.lg.infrastructure.services.UnavailableDiscordAccountLinkSubscription()
        }
    }
    single<net.lumalyte.lg.application.services.DiscordGuildProfileSubscription> {
        if (org.bukkit.Bukkit.getPluginManager().getPlugin("DiscordSRV") != null) {
            net.lumalyte.lg.infrastructure.services.DiscordSrvGuildProfileSubscription(
                plugin = get(),
                profiles = get(),
                guildListService = get(),
                killService = get(),
                warService = get(),
                seasonalElo = get(),
                executor = get<java.util.concurrent.ExecutorService>(named("VirtualThreadExecutor")),
            )
        } else {
            net.lumalyte.lg.infrastructure.services.UnavailableDiscordGuildProfileSubscription()
        }
    }

    single<net.lumalyte.lg.infrastructure.listeners.RoseChatCleanupListener> {
        net.lumalyte.lg.infrastructure.listeners.RoseChatCleanupListener(get(), get(), get(), get(), get())
    }
    single { net.lumalyte.lg.infrastructure.listeners.GlobalChatVisibilityListener(get()) }
    single { net.lumalyte.lg.infrastructure.listeners.ChatDestinationIndicator(get(), get()) }
    single<net.lumalyte.lg.infrastructure.listeners.InviteBlockChatListener> {
        net.lumalyte.lg.infrastructure.listeners.InviteBlockChatListener(get())
    }
    single<net.lumalyte.lg.infrastructure.listeners.GuildMuteChatListener> {
        net.lumalyte.lg.infrastructure.listeners.GuildMuteChatListener(get(), get(), get())
    }
}

/**
 * Progression module - Combat, kills, wars, and guild progression
 */
fun progressionModule() = module {
    single { net.lumalyte.lg.infrastructure.services.GuildAchievementRuntime(get<JavaPlugin>(), get(), get(),
        createdAt = { id -> get<net.lumalyte.lg.application.persistence.GuildRepository>().getById(id)?.createdAt },
        guildXp = { guild, amount, payout -> get<net.lumalyte.lg.application.services.ProgressionService>()
            .awardSystemExperienceOnce(guild, amount, net.lumalyte.lg.domain.values.ExperienceSource.GUILD_ADVANCEMENT, payout) },
        playtimeStore = net.lumalyte.lg.infrastructure.persistence.guilds.MemberPlaytimeStoreSQL(get()),
        outbox = net.lumalyte.lg.infrastructure.persistence.guilds.GuildXpOutboxSQL(get()),
        xpEligibility = net.lumalyte.lg.infrastructure.services.AdvancementXpConnections.check(
            { get<ConfigService>().loadConfig().advancementXp }, get())) }
    single { net.lumalyte.lg.application.services.GuildActionCoordinator() }
    single { net.lumalyte.lg.domain.rewards.RewardCatalog.chapterTwo() }
    single<net.lumalyte.lg.application.persistence.ChronicleGoalRepository> {
        net.lumalyte.lg.infrastructure.persistence.guilds.ChronicleGoalRepositorySQL(get())
    }
    single {
        val members = get<MemberService>()
        val rewards = get<net.lumalyte.lg.application.services.GuildRewardService>()
        net.lumalyte.lg.application.services.GuildChronicleService(get(), get(),
            { actor, guild -> members.getMember(actor, guild) != null },
            { actor, guild -> members.hasPermission(actor, guild,
                net.lumalyte.lg.domain.entities.RankPermission.MANAGE_GUILD_SETTINGS) }, rewards::read)
    }
    single {
        net.lumalyte.lg.infrastructure.persistence.guilds.RewardPurchaseRepositorySQL(
            get(), get(), get(), get<net.lumalyte.lg.application.services.GuildActionCoordinator>()
        )
    }
    single { net.lumalyte.lg.application.services.GuildRewardPurchaseAccess(get(), get()) }
    single {
        val config = get<ConfigService>()
        val access = get<net.lumalyte.lg.application.services.GuildRewardPurchaseAccess>()
        net.lumalyte.lg.application.services.GuildRewardPurchaseService(get(), get(),
            { config.loadConfig().chapterTwoRewardsEnabled }, access::allowed)
    }
    single { net.lumalyte.lg.infrastructure.persistence.guilds.RewardOwnershipRepositorySQL(get(), get()) }
    single<net.lumalyte.lg.application.persistence.RewardOwnershipRepository> {
        get<net.lumalyte.lg.infrastructure.persistence.guilds.RewardOwnershipRepositorySQL>()
    }
    single<net.lumalyte.lg.application.persistence.PrestigeRepository> {
        net.lumalyte.lg.infrastructure.persistence.guilds.PrestigeRepositorySQL(
            get(),
            get(),
            get<net.lumalyte.lg.infrastructure.persistence.guilds.RewardOwnershipRepositorySQL>(),
            get(),
            get(),
        ) { get<ConfigService>().loadConfig() }
    }
    single<net.lumalyte.lg.application.services.GuildPrestigeAnnouncement> {
        net.lumalyte.lg.infrastructure.services.GuildPrestigeAnnouncementBukkit(get(), get())
    }
    single<net.lumalyte.lg.application.persistence.PrestigeAdministration> {
        get<net.lumalyte.lg.application.persistence.PrestigeRepository>()
            as net.lumalyte.lg.application.persistence.PrestigeAdministration
    }
    // REQ-184 to REQ-187: staff prestige tools.
    single {
        val credits = get<net.lumalyte.lg.application.services.PrestigeMemberCredits>()
        net.lumalyte.lg.application.services.PrestigeStaffService(
            get(), get(), get(), get(), get(), get(), getOrNull(), get(),
            // Commands run on the server thread, which credit dispatch requires.
            creditOnlineMembers = { guildId ->
                credits.deliverToOnlineMembers(guildId) { id -> org.bukkit.Bukkit.getPlayer(id)?.name }
            },
        )
    }
    single<net.lumalyte.lg.application.persistence.PrestigeHistory> {
        get<net.lumalyte.lg.application.persistence.PrestigeRepository>()
            as net.lumalyte.lg.application.persistence.PrestigeHistory
    }
    single { net.lumalyte.lg.application.services.GuildPrestigeStandings(get(), get()) }
    single {
        val configService = get<net.lumalyte.lg.application.services.ConfigService>()
        net.lumalyte.lg.application.services.GuildPrestigePerks(get()) {
            net.lumalyte.lg.domain.rewards.PrestigePerks(configService.loadConfig().progression.prestige.perks)
        }
    }
    single<net.lumalyte.lg.application.persistence.DisbandedPrestigeGuilds> {
        net.lumalyte.lg.infrastructure.persistence.guilds.PrestigeTombstonesSQL(get())
    }
    single<net.lumalyte.lg.application.persistence.PrestigeCreditLedger> {
        net.lumalyte.lg.infrastructure.persistence.guilds.PrestigeCreditLedgerSQL(get())
    }
    single {
        val config = get<ConfigService>()
        net.lumalyte.lg.application.services.PrestigeMemberCredits(
            get(), get(), get(),
            settings = {
                val credits = config.loadConfig().progression.prestige.memberCredits
                net.lumalyte.lg.application.services.PrestigeMemberCreditSettings(
                    enabled = credits.enabled,
                    minTenure = java.time.Duration.ofHours(credits.minTenureHours),
                    commands = credits.commands,
                    firstReachCommands = credits.firstReachCommands,
                )
            },
            dispatcher = net.lumalyte.lg.infrastructure.listeners.PrestigeCreditConsoleDispatcher(),
        )
    }
    // REQ-253: a single so the staff preview command can reuse it.
    single {
        net.lumalyte.lg.application.services.PrestigeFanfare(
            settings = { get<net.lumalyte.lg.application.services.ConfigService>().loadConfig().progression.prestige.fanfare },
            members = { guildId ->
                get<net.lumalyte.lg.application.services.MemberService>().getGuildMembers(guildId).map { it.playerId }
            },
            guildName = { guildId -> get<net.lumalyte.lg.application.services.GuildService>().getGuild(guildId)?.name },
            stage = net.lumalyte.lg.infrastructure.services.PrestigeFanfareBukkit(
                get(), get(), bedrock = { player -> get<PlatformDetectionService>().isBedrockPlayer(player) },
            ),
        )
    }
    single {
        net.lumalyte.lg.application.services.GuildPrestigeService(
            get(), get(), get(), get(), get(), get(), get(),
            history = get(),
            notifiers = listOf(
                get<net.lumalyte.lg.application.services.GuildPrestigeStandings>(),
                net.lumalyte.lg.infrastructure.services.GuildPrestigeEventBukkit(),
                net.lumalyte.lg.infrastructure.listeners.PrestigeCreditNotifier(get()),
                get<net.lumalyte.lg.application.services.PrestigeFanfare>(),
                prestigeDiscordPost(),
            ),
            refreshGuildLevel = { guildId -> get<GuildRepository>().refreshCachedLevel(guildId) },
            grantHallTheme = { guildId, theme ->
                get<net.lumalyte.lg.application.services.HallThemeService>().earnFromPrestige(guildId, theme)
            },
        )
    }
    single {
        net.lumalyte.lg.infrastructure.listeners.PrestigeCreditJoinListener(get(), get())
    }
    single { net.lumalyte.lg.infrastructure.persistence.guilds.RewardStateRepositorySQL(get(), get()) }
    single {
        val config = get<ConfigService>()
        net.lumalyte.lg.application.services.GuildRewardService(
            net.lumalyte.lg.application.persistence.RewardStateRepository { guildId ->
                get<net.lumalyte.lg.infrastructure.persistence.guilds.RewardStateRepositorySQL>().read(guildId)
            }, get(), {
                val current = config.loadConfig()
                net.lumalyte.lg.domain.rewards.RewardReadSettings(current.chapterTwoRewardsEnabled,
                    current.bank.maxBankBalance.toLong(), current.guild.maxMembersPerGuild)
            })
    }
    // Repositories
    single<KillRepository> { KillRepositorySQLite(get()) }
    single<ProgressionRepository> { ProgressionRepositorySQLite(get(), get()) }
    single<net.lumalyte.lg.infrastructure.persistence.guilds.ExperienceAwardRepositorySQL> {
        net.lumalyte.lg.infrastructure.persistence.guilds.ExperienceAwardRepositorySQL(
            get(),
            { net.lumalyte.lg.domain.values.ProgressionCurve.from(get<ConfigService>().loadConfig().progression) },
        )
    }
    single<net.lumalyte.lg.application.persistence.ExperienceAwardRepository> { get<net.lumalyte.lg.infrastructure.persistence.guilds.ExperienceAwardRepositorySQL>() }
    single<net.lumalyte.lg.application.persistence.GuildShopXpRepository> {
        net.lumalyte.lg.infrastructure.persistence.guilds.GuildShopXpRepositorySQL(
            get(), get<net.lumalyte.lg.infrastructure.persistence.guilds.ExperienceAwardRepositorySQL>(), get(),
        )
    }
    single<net.lumalyte.lg.application.persistence.BankProgressionRepository> {
        net.lumalyte.lg.infrastructure.persistence.guilds.BankProgressionRepositorySQL(get(), get())
    }
    single<net.lumalyte.lg.application.persistence.BankDepositXpRepository> {
        net.lumalyte.lg.infrastructure.persistence.guilds.BankDepositXpRepositorySQL(get(), get())
    }
    single {
        net.lumalyte.lg.application.services.BankDepositXpQuotes(
            get(), get(), questRevision = { get<net.lumalyte.lg.application.persistence.QuestRepository>().currentBankQuestRevision() },
        )
    }
    single {
        net.lumalyte.lg.application.services.BankDepositXpDeliveryService(
            get(),
            publish = { guildId, level, acknowledged ->
                // Resolve on publication, avoiding the ProgressionService/BankService constructor cycle.
                get<ProgressionService>().onCommittedBankDepositExperience(guildId, level, acknowledged)
            },
            onFailure = { transactionId, error ->
                get<LumaGuilds>().logger.log(java.util.logging.Level.WARNING,
                    "Bank XP delivery or cache publication remains pending for $transactionId", error)
            },
        )
    }
    single<LeaderboardRepository> { LeaderboardRepositorySQLite(get()) }
    single<net.lumalyte.lg.application.persistence.GuildListRepository> {
        net.lumalyte.lg.infrastructure.persistence.guilds.GuildListRepositorySQL(get())
    }
    single<net.lumalyte.lg.application.persistence.SpawnBannerRepository> {
        net.lumalyte.lg.infrastructure.persistence.guilds.SpawnBannerRepositorySQL(get())
    }
    single<net.lumalyte.lg.application.persistence.QuestRepository> {
        net.lumalyte.lg.infrastructure.persistence.guilds.QuestRepositorySQLite(get())
    }
    single<net.lumalyte.lg.application.persistence.BlockProvenanceRepository> {
        net.lumalyte.lg.infrastructure.persistence.guilds.BlockProvenanceRepositorySQLite(get())
    }
    single {
        net.lumalyte.lg.infrastructure.listeners.BlockProvenanceOperationQueue(
            get<ExecutorService>(named("VirtualThreadExecutor"))
        )
    }

    // Services
    // REQ-199: kill stats come from the kill log; the old kill tables were never written.
    single<net.lumalyte.lg.application.persistence.GuildKillLog> {
        net.lumalyte.lg.infrastructure.persistence.guilds.GuildKillLogSQL(get())
    }
    single<KillService> {
        val members = get<MemberService>()
        net.lumalyte.lg.infrastructure.services.KillServiceLog(get(), guildOf = { members.getPlayerGuilds(it).singleOrNull() })
    }
    single<CombatService> { CombatServiceBukkit(get(), get(), get(), get()) }
    single<PlaytimeActivityService> { PlaytimeActivityServiceBukkit() }
    single {
        val config = get<ConfigService>()
        net.lumalyte.lg.application.services.PermanentExperienceService(get(), get()) {
            // REQ-178: the dated boost or today's weekend boost, whichever is larger.
            val progression = config.loadConfig().progression
            net.lumalyte.lg.domain.values.ActiveExperienceBoost.at(java.time.Instant.now(), progression.xpBoost, progression.weekendBoost)
        }
    }
    single {
        net.lumalyte.lg.application.services.ChapterTwoGuildAwardService(
            get(), get(), get(), get(), get(),
            onCommittedExperience = { guildId, level ->
                // Resolve only after an award, avoiding a constructor cycle with ProgressionService.
                runCatching { get<ProgressionService>().onCommittedExperience(guildId, level) }
                    .onFailure { error ->
                        get<LumaGuilds>().logger.log(
                            java.util.logging.Level.WARNING, "Failed to publish committed guild XP for $guildId", error,
                        )
                    }
            },
        )
    }
    single { net.lumalyte.lg.infrastructure.services.SeasonalEloCoordinator(get(), get()) }
    single<ProgressionService> { ProgressionServiceBukkit(get(), get(), get(), get(), get(), get<LumaGuilds>(), get(), get(), get(), get()) }
    single<net.lumalyte.lg.application.persistence.WarRepository> {
        net.lumalyte.lg.infrastructure.persistence.guilds.WarRepositorySQL(get())
    }
    single<net.lumalyte.lg.application.persistence.WarNotificationRepository> {
        net.lumalyte.lg.infrastructure.persistence.guilds.WarNotificationRepositorySQL(get())
    }
    single<net.lumalyte.lg.application.persistence.QuestCompletionNotificationRepository> {
        net.lumalyte.lg.infrastructure.persistence.guilds.QuestCompletionNotificationRepositorySQL(get())
    }
    single<net.lumalyte.lg.application.persistence.PlayerNotificationPreferenceRepository> {
        net.lumalyte.lg.infrastructure.persistence.guilds.PlayerNotificationPreferenceRepositorySQL(get())
    }
    single<net.lumalyte.lg.infrastructure.services.ToastSender> {
        net.lumalyte.lg.infrastructure.services.PacketEventsToastSender(get<LumaGuilds>())
    }
    single<net.lumalyte.lg.application.services.QuestCompletionNotifier> {
        val plugin = get<LumaGuilds>()
        net.lumalyte.lg.infrastructure.services.QuestCompletionNotifierBukkit(
            get(), get(), get(), get(), get(),
            onMainThread = { action ->
                if (org.bukkit.Bukkit.isPrimaryThread()) action()
                else org.bukkit.Bukkit.getScheduler().callSyncMethod(plugin) { action() }
                    .get(5, java.util.concurrent.TimeUnit.SECONDS)
            },
        )
    }
    single<net.lumalyte.lg.application.services.GuildDisbandAnnouncementService> {
        net.lumalyte.lg.infrastructure.services.GuildDisbandAnnouncementServiceBukkit(
            get(), get(), get(),
        )
    }
    single<net.lumalyte.lg.application.services.WarNotificationService> {
        net.lumalyte.lg.infrastructure.services.WarNotificationServiceBukkit(
            get<LumaGuilds>(), get(), get(), get(), get(), get(), get(),
            moments = get(),
        )
    }
    single { net.lumalyte.lg.infrastructure.services.GuildMomentPresenter(get<LumaGuilds>(), get()) }
    single<net.lumalyte.lg.application.services.GuildLoginNotificationService> {
        net.lumalyte.lg.infrastructure.services.GuildLoginNotificationServiceBukkit(
            get(), get(), get(), get(),
            startupAtMillis = get<LumaGuilds>().enabledAtMillis,
        )
    }
    single { net.lumalyte.lg.application.services.WarPaymentService(get(), get()) }
    single<WarService> {
        WarServiceBukkit(
            configService = get(),
            bankService = get(),
            progressionRepository = get(),
            progressionConfigService = get(),
            chapterTwoGuildAwardService = get(),
            progressionService = get(),
            warRepository = get(),
            warPayments = get(),
            memberService = get(),
            guildRepository = get(),
            seasonalElo = get(),
            warNotifications = get(),
            memberRepository = get(),
            guildActions = get(),
        )
    }
    single<LeaderboardService> { LeaderboardServiceBukkit(get()) }
    single {
        net.lumalyte.lg.infrastructure.services.GuildLeaderboardProjectionService(
            get<LumaGuilds>(),
            get(),
            get(),
            getOrNull<ClaimRepository>(),
            get(),
            get(),
            get(),
        )
    }
    single {
        net.lumalyte.lg.application.services.GuildListService(
            get(),
            get(),
            get(),
            get(),
            get<java.util.concurrent.ExecutorService>(named("VirtualThreadExecutor")),
        )
    }
    single {
        net.lumalyte.lg.application.services.GuildDiscordProfileService(
            guildService = get(),
            memberService = get(),
            rankService = get(),
            progressionRepository = get(),
            prestigeService = get(),
            relationService = get(),
            playerNameResolver = { playerId: java.util.UUID ->
                org.bukkit.Bukkit.getOfflinePlayer(playerId).name
            },
        )
    }
    single {
        net.lumalyte.lg.infrastructure.services.SpawnBannerServiceBukkit(
            get<LumaGuilds>(), get(), get(), get(), get()
        )
    }
    single {
        net.lumalyte.lg.infrastructure.listeners.SpawnBannerListener(get(), get())
    }
    single {
        net.lumalyte.lg.infrastructure.web.handlers.GuildLeaderboardHandler(
            leaderboardService = get(),
            guildService = get(),
            memberService = get(),
            rankService = get(),
            bannerService = get(),
            progressionRepository = get(),
            leaderboardRepository = get(),
            bankService = get(),
            rewardOwnershipRepository = get(),
            seasonalElo = get(),
            config = get<ConfigService>().loadConfig().webApi
        )
    }
    single {
        net.lumalyte.lg.infrastructure.web.WebApiServer(
            plugin = get<LumaGuilds>(),
            config = get<ConfigService>().loadConfig().webApi,
            guildLeaderboardHandler = get(),
            prestigeFeed = net.lumalyte.lg.infrastructure.web.handlers.PrestigeHallFeed(
                history = get(),
                adjustments = getOrNull(),
                disbanded = get(),
                stints = get(),
                guilds = net.lumalyte.lg.infrastructure.web.handlers.PrestigeHallGuildsBukkit(get(), get(), get(), get(), get(), get()),
                catalog = get(),
                config = { get<ConfigService>().loadConfig().progression.prestige },
                statues = { get<ConfigService>().loadConfig().webApi.prestigeStatues },
                stallsLive = { org.bukkit.Bukkit.getPluginManager().isPluginEnabled("EnthusiaMarket") },
            ),
            playerGuildSnapshot = { players ->
                net.lumalyte.lg.infrastructure.persistence.guilds.PublicPlayerGuildSnapshotSql(get()).build(players)
            },
            guildQuestSnapshot = {
                net.lumalyte.lg.infrastructure.web.handlers.GuildQuestSnapshotHandler(
                    get<net.lumalyte.lg.application.persistence.QuestRepository>() as?
                        net.lumalyte.lg.application.persistence.PublicQuestSnapshotReader,
                    get(),
                ).build()
            },
        )
    }
    single<ModeService> { ModeServiceBukkit(get(), get(), get(), get()) }
    single<net.lumalyte.lg.infrastructure.services.ProgressionConfigService> {
        net.lumalyte.lg.infrastructure.services.ProgressionConfigService(get())
    }
    single<net.lumalyte.lg.application.services.QuestRewardSink> {
        net.lumalyte.lg.infrastructure.services.QuestRewardSinkBukkit(get(), get<LumaGuilds>())
    }
    single {
        val questConfig = get<net.lumalyte.lg.infrastructure.services.ProgressionConfigService>()
            .getProgressionConfig().quests
        net.lumalyte.lg.application.services.QuestService(
            repository = get(),
            rewards = get(),
            fullSetBonusExperience = questConfig.fullSetBonusXp,
            leaderboardWinnerExperience = questConfig.leaderboardWinnerXp,
            completionNotifier = get(),
        )
    }
single {
        net.lumalyte.lg.domain.services.QuestTargetCatalog(
            listOf(
                net.lumalyte.lg.infrastructure.services.BukkitQuestTargetProvider(get()),
                net.lumalyte.lg.infrastructure.services.NexoQuestTargetProvider(get())
            )
        )
    }
    single { net.lumalyte.lg.infrastructure.services.QuestAvailabilityNotifierBukkit(get(), get(), get(), get()) }
    single {
        val notifier = get<net.lumalyte.lg.infrastructure.services.QuestAvailabilityNotifierBukkit>()
        net.lumalyte.lg.infrastructure.services.WeeklyQuestCoordinator(get(), get(), get()) {
            notifier.onReset(org.bukkit.Bukkit.getOnlinePlayers())
        }
    }
    single<net.lumalyte.lg.application.services.DailyWarCostsService> {
        net.lumalyte.lg.infrastructure.services.DailyWarCostsServiceBukkit(get(), get(), get(), get())
    }

    // Listeners
    single<ProgressionEventListener> {
        ProgressionEventListener(
            progressionService = get(),
            memberService = get(),
            memberRepository = get(),
            configService = get(),
            asyncTaskService = get(),
            leaderboardService = get(),
            playtimeActivityService = get(),
            blockProvenanceRepository = get(),
            plugin = get(),
            virtualDispatcher = get(named("VirtualDispatcher")),
            taskScope = get<CoroutineScope>(),
            provenanceOperations = get(),
            lunarClientService = { getOrNull<net.lumalyte.lg.application.services.apollo.LunarClientService>() },
        )
    }
    single { net.lumalyte.lg.infrastructure.listeners.QuestProgressListener(get(), get(), get(), get(), get()) }
}

/**
 * Economy module - Bank and physical currency
 */
fun economyModule() = module {
    single<net.lumalyte.lg.application.persistence.BannerPurchaseRepository> {
        net.lumalyte.lg.infrastructure.persistence.guilds.BannerPurchaseRepositorySQL(get())
    }
    single { net.lumalyte.lg.application.services.BannerPurchaseService(get(), get()) }
    // Repositories
    single<BankRepository> { BankRepositorySQLite(get()) }
    single<net.lumalyte.lg.application.persistence.BankSettingsRepository> {
        net.lumalyte.lg.infrastructure.persistence.guilds.BankSettingsRepositorySQLite(get())
    }

    // Services
    single { net.lumalyte.lg.infrastructure.persistence.guilds.GuildGoldRepositorySQL(get()) }
    single<net.lumalyte.lg.application.persistence.GuildGoldRepository> {
        get<net.lumalyte.lg.infrastructure.persistence.guilds.GuildGoldRepositorySQL>()
    }
    single {
        val config = get<ConfigService>()
        val progression = get<net.lumalyte.lg.application.persistence.ProgressionRepository>()
        val rewards = get<net.lumalyte.lg.infrastructure.services.ProgressionConfigService>()
        val members = get<net.lumalyte.lg.application.persistence.MemberRepository>()
        val ranks = get<net.lumalyte.lg.application.persistence.RankRepository>()
        val guilds = get<net.lumalyte.lg.application.persistence.GuildRepository>()
        net.lumalyte.lg.application.services.GuildGoldService(
            repository = get(),
            settingsProvider = net.lumalyte.lg.infrastructure.services.ConfiguredGuildGoldSettings(
                config, progression, rewards, get()),
            authorization = object : net.lumalyte.lg.application.services.GuildGoldAuthorizationPort {
                private fun allowed(playerId: java.util.UUID, guildId: java.util.UUID,
                    permission: net.lumalyte.lg.domain.entities.RankPermission): Boolean {
                    val member = members.getByPlayerAndGuild(playerId, guildId) ?: return false
                    return ranks.getById(member.rankId)?.permissions?.contains(permission) == true
                }
                override fun canDeposit(playerId: java.util.UUID, guildId: java.util.UUID) =
                    allowed(playerId, guildId, net.lumalyte.lg.domain.entities.RankPermission.DEPOSIT_TO_BANK)
                override fun canDepositToVault(playerId: java.util.UUID, guildId: java.util.UUID) =
                    allowed(playerId, guildId, net.lumalyte.lg.domain.entities.RankPermission.DEPOSIT_TO_VAULT)
                override fun canDepositPhysical(playerId: java.util.UUID, guildId: java.util.UUID) =
                    members.getByPlayerAndGuild(playerId, guildId) != null
                override fun canWithdraw(playerId: java.util.UUID, guildId: java.util.UUID) =
                    allowed(playerId, guildId, net.lumalyte.lg.domain.entities.RankPermission.WITHDRAW_FROM_BANK)
            },
            personalEconomy = net.lumalyte.lg.infrastructure.services.VaultPersonalEconomyAdapter(
                { org.bukkit.Bukkit.getServicesManager().getRegistration(net.milkbowl.vault.economy.Economy::class.java)?.provider },
                { org.bukkit.Bukkit.getOfflinePlayer(it) },
            ),
            physicalGold = get<net.lumalyte.lg.infrastructure.services.BukkitPhysicalGoldAdapter>(),
            additionalFrozen = { guildId -> guilds.getById(guildId)?.bankFrozen == true },
            rewardPurchases = object : net.lumalyte.lg.application.persistence.RewardPurchaseRepository {
                override fun purchase(request: net.lumalyte.lg.domain.rewards.RewardPurchaseRequest,
                    guard: () -> net.lumalyte.lg.domain.rewards.RewardPurchaseRejection?) =
                    get<net.lumalyte.lg.infrastructure.persistence.guilds.RewardPurchaseRepositorySQL>().purchase(request, guard)
            },
            rewardPurchaseAuthorization = get<net.lumalyte.lg.application.services.GuildRewardPurchaseAccess>()::allowed,
            rewardPurchasesEnabled = { config.loadConfig().chapterTwoRewardsEnabled },
            depositXpQuote = { actorId -> get<net.lumalyte.lg.application.services.BankDepositXpQuotes>().capture(actorId) },
            periodStartProvider = {
                java.time.LocalDate.now(java.time.ZoneOffset.UTC)
                    .atStartOfDay(java.time.ZoneOffset.UTC).toInstant().toEpochMilli()
            },
        )
    }
    single {
        net.lumalyte.lg.infrastructure.services.BukkitPhysicalGoldAdapter.fromConfig(
            { org.bukkit.Bukkit.getPlayer(it) }, get<ConfigService>().loadConfig().vault,
            net.lumalyte.lg.infrastructure.services.PhysicalGoldJournal(get()))
    }
    single(named("WarBannerRawGold")) {
        net.lumalyte.lg.infrastructure.services.BukkitPhysicalGoldAdapter(
            { org.bukkit.Bukkit.getPlayer(it) },
            org.bukkit.Material.RAW_GOLD,
            org.bukkit.Material.RAW_GOLD_BLOCK,
            9L,
            net.lumalyte.lg.infrastructure.services.PhysicalGoldJournal(get()),
        )
    }
    single<net.lumalyte.lg.application.persistence.WarBannerRepository> {
        net.lumalyte.lg.infrastructure.persistence.guilds.WarBannerRepositorySQL(get())
    }
    single {
        val members = get<net.lumalyte.lg.application.persistence.MemberRepository>()
        val ranks = get<net.lumalyte.lg.application.persistence.RankRepository>()
        val wars = get<net.lumalyte.lg.application.services.WarService>()
        val config = get<ConfigService>()
        net.lumalyte.lg.application.services.WarBannerService(
            repository = get(),
            physicalGold = get<net.lumalyte.lg.infrastructure.services.BukkitPhysicalGoldAdapter>(
                named("WarBannerRawGold")
            ),
            config = { config.loadConfig().warBanner },
            isMember = { playerId, guildId ->
                members.getByPlayerAndGuild(playerId, guildId) != null
            },
            canPlace = { playerId, guildId ->
                val member = members.getByPlayerAndGuild(playerId, guildId)
                member != null && ranks.getById(member.rankId)?.permissions
                    ?.contains(net.lumalyte.lg.domain.entities.RankPermission.PLACE_WAR_BANNER) == true
            },
            hasActiveWar = { guildId ->
                wars.getWarsForGuild(guildId).any { it.isActive }
            },
        )
    }
    single {
        net.lumalyte.lg.infrastructure.services.WarBannerServiceBukkit(
            get<LumaGuilds>(), get(), get(), get(), get(),
        )
    }
    single {
        net.lumalyte.lg.infrastructure.listeners.WarBannerListener(
            get(), get(), get(), get(),
        )
    }
    single {
        net.lumalyte.lg.infrastructure.services.VaultGuildCreationPaymentAdapter(
            net.lumalyte.lg.infrastructure.services.VaultPersonalEconomyAdapter(
                { org.bukkit.Bukkit.getServicesManager().getRegistration(net.milkbowl.vault.economy.Economy::class.java)?.provider },
                { org.bukkit.Bukkit.getOfflinePlayer(it) },
            ),
            net.lumalyte.lg.infrastructure.services.GuildCreationVaultJournal(get()),
            net.lumalyte.lg.infrastructure.services.PhysicalGoldJournal(get())::pending,
        )
    }
    single {
        net.lumalyte.lg.application.services.GuildCostService(
            { get<ConfigService>().loadConfig() },
            get<net.lumalyte.lg.infrastructure.services.VaultGuildCreationPaymentAdapter>(),
            get<net.lumalyte.lg.application.services.GuildGoldService>(),
            reportCreationFailure = { transactionId, error ->
                org.slf4j.LoggerFactory.getLogger("GuildCreationPayments")
                    .error("Guild setup/payment requires review; transaction={}", transactionId, error)
            },
        )
    }
    single {
        net.lumalyte.lg.application.services.GuildHomeActivationService(
            repository = get(),
            costs = get(),
            maySetHome = { guildId, homeName, actorId, existedBefore, _ ->
                // Resolve lazily to avoid a constructor cycle; never debit when the actor
                // lost MANAGE_HOME or a "new" name appeared after the UI was opened.
                val guilds = get<net.lumalyte.lg.application.services.GuildService>()
                if (!guilds.hasPermission(actorId, guildId, net.lumalyte.lg.domain.entities.RankPermission.MANAGE_HOME)) {
                    false
                } else {
                    val saved = guilds.getHomes(guildId)
                    val access = get<net.lumalyte.lg.application.persistence.GuildHomeAccessRepository>()
                    val nameAllowed = if (existedBefore) {
                        saved.homes.containsKey(homeName) && !guilds.isHomeLocked(guildId, homeName)
                    } else {
                        if (saved.size == 0) access.prepareEmptyGuild(guildId)
                        val noCollision = saved.homeNames.none { it.equals(homeName, ignoreCase = true) }
                        val freeSlot = if (access.isManaged(guildId)) {
                            saved.size < 16 && access.canGrantNewHome(guildId, guilds.getAvailableHomeSlots(guildId))
                        } else saved.size < guilds.getAvailableHomeSlots(guildId)
                        noCollision && freeSlot
                    }
                    // Homes can be anywhere. Never consult claim storage for home locations.
                    nameAllowed
                }
            },
            config = { get<ConfigService>().loadConfig() },
            homeAccessState = { guildId, homeName ->
                get<net.lumalyte.lg.application.persistence.GuildHomeAccessRepository>().state(guildId, homeName)
            },
            paidOutpostForNewHome = { guildId, _ ->
                val guilds = get<net.lumalyte.lg.application.services.GuildService>()
                get<net.lumalyte.lg.application.persistence.GuildHomeAccessRepository>()
                    .willUsePaidOutpostForNewHome(guildId, guilds.getAvailableHomeSlots(guildId))
            },
        )
    }
    single<BankService> { BankServiceBukkit(get(), get(), get(), get(), get(), get(), get(), get(), get(), get(), get()) }
    single<net.lumalyte.lg.application.services.BankAutomationService> {
        net.lumalyte.lg.application.services.BankAutomationService(get(), get(), get(), get(), get())
    }
    single<net.lumalyte.lg.application.services.PhysicalCurrencyService> {
        net.lumalyte.lg.infrastructure.services.PhysicalCurrencyServiceBukkit(get(), get())
    }
}

/**
 * Vault module - Guild vault system with inventory management and backups
 */
fun vaultModule() = module {
    // Repositories
    single<net.lumalyte.lg.application.persistence.GuildVaultRepository> {
        net.lumalyte.lg.infrastructure.persistence.guilds.GuildVaultRepositorySQLite(get())
    }
    single<net.lumalyte.lg.infrastructure.persistence.guilds.VaultTransactionLogger> {
        net.lumalyte.lg.infrastructure.persistence.guilds.VaultTransactionLogger(get())
    }

    // Services
    single<net.lumalyte.lg.infrastructure.vault.VaultInventoryManager> {
        val config = get<ConfigService>().loadConfig()
        net.lumalyte.lg.infrastructure.vault.VaultInventoryManager(get(), get(), config.vault)
    }
    single<net.lumalyte.lg.application.services.GuildVaultService> {
        net.lumalyte.lg.infrastructure.services.GuildVaultServiceBukkit(
            get<LumaGuilds>(),
            get(),
            get(),
            get(),
            get(),
            get(),
            get(),
            get(),
            getOrNull<GetClaimAtPosition>(),
            get()
        )
    }
    single<net.lumalyte.lg.infrastructure.vault.VaultAutoSaveService> {
        val config = get<ConfigService>().loadConfig()
        net.lumalyte.lg.infrastructure.vault.VaultAutoSaveService(
            get<LumaGuilds>(),
            get(),
            get(),
            config.vault.transactionLogRetentionDays
        )
    }
    single<net.lumalyte.lg.application.services.VaultBackupService> {
        net.lumalyte.lg.infrastructure.services.VaultBackupServiceBukkit(
            get<LumaGuilds>(),
            get(),
            get()
        )
    }
    single<net.lumalyte.lg.infrastructure.services.VaultHologramService> {
        net.lumalyte.lg.infrastructure.services.VaultHologramService(get(), get(), get())
    }
    // REQ-260/261: Hall of Prestige themes and display choices.
    single<net.lumalyte.lg.application.persistence.HallDisplayRepository> {
        net.lumalyte.lg.infrastructure.persistence.guilds.HallDisplayRepositorySQL(get())
    }
    single {
        net.lumalyte.lg.application.services.HallThemeService(
            repository = get(),
            prestigeCount = { guildId -> get<net.lumalyte.lg.application.services.GuildPrestigeService>().overview(guildId)?.prestigeCount },
            canManage = { actor, guildId ->
                get<MemberService>().hasPermission(actor, guildId, net.lumalyte.lg.domain.entities.RankPermission.MANAGE_BANNER)
            },
            isMember = { playerId, guildId -> get<MemberService>().getMember(playerId, guildId) != null },
            changed = { getOrNull<net.lumalyte.lg.infrastructure.services.HallStatueService>()?.refreshSoon() },
        )
    }
    // REQ-275: Hall of Prestige pedestals and statues.
    single<net.lumalyte.lg.application.persistence.HallPedestalRepository> {
        net.lumalyte.lg.infrastructure.persistence.guilds.HallPedestalRepositorySQL(get())
    }
    single {
        net.lumalyte.lg.infrastructure.services.HallStatueService(
            get<LumaGuilds>(), get(), get(), get(), get(), get(), get(), getOrNull(),
        )
    }
    // REQ-266: menu reads off the main thread.
    single<net.lumalyte.lg.interaction.menus.MenuLoader> { net.lumalyte.lg.interaction.menus.BukkitMenuLoader(get()) }
    // REQ-264: viewer-only Hall statue preview.
    single { net.lumalyte.lg.infrastructure.services.HallPreviewService(get()) }
    // REQ-242 to REQ-248: the Prestige VI second vault.
    single<net.lumalyte.lg.application.persistence.SecondVaultRepository> {
        net.lumalyte.lg.infrastructure.persistence.guilds.SecondVaultRepositorySQL(get())
    }
    single {
        net.lumalyte.lg.infrastructure.services.SecondVaultService(
            get<LumaGuilds>(), get(), get(), get(), get(), get(), get(), get(),
        )
    }
    single { net.lumalyte.lg.infrastructure.listeners.SecondVaultListener(get(), get(), get(), get(), get(), get()) }

    // Listeners
    single<net.lumalyte.lg.interaction.listeners.VaultInventoryListener> {
        val config = get<ConfigService>().loadConfig()
        net.lumalyte.lg.interaction.listeners.VaultInventoryListener(
            get<LumaGuilds>(),
            get(),
            get(),
            config.vault,
            get(),
            get(),
            get(),
            get(),
            bankService = lazy { get<net.lumalyte.lg.application.services.BankService>() },
            lang = lazy { get<net.badgersmc.nexus.i18n.LangService>() },
            menuServices = { get<net.lumalyte.lg.interaction.menus.MenuFactory>().menuServices },
        )
    }
}

/**
 * Utilities module - Export and teleportation
 */
fun utilitiesModule() = module {
    // Async task service for virtual thread I/O operations
    single<net.lumalyte.lg.infrastructure.services.AsyncTaskService> {
        net.lumalyte.lg.infrastructure.services.AsyncTaskService(
            scope = get<CoroutineScope>(),
            virtualDispatcher = get<CoroutineDispatcher>(named("VirtualDispatcher")),
            plugin = get<LumaGuilds>()
        )
    }

    // Other utilities
    single<net.lumalyte.lg.infrastructure.services.TeleportationService> {
        // REQ-179: Quick Travel shortens the home countdown and cooldown.
        net.lumalyte.lg.infrastructure.services.TeleportationService(
            get(), get(),
            net.lumalyte.lg.application.services.HomeTravel(get(), get(), get()),
        )
    }
}

/**
 * Integration module - PlaceholderAPI and Apollo (Lunar Client)
 */
fun integrationModule(plugin: LumaGuilds) = module {
    // PlaceholderAPI
    single { legacyLumaGuildsExpansion() }

    // Apollo Integration (Lunar Client)
    val apolloAvailable = try {
        org.bukkit.Bukkit.getPluginManager().getPlugin("Apollo-Bukkit") != null
    } catch (e: Exception) {
        false
    }

    if (apolloAvailable && plugin.config.getBoolean("apollo.enabled", true)) {
        single<net.lumalyte.lg.application.services.apollo.LunarClientService> {
            net.lumalyte.lg.infrastructure.services.apollo.LunarClientServiceBukkit()
        }

        // Guild Teams
        if (plugin.config.getBoolean("apollo.teams.enabled", true)) {
            single<net.lumalyte.lg.infrastructure.services.apollo.GuildTeamService> {
                net.lumalyte.lg.infrastructure.services.apollo.GuildTeamService(
                    plugin = get(),
                    lunarClientService = get(),
                    guildService = get(),
                    memberService = get(),
                    rankService = get()
                )
            }

            single<net.lumalyte.lg.infrastructure.listeners.apollo.GuildTeamListener> {
                net.lumalyte.lg.infrastructure.listeners.apollo.GuildTeamListener(
                    guildTeamService = get(),
                    memberService = get(),
                    guildWaypointService = getOrNull(),
            guildNotificationService = { getOrNull<net.lumalyte.lg.infrastructure.services.apollo.GuildNotificationService>() },
        )
            }
        }

        // Guild Waypoints
        if (plugin.config.getBoolean("apollo.waypoints.enabled", true)) {
            single<net.lumalyte.lg.infrastructure.services.apollo.GuildWaypointService> {
                net.lumalyte.lg.infrastructure.services.apollo.GuildWaypointService(
                    plugin = get(),
                    lunarClientService = get(),
                    guildService = get(),
                    memberService = get()
                )
            }
        }

        // Guild Notifications
        if (plugin.config.getBoolean("apollo.notifications.enabled", true)) {
            single<net.lumalyte.lg.infrastructure.services.apollo.GuildNotificationService> {
                net.lumalyte.lg.infrastructure.services.apollo.GuildNotificationService(
                    plugin = get(),
                    lunarClientService = get(),
                    guildService = get(),
                    memberService = get()
                )
            }

            single<net.lumalyte.lg.infrastructure.listeners.apollo.GuildNotificationListener> {
                net.lumalyte.lg.infrastructure.listeners.apollo.GuildNotificationListener(
                    notificationService = get(),
                    guildService = get(),
                    memberService = get()
                )
            }
        }

        // Guild Rich Presence
        if (plugin.config.getBoolean("apollo.richpresence.enabled", true)) {
            single<net.lumalyte.lg.infrastructure.services.apollo.GuildRichPresenceService> {
                net.lumalyte.lg.infrastructure.services.apollo.GuildRichPresenceService(
                    plugin = get(),
                    lunarClientService = get(),
                    guildService = get(),
                    memberService = get()
                )
            }

            single<net.lumalyte.lg.infrastructure.listeners.apollo.GuildRichPresenceListener> {
                net.lumalyte.lg.infrastructure.listeners.apollo.GuildRichPresenceListener(
                    richPresenceService = get()
                )
            }
        }

        plugin.logger.info("✓ Apollo integration enabled - Lunar Client features active")
    } else {
        plugin.logger.info("⚠ Apollo integration disabled - Lunar Client features unavailable")
    }
}

/**
 * Main application module that combines all feature modules
 * This is the entry point for Koin dependency injection
 */
fun appModule(plugin: LumaGuilds, storage: Storage<*>, scope: CoroutineScope, claimsEnabled: Boolean = true) = listOf(
        coreModule(plugin, storage, scope),
        guildsModule(),
        socialModule(),
        progressionModule(),
        economyModule(),
        vaultModule(),
        utilitiesModule(),
        integrationModule(plugin)
    ) + if (claimsEnabled) {
        listOf(claimsModule(), guildClaimsIntegrationModule())
    } else {
        emptyList()
    }

/** REQ-188: the Discord webhook listener, reading config and lang on every post. */
private fun org.koin.core.scope.Scope.prestigeDiscordPost(): net.lumalyte.lg.application.services.PrestigeDiscordPost {
    val config = get<net.lumalyte.lg.application.services.ConfigService>()
    val lang = get<net.badgersmc.nexus.i18n.LangService>()
    val guilds = get<net.lumalyte.lg.application.services.GuildService>()
    val catalog = get<net.lumalyte.lg.domain.rewards.RewardCatalog>()
    return net.lumalyte.lg.application.services.PrestigeDiscordPost(
        settings = { config.loadConfig().progression.prestige.discord },
        text = {
            net.lumalyte.lg.application.services.PrestigeDiscordText(
                title = lang.raw("discord.prestige.title"),
                actor = lang.raw("discord.prestige.actor"),
                kept = lang.raw("discord.prestige.kept"),
                first = lang.raw("discord.prestige.first"),
                footer = lang.raw("discord.prestige.footer"),
            )
        },
        guildName = { id -> guilds.getGuild(id)?.name },
        playerName = { id -> org.bukkit.Bukkit.getOfflinePlayer(id).name },
        rewardName = { id -> catalog.find(id)?.name },
        send = net.lumalyte.lg.infrastructure.services.DiscordWebhookSender(),
    )
}
