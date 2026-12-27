package net.lumalyte.lg.di.runtime

import java.lang.reflect.Modifier
import net.lumalyte.lg.LumaGuilds
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

internal class GuildEmojiCatalogPublicationTest {
    @Test
    fun `reload publishes the catalog to placeholder and glyph readers`() {
        val field = LumaGuilds::class.java.getDeclaredField("guildEmojiCatalog")
        assertTrue(Modifier.isVolatile(field.modifiers), "The replaced catalog must be visible to concurrent readers")
    }
}
