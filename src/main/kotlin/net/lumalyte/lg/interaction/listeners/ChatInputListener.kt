package net.lumalyte.lg.interaction.listeners

import net.lumalyte.lg.application.services.ConfigService
import io.papermc.paper.event.player.AsyncChatEvent
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer
import org.bukkit.entity.Player
import org.bukkit.event.EventHandler
import org.bukkit.event.EventPriority
import org.bukkit.event.Listener
import org.bukkit.event.player.PlayerQuitEvent
import java.util.*

/**
 * Interface for handling different types of chat input
 */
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

    @EventHandler(priority = EventPriority.LOWEST)
    fun onPlayerChat(event: AsyncChatEvent) {
        val current = prompt(event.player) ?: return
        event.isCancelled = true
        event.viewers().clear()
        enqueue(current) { PlainTextComponentSerializer.plainText().serialize(event.message()) }
    }

    @Suppress("DEPRECATION")
    @EventHandler(priority = EventPriority.LOWEST)
    fun onPlayerChatFallbackLowest(event: org.bukkit.event.player.AsyncPlayerChatEvent) {
        val current = prompt(event.player) ?: return
        event.isCancelled = true
        event.recipients.clear()
        enqueue(current) { event.message }
    }

    @Suppress("DEPRECATION")
    @EventHandler(priority = EventPriority.HIGHEST)
    fun onPlayerChatFallbackHighest(event: org.bukkit.event.player.AsyncPlayerChatEvent) =
        onPlayerChatFallbackLowest(event)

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
