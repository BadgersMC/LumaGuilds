package net.lumalyte.lg.domain.achievements

/** Personal milestone records. Guild activity determines recipients in the platform adapter. */
data class GuildAchievement(
    val id: String,
    val parent: String?,
    val title: String,
    val description: List<String>,
    /** Stable activity key matched by the engine; adapters determine eligible recipients. */
    val requirement: String,
    val target: String?,
    val goal: Int,
    val personalXp: Int,
    val messages: List<String>,
    val category: String,
    val icon: String,
    val frame: String,
    val x: Float,
    val y: Float,
    /** Guild progression XP paid once to the guild on first completion (REQ-227). */
    val guildXp: Int = 0,
) {
    init {
        require(id.matches(Regex("[a-z0-9_]+")) && goal > 0 && personalXp in 0..10000 && guildXp in 0..1_000_000)
        require(title.isNotBlank() && category.isNotBlank())
    }
}

data class AchievementRecord(
    val progress: Map<String, Int> = emptyMap(),
    val rewarded: Set<String> = emptySet(),
    val receipts: Set<String> = emptySet(),
    val tracked: String? = null,
    /** Eligible intents not yet admitted to shared SQL; absent in pre-outbox player data. */
    val pendingGuildXp: Set<GuildXpIntent> = emptySet(),
)

data class AchievementChange(val record: AchievementRecord, val completed: List<GuildAchievement>)

/** Pure bounded transition. Replayed event receipts never increment counters or issue another reward. */
class GuildAchievementEngine(val definitions: List<GuildAchievement>) {
    init {
        require(definitions.map { it.id }.distinct().size == definitions.size)
        require(definitions.all { it.parent == null || definitions.any { p -> p.id == it.parent } })
        require(definitions.none { it.parent == it.id })
    }

    fun pending(before: AchievementRecord): AchievementChange {
        val completed = definitions.filter { (before.progress[it.id] ?: 0) >= it.goal && it.id !in before.rewarded }
        return AchievementChange(before.copy(rewarded = before.rewarded + completed.map { it.id }), completed)
    }

    fun advance(
        before: AchievementRecord,
        requirement: String,
        target: String? = null,
        amount: Int = 1,
        absolute: Boolean = false,
        receipt: String? = null,
    ): AchievementChange {
        require(amount >= 0)
        if (amount == 0 || receipt != null && receipt in before.receipts) return AchievementChange(before, emptyList())
        val progress = before.progress.toMutableMap()
        val completed = mutableListOf<GuildAchievement>()
        for (node in definitions.filter { it.requirement == requirement && matches(it, target) }) {
            val old = progress[node.id] ?: 0
            val next = nextCount(old, amount, absolute, node.goal)
            progress[node.id] = next
            if (newCompletion(node, next, before)) completed += node
        }
        return changedRecord(before, progress, completed, receipt)
    }

    private fun nextCount(old: Int, amount: Int, absolute: Boolean, goal: Int): Int {
        val next = if (absolute) maxOf(old.toLong(), amount.toLong()) else old.toLong() + amount
        return next.coerceAtMost(goal.toLong()).toInt()
    }

    private fun newCompletion(node: GuildAchievement, next: Int, before: AchievementRecord): Boolean =
        next == node.goal && node.id !in before.rewarded

    private fun changedRecord(
        before: AchievementRecord,
        progress: Map<String, Int>,
        completed: List<GuildAchievement>,
        receipt: String?,
    ): AchievementChange {
        val changed = progress != before.progress
        // Only receipt-bearing commerce/KOTH events use this ledger. Stop storing once their counters are capped.
        val receipts = if (receipt != null && changed) before.receipts + receipt else before.receipts
        return AchievementChange(
            before.copy(progress = progress, rewarded = before.rewarded + completed.map { it.id }, receipts = receipts),
            completed,
        )
    }

    private fun matches(node: GuildAchievement, target: String?): Boolean = when (node.requirement) {
        "GUILD_LEVEL_UP" -> levelMatches(node, target)
        "GUILD_LEADERBOARD_RANK" -> rankMatches(node, target)
        else -> node.target == null || node.target == target
    }

    private fun levelMatches(node: GuildAchievement, target: String?): Boolean =
        (target?.toIntOrNull() ?: -1) >= (node.target?.toIntOrNull() ?: Int.MAX_VALUE)

    private fun rankMatches(node: GuildAchievement, target: String?): Boolean =
        (target?.toIntOrNull() ?: Int.MAX_VALUE) in 1..(node.target?.toIntOrNull() ?: 0)
}
