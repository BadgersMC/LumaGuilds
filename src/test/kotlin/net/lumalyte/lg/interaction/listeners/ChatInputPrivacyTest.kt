@file:Suppress("DEPRECATION")

package net.lumalyte.lg.interaction.listeners

import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkObject
import io.mockk.verify
import io.papermc.paper.chat.ChatRenderer
import io.papermc.paper.event.player.AsyncChatEvent
import net.kyori.adventure.audience.Audience
import net.kyori.adventure.chat.SignedMessage
import net.kyori.adventure.text.Component
import net.lumalyte.lg.common.PluginKeys
import org.bukkit.entity.Player
import org.bukkit.event.EventPriority
import org.bukkit.event.Listener
import org.bukkit.event.player.AsyncPlayerChatEvent
import org.bukkit.plugin.Plugin
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockbukkit.mockbukkit.MockBukkit
import org.mockbukkit.mockbukkit.ServerMock
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

internal class ChatInputPrivacyTest {
    private lateinit var server: ServerMock
    private lateinit var plugin: Plugin
    private lateinit var player: Player
    private lateinit var observer: Player
    private val input = ChatInputListener(mockk())
    private val handler = mockk<ChatInputHandler>(relaxed = true)

    @BeforeEach fun setup() {
        server = MockBukkit.mock()
        plugin = MockBukkit.createMockPlugin()
        mockkObject(PluginKeys)
        every { PluginKeys.getPlugin() } returns plugin
        player = server.addPlayer()
        observer = server.addPlayer()
        server.pluginManager.registerEvents(input, plugin)
        input.startInputMode(player, handler)
    }

    @AfterEach fun cleanup() {
        unmockkObject(PluginKeys)
        MockBukkit.unmock()
    }

    private fun legacy() = AsyncPlayerChatEvent(false, player, "1,234", mutableSetOf(observer))

    private fun paper(): AsyncChatEvent {
        val amount = Component.text("1,234")
        return AsyncChatEvent(false, player, mutableSetOf<Audience>(observer), ChatRenderer.defaultRenderer(),
            amount, amount, SignedMessage.system("1,234", amount))
    }

    @Test fun observersOfCancelledEventsCannotReadTheMutableReply() {
        val seen = mutableListOf<Any>()
        val listener = object : Listener {}
        server.pluginManager.registerEvent(AsyncPlayerChatEvent::class.java, listener, EventPriority.LOW,
            { _, event -> seen.add((event as AsyncPlayerChatEvent).message) }, plugin, false)
        server.pluginManager.registerEvent(AsyncChatEvent::class.java, listener, EventPriority.LOW,
            { _, event -> seen.add((event as AsyncChatEvent).message()) }, plugin, false)

        val first = legacy()
        server.pluginManager.callEvent(first)
        val second = paper().apply { isCancelled = first.isCancelled }
        server.pluginManager.callEvent(second)
        server.scheduler.performTicks(2)

        verify(exactly = 1) { handler.onChatInput(player, "1,234") }
        assertEquals(listOf<Any>("", Component.empty()), seen)
    }

    @Test fun aReenabledPaperReplyCannotReachThePartyAfterTheCallback() {
        server.pluginManager.callEvent(legacy())
        server.scheduler.performTicks(2)
        assertFalse(input.ownsChat(player))

        // A competing plugin reset the cancellation flag after legacy processing.
        val second = paper()
        server.pluginManager.callEvent(second)
        assertTrue(input.ownsPaperLine(second))
        assertTrue(second.isCancelled && second.viewers().isEmpty())
        val ordinary = paper()
        server.pluginManager.callEvent(ordinary)
        assertFalse(ordinary.isCancelled)
        assertEquals(Component.text("1,234"), ordinary.message())
        assertTrue(observer in ordinary.viewers())
    }

    @Test fun aReenabledPaperReplyCannotSubmitToANewerPrompt() {
        server.pluginManager.callEvent(legacy())
        val next = mockk<ChatInputHandler>(relaxed = true)
        input.startInputMode(player, next)
        server.pluginManager.callEvent(paper())
        server.scheduler.performTicks(2)

        verify(exactly = 0) { next.onChatInput(any(), any()) }
        assertTrue(input.isInInputMode(player))
    }

    @Test fun aLaterFormatterCannotRestoreLegacyDelivery() {
        server.pluginManager.registerEvent(AsyncPlayerChatEvent::class.java, object : Listener {}, EventPriority.HIGH,
            { _, event ->
                event as AsyncPlayerChatEvent
                event.isCancelled = false
                event.recipients.add(observer)
                event.message = "1,234"
            }, plugin, false)
        val reply = legacy()
        server.pluginManager.callEvent(reply)
        server.scheduler.performTicks(2)

        verify(exactly = 1) { handler.onChatInput(player, "1,234") }
        assertTrue(reply.isCancelled && reply.recipients.isEmpty())
        assertEquals("", reply.message)
    }

    @Test fun aLaterFormatterCannotRestorePaperDelivery() {
        server.pluginManager.registerEvent(AsyncChatEvent::class.java, object : Listener {}, EventPriority.HIGH,
            { _, event ->
                event as AsyncChatEvent
                event.isCancelled = false
                event.viewers().add(observer)
                event.message(event.originalMessage())
            }, plugin, false)
        val reply = paper()
        server.pluginManager.callEvent(reply)
        server.scheduler.performTicks(2)

        verify(exactly = 1) { handler.onChatInput(player, "1,234") }
        assertTrue(reply.isCancelled && reply.viewers().isEmpty())
        assertEquals(Component.empty(), reply.message())
    }
}
