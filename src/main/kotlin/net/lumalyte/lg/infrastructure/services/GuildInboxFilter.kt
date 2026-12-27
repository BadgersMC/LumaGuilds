package net.lumalyte.lg.infrastructure.services

import java.util.UUID

/** Runs on the Discord callback thread before scheduling any player or SQL lookup. */
internal class GuildInboxFilter {
    private val seen = linkedMapOf<String, Long>()
    private val last = linkedMapOf<String, Long>()
    private val unsafe = Regex("[\\p{Cc}\\p{Cf}\\p{Co}\\p{Zl}\\p{Zp}\\u00A7]")

    @Synchronized
    fun accept(id: String, author: String, bot: Boolean, webhook: Boolean, raw: String, now: Long,
               hasAttachments: Boolean = false): String? {
        if (bot || webhook || hasAttachments || raw.length !in 1..256 || unsafe.containsMatchIn(raw)) return null
        val text = raw.trim()
        if (text.isEmpty() || text.startsWith('/') || text.startsWith('!')) return null
        seen.entries.removeIf { now - it.value > 30000 }
        last.entries.removeIf { now - it.value >= 1500 }
        if (seen.size >= 1024 || seen.putIfAbsent(id, now) != null || last.putIfAbsent(author, now) != null) return null
        return text
    }
}

internal object GuildBot {
    fun allowed(token: String, networkToken: String): Boolean {
        val raw = networkToken.trim()
        val primary = if (raw.startsWith("Bot ", ignoreCase = true)) raw.drop(4).trim() else raw
        return primary.isNotBlank() && !primary.equals("Bot", ignoreCase = true) &&
            primary.none(Char::isWhitespace) && token.isNotBlank() && token.none(Char::isWhitespace) && token != primary
    }

    fun canReceive(view: Boolean, public: Boolean, admin: Boolean, unavailable: Boolean) =
        view && !public && !admin && !unavailable

    fun invite(id: String, network: String, publicBot: Boolean, codeGrant: Boolean): String? {
        val snowflake = Regex("[1-9][0-9]{16,19}")
        if (!publicBot || codeGrant || !snowflake.matches(id) || !snowflake.matches(network) || id == network) return null
        return "https://discord.com/oauth2/authorize?client_id=$id&scope=bot&permissions=0&integration_type=0"
    }
}

internal interface GuildInboxProvider : AutoCloseable {
    fun inviteUrl(): String?
    fun start()
    fun verify(owner: UUID, destination: GuildWebhookDestination): String?
    fun refresh(connection: java.sql.Connection)
}
