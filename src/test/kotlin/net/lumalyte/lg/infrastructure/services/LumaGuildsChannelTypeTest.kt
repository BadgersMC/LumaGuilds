package net.lumalyte.lg.infrastructure.services

import net.lumalyte.lg.domain.values.ChatChannelIds
import kotlin.test.Test
import kotlin.test.assertEquals

class LumaGuildsChannelTypeTest {
    @Test
    fun adminRequiresExplicitReservedIdAndDoesNotFallBackToOrdinaryGuildChat() {
        val resolve = LumaGuildsChannel.Companion::resolveType
        assertEquals(LumaGuildsChannelType.ADMINCHAT, resolve(ChatChannelIds.ADMINCHAT, "ADMINCHAT"))
        assertEquals(LumaGuildsChannelType.DENIED, resolve(ChatChannelIds.ADMINCHAT, "GUILD"))
        assertEquals(LumaGuildsChannelType.DENIED, resolve("staff", "ADMINCHAT"))
        assertEquals(LumaGuildsChannelType.GUILD, resolve(ChatChannelIds.GUILD, "GUILD"))
        assertEquals(LumaGuildsChannelType.MODCHAT, resolve(ChatChannelIds.MODCHAT, "OFFICER"))
        assertEquals(LumaGuildsChannelType.ALLY, resolve(ChatChannelIds.ALLY, "ALLY"))
    }
}
