package net.lumalyte.lg.interaction.commands

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import net.badgersmc.nexus.commands.annotations.Command
import net.lumalyte.lg.interaction.commands.nexus.NexusGuildSuggestionKeys
import net.badgersmc.nexus.paper.commands.annotations.Suggests
import net.badgersmc.nexus.paper.commands.annotations.Subcommand
import net.badgersmc.nexus.paper.commands.annotations.Permission
import org.junit.jupiter.api.Test
import java.io.File

/** REQ-210 to REQ-215: /party exists, every player can run it, and it has the agreed subcommands. */
internal class PartyCommandContractTest {
    private val methods = PartyCommand::class.java.declaredMethods

    @Test
    fun partyCommandHasTheAgreedSubcommands() {
        assertEquals("party", PartyCommand::class.java.getAnnotation(Command::class.java).name)
        assertNotNull(methods.singleOrNull { it.getAnnotation(Subcommand::class.java)?.value == "" }, "/party opens the menu")
        val subcommands = methods.mapNotNull { it.getAnnotation(Subcommand::class.java)?.value }.toSet()
        assertEquals(
            setOf("", "help", "invite", "accept", "deny", "cancel", "info", "list", "leave", "disband", "chat", "rename"),
            subcommands,
        )
        methods.filter { it.isAnnotationPresent(Subcommand::class.java) }.forEach {
            assertEquals("lumaguilds.party", it.getAnnotation(Permission::class.java).value)
        }
    }

    @Test
    fun guildTargetCommandsOfferTheRegisteredGuildNameProvider() {
        for (path in listOf("invite", "accept", "deny", "cancel")) {
            val command = methods.single { it.getAnnotation(Subcommand::class.java)?.value == path }
            assertEquals(NexusGuildSuggestionKeys.GUILDS, command.parameters.last().getAnnotation(Suggests::class.java)?.value)
        }
    }

    @Test
    fun partyIsRegisteredAndOpenToPlayers() {
        val pluginYml = File("src/main/resources/plugin.yml").readText().replace("\r\n", "\n")
        assertTrue(!Regex("(?m)^  party:\\n").containsMatchIn(pluginYml), "Nexus owns /party")
        assertTrue(Regex("(?m)^  lumaguilds\\.party:\\n(?:    .*\\n)*?    default: true").containsMatchIn(pluginYml))
        val main = File("src/main/kotlin/net/lumalyte/lg/di/runtime/GuildCommandCutover.kt").readText()
        assertTrue(main.contains("net.lumalyte.lg.interaction.commands.PartyCommand::class"))
    }

    @Test
    fun inviteWithoutAGuildOpensTheInvitePageOrCreationMenu() {
        val source = File("src/main/kotlin/net/lumalyte/lg/interaction/commands/PartyCommand.kt").readText()
        val body = source.substringAfter("private fun openInviteMenu").substringBefore("private fun listRequests")
        assertTrue(body.contains("party == null -> menuFactory.createPartyCreationMenu"))
        assertTrue(body.contains("menuFactory.createPartyInviteGuildMenu(navigator, player, guild, party.id)"))
    }
}
