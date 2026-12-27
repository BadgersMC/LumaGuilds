package net.lumalyte.lg.di.nexus

import net.badgersmc.nexus.core.NexusContext
import net.lumalyte.lg.LumaGuilds
import net.lumalyte.lg.application.services.DiscordAccountLinkSubscription
import net.lumalyte.lg.application.services.DiscordGuildProfileSubscription
import net.lumalyte.lg.application.services.GuildDiscordProfileService
import net.lumalyte.lg.application.services.GuildDiscordRoleService
import net.lumalyte.lg.application.services.GuildListService
import net.lumalyte.lg.application.services.KillService
import net.lumalyte.lg.application.services.WarService
import net.lumalyte.lg.infrastructure.services.DiscordSrvAccountLinkSubscription
import net.lumalyte.lg.infrastructure.services.DiscordSrvGuildProfileSubscription
import net.lumalyte.lg.infrastructure.services.SeasonalEloCoordinator
import net.lumalyte.lg.infrastructure.services.UnavailableDiscordAccountLinkSubscription
import net.lumalyte.lg.infrastructure.services.UnavailableDiscordGuildProfileSubscription
import org.bukkit.Bukkit

/**
 * Optional DiscordSRV subscriptions. Constructors accept Executor rather than ExecutorService:
 * they only use CompletableFuture's Executor API, so the Nexus-managed virtual executor
 * replaces the legacy Koin pool without allocating or owning a second pool.
 *
 * DiscordSRV is probed on first lookup, exactly like the legacy Koin factories.
 * Registering these definitions never subscribes listeners or accesses Bukkit.
 */
internal fun NexusContext.registerDiscordBindings() {
    registerBean("prestigeRoleAwardRepository", net.lumalyte.lg.application.persistence.PrestigeRoleAwardRepository::class) {
        @Suppress("UNCHECKED_CAST")
        val storage = getBean<net.lumalyte.lg.infrastructure.persistence.storage.Storage<*>>() as
            net.lumalyte.lg.infrastructure.persistence.storage.Storage<co.aikar.idb.Database>
        net.lumalyte.lg.infrastructure.persistence.guilds.PrestigeRoleAwardRepositorySQL(storage)
    }
    registerBean("prestigeDiscordRoleService", net.lumalyte.lg.application.services.PrestigeDiscordRoleService::class) {
        val prestige = getBean<net.lumalyte.lg.application.persistence.PrestigeRepository>()
        net.lumalyte.lg.application.services.PrestigeDiscordRoleService(
            getBean(), getBean(), prestige as net.lumalyte.lg.application.persistence.PrestigeHistory,
            prestige as? net.lumalyte.lg.application.persistence.PrestigeAdministration,
            getBean(), getBean(), getBean(), getBean(), nexusVirtualExecutor(),
        ) { _, path -> net.lumalyte.lg.infrastructure.services.PrestigeRoleIcons.load(Bukkit.getWorldContainer(), path) }
    }
    registerBean("prestigeDiscordRoleListener", net.lumalyte.lg.infrastructure.listeners.PrestigeDiscordRoleListener::class) {
        net.lumalyte.lg.infrastructure.listeners.PrestigeDiscordRoleListener(getBean())
    }
    registerBean("discordAccountLinkSubscription", DiscordAccountLinkSubscription::class) {
        if (Bukkit.getPluginManager().getPlugin("DiscordSRV") != null) {
            DiscordSrvAccountLinkSubscription(
                getBean<GuildDiscordRoleService>(),
                getBean<net.lumalyte.lg.application.services.PrestigeDiscordRoleService>(),
                nexusVirtualExecutor(),
            )
        } else {
            UnavailableDiscordAccountLinkSubscription()
        }
    }
    registerBean("discordGuildProfileSubscription", DiscordGuildProfileSubscription::class) {
        if (Bukkit.getPluginManager().getPlugin("DiscordSRV") != null) {
            DiscordSrvGuildProfileSubscription(
                plugin = getBean<LumaGuilds>(),
                profiles = getBean<GuildDiscordProfileService>(),
                guildListService = getBean<GuildListService>(),
                killService = getBean<KillService>(),
                warService = getBean<WarService>(),
                seasonalElo = getBean<SeasonalEloCoordinator>(),
                executor = nexusVirtualExecutor(),
            )
        } else {
            UnavailableDiscordGuildProfileSubscription()
        }
    }
}
