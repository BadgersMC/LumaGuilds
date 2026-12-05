package net.lumalyte.lg.di

import io.mockk.every
import io.mockk.mockk
import net.kyori.adventure.text.logger.slf4j.ComponentLogger
import net.lumalyte.lg.LumaGuilds
import net.lumalyte.lg.infrastructure.persistence.migrations.SQLiteMigrations
import net.lumalyte.lg.infrastructure.vault.VaultLevelCapacity
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.mockbukkit.mockbukkit.MockBukkit
import java.nio.file.Files
import java.nio.file.Path
import java.math.BigInteger
import java.security.MessageDigest
import java.sql.Connection
import java.sql.DriverManager

class GuildSchemaRehearsalTest {
    @TempDir
    lateinit var directory: Path

    @Test
    fun `existing schema rehearsal preserves every stored row`() {
        val source = System.getenv("ES_GUILD_REHEARSAL_DATABASE")
        assumeTrue(!source.isNullOrBlank(), "An offline database snapshot is required")
        val copy = directory.resolve("rehearsal.db")
        Files.copy(Path.of(source!!), copy)
        MockBukkit.mock()
        try {
            val plugin = mockk<LumaGuilds>(relaxed = true)
            every { plugin.getComponentLogger() } returns ComponentLogger.logger("GuildSchemaRehearsal")
            DriverManager.getConnection("jdbc:sqlite:$copy").use { connection ->
                val before = snapshot(connection)
                SQLiteMigrations(plugin, connection).migrate()
                val after = snapshot(connection, before.mapValues { it.value.columns })
                val allAfter = snapshot(connection)
                before.forEach { (table, rows) ->
                    assertEquals(rows, after[table], "Stored rows changed in $table")
                }
                (allAfter.keys - before.keys).forEach { table ->
                    when {
                        table == "guild_homes" && "guilds" in before -> assertLegacyHomesBackfilled(connection)
                        table == "guild_vault_capacity_unlocks" && "guilds" in before -> assertVaultCapacityBackfilled(connection)
                        table == "guild_legacy_ally_home_rewards" -> assertLegacyAllyHomeRewardsBackfilled(connection)
                        table == "guild_bank_quest_revision" -> {
                            assertEquals(1L, allAfter.getValue(table).count, "Bank quest revision must have one bootstrap row")
                            connection.createStatement().use { statement ->
                                statement.executeQuery("SELECT COUNT(*) FROM guild_bank_quest_revision WHERE id = 1 AND revision = 0").use { result ->
                                    result.next()
                                    assertEquals(1L, result.getLong(1), "Unexpected bank quest revision bootstrap value")
                                }
                            }
                        }
                        else -> assertEquals(0L, allAfter.getValue(table).count, "Rehearsal populated new table $table")
                    }
                }
            }
        } finally {
            MockBukkit.unmock()
        }
    }

    private fun assertLegacyAllyHomeRewardsBackfilled(connection: Connection) {
        val expected = """
            SELECT g.id FROM guilds g
            LEFT JOIN ally_home_second_homes h ON h.guild_id = g.id
            LEFT JOIN guild_reward_ownership o ON o.guild_id = g.id AND o.reward_id = 'ally-homes'
            WHERE o.guild_id IS NULL AND (
                (TRIM(g.ally_home_world) <> '' AND g.ally_home_x IS NOT NULL
                    AND g.ally_home_y IS NOT NULL AND g.ally_home_z IS NOT NULL)
                OR TRIM(h.world_id) <> ''
            )
        """.trimIndent()
        fun guilds(sql: String) = connection.createStatement().use { statement ->
            statement.executeQuery(sql).use { rows ->
                buildSet { while (rows.next()) add(rows.getString(1)) }
            }
        }
        assertEquals(guilds(expected), guilds("SELECT guild_id FROM guild_legacy_ally_home_rewards"))
    }

    @Test
    fun `rehearsal compares original columns after schema additions`() {
        DriverManager.getConnection("jdbc:sqlite::memory:").use { connection ->
            connection.createStatement().use { it.execute("CREATE TABLE guilds (id INTEGER, name TEXT)") }
            connection.createStatement().use { it.execute("INSERT INTO guilds VALUES (1, 'Example')") }
            val before = snapshot(connection)
            connection.createStatement().use { it.execute("ALTER TABLE guilds ADD COLUMN status TEXT DEFAULT 'ACTIVE'") }
            assertEquals(before, snapshot(connection, before.mapValues { it.value.columns }))
            connection.createStatement().use { it.execute("UPDATE guilds SET name = 'Changed'") }
            org.junit.jupiter.api.Assertions.assertNotEquals(before, snapshot(connection, before.mapValues { it.value.columns }))
            connection.createStatement().use { it.execute("ALTER TABLE guilds DROP COLUMN name") }
            org.junit.jupiter.api.Assertions.assertThrows(AssertionError::class.java) {
                snapshot(connection, before.mapValues { it.value.columns })
            }
        }
    }

    private fun assertVaultCapacityBackfilled(connection: Connection) {
        var observed = 0L
        connection.createStatement().use { statement ->
            statement.executeQuery("""
                SELECT COALESCE(p.current_level, g.level, 1) AS level,
                       COALESCE(a.prestige_count, 0) AS prestige,
                       v.capacity_slots
                FROM guilds g
                LEFT JOIN guild_progression p ON p.guild_id = g.id
                LEFT JOIN guild_reward_accounts a ON a.guild_id = g.id
                LEFT JOIN guild_vault_capacity_unlocks v ON v.guild_id = g.id
            """.trimIndent()).use { rows ->
                while (rows.next()) {
                    val capacity = rows.getInt("capacity_slots")
                    assertTrue(!rows.wasNull(), "Every existing guild needs a durable vault capacity row")
                    assertTrue(capacity in 9..54 && capacity % 9 == 0, "Invalid vault capacity: $capacity")
                    assertTrue(capacity >= VaultLevelCapacity.slots(rows.getInt("level")))
                    if (rows.getInt("prestige") > 0) assertEquals(54, capacity, "Prestiged guild lost vault rows")
                    observed++
                }
            }
            statement.executeQuery("SELECT COUNT(*) FROM guild_vault_capacity_unlocks").use { rows ->
                rows.next()
                assertEquals(observed, rows.getLong(1), "Unexpected or missing vault capacity grants")
            }
        }
    }

    private fun assertLegacyHomesBackfilled(connection: Connection) {
        val expected = "home_world IS NOT NULL AND home_x IS NOT NULL AND home_y IS NOT NULL AND home_z IS NOT NULL"
        connection.createStatement().use { statement ->
            statement.executeQuery("SELECT COUNT(*) FROM guilds WHERE $expected").use { result ->
                result.next()
                val expectedCount = result.getLong(1)
                connection.createStatement().use { homesStatement ->
                    homesStatement.executeQuery("SELECT COUNT(*) FROM guild_homes").use { homes ->
                        homes.next()
                        assertEquals(expectedCount, homes.getLong(1), "Unexpected number of backfilled guild homes")
                    }
                }
            }
            statement.executeQuery("""
                SELECT COUNT(*) FROM guilds g
                LEFT JOIN guild_homes h ON h.guild_id = g.id AND h.name = 'main'
                WHERE g.home_world IS NOT NULL AND g.home_x IS NOT NULL
                  AND g.home_y IS NOT NULL AND g.home_z IS NOT NULL
                  AND (h.guild_id IS NULL OR h.world_id IS NOT g.home_world
                    OR h.x IS NOT g.home_x OR h.y IS NOT g.home_y OR h.z IS NOT g.home_z)
            """.trimIndent()).use { result ->
                result.next()
                assertEquals(0L, result.getLong(1), "Legacy guild homes were not faithfully backfilled")
            }
        }
    }

    @Test
    fun `legacy home verification catches incorrect backfills`() {
        DriverManager.getConnection("jdbc:sqlite::memory:").use { connection ->
            connection.createStatement().use { statement ->
                statement.execute("CREATE TABLE guilds (id TEXT, home_world TEXT, home_x INTEGER, home_y INTEGER, home_z INTEGER)")
                statement.execute("CREATE TABLE guild_homes (guild_id TEXT, name TEXT, world_id TEXT, x INTEGER, y INTEGER, z INTEGER)")
                statement.execute("INSERT INTO guilds VALUES ('a', 'world', 1, 2, 3), ('b', NULL, NULL, NULL, NULL)")
                statement.execute("INSERT INTO guild_homes VALUES ('a', 'main', 'world', 1, 2, 3)")
            }
            assertLegacyHomesBackfilled(connection)
            connection.createStatement().use { it.execute("UPDATE guild_homes SET x = 9") }
            org.junit.jupiter.api.Assertions.assertThrows(AssertionError::class.java) { assertLegacyHomesBackfilled(connection) }
        }
    }

    @Test
    fun `actual version 19 migration preserves guild rows and backfills homes`() {
        MockBukkit.mock()
        try {
            val plugin = mockk<LumaGuilds>(relaxed = true)
            every { plugin.getComponentLogger() } returns ComponentLogger.logger("GuildSchemaRehearsal")
            DriverManager.getConnection("jdbc:sqlite::memory:").use { connection ->
                connection.createStatement().use { statement ->
                    statement.execute("CREATE TABLE guilds (id TEXT PRIMARY KEY, home_world TEXT, home_x INTEGER, home_y INTEGER, home_z INTEGER)")
                    statement.execute("INSERT INTO guilds VALUES ('a', 'world', 1, 2, 3), ('b', NULL, NULL, NULL, NULL)")
                }
                val before = snapshot(connection)
                val migration = SQLiteMigrations(plugin, connection)
                val v19 = SQLiteMigrations::class.java.getDeclaredMethod("migrateToVersion19")
                v19.isAccessible = true
                v19.invoke(migration)
                assertEquals(before, snapshot(connection, before.mapValues { it.value.columns }))
                assertLegacyHomesBackfilled(connection)
            }
        } finally {
            MockBukkit.unmock()
        }
    }

    private data class TableSnapshot(val columns: List<String>, val count: Long, val sum: BigInteger, val xor: BigInteger)

    private fun snapshot(connection: Connection, projection: Map<String, List<String>>? = null): Map<String, TableSnapshot> {
        val tables = mutableListOf<String>()
        connection.createStatement().use { statement ->
            statement.executeQuery("SELECT name FROM sqlite_master WHERE type='table' ORDER BY name").use { result ->
                while (result.next()) tables.add(result.getString(1))
            }
        }
        if (projection != null) {
            assertEquals(emptySet<String>(), projection.keys - tables.toSet(), "Existing tables disappeared")
        }
        return (projection?.keys ?: tables.toSet()).associateWith { table ->
            val escaped = table.replace("\"", "\"\"")
            val actualColumns = mutableListOf<String>()
            connection.createStatement().use { statement ->
                statement.executeQuery("PRAGMA table_info(\"$escaped\")").use { result ->
                    while (result.next()) actualColumns.add(result.getString("name"))
                }
            }
            val columns = projection?.getValue(table) ?: actualColumns
            assertEquals(emptySet<String>(), columns.toSet() - actualColumns.toSet(), "Existing columns disappeared in $table")
            var count = 0L
            var sum = BigInteger.ZERO
            var xor = BigInteger.ZERO
            val mask = BigInteger.ONE.shiftLeft(256).subtract(BigInteger.ONE)
            val digest = MessageDigest.getInstance("SHA-256")
            connection.createStatement().use { statement ->
                statement.executeQuery("SELECT ${columns.joinToString(", ") { "\"${it.replace("\"", "\"\"")}\"" }} FROM \"$escaped\"").use { result ->
                    while (result.next()) {
                        for (column in 1..result.metaData.columnCount) {
                            val value = result.getBytes(column)
                            digest.update((value?.size ?: -1).toString().toByteArray())
                            digest.update(0.toByte())
                            if (value != null) digest.update(value)
                        }
                        val fingerprint = BigInteger(1, digest.digest())
                        count++
                        sum = sum.add(fingerprint).and(mask)
                        xor = xor.xor(fingerprint)
                    }
                }
            }
            TableSnapshot(columns, count, sum, xor)
        }
    }
}
