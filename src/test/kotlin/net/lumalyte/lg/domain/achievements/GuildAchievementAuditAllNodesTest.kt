package net.lumalyte.lg.domain.achievements

import org.json.JSONObject
import org.junit.jupiter.api.DynamicTest
import org.junit.jupiter.api.TestFactory
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

internal class GuildAchievementAuditAllNodesTest {
    @TestFactory
    fun everyBundledNode(): List<DynamicTest> {
        val json = JSONObject(javaClass.classLoader.getResource("guild-achievements.json")!!.readText())
            .getJSONArray("nodes")
        val nodes = (0 until json.length()).map { index ->
            val n = json.getJSONObject(index)
            fun text(key: String) = n.optString(key).takeUnless { it.isBlank() || it == "null" }
            fun list(key: String) = n.getJSONArray(key).let { a -> (0 until a.length()).map { a.getString(it) } }
            GuildAchievement(n.getString("id"), text("parent"), n.getString("title"), list("description"),
                n.getString("requirement"), text("target"), n.getInt("goal"), n.getInt("personalXp"),
                list("messages"), n.getString("category"), n.getString("icon"), n.getString("frame"),
                n.getFloat("x"), n.getFloat("y"), n.getInt("guildXp"))
        }
        assertTrue(nodes.isNotEmpty(), "Guild achievement catalogue must not be empty")
        val engine = GuildAchievementEngine(nodes)
        val absolute = setOf("KOTH_CONSECUTIVE_CAPTURE", "GUILD_COMBINED_PLAYTIME", "GUILD_MEMBER_COUNT",
            "GUILD_AGE_DAYS", "GUILD_STALL_OWNED")
        return nodes.map { node -> DynamicTest.dynamicTest(node.id) {
            val before = AchievementRecord()
            val fixed = node.requirement in absolute
            val lower = engine.advance(before, node.requirement, node.target, node.goal - 1, fixed, "before")
            assertFalse(lower.completed.any { it.id == node.id })
            val wrongTarget = when (node.requirement) {
                "GUILD_LEVEL_UP" -> (node.target!!.toInt() - 1).toString()
                "GUILD_LEADERBOARD_RANK" -> (node.target!!.toInt() + 1).toString()
                "GUILD_COLLECTIVE_BOSS_KILL" -> "UNRELATED"
                else -> null
            }
            if (wrongTarget != null)
                assertFalse(engine.advance(before, node.requirement, wrongTarget, node.goal).completed.any { it.id == node.id })
            val hit = engine.advance(lower.record, node.requirement, node.target, if (fixed) node.goal else 1, fixed, "boundary")
            assertTrue(hit.completed.any { it.id == node.id })
            assertEquals(node.goal, hit.record.progress[node.id])
            assertTrue(node.id in hit.record.rewarded)
            assertEquals(hit.record, engine.advance(hit.record, node.requirement, node.target, node.goal, fixed, "boundary").record)
            assertFalse(engine.advance(hit.record, node.requirement, node.target, node.goal, fixed, "another").completed.any { it.id == node.id })
        } }
    }
}
