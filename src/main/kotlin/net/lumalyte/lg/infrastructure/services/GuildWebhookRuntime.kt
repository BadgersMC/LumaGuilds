package net.lumalyte.lg.infrastructure.services

import net.lumalyte.lg.infrastructure.persistence.guilds.GuildWebhookAudienceSQL
import net.lumalyte.lg.infrastructure.persistence.guilds.GuildWebhookRouteRepositorySQL
import java.sql.Connection
import java.time.Clock

/** Owns both workers. Constructed only after local policy and an external key are present. */
internal class GuildWebhookRuntime private constructor(
    val ingress: GuildWebhookIngress,
    private val dispatch: GuildDiscordWebhookDispatch,
) : AutoCloseable {
    override fun close() {
        ingress.close()
        dispatch.close()
    }

    companion object {
        fun open(
            enabled: Boolean,
            encodedKey: String?,
            openConnection: () -> Connection,
            privateProviderReady: () -> Boolean,
            createDispatch: () -> GuildDiscordWebhookDispatch,
        ): GuildWebhookRuntime? {
            if (!enabled) return null
            val cipher = GuildWebhookCredentialCipher.fromBase64(encodedKey) ?: return null
            if (!privateProviderReady()) return null
            val clock = Clock.systemUTC()
            val dispatch = createDispatch()
            try {
                val relay = GuildWebhookRelay(openConnection, GuildWebhookAudienceSQL(clock),
                    GuildWebhookRouteRepositorySQL(cipher), dispatch, clock)
                return GuildWebhookRuntime(GuildWebhookIngress(relay, policyAllows = privateProviderReady, clock = clock), dispatch)
            } catch (error: RuntimeException) {
                dispatch.close()
                throw error
            }
        }
    }
}

/** One registry per Guilds plugin lifecycle. The active runtime is never replaced in place. */
internal class GuildWebhookRuntimeSlot : AutoCloseable {
    @Volatile private var active: GuildWebhookRuntime? = null
    private var closed = false
    fun ingress(): GuildWebhookIngress? = active?.ingress

    @Synchronized
    fun install(candidate: GuildWebhookRuntime): Boolean {
        if (closed || active != null) {
            if (active !== candidate) candidate.close()
            return false
        }
        active = candidate
        return true
    }

    @Synchronized
    override fun close() {
        closed = true
        val old = active
        active = null
        old?.close()
    }
}
