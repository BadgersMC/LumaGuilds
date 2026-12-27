package net.lumalyte.lg.infrastructure.services

import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermissions
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

internal class GuildWebhookLocalStartupTest {
    @Test
    fun invalidLocalKeyIsRejectedWithoutReplacement(@TempDir root: Path) {
        assumeTrue(Files.getFileStore(root).supportsFileAttributeView("posix"))
        LocalGuildWebhookKey.loadOrCreate(root) { true }
        val file = root.resolve("webhook-credentials/key")
        val invalid = "!".repeat(44)
        Files.writeString(file, invalid)
        assertFailsWith<IOException> { LocalGuildWebhookKey.loadOrCreate(root) { true } }
        assertEquals(invalid, Files.readString(file))
    }

    @Test
    fun defaultDoesNotAccessLocalKey() {
        val settings = GuildWebhookStartupSettings.resolve({ null }, false) { error("unexpected key read") }
        assertFalse(settings.setup)
        assertFalse(settings.delivery)
    }

    @Test
    fun explicitEnvironmentOffTakesPrecedence() {
        val env = mapOf("LUMAGUILDS_WEBHOOK_DELIVERY_ENABLED" to "false")
        val settings = GuildWebhookStartupSettings.resolve(env::get, true) { error("unexpected local fallback") }
        assertFalse(settings.setup)
        assertFalse(settings.delivery)
    }

    @Test
    fun previewAndDeliveryKeepExistingClassifierAndExternalValue() {
        val env = mapOf(
            "LUMAGUILDS_WEBHOOK_SETUP_PREVIEW" to "true",
            "LUMAGUILDS_WEBHOOK_DELIVERY_ENABLED" to "false",
            "LUMAGUILDS_WEBHOOK_CLASSIFIER_OWNER" to "TestBridge",
            "LUMAGUILDS_WEBHOOK_KEY" to "test-only-value",
        )
        val settings = GuildWebhookStartupSettings.resolve(env::get, true) { error("unexpected local fallback") }
        assertTrue(settings.setup)
        assertFalse(settings.delivery)
        assertEquals("TestBridge", settings.classifierOwner)
        assertEquals("test-only-value", settings.key)
    }

    @Test
    fun configModeRequiresTheRealStaffClassifier() {
        val settings = GuildWebhookStartupSettings.resolve({ null }, true) { "test-only-local-value" }
        assertTrue(settings.setup)
        assertTrue(settings.delivery)
        assertEquals("EnthusiaStaff", settings.classifierOwner)
        assertEquals("test-only-local-value", settings.key)
    }

    @Test
    fun createsOwnerOnlyKeyThenKeepsItAcrossStarts(@TempDir root: Path) {
        assumeTrue(Files.getFileStore(root).supportsFileAttributeView("posix"))
        val value = LocalGuildWebhookKey.loadOrCreate(root) { true }
        assertNotNull(GuildWebhookCredentialCipher.fromBase64(value))
        assertTrue(value == LocalGuildWebhookKey.loadOrCreate(root) { error("existing key must be reused") })
        assertEquals(
            PosixFilePermissions.fromString("rwx------"),
            Files.getPosixFilePermissions(root.resolve("webhook-credentials")),
        )
        assertEquals(
            PosixFilePermissions.fromString("rw-------"),
            Files.getPosixFilePermissions(root.resolve("webhook-credentials/key")),
        )
    }

    @Test
    fun noAutomaticReplacementWithExistingRoutes(@TempDir root: Path) {
        assumeTrue(Files.getFileStore(root).supportsFileAttributeView("posix"))
        assertFailsWith<IOException> { LocalGuildWebhookKey.loadOrCreate(root) { false } }
        assertFalse(Files.exists(root.resolve("webhook-credentials/key")))
    }

    @Test
    fun rejectsInsecureKeyPermissionAndSymlink(@TempDir root: Path) {
        assumeTrue(Files.getFileStore(root).supportsFileAttributeView("posix"))
        LocalGuildWebhookKey.loadOrCreate(root) { true }
        val file = root.resolve("webhook-credentials/key")
        Files.setPosixFilePermissions(file, PosixFilePermissions.fromString("rw-r-----"))
        assertFailsWith<IOException> { LocalGuildWebhookKey.loadOrCreate(root) { true } }
        Files.delete(file)
        val other = Files.createFile(root.resolve("unrelated"))
        Files.createSymbolicLink(file, other)
        assertFailsWith<IOException> { LocalGuildWebhookKey.loadOrCreate(root) { true } }
    }
}
