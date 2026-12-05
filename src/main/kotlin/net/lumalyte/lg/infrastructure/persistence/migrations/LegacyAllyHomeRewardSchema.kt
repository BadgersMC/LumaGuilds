package net.lumalyte.lg.infrastructure.persistence.migrations

import java.sql.Connection

/** Records the legacy cohort separately from paid rewards and prestige selections. */
internal object LegacyAllyHomeRewardSchema {
    const val VERSION = 53

    fun create(connection: Connection, mariaDb: Boolean) {
        val engine = if (mariaDb) " ENGINE=InnoDB" else ""
        connection.createStatement().use {
            it.executeUpdate(
                """
                    CREATE TABLE IF NOT EXISTS guild_legacy_ally_home_rewards (
                        guild_id VARCHAR(36) PRIMARY KEY
                    )$engine
                """.trimIndent(),
            )
        }
    }

    // UUIDs are ASCII. Compare their bytes across tables with different MariaDB collations.
    fun backfill(connection: Connection): Int {
        // Fresh schemas may get these columns later, when the guild repository initializes.
        if (!hasSavedHomeColumns(connection)) return 0
        val missingReward = if (hasRewardOwnership(connection)) "NOT EXISTS ($OWNED_REWARD)" else "1 = 1"
        return connection.createStatement().use {
            it.executeUpdate(backfillSql(missingReward))
        }
    }

    private fun hasSavedHomeColumns(connection: Connection): Boolean {
        val columns =
            connection.metaData.getColumns(connection.catalog, null, "guilds", null).use { rows ->
                buildSet { while (rows.next()) add(rows.getString("COLUMN_NAME").lowercase()) }
            }
        return columns.containsAll(setOf("ally_home_world", "ally_home_x", "ally_home_y", "ally_home_z"))
    }

    private fun hasRewardOwnership(connection: Connection): Boolean =
        connection.metaData.getTables(
            connection.catalog,
            null,
            "guild_reward_ownership",
            arrayOf("TABLE"),
        ).use { it.next() }

    private const val OWNED_REWARD =
        "SELECT 1 FROM guild_reward_ownership o WHERE HEX(o.guild_id) = HEX(g.id) AND o.reward_id = 'ally-homes'"

    private fun backfillSql(missingReward: String): String =
        """
            INSERT INTO guild_legacy_ally_home_rewards (guild_id)
            SELECT g.id FROM guilds g
            WHERE NULLIF(TRIM(g.ally_home_world), '') IS NOT NULL
                AND g.ally_home_x IS NOT NULL AND g.ally_home_y IS NOT NULL AND g.ally_home_z IS NOT NULL
                AND $missingReward
                AND NOT EXISTS (
                    SELECT 1 FROM guild_legacy_ally_home_rewards r WHERE HEX(r.guild_id) = HEX(g.id)
                )
        """.trimIndent()
}
