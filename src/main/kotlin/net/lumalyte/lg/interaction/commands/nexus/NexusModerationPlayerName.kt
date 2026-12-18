package net.lumalyte.lg.interaction.commands.nexus

import com.mojang.brigadier.StringReader
import com.mojang.brigadier.arguments.ArgumentType
import com.mojang.brigadier.arguments.StringArgumentType
import com.mojang.brigadier.context.CommandContext
import com.mojang.brigadier.exceptions.CommandSyntaxException
import io.papermc.paper.command.brigadier.argument.CustomArgumentType
import net.badgersmc.nexus.paper.commands.arguments.PaperArgumentResolver
import net.badgersmc.nexus.paper.commands.arguments.PaperArgumentResolvers
import org.geysermc.floodgate.api.FloodgateApi

internal data class ModerationPlayerName(val value: String)

/** Java-only servers never require Floodgate to register or dispatch ordinary names. */
internal fun moderationPlayerPrefix(): String? = try {
    FloodgateApi.getInstance()?.playerPrefix
} catch (_: NoClassDefFoundError) {
    null
} catch (_: IllegalStateException) {
    null
}

private fun word(text: String) = text.isNotEmpty() && text.all(StringReader::isAllowedInUnquotedString)

/** Only widen the old word grammar for the exact configured prefix, followed by an ordinary word. */
internal fun isModerationName(text: String, prefix: () -> String?): Boolean {
    if (word(text)) return true
    if (text.isEmpty() || text.any { it.isWhitespace() || it.isISOControl() }) return false
    val actual = prefix()?.takeIf { it.isNotEmpty() } ?: return false
    return text.startsWith(actual) && word(text.substring(actual.length))
}

internal fun registerModerationPlayerNameArgument(prefix: () -> String? = ::moderationPlayerPrefix) {
    val oneToken = checkNotNull(PaperArgumentResolvers.get(GuildNameToken::class)).argumentType()
    PaperArgumentResolvers.register(object : PaperArgumentResolver<ModerationPlayerName> {
        override val type = ModerationPlayerName::class

        override fun argumentType(): ArgumentType<ModerationPlayerName> =
            object : CustomArgumentType<ModerationPlayerName, String> {
                override fun getNativeType(): ArgumentType<String> = StringArgumentType.string()

                override fun parse(reader: StringReader): ModerationPlayerName {
                    val start = reader.cursor
                    val quoted = reader.canRead() && reader.peek() == '"'
                    val value = oneToken.parse(reader).value
                    if ((quoted && word(value)) || !isModerationName(value, prefix)) {
                        reader.cursor = start
                        throw CommandSyntaxException.BUILT_IN_EXCEPTIONS.dispatcherUnknownArgument().createWithContext(reader)
                    }
                    return ModerationPlayerName(value)
                }
            }

        override fun extract(context: CommandContext<*>, name: String): ModerationPlayerName =
            context.getArgument(name, ModerationPlayerName::class.java)
    })
}
