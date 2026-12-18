package net.lumalyte.lg.di.runtime

import java.sql.SQLTransientException
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

internal class OptionalSecondVaultRestoreTest {
    @Test fun `a recoverable restore failure does not tear down unrelated features and still owns cleanup`() {
        val order = mutableListOf<String>()
        val shutdown = RuntimeShutdown { _, failure -> throw failure }
        shutdown.register(ShutdownStage.STORAGE, "store") { order += "close-storage" }
        val cause = SQLTransientException("synthetic unavailable")
        startOptionalSecondVault(shutdown, { throw cause }, { order += "stop-vault" }) {
            assertSame(cause, it)
            order += "report"
        }
        order += "other-features-ready"
        assertTrue(shutdown.close())
        assertFalse(shutdown.close())
        assertEquals(listOf("report", "other-features-ready", "stop-vault", "close-storage"), order)
    }

    @Test fun `successful restore receives a single release`() {
        val shutdown = RuntimeShutdown { _, failure -> throw failure }
        var stops = 0
        startOptionalSecondVault(shutdown, {}, { stops++ }) { throw it }
        shutdown.close()
        shutdown.close()
        assertEquals(1, stops)
    }

    @Test fun `fatal linkage failure is not swallowed and cleanup remains registered`() {
        val shutdown = RuntimeShutdown { _, failure -> throw failure }
        var stops = 0
        val cause = LinkageError("synthetic incompatible implementation")
        assertSame(cause, assertThrows(LinkageError::class.java) {
            startOptionalSecondVault(shutdown, { throw cause }, { stops++ }) { throw it }
        })
        shutdown.close()
        assertEquals(1, stops)
    }
}
