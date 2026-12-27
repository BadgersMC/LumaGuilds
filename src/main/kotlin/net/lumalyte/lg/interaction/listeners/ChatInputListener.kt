package net.lumalyte.lg.interaction.listeners

import net.lumalyte.lg.application.services.ConfigService
import io.papermc.paper.event.player.AsyncChatEvent
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer
import org.bukkit.entity.Player
import org.bukkit.event.EventHandler
import org.bukkit.event.EventPriority
import org.bukkit.event.Listener
import org.bukkit.event.inventory.InventoryOpenEvent
import org.bukkit.event.player.PlayerQuitEvent
import java.lang.ref.WeakReference
import java.util.*

/** A new inventory supersedes these prompts without reopening their original screen. */
interface InventoryBoundInput : ChatInputHandler {
    fun onInventoryReplaced(player: Player)
}

interface ChatInputHandler {
    fun onChatInput(player: Player, input: String)
    fun onCancel(player: Player)
}

/**
 * Listener for handling chat input when players are prompted to enter guild tag
 */
class ChatInputListener(
    private val configService: ConfigService,
) : Listener {

    init {
        // Initialize ChatInputListener
    }

    /**
     * Gets the configured event priority for chat input handling
     */
    private fun getChatInputPriority(): EventPriority {
        val config = configService.loadConfig()
        val priorityString = config.party.chatInputListenerPriority.uppercase()

        return when (priorityString) {
            "HIGHEST" -> EventPriority.HIGHEST
            "HIGH" -> EventPriority.HIGH
            "NORMAL" -> EventPriority.NORMAL
            "LOW" -> EventPriority.LOW
            "LOWEST" -> EventPriority.LOWEST
            else -> {
                // Default to HIGHEST if invalid priority specified
                EventPriority.HIGHEST
            }
        }
    }

    private class Prompt(val player: Player, val handler: ChatInputHandler) {
        val queued = java.util.concurrent.atomic.AtomicBoolean()
    }

    private val prompts = java.util.concurrent.ConcurrentHashMap<UUID, Prompt>()

    private fun prompt(player: Player) = prompts[player.uniqueId]?.takeIf { it.player === player }

    @EventHandler
    fun onQuit(event: PlayerQuitEvent) = stopInputMode(event.player)

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    fun onInventoryOpen(event: InventoryOpenEvent) {
        val player = event.player as? Player ?: return
        val current = prompt(player) ?: return
        val handler = current.handler as? InventoryBoundInput ?: return
        if (prompts.remove(player.uniqueId, current)) handler.onInventoryReplaced(player)
    }

    fun startInputMode(player: Player, handler: ChatInputHandler) {
        prompts[player.uniqueId] = Prompt(player, handler)
    }

    fun stopInputMode(player: Player) {
        val current = prompt(player) ?: return
        prompts.remove(player.uniqueId, current)
    }

    fun stopInputMode(player: Player, handler: ChatInputHandler): Boolean {
        val current = prompt(player) ?: return false
        return current.handler === handler && prompts.remove(player.uniqueId, current)
    }

    fun isInInputMode(player: Player): Boolean = prompt(player)?.queued?.get() == false

    // Legacy chat and Paper chat may both see the same line before the next tick.
    fun ownsChat(player: Player): Boolean = prompt(player) != null

    // Paper dispatches both chat phases on the same chat worker. The main thread can
    // finish the callback between phases. Never keep message text or players alive here.
    private val privateLegacy = ThreadLocal<WeakReference<Player>>()
    private val privatePaper = ThreadLocal<WeakReference<AsyncChatEvent>>()

    internal fun ownsLegacyLine(player: Player): Boolean =
        privateLegacy.get()?.get() === player || ownsChat(player)

    internal fun ownsPaperLine(event: AsyncChatEvent): Boolean =
        privatePaper.get()?.get() === event || ownsChat(event.player)

    @EventHandler(priority = EventPriority.LOWEST)
    fun onPlayerChat(event: AsyncChatEvent) {
        // Cancellation is mutable. A later legacy handler can restore it after we
        // claimed the line. The next legacy LOWEST resets the marker for new chat.
        val replay = privateLegacy.get()?.get() === event.player
        privateLegacy.remove()
        privatePaper.remove()
        val current = prompt(event.player)
        if (!replay && current == null) return
        privatePaper.set(WeakReference(event))
        val message = event.message()
        suppressReply(event)
        if (!replay && current != null) {
            enqueue(current) { PlainTextComponentSerializer.plainText().serialize(message) }
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    fun onPlayerChatHighest(event: AsyncChatEvent) {
        if (privatePaper.get()?.get() === event) suppressReply(event)
    }

    // Listeners that receive cancelled events can still read their mutable messages.
    // Paper's immutable original and signed message remain accessible to plugins.
    private fun suppressReply(event: AsyncChatEvent) {
        event.isCancelled = true
        event.message(Component.empty())
        event.viewers().clear()
    }

    @Suppress("DEPRECATION")
    private fun suppressReply(event: org.bukkit.event.player.AsyncPlayerChatEvent) {
        event.isCancelled = true
        event.message = ""
        event.recipients.clear()
    }

    @Suppress("DEPRECATION")
    @EventHandler(priority = EventPriority.LOWEST)
    fun onPlayerChatFallbackLowest(event: org.bukkit.event.player.AsyncPlayerChatEvent) {
        privateLegacy.remove()
        val current = prompt(event.player) ?: return
        privateLegacy.set(WeakReference(event.player))
        val message = event.message
        suppressReply(event)
        enqueue(current) { message }
    }

    @Suppress("DEPRECATION")
    @EventHandler(priority = EventPriority.HIGHEST)
    fun onPlayerChatFallbackHighest(event: org.bukkit.event.player.AsyncPlayerChatEvent) {
        if (privateLegacy.get()?.get() === event.player) {
            suppressReply(event)
        } else {
            onPlayerChatFallbackLowest(event)
        }
    }

    private fun enqueue(current: Prompt, text: () -> String) {
        if (!current.queued.compareAndSet(false, true)) return
        val player = current.player
        try {
            val input = text().trim()
            org.bukkit.Bukkit.getScheduler().runTask(net.lumalyte.lg.common.PluginKeys.getPlugin(), Runnable {
                // A replacement prompt (even with the same handler) or disconnect revokes the callback.
                if (!prompts.remove(player.uniqueId, current) || !player.isOnline) return@Runnable
                if (input.equals("cancel", ignoreCase = true)) current.handler.onCancel(player)
                else current.handler.onChatInput(player, input)
            })
        } catch (error: RuntimeException) {
            prompts.remove(player.uniqueId, current)
            throw error
        }
    }
}
