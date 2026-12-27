package net.lumalyte.lg.interaction.menus.bedrock

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class BedrockVisitorAndShortcutContractTest {
    private val root = File("src/main/kotlin/net/lumalyte/lg/interaction/menus/bedrock")

    @Test fun bothVisitorDirectionsFormatRanks() {
        val rows = File(root, "BedrockAllyHomeAccessMenu.kt").readLines()
            .filter { "bedrock.ally_home_access.visitor." in it && "rank.name" in it }
        assertEquals(2, rows.size)
        assertTrue(rows.all { "RankNameContent.miniMessage(rank.name)" in it })
    }

    @Test fun standaloneResponsesNeverPopNavigation() {
        val shortcut = File(root, "BedrockGuildProgressionInfoMenu.kt").readText()
            .substringAfter("if (sourceDetails) {").substringBefore("if (isScopedInspector())")
        assertFalse("goBack()" in shortcut)
        assertTrue(".validResultHandler { finish() }" in shortcut)
        assertTrue(".closedOrInvalidResultHandler { _, _ -> finish() }" in shortcut)
        assertTrue("runTask(" in shortcut)
        assertTrue("menuNavigator.isNavigationCurrent(token)" in shortcut)
    }
}
