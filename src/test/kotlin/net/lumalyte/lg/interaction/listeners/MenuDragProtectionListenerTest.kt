package net.lumalyte.lg.interaction.listeners

import com.github.stefvanschie.inventoryframework.gui.type.ChestGui
import com.github.stefvanschie.inventoryframework.gui.type.util.Gui
import io.mockk.every
import io.mockk.mockkStatic
import io.mockk.unmockkAll
import org.bukkit.Material
import org.bukkit.event.inventory.InventoryDragEvent
import org.bukkit.inventory.ItemStack
import org.bukkit.plugin.java.JavaPlugin
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.koin.core.context.stopKoin
import org.mockbukkit.mockbukkit.MockBukkit
import kotlin.test.assertFalse
import kotlin.test.assertTrue

private const val MENU_SIZE = 27

internal class MenuDragProtectionListenerTest {
    @BeforeEach
    fun setup() {
        stopKoin()
        MockBukkit.mock()
        // InventoryFramework caches listener registration across disposable mock servers.
        Gui::class.java
            .getDeclaredField("hasRegisteredListeners")
            .apply { isAccessible = true }
            .setBoolean(null, false)
        val plugin = MockBukkit.createMockPlugin()
        org.bukkit.Bukkit.getPluginManager().registerEvents(MenuDragProtectionListener(), plugin)
        mockkStatic(JavaPlugin::class)
        every { JavaPlugin.getProvidingPlugin(any<Class<*>>()) } returns plugin
    }

    @AfterEach
    fun cleanup() {
        unmockkAll()
        MockBukkit.unmock()
    }

    @Test
    fun dragAcrossMenuSlotsIsCancelled() {
        assertTrue(drag(inMenu = true, 0, 1).isCancelled)
    }

    @Test
    fun dragFromPlayerInventoryIntoMenuIsCancelled() {
        assertTrue(drag(inMenu = true, MENU_SIZE - 1, MENU_SIZE).isCancelled)
    }

    @Test
    fun dragWithinPlayerInventoryIsAllowed() {
        assertFalse(drag(inMenu = true, MENU_SIZE, MENU_SIZE + 1).isCancelled)
    }

    @Test
    fun oneSlotDragIsLeftToTheClickHandlers() {
        assertFalse(drag(inMenu = true, 0).isCancelled)
    }

    @Test
    fun otherInventoriesAreLeftAlone() {
        assertFalse(drag(inMenu = false, 0, 1).isCancelled)
    }

    private fun drag(inMenu: Boolean, vararg slots: Int): InventoryDragEvent {
        val server = requireNotNull(MockBukkit.getMock())
        val player = server.addPlayer()
        if (inMenu) {
            ChestGui(MENU_SIZE / 9, "Menu").show(player)
        } else {
            player.openInventory(server.createInventory(null, MENU_SIZE))
        }
        val event = InventoryDragEvent(
            player.openInventory,
            null,
            ItemStack(Material.DIAMOND, slots.size),
            false,
            slots.associateWith { ItemStack(Material.DIAMOND) },
        )
        // MockBukkit lacks the slot type lookup used by InventoryFramework for one-slot drags.
        if (slots.size == 1) MenuDragProtectionListener().onDrag(event)
        else server.pluginManager.callEvent(event)
        return event
    }
}
