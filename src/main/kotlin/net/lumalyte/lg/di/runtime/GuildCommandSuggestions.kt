package net.lumalyte.lg.di.runtime

import com.mojang.brigadier.suggestion.SuggestionProvider
import com.mojang.brigadier.suggestion.SuggestionsBuilder
import kotlinx.coroutines.Job
import net.lumalyte.lg.interaction.commands.nexus.NexusGuildSuggestionKeys
import io.papermc.paper.command.brigadier.CommandSourceStack
import net.lumalyte.lg.interaction.commands.GuildCommandCompletions
import net.lumalyte.lg.interaction.commands.PartyChatHandler
import net.lumalyte.lg.interaction.commands.nexus.NexusPartyChatSuggestions
import net.lumalyte.lg.interaction.commands.nexus.SubmitInviteLookup
import net.lumalyte.lg.interaction.commands.nexus.claimCommandSuggestionProviders
import net.lumalyte.lg.interaction.commands.nexus.nexusGuildSuggestionProviders
import org.bukkit.Bukkit
import java.util.concurrent.CompletableFuture
import java.util.concurrent.Executor

internal fun runtimeCommandSuggestions(
    guild: GuildCommandCompletions,
    party: PartyChatHandler,
    claimsEnabled: Boolean,
    serverThread: Executor,
    inviteLifetime: Job,
    submitInviteLookup: SubmitInviteLookup,
): Map<String, SuggestionProvider<CommandSourceStack>> {
    val providers = buildMap {
        putAll(nexusGuildSuggestionProviders(guild, submitInviteLookup))
        put(NexusPartyChatSuggestions.KEY, NexusPartyChatSuggestions.provider { party })
        if (claimsEnabled) putAll(claimCommandSuggestionProviders())
    }
    // Providers read Bukkit players, visibility, and membership caches on the server thread.
    return providers.mapValues { (key, provider) ->
        SuggestionProvider { context, builder ->
            fun onServerThread() = if (Bukkit.isPrimaryThread()) provider.getSuggestions(context, builder)
                else CompletableFuture.supplyAsync({ provider.getSuggestions(context, builder) }, serverThread)
                    .thenCompose { it }
            if (key != NexusGuildSuggestionKeys.PENDING_INVITES) onServerThread()
            else whileInviteScopeOpen(inviteLifetime, SuggestionsBuilder(builder.input, builder.start).build()) {
                onServerThread()
            }
        }
    }
}

/**
 * Paper can discard a queued main-thread snapshot on disable; a JDBC read already underway may
 * also ignore interruption. This child has no work of its own, so parent cancellation resolves
 * the outward suggestion future without waiting for either queue or a JDBC call to return.
 */
internal fun <T> whileInviteScopeOpen(
    owner: Job,
    empty: T,
    start: () -> CompletableFuture<T>,
): CompletableFuture<T> {
    val token = Job(owner)
    val result = CompletableFuture<T>()
    token.invokeOnCompletion { if (it != null) result.complete(empty) }
    result.whenComplete { _, _ -> token.complete() }
    if (token.isActive) {
        try {
            start().whenComplete { value, failure ->
                if (failure == null) result.complete(value) else result.completeExceptionally(failure)
            }
        } catch (failure: Exception) {
            result.completeExceptionally(failure)
        }
    }
    return result
}
