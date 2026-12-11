package net.lumalyte.lg.interaction.commands.nexus

import com.mojang.brigadier.suggestion.SuggestionProvider
import io.papermc.paper.command.brigadier.CommandSourceStack
import net.badgersmc.nexus.commands.annotations.Arg
import net.badgersmc.nexus.commands.annotations.Command
import net.badgersmc.nexus.commands.annotations.Context
import net.badgersmc.nexus.paper.commands.annotations.Greedy
import net.badgersmc.nexus.paper.commands.annotations.Permission
import net.badgersmc.nexus.paper.commands.annotations.PlayerOnly
import net.badgersmc.nexus.paper.commands.annotations.Subcommand
import net.badgersmc.nexus.paper.commands.annotations.Suggests
import net.lumalyte.lg.interaction.commands.PartyChatHandler
import org.bukkit.entity.Player

private const val PARTY_CHAT_PERMISSION = "lumaguilds.partychat"

/** One greedy route lets PartyChatIntent distinguish standalone controls from ordinary message prefixes. */
@Command(name = "pc", aliases = ["pchat", "partychat"])
class NexusPartyChatCommand(
    private val handler: PartyChatHandler,
) {
    @Subcommand("")
    @Permission(PARTY_CHAT_PERMISSION)
    @PlayerOnly
    fun execute(
        @Context player: Player,
        @Arg(name = "message", required = false) @Suggests(NexusPartyChatSuggestions.KEY) @Greedy message: String? = null,
    ) = handler.defaultRoute(player, message)
}

/**
 * Nexus equivalent of the legacy ACF `@parties` async completion. Central registration passes
 * `mapOf(NexusPartyChatSuggestions.KEY to NexusPartyChatSuggestions.provider { handler })` to
 * `PaperCommandRegistry`. The provider uses the same sender and permission as execution.
 */
object NexusPartyChatSuggestions {
    const val KEY = "parties"

    fun provider(handler: () -> PartyChatHandler): SuggestionProvider<CommandSourceStack> =
        SuggestionProvider { context, builder ->
            val source = context.source
            val player = source.sender as? Player ?: return@SuggestionProvider builder.buildFuture()
            if (!player.hasPermission(PARTY_CHAT_PERMISSION)) return@SuggestionProvider builder.buildFuture()
            val argument = builder.remaining
            val separator = argument.indexOfFirst { it.isWhitespace() }
            val switchTarget = separator >= 0 && argument.substring(0, separator).equals("switch", ignoreCase = true)
            val target = when {
                separator < 0 -> builder
                switchTarget -> {
                    var start = separator
                    while (start < argument.length && argument[start].isWhitespace()) start++
                    builder.createOffset(builder.start + start)
                }
                else -> return@SuggestionProvider builder.buildFuture()
            }
            handler().partySuggestions(player.uniqueId, switchTarget)
                .filter { it.startsWith(target.remaining, ignoreCase = true) }
                .forEach(target::suggest)
            target.buildFuture()
        }
}
