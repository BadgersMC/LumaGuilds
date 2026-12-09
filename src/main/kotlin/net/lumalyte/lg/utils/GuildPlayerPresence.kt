package net.lumalyte.lg.utils

import org.bukkit.entity.Player

/** Presence advertised in player-facing guild views. Internal delivery can still use the actual connection. */
internal object GuildPlayerPresence {
    private const val STAFF_PRESENCE = "enthusiastaff:hidden_presence"

    fun visible(player: Player?, viewer: Player? = null): Boolean =
        player != null && player.isOnline && !hidden(player) && (viewer == null || viewer.canSee(player))

    fun hidden(player: Player): Boolean =
        player.getMetadata(STAFF_PRESENCE).any { it.asBoolean() } ||
            player.getMetadata("vanished").any { it.asBoolean() }
}
