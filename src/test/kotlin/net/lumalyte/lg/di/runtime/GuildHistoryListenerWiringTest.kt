package net.lumalyte.lg.di.runtime

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals

/** Keep REQ-199, REQ-203 and REQ-234 independent of the optional claims module. */
class GuildHistoryListenerWiringTest {
    @Test
    fun `guild history and alliance observers are registered once on the common listener path`() {
        val source = File("src/main/kotlin/net/lumalyte/lg/di/runtime/GuildListenerRegistration.kt").readText()
        val common = source.substringAfter("private fun registerNonClaimEvents()")
            .substringBefore("private fun registerDiscord()")
        for (observer in listOf("guildKillLogListener", "diplomacyWarListener", "guildAllianceMomentListener")) {
            assertEquals(1, common.lineSequence().count { it.trim() == "listen(graph.$observer)" }, observer)
        }
    }
}
