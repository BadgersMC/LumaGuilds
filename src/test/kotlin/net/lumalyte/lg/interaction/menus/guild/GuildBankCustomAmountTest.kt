package net.lumalyte.lg.interaction.menus.guild

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** REQ-307: custom bank amounts are typed in chat. */
internal class GuildBankCustomAmountTest {
    @Test
    fun `plain and grouped numbers are accepted`() {
        assertEquals(5000, GuildBankMenu.parseCustomAmount("5000"))
        assertEquals(10000, GuildBankMenu.parseCustomAmount(" 10,000 "))
        assertEquals(2500, GuildBankMenu.parseCustomAmount("2_500"))
    }

    @Test
    fun `zero, negatives and words are rejected`() {
        assertNull(GuildBankMenu.parseCustomAmount("0"))
        assertNull(GuildBankMenu.parseCustomAmount("-50"))
        assertNull(GuildBankMenu.parseCustomAmount("67 coins"))
        assertNull(GuildBankMenu.parseCustomAmount(""))
    }
}
