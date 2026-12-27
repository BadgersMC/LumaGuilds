package net.lumalyte.lg.infrastructure.persistence.guilds

import co.aikar.idb.Database
import net.lumalyte.lg.infrastructure.persistence.storage.SqlDialect
import net.lumalyte.lg.infrastructure.persistence.storage.Storage
import java.sql.Timestamp
import java.sql.Types
import java.time.Instant

/** Migrated MariaDB tables use DATETIME. Either table may instead predate migration and store epoch milliseconds. */
internal class XpTimestampStorage(storage: Storage<Database>) {
    private val progressionDateTime: Boolean
    private val receiptDateTime: Boolean

    init {
        if (storage.dialect == SqlDialect.MARIADB) {
            // Inspect both shapes once, outside the caller's payout transaction, without reading any rows.
            storage.connection.connection.use { connection ->
                connection.createStatement().use { statement ->
                    val sql = "SELECT p.created_at, t.timestamp FROM guild_progression p CROSS JOIN experience_transactions t WHERE 1=0"
                    statement.executeQuery(sql).use { rows ->
                        progressionDateTime = rows.metaData.getColumnType(1) == Types.TIMESTAMP
                        receiptDateTime = rows.metaData.getColumnType(2) == Types.TIMESTAMP
                    }
                }
            }
        } else {
            progressionDateTime = false
            receiptDateTime = false
        }
    }

    fun progression(at: Instant): Any = bind(at, progressionDateTime)
    fun receipt(at: Instant): Any = bind(at, receiptDateTime)

    private fun bind(at: Instant, dateTime: Boolean): Any =
        if (dateTime) Timestamp(at.toEpochMilli()) else at.toEpochMilli()
}
