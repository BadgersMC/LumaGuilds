package net.lumalyte.lg.interaction.menus

import com.github.stefvanschie.inventoryframework.gui.GuiItem
import com.github.stefvanschie.inventoryframework.gui.type.ChestGui
import io.papermc.paper.datacomponent.DataComponentTypes
import io.papermc.paper.datacomponent.item.ResolvableProfile
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.format.NamedTextColor.*
import net.lumalyte.lg.application.persistence.MembershipHistoryRepository
import net.lumalyte.lg.application.services.*
import net.lumalyte.lg.domain.entities.*
import net.lumalyte.lg.interaction.listeners.ChatInputHandler
import net.lumalyte.lg.interaction.listeners.ChatInputListener
import net.lumalyte.lg.interaction.menus.bedrock.BaseBedrockMenu
import net.lumalyte.lg.utils.MenuTitleBuilder
import net.lumalyte.lg.utils.inventoryframework.StaticPane
import net.lumalyte.lg.utils.inventoryframework.addPane
import net.lumalyte.lg.utils.lore
import net.lumalyte.lg.utils.name
import org.bukkit.Bukkit
import org.bukkit.Material
import org.bukkit.entity.Player
import org.bukkit.inventory.ItemStack
import org.bukkit.plugin.Plugin
import org.geysermc.cumulus.form.*
import java.time.Instant
import java.util.UUID

/** Both renderers use the same actions and recheck access after every input. */
internal class LifetimeRosterMenu(
    private val nav: MenuNavigator, private val viewer: Player,
    private val guild: Guild, private var page: Int, private val bedrock: Boolean,
    private val services: MenuServices,
    private val factory: MenuFactory,
) : Menu {
    private val members: MemberService by services.memberService
    private val history: MembershipHistoryRepository by services.membershipHistory
    private val bans: GuildBanService by services.guildBanService
    private val input: ChatInputListener by services.chatInputListener
    private val plugin: Plugin by services.plugin
    private var filter = RosterFilter.ALL
    private var sort = RosterOrder.NEWEST
    private var query = ""
    private var revision = 0
    private val names = mutableMapOf<UUID, String>()
    private fun name(id: UUID) = names.getOrPut(id) { Bukkit.getOfflinePlayer(id).name ?: id.toString() }
    private fun member() = viewer.isOnline && members.getMember(viewer.uniqueId, guild.id) != null
    private fun manager() = member() && members.hasPermission(viewer.uniqueId, guild.id, RankPermission.MANAGE_MEMBERS)
    private fun canUnban() = manager() && viewer.hasPermission("lumaguilds.guild.ban")
    private fun label(value: Enum<*>) = value.name.lowercase().replaceFirstChar { it.uppercaseChar() }
    private fun date(time: Instant) = time.toString().take(10)
    private fun visitStatus(row: MembershipHistory) = row.departureReason?.let(::label) ?:
        if (row.isOpen && members.getMember(row.playerId, guild.id) != null) "Active" else "Unknown"
    private fun players() = RosterIndex.players(history.getByGuild(guild.id),
        members.getGuildMembers(guild.id).map { it.playerId }.toSet(),
        bans.bans(guild.id).map { it.playerId }.toSet(), Instant.now(), ::name)

    private data class Button(val slot: Int, val material: Material, val title: String,
                              val info: List<String> = emptyList(), val head: UUID? = null,
                              val action: (() -> Unit)? = null)

    override fun open() {
        if (!member()) return viewer.closeInventory()
        val list = RosterIndex.select(players(), filter, query, sort)
        page = page.coerceIn(0, (list.size - 1).coerceAtLeast(0) / 45)
        val buttons = list.drop(page * 45).take(45).mapIndexed { slot, p ->
            Button(slot, Material.PLAYER_HEAD, p.name, listOf(
                label(p.status) + " • " + p.visits.size + " membership(s)",
                "First joined " + date(p.first.joinedAt), "Last joined " + date(p.last.joinedAt),
                "Click for history"), p.id) { detail(p.id) }
        }.toMutableList()
        if (list.isEmpty()) buttons += Button(22, Material.PAPER, "No matches", listOf("Try another filter or clear search."))
        buttons += Button(46, Material.COMPASS, "Search", listOf(query.ifEmpty { "Enter a username" })) {
            prompt("Search username", ::open) { query = it.trim(); page = 0; open() }
        }
        buttons += Button(47, Material.HOPPER, "Filter • " + label(filter)) {
            filter = RosterFilter.entries[(filter.ordinal + 1) % RosterFilter.entries.size]; page = 0; open()
        }
        buttons += Button(48, Material.CLOCK, "Sort • " + label(sort)) {
            sort = RosterOrder.entries[(sort.ordinal + 1) % RosterOrder.entries.size]; page = 0; open()
        }
        buttons += Button(50, Material.MILK_BUCKET, "Clear filters") {
            query = ""; filter = RosterFilter.ALL; sort = RosterOrder.NEWEST; page = 0; open()
        }
        buttons += Button(51, Material.BOOK, "Roster • " + list.size,
            listOf(guild.name, "Page " + (page + 1) + " of " + maxOf(1, (list.size + 44) / 45), "Dates in UTC"))
        show("Lifetime roster", buttons, page, list.size, { page = it; open() }, nav::goBack)
    }

    private fun detail(id: UUID, offset: Int = 0) {
        if (!member()) return viewer.closeInventory()
        val p = players().firstOrNull { it.id == id } ?: return open()
        val manage = manager()
        val buttons = mutableListOf<Button>()
        val total = p.total.toDays().toString() + "d " + p.total.toHoursPart() + "h " + p.total.toMinutesPart() + "m"
        buttons += Button(4, Material.PLAYER_HEAD, p.name, listOf(
            "Status • " + label(p.status), "First joined " + date(p.first.joinedAt),
            "Last joined " + date(p.last.joinedAt), "Memberships • " + p.visits.size,
            "Total time • " + total), id)
        p.visits.drop(offset * 36).take(36).forEachIndexed { index, row ->
            val disciplinary = row.departureReason in setOf(DepartureReason.BANNED, DepartureReason.KICKED)
            val info = buildList {
                add("Joined " + date(row.joinedAt))
                row.departedAt?.let { add("Departed " + date(it)) }
                if (manage && disciplinary) {
                    add("Removed by " + (history.removedBy(guild.id, row.id)?.let(::name) ?: "Unknown"))
                    add("Click to review or add notes")
                }
            }
            val icon = when (row.departureReason) {
                DepartureReason.BANNED -> Material.BARRIER
                DepartureReason.KICKED -> Material.RED_DYE
                DepartureReason.LEFT -> Material.OAK_DOOR
                else -> if (row.isOpen) Material.LIME_DYE else Material.GRAY_DYE
            }
            buttons += Button(index + 9, icon, visitStatus(row) + " • " + date(row.joinedAt), info,
                action = if (manage && disciplinary) ({ notes(row, offset) }) else null)
        }
        if (canUnban()) bans.bans(guild.id).firstOrNull { it.playerId == id }?.let { ban ->
            buttons += Button(51, Material.TRIPWIRE_HOOK, "Review ban",
                listOf("Banned by " + name(ban.bannedBy), date(ban.bannedAt))) { confirm(ban, offset) }
        }
        show("Member history", buttons, offset, p.visits.size, { detail(id, it) }, ::open, 36)
    }

    private fun notes(row: MembershipHistory, parent: Int, offset: Int = 0) {
        if (!manager()) return open()
        val list = history.notes(guild.id, row.id).asReversed()
        val buttons = list.drop(offset * 45).take(45).mapIndexed { index, note ->
            Button(index, Material.PAPER, name(note.author) + " • " + date(note.createdAt),
                note.text.chunked(32))
        }.toMutableList()
        buttons += Button(50, Material.WRITABLE_BOOK, "Add private note",
            listOf(name(row.playerId), visitStatus(row), "Visible to member managers")) {
            if (manager()) prompt("Note for " + name(row.playerId), { notes(row, parent, offset) }) {
                if (manager() && !history.note(guild.id, row.id, viewer.uniqueId, it.trim()))
                    viewer.sendMessage("Note not saved. Enter 1–180 plain text characters.")
                notes(row, parent)
            }
        }
        show("Private notes", buttons, offset, list.size, { notes(row, parent, it) }, { detail(row.playerId, parent) })
    }

    private fun confirm(ban: GuildBan, parent: Int) {
        if (!canUnban()) return open()
        val back = { detail(ban.playerId, parent) }
        show("Confirm unban", listOf(
            Button(20, Material.LIME_CONCRETE, "Unban " + name(ban.playerId),
                listOf("They can join again.", "History and notes are kept.")) {
                if (canUnban() && ban in bans.bans(guild.id)) {
                    val ok = bans.unban(viewer.uniqueId, guild.id, ban.playerId) == UnbanResult.UNBANNED
                    viewer.sendMessage(if (ok) "Ban removed." else "Could not remove this ban.")
                } else viewer.sendMessage("Permission or ban changed. Please review again.")
                back()
            }, Button(24, Material.RED_CONCRETE, "Cancel", action = back)
        ), 0, 2, {}, back)
    }

    private fun guarded(action: () -> Unit): () -> Unit {
        val token = nav.currentNavigationToken()
        val version = revision
        return {
            Bukkit.getScheduler().runTask(plugin, Runnable {
                if (version == revision && nav.isNavigationCurrent(token) && member()) {
                    revision++
                    action()
                }
            })
            Unit
        }
    }

    private fun prompt(title: String, back: () -> Unit, submit: (String) -> Unit) {
        val cancel = guarded(back)
        val token = nav.currentNavigationToken()
        val version = revision
        fun accept(value: String) {
            if (version == revision && nav.isNavigationCurrent(token) && member()) {
                revision++
                submit(value)
            }
        }
        if (bedrock) {
            form { CustomForm.builder().title(title).input(title, "Type here")
                .validResultHandler { response ->
                    val text = response.asInput(0).orEmpty()
                    Bukkit.getScheduler().runTask(plugin, Runnable { accept(text) })
                }.closedOrInvalidResultHandler { _, _ -> cancel() }.build() }
        } else {
            viewer.closeInventory()
            input.startInputMode(viewer, object : ChatInputHandler {
                override fun onChatInput(player: Player, input: String) = accept(input)
                override fun onCancel(player: Player) = cancel()
            })
            viewer.sendMessage(Component.text(title + " • Type in chat or enter cancel.", YELLOW))
        }
    }

    private fun form(build: () -> Form) {
        object : BaseBedrockMenu(nav, viewer, plugin.logger, factory.requiredBedrockDependencies()) {
            override fun getForm() = build()
            override fun handleResponse(player: Player, response: Any?) = Unit
        }.open()
    }

    private fun show(title: String, items: List<Button>, current: Int, count: Int, turn: (Int) -> Unit,
                     back: () -> Unit, size: Int = 45) {
        revision++
        val buttons = items.toMutableList()
        if (current > 0) buttons += Button(45, Material.ARROW, "Previous page") { turn(current - 1) }
        buttons += Button(49, Material.OAK_DOOR, "Back", action = back)
        if ((current + 1) * size < count) buttons += Button(53, Material.ARROW, "Next page") { turn(current + 1) }
        if (bedrock) {
            val cancel = guarded(back)
            val actions = buttons.mapNotNull { it.action?.let(::guarded) }
            form {
                val builder = SimpleForm.builder().title(title)
                builder.content(buttons.filter { it.action == null || (size == 36 && it.slot in 9..44) }.joinToString("\n\n") {
                    (listOf(it.title) + it.info).joinToString("\n")
                })
                buttons.filter { it.action != null }.forEach {
                    builder.button((listOf(it.title) + it.info.take(1)).joinToString("\n"))
                }
                builder.validResultHandler { result -> actions.getOrNull(result.clickedButtonId())?.invoke() }
                    .closedOrInvalidResultHandler { _, _ -> cancel() }.build()
            }
            return
        }
        val gui = ChestGui(6, MenuTitleBuilder.build(guild.guiTheme, 6, title))
        gui.setOnTopClick { it.isCancelled = true }
        gui.setOnBottomClick { it.isCancelled = true }
        val pane = StaticPane(0, 0, 9, 6)
        buttons.forEach { item ->
            val stack = ItemStack.of(item.material)
            item.head?.let { stack.setData(DataComponentTypes.PROFILE, ResolvableProfile.resolvableProfile().uuid(it).build()) }
            stack.name(Component.text(item.title, if (item.head != null) AQUA else GOLD))
            stack.lore(item.info.map { Component.text(it, GRAY) })
            val action = item.action?.let(::guarded)
            pane.addItem(GuiItem(stack) { action?.invoke() }, item.slot % 9, item.slot / 9)
        }
        gui.addPane(pane)
        gui.show(viewer)
    }
}
