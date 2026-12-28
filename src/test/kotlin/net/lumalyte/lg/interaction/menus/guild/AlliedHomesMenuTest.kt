package net.lumalyte.lg.interaction.menus.guild

import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import io.mockk.verify
import net.badgersmc.nexus.i18n.LangService
import net.kyori.adventure.text.Component
import net.lumalyte.lg.application.services.GuildService
import net.lumalyte.lg.domain.entities.Guild
import net.lumalyte.lg.domain.entities.GuildHome
import net.lumalyte.lg.domain.values.Position3D
import net.lumalyte.lg.interaction.menus.MenuFactory
import net.lumalyte.lg.interaction.menus.MenuNavigator
import org.bukkit.Material
import org.bukkit.event.inventory.InventoryClickEvent
import org.bukkit.plugin.java.JavaPlugin
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.dsl.module
import org.mockbukkit.mockbukkit.MockBukkit
import java.time.Instant
import java.util.UUID
import kotlin.test.assertEquals

/** REQ-180: the guild sets, moves and removes its allied homes from the menu. */
class AlliedHomesMenuTest {
    private companion object {
        const val SECOND_SLOT_X = 3
    }

    @BeforeEach fun setup() = stopKoin()

    @AfterEach fun cleanup() {
        stopKoin()
        unmockkStatic(JavaPlugin::class)
        MockBukkit.unmock()
    }

    private val server = MockBukkit.mock()
    private val player = server.addPlayer()
    private val guild = Guild(UUID.randomUUID(), "Host", createdAt = Instant.now())
    private val factory = mockk<MenuFactory>(relaxed = true)
    private val guilds = mockk<GuildService>(relaxed = true)

    private fun pane(slots: Int, home1: GuildHome? = null): net.lumalyte.lg.utils.inventoryframework.StaticPane {
        val plugin = MockBukkit.createMockPlugin()
        mockkStatic(JavaPlugin::class)
        every { JavaPlugin.getProvidingPlugin(any<Class<*>>()) } returns plugin
        val lang = mockk<LangService>(relaxed = true)
        every { lang.msg(any()) } returns Component.text("msg")
        every { lang.msg(any(), any()) } returns Component.text("msg")
        every { guilds.allyHomeSlots(guild.id) } returns slots
        every { guilds.getAllyHome(guild.id, 1) } returns home1
        every { guilds.getAllyHome(guild.id, 2) } returns null
        every { guilds.setAllyHome(any(), any(), any(), any()) } returns true
        every { guilds.removeAllyHome(any(), any(), any()) } returns true
        startKoin {
            modules(
                module {
                    single { guilds }
                    single { lang }
                    single { factory }
                },
            )
        }
        return AlliedHomesMenu(mockk<MenuNavigator>(relaxed = true), player, guild, services = javaALegacyMenuServices()).buildPane()
    }

    private fun clickEvent(right: Boolean): InventoryClickEvent = mockk(relaxed = true) {
        every { isRightClick } returns right
    }

    @Test
    fun `left-click sets allied home 1 where the player stands`() {
        val p = pane(slots = 1)
        requireNotNull(p.getItem(1, 0)).callAction(clickEvent(right = false))
        val at = player.location
        verify { guilds.setAllyHome(guild.id, GuildHome(at.world.uid, Position3D(at.blockX, at.blockY, at.blockZ)), player.uniqueId, 1) }
    }

    /** Left-click on an occupied allied home waits for confirmation. */
    @Test
    fun occupiedSlotWaits() {
        val p = pane(slots = 1, home1 = GuildHome(UUID.randomUUID(), Position3D(1, 1, 1)))
        requireNotNull(p.getItem(1, 0)).callAction(clickEvent(right = false))
        verify(exactly = 0) { guilds.setAllyHome(any(), any(), any(), any()) }
    }

    /** Confirmation binds the original destination and cannot be replayed. */
    @Test
    fun moveUsesOriginalLocationOnce() {
        val p = pane(1, GuildHome(UUID.randomUUID(), Position3D(1, 1, 1)))
        val answer = io.mockk.slot<() -> Unit>()
        every { factory.createConfirmationMenu(any(), player, any(), capture(answer)) } returns mockk(relaxed = true)
        val at = player.location
        requireNotNull(p.getItem(1, 0)).callAction(clickEvent(false))
        player.teleport(at.clone().add(1.0, 0.0, 0.0))
        answer.captured()
        answer.captured()
        verify(exactly = 1) {
            guilds.setAllyHome(
                guild.id,
                GuildHome(at.world.uid, Position3D(at.blockX, at.blockY, at.blockZ)),
                player.uniqueId,
                1,
            )
        }
    }

    /** Stale confirmation cannot overwrite a changed second home. */
    @Test
    fun changedSlotRejectsMove() {
        val p = pane(2)
        val answer = io.mockk.slot<() -> Unit>()
        every { factory.createConfirmationMenu(any(), player, any(), capture(answer)) } returns mockk(relaxed = true)
        every { guilds.getAllyHome(guild.id, 2) } returns GuildHome(UUID.randomUUID(), Position3D(1, 1, 1))
        requireNotNull(p.getItem(SECOND_SLOT_X, 0)).callAction(clickEvent(false))
        every { guilds.getAllyHome(guild.id, 2) } returns null
        answer.captured()
        verify(exactly = 0) { guilds.setAllyHome(any(), any(), any(), any()) }
    }

    @Test
    fun `right-click removes a set allied home`() {
        val p = pane(slots = 1, home1 = GuildHome(UUID.randomUUID(), Position3D(1, 2, 3)))
        requireNotNull(p.getItem(1, 0)).callAction(clickEvent(right = true))
        verify { guilds.removeAllyHome(guild.id, player.uniqueId, 1) }
    }

    @Test
    fun `slot 2 is locked below Prestige II and usable at it`() {
        assertEquals(Material.BARRIER, pane(slots = 1).getItem(3, 0)!!.item.type)
        stopKoin()
        val p = pane(slots = 2)
        requireNotNull(p.getItem(3, 0)).callAction(clickEvent(right = false))
        verify { guilds.setAllyHome(guild.id, any(), player.uniqueId, 2) }
    }
}
