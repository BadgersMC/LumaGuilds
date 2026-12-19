package net.lumalyte.lg.infrastructure.listeners

import org.bukkit.event.Event
import org.bukkit.event.HandlerList
import java.util.UUID

/** Internal notification after a committed, ordinary non-owner rank movement. */
internal class GuildMemberRankActivityEvent(
    val guildId: UUID,
    val playerId: UUID,
    val direction: Direction,
    asynchronous: Boolean,
) : Event(asynchronous) {
    enum class Direction { PROMOTED, DEMOTED }

    override fun getHandlers(): HandlerList = Companion.eventHandlers

    companion object {
        private val eventHandlers = HandlerList()
        @JvmStatic
        fun getHandlerList(): HandlerList = eventHandlers
    }
}
