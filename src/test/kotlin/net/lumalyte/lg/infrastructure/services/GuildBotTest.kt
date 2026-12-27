package net.lumalyte.lg.infrastructure.services

import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class GuildBotTest {
    private val bot = "123456789012345678"
    private val network = "223456789012345678"

    @Test fun rejectsSharedOrUnavailableCredentials() {
        assertFalse(GuildBot.allowed("", "Bot shared"))
        assertFalse(GuildBot.allowed("shared", "Bot shared"))
        assertFalse(GuildBot.allowed("other", ""))
        assertTrue(GuildBot.allowed("other", "Bot shared"))
    }

    @Test fun inviteRequiresSeparatePublicBotAndDirectInstallation() {
        assertNull(GuildBot.invite(bot, bot, true, false))
        assertNull(GuildBot.invite(bot, network, false, false))
        assertNull(GuildBot.invite(bot, network, true, true))
        assertNull(GuildBot.invite("$bot&permissions=8", network, true, false))
        assertEquals("https://discord.com/oauth2/authorize?client_id=$bot&scope=bot&permissions=0&integration_type=0",
            GuildBot.invite(bot, network, true, false))
    }

    @Test fun noNetworkListener() {
        val source = java.io.File("src/main/kotlin/net/lumalyte/lg/infrastructure/services/DiscordSrvGuildInbox.kt").readText()
        assertFalse(source.contains("DiscordSRV.api.subscribe"))
        assertFalse(source.contains("srv.jda.getTextChannelById"))
    }
}
