package net.lumalyte.lg.infrastructure.services

import java.util.Base64
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class GuildWebhookRuntimeTest {
    private val dummyKey = Base64.getEncoder().encodeToString(ByteArray(32))

    @Test
    fun disabledInvalidOrMissingPolicyNeverCreatesATransport() {
        val blocked: () -> GuildDiscordWebhookDispatch = { error("transport factory must remain untouched") }
        assertNull(GuildWebhookRuntime.open(false, dummyKey, { error("no SQL") }, { error("no policy read") }, blocked))
        assertNull(GuildWebhookRuntime.open(true, "invalid", { error("no SQL") }, { error("no policy read") }, blocked))
        assertNull(GuildWebhookRuntime.open(true, dummyKey, { error("no SQL") }, { false }, blocked))
    }

    @Test
    fun providerRevocationAndLifecycleDisableExistingAdmission() {
        val allowed = AtomicBoolean(true)
        val slot = GuildWebhookRuntimeSlot()
        fun open() = assertNotNull(GuildWebhookRuntime.open(true, dummyKey, { error("no SQL") }, allowed::get, {
            GuildDiscordWebhookDispatch({ _, _ -> error("no transport sends") })
        }))
        assertNull(slot.ingress())
        val candidate = open()
        assertTrue(slot.install(candidate))
        assertTrue(assertNotNull(slot.ingress()).isAvailable())
        val duplicate = open()
        assertFalse(slot.install(duplicate))
        assertFalse(duplicate.ingress.isAvailable())
        allowed.set(false)
        assertFalse(candidate.ingress.isAvailable())
        slot.close()
        assertNull(slot.ingress())
        allowed.set(true)
        assertFalse(candidate.ingress.isAvailable())
        val afterClose = open()
        assertFalse(slot.install(afterClose))
        assertFalse(afterClose.ingress.isAvailable())
    }
}
