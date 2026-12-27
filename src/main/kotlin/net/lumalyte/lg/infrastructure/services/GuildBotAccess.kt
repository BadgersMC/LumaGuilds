package net.lumalyte.lg.infrastructure.services

import java.io.File
import java.util.UUID

/** Startup policy for the dedicated bot only. Never treat a display name as an identity. */
internal class GuildBotAccess private constructor(
    private val guilds: Set<UUID>,
    private val owners: Set<UUID>,
    private val all: Boolean = false,
) {
    fun allows(guild: UUID, owner: UUID) = all || guild in guilds || owner in owners

    companion object {
        private val denied = GuildBotAccess(emptySet(), emptySet())

        fun load(folder: File) = runCatching { parse(folder.resolve("guild-bot-access.txt").readText()) }
            .getOrDefault(denied)

        fun parse(text: String): GuildBotAccess {
            if (text.trim() == "all") return GuildBotAccess(emptySet(), emptySet(), true)
            val guilds = mutableSetOf<UUID>()
            val owners = mutableSetOf<UUID>()
            for (line in text.lineSequence().map(String::trim).filter(String::isNotEmpty)) {
                val raw = line.substringAfter('=', "")
                val id = runCatching { UUID.fromString(raw) }.getOrNull() ?: return denied
                if (!id.toString().equals(raw, ignoreCase = true)) return denied
                when (line.substringBefore('=')) {
                    "guild" -> guilds.add(id)
                    "owner" -> owners.add(id)
                    else -> return denied
                }
            }
            return GuildBotAccess(guilds, owners)
        }
    }
}
