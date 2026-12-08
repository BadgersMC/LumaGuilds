package net.lumalyte.lg.infrastructure.services

import net.lumalyte.lg.application.services.QuestService
import net.lumalyte.lg.config.QuestSystemConfig
import net.lumalyte.lg.domain.entities.QuestDefinition
import net.lumalyte.lg.domain.entities.QuestRewardTier
import net.lumalyte.lg.domain.entities.WeeklyQuestSet
import net.lumalyte.lg.domain.services.QuestGenerationHistory
import net.lumalyte.lg.domain.services.QuestGenerationSettings
import net.lumalyte.lg.domain.services.QuestGenerationValidator
import net.lumalyte.lg.domain.services.QuestGenerator
import net.lumalyte.lg.domain.services.QuestTargetCatalog
import org.bukkit.plugin.Plugin
import org.bukkit.scheduler.BukkitTask
import org.slf4j.LoggerFactory
import java.time.Instant
import java.time.ZoneOffset
import java.time.temporal.TemporalAdjusters
import kotlin.random.Random

internal class WeeklyQuestCoordinator(
    private val questService: QuestService,
    private val configService: ProgressionConfigService,
    private val targetCatalog: QuestTargetCatalog,
    private val onNewQuestSet: () -> Unit = {}
) : WeeklyQuestEditor {
    private val logger = LoggerFactory.getLogger(WeeklyQuestCoordinator::class.java)
    private var task: BukkitTask? = null

    fun start(plugin: Plugin) {
        runCatching { refreshIfRequired(Instant.now()) }
            .onFailure { logger.warn("Initial weekly quest reset check failed; it will be retried", it) }
        task?.cancel()
        task = plugin.server.scheduler.runTaskTimer(plugin, Runnable {
            runCatching { refreshIfRequired(Instant.now()) }
                .onFailure { logger.warn("Weekly quest reset check failed", it) }
        }, 1_200L, 1_200L)
    }

    fun stop() {
        task?.cancel()
        task = null
    }

    fun refreshIfRequired(now: Instant) {
        questService.reconcilePendingRewards()
        if (questService.hasPendingBankContributionRecovery()) {
            logger.warn("Deferring weekly quest reset while bank contribution recovery is pending")
            return
        }
        val config = configService.getProgressionConfig().quests
        if (!config.enabled) {
            questService.deactivate()
            return
        }

        val active = questService.activeQuestSet()
        val period = periodBounds(now, config)
        if (active?.weekId == period.weekId && active.endsAt.isAfter(now)) return

        val targets = targetCatalog.discoverTargets()
        if (targets.isEmpty()) {
            logger.warn("Weekly quests are enabled but no quest targets were discovered; leaving quests inactive")
            questService.deactivate()
            return
        }

        val maxHistory = maxOf(
            config.generation.exactRepeatCooldownWeeks,
            config.generation.actionTargetCooldownWeeks
        )
        val history = QuestGenerationHistory(
            questService.recentQuestSets(maxHistory).map { it.quests }
        )
        val quests = QuestGenerator(
            QuestGenerationValidator(),
            Random(period.weekId.hashCode())
        ).generate(targets, config.questCount, settings(config), history) { rewardXp(config, it) }
            .map { finish(config, it) }

        questService.resetWeeklyQuests(
            WeeklyQuestSet(period.weekId, period.startsAt, period.endsAt, quests)
        )
        onNewQuestSet()
    }

    override fun activeQuests(): WeeklyQuestSet? = questService.activeQuestSet()

    /**
     * The replacement is seeded by the week, slot and current quest, so a preview and its
     * confirmation produce the same quest; replacing again gives a different one.
     */
    override fun planReplacement(number: Int): ReplacementPlan {
        val active = questService.activeQuestSet()
        val old = active?.quests?.getOrNull(number - 1)
        return when {
            active == null -> ReplacementPlan.NoActiveWeek
            old == null -> ReplacementPlan.NoSuchQuest(active.quests.size)
            else -> replacementFor(active, number - 1, old)
                ?.let { ReplacementPlan.Ready(it) }
                ?: ReplacementPlan.NothingFits
        }
    }

    override fun applyReplacement(plan: QuestReplacement): Boolean =
        questService.replaceActiveQuest(plan.weekId, plan.index, plan.old.id, plan.new)

    private fun replacementFor(active: WeeklyQuestSet, index: Int, old: QuestDefinition): QuestReplacement? {
        val config = configService.getProgressionConfig().quests
        val cooldown = maxOf(
            config.generation.exactRepeatCooldownWeeks,
            config.generation.actionTargetCooldownWeeks,
        )
        val history = QuestGenerationHistory(
            questService.recentQuestSets(cooldown)
                .filter { it.weekId != active.weekId }
                .map { it.quests },
        )
        val targets = targetCatalog.discoverTargets().toList()
        val seed = Random("${active.weekId}|replace|$index|${old.id}".hashCode())
        val new = targets.takeIf { it.isNotEmpty() }
            ?.let { QuestGenerator(QuestGenerationValidator(), seed) }
            ?.replacement(targets, active.quests, settings(config), history) { rewardXp(config, it) }
            ?.let { finish(config, it) }
            ?: return null
        val (progress, completed) = questService.questActivity(active.weekId, old.id)
        return QuestReplacement(active.weekId, index, old, new, progress, completed)
    }

    private fun settings(config: QuestSystemConfig): QuestGenerationSettings =
        QuestGenerationSettings(
            conditionChancePercent = config.generation.conditionChancePercent,
            secondConditionChancePercent = config.generation.secondConditionChancePercent,
            maxConditions = config.generation.maxConditions,
            exactRepeatCooldownWeeks = config.generation.exactRepeatCooldownWeeks,
            actionTargetCooldownWeeks = config.generation.actionTargetCooldownWeeks,
            axisCenters = config.generation.axisCenters,
            axisWidths = config.generation.axisWidths,
            yLevels = config.generation.yLevels,
        )

    private fun rewardXp(config: QuestSystemConfig, tier: QuestRewardTier): Int =
        when (tier) {
            QuestRewardTier.COMMON -> config.rewardXp.common
            QuestRewardTier.CHALLENGING -> config.rewardXp.challenging
            QuestRewardTier.HEADLINE -> config.rewardXp.headline
            QuestRewardTier.CONDITIONED -> config.rewardXp.conditioned
        }

    private fun finish(config: QuestSystemConfig, quest: QuestDefinition): QuestDefinition {
        val payouts = if (config.leaderboardWinnerXp > 0) mapOf(1 to config.leaderboardWinnerXp) else emptyMap()
        return quest.copy(leaderboard = true, leaderboardPayouts = payouts)
    }

    private fun periodBounds(now: Instant, config: QuestSystemConfig): PeriodBounds {
        val utcNow = now.atZone(ZoneOffset.UTC)
        val resetDay = java.time.DayOfWeek.valueOf(config.resetDay.name)
        var start = utcNow.with(TemporalAdjusters.previousOrSame(resetDay))
            .withHour(config.resetHourUtc).withMinute(0).withSecond(0).withNano(0)
        if (start.isAfter(utcNow)) start = start.minusWeeks(1)
        val end = start.plusWeeks(1)
        return PeriodBounds(start.toLocalDate().toString(), start.toInstant(), end.toInstant())
    }

    private data class PeriodBounds(
        val weekId: String,
        val startsAt: Instant,
        val endsAt: Instant
    )
}
