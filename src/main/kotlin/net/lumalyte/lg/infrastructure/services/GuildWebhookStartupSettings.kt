package net.lumalyte.lg.infrastructure.services

/** Selects the existing environment mode or the explicit single-server config mode, never both. */
internal class GuildWebhookStartupSettings private constructor(
    val setup: Boolean,
    val delivery: Boolean,
    val classifierOwner: String?,
    val key: String?,
) {
    companion object {
        fun resolve(
            environment: (String) -> String?,
            localConfigEnabled: Boolean,
            localKey: () -> String?,
        ): GuildWebhookStartupSettings {
            val setup = environment("LUMAGUILDS_WEBHOOK_SETUP_PREVIEW")
            val delivery = environment("LUMAGUILDS_WEBHOOK_DELIVERY_ENABLED")
            val classifier = environment("LUMAGUILDS_WEBHOOK_CLASSIFIER_OWNER")
            val externalKey = environment("LUMAGUILDS_WEBHOOK_KEY")
            if (listOf(setup, delivery, classifier, externalKey).any { it != null }) {
                return GuildWebhookStartupSettings(setup == "true", delivery == "true", classifier, externalKey)
            }
            if (!localConfigEnabled) return GuildWebhookStartupSettings(false, false, null, null)
            return GuildWebhookStartupSettings(true, true, "EnthusiaStaff", localKey())
        }
    }
}
