package net.lumalyte.lg.interaction.commands.nexus

import com.mojang.brigadier.StringReader
import com.mojang.brigadier.arguments.ArgumentType
import com.mojang.brigadier.arguments.StringArgumentType
import com.mojang.brigadier.context.CommandContext
import com.mojang.brigadier.exceptions.CommandSyntaxException
import io.papermc.paper.command.brigadier.argument.CustomArgumentType
import net.badgersmc.nexus.paper.commands.arguments.PaperArgumentResolver
import net.badgersmc.nexus.paper.commands.arguments.PaperArgumentResolvers

/** One legacy name token. The guild and home handlers still own name validation. */
internal data class GuildNameToken(val value: String)

/** An existing home may have a space in its saved name. Only rename's source token permits quotes around it. */
internal data class GuildHomeRenameSource(val value: String)

internal fun registerGuildNameArgument() {
    PaperArgumentResolvers.register(nameResolver(GuildNameToken::class, false, ::GuildNameToken))
    PaperArgumentResolvers.register(nameResolver(GuildHomeRenameSource::class, true, ::GuildHomeRenameSource))
}

private fun <T : Any> nameResolver(
    tokenType: kotlin.reflect.KClass<T>,
    allowQuotedSpaces: Boolean,
    wrap: (String) -> T,
): PaperArgumentResolver<T> = object : PaperArgumentResolver<T> {
    override val type = tokenType

    override fun argumentType(): ArgumentType<T> = object : CustomArgumentType<T, String> {
        override fun getNativeType(): ArgumentType<String> = StringArgumentType.string()

        override fun parse(reader: StringReader): T {
            val start = reader.cursor
            val value = if (reader.canRead() && reader.peek() == '"') {
                // A client may use the native quoted spelling for punctuation. An initial
                // apostrophe, on the other hand, is part of a valid literal guild name.
                reader.readQuotedString()
            } else {
                while (reader.canRead() && !reader.peek().isWhitespace()) reader.skip()
                reader.string.substring(start, reader.cursor)
            }
            if (value.isEmpty() || (!allowQuotedSpaces && value.any { it.isWhitespace() }) ||
                (reader.canRead() && !reader.peek().isWhitespace())
            ) {
                reader.cursor = start
                throw CommandSyntaxException.BUILT_IN_EXCEPTIONS.dispatcherUnknownArgument().createWithContext(reader)
            }
            return wrap(value)
        }
    }

    override fun extract(context: CommandContext<*>, name: String): T =
        context.getArgument(name, tokenType.java)
}
