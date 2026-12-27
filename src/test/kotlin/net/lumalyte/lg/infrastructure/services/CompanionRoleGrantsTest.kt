package net.lumalyte.lg.infrastructure.services

import net.lumalyte.lg.infrastructure.persistence.guilds.GuildCompanionSQL
import net.lumalyte.lg.infrastructure.persistence.guilds.GuildWebhookRouteRepositorySQL
import java.sql.DriverManager
import java.util.Base64
import kotlin.test.*

class CompanionRoleGrantsTest {
    private val grants = mutableSetOf<Pair<String, String>>()
    private var sent = 0

    @Test fun rejectedWriteDoesNotGrantOrLeavePhantomRecord() {
        val ledger = CompanionRoleGrants(grants, { _, _ -> false }, { _, _ -> true })
        assertFalse(ledger.grant("a", "r", { true }) { sent++ })
        assertTrue(grants.isEmpty())
        assertEquals(0, sent)
    }

    @Test fun unlinkDuringWriteCancelsAssignment() {
        var linked = true
        var stored = false
        val ledger = CompanionRoleGrants(grants, { _, _ -> stored = true; linked = false; true },
            { _, _ -> stored = false; true })
        assertFalse(ledger.grant("a", "r", { linked }) { sent++ })
        assertFalse(stored)
        assertTrue(grants.isEmpty())
        assertEquals(0, sent)
    }

    @Test fun unrelatedRoleIsNeverRemoved() {
        val ledger = CompanionRoleGrants(grants, { _, _ -> true }, { _, _ -> true })
        assertFalse(ledger.revoke("a", "other") { fail("untracked") })
    }

    @Test fun cleanupFailureBlocksOnlyAffectedAccount() {
        grants.add("a" to "old")
        val ledger = CompanionRoleGrants(grants, { _, _ -> true }, { _, _ -> true })
        assertFalse(ledger.revoke("a", "old") { false })
        assertFalse(ledger.grant("a", "new", { true }) { sent++ })
        assertTrue(ledger.grant("b", "new", { true }) { sent++ })
        assertEquals(1, sent)
        assertTrue(ledger.revoke("a", "old") { true })
        assertTrue(ledger.grant("a", "new", { true }) { sent++ })
    }

    @Test fun failedForgetKeepsRecoveryRecord() {
        grants.add("a" to "old")
        val ledger = CompanionRoleGrants(grants, { _, _ -> true }, { _, _ -> false })
        assertFalse(ledger.revoke("a", "old") { true })
        assertTrue("a" to "old" in grants)
    }

    @Test fun nativeMariaDbRecoveryAfterDisconnect() {
        val port = System.getenv("GUILD_OWNERSHIP_TEST_MARIA_PORT")?.toIntOrNull()
        org.junit.jupiter.api.Assumptions.assumeTrue(port != null, "Disposable loopback MariaDB not configured")
        fun connect() = DriverManager.getConnection("jdbc:mariadb://127.0.0.1:$port/webhook_route_test", "xp_test", "xp_test")
        val db = repository()
        val server = java.util.UUID.randomUUID().toString().take(18)
        fun open() = CompanionRoleGrants(connect().use { db.grants(it, server) }.toMutableSet(),
            { a, r -> connect().use { db.track(it, server, a, r) } },
            { a, r -> connect().use { db.forget(it, server, a, r) } })
        connect().use { GuildCompanionSQL.create(it) }
        try {
            assertFailsWith<IllegalStateException> {
                open().grant("a", "old", { true }) { error("uncertain Discord response") }
            }
            val recovery = open()
            assertFalse(recovery.revoke("a", "old") { false })
            assertFalse(recovery.grant("a", "new", { true }) { fail("old role still present") })
            assertTrue(open().revoke("a", "old") { true })
            assertTrue(open().grant("a", "new", { true }) { sent++ })
            assertEquals(1, sent)
            assertEquals(setOf("a" to "new"), connect().use { db.grants(it, server) })
        } finally {
            connect().use { c -> db.grants(c, server).forEach { (a, r) -> db.forget(c, server, a, r) } }
        }
    }

    private fun repository(): GuildCompanionSQL {
        val key = Base64.getEncoder().encodeToString(ByteArray(32) { it.toByte() })
        return GuildCompanionSQL(GuildWebhookRouteRepositorySQL(
            assertNotNull(GuildWebhookCredentialCipher.fromBase64(key))), GuildBotAccess.parse("all"))
    }

    @Test fun reconnectRecoversUncertainAssignmentAndPreservesOtherServer() {
        val db = repository()
        DriverManager.getConnection("jdbc:sqlite::memory:").use { c ->
            GuildCompanionSQL.create(c)
            fun open() = CompanionRoleGrants(db.grants(c, "one").toMutableSet(),
                { a, r -> db.track(c, "one", a, r) }, { a, r -> db.forget(c, "one", a, r) })
            db.track(c, "two", "a", "unrelated")
            assertFailsWith<IllegalStateException> {
                open().grant("a", "old", { true }) {
                    assertTrue("a" to "old" in db.grants(c, "one"))
                    error("connection lost during Discord call")
                }
            }
            assertEquals(setOf("one", "two"), db.servers(c).toSet())
            assertFalse(open().revoke("a", "old") { false })
            assertEquals(setOf("a" to "old"), db.grants(c, "one"))
            assertTrue(open().revoke("a", "old") { true })
            assertEquals(setOf("two"), db.servers(c).toSet())
            assertEquals(setOf("a" to "unrelated"), db.grants(c, "two"))
        }
    }
    @Test fun reconnectDuringWriteRequiresFreshRolePass() {
        val connection = GuildInboxConnection()
        val old = connection.capture()
        var writes = 0
        val ledger = CompanionRoleGrants(grants, { _, _ ->
            if (++writes == 1) connection.changed()
            true
        }, { _, _ -> true })
        assertFalse(ledger.grant("a", "r", old) { sent++ })
        assertTrue(grants.isEmpty())
        assertTrue(ledger.grant("a", "r", connection.capture()) { sent++ })
        assertEquals(1, sent)
    }

    @Test fun sameSessionResumingDoesNotRevalidateOldMessage() {
        val connection = GuildInboxConnection()
        val sender = java.util.UUID.randomUUID()
        fun queued() = GuildInboxDelivery(sender, "linked", { sender }, { "linked" },
            connection.capture(), { true }, { listOf(sender) }, { true }, { sent++ })
        val old = queued()
        connection.changed()
        connection.changed()
        old.run()
        assertEquals(0, sent)
        queued().run()
        assertEquals(1, sent)
    }
}
