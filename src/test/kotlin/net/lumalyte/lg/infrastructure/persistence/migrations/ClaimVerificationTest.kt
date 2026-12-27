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
    fun earlierPartialRepairRetainsPersonalClaimsWhenGuildOwnershipIsRestored() {
        val plugin = mockk<JavaPlugin>(relaxed = true)
        DriverManager.getConnection("jdbc:sqlite::memory:").use { db ->
            fun migrate() = SQLiteMigrations(plugin, db, claimsEnabled = true).migrate()
            migrate()
            db.createStatement().use { stmt ->
                // Older repair builds recreated the v2 table without restoring v3 ownership.
                stmt.execute("DROP INDEX idx_claims_team_id")
                stmt.execute("ALTER TABLE claims DROP COLUMN team_id")
                stmt.execute(
                    "INSERT INTO claims (id,world_id,owner_id,creation_time) " +
                        "VALUES ('land','world','owner','2026-12-24T00:00:00Z')"
                )
                stmt.execute("INSERT INTO claim_player_permissions VALUES ('land', 'friend', 'BUILD')")
                repeat(2) { migrate() }
                stmt.executeQuery(
                    "SELECT 1 FROM claims c JOIN claim_player_permissions p ON p.claim_id = c.id " +
                        "WHERE c.owner_id = 'owner' AND c.team_id IS NULL AND p.player_id = 'friend' AND p.permission = 'BUILD'"
                ).use { assertTrue(it.next()) }
            }
        }
    }

    @Test
    fun repairedClaimTableSupportsGuildOwnershipAndPreservesExistingClaims() {
        val plugin = mockk<JavaPlugin>(relaxed = true)
        DriverManager.getConnection("jdbc:sqlite::memory:").use { db ->
            fun migrate() = SQLiteMigrations(plugin, db, claimsEnabled = true).migrate()
            migrate()
            db.createStatement().use { stmt ->
                stmt.execute("DROP TABLE claims")
                migrate()
                stmt.execute(
                    "INSERT INTO claims (id,world_id,owner_id,team_id,creation_time,name) " +
                        "VALUES ('land','world','owner','guild','2026-12-24T00:00:00Z','West Farm')"
                )
                stmt.execute("INSERT INTO claim_default_permissions VALUES ('land', 'BUILD')")
                migrate()
                stmt.executeQuery(
                    "SELECT 1 FROM claims c JOIN claim_default_permissions p ON p.claim_id = c.id " +
                        "WHERE c.team_id = 'guild' AND c.name = 'West Farm' AND p.permission = 'BUILD'"
                ).use { assertTrue(it.next()) }
                stmt.executeQuery("SELECT 1 FROM pragma_index_info('idx_claims_team_id') WHERE name = 'team_id'")
                    .use { assertTrue(it.next()) }
            }
        }
    }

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
