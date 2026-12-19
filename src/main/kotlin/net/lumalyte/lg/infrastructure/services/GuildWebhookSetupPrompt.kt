package net.lumalyte.lg.infrastructure.services

import net.kyori.adventure.text.Component
import net.kyori.adventure.text.format.TextColor
import org.bukkit.Bukkit
import org.bukkit.entity.Player
import org.bukkit.plugin.Plugin
import org.geysermc.cumulus.form.CustomForm
import org.geysermc.floodgate.api.FloodgateApi

/**
 * Credential entry with no command, sign, book, or chat fallback. A form is blank every time:
 * it never returns the current token to the client. This surface does not write to storage or Discord.
 */
internal class GuildWebhookSetupPrompt(
    private val plugin: Plugin,
    private val isBedrock: (Player) -> Boolean,
    private val gate: GuildWebhookEnrollmentGate,
) {
    fun open(
        player: Player,
        ticket: GuildWebhookEnrollmentGate.Ticket,
        acceptOnWorker: (GuildWebhookEnrollmentGate.Ticket, String) -> Unit,
    ): Boolean {
        val scope = ticket.scope
        if (!player.isOnline || player.uniqueId != scope.owner || !gate.isCurrent(ticket)) return false
        val title = when (scope.stream) {
            GuildWebhookStream.ACTIVITY -> "Guild activity"
            GuildWebhookStream.GUILD_CHAT -> "Guild chat"
            GuildWebhookStream.MODERATOR_CHAT -> "Guild moderator chat"
            GuildWebhookStream.ADMIN_CHAT -> "Guild admin chat"
            GuildWebhookStream.ALLY_CHAT -> "Ally chat"
        }
        val instruction = when (scope.stream) {
            GuildWebhookStream.MODERATOR_CHAT, GuildWebhookStream.ADMIN_CHAT ->
                "Use a restricted Discord channel. Anyone who can read it can see these messages."
            GuildWebhookStream.ALLY_CHAT ->
                "Ally messages are shared only when all guilds in the audience opt in."
            else -> "Messages in this stream will be copied to the selected Discord channel."
        }
        fun cancel() = gate.cancel(ticket, player.uniqueId)
        fun submit(raw: String) {
            if (player.isOnline && raw.length <= 300 && gate.isCurrent(ticket)) acceptOnWorker(ticket, raw) else cancel()
        }
        if (isBedrock(player)) {
            val form = CustomForm.builder().title(title)
                .input("Discord webhook URL", "Paste it here only")
                .toggle(instruction + " I agree to mirror this stream.", false)
                .validResultHandler { response ->
                    val input = response.asInput(0).orEmpty()
                    if (!response.asToggle(1)) { cancel(); return@validResultHandler }
                    Bukkit.getScheduler().runTask(plugin, Runnable { submit(input) })
                }
                .closedOrInvalidResultHandler { _, _ -> cancel() }
                .build()
            return FloodgateApi.getInstance().sendForm(player.uniqueId, form).also { if (!it) cancel() }
        }
        if (RecruitmentPresentation.supportsDialog(player)) {
            player.sendMessage(Component.text(instruction, TextColor.color(0xFFF6E0)))
            RecruitmentPresentation.input(
                player,
                RecruitmentTextInput("$title: Discord webhook URL", "", "Confirm and save webhook", "Cancel"),
                RecruitmentInputActions({ player.isOnline && gate.isCurrent(ticket) }, ::submit, ::cancel),
            )
            return true
        }
        cancel()
        return false
    }
}
