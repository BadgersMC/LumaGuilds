package net.lumalyte.lg.infrastructure.services

/** Startup and shutdown are serialized by the owning inbox monitor. */
internal class GuildInboxLifecycle {
    private var bot: AutoCloseable? = null
    private var closed = false

    fun install(candidate: AutoCloseable, start: () -> Unit): Boolean {
        if (closed || bot != null) {
            if (bot !== candidate) candidate.close()
            return false
        }
        try {
            start()
            if (closed || bot != null) return false
            bot = candidate
            return true
        } finally {
            if (bot !== candidate) candidate.close()
        }
    }

    fun close(disconnect: () -> Unit) {
        if (closed) return
        closed = true
        val active = bot
        bot = null
        try {
            active?.close()
        } finally {
            disconnect()
        }
    }
}
