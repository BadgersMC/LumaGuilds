package net.lumalyte.lg.infrastructure.services

import kotlin.test.Test
import kotlin.test.assertEquals

class GuildWebhookChatTextTest {
    @Test
    fun keepsVisibleSenderRankAndMessageWithoutMinecraftGlyphs() {
        assertEquals(
            "\\[Guild\\] \\[Founder\\] FainNeito: Hi guild",
            GuildWebhookChatText.fromEcho("\uE567 \u00a7a[Guild] \u00a76[Founder] FainNeito: Hi guild"),
        )
    }

    @Test
    fun minecraftMessageCannotProvideDiscordMarkdownFraming() {
        assertEquals("\\<@123\\> \\*\\*hi\\*\\*", GuildWebhookChatText.fromEcho("<@123> **hi**"))
    }
}
