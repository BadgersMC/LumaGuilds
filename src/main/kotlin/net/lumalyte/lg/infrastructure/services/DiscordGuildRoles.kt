package net.lumalyte.lg.infrastructure.services

import github.scarsz.discordsrv.DiscordSRV
import github.scarsz.discordsrv.dependencies.jda.api.JDA
import github.scarsz.discordsrv.dependencies.jda.api.Permission
import github.scarsz.discordsrv.dependencies.jda.api.entities.Guild
import github.scarsz.discordsrv.dependencies.jda.api.entities.Role
import github.scarsz.discordsrv.dependencies.jda.api.exceptions.ErrorResponseException
import github.scarsz.discordsrv.dependencies.jda.api.requests.ErrorResponse
import net.lumalyte.lg.infrastructure.persistence.guilds.GuildCompanionSQL
import net.lumalyte.lg.infrastructure.persistence.guilds.GuildCompanionSQL.Binding
import net.lumalyte.lg.infrastructure.persistence.guilds.GuildCompanionSQL.Rank
import net.lumalyte.lg.utils.RankNameContent
import java.sql.Connection
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/** Single writer. Never copy Discord privileges into Minecraft or adopt a role by name. */
internal class DiscordGuildRoles(
    private val session: JDA,
    private val db: GuildCompanionSQL,
    private val connect: () -> Connection,
    private val gateway: GuildInboxConnection,
    private val ready: () -> Boolean,
) : AutoCloseable {
    private val worker = Executors.newSingleThreadScheduledExecutor { task ->
        Thread(task, "Guild companion rank sync").apply { isDaemon = true }
    }
    private val pending = AtomicBoolean()
    private val reports = ConcurrentHashMap<String, String>()
    private val offsets = mutableMapOf<String, Int>()

    fun status(server: String) = reports[server] ?: "No sync results yet."

    fun start() {
        worker.scheduleWithFixedDelay(::cycle, 5, 60, TimeUnit.SECONDS)
    }

    fun request() {
        if (!worker.isShutdown && pending.compareAndSet(false, true)) worker.execute {
            pending.set(false)
            cycle()
        }
    }

    private fun cycle() {
        try {
            if (!ready()) return
            for (id in connect().use(db::servers)) {
                if (!ready()) return
                val server = session.getGuildById(id) ?: continue
                reports[id] = try {
                    reconcile(server)
                } catch (_: Exception) {
                    "Sync incomplete. Check role permissions and hierarchy. Retrying automatically."
                }
            }
        } catch (_: Exception) {
            // Retry after transient database or provider outages without logging private identities.
            reports.replaceAll { _, _ -> "Sync unavailable. Retrying automatically." }
        }
    }

    private fun safe(server: Guild, role: Role) = CompanionPolicy.cosmetic(
        role.permissionsRaw, server.getChannels(true).any { it.getPermissionOverride(role) != null },
        !role.isManaged && !role.isPublicRole && server.selfMember.canInteract(role),
    )

    private fun reconcile(server: Guild): String {
        val id = server.id
        val sameSession = gateway.capture()
        fun available() = sameSession() && ready() && !worker.isShutdown && !session.isUnavailable(server.idLong) &&
            session.getGuildById(id) === server && !server.selfMember.hasPermission(Permission.ADMINISTRATOR) &&
            server.selfMember.hasPermission(Permission.MANAGE_ROLES)
        if (!available()) return "Paused. Grant Manage Roles without Administrator."
        val binding = connect().use { db.installed(it, id) }?.takeIf { it.sync }
        val ranks = if (binding == null) emptyMap() else connect().use { db.members(it, binding.guild) }
        val links = DiscordSRV.getPlugin().accountLinkManager
        val accounts = buildMap<String, Pair<UUID, Rank>> {
            for ((player, rank) in ranks) {
                val account = links.getDiscordId(player) ?: continue
                if (links.getUuid(account) == player) put(account, player to rank)
            }
        }
        val roles = connect().use { db.roles(it, id) }.toMutableMap()
        val grants = connect().use { db.grants(it, id) }.toMutableSet()
        val wanted = accounts.mapNotNull { (account, pair) ->
            val role = roles[pair.second.id]?.let(server::getRoleById) ?: return@mapNotNull null
            if (safe(server, role)) account to role.id else null
        }.toMap()
        val ledger = CompanionRoleGrants(grants,
            track = { account, role -> connect().use { db.track(it, id, account, role) } },
            forget = { account, role -> connect().use { db.forget(it, id, account, role) } },
        )
        var failures = 0
        for ((account, roleId) in CompanionPolicy.stale(grants, wanted)) {
            if (!available()) return "Paused."
            val removed = ledger.revoke(account, roleId) {
                val role = server.getRoleById(roleId)
                if (!available()) return@revoke false
                try {
                    if (role != null) server.removeRoleFromMember(account, role).complete()
                    true
                } catch (error: ErrorResponseException) {
                    error.errorResponse == ErrorResponse.UNKNOWN_MEMBER || error.errorResponse == ErrorResponse.UNKNOWN_ROLE
                }
            }
            if (!removed) failures++
        }
        if (binding == null || accounts.isEmpty()) return "Tracked assignments • " + grants.size + ", $failures errors"
        // Rotate larger rosters. All stale grants above take priority over new assignments.
        val entries = accounts.entries.toList()
        val start = (offsets[id] ?: 0) % entries.size
        val size = minOf(25, entries.size)
        offsets[id] = (start + size) % entries.size
        for (index in 0 until size) {
            if (!available()) return "Paused."
            val (account, pair) = entries[(start + index) % entries.size]
            val (player, rank) = pair
            try {
                val member = server.retrieveMemberById(account, true).complete()
                if (member.user.isBot || member.user.isSystem) continue
                if (!available()) return "Paused."
                val name = "Enthusia • " + CompanionPolicy.label(RankNameContent.plain(rank.name))
                val role = roles[rank.id]?.let(server::getRoleById) ?: run {
                    roles[rank.id]?.let { old -> check(connect().use { db.dropRole(it, id, old) }) }
                    if (!current(binding, player, account, rank) || !available()) return "Membership changed. Retrying."
                    val created = server.createRole().setName(name).setPermissions(0L).complete()
                    check(connect().use { db.remember(it, id, rank.id, created.id) })
                    roles[rank.id] = created.id
                    created
                }
                if (!safe(server, role)) {
                    failures++
                    continue
                }
                if (role.name != name && current(binding, player, account, rank) && available() && safe(server, role)) {
                    role.manager.setName(name).complete()
                }
                if (role in member.roles) continue
                val assigned = ledger.grant(account, role.id, valid = {
                    current(binding, player, account, rank) && available() &&
                        server.getRoleById(role.id) === role && safe(server, role)
                }) { server.addRoleToMember(account, role).complete() }
                if (!assigned) failures++
            } catch (error: ErrorResponseException) {
                if (error.errorResponse != ErrorResponse.UNKNOWN_MEMBER) failures++
            } catch (_: Exception) {
                failures++
            }
        }
        return "Last pass • $size checked, $failures errors. Tracked assignments • " + grants.size
    }

    private fun current(b: Binding, player: UUID, account: String, rank: Rank): Boolean {
        if (!ready()) return false
        val links = DiscordSRV.getPlugin().accountLinkManager
        return connect().use { db.installed(it, b.server) == b && db.currentRank(it, b.guild, player) == rank } &&
            links.getDiscordIdBypassCache(player) == account && links.getUuidBypassCache(account) == player &&
            ready() && DiscordSRV.getPlugin().accountLinkManager === links
    }

    override fun close() {
        worker.shutdownNow()
    }
}
