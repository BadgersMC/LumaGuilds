package net.lumalyte.lg.interaction.commands.nexus

import net.badgersmc.nexus.paper.commands.PaperCommandDefinition
import net.badgersmc.nexus.paper.commands.PaperCommandScanner
import net.lumalyte.lg.interaction.commands.PartyCommand

/** Nexus validates every argument type during scanning, before the caller filters disabled roots. */
internal fun scanGuildCommandDefinitions(
    classLoader: ClassLoader = NexusClaimToolCommand::class.java.classLoader,
): List<PaperCommandDefinition> {
    registerClaimCommandArguments()
    registerGuildNameArgument()
    registerModerationPlayerNameArgument()
    // PartyCommand lives in the parent package; ClassGraph includes its Nexus subpackage.
    return PaperCommandScanner().scanCommands(PartyCommand::class.java.packageName, classLoader)
}
