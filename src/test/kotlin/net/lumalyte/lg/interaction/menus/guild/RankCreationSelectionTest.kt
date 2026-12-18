package net.lumalyte.lg.interaction.menus.guild

import io.mockk.Runs
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.spyk
import io.mockk.unmockkAll
import net.badgersmc.nexus.i18n.LangService
import net.kyori.adventure.text.Component
import net.lumalyte.lg.application.services.ConfigService
import net.lumalyte.lg.application.services.GuildChatRankSettingsService
import net.lumalyte.lg.application.services.MemberService
import net.lumalyte.lg.application.services.RankService
import net.lumalyte.lg.config.MainConfig
import net.lumalyte.lg.domain.entities.Guild
import net.lumalyte.lg.domain.entities.Rank
import net.lumalyte.lg.domain.entities.RankPermission
import net.lumalyte.lg.interaction.menus.MenuNavigator
import org.bukkit.Material
import org.bukkit.entity.Player
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.dsl.module
import org.mockbukkit.mockbukkit.MockBukkit
import java.time.Instant
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertTrue

internal class RankCreationSelectionTest {
    @AfterEach fun cleanup() {
        stopKoin()
        unmockkAll()
        MockBukkit.unmock()
    }

    @Test fun categoryDoesNotGrant() {
        val server = MockBukkit.mock()
        val player = server.addPlayer()
        configureServices()
        val menu = createMenu(player)
        openCategory(menu)
        val field = menu.javaClass.getDeclaredField("selectedPermissions").apply { isAccessible = true }
        assertTrue((field.get(menu) as Set<*>).isEmpty(), "Opening a category must not grant permissions")
    }

    @Test fun rankCreationRejectsBlockOnlyIconsAndAllowsClearing() {
        val player = MockBukkit.mock().addPlayer()
        configureServices()
        val menu = createMenu(player)
        val inputMode = RankCreationMenu::class.java.getDeclaredField("inputMode").apply { isAccessible = true }
        val rankIcon = RankCreationMenu::class.java.getDeclaredField("rankIcon").apply { isAccessible = true }

        inputMode.set(menu, "icon")
        menu.onChatInput(player, "PLAYER_WALL_HEAD")
        assertEquals(Material.AIR, rankIcon.get(menu))
        assertEquals("icon", inputMode.get(menu))

        menu.onChatInput(player, "player_head")
        assertEquals(Material.PLAYER_HEAD, rankIcon.get(menu))

        inputMode.set(menu, "icon")
        menu.onChatInput(player, "AIR")
        assertEquals(Material.AIR, rankIcon.get(menu))
        assertEquals("", inputMode.get(menu))
    }

    @Test fun rankManagementOpensWithAnExistingBlockOnlyIcon() {
        val player = MockBukkit.mock().addPlayer()
        val guild = Guild(UUID.randomUUID(), "Selection", createdAt = Instant.EPOCH)
        val rank = Rank(UUID.randomUUID(), guild.id, "Owner", icon = "PLAYER_WALL_HEAD")
        val member = rank.copy(id = UUID.randomUUID(), name = "Member", priority = 1, icon = "PLAYER_HEAD")
        configureServices(setOf(rank, member))

        GuildRankManagementMenu(mockk(relaxed = true), player, guild, services = net.lumalyte.lg.interaction.menus.javaBLegacyTestMenuServices()).open()

        assertEquals(Material.DIAMOND_SWORD, player.openInventory.topInventory.getItem(0)?.type)
        assertEquals(Material.PLAYER_HEAD, player.openInventory.topInventory.getItem(1)?.type)
    }

    private fun openCategory(menu: RankCreationMenu) {
        val method =
            menu.javaClass.getDeclaredMethod(
                "openPermissionCategorySelection",
                String::class.java,
                List::class.java,
            )
        method.isAccessible = true
        method.invoke(menu, "Banking", listOf(RankPermission.DEPOSIT_TO_BANK, RankPermission.WITHDRAW_FROM_BANK))
    }

    private fun createMenu(player: Player): RankCreationMenu {
        val menu =
            spyk(
                RankCreationMenu(
                    mockk<MenuNavigator>(relaxed = true),
                    player,
                    Guild(UUID.randomUUID(), "Selection", createdAt = Instant.EPOCH),
                    services = net.lumalyte.lg.interaction.menus.javaBLegacyTestMenuServices(),
                ),
            )
        every { menu.open() } just Runs
        return menu
    }

    private fun configureServices(savedRanks: Set<Rank> = emptySet()) {
        configureBukkit()
        val lang = mockk<LangService>(relaxed = true)
        every { lang.raw(any()) } returns LABEL
        every { lang.msg(any()) } returns Component.text(LABEL)
        every { lang.msg(any(), any()) } returns Component.text(LABEL)
        every { lang.msg(any(), any(), any()) } returns Component.text(LABEL)
        val ranks = mockk<RankService>(relaxed = true)
        every { ranks.hasPermission(any(), any(), any()) } returns true
        every { ranks.listRanks(any()) } returns savedRanks
        startKoin { modules(servicesModule(lang, ranks)) }
    }

    private fun servicesModule(lang: LangService, ranks: RankService): org.koin.core.module.Module {
        return module {
            single { lang }
            single { ranks }
            single<MemberService> { mockk { every { getMembersByRank(any(), any()) } returns emptySet() } }
            single<GuildChatRankSettingsService> { mockk(relaxed = true) }
            single<ConfigService> { mockk { every { loadConfig() } returns MainConfig() } }
        }
    }

    private fun configureBukkit() {
        val plugin = MockBukkit.createMockPlugin()
        mockkStatic(org.bukkit.plugin.java.JavaPlugin::class)
        every {
            org.bukkit.plugin.java.JavaPlugin
                .getProvidingPlugin(any())
        } returns plugin
    }

    private companion object {
        const val LABEL = "Permission"
    }
}
