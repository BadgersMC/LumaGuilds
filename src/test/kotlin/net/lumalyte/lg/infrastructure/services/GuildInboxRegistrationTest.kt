package net.lumalyte.lg.infrastructure.services

import io.mockk.*
import org.bukkit.plugin.Plugin
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.util.Base64
import kotlin.test.*

class GuildInboxRegistrationTest {
    @TempDir lateinit var root: File
    private var allowed = true

    @Test fun paperDiscoversCleanupListenersWithoutBedrockLibraries() {
        val target = GuildWebhookManagement::class.java.name
        val isolated = object : ClassLoader(javaClass.classLoader) {
            override fun loadClass(name: String, resolve: Boolean): Class<*> {
                if (name.startsWith("org.geysermc.")) throw ClassNotFoundException(name)
                if (name != target) return super.loadClass(name, resolve)
                findLoadedClass(name)?.let { return it }
                val bytes = parent.getResourceAsStream(name.replace('.', '/') + ".class")!!.use { it.readBytes() }
                return defineClass(name, bytes, 0, bytes.size).also { if (resolve) resolveClass(it) }
            }
        }
        // Paper inspects every declared method, including Kotlin's synthetic form callbacks.
        val events = isolated.loadClass(target).declaredMethods
            .filter { it.isAnnotationPresent(org.bukkit.event.EventHandler::class.java) }
            .map { it.parameterTypes.single().simpleName }.toSet()
        assertTrue(events.containsAll(setOf("GuildOwnershipTransferEvent", "GuildDisbandedEvent")))
    }

    private fun management(): GuildWebhookManagement {
        val plugin = mockk<Plugin>()
        every { plugin.dataFolder } returns root
        val key = Base64.getEncoder().encodeToString(ByteArray(32))
        return GuildWebhookManagement(plugin, mockk(), GuildWebhookCredentialCipher.fromBase64(key)!!,
            { false }, deliveryActive = { allowed })
    }

    @Test fun shutdownDetachesBeforeCallingProviderEvenIfCloseFails() {
        val management = management()
        val bot = mockk<GuildInboxProvider>(relaxed = true)
        var detached = false
        every { bot.close() } answers {
            detached = management.provider == null
            error("fixture")
        }
        assertTrue(management.startInbox(true) { bot })
        assertFailsWith<IllegalStateException> { management.close() }
        assertTrue(detached)
        assertNull(management.provider)
        management.close()
        verify(exactly = 1) { bot.close() }
    }

    @Test fun onlyActiveOptedInManagementStartsOneProvider() {
        val management = management()
        val bot = mockk<GuildInboxProvider>(relaxed = true)
        assertFalse(management.startInbox(false) { error("disabled") })
        allowed = false
        assertFalse(management.startInbox(true) { error("inactive") })
        allowed = true
        assertTrue(management.startInbox(true) { bot })
        assertFalse(management.startInbox(true) { error("duplicate") })
        management.close()
        assertFalse(management.startInbox(true) { error("closed") })
        verify(exactly = 1) { bot.start() }
        verify(exactly = 1) { bot.close() }
    }

    @Test fun lostAdmissionAndStartupFailureReleasePartialProviders() {
        management().use { management ->
            val bot = mockk<GuildInboxProvider>(relaxed = true)
            every { bot.start() } throws NoClassDefFoundError("fake")
            assertFailsWith<NoClassDefFoundError> { management.startInbox(true) { bot } }
            assertNull(management.provider)
            verify(exactly = 1) { bot.close() }
            val second = mockk<GuildInboxProvider>(relaxed = true)
            every { second.start() } answers { allowed = false }
            assertFalse(management.startInbox(true) { second })
            assertNull(management.provider)
            verify(exactly = 1) { second.close() }
        }
    }

    @Test fun optionalRegistrationRequiresExplicitOptInAndContainsProviderFailure() {
        management().use { management ->
            for (flag in listOf(null, "", "1", "TRUE", "false")) {
                assertFalse(management.tryStartInbox(flag, { error("unexpected probe") }, { error("unexpected bot") }) {
                    fail("disabled registration must not probe optional classes")
                })
            }
            var failures = 0
            assertFalse(management.tryStartInbox("true", { false }, { error("missing DiscordSRV") }) { failures++ })
            assertEquals(0, failures)
            assertFalse(management.tryStartInbox("true", { throw NoClassDefFoundError() }, { error("bad provider") }) { failures++ })
            assertFalse(management.tryStartInbox("true", { true }, { error("unavailable") }) { failures++ })
            assertEquals(2, failures)
            assertNull(management.provider)
            val bot = mockk<GuildInboxProvider>(relaxed = true)
            assertTrue(management.tryStartInbox("true", { true }, { bot }) { fail("healthy registration") })
            assertSame(bot, management.provider)
        }
    }

    @Test fun failedProviderLookupPermanentlyRevokesTheCapturedChannels() {
        val channel = Any()
        var available = false
        val guard = net.lumalyte.lg.di.runtime.PrivateChannelGuard(mapOf("guild" to channel)) {
            if (!available) error("provider unavailable")
            channel
        }
        assertFalse(guard.verify())
        available = true
        assertFalse(guard.verify())
    }
}
