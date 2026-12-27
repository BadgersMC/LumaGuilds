package net.lumalyte.lg.interaction.commands.nexus

import com.mojang.brigadier.arguments.StringArgumentType
import com.mojang.brigadier.suggestion.SuggestionProvider
import com.mojang.brigadier.suggestion.SuggestionsBuilder
import io.papermc.paper.command.brigadier.CommandSourceStack
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.future.future
import kotlinx.coroutines.isActive
import kotlinx.coroutines.runInterruptible
import net.lumalyte.lg.interaction.commands.GuildCommandCompletions
import net.lumalyte.lg.interaction.help.HelpTopics
import org.bukkit.entity.Player
import java.util.concurrent.Executor

/** Nexus `@Suggests` keys for the `/guild` family; guild-prefixed so the central provider map cannot collide. */
internal object NexusGuildSuggestionKeys {
    const val SET_HOME_NAMES = "guild.sethomenames"
    const val HELP_TOPICS = "guild.helptopics"
    const val CONFIRM = "guild.confirm"
    const val ALLY_SLOTS = "guild.allyslots"
    const val ALLY_SLOT_OR_CONFIRM = "guild.allyslotorconfirm"
    const val SECOND_VAULT = "guild.secondvault"
    const val ALL_PLAYERS = "guild.allplayers"
    const val PLAYERS = "guild.players"
    const val GUILD_MEMBERS = "guild.guildmembers"
    const val GUILD_MEMBER_TOKENS = "guild.guildmembertokens"
    const val GUILD_BANS = "guild.guildbans"
    const val GUILD_NAME_TOKENS = "guild.guildnametokens"
    const val GUILDS = "guild.guilds"
    const val PENDING_INVITES = "guild.pendinginvites"
    const val GUILDS_OR_PLAYERS = "guild.guildsorplayers"
    const val ALLY_GUILDS = "guild.allyguilds"
    const val RENAME_HOME_NAMES = "guild.renamehomenames"
    const val GUILD_HOMES = "guild.guildhomes"
    const val GUILD_ACCESSIBLE_HOMES = "guild.guildaccessiblehomes"
    const val HOME_UNLOCK_NAMES = "guild.homeunlocknames"
    const val UNLOCKED_EMOJIS = "guild.unlockedemojis"
    const val ON_OFF = "guild.onoff"
    const val ON_OFF_TOGGLE = "guild.onofftoggle"
}

/**
 * Builds every provider referenced by [NexusGuildCommands] from the shared [GuildCommandCompletions].
 * Values are filtered by the typed prefix case-insensitively, as ACF did; player-scoped sources
 * return nothing for non-player senders (ACF `context.player == null`). Route permission and
 * player-only filtering is applied by the Nexus argument node itself.
 */
@JvmOverloads
internal fun nexusGuildSuggestionProviders(
    completions: GuildCommandCompletions,
    serverThread: Executor,
    scope: CoroutineScope,
    ioDispatcher: CoroutineDispatcher,
    moderationPrefix: () -> String? = ::moderationPlayerPrefix,
): Map<String, SuggestionProvider<CommandSourceStack>> {
    fun <T> submit(read: () -> T) = scope.future(ioDispatcher) { runInterruptible { read() } }
    fun any(values: (CommandSourceStack) -> List<String>) = SuggestionProvider<CommandSourceStack> { ctx, builder ->
        val typed = builder.remaining.lowercase()
        values(ctx.source).filter { it.lowercase().startsWith(typed) }.forEach(builder::suggest)
        builder.buildFuture()
    }
    // GuildNameToken advertises Brigadier's quotable string. A raw apostrophe, ampersand
    // or colon can be accepted by the server but not parsed as one token by a Java client.
    // Greedy routes must instead receive the literal name, including spaces and punctuation.
    fun tokens(values: (CommandSourceStack) -> List<String>) = SuggestionProvider<CommandSourceStack> { ctx, builder ->
        val typed = builder.remaining
        values(ctx.source).asSequence()
            .filter { it.isNotEmpty() && it.none(Char::isWhitespace) }
            .mapNotNull { name ->
                val encoded = StringArgumentType.escapeIfRequired(name)
                encoded.takeIf {
                    // Either a raw prefix, or a partially entered native quoted token (including escapes).
                    name.startsWith(typed.removePrefix("\""), ignoreCase = true) ||
                        encoded.startsWith(typed, ignoreCase = true)
                }
            }
            .forEach(builder::suggest)
        builder.buildFuture()
    }
    fun playerTokens(values: (Player) -> List<String>) = tokens { source ->
        (source.sender as? Player)?.let(values) ?: emptyList()
    }
    fun player(values: (Player) -> List<String>) = any { source ->
        (source.sender as? Player)?.let(values) ?: emptyList()
    }
    fun moderationNames(names: List<String>, builder: SuggestionsBuilder) {
        val typed = builder.remaining
        for (name in names) {
            if (name == "<player>") {
                // Legacy empty-list hint, not an actual offline player.
                if (name.startsWith(typed, ignoreCase = true)) builder.suggest(name)
            } else if (isModerationName(name, moderationPrefix)) {
                val encoded = StringArgumentType.escapeIfRequired(name)
                if (name.startsWith(typed, ignoreCase = true) || encoded.startsWith(typed, ignoreCase = true)) {
                    builder.suggest(encoded)
                }
            }
        }
    }
    return with(NexusGuildSuggestionKeys) {
        mapOf(
            SET_HOME_NAMES to playerTokens(completions::setHomeNames),
            HELP_TOPICS to any { HelpTopics.all.map { it.slug } },
            CONFIRM to any { listOf("confirm") },
            ALLY_SLOTS to any { listOf("1", "2") },
            ALLY_SLOT_OR_CONFIRM to any { listOf("1", "2", "confirm") },
            SECOND_VAULT to any { listOf("2") },
            ALL_PLAYERS to any { completions.allPlayers() },
            PLAYERS to any { completions.visiblePlayers(it.sender) },
            GUILD_MEMBERS to player(completions::guildMembers),
            GUILD_MEMBER_TOKENS to SuggestionProvider { ctx, builder ->
                (ctx.source.sender as? Player)?.let { moderationNames(completions.guildMembers(it), builder) }
                builder.buildFuture()
            },
            GUILD_BANS to SuggestionProvider { ctx, builder ->
                val player = ctx.source.sender as? Player ?: return@SuggestionProvider builder.buildFuture()
                val lookup = completions.snapshotBans(player) ?: return@SuggestionProvider builder.buildFuture()
                val result = SuggestionsBuilder(builder.input, builder.start)
                submit(lookup.read).thenApplyAsync({ ids ->
                    if (scope.isActive) lookup.resolve(ids) else emptyList()
                }, serverThread).handle { names, failure ->
                    if (failure == null) moderationNames(names, result)
                    result.build()
                }
            },
            GUILD_NAME_TOKENS to tokens { completions.guilds() },
            GUILDS to any { completions.guilds() },
            PENDING_INVITES to SuggestionProvider { ctx, builder ->
                val id = (ctx.source.sender as? Player)?.uniqueId ?: return@SuggestionProvider builder.buildFuture()
                val lookup = completions.snapshotPendingInvites(id)
                val prefix = builder.remaining.lowercase()
                val result = SuggestionsBuilder(builder.input, builder.start)
                submit(lookup).handle { names, failure ->
                    if (failure == null) names.filter { it.lowercase().startsWith(prefix) }.forEach(result::suggest)
                    result.build()
                }
            },
            GUILDS_OR_PLAYERS to any { completions.guildsOrPlayers() },
            ALLY_GUILDS to playerTokens(completions::allyGuilds),
            GUILD_HOMES to player(completions::guildHomes),
            RENAME_HOME_NAMES to playerTokens { sender ->
                if (sender.hasPermission("lumaguilds.guild.sethome")) completions.guildHomes(sender) else emptyList()
            },
            GUILD_ACCESSIBLE_HOMES to playerTokens { sender ->
                // The shared home literal can also be reached with only the home unlock permission.
                if (sender.hasPermission("lumaguilds.guild.home")) completions.accessibleHomes(sender) else emptyList()
            },
            HOME_UNLOCK_NAMES to player { sender ->
                // Unlock has its own permission; do not widen the shared /guild home provider.
                if (sender.hasPermission("lumaguilds.guild.sethome")) completions.accessibleHomes(sender) else emptyList()
            },
            UNLOCKED_EMOJIS to player(completions::unlockedEmojis),
            ON_OFF to any { GuildCommandCompletions.ON_OFF },
            ON_OFF_TOGGLE to any { GuildCommandCompletions.ON_OFF_TOGGLE },
        )
    }
}
