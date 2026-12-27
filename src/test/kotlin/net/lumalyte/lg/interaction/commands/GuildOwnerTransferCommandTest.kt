package net.lumalyte.lg.interaction.commands

import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import net.lumalyte.lg.application.services.GuildService
import net.lumalyte.lg.application.services.MemberService
import net.lumalyte.lg.domain.entities.Guild
import net.lumalyte.lg.domain.entities.Member
import org.bukkit.Server
import org.bukkit.command.ConsoleCommandSender
import org.bukkit.entity.Player
import org.junit.jupiter.api.Test
import java.util.UUID

internal class GuildOwnerTransferCommandTest {
    private val guild = UUID.randomUUID()
    private val currentOwner = UUID.randomUUID()
    private val successor = UUID.randomUUID()
    private val members = mockk<MemberService>()
    private val guilds = mockk<GuildService>()
    private val server = mockk<Server>()
    private val console = mockk<ConsoleCommandSender>(relaxed = true)
    private val command = GuildOwnerTransferCommand(guilds, members) { console }
    private val args = arrayOf("owner", "transfer", "Example", "Guild", "Flashs", "La1x")
    private val ownerMember = mockk<Member> { every { playerId } returns currentOwner }
    private val successorMember = mockk<Member> { every { playerId } returns successor }

    init {
        every { console.server } returns server
        every { guilds.getGuildByName("Example Guild") } returns mockk<Guild> {
            every { id } returns guild
            every { name } returns "Example Guild"
        }
        every { members.getGuildMembers(guild) } returns setOf(ownerMember, successorMember)
        every { server.getOfflinePlayer(currentOwner) } returns mockk { every { name } returns "Flashs" }
        every { server.getOfflinePlayer(successor) } returns mockk { every { name } returns "la1x" }
    }

    @Test
    fun `console transfers by offline usernames and guild name with spaces`() {
        every { members.transferOwnership(guild, currentOwner, successor) } returns true

        command.execute(console, args)

        verify(exactly = 1) { members.transferOwnership(guild, currentOwner, successor) }
        verify { console.sendMessage("Guild Example Guild ownership transferred from Flashs to La1x.") }
    }

    @Test
    fun `players and malformed inputs cannot transfer`() {
        command.execute(mockk<Player>(relaxed = true), args)
        command.execute(mockk<ConsoleCommandSender>(relaxed = true), args)
        command.execute(console, args.copyOf().apply { this[lastIndex] = "Flashs" })
        command.execute(console, arrayOf("owner", "transfer", "Okay", "Flashs"))
        command.execute(console, args.copyOf().apply { this[lastIndex] = successor.toString() })

        verify(exactly = 0) { members.transferOwnership(any(), any(), any()) }
    }

    @Test
    fun `ambiguous names in the guild roster cannot transfer`() {
        every { server.getOfflinePlayer(currentOwner) } returns mockk { every { name } returns "La1x" }
        command.execute(console, args.copyOf().apply { this[lastIndex - 1] = "La1x" })

        verify(exactly = 0) { members.transferOwnership(any(), any(), any()) }
    }

    @Test
    fun `a rejected stale owner is reported without success`() {
        every { members.transferOwnership(guild, currentOwner, successor) } returns false

        command.execute(console, args)

        verify { console.sendMessage("Transfer did not report success for Example Guild. Verify the current owner before retrying.") }
    }
}
