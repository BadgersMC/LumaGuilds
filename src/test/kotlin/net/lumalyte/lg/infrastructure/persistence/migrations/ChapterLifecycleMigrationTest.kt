package net.lumalyte.lg.infrastructure.persistence.migrations

import io.mockk.every
import io.mockk.mockk
import net.kyori.adventure.text.logger.slf4j.ComponentLogger
import org.bukkit.Server
import org.bukkit.plugin.PluginManager
import org.bukkit.plugin.java.JavaPlugin
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import java.sql.Connection
import java.sql.DriverManager

class ChapterLifecycleMigrationTest {
    @TempDir
    lateinit var tempDir: Path

    private lateinit var connection: Connection
    private lateinit var plugin: JavaPlugin

    @BeforeEach
    fun setUp() {
        connection = DriverManager.getConnection("jdbc:sqlite:${tempDir.resolve("chapter-lifecycle.db")}")
        connection.createStatement().use { statement ->
            statement.execute("PRAGMA user_version = 29")
            statement.createLegacyGuildsTable()
            statement.execute("CREATE TABLE guild_homes (id TEXT PRIMARY KEY, allowed_ranks TEXT)")
            listOf(
                "members", "relations", "parties", "party_requests", "player_party_preferences",
                "bank_tx", "kills", "audits", "wars", "leaderboards", "guild_invitations",
                "vault_slots", "vault_gold", "vault_transaction_log", "guild_strikes",
                "guild_penalties", "quest_player_placed_blocks", "guild_experience_source_usage",
                "guild_bank_xp_high_water", "membership_history", "guild_gold_operations",
                "guild_gold_withdrawal_usage", "guild_gold_security"
            ).forEach { table ->
                statement.execute("CREATE TABLE $table (id TEXT PRIMARY KEY)")
            }
        }
        val pluginManager = mockk<PluginManager>(relaxed = true)
        val server = mockk<Server> {
            every { getPluginManager() } returns pluginManager
        }
        plugin = mockk(relaxed = true) {
            every { getComponentLogger() } returns mockk<ComponentLogger>(relaxed = true)
            every { getServer() } returns server
        }
    }

    /** Releases the SQLite migration fixture after each scenario. */
    @AfterEach
    fun tearDown() {
        connection.close()
    }
    @Test
    fun `version 30 creates durable chapter lifecycle tables`() {
        SQLiteMigrations(plugin, connection, claimsEnabled = false).migrate()

        assertTrue(tableExists("chapter_lifecycle"))
        assertTrue(tableExists("chapter_standings_archive"))
        assertTrue(tableExists("chapter_backup_evidence"))
        assertTrue(tableExists("chapter_migrations"))
        assertTrue(tableExists("chapter_migration_receipts"))
        assertTrue(tableExists("chapter_rated_pair_guards"))
        assertTrue(tableExists("chapter_rated_war_results"))
        assertTrue(tableExists("war_banners"))
        assertTrue(tableExists("war_notifications"))
        assertTrue(tableExists("player_notification_preferences"))
        assertTrue(tableExists("guild_discord_roles"))
        assertTrue(tableExists("rank_claim_permission_profiles"))
        assertTrue(tableExists("quest_completion_notifications"))
        assertEquals(LegacyAllyHomeRewardSchema.VERSION, databaseVersion())
    }

    @Test
    fun `version 32 repairs a missing war banner table without version rollback`() {
        val migrations = SQLiteMigrations(plugin, connection, claimsEnabled = false)
        migrations.migrate()
        connection.createStatement().use { it.execute("DROP TABLE war_banners") }
        assertFalse(tableExists("war_banners"))
        assertEquals(LegacyAllyHomeRewardSchema.VERSION, databaseVersion())

        migrations.migrate()

        assertTrue(tableExists("war_banners"))
        assertEquals(LegacyAllyHomeRewardSchema.VERSION, databaseVersion())
    }

    @Test
    fun `version 33 repairs a missing war notification table without version rollback`() {
        val migrations = SQLiteMigrations(plugin, connection, claimsEnabled = false)
        migrations.migrate()
        connection.createStatement().use { it.execute("DROP TABLE war_notifications") }
        assertFalse(tableExists("war_notifications"))
        assertEquals(LegacyAllyHomeRewardSchema.VERSION, databaseVersion())

        migrations.migrate()

        assertTrue(tableExists("war_notifications"))
        assertEquals(LegacyAllyHomeRewardSchema.VERSION, databaseVersion())
    }

    @Test
    fun `version 34 repairs missing player notification preferences without version rollback`() {
        val migrations = SQLiteMigrations(plugin, connection, claimsEnabled = false)
        migrations.migrate()
        connection.createStatement().use { it.execute("DROP TABLE player_notification_preferences") }
        assertFalse(tableExists("player_notification_preferences"))
        assertEquals(LegacyAllyHomeRewardSchema.VERSION, databaseVersion())

        migrations.migrate()

        assertTrue(tableExists("player_notification_preferences"))
        assertEquals(LegacyAllyHomeRewardSchema.VERSION, databaseVersion())
    }

    @Test
    fun `version 40 repairs missing rank claim permission profiles without version rollback`() {
        val migrations = SQLiteMigrations(plugin, connection, claimsEnabled = false)
        migrations.migrate()
        connection.createStatement().use { it.execute("DROP TABLE rank_claim_permission_profiles") }
        assertFalse(tableExists("rank_claim_permission_profiles"))
        assertEquals(LegacyAllyHomeRewardSchema.VERSION, databaseVersion())

        migrations.migrate()

        assertTrue(tableExists("rank_claim_permission_profiles"))
        assertEquals(LegacyAllyHomeRewardSchema.VERSION, databaseVersion())
    }

    @Test
    fun `version 41 repairs missing quest completion notifications without version rollback`() {
        val migrations = SQLiteMigrations(plugin, connection, claimsEnabled = false)
        migrations.migrate()
        connection.createStatement().use { it.execute("DROP TABLE quest_completion_notifications") }
        assertFalse(tableExists("quest_completion_notifications"))
        assertEquals(LegacyAllyHomeRewardSchema.VERSION, databaseVersion())

        migrations.migrate()

        assertTrue(tableExists("quest_completion_notifications"))
        assertEquals(LegacyAllyHomeRewardSchema.VERSION, databaseVersion())
    }

    @Test
    fun `version 35 repairs missing guild discord roles without version rollback`() {
        val migrations = SQLiteMigrations(plugin, connection, claimsEnabled = false)
        migrations.migrate()
        connection.createStatement().use { it.execute("DROP TABLE guild_discord_roles") }
        assertFalse(tableExists("guild_discord_roles"))
        assertEquals(LegacyAllyHomeRewardSchema.VERSION, databaseVersion())

        migrations.migrate()

        assertTrue(tableExists("guild_discord_roles"))
        assertEquals(LegacyAllyHomeRewardSchema.VERSION, databaseVersion())
    }

    @Test
    fun `version 42 creates and repairs guild chat rank settings without version rollback`() {
        val migrations = SQLiteMigrations(plugin, connection, claimsEnabled = false)
        migrations.migrate()
        assertTrue(tableExists("guild_chat_rank_settings"))
        assertEquals(LegacyAllyHomeRewardSchema.VERSION, databaseVersion())
        connection.createStatement().use { it.execute("DROP TABLE guild_chat_rank_settings") }
        migrations.migrate()
        assertTrue(tableExists("guild_chat_rank_settings"))
        assertEquals(LegacyAllyHomeRewardSchema.VERSION, databaseVersion())
    }

    /** Verifies version 45 creates and repairs personal invite blocks without version rollback. */
    @Test
    fun inviteBlockSchemaRepair() {
        val migrations = SQLiteMigrations(plugin, connection, claimsEnabled = false)
        migrations.migrate()
        assertTrue(tableExists("player_invite_blocks"))
        assertEquals(LegacyAllyHomeRewardSchema.VERSION, databaseVersion())
        connection.createStatement().use { it.execute("DROP TABLE player_invite_blocks") }
        migrations.migrate()
        assertTrue(tableExists("player_invite_blocks"))
        assertEquals(LegacyAllyHomeRewardSchema.VERSION, databaseVersion())
    }

    @Test
    fun chronicleGoalSchemaIsAdditiveAndRepairsWithoutLosingSavedGoals() {
        val migrations = SQLiteMigrations(plugin, connection, claimsEnabled = false)
        migrations.migrate()
        connection.createStatement().use {
            it.execute("INSERT INTO guild_chronicle_goals VALUES ('guild', 'ally-homes', 7)")
        }
        migrations.migrate()
        connection.createStatement().use { statement ->
            statement.executeQuery("SELECT reward_id, revision FROM guild_chronicle_goals").use {
                assertTrue(it.next()); assertEquals("ally-homes", it.getString(1)); assertEquals(7L, it.getLong(2))
            }
            statement.execute("DROP TABLE guild_chronicle_goals")
        }
        migrations.migrate()
        assertTrue(tableExists("guild_chronicle_goals"))
        assertEquals(LegacyAllyHomeRewardSchema.VERSION, databaseVersion())
    }

    @Test
    fun upstream53KeepsLegacyGrantsWhenForkTablesAreIntroduced() {
        val migrations = SQLiteMigrations(plugin, connection, claimsEnabled = false)
        migrations.migrate()
        val guild = "00000000-0000-0000-0000-000000000053"
        connection.createStatement().use { sql ->
            // Upstream v53 has outposts, home access, vault capacity and the legacy grant.
            // Prestige tombstones and the additional ally-home tables first arrive with the fork.
            sql.execute("INSERT INTO guilds (id, name) VALUES ('$guild', 'Legacy')")
            sql.execute("INSERT INTO guild_legacy_ally_home_rewards VALUES ('$guild')")
            sql.execute("INSERT INTO guild_vault_capacity_unlocks VALUES ('$guild', 45)")
            sql.execute("DROP TABLE guild_prestige_tombstones")
            sql.execute("DROP TABLE ally_home_second_homes")
            sql.execute("DROP TABLE ally_home_visitor_ranks")
            sql.execute("DROP TABLE ally_home_blocked_players")
            sql.execute("DROP TABLE ally_home_outbound_ranks")
            sql.execute("PRAGMA user_version = 53")
        }

        repeat(2) {
            migrations.migrate()
            assertEquals(55, databaseVersion())
            assertTrue(tableExists(PrestigeTombstoneSchema.TABLE))
            assertTrue(tableExists(AllyHomeAccessSchema.SECOND_HOMES))
            connection.createStatement().use { sql ->
                sql.executeQuery(
                    "SELECT v.capacity_slots FROM guild_vault_capacity_unlocks v " +
                        "JOIN guild_legacy_ally_home_rewards r ON r.guild_id = v.guild_id WHERE v.guild_id = '$guild'"
                ).use { rows ->
                    assertTrue(rows.next())
                    assertEquals(45, rows.getInt(1))
                    assertFalse(rows.next())
                }
            }
        }
    }

    private fun tableExists(table: String): Boolean = connection.prepareStatement(
        "SELECT 1 FROM sqlite_master WHERE type = 'table' AND name = ?"
    ).use { statement ->
        statement.setString(1, table)
        statement.executeQuery().use { it.next() }
    }

    private fun databaseVersion(): Int = connection.createStatement().use { statement ->
        statement.executeQuery("PRAGMA user_version").use { results ->
            check(results.next())
            results.getInt(1)
        }
    }
}
