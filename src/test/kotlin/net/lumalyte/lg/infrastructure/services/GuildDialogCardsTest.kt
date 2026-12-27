package net.lumalyte.lg.infrastructure.services

import net.kyori.adventure.text.Component
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer
import org.junit.jupiter.api.Test
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val CARD_TEST_FONT = "lumaguilds:dialogs"
private const val CARD_TEST_CHARACTER = "\uE500"

internal class GuildDialogCardsTest {
    private val resolver = NexoGlyphResolver { id -> ResolvedNexoGlyph(CARD_TEST_CHARACTER, CARD_TEST_FONT, false, id) }

    @Test fun prestigeBoardRetainsTwoMeasuredLines() {
        val cards = assertNotNull(GuildDialogCards.resolve(resolver, "enthusia"))
        for (tier in 1..6) {
            val icon = Component.text((0xB024 + tier).toChar()).font(net.kyori.adventure.key.Key.key("nexo:default"))
            val name = if (tier == 1) "#1 Everlights " else "#2 WeOnTop "
            val card = assertNotNull(cards.renderColumns(
                listOf(Component.text(name).append(icon), Component.text("23 members · Prestige VI · Level 100")),
                listOf(Component.text("160"), Component.text("LEVEL"))))
            val text = PlainTextComponentSerializer.plainText().serialize(card)
            assertTrue(text.lines().size == 4 && text.count { it == '\uE500' } == 4)
            assertTrue(assertNotNull(GuildDialogText.rows(icon, 18)).single().second == 18)
        }
        assertNull(GuildDialogText.rows(Component.text("\uB025").font(net.kyori.adventure.key.Key.key("other:default")), 18))
    }

    @Test
    fun panelRetainsEverySummaryLine() {
        val cards = assertNotNull(GuildDialogCards.resolve(resolver, "enthusia"))
        val text =
            PlainTextComponentSerializer.plainText().serialize(
                assertNotNull(
                    cards.render(listOf(Component.text("Everlights"), Component.text("Joining fee: 100 coins"))),
                ),
            )
        assertTrue("Everlights" in text)
        assertTrue("Joining fee: 100 coins" in text)
        assertTrue(text.endsWith("\n\uE500"))
    }

    @Test
    fun partialCardsKeepPlainContent() {
        val partial = NexoGlyphResolver { id -> if (id.endsWith("card_line")) null else resolver.resolve(id) }
        val skin = assertNotNull(GuildDialogTheme(partial).resolve(net.lumalyte.lg.utils.GuiTheme.ENTHUSIA))
        assertNull(skin.card(listOf(Component.text("Still readable"))))
    }

    @Test
    fun rejectsInvalidCards() {
        for (glyph in listOf(
            ResolvedNexoGlyph(CARD_TEST_CHARACTER, "minecraft:default", false),
            ResolvedNexoGlyph(CARD_TEST_CHARACTER, CARD_TEST_FONT, true),
            ResolvedNexoGlyph(CARD_TEST_CHARACTER, CARD_TEST_FONT, false, "other"),
        )) assertNull(GuildDialogCards.resolve({ glyph }, "enthusia"))
    }
}
