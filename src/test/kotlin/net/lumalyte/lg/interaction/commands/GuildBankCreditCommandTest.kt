package net.lumalyte.lg.interaction.commands

import io.mockk.*
import net.lumalyte.lg.application.services.*
import net.lumalyte.lg.domain.entities.Guild
import org.bukkit.command.ConsoleCommandSender
import org.bukkit.entity.Player
import org.junit.jupiter.api.Test
import java.util.UUID

class GuildBankCreditCommandTest {
    private val console = mockk<ConsoleCommandSender>(relaxed = true)
    private val guilds = mockk<GuildService>()
    private val bank = mockk<BankService>()
    private val gold = mockk<GuildGoldService>()
    private val command = GuildBankCreditCommand(guilds, bank, gold) { console }
    private val args = arrayOf("bank","credit","Kirky","2500","winterfell-20261212")
    private val id = UUID.randomUUID()

    @Test fun rejectsPlayersOtherSendersAndInvalidAmounts() {
        command.execute(mockk<Player>(relaxed = true), args)
        command.execute(mockk<ConsoleCommandSender>(relaxed = true), args)
        for (amount in listOf("0", "-1", "2147483648", "2.5")) {
            command.execute(console, args.copyOf().also { it[3] = amount })
        }
        verify { bank wasNot Called }
    }

    private fun setupGuild() {
        every { guilds.getGuildByName("Kirky") } returns mockk<Guild> {
            every { this@mockk.id } returns this@GuildBankCreditCommandTest.id
            every { name } returns "Kirky"
            every { bankFrozen } returns false
        }
    }

    @Test fun refusesUnsafeCreditsBeforeTheyCanFreezeTheBank() {
        setupGuild()
        every { gold.operation(any()) } returns null
        every { gold.balance(id) } returns 100
        every { gold.allowsSystemCreditAmount(id, 2500) } returns false andThen true
        every { gold.capacity(id) } returns 2599
        repeat(2) { command.execute(console, args) }
        verify { bank wasNot Called }
    }

    @Test fun previewAndRetryNeverCreditTwice() {
        setupGuild()
        every { gold.allowsSystemCreditAmount(id, 2500) } returns true
        every { gold.capacity(id) } returns 2600
        every { gold.balance(id) } returns 100 andThen 100 andThen 2600
        val tx = UUID.nameUUIDFromBytes("lumaguilds:admin-bank-credit:winterfell-20261212".toByteArray())
        every { gold.operation(tx) } returnsMany listOf(null, null, mockk<net.lumalyte.lg.domain.gold.GuildGoldOperationRecord>(relaxed = true))
        every { bank.creditToGuildBank(tx, id, 2500, any()) } returns true
        command.execute(console, args.copyOf().also { it[1] = "preview" })
        verify { bank wasNot Called }
        command.execute(console, args)
        command.execute(console, args)
        command.execute(console, args.copyOf().also { it[3] = "5000"; it[4] = it[4].uppercase() })
        verify(exactly = 1) { bank.creditToGuildBank(any(), id, 2500, any()) }
    }
}
