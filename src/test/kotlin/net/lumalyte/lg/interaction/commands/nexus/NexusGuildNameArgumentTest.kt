package net.lumalyte.lg.interaction.commands.nexus

import com.mojang.brigadier.StringReader
import com.mojang.brigadier.arguments.StringArgumentType
import com.mojang.brigadier.exceptions.CommandSyntaxException
import io.papermc.paper.command.brigadier.argument.CustomArgumentType
import net.badgersmc.nexus.paper.commands.arguments.PaperArgumentResolvers
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs

class NexusGuildNameArgumentTest {
    private val argument = run {
        registerGuildNameArgument()
        checkNotNull(PaperArgumentResolvers.get(GuildNameToken::class)).argumentType()
    }

    @Test
    fun `raw punctuation and case survive without consuming the next parameter`() {
        for (name in listOf("O'Brien", "A&B", "'Brien", "East:Wing", "Iron-Wolves")) {
            val reader = StringReader("$name 2")
            assertEquals(name, (argument.parse(reader) as GuildNameToken).value)
            assertEquals(" 2", reader.remaining)
        }
    }

    @Test
    fun `Paper advertises a native quoted string and server accepts its punctuation spelling`() {
        val advertised = assertIs<CustomArgumentType<*, *>>(argument).nativeType
        assertIs<StringArgumentType>(advertised)
        val clientSpelling = StringArgumentType.escapeIfRequired("A&B")
        assertEquals("A&B", advertised.parse(StringReader(clientSpelling)))
        assertEquals("A&B", argument.parse(StringReader(clientSpelling)).value)
    }

    @Test
    fun `empty or compound quoted names cannot absorb subsequent arguments`() {
        for (input in listOf("", " ", "\"\" 2", "\"West Wing\" 2", "\"A&B\"tail 2")) {
            assertFailsWith<CommandSyntaxException> { argument.parse(StringReader(input)) }
        }
    }
}
