package net.lumalyte.lg.infrastructure.persistence.migrations

import net.kyori.adventure.text.Component
import org.bukkit.plugin.java.JavaPlugin
import java.sql.Connection
import java.sql.SQLException

private const val BANNERMAN_MIGRATION_VERSION = 22

/**
 * MariaDB/MySQL migration manager.
 * Handles database schema versioning and migrations for MariaDB.
 */
class MariaDBMigrations(private val plugin: JavaPlugin, private val connection: Connection) {
    private val componentLogger = plugin.getComponentLogger()

    /** Advances the MariaDB schema and ensures the invite-block table exists before recording its version. */
    fun migrate() {
        var migrationSucceeded = false
        try {
            connection.autoCommit = false
            var currentDbVersion = getCurrentDatabaseVersion()
            componentLogger.info(Component.text("Current database schema version: v$currentDbVersion"))

            // Run migrations sequentially
            if (currentDbVersion < 1) {
                migrateToVersion1()
                updateDatabaseVersion(1)
                currentDbVersion = 1
            }
            if (currentDbVersion < 17) {
                migrateToVersion17()
                updateDatabaseVersion(17)
                currentDbVersion = 17
            }
            if (currentDbVersion < 18) {
                migrateToVersion18()
                updateDatabaseVersion(18)
                currentDbVersion = 18
            }
            if (currentDbVersion < 19) {
                migrateToVersion19()
                updateDatabaseVersion(19)
                currentDbVersion = 19
            }
            // v20 (per-home access perms) was historically missing from the MariaDB
            // chain — run it here so a v19/v22 MariaDB DB can't skip straight past it.
            if (currentDbVersion < 20) {
                migrateToVersion20()
                updateDatabaseVersion(20)
                currentDbVersion = 20
            }
            if (currentDbVersion < 21) {
                migrateToVersion21()
                updateDatabaseVersion(21)
                currentDbVersion = 21
            }
            if (currentDbVersion < BANNERMAN_MIGRATION_VERSION) {
                migrateToVersion22()
                updateDatabaseVersion(BANNERMAN_MIGRATION_VERSION)
                currentDbVersion = BANNERMAN_MIGRATION_VERSION
            }
            // v23 (unify guild balances into vault gold) was historically missing from
            // the MariaDB chain — run it here so it can't be permanently skipped.
            if (currentDbVersion < 23) {
                migrateToVersion23()
                updateDatabaseVersion(23)
                currentDbVersion = 23
            }
            if (currentDbVersion < 24) {
                migrateToVersion24()
                updateDatabaseVersion(24)
                currentDbVersion = 24
            }
            if (currentDbVersion < 25) {
                migrateToVersion25()
                updateDatabaseVersion(25)
                currentDbVersion = 25
            }
            if (currentDbVersion < 26) {
                migrateToVersion26()
                updateDatabaseVersion(26)
                currentDbVersion = 26
            }
            if (currentDbVersion < 27) {
                migrateToVersion27()
                updateDatabaseVersion(27)
                currentDbVersion = 27
            }
            if (currentDbVersion < 28) {
                migrateToVersion28()
                updateDatabaseVersion(28)
                currentDbVersion = 28
            }
            if (currentDbVersion < 29) {
                migrateToVersion29()
                updateDatabaseVersion(29)
                currentDbVersion = 29
            }
            if (currentDbVersion < 30) {
                migrateToVersion30()
                updateDatabaseVersion(30)
                currentDbVersion = 30
            }
            if (currentDbVersion < 31) {
                migrateToVersion31()
                updateDatabaseVersion(31)
                currentDbVersion = 31
            }
            if (currentDbVersion < 32) {
                migrateToVersion32()
                updateDatabaseVersion(32)
                currentDbVersion = 32
            }
            if (currentDbVersion < 33) {
                migrateToVersion33()
                updateDatabaseVersion(33)
                currentDbVersion = 33
            }
            if (currentDbVersion < 34) {
                migrateToVersion34()
                updateDatabaseVersion(34)
                currentDbVersion = 34
            }
            if (currentDbVersion < 35) {
                migrateToVersion35()
                updateDatabaseVersion(35)
                currentDbVersion = 35
            }
            if (currentDbVersion < 36) {
                migrateToVersion36()
                updateDatabaseVersion(36)
                currentDbVersion = 36
            }
            if (currentDbVersion < 37) {
                migrateToVersion37()
                updateDatabaseVersion(37)
                currentDbVersion = 37
            }
            if (currentDbVersion < 38) {
                migrateToVersion38()
                updateDatabaseVersion(38)
                currentDbVersion = 38
            }
            if (currentDbVersion < 39) {
                migrateToVersion39()
                updateDatabaseVersion(39)
                currentDbVersion = 39
            }
            if (currentDbVersion < 40) {
                migrateToVersion40()
                updateDatabaseVersion(40)
                currentDbVersion = 40
            }
            if (currentDbVersion < 41) {
                migrateToVersion41()
                updateDatabaseVersion(41)
                currentDbVersion = 41
            }

            if (currentDbVersion < 42) {
                GuildChatRankSettingsSchema.create(connection, mariaDb = true)
                updateDatabaseVersion(42)
                currentDbVersion = 42
            }
            if (currentDbVersion < 43) {
                GuildHomeActivationSchema.create(connection, mariaDb = true)
                GuildHomeActivationSchema.backfillLegacyCredits(connection, mariaDb = true)
                updateDatabaseVersion(43)
                currentDbVersion = 43
            }
            // Additive post-version schemas are idempotently ensured on every startup.
            GuildCosmeticSchema.create(connection, mariaDb = true)
            if (currentDbVersion < 44) {
                // Keep v44 safe for partial/damaged schemas: recreate the historical v24
                // strike table before adding provider-neutral identity and expiration columns.
                if (!tableExists("guild_strikes")) {
                    migrateToVersion24()
                }
                GuildStrikeFeedSchema.migrate(connection)
                updateDatabaseVersion(44)
                currentDbVersion = 44
            }
            InviteBlockSchema.create(connection, mariaDb = true)
            if (currentDbVersion < InviteBlockSchema.VERSION) {
                updateDatabaseVersion(InviteBlockSchema.VERSION)
                currentDbVersion = InviteBlockSchema.VERSION
            }
            connection.commit()

            ChronicleGoalSchema.create(connection, mariaDb = true)
            if (currentDbVersion < ChronicleGoalSchema.VERSION) {
                updateDatabaseVersion(ChronicleGoalSchema.VERSION)
                currentDbVersion = ChronicleGoalSchema.VERSION
            }
            BankDepositXpSchema.create(connection, mariaDb = true)
            if (currentDbVersion < BankDepositXpSchema.VERSION) {
                updateDatabaseVersion(BankDepositXpSchema.VERSION)
                currentDbVersion = BankDepositXpSchema.VERSION
            }
            BankContributionSchema.create(connection, mariaDb = true)
            if (currentDbVersion < BankContributionSchema.VERSION) {
                updateDatabaseVersion(BankContributionSchema.VERSION)
                currentDbVersion = BankContributionSchema.VERSION
            }
            PrestigeTombstoneSchema.create(connection, mariaDb = true)
            if (currentDbVersion < PrestigeTombstoneSchema.VERSION) {
                updateDatabaseVersion(PrestigeTombstoneSchema.VERSION)
                currentDbVersion = PrestigeTombstoneSchema.VERSION
            }
            AllyHomeAccessSchema.create(connection, mariaDb = true)
            if (currentDbVersion < AllyHomeAccessSchema.VERSION) {
                updateDatabaseVersion(AllyHomeAccessSchema.VERSION)
                currentDbVersion = AllyHomeAccessSchema.VERSION
            }
            VaultCapacityUnlockSchema.create(connection, mariaDb = true, backfill = currentDbVersion < VaultCapacityUnlockSchema.VERSION)
            if (currentDbVersion < VaultCapacityUnlockSchema.VERSION) {
                updateDatabaseVersion(VaultCapacityUnlockSchema.VERSION)
                currentDbVersion = VaultCapacityUnlockSchema.VERSION
            }
            // Upstream's v50/v51, renumbered: this fork already used 50 to 52 for its own tables.
            OutpostAcquisitionSchema.create(connection, mariaDb = true)
            if (currentDbVersion < OutpostAcquisitionSchema.VERSION) {
                updateDatabaseVersion(OutpostAcquisitionSchema.VERSION)
                currentDbVersion = OutpostAcquisitionSchema.VERSION
            }
            GuildHomeAccessGrantSchema.create(connection, mariaDb = true)
            if (currentDbVersion < GuildHomeAccessGrantSchema.VERSION) {
                updateDatabaseVersion(GuildHomeAccessGrantSchema.VERSION)
                currentDbVersion = GuildHomeAccessGrantSchema.VERSION
            }
            ensureXpReceiptPrecision()
            GuildDescriptionSchema.ensure(connection)
            RelationsSchemaRepair.ensure(connection)
            LegacyAllyHomeRewardSchema.create(connection, mariaDb = true)
            val legacyAllyHomeGrants = if (currentDbVersion < LegacyAllyHomeRewardSchema.VERSION) {
                LegacyAllyHomeRewardSchema.backfill(connection).also {
                    updateDatabaseVersion(LegacyAllyHomeRewardSchema.VERSION)
                }
            } else null
            connection.commit()
            legacyAllyHomeGrants?.let { plugin.logger.info("Granted Ally Homes to $it eligible legacy guild(s).") }
            val finalVersion = getCurrentDatabaseVersion()
            componentLogger.info(Component.text("✓ Database migrations completed (v$finalVersion)"))
            migrationSucceeded = true
        } catch (e: SQLException) {
            plugin.logger.severe("Database migration failed: ${e.message}")
            e.printStackTrace()
            try {
                connection.rollback()
                componentLogger.warn(Component.text("Database migration transaction rolled back"))
            } catch (rb: SQLException) {
                plugin.logger.severe("Failed to rollback database migration: ${rb.message}")
            }
            // MariaDB DDL can auto-commit: rollback cannot guarantee restoration.
            // Fail startup immediately instead of advertising an initialized schema.
            throw SQLException("MariaDB schema migration failed; startup aborted", e)
        } finally {
            // Do not accidentally commit when rollback itself failed.
            // The caller closes the failed connection instead.
            if (migrationSucceeded) connection.autoCommit = true
        }
    }

    /**
     * Opening payout proofs compare receipt times to millisecond event boundaries. Widen only the original
     * DATETIME(0) definition. Existing seconds remain intact, and epoch ledgers and higher precision are untouched.
     * This one-time ALTER may rebuild and lock the ledger. Rehearse on a production-sized copy before rollout.
     */
    private fun ensureXpReceiptPrecision() {
        val legacy = """
            SELECT 1 FROM information_schema.COLUMNS
            WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'experience_transactions' AND COLUMN_NAME = 'timestamp'
              AND DATA_TYPE = 'datetime' AND DATETIME_PRECISION = 0
              AND IS_NULLABLE = 'NO' AND COLUMN_DEFAULT IS NULL AND EXTRA = '' AND COLUMN_COMMENT = ''
        """.trimIndent()
        connection.createStatement().use { statement ->
            if (statement.executeQuery(legacy).use { it.next() }) {
                statement.execute("ALTER TABLE experience_transactions MODIFY COLUMN timestamp DATETIME(3) NOT NULL")
            }
        }
    }

    private fun getCurrentDatabaseVersion(): Int {
        // MariaDB doesn't have PRAGMA, so we use a version table
        connection.createStatement().use { stmt ->
            // Create version table if it doesn't exist
            stmt.execute("""
                CREATE TABLE IF NOT EXISTS schema_version (
                    version INT PRIMARY KEY
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
            """.trimIndent())

            stmt.executeQuery("SELECT version FROM schema_version LIMIT 1").use { rs ->
                return if (rs.next()) rs.getInt(1) else 0
            }
        }
    }

    private fun updateDatabaseVersion(version: Int) {
        connection.createStatement().use { stmt ->
            stmt.execute("DELETE FROM schema_version")
            stmt.execute("INSERT INTO schema_version (version) VALUES ($version)")
        }
    }

    /**
     * Initial migration - creates all tables for fresh installations.
     */
    private fun migrateToVersion1() {
        val sqlCommands = mutableListOf<String>()

        // Guilds table
        sqlCommands.add("""
            CREATE TABLE IF NOT EXISTS guilds (
                id VARCHAR(36) PRIMARY KEY,
                name VARCHAR(255) NOT NULL UNIQUE,
                banner TEXT,
                emoji TEXT,
                tag TEXT,
                home_world VARCHAR(255),
                home_x INT,
                home_y INT,
                home_z INT,
                level INT NOT NULL DEFAULT 1,
                bank_balance INT NOT NULL DEFAULT 0,
                mode VARCHAR(20) NOT NULL DEFAULT 'Hostile',
                mode_changed_at DATETIME,
                created_at DATETIME NOT NULL,
                is_open BOOLEAN NOT NULL DEFAULT FALSE,
                join_fee_enabled BOOLEAN NOT NULL DEFAULT FALSE,
                join_fee_amount INT NOT NULL DEFAULT 0,
                INDEX idx_guilds_name (name),
                INDEX idx_guilds_mode (mode),
                INDEX idx_guilds_is_open (is_open),
                INDEX idx_guilds_join_fee_enabled (join_fee_enabled)
            ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
        """.trimIndent())

        // Ranks table
        sqlCommands.add("""
            CREATE TABLE IF NOT EXISTS ranks (
                id VARCHAR(36) PRIMARY KEY,
                guild_id VARCHAR(36) NOT NULL,
                name VARCHAR(255) NOT NULL,
                priority INT NOT NULL DEFAULT 0,
                permissions TEXT,
                icon TEXT,
                FOREIGN KEY (guild_id) REFERENCES guilds(id) ON DELETE CASCADE,
                INDEX idx_ranks_guild_id (guild_id),
                INDEX idx_ranks_priority (priority)
            ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
        """.trimIndent())

        // Members table
        sqlCommands.add("""
            CREATE TABLE IF NOT EXISTS members (
                player_id VARCHAR(36) NOT NULL,
                guild_id VARCHAR(36) NOT NULL,
                rank_id VARCHAR(36) NOT NULL,
                joined_at DATETIME NOT NULL,
                PRIMARY KEY (player_id, guild_id),
                FOREIGN KEY (guild_id) REFERENCES guilds(id) ON DELETE CASCADE,
                FOREIGN KEY (rank_id) REFERENCES ranks(id) ON DELETE CASCADE,
                INDEX idx_members_guild_id (guild_id),
                INDEX idx_members_player_id (player_id)
            ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
        """.trimIndent())

        // Guild invitations table
        sqlCommands.add("""
            CREATE TABLE IF NOT EXISTS guild_invitations (
                guild_id VARCHAR(36) NOT NULL,
                guild_name VARCHAR(255) NOT NULL,
                invited_player_id VARCHAR(36) NOT NULL,
                inviter_player_id VARCHAR(36) NOT NULL,
                inviter_name VARCHAR(255) NOT NULL,
                timestamp DATETIME NOT NULL,
                PRIMARY KEY (invited_player_id, guild_id),
                FOREIGN KEY (guild_id) REFERENCES guilds(id) ON DELETE CASCADE,
                INDEX idx_guild_invitations_guild_id (guild_id),
                INDEX idx_guild_invitations_invited_player_id (invited_player_id),
                INDEX idx_guild_invitations_timestamp (timestamp)
            ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
        """.trimIndent())

        // Relations table (alliances, wars, etc.)
        sqlCommands.add("""
            CREATE TABLE IF NOT EXISTS relations (
                guild_id VARCHAR(36) NOT NULL,
                target_guild_id VARCHAR(36) NOT NULL,
                relation_type VARCHAR(20) NOT NULL,
                created_at DATETIME NOT NULL,
                PRIMARY KEY (guild_id, target_guild_id),
                FOREIGN KEY (guild_id) REFERENCES guilds(id) ON DELETE CASCADE,
                FOREIGN KEY (target_guild_id) REFERENCES guilds(id) ON DELETE CASCADE,
                INDEX idx_relations_guild_id (guild_id),
                INDEX idx_relations_type (relation_type)
            ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
        """.trimIndent())

        // Bank transactions table
        sqlCommands.add("""
            CREATE TABLE IF NOT EXISTS bank_tx (
                id VARCHAR(36) PRIMARY KEY,
                guild_id VARCHAR(36) NOT NULL,
                actor_id VARCHAR(36) NOT NULL,
                type VARCHAR(20) NOT NULL,
                amount INT NOT NULL,
                fee INT NOT NULL DEFAULT 0,
                created_at DATETIME NOT NULL,
                FOREIGN KEY (guild_id) REFERENCES guilds(id) ON DELETE CASCADE,
                INDEX idx_bank_tx_guild_id (guild_id)
            ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
        """.trimIndent())

        // Kills table
        sqlCommands.add("""
            CREATE TABLE IF NOT EXISTS kills (
                id VARCHAR(36) PRIMARY KEY,
                killer_id VARCHAR(36) NOT NULL,
                victim_id VARCHAR(36) NOT NULL,
                killer_guild_id VARCHAR(36),
                victim_guild_id VARCHAR(36),
                timestamp DATETIME NOT NULL,
                weapon VARCHAR(255),
                location_world VARCHAR(255),
                location_x DOUBLE,
                location_y DOUBLE,
                location_z DOUBLE,
                INDEX idx_kills_timestamp (timestamp),
                INDEX idx_kills_killer_guild_id (killer_guild_id),
                INDEX idx_kills_victim_guild_id (victim_guild_id),
                INDEX idx_kills_killer_id (killer_id),
                INDEX idx_kills_victim_id (victim_id)
            ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
        """.trimIndent())

        // Wars table
        sqlCommands.add("""
            CREATE TABLE IF NOT EXISTS wars (
                id VARCHAR(36) PRIMARY KEY,
                guild_a VARCHAR(36) NOT NULL,
                guild_b VARCHAR(36) NOT NULL,
                state VARCHAR(20) NOT NULL,
                started_at DATETIME,
                ended_at DATETIME,
                result VARCHAR(20),
                stats TEXT,
                created_at DATETIME NOT NULL,
                FOREIGN KEY (guild_a) REFERENCES guilds(id) ON DELETE CASCADE,
                FOREIGN KEY (guild_b) REFERENCES guilds(id) ON DELETE CASCADE,
                INDEX idx_wars_guild_a (guild_a),
                INDEX idx_wars_guild_b (guild_b),
                INDEX idx_wars_state (state)
            ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
        """.trimIndent())

        // Leaderboards table
        sqlCommands.add("""
            CREATE TABLE IF NOT EXISTS leaderboards (
                id VARCHAR(36) PRIMARY KEY,
                type VARCHAR(20) NOT NULL,
                period_start DATETIME NOT NULL,
                period_end DATETIME NOT NULL,
                data TEXT NOT NULL,
                created_at DATETIME NOT NULL
            ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
        """.trimIndent())

        // Parties table
        sqlCommands.add("""
            CREATE TABLE IF NOT EXISTS parties (
                id VARCHAR(36) PRIMARY KEY,
                name VARCHAR(255),
                guild_ids TEXT NOT NULL,
                leader_id VARCHAR(36) NOT NULL,
                status VARCHAR(20) NOT NULL,
                created_at DATETIME NOT NULL,
                expires_at DATETIME,
                restricted_roles TEXT,
                INDEX idx_parties_leader_id (leader_id)
            ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
        """.trimIndent())

        // Player party preferences table
        sqlCommands.add("""
            CREATE TABLE IF NOT EXISTS player_party_preferences (
                player_id VARCHAR(36) PRIMARY KEY,
                party_id VARCHAR(36) NOT NULL,
                set_at DATETIME NOT NULL
            ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
        """.trimIndent())

        // Guild progression table
        sqlCommands.add("""
            CREATE TABLE IF NOT EXISTS guild_progression (
                guild_id VARCHAR(36) PRIMARY KEY,
                total_experience BIGINT NOT NULL DEFAULT 0,
                current_level INT NOT NULL DEFAULT 1,
                experience_this_level BIGINT NOT NULL DEFAULT 0,
                experience_for_next_level BIGINT NOT NULL DEFAULT 800,
                last_level_up DATETIME,
                total_level_ups INT NOT NULL DEFAULT 0,
                unlocked_perks TEXT NOT NULL DEFAULT '',
                created_at DATETIME NOT NULL,
                last_updated DATETIME NOT NULL,
                FOREIGN KEY (guild_id) REFERENCES guilds(id) ON DELETE CASCADE,
                INDEX idx_guild_progression_level (current_level)
            ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
        """.trimIndent())

        // Experience transactions table
        sqlCommands.add("""
            CREATE TABLE IF NOT EXISTS experience_transactions (
                id VARCHAR(36) PRIMARY KEY,
                guild_id VARCHAR(36) NOT NULL,
                amount INT NOT NULL,
                source VARCHAR(255) NOT NULL,
                description TEXT,
                actor_id VARCHAR(36),
                timestamp DATETIME(3) NOT NULL,
                FOREIGN KEY (guild_id) REFERENCES guilds(id) ON DELETE CASCADE,
                INDEX idx_experience_transactions_guild_id (guild_id),
                INDEX idx_experience_transactions_timestamp (timestamp),
                INDEX idx_experience_transactions_source (source)
            ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
        """.trimIndent())

        sqlCommands.add("""
            CREATE TABLE IF NOT EXISTS guild_experience_source_usage (
                guild_id VARCHAR(36) NOT NULL,
                source_pool VARCHAR(64) NOT NULL,
                period_start BIGINT NOT NULL,
                period_end BIGINT NOT NULL,
                awarded_xp INT NOT NULL DEFAULT 0,
                PRIMARY KEY (guild_id, source_pool, period_start),
                FOREIGN KEY (guild_id) REFERENCES guilds(id) ON DELETE CASCADE,
                INDEX idx_guild_xp_usage_period_end (period_end)
            ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
        """.trimIndent())

        // Guild activity metrics table
        sqlCommands.add("""
            CREATE TABLE IF NOT EXISTS guild_activity_metrics (
                guild_id VARCHAR(36) PRIMARY KEY,
                member_count INT NOT NULL DEFAULT 0,
                active_members INT NOT NULL DEFAULT 0,
                claims_owned INT NOT NULL DEFAULT 0,
                claims_created_this_week INT NOT NULL DEFAULT 0,
                kills_this_week INT NOT NULL DEFAULT 0,
                deaths_this_week INT NOT NULL DEFAULT 0,
                bank_deposits_this_week INT NOT NULL DEFAULT 0,
                relations_formed INT NOT NULL DEFAULT 0,
                wars_participated INT NOT NULL DEFAULT 0,
                last_updated DATETIME NOT NULL,
                FOREIGN KEY (guild_id) REFERENCES guilds(id) ON DELETE CASCADE,
                INDEX idx_guild_activity_metrics_member_count (member_count)
            ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
        """.trimIndent())

        // Audits table
        sqlCommands.add("""
            CREATE TABLE IF NOT EXISTS audits (
                id VARCHAR(36) PRIMARY KEY,
                time DATETIME NOT NULL,
                actor_id VARCHAR(36) NOT NULL,
                guild_id VARCHAR(36),
                action VARCHAR(255) NOT NULL,
                details TEXT,
                FOREIGN KEY (guild_id) REFERENCES guilds(id) ON DELETE SET NULL,
                INDEX idx_audits_guild_id (guild_id),
                INDEX idx_audits_time (time)
            ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
        """.trimIndent())

        // Guild vault items table (for physical vault chest inventories)
        sqlCommands.add("""
            CREATE TABLE IF NOT EXISTS guild_vault_items (
                id INT AUTO_INCREMENT PRIMARY KEY,
                guild_id VARCHAR(36) NOT NULL,
                slot_index INT NOT NULL,
                item_data TEXT NOT NULL,
                UNIQUE KEY unique_guild_slot (guild_id, slot_index),
                FOREIGN KEY (guild_id) REFERENCES guilds(id) ON DELETE CASCADE,
                INDEX idx_vault_guild_id (guild_id)
            ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
        """.trimIndent())

        // Claims tables (if claims are enabled)
        sqlCommands.add("""
            CREATE TABLE IF NOT EXISTS claims (
                id VARCHAR(36) PRIMARY KEY,
                world_id VARCHAR(255),
                owner_id VARCHAR(36),
                team_id VARCHAR(36),
                creation_time DATETIME,
                name VARCHAR(255),
                description TEXT,
                position_x INT,
                position_y INT,
                position_z INT,
                icon VARCHAR(255),
                INDEX idx_claims_owner_id (owner_id),
                INDEX idx_claims_team_id (team_id)
            ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
        """.trimIndent())

        sqlCommands.add("""
            CREATE TABLE IF NOT EXISTS claim_partitions (
                id VARCHAR(36) PRIMARY KEY,
                claim_id VARCHAR(36),
                lower_position_x INT,
                lower_position_z INT,
                upper_position_x INT,
                upper_position_z INT,
                FOREIGN KEY (claim_id) REFERENCES claims(id) ON DELETE CASCADE,
                INDEX idx_partitions_claim_id (claim_id)
            ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
        """.trimIndent())

        sqlCommands.add("""
            CREATE TABLE IF NOT EXISTS claim_default_permissions (
                claim_id VARCHAR(36),
                permission VARCHAR(255),
                FOREIGN KEY (claim_id) REFERENCES claims(id) ON DELETE CASCADE,
                UNIQUE KEY unique_claim_permission (claim_id, permission)
            ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
        """.trimIndent())

        sqlCommands.add("""
            CREATE TABLE IF NOT EXISTS claim_flags (
                claim_id VARCHAR(36),
                flag VARCHAR(255),
                FOREIGN KEY (claim_id) REFERENCES claims(id) ON DELETE CASCADE,
                UNIQUE KEY unique_claim_flag (claim_id, flag)
            ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
        """.trimIndent())

        sqlCommands.add("""
            CREATE TABLE IF NOT EXISTS claim_player_permissions (
                claim_id VARCHAR(36),
                player_id VARCHAR(36),
                permission VARCHAR(255),
                FOREIGN KEY (claim_id) REFERENCES claims(id) ON DELETE CASCADE,
                UNIQUE KEY unique_claim_player_permission (claim_id, player_id, permission),
                INDEX idx_player_permissions_player_id (player_id)
            ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
        """.trimIndent())

        if (sqlCommands.isNotEmpty()) {
            executeMigrationCommands(sqlCommands)
        }
    }

    private fun executeMigrationCommands(commands: List<String>) {
        commands.forEach { sql ->
            executeSql(sql)
        }
    }

    private fun executeSql(sql: String) {
        try {
            connection.createStatement().use { stmt ->
                stmt.execute(sql)
            }
        } catch (e: SQLException) {
            plugin.logger.severe("Failed to execute SQL: $sql")
            throw e
        }
    }

    private fun tableExists(tableName: String): Boolean {
        val sql = """
            SELECT COUNT(*) FROM information_schema.tables
            WHERE table_schema = DATABASE()
            AND table_name = ?
        """.trimIndent()

        connection.prepareStatement(sql).use { stmt ->
            stmt.setString(1, tableName)
            stmt.executeQuery().use { rs ->
                return rs.next() && rs.getInt(1) > 0
            }
        }
    }

    private fun migrateToVersion17() {
        componentLogger.info(Component.text("Migrating to version 17: Fixing party names with spaces..."))

        // Replace spaces with underscores in all party names
        val updatePartyNames = """
            UPDATE parties
            SET name = REPLACE(name, ' ', '_')
            WHERE name LIKE '% %'
        """.trimIndent()

        connection.createStatement().use { statement ->
            val rowsAffected = statement.executeUpdate(updatePartyNames)
            if (rowsAffected > 0) {
                componentLogger.info(Component.text("✓ Fixed $rowsAffected party names by replacing spaces with underscores"))
            } else {
                componentLogger.info(Component.text("✓ No party names needed repair (migration v17)"))
            }
        }
    }

    private fun migrateToVersion18() {
        componentLogger.info(Component.text("Migrating to version 18: Adding shop permissions to Owner ranks..."))

        val shopPermissions = listOf("ACCESS_SHOP_CHESTS", "EDIT_SHOP_STOCK", "MODIFY_SHOP_PRICES")

        connection.createStatement().use { statement ->
            // Get all Owner ranks
            val rs = statement.executeQuery("SELECT id, permissions FROM ranks WHERE name = 'Owner'")
            var ranksUpdated = 0

            while (rs.next()) {
                val rankId = rs.getString("id")
                val currentPermissions = rs.getString("permissions") ?: ""
                val permissionsList = if (currentPermissions.isNotBlank()) {
                    currentPermissions.split(",").toMutableSet()
                } else {
                    mutableSetOf()
                }

                // Add missing shop permissions
                var permissionsAdded = false
                for (perm in shopPermissions) {
                    if (!permissionsList.contains(perm)) {
                        permissionsList.add(perm)
                        permissionsAdded = true
                    }
                }

                // Update rank if permissions were added
                if (permissionsAdded) {
                    val updatedPermissions = permissionsList.joinToString(",")
                    val updateStmt = connection.prepareStatement("UPDATE ranks SET permissions = ? WHERE id = ?")
                    updateStmt.setString(1, updatedPermissions)
                    updateStmt.setString(2, rankId)
                    updateStmt.executeUpdate()
                    updateStmt.close()
                    ranksUpdated++
                }
            }

            rs.close()

            if (ranksUpdated > 0) {
                componentLogger.info(Component.text("✓ Added shop permissions to $ranksUpdated Owner ranks"))
            } else {
                componentLogger.info(Component.text("✓ All Owner ranks already have shop permissions (migration v18)"))
            }
        }
    }

    /**
     * Migration from version 18 to version 19.
     *
     * Introduces the `guild_homes` table so guilds can persist multiple named homes,
     * not just the single home stored in `guilds.home_*` columns. Backfills the new
     * table from existing legacy columns as the home named "main". See SQLiteMigrations
     * for the full bug history.
     */
    private fun migrateToVersion19() {
        componentLogger.info(Component.text("Migrating to version 19: Adding guild_homes table for multiple named homes..."))

        connection.createStatement().use { stmt ->
            stmt.execute("""
                CREATE TABLE IF NOT EXISTS guild_homes (
                    guild_id VARCHAR(36) NOT NULL,
                    name VARCHAR(64) NOT NULL,
                    world_id VARCHAR(36) NOT NULL,
                    x INT NOT NULL,
                    y INT NOT NULL,
                    z INT NOT NULL,
                    PRIMARY KEY (guild_id, name),
                    FOREIGN KEY (guild_id) REFERENCES guilds(id) ON DELETE CASCADE,
                    INDEX idx_guild_homes_guild_id (guild_id)
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
            """.trimIndent())

            val rows = stmt.executeUpdate("""
                INSERT IGNORE INTO guild_homes (guild_id, name, world_id, x, y, z)
                SELECT id, 'main', home_world, home_x, home_y, home_z
                FROM guilds
                WHERE home_world IS NOT NULL
                  AND home_x IS NOT NULL
                  AND home_y IS NOT NULL
                  AND home_z IS NOT NULL
            """.trimIndent())
            componentLogger.info(Component.text("✓ guild_homes table created; backfilled $rows existing 'main' homes"))
        }
    }

    /**
     * Migration to version 21.
     * Sanitizes existing guild names to match the runtime validator: strips
     * color codes (e.g. `&r`) and any character outside [A-Za-z0-9 ].
     */
    private fun migrateToVersion21() {
        componentLogger.info(Component.text("Migrating to version 21: sanitize guild names..."))
        GuildNameSanitizer.sanitizeAll(connection, componentLogger)
    }

    private fun migrateToVersion22() {
        componentLogger.info(
            Component.text(
                "Migrating to version 22: Adding bannerman_enabled column to guilds table...",
            ),
        )

        connection.createStatement().use { stmt ->
            val hasColumn = connection.prepareStatement(
                """
                    SELECT COUNT(*)
                    FROM information_schema.columns
                    WHERE table_schema = DATABASE()
                      AND table_name = 'guilds'
                      AND column_name = 'bannerman_enabled'
                """.trimIndent(),
            ).use { ps ->
                ps.executeQuery().use { rs -> rs.next() && rs.getInt(1) > 0 }
            }
            if (!hasColumn) {
                stmt.execute(
                    "ALTER TABLE guilds ADD COLUMN bannerman_enabled TINYINT(1) NOT NULL DEFAULT 0",
                )
            }
            componentLogger.info(
                Component.text(
                    "✓ Added bannerman_enabled column to guilds table (migration v22)",
                ),
            )
        }
    }

    /**
     * Migration to version 20.
     * Per-home access perms: adds `allowed_ranks` to guild_homes and
     * `ally_home_allowed_guilds` to guilds, backfills both from existing data,
     * and grants USE_ALLY_HOMES to all ranks. Ported from SQLiteMigrations v20
     * (was historically missing from the MariaDB chain).
     */
    private fun migrateToVersion20() {
        componentLogger.info(Component.text("Migrating to version 20: per-home access perms..."))

        connection.createStatement().use { stmt ->
            if (!columnExists("guild_homes", "allowed_ranks")) {
                stmt.execute("ALTER TABLE guild_homes ADD COLUMN allowed_ranks TEXT")
            }
            if (!columnExists("guilds", "ally_home_allowed_guilds")) {
                stmt.execute("ALTER TABLE guilds ADD COLUMN ally_home_allowed_guilds TEXT")
            }
        }

        // Backfill allowed_ranks from the ranks table (GROUP_CONCAT is portable).
        connection.prepareStatement(
            "UPDATE guild_homes SET allowed_ranks = ? WHERE guild_id = ? AND allowed_ranks IS NULL",
        ).use { ps ->
            connection.createStatement().use { stmt ->
                stmt.executeQuery(
                    "SELECT r.guild_id, GROUP_CONCAT(r.id, ',') AS rank_csv " +
                        "FROM ranks r " +
                        "WHERE r.guild_id IN (SELECT DISTINCT guild_id FROM guild_homes WHERE allowed_ranks IS NULL) " +
                        "GROUP BY r.guild_id",
                ).use { rs ->
                    while (rs.next()) {
                        ps.setString(1, rs.getString("rank_csv") ?: "")
                        ps.setString(2, rs.getString("guild_id"))
                        ps.addBatch()
                    }
                }
            }
            ps.executeBatch()
        }

        // Backfill ally_home_allowed_guilds from active alliances. Guarded: an old
        // MariaDB relations schema used guild_id/target_guild_id/relation_type
        // instead of the runtime repo's guild_a/guild_b/type/status — skip the
        // backfill (not schema-critical) rather than crash on a missing column.
        val alliesByGuild = mutableMapOf<String, MutableSet<String>>()
        if (columnExists("relations", "guild_a")) {
            connection.createStatement().use { stmt ->
                stmt.executeQuery(
                    "SELECT guild_a, guild_b FROM relations WHERE type = 'ALLY' AND status = 'ACTIVE'",
                ).use { rs ->
                    while (rs.next()) {
                        val a = rs.getString("guild_a")
                        val b = rs.getString("guild_b")
                        alliesByGuild.getOrPut(a) { mutableSetOf() }.add(b)
                        alliesByGuild.getOrPut(b) { mutableSetOf() }.add(a)
                    }
                }
            }
        }
        connection.prepareStatement(
            "UPDATE guilds SET ally_home_allowed_guilds = ? WHERE id = ?",
        ).use { ps ->
            for ((gid, allies) in alliesByGuild) {
                ps.setString(1, allies.joinToString(","))
                ps.setString(2, gid)
                ps.addBatch()
            }
            ps.executeBatch()
        }

        // Grant USE_ALLY_HOMES to every rank that doesn't have it yet.
        connection.prepareStatement("UPDATE ranks SET permissions = ? WHERE id = ?").use { ps ->
            connection.createStatement().use { stmt ->
                stmt.executeQuery("SELECT id, permissions FROM ranks").use { rs ->
                    while (rs.next()) {
                        val id = rs.getString("id")
                        val perms = rs.getString("permissions").orEmpty()
                        val parts = perms.split(",").filter { it.isNotBlank() }.toMutableSet()
                        if (parts.add("USE_ALLY_HOMES")) {
                            ps.setString(1, parts.joinToString(","))
                            ps.setString(2, id)
                            ps.addBatch()
                        }
                    }
                }
            }
            ps.executeBatch()
        }
        componentLogger.info(Component.text("✓ Migration v20 complete: per-home access perms"))
    }

    /**
     * Migration to version 23.
     * Unifies the three historical guild-balance stores into vault_gold as the
     * single source of truth. MariaDB port of GuildBalanceConsolidator
     * (which is SQLite-only due to `ON CONFLICT`/sqlite_master).
     */
    private fun migrateToVersion23() {
        componentLogger.info(
            Component.text("Migrating to version 23: consolidating guild balances into unified vault gold..."),
        )

        if (!tableExists("vault_gold") || !tableExists("guilds")) {
            componentLogger.info(Component.text("  Skipping balance consolidation (required tables not present yet)"))
            return
        }

        val now = System.currentTimeMillis()

        // Store A: ledger sum per guild.
        val ledger = HashMap<String, Int>()
        if (tableExists("bank_transactions")) {
            connection.createStatement().use { stmt ->
                stmt.executeQuery(
                    "SELECT guild_id, COALESCE(SUM(CASE WHEN type='DEPOSIT' THEN amount ELSE -amount - fee END), 0) AS bal " +
                        "FROM bank_transactions GROUP BY guild_id",
                ).use { rs ->
                    while (rs.next()) ledger[rs.getString("guild_id")] = rs.getInt("bal")
                }
            }
        }

        // Store B: existing vault gold balances.
        val vaultB = HashMap<String, Int>()
        connection.createStatement().use { stmt ->
            stmt.executeQuery("SELECT guild_id, balance FROM vault_gold").use { rs ->
                while (rs.next()) vaultB[rs.getString("guild_id")] = rs.getInt("balance")
            }
        }

        val folds = ArrayList<Triple<String, Int, Int>>() // (guildId, oldVault, newVault)
        connection.createStatement().use { stmt ->
            stmt.executeQuery("SELECT id, bank_balance FROM guilds").use { rs ->
                while (rs.next()) {
                    val id = rs.getString("id")
                    val legacy = rs.getInt("bank_balance")
                    val a = ledger[id] ?: 0
                    val oldVault = vaultB[id] ?: 0
                    val newVault = maxOf(0, oldVault + a + legacy)
                    if (a != 0 || legacy != 0) folds.add(Triple(id, oldVault, newVault))
                }
            }
        }

        if (folds.isNotEmpty()) {
            val upsert = "INSERT INTO vault_gold (guild_id, balance, last_modified) VALUES (?, ?, ?) " +
                "ON DUPLICATE KEY UPDATE balance = VALUES(balance), last_modified = VALUES(last_modified)"
            connection.prepareStatement(upsert).use { ps ->
                for ((gid, _, newVault) in folds) {
                    ps.setString(1, gid)
                    ps.setInt(2, newVault)
                    ps.setLong(3, now)
                    ps.addBatch()
                }
                ps.executeBatch()
            }
        }

        // Zero the legacy column so it can't be mistaken for a live balance.
        val zeroed = connection.createStatement().use { st ->
            st.executeUpdate("UPDATE guilds SET bank_balance = 0 WHERE bank_balance <> 0")
        }
        componentLogger.info(
            Component.text("✓ Migration v23 complete: folded ${folds.size} guild balance(s), zeroed $zeroed legacy row(s)"),
        )
    }

    private fun columnExists(table: String, column: String): Boolean {
        return connection.prepareStatement(
            """
                SELECT COUNT(*)
                FROM information_schema.columns
                WHERE table_schema = DATABASE()
                  AND table_name = '$table'
                  AND column_name = '$column'
            """.trimIndent(),
        ).use { ps ->
            ps.executeQuery().use { rs -> rs.next() && rs.getInt(1) > 0 }
        }
    }

    /**
     * Migration to version 24.
     * Adds the guild_strikes table for the Guild Strikes feature (LiteBans
     * punishments attributed to guilds).
     */
    private fun migrateToVersion24() {
        componentLogger.info(
            Component.text("Migrating to version 24: adding guild_strikes table..."),
        )

        connection.createStatement().use { stmt ->
            stmt.execute(
                """
                CREATE TABLE IF NOT EXISTS guild_strikes (
                    id BIGINT AUTO_INCREMENT PRIMARY KEY,
                    guild_id VARCHAR(36) NOT NULL,
                    player_uuid VARCHAR(36) NOT NULL,
                    player_name VARCHAR(64),
                    punishment_type VARCHAR(16) NOT NULL,
                    reason VARCHAR(2048),
                    executor_name VARCHAR(128),
                    issued_at BIGINT NOT NULL,
                    litebans_entry_id BIGINT,
                    active TINYINT(1) NOT NULL DEFAULT 1,
                    INDEX idx_guild_strikes_guild (guild_id),
                    UNIQUE INDEX idx_guild_strikes_entry (punishment_type, litebans_entry_id)
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
                """.trimIndent(),
            )
        }
        componentLogger.info(
            Component.text("✓ Added guild_strikes table (migration v24)"),
        )
    }

    /**
     * Migration to version 25.
     * Adds the guild_penalties table — the audit trail of admin-applied
     * penalties (level reduction, EXP reduction, guild mute, disband).
     */
    private fun migrateToVersion25() {
        componentLogger.info(
            Component.text("Migrating to version 25: adding guild_penalties table..."),
        )

        connection.createStatement().use { stmt ->
            stmt.execute(
                """
                CREATE TABLE IF NOT EXISTS guild_penalties (
                    id BIGINT AUTO_INCREMENT PRIMARY KEY,
                    guild_id VARCHAR(36) NOT NULL,
                    penalty_type VARCHAR(32) NOT NULL,
                    amount BIGINT,
                    reason VARCHAR(2048),
                    actor_uuid VARCHAR(36) NOT NULL,
                    actor_name VARCHAR(128),
                    created_at BIGINT NOT NULL,
                    INDEX idx_guild_penalties_guild (guild_id)
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
                """.trimIndent(),
            )
        }
        componentLogger.info(
            Component.text("✓ Added guild_penalties table (migration v25)"),
        )
    }

    private fun migrateToVersion26() {
        connection.createStatement().use { statement ->
            statement.execute(
                """
                CREATE TABLE IF NOT EXISTS quest_player_placed_blocks (
                    world_id VARCHAR(36) NOT NULL, x INT NOT NULL, y INT NOT NULL, z INT NOT NULL,
                    PRIMARY KEY (world_id, x, y, z)
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
                """.trimIndent()
            )
        }
        componentLogger.info(Component.text("✓ Migration v26 complete: weekly quest provenance added"))
    }

    private fun migrateToVersion27() {
        connection.createStatement().use { statement ->
            statement.execute(
                """
                CREATE TABLE IF NOT EXISTS guild_experience_source_usage (
                    guild_id VARCHAR(36) NOT NULL,
                    source_pool VARCHAR(64) NOT NULL,
                    period_start BIGINT NOT NULL,
                    period_end BIGINT NOT NULL,
                    awarded_xp INT NOT NULL DEFAULT 0,
                    PRIMARY KEY (guild_id, source_pool, period_start),
                    INDEX idx_guild_xp_usage_period_end (period_end)
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
                """.trimIndent()
            )
        }
        componentLogger.info(Component.text("✓ Migration v27 complete: permanent XP source usage added"))
    }

    private fun migrateToVersion28() {
        connection.createStatement().use { statement ->
            statement.execute(
                """
                CREATE TABLE IF NOT EXISTS guild_bank_xp_high_water (
                    guild_id VARCHAR(36) NOT NULL,
                    period_start BIGINT NOT NULL,
                    period_end BIGINT NOT NULL,
                    high_water_balance BIGINT NOT NULL DEFAULT 0,
                    PRIMARY KEY (guild_id, period_start)
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
                """.trimIndent()
            )
            statement.execute(
                """
                CREATE TABLE IF NOT EXISTS membership_history (
                    id VARCHAR(36) PRIMARY KEY,
                    player_id VARCHAR(36) NOT NULL,
                    guild_id VARCHAR(36) NOT NULL,
                    joined_at VARCHAR(64) NOT NULL,
                    departed_at VARCHAR(64),
                    departure_reason VARCHAR(64),
                    recruit_xp_awarded_at VARCHAR(64),
                    INDEX idx_membership_history_player (player_id)
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
                """.trimIndent()
            )
        }
        val hasRecruitColumn = connection.metaData.getColumns(null, null, "membership_history", "recruit_xp_awarded_at").use { it.next() }
        if (!hasRecruitColumn) {
            connection.createStatement().use {
                it.execute("ALTER TABLE membership_history ADD COLUMN recruit_xp_awarded_at VARCHAR(64)")
            }
        }
        componentLogger.info(Component.text("✓ Migration v28 complete: guild-wide award qualification added"))
    }

    private fun migrateToVersion29() {
        GuildGoldSchema.create(connection, mariaDb = true)
        componentLogger.info(Component.text("✓ Migration v29 complete: canonical guild-gold operations added"))
    }

    private fun migrateToVersion30() {
        ChapterLifecycleSchema.create(connection, mariaDb = true)
        componentLogger.info(Component.text("✓ Migration v30 complete: chapter lifecycle persistence added"))
    }

    private fun migrateToVersion31() {
        SeasonalEloSchema.create(connection, mariaDb = true)
        componentLogger.info(Component.text("✓ Migration v31 complete: seasonal Elo pair/result persistence added"))
    }

    private fun migrateToVersion32() {
        WarBannerSchema.create(connection, mariaDb = true)
        val updatedRanks = WarBannerSchema.backfillRankPermission(connection)
        componentLogger.info(Component.text(
            "✓ Migration v32 complete: tactical war-banner state added; " +
                "$updatedRanks existing war-management rank(s) granted PLACE_WAR_BANNER"
        ))
    }

    private fun migrateToVersion33() {
        WarNotificationSchema.create(connection, mariaDb = true)
        componentLogger.info(Component.text(
            "✓ Migration v33 complete: durable war-notification queue added"
        ))
    }

    private fun migrateToVersion34() {
        PlayerNotificationPreferenceSchema.create(connection, mariaDb = true)
        componentLogger.info(Component.text(
            "✓ Migration v34 complete: player notification preferences added"
        ))
    }

    private fun migrateToVersion35() {
        GuildDiscordRoleSchema.create(connection, mariaDb = true)
        componentLogger.info(Component.text(
            "✓ Migration v35 complete: durable guild Discord-role links added"
        ))
    }

    private fun migrateToVersion36() {
        QuestSchema.create(connection, mariaDb = true)
        componentLogger.info(Component.text("Quest persistence migrated to schema v36"))
    }

    private fun migrateToVersion37() {
        InvitationStatisticsSchema.create(connection, mariaDb = true)
        componentLogger.info(Component.text("Invitation statistics migrated to schema v37"))
    }

    private fun migrateToVersion38() {
        SpawnBannerSchema.create(connection, mariaDb = true)
        componentLogger.info(Component.text("Dynamic spawn banners migrated to schema v38"))
    }

    private fun migrateToVersion39() {
        ClaimTransferRequestSchema.create(connection, mariaDb = true)
        componentLogger.info(Component.text("Claim transfer requests migrated to schema v39"))
    }

    private fun migrateToVersion40() {
        RankClaimPermissionProfileSchema.create(connection, mariaDb = true)
        componentLogger.info(Component.text("Rank claim-permission profiles migrated to schema v40"))
    }

    private fun migrateToVersion41() {
        QuestCompletionNotificationSchema.create(connection, mariaDb = true)
        componentLogger.info(Component.text("Quest completion notifications migrated to schema v41"))
    }
}
