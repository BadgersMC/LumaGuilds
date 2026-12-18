package net.lumalyte.lg.infrastructure.services

/** Discord shows the visible line, not Minecraft font glyphs, hover text or click targets. */
internal object GuildWebhookChatText {
    private val minecraftColor = Regex("(?i)\\u00a7[0-9A-FK-ORX]")
    private val decorative = Regex("[\\p{Co}\\u200B\\u200E\\u200F\\u202A-\\u202E\\u2066-\\u2069\\uFEFF]")
    private val horizontalSpace = Regex("[\\p{Zs}\\t]+")
    private val lineBreaks = Regex("[\\r\\n\\u2028\\u2029]+")
    private val remainingControls = Regex("\\p{Cc}")
    private val markdown = Regex("[\\\\`*_~|\\[\\]<>]")

    fun fromEcho(plain: String): String = plain
        .replace(minecraftColor, "")
        .replace(decorative, "")
        .replace(lineBreaks, " ")
        .replace(horizontalSpace, " ")
        .replace(remainingControls, "")
        .trim()
        .replace(markdown) { "\\" + it.value }
}
