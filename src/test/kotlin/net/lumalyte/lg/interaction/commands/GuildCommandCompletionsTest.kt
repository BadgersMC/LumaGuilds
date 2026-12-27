package net.lumalyte.lg.interaction.commands

import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import net.lumalyte.lg.application.services.GuildBanService
import net.lumalyte.lg.application.services.GuildService
import net.lumalyte.lg.application.services.MemberService
import net.lumalyte.lg.application.services.RelationService
import net.lumalyte.lg.domain.entities.Guild
import net.lumalyte.lg.domain.entities.GuildBan
import net.lumalyte.lg.domain.entities.RankPermission
import net.lumalyte.lg.domain.entities.Relation
import net.lumalyte.lg.domain.entities.RelationType
import org.bukkit.entity.Player
import org.junit.jupiter.api.Test
import java.time.Instant
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertNull

class GuildCommandCompletionsTest {
    private val guilds = mockk<GuildService>()
    private val relations = mockk<RelationService>()
    private val members = mockk<MemberService>()
    private val bans = mockk<GuildBanService>()
    private val target = UUID.randomUUID()
    private val completions = GuildCommandCompletions(
        lazyOf(guilds), lazyOf(members), lazyOf(relations), lazy { mockk() }, lazyOf(bans),
    ) { if (it == target) "Alex" else null }
    private val actor = UUID.randomUUID()
    private val player = mockk<Player> { every { uniqueId } returns actor }
    private val ownId = UUID.randomUUID()
    private val allyId = UUID.randomUUID()
    private val own = mockk<Guild> { every { id } returns ownId; every { name } returns "Own" }
    private val ally = mockk<Guild> { every { id } returns allyId; every { name } returns "Ally" }

    init {
        val relation = mockk<Relation> { every { getOtherGuild(ownId) } returns allyId }
        every { guilds.getPlayerGuilds(actor) } returns setOf(own)
        every { relations.getGuildRelationsByType(ownId, RelationType.ALLY) } returns setOf(relation)
        every { guilds.getGuild(allyId) } returns ally
    }

    @Test
    fun `own and allied homes in only slot two follow the same access rules as teleport`() {
        every { own.allyHome } returns null
        every { ally.allyHome } returns null
        every { guilds.canUseOwnAllyHome(actor, ownId, 2) } returns true andThen false
        every { guilds.canUseAllyHome(actor, ownId, allyId, 2) } returns true andThen false

        assertEquals(listOf("Ally", "Own"), completions.allyGuilds(player))
        assertEquals(emptyList(), completions.allyGuilds(player))
    }

    @Test
    fun `accessible first slots need no second check or duplicate entry`() {
        every { own.allyHome } returns mockk()
        every { ally.allyHome } returns mockk()
        every { guilds.canUseOwnAllyHome(actor, ownId, 1) } returns true
        every { guilds.canUseAllyHome(actor, ownId, allyId, 1) } returns true

        assertEquals(listOf("Ally", "Own"), completions.allyGuilds(player))
        verify(exactly = 0) { guilds.canUseOwnAllyHome(actor, ownId, 2) }
        verify(exactly = 0) { guilds.canUseAllyHome(actor, ownId, allyId, 2) }
    }

    @Test
    fun banSuggestionsRequireBothRouteAndGuildPermissions() {
        every { player.isOnline } returns true
        every { player.hasPermission("lumaguilds.guild.ban") } returns false andThen true
        every { members.hasPermission(actor, ownId, RankPermission.MANAGE_MEMBERS) } returns false
        assertNull(completions.snapshotBans(player))
        assertNull(completions.snapshotBans(player))
        verify(exactly = 0) { bans.bans(any()) }
    }

    @Test
    fun banSuggestionsDropResultsAfterGuildChangeOrRankRevocation() {
        every { player.isOnline } returns true
        every { player.hasPermission("lumaguilds.guild.ban") } returns true
        every { members.hasPermission(actor, ownId, RankPermission.MANAGE_MEMBERS) } returns true
        every { bans.bans(ownId) } returns listOf(GuildBan(ownId, target, actor, Instant.EPOCH))

        val lookup = requireNotNull(completions.snapshotBans(player))
        verify(exactly = 0) { bans.bans(any()) }
        val ids = lookup.read()
        assertEquals(listOf(target), ids)
        assertEquals(listOf("Alex"), lookup.resolve(ids))
        assertEquals(listOf("<player>"), lookup.resolve(emptyList()))

        every { members.hasPermission(actor, ownId, RankPermission.MANAGE_MEMBERS) } returns false
        assertEquals(emptyList(), lookup.resolve(ids))
        every { guilds.getPlayerGuilds(actor) } returns setOf(ally)
        every { members.hasPermission(actor, allyId, RankPermission.MANAGE_MEMBERS) } returns true
        assertEquals(emptyList(), lookup.resolve(ids))
        every { player.isOnline } returns false
        assertEquals(emptyList(), lookup.resolve(ids))
    }
}
