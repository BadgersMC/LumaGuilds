package net.lumalyte.lg.infrastructure.listeners

import net.lumalyte.lg.infrastructure.vault.VaultInventoryManager
import net.lumalyte.lg.infrastructure.services.TeleportationService
import net.lumalyte.lg.infrastructure.services.VaultHologramService
import net.lumalyte.lg.application.services.GuildLoginNotificationService
import net.lumalyte.lg.application.services.QuestCompletionNotifier
import net.lumalyte.lg.application.services.WarNotificationService
import net.lumalyte.lg.interaction.listeners.GuildChatListener
import org.bukkit.event.EventHandler
import org.bukkit.event.EventPriority
import org.bukkit.event.Listener
import org.bukkit.event.player.PlayerJoinEvent
import org.bukkit.event.player.PlayerQuitEvent
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

/**
 * Listens to player session events (join, quit) and performs cleanup.
 */
class PlayerSessionListener : Listener, KoinComponent {

    private val teleportationService: TeleportationService by inject()
    private val hologramService: VaultHologramService by inject()
    private val vaultInventoryManager: VaultInventoryManager by inject()
    private val guildChatListener: GuildChatListener by inject()
    private val warNotificationService: WarNotificationService by inject()
    private val questCompletionNotifier: QuestCompletionNotifier by inject()
    private val guildLoginNotificationService: GuildLoginNotificationService by inject()
    private val questAvailabilityNotifier: net.lumalyte.lg.infrastructure.services.QuestAvailabilityNotifierBukkit by inject()

    @EventHandler
    fun onPlayerJoin(event: PlayerJoinEvent) {
        val playerId = event.player.uniqueId
        warNotificationService.deliverUnread(playerId)
        questCompletionNotifier.deliverUnread(playerId)
        questAvailabilityNotifier.onJoin(event.player)
    }

    @EventHandler(priority = EventPriority.MONITOR)
    fun onPublicPlayerJoin(event: PlayerJoinEvent) {
        guildLoginNotificationService.onPlayerJoin(event.player.uniqueId)
    }

    @EventHandler
    fun onPlayerQuit(event: PlayerQuitEvent) {
        val player = event.player

        // Cleanup any active teleports
        teleportationService.onPlayerQuit(player.uniqueId)

        // Cleanup hologram visibility tracking
        hologramService.onPlayerQuit(player)

        // Cleanup vault viewer sessions to prevent memory leaks
        vaultInventoryManager.cleanupDisconnectedPlayer(player.uniqueId)

        // Remove guild chat mode so the in-memory set doesn't leak on reconnect
        guildChatListener.removePlayer(player.uniqueId)
    }
}
