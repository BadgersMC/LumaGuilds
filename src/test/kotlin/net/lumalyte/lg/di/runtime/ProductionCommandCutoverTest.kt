package net.lumalyte.lg.di.runtime

import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test

/** Release-only: an artifact that cannot pass the real startup gate must not be published. */
@Tag("production-cutover")
class ProductionCommandCutoverTest {
    @Test
    fun `command cutover permits production startup with claims enabled`() {
        NexusGuildCommandRegistration().verify(claimsEnabled = true)
    }

    @Test
    fun `command cutover permits production startup with claims disabled`() {
        NexusGuildCommandRegistration().verify(claimsEnabled = false)
    }
}
