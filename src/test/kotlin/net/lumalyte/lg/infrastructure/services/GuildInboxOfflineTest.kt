package net.lumalyte.lg.infrastructure.services

import io.mockk.*
import net.luckperms.api.LuckPerms
import net.luckperms.api.model.user.User
import net.luckperms.api.query.QueryOptions
import net.luckperms.api.util.Tristate
import java.util.UUID
import java.util.concurrent.CompletableFuture
import kotlin.test.*

class GuildInboxOfflineTest {
    private val id = UUID.randomUUID()
    private val lp = mockk<LuckPerms>(relaxed = true)
    private val user = mockk<User>(relaxed = true)
    private val query = mockk<QueryOptions>()

    @Test fun noProviderDenies() {
        assertFalse(GuildOfflinePermission.prepare(id) { null }())
    }

    @Test fun workerLoadsOnceAndRechecksStaticPermissionOnDelivery() {
        var active: LuckPerms? = lp
        var loaded: User? = null
        var result = Tristate.TRUE
        every { lp.userManager.getUser(id) } answers { loaded }
        every { lp.userManager.loadUser(id) } answers {
            loaded = user
            CompletableFuture.completedFuture(user)
        }
        every { user.uniqueId } returns id
        every { lp.contextManager.staticQueryOptions } returns query
        every { user.cachedData.getPermissionData(query).checkPermission("lumaguilds.guild.chat") } answers { result }
        val permitted = GuildOfflinePermission.prepare(id) { active }
        assertTrue(permitted())
        result = Tristate.FALSE
        assertFalse(permitted())
        result = Tristate.UNDEFINED
        assertFalse(permitted())
        result = Tristate.TRUE
        loaded = null
        assertFalse(permitted())
        loaded = user
        active = null
        assertFalse(permitted())
        val manager = lp.userManager
        verify(exactly = 1) { manager.loadUser(id) }
    }

    @Test fun wrongUuidDenies() {
        every { lp.userManager.getUser(id) } returns user
        every { user.uniqueId } returns UUID.randomUUID()
        assertFalse(GuildOfflinePermission.prepare(id) { lp }())
    }
}
