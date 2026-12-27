package net.lumalyte.lg.infrastructure.listeners

import net.lumalyte.lg.application.services.GuildNotices
import net.lumalyte.lg.api.events.GuildLevelUpEvent
import net.lumalyte.lg.api.events.GuildMemberJoinEvent
import net.lumalyte.lg.api.events.GuildMemberRemovedEvent
import net.lumalyte.lg.api.events.GuildPrestigeEvent
import net.lumalyte.lg.api.events.GuildRenamedEvent
import net.lumalyte.lg.domain.values.PrestigeNumeral
import org.bukkit.event.EventHandler
import org.bukkit.event.EventPriority
import org.bukkit.event.Listener
import java.util.UUID

/** Routes committed activity without forwarding moderation reasons, coordinates or internal IDs. */
internal class GuildWebhookActivityListener(
    private val publish: (UUID, String) -> Unit,
    private val cachedPlayerName: (UUID) -> String?,
) : Listener {
    @EventHandler(priority = EventPriority.MONITOR)
    fun joined(event: GuildMemberJoinEvent) {
        send(event.guildId, (cachedPlayerName(event.playerId) ?: "A player") + " joined the guild.")
    }

    @EventHandler(priority = EventPriority.MONITOR)
    fun removed(event: GuildMemberRemovedEvent) {
        val name = cachedPlayerName(event.playerId) ?: "A player"
        send(event.guildId, if (event.wasKicked) "$name was removed from the guild." else "$name left the guild.")
    }

    @EventHandler(priority = EventPriority.MONITOR)
    fun rankChanged(event: GuildMemberRankActivityEvent) {
        // A Bedrock callback can arrive asynchronously; do not query Bukkit player state from it.
        val name = if (event.isAsynchronous) "A player" else cachedPlayerName(event.playerId) ?: "A player"
        val direction = when (event.direction) {
            GuildMemberRankActivityEvent.Direction.PROMOTED -> "promoted"
            GuildMemberRankActivityEvent.Direction.DEMOTED -> "demoted"
        }
        send(event.guildId, "$name was $direction in the guild.")
    }

    @EventHandler(priority = EventPriority.MONITOR)
    fun level(event: GuildLevelUpEvent) {
        send(event.guildId, "The guild reached level " + event.newLevel + ".", "progress")
    }

    @EventHandler(priority = EventPriority.MONITOR)
    fun prestige(event: GuildPrestigeEvent) {
        send(event.guildId, "The guild reached Prestige " + PrestigeNumeral.of(event.tier) + ".", "progress")
    }

    @EventHandler(priority = EventPriority.MONITOR)
    fun renamed(event: GuildRenamedEvent) {
        send(event.guildId, "The guild was renamed to " + event.newName + ".")
    }

    private fun send(guild: UUID, text: String, topic: String = "members") {
        GuildNotices.send(guild, topic, text)
        publish(guild, text)
    }
}
