package net.lumalyte.lg.infrastructure.persistence.migrations

import net.kyori.adventure.text.Component
import net.kyori.adventure.text.logger.slf4j.ComponentLogger
import org.bukkit.plugin.java.JavaPlugin
import java.sql.Connection
import java.sql.SQLException

class SQLiteMigrations(private val plugin: JavaPlugin, private val connection: Connection, private val claimsEnabled: Boolean = true) {
    private val componentLogger = plugin.getComponentLogger()
    /** Applies SQLite migrations and validates/repairs required schema within the migration transaction. */
    fun migrate() {
        var migrationSucceeded = false
        try {
            // Enable WAL mode BEFORE starting transaction (if needed for migration to v12)
            val currentDbVersion = getCurrentDatabaseVersion()
            componentLogger.info(Component.text("Current database schema version: v$currentDbVersion"))

            if (currentDbVersion < 12) {
                // Enable WAL mode before any transactions
                enableWALMode()
            }

            // Now start transaction for migrations
            connection.autoCommit = false
            var dbVersion = currentDbVersion

            // Migrate sequentially
            if (dbVersion < 2) {
                migrateToVersion2()
                updateDatabaseVersion(2)
            }
            // If you have more future migrations, add them here:
            if (dbVersion < 3) {
                migrateToVersion3()
                updateDatabaseVersion(3)
                dbVersion = 3
            }
            if (dbVersion < 4) {
                migrateToVersion4()
                updateDatabaseVersion(4)
                dbVersion = 4
            }
            if (dbVersion < 5) {
                migrateToVersion5()
                updateDatabaseVersion(5)
                dbVersion = 5
            }
            if (dbVersion < 6) {
                migrateToVersion6()
                updateDatabaseVersion(6)
                dbVersion = 6
            }
            if (dbVersion < 7) {
                migrateToVersion7()
                updateDatabaseVersion(7)
                dbVersion = 7
            }
            if (dbVersion < 8) {
                migrateToVersion8()
                updateDatabaseVersion(8)
                dbVersion = 8
            }
            if (dbVersion < 9) {
                migrateToVersion9()
                updateDatabaseVersion(9)
                dbVersion = 9
            }
            if (dbVersion < 10) {
                migrateToVersion10()
                updateDatabaseVersion(10)
                dbVersion = 10
            }
            if (dbVersion < 11) {
                migrateToVersion11()
                updateDatabaseVersion(11)
                dbVersion = 11
            }
            if (dbVersion < 12) {
                migrateToVersion12()
                updateDatabaseVersion(12)
                dbVersion = 12
            }
            if (dbVersion < 13) {
                migrateToVersion13()
                updateDatabaseVersion(13)
                dbVersion = 13
            }
            if (dbVersion < 14) {
                migrateToVersion14()
                updateDatabaseVersion(14)
                dbVersion = 14
            }
            if (dbVersion < 15) {
                migrateToVersion15()
                updateDatabaseVersion(15)
                dbVersion = 15
            }
            if (dbVersion < 16) {
                migrateToVersion16()
                updateDatabaseVersion(16)
                dbVersion = 16
            }
            if (dbVersion < 17) {
                migrateToVersion17()
                updateDatabaseVersion(17)
                dbVersion = 17
            }
            if (dbVersion < 18) {
                migrateToVersion18()
                updateDatabaseVersion(18)
                dbVersion = 18
            }
            if (dbVersion < 19) {
                migrateToVersion19()
                updateDatabaseVersion(19)
                dbVersion = 19
            }
            if (dbVersion < 20) {
                migrateToVersion20()
                updateDatabaseVersion(20)
                dbVersion = 20
            }
            if (dbVersion < 21) {
                migrateToVersion21()
                updateDatabaseVersion(21)
                dbVersion = 21
            }
            if (dbVersion < 22) {
                migrateToVersion22()
                updateDatabaseVersion(22)
                dbVersion = 22
            }
            if (dbVersion < 23) {
                migrateToVersion23()
                updateDatabaseVersion(23)
                dbVersion = 23
            }
            if (dbVersion < 24) {
                migrateToVersion24()
                updateDatabaseVersion(24)
                dbVersion = 24
            }
            if (dbVersion < 25) {
                migrateToVersion25()
                updateDatabaseVersion(25)
                dbVersion = 25
            }
            if (dbVersion < 26) {
                migrateToVersion26()
                updateDatabaseVersion(26)
                dbVersion = 26
            }
            if (dbVersion < 27) {
                migrateToVersion27()
                updateDatabaseVersion(27)
                dbVersion = 27
            }
            if (dbVersion < 28) {
                migrateToVersion28()
                updateDatabaseVersion(28)
                dbVersion = 28
            }
            if (dbVersion < 29) {
                migrateToVersion29()
                updateDatabaseVersion(29)
                dbVersion = 29
            }
            if (dbVersion < 30) {
                migrateToVersion30()
                updateDatabaseVersion(30)
                dbVersion = 30
            }
            if (dbVersion < 31) {
                migrateToVersion31()
                updateDatabaseVersion(31)
                dbVersion = 31
            }
            if (dbVersion < 32) {
                migrateToVersion32()
                updateDatabaseVersion(32)
                dbVersion = 32
            }
            if (dbVersion < 33) {
                migrateToVersion33()
                updateDatabaseVersion(33)
                dbVersion = 33
            }
            if (dbVersion < 34) {
                migrateToVersion34()
                updateDatabaseVersion(34)
                dbVersion = 34
            }
            if (dbVersion < 35) {
                migrateToVersion35()
                updateDatabaseVersion(35)
                dbVersion = 35
            }
            if (dbVersion < 36) {
                migrateToVersion36()
                updateDatabaseVersion(36)
                dbVersion = 36
            }
            if (dbVersion < 37) {
                migrateToVersion37()
                updateDatabaseVersion(37)
                dbVersion = 37
            }
            if (dbVersion < 38) {
                migrateToVersion38()
                updateDatabaseVersion(38)
                dbVersion = 38
            }
            if (dbVersion < 39) {
                if (claimsEnabled) migrateToVersion39()
                updateDatabaseVersion(39)
                dbVersion = 39
            }
            if (dbVersion < 40) {
                migrateToVersion40()
                updateDatabaseVersion(40)
                dbVersion = 40
            }
            if (dbVersion < 41) {
                migrateToVersion41()
                updateDatabaseVersion(41)
                dbVersion = 41
            }

            if (dbVersion < 42) {
                GuildChatRankSettingsSchema.create(connection, mariaDb = false)
                updateDatabaseVersion(42)
                dbVersion = 42
            }
            if (dbVersion < 43) {
                GuildHomeActivationSchema.create(connection, mariaDb = false)
                GuildHomeActivationSchema.backfillLegacyCredits(connection, mariaDb = false)
                updateDatabaseVersion(43)
                dbVersion = 43
            }
            // Additive post-version schemas are idempotently ensured on every startup.
            GuildCosmeticSchema.create(connection, mariaDb = false)
            if (dbVersion < 44) {
                // Partial-schema recovery tests and damaged production schemas can legitimately
                // reach a later version without the older strike table. Recreate the v24 table
                // before applying the provider-neutral v44 columns/indexes.
                if (!tableExists("guild_strikes")) {
                    migrateToVersion24()
                }
                GuildStrikeFeedSchema.migrate(connection)
                updateDatabaseVersion(44)
                dbVersion = 44
            }
            if (dbVersion < InviteBlockSchema.VERSION) {
                InviteBlockSchema.create(connection, mariaDb = false)
                updateDatabaseVersion(InviteBlockSchema.VERSION)
                dbVersion = InviteBlockSchema.VERSION
            }
            ChronicleGoalSchema.create(connection, mariaDb = false)
            if (dbVersion < ChronicleGoalSchema.VERSION) {
                updateDatabaseVersion(ChronicleGoalSchema.VERSION)
                dbVersion = ChronicleGoalSchema.VERSION
            }
            BankDepositXpSchema.create(connection, mariaDb = false)
            if (dbVersion < BankDepositXpSchema.VERSION) {
                updateDatabaseVersion(BankDepositXpSchema.VERSION)
                dbVersion = BankDepositXpSchema.VERSION
            }
            BankContributionSchema.create(connection, mariaDb = false)
            if (dbVersion < BankContributionSchema.VERSION) {
                updateDatabaseVersion(BankContributionSchema.VERSION)
                dbVersion = BankContributionSchema.VERSION
            }
            PrestigeTombstoneSchema.create(connection, mariaDb = false)
            if (dbVersion < PrestigeTombstoneSchema.VERSION) {
                updateDatabaseVersion(PrestigeTombstoneSchema.VERSION)
                dbVersion = PrestigeTombstoneSchema.VERSION
            }
            AllyHomeAccessSchema.create(connection, mariaDb = false)
            if (dbVersion < AllyHomeAccessSchema.VERSION) {
                updateDatabaseVersion(AllyHomeAccessSchema.VERSION)
                dbVersion = AllyHomeAccessSchema.VERSION
            }
            VaultCapacityUnlockSchema.create(connection, mariaDb = false, backfill = dbVersion < VaultCapacityUnlockSchema.VERSION)
            if (dbVersion < VaultCapacityUnlockSchema.VERSION) {
                updateDatabaseVersion(VaultCapacityUnlockSchema.VERSION)
                dbVersion = VaultCapacityUnlockSchema.VERSION
            }
            // Upstream's v50/v51, renumbered: this fork already used 50 to 52 for its own tables.
            OutpostAcquisitionSchema.create(connection, mariaDb = false)
            if (dbVersion < OutpostAcquisitionSchema.VERSION) {
                updateDatabaseVersion(OutpostAcquisitionSchema.VERSION)
                dbVersion = OutpostAcquisitionSchema.VERSION
            }
            GuildHomeAccessGrantSchema.create(connection, mariaDb = false)
            if (dbVersion < GuildHomeAccessGrantSchema.VERSION) {
                updateDatabaseVersion(GuildHomeAccessGrantSchema.VERSION)
                dbVersion = GuildHomeAccessGrantSchema.VERSION
            }
            GuildDescriptionSchema.ensure(connection)
            // Validate that all required tables exist, recreate if missing
            validateAndRepairSchema()

            LegacyAllyHomeRewardSchema.create(connection, mariaDb = false)
            val legacyAllyHomeGrants = if (dbVersion < LegacyAllyHomeRewardSchema.VERSION) {
                LegacyAllyHomeRewardSchema.backfill(connection).also {
                    updateDatabaseVersion(LegacyAllyHomeRewardSchema.VERSION)
                }
            } else null
            connection.commit() // Commit transaction
            legacyAllyHomeGrants?.let { plugin.logger.info("Granted Ally Homes to $it eligible legacy guild(s).") }

            // Log migration completion quietly
            val finalVersion = getCurrentDatabaseVersion()
            componentLogger.info(Component.text("✓ Database migrations completed (v$finalVersion)"))

            // Verify schema integrity after migrations
            val verifier = MigrationVerifier(plugin, connection)
            if (!verifier.verifyGuildsTableSchema()) {
                componentLogger.warn(Component.text("⚠ Schema verification failed, attempting auto-repair..."))
                if (verifier.autoRepairSchema()) {
                    componentLogger.info(Component.text("✓ Schema auto-repair successful"))
                    // Verify again after repair
                    if (!verifier.verifyGuildsTableSchema()) {
                        throw SQLException("SQLite guilds schema remains invalid after auto-repair")
                    }
                } else {
                    throw SQLException("SQLite guilds schema auto-repair failed")
                }
            }
            migrationSucceeded = true
        } catch (e: SQLException) {
            plugin.logger.severe("Database migration failed: ${e.message}")
            e.printStackTrace()
            try {
                connection.rollback() // Rollback on failure
                componentLogger.warn(Component.text("Database migration transaction rolled back"))
            } catch (rb: SQLException) {
                plugin.logger.severe("Failed to rollback database migration: ${rb.message}")
            }
            // Propagate failure to onEnable before any services/listeners are registered.
            // A failed migration must never be mistaken for a successful startup.
            throw SQLException("SQLite schema migration failed; startup aborted", e)
        } finally {
            // Changing auto-commit back to true can commit an unrolled-back transaction.
            // Failed migrations are always closed by the caller; do not commit on cleanup.
            if (migrationSucceeded) connection.autoCommit = true
        }
    }

    private fun getCurrentDatabaseVersion(): Int {
        connection.createStatement().use { stmt ->
            stmt.executeQuery("PRAGMA user_version;").use { rs ->
                val version = if (rs.next()) rs.getInt(1) else 0
                return version
            }
        }
    }

    private fun updateDatabaseVersion(version: Int) {
        connection.createStatement().use { stmt ->
            stmt.execute("PRAGMA user_version = $version;")
        }
    }

    /**
     * Migration from version 1 to version 2.
     * Contains all the provided SQL commands.
     */
    private fun migrateToVersion2() {
        val sqlCommands = mutableListOf<String>() // Use mutable list

        // Check if this is a fresh database (no existing tables)
        val isFreshDatabase = !tableExists("claimPartitions")
        
        if (isFreshDatabase) {
            // Create fresh v2 schema
            createFreshV2Schema()
            return
        }

        // --- Step 1: Foreign Keys OFF ---
        sqlCommands.add("PRAGMA foreign_keys = OFF;")
        executeMigrationCommands(sqlCommands)
        sqlCommands.clear() // Clear list after execution

        // --- Step 2: Rename old tables ---
        sqlCommands.add("ALTER TABLE claimPartitions RENAME TO claim_partitions;")
        sqlCommands.add("ALTER TABLE claimPermissions RENAME TO claim_default_permissions;")
        sqlCommands.add("ALTER TABLE claimRules RENAME TO claim_flags;")
        sqlCommands.add("ALTER TABLE playerAccess RENAME TO claim_player_permissions;")
        sqlCommands.add("ALTER TABLE claims RENAME TO claims_old;")
        executeMigrationCommands(sqlCommands)
        sqlCommands.clear()

        // --- Step 3: claims table recreation and data migration ---
        sqlCommands.add("""
            CREATE TABLE IF NOT EXISTS claims (
                id TEXT PRIMARY KEY,
                world_id TEXT,
                owner_id TEXT,
                creation_time TEXT,
                name TEXT,
                description TEXT,
                position_x INTEGER,
                position_y INTEGER,
                position_z INTEGER,
                icon TEXT
            );
            """.trimIndent())
        sqlCommands.add("""
            INSERT INTO claims (id, world_id, owner_id, creation_time, name, description, position_x, position_y, position_z, icon)
            SELECT id, worldId, ownerId, creationTime, name, description, positionX, positionY, positionZ, icon FROM claims_old;
            """.trimIndent())
        executeMigrationCommands(sqlCommands)
        sqlCommands.clear()

        // --- Step 4: claim_default_permissions (Recreate, Insert, DROP OLD, RENAME NEW) ---
        sqlCommands.add("""
            CREATE TABLE claim_default_permissions_new (
                claim_id TEXT,
                permission TEXT,
                FOREIGN KEY (claim_id) REFERENCES claims(id),
                UNIQUE (claim_id, permission)
            );
            """.trimIndent())
        sqlCommands.add("INSERT INTO claim_default_permissions_new (claim_id, permission) SELECT claimId, permission FROM claim_default_permissions;")
        executeMigrationCommands(sqlCommands) // Execute these two, then ensure cursor is cleared
        sqlCommands.clear()

        sqlCommands.add("DROP TABLE claim_default_permissions;")
        sqlCommands.add("ALTER TABLE claim_default_permissions_new RENAME TO claim_default_permissions;")
        executeMigrationCommands(sqlCommands)
        sqlCommands.clear()


        // --- Step 5: claim_flags ---
        sqlCommands.add("""
            CREATE TABLE claim_flags_new (
                claim_id TEXT,
                flag TEXT,
                FOREIGN KEY (claim_id) REFERENCES claims(id),
                UNIQUE (claim_id, flag)
            );
            """.trimIndent())
        sqlCommands.add("INSERT INTO claim_flags_new (claim_id, flag) SELECT claimId, rule FROM claim_flags;")
        executeMigrationCommands(sqlCommands)
        sqlCommands.clear()

        sqlCommands.add("DROP TABLE claim_flags;")
        sqlCommands.add("ALTER TABLE claim_flags_new RENAME TO claim_flags;")
        executeMigrationCommands(sqlCommands)
        sqlCommands.clear()

        // --- Step 6: claim_partitions ---
        sqlCommands.add("""
            CREATE TABLE claim_partitions_new (
                id TEXT PRIMARY KEY,
                claim_id TEXT,
                lower_position_x INTEGER,
                lower_position_z INTEGER,
                upper_position_x INTEGER,
                upper_position_z INTEGER
            );
            """.trimIndent())
        sqlCommands.add("INSERT INTO claim_partitions_new (id, claim_id, lower_position_x, lower_position_z, upper_position_x, upper_position_z) SELECT id, claimId, lowerPositionX, lowerPositionZ, upperPositionX, upperPositionZ FROM claim_partitions;")
        executeMigrationCommands(sqlCommands)
        sqlCommands.clear()

        sqlCommands.add("DROP TABLE claim_partitions;")
        sqlCommands.add("ALTER TABLE claim_partitions_new RENAME TO claim_partitions;")
        executeMigrationCommands(sqlCommands)
        sqlCommands.clear()

        // --- Step 7: claim_player_permissions ---
        sqlCommands.add("""
            CREATE TABLE claim_player_permissions_new (
                claim_id TEXT,
                player_id TEXT,
                permission TEXT,
                FOREIGN KEY (claim_id) REFERENCES claims(id),
                UNIQUE (claim_id, player_id, permission)
            );
            """.trimIndent())
        sqlCommands.add("INSERT INTO claim_player_permissions_new (claim_id, player_id, permission) SELECT claimId, playerId, permission FROM claim_player_permissions;")
        executeMigrationCommands(sqlCommands)
        sqlCommands.clear()

        sqlCommands.add("DROP TABLE claim_player_permissions;")
        sqlCommands.add("ALTER TABLE claim_player_permissions_new RENAME TO claim_player_permissions;")
        executeMigrationCommands(sqlCommands)
        sqlCommands.clear()

        // --- Step 8: Update data in new tables ---
        sqlCommands.add("""
            UPDATE claim_default_permissions
            SET permission = CASE
                WHEN permission = 'Build' THEN 'BUILD'
                WHEN permission = 'ContainerInspect' THEN 'CONTAINER'
                WHEN permission = 'DisplayManipulate' THEN 'DISPLAY'
                WHEN permission = 'VehicleDeploy' THEN 'VEHICLE'
                WHEN permission = 'SignEdit' THEN 'SIGN'
                WHEN permission = 'RedstoneInteract' THEN 'REDSTONE'
                WHEN permission = 'DoorOpen' THEN 'DOOR'
                WHEN permission = 'VillagerTrade' THEN 'TRADE'
                WHEN permission = 'Husbandry' THEN 'HUSBANDRY'
                WHEN permission = 'Detonate' THEN 'DETONATE'
                WHEN permission = 'EventStart' THEN 'EVENT'
                WHEN permission = 'Sleep' THEN 'SLEEP'
                ELSE permission
            END;
            """.trimIndent())
        executeMigrationCommands(sqlCommands)
        sqlCommands.clear()

        // --- Step 9: Drop old claims table ---
        sqlCommands.add("DROP TABLE claims_old;")
        executeMigrationCommands(sqlCommands)
        sqlCommands.clear()

        // --- Step 10: Foreign Keys ON ---
        sqlCommands.add("PRAGMA foreign_keys = ON;")
        executeMigrationCommands(sqlCommands)
        sqlCommands.clear()

    }

    /**
     * Creates a fresh v2 schema for new databases.
     */
    private fun createFreshV2Schema() {
        
        // Create claims table
        executeSql("""
            CREATE TABLE IF NOT EXISTS claims (
                id TEXT PRIMARY KEY,
                world_id TEXT NOT NULL,
                owner_id TEXT NOT NULL,
                creation_time TEXT NOT NULL,
                name TEXT,
                description TEXT,
                position_x INT,
                position_y INT,
                position_z INT,
                icon TEXT
            );
            """.trimIndent())
        
        // Create claim_partitions table
        executeSql("""
            CREATE TABLE IF NOT EXISTS claim_partitions (
                id TEXT PRIMARY KEY,
                claim_id TEXT NOT NULL,
                lower_position_x INTEGER NOT NULL,
                lower_position_z INTEGER NOT NULL,
                upper_position_x INTEGER NOT NULL,
                upper_position_z INTEGER NOT NULL,
                FOREIGN KEY (claim_id) REFERENCES claims(id)
            );
            """.trimIndent())
        
        // Create claim_default_permissions table
        executeSql("""
            CREATE TABLE IF NOT EXISTS claim_default_permissions (
                claim_id TEXT,
                permission TEXT,
                FOREIGN KEY (claim_id) REFERENCES claims(id),
                UNIQUE (claim_id, permission)
            );
            """.trimIndent())
        
        // Create claim_flags table
        executeSql("""
            CREATE TABLE IF NOT EXISTS claim_flags (
                claim_id TEXT,
                flag TEXT,
                FOREIGN KEY (claim_id) REFERENCES claims(id),
                UNIQUE (claim_id, flag)
            );
            """.trimIndent())
        
        // Create claim_player_permissions table
        executeSql("""
            CREATE TABLE IF NOT EXISTS claim_player_permissions (
                claim_id TEXT,
                player_id TEXT,
                permission TEXT,
                FOREIGN KEY (claim_id) REFERENCES claims(id),
                UNIQUE (claim_id, player_id, permission)
            );
            """.trimIndent())
        
    }

    /**
     * Helper function to check if a table exists.
     */
    private fun tableExists(tableName: String): Boolean {
        return try {
            connection.createStatement().use { stmt ->
                stmt.executeQuery("SELECT name FROM sqlite_master WHERE type='table' AND name='$tableName'").use { rs ->
                    rs.next()
                }
            }
        } catch (e: SQLException) {
            false
        }
    }

    /**
     * Helper function to check if a column exists in a table.
     */
    private fun columnExists(tableName: String, columnName: String): Boolean {
        return try {
            connection.createStatement().use { stmt ->
                stmt.executeQuery("PRAGMA table_info($tableName)").use { rs ->
                    while (rs.next()) {
                        if (rs.getString("name") == columnName) {
                            return true
                        }
                    }
                    false
                }
            }
        } catch (e: SQLException) {
            false
        }
    }

    /**
     * Migration from version 2 to version 3.
     * Adds team_id to claims and creates guild-related tables.
     */
    private fun migrateToVersion3() {
        val sqlCommands = mutableListOf<String>()

        // --- Step 1: Foreign Keys OFF ---
        sqlCommands.add("PRAGMA foreign_keys = OFF;")
        executeMigrationCommands(sqlCommands)
        sqlCommands.clear()

        // --- Step 2: Add team_id column to claims table ---
        sqlCommands.add("ALTER TABLE claims ADD COLUMN team_id TEXT;")
        executeMigrationCommands(sqlCommands)
        sqlCommands.clear()

        // --- Step 3: Create guilds table ---
        sqlCommands.add("""
            CREATE TABLE guilds (
                id TEXT PRIMARY KEY,
                name TEXT NOT NULL,
                banner TEXT,
                emoji TEXT,
                tag TEXT,
                home_world TEXT,
                home_x INTEGER,
                home_y INTEGER,
                home_z INTEGER,
                level INTEGER NOT NULL DEFAULT 1,
                bank_balance INTEGER NOT NULL DEFAULT 0,
                mode TEXT NOT NULL DEFAULT 'Hostile',
                mode_changed_at TEXT,
                created_at TEXT NOT NULL
            );
            """.trimIndent())
        executeMigrationCommands(sqlCommands)
        sqlCommands.clear()

        // --- Step 4: Create ranks table ---
        sqlCommands.add("""
            CREATE TABLE ranks (
                id TEXT PRIMARY KEY,
                guild_id TEXT NOT NULL,
                name TEXT NOT NULL,
                priority INTEGER NOT NULL DEFAULT 0,
                permissions TEXT,
                FOREIGN KEY (guild_id) REFERENCES guilds(id) ON DELETE CASCADE
            );
            """.trimIndent())
        executeMigrationCommands(sqlCommands)
        sqlCommands.clear()

        // --- Step 5: Create members table ---
        sqlCommands.add("""
            CREATE TABLE members (
                player_id TEXT NOT NULL,
                guild_id TEXT NOT NULL,
                rank_id TEXT NOT NULL,
                joined_at TEXT NOT NULL,
                PRIMARY KEY (player_id, guild_id),
                FOREIGN KEY (guild_id) REFERENCES guilds(id) ON DELETE CASCADE,
                FOREIGN KEY (rank_id) REFERENCES ranks(id) ON DELETE CASCADE
            );
            """.trimIndent())
        executeMigrationCommands(sqlCommands)
        sqlCommands.clear()

        // --- Step 6: Create relations table ---
        sqlCommands.add("""
            CREATE TABLE relations (
                id TEXT PRIMARY KEY,
                guild_a TEXT NOT NULL,
                guild_b TEXT NOT NULL,
                type TEXT NOT NULL CHECK (type IN ('Ally', 'Enemy', 'Truce', 'Neutral')),
                status TEXT NOT NULL,
                expires_at TEXT,
                created_at TEXT NOT NULL,
                updated_at TEXT NOT NULL,
                FOREIGN KEY (guild_a) REFERENCES guilds(id) ON DELETE CASCADE,
                FOREIGN KEY (guild_b) REFERENCES guilds(id) ON DELETE CASCADE,
                UNIQUE (guild_a, guild_b)
            );
            """.trimIndent())
        executeMigrationCommands(sqlCommands)
        sqlCommands.clear()

        // --- Step 7: Create parties table ---
        sqlCommands.add("""
            CREATE TABLE parties (
                id TEXT PRIMARY KEY,
                name TEXT,
                guild_ids TEXT NOT NULL,
                leader_id TEXT NOT NULL,
                status TEXT NOT NULL,
                created_at TEXT NOT NULL,
                expires_at TEXT
            );
            """.trimIndent())
        executeMigrationCommands(sqlCommands)
        sqlCommands.clear()

        // --- Step 8: Create bank_tx table ---
        sqlCommands.add("""
            CREATE TABLE bank_tx (
                id TEXT PRIMARY KEY,
                guild_id TEXT NOT NULL,
                actor_id TEXT NOT NULL,
                type TEXT NOT NULL CHECK (type IN ('Deposit', 'Withdraw')),
                amount INTEGER NOT NULL,
                fee INTEGER NOT NULL DEFAULT 0,
                created_at TEXT NOT NULL,
                FOREIGN KEY (guild_id) REFERENCES guilds(id) ON DELETE CASCADE
            );
            """.trimIndent())
        executeMigrationCommands(sqlCommands)
        sqlCommands.clear()

        // --- Step 9: Create kills table ---
        sqlCommands.add("""
            CREATE TABLE kills (
                id TEXT PRIMARY KEY,
                killer_guild TEXT,
                victim_guild TEXT,
                killer_id TEXT NOT NULL,
                victim_id TEXT NOT NULL,
                created_at TEXT NOT NULL,
                context TEXT,
                FOREIGN KEY (killer_guild) REFERENCES guilds(id) ON DELETE SET NULL,
                FOREIGN KEY (victim_guild) REFERENCES guilds(id) ON DELETE SET NULL
            );
            """.trimIndent())
        executeMigrationCommands(sqlCommands)
        sqlCommands.clear()

        // --- Step 10: Create wars table ---
        sqlCommands.add("""
            CREATE TABLE wars (
                id TEXT PRIMARY KEY,
                guild_a TEXT NOT NULL,
                guild_b TEXT NOT NULL,
                state TEXT NOT NULL CHECK (state IN ('Declared', 'Accepted', 'Active', 'Resolved')),
                started_at TEXT,
                ended_at TEXT,
                result TEXT CHECK (result IN ('Victory_A', 'Victory_B', 'Draw', 'Cancelled')),
                stats TEXT,
                created_at TEXT NOT NULL,
                FOREIGN KEY (guild_a) REFERENCES guilds(id) ON DELETE CASCADE,
                FOREIGN KEY (guild_b) REFERENCES guilds(id) ON DELETE CASCADE
            );
            """.trimIndent())
        executeMigrationCommands(sqlCommands)
        sqlCommands.clear()

        // --- Step 11: Create leaderboards table ---
        sqlCommands.add("""
            CREATE TABLE leaderboards (
                id TEXT PRIMARY KEY,
                type TEXT NOT NULL,
                period_start TEXT NOT NULL,
                period_end TEXT NOT NULL,
                data TEXT NOT NULL,
                created_at TEXT NOT NULL
            );
            """.trimIndent())
        executeMigrationCommands(sqlCommands)
        sqlCommands.clear()

        // --- Step 12: Create audits table ---
        sqlCommands.add("""
            CREATE TABLE audits (
                id TEXT PRIMARY KEY,
                time TEXT NOT NULL,
                actor_id TEXT NOT NULL,
                guild_id TEXT,
                action TEXT NOT NULL,
                details TEXT,
                FOREIGN KEY (guild_id) REFERENCES guilds(id) ON DELETE SET NULL
            );
            """.trimIndent())
        executeMigrationCommands(sqlCommands)
        sqlCommands.clear()

        // --- Step 13: Create indices for performance ---
        sqlCommands.add("CREATE INDEX IF NOT EXISTS idx_claims_team_id ON claims(team_id);")
        sqlCommands.add("CREATE INDEX IF NOT EXISTS idx_ranks_guild_id ON ranks(guild_id);")
        sqlCommands.add("CREATE INDEX IF NOT EXISTS idx_members_guild_id ON members(guild_id);")
        sqlCommands.add("CREATE INDEX IF NOT EXISTS idx_members_player_id ON members(player_id);")
        sqlCommands.add("CREATE INDEX IF NOT EXISTS idx_relations_guild_a ON relations(guild_a);")
        sqlCommands.add("CREATE INDEX IF NOT EXISTS idx_relations_guild_b ON relations(guild_b);")
        sqlCommands.add("CREATE INDEX IF NOT EXISTS idx_relations_type ON relations(type);")
        sqlCommands.add("CREATE INDEX IF NOT EXISTS idx_bank_tx_guild_id ON bank_tx(guild_id);")
        sqlCommands.add("CREATE INDEX IF NOT EXISTS idx_kills_killer_guild ON kills(killer_guild);")
        sqlCommands.add("CREATE INDEX IF NOT EXISTS idx_kills_victim_guild ON kills(victim_guild);")
        sqlCommands.add("CREATE INDEX IF NOT EXISTS idx_wars_guild_a ON wars(guild_a);")
        sqlCommands.add("CREATE INDEX IF NOT EXISTS idx_wars_guild_b ON wars(guild_b);")
        sqlCommands.add("CREATE INDEX IF NOT EXISTS idx_wars_state ON wars(state);")
        sqlCommands.add("CREATE INDEX IF NOT EXISTS idx_audits_guild_id ON audits(guild_id);")
        sqlCommands.add("CREATE INDEX IF NOT EXISTS idx_audits_time ON audits(time);")
        executeMigrationCommands(sqlCommands)
        sqlCommands.clear()

        // --- Step 14: Foreign Keys ON ---
        sqlCommands.add("PRAGMA foreign_keys = ON;")
        executeMigrationCommands(sqlCommands)
        sqlCommands.clear()

    }

    /**
     * Migration from version 3 to version 4.
     * Adds tag and emoji columns to guilds table for enhanced display customization.
     */
    private fun migrateToVersion4() {
        val sqlCommands = mutableListOf<String>()

        // --- Step 1: Add tag column to guilds table (if not exists) ---
        if (!columnExists("guilds", "tag")) {
            sqlCommands.add("ALTER TABLE guilds ADD COLUMN tag TEXT;")
        }
        if (sqlCommands.isNotEmpty()) {
            executeMigrationCommands(sqlCommands)
            sqlCommands.clear()
        }

        // --- Step 2: Add emoji column to guilds table (if not exists) ---
        if (!columnExists("guilds", "emoji")) {
            sqlCommands.add("ALTER TABLE guilds ADD COLUMN emoji TEXT;")
        }
        if (sqlCommands.isNotEmpty()) {
            executeMigrationCommands(sqlCommands)
            sqlCommands.clear()
        }

    }

    /**
     * Migration from version 4 to version 5.
     * Fixes the parties table schema by adding missing columns.
     */
    private fun migrateToVersion5() {
        val sqlCommands = mutableListOf<String>()

        // Add missing columns to parties table (only if they don't exist)
        if (!columnExists("parties", "name")) {
            sqlCommands.add("ALTER TABLE parties ADD COLUMN name TEXT;")
        }
        if (!columnExists("parties", "leader_id")) {
            sqlCommands.add("ALTER TABLE parties ADD COLUMN leader_id TEXT NOT NULL DEFAULT '';")
        }
        if (!columnExists("parties", "status")) {
            sqlCommands.add("ALTER TABLE parties ADD COLUMN status TEXT NOT NULL DEFAULT 'ACTIVE';")
        }
        if (!columnExists("parties", "expires_at")) {
            sqlCommands.add("ALTER TABLE parties ADD COLUMN expires_at TEXT;")
        }

        if (sqlCommands.isNotEmpty()) {
            executeMigrationCommands(sqlCommands)
        }
    }

    /**
     * Migration from version 5 to version 6.
     * Adds icon column to ranks table.
     */
    private fun migrateToVersion6() {
        val sqlCommands = mutableListOf<String>()

        // Add icon column to ranks table (only if it doesn't exist)
        if (!columnExists("ranks", "icon")) {
            sqlCommands.add("ALTER TABLE ranks ADD COLUMN icon TEXT;")
        }

        if (sqlCommands.isNotEmpty()) {
            executeMigrationCommands(sqlCommands)
        }
    }

    /**
     * Migration from version 6 to version 7.
     * Adds restricted_roles column to parties table.
     */
    private fun migrateToVersion7() {
        val sqlCommands = mutableListOf<String>()

        // Add restricted_roles column to parties table (only if it doesn't exist)
        if (!columnExists("parties", "restricted_roles")) {
            sqlCommands.add("ALTER TABLE parties ADD COLUMN restricted_roles TEXT;")
        }

        if (sqlCommands.isNotEmpty()) {
            executeMigrationCommands(sqlCommands)
        }
    }

    /**
     * Migration from version 7 to version 8.
     * Adds player_party_preferences table for persistent party chat preferences.
     */
    private fun migrateToVersion8() {
        val sqlCommands = mutableListOf<String>()

        // Create player_party_preferences table
        sqlCommands.add("""
            CREATE TABLE IF NOT EXISTS player_party_preferences (
                player_id TEXT PRIMARY KEY,
                party_id TEXT NOT NULL,
                set_at TEXT NOT NULL
            )
        """.trimIndent())

        if (sqlCommands.isNotEmpty()) {
            executeMigrationCommands(sqlCommands)
        }
    }

    /**
     * Migration from version 8 to version 9.
     * Adds guild progression system tables.
     */
    private fun migrateToVersion9() {
        val sqlCommands = mutableListOf<String>()

        // Create guild_progression table
        sqlCommands.add("""
            CREATE TABLE IF NOT EXISTS guild_progression (
                guild_id TEXT PRIMARY KEY,
                total_experience INTEGER NOT NULL DEFAULT 0,
                current_level INTEGER NOT NULL DEFAULT 1,
                experience_this_level INTEGER NOT NULL DEFAULT 0,
                experience_for_next_level INTEGER NOT NULL DEFAULT 800,
                last_level_up TEXT,
                total_level_ups INTEGER NOT NULL DEFAULT 0,
                unlocked_perks TEXT NOT NULL DEFAULT '',
                created_at TEXT NOT NULL,
                last_updated TEXT NOT NULL,
                FOREIGN KEY (guild_id) REFERENCES guilds(id) ON DELETE CASCADE
            )
        """.trimIndent())

        // Create experience_transactions table
        sqlCommands.add("""
            CREATE TABLE IF NOT EXISTS experience_transactions (
                id TEXT PRIMARY KEY,
                guild_id TEXT NOT NULL,
                amount INTEGER NOT NULL,
                source TEXT NOT NULL,
                description TEXT,
                actor_id TEXT,
                timestamp TEXT NOT NULL,
                FOREIGN KEY (guild_id) REFERENCES guilds(id) ON DELETE CASCADE
            )
        """.trimIndent())

        // Create guild_activity_metrics table
        sqlCommands.add("""
            CREATE TABLE IF NOT EXISTS guild_activity_metrics (
                guild_id TEXT PRIMARY KEY,
                member_count INTEGER NOT NULL DEFAULT 0,
                active_members INTEGER NOT NULL DEFAULT 0,
                claims_owned INTEGER NOT NULL DEFAULT 0,
                claims_created_this_week INTEGER NOT NULL DEFAULT 0,
                kills_this_week INTEGER NOT NULL DEFAULT 0,
                deaths_this_week INTEGER NOT NULL DEFAULT 0,
                bank_deposits_this_week INTEGER NOT NULL DEFAULT 0,
                relations_formed INTEGER NOT NULL DEFAULT 0,
                wars_participated INTEGER NOT NULL DEFAULT 0,
                last_updated TEXT NOT NULL,
                FOREIGN KEY (guild_id) REFERENCES guilds(id) ON DELETE CASCADE
            )
        """.trimIndent())

        // Create indices for performance
        sqlCommands.add("CREATE INDEX IF NOT EXISTS idx_guild_progression_level ON guild_progression(current_level)")
        sqlCommands.add("CREATE INDEX IF NOT EXISTS idx_experience_transactions_guild_id ON experience_transactions(guild_id)")
        sqlCommands.add("CREATE INDEX IF NOT EXISTS idx_experience_transactions_timestamp ON experience_transactions(timestamp)")
        sqlCommands.add("CREATE INDEX IF NOT EXISTS idx_experience_transactions_source ON experience_transactions(source)")
        sqlCommands.add("""
            CREATE TABLE IF NOT EXISTS guild_experience_source_usage (
                guild_id TEXT NOT NULL,
                source_pool TEXT NOT NULL,
                period_start INTEGER NOT NULL,
                period_end INTEGER NOT NULL,
                awarded_xp INTEGER NOT NULL DEFAULT 0,
                PRIMARY KEY (guild_id, source_pool, period_start),
                FOREIGN KEY (guild_id) REFERENCES guilds(id) ON DELETE CASCADE
            )
        """.trimIndent())
        sqlCommands.add("CREATE INDEX IF NOT EXISTS idx_guild_xp_usage_period_end ON guild_experience_source_usage(period_end)")
        sqlCommands.add("CREATE INDEX IF NOT EXISTS idx_guild_activity_metrics_member_count ON guild_activity_metrics(member_count)")

        if (sqlCommands.isNotEmpty()) {
            executeMigrationCommands(sqlCommands)
        }
    }

    /**
     * Migration from version 9 to version 10.
     * Updates kills table schema to match KillRepositorySQLite expectations.
     * Renames killer_guild -> killer_guild_id, victim_guild -> victim_guild_id
     * and updates other column names to match the new schema.
     */
    private fun migrateToVersion10() {
        val sqlCommands = mutableListOf<String>()

        // Check if we need to migrate the kills table
        if (tableExists("kills")) {
            // Check if old column names exist
            if (columnExists("kills", "killer_guild") && !columnExists("kills", "killer_guild_id")) {
                // --- Step 1: Foreign Keys OFF ---
                sqlCommands.add("PRAGMA foreign_keys = OFF;")
                executeMigrationCommands(sqlCommands)
                sqlCommands.clear()

                // --- Step 2: Create new kills table with correct schema ---
                sqlCommands.add("""
                    CREATE TABLE kills_new (
                        id TEXT PRIMARY KEY,
                        killer_id TEXT NOT NULL,
                        victim_id TEXT NOT NULL,
                        killer_guild_id TEXT,
                        victim_guild_id TEXT,
                        timestamp TEXT NOT NULL,
                        weapon TEXT,
                        location_world TEXT,
                        location_x REAL,
                        location_y REAL,
                        location_z REAL
                    )
                """.trimIndent())
                executeMigrationCommands(sqlCommands)
                sqlCommands.clear()

                // --- Step 3: Copy data from old table to new table ---
                sqlCommands.add("""
                    INSERT INTO kills_new (id, killer_id, victim_id, killer_guild_id, victim_guild_id, timestamp, weapon, location_world, location_x, location_y, location_z)
                    SELECT
                        id,
                        killer_id,
                        victim_id,
                        killer_guild,
                        victim_guild,
                        COALESCE(created_at, datetime('now')),
                        context,
                        NULL,
                        NULL,
                        NULL,
                        NULL
                    FROM kills
                """.trimIndent())
                executeMigrationCommands(sqlCommands)
                sqlCommands.clear()

                // --- Step 4: Drop old table and rename new table ---
                sqlCommands.add("DROP TABLE kills;")
                sqlCommands.add("ALTER TABLE kills_new RENAME TO kills;")
                executeMigrationCommands(sqlCommands)
                sqlCommands.clear()

                // --- Step 5: Create indices ---
                sqlCommands.add("CREATE INDEX IF NOT EXISTS idx_kills_timestamp ON kills(timestamp);")
                sqlCommands.add("CREATE INDEX IF NOT EXISTS idx_kills_killer_guild_id ON kills(killer_guild_id);")
                sqlCommands.add("CREATE INDEX IF NOT EXISTS idx_kills_victim_guild_id ON kills(victim_guild_id);")
                sqlCommands.add("CREATE INDEX IF NOT EXISTS idx_kills_killer_id ON kills(killer_id);")
                sqlCommands.add("CREATE INDEX IF NOT EXISTS idx_kills_victim_id ON kills(victim_id);")
                executeMigrationCommands(sqlCommands)
                sqlCommands.clear()

                // --- Step 6: Foreign Keys ON ---
                sqlCommands.add("PRAGMA foreign_keys = ON;")
                executeMigrationCommands(sqlCommands)
                sqlCommands.clear()
            }
        }

        // Drop old indices if they exist with old column names
        try {
            connection.createStatement().use { stmt ->
                stmt.execute("DROP INDEX IF EXISTS idx_kills_killer_guild;")
                stmt.execute("DROP INDEX IF EXISTS idx_kills_victim_guild;")
            }
        } catch (e: SQLException) {
            // Ignore errors for non-existent indices
        }
    }

    /**
     * Migration from version 10 to version 11.
     * Adds guild_invitations table for persistent invitation storage.
     */
    private fun migrateToVersion11() {
        val sqlCommands = mutableListOf<String>()

        // Create guild_invitations table
        sqlCommands.add("""
            CREATE TABLE IF NOT EXISTS guild_invitations (
                guild_id TEXT NOT NULL,
                guild_name TEXT NOT NULL,
                invited_player_id TEXT NOT NULL,
                inviter_player_id TEXT NOT NULL,
                inviter_name TEXT NOT NULL,
                timestamp TEXT NOT NULL,
                PRIMARY KEY (invited_player_id, guild_id),
                FOREIGN KEY (guild_id) REFERENCES guilds(id) ON DELETE CASCADE
            )
        """.trimIndent())

        // Create indices for performance
        sqlCommands.add("CREATE INDEX IF NOT EXISTS idx_guild_invitations_guild_id ON guild_invitations(guild_id)")
        sqlCommands.add("CREATE INDEX IF NOT EXISTS idx_guild_invitations_invited_player_id ON guild_invitations(invited_player_id)")
        sqlCommands.add("CREATE INDEX IF NOT EXISTS idx_guild_invitations_timestamp ON guild_invitations(timestamp)")

        if (sqlCommands.isNotEmpty()) {
            executeMigrationCommands(sqlCommands)
        }
    }

    /**
     * Migration from version 11 to version 12.
     * Creates new vault system with WAL mode, gold balance, and transaction logging.
     */
    private fun migrateToVersion12() {
        val sqlCommands = mutableListOf<String>()

        // --- Step 1: Create vault_slots table ---
        sqlCommands.add("""
            CREATE TABLE IF NOT EXISTS vault_slots (
                guild_id TEXT NOT NULL,
                slot INTEGER NOT NULL,
                item_data TEXT,
                last_modified INTEGER NOT NULL,
                PRIMARY KEY (guild_id, slot),
                FOREIGN KEY (guild_id) REFERENCES guilds(id) ON DELETE CASCADE
            )
        """.trimIndent())
        executeMigrationCommands(sqlCommands)
        sqlCommands.clear()

        // --- Step 3: Create vault_gold table ---
        sqlCommands.add("""
            CREATE TABLE IF NOT EXISTS vault_gold (
                guild_id TEXT PRIMARY KEY,
                balance INTEGER NOT NULL DEFAULT 0,
                last_modified INTEGER NOT NULL,
                FOREIGN KEY (guild_id) REFERENCES guilds(id) ON DELETE CASCADE
            )
        """.trimIndent())
        executeMigrationCommands(sqlCommands)
        sqlCommands.clear()

        // --- Step 4: Create vault_transaction_log table ---
        sqlCommands.add("""
            CREATE TABLE IF NOT EXISTS vault_transaction_log (
                id TEXT PRIMARY KEY,
                guild_id TEXT NOT NULL,
                player_id TEXT NOT NULL,
                transaction_type TEXT NOT NULL,
                amount INTEGER,
                item_data TEXT,
                slot INTEGER,
                timestamp INTEGER NOT NULL,
                FOREIGN KEY (guild_id) REFERENCES guilds(id) ON DELETE CASCADE
            )
        """.trimIndent())
        executeMigrationCommands(sqlCommands)
        sqlCommands.clear()

        // --- Step 5: Create indices for performance ---
        sqlCommands.add("CREATE INDEX IF NOT EXISTS idx_vault_slots_guild_id ON vault_slots(guild_id)")
        sqlCommands.add("CREATE INDEX IF NOT EXISTS idx_vault_gold_guild_id ON vault_gold(guild_id)")
        sqlCommands.add("CREATE INDEX IF NOT EXISTS idx_vault_transaction_log_guild_id ON vault_transaction_log(guild_id)")
        sqlCommands.add("CREATE INDEX IF NOT EXISTS idx_vault_transaction_log_timestamp ON vault_transaction_log(timestamp)")
        sqlCommands.add("CREATE INDEX IF NOT EXISTS idx_vault_transaction_log_player_id ON vault_transaction_log(player_id)")
        executeMigrationCommands(sqlCommands)
        sqlCommands.clear()

        componentLogger.info(Component.text("✓ Created new vault system tables with WAL mode"))
    }

    /**
     * Migration from version 12 to version 13.
     * Adds vault status and vault chest location columns to guilds table.
     */
    private fun migrateToVersion13() {
        val sqlCommands = mutableListOf<String>()

        // Add vault_status column to guilds table (if not exists)
        if (!columnExists("guilds", "vault_status")) {
            sqlCommands.add("ALTER TABLE guilds ADD COLUMN vault_status TEXT DEFAULT 'NEVER_PLACED';")
        }

        // Add vault_chest_world column to guilds table (if not exists)
        if (!columnExists("guilds", "vault_chest_world")) {
            sqlCommands.add("ALTER TABLE guilds ADD COLUMN vault_chest_world TEXT;")
        }

        // Add vault_chest_x column to guilds table (if not exists)
        if (!columnExists("guilds", "vault_chest_x")) {
            sqlCommands.add("ALTER TABLE guilds ADD COLUMN vault_chest_x INTEGER;")
        }

        // Add vault_chest_y column to guilds table (if not exists)
        if (!columnExists("guilds", "vault_chest_y")) {
            sqlCommands.add("ALTER TABLE guilds ADD COLUMN vault_chest_y INTEGER;")
        }

        // Add vault_chest_z column to guilds table (if not exists)
        if (!columnExists("guilds", "vault_chest_z")) {
            sqlCommands.add("ALTER TABLE guilds ADD COLUMN vault_chest_z INTEGER;")
        }

        if (sqlCommands.isNotEmpty()) {
            executeMigrationCommands(sqlCommands)
        }

        componentLogger.info(Component.text("✓ Added vault status and location columns to guilds table"))
    }

    /**
     * Migration from version 13 to version 14.
     * Adds isOpen column and join fee columns to guilds table for open/closed guild functionality and LFG join requirements.
     */
    private fun migrateToVersion14() {
        val sqlCommands = mutableListOf<String>()

        // Add isOpen column to guilds table (if not exists)
        if (!columnExists("guilds", "is_open")) {
            sqlCommands.add("ALTER TABLE guilds ADD COLUMN is_open INTEGER DEFAULT 0;")
        }

        // Add join_fee_enabled column to guilds table (if not exists)
        if (!columnExists("guilds", "join_fee_enabled")) {
            sqlCommands.add("ALTER TABLE guilds ADD COLUMN join_fee_enabled INTEGER DEFAULT 0;")
        }

        // Add join_fee_amount column to guilds table (if not exists)
        if (!columnExists("guilds", "join_fee_amount")) {
            sqlCommands.add("ALTER TABLE guilds ADD COLUMN join_fee_amount INTEGER DEFAULT 0;")
        }

        if (sqlCommands.isNotEmpty()) {
            executeMigrationCommands(sqlCommands)
        }

        componentLogger.info(Component.text("✓ Added isOpen and join fee columns to guilds table"))
    }

    /**
     * Migration from version 14 to version 15.
     * Adds muted_players and banned_players columns to parties table for player moderation.
     */
    private fun migrateToVersion15() {
        val sqlCommands = mutableListOf<String>()

        // Add muted_players column to parties table (JSON format: {"playerId": "expirationEpoch|null"})
        if (!columnExists("parties", "muted_players")) {
            sqlCommands.add("ALTER TABLE parties ADD COLUMN muted_players TEXT DEFAULT '{}';")
        }

        // Add banned_players column to parties table (JSON array of player UUIDs)
        if (!columnExists("parties", "banned_players")) {
            sqlCommands.add("ALTER TABLE parties ADD COLUMN banned_players TEXT DEFAULT '[]';")
        }

        if (sqlCommands.isNotEmpty()) {
            executeMigrationCommands(sqlCommands)
        }

        componentLogger.info(Component.text("✓ Added moderation columns to parties table"))
    }

    /**
     * Migration from version 15 to version 16.
     * Fixes the relations table CHECK constraint to use uppercase enum values (ALLY, ENEMY, TRUCE, NEUTRAL)
     * instead of capitalized values (Ally, Enemy, Truce, Neutral).
     */
    private fun migrateToVersion16() {
        val sqlCommands = mutableListOf<String>()

        // Check if relations table exists and needs migration
        if (tableExists("relations")) {
            componentLogger.info(Component.text("Fixing relations table CHECK constraint..."))

            // --- Step 1: Foreign Keys OFF ---
            sqlCommands.add("PRAGMA foreign_keys = OFF;")
            executeMigrationCommands(sqlCommands)
            sqlCommands.clear()

            // --- Step 2: Create new relations table with corrected CHECK constraint ---
            sqlCommands.add("""
                CREATE TABLE relations_new (
                    id TEXT PRIMARY KEY,
                    guild_a TEXT NOT NULL,
                    guild_b TEXT NOT NULL,
                    type TEXT NOT NULL CHECK (type IN ('ALLY', 'ENEMY', 'TRUCE', 'NEUTRAL')),
                    status TEXT NOT NULL CHECK (status IN ('ACTIVE', 'PENDING', 'EXPIRED', 'REJECTED')),
                    expires_at TEXT,
                    created_at TEXT NOT NULL,
                    updated_at TEXT NOT NULL,
                    UNIQUE (guild_a, guild_b),
                    CHECK (guild_a < guild_b)
                )
            """.trimIndent())
            executeMigrationCommands(sqlCommands)
            sqlCommands.clear()

            // --- Step 3: Copy data from old table to new table ---
            sqlCommands.add("""
                INSERT INTO relations_new (id, guild_a, guild_b, type, status, expires_at, created_at, updated_at)
                SELECT id, guild_a, guild_b, type, status, expires_at, created_at, updated_at
                FROM relations
            """.trimIndent())
            executeMigrationCommands(sqlCommands)
            sqlCommands.clear()

            // --- Step 4: Drop old table and rename new table ---
            sqlCommands.add("DROP TABLE relations;")
            sqlCommands.add("ALTER TABLE relations_new RENAME TO relations;")
            executeMigrationCommands(sqlCommands)
            sqlCommands.clear()

            // --- Step 5: Recreate indices ---
            sqlCommands.add("CREATE INDEX IF NOT EXISTS idx_relations_guild_a ON relations(guild_a);")
            sqlCommands.add("CREATE INDEX IF NOT EXISTS idx_relations_guild_b ON relations(guild_b);")
            sqlCommands.add("CREATE INDEX IF NOT EXISTS idx_relations_type ON relations(type);")
            executeMigrationCommands(sqlCommands)
            sqlCommands.clear()

            // --- Step 6: Foreign Keys ON ---
            sqlCommands.add("PRAGMA foreign_keys = ON;")
            executeMigrationCommands(sqlCommands)
            sqlCommands.clear()

            componentLogger.info(Component.text("✓ Fixed relations table CHECK constraint to use uppercase enum values"))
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
     * Fixes the long-standing bug where non-"main" guild homes were silently dropped
     * on every save and wiped on restart. Previously, guilds had a `homes: Map<String, GuildHome>`
     * domain model but only a single set of `home_world/home_x/home_y/home_z` columns on the
     * `guilds` table, so the repository extracted `defaultHome` and discarded the rest.
     *
     * v19 introduces a `guild_homes` table keyed by `(guild_id, name)` that can hold every
     * named home a guild has, and backfills it from the existing legacy columns (mapped as
     * the home named "main"). The legacy `guilds.home_*` columns are left in place for one
     * release for backward compatibility — the repository keeps writing the default home to
     * them on update so older builds can still read at least one home.
     */
    private fun migrateToVersion19() {
        componentLogger.info(Component.text("Migrating to version 19: Adding guild_homes table for multiple named homes..."))

        val sqlCommands = mutableListOf(
            """
            CREATE TABLE IF NOT EXISTS guild_homes (
                guild_id TEXT NOT NULL,
                name TEXT NOT NULL,
                world_id TEXT NOT NULL,
                x INTEGER NOT NULL,
                y INTEGER NOT NULL,
                z INTEGER NOT NULL,
                PRIMARY KEY (guild_id, name),
                FOREIGN KEY (guild_id) REFERENCES guilds(id) ON DELETE CASCADE
            )
            """.trimIndent(),
            "CREATE INDEX IF NOT EXISTS idx_guild_homes_guild_id ON guild_homes(guild_id);"
        )
        executeMigrationCommands(sqlCommands)

        // Backfill: copy existing main homes from guilds.home_* into guild_homes as name='main'.
        val backfill = """
            INSERT OR IGNORE INTO guild_homes (guild_id, name, world_id, x, y, z)
            SELECT id, 'main', home_world, home_x, home_y, home_z
            FROM guilds
            WHERE home_world IS NOT NULL
              AND home_x IS NOT NULL
              AND home_y IS NOT NULL
              AND home_z IS NOT NULL
        """.trimIndent()

        connection.createStatement().use { stmt ->
            val rows = stmt.executeUpdate(backfill)
            componentLogger.info(Component.text("✓ guild_homes table created; backfilled $rows existing 'main' homes"))
        }
    }

    /**
     * Validates that all required tables exist and recreates them if missing.
     * This handles cases where the schema version is correct but tables are missing.
     */
    private fun validateAndRepairSchema() {
        val requiredTables = mutableListOf(
            "guilds", "guild_homes", "members", "relations", "parties",
            "player_party_preferences", "bank_tx", "kills",
            "audits", "wars", "leaderboards", "guild_invitations", "guild_invitation_history",
            "vault_slots", "vault_gold", "vault_transaction_log",
            "guild_strikes", "guild_penalties", "quest_player_placed_blocks",
            "guild_experience_source_usage", "guild_bank_xp_high_water", "membership_history",
            "guild_gold_operations", "guild_gold_withdrawal_usage", "guild_gold_security",
            "war_banners", "war_notifications", "player_notification_preferences", "guild_discord_roles",
            "spawn_banners", "rank_claim_permission_profiles",
            QuestCompletionNotificationSchema.TABLE, GuildChatRankSettingsSchema.TABLE,
            GuildHomeActivationSchema.ACTIVATIONS_TABLE, GuildHomeActivationSchema.CREDITS_TABLE,
            InviteBlockSchema.TABLE, BankDepositXpSchema.DELIVERIES, BankDepositXpSchema.SEQUENCES,
            PrestigeTombstoneSchema.TABLE,
            AllyHomeAccessSchema.VISITOR_RANKS, AllyHomeAccessSchema.BLOCKED, AllyHomeAccessSchema.SECOND_HOMES,
            AllyHomeAccessSchema.OUTBOUND_RANKS,
            BankContributionSchema.ACCOUNTS,
            BankContributionSchema.RECEIPTS,
            BankContributionSchema.QUESTS,
            BankContributionSchema.GUARDS,
            BankContributionSchema.QUEST_INTENTS,
            BankContributionSchema.QUEST_RECOVERY,
            BankContributionSchema.QUEST_ATTEMPTS,
            BankContributionSchema.QUEST_TRANSITION,
            BankContributionSchema.QUEST_REVISION,
        )

        // PartyRequestRepositorySQLite creates party_requests on initialization.
        val claimTables = listOf(
            "claims", "claim_partitions", "claim_flags", "claim_default_permissions", "claim_player_permissions",
        )
        if (claimsEnabled) {
            requiredTables.addAll(claimTables)
            requiredTables.add(ClaimTransferRequestSchema.TABLE)
        }

        // Note: chat_visibility_settings and chat_rate_limits are created by ChatSettingsRepository itself

        val missingTables = mutableListOf<String>()

        for (table in requiredTables) {
            val exists = connection.createStatement().use { stmt ->
                val rs = stmt.executeQuery("SELECT name FROM sqlite_master WHERE type='table' AND name='$table'")
                rs.next()
            }
            if (!exists) {
                missingTables.add(table)
            }
        }

        if (missingTables.isNotEmpty()) {
            componentLogger.warn(Component.text("⚠ Missing tables detected: ${missingTables.joinToString(", ")}"))
            componentLogger.info(Component.text("🔧 Recreating missing tables..."))

            // Recreate missing tables by running the appropriate migration
            // Since we use CREATE TABLE IF NOT EXISTS, we can safely call the migration again
            if ("guild_invitations" in missingTables) {
                migrateToVersion11()
                componentLogger.info(Component.text("✓ Recreated guild_invitations table"))
            }
            if ("vault_slots" in missingTables || "vault_gold" in missingTables || "vault_transaction_log" in missingTables) {
                migrateToVersion12()
                componentLogger.info(Component.text("✓ Recreated vault system tables"))
            }
            if ("guild_homes" in missingTables) {
                migrateToVersion19()
                componentLogger.info(Component.text("✓ Recreated guild_homes table"))
            }
            if ("guild_strikes" in missingTables) {
                migrateToVersion24()
                componentLogger.info(Component.text("✓ Recreated guild_strikes table"))
            }
            if ("guild_penalties" in missingTables) {
                migrateToVersion25()
                componentLogger.info(Component.text("✓ Recreated guild_penalties table"))
            }
            if ("quest_player_placed_blocks" in missingTables) migrateToVersion26()
            if ("guild_experience_source_usage" in missingTables) migrateToVersion27()
            if ("guild_bank_xp_high_water" in missingTables || "membership_history" in missingTables) migrateToVersion28()
            if (missingTables.any { it in setOf("guild_gold_operations", "guild_gold_withdrawal_usage", "guild_gold_security") }) {
                migrateToVersion29()
            }
            if ("war_banners" in missingTables) {
                migrateToVersion32()
                componentLogger.info(Component.text("✓ Recreated tactical war-banner table"))
            }
            if ("war_notifications" in missingTables) {
                migrateToVersion33()
                componentLogger.info(Component.text("✓ Recreated durable war-notification queue"))
            }
            if ("player_notification_preferences" in missingTables) {
                migrateToVersion34()
                componentLogger.info(Component.text("✓ Recreated player notification preferences"))
            }
            if ("guild_discord_roles" in missingTables) {
                migrateToVersion35()
                componentLogger.info(Component.text("✓ Recreated guild Discord-role links"))
            }
            if ("spawn_banners" in missingTables) {
                migrateToVersion38()
                componentLogger.info(Component.text("✓ Recreated dynamic spawn-banner registry"))
            }
            if ("rank_claim_permission_profiles" in missingTables) {
                migrateToVersion40()
                componentLogger.info(Component.text("✓ Recreated rank claim-permission profiles"))
            }
            if (QuestCompletionNotificationSchema.TABLE in missingTables) {
                migrateToVersion41()
                componentLogger.info(Component.text("✓ Recreated quest completion notification queue"))
            }
            if (GuildChatRankSettingsSchema.TABLE in missingTables) {
                GuildChatRankSettingsSchema.create(connection, mariaDb = false)
            }
            if (InviteBlockSchema.TABLE in missingTables) {
                InviteBlockSchema.create(connection, mariaDb = false)
            }
            if (GuildHomeActivationSchema.ACTIVATIONS_TABLE in missingTables ||
                GuildHomeActivationSchema.CREDITS_TABLE in missingTables) {
                GuildHomeActivationSchema.create(connection, mariaDb = false)
            }
            // Recreate claim tables if missing (only checked when claims enabled)
            if (claimsEnabled && missingTables.any { it in claimTables }) {
                createFreshV2Schema()
                componentLogger.info(Component.text("✓ Recreated claim system tables"))
            }
            if (claimsEnabled && ClaimTransferRequestSchema.TABLE in missingTables) {
                migrateToVersion39()
                componentLogger.info(Component.text("✓ Recreated claim transfer-request table"))
            }
        }

        // Recreating claims with v2 DDL (including on a previous startup) leaves out v3 ownership.
        // Reapply only its additive changes so personal claims and permissions survive repair.
        if (claimsEnabled) {
            if (!hasColumn("claims", "team_id")) executeSql("ALTER TABLE claims ADD COLUMN team_id TEXT")
            executeSql("CREATE INDEX IF NOT EXISTS idx_claims_team_id ON claims(team_id)")
        }

        // v20 columns can go missing if guild_homes is recreated via v19 above, or if a prior
        // run was interrupted between updateDatabaseVersion(20) and persistent column writes.
        // Always reapply v20 — it's fully idempotent (ALTER TABLE wrapped in duplicate-column catch,
        // backfills only NULL rows, USE_ALLY_HOMES add() is set-deduped).
        if (!hasColumn("guild_homes", "allowed_ranks") ||
            !hasColumn("guilds", "ally_home_allowed_guilds")) {
            componentLogger.info(Component.text("🔧 v20 columns missing — reapplying v20 migration"))
            migrateToVersion20()
        }
    }

    private fun hasColumn(table: String, column: String): Boolean {
        return try {
            connection.createStatement().use { stmt ->
                val rs = stmt.executeQuery("PRAGMA table_info($table)")
                while (rs.next()) {
                    if (rs.getString("name").equals(column, ignoreCase = true)) return@use true
                }
                false
            }
        } catch (e: SQLException) {
            componentLogger.warn(Component.text("PRAGMA table_info($table) failed: ${e.message}"))
            false
        }
    }

    /**
     * Helper function to execute a list of SQL commands sequentially.
     */
    private fun executeMigrationCommands(commands: List<String>) {
        commands.forEachIndexed { index, sql ->
            executeSql(sql)
        }
    }

    /**
     * Helper function to execute a single SQL command with error handling,
     * ensuring ResultSet/Statement are closed.
     */
    private fun executeSql(sql: String) {
        connection.createStatement().use { stmt ->
            try {
                val hasResultSet = stmt.execute(sql) // Execute and check if a ResultSet is produced
                if (hasResultSet) {
                    // If a ResultSet exists, consume and close it immediately.
                    // This is crucial for DDL following a SELECT or INSERT...SELECT.
                    stmt.resultSet?.close()
                }
            } catch (e: SQLException) {
                plugin.logger.severe("Failed to execute SQL: ${sql.substringBefore(';')}. Error: ${e.message}")
                throw e
            }
        }
    }

    /**
     * Enables WAL (Write-Ahead Logging) mode for crash-resistant vault storage.
     * Must be called BEFORE any transaction is started.
     */
    private fun enableWALMode() {
        try {
            connection.createStatement().use { stmt ->
                stmt.execute("PRAGMA journal_mode=WAL")
                stmt.execute("PRAGMA synchronous=NORMAL")
                stmt.execute("PRAGMA wal_autocheckpoint=1000")
            }
            componentLogger.info(Component.text("✓ Enabled WAL mode for crash-resistant vault storage"))
        } catch (e: SQLException) {
            componentLogger.warn(Component.text("⚠ Could not enable WAL mode: ${e.message}"))
            componentLogger.warn(Component.text("  Vault will use rollback journal mode (less crash-resistant)"))
        }
    }

    /**
     * v20: per-home rank whitelist + per-ally-guild inbound ally-home whitelist + USE_ALLY_HOMES permission backfill.
     *
     * Adds `guild_homes.allowed_ranks` (TEXT, CSV of rank UUIDs) and
     * `guilds.ally_home_allowed_guilds` (TEXT, CSV of guild UUIDs).
     * Backfills existing homes with all current ranks of the owning guild (policy B,
     * see 2026-05-10-rank-and-home-perms-design.md §2.3), and adds USE_ALLY_HOMES
     * to every existing rank's permissions (§3.1).
     *
     * Idempotent: ALTER TABLE wrapped in try/catch for "duplicate column", and
     * backfill UPDATE only writes rows where the new columns are NULL.
     */
    private fun migrateToVersion20() {
        componentLogger.info(Component.text("Migrating to version 20: per-home access perms..."))
        addV20Columns()
        backfillHomeAllowedRanks()
        backfillAllyHomeAllowedGuilds()
        addUseAllyHomesPermission()
    }

    private fun addV20Columns() {
        for (alter in listOf(
            "ALTER TABLE guild_homes ADD COLUMN allowed_ranks TEXT",
            "ALTER TABLE guilds ADD COLUMN ally_home_allowed_guilds TEXT"
        )) {
            try {
                connection.createStatement().use { it.executeUpdate(alter) }
            } catch (e: SQLException) {
                if (!e.message.orEmpty().contains("duplicate column", ignoreCase = true)) throw e
            }
        }
    }

    private fun backfillHomeAllowedRanks() {
        val updates = mutableListOf<Pair<String, String>>()
        connection.createStatement().use { stmt ->
            // Aggregate ranks directly from the `ranks` table for guilds that have at least
            // one home awaiting backfill. Joining guild_homes×ranks then GROUP_CONCAT would
            // emit each rank ID H times for H homes-per-guild, bloating the persisted CSV.
            stmt.executeQuery(
                "SELECT r.guild_id, GROUP_CONCAT(r.id, ',') AS rank_csv " +
                "FROM ranks r " +
                "WHERE r.guild_id IN (SELECT DISTINCT guild_id FROM guild_homes WHERE allowed_ranks IS NULL) " +
                "GROUP BY r.guild_id"
            ).use { rs ->
                while (rs.next()) {
                    updates.add(rs.getString("guild_id") to (rs.getString("rank_csv") ?: ""))
                }
            }
        }
        connection.prepareStatement(
            "UPDATE guild_homes SET allowed_ranks = ? WHERE guild_id = ? AND allowed_ranks IS NULL"
        ).use { ps ->
            for ((guildId, csv) in updates) {
                ps.setString(1, csv); ps.setString(2, guildId); ps.executeUpdate()
            }
        }
        componentLogger.info(Component.text("✓ Backfilled ${updates.size} guild(s) of home rank whitelists"))
    }

    private fun backfillAllyHomeAllowedGuilds() {
        // One query for all active alliances, group in memory — avoids N+1 prepareStatement per guild.
        val alliesByGuild = mutableMapOf<String, MutableSet<String>>()
        connection.createStatement().use { stmt ->
            stmt.executeQuery(
                "SELECT guild_a, guild_b FROM relations WHERE type = 'ALLY' AND status = 'ACTIVE'"
            ).use { rs ->
                while (rs.next()) {
                    val a = rs.getString("guild_a")
                    val b = rs.getString("guild_b")
                    alliesByGuild.getOrPut(a) { mutableSetOf() }.add(b)
                    alliesByGuild.getOrPut(b) { mutableSetOf() }.add(a)
                }
            }
        }
        val guildIds = mutableListOf<String>()
        connection.createStatement().use { stmt ->
            stmt.executeQuery("SELECT id FROM guilds WHERE ally_home_allowed_guilds IS NULL").use { rs ->
                while (rs.next()) guildIds.add(rs.getString("id"))
            }
        }
        connection.prepareStatement(
            "UPDATE guilds SET ally_home_allowed_guilds = ? WHERE id = ?"
        ).use { ps ->
            for (gid in guildIds) {
                val csv = alliesByGuild[gid].orEmpty().joinToString(",")
                ps.setString(1, csv); ps.setString(2, gid); ps.executeUpdate()
            }
        }
        componentLogger.info(Component.text("✓ Backfilled ${guildIds.size} guild(s) ally-home allow-lists"))
    }

    private fun addUseAllyHomesPermission() {
        val updates = mutableListOf<Pair<String, String>>()
        connection.createStatement().use { stmt ->
            stmt.executeQuery("SELECT id, permissions FROM ranks").use { rs ->
                while (rs.next()) {
                    val id = rs.getString("id")
                    val perms = rs.getString("permissions").orEmpty()
                    val parts = perms.split(",").filter { it.isNotBlank() }.toMutableSet()
                    if (parts.add("USE_ALLY_HOMES")) {
                        updates.add(id to parts.joinToString(","))
                    }
                }
            }
        }
        connection.prepareStatement("UPDATE ranks SET permissions = ? WHERE id = ?").use { ps ->
            for ((id, perms) in updates) {
                ps.setString(1, perms); ps.setString(2, id); ps.executeUpdate()
            }
        }
        componentLogger.info(Component.text("✓ Added USE_ALLY_HOMES to ${updates.size} ranks"))
    }

    /**
     * Migration from version 20 to version 21.
     * Sanitizes existing guild names — strips color codes (e.g. `&r`) and any
     * character outside [A-Za-z0-9 ], truncates to 32, fixes collisions.
     */
    private fun migrateToVersion21() {
        componentLogger.info(Component.text("Migrating to version 21: sanitize guild names..."))
        GuildNameSanitizer.sanitizeAll(connection, componentLogger)
    }

    /**
     * Migration from version 21 to version 22.
     * Adds bannerman_enabled column to guilds table for bannerman feature.
     */
    private fun migrateToVersion22() {
        val sqlCommands = mutableListOf<String>()

        // Add bannerman_enabled column to guilds table (if not exists)
        if (!columnExists("guilds", "bannerman_enabled")) {
            sqlCommands.add("ALTER TABLE guilds ADD COLUMN bannerman_enabled INTEGER DEFAULT 0;")
        }

        if (sqlCommands.isNotEmpty()) {
            executeMigrationCommands(sqlCommands)
        }

        componentLogger.info(Component.text("✓ Migration v22 complete: added bannerman_enabled column"))
    }

    /**
     * Migration from version 22 to version 23.
     *
     * Unifies the three historical guild-balance stores into a single source of truth:
     *  - Store A: the bank_transactions ledger sum (server-coin bank)
     *  - Store C: the guilds.bank_balance column (legacy virtual currency)
     *  - Store B: the vault_gold.balance column (vault gold counter) — the new canonical store
     *
     * For every guild, the ledger sum (A) and legacy column (C) are folded into the vault gold
     * balance (B), 1:1. The guilds.bank_balance column is then zeroed so it can no longer be
     * mistaken for a live balance. The bank_transactions ledger is left intact as audit/history.
     * A per-guild dry-run report is logged before any rows are written.
     */
    private fun migrateToVersion23() {
        componentLogger.info(Component.text("Migrating to version 23: consolidating guild balances into unified vault gold (store B)..."))
        GuildBalanceConsolidator.consolidate(connection, componentLogger)
    }

    /**
     * Migration from version 23 to version 24.
     * Adds the guild_strikes table for the Guild Strikes feature (LiteBans
     * punishments attributed to guilds). The table is also self-created by
     * StrikeRepositorySQLite on first use; this migration makes it explicit
     * in the schema history for both SQLite and MariaDB deployments.
     */
    private fun migrateToVersion24() {
        componentLogger.info(Component.text("Migrating to version 24: adding guild_strikes table..."))
        val sqlCommands = mutableListOf(
            """
            CREATE TABLE IF NOT EXISTS guild_strikes (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                guild_id TEXT NOT NULL,
                player_uuid TEXT NOT NULL,
                player_name TEXT,
                punishment_type TEXT NOT NULL,
                reason TEXT,
                executor_name TEXT,
                issued_at INTEGER NOT NULL,
                litebans_entry_id INTEGER,
                active INTEGER NOT NULL DEFAULT 1
            )
            """.trimIndent(),
            "CREATE INDEX IF NOT EXISTS idx_guild_strikes_guild ON guild_strikes(guild_id);",
            "CREATE UNIQUE INDEX IF NOT EXISTS idx_guild_strikes_entry ON guild_strikes(punishment_type, litebans_entry_id);"
        )
        executeMigrationCommands(sqlCommands)
        componentLogger.info(Component.text("✓ Migration v24 complete: guild_strikes table added"))
    }

    /**
     * Migration from version 24 to version 25.
     * Adds the guild_penalties table — the audit trail of admin-applied
     * penalties (level reduction, EXP reduction, guild mute, disband).
     */
    private fun migrateToVersion25() {
        componentLogger.info(Component.text("Migrating to version 25: adding guild_penalties table..."))
        val sqlCommands = mutableListOf(
            """
            CREATE TABLE IF NOT EXISTS guild_penalties (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                guild_id TEXT NOT NULL,
                penalty_type TEXT NOT NULL,
                amount INTEGER,
                reason TEXT,
                actor_uuid TEXT NOT NULL,
                actor_name TEXT,
                created_at INTEGER NOT NULL
            )
            """.trimIndent(),
            "CREATE INDEX IF NOT EXISTS idx_guild_penalties_guild ON guild_penalties(guild_id);"
        )
        executeMigrationCommands(sqlCommands)
        componentLogger.info(Component.text("✓ Migration v25 complete: guild_penalties table added"))
    }

    private fun migrateToVersion26() {
        executeMigrationCommands(listOf(
            """
            CREATE TABLE IF NOT EXISTS quest_player_placed_blocks (
                world_id TEXT NOT NULL, x INTEGER NOT NULL, y INTEGER NOT NULL, z INTEGER NOT NULL,
                PRIMARY KEY (world_id, x, y, z)
            )
            """.trimIndent()
        ))
        componentLogger.info(Component.text("✓ Migration v26 complete: weekly quest provenance added"))
    }

    private fun migrateToVersion27() {
        executeMigrationCommands(listOf(
            """
            CREATE TABLE IF NOT EXISTS guild_experience_source_usage (
                guild_id TEXT NOT NULL,
                source_pool TEXT NOT NULL,
                period_start INTEGER NOT NULL,
                period_end INTEGER NOT NULL,
                awarded_xp INTEGER NOT NULL DEFAULT 0,
                PRIMARY KEY (guild_id, source_pool, period_start)
            )
            """.trimIndent(),
            "CREATE INDEX IF NOT EXISTS idx_guild_xp_usage_period_end ON guild_experience_source_usage(period_end);"
        ))
        componentLogger.info(Component.text("✓ Migration v27 complete: permanent XP source usage added"))
    }

    private fun migrateToVersion28() {
        executeMigrationCommands(listOf(
            """
            CREATE TABLE IF NOT EXISTS guild_bank_xp_high_water (
                guild_id TEXT NOT NULL,
                period_start INTEGER NOT NULL,
                period_end INTEGER NOT NULL,
                high_water_balance INTEGER NOT NULL DEFAULT 0,
                PRIMARY KEY (guild_id, period_start)
            )
            """.trimIndent(),
            """
            CREATE TABLE IF NOT EXISTS membership_history (
                id TEXT PRIMARY KEY,
                player_id TEXT NOT NULL,
                guild_id TEXT NOT NULL,
                joined_at TEXT NOT NULL,
                departed_at TEXT,
                departure_reason TEXT,
                recruit_xp_awarded_at TEXT
            )
            """.trimIndent(),
            "CREATE INDEX IF NOT EXISTS idx_membership_history_player ON membership_history(player_id);",
        ))
        if (!hasColumn("membership_history", "recruit_xp_awarded_at")) {
            connection.createStatement().use {
                it.executeUpdate("ALTER TABLE membership_history ADD COLUMN recruit_xp_awarded_at TEXT")
            }
        }
        componentLogger.info(Component.text("✓ Migration v28 complete: guild-wide award qualification added"))
    }

    private fun migrateToVersion29() {
        GuildGoldSchema.create(connection, mariaDb = false)
        componentLogger.info(Component.text("✓ Migration v29 complete: canonical guild-gold operations added"))
    }

    private fun migrateToVersion30() {
        ChapterLifecycleSchema.create(connection, mariaDb = false)
        componentLogger.info(Component.text("✓ Migration v30 complete: chapter lifecycle persistence added"))
    }

    private fun migrateToVersion31() {
        SeasonalEloSchema.create(connection, mariaDb = false)
        componentLogger.info(Component.text("✓ Migration v31 complete: seasonal Elo pair/result persistence added"))
    }

    private fun migrateToVersion32() {
        WarBannerSchema.create(connection, mariaDb = false)
        val updatedRanks = WarBannerSchema.backfillRankPermission(connection)
        componentLogger.info(Component.text(
            "✓ Migration v32 complete: tactical war-banner state added; " +
                "$updatedRanks existing war-management rank(s) granted PLACE_WAR_BANNER"
        ))
    }

    private fun migrateToVersion33() {
        WarNotificationSchema.create(connection, mariaDb = false)
        componentLogger.info(Component.text(
            "✓ Migration v33 complete: durable war-notification queue added"
        ))
    }

    private fun migrateToVersion34() {
        PlayerNotificationPreferenceSchema.create(connection, mariaDb = false)
        componentLogger.info(Component.text(
            "✓ Migration v34 complete: player notification preferences added"
        ))
    }

    private fun migrateToVersion35() {
        GuildDiscordRoleSchema.create(connection, mariaDb = false)
        componentLogger.info(Component.text(
            "✓ Migration v35 complete: durable guild Discord-role links added"
        ))
    }

    private fun migrateToVersion36() {
        QuestSchema.create(connection, mariaDb = false)
        componentLogger.info(Component.text("Quest persistence migrated to schema v36"))
    }

    private fun migrateToVersion37() {
        InvitationStatisticsSchema.create(connection, mariaDb = false)
        componentLogger.info(Component.text("Invitation statistics migrated to schema v37"))
    }

    private fun migrateToVersion38() {
        SpawnBannerSchema.create(connection, mariaDb = false)
        componentLogger.info(Component.text("Dynamic spawn banners migrated to schema v38"))
    }

    private fun migrateToVersion39() {
        ClaimTransferRequestSchema.create(connection, mariaDb = false)
        componentLogger.info(Component.text("Claim transfer requests migrated to schema v39"))
    }

    private fun migrateToVersion40() {
        RankClaimPermissionProfileSchema.create(connection, mariaDb = false)
        componentLogger.info(Component.text("Rank claim-permission profiles migrated to schema v40"))
    }

    private fun migrateToVersion41() {
        QuestCompletionNotificationSchema.create(connection, mariaDb = false)
        componentLogger.info(Component.text("Quest completion notifications migrated to schema v41"))
    }
}
