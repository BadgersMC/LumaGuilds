package net.lumalyte.lg.infrastructure.vault

import io.mockk.*
import net.lumalyte.lg.application.persistence.GuildVaultRepository
import net.lumalyte.lg.application.utilities.GoldBalanceButton
import net.lumalyte.lg.config.VaultConfig
import net.lumalyte.lg.infrastructure.persistence.guilds.VaultTransactionLogger
import org.bukkit.Bukkit
import org.bukkit.Server
import org.bukkit.inventory.Inventory
import org.bukkit.inventory.InventoryHolder
import org.bukkit.inventory.ItemStack
import org.bukkit.plugin.java.JavaPlugin
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import java.sql.SQLException
import java.util.UUID
import java.util.logging.Logger
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/**
 * Tests for shared inventory functionality in VaultInventoryManager.
 * These tests verify that the manager creates and returns shared Bukkit Inventory
 * instances per guild, rather than creating separate instances per player.
 */
class VaultInventoryManagerSharedInventoryTest {

    private lateinit var vaultRepository: GuildVaultRepository
    private lateinit var transactionLogger: VaultTransactionLogger
    private lateinit var vaultConfig: VaultConfig
    private lateinit var manager: VaultInventoryManager
    private lateinit var mockServer: Server

    @BeforeEach
    fun setUp() {
        // Mock dependencies
        vaultRepository = mockk(relaxed = true)
        transactionLogger = mockk(relaxed = true)
        vaultConfig = mockk(relaxed = true)

        // Mock Bukkit static methods
        mockkStatic(Bukkit::class)
        mockServer = mockk(relaxed = true)
        every { Bukkit.getServer() } returns mockServer

        // Mock GoldBalanceButton to avoid Koin dependency
        mockkObject(GoldBalanceButton)
        val mockGoldButton = mockk<ItemStack>(relaxed = true)
        every { GoldBalanceButton.createItem(any()) } returns mockGoldButton

        // Default mock inventory for any createInventory call
        val defaultMockInventory = mockk<Inventory>(relaxed = true)
        every {
            Bukkit.createInventory(any<InventoryHolder>(), any<Int>(), any<net.kyori.adventure.text.Component>())
        } returns defaultMockInventory

        // Setup default repository behavior
        every { vaultRepository.getVaultInventory(any()) } returns emptyMap()
        every { vaultRepository.getPermanentCapacity(any(), any()) } answers { secondArg<Int>() }
        every { vaultRepository.getGoldBalance(any()) } returns 0L

        // Create manager instance
        manager = VaultInventoryManager(vaultRepository, transactionLogger, vaultConfig)
    }

    @AfterEach
    fun tearDown() {
        unmockkStatic(Bukkit::class)
        unmockkObject(GoldBalanceButton)
        clearAllMocks()
    }

    @TempDir
    lateinit var dataFolder: Path

    private fun shutdownService(logger: Logger): VaultAutoSaveService {
        val plugin = mockk<JavaPlugin>()
        every { plugin.dataFolder } returns dataFolder.toFile()
        every { plugin.logger } returns logger
        return VaultAutoSaveService(plugin, manager)
    }

    @Test
    fun `shutdown reports unconfirmed vault writes and retains the marker while saving other buffers`() {
        val marker = dataFolder.resolve(".vault_running").toFile()
        marker.writeText("prior marker")
        val failingGuild = UUID.randomUUID()
        val healthyGuild = UUID.randomUUID()
        every { vaultRepository.saveVaultItem(failingGuild, 2, null) } throws SQLException("synthetic unavailable storage")
        every { vaultRepository.saveVaultItem(healthyGuild, 3, null) } returns true
        manager.updateSlot(failingGuild, 2, null)
        manager.updateSlot(healthyGuild, 3, null)
        val logger = mockk<Logger>(relaxed = true)

        shutdownService(logger).stop()

        verify(exactly = 3) { vaultRepository.saveVaultItem(failingGuild, 2, null) }
        verify(exactly = 1) { vaultRepository.saveVaultItem(healthyGuild, 3, null) }
        assertEquals("prior marker", marker.readText())
        verify { logger.severe(match<String> { it.contains("Could not confirm every vault write") }) }
        verify(exactly = 0) { logger.info(match<String> { it.contains("Vault shutdown save completed") }) }
    }

    @Test
    fun `shutdown removes its marker after vault writes are confirmed`() {
        val marker = dataFolder.resolve(".vault_running").toFile()
        marker.writeText("prior marker")
        val guild = UUID.randomUUID()
        every { vaultRepository.saveVaultItem(guild, 2, null) } returns true
        manager.updateSlot(guild, 2, null)
        val logger = mockk<Logger>(relaxed = true)

        shutdownService(logger).stop()

        assertFalse(marker.exists())
        verify(exactly = 1) { vaultRepository.saveVaultItem(guild, 2, null) }
    }

    @Test
    fun `shutdown recreates a missing marker when vault writes are not confirmed`() {
        val marker = dataFolder.resolve(".vault_running").toFile()
        val guild = UUID.randomUUID()
        every { vaultRepository.saveVaultItem(guild, 2, null) } returns false
        manager.updateSlot(guild, 2, null)

        shutdownService(mockk(relaxed = true)).stop()

        assertTrue(marker.isFile)
    }

    // ========== Test Case 3: Shared Inventory Instance Verification ==========

    @Test
    fun `getOrCreateSharedInventory should create new inventory on first call`() {
        // Given: A guild ID and mock inventory
        val guildId = UUID.randomUUID()
        val guildName = "TestGuild"
        val capacity = 54
        val mockInventory = mockk<Inventory>(relaxed = true)

        every {
            Bukkit.createInventory(any<InventoryHolder>(), eq(capacity), any<net.kyori.adventure.text.Component>())
        } returns mockInventory

        // When: First call to get shared inventory
        val inventory = manager.getOrCreateSharedInventory(guildId, guildName, capacity)

        // Then: Should return a valid inventory
        assertNotNull(inventory)

        // And: Bukkit.createInventory should have been called once
        verify(exactly = 1) {
            Bukkit.createInventory(any<InventoryHolder>(), eq(capacity), any<net.kyori.adventure.text.Component>())
        }
    }

    @Test
    fun `getOrCreateSharedInventory should return same instance on subsequent calls`() {
        // Given: A guild ID
        val guildId = UUID.randomUUID()
        val guildName = "TestGuild"
        val capacity = 54
        val mockInventory = mockk<Inventory>(relaxed = true)

        every {
            Bukkit.createInventory(any<InventoryHolder>(), eq(capacity), any<net.kyori.adventure.text.Component>())
        } returns mockInventory

        // When: Multiple calls to get shared inventory
        val inventory1 = manager.getOrCreateSharedInventory(guildId, guildName, capacity)
        val inventory2 = manager.getOrCreateSharedInventory(guildId, guildName, capacity)
        val inventory3 = manager.getOrCreateSharedInventory(guildId, guildName, capacity)

        // Then: All calls should return the exact same object (reference equality)
        assertSame(inventory1, inventory2, "Second call should return same instance")
        assertSame(inventory2, inventory3, "Third call should return same instance")

        // And: Bukkit.createInventory should only have been called ONCE
        verify(exactly = 1) {
            Bukkit.createInventory(any<InventoryHolder>(), any<Int>(), any<net.kyori.adventure.text.Component>())
        }
    }

    @Test
    fun `getOrCreateSharedInventory should create different inventories for different guilds`() {
        // Given: Two different guild IDs
        val guildId1 = UUID.randomUUID()
        val guildId2 = UUID.randomUUID()
        val guildName1 = "Guild1"
        val guildName2 = "Guild2"
        val capacity = 54

        val mockInventory1 = mockk<Inventory>(relaxed = true)
        val mockInventory2 = mockk<Inventory>(relaxed = true)

        var callCount = 0
        every {
            Bukkit.createInventory(any<InventoryHolder>(), eq(capacity), any<net.kyori.adventure.text.Component>())
        } answers {
            callCount++
            if (callCount == 1) mockInventory1 else mockInventory2
        }

        // When: Get shared inventory for each guild
        val inventory1 = manager.getOrCreateSharedInventory(guildId1, guildName1, capacity)
        val inventory2 = manager.getOrCreateSharedInventory(guildId2, guildName2, capacity)

        // Then: Should be different inventory instances
        assertNotSame(inventory1, inventory2, "Different guilds should have different inventories")

        // And: Bukkit.createInventory should have been called twice
        verify(exactly = 2) {
            Bukkit.createInventory(any<InventoryHolder>(), any<Int>(), any<net.kyori.adventure.text.Component>())
        }
    }

    @Test
    fun `getOrCreateSharedInventory should create inventory with correct size`() {
        // Given: Various capacity sizes
        val guildId = UUID.randomUUID()
        val guildName = "TestGuild"
        val expectedCapacity = 27 // 3 rows

        val mockInventory = mockk<Inventory>(relaxed = true)
        every { mockInventory.size } returns expectedCapacity

        every {
            Bukkit.createInventory(any<InventoryHolder>(), eq(expectedCapacity), any<net.kyori.adventure.text.Component>())
        } returns mockInventory

        // When: Get shared inventory with specific capacity
        val inventory = manager.getOrCreateSharedInventory(guildId, guildName, expectedCapacity)

        // Then: Inventory should have correct size
        assertEquals(expectedCapacity, inventory.size)

        // And: createInventory was called with correct capacity
        verify {
            Bukkit.createInventory(any<InventoryHolder>(), eq(expectedCapacity), any<net.kyori.adventure.text.Component>())
        }
    }

    @Test
    fun `getOrCreateSharedInventory should set inventory holder correctly`() {
        // Given: A guild ID
        val guildId = UUID.randomUUID()
        val guildName = "TestGuild"
        val capacity = 54

        var capturedHolder: InventoryHolder? = null
        val mockInventory = mockk<Inventory>(relaxed = true)

        every {
            Bukkit.createInventory(any<InventoryHolder>(), eq(capacity), any<net.kyori.adventure.text.Component>())
        } answers {
            capturedHolder = firstArg()
            mockInventory
        }

        // When: Get shared inventory
        manager.getOrCreateSharedInventory(guildId, guildName, capacity)

        // Then: Holder should be set and contain correct guild info
        assertNotNull(capturedHolder, "Inventory holder should be set")
        // The holder should be a VaultInventoryHolder or similar that we can query
    }

    @Test
    fun `getOrCreateSharedInventory should load existing items from cache`() {
        // Given: A guild with existing items in cache
        val guildId = UUID.randomUUID()
        val guildName = "TestGuild"
        val capacity = 54

        val existingItem = mockk<ItemStack>(relaxed = true)
        every { vaultRepository.getVaultInventory(guildId) } returns mapOf(5 to existingItem)
        every { vaultRepository.getGoldBalance(guildId) } returns 100L

        val mockInventory = mockk<Inventory>(relaxed = true)
        every {
            Bukkit.createInventory(any<InventoryHolder>(), eq(capacity), any<net.kyori.adventure.text.Component>())
        } returns mockInventory

        // When: Get shared inventory
        manager.getOrCreateSharedInventory(guildId, guildName, capacity)

        // Then: Existing item should be set in inventory
        verify { mockInventory.setItem(5, existingItem) }
    }

    @Test
    fun `getOrCreateSharedInventory should set gold button in slot 0`() {
        // Given: A guild ID
        val guildId = UUID.randomUUID()
        val guildName = "TestGuild"
        val capacity = 54

        every { vaultRepository.getGoldBalance(guildId) } returns 500L

        val mockInventory = mockk<Inventory>(relaxed = true)
        every {
            Bukkit.createInventory(any<InventoryHolder>(), eq(capacity), any<net.kyori.adventure.text.Component>())
        } returns mockInventory

        // When: Get shared inventory
        manager.getOrCreateSharedInventory(guildId, guildName, capacity)

        // Then: Slot 0 should be set with gold button
        verify { mockInventory.setItem(eq(0), any()) }
    }

    // ========== Thread Safety Tests ==========

    @Test
    fun `concurrent calls to getOrCreateSharedInventory should return same instance`() {
        // Given: A guild ID and multiple threads
        val guildId = UUID.randomUUID()
        val guildName = "TestGuild"
        val capacity = 54
        val threadCount = 10
        val executor = Executors.newFixedThreadPool(threadCount)
        val latch = CountDownLatch(threadCount)

        val mockInventory = mockk<Inventory>(relaxed = true)
        every {
            Bukkit.createInventory(any<InventoryHolder>(), eq(capacity), any<net.kyori.adventure.text.Component>())
        } returns mockInventory

        val results = mutableListOf<Inventory>()
        val resultsLock = Object()

        // When: Multiple threads request shared inventory concurrently
        repeat(threadCount) {
            executor.submit {
                try {
                    val inventory = manager.getOrCreateSharedInventory(guildId, guildName, capacity)
                    synchronized(resultsLock) {
                        results.add(inventory)
                    }
                } finally {
                    latch.countDown()
                }
            }
        }

        // Wait for all threads to complete
        assertTrue(latch.await(10, TimeUnit.SECONDS), "Threads should complete within timeout")
        executor.shutdown()
        assertTrue(executor.awaitTermination(5, TimeUnit.SECONDS))

        // Then: All results should be the exact same instance
        assertEquals(threadCount, results.size, "All threads should have returned a result")
        val firstResult = results.first()
        results.forEach { result ->
            assertSame(firstResult, result, "All threads should receive same inventory instance")
        }

        // And: createInventory should only have been called once despite concurrent access
        verify(atMost = 1) {
            Bukkit.createInventory(any<InventoryHolder>(), any<Int>(), any<net.kyori.adventure.text.Component>())
        }
    }

    @Test
    fun `getOrCreateSharedInventory should be safe under high concurrency with multiple guilds`() {
        // Given: Multiple guild IDs and threads
        val guildIds = List(5) { UUID.randomUUID() }
        val threadCount = 20
        val executor = Executors.newFixedThreadPool(threadCount)
        val latch = CountDownLatch(threadCount)
        val capacity = 54

        // Create unique mock inventories for each guild
        val mockInventories = guildIds.associateWith { mockk<Inventory>(relaxed = true) }

        every {
            Bukkit.createInventory(any<InventoryHolder>(), eq(capacity), any<net.kyori.adventure.text.Component>())
        } answers {
            // Return a new mock each time (simulating real Bukkit behavior)
            mockk<Inventory>(relaxed = true)
        }

        val results = mutableMapOf<UUID, MutableList<Inventory>>()
        val resultsLock = Object()

        // Initialize results map
        guildIds.forEach { results[it] = mutableListOf() }

        // When: Multiple threads request shared inventories for various guilds
        repeat(threadCount) { index ->
            executor.submit {
                try {
                    val guildId = guildIds[index % guildIds.size]
                    val inventory = manager.getOrCreateSharedInventory(guildId, "Guild$index", capacity)
                    synchronized(resultsLock) {
                        results[guildId]?.add(inventory)
                    }
                } finally {
                    latch.countDown()
                }
            }
        }

        // Wait for completion
        assertTrue(latch.await(10, TimeUnit.SECONDS))
        executor.shutdown()

        // Then: Each guild should have received the same instance across all its requests
        results.forEach { (guildId, inventories) ->
            if (inventories.isNotEmpty()) {
                val first = inventories.first()
                inventories.forEach { inv ->
                    assertSame(first, inv, "All requests for guild $guildId should return same instance")
                }
            }
        }
    }

    @Test
    fun `prestige level reset keeps occupied upper rows visible across close and reopen`() {
        val guildId = UUID.randomUUID()
        val level100 = mockk<Inventory>(relaxed = true)
        val prestiged = mockk<Inventory>(relaxed = true)
        val reopened = mockk<Inventory>(relaxed = true)
        // This fixture statically mocks Bukkit, so using real ItemStack here would
        // initialize Paper's item registry against a fake Bukkit.getTag() and poison
        // MockBukkit for later test classes in the same Gradle worker.
        val contents = mapOf(
            5 to mockk<ItemStack>(relaxed = true),
            24 to mockk<ItemStack>(relaxed = true),
            53 to mockk<ItemStack>(relaxed = true),
        )
        every { vaultRepository.getVaultInventory(guildId) } returns contents
        for (inventory in listOf(level100, prestiged, reopened)) {
            every { inventory.size } returns 54
            every { inventory.getItem(any()) } answers { contents[firstArg<Int>()] }
            every { inventory.viewers } returns emptyList()
        }
        every {
            Bukkit.createInventory(any<InventoryHolder>(), eq(54), any<net.kyori.adventure.text.Component>())
        } returnsMany listOf(level100, prestiged, reopened)

        assertSame(level100, manager.getOrCreateSharedInventory(guildId, "Everlights", 54))
        manager.syncInventoryToCache(guildId, level100)
        manager.evictSharedInventory(guildId)

        // Prestige sets guilds.level = 1; inventory must still expose occupied upper rows.
        assertSame(prestiged, manager.getOrCreateSharedInventory(guildId, "Everlights", 9))
        verify { prestiged.setItem(5, contents.getValue(5)) }
        verify { prestiged.setItem(24, contents.getValue(24)) }
        verify { prestiged.setItem(53, contents.getValue(53)) }
        manager.syncInventoryToCache(guildId, prestiged)
        manager.evictSharedInventory(guildId)
        assertSame(reopened, manager.getOrCreateSharedInventory(guildId, "Everlights", 9))
        verify { reopened.setItem(53, contents.getValue(53)) }
        verify(exactly = 0) { vaultRepository.saveVaultItem(guildId, 24, null) }
        verify(exactly = 0) { vaultRepository.saveVaultItem(guildId, 53, null) }
    }
}
