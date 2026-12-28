package net.lumalyte.lg.application.services

import net.lumalyte.lg.application.persistence.QuestRepository
import net.lumalyte.lg.application.persistence.BankQuestContribution
import net.lumalyte.lg.domain.entities.GuildQuestProgress
import net.lumalyte.lg.domain.entities.QuestCondition
import net.lumalyte.lg.domain.entities.QuestConditionType
import net.lumalyte.lg.domain.entities.QuestItemReward
import net.lumalyte.lg.domain.entities.QuestDefinition
import net.lumalyte.lg.domain.entities.WeeklyQuestSet
import net.lumalyte.lg.domain.values.QuestAction
import java.time.Duration
import java.nio.charset.StandardCharsets
import java.time.Instant
import java.util.UUID
import kotlin.math.abs
import org.slf4j.LoggerFactory

interface QuestRewardSink {
    fun awardExperience(guildId: UUID, amount: Int, transactionId: UUID): Boolean
    fun awardItems(actorId: UUID, rewards: List<QuestItemReward>, transactionId: UUID): Boolean
    fun finalizeItems(actorId: UUID, transactionId: UUID) = Unit
}

data class QuestProgressContext(
    val dimension: String? = null,
    val biome: String? = null,
    val tool: String? = null,
    val x: Int? = null,
    val y: Int? = null,
    val z: Int? = null,
    val transport: String? = null,
    val usedElytra: Boolean = false,
    val playerPlacedBlock: Boolean = false
)

class QuestService(
    private val repository: QuestRepository,
    private val rewards: QuestRewardSink,
    val fullSetBonusExperience: Int,
    private val leaderboardWinnerExperience: Int = 0,
    private val completionNotifier: QuestCompletionNotifier = QuestCompletionNotifier.NOOP,
) {
    private val logger = LoggerFactory.getLogger(QuestService::class.java)
    internal val pins = QuestPins()

    fun activeQuestSet(): WeeklyQuestSet? = repository.getActiveQuestSet()
    fun recentQuestSets(limit: Int): List<WeeklyQuestSet> = repository.getRecentQuestSets(limit)

    /** Standings from retained completed sets, not an invented current-season counter. */
    fun recordedWins(): Map<UUID, Int> {
        val active = repository.getActiveQuestSet()?.weekId
        val counts = mutableMapOf<UUID, Int>()
        repository.getRecentQuestSets(52).filter { it.weekId != active && !it.endsAt.isAfter(Instant.now()) }
            .forEach { week -> week.quests.forEach { quest ->
                repository.getQuestLeaderboard(week.weekId, quest.id, 1).firstOrNull()?.takeIf { it.currentCount > 0 }
                    ?.let { counts[it.guildId] = (counts[it.guildId] ?: 0) + 1 }
            } }
        return counts
    }
    fun deactivate() = repository.deactivateActiveQuestSet()

    fun progressFor(guildId: UUID, questId: String): GuildQuestProgress {
        val active = requireNotNull(repository.getActiveQuestSet()) { "No active weekly quest set" }
        require(active.quests.any { it.id == questId }) { "Unknown active quest: $questId" }
        return repository.getProgress(active.weekId, questId, guildId)
            ?: GuildQuestProgress(active.weekId, questId, guildId)
    }

    fun guildProgress(guildId: UUID): List<GuildQuestProgress> {
        val active = repository.getActiveQuestSet() ?: return emptyList()
        return active.quests.map { quest ->
            repository.getProgress(active.weekId, quest.id, guildId)
                ?: GuildQuestProgress(active.weekId, quest.id, guildId)
        }
    }

    fun leaderboardFor(questId: String, limit: Int = Int.MAX_VALUE): List<GuildQuestProgress> {
        val active = repository.getActiveQuestSet() ?: return emptyList()
        if (active.quests.none { it.id == questId }) return emptyList()
        return repository.getQuestLeaderboard(active.weekId, questId, limit.coerceAtLeast(1))
    }

    fun leaderboardWinnerReward(quest: QuestDefinition): Int =
        quest.leaderboardPayouts[1] ?: leaderboardWinnerExperience

    fun rankFor(guildId: UUID, questId: String): Int? {
        val active = repository.getActiveQuestSet() ?: return null
        val quest = active.quests.firstOrNull { it.id == questId } ?: return null
        val rank = repository.getQuestLeaderboard(active.weekId, quest.id, Int.MAX_VALUE)
            .indexOfFirst { it.guildId == guildId }
        return rank.takeIf { it >= 0 }?.plus(1)
    }

    fun isWeeklyBonusAwarded(guildId: UUID): Boolean {
        val active = repository.getActiveQuestSet() ?: return false
        return repository.isWeeklyBonusAwarded(active.weekId, guildId)
    }

    fun timeRemaining(now: Instant = Instant.now()): Duration {
        val end = repository.getActiveQuestSet()?.endsAt ?: return Duration.ZERO
        return if (end.isAfter(now)) Duration.between(now, end) else Duration.ZERO
    }

    fun incrementProgress(
        guildId: UUID,
        action: QuestAction,
        targetId: String,
        amount: Long = 1,
        context: QuestProgressContext = QuestProgressContext(),
        actorId: UUID? = null,
    ) {
        if (amount <= 0 || action == QuestAction.DEPOSIT_BANK) return
        val active = repository.getActiveQuestSet() ?: return
        active.quests.asSequence()
            .filter { it.action == action && targetMatches(it.target.id, targetId) }
            .filter {
                !(context.playerPlacedBlock &&
                    it.target.provenancePolicy == net.lumalyte.lg.domain.entities.BlockProvenancePolicy.NATURAL_ONLY)
            }
            .filter { conditionsMatch(it.conditions, context) }
            .forEach { quest ->
                val current = repository.getProgress(active.weekId, quest.id, guildId)
                    ?: GuildQuestProgress(active.weekId, quest.id, guildId)
                val updated = current.withIncrementedCount(amount, quest.targetCount)
                repository.saveProgress(updated)
                pins.publish(updated)

                if (!current.claimed && updated.completedAt != null) {
                    claimCompletedQuest(active, quest, guildId, actorId)
                }
            }
    }

    /** Gross bank notifications are not evidence of new contribution. */
    fun incrementBankDeposit(guildId: UUID, actorId: UUID, transactionId: UUID) {
        val active = repository.getActiveQuestSet() ?: return
        active.quests.filter {
            it.action == QuestAction.DEPOSIT_BANK &&
                targetMatches(it.target.id, "lumaguilds:bank/coins") &&
                conditionsMatch(it.conditions, QuestProgressContext())
        }.forEach { quest ->
            val updated =
                repository.applyBankContribution(
                    BankQuestContribution(transactionId, active.weekId, quest.id, guildId, actorId, quest.targetCount),
                )
            if (updated != null) pins.publish(updated)
            if (updated != null && !updated.claimed && updated.completedAt != null) {
                claimCompletedQuest(active, quest, guildId, actorId)
            }
        }
    }

    fun claimQuest(actorId: UUID, guildId: UUID, questId: String): Boolean {
        val active = repository.getActiveQuestSet() ?: return false
        val quest = active.quests.firstOrNull { it.id == questId } ?: return false
        return claimCompletedQuest(active, quest, guildId, actorId)
    }

    /**
     * Finishes durable quest claims left between the claim marker and reward delivery.
     * Safe to call repeatedly: XP and item delivery use stable transaction identities.
     */
    fun reconcilePendingRewards(): Int {
        repository.pendingBankContributions(128).forEach { contribution ->
            try {
                repository.noteBankContributionAttempt(contribution.transactionId)
                incrementBankDeposit(contribution.guildId, contribution.actorId, contribution.transactionId)
                repository.finishBankContributionRecovery(contribution.transactionId)
            } catch (error: Exception) {
                logger.warn("Bank quest contribution {} remains pending for retry", contribution.transactionId, error)
            }
        }
        var delivered = 0

        repository.getActiveQuestSet()?.let { active ->
            repository.getUnclaimedCompletedProgress(active.weekId).forEach { progress ->
                val quest = active.quests.firstOrNull { it.id == progress.questId }
                    ?: return@forEach
                claimCompletedQuest(
                    active = active,
                    quest = quest,
                    guildId = progress.guildId,
                    actorId = progress.claimActorId,
                )
            }
        }

        repository.getPendingClaimRewards().forEach { progress ->
            val questSet = repository.getQuestSet(progress.weekId) ?: return@forEach
            val quest = questSet.quests.firstOrNull { it.id == progress.questId } ?: return@forEach
            if (deliverClaimReward(questSet, quest, progress)) {
                delivered++
            }
        }

        repository.getActiveQuestSet()?.let { active ->
            reconcileFullSetBonuses(active)
        }
        return delivered
    }

    /** A reset must not discard the remaining bounded recovery backlog. */
    fun hasPendingBankContributionRecovery(): Boolean = repository.pendingBankContributions(1).isNotEmpty()

    /** REQ-305: how many guilds worked on a quest this week, and how many finished it. */
    fun questActivity(weekId: String, questId: String): Pair<Int, Int> {
        val rows = repository.getQuestLeaderboard(weekId, questId, Int.MAX_VALUE).filter { it.currentCount > 0 }
        return rows.size to rows.count { it.completedAt != null }
    }

    /**
     * REQ-305: swap one quest of the active week in place. Refused (false) when the active week
     * or the quest in that slot is no longer the one the staff member previewed. Progress on the
     * old quest stays stored but no longer counts; rewards already claimed for it are kept.
     */
    fun replaceActiveQuest(weekId: String, index: Int, expectedQuestId: String, replacement: QuestDefinition): Boolean {
        val active = repository.getActiveQuestSet() ?: return false
        if (active.weekId != weekId || active.quests.getOrNull(index)?.id != expectedQuestId) return false
        if (active.quests.any { it.id == replacement.id }) return false
        val quests = active.quests.toMutableList().also { it[index] = replacement }
        repository.saveActiveQuestSet(active.copy(quests = quests))
        return true
    }

    fun resetWeeklyQuests(nextQuestSet: WeeklyQuestSet) {
        // Read generation first: edits during either snapshot read must invalidate the fence.
        val revision = repository.currentBankQuestRevision()
        val active = repository.getActiveQuestSet()
        if (active?.weekId == nextQuestSet.weekId) return

        active?.let { current ->
            check(repository.beginBankQuestTransition(current.weekId, revision)) {
                "Weekly quest reset blocked by changed definitions or unresolved bank contributions"
            }
            check(reconcileFullSetBonuses(current)) {
                "Unable to durably settle weekly quest completion bonuses"
            }
            current.quests.forEach { quest ->
                val payouts = effectiveLeaderboardPayouts(quest)
                val maxRank = payouts.keys.maxOrNull() ?: 0
                if (maxRank > 0) {
                    repository.getQuestLeaderboard(current.weekId, quest.id, maxRank)
                        .forEachIndexed { index, progress ->
                            payouts[index + 1]?.takeIf { it > 0 }?.let { amount ->
                                if (!repository.isLeaderboardRecipientPaid(current.weekId, quest.id, progress.guildId)) {
                                    val transactionId = rewardTransactionId(
                                        "leaderboard",
                                        current.weekId,
                                        quest.id,
                                        progress.guildId,
                                    )
                                    check(rewards.awardExperience(progress.guildId, amount, transactionId)) {
                                        "Unable to durably award weekly leaderboard XP"
                                    }
                                    check(repository.markLeaderboardRecipientPaid(
                                        current.weekId,
                                        quest.id,
                                        progress.guildId,
                                    )) {
                                        "Unable to persist weekly leaderboard payout marker"
                                    }
                                }
                            }
                        }
                }
            }
            // Preserve final quest scores so last-week winners and historical standings
            // can be displayed without reconstructing them from transient activity.
        }
        repository.saveActiveQuestSet(nextQuestSet)
    }

    private fun claimCompletedQuest(
        active: WeeklyQuestSet,
        quest: QuestDefinition,
        guildId: UUID,
        actorId: UUID?,
    ): Boolean {
        val progress = repository.getProgress(active.weekId, quest.id, guildId) ?: return false
        if (!progress.isCompletable(quest.targetCount)) return false
        if (!repository.tryMarkClaimed(active.weekId, quest.id, guildId, actorId)) return false

        val claimed = progress.withClaimed(actorId)
        deliverClaimReward(active, quest, claimed)
        awardFullSetBonusIfComplete(active, guildId)
        return true
    }

    private fun effectiveLeaderboardPayouts(quest: QuestDefinition): Map<Int, Int> =
        if (quest.leaderboardPayouts.isNotEmpty()) {
            quest.leaderboardPayouts
        } else if (leaderboardWinnerExperience > 0) {
            mapOf(1 to leaderboardWinnerExperience)
        } else {
            emptyMap()
        }

    private fun deliverClaimReward(
        questSet: WeeklyQuestSet,
        quest: net.lumalyte.lg.domain.entities.QuestDefinition,
        progress: GuildQuestProgress,
    ): Boolean {
        if (progress.rewardDelivered) return true
        val transactionId = rewardTransactionId(
            "claim",
            questSet.weekId,
            quest.id,
            progress.guildId,
        )
        if (quest.experienceReward > 0 &&
            !rewards.awardExperience(progress.guildId, quest.experienceReward, transactionId)
        ) return false

        val itemActorId = if (quest.itemRewards.isNotEmpty()) {
            val actorId = progress.claimActorId ?: return false
            if (!rewards.awardItems(actorId, quest.itemRewards, transactionId)) return false
            actorId
        } else null

        val notificationQueued = runCatching {
            completionNotifier.onCompleted(progress.guildId, quest, progress)
        }.getOrDefault(false)
        if (!notificationQueued) return false

        val delivered = repository.markClaimRewardDelivered(
            questSet.weekId,
            quest.id,
            progress.guildId,
        )
        if (delivered && itemActorId != null) {
            runCatching { rewards.finalizeItems(itemActorId, transactionId) }
        }
        return delivered
    }

    private fun reconcileFullSetBonuses(active: WeeklyQuestSet): Boolean {
        val guildIds = repository.getClaimedProgress(active.weekId)
            .asSequence()
            .map { it.guildId }
            .distinct()
            .toList()
        return guildIds.all { awardFullSetBonusIfComplete(active, it) }
    }

    private fun awardFullSetBonusIfComplete(active: WeeklyQuestSet, guildId: UUID): Boolean {
        if (fullSetBonusExperience <= 0) return true
        if (repository.isWeeklyBonusAwarded(active.weekId, guildId)) return true
        val milestones = active.quests.filter { it.targetCount > 0 }
        if (milestones.isEmpty()) return true
        val allComplete = milestones.all { quest ->
            repository.getProgress(active.weekId, quest.id, guildId)?.claimed == true
        }
        if (!allComplete) return true

        val transactionId = rewardTransactionId("full-set", active.weekId, "all", guildId)
        if (!rewards.awardExperience(guildId, fullSetBonusExperience, transactionId)) return false
        repository.tryMarkWeeklyBonusAwarded(active.weekId, guildId)
        return repository.isWeeklyBonusAwarded(active.weekId, guildId)
    }

    private fun rewardTransactionId(
        kind: String,
        weekId: String,
        questId: String,
        guildId: UUID,
    ): UUID = UUID.nameUUIDFromBytes(
        "lumaguilds:weekly-quest:$kind:$weekId:$questId:$guildId"
            .toByteArray(StandardCharsets.UTF_8)
    )

    private fun targetMatches(questTarget: String, eventTarget: String): Boolean {
        if (questTarget == eventTarget) return true
        if (questTarget == "ANY" || questTarget.endsWith("/any")) return true
        if (':' !in questTarget) {
            return questTarget.equals(eventTarget.substringAfterLast('/'), ignoreCase = true)
        }
        return false
    }

    private fun conditionsMatch(conditions: List<QuestCondition>, context: QuestProgressContext): Boolean =
        conditions.all { conditionMatches(it, context) }

    private fun conditionMatches(condition: QuestCondition, context: QuestProgressContext): Boolean = when (condition.type) {
        QuestConditionType.WITH_TOOL -> context.tool == condition.value
        QuestConditionType.WITHOUT_TOOL -> context.tool != condition.value
        QuestConditionType.IN_DIMENSION -> context.dimension == condition.value
        QuestConditionType.IN_BIOME -> context.biome == condition.value
        QuestConditionType.ABOVE_Y ->
            context.y?.let { it > (condition.value?.toIntOrNull() ?: Int.MAX_VALUE) } == true
        QuestConditionType.BELOW_Y ->
            context.y?.let { it < (condition.value?.toIntOrNull() ?: Int.MIN_VALUE) } == true
        QuestConditionType.X_WITHIN -> axisMatches(context.x, condition.value)
        QuestConditionType.Z_WITHIN -> axisMatches(context.z, condition.value)
        QuestConditionType.USING_TRANSPORT -> context.transport == condition.value
        QuestConditionType.WITHOUT_ELYTRA -> !context.usedElytra
    }

    private fun axisMatches(actual: Int?, encoded: String?): Boolean {
        actual ?: return false
        val parts = encoded.orEmpty().split(':', limit = 2)
        val center = parts.getOrNull(0)?.toIntOrNull() ?: return false
        val radius = parts.getOrNull(1)?.toIntOrNull()?.takeIf { it > 0 } ?: return false
        return abs(actual.toLong() - center.toLong()) <= radius.toLong()
    }
}
