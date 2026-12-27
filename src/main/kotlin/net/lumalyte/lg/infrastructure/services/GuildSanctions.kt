package net.lumalyte.lg.infrastructure.services

import org.bukkit.plugin.Plugin
import java.time.Instant
import java.util.UUID
import java.util.function.Function

/** Query Staff's authoritative UUID sanctions on the inbox worker, including offline senders. */
internal object GuildSanctions {
    private val denied = setOf("BAN", "NETWORK_BAN", "NETWORK_IDENTITY_BAN", "MUTE", "PUBLIC_MUTE")

    private val warned = java.util.concurrent.atomic.AtomicBoolean()

    fun permits(onError: () -> Unit = {}, query: () -> Set<String>): Boolean = try {
        query().none { it in denied }
    } catch (_: Exception) {
        onError()
        false
    }

    // Staff fa355ee4 ships SanctionQueryService but does not register it. Use the same
    // read-only lookup as login enforcement. No DB access on the server thread.
    fun permits(staff: Plugin, sender: UUID): Boolean = permits({
        if (warned.compareAndSet(false, true)) {
            staff.logger.warning("Guild Discord messages blocked because Staff sanction status is unavailable.")
        }
    }) {
        val api = staff.javaClass
        check(staff.isEnabled && api.getMethod("operationalMode").invoke(staff).toString() == "ACTIVE")
        val loader = api.classLoader
        val types = loader.loadClass("net.enthusia.staff.domain.sanction.SanctionType")
            .enumConstants.filter { (it as Enum<*>).name in denied }.toSet()
        check(types.size == denied.size)
        val storage = api.getDeclaredMethod("storageValue", Function::class.java).apply { isAccessible = true }
        val lookup = storage.invoke(staff, Function<Any, Any> { bindings ->
            bindings.javaClass.getDeclaredMethod("sanctionLookup").apply { isAccessible = true }.invoke(bindings)
        }) ?: error("Staff storage unavailable")
        val active = loader.loadClass("net.enthusia.staff.domain.ports.SanctionLookup")
            .getMethod("activeFor", UUID::class.java, Set::class.java, Instant::class.java)
            .invoke(lookup, sender, types, Instant.now()) as List<*>
        warned.set(false)
        if (active.isEmpty()) emptySet() else denied
    }
}
