package net.lumalyte.lg.interaction.commands

import net.badgersmc.nexus.i18n.LangService
import net.lumalyte.lg.domain.entities.QuestDefinition
import net.lumalyte.lg.infrastructure.services.QuestReplacement
import net.lumalyte.lg.infrastructure.services.ReplacementPlan
import net.lumalyte.lg.infrastructure.services.WeeklyQuestEditor
import net.lumalyte.lg.utils.QuestDisplayFormatter
import org.bukkit.command.CommandSender
import java.util.logging.Level
import java.util.logging.Logger

/** Where staff quest changes are recorded. */
internal interface QuestStaffLog {
    /** Records a completed change. */
    fun audit(message: String)

    /** Records a change that could not be made. */
    fun failure(message: String, error: Throwable)
}

private object LumaGuildsQuestStaffLog : QuestStaffLog {
    private val logger = Logger.getLogger("LumaGuilds")

    override fun audit(message: String) = logger.info(message)

    override fun failure(message: String, error: Throwable) = logger.log(Level.WARNING, message, error)
}

/**
 * REQ-305: `/lumaguilds quests list` and `/lumaguilds quests replace <n> [confirm]`. Replacing shows
 * the exact new quest first and only changes the week when repeated with `confirm`.
 */
internal class QuestStaffCommand(
    private val quests: WeeklyQuestEditor,
    private val lang: LangService,
    private val describe: (QuestDefinition) -> String = QuestDisplayFormatter::description,
    private val log: QuestStaffLog = LumaGuildsQuestStaffLog,
) {
    fun execute(sender: CommandSender, args: Array<out String>) {
        if (!sender.hasPermission(PERMISSION)) {
            sender.sendMessage(lang.msg("admin.common.no_permission"))
            return
        }
        when (args.getOrNull(1)?.lowercase()) {
            "list" -> list(sender)
            "replace" -> replace(sender, args.getOrNull(2)?.toIntOrNull(), isConfirm(args.getOrNull(3)))
            else -> sender.sendMessage(lang.msg(USAGE))
        }
    }

    private fun isConfirm(value: String?): Boolean = value.equals("confirm", ignoreCase = true)

    private fun list(sender: CommandSender) {
        val week = quests.activeQuests()
        if (week == null) {
            sender.sendMessage(lang.msg(NO_ACTIVE_WEEK))
            return
        }
        sender.sendMessage(lang.msg("admin.quests.list_header", "week" to week.weekId, "count" to week.quests.size))
        week.quests.forEachIndexed { index, quest ->
            sender.sendMessage(lang.msg("admin.quests.list_line", "number" to index + 1, "quest" to describe(quest)))
        }
    }

    private fun replace(sender: CommandSender, number: Int?, confirm: Boolean) {
        val plan = number?.let { planOrNull(sender, it) }
        when {
            number == null -> sender.sendMessage(lang.msg(USAGE))
            plan == null -> Unit
            plan is ReplacementPlan.Ready && confirm -> apply(sender, number, plan.replacement)
            plan is ReplacementPlan.Ready -> preview(sender, number, plan.replacement)
            else -> explain(sender, number, plan)
        }
    }

    private fun planOrNull(sender: CommandSender, number: Int): ReplacementPlan? =
        runCatching { quests.planReplacement(number) }
            .onFailure {
                log.failure("Could not plan a replacement for weekly quest $number", it)
                sender.sendMessage(lang.msg(FAILED))
            }
            .getOrNull()

    private fun explain(sender: CommandSender, number: Int, plan: ReplacementPlan) {
        val message = when (plan) {
            is ReplacementPlan.NoSuchQuest ->
                lang.msg("admin.quests.no_such_quest", "number" to number, "count" to plan.count)
            ReplacementPlan.NothingFits -> lang.msg("admin.quests.nothing_fits")
            else -> lang.msg(NO_ACTIVE_WEEK)
        }
        sender.sendMessage(message)
    }

    private fun preview(sender: CommandSender, number: Int, replacement: QuestReplacement) {
        sender.sendMessage(
            lang.msg(
                "admin.quests.preview",
                "number" to number,
                "old" to describe(replacement.old),
                "new" to describe(replacement.new),
                "xp" to replacement.new.experienceReward,
            ),
        )
        sender.sendMessage(
            lang.msg(
                "admin.quests.preview_progress",
                "progress" to replacement.guildsWithProgress,
                "completed" to replacement.guildsCompleted,
            ),
        )
        sender.sendMessage(lang.msg("admin.quests.preview_confirm", "number" to number))
    }

    private fun apply(sender: CommandSender, number: Int, replacement: QuestReplacement) {
        val applied = runCatching { quests.applyReplacement(replacement) }
            .onFailure { log.failure("Could not replace weekly quest $number", it) }
        when {
            applied.isFailure -> sender.sendMessage(lang.msg(FAILED))
            applied.getOrDefault(false) -> {
                val new = describe(replacement.new)
                log.audit(
                    "[Quests] ${sender.name} replaced week ${replacement.weekId} quest $number " +
                        "(${replacement.old.id}: ${describe(replacement.old)}) with ${replacement.new.id}: $new",
                )
                sender.sendMessage(lang.msg("admin.quests.replaced", "number" to number, "new" to new))
            }
            else -> sender.sendMessage(lang.msg("admin.quests.changed"))
        }
    }

    companion object {
        const val PERMISSION = "lumaguilds.admin.quests"
        val SUBCOMMANDS = listOf("list", "replace")
        private const val USAGE = "admin.quests.usage"
        private const val NO_ACTIVE_WEEK = "admin.quests.no_active_week"
        private const val FAILED = "admin.quests.failed"
    }
}
