package net.lumalyte.lg.interaction.commands

import net.badgersmc.nexus.paper.commands.annotations.Greedy
import net.badgersmc.nexus.paper.commands.annotations.Subcommand
import net.badgersmc.nexus.paper.commands.annotations.Suggests
import net.lumalyte.lg.interaction.commands.nexus.NexusPartyChatCommand
import net.lumalyte.lg.interaction.commands.nexus.NexusPartyChatSuggestions
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** REQ-221: the root consumes plain text and offers only current party-chat actions. */
internal class PartyChatCommandContractTest {
    @Test
    fun oneDefaultHandlerWithCompletion() {
        val root = NexusPartyChatCommand::class.java.declaredMethods.single {
            it.getAnnotation(Subcommand::class.java)?.value == ""
        }
        val input = root.parameters.last()
        assertTrue(input.isAnnotationPresent(Greedy::class.java))
        assertEquals(NexusPartyChatSuggestions.KEY, input.getAnnotation(Suggests::class.java).value)
    }
}
