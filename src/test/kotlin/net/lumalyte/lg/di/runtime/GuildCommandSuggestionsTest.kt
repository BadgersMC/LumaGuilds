package net.lumalyte.lg.di.runtime

import io.mockk.mockk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import net.lumalyte.lg.interaction.commands.nexus.scanGuildCommandDefinitions
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import java.util.concurrent.CompletableFuture
import kotlin.test.assertEquals

class GuildCommandSuggestionsTest {
    @Test
    fun productionScannerDiscoversEveryCatalogCommandIncludingParty() {
        val discovered = scanGuildCommandDefinitions().map { it.commandClass }.toSet()
        val expected = NexusCommandCatalog.classes(claimsEnabled = true).toSet()
        assertEquals(expected, discovered)
    }

    @Test
    fun stoppingRuntimeResolvesAnAlreadySubmittedButUnfinishedSuggestion() {
        val owner = Job()
        val unfinished = CompletableFuture<String>()
        val pending = whileSuggestionScopeOpen(owner, "empty") { unfinished }
        assertEquals(false, pending.isDone)
        owner.cancel()
        assertEquals("empty", pending.getNow("still pending"))
        unfinished.complete("late result")
        assertEquals("empty", pending.join())
        val closed = whileSuggestionScopeOpen(owner, "empty") { error("closed runtime submitted a lookup") }
        assertEquals("empty", closed.getNow("still pending"))
    }

    @ParameterizedTest
    @ValueSource(booleans = [true, false])
    fun `runtime publishes exactly the active command suggestion keys`(claimsEnabled: Boolean) {
        val catalog = NexusCommandCatalog.classes(claimsEnabled)
        val required = scanGuildCommandDefinitions().filter { it.commandClass in catalog }
            .flatMap { definition -> definition.subcommands.flatMap { it.suggestions.values } }.toSet()
        val providers = runtimeCommandSuggestions(
            mockk(), mockk(), claimsEnabled, Runnable::run, CoroutineScope(Job()), Dispatchers.Unconfined,
        )
        assertEquals(required, providers.keys)
    }
}
