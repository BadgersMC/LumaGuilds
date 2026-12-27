package net.lumalyte.lg.infrastructure.services

import java.net.URI

internal enum class GuildWebhookStream { ACTIVITY, GUILD_CHAT, MODERATOR_CHAT, ADMIN_CHAT, ALLY_CHAT }

/** Accept only an ordinary Discord webhook URL. Construct the actual URI from validated fields. */
internal class GuildWebhookDestination private constructor(internal val uri: URI) {
    override fun toString(): String = "GuildWebhookDestination([redacted])"

    companion object {
        private val url = Regex("https://discord\\.com/api/webhooks/([0-9]{17,20})/([A-Za-z0-9_-]{30,150})")
        fun parse(raw: String): GuildWebhookDestination? {
            val matched = url.matchEntire(raw.trim()) ?: return null
            val (id, token) = matched.destructured
            return GuildWebhookDestination(URI.create("https://discord.com/api/v10/webhooks/$id/$token?wait=true"))
        }
    }
}
