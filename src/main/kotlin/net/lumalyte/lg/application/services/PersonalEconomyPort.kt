package net.lumalyte.lg.application.services

import java.util.UUID

interface PersonalEconomyPort {
    fun isAvailable(): Boolean
    fun walletBalance(playerId: UUID): Long? = null
    fun balance(playerId: UUID): Long?
    fun debit(playerId: UUID, amount: Long): ExternalTransferResult
    fun credit(playerId: UUID, amount: Long): ExternalTransferResult

    data object Unavailable : PersonalEconomyPort {
        override fun isAvailable() = false
        override fun balance(playerId: UUID): Long? = null
        override fun debit(playerId: UUID, amount: Long) = ExternalTransferResult.Unavailable
        override fun credit(playerId: UUID, amount: Long) = ExternalTransferResult.Unavailable
    }
}

sealed interface ExternalTransferResult {
    data object Applied : ExternalTransferResult
    data object Unavailable : ExternalTransferResult
    /** Confirmed no transfer occurred; a prior guild debit can be compensated. */
    data class Rejected(val reason: String) : ExternalTransferResult
    /** Outcome is unknown. Never issue a speculative compensation or replay. */
    data class Failed(val reason: String) : ExternalTransferResult
}

interface GuildGoldAuthorizationPort {
    fun canDeposit(playerId: UUID, guildId: UUID): Boolean
    /** Physical guild-bank contributions are intentionally broader than virtual-account deposits. */
    fun canDepositToVault(playerId: UUID, guildId: UUID): Boolean = false
    fun canDepositPhysical(playerId: UUID, guildId: UUID): Boolean = canDeposit(playerId, guildId)
    fun canWithdraw(playerId: UUID, guildId: UUID): Boolean

    data object AllowAll : GuildGoldAuthorizationPort {
        override fun canDeposit(playerId: UUID, guildId: UUID) = true
        override fun canWithdraw(playerId: UUID, guildId: UUID) = true
    }
}

data class PersonalGoldRequest(
    val transactionId: UUID,
    val guildId: UUID,
    val playerId: UUID,
    val amount: Long,
    val description: String
)
