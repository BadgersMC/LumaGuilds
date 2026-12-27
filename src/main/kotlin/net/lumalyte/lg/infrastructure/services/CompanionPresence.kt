package net.lumalyte.lg.infrastructure.services

import net.lumalyte.lg.utils.GuildPlayerPresence
import org.bukkit.Bukkit
import org.bukkit.event.EventHandler
import org.bukkit.event.EventPriority
import org.bukkit.event.Listener
import org.bukkit.event.player.PlayerJoinEvent
import org.bukkit.event.player.PlayerQuitEvent
import org.bukkit.plugin.Plugin
import java.util.UUID

/** Session notices are separate from membership changes. All player access stays on the server thread. */
internal class CompanionPresence(
    private val plugin: Plugin,
    private val services: () -> CompanionServices,
    private val publish: (UUID, String, () -> Boolean) -> Unit,
) : Listener {
    private val sessions = mutableMapOf<UUID, Set<UUID>>()

    @EventHandler(priority = EventPriority.MONITOR)
    fun joined(event: PlayerJoinEvent) {
        val player = event.player
        val id = player.uniqueId
        sessions.remove(id)
        if (!GuildPlayerPresence.visible(player)) return
        // Allow time for Staff to restore vanish and suppress short transfer/reconnect sessions.
        Bukkit.getScheduler().runTaskLater(plugin, Runnable {
            fun visible() = CompanionActivity.announce(player.isOnline, GuildPlayerPresence.hidden(player),
                Bukkit.getPlayer(id) === player)
            if (!visible()) return@Runnable
            val guilds = services().guilds(id)
            sessions[id] = guilds
            for (guild in guilds) publish(guild, player.name + " joined SMP.") {
                visible() && guild in services().guilds(id)
            }
        }, 100L)
    }

    // Inspect metadata before Staff clears it on quit. Never announce a hidden or unobserved session.
    @EventHandler(priority = EventPriority.LOWEST)
    fun left(event: PlayerQuitEvent) {
        val player = event.player
        val id = player.uniqueId
        val guilds = sessions.remove(id) ?: return
        if (GuildPlayerPresence.hidden(player)) return
        for (guild in guilds.intersect(services().guilds(id))) publish(guild, player.name + " left SMP.") {
            Bukkit.getPlayer(id) == null && guild in services().guilds(id)
        }
    }
}
