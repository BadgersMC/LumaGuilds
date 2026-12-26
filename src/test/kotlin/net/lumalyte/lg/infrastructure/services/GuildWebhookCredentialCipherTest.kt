package net.lumalyte.lg.infrastructure.services

import java.util.Base64
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class GuildWebhookCredentialCipherTest {
    private val key = Base64.getEncoder().encodeToString(ByteArray(32) { it.toByte() })
    private val cipher = assertNotNull(GuildWebhookCredentialCipher.fromBase64(key))
    private val scope = GuildWebhookCredentialCipher.Scope(UUID.randomUUID(), UUID.randomUUID(), GuildWebhookStream.ACTIVITY)
    private val token = "test-token-not-a-real-credential_0123456789"
    private val destination = assertNotNull(GuildWebhookDestination.parse("https://discord.com/api/webhooks/123456789012345678/$token"))

    @Test
    fun exactScopeAndKeyRoundTripWithoutPlainToken() {
        val encrypted = cipher.encrypt(scope, destination)
        assertFalse(encrypted.contains(token))
        assertNotEquals(encrypted, cipher.encrypt(scope, destination))
        val reopened = assertNotNull(GuildWebhookCredentialCipher.fromBase64(key))
        assertEquals(destination.uri, reopened.decrypt(scope, encrypted)?.uri)
    }

    @Test
    fun ownerGuildStreamTamperingAndWrongKeyFailClosed() {
        val encrypted = cipher.encrypt(scope, destination)
        assertNull(cipher.decrypt(scope.copy(owner = UUID.randomUUID()), encrypted))
        assertNull(cipher.decrypt(scope.copy(guild = UUID.randomUUID()), encrypted))
        assertNull(cipher.decrypt(scope.copy(stream = GuildWebhookStream.ADMIN_CHAT), encrypted))
        val bits = Base64.getUrlDecoder().decode(encrypted)
        bits[bits.lastIndex] = (bits.last().toInt() xor 1).toByte()
        assertNull(cipher.decrypt(scope, Base64.getUrlEncoder().withoutPadding().encodeToString(bits)))
        val other = assertNotNull(GuildWebhookCredentialCipher.fromBase64(Base64.getEncoder().encodeToString(ByteArray(32))))
        assertNull(other.decrypt(scope, encrypted))
        assertNull(GuildWebhookCredentialCipher.fromBase64(null))
    }
}
