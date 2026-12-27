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
        if (session.isUnavailable(server.idLong) || server.selfMember.hasPermission(Permission.ADMINISTRATOR) ||
            !server.selfMember.hasPermission(Permission.MANAGE_ROLES)) return "Paused. Grant Manage Roles without Administrator."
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
        var failures = 0
        for ((account, roleId) in CompanionPolicy.stale(grants, wanted)) {
            if (!ready()) return "Paused."
            val role = server.getRoleById(roleId)
            try {
                if (role != null) server.removeRoleFromMember(account, role).complete()
            } catch (error: ErrorResponseException) {
                if (error.errorResponse != ErrorResponse.UNKNOWN_MEMBER) {
                    failures++
                    continue
                }
            }
            connect().use { db.forget(it, id, account, roleId) }
            grants.remove(account to roleId)
        }
        if (binding == null || accounts.isEmpty()) return "Tracked assignments • " + grants.size
        // Rotate larger rosters. All stale grants above take priority over new assignments.
        val entries = accounts.entries.toList()
        val start = (offsets[id] ?: 0) % entries.size
        val size = minOf(25, entries.size)
        offsets[id] = (start + size) % entries.size
        for (index in 0 until size) {
            if (!ready()) return "Paused."
            val (account, pair) = entries[(start + index) % entries.size]
            val (player, rank) = pair
            try {
                val member = server.retrieveMemberById(account, true).complete()
                if (member.user.isBot || member.user.isSystem) continue
                val name = "Enthusia • " + CompanionPolicy.label(RankNameContent.plain(rank.name))
                val role = roles[rank.id]?.let(server::getRoleById) ?: run {
                    roles[rank.id]?.let { old -> connect().use { db.dropRole(it, id, old) } }
                    if (!current(binding, player, account, rank)) return "Membership changed. Retrying."
                    val created = server.createRole().setName(name).setPermissions(0L).complete()
                    connect().use { db.remember(it, id, rank.id, created.id) }
                    roles[rank.id] = created.id
                    created
                }
                if (!safe(server, role)) {
                    failures++
                    continue
                }
                if (role.name != name && current(binding, player, account, rank)) role.manager.setName(name).complete()
                if (role in member.roles) continue
                if (!current(binding, player, account, rank) || !safe(server, role)) continue
                // Write ahead so a crash during the Discord request never loses revocation information.
                if (grants.add(account to role.id)) connect().use { db.track(it, id, account, role.id) }
                server.addRoleToMember(account, role).complete()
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
        return links.getDiscordId(player) == account && links.getUuid(account) == player &&
            connect().use { db.installed(it, b.server) == b && db.currentRank(it, b.guild, player) == rank }
    }

    override fun close() {
        worker.shutdownNow()
    }
}
