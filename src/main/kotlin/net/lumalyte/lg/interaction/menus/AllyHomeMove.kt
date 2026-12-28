package net.lumalyte.lg.interaction.menus

import net.badgersmc.nexus.i18n.LangService
import net.lumalyte.lg.application.services.GuildService
import net.lumalyte.lg.domain.entities.GuildHome
import net.lumalyte.lg.infrastructure.i18n.plain
import org.bukkit.Bukkit
import org.bukkit.entity.Player
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean

private const val CONFIRM_SECONDS = 60L

/** Requests a single move to the location captured when the player chose the slot. */
internal class AllyHomeMove(
    private val guilds: GuildService,
    private val navigator: MenuNavigator,
    private val factory: MenuFactory,
    private val lang: LangService,
) {
    fun request(
        player: Player,
        guildId: UUID,
        slot: Int,
        destination: GuildHome,
        feedback: (success: Boolean, created: Boolean) -> Unit,
    ) {
        val before = guilds.getAllyHome(guildId, slot)
        if (before == null) {
            feedback(guilds.setAllyHome(guildId, destination, player.uniqueId, slot), true)
        } else {
            val moved = destination.copy(allowedRankIds = before.allowedRankIds)
            confirm(player, slot) {
                if (guilds.getAllyHome(guildId, slot) == before) {
                    feedback(guilds.setAllyHome(guildId, moved, player.uniqueId, slot), false)
                } else {
                    player.sendMessage(lang.msg("guild_tracking.stale"))
                }
            }
        }
    }

    private fun confirm(
        player: Player,
        slot: Int,
        move: () -> Unit,
    ) {
        val consumed = AtomicBoolean()
        val expires =
            System.nanoTime() +
                java.util.concurrent.TimeUnit.SECONDS
                    .toNanos(CONFIRM_SECONDS)
        val title = lang.plain("guild_tracking.move", "slot" to slot)
        val action =
            Runnable {
                if (player.isOnline && consumed.compareAndSet(false, true)) {
                    if (System.nanoTime() - expires >= 0) {
                        player.sendMessage(lang.msg("guild_tracking.stale"))
                    } else {
                        move()
                    }
                }
            }
        navigator.openMenu(factory.createConfirmationMenu(navigator, player, title) { dispatch(action) })
    }

    private fun dispatch(action: Runnable) {
        if (Bukkit.isPrimaryThread()) {
            action.run()
        } else {
            val plugin =
                org.bukkit.plugin.java.JavaPlugin
                    .getProvidingPlugin(MenuFactory::class.java)
            Bukkit.getScheduler().runTask(plugin, action)
        }
    }
}
