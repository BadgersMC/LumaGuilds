package net.lumalyte.lg.interaction.commands

import io.mockk.every
import io.mockk.mockk
import net.badgersmc.nexus.i18n.LangService
import net.kyori.adventure.text.Component
import net.lumalyte.lg.domain.entities.QuestDefinition
import net.lumalyte.lg.domain.entities.QuestRewardTier
import net.lumalyte.lg.domain.entities.QuestTarget
import net.lumalyte.lg.domain.entities.WeeklyQuestSet
import net.lumalyte.lg.domain.values.QuestAction
import net.lumalyte.lg.infrastructure.services.WeeklyQuestCoordinator.QuestReplacement
import net.lumalyte.lg.infrastructure.services.WeeklyQuestCoordinator.ReplacementPlan
import org.bukkit.command.CommandSender
import org.junit.jupiter.api.Test
import java.time.Instant
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** REQ-305: staff preview, then confirm, replacing one weekly quest. */
class QuestStaffCommandTest {
    private val keys = mutableListOf<String>()
    private val lang = mockk<LangService>().also {
        every { it.msg(any()) } answers { keys += firstArg<String>(); Component.text("x") }
        every { it.msg(any(), *anyVararg()) } answers { keys += firstArg<String>(); Component.text("x") }
    }
    private fun quest(id: String, target: String) = QuestDefinition(
        id = id,
        action = QuestAction.MINE_BLOCKS,
        target = QuestTarget("minecraft:block/$target", setOf(QuestAction.MINE_BLOCKS), 1, 1_000),
        targetCount = 650,
        tier = QuestRewardTier.CONDITIONED,
    )
    private val snow = quest("old", "snow_block")
    private val stone = quest("new", "stone")
    private val week = WeeklyQuestSet("2026-12-07", Instant.EPOCH, Instant.EPOCH.plusSeconds(604_800), listOf(snow))
    private val applied = mutableListOf<QuestReplacement>()
    private var applyResult = true
    private val audits = mutableListOf<String>()
    private val command = QuestStaffCommand(
        active = { week },
        plan = { number ->
            if (number == 1) ReplacementPlan.Ready(QuestReplacement(week.weekId, 0, snow, stone, 3, 0))
            else ReplacementPlan.NoSuchQuest(1)
        },
        apply = { applied += it; applyResult },
        lang = lang,
        describe = { it.target.value },
        audit = { audits += it },
        failure = { _, _ -> },
    )
    private val staff = mockk<CommandSender>(relaxed = true).also {
        every { it.hasPermission(QuestStaffCommand.PERMISSION) } returns true
        every { it.name } returns "Fain"
    }
    private fun run(vararg args: String) = command.execute(staff, arrayOf("quests", *args))

    @Test
    fun `needs the permission`() {
        every { staff.hasPermission(QuestStaffCommand.PERMISSION) } returns false
        run("replace", "1", "confirm")
        assertEquals(listOf("admin.common.no_permission"), keys)
        assertTrue(applied.isEmpty())
    }

    @Test
    fun `list numbers the active quests`() {
        run("list")
        assertEquals(listOf("admin.quests.list_header", "admin.quests.list_line"), keys)
    }

    @Test
    fun `replace previews without changing anything`() {
        run("replace", "1")
        assertEquals(listOf("admin.quests.preview", "admin.quests.preview_progress", "admin.quests.preview_confirm"), keys)
        assertTrue(applied.isEmpty())
    }

    @Test
    fun `confirm replaces and is logged`() {
        run("replace", "1", "confirm")
        assertEquals(listOf(stone), applied.map { it.new })
        assertEquals("admin.quests.replaced", keys.last())
        assertTrue(audits.single().contains("Fain"))
    }

    @Test
    fun `a week that changed since the preview is not overwritten`() {
        applyResult = false
        run("replace", "1", "confirm")
        assertEquals("admin.quests.changed", keys.last())
        assertTrue(audits.isEmpty())
    }

    @Test
    fun `bad numbers and missing arguments explain themselves`() {
        run("replace", "9")
        assertEquals("admin.quests.no_such_quest", keys.last())
        run("replace")
        assertEquals("admin.quests.usage", keys.last())
        run()
        assertEquals("admin.quests.usage", keys.last())
    }
}
