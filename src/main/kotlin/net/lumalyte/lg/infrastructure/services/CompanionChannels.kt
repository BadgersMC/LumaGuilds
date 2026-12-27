package net.lumalyte.lg.infrastructure.services

import github.scarsz.discordsrv.DiscordSRV
import github.scarsz.discordsrv.dependencies.jda.api.EmbedBuilder
import github.scarsz.discordsrv.dependencies.jda.api.JDA
import github.scarsz.discordsrv.dependencies.jda.api.Permission
import github.scarsz.discordsrv.dependencies.jda.api.entities.Guild
import github.scarsz.discordsrv.dependencies.jda.api.entities.Member
import github.scarsz.discordsrv.dependencies.jda.api.entities.TextChannel
import github.scarsz.discordsrv.dependencies.jda.api.events.interaction.SlashCommandEvent
import net.lumalyte.lg.infrastructure.persistence.guilds.GuildCompanionSQL
import net.lumalyte.lg.infrastructure.persistence.guilds.GuildCompanionSQL.Binding
import net.lumalyte.lg.infrastructure.services.CompanionPolicy.label
import java.sql.Connection
import java.util.UUID

/** Serialized with setup changes on the companion worker. No open SQL handles during REST calls. */
internal class CompanionChannels(
    private val session: JDA,
    private val db: GuildCompanionSQL,
    private val connect: () -> Connection,
    private val ready: () -> Boolean,
    private val linked: (String) -> UUID?,
    private val summary: (Binding) -> String,
) {
    private fun settings(b: Binding) = connect().use { db.preferences(it, b) }
    private fun current(b: Binding) = ready() && connect().use { db.installed(it, b.server) == b }
    private fun save(b: Binding, key: String, value: String?) =
        check(connect().use { db.preference(it, b, key, value) })

    private fun safe(b: Binding, channel: TextChannel): Boolean {
        val server = channel.guild
        if (session.isUnavailable(server.idLong) || !ready()) return false
        val srv = DiscordSRV.getPlugin()
        return CompanionActivity.allowed(server.id == b.server,
            server.publicRole.hasPermission(channel, Permission.VIEW_CHANNEL),
            server.selfMember.hasPermission(channel, Permission.VIEW_CHANNEL, Permission.MESSAGE_WRITE,
                Permission.MESSAGE_EMBED_LINKS), server.selfMember.hasPermission(Permission.ADMINISTRATOR)) &&
            srv.consoleChannel?.id != channel.id && srv.getDestinationGameChannelNameForTextChannel(channel) == null
    }

    fun configure(b: Binding, event: SlashCommandEvent, manager: Member): String {
        if (!current(b) || linked(manager.id) != b.owner) return "Reopen /guild setup."
        if (event.subcommandName == "brand") {
            val images = listOf("logo", "banner").mapNotNull { key ->
                event.getOption(key)?.asString?.trim()?.let { key to it }
            }
            if (images.any { (_, url) -> url != "reset" && !CompanionActivity.image(url) })
                return "Use a direct HTTPS PNG, JPG, GIF or WebP link up to 120 characters without a query, or reset."
            val old = settings(b)["brand"].orEmpty()
            val color = event.getOption("color")?.let {
                CompanionActivity.color(it.asString) ?: return "Enter a six-digit hex color like #FFAA00."
            } ?: old.substringBefore(':').toIntOrNull() ?: 0xFF9900
            val title = event.getOption("name")?.asString?.let { if (it == "reset") "" else label(it) }
                ?: old.substringAfter(':', "")
            save(b, "brand", "$color:$title")
            for ((key, url) in images) save(b, key, url.takeUnless { it == "reset" })
            return "Brand saved. The dashboard refreshes within a minute."
        }
        val enable = event.getOption("enabled")!!.asBoolean
        if (event.subcommandName == "voice") return voiceSetup(b, manager, enable)
        val topic = event.getOption("topic")!!.asString
        require(topic in CompanionActivity.topics)
        if (!enable) {
            save(b, topic, null)
            return "Disabled $topic. Previously posted messages remain."
        }
        val channel = manager.guild.getTextChannelById(event.channel.id)
            ?: return "Run this in the destination text channel."
        if (!safe(b, channel) || !manager.hasPermission(channel, Permission.MANAGE_CHANNEL, Permission.VIEW_CHANNEL))
            return "Use a private, unmapped channel you manage. Grant the bot View Channel, Send Messages and Embed Links."
        if (settings(b)[topic]?.substringBefore(':') != channel.id) save(b, topic, channel.id)
        return "Enabled $topic in <#" + channel.id + ">. Everyone with channel access can see these posts."
    }

    fun status(b: Binding): String {
        val prefs = settings(b)
        val routes = CompanionActivity.topics.mapNotNull { topic ->
            prefs[topic]?.let { topic + " <#" + it.substringBefore(':') + ">" }
        }
        return "\n/guild alerts • " + routes.joinToString(", ").ifBlank { "Off" } +
            "\n/guild brand • Customize embeds   |   /guild voice • " + if ("voice" in prefs) "On" else "Off"
    }

    fun send(guild: UUID?, topic: String, text: String, visible: () -> Boolean = { true }) {
        if (!ready() || topic !in CompanionActivity.topics || (guild == null && topic !in setOf("koth", "dashboard"))) return
        for (b in connect().use { db.subscribed(it, topic) }) {
            if (guild != null && guild != b.guild) continue
            runCatching { post(b, topic, text, visible) }.onFailure { failures[b.server] = "Check $topic channel permissions." }
        }
    }

    val failures = mutableMapOf<String, String>()
    private fun post(b: Binding, topic: String, text: String, visible: () -> Boolean) {
        val prefs = settings(b)
        val route = prefs[topic] ?: return
        val channel = session.getGuildById(b.server)?.getTextChannelById(route.substringBefore(':')) ?: error("channel")
        val name = connect().use { db.stats(it, b.guild) }?.name ?: return
        val brand = prefs["brand"].orEmpty()
        val title = brand.substringAfter(':', "").ifBlank { label(name) }
        val embed = EmbedBuilder().setTitle(title + " • " + topic.replaceFirstChar { it.uppercaseChar() })
            .setColor(brand.substringBefore(':').toIntOrNull() ?: 0xFF9900)
            .apply {
                prefs["logo"]?.takeIf(CompanionActivity::image)?.let { setThumbnail(it) }
                prefs["banner"]?.takeIf(CompanionActivity::image)?.let { setImage(it) }
            }
            .setDescription(if (topic == "dashboard") summary(b) else text.take(1000)).build()
        if (!current(b) || settings(b)[topic] != route) return
        if (!visible()) return
        check(safe(b, channel))
        if (topic == "dashboard" && ':' in route) {
            channel.editMessageEmbedsById(route.substringAfter(':'), embed).complete()
        } else {
            val message = channel.sendMessageEmbeds(embed).complete()
            if (topic == "dashboard") save(b, topic, channel.id + ":" + message.id)
        }
        if (failures[b.server]?.contains(topic) == true) failures.remove(b.server)
    }

    private val voicePermissions = setOf(Permission.VIEW_CHANNEL, Permission.VOICE_CONNECT)
    private fun voiceSetup(b: Binding, manager: Member, enable: Boolean): String {
        val server = manager.guild
        val existing = settings(b)["voice"]
        if (!enable) {
            if (existing != null) {
                revoke(server, existing, null)
                save(b, "voice", null)
            }
            return "Voice access off. The empty private channel can be removed manually."
        }
        if (!manager.hasPermission(Permission.MANAGE_CHANNEL, Permission.MANAGE_ROLES) ||
            !server.selfMember.hasPermission(Permission.MANAGE_CHANNEL, Permission.MANAGE_ROLES, Permission.VOICE_CONNECT))
            return "You and the bot need Manage Channels and Manage Roles. The bot also needs Connect."
        if (existing != null) {
            if (server.getVoiceChannelById(existing) != null) return "Voice is already enabled."
            return "Disable voice first to clear the missing channel."
        }
        val name = connect().use { db.stats(it, b.guild) }?.name ?: return "Guild unavailable."
        if (!current(b) || linked(manager.id) != b.owner) return "Guild access changed."
        val room = server.createVoiceChannel(label(name) + " • Guild")
            .addPermissionOverride(server.publicRole, emptySet(), voicePermissions)
            .addPermissionOverride(server.selfMember, voicePermissions, emptySet()).complete()
        save(b, "voice", room.id)
        return "Private voice room created. Linked members can use /guild voice to join."
    }

    fun voice(b: Binding, server: Guild, user: String): String {
        val room = settings(b)["voice"]?.let { server.getVoiceChannelById(it) }
            ?: return "The guild owner must enable /guild voice first."
        val member = server.retrieveMemberById(user, true).complete()
        val player = linked(user) ?: return "Use /link first."
        if (server.publicRole.hasPermission(room, Permission.VIEW_CHANNEL) ||
            server.publicRole.hasPermission(room, Permission.VOICE_CONNECT) ||
            !ready() || connect().use { db.access(it, server.id, player) } != b) return "Voice unavailable."
        if (room.getPermissionOverride(member) == null) {
            connect().use {
                if (user !in db.voiceAccounts(it, room.id)) check(db.trackVoice(it, room.id, user))
            }
            if (linked(user) != player || !current(b) || connect().use { db.access(it, server.id, player) } != b)
                return "Guild access changed."
            room.createPermissionOverride(member).setAllow(voicePermissions).complete()
        }
        return "Join <#" + room.id + ">."
    }

    // Never delete a Discord channel or modify an unrelated override.
    private fun revoke(server: Guild, id: String, binding: Binding?) {
        val room = server.getVoiceChannelById(id)
        val accounts = connect().use { db.voiceAccounts(it, id) }
        val grants = room?.permissionOverrides.orEmpty().filter { it.isMemberOverride }.associateBy { it.id }
        for (account in accounts) {
            val player = if (binding == null) null else linked(account)
            if (binding != null && player != null && connect().use { db.access(it, server.id, player) } == binding) continue
            val grant = grants[account]
            if (grant != null && grant.allowed == voicePermissions && grant.deniedRaw == 0L) grant.delete().complete()
            connect().use { db.untrackVoice(it, id, account) }
        }
    }

    fun reconcile() {
        if (!ready()) return
        for ((serverId, revision, room) in connect().use(db::voiceRooms)) {
            val server = session.getGuildById(serverId) ?: continue
            if (!ready() || session.isUnavailable(server.idLong) || server.selfMember.hasPermission(Permission.ADMINISTRATOR)) continue
            runCatching {
                val b = connect().use { db.installed(it, serverId) }?.takeIf { it.revision == revision }
                revoke(server, room, b)
                if (b == null) connect().use { db.forgetRoom(it, revision, room) }
            }.onFailure { failures[serverId] = "Check voice cleanup permissions." }
        }
        send(null, "dashboard", "")
    }
}
