package net.lumalyte.lg.infrastructure.services

import kotlin.test.*

class GuildInboxLifecycleTest {
    private val owner = GuildInboxLifecycle()
    private var stops = 0
    private val bot = AutoCloseable { stops++ }

    @Test fun failedStartReleasesPartialBot() {
        assertFailsWith<IllegalStateException> { owner.install(bot) { error("scheduler closed") } }
        assertEquals(1, stops)
        assertTrue(owner.install(bot) {})
    }
    @Test fun repeatedInstallationCannotOverwriteActiveBot() {
        assertTrue(owner.install(bot) {})
        assertFalse(owner.install(AutoCloseable { stops++ }) { fail("second start") })
        assertEquals(1, stops)
        owner.close {}
        assertEquals(2, stops)
    }
    @Test fun shutdownWinsAgainstLateStartup() {
        owner.close {}
        assertFalse(owner.install(bot) { fail("already closed") })
        assertEquals(1, stops)
    }
    @Test fun failureDuringCloseStillDisconnectsExactlyOnce() {
        var calls = 0
        owner.install(AutoCloseable { error("unregister failed") }) {}
        runCatching { owner.close { calls++ } }
        assertEquals(1, calls)
        owner.close { calls++ }
        assertEquals(1, calls)
    }
    @Test fun duplicateReferenceDoesNotStopActiveBot() {
        assertTrue(owner.install(bot) {})
        assertFalse(owner.install(bot) { fail("duplicate") })
        assertEquals(0, stops)
        owner.close {}
        assertEquals(1, stops)
    }
    @Test fun shutdownFromStartCallbackRejectsInstallation() {
        assertFalse(owner.install(bot) { owner.close {} })
        assertEquals(1, stops)
    }
}
