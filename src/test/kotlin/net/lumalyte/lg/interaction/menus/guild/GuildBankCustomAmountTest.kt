package net.lumalyte.lg.interaction.menus.guild

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** REQ-307: custom bank amounts are typed in chat. */
internal class GuildBankCustomAmountTest {
    @Test
    fun malformedGroupingNeverChangesTheAmount() {
        for (raw in listOf("1,2", "3__000", "10,", ",500", "1_000,000", "+5", "2147483648")) {
            assertNull(GuildBankMenu.parseCustomAmount(raw), raw)
        }
        assertEquals(1_234_567, GuildBankMenu.parseCustomAmount("1,234,567"))
        assertEquals(Int.MAX_VALUE, GuildBankMenu.parseCustomAmount("2_147_483_647"))
    }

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
