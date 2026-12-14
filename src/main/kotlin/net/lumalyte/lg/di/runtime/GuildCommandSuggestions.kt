package net.lumalyte.lg.di.runtime

import com.mojang.brigadier.suggestion.SuggestionProvider
import com.mojang.brigadier.suggestion.SuggestionsBuilder
import io.papermc.paper.command.brigadier.CommandSourceStack
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.job
import net.lumalyte.lg.interaction.commands.GuildCommandCompletions
import net.lumalyte.lg.interaction.commands.PartyChatHandler
import net.lumalyte.lg.interaction.commands.nexus.NexusPartyChatSuggestions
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
    scope: CoroutineScope,
    ioDispatcher: CoroutineDispatcher,
): Map<String, SuggestionProvider<CommandSourceStack>> {
    val owner = scope.coroutineContext.job
    val providers = buildMap {
        putAll(nexusGuildSuggestionProviders(guild, serverThread, scope, ioDispatcher))
        put(NexusPartyChatSuggestions.KEY, NexusPartyChatSuggestions.provider { party })
        if (claimsEnabled) putAll(claimCommandSuggestionProviders())
    }
    // Providers read Bukkit players, visibility, and membership caches on the server thread.
    return providers.mapValues { (_, provider) ->
        SuggestionProvider { context, builder ->
            // Any provider can be queued behind disable, even one backed by a synchronous cache.
            val empty = SuggestionsBuilder(builder.input, builder.start).build()
            whileSuggestionScopeOpen(owner, empty) {
                if (Bukkit.isPrimaryThread()) provider.getSuggestions(context, builder)
                else CompletableFuture.supplyAsync({
                    if (owner.isActive) provider.getSuggestions(context, builder)
                    else CompletableFuture.completedFuture(empty)
                }, serverThread).thenCompose { it }
            }
        }
    }
}

/**
 * Paper can discard a queued main-thread snapshot on disable; a JDBC read already underway may
 * also ignore interruption. This child has no work of its own, so parent cancellation resolves
 * the outward suggestion future without waiting for either queue or a JDBC call to return.
 */
internal fun <T> whileSuggestionScopeOpen(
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
