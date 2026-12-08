package net.lumalyte.lg.domain.services

import net.lumalyte.lg.domain.entities.QuestConditionType
import net.lumalyte.lg.domain.entities.QuestDefinition
import net.lumalyte.lg.domain.entities.QuestRewardTier
import net.lumalyte.lg.domain.entities.QuestTarget
import net.lumalyte.lg.domain.entities.QuestTargetRarity
import net.lumalyte.lg.domain.values.QuestAction
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.random.Random

class QuestGeneratorTest {
    private val rewardXp: (QuestRewardTier) -> Int = { it.ordinal * 500 + 500 }

    @Test
    fun `same seed generates same shared set without duplicate content`() {
        val targets = listOf(
            target("minecraft:entity/zombie", QuestAction.KILL_MOBS, 25, 500),
            target("minecraft:block/wheat", QuestAction.HARVEST_CROPS, 250, 5_000),
            target("minecraft:block/stone", QuestAction.MINE_BLOCKS, 1_000, 25_000)
        )

        val settings = QuestGenerationSettings(conditionChancePercent = 0)
        val first = QuestGenerator(QuestGenerationValidator(), Random(42))
            .generate(targets, 3, settings, rewardXp = rewardXp)
        val second = QuestGenerator(QuestGenerationValidator(), Random(42))
            .generate(targets, 3, settings, rewardXp = rewardXp)

        assertEquals(first, second)
        assertEquals(3, first.map(QuestDefinition::fingerprint).toSet().size)
        assertTrue(first.all { it.leaderboard })
    }

    @Test
    fun `recent action target history forces a different target`() {
        val zombie = target("minecraft:entity/zombie", QuestAction.KILL_MOBS, 25, 500)
        val skeleton = target("minecraft:entity/skeleton", QuestAction.KILL_MOBS, 25, 500)
        val recent = QuestDefinition(
            id = "recent",
            action = QuestAction.KILL_MOBS,
            target = zombie,
            targetCount = 100,
            tier = QuestRewardTier.COMMON
        )

        val settings = QuestGenerationSettings(
            conditionChancePercent = 0,
            actionTargetCooldownWeeks = 3,
            exactRepeatCooldownWeeks = 8
        )
        val generated = QuestGenerator(QuestGenerationValidator(), ZeroRandom, maxAttemptsPerQuest = 1)
            .generate(
                listOf(zombie, skeleton),
                1,
                settings,
                QuestGenerationHistory(listOf(listOf(recent))),
                rewardXp
            )

        assertEquals("minecraft:entity/skeleton", generated.single().target.id)
    }

    @Test
    fun `axis conditions are generated as valid corridors`() {
        val stone = target(
            "minecraft:block/stone",
            QuestAction.MINE_BLOCKS,
            1_000,
            25_000,
            conditions = setOf(QuestConditionType.X_WITHIN)
        )

        val generated = QuestGenerator(QuestGenerationValidator(), Random(4))
            .generate(
                listOf(stone),
                1,
                QuestGenerationSettings(
                    conditionChancePercent = 100,
                    secondConditionChancePercent = 0,
                    axisCenters = listOf(0),
                    axisWidths = listOf(100)
                ),
                rewardXp = rewardXp
            )
            .single()

        assertEquals("0:100", generated.conditions.single().value)
        assertEquals(QuestConditionType.X_WITHIN, generated.conditions.single().type)
    }

    @Test
    fun `generated amounts are human milestones inside target bounds`() {
        val stone = target("minecraft:block/stone", QuestAction.MINE_BLOCKS, 1_000, 25_000)

        val amounts = (1..30).map { seed ->
            QuestGenerator(QuestGenerationValidator(), Random(seed))
                .generate(
                    listOf(stone),
                    1,
                    QuestGenerationSettings(conditionChancePercent = 0),
                    rewardXp = rewardXp
                )
                .single()
                .targetCount
        }

        assertTrue(amounts.all { it in 1_000L..25_000L })
        assertTrue(amounts.all { it % 100L == 0L || it % 500L == 0L || it % 1_000L == 0L })
        assertNotEquals(1, amounts.toSet().size)
    }

    @Test
    fun `amount policy keeps precious placement bounded`() {
        val bulk = QuestAmountPolicy.range(QuestAction.PLACE_BLOCKS, QuestTargetRarity.BULK)
        val precious = QuestAmountPolicy.range(QuestAction.PLACE_BLOCKS, QuestTargetRarity.PRECIOUS)

        assertTrue(precious.maximum < bulk.minimum)
        assertEquals(1, precious.minimum)
        assertEquals(32, precious.maximum)
    }

    @Test
    fun `fallback relaxes history when the provider pool is otherwise exhausted`() {
        val zombie = target("minecraft:entity/zombie", QuestAction.KILL_MOBS, 25, 500)
        val recent = QuestDefinition(
            id = "recent",
            action = QuestAction.KILL_MOBS,
            target = zombie,
            targetCount = 25,
            tier = QuestRewardTier.COMMON
        )

        val generated = QuestGenerator(QuestGenerationValidator(), ZeroRandom, maxAttemptsPerQuest = 1)
            .generate(
                listOf(zombie),
                1,
                QuestGenerationSettings(conditionChancePercent = 0),
                QuestGenerationHistory(listOf(listOf(recent))),
                rewardXp
            )

        assertEquals("minecraft:entity/zombie", generated.single().target.id)
    }

    @Test
    fun `dimension condition can be generated for a target that explicitly supports it`() {
        val player = QuestTarget(
            id = "minecraft:player/player",
            allowedActions = setOf(QuestAction.KILL_PLAYERS),
            minimumAmount = 10,
            maximumAmount = 100,
            naturalDimensions = setOf("NORMAL", "NETHER", "THE_END"),
            supportedConditions = setOf(QuestConditionType.IN_DIMENSION)
        )

        val generated = QuestGenerator(QuestGenerationValidator(), ZeroRandom)
            .generate(
                listOf(player),
                1,
                QuestGenerationSettings(conditionChancePercent = 100, secondConditionChancePercent = 0),
                rewardXp = rewardXp
            )
            .single()

        assertEquals(QuestConditionType.IN_DIMENSION, generated.conditions.single().type)
        assertEquals("NETHER", generated.conditions.single().value)
    }
    @Test
    fun `Y conditions stay inside the target's natural band`() {
        // REQ-304: a snow block quest once asked for 650 snow blocks below Y=0.
        val snow = target(
            "minecraft:block/snow_block",
            QuestAction.MINE_BLOCKS,
            100,
            1_000,
            conditions = setOf(QuestConditionType.ABOVE_Y, QuestConditionType.BELOW_Y)
        ).copy(naturalYRange = 80..256)

        val conditions = (1..200).flatMap { seed ->
            QuestGenerator(QuestGenerationValidator(), Random(seed))
                .generate(
                    listOf(snow),
                    1,
                    QuestGenerationSettings(conditionChancePercent = 100, secondConditionChancePercent = 0),
                    rewardXp = rewardXp
                )
                .single()
                .conditions
        }

        val below = conditions.filter { it.type == QuestConditionType.BELOW_Y }.map { it.value!!.toInt() }.toSet()
        val above = conditions.filter { it.type == QuestConditionType.ABOVE_Y }.map { it.value!!.toInt() }.toSet()
        assertTrue(below.isNotEmpty() && below.all { it >= 96 }, "below levels: $below")
        assertTrue(above.isNotEmpty() && above.all { it in 80..240 }, "above levels: $above")
    }

    @Test
    fun `a Y condition outside the natural band is rejected`() {
        val deepslate = target(
            "minecraft:block/deepslate",
            QuestAction.MINE_BLOCKS,
            100,
            1_000,
            conditions = setOf(QuestConditionType.ABOVE_Y)
        ).copy(naturalYRange = -64..8)
        val quest = QuestDefinition(
            id = "q",
            action = QuestAction.MINE_BLOCKS,
            target = deepslate,
            targetCount = 500,
            tier = QuestRewardTier.CONDITIONED,
            conditions = listOf(net.lumalyte.lg.domain.entities.QuestCondition(QuestConditionType.ABOVE_Y, "64"))
        )

        assertTrue(
            QuestValidationFailure.TARGET_LOCATION_INCOMPATIBLE in QuestGenerationValidator().validate(quest).failures
        )
    }

    @Test
    fun `no Y level fits a band that is too narrow, so no Y condition is rolled`() {
        assertTrue(listOf(-32, 0, 32, 64, 96, 128).none { QuestYBand.fits(QuestConditionType.BELOW_Y, it, 0..15) })
        assertTrue(QuestYBand.fits(QuestConditionType.BELOW_Y, 0, null))
    }

    @Test
    fun `a replacement never repeats a quest already in the week, and is the same for the same seed`() {
        // REQ-305
        val targets = listOf(
            target("minecraft:block/snow_block", QuestAction.MINE_BLOCKS, 100, 1_000),
            target("minecraft:entity/zombie", QuestAction.KILL_MOBS, 25, 500),
            target("minecraft:block/wheat", QuestAction.HARVEST_CROPS, 250, 5_000),
            target("minecraft:block/stone", QuestAction.MINE_BLOCKS, 1_000, 25_000),
        )
        val settings = QuestGenerationSettings(conditionChancePercent = 0)
        val week = QuestGenerator(QuestGenerationValidator(), Random(1)).generate(targets, 3, settings, rewardXp = rewardXp)

        val first = QuestGenerator(QuestGenerationValidator(), Random(7)).replacement(targets, week, 0, settings, rewardXp = rewardXp)!!
        val again = QuestGenerator(QuestGenerationValidator(), Random(7)).replacement(targets, week, 0, settings, rewardXp = rewardXp)!!

        assertEquals(first, again)
        assertTrue(week.none { it.actionTargetFingerprint() == first.actionTargetFingerprint() })
    }

    @Test
    fun `a replacement is null when nothing else fits`() {
        val only = target("minecraft:block/stone", QuestAction.MINE_BLOCKS, 1_000, 25_000)
        val week = QuestGenerator(QuestGenerationValidator(), Random(1))
            .generate(listOf(only), 1, QuestGenerationSettings(conditionChancePercent = 0), rewardXp = rewardXp)

        assertEquals(
            null,
            QuestGenerator(QuestGenerationValidator(), Random(2))
                .replacement(listOf(only), week, 0, QuestGenerationSettings(conditionChancePercent = 0), rewardXp = rewardXp)
        )
    }

    private fun target(
        id: String,
        action: QuestAction,
        min: Long,
        max: Long,
        conditions: Set<QuestConditionType> = emptySet()
    ) = QuestTarget(
        id = id,
        allowedActions = setOf(action),
        minimumAmount = min,
        maximumAmount = max,
        supportedConditions = conditions
    )

    private object ZeroRandom : Random() {
        override fun nextBits(bitCount: Int): Int = 0
    }
}
