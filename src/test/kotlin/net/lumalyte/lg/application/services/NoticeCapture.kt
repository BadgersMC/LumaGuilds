package net.lumalyte.lg.application.services

import java.util.UUID

/** Capture attempted delivery even when Discord fails after persistence. */
internal fun captureNotices(action: () -> Unit): List<Triple<UUID?, String, String>> {
    val notices = mutableListOf<Triple<UUID?, String, String>>()
    val sink: (UUID?, String, String) -> Unit = { guild, topic, text ->
        notices += Triple(guild, topic, text)
        error("Simulated companion outage")
    }
    check(GuildNotices.sink.compareAndSet(null, sink))
    try {
        action()
    } finally {
        check(GuildNotices.sink.compareAndSet(sink, null))
    }
    return notices
}
