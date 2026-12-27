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
    fun replacingProviderInvalidatesDispatchEvenWhenTheOldInstanceReturns() {
        val initial = Any()
        var current = initial
        val guard = net.lumalyte.lg.di.runtime.PrivateChannelGuard(mapOf("guild" to initial)) { current }
        assertTrue(guard.verify())
        current = Any()
        assertFalse(guard.verify())
        current = initial
        assertFalse(guard.verify())
    }

    @Test
    fun disabledCaptureCannotBecomeEligibleDuringDeferredAdmission() {
        val allowed = AtomicBoolean(false)
        val relay = io.mockk.mockk<GuildWebhookRelay>(relaxed = true)
        GuildWebhookIngress(relay, policyAllows = allowed::get).use { ingress ->
            val guild = java.util.UUID.randomUUID()
            val lookup = ingress.admission(java.util.UUID.randomUUID(), java.util.UUID.randomUUID(),
                GuildWebhookStream.GUILD_CHAT, guild, setOf(guild))
            allowed.set(true)
            assertNull(lookup.get())
            io.mockk.verify(exactly = 0) { relay.prepare(any(), any(), any(), any(), any()) }
        }
    }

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
