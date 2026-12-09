package net.lumalyte.lg.infrastructure.services

import net.lumalyte.lg.domain.entities.QuestDefinition
import net.lumalyte.lg.domain.entities.WeeklyQuestSet

/** REQ-305: what replacing one quest of the active week would put in its place. */
internal class QuestReplacement(
    /** The active week the preview was made for. */
    val weekId: String,
    /** Zero-based slot of the quest being replaced. */
    val index: Int,
    /** The quest currently in that slot. */
    val old: QuestDefinition,
    /** The quest that would take its place. */
    val new: QuestDefinition,
    /** Guilds with any progress on the old quest. */
    val guildsWithProgress: Int,
    /** Guilds that finished the old quest. */
    val guildsCompleted: Int,
)

/** REQ-305: the outcome of planning a replacement. */
internal sealed interface ReplacementPlan {
    /** No weekly quest set is active. */
    object NoActiveWeek : ReplacementPlan

    /** The requested slot does not exist; the week has [count] quests. */
    class NoSuchQuest(val count: Int) : ReplacementPlan

    /** No other quest fits the week without repeating one. */
    object NothingFits : ReplacementPlan

    /** A replacement is ready to preview or apply. */
    class Ready(val replacement: QuestReplacement) : ReplacementPlan
}

/** REQ-305: staff access to the active week's quests. */
internal interface WeeklyQuestEditor {
    /** The active week, or null when quests are off or not yet generated. */
    fun activeQuests(): WeeklyQuestSet?

    /** The replacement for quest [number] (1-based), without changing anything. */
    fun planReplacement(number: Int): ReplacementPlan

    /** Puts the planned quest in place; false when the week changed since the plan. */
    fun applyReplacement(plan: QuestReplacement): Boolean
}
