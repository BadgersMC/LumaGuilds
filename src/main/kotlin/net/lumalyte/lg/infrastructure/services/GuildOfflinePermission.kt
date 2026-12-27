package net.lumalyte.lg.infrastructure.services

import net.luckperms.api.LuckPerms
import net.luckperms.api.util.Tristate
import org.bukkit.Bukkit
import java.util.UUID
import java.util.concurrent.TimeUnit

/** Only loaded when LuckPerms is available. Load on the inbox worker, then read live cached data. */
internal object GuildOfflinePermission {
    fun prepare(sender: UUID, provider: () -> LuckPerms? = {
        Bukkit.getServicesManager().load(LuckPerms::class.java)
    }): () -> Boolean {
        val api = provider() ?: return { false }
        val user = api.userManager.getUser(sender)
            ?: api.userManager.loadUser(sender).get(2, TimeUnit.SECONDS)
        if (user.uniqueId != sender) return { false }
        return {
            provider() === api &&
                api.userManager.getUser(sender) === user &&
                user.cachedData.getPermissionData(api.contextManager.staticQueryOptions)
                    .checkPermission(GuildInboxAccess.CHAT) == Tristate.TRUE
        }
    }
}
