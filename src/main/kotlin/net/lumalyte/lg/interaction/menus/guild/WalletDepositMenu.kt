package net.lumalyte.lg.interaction.menus.guild

import com.github.stefvanschie.inventoryframework.gui.GuiItem
import com.github.stefvanschie.inventoryframework.gui.type.ChestGui
import net.lumalyte.lg.application.services.BankService
import net.lumalyte.lg.common.PluginKeys
import net.lumalyte.lg.domain.gold.GuildGoldRejection
import net.lumalyte.lg.domain.gold.GuildGoldResult
import net.lumalyte.lg.utils.inventoryframework.StaticPane
import net.lumalyte.lg.utils.inventoryframework.addPane
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.format.NamedTextColor.*
import org.bukkit.Bukkit
import org.bukkit.Material
import org.bukkit.entity.Player
import org.bukkit.inventory.ItemStack
import java.util.UUID

/** An explicit choice of wallet funds. Never substitute inventory items on failure. */
internal class WalletDepositMenu(
    private val bank: BankService, private val player: Player, private val guild: UUID,
    private val guildName: String, private val viaVault: Boolean
) {
    private var submitted = false

    fun open(canSwitch: () -> Boolean = { true }) {
        val source = player.openInventory.topInventory
        Bukkit.getScheduler().runTask(PluginKeys.getPlugin(), Runnable {
            if (player.isOnline && player.openInventory.topInventory == source && canSwitch()) render(0)
        })
    }

    private fun render(amount: Int) {
        val balance = bank.walletBalance(player.uniqueId) ?: run {
            player.sendMessage(Component.text("Virtual bank unavailable. No gold was moved.", RED))
            return
        }
        val maximum = bank.getMaxWalletDeposit(guild, player.uniqueId).toInt()
        val cost = bank.quoteWalletDeposit(guild, amount)
        val gui = ChestGui(3, "Virtual Raw Gold • $amount")
        gui.setOnGlobalClick { it.isCancelled = true }
        val pane = StaticPane(0, 0, 9, 3)
        gui.addPane(pane)
        var used = false
        fun button(slot: Int, type: Material, title: String, vararg lore: String, action: () -> Unit) {
            val item = ItemStack.of(type)
            item.editMeta { meta ->
                meta.displayName(Component.text(title, GOLD))
                meta.lore(lore.map { Component.text(it, GRAY) })
            }
            pane.addItem(GuiItem(item) { event ->
                if (used || submitted || event.whoClicked != player || !event.isLeftClick || event.isShiftClick)
                    return@GuiItem
                used = true
                val inventory = event.view.topInventory
                Bukkit.getScheduler().runTask(PluginKeys.getPlugin(), Runnable {
                    if (player.isOnline && player.openInventory.topInventory == inventory) action()
                })
            }, slot % 9, slot / 9)
        }
        for (digit in 1..9) {
            button(digit - 1, Material.GOLD_NUGGET, digit.toString()) {
                render(("$amount$digit").toIntOrNull() ?: amount)
            }
        }
        button(13, Material.GOLD_NUGGET, "0") { render(("$amount" + "0").toIntOrNull() ?: amount) }
        button(10, Material.ARROW, "Delete last digit") { render(amount / 10) }
        button(16, Material.ENDER_CHEST, "Maximum • $maximum", "Virtual balance • $balance", "Includes room for fees") {
            render(maximum)
        }
        button(18, Material.BARRIER, "Cancel") { player.closeInventory() }
        val ready = cost != null && amount in 1..maximum
        button(22, if (ready) Material.LIME_CONCRETE else Material.GRAY_CONCRETE,
            if (ready) "Confirm deposit" else "Enter an amount up to $maximum",
            "$guildName receives $amount Raw Gold", "Virtual balance • $balance",
            "Fee • " + (cost?.minus(amount) ?: "—"), "Total wallet charge • " + (cost ?: "—")) {
            if (ready) {
                player.closeInventory()
                confirm(amount, cost)
            } else render(amount)
        }
        gui.show(player)
    }

    fun confirm(amount: Int, cost: Int) {
        if (submitted || !player.isOnline) return
        submitted = true
        val result = bank.depositWallet(guild, player.uniqueId, amount, cost, viaVault)
        val message = when (result) {
            is GuildGoldResult.Applied -> "Deposited $amount Raw Gold into $guildName. Wallet charged $cost."
            is GuildGoldResult.Failed -> if (result.compensationSucceeded) "Deposit failed. Payment refunded."
                else "Deposit pending. Do not retry. Reference " + result.transactionId
            is GuildGoldResult.Rejected -> when (result.reason) {
                GuildGoldRejection.UNAUTHORIZED -> "You lack permission to deposit here."
                GuildGoldRejection.INSUFFICIENT_FUNDS -> "Insufficient virtual Raw Gold including fees."
                GuildGoldRejection.EXTERNAL_UNAVAILABLE -> "Virtual bank unavailable."
                GuildGoldRejection.CAPACITY_EXCEEDED -> "Insufficient space in the guild bank."
                GuildGoldRejection.FROZEN, GuildGoldRejection.SUSPICIOUS_FROZEN -> "Guild bank frozen."
                GuildGoldRejection.INVALID_AMOUNT -> "Amount or fee changed. Check the deposit again."
                else -> "Deposit declined. Check your virtual balance and guild limits."
            }
        }
        player.sendMessage(Component.text(message, if (result is GuildGoldResult.Applied) GREEN else RED))
    }
}
