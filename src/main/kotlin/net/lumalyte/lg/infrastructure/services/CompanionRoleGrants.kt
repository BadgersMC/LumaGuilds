package net.lumalyte.lg.infrastructure.services

internal class CompanionRoleGrants(
    private val grants: MutableSet<Pair<String, String>>,
    private val track: (String, String) -> Boolean,
    private val forget: (String, String) -> Boolean,
) {
    fun revoke(account: String, role: String, remove: () -> Boolean): Boolean {
        val key = account to role
        if (key !in grants || !remove() || !forget(account, role)) return false
        grants.remove(key)
        return true
    }

    fun grant(account: String, role: String, valid: () -> Boolean, send: () -> Unit): Boolean {
        // Never stack a new rank over a stale assignment whose removal failed.
        if (grants.any { it.first == account && it.second != role } || !valid()) return false
        val key = account to role
        val fresh = key !in grants
        if (fresh) {
            if (!track(account, role)) return false
            grants.add(key)
        }
        // Membership, account links or the provider may have changed during SQL.
        if (!valid()) {
            if (fresh && forget(account, role)) grants.remove(key)
            return false
        }
        // After an ambiguous Discord result, leave the durable record for the next pass.
        send()
        return true
    }
}
