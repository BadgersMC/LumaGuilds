package net.lumalyte.lg.infrastructure.persistence.claims

import co.aikar.idb.Database
import net.lumalyte.lg.infrastructure.persistence.storage.SqlDialect
import net.lumalyte.lg.infrastructure.persistence.storage.Storage
import java.sql.SQLException

private const val MARIADB_DUPLICATE_KEY = 1062

/** A repeated setting is a no-op. Foreign-key, trigger and other write failures must propagate. */
internal fun Storage<Database>.insertClaimSetting(sql: String, vararg values: String): Boolean {
    val insert = if (dialect == SqlDialect.SQLITE) "$sql ON CONFLICT DO NOTHING" else sql
    return try {
        connection.executeUpdate(insert, *values) == 1
    } catch (error: SQLException) {
        if (dialect == SqlDialect.MARIADB && error.errorCode == MARIADB_DUPLICATE_KEY) return false
        throw error
    }
}
