package net.lumalyte.lg.interaction.commands

import co.aikar.commands.BaseCommand
import co.aikar.commands.annotation.CommandAlias
import co.aikar.commands.annotation.CommandPermission
import co.aikar.commands.annotation.Optional
import co.aikar.commands.annotation.Subcommand
import net.lumalyte.lg.application.services.GuildService
import net.lumalyte.lg.infrastructure.services.GuildWebhookManagement
import org.bukkit.entity.Player

/** Registered only in the explicitly enabled isolated setup preview. URL input is never a command argument. */
@CommandAlias("guild|g")
internal class GuildWebhookCommand(
    private val management: GuildWebhookManagement,
    private val guilds: GuildService,
    private val chats: net.lumalyte.lg.interaction.listeners.GuildChatListener,
    private val lang: net.badgersmc.nexus.i18n.LangService,
) : BaseCommand() {
    @Subcommand("webhook")
    @CommandPermission("lumaguilds.guild.chat")
    fun manage(player: Player, @Optional stream: String?, @Optional action: String?) {
        management.open(player, guilds.getPlayerGuilds(player.uniqueId).map { it.id }, stream, action)
    }

    @Subcommand("adminchat")
    @CommandPermission("lumaguilds.guild.chat")
    fun adminChat(player: Player, @Optional action: String?) {
        if (action != null) {
            if (!action.equals("quick", ignoreCase = true) ||
                !management.openAdminQuick(player, { chats.canUseAdminChat(player) }) { chats.adminChat(player, it) }
            ) player.sendMessage(lang.msg("guild_webhook.admin_chat.unavailable"))
            return
        }
        when (chats.adminChat(player, null)) {
            null -> player.sendMessage(lang.msg("guild_webhook.admin_chat.unavailable"))
            false -> player.sendMessage(lang.msg("guild_webhook.admin_chat.off"))
            true -> player.sendMessage(lang.msg("guild_webhook.admin_chat.on"))
        }
    }
}
