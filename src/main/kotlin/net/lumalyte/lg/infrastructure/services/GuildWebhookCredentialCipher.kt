package net.lumalyte.lg.infrastructure.services

import java.security.GeneralSecurityException
import java.security.SecureRandom
import java.util.Base64
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/** Webhook credentials are portable across restarts only with the operator's external 256-bit key. */
internal class GuildWebhookCredentialCipher private constructor(
    private val key: SecretKeySpec,
    private val random: SecureRandom = SecureRandom(),
) {
    data class Scope(val guild: UUID, val owner: UUID, val stream: GuildWebhookStream)

    fun encrypt(scope: Scope, destination: GuildWebhookDestination): String {
        val nonce = ByteArray(12).also(random::nextBytes)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, nonce))
        cipher.updateAAD(scopeBytes(scope))
        val encrypted = cipher.doFinal(destination.uri.rawPath.substringAfter("/api/v10/webhooks/").encodeToByteArray())
        return Base64.getUrlEncoder().withoutPadding().encodeToString(nonce + encrypted)
    }

    fun decrypt(scope: Scope, encoded: String): GuildWebhookDestination? {
        if (encoded.length !in 40..400) return null
        return try {
            val bytes = Base64.getUrlDecoder().decode(encoded)
            if (bytes.size < 29) return null
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, bytes.copyOfRange(0, 12)))
            cipher.updateAAD(scopeBytes(scope))
            val suffix = cipher.doFinal(bytes, 12, bytes.size - 12).decodeToString()
            GuildWebhookDestination.parse("https://discord.com/api/webhooks/" + suffix)
        } catch (_: GeneralSecurityException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    private fun scopeBytes(scope: Scope): ByteArray =
        listOf("LumaGuilds-webhook-v1", scope.guild, scope.owner, scope.stream.name).joinToString(":").encodeToByteArray()

    companion object {
        fun fromBase64(raw: String?): GuildWebhookCredentialCipher? {
            if (raw == null || raw.length != 44) return null
            return try {
                val bytes = Base64.getDecoder().decode(raw)
                try {
                    if (bytes.size == 32) GuildWebhookCredentialCipher(SecretKeySpec(bytes, "AES")) else null
                } finally {
                    bytes.fill(0)
                }
            } catch (_: IllegalArgumentException) {
                null
            }
        }
    }
}
