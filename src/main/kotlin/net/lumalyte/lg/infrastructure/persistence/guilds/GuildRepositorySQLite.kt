package net.lumalyte.lg.infrastructure.persistence.guilds

import co.aikar.idb.Database
import net.lumalyte.lg.application.errors.DatabaseOperationException
import net.lumalyte.lg.application.persistence.GuildRepository
import net.lumalyte.lg.domain.entities.Guild
import net.lumalyte.lg.domain.entities.GuildHome
import net.lumalyte.lg.domain.entities.GuildHomes
import net.lumalyte.lg.domain.entities.GuildMode
import net.lumalyte.lg.domain.entities.GuildVaultLocation
import net.lumalyte.lg.domain.entities.VaultStatus
import net.lumalyte.lg.infrastructure.persistence.getInstant
import net.lumalyte.lg.infrastructure.persistence.getInstantNotNull
import net.lumalyte.lg.infrastructure.persistence.migrations.GuildChatReconnectSettingsSchema
import net.lumalyte.lg.infrastructure.persistence.migrations.GuildDescriptionSchema
import net.lumalyte.lg.infrastructure.persistence.storage.Storage
import java.sql.SQLException
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.UUID

class GuildRepositorySQLite(
    private val storage: Storage<Database>,
    private val initialLevelXp: () -> Int,
) : GuildRepository {
    private val logger = org.slf4j.LoggerFactory.getLogger(GuildRepositorySQLite::class.java)

    constructor(storage: Storage<Database>) : this(storage, {
        net.lumalyte.lg.domain.values.ProgressionCurve.from(net.lumalyte.lg.config.ProgressionConfig())
            .experienceForNextLevel(1)
    })

    private val guilds = java.util.concurrent.ConcurrentHashMap<UUID, Guild>()
    private val recruitmentAccess by lazy { GuildRecruitmentAccessSQL(storage) }

    /** Test-only interleaving seam; unset in production. */
    @Volatile internal var beforeGenericUpdateSql: (() -> Unit)? = null

    /**
     * Format Instant as SQL datetime string compatible with both SQLite and MariaDB.
     * MariaDB requires YYYY-MM-DD HH:MM:SS format, not ISO-8601.
     */
    private fun Instant.toSqlDateTime(): String {
        return DateTimeFormatter
            .ofPattern("yyyy-MM-dd HH:mm:ss")
            .withZone(ZoneOffset.UTC)
            .format(this)
    }

    /**
     * Cache the LFG column existence check result to avoid repeated PRAGMA queries.
     * This is set once during initialization and never changes during runtime.
     */
    private val hasLfgColumns: Boolean by lazy {
        checkColumnExists("guilds", "is_open") &&
        checkColumnExists("guilds", "join_fee_enabled") &&
        checkColumnExists("guilds", "join_fee_amount")
    }

    private val hasTrackingColumn: Boolean by lazy {
        checkColumnExists("guilds", "tracking_enabled")
    }

    private val hasBankFrozenColumn: Boolean by lazy {
        checkColumnExists("guilds", "bank_frozen")
    }

    /**
     * Bannerman column lives on its own flag because LFG persistence MUST NOT be gated on it.
     * A partially-migrated DB (LFG yes, bannerman no) used to fall back to non-LFG INSERT/UPDATE
     * variants, silently dropping `is_open` / `join_fee_*` writes. The flag is consulted at
     * every site that mentions `bannerman_enabled` so an absent column is simply skipped.
     */
    private val hasBannermanColumn: Boolean by lazy {
        checkColumnExists("guilds", "bannerman_enabled")
    }

    /** SQL column-list fragment for bannerman (leading comma) — empty when the column is missing. */
    private val bannermanColumnSql: String
        get() = if (hasBannermanColumn) ", bannerman_enabled" else ""

    /** SQL VALUES-list fragment for bannerman — empty when the column is missing. */
    private val bannermanValueSql: String
        get() = if (hasBannermanColumn) ", ?" else ""

    /** SQL UPDATE assignment fragment for bannerman (trailing comma) — empty when the column is missing. */
    private val bannermanSetSql: String
        get() = if (hasBannermanColumn) "bannerman_enabled = ?, " else ""

    /** Single-element argument array for the bannerman parameter — empty when the column is missing. */
    private fun bannermanArg(guild: Guild): Array<Any?> =
        if (hasBannermanColumn) arrayOf(if (guild.bannermanEnabled) 1 else 0) else emptyArray()

    // ── gui_theme column (schema v24) ──────────────────────────────────

    private val hasGuiThemeColumn: Boolean by lazy {
        checkColumnExists("guilds", "gui_theme")
    }

    /** SQL column-list fragment for gui_theme (leading comma). */
    private val guiThemeColumnSql: String
        get() = if (hasGuiThemeColumn) ", gui_theme" else ""

    /** SQL VALUES-list fragment for gui_theme. */
    private val guiThemeValueSql: String
        get() = if (hasGuiThemeColumn) ", ?" else ""

    /** SQL UPDATE assignment fragment for gui_theme (trailing comma). */
    private val guiThemeSetSql: String
        get() = if (hasGuiThemeColumn) "gui_theme = ?, " else ""

    /** Single-element argument array for the gui_theme parameter. */
    private fun guiThemeArg(guild: Guild): Array<Any?> =
        if (hasGuiThemeColumn) arrayOf(guild.guiTheme.name) else emptyArray()

    init {
        createGuildTable()
        storage.connection.connection.use {
            it.ensureGuildVaultSchema()
            GuildChatReconnectSettingsSchema.create(it)
            GuildDiscordBindings.create(it)
            GuildDescriptionSchema.ensure(it)
        }
        createGuildHomesTable()
        migrateTrackingColumn()
        migrateBankFrozenColumn()
        migrateAllyHomeColumns()
        migrateGuiThemeColumn()
        repairShiftedInsertColumns()
        preload()
    }

    /**
     * Database-agnostic column existence check.
     * Uses INFORMATION_SCHEMA for MariaDB or PRAGMA for SQLite.
     */
    private fun checkColumnExists(tableName: String, columnName: String): Boolean {
        return try {
            // Try MariaDB/MySQL INFORMATION_SCHEMA approach first
            try {
                val rows = storage.connection.getResults("""
                    SELECT COLUMN_NAME
                    FROM INFORMATION_SCHEMA.COLUMNS
                    WHERE TABLE_SCHEMA = DATABASE()
                    AND TABLE_NAME = ?
                    AND COLUMN_NAME = ?
                """.trimIndent(), tableName, columnName)
                return rows.isNotEmpty()
            } catch (e: Exception) {
                // Fall back to SQLite PRAGMA approach
                val rows = storage.connection.getResults("PRAGMA table_info($tableName)")
                rows.forEach { row ->
                    val name = row.getString("name")
                    if (name == columnName) {
                        return true
                    }
                }
                false
            }
        } catch (e: Exception) {
            logger.warn("Failed to check column existence: ${e.message}")
            false
        }
    }
    
    private fun createGuildTable() {
        val sql = """
            CREATE TABLE IF NOT EXISTS guilds (
                id TEXT PRIMARY KEY,
                name TEXT NOT NULL UNIQUE,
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
        """.trimIndent()
        
        try {
            storage.connection.executeUpdate(sql)
        } catch (e: SQLException) {
            throw DatabaseOperationException("Failed to create guilds table", e)
        }
    }
    
    /**
     * Creates the `guild_homes` table if it doesn't exist. This is the primary store
     * for guild homes (introduced in schema v19); the legacy `guilds.home_*` columns
     * remain in place as a single-home fallback for one release.
     */
    private fun createGuildHomesTable() {
        val sql = """
            CREATE TABLE IF NOT EXISTS guild_homes (
                guild_id TEXT NOT NULL,
                name TEXT NOT NULL,
                world_id TEXT NOT NULL,
                x INTEGER NOT NULL,
                y INTEGER NOT NULL,
                z INTEGER NOT NULL,
                allowed_ranks TEXT,
                PRIMARY KEY (guild_id, name),
                FOREIGN KEY (guild_id) REFERENCES guilds(id) ON DELETE CASCADE
            );
        """.trimIndent()

        try {
            storage.connection.executeUpdate(sql)
            storage.connection.executeUpdate(
                "CREATE INDEX IF NOT EXISTS idx_guild_homes_guild_id ON guild_homes(guild_id)"
            )
        } catch (e: SQLException) {
            throw DatabaseOperationException("Failed to create guild_homes table", e)
        }
    }

    private fun migrateTrackingColumn() {
        // Always attempt ALTER TABLE; catch "duplicate column" silently so re-runs are safe.
        try {
            storage.connection.executeUpdate(
                "ALTER TABLE guilds ADD COLUMN tracking_enabled INTEGER NOT NULL DEFAULT 1"
            )
        } catch (e: Exception) {
            val msg = e.message.orEmpty()
            if (!msg.contains("duplicate column", ignoreCase = true) &&
                !msg.contains("already exists", ignoreCase = true)) {
                logger.warn("Failed to add tracking_enabled column: $msg")
            }
        }
    }

    private fun migrateBankFrozenColumn() {
        // Always attempt ALTER TABLE; catch "duplicate column" silently so re-runs are safe.
        try {
            storage.connection.executeUpdate(
                "ALTER TABLE guilds ADD COLUMN bank_frozen INTEGER NOT NULL DEFAULT 0"
            )
        } catch (e: Exception) {
            val msg = e.message.orEmpty()
            if (!msg.contains("duplicate column", ignoreCase = true) &&
                !msg.contains("already exists", ignoreCase = true)) {
                logger.warn("Failed to add bank_frozen column: $msg")
            }
        }
    }

    private fun migrateAllyHomeColumns() {
        val columns = listOf(
            "ally_home_world TEXT",
            "ally_home_x INTEGER",
            "ally_home_y INTEGER",
            "ally_home_z INTEGER",
            "ally_home_allowed_guilds TEXT"
        )
        for (colDef in columns) {
            try {
                storage.connection.executeUpdate("ALTER TABLE guilds ADD COLUMN $colDef")
            } catch (e: Exception) {
                val msg = e.message.orEmpty()
                if (!msg.contains("duplicate column", ignoreCase = true) &&
                    !msg.contains("already exists", ignoreCase = true)) {
                    logger.warn("Failed to add ally home column: $msg")
                }
            }
        }
    }

    private fun migrateGuiThemeColumn() {
        try {
            storage.connection.executeUpdate(
                "ALTER TABLE guilds ADD COLUMN gui_theme TEXT NOT NULL DEFAULT 'NEUTRAL'"
            )
        } catch (e: Exception) {
            val msg = e.message.orEmpty()
            if (!msg.contains("duplicate column", ignoreCase = true) &&
                !msg.contains("already exists", ignoreCase = true)) {
                logger.warn("Failed to add gui_theme column: $msg")
            }
        }
    }

    /**
     * Earlier inserts passed gui_theme before the ally-home values, so new guilds stored
     * their theme name in ally_home_world and the allowed-guilds list in gui_theme.
     * A theme name can never be a world UUID, so those rows are recognisable; put the
     * theme back and clear the ally home the guild never set. Idempotent.
     */
    private fun repairShiftedInsertColumns() {
        if (!hasGuiThemeColumn) return
        val themes = net.lumalyte.lg.utils.GuiTheme.entries.map { it.name }
        try {
            val repaired = storage.connection.executeUpdate(
                "UPDATE guilds SET gui_theme = ally_home_world, ally_home_world = NULL, ally_home_x = NULL, " +
                    "ally_home_y = NULL, ally_home_z = NULL, ally_home_allowed_guilds = '' " +
                    "WHERE ally_home_world IN (${themes.joinToString(",") { "?" }})",
                *themes.toTypedArray(),
            )
            if (repaired > 0) logger.info("Repaired $repaired guild row(s) written with shifted theme/ally-home columns")
        } catch (e: SQLException) {
            logger.warn("Could not repair guild rows with shifted theme/ally-home columns: ${e.message}")
        }
    }

    private fun preload() {
        val sql = "SELECT * FROM guilds"

        try {
            // Pre-load every guild's homes from guild_homes in a single pass to avoid
            // N+1 queries during startup.
            val homesByGuild = loadAllGuildHomes()

            val results = storage.connection.getResults(sql)
            for (result in results) {
                val guild = mapResultSetToGuild(result, homesByGuild)
                guilds[guild.id] = guild
            }
        } catch (e: SQLException) {
            throw DatabaseOperationException("Failed to preload guilds", e)
        }
    }

    /**
     * Loads every row from `guild_homes` and groups them by guild id. Returns an empty
     * map if the table doesn't exist (e.g. someone is running this build against an
     * un-migrated DB) — `mapResultSetToGuild` will fall back to the legacy columns.
     */
    private fun loadAllGuildHomes(): Map<UUID, GuildHomes> {
        val byGuild = mutableMapOf<UUID, MutableMap<String, GuildHome>>()
        try {
            val rows = storage.connection.getResults(
                "SELECT guild_id, name, world_id, x, y, z, allowed_ranks FROM guild_homes"
            )
            for (row in rows) {
                val guildId = UUID.fromString(row.getString("guild_id"))
                val homeName = row.getString("name")
                val worldId = UUID.fromString(row.getString("world_id"))
                val x = row.getInt("x")
                val y = row.getInt("y")
                val z = row.getInt("z")
                val allowedCsv = row.getString("allowed_ranks").orEmpty()
                val allowedRankIds = allowedCsv.split(",")
                    .mapNotNull { token ->
                        val trimmed = token.trim()
                        if (trimmed.isEmpty()) null else try {
                            UUID.fromString(trimmed)
                        } catch (e: IllegalArgumentException) {
                            logger.warn("Ignoring invalid allowed_ranks UUID '$trimmed' for guild '$guildId' home '$homeName': ${e.message}")
                            null
                        }
                    }
                    .toSet()
                val home = GuildHome(worldId, net.lumalyte.lg.domain.values.Position3D(x, y, z), allowedRankIds)
                byGuild.getOrPut(guildId) { mutableMapOf() }[homeName] = home
            }
        } catch (e: SQLException) {
            // Table may not exist on a freshly upgraded plugin running against a stale DB.
            // Fall back to legacy columns by returning an empty map.
            logger.warn("guild_homes preload failed (continuing with legacy columns): ${e.message}")
            return emptyMap()
        }
        return byGuild.mapValues { (_, m) -> GuildHomes(m.toMap()) }
    }

    /**
     * Replaces all rows for the given guild in `guild_homes` with the entries from
     * the in-memory model. Called only when inserting a guild with homes.
     *
     * The DELETE + re-INSERT pair runs inside a single SQLite transaction so that a
     * mid-loop INSERT failure cannot leave the table empty (which would silently
     * wipe every named home — the legacy `guilds.home_*` columns only cover the
     * default home). On any failure the transaction is rolled back and the caller
     * sees a thrown SQLException, which the outer `add`/`update` catch translates
     * to a `false` return so the in-memory cache stays in sync with the DB.
     */
    private fun writeGuildHomes(guild: Guild) {
        val deleteSql = "DELETE FROM guild_homes WHERE guild_id = ?"
        val insertSql = """
            INSERT INTO guild_homes (guild_id, name, world_id, x, y, z, allowed_ranks)
            VALUES (?, ?, ?, ?, ?, ?, ?)
        """.trimIndent()
        val committed = storage.connection.createTransaction { stmt ->
            stmt.executeUpdateQuery(deleteSql, guild.id.toString())
            for ((homeName, home) in guild.homes.homes) {
                stmt.executeUpdateQuery(
                    insertSql,
                    guild.id.toString(),
                    homeName,
                    home.worldId.toString(),
                    home.position.x,
                    home.position.y,
                    home.position.z,
                    home.allowedRankIds.joinToString(",") { it.toString() }
                )
            }
            true
        }
        if (!committed) {
            throw SQLException("guild_homes write transaction did not commit for ${guild.id}")
        }
    }

    private fun mapResultSetToGuild(
        rs: co.aikar.idb.DbRow,
        homesByGuild: Map<UUID, GuildHomes> = emptyMap()
    ): Guild {
        val id = UUID.fromString(rs.getString("id"))
        val name = rs.getString("name")
        val banner = rs.getString("banner")
        val emoji = rs.getString("emoji")
        val tag = rs.getString("tag")
        val level = rs.getInt("level")
        val bankBalance = rs.getInt("bank_balance")
        // REQ-290: guild modes are removed; every guild reads as Hostile, so no Peaceful gate (war,
        // PvP protection) applies, whatever an older build saved.
        val mode = GuildMode.HOSTILE
        val modeChangedAt = rs.getInstant("mode_changed_at")
        val createdAt = rs.getInstantNotNull("created_at")

        // Prefer rows from the new `guild_homes` table (supports multiple named homes).
        // Fall back to the legacy `guilds.home_*` columns when no rows exist for this guild,
        // mapping the legacy single home to the name "main" for backward compatibility.
        val preloadedHomes = homesByGuild[id]
        val homes = when {
            preloadedHomes != null && preloadedHomes.hasHomes() -> preloadedHomes
            rs.getString("home_world") != null -> {
                val worldId = UUID.fromString(rs.getString("home_world"))
                val x = rs.getInt("home_x")
                val y = rs.getInt("home_y")
                val z = rs.getInt("home_z")
                val mainHome = GuildHome(worldId, net.lumalyte.lg.domain.values.Position3D(x, y, z))
                GuildHomes(mapOf("main" to mainHome))
            }
            else -> GuildHomes.EMPTY
        }

        // Parse vault status
        val vaultStatusStr = rs.getString("vault_status")
        val vaultStatus = vaultStatusStr?.let {
            try {
                VaultStatus.valueOf(it.uppercase())
            } catch (e: IllegalArgumentException) {
                VaultStatus.NEVER_PLACED
            }
        } ?: VaultStatus.NEVER_PLACED

        // Parse vault chest location
        val vaultChestWorldStr = rs.getString("vault_chest_world")
        val vaultChestLocation = if (vaultChestWorldStr != null) {
            try {
                GuildVaultLocation(
                    worldId = UUID.fromString(vaultChestWorldStr),
                    x = rs.getInt("vault_chest_x"),
                    y = rs.getInt("vault_chest_y"),
                    z = rs.getInt("vault_chest_z")
                )
            } catch (e: SQLException) {
                null
            }
        } else {
            null
        }

        // Parse isOpen (default to false for existing guilds)
        val isOpen = try {
            rs.guildAccessFlag()
        } catch (e: Exception) {
            false
        }

        // Parse join fee settings (default to disabled for existing guilds)
        val joinFeeEnabled = try {
            rs.get<Int?>("join_fee_enabled")?.let { it == 1 } ?: false
        } catch (e: Exception) {
            false
        }

        val joinFeeAmount = try {
            rs.get<Int?>("join_fee_amount") ?: 0
        } catch (e: Exception) {
            0
        }

        val bannermanEnabled = try {
            rs.get<Int?>("bannerman_enabled")?.let { it == 1 } ?: false
        } catch (e: Exception) {
            false
        }

        // Parse tracking_enabled (default to true for existing guilds)
        val trackingEnabled = try {
            rs.get<Int?>("tracking_enabled")?.let { it == 1 } ?: true
        } catch (e: Exception) {
            true
        }

        // Parse bank_frozen (default to false for existing guilds)
        val bankFrozen = try {
            rs.get<Int?>("bank_frozen")?.let { it == 1 } ?: false
        } catch (e: Exception) {
            false
        }

        // Parse ally home (explicitly set home for allied guilds to teleport to)
        val allyHome = try {
            val allyWorldStr = rs.getString("ally_home_world")
            if (allyWorldStr != null) {
                GuildHome(
                    worldId = UUID.fromString(allyWorldStr),
                    position = net.lumalyte.lg.domain.values.Position3D(
                        rs.getInt("ally_home_x"),
                        rs.getInt("ally_home_y"),
                        rs.getInt("ally_home_z")
                    )
                )
            } else null
        } catch (e: Exception) {
            null
        }

        val allyHomeAllowedGuilds: Set<UUID> = try {
            val csv = rs.getString("ally_home_allowed_guilds").orEmpty()
            csv.split(",")
                .mapNotNull { token ->
                    val trimmed = token.trim()
                    if (trimmed.isEmpty()) null else try {
                        UUID.fromString(trimmed)
                    } catch (ex: IllegalArgumentException) {
                        logger.warn("Ignoring invalid ally_home_allowed_guilds UUID '$trimmed' for guild '$id': ${ex.message}")
                        null
                    }
                }
                .toSet()
        } catch (e: SQLException) {
            // Column may not exist yet on a freshly upgraded plugin running against a stale DB.
            logger.warn("Failed to load ally_home_allowed_guilds for guild '$id': ${e.message}")
            emptySet()
        }

        // Parse gui_theme (default to NEUTRAL for existing guilds)
        val guiTheme = try {
            val themeStr = rs.getString("gui_theme")
            if (themeStr != null) net.lumalyte.lg.utils.GuiTheme.fromKey(themeStr) else net.lumalyte.lg.utils.GuiTheme.DEFAULT
        } catch (e: Exception) {
            net.lumalyte.lg.utils.GuiTheme.DEFAULT
        }

        // Debug logging for vault data loading
        logger.debug("Loading guild '{}': vault_status '{}' -> {}, vault_chest_world '{}', vault_chest_location {}",
            name, vaultStatusStr, vaultStatus, vaultChestWorldStr, vaultChestLocation)

        return Guild(
            id = id,
            name = name,
            banner = banner,
            emoji = emoji,
            tag = tag,
            description = rs.getString("description"),
            homes = homes,
            level = level,
            bankBalance = bankBalance,
            mode = mode,
            modeChangedAt = modeChangedAt,
            createdAt = createdAt,
            vaultStatus = vaultStatus,
            vaultChestLocation = vaultChestLocation,
            isOpen = isOpen,
            joinFeeEnabled = joinFeeEnabled,
            joinFeeAmount = joinFeeAmount,
            trackingEnabled = trackingEnabled,
            bankFrozen = bankFrozen,
            bannermanEnabled = bannermanEnabled,
            allyHome = allyHome,
            allyHomeAllowedGuilds = allyHomeAllowedGuilds,
            guiTheme = guiTheme
        )
    }

    override fun refreshCachedLevel(guildId: UUID) {
        if (!guilds.containsKey(guildId)) return
        val row = storage.connection.getResults("SELECT level FROM guilds WHERE id = ?", guildId.toString()).firstOrNull() ?: return
        guilds.computeIfPresent(guildId) { _, latest -> latest.copy(level = row.getInt("level")) }
    }

    override fun getAll(): Set<Guild> = guilds.values.toSet()

    @Synchronized
    override fun refreshCachedAccess(guildId: UUID) {
        if (!guilds.containsKey(guildId)) return
        val row = storage.connection.getFirstRow("SELECT is_open FROM guilds WHERE id = ?", guildId.toString()) ?: return
        guilds.computeIfPresent(guildId) { _, latest -> latest.copy(isOpen = row.guildAccessFlag()) }
    }

    @Synchronized
    override fun updateAccess(guildId: UUID, isOpen: Boolean): Boolean {
        return try {
            val changed = recruitmentAccess.setOpen(guildId, isOpen)
            if (changed) refreshCachedAccess(guildId)
            changed
        } catch (failure: SQLException) {
            throw DatabaseOperationException("Could not synchronize guild access", failure)
        }
    }
    
    override fun getById(id: UUID): Guild? = guilds[id]
    
    @Synchronized
    override fun updateHomes(guildId: UUID, expected: GuildHomes, replacement: GuildHomes): Boolean {
        var refreshed: GuildHomes? = null
        val updated = writeNamedHomes(guildId) { db, current ->
            if (current != expected) {
                refreshed = current
                return@writeNamedHomes null
            }
            db.prepareStatement("DELETE FROM guild_homes WHERE guild_id = ?").use {
                it.setString(1, guildId.toString())
                it.executeUpdate()
            }
            db.prepareStatement(
                "INSERT INTO guild_homes (guild_id, name, world_id, x, y, z, allowed_ranks) VALUES (?, ?, ?, ?, ?, ?, ?)"
            ).use { stmt ->
                for ((name, home) in replacement.homes) {
                    stmt.setString(1, guildId.toString())
                    stmt.setString(2, name)
                    stmt.setString(3, home.worldId.toString())
                    stmt.setInt(4, home.position.x)
                    stmt.setInt(5, home.position.y)
                    stmt.setInt(6, home.position.z)
                    stmt.setString(7, home.allowedRankIds.joinToString(","))
                    if (stmt.executeUpdate() != 1) return@writeNamedHomes null
                }
            }
            replacement
        }
        // A rejected compare-and-set never retries the stale mutation. Refresh only the
        // persisted homes so the caller can reread and issue a new, reauthorized request.
        refreshed?.let { committed ->
            guilds.computeIfPresent(guildId) { _, latest -> latest.copy(homes = committed) }
        }
        return updated
    }

    @Synchronized
    override fun renameHome(guildId: UUID, oldName: String, newName: String): Boolean =
        writeNamedHomes(guildId) { db, current ->
            if (!current.canRename(oldName, newName) ||
                readGuildHomeAccessState(db, guildId, oldName).locked
            ) return@writeNamedHomes null
            // SQL identifiers below are selected internally, never supplied by the command.
            fun move(table: String, key: String): Int {
                db.prepareStatement("SELECT $key FROM $table WHERE guild_id = ? AND LOWER($key) = LOWER(?)").use {
                    it.setString(1, guildId.toString())
                    it.setString(2, newName)
                    it.executeQuery().use { rows ->
                        while (rows.next()) if (rows.getString(1) != oldName) return -1
                    }
                }
                return db.prepareStatement("UPDATE $table SET $key = ? WHERE guild_id = ? AND $key = ?").use {
                    it.setString(1, newName)
                    it.setString(2, guildId.toString())
                    it.setString(3, oldName)
                    it.executeUpdate()
                }
            }
            if (move("guild_homes", "name") != 1 ||
                move("guild_home_activations", "home_name") !in 0..1 ||
                move("guild_home_access_grants", "home_name") !in 0..1 ||
                move("guild_outpost_acquisitions", "assigned_home_name") !in 0..1
            ) return@writeNamedHomes null
            GuildHomes(current.homes.mapKeys { (key, _) -> if (key == oldName) newName else key })
        }

    /**
     * The per-guild database write lock serializes named-home changes even from distinct
     * repository instances. The expected snapshot is checked against persisted rows, not
     * against this instance's cache. The backwards-compatible mirror shares the transaction.
     */
    private fun writeNamedHomes(
        guildId: UUID,
        change: (java.sql.Connection, GuildHomes) -> GuildHomes?,
    ): Boolean = try {
        val homes = storage.connection.connection.use { db ->
            val auto = db.autoCommit
            db.autoCommit = false
            try {
                if (!lockNamedHomeGuild(db, storage.dialect, guildId)) {
                    db.rollback()
                    return false
                }
                // Match preload: named homes supersede the legacy mirror, even if the latter is stale.
                val rows = readHomeSnapshot(db, guildId)
                val current = if (rows.isEmpty()) readLegacyHome(db, guildId) else GuildHomes(rows)
                val updated = change(db, current)
                if (updated == null) {
                    db.rollback()
                    return false
                }
                val mirror = updated.defaultHome
                db.prepareStatement("UPDATE guilds SET home_world = ?, home_x = ?, home_y = ?, home_z = ? WHERE id = ?").use {
                    it.setString(1, mirror?.worldId?.toString())
                    it.setObject(2, mirror?.position?.x)
                    it.setObject(3, mirror?.position?.y)
                    it.setObject(4, mirror?.position?.z)
                    it.setString(5, guildId.toString())
                    it.executeUpdate()
                }
                db.commit()
                updated
            } catch (error: Exception) {
                db.rollback()
                throw error
            } finally {
                db.autoCommit = auto
            }
        }
        guilds.computeIfPresent(guildId) { _, latest -> latest.copy(homes = homes) }
        true
    } catch (error: SQLException) {
        logger.error("Failed to write named homes for guild $guildId", error)
        false
    }

    private fun readLegacyHome(db: java.sql.Connection, guildId: UUID): GuildHomes =
        db.prepareStatement("SELECT home_world, home_x, home_y, home_z FROM guilds WHERE id = ?").use {
            it.setString(1, guildId.toString())
            it.executeQuery().use { rows ->
                if (!rows.next()) throw SQLException("Locked guild $guildId disappeared")
                val world = rows.getString("home_world") ?: return GuildHomes.EMPTY
                val position = net.lumalyte.lg.domain.values.Position3D(
                    rows.getInt("home_x"), rows.getInt("home_y"), rows.getInt("home_z"),
                )
                GuildHomes(mapOf("main" to GuildHome(UUID.fromString(world), position)))
            }
        }

    private fun readHomeSnapshot(db: java.sql.Connection, guildId: UUID): Map<String, GuildHome> =
        db.prepareStatement("SELECT name, world_id, x, y, z, allowed_ranks FROM guild_homes WHERE guild_id = ?").use {
            it.setString(1, guildId.toString())
            it.executeQuery().use { rows ->
                buildMap {
                    while (rows.next()) {
                        val ranks = rows.getString("allowed_ranks").orEmpty().split(",").mapNotNull { token ->
                            runCatching { UUID.fromString(token.trim()) }.getOrNull()
                        }.toSet()
                        put(rows.getString("name"), GuildHome(
                            UUID.fromString(rows.getString("world_id")),
                            net.lumalyte.lg.domain.values.Position3D(rows.getInt("x"), rows.getInt("y"), rows.getInt("z")),
                            ranks,
                        ))
                    }
                }
            }
        }

    override fun getByName(name: String): Guild? = guilds.values.find { it.name.equals(name, ignoreCase = true) }
    
    override fun getByPlayer(playerId: UUID): Set<Guild> {
        // Query guild IDs from members table, then get guilds from cache
        val sql = "SELECT guild_id FROM members WHERE player_id = ?"

        return try {
            val results = storage.connection.getResults(sql, playerId.toString())
            val guildSet = mutableSetOf<Guild>()
            for (result in results) {
                val guildId = UUID.fromString(result.getString("guild_id"))
                guilds[guildId]?.let { guildSet.add(it) }
            }
            guildSet
        } catch (e: SQLException) {
            throw DatabaseOperationException("Failed to get guilds for player $playerId", e)
        }
    }
    
    private fun interface GuildSqlWriter {
        fun executeUpdate(sql: String, vararg args: Any?): Int
    }

    private val creationHistory by lazy { GuildCreationHistorySQL(storage) }

    override fun creationCooldownUntil(playerId: UUID) = creationHistory.cooldownUntil(playerId)

    @Synchronized
    override fun addCreated(guild: Guild, creatorId: UUID): Boolean = addCreatedInternal(guild, creatorId, false)

    @Synchronized
    override fun addCreatedBypassingCooldown(guild: Guild, creatorId: UUID): Boolean = addCreatedInternal(guild, creatorId, true)

    private fun addCreatedInternal(guild: Guild, creatorId: UUID, bypassCooldown: Boolean): Boolean = try {
        require(guild.homes.homes.isEmpty()) { "New guild must not contain activated homes" }
        val added = creationHistory.create(guild.id, creatorId, guild.createdAt, bypassCooldown) { connection ->
            val inserted = insertGuild(guild, GuildSqlWriter { sql, args ->
                connection.prepareStatement(sql).use { statement ->
                    args.forEachIndexed { index, value -> statement.setObject(index + 1, value) }
                    statement.executeUpdate()
                }
            }, false)
            if (!inserted) {
                false
            } else {
                connection.prepareStatement(
                    "INSERT INTO guild_reward_accounts (guild_id, version, initial_home_capacity, prestige_count) VALUES (?, 0, 1, 0)"
                ).use { statement ->
                    statement.setString(1, guild.id.toString())
                    check(statement.executeUpdate() == 1) {
                        "Failed to initialize reward account for new guild ${guild.id}"
                    }
                }
                val nextLevelXp = initialLevelXp()
                require(nextLevelXp >= 0) { "Invalid initial progression threshold" }
                connection.prepareStatement("""
                    INSERT INTO guild_progression
                    (guild_id, total_experience, current_level, experience_this_level,
                     experience_for_next_level, last_level_up, total_level_ups,
                     unlocked_perks, created_at, last_updated)
                    VALUES (?, 0, 1, 0, ?, NULL, 0, '[]', ?, ?)
                """.trimIndent()).use { statement ->
                    statement.setString(1, guild.id.toString())
                    statement.setInt(2, nextLevelXp)
                    val timestamp: Any = if (storage.dialect == net.lumalyte.lg.infrastructure.persistence.storage.SqlDialect.MARIADB)
                        java.sql.Timestamp.from(guild.createdAt) else guild.createdAt.toEpochMilli()
                    statement.setObject(3, timestamp)
                    statement.setObject(4, timestamp)
                    check(statement.executeUpdate() == 1) { "Failed to initialize guild progression" }
                }
                true
            }
        }
        if (added) guilds[guild.id] = guild
        added
    } catch (error: GuildCreationTransactionUncertainException) {
        org.slf4j.LoggerFactory.getLogger(GuildRepositorySQLite::class.java)
            .error("Uncertain creation for guild {} by creator {}", guild.id, creatorId, error)
        throw error
    } catch (_: Exception) { false }

    @Synchronized
    override fun removeWithCreationCooldown(guildId: UUID,
        policy: net.lumalyte.lg.domain.values.GuildCreationCooldown, deletedAt: Instant): Boolean = try {
        val removed = creationHistory.delete(guildId, policy, deletedAt) { connection ->
            lockGuildBeforeDeletion(connection, guildId)
            // These writes share the cooldown transaction; caches/world change only after commit.
            connection.prepareStatement("UPDATE membership_history SET departed_at = ?, departure_reason = 'DISBANDED' WHERE guild_id = ? AND departed_at IS NULL").use {
                it.setString(1, deletedAt.toString())
                it.setString(2, guildId.toString())
                it.executeUpdate()
            }
            for (table in listOf("members", "ranks", "guild_homes")) {
                connection.prepareStatement("DELETE FROM $table WHERE guild_id = ?").use {
                    it.setString(1, guildId.toString())
                    it.executeUpdate()
                }
            }
            connection.deleteGuildRelations(guildId)
            GuildChatReconnectSettingsSchema.delete(connection, guildId)
            GuildDiscordBindings.clear(connection, guildId)
            // REQ-163: keep a prestiged guild's name before its reward account goes.
            net.lumalyte.lg.infrastructure.persistence.migrations.PrestigeTombstoneSchema
                .recordIfPrestiged(connection, guildId, deletedAt)
            deleteRewardOwnershipState(connection, guildId)
            connection.prepareStatement("DELETE FROM guild_cosmetic_unlocks WHERE guild_id = ?").use {
                it.setString(1, guildId.toString())
                it.executeUpdate()
            }
            connection.prepareStatement("DELETE FROM guilds WHERE id = ?").use {
                it.setString(1, guildId.toString())
                it.executeUpdate() == 1
            }
        }
        if (removed) guilds.remove(guildId)
        removed
    } catch (_: Exception) { false }

    override fun add(guild: Guild): Boolean = insertGuild(guild,
        GuildSqlWriter { sql, args -> storage.connection.executeUpdate(sql, *args) }, true)
    private fun insertGuild(guild: Guild, writer: GuildSqlWriter, publish: Boolean): Boolean {
        // Use cached column existence check
        val sql = if (hasLfgColumns && hasTrackingColumn && hasBankFrozenColumn) {
            """
            INSERT INTO guilds (id, name, description, banner, emoji, tag, home_world, home_x, home_y, home_z, level, bank_balance, mode, mode_changed_at, created_at, is_open, join_fee_enabled, join_fee_amount, tracking_enabled, bank_frozen${bannermanColumnSql}, ally_home_world, ally_home_x, ally_home_y, ally_home_z, ally_home_allowed_guilds${guiThemeColumnSql})
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?${bannermanValueSql}, ?, ?, ?, ?, ?${guiThemeValueSql})
            """.trimIndent()
        } else if (hasLfgColumns && hasTrackingColumn) {
            """
            INSERT INTO guilds (id, name, description, banner, emoji, tag, home_world, home_x, home_y, home_z, level, bank_balance, mode, mode_changed_at, created_at, is_open, join_fee_enabled, join_fee_amount, tracking_enabled${bannermanColumnSql}, ally_home_world, ally_home_x, ally_home_y, ally_home_z, ally_home_allowed_guilds${guiThemeColumnSql})
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?${bannermanValueSql}, ?, ?, ?, ?, ?${guiThemeValueSql})
            """.trimIndent()
        } else if (hasLfgColumns) {
            """
            INSERT INTO guilds (id, name, description, banner, emoji, tag, home_world, home_x, home_y, home_z, level, bank_balance, mode, mode_changed_at, created_at, is_open, join_fee_enabled, join_fee_amount${bannermanColumnSql}, ally_home_world, ally_home_x, ally_home_y, ally_home_z, ally_home_allowed_guilds${guiThemeColumnSql})
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?${bannermanValueSql}, ?, ?, ?, ?, ?${guiThemeValueSql})
            """.trimIndent()
        } else if (hasTrackingColumn) {
            """
            INSERT INTO guilds (id, name, description, banner, emoji, tag, home_world, home_x, home_y, home_z, level, bank_balance, mode, mode_changed_at, created_at, tracking_enabled, ally_home_world, ally_home_x, ally_home_y, ally_home_z, ally_home_allowed_guilds${guiThemeColumnSql})
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?${guiThemeValueSql})
            """.trimIndent()
        } else {
            """
            INSERT INTO guilds (id, name, description, banner, emoji, tag, home_world, home_x, home_y, home_z, level, bank_balance, mode, mode_changed_at, created_at, ally_home_world, ally_home_x, ally_home_y, ally_home_z, ally_home_allowed_guilds${guiThemeColumnSql})
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?${guiThemeValueSql})
            """.trimIndent()
        }

        return try {
            // Extract main home for backward compatibility with existing schema
            val mainHome = guild.homes.defaultHome

            val rowsAffected = if (hasLfgColumns && hasTrackingColumn && hasBankFrozenColumn) {
                writer.executeUpdate(sql,
                    guild.id.toString(),
                    guild.name,
                    guild.description,
                    guild.banner,
                    guild.emoji,
                    guild.tag,
                    mainHome?.worldId?.toString(),
                    mainHome?.position?.x,
                    mainHome?.position?.y,
                    mainHome?.position?.z,
                    guild.level,
                    guild.bankBalance,
                    guild.mode.name.lowercase(),
                    guild.modeChangedAt?.toSqlDateTime(),
                    guild.createdAt.toSqlDateTime(),
                    if (guild.isOpen) 1 else 0,
                    if (guild.joinFeeEnabled) 1 else 0,
                    guild.joinFeeAmount,
                    if (guild.trackingEnabled) 1 else 0,
                    if (guild.bankFrozen) 1 else 0,
                    *bannermanArg(guild),
                    guild.allyHome?.worldId?.toString(),
                    guild.allyHome?.position?.x,
                    guild.allyHome?.position?.y,
                    guild.allyHome?.position?.z,
                    guild.allyHomeAllowedGuilds.joinToString(",") { it.toString() },
                    // gui_theme is the last column in every INSERT above.
                    *guiThemeArg(guild)
                )
            } else if (hasLfgColumns && hasTrackingColumn) {
                writer.executeUpdate(sql,
                    guild.id.toString(),
                    guild.name,
                    guild.description,
                    guild.banner,
                    guild.emoji,
                    guild.tag,
                    mainHome?.worldId?.toString(),
                    mainHome?.position?.x,
                    mainHome?.position?.y,
                    mainHome?.position?.z,
                    guild.level,
                    guild.bankBalance,
                    guild.mode.name.lowercase(),
                    guild.modeChangedAt?.toSqlDateTime(),
                    guild.createdAt.toSqlDateTime(),
                    if (guild.isOpen) 1 else 0,
                    if (guild.joinFeeEnabled) 1 else 0,
                    guild.joinFeeAmount,
                    if (guild.trackingEnabled) 1 else 0,
                    *bannermanArg(guild),
                    guild.allyHome?.worldId?.toString(),
                    guild.allyHome?.position?.x,
                    guild.allyHome?.position?.y,
                    guild.allyHome?.position?.z,
                    guild.allyHomeAllowedGuilds.joinToString(",") { it.toString() },
                    // gui_theme is the last column in every INSERT above.
                    *guiThemeArg(guild)
                )
            } else if (hasLfgColumns) {
                writer.executeUpdate(sql,
                    guild.id.toString(),
                    guild.name,
                    guild.description,
                    guild.banner,
                    guild.emoji,
                    guild.tag,
                    mainHome?.worldId?.toString(),
                    mainHome?.position?.x,
                    mainHome?.position?.y,
                    mainHome?.position?.z,
                    guild.level,
                    guild.bankBalance,
                    guild.mode.name.lowercase(),
                    guild.modeChangedAt?.toSqlDateTime(),
                    guild.createdAt.toSqlDateTime(),
                    if (guild.isOpen) 1 else 0,
                    if (guild.joinFeeEnabled) 1 else 0,
                    guild.joinFeeAmount,
                    *bannermanArg(guild),
                    guild.allyHome?.worldId?.toString(),
                    guild.allyHome?.position?.x,
                    guild.allyHome?.position?.y,
                    guild.allyHome?.position?.z,
                    guild.allyHomeAllowedGuilds.joinToString(",") { it.toString() },
                    // gui_theme is the last column in every INSERT above.
                    *guiThemeArg(guild)
                )
            } else if (hasTrackingColumn) {
                writer.executeUpdate(sql,
                    guild.id.toString(),
                    guild.name,
                    guild.description,
                    guild.banner,
                    guild.emoji,
                    guild.tag,
                    mainHome?.worldId?.toString(),
                    mainHome?.position?.x,
                    mainHome?.position?.y,
                    mainHome?.position?.z,
                    guild.level,
                    guild.bankBalance,
                    guild.mode.name.lowercase(),
                    guild.modeChangedAt?.toSqlDateTime(),
                    guild.createdAt.toSqlDateTime(),
                    if (guild.trackingEnabled) 1 else 0,
                    guild.allyHome?.worldId?.toString(),
                    guild.allyHome?.position?.x,
                    guild.allyHome?.position?.y,
                    guild.allyHome?.position?.z,
                    guild.allyHomeAllowedGuilds.joinToString(",") { it.toString() },
                    // gui_theme is the last column in every INSERT above.
                    *guiThemeArg(guild)
                )
            } else {
                writer.executeUpdate(sql,
                    guild.id.toString(),
                    guild.name,
                    guild.description,
                    guild.banner,
                    guild.emoji,
                    guild.tag,
                    mainHome?.worldId?.toString(),
                    mainHome?.position?.x,
                    mainHome?.position?.y,
                    mainHome?.position?.z,
                    guild.level,
                    guild.bankBalance,
                    guild.mode.name.lowercase(),
                    guild.modeChangedAt?.toSqlDateTime(),
                    guild.createdAt.toSqlDateTime(),
                    guild.allyHome?.worldId?.toString(),
                    guild.allyHome?.position?.x,
                    guild.allyHome?.position?.y,
                    guild.allyHome?.position?.z,
                    guild.allyHomeAllowedGuilds.joinToString(",") { it.toString() },
                    *guiThemeArg(guild)
                )
            }
            if (rowsAffected > 0 && publish) {
                // Persist the full named-home map; legacy home_* columns above only cover the default home.
                writeGuildHomes(guild)
                guilds[guild.id] = guild
            }
            rowsAffected > 0
        } catch (e: SQLException) {
            false
        }
    }

    override fun updateGuiTheme(guildId: UUID, expected: net.lumalyte.lg.utils.GuiTheme, theme: net.lumalyte.lg.utils.GuiTheme): Boolean {
        if (!hasGuiThemeColumn) return false
        return try {
            val changed = storage.connection.executeUpdate(
                "UPDATE guilds SET gui_theme = ? WHERE id = ? AND gui_theme = ?",
                theme.name, guildId.toString(), expected.name,
            ) > 0
            if (changed) guilds.computeIfPresent(guildId) { _, guild -> guild.copy(guiTheme = theme) }
            changed
        } catch (e: SQLException) {
            throw DatabaseOperationException("Failed to update GUI theme for guild $guildId", e)
        }
    }

    override fun clearEmoji(guildId: UUID, expected: String): Boolean {
        return try {
            val changed = storage.connection.executeUpdate(
                "UPDATE guilds SET emoji = NULL WHERE id = ? AND emoji = ?",
                guildId.toString(), expected,
            ) > 0
            if (changed) guilds.computeIfPresent(guildId) { _, guild ->
                if (guild.emoji == expected) guild.copy(emoji = null) else guild
            }
            true
        } catch (e: SQLException) {
            throw DatabaseOperationException("Failed to clear emoji for guild $guildId", e)
        }
    }

    @Synchronized
    override fun update(guild: Guild): Boolean {
        // A profile-backed flag is owned by the recruitment transaction, not this stale Guild snapshot.
        val currentAccess = recruitmentAccess.publishedAccess(guild.id) ?: guild.isOpen
        beforeGenericUpdateSql?.invoke()
        // Use cached column existence check
        val sql = if (hasLfgColumns && hasTrackingColumn && hasBankFrozenColumn) {
            """
            UPDATE guilds SET name = ?, description = ?, banner = ?, emoji = ?, tag = ?,
            level = ?, bank_balance = ?, mode = ?, mode_changed_at = ?,
            vault_status = ?, vault_chest_world = ?, vault_chest_x = ?, vault_chest_y = ?, vault_chest_z = ?, is_open = CASE WHEN EXISTS (SELECT 1 FROM guild_recruitment_profiles WHERE guild_id = ?) THEN is_open ELSE ? END,
            join_fee_enabled = ?, join_fee_amount = ?, tracking_enabled = ?, bank_frozen = ?, ${bannermanSetSql}${guiThemeSetSql}
            ally_home_world = ?, ally_home_x = ?, ally_home_y = ?, ally_home_z = ?, ally_home_allowed_guilds = ?
            WHERE id = ?
            """.trimIndent()
        } else if (hasLfgColumns && hasTrackingColumn) {
            """
            UPDATE guilds SET name = ?, description = ?, banner = ?, emoji = ?, tag = ?,
            level = ?, bank_balance = ?, mode = ?, mode_changed_at = ?,
            vault_status = ?, vault_chest_world = ?, vault_chest_x = ?, vault_chest_y = ?, vault_chest_z = ?, is_open = CASE WHEN EXISTS (SELECT 1 FROM guild_recruitment_profiles WHERE guild_id = ?) THEN is_open ELSE ? END,
            join_fee_enabled = ?, join_fee_amount = ?, tracking_enabled = ?, ${bannermanSetSql}${guiThemeSetSql}
            ally_home_world = ?, ally_home_x = ?, ally_home_y = ?, ally_home_z = ?, ally_home_allowed_guilds = ?
            WHERE id = ?
            """.trimIndent()
        } else if (hasLfgColumns) {
            """
            UPDATE guilds SET name = ?, description = ?, banner = ?, emoji = ?, tag = ?,
            level = ?, bank_balance = ?, mode = ?, mode_changed_at = ?,
            vault_status = ?, vault_chest_world = ?, vault_chest_x = ?, vault_chest_y = ?, vault_chest_z = ?, is_open = CASE WHEN EXISTS (SELECT 1 FROM guild_recruitment_profiles WHERE guild_id = ?) THEN is_open ELSE ? END,
            join_fee_enabled = ?, join_fee_amount = ?, ${bannermanSetSql}${guiThemeSetSql}
            ally_home_world = ?, ally_home_x = ?, ally_home_y = ?, ally_home_z = ?, ally_home_allowed_guilds = ?
            WHERE id = ?
            """.trimIndent()
        } else if (hasTrackingColumn) {
            """
            UPDATE guilds SET name = ?, description = ?, banner = ?, emoji = ?, tag = ?,
            level = ?, bank_balance = ?, mode = ?, mode_changed_at = ?,
            vault_status = ?, vault_chest_world = ?, vault_chest_x = ?, vault_chest_y = ?, vault_chest_z = ?, tracking_enabled = ?, ${guiThemeSetSql}
            ally_home_world = ?, ally_home_x = ?, ally_home_y = ?, ally_home_z = ?, ally_home_allowed_guilds = ?
            WHERE id = ?
            """.trimIndent()
        } else {
            """
            UPDATE guilds SET name = ?, description = ?, banner = ?, emoji = ?, tag = ?,
            level = ?, bank_balance = ?, mode = ?, mode_changed_at = ?,
            vault_status = ?, vault_chest_world = ?, vault_chest_x = ?, vault_chest_y = ?, vault_chest_z = ?, ${guiThemeSetSql}
            ally_home_world = ?, ally_home_x = ?, ally_home_y = ?, ally_home_z = ?, ally_home_allowed_guilds = ?
            WHERE id = ?
            """.trimIndent()
        }

        return try {
            // Debug logging for vault updates
            logger.debug("Updating guild '{}' ({}): vault_status {}, vault_chest_location {}",
                guild.name, guild.id, guild.vaultStatus.name, guild.vaultChestLocation)

            val rowsAffected = if (hasLfgColumns && hasTrackingColumn && hasBankFrozenColumn) {
                storage.connection.executeUpdate(sql,
                    guild.name,
                    guild.description,
                    guild.banner,
                    guild.emoji,
                    guild.tag,
                    guild.level,
                    guild.bankBalance,
                    guild.mode.name.lowercase(),
                    guild.modeChangedAt?.toSqlDateTime(),
                    guild.vaultStatus.name,
                    guild.vaultChestLocation?.worldId?.toString(),
                    guild.vaultChestLocation?.x,
                    guild.vaultChestLocation?.y,
                    guild.vaultChestLocation?.z,
                    guild.id.toString(), // guild_recruitment_profiles existence is evaluated at SQL execution
                    if (currentAccess) 1 else 0,
                    if (guild.joinFeeEnabled) 1 else 0,
                    guild.joinFeeAmount,
                    if (guild.trackingEnabled) 1 else 0,
                    if (guild.bankFrozen) 1 else 0,
                    *bannermanArg(guild),
                    *guiThemeArg(guild),
                    guild.allyHome?.worldId?.toString(),
                    guild.allyHome?.position?.x,
                    guild.allyHome?.position?.y,
                    guild.allyHome?.position?.z,
                    guild.allyHomeAllowedGuilds.joinToString(",") { it.toString() },
                    guild.id.toString()
                )
            } else if (hasLfgColumns && hasTrackingColumn) {
                storage.connection.executeUpdate(sql,
                    guild.name,
                    guild.description,
                    guild.banner,
                    guild.emoji,
                    guild.tag,
                    guild.level,
                    guild.bankBalance,
                    guild.mode.name.lowercase(),
                    guild.modeChangedAt?.toSqlDateTime(),
                    guild.vaultStatus.name,
                    guild.vaultChestLocation?.worldId?.toString(),
                    guild.vaultChestLocation?.x,
                    guild.vaultChestLocation?.y,
                    guild.vaultChestLocation?.z,
                    guild.id.toString(), // guild_recruitment_profiles existence is evaluated at SQL execution
                    if (currentAccess) 1 else 0,
                    if (guild.joinFeeEnabled) 1 else 0,
                    guild.joinFeeAmount,
                    if (guild.trackingEnabled) 1 else 0,
                    *bannermanArg(guild),
                    *guiThemeArg(guild),
                    guild.allyHome?.worldId?.toString(),
                    guild.allyHome?.position?.x,
                    guild.allyHome?.position?.y,
                    guild.allyHome?.position?.z,
                    guild.allyHomeAllowedGuilds.joinToString(",") { it.toString() },
                    guild.id.toString()
                )
            } else if (hasLfgColumns) {
                storage.connection.executeUpdate(sql,
                    guild.name,
                    guild.description,
                    guild.banner,
                    guild.emoji,
                    guild.tag,
                    guild.level,
                    guild.bankBalance,
                    guild.mode.name.lowercase(),
                    guild.modeChangedAt?.toSqlDateTime(),
                    guild.vaultStatus.name,
                    guild.vaultChestLocation?.worldId?.toString(),
                    guild.vaultChestLocation?.x,
                    guild.vaultChestLocation?.y,
                    guild.vaultChestLocation?.z,
                    guild.id.toString(), // guild_recruitment_profiles existence is evaluated at SQL execution
                    if (currentAccess) 1 else 0,
                    if (guild.joinFeeEnabled) 1 else 0,
                    guild.joinFeeAmount,
                    *bannermanArg(guild),
                    *guiThemeArg(guild),
                    guild.allyHome?.worldId?.toString(),
                    guild.allyHome?.position?.x,
                    guild.allyHome?.position?.y,
                    guild.allyHome?.position?.z,
                    guild.allyHomeAllowedGuilds.joinToString(",") { it.toString() },
                    guild.id.toString()
                )
            } else if (hasTrackingColumn) {
                storage.connection.executeUpdate(sql,
                    guild.name,
                    guild.description,
                    guild.banner,
                    guild.emoji,
                    guild.tag,
                    guild.level,
                    guild.bankBalance,
                    guild.mode.name.lowercase(),
                    guild.modeChangedAt?.toSqlDateTime(),
                    guild.vaultStatus.name,
                    guild.vaultChestLocation?.worldId?.toString(),
                    guild.vaultChestLocation?.x,
                    guild.vaultChestLocation?.y,
                    guild.vaultChestLocation?.z,
                    if (guild.trackingEnabled) 1 else 0,
                    *guiThemeArg(guild),
                    guild.allyHome?.worldId?.toString(),
                    guild.allyHome?.position?.x,
                    guild.allyHome?.position?.y,
                    guild.allyHome?.position?.z,
                    guild.allyHomeAllowedGuilds.joinToString(",") { it.toString() },
                    guild.id.toString()
                )
            } else {
                storage.connection.executeUpdate(sql,
                    guild.name,
                    guild.description,
                    guild.banner,
                    guild.emoji,
                    guild.tag,
                    guild.level,
                    guild.bankBalance,
                    guild.mode.name.lowercase(),
                    guild.modeChangedAt?.toSqlDateTime(),
                    guild.vaultStatus.name,
                    guild.vaultChestLocation?.worldId?.toString(),
                    guild.vaultChestLocation?.x,
                    guild.vaultChestLocation?.y,
                    guild.vaultChestLocation?.z,
                    guild.allyHome?.worldId?.toString(),
                    guild.allyHome?.position?.x,
                    guild.allyHome?.position?.y,
                    guild.allyHome?.position?.z,
                    guild.allyHomeAllowedGuilds.joinToString(",") { it.toString() },
                    guild.id.toString()
                )
            }

            logger.debug("Guild {} update: {} row(s) affected", guild.id, rowsAffected)

            if (rowsAffected > 0) {
                // Explicit named-home transactions are the sole owners of this field.
                guilds.computeIfPresent(guild.id) { _, latest ->
                    guild.copy(homes = latest.homes, isOpen = currentAccess)
                }
                // Reload the committed flag; a concurrent recruitment toggle may have changed it.
                if (hasLfgColumns) refreshCachedAccess(guild.id)
            }
            rowsAffected > 0
        } catch (e: SQLException) {
            logger.error("Failed to update guild: ${e.message}")
            e.printStackTrace()
            false
        }
    }

    override fun remove(guildId: UUID): Boolean {
        return try {
            val removed = storage.connection.connection.use { connection ->
                val autoCommit = connection.autoCommit
                connection.autoCommit = false
                var failure: Throwable? = null
                var rolledBack = false
                try {
                    lockGuildBeforeDeletion(connection, guildId)
                    GuildChatReconnectSettingsSchema.delete(connection, guildId)
                    GuildDiscordBindings.clear(connection, guildId)
                    deleteRewardOwnershipState(connection, guildId)
                    connection.prepareStatement("DELETE FROM guild_progression WHERE guild_id = ?").use {
                        it.setString(1, guildId.toString())
                        it.executeUpdate()
                    }
                    val rowsAffected = connection.prepareStatement("DELETE FROM guilds WHERE id = ?").use {
                        it.setString(1, guildId.toString())
                        it.executeUpdate()
                    }
                    if (rowsAffected > 0) {
                        connection.commit()
                        true
                    } else {
                        connection.rollback()
                        rolledBack = true
                        false
                    }
                } catch (error: Throwable) {
                    failure = error
                    try {
                        connection.rollback()
                        rolledBack = true
                    } catch (rollback: Throwable) {
                        if (rollback !== error) error.addSuppressed(rollback)
                    }
                    throw error
                } finally {
                    // Never re-enable auto-commit after a failed rollback; doing so may commit partial writes.
                    if (failure == null || rolledBack) {
                        try {
                            connection.autoCommit = autoCommit
                        } catch (restore: Throwable) {
                            if (failure == null) throw restore
                            if (restore !== failure) failure.addSuppressed(restore)
                        }
                    }
                }
            }
            if (removed) guilds.remove(guildId)
            removed
        } catch (_: Throwable) {
            false
        }
    }

    private fun lockGuildBeforeDeletion(connection: java.sql.Connection, guildId: UUID) {
        // Delivery and prestige take guild before reward account; preserve that order here.
        connection.prepareStatement("UPDATE guilds SET level = level WHERE id = ?").use {
            it.setString(1, guildId.toString())
            it.executeUpdate()
        }
    }

    private fun deleteRewardOwnershipState(connection: java.sql.Connection, guildId: UUID) {
        net.lumalyte.lg.infrastructure.persistence.migrations.ChronicleGoalSchema.delete(connection, guildId)
        connection.prepareStatement("DELETE FROM guild_reward_ownership WHERE guild_id = ?").use {
            it.setString(1, guildId.toString())
            it.executeUpdate()
        }
        connection.prepareStatement("DELETE FROM guild_reward_accounts WHERE guild_id = ?").use {
            it.setString(1, guildId.toString())
            it.executeUpdate()
        }
    }
    
    override fun isNameTaken(name: String): Boolean = getByName(name) != null
    
    override fun getCount(): Int = guilds.size
}

/** SQLite returns a numeric flag; MariaDB may expose TINYINT(1) as a Boolean. */
private fun co.aikar.idb.DbRow.guildAccessFlag(): Boolean {
    return when (val value = get<Any?>("is_open")) {
        is Boolean -> value
        is Number -> value.toInt() == 1
        else -> false
    }
}
