package net.lumalyte.lg.infrastructure.vault

import org.bukkit.Bukkit
import org.bukkit.plugin.java.JavaPlugin
import org.bukkit.scheduler.BukkitTask
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardOpenOption

/**
 * Manages auto-save and crash detection for the vault system.
 * Runs periodic background tasks to flush pending writes and detects crashes.
 */
internal class VaultAutoSaveService(
    private val plugin: JavaPlugin,
    private val vaultInventoryManager: VaultInventoryManager,
    private val transactionLogger: net.lumalyte.lg.infrastructure.persistence.guilds.VaultTransactionLogger? = null,
    private val transactionRetentionDays: Int = 30
) {

    private var autoSaveTask: BukkitTask? = null
    private var idleCleanupTask: BukkitTask? = null
    private var archivalTask: BukkitTask? = null
    private val runningMarkerFile: File = File(plugin.dataFolder, ".vault_running")

    /**
     * Starts the auto-save service.
     * This should be called during plugin enable.
     */
    fun start() {
        // Check for crash from previous session
        detectCrash()

        // Create running marker file
        createRunningMarker()

        // Start auto-save task (every 1 second = 20 ticks)
        autoSaveTask = Bukkit.getScheduler().runTaskTimerAsynchronously(
            plugin,
            Runnable { performAutoSave() },
            20L, // Initial delay: 1 second
            20L  // Period: 1 second
        )

        // Start idle cleanup task (every 5 minutes = 6000 ticks)
        idleCleanupTask = Bukkit.getScheduler().runTaskTimerAsynchronously(
            plugin,
            Runnable { cleanupIdleSessions() },
            6000L, // Initial delay: 5 minutes
            6000L  // Period: 5 minutes
        )

        // Start transaction log archival task (every 24 hours = 1728000 ticks)
        // Initial delay: 1 hour
        if (transactionLogger != null) {
            archivalTask = Bukkit.getScheduler().runTaskTimerAsynchronously(
                plugin,
                Runnable { archiveOldTransactions() },
                72000L,    // Initial delay: 1 hour
                1728000L   // Period: 24 hours
            )
            plugin.logger.info("Transaction log archival enabled (retention: $transactionRetentionDays days)")
        }

        plugin.logger.info("Vault auto-save service started (1s interval)")
    }

    /**
     * Stops the auto-save service.
     * This should be called during plugin disable.
     */
    fun stop() {
        // Cancel background tasks
        autoSaveTask?.cancel()
        idleCleanupTask?.cancel()
        archivalTask?.cancel()

        // A failed or unconfirmed final write must not be recorded as a clean shutdown.
        if (performBlockingShutdownSave()) {
            deleteRunningMarker()
        } else if (!runningMarkerFile.exists()) {
            createRunningMarker()
        }

        plugin.logger.info("Vault auto-save service stopped")
    }

    /**
     * Performs auto-save by flushing all pending write buffers.
     * Runs asynchronously every 1 second.
     */
    private fun performAutoSave() {
        try {
            val flushedCount = vaultInventoryManager.flushPendingBuffers()

            if (flushedCount > 0) {
                plugin.logger.fine("Auto-save: Flushed $flushedCount vault buffer(s)")
            }
        } catch (e: Exception) {
            // Background task - catching all exceptions to prevent task cancellation
            // Failures here should not stop the auto-save task - retry on next cycle
            plugin.logger.severe("Error during auto-save: ${e.message}")
            plugin.logger.severe("Stack trace: ${e.stackTraceToString()}")

            // Retry on next cycle (task will continue running)
        }
    }

    /**
     * Cleans up idle viewer sessions.
     * Runs every 5 minutes.
     */
    private fun cleanupIdleSessions() {
        try {
            val cleanedUp = vaultInventoryManager.cleanupIdleSessions(300000) // 5 minutes

            if (cleanedUp > 0) {
                plugin.logger.info("Cleaned up $cleanedUp idle vault session(s)")
            }
        } catch (e: Exception) {
            // Background task - catching all exceptions to prevent task cancellation
            plugin.logger.severe("Error during idle session cleanup: ${e.message}")
            e.printStackTrace()
        }
    }

    /**
     * Performs a blocking shutdown save.
     * Saves all vaults synchronously before the plugin shuts down.
     */
    private fun performBlockingShutdownSave(): Boolean {
        plugin.logger.info("Performing blocking shutdown save for all vaults...")
        val startTime = System.currentTimeMillis()
        return try {
            val saved = vaultInventoryManager.forceFlushAllWithResult()
            if (saved) {
                val duration = System.currentTimeMillis() - startTime
                plugin.logger.info("✓ Vault shutdown save completed in ${duration}ms")
            } else {
                plugin.logger.severe("Could not confirm every vault write during shutdown; keeping the running marker.")
            }
            saved
        } catch (e: Exception) {
            plugin.logger.log(java.util.logging.Level.SEVERE, "Vault shutdown save failed; keeping the running marker.", e)
            false
        }
    }

    /**
     * Creates the running marker file to detect crashes.
     */
    private fun createRunningMarker() {
        try {
            if (!plugin.dataFolder.exists()) {
                plugin.dataFolder.mkdirs()
            }

            Files.write(
                runningMarkerFile.toPath(),
                "Vault system running. Delete this file only if the server is not running.".toByteArray(),
                StandardOpenOption.CREATE,
                StandardOpenOption.TRUNCATE_EXISTING
            )

            plugin.logger.fine("Created vault running marker file")
        } catch (e: IOException) {
            // I/O error writing marker file - non-critical, only affects crash detection
            plugin.logger.warning("Failed to create running marker file: ${e.message}")
        }
    }

    /**
     * Deletes the running marker file on clean shutdown.
     */
    private fun deleteRunningMarker() {
        try {
            if (runningMarkerFile.exists()) {
                if (runningMarkerFile.delete()) {
                    plugin.logger.fine("Deleted vault running marker file")
                } else {
                    plugin.logger.warning("Failed to delete vault running marker file")
                }
            }
        } catch (e: SecurityException) {
            // Permission error deleting marker file - non-critical
            plugin.logger.warning("Failed to delete running marker file: ${e.message}")
        }
    }

    /**
     * Detects if the server crashed in the previous session.
     * Checks for the presence of the running marker file.
     */
    private fun detectCrash() {
        if (runningMarkerFile.exists()) {
            plugin.logger.warning("╔════════════════════════════════════════════════════════════╗")
            plugin.logger.warning("║ VAULT CRASH DETECTED                                       ║")
            plugin.logger.warning("║                                                            ║")
            plugin.logger.warning("║ The vault system was not shut down cleanly in the          ║")
            plugin.logger.warning("║ previous session. This may indicate a server crash.        ║")
            plugin.logger.warning("║                                                            ║")
            plugin.logger.warning("║ Some vault writes may not have been confirmed.             ║")
            plugin.logger.warning("║ Check the previous shutdown log for details.               ║")
            plugin.logger.warning("║                                                            ║")
            plugin.logger.warning("║ If valuable items are missing, check transaction logs.     ║")
            plugin.logger.warning("╚════════════════════════════════════════════════════════════╝")

            // Delete the marker so we don't show this warning again
            runningMarkerFile.delete()
        } else {
            plugin.logger.info("No crash detected - vault system starting normally")
        }
    }

    /**
     * Archives old transaction log entries.
     * Deletes transactions older than the configured retention period.
     * Runs every 24 hours.
     */
    private fun archiveOldTransactions() {
        if (transactionLogger == null) {
            return
        }

        try {
            val retentionMillis = transactionRetentionDays * 24L * 60L * 60L * 1000L
            val cutoffTime = System.currentTimeMillis() - retentionMillis

            plugin.logger.info("Starting transaction log archival (retention: $transactionRetentionDays days)...")

            val totalCountBefore = transactionLogger.getTransactionCount()
            val deletedCount = transactionLogger.archiveOldTransactions(cutoffTime)
            val totalCountAfter = transactionLogger.getTransactionCount()

            if (deletedCount > 0) {
                plugin.logger.info("✓ Archived $deletedCount old transaction(s) (${totalCountBefore} → ${totalCountAfter})")
            } else {
                plugin.logger.info("No old transactions to archive")
            }
        } catch (e: Exception) {
            // Background task - catching all exceptions to prevent task cancellation
            plugin.logger.severe("Error during transaction log archival: ${e.message}")
            e.printStackTrace()
        }
    }

    /**
     * Gets auto-save statistics.
     */
    fun getStats(): Map<String, Any> {
        val stats = mutableMapOf<String, Any>(
            "auto_save_running" to (autoSaveTask?.isCancelled == false),
            "idle_cleanup_running" to (idleCleanupTask?.isCancelled == false),
            "running_marker_exists" to runningMarkerFile.exists()
        )

        if (transactionLogger != null) {
            stats["archival_running"] = archivalTask?.isCancelled == false
            stats["transaction_count"] = transactionLogger.getTransactionCount()
            stats["transaction_retention_days"] = transactionRetentionDays
        }

        return stats
    }
}
