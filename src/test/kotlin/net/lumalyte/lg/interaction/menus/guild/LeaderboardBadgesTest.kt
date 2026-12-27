package net.lumalyte.lg.interaction.menus.guild

import net.kyori.adventure.text.Component
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class LeaderboardBadgesTest {
    private val badges = LeaderboardBadges(listOf("", "&f뀥", "&f뀦")) { if (it in '뀥'..'뀪') "test:prestige" else null }
    private val name = Component.text("#1 WOT")

    @Test fun javaUsesTheConfiguredTierAndFont() {
        val label = badges.javaName(name, 2)
        assertEquals("#1 WOT 뀦", PlainTextComponentSerializer.plainText().serialize(label))
        assertTrue(label.toString().contains("test:prestige"))
    }

    @Test fun bedrockUsesTheTierGlyphWithoutJavaMarkup() {
        assertEquals("#1 WOT 뀥", badges.bedrockName("#1 WOT", 1))
    }

    @Test fun noBadgeLeavesTheNameAlone() {
        for (tier in listOf(0, 8)) {
            assertEquals(name, badges.javaName(name, tier))
            assertEquals("WOT", badges.bedrockName("WOT", tier))
        }
    }
}
