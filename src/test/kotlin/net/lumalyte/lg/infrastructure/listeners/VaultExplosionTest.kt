package net.lumalyte.lg.infrastructure.listeners

import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import net.lumalyte.lg.application.services.ConfigService
import net.lumalyte.lg.application.services.GuildVaultService
import net.lumalyte.lg.config.MainConfig
import net.lumalyte.lg.infrastructure.services.SecondVaultService
import org.bukkit.ExplosionResult
import org.bukkit.Material
import org.bukkit.block.Block
import org.bukkit.event.block.BlockExplodeEvent
import org.bukkit.event.entity.EntityExplodeEvent
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import java.util.UUID
import kotlin.test.assertEquals

internal class VaultExplosionTest {
    private val config = mockk<ConfigService> { every { loadConfig() } returns MainConfig() }
    private val vault = mockk<GuildVaultService>()
    private val secondary = mockk<SecondVaultService>(relaxed = true)
    private val chest = mockk<Block> {
        every { type } returns Material.CHEST
        every { location } returns mockk()
    }
    private val blocks = mutableListOf(chest)

    private fun destructive(result: ExplosionResult) =
        result == ExplosionResult.DESTROY || result == ExplosionResult.DESTROY_WITH_DECAY

    @ParameterizedTest
    @EnumSource(ExplosionResult::class)
    fun primaryOnlyInspectsChestsThatCanBreak(result: ExplosionResult) {
        val listener = VaultProtectionListener(VaultProtectionListenerDependencies(
            vaultService = lazyOf(vault), guildService = lazy { mockk() }, guildRepository = lazy { mockk() },
            rankService = lazy { mockk() }, memberService = lazy { mockk() }, configService = lazyOf(config),
            hologramService = lazy { mockk() }, lang = lazy { mockk() },
        ))
        every { vault.getGuildForVaultChest(chest.location) } returns null
        val event = mockk<EntityExplodeEvent>()
        every { event.explosionResult } returns result
        every { event.blockList() } returns blocks
        listener.onEntityExplode(event)
        verify(exactly = if (destructive(result)) 1 else 0) { vault.getGuildForVaultChest(any()) }
    }

    @ParameterizedTest
    @EnumSource(ExplosionResult::class)
    fun secondaryEntityExplosion(result: ExplosionResult) {
        val event = mockk<EntityExplodeEvent>()
        every { event.explosionResult } returns result
        every { event.blockList() } returns blocks
        checkSecondary(result) { it.onEntityExplode(event) }
    }

    @ParameterizedTest
    @EnumSource(ExplosionResult::class)
    fun secondaryBlockExplosion(result: ExplosionResult) {
        val event = mockk<BlockExplodeEvent>()
        every { event.explosionResult } returns result
        every { event.blockList() } returns blocks
        checkSecondary(result) { it.onBlockExplode(event) }
    }

    private fun checkSecondary(result: ExplosionResult, explode: (SecondVaultListener) -> Unit) {
        val id = UUID.randomUUID()
        every { secondary.guildAt(chest.location) } returns id
        explode(SecondVaultListener(secondary, vault, mockk(), mockk(), config, mockk()))
        val expected = if (destructive(result)) 1 else 0
        verify(exactly = expected) { secondary.guildAt(any()) }
        val drop = config.loadConfig().vault.dropItemsOnExplosion
        verify(exactly = expected) { secondary.remove(id, drop, clearBlock = true) }
        assertEquals(!destructive(result), chest in blocks)
    }
}
