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

internal fun registerGuildNameArgument() {
    PaperArgumentResolvers.register(object : PaperArgumentResolver<GuildNameToken> {
        override val type = GuildNameToken::class

        override fun argumentType(): ArgumentType<GuildNameToken> = object : CustomArgumentType<GuildNameToken, String> {
            override fun getNativeType(): ArgumentType<String> = StringArgumentType.string()

            override fun parse(reader: StringReader): GuildNameToken {
                val start = reader.cursor
                val value = if (reader.canRead() && reader.peek() == '"') {
                    // A client may use the native quoted spelling for punctuation. An initial
                    // apostrophe, on the other hand, is part of a valid literal guild name.
                    reader.readQuotedString()
                } else {
                    while (reader.canRead() && !reader.peek().isWhitespace()) reader.skip()
                    reader.string.substring(start, reader.cursor)
                }
                if (value.isEmpty() || value.any { it.isWhitespace() } ||
                    (reader.canRead() && !reader.peek().isWhitespace())
                ) {
                    reader.cursor = start
                    throw CommandSyntaxException.BUILT_IN_EXCEPTIONS.dispatcherUnknownArgument().createWithContext(reader)
                }
                return GuildNameToken(value)
            }
        }

        override fun extract(context: CommandContext<*>, name: String): GuildNameToken =
            context.getArgument(name, GuildNameToken::class.java)
    })
}
