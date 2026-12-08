package net.lumalyte.lg.interaction.commands

import net.badgersmc.nexus.i18n.LangService
import net.lumalyte.lg.domain.entities.QuestDefinition
import net.lumalyte.lg.domain.entities.WeeklyQuestSet
import net.lumalyte.lg.infrastructure.services.WeeklyQuestCoordinator.QuestReplacement
import net.lumalyte.lg.infrastructure.services.WeeklyQuestCoordinator.ReplacementPlan
import net.lumalyte.lg.utils.QuestDisplayFormatter
import org.bukkit.command.CommandSender
import java.util.logging.Level
import java.util.logging.Logger

/**
 * REQ-305: `/lumaguilds quests list` and `/lumaguilds quests replace <n> [confirm]`. Replacing shows
 * the exact new quest first and only changes the week when repeated with `confirm`.
 */
internal class QuestStaffCommand(
    private val active: () -> WeeklyQuestSet?,
    private val plan: (Int) -> ReplacementPlan,
    private val apply: (QuestReplacement) -> Boolean,
    private val lang: LangService,
    private val describe: (QuestDefinition) -> String = QuestDisplayFormatter::description,
    private val audit: (String) -> Unit = { Logger.getLogger("LumaGuilds").info(it) },
    private val failure: (String, Throwable) -> Unit = { message, error ->
        Logger.getLogger("LumaGuilds").log(Level.WARNING, message, error)
    },
) {
    fun execute(sender: CommandSender, args: Array<out String>) {
        if (!sender.hasPermission(PERMISSION)) {
            sender.sendMessage(lang.msg("admin.common.no_permission"))
            return
        }
        when (args.getOrNull(1)?.lowercase()) {
            "list" -> list(sender)
            "replace" -> replace(sender, args.getOrNull(2), args.getOrNull(3)?.equals("confirm", ignoreCase = true) == true)
            else -> sender.sendMessage(lang.msg("admin.quests.usage"))
        }
    }

    private fun list(sender: CommandSender) {
        val week = active() ?: return sender.sendMessage(lang.msg("admin.quests.no_active_week"))
        sender.sendMessage(lang.msg("admin.quests.list_header", "week" to week.weekId, "count" to week.quests.size))
        week.quests.forEachIndexed { index, quest ->
            sender.sendMessage(lang.msg("admin.quests.list_line", "number" to index + 1, "quest" to describe(quest)))
        }
    }

    private fun replace(sender: CommandSender, rawNumber: String?, confirm: Boolean) {
        val number = rawNumber?.toIntOrNull() ?: return sender.sendMessage(lang.msg("admin.quests.usage"))
        val result = runCatching { plan(number) }.getOrElse {
            failure("Could not plan a replacement for weekly quest $number", it)
            return sender.sendMessage(lang.msg("admin.quests.failed"))
        }
        val replacement = when (result) {
            ReplacementPlan.NoActiveWeek -> return sender.sendMessage(lang.msg("admin.quests.no_active_week"))
            is ReplacementPlan.NoSuchQuest ->
                return sender.sendMessage(lang.msg("admin.quests.no_such_quest", "number" to number, "count" to result.count))
            ReplacementPlan.NothingFits -> return sender.sendMessage(lang.msg("admin.quests.nothing_fits"))
            is ReplacementPlan.Ready -> result.replacement
        }
        val old = describe(replacement.old)
        val new = describe(replacement.new)
        if (!confirm) {
            sender.sendMessage(lang.msg("admin.quests.preview", "number" to number, "old" to old, "new" to new,
                "xp" to replacement.new.experienceReward))
            sender.sendMessage(lang.msg("admin.quests.preview_progress",
                "progress" to replacement.guildsWithProgress, "completed" to replacement.guildsCompleted))
            sender.sendMessage(lang.msg("admin.quests.preview_confirm", "number" to number))
            return
        }
        val applied = runCatching { apply(replacement) }.getOrElse {
            failure("Could not replace weekly quest $number", it)
            return sender.sendMessage(lang.msg("admin.quests.failed"))
        }
        if (!applied) return sender.sendMessage(lang.msg("admin.quests.changed"))
        audit("[Quests] ${sender.name} replaced week ${replacement.weekId} quest $number " +
            "(${replacement.old.id}: $old) with ${replacement.new.id}: $new")
        sender.sendMessage(lang.msg("admin.quests.replaced", "number" to number, "new" to new))
    }

    companion object {
        const val PERMISSION = "lumaguilds.admin.quests"
        val SUBCOMMANDS = listOf("list", "replace")
    }
}
