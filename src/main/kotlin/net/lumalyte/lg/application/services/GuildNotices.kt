package net.lumalyte.lg.application.services

import java.util.UUID
import java.util.concurrent.atomic.AtomicReference

/** Best effort only. Never block or change a committed game result for Discord. */
internal object GuildNotices {
    val sink = AtomicReference<((UUID?, String, String) -> Unit)?>()
    fun send(guild: UUID?, topic: String, text: String) {
        runCatching { sink.get()?.invoke(guild, topic, text) }
    }
}
