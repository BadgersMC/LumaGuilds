package net.lumalyte.lg.infrastructure.services

import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean

/** One scheduled message. All callbacks are local, main-thread checks or private sends. */
internal class GuildInboxDelivery(
    private val sender: UUID,
    private val account: String,
    private val cachedPlayer: (String) -> UUID?,
    private val cachedAccount: (UUID) -> String?,
    private val current: () -> Boolean,
    private val authorized: () -> Boolean,
    private val roster: () -> Iterable<UUID>,
    private val recipient: (UUID) -> Boolean,
    private val sendPrivate: (UUID) -> Unit,
) : Runnable {
    private val consumed = AtomicBoolean()

    private fun valid() = current() && cachedPlayer(account) == sender && cachedAccount(sender) == account

    override fun run() {
        if (!consumed.compareAndSet(false, true)) return
        try {
            if (!valid() || !authorized()) return
            for (id in roster().toSet()) {
                if (!recipient(id)) continue
                // Private sends can synchronously invoke other plugins, including link and rank changes.
                if (!valid() || !authorized()) return
                sendPrivate(id)
            }
        } catch (_: Exception) {
            // A provider may disappear mid-send. Never retry a partially delivered private message.
        } catch (_: LinkageError) {
            // The optional provider was unloaded.
        }
    }
}
