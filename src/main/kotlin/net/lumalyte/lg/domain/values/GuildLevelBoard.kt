package net.lumalyte.lg.domain.values

import net.lumalyte.lg.domain.entities.Guild
import java.util.UUID

/** REQ-284/308. Only completed prestiges unlock another band, even for legacy guild records. */
internal object GuildLevelBoard {
    private const val BAND = 100

    fun cycleLevel(level: Int) = level.coerceIn(1, BAND)

    fun score(level: Int, tier: Int) = tier * BAND + cycleLevel(level)

    fun order(scores: Map<UUID, Int>, tiers: Map<UUID, Int>): Comparator<Guild> =
        compareByDescending<Guild> { score(scores[it.id] ?: 0, tiers[it.id] ?: 0) }
            .thenBy { it.name.lowercase() }.thenBy { it.id.toString() }
}
