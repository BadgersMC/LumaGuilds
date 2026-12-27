package net.lumalyte.lg.infrastructure.services

import dev.rosewood.rosechat.chat.channel.Channel
import dev.rosewood.rosechat.chat.channel.ChannelMessageOptions
import dev.rosewood.rosechat.hook.channel.ChannelProvider
import dev.rosewood.rosechat.hook.channel.rosechat.RoseChatChannel
import dev.rosewood.rosechat.message.RosePlayer
import net.lumalyte.lg.application.persistence.ChatSettingsRepository
import net.lumalyte.lg.application.services.GuildService
import net.lumalyte.lg.application.services.MemberService
import net.lumalyte.lg.application.services.RelationService
import net.lumalyte.lg.domain.entities.RankPermission
import net.lumalyte.lg.domain.entities.RelationType
import net.lumalyte.lg.domain.values.ChatChannelIds
import org.bukkit.Bukkit
import org.bukkit.configuration.ConfigurationSection
import org.bukkit.entity.Player
import java.util.UUID

/** Explicit lazy collaborators for [LumaGuildsChannel] (REQ-NEXUS-DI-1..3); each resolves on first use. */
data class LumaGuildsChannelDependencies(
    val penaltyService: Lazy<net.lumalyte.lg.application.services.PenaltyService>,
    val memberService: Lazy<MemberService>,
    val guildService: Lazy<GuildService>,
    val relationService: Lazy<RelationService>,
    val chatSettingsRepository: Lazy<ChatSettingsRepository>,
    val rankSettings: Lazy<net.lumalyte.lg.application.services.GuildChatRankSettingsService>,
    val rankService: Lazy<net.lumalyte.lg.application.services.RankService>,
)

/** Implemented by the RoseChat [ChannelProvider] that hands [LumaGuildsChannel] its explicit dependencies. */
interface LumaGuildsChannelDependencySource {
    val channelDependencies: LumaGuildsChannelDependencies
}

private fun dependenciesOf(provider: ChannelProvider): LumaGuildsChannelDependencies =
    (provider as? LumaGuildsChannelDependencySource)?.channelDependencies
        ?: throw IllegalStateException(
            "LumaGuildsChannel requires a ChannelProvider implementing LumaGuildsChannelDependencySource",
        )

/**
 * RoseChat [Channel] backed by LumaGuilds guild membership.
 *
 * Private channel types matching `channels.yml`:
 * - `GUILD`   — messages visible only to fellow guild members
 * - `ALLY`    — messages visible to own guild + allied guilds
 * - `ADMINCHAT` — owner or dedicated guild admin permission
 * - `MODCHAT` — messages visible only to members with moderation permissions
 *
 * Recipients are computed at call time from live guild data, respecting
 * per-player chat visibility toggles stored in [ChatSettingsRepository].
 */
class LumaGuildsChannel(
    provider: ChannelProvider,
    dependencies: LumaGuildsChannelDependencies,
) : RoseChatChannel(provider) {

    /**
     * RoseChat instantiates channel generators reflectively with only their [ChannelProvider]; the LumaGuilds
     * provider carries the explicit dependency bundle. Fails closed for any other provider.
     */
    constructor(provider: ChannelProvider) : this(provider, dependenciesOf(provider))

    private val webhookSlot = (provider as? LumaGuildsChannelProvider)?.webhookSlot
    private val penaltyService by dependencies.penaltyService
    private val memberService: MemberService by dependencies.memberService
    private val guildService: GuildService by dependencies.guildService
    private val relationService: RelationService by dependencies.relationService
    private val chatSettingsRepository: ChatSettingsRepository by dependencies.chatSettingsRepository
    private val rankSettings: net.lumalyte.lg.application.services.GuildChatRankSettingsService by dependencies.rankSettings
    private val rankService: net.lumalyte.lg.application.services.RankService by dependencies.rankService
    private var guildRankFormat: String? = null

    /** Resolved from the `channel-type` key in `channels.yml` (default: GUILD). */
    lateinit var channelType: LumaGuildsChannelType
        private set

    override fun onLoad(id: String, config: ConfigurationSection) {
        super.onLoad(id, config)
        channelType = resolveType(id, config.getString("channel-type", "GUILD"))

        if (channelType == LumaGuildsChannelType.GUILD) {
            val rankFormat = config.getString("guild-rank-format")
            guildRankFormat = rankFormat
            listOf("chat", "shout").forEach { formatKey ->
                val current = settings.formats[formatKey]
                GuildRankChatFormatter.decorate(current, rankFormat)?.let { decorated ->
                    settings.formats[formatKey] = decorated
                }
            }
        }
    }

    override fun getMembers(): List<UUID> {
        val ids = mutableSetOf<UUID>()
        Bukkit.getOnlinePlayers().forEach { player ->
            val guilds = guildService.getPlayerGuilds(player.uniqueId)
            if (guilds.isEmpty()) return@forEach
            when (channelType) {
                LumaGuildsChannelType.MODCHAT -> {
                    if (guilds.any { g -> hasModPerms(player.uniqueId, g.id) })
                        ids.add(player.uniqueId)
                }
                LumaGuildsChannelType.ADMINCHAT -> {
                    if (guilds.any { hasGuildAdminChat(player.uniqueId, it.id) }) ids.add(player.uniqueId)
                }
                LumaGuildsChannelType.DENIED -> Unit
                LumaGuildsChannelType.ALLY -> ids.add(player.uniqueId)
                LumaGuildsChannelType.GUILD -> ids.add(player.uniqueId)
            }
        }
        return ids.toList()
    }

    override fun requiresPrivateLocalOnly(): Boolean =
        channelType == LumaGuildsChannelType.ADMINCHAT || channelType == LumaGuildsChannelType.DENIED

    override fun observesAcceptedPrivateChat(): Boolean =
        webhookStream() != null && currentWebhookIngress() != null

    override fun captureRenderedPrivateChatAdmission(message: AcceptedPrivateChat): java.util.function.Supplier<java.util.function.Consumer<String>?>? {
        val stream = webhookStream() ?: return null
        val ingress = currentWebhookIngress() ?: return null
        val source = guildService.getPlayerGuilds(message.senderId()).singleOrNull()?.id ?: return null
        val audience = if (stream == GuildWebhookStream.ALLY_CHAT) {
            relationService.getGuildRelationsByType(source, RelationType.ALLY)
                .filter { it.isActive() }
                .mapTo(mutableSetOf(source)) { it.getOtherGuild(source) }
        } else setOf(source)
        return ingress.admission(message.messageId(), message.senderId(), stream, source, audience)
    }

    private fun currentWebhookIngress(): GuildWebhookIngress? =
        webhookSlot?.ingress()

    private fun webhookStream(): GuildWebhookStream? =
        when {
            id == ChatChannelIds.GUILD && channelType == LumaGuildsChannelType.GUILD -> GuildWebhookStream.GUILD_CHAT
            id == ChatChannelIds.MODCHAT && channelType == LumaGuildsChannelType.MODCHAT -> GuildWebhookStream.MODERATOR_CHAT
            id == ChatChannelIds.ADMINCHAT && channelType == LumaGuildsChannelType.ADMINCHAT -> GuildWebhookStream.ADMIN_CHAT
            id == ChatChannelIds.ALLY && channelType == LumaGuildsChannelType.ALLY -> GuildWebhookStream.ALLY_CHAT
            else -> null
        }

    override fun send(options: ChannelMessageOptions) {
        if (channelType == LumaGuildsChannelType.DENIED) return
        if (channelType == LumaGuildsChannelType.ADMINCHAT) {
            if (!isPrivateAdminChannel()) return
            val sender = options.sender()?.asPlayer() ?: return
            val source = guildService.getPlayerGuilds(sender.uniqueId).singleOrNull() ?: return
            if (options.messageId() != null || options.wrapper() != null || options.isJson() ||
                !hasGuildAdminChat(sender.uniqueId, source.id) || penaltyService.isGuildMuted(source.id)
            ) return
        }
        super.send(prepareOptions(options))
    }

    internal fun prepareOptions(options: ChannelMessageOptions): ChannelMessageOptions {
        if (channelType != LumaGuildsChannelType.GUILD || options.sender() == null || options.isJson()) {
            return options
        }
        val senderId = options.sender().uuid
        val guild = guildService.getPlayerGuilds(senderId).firstOrNull()
        val rankName = guild?.let { memberService.getPlayerRankId(senderId, it.id) }
            ?.let(rankService::getRank)?.name
        val original = options.format() ?: settings.formats["chat"] ?: return options
        val format = GuildRankChatFormatter.render(
            original, rankName, guild?.let { rankSettings.ranksVisible(it.id) } ?: true, guildRankFormat,
        )
        return RoseChatMessageOptions.withFormat(options, format)
    }

    override fun getMemberCount(): Int = getMembers().size

    override fun canJoinByCommand(player: RosePlayer): Boolean =
        if (channelType == LumaGuildsChannelType.ADMINCHAT || channelType == LumaGuildsChannelType.DENIED)
            canUseChannel(player) && super.canJoinByCommand(player)
        else super.canJoinByCommand(player) && canUseChannel(player)

    override fun onLogin(player: RosePlayer): Boolean =
        if (channelType == LumaGuildsChannelType.ADMINCHAT || channelType == LumaGuildsChannelType.DENIED)
            canUseChannel(player) && super.onLogin(player)
        else super.onLogin(player) && canUseChannel(player)

    override fun getMemberRecipients(sender: RosePlayer, world: org.bukkit.World?): List<Player> =
        if (channelType == LumaGuildsChannelType.ADMINCHAT) {
            getIntendedRecipients(sender, false).filter { world == null || it.world == world }
        } else {
            super.getMemberRecipients(sender, world)
        }

    override fun getIntendedRecipients(sender: RosePlayer, includeSpies: Boolean): Set<Player> {
        val senderPlayer = sender.asPlayer() ?: return emptySet()
        val senderId = senderPlayer.uniqueId
        val senderGuilds = guildService.getPlayerGuilds(senderId)
        if (senderGuilds.isEmpty()) return emptySet()

        val recipients = mutableSetOf<Player>()

        when (channelType) {
            LumaGuildsChannelType.DENIED -> Unit
            LumaGuildsChannelType.ADMINCHAT -> {
                val guild = senderGuilds.singleOrNull() ?: return emptySet()
                if (!hasGuildAdminChat(senderId, guild.id)) return emptySet()
                memberService.getGuildMembers(guild.id).forEach { member ->
                    val player = Bukkit.getPlayer(member.playerId)
                    if (player != null && player.isOnline && hasGuildAdminChat(member.playerId, guild.id)) {
                        recipients.add(player)
                    }
                }
            }

            LumaGuildsChannelType.GUILD -> {
                senderGuilds.forEach { guild ->
                    memberService.getGuildMembers(guild.id).forEach { member ->
                        val player = Bukkit.getPlayer(member.playerId) ?: return@forEach
                        if (player.isOnline &&
                            chatSettingsRepository
                                .getVisibilitySettings(member.playerId)
                                .guildChatVisible
                        ) recipients.add(player)
                    }
                }
            }

            LumaGuildsChannelType.ALLY -> {
                senderGuilds.forEach { guild ->
                    // Own guild members
                    memberService.getGuildMembers(guild.id).forEach { member ->
                        val player = Bukkit.getPlayer(member.playerId) ?: return@forEach
                        if (player.isOnline &&
                            chatSettingsRepository
                                .getVisibilitySettings(member.playerId)
                                .allyChatVisible
                        ) recipients.add(player)
                    }
                    // Allied guild members
                    relationService.getGuildRelationsByType(guild.id, RelationType.ALLY)
                        .filter { it.isActive() }
                        .forEach { relation ->
                            val alliedId = relation.getOtherGuild(guild.id)
                            memberService.getGuildMembers(alliedId).forEach { member ->
                                val player = Bukkit.getPlayer(member.playerId) ?: return@forEach
                                if (player.isOnline &&
                                    chatSettingsRepository
                                        .getVisibilitySettings(member.playerId)
                                        .allyChatVisible
                                ) recipients.add(player)
                            }
                        }
                }
            }

            LumaGuildsChannelType.MODCHAT -> {
                senderGuilds.filter { g -> hasModPerms(senderId, g.id) }.forEach { guild ->
                    memberService.getGuildMembers(guild.id)
                        .filter { hasModPerms(it.playerId, guild.id) }
                        .forEach { member ->
                            val player = Bukkit.getPlayer(member.playerId) ?: return@forEach
                            if (player.isOnline) recipients.add(player)
                        }
                }
            }
        }

        return recipients
    }

    override fun canPlayerReceiveMessage(sender: RosePlayer, receiver: RosePlayer): Boolean {
        val senderPlayer = sender.asPlayer() ?: return false
        val receiverPlayer = receiver.asPlayer() ?: return false
        val senderId = senderPlayer.uniqueId
        val receiverId = receiverPlayer.uniqueId

        val senderGuilds = guildService.getPlayerGuilds(senderId)
        val receiverGuilds = guildService.getPlayerGuilds(receiverId)

        if (senderGuilds.isEmpty() || receiverGuilds.isEmpty()) return false

        // Convert to ID sets for intersection
        val senderGuildIds = senderGuilds.map { it.id }.toSet()
        val receiverGuildIds = receiverGuilds.map { it.id }.toSet()

        // Honor receiver's per-channel-type visibility opt-out
        val settings = chatSettingsRepository.getVisibilitySettings(receiverId)
        val visibilityAllowed = when (channelType) {
            LumaGuildsChannelType.GUILD -> settings.guildChatVisible
            LumaGuildsChannelType.ALLY -> settings.allyChatVisible
            LumaGuildsChannelType.MODCHAT, LumaGuildsChannelType.ADMINCHAT -> true
            LumaGuildsChannelType.DENIED -> false
        }
        if (!visibilityAllowed) return false

        return when (channelType) {
            LumaGuildsChannelType.DENIED -> false
            LumaGuildsChannelType.ADMINCHAT -> senderGuildIds.singleOrNull()?.let { guild ->
                guild in receiverGuildIds && hasGuildAdminChat(senderId, guild) && hasGuildAdminChat(receiverId, guild)
            } ?: false
            LumaGuildsChannelType.GUILD ->
                senderGuildIds.intersect(receiverGuildIds).isNotEmpty()

            LumaGuildsChannelType.ALLY ->
                senderGuildIds.intersect(receiverGuildIds).isNotEmpty() ||
                    senderGuildIds.any { sg ->
                        receiverGuildIds.any { rg -> relationService.getRelationType(sg, rg) == RelationType.ALLY }
                    }

            LumaGuildsChannelType.MODCHAT ->
                senderGuildIds.intersect(receiverGuildIds).any { shared ->
                    hasModPerms(senderId, shared) && hasModPerms(receiverId, shared)
                }
        }
    }

    private fun hasModPerms(playerId: UUID, guildId: UUID): Boolean =
        memberService.hasPermission(playerId, guildId, RankPermission.MANAGE_MEMBERS) ||
            memberService.hasPermission(playerId, guildId, RankPermission.MODERATE_CHAT)

    private fun hasGuildAdminChat(player: UUID, guild: UUID): Boolean {
        val rank = memberService.getPlayerRankId(player, guild)?.let(rankService::getRank) ?: return false
        return rank.guildId == guild && (rank.priority == 0 || RankPermission.GUILD_ADMIN_CHAT in rank.permissions)
    }

    private fun canUseChannel(player: RosePlayer): Boolean {
        if (channelType == LumaGuildsChannelType.DENIED) return false
        val id = player.asPlayer()?.uniqueId ?: return false
        val guilds = guildService.getPlayerGuilds(id)
        return if (channelType == LumaGuildsChannelType.ADMINCHAT) {
            guilds.singleOrNull()?.let { hasGuildAdminChat(id, it.id) } == true
        } else guilds.isNotEmpty()
    }

    internal companion object {
        fun resolveType(id: String, raw: String?): LumaGuildsChannelType {
            val type = when (raw?.uppercase(java.util.Locale.ROOT)) {
                "ALLY" -> LumaGuildsChannelType.ALLY
                "OFFICER", "MODCHAT" -> LumaGuildsChannelType.MODCHAT
                "ADMINCHAT" -> LumaGuildsChannelType.ADMINCHAT
                "GUILD", null -> LumaGuildsChannelType.GUILD
                else -> LumaGuildsChannelType.DENIED
            }
            val required = requiredChannels[id]
            if (required != null && required != type) return LumaGuildsChannelType.DENIED
            if (type == LumaGuildsChannelType.ADMINCHAT && id != ChatChannelIds.ADMINCHAT) return LumaGuildsChannelType.DENIED
            return type
        }

        val requiredChannels = mapOf(
            ChatChannelIds.GUILD to LumaGuildsChannelType.GUILD,
            ChatChannelIds.MODCHAT to LumaGuildsChannelType.MODCHAT,
            ChatChannelIds.ADMINCHAT to LumaGuildsChannelType.ADMINCHAT,
            ChatChannelIds.ALLY to LumaGuildsChannelType.ALLY,
        )
    }
}

/** Older RoseChat versions cannot guarantee private local delivery. */
internal fun LumaGuildsChannel.isPrivateAdminChannel(): Boolean = try {
    hasPrivateClassification() && forcesPrivateLocalDelivery()
} catch (_: LinkageError) {
    false
} catch (_: RuntimeException) {
    false
}
