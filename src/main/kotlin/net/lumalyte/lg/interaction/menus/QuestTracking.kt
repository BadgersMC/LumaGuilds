package net.lumalyte.lg.interaction.menus

import net.badgersmc.nexus.i18n.LangService
import net.kyori.adventure.bossbar.BossBar
import net.lumalyte.lg.application.services.MemberService
import net.lumalyte.lg.application.services.QuestPin
import net.lumalyte.lg.application.services.QuestService
import net.lumalyte.lg.application.services.activeFor
import net.lumalyte.lg.domain.entities.WeeklyQuestSet
import net.lumalyte.lg.utils.QuestDisplayFormatter
import org.bukkit.entity.Player
import org.bukkit.event.EventHandler
import org.bukkit.event.Listener
import org.bukkit.event.player.PlayerQuitEvent
import org.bukkit.plugin.Plugin
import java.time.Instant
import java.util.UUID

private const val BAR_TICKS = 10L
private const val WEEK_CHECK_INTERVAL = 10
private const val QUEST_PERMISSION = "lumaguilds.guild.quests"

internal fun QuestService.toggleQuestPin(
    player: Player,
    pin: QuestPin,
    members: MemberService,
    lang: LangService,
) {
    val id = player.uniqueId
    if (!player.isOnline) {
        return
    }
    when {
        pins.selected(id) == pin -> {
            pins.remove(id)
            player.sendMessage(lang.msg("guild_tracking.unpinned"))
        }
        !player.hasPermission(QUEST_PERMISSION) || members.getMember(id, pin.guildId) == null ->
            player.sendMessage(lang.msg("menu.quests.feedback.not_member"))
        activeQuestSet()?.activeFor(pin, Instant.now()) != true ->
            player.sendMessage(lang.msg("menu.quests.feedback.no_quests"))
        else -> {
            pins.select(id, pin) { progressFor(pin.guildId, pin.questId) }
            player.sendMessage(lang.msg("guild_tracking.pinned"))
        }
    }
}

/** A single refresh loop, with no SQL for idle servers and no per-player progress polling. */
internal class QuestBossBars(
    private val plugin: Plugin,
    private val quests: QuestService,
    private val members: MemberService,
    private val lang: LangService,
) : Listener {
    private val pins = quests.pins

    private data class Display(
        val bar: BossBar,
        val pin: QuestPin,
        val count: Long,
    )

    private fun Display.matches(
        selection: QuestPin,
        value: Long,
    ) = pin == selection && count == value

    private val bars = mutableMapOf<UUID, Display>()
    private var week: WeeklyQuestSet? = null
    private var refreshIn = 0

    fun start() {
        plugin.server.pluginManager.registerEvents(this, plugin)
        plugin.server.scheduler.runTaskTimer(plugin, Runnable { refresh() }, BAR_TICKS, BAR_TICKS)
    }

    @EventHandler
    fun quit(event: PlayerQuitEvent) = clear(event.player.uniqueId)

    private fun clear(id: UUID) {
        pins.remove(id)
        bars.remove(id)?.bar?.let { plugin.server.getPlayer(id)?.hideBossBar(it) }
    }

    fun close() {
        (bars.keys + pins.viewers()).forEach(::clear)
    }

    internal fun refresh() {
        bars.keys.filter { pins.selected(it) == null }.forEach(::clear)
        val viewers = pins.viewers()
        if (viewers.isEmpty()) {
            refreshIn = 0
            return
        }
        val now = Instant.now()
        if (refreshIn-- <= 0 || viewers.any { !isCurrent(it, now) }) {
            week = quests.activeQuestSet()
            refreshIn = WEEK_CHECK_INTERVAL - 1
        }
        viewers.forEach { refreshPlayer(it, now) }
    }

    private fun isCurrent(
        id: UUID,
        now: Instant,
    ): Boolean {
        val pin = pins.selected(id) ?: return false
        return week?.activeFor(pin, now) == true
    }

    private fun refreshPlayer(
        id: UUID,
        now: Instant,
    ) {
        val pin = pins.selected(id) ?: return
        val player = plugin.server.getPlayer(id)
        if (player == null || !isCurrent(id, now) || !eligible(player, pin)) {
            clear(id)
        } else {
            val count = pins.count(pin)
            val previous = bars[id]
            if (previous?.matches(pin, count) != true) {
                render(player, pin, count, previous?.bar)
            }
        }
    }

    private fun eligible(
        player: Player,
        pin: QuestPin,
    ) = player.hasPermission(QUEST_PERMISSION) && members.getMember(player.uniqueId, pin.guildId) != null

    private fun render(
        player: Player,
        pin: QuestPin,
        count: Long,
        existing: BossBar?,
    ) {
        val active = week ?: return
        val quest = active.quests.first { it.id == pin.questId }
        val goal = quest.targetCount.coerceAtLeast(1L)
        val fill = (count.toDouble() / goal).coerceIn(0.0, 1.0).toFloat()
        val color = if (count >= goal) BossBar.Color.GREEN else BossBar.Color.YELLOW
        val label = QuestDisplayFormatter.name(quest)
        val name = lang.msg("guild_tracking.bar", "quest" to label, "count" to count, "goal" to goal)
        val bar =
            existing?.name(name)?.progress(fill)?.color(color)
                ?: BossBar.bossBar(name, fill, color, BossBar.Overlay.PROGRESS).also { player.showBossBar(it) }
        bars[player.uniqueId] = Display(bar, pin, count)
    }
}
