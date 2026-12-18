package net.lumalyte.lg.interaction.commands

import net.badgersmc.nexus.commands.annotations.Arg
import net.badgersmc.nexus.paper.commands.annotations.Suggests
import net.badgersmc.nexus.paper.commands.annotations.Subcommand
import net.lumalyte.lg.interaction.commands.nexus.NexusGuildCommands
import org.junit.jupiter.api.Test
import kotlin.test.assertTrue

/** REQ-189: each player argument has a meaningful syntax hint or named suggestion provider. */
class GuildCommandCompletionContractTest {
    @Test
    fun eachGuildArgumentHasAValidSyntaxHintOrProvider() {
        val routes = NexusGuildCommands::class.java.declaredMethods.filter { it.isAnnotationPresent(Subcommand::class.java) }
        val args = routes.flatMap { it.parameters.toList() }.filter { it.isAnnotationPresent(Arg::class.java) }
        assertTrue(args.isNotEmpty())
        args.forEach { parameter ->
            val hint = parameter.getAnnotation(Arg::class.java).name
            val provider = parameter.getAnnotation(Suggests::class.java)?.value
            assertTrue(hint.matches(Regex("[A-Za-z][A-Za-z0-9]*")) || !provider.isNullOrBlank(), hint)
        }
    }
}
