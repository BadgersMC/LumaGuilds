package net.lumalyte.lg.interaction.listeners

import com.github.stefvanschie.inventoryframework.gui.type.util.Gui
import org.bukkit.event.EventHandler
import org.bukkit.event.EventPriority
import org.bukkit.event.Listener
import org.bukkit.event.inventory.InventoryDragEvent

/**
 * Stops players dragging items into an InventoryFramework menu. Anything left in such a
 * menu's inventory is discarded when it closes.
 *
 * InventoryFramework treats a one-slot drag as a click, so each menu's click handlers
 * already decide that case. A drag across several slots reaches no click handler.
 */
internal class MenuDragProtectionListener : Listener {
    // Runs after InventoryFramework, which may overwrite the cancelled flag.
    @EventHandler(priority = EventPriority.HIGH)
    fun onDrag(event: InventoryDragEvent) {
        if (event.rawSlots.size < 2) return
        val menu = event.view.topInventory
        // Anvil and furnace menus are only known to the library's registry; chest menus are their own holder.
        if (Gui.getGui(menu) == null && menu.holder !is Gui) return
        if (event.rawSlots.any { it < menu.size }) event.isCancelled = true
    }
}
