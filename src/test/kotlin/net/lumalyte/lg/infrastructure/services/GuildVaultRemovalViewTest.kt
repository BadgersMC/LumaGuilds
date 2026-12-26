package net.lumalyte.lg.infrastructure.services

import io.mockk.*
import net.lumalyte.lg.application.persistence.*
import net.lumalyte.lg.application.services.VaultResult
import net.lumalyte.lg.application.utilities.GoldBalanceButton
import net.lumalyte.lg.domain.entities.*
import net.lumalyte.lg.infrastructure.vault.VaultInventoryManager
import org.bukkit.Material
import org.bukkit.entity.Item
import org.bukkit.inventory.Inventory
import org.bukkit.inventory.ItemStack
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockbukkit.mockbukkit.MockBukkit
import org.mockbukkit.mockbukkit.ServerMock
import org.mockbukkit.mockbukkit.entity.PlayerMock
import org.mockbukkit.mockbukkit.world.WorldMock
import java.time.Instant
import java.util.UUID
import kotlin.test.*

class GuildVaultRemovalViewTest {
    private lateinit var server: ServerMock
    private lateinit var world: WorldMock
    private lateinit var guild: Guild
    private lateinit var manager: VaultInventoryManager
    private lateinit var service: GuildVaultServiceBukkit
    private lateinit var player: PlayerMock
    private lateinit var view: Inventory

    @BeforeEach
    fun setUp() {
        server = MockBukkit.mock()
        mockkObject(GoldBalanceButton)
        every { GoldBalanceButton.createItem(any()) } answers { ItemStack(Material.GOLD_INGOT) }
        world = server.addSimpleWorld("vault")
        world.getBlockAt(0, 64, 0).type = Material.CHEST
        guild = Guild(UUID.randomUUID(), "Vault", createdAt = Instant.now(),
            vaultChestLocation = GuildVaultLocation(world.uid, 0, 64, 0), vaultStatus = VaultStatus.AVAILABLE)
        val guilds = mockk<GuildRepository>(relaxed = true)
        every { guilds.update(any()) } returns true
        var stored = mapOf(1 to ItemStack(Material.DIAMOND, 3))
        val vault = mockk<GuildVaultRepository>(relaxed = true)
        every { vault.getVaultInventory(guild.id) } answers { stored }
        every { vault.getPermanentCapacity(any(), any()) } answers { secondArg<Int>() }
        every { vault.getGoldBalance(guild.id) } returns 0L
        every { vault.clearVault(guild.id) } answers { stored = emptyMap(); true }
        manager = VaultInventoryManager(vault, null, mockk(relaxed = true))
        service = GuildVaultServiceBukkit(MockBukkit.createMockPlugin(), guilds, vault, mockk(), mockk(), manager,
            mockk(relaxed = true), mockk(), null, mockk())
        player = server.addPlayer()
        view = manager.getOrCreateSharedInventory(guild.id, guild.name, 9)
        player.openInventory(view)
        manager.openVaultFor(guild.id, player, view)
        // The idle cleanup forgets the session while the player still has the vault open.
        assertEquals(1, manager.cleanupIdleSessions(-1))
        assertTrue(manager.getViewersForVault(guild.id).isEmpty())
        assertSame(view, player.openInventory.topInventory)
    }

    @AfterEach
    fun tearDown() {
        unmockkObject(GoldBalanceButton)
        MockBukkit.unmock()
    }

    @Test
    fun `removing a vault closes a view whose session went idle`() {
        assertIs<VaultResult.Success<Guild>>(service.removeVaultChest(guild, dropItems = true))
        assertVaultClosedAndDroppedOnce()
    }

    @Test
    fun `disbanding a guild closes a view whose session went idle`() {
        assertIs<VaultResult.Success<Guild>>(service.prepareDisband(guild)())
        assertVaultClosedAndDroppedOnce()
    }

    private fun assertVaultClosedAndDroppedOnce() {
        assertNotSame(view, player.openInventory.topInventory)
        assertTrue(view.viewers.isEmpty())
        assertEquals(3, world.getEntitiesByClass(Item::class.java).sumOf { it.itemStack.amount })
        // Nothing keeps the old items: a new view starts from the cleared vault.
        val reopened = manager.getOrCreateSharedInventory(guild.id, guild.name, 9)
        assertNotSame(view, reopened)
        assertNull(reopened.getItem(1))
    }
}
