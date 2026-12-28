package net.lumalyte.lg.application.services

import net.lumalyte.lg.domain.entities.GuildQuestProgress
import net.lumalyte.lg.domain.entities.WeeklyQuestSet
import java.time.Instant
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

internal data class QuestPin(
    val guildId: UUID,
    val weekId: String,
    val questId: String,
)

/** Selections live on the server thread. Bank and war awards can publish from a worker. */
internal class QuestPins {
    private val selections = mutableMapOf<UUID, QuestPin>()
    private val counts = ConcurrentHashMap<QuestPin, Long>()

    fun selected(player: UUID) = selections[player]

    fun viewers() = selections.keys.toList()

    fun count(pin: QuestPin) = counts.getValue(pin)

    fun remove(player: UUID) {
        val old = selections.remove(player) ?: return
        if (old !in selections.values) {
            counts.remove(old)
        }
    }

    fun select(
        player: UUID,
        pin: QuestPin,
        load: () -> GuildQuestProgress,
    ) {
        counts.putIfAbsent(pin, 0L)
        try {
            val progress = load()
            require(progress.pin() == pin)
            publish(progress)
            if (selected(player) != pin) {
                remove(player)
                selections[player] = pin
            }
        } finally {
            if (pin !in selections.values) {
                counts.remove(pin)
            }
        }
    }

    fun publish(progress: GuildQuestProgress) {
        if (counts.isEmpty()) {
            return
        }
        val pin = progress.pin()
        // A delayed bank notification must not undo a newer count.
        counts.computeIfPresent(pin) { _, old -> maxOf(old, progress.currentCount) }
    }
}

private fun GuildQuestProgress.pin() = QuestPin(guildId, weekId, questId)

internal fun WeeklyQuestSet.activeFor(
    pin: QuestPin,
    now: Instant,
) = weekId == pin.weekId && now >= startsAt && now < endsAt && quests.any { it.id == pin.questId }
