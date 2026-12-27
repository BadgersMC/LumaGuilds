package net.lumalyte.lg.infrastructure.persistence.migrations

import io.mockk.every
import io.mockk.mockk
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.logger.slf4j.ComponentLogger
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer
import org.bukkit.plugin.java.JavaPlugin
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.sql.DriverManager

class ClaimVerificationTest {
    @Test
    fun healthySchemaSkipsRepairAndMissingPermissionsAreRestored() {
        val warnings = mutableListOf<Component>()
        val logger = mockk<ComponentLogger>(relaxed = true)
        every { logger.warn(capture(warnings)) } returns Unit
        val plugin = mockk<JavaPlugin>(relaxed = true)
        every { plugin.getComponentLogger() } returns logger
        DriverManager.getConnection("jdbc:sqlite::memory:").use { db ->
            fun migrate() = SQLiteMigrations(plugin, db, claimsEnabled = true).migrate()
            repeat(2) { migrate() }
            val missing = warnings.map { PlainTextComponentSerializer.plainText().serialize(it) }
                .filter { "Missing tables detected" in it }
            assertTrue(missing.isEmpty(), missing.toString())
            db.createStatement().use { stmt ->
                stmt.execute("INSERT INTO claim_flags (claim_id, flag) VALUES (NULL, 'keep')")
                for (table in listOf("claim_default_permissions", "claim_player_permissions")) {
                    stmt.execute("DROP TABLE $table")
                    migrate()
                    stmt.executeQuery("SELECT count(*) FROM $table").use { assertTrue(it.next()) }
                    stmt.executeQuery("SELECT 1 FROM claim_flags WHERE flag='keep'").use { assertTrue(it.next()) }
                }
            }
        }
    }
}
