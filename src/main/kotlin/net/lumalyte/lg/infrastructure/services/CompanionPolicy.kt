package net.lumalyte.lg.infrastructure.services

internal object CompanionPolicy {
    const val SIZE = 12

    fun canEdit(owner: Boolean, serverManager: Boolean, roleManager: Boolean, enabling: Boolean) =
        owner && serverManager && (!enabling || roleManager)

    fun stale(grants: Set<Pair<String, String>>, wanted: Map<String, String>) =
        grants.filterTo(mutableSetOf()) { (user, role) -> wanted[user] != role }

    fun cosmetic(permissions: Long, override: Boolean, manageable: Boolean) =
        permissions == 0L && !override && manageable

    fun page(request: Int, count: Int) = request.coerceIn(0, maxOf(0, (count - 1) / SIZE))

    private val unsafe = Regex("[^\\p{L}\\p{N} _.-]")
    fun label(raw: String) = unsafe.replace(raw, "").trim().take(48).ifBlank { "Unnamed" }
}
