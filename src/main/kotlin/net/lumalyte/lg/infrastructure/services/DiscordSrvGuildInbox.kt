package net.lumalyte.lg.infrastructure.services

import dev.rosewood.rosechat.RoseChat
import dev.rosewood.rosechat.api.RoseChatAPI
import dev.rosewood.rosechat.message.RosePlayer
import github.scarsz.discordsrv.DiscordSRV
import github.scarsz.discordsrv.dependencies.jda.api.events.StatusChangeEvent
import github.scarsz.discordsrv.dependencies.jda.api.JDA
import github.scarsz.discordsrv.dependencies.jda.api.JDABuilder
import github.scarsz.discordsrv.dependencies.jda.api.utils.cache.CacheFlag
import github.scarsz.discordsrv.dependencies.jda.api.events.message.guild.GuildMessageReceivedEvent
import github.scarsz.discordsrv.dependencies.jda.api.hooks.ListenerAdapter
import github.scarsz.discordsrv.dependencies.jda.api.requests.GatewayIntent
import github.scarsz.discordsrv.dependencies.jda.api.Permission
import github.scarsz.discordsrv.dependencies.jda.api.entities.MessageType
import github.scarsz.discordsrv.dependencies.jda.api.entities.TextChannel
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.format.TextColor
import net.lumalyte.lg.application.persistence.ChatSettingsRepository
import net.lumalyte.lg.application.services.MemberService
import net.lumalyte.lg.domain.values.ChatChannelIds
import net.lumalyte.lg.infrastructure.persistence.guilds.GuildInboxSQL
import org.bukkit.Bukkit
import org.bukkit.plugin.Plugin
import org.json.JSONObject
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.sql.Connection
import java.time.Duration
import java.util.UUID
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.Callable
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

/** Loaded only with DiscordSRV installed. No Discord event, token or chat history is persisted. */
internal class DiscordSrvGuildInbox(
    private val plugin: Plugin,
    private val rose: RoseChat,
    private val inbox: GuildInboxSQL,
    private val connection: () -> Connection,
    private val members: MemberService,
    private val settings: ChatSettingsRepository,
    private val active: () -> Boolean,
    private val services: CompanionServices,
) : GuildInboxProvider {
    private val worker = ThreadPoolExecutor(1, 1, 0, TimeUnit.MILLISECONDS, ArrayBlockingQueue(32),
        { task -> Thread(task, "LumaGuilds Discord inbox").apply { isDaemon = true } })
    private val filter = GuildInboxFilter()
    private val http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3))
        .followRedirects(HttpClient.Redirect.NEVER).build()
    @Volatile private var channels = emptyMap<String, String>()

    @Volatile private var client: JDA? = null
    private val gateway = GuildInboxConnection()
    private val lifecycle = GuildInboxLifecycle()
    @Volatile private var invite: String? = null
    @Volatile private var providerReady: () -> Boolean = { false }

    override fun inviteUrl(): String? = invite?.takeIf {
        !worker.isShutdown && providerReady() && client?.status == JDA.Status.CONNECTED
    }

    override fun start() = submit {
        var candidate: JDA? = null
        try {
            if (client != null || worker.isShutdown) return@submit
            val token = GuildInboxToken.read(plugin.dataFolder.toPath(), System.getenv("LUMAGUILDS_DISCORD_BOT_TOKEN"))
                ?: return@submit
            val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(90)
            while (!DiscordSRV.isReady && System.nanoTime() < deadline) Thread.sleep(500)
            if (!DiscordSRV.isReady || worker.isShutdown) return@submit
            val network = DiscordSRV.getPlugin()
            val primary = network.jda
            val links = network.accountLinkManager
            fun currentProvider() = active() && DiscordSRV.isReady && DiscordSRV.getPlugin() === network &&
                network.jda === primary && network.accountLinkManager === links && network.isEnabled
            if (!currentProvider()) return@submit
            if (!GuildBot.allowed(token, primary.token)) return@submit

            // DiscordSRV shades JDA 4, whose enum predates the MESSAGE_CONTENT gateway bit.
            val builder = JDABuilder.createLight(token, GatewayIntent.GUILD_MESSAGES)
                .enableCache(CacheFlag.MEMBER_OVERRIDES)
                .setEnableShutdownHook(false)
            val bits = JDABuilder::class.java.getDeclaredField("intents").apply { isAccessible = true }
            bits.setInt(builder, bits.getInt(builder) or (1 shl 15))
            val session = builder.build()
            candidate = session
            val readyBy = System.nanoTime() + TimeUnit.SECONDS.toNanos(90)
            while (session.status != JDA.Status.CONNECTED) {
                if (worker.isShutdown || session.status == JDA.Status.SHUTDOWN || System.nanoTime() >= readyBy) return@submit
                Thread.sleep(500)
            }
            val app = session.retrieveApplicationInfo().submit().get(8, TimeUnit.SECONDS)
            if (app.id != session.selfUser.id) return@submit
            val url = GuildBot.invite(app.id, primary.selfUser.id, app.isBotPublic, app.doesBotRequireCodeGrant())
                ?: return@submit
            connection().use(::refresh)
            session.addEventListener(object : ListenerAdapter() {
                override fun onStatusChange(event: StatusChangeEvent) = gateway.changed()
                override fun onGuildMessageReceived(event: GuildMessageReceivedEvent) = receive(event)
            })
            synchronized(this) {
                if (worker.isShutdown || !currentProvider()) return@submit
                providerReady = ::currentProvider
                val companion = DiscordGuildCompanion(plugin, session, inbox.companionStore, connection, gateway, ::currentProvider) { services }
                if (!lifecycle.install(companion, companion::start)) return@submit
                client = session
                invite = url
                candidate = null
            }
            plugin.logger.info("Dedicated guild chat bot connected.")
        } finally {
            candidate?.shutdownNow()
            if (client == null && !worker.isShutdown) {
                plugin.logger.warning("Guild inbox offline. Check separate bot credentials, intents and public installation.")
            }
        }
    }

    // Setup runs on a separate worker. Invalidate pending callbacks immediately on revocation.
    @Synchronized
    override fun refresh(connection: Connection) {
        channels = emptyMap()
        if (!worker.isShutdown) channels = inbox.channels(connection)
    }

    private fun submit(task: () -> Unit) {
        try {
            worker.execute {
                try {
                    if (!worker.isShutdown) task()
                } catch (_: Exception) {
                    // Provider and HTTP exceptions may contain private data. Fail closed.
                }
            }
        } catch (_: RejectedExecutionException) {
            // Shed load instead of blocking Discord or the Minecraft tick.
        }
    }

    private fun safe(channel: TextChannel): Boolean {
        val srv = DiscordSRV.getPlugin()
        val session = client ?: return false
        return providerReady() && srv.isEnabled && session.status == JDA.Status.CONNECTED &&
            session === channel.jda && session.getTextChannelById(channel.id) === channel &&
            session.selfUser.id != srv.jda.selfUser.id &&
            srv.consoleChannel?.id != channel.id &&
            srv.getDestinationGameChannelNameForTextChannel(channel) == null &&
            GuildBot.canReceive(
                view = channel.guild.selfMember.hasPermission(channel, Permission.VIEW_CHANNEL),
                public = channel.guild.publicRole.hasPermission(channel, Permission.VIEW_CHANNEL),
                admin = channel.guild.selfMember.hasPermission(Permission.ADMINISTRATOR),
                unavailable = session.isUnavailable(channel.guild.idLong),
            )
    }

    // Resolve only the existing validated Discord endpoint. Never accept a user-supplied channel ID.
    override fun verify(owner: UUID, destination: GuildWebhookDestination): String? = runCatching {
        val sameSession = gateway.capture()
        if (!DiscordSRV.isReady || worker.isShutdown) return null
        val srv = DiscordSRV.getPlugin()
        val account = srv.accountLinkManager.getDiscordId(owner) ?: return null
        val request = HttpRequest.newBuilder(destination.uri).timeout(Duration.ofSeconds(4)).GET().build()
        val response = http.send(request, HttpResponse.BodyHandlers.ofString())
        if (response.statusCode() != 200) return null
        val hook = JSONObject(response.body())
        val channel = client?.getTextChannelById(hook.getString("channel_id")) ?: return null
        if (!safe(channel) || hook.getString("guild_id") != channel.guild.id) return null
        val admin = channel.guild.retrieveMemberById(account, true).submit().get(4, TimeUnit.SECONDS)
        channel.id.takeIf { admin.hasPermission(channel, Permission.MANAGE_CHANNEL) &&
            srv.accountLinkManager.getUuidBypassCache(account) == owner &&
            srv.accountLinkManager.getDiscordIdBypassCache(owner) == account &&
            DiscordSRV.getPlugin() === srv && safe(channel) && sameSession() }
    }.getOrNull()

    private fun receive(event: GuildMessageReceivedEvent) {
        val sameSession = gateway.capture()
        val channel = event.channel
        val generation = channels[channel.id] ?: return
        if (worker.isShutdown || !safe(channel)) return
        val message = event.message
        if (message.type != MessageType.DEFAULT && message.type != MessageType.INLINE_REPLY) return
        val author = event.author
        val now = System.currentTimeMillis()
        if (now - message.timeCreated.toInstant().toEpochMilli() !in -2000L..10000L) return
        val text = filter.accept(message.id, author.id, author.isBot || author.isSystem,
            message.isWebhookMessage, message.contentRaw, now, hasAttachments = message.attachments.isNotEmpty()) ?: return
        val account = author.id
        submit { relay(channel, generation, account, text, now, sameSession) }
    }

    private fun eligible(id: UUID, guild: UUID, stream: GuildWebhookStream): Boolean {
        if (!members.isPlayerInGuild(id, guild)) return false
        return when (stream) {
            GuildWebhookStream.GUILD_CHAT -> true
            GuildWebhookStream.ADMIN_CHAT, GuildWebhookStream.MODERATOR_CHAT -> services.canChat(guild, id, stream)
            else -> false
        }
    }

    private fun relay(channel: TextChannel, generation: String, account: String, text: String, received: Long,
                      sameSession: () -> Boolean) {
        if (!sameSession()) return
        val srv = DiscordSRV.getPlugin()
        val links = srv.accountLinkManager
        val sender = links.getUuid(account) ?: return
        fun current() = sameSession() && !worker.isShutdown && System.currentTimeMillis() - received < 10000 &&
            channels[channel.id] == generation && safe(channel) &&
            DiscordSRV.getPlugin() === srv && srv.accountLinkManager === links
        if (!current() || links.getDiscordId(sender) != account) return
        val admitted = connection().use { inbox.admit(it, channel.id, sender) } ?: return
        if (admitted.generation != generation) return
        val guild = admitted.member.source
        val stream = admitted.route.scope.stream
        val (id, label) = when (stream) {
            GuildWebhookStream.GUILD_CHAT -> ChatChannelIds.GUILD to "Guild"
            GuildWebhookStream.MODERATOR_CHAT -> ChatChannelIds.MODCHAT to "Guild Mod"
            GuildWebhookStream.ADMIN_CHAT -> ChatChannelIds.ADMINCHAT to "Guild Admin"
            else -> return
        }
        val session = Bukkit.getScheduler().callSyncMethod(plugin, Callable {
            Bukkit.getPlayer(sender)
        }).get(2, TimeUnit.SECONDS)
        val offline: () -> Boolean = if (session != null) {
            { false }
        } else {
            if (!Bukkit.getPluginManager().isPluginEnabled("LuckPerms")) return
            try {
                GuildOfflinePermission.prepare(sender)
            } catch (_: LinkageError) {
                return
            }
        }
        fun authorized(player: org.bukkit.OfflinePlayer): Boolean {
            val live = player.player
            return GuildInboxAccess.permits(session, live, player.isBanned,
                RoseChatAPI.getInstance().getPlayerData(sender).isMuted,
                live?.hasPermission(GuildInboxAccess.CHAT), offline)
        }
        val approved = Bukkit.getScheduler().callSyncMethod(plugin, Callable {
            if (!current() || !active() || !eligible(sender, guild, stream)) return@Callable null
            val player = Bukkit.getOfflinePlayer(sender)
            val name = player.name ?: return@Callable null
            if (!authorized(player)) return@Callable null
            val staff = Bukkit.getPluginManager().getPlugin("EnthusiaStaff") ?: return@Callable null
            if (!staff.isEnabled) return@Callable null
            val check = rose.staffService.allowDiscordPreflight(RosePlayer(player), id, text)
            Triple(name, check, staff)
        }).get(2, TimeUnit.SECONDS) ?: return
        if (!approved.second.toCompletableFuture().get(4, TimeUnit.SECONDS)) return
        if (!GuildSanctions.permits(approved.third, sender)) return
        if (!current() || links.getUuidBypassCache(account) != sender ||
            links.getDiscordIdBypassCache(sender) != account ||
            connection().use { inbox.admit(it, channel.id, sender) } != admitted
        ) return
        val line = Component.text("[$label] ", TextColor.color(0xFFCF1F))
            .append(Component.text("[Discord] ", TextColor.color(0x98AAFF)))
            .append(Component.text(approved.first + ": " + text, TextColor.color(0xFFF6E0)))
        // No database-backed account queries on the server thread. Cache misses drop the message.
        val delivery = GuildInboxDelivery(
            sender, account, links::getUuidFromCache, links::getDiscordIdFromCache,
            current = { current() && active() && approved.third.isEnabled &&
                Bukkit.getPluginManager().getPlugin("EnthusiaStaff") === approved.third },
            authorized = { eligible(sender, guild, stream) && authorized(Bukkit.getOfflinePlayer(sender)) },
            roster = { members.getGuildMembers(guild).map { it.playerId } },
            recipient = recipient@{ target ->
                if (Bukkit.getPlayer(target) == null || !eligible(target, guild, stream)) return@recipient false
                if (stream == GuildWebhookStream.GUILD_CHAT &&
                    !settings.getVisibilitySettings(target).guildChatVisible) return@recipient false
                val data = RoseChatAPI.getInstance().getPlayerData(target)
                !data.isChannelHidden(id) && sender !in data.ignoringPlayers
            },
            sendPrivate = { target -> Bukkit.getPlayer(target)?.sendMessage(line) },
        )
        Bukkit.getScheduler().runTask(plugin, delivery)
    }

    @Synchronized
    override fun close() {
        gateway.changed()
        worker.shutdownNow()
        channels = emptyMap()
        invite = null
        providerReady = { false }
        val session = client
        client = null
        lifecycle.close { session?.shutdownNow() }
    }
}
