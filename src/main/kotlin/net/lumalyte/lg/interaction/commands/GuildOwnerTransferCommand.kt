package net.lumalyte.lg.interaction.commands

import net.lumalyte.lg.application.services.GuildService
import net.lumalyte.lg.application.services.MemberService
import org.bukkit.command.CommandSender
import org.bukkit.command.ConsoleCommandSender

/** Administrative transfer with an explicit expected owner. Both members can be offline. */
internal class GuildOwnerTransferCommand(
    private val guilds: GuildService,
    private val members: MemberService,
    private val console: () -> ConsoleCommandSender = org.bukkit.Bukkit::getConsoleSender,
) {
    fun execute(sender: CommandSender, args: Array<out String>) {
        if (sender !is ConsoleCommandSender || sender !== console()) {
            sender.sendMessage("Run this command from the server console.")
            return
        }

        val names = args.drop(2)
        if (names.size < 3) {
            sender.sendMessage("Usage: lumaguilds owner transfer <guild name> <current owner username> <successor username>")
            return
        }

        val guildName = names.dropLast(2).joinToString(" ")
        val (currentName, successorName) = names.takeLast(2)
        val guild = guilds.getGuildByName(guildName)
        if (guild == null || !guild.name.equals(guildName, ignoreCase = true)) {
            sender.sendMessage("No guild found named $guildName.")
            return
        }

        val membersByName = members.getGuildMembers(guild.id).groupBy { member ->
            sender.server.getOfflinePlayer(member.playerId).name?.lowercase()
        }
        val currentOwner = membersByName[currentName.lowercase()]?.singleOrNull()
        val successor = membersByName[successorName.lowercase()]?.singleOrNull()
        if (currentOwner == null || successor == null || currentOwner.playerId == successor.playerId) {
            sender.sendMessage("Both usernames must match unique members of ${guild.name}.")
            return
        }

        val result = if (members.transferOwnership(guild.id, currentOwner.playerId, successor.playerId)) {
            "Guild ${guild.name} ownership transferred from $currentName to $successorName."
        } else {
            "Transfer did not report success for ${guild.name}. Verify the current owner before retrying."
        }
        sender.sendMessage(result)
    }
}
