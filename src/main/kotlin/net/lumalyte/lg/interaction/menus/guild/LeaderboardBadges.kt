package net.lumalyte.lg.interaction.menus.guild

import net.kyori.adventure.text.Component
import net.kyori.adventure.text.minimessage.MiniMessage
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer
import net.lumalyte.lg.infrastructure.placeholders.PrestigePlaceholder
import net.lumalyte.lg.utils.ColorCodeUtils
import net.lumalyte.lg.interaction.menus.MenuServices

/** Resolve only the badges on the current page. The numeric tier remains readable without a pack. */
internal class LeaderboardBadges(
    private val badges: List<String>,
    private val font: (Char) -> String?,
) {
    private fun icon(tier: Int, java: Boolean): Component? {
        val raw = PrestigePlaceholder.badge(tier, badges).takeIf { it.isNotBlank() } ?: return null
        val text = ColorCodeUtils.toMiniMessage(raw)
        val styled = if (java) PrestigePlaceholder.withFonts(text, font) else text
        return MiniMessage.miniMessage().deserialize("<!italic><white>$styled</white>")
    }

    fun javaName(name: Component, tier: Int): Component =
        icon(tier, true)?.let { name.append(Component.space()).append(it) } ?: name

    fun bedrockName(name: String, tier: Int): String =
        icon(tier, false)?.let { name + " " + PlainTextComponentSerializer.plainText().serialize(it) } ?: name

    companion object {
        fun forPage(snapshot: GuildLeaderboardSnapshot, services: MenuServices?): LeaderboardBadges {
            val badges = if (services == null || snapshot.rows.none { it.prestige > 0 }) emptyList() else runCatching {
                services.configService.value.loadConfig().progression.prestige.badges
            }.getOrNull().orEmpty()
            return LeaderboardBadges(badges) { c -> runCatching { services?.nexoEmojiService?.value?.glyphFont(c) }.getOrNull() }
        }
    }
}
