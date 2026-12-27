package net.lumalyte.lg.infrastructure.services

import net.lumalyte.lg.application.services.ExternalTransferResult
import net.lumalyte.lg.application.services.PersonalEconomyPort
import net.milkbowl.vault.economy.Economy
import net.milkbowl.vault.economy.EconomyResponse
import org.bukkit.Bukkit
import org.bukkit.OfflinePlayer
import java.util.UUID

/** Resolve the current provider on every use, including after replacements or a late enable. */
internal fun currentVaultEconomy(): Economy? {
    val server = Bukkit.getServer()
    if (server.pluginManager.getPlugin("Vault") == null) return null
    return server.servicesManager.getRegistration(Economy::class.java)?.provider
}

class VaultPersonalEconomyAdapter(
    private val economyProvider: () -> Economy?,
    private val playerLookup: (UUID) -> OfflinePlayer,
    private val readWallet: (UUID) -> Long? = ::enthusiaWalletBalance
) : PersonalEconomyPort {
    override fun isAvailable(): Boolean = economyProvider() != null

    override fun walletBalance(playerId: UUID): Long? =
        runCatching { readWallet(playerId)?.takeIf { it >= 0 } }.getOrNull()

    override fun balance(playerId: UUID): Long? {
        return runCatching {
            val economy = economyProvider() ?: return null
            validBalance(economy.getBalance(playerLookup(playerId)))?.toLong()
        }.getOrNull()
    }

    override fun debit(playerId: UUID, amount: Long): ExternalTransferResult {
        return transfer(playerId, amount) { economy, player, value -> economy.withdrawPlayer(player, value) }
    }

    override fun credit(playerId: UUID, amount: Long): ExternalTransferResult {
        return transfer(playerId, amount) { economy, player, value -> economy.depositPlayer(player, value) }
    }

    private fun transfer(
        playerId: UUID,
        amount: Long,
        action: (Economy, OfflinePlayer, Double) -> EconomyResponse,
    ): ExternalTransferResult {
        val economy = runCatching { economyProvider() }.getOrNull() ?: return ExternalTransferResult.Unavailable
        val vaultAmount = exactDouble(amount) ?: return inexactAmount()
        val player = runCatching { playerLookup(playerId) }.getOrNull()
            ?: return ExternalTransferResult.Rejected("Player lookup failed before transfer")
        val before = runCatching { validBalance(economy.getBalance(player)) }.getOrNull()
            ?: return ExternalTransferResult.Rejected("Balance unavailable before transfer")
        return try {
            val response = action(economy, player, vaultAmount)
            if (response.transactionSuccess()) {
                ExternalTransferResult.Applied
            } else {
                // A provider can report FAILURE after mutating the account.
                // Only an unchanged observed balance is a definitive rejection.
                val after = runCatching { validBalance(economy.getBalance(player)) }.getOrNull()
                if (after == before)
                    ExternalTransferResult.Rejected(response.errorMessage ?: "Vault Economy rejected the transaction")
                else ExternalTransferResult.Failed("Vault rejection had an uncertain balance outcome")
            }
        } catch (error: Exception) {
            // Preserve the existing guild-bank compensation contract: an
            // unchanged observed balance is treated as a rejected payout.
            // Paid guild founding handles even Rejected as unresolved after
            // a transfer call, so no founding withdrawal is blindly retried.
            val after = runCatching { validBalance(economy.getBalance(player)) }.getOrNull()
            if (after == before)
                ExternalTransferResult.Rejected("Provider threw without balance change: ${error.message}")
            else ExternalTransferResult.Failed("Uncertain provider outcome: ${error.message}")
        }
    }

    private fun exactDouble(amount: Long): Double? {
        if (amount < 0 || amount > MAX_SAFE_DOUBLE_INTEGER) return null
        val converted = amount.toDouble()
        return if (converted.toLong() == amount) converted else null
    }

    private fun validBalance(amount: Double): Double? {
        if (!amount.isFinite() || amount < 0 || amount > MAX_SAFE_DOUBLE_INTEGER.toDouble()) return null
        return amount
    }

    private fun inexactAmount() = ExternalTransferResult.Rejected(
        "Amount cannot be represented exactly by Vault Economy"
    )

    private companion object {
        const val MAX_SAFE_DOUBLE_INTEGER = 9_007_199_254_740_992L
    }
}

// Vault exposes bank + carried items. EnthusiaCurrency spends the bank first, so
// require the bank alone to cover the charge on the same server tick as debit.
// Keep this optional integration isolated from ordinary Vault payments.
private fun enthusiaWalletBalance(id: UUID): Long? {
    if (!org.bukkit.Bukkit.isPrimaryThread()) return null
    val plugin = org.bukkit.Bukkit.getPluginManager().getPlugin("EnthusiaCurrency") ?: return null
    if (!plugin.isEnabled) return null
    val provider = org.bukkit.Bukkit.getServicesManager().getRegistration(Economy::class.java)?.provider
    if (provider?.name != "EnthusiaCurrency") return null
    val service = plugin.javaClass.getMethod("getCurrencyService").invoke(plugin) ?: return null
    return service.javaClass.getMethod("getBankBalance", UUID::class.java).invoke(service, id) as? Long
}
