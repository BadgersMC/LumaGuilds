package net.lumalyte.lg.di.runtime

import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import net.lumalyte.lg.LumaGuilds
import org.bukkit.configuration.file.YamlConfiguration
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource

class PaperGuildStartupPreflightTest {
    @ParameterizedTest
    @ValueSource(booleans = [true, false])
    fun `invalid command catalog prevents configuration writes and storage open`(claimsEnabled: Boolean) {
        val plugin = mockk<LumaGuilds>(relaxed = true)
        val commands = NexusGuildCommandRegistration { throw CommandCutoverBlocked("incomplete command catalog") }
        val steps = PaperGuildRuntime(plugin, claimsEnabled, commands)

        assertThrows<CommandCutoverBlocked> { GuildRuntimeLifecycle(steps) { _, _ -> }.start() }

        verify(exactly = 0) { plugin.initConfig() }
        verify(exactly = 0) { plugin.createStorage(any()) }
    }

    @Test
    fun `configuration preserves the approved claims setting`() {
        val plugin = mockk<LumaGuilds>(relaxed = true)
        every { plugin.config } returns YamlConfiguration().apply { set("claims_enabled", false) }

        PaperGuildRuntime(plugin, false, NexusGuildCommandRegistration()).prepareConfiguration()

        verify(exactly = 1) { plugin.initConfig() }
    }

    @Test
    fun `changed claims setting aborts configuration preparation`() {
        val plugin = mockk<LumaGuilds>(relaxed = true)
        every { plugin.config } returns YamlConfiguration().apply { set("claims_enabled", true) }

        assertThrows<IllegalStateException> {
            PaperGuildRuntime(plugin, false, NexusGuildCommandRegistration()).prepareConfiguration()
        }
    }
}
