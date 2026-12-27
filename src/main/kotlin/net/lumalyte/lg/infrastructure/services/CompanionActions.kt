package net.lumalyte.lg.infrastructure.services

import github.scarsz.discordsrv.dependencies.jda.api.events.interaction.SlashCommandEvent
import github.scarsz.discordsrv.dependencies.jda.api.interactions.Interaction
import github.scarsz.discordsrv.dependencies.jda.api.interactions.components.Button
import net.lumalyte.lg.domain.entities.RankPermission
import net.lumalyte.lg.infrastructure.persistence.guilds.GuildCompanionSQL
import net.lumalyte.lg.infrastructure.persistence.guilds.GuildCompanionSQL.Binding
import net.lumalyte.lg.infrastructure.services.CompanionPolicy.label
import net.lumalyte.lg.infrastructure.services.DiscordGuildCompanion.Panel
import org.bukkit.Bukkit
import org.bukkit.plugin.Plugin
import java.sql.Connection
import java.time.Instant
import java.util.UUID
import java.util.concurrent.Callable

/** Serialized by the companion queue. Only guild service calls and name lookups run on Bukkit. */
internal class CompanionActions(
    private val plugin: Plugin,
    private val db: GuildCompanionSQL,
    private val connect: () -> Connection,
    private val services: () -> CompanionServices,
    private val linked: (String) -> UUID?,
    private val ready: () -> Boolean,
    private val channels: CompanionChannels,
) {
    private data class Pending(val binding: Binding, val account: String, val actor: UUID,
        val targetAccount: String, val change: CompanionServices.Change, val expires: Long)

    private val pending = mutableMapOf<String, Pending>()
    private val denied = Panel("Your current guild rank cannot perform this action.")
    private val stale = Panel("This action expired or guild access changed. Run the command again.")
    private fun now() = Instant.now().epochSecond
    private fun name(id: UUID) = Bukkit.getOfflinePlayer(id).name?.let(::label) ?: id.toString().take(8)

    private fun <T> server(task: CompanionServices.() -> T): T {
        val until = now() + 5
        return Bukkit.getScheduler().callSyncMethod(plugin, Callable {
            check(ready() && now() <= until)
            services().task()
        }).get()
    }

    fun render(event: Interaction, b: Binding, actor: UUID, action: String, arg: String): Panel? {
        val page = arg.toIntOrNull()?.coerceIn(0, 10000) ?: 0
        val account = event.user.id
        return when (action) {
            "promote", "demote", "kick" -> {
                val user = (event as SlashCommandEvent).getOption("member")!!.asUser.id
                val target = linked(user) ?: return Panel("That member must link their Minecraft account first.")
                val (change, player) = runCatching { server { preview(b, actor, target, action) to name(target) } }
                    .getOrNull() ?: return Panel("Check your permissions, rank hierarchy and the member's current rank.")
                pending.entries.removeIf { it.value.expires <= now() || it.value.actor == actor }
                val key = UUID.randomUUID().toString()
                pending[key] = Pending(b, account, actor, user, change, now() + 60)
                val detail = change.next?.let { " to " + label(it.name) } ?: " from the Minecraft guild"
                Panel("Confirm $action of `$player`$detail? Expires in one minute.",
                    listOf(Button.danger("lgc:apply:$key", "Confirm"), Button.secondary("lgc:cancel:$key", "Cancel")))
            }
            "apply", "cancel" -> {
                val request = pending[arg] ?: return stale
                if (request.binding != b || request.account != account || request.actor != actor) return stale
                pending.remove(arg)
                if (action == "cancel") return Panel("Cancelled.")
                val target = request.change.target.playerId
                if (linked(request.targetAccount) != target || now() >= request.expires) return stale
                perform(b, account, actor, request.change.action, target, "Guild membership updated.") {
                    now() < request.expires && apply(b, actor, request.change)
                }
            }
            "applications" -> applications(b, actor, page)
            "accept", "deny" -> {
                if (arg.substringBefore(':') != b.revision) return stale
                val id = UUID.fromString(arg.substringAfter(':'))
                val target = server {
                    if (!allowed(b, actor, RankPermission.MANAGE_RECRUITMENT)) null
                    else applications(b, actor).singleOrNull { it.id == id }?.applicantId
                } ?: return stale
                val text = if (action == "accept") "Offer sent. The applicant confirms in game." else "Application declined."
                perform(b, account, actor, action, target, text) { decide(b, actor, id, action == "accept") }
            }
            "audit" -> {
                if (!server { allowed(b, actor, RankPermission.VIEW_AUDIT_LOGS) }) return denied
                val rows = connect().use { db.audit(it, b, page) }
                val text = server {
                    if (!allowed(b, actor, RankPermission.VIEW_AUDIT_LOGS)) return@server null
                    rows.take(8).joinToString("\n") {
                        val target = if (it.action in setOf("poll", "event")) it.target.toString().take(8) else name(it.target)
                        "<t:${it.time / 1000}:f> `${name(it.actor)}` ${it.action} `$target` • ${it.result}"
                    }
                } ?: return denied
                Panel(text.ifBlank { "No guild bot actions." }, navigation(action, page, rows.size > 8))
            }
            "poll", "event" -> create(event as SlashCommandEvent, b, actor, action)
            "polls", "events" -> browse(b, action.dropLast(1), page)
            "yes", "no" -> {
                val id = UUID.fromString(arg)
                if (connect().use { db.respond(it, b, actor, id, action == "yes", now()) })
                    Panel("Response recorded • $action. You can change it until closing.")
                else stale
            }
            else -> null
        }
    }

    private fun perform(b: Binding, account: String, actor: UUID, action: String, target: UUID,
        success: String, task: CompanionServices.() -> Boolean): Panel {
        if (!ready() || linked(account) != actor) return stale
        val ticket = connect().use { db.beginAudit(it, b, actor, action, target) }
        val outcome = runCatching { server(task) }
        val result = when (outcome.getOrNull()) {
            true -> "done"
            false -> "blocked"
            null -> "unconfirmed"
        }
        runCatching { connect().use { check(db.finishAudit(it, ticket, result)) } }
            .onFailure { plugin.logger.warning("Guild bot audit $ticket remains pending.") }
        return if (result == "done") Panel(success) else Panel("Action $result. Check the current guild state before retrying.")
    }

    private fun navigation(action: String, page: Int, more: Boolean) = buildList {
        if (page > 0) add(Button.secondary("lgc:$action:${page - 1}", "Previous"))
        if (more) add(Button.secondary("lgc:$action:${page + 1}", "Next"))
    }

    private fun applications(b: Binding, actor: UUID, page: Int) = server {
        if (!allowed(b, actor, RankPermission.MANAGE_RECRUITMENT)) return@server denied
        val pages = applications(b, actor).flatMap { app ->
            app.answers.replace('`', '\'').replace('@', ' ').chunked(1500).ifEmpty { listOf("No answers") }
                .map { app to it }
        }
        val (app, answers) = pages.getOrNull(page) ?: return@server Panel("No pending application on this page.",
            navigation("applications", page, false))
        Panel("Applicant `${name(app.applicantId)}` • page ${page + 1}/${pages.size}\n```\n$answers\n```",
            navigation("applications", page, page < pages.lastIndex) +
                listOf(Button.primary("lgc:accept:${b.revision}:${app.id}", "Offer membership"), Button.danger("lgc:deny:${b.revision}:${app.id}", "Deny")))
    }

    private fun create(event: SlashCommandEvent, b: Binding, actor: UUID, kind: String): Panel {
        if (!server { allowed(b, actor, RankPermission.SEND_ANNOUNCEMENTS) }) return denied
        val poll = kind == "poll"
        val title = event.getOption(if (poll) "question" else "title")!!.asString.trim()
        if (title.length !in 1..120 || title.any { it.isISOControl() || it in "@<>`*_~|[]\\" })
            return Panel("Use 1–120 plain characters without mentions or formatting.")
        val time = now()
        val due = if (poll) {
            val minutes = event.getOption("minutes")!!.asLong
            if (minutes !in 1L..10080L) return Panel("Choose 1 to 10080 minutes.")
            time + minutes * 60
        } else runCatching { CompanionManagement.eventTime(event.getOption("utc")!!.asString, time) }
            .getOrNull() ?: return Panel("Use YYYY-MM-DD HH:mm in UTC within the next year.")
        if (linked(event.user.id) != actor) return stale
        connect().use { c ->
            check(c.autoCommit)
            c.autoCommit = false
            try {
                val post = db.createPost(c, b, actor, kind, title, time, due)
                val ticket = db.beginAudit(c, b, actor, kind, post)
                check(db.finishAudit(c, ticket, "done"))
                c.commit()
            } catch (e: Exception) {
                c.rollback()
                throw e
            } finally {
                c.autoCommit = true
            }
        }
        val text = "New $kind • $title • <t:$due:F> • /guild ${kind}s"
        runCatching { channels.send(b.guild, "community", text) }
        return Panel(text)
    }

    private fun browse(b: Binding, kind: String, page: Int): Panel {
        val posts = connect().use { db.posts(it, b, kind, page) }
        val buttons = navigation(kind + "s", page, posts.size > 1).toMutableList()
        val post = posts.firstOrNull() ?: return Panel("No ${kind}s here.", buttons)
        val open = post.due > now()
        val poll = kind == "poll"
        val yes = if (poll) "Yes" else "Going"
        val no = if (poll) "No" else "Cannot attend"
        if (open) {
            buttons.add(Button.primary("lgc:yes:${post.id}", yes))
            buttons.add(Button.secondary("lgc:no:${post.id}", no))
        }
        val status = if (!open) "Closed" else if (poll) "Closes" else "Starts"
        return Panel("**${post.title}**\n$status <t:${post.due}:F> • $yes ${post.yes} • $no ${post.no}", buttons)
    }

    fun notifyDue() {
        if (!ready()) return
        for (b in connect().use { db.subscribed(it, "community") }) {
            val time = now()
            for (post in connect().use { db.due(it, b, time) }) {
                if (!connect().use { db.claimPost(it, b, post.id, time) }) continue
                val detail = if (post.kind == "poll") "Poll closed • Yes ${post.yes} • No ${post.no}"
                    else "Starting now • ${post.yes} attending"
                channels.send(b.guild, "community", "${post.title} • $detail")
            }
        }
    }
}
