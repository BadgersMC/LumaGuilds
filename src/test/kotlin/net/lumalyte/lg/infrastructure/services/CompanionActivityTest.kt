package net.lumalyte.lg.infrastructure.services

import kotlin.test.*

class CompanionActivityTest {
    @Test fun denyPublicChannelsAndElevatedBots() {
        assertFalse(CompanionActivity.allowed(true, true, true, false))
        assertFalse(CompanionActivity.allowed(true, false, true, true))
        assertFalse(CompanionActivity.allowed(false, false, true, false))
        assertTrue(CompanionActivity.allowed(true, false, true, false))
    }

    @Test fun onlyPublicStartsAndGuildWinnersAreAnnounced() {
        val guild = java.util.UUID.randomUUID()
        fun notice(phase: String, mode: String? = "GUILD", privateTest: Boolean = false) =
            CompanionActivity.kothTarget(privateTest, phase, mode, guild, "@Winter")
        assertNull(notice("STARTED", privateTest = true))
        assertNull(notice("COMPLETED", privateTest = true))
        assertNull(notice("COMPLETED", "SOLO"))
        assertNull(notice("CANCELLED"))
        assertNull(CompanionActivity.kothTarget(false, "COMPLETED", "GUILD", null, "Winter"))
        assertEquals(guild, assertNotNull(notice("COMPLETED")).first)
        assertEquals(null to "KOTH started at Winter.", notice("STARTED"))
    }

    @Test fun presenceIsOptInAndFailsClosed() {
        assertTrue("presence" in CompanionActivity.topics)
        assertTrue(CompanionActivity.announce(true, false, true))
        assertFalse(CompanionActivity.announce(false, false, true))
        assertFalse(CompanionActivity.announce(true, true, true))
        assertFalse(CompanionActivity.announce(true, false, false))
    }

    @Test fun mediaIsAnHttpsImageAndNeverAWebhookOrLocalFile() {
        assertTrue(CompanionActivity.image("https://cdn.example.org/guild/banner.webp"))
        for (bad in listOf("file:///logo.png", "http://example.org/l.png", "https://discord.com/api/webhooks/123/a.png",
            "https://me@host.com/a.png", "https://localhost/a.png", "https://example.org/a.png?secret=x",
            "https://example.org/" + "x".repeat(120) + ".png"))
            assertFalse(CompanionActivity.image(bad))
    }

    @Test fun networkSanctionsAndLookupErrorsBlockAllChat() {
        for (type in listOf("BAN", "MUTE", "PUBLIC_MUTE", "NETWORK_BAN", "NETWORK_IDENTITY_BAN"))
            assertFalse(GuildSanctions.permits { setOf(type) })
        assertFalse(GuildSanctions.permits { error("offline") })
        assertTrue(GuildSanctions.permits { emptySet() })
    }

    @Test fun brandAndColourAreStrict() {
        assertEquals(0xAA88FF, CompanionActivity.color("#AA88ff"))
        assertNull(CompanionActivity.color("FFFFFF00"))
        assertNull(CompanionActivity.color("#-12345"))
        assertEquals("everyone", CompanionPolicy.label("@everyone"))
    }
}
