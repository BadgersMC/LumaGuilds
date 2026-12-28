package net.lumalyte.lg.interaction.menus

import net.badgersmc.nexus.i18n.LangService
import net.lumalyte.lg.application.services.GuildService
import net.lumalyte.lg.domain.entities.GuildHome
import net.lumalyte.lg.infrastructure.i18n.plain
import org.bukkit.Bukkit
import org.bukkit.entity.Player
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean

/** Only a truly empty slot may be written without a prompt. Never resolve the destination again. */
internal fun requestAllyHome(
    player: Player, guildId: UUID, slot: Int, destination: GuildHome,
    guilds: GuildService, navigator: MenuNavigator, factory: MenuFactory, lang: LangService,
    feedback: (success: Boolean, created: Boolean) -> Unit,
) {
    val before = guilds.getAllyHome(guildId, slot)
    if (before == null) {
        feedback(guilds.setAllyHome(guildId, destination, player.uniqueId, slot), true)
        return
    }
    val consumed = AtomicBoolean()
    val expires = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(60)
    val title = lang.plain("guild_tracking.move", "slot" to slot)
    val confirm = Runnable {
        if (!player.isOnline || !consumed.compareAndSet(false, true)) return@Runnable
        if (System.nanoTime() - expires >= 0 || guilds.getAllyHome(guildId, slot) != before) {
            player.sendMessage(lang.msg("guild_tracking.stale"))
            return@Runnable
        }
        // The service rechecks MANAGE_HOME, perk and slot eligibility at write time.
        val moved = destination.copy(allowedRankIds = before.allowedRankIds)
        feedback(guilds.setAllyHome(guildId, moved, player.uniqueId, slot), false)
    }
    navigator.openMenu(factory.createConfirmationMenu(navigator, player, title) {
        if (Bukkit.isPrimaryThread()) confirm.run()
        else Bukkit.getScheduler().runTask(org.bukkit.plugin.java.JavaPlugin.getProvidingPlugin(MenuFactory::class.java), confirm)
    })
}
