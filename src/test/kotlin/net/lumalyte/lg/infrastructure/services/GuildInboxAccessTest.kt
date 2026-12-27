package net.lumalyte.lg.infrastructure.services

import kotlin.test.*

class GuildInboxAccessTest {
    private val session = Any()
    private fun check(first: Any? = null, now: Any? = null, live: Boolean? = null,
                      banned: Boolean = false, muted: Boolean = false, stored: () -> Boolean? = { null }) =
        GuildInboxAccess.permits(first, now, banned, muted, live, stored)

    @Test fun offlineNeedsPositivePermission() {
        assertTrue(check { true })
        assertFalse(check { false })
        assertFalse(check())
    }
    @Test fun offlineRevocationDuringPreflight() {
        var allow = true
        assertTrue(check { allow })
        allow = false
        assertFalse(check { allow })
    }
    @Test fun providerFailureDenies() {
        assertFalse(check { error("unavailable") })
    }
    @Test fun onlineUsesOnlyLivePermission() {
        assertTrue(check(session, session, true) { error("offline lookup") })
        assertFalse(check(session, session, false) { true })
        assertFalse(check(session, session, null) { true })
    }
    @Test fun disconnectOrSessionReplacementDropsMessage() {
        assertFalse(check(session, null) { true })
        assertFalse(check(null, session, true))
        assertFalse(check(session, Any(), true))
    }
    @Test fun localSanctionsAlwaysWin() {
        assertFalse(check(banned = true) { true })
        assertFalse(check(muted = true) { true })
        assertFalse(check(session, session, true, muted = true))
    }
    @Test fun staffOutageOrSanctionsDeny() {
        for (type in listOf("BAN","NETWORK_BAN","NETWORK_IDENTITY_BAN","MUTE","PUBLIC_MUTE"))
            assertFalse(GuildSanctions.permits { setOf(type) })
        assertFalse(GuildSanctions.permits { error("staff unavailable") })
        assertTrue(GuildSanctions.permits { emptySet() })
    }
}
