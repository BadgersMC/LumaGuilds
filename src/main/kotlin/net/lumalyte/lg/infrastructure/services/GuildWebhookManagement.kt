package net.lumalyte.lg.infrastructure.services

import co.aikar.idb.Database
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.event.ClickEvent
import net.kyori.adventure.text.format.TextColor
import net.lumalyte.lg.api.events.GuildDisbandedEvent
import net.lumalyte.lg.api.events.GuildOwnershipTransferEvent
import net.lumalyte.lg.infrastructure.persistence.guilds.GuildWebhookRouteRepositorySQL
import net.lumalyte.lg.infrastructure.persistence.storage.Storage
import org.bukkit.Bukkit
import org.bukkit.entity.Player
import org.bukkit.event.EventHandler
import org.bukkit.event.EventPriority
import org.bukkit.event.Listener
import org.bukkit.plugin.Plugin
import java.sql.Connection
import java.sql.SQLException
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/** Owner-only setup in the isolated build. This management surface never sends to Discord. */
internal class GuildWebhookManagement(
    private val plugin: Plugin,
    private val storage: Storage<Database>,
    cipher: GuildWebhookCredentialCipher,
    private val isBedrock: (Player) -> Boolean,
    private val deliveryActive: () -> Boolean = { false },
    private val activityRouteChanged: (UUID) -> Unit = {},
) : Listener, AutoCloseable {
    private val closed = AtomicBoolean(false)
    private val repository = GuildWebhookRouteRepositorySQL(cipher)
    private val enrollment = GuildWebhookEnrollmentGate(ownerAllowed = { !closed.get() })
    private val prompt = GuildWebhookSetupPrompt(plugin, isBedrock, enrollment)
    private val worker = ThreadPoolExecutor(1, 1, 0, TimeUnit.MILLISECONDS, ArrayBlockingQueue(32),
        { task -> Thread(task, "LumaGuilds webhook settings").apply { isDaemon = true } })

    private data class Settings(
        val guild: UUID,
        val enabled: Set<GuildWebhookStream>,
        val ticket: GuildWebhookEnrollmentGate.Ticket? = null,
    )

    fun open(player: Player, guildCandidates: List<UUID>, streamArgument: String?, action: String?) {
        if (closed.get()) return
        val stream = streamArgument?.let { requested -> GuildWebhookStream.entries.find { alias(it) == requested.lowercase(Locale.ROOT) } }
        if ((streamArgument != null && stream == null) || (action != null && action !in setOf("connect", "disconnect"))) {
            tell(player, "Use /guild webhook to choose a stream. Enter a webhook URL only in the private form.")
            return
        }
        val owner = player.uniqueId
        val candidates = guildCandidates.distinct()
        query(player, { connection ->
            val guild = candidates.filter { repository.isOwner(connection, it, owner) }.singleOrNull()
                ?: return@query null
            if (stream != null) {
                val scope = GuildWebhookCredentialCipher.Scope(guild, owner, stream)
                if (action == "connect") {
                    // Issue the ticket on this same worker, before handing it to the client thread.
                    // A later disconnect must also revoke a form that is still waiting to render.
                    return@query Settings(guild, emptySet(), enrollment.begin(scope))
                }
                if (action == "disconnect") {
                    enrollment.invalidateScope(scope)
                    repository.remove(connection, scope)
                    if (stream == GuildWebhookStream.ACTIVITY) activityRouteChanged(guild)
                }
            }
            val enabled = GuildWebhookStream.entries.filter { candidate ->
                repository.find(connection, GuildWebhookCredentialCipher.Scope(guild, owner, candidate)) != null
            }.toSet()
            Settings(guild, enabled)
        }) { result ->
            if (result == null) {
                tell(player, "Webhook settings require one guild that you currently own.")
            } else if (stream != null && action == "connect") {
                val currentTicket = result.ticket
                if (currentTicket == null || !prompt.open(player, currentTicket) { ticket, raw ->
                    query(player, { connection ->
                        enrollment.submit(ticket, owner, raw) { requested, destination ->
                            repository.save(connection, storage.dialect, requested, destination).also { saved ->
                                if (saved && requested.stream == GuildWebhookStream.ACTIVITY) activityRouteChanged(requested.guild)
                            }
                        }
                    }) { status ->
                        when (status) {
                            GuildWebhookEnrollmentGate.Status.SAVED ->
                                tell(player, if (deliveryActive()) "Webhook saved for this stream."
                                    else "Webhook saved. Delivery is off in this setup preview.")
                            GuildWebhookEnrollmentGate.Status.INVALID_DESTINATION ->
                                tell(player, "That is not a supported Discord webhook URL. Nothing was saved.")
                            else -> tell(player, "Webhook not saved. Reopen settings and try again.")
                        }
                    }
                }) tell(player, "This client cannot open the private webhook form. No chat fallback is available.")
            } else {
                showSettings(player, result.enabled)
            }
        }
    }

    /** Quick admin chat uses native text entry so the body is not recorded as a slash command. */
    fun openAdminQuick(player: Player, canSend: () -> Boolean, send: (String) -> Unit): Boolean {
        if (closed.get() || !player.isOnline || !canSend()) return false
        fun submit(input: String) {
            if (!closed.get() && player.isOnline && input.isNotBlank() && input.length <= 256 && canSend()) send(input)
        }
        if (isBedrock(player)) {
            val form = org.geysermc.cumulus.form.CustomForm.builder()
                .title("Guild Admin Chat")
                .input("Message", "Send one private message")
                .validResultHandler { response ->
                    val input = response.asInput(0).orEmpty()
                    Bukkit.getScheduler().runTask(plugin, Runnable { submit(input) })
                }.build()
            return org.geysermc.floodgate.api.FloodgateApi.getInstance().sendForm(player.uniqueId, form)
        }
        if (!RecruitmentPresentation.supportsDialog(player)) return false
        RecruitmentPresentation.input(
            player,
            RecruitmentTextInput("Guild Admin Chat", "", "Send privately", "Cancel"),
            RecruitmentInputActions(canSend, ::submit, {}),
        )
        return true
    }

    private fun showSettings(player: Player, enabled: Set<GuildWebhookStream>) {
        tell(player, if (deliveryActive()) "Guild Discord webhooks" else "Guild Discord webhooks  |  Setup preview")
        for ((stream, label) in LABELS) {
            val connected = stream in enabled
            val command = "/guild webhook " + alias(stream)
            val mainAction = if (connected) "Replace" else "Connect"
            val line = Component.text(label + "  |  " + if (connected) "Saved" else "Not set", cream)
                .append(Component.text("  [" + mainAction + "]", gold).clickEvent(ClickEvent.runCommand(command + " connect")))
            val actions = if (connected) line.append(
                Component.text("  [Disconnect]", cream).clickEvent(ClickEvent.runCommand(command + " disconnect")),
            ) else line
            player.sendMessage(actions)
        }
        tell(player, "Bedrock: type /guild webhook <activity|guild|mod|admin|ally> <connect|disconnect>.")
    }

    private fun alias(stream: GuildWebhookStream): String = when (stream) {
        GuildWebhookStream.ACTIVITY -> "activity"
        GuildWebhookStream.GUILD_CHAT -> "guild"
        GuildWebhookStream.MODERATOR_CHAT -> "mod"
        GuildWebhookStream.ADMIN_CHAT -> "admin"
        GuildWebhookStream.ALLY_CHAT -> "ally"
    }

    private fun tell(player: Player, text: String) = player.sendMessage(Component.text(text, cream))

    private fun <T> query(player: Player, query: (Connection) -> T, reply: (T) -> Unit) {
        val id = player.uniqueId
        if (closed.get()) return
        fun finish(action: () -> Unit) {
            if (!closed.get()) try {
                Bukkit.getScheduler().runTask(plugin, Runnable {
                    if (!closed.get() && Bukkit.getPlayer(id) === player) action()
                })
            } catch (_: IllegalStateException) {
                // Plugin stopped before completion.
            } catch (_: org.bukkit.plugin.IllegalPluginAccessException) {
                // Plugin stopped before completion.
            }
        }
        try {
            worker.execute {
                if (closed.get()) return@execute
                try {
                    val result = storage.connection.connection.use(query)
                    finish { reply(result) }
                } catch (_: SQLException) {
                    finish { tell(player, "Webhook settings are unavailable. No changes were confirmed.") }
                }
            }
        } catch (_: RejectedExecutionException) {
            tell(player, "Webhook settings are busy. Try again shortly.")
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    fun transfer(event: GuildOwnershipTransferEvent) = enrollment.invalidateGuild(event.guildId)

    @EventHandler(priority = EventPriority.MONITOR)
    fun disband(event: GuildDisbandedEvent) = enrollment.invalidateGuild(event.guild.id)

    override fun close() {
        if (closed.compareAndSet(false, true)) worker.shutdownNow()
    }

    private companion object {
        val gold = TextColor.color(0xFFCF1F)
        val cream = TextColor.color(0xFFF6E0)
        val LABELS = mapOf(
            GuildWebhookStream.ACTIVITY to "Guild activity",
            GuildWebhookStream.GUILD_CHAT to "Guild chat",
            GuildWebhookStream.MODERATOR_CHAT to "Guild moderator chat",
            GuildWebhookStream.ADMIN_CHAT to "Guild admin chat",
            GuildWebhookStream.ALLY_CHAT to "Ally chat",
        )
    }
}
