package net.lumalyte.lg.infrastructure.services

import kotlin.test.*

class GuildRelayPolicyTest {
    @Test fun credentialsMustBeDistinctAfterNormalization() {
        listOf("  Bot shared  ", "bot shared", "Bot  ", "Bot shared extra", "Bot\tshared").forEach {
            assertFalse(GuildBot.allowed("shared", it))
        }
        assertTrue(GuildBot.allowed("dedicated", "Bot shared"))
        assertTrue(GuildBot.allowed("dedicated", "shared"))
    }

    @Test fun onlyPrivateAvailableChannelsWithLimitedBotAccessQualify() {
        for (mask in 0..15) {
            val view = mask and 1 != 0
            val public = mask and 2 != 0
            val admin = mask and 4 != 0
            val unavailable = mask and 8 != 0
            assertEquals(mask == 1, GuildBot.canReceive(view, public, admin, unavailable))
        }
    }

    @Test fun attachmentsDoNotConsumeTheSendersCooldown() {
        val filter = GuildInboxFilter()
        assertNull(filter.accept("1", "user", false, false, "caption", 0, hasAttachments = true))
        assertEquals("hello", filter.accept("2", "user", false, false, "hello", 1))
    }
}
