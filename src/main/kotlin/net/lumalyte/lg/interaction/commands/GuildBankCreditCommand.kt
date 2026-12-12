package net.lumalyte.lg.interaction.commands

import net.lumalyte.lg.application.services.BankService
import net.lumalyte.lg.application.services.GuildGoldService
import net.lumalyte.lg.application.services.GuildService
import org.bukkit.Bukkit
import org.bukkit.command.CommandSender
import org.bukkit.command.ConsoleCommandSender
import java.util.UUID

internal class GuildBankCreditCommand(
    private val guilds: GuildService,
    private val bank: BankService,
    private val gold: GuildGoldService,
    private val console: () -> ConsoleCommandSender = Bukkit::getConsoleSender,
) {
    fun execute(sender: CommandSender, args: Array<out String>) {
        if (sender !is ConsoleCommandSender || sender !== console()) return
        val action = args.getOrNull(1)?.lowercase()
        val amount = args.getOrNull(args.size - 2)?.toIntOrNull()
        val reference = args.lastOrNull()?.lowercase().orEmpty()
        if (args.size < 5 || action !in setOf("credit", "preview") || amount == null || amount <= 0 ||
            !reference.matches(Regex("[a-z0-9][a-z0-9_-]{3,47}"))) {
            sender.sendMessage("Use lumaguilds bank <preview|credit> <guild name> <positive amount> <unique reference>")
            return
        }
        val name = args.drop(2).dropLast(2).joinToString(" ")
        val guild = guilds.getGuildByName(name)
        if (guild == null || !guild.name.equals(name, ignoreCase = true) || guild.bankFrozen) {
            sender.sendMessage("Exact guild name required and bank must be unfrozen.")
            return
        }
        // Bind the reference globally so changing the amount or recipient cannot replay the same award.
        val tx = UUID.nameUUIDFromBytes("lumaguilds:admin-bank-credit:$reference".toByteArray())
        val previous = gold.operation(tx)
        if (previous != null) {
            sender.sendMessage("Reference $reference already recorded (${previous.status}). No new credit.")
            return
        }
        val before = gold.balance(guild.id)
        if (!gold.allowsSystemCreditAmount(guild.id, amount.toLong()) ||
            before > gold.capacity(guild.id) - amount.toLong()) {
            sender.sendMessage("Credit exceeds bank policy or capacity. No gold added.")
            return
        }
        if (action == "preview") {
            sender.sendMessage("${guild.name} has $before raw gold. Proposed credit +$amount ($reference).")
            return
        }
        val applied = bank.creditToGuildBank(tx, guild.id, amount, "Console guild credit $reference")
        val after = gold.balance(guild.id)
        if (applied && after - before == amount.toLong()) {
            sender.sendMessage("${guild.name} received $amount raw gold ($reference). Balance $before -> $after.")
        } else {
            sender.sendMessage("Credit unverified ($reference). Balance $before -> $after. Check the ledger before retrying.")
        }
    }
}
