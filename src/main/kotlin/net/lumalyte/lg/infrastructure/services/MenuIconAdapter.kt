package net.lumalyte.lg.infrastructure.services

import com.github.retrooper.packetevents.PacketEvents
import com.github.retrooper.packetevents.event.PacketListenerAbstract
import com.github.retrooper.packetevents.event.PacketListenerPriority
import com.github.retrooper.packetevents.event.PacketSendEvent
import com.github.retrooper.packetevents.protocol.component.ComponentTypes
import com.github.retrooper.packetevents.protocol.packettype.PacketType
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerSetSlot
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerWindowItems
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerOpenWindow
import io.github.retrooper.packetevents.util.SpigotConversionUtil
import net.kyori.adventure.text.Component
import net.lumalyte.lg.utils.NexoItemProvider
import org.bukkit.inventory.ItemStack
import net.lumalyte.lg.application.services.GuildService
import net.lumalyte.lg.application.services.PlatformDetectionService
import net.lumalyte.lg.config.BedrockConfig
import net.lumalyte.lg.utils.BedrockIcons
import net.lumalyte.lg.utils.GuiTheme
import net.lumalyte.lg.utils.MenuTitleGlyphs
import org.bukkit.entity.Player
import org.bukkit.event.EventHandler
import org.bukkit.event.EventPriority
import org.bukkit.event.Listener
import org.bukkit.event.inventory.InventoryOpenEvent
import org.bukkit.event.player.PlayerJoinEvent
import org.bukkit.event.player.PlayerQuitEvent
import org.bukkit.event.server.PluginEnableEvent
import org.bukkit.plugin.Plugin
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import com.github.retrooper.packetevents.protocol.item.ItemStack as PacketItemStack

/**
 * Sends vanilla items in place of the custom Nexo menu icons to players who should not see them:
 *  - members of guilds that picked the Vanilla menu style ([GuiTheme.VANILLA]);
 *  - Bedrock players, only when `bedrock.java_menu_vanilla_icons` is on (off by default, because
 *    Geyser custom-item mappings can already draw the lg_ icons for them). With
 *    `bedrock.java_menu_plain_titles` on, their themed titles also drop the font-glyph background.
 *
 * Only what those players are *sent* changes. Server-side items, click handling and what everyone
 * else sees stay exactly as they are. Icons are swapped at packet level so InventoryFramework
 * refreshes are covered too. The decision is refreshed every time a player opens an inventory, so
 * a guild switching style takes effect on the next menu that opens.
 */
@Suppress("LongParameterList", "TooManyFunctions") // Test seams for Bukkit, packetevents and Nexo.
internal class MenuIconAdapter(
    private val plugin: Plugin,
    private val platform: PlatformDetectionService,
    private val guildService: GuildService,
    private val bedrockConfig: () -> BedrockConfig,
    packetEventsReady: (() -> Boolean)? = null,
    hookPacketEvents: ((MenuIconAdapter) -> Unit)? = null,
    private val glyphLookup: (String) -> Component? = ::nexoGlyph,
    private val variantLookup: (String) -> ItemStack? = NexoItemProvider::getItemStack,
    private val unhookPacketEvents: (MenuIconAdapter) -> Unit = { PacketEvents.getAPI().eventManager.unregisterListener(it) },
) : PacketListenerAbstract(PacketListenerPriority.HIGHEST), Listener {
    private val bedrockPlayers: MutableSet<UUID> = ConcurrentHashMap.newKeySet()
    private val vanillaStylePlayers: MutableSet<UUID> = ConcurrentHashMap.newKeySet()
    // Read on the main thread in refresh(); the packet thread only reads these flags.
    @Volatile private var bedrockVanillaIcons = false

    @Volatile private var bedrockPlainTitles = false

    private val packetEventsUp: () -> Boolean = packetEventsReady ?: ::defaultPacketEventsReady
    private val hook: (MenuIconAdapter) -> Unit =
        hookPacketEvents ?: { PacketEvents.getAPI().eventManager.registerListener(it) }

    @Volatile private var hooked = false

    fun close() {
        if (hooked) {
            unhookPacketEvents(this)
            hooked = false
        }
    }

    // Published on the Bukkit thread; packet callbacks never call Nexo or Bukkit services.
    @Volatile private var titleGlyphs: Map<String, Component> = emptyMap()
    private val titleDiagnostics = AtomicInteger(4)

    /** Registers the Bukkit listeners and hooks the packet listener once packetevents is up. */
    fun register() {
        plugin.server.pluginManager.registerEvents(this, plugin)
        plugin.server.onlinePlayers.forEach(::refresh)
        // packetevents can enable after LumaGuilds even with the softdepend (seen on SMP Test),
        // so hook now if it is up, otherwise when it enables (onPluginEnable).
        if (!tryHook()) {
            runCatching { plugin.logger.info("Menu icon adapter waiting for packetevents to enable") }
        }
    }

    /** Hooks the packet listener when packetevents enables after LumaGuilds. */
    @EventHandler(priority = EventPriority.MONITOR)
    fun onPluginEnable(event: PluginEnableEvent) = pluginEnabled(event.plugin.name)

    /** Hooks the packet listener if the plugin called [name] is packetevents. */
    fun pluginEnabled(name: String) {
        if (name.equals("packetevents", ignoreCase = true)) tryHook()
    }

    private fun tryHook(): Boolean {
        if (!hooked && runCatching { packetEventsUp() }.getOrDefault(false)) {
            hook(this)
            hooked = true
            runCatching {
                plugin.logger.info(
                    "Menu icon adapter active (vanilla icons for Vanilla-style guilds; " +
                        "Bedrock per bedrock.java_menu_* settings)",
                )
            }
        }
        return hooked
    }

    /** Re-evaluates whether [player] should be sent vanilla icons. Main thread. */
    fun refresh(player: Player) {
        runCatching { bedrockConfig() }.getOrNull()?.let {
            bedrockVanillaIcons = it.javaMenuVanillaIcons
            bedrockPlainTitles = it.javaMenuPlainTitles
        }
        val id = player.uniqueId
        val bedrock = runCatching { platform.isBedrockPlayer(player) }.getOrDefault(false)
        if (bedrock) bedrockPlayers.add(id) else bedrockPlayers.remove(id)
        val themes = runCatching { guildService.getPlayerGuilds(id).map { it.guiTheme } }.getOrDefault(emptyList())
        val vanillaStyle = themes.any { it == GuiTheme.VANILLA }
        if (vanillaStyle) vanillaStylePlayers.add(id) else vanillaStylePlayers.remove(id)
    }

    /** Drops what is remembered about [playerId]. */
    fun forget(playerId: UUID) {
        bedrockPlayers.remove(playerId)
        vanillaStylePlayers.remove(playerId)
    }

    /** Whether [playerId] is sent vanilla items in place of LumaGuilds menu icons. */
    fun showsVanillaIcons(playerId: UUID): Boolean =
        playerId in vanillaStylePlayers || bedrockVanillaIcons && playerId in bedrockPlayers

    /** Whether themed menu titles lose their background glyph for [playerId]. */
    fun cleansTitlesFor(playerId: UUID): Boolean = bedrockPlainTitles && playerId in bedrockPlayers

    /** Works out the joining player's icon and title treatment. */
    @EventHandler(priority = EventPriority.LOWEST)
    fun onJoin(event: PlayerJoinEvent) = refresh(event.player)

    /** Forgets the player who left. */
    @EventHandler(priority = EventPriority.MONITOR)
    fun onQuit(event: PlayerQuitEvent) = forget(event.player.uniqueId)

    /** Fixes up the title of a themed guild menu as it opens. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    fun onInventoryOpen(event: InventoryOpenEvent) {
        val player = event.player as? Player ?: return
        refresh(player)
        titleGlyphs = GuiTheme.SELECTABLE.filter { it.hasBackground }.flatMap { theme ->
            (1..6).flatMap { rows ->
                val suffix = "${theme.name.lowercase()}_${rows}_row"
                listOf("guild_bg_$suffix")
            }
        }.mapNotNull { id -> glyphLookup(id)?.let { id to it } }.toMap()
        val title = event.titleOverride() ?: event.view.title()
        val replacement = replacementTitle(player.uniqueId, title)
        traceTitle("event", replacement != null)
        replacement?.let(event::titleOverride)
    }

    private fun replacementTitle(playerId: UUID, title: Component): Component? {
        return when {
            cleansTitlesFor(playerId) -> if (MenuTitleGlyphs.hasBackgroundGlyph(title)) BedrockIcons.plainTitle(title) else null
            // Give the background glyph its Nexo font so it draws instead of showing as a box.
            else -> MenuTitleGlyphs.withGlyphFonts(title, titleGlyphs::get).takeIf { it != title }
        }
    }

    /** Final title boundary, including inventories whose event override is not retained. */
    internal fun packetTitle(playerId: UUID, title: Component): Component? = replacementTitle(playerId, title)

    private fun traceTitle(stage: String, changed: Boolean) {
        if (titleDiagnostics.getAndUpdate { if (it > 0) it - 1 else 0 } <= 0) return
        // Bounded structural evidence only: no player, guild name, title content or callback token.
        runCatching { plugin.logger.info("Menu title font: stage=$stage registered=${titleGlyphs.size} changed=$changed") }
    }

    override fun onPacketSend(event: PacketSendEvent) {
        val type = event.packetType
        if (type == PacketType.Play.Server.OPEN_WINDOW) {
            val uuid = event.user?.uuid ?: return
            val wrapper = WrapperPlayServerOpenWindow(event)
            val replacement = packetTitle(uuid, wrapper.title)
            traceTitle("packet", replacement != null)
            replacement?.let {
                wrapper.title = it
                event.markForReEncode(true)
            }
            return
        }
        if (type != PacketType.Play.Server.WINDOW_ITEMS && type != PacketType.Play.Server.SET_SLOT) return
        val uuid = event.user?.uuid ?: return
        if (!showsVanillaIcons(uuid)) return
        if (type == PacketType.Play.Server.WINDOW_ITEMS) {
            swapWindowItems(event)
        } else {
            swapSetSlot(event)
        }
    }

    private fun swapWindowItems(event: PacketSendEvent) {
        val wrapper = WrapperPlayServerWindowItems(event)
        var changed = false
        val items = wrapper.items.map { item -> vanillaStandIn(item)?.also { changed = true } ?: item }
        if (changed) {
            wrapper.items = items
            event.markForReEncode(true)
        }
    }

    private fun swapSetSlot(event: PacketSendEvent) {
        val wrapper = WrapperPlayServerSetSlot(event)
        vanillaStandIn(wrapper.item)?.let {
            wrapper.item = it
            event.markForReEncode(true)
        }
    }

    private fun vanillaStandIn(item: PacketItemStack?): PacketItemStack? {
        if (item == null || item.isEmpty || !isLumaGuildsIcon(item)) return null
        return runCatching {
            BedrockIcons.toBedrock(SpigotConversionUtil.toBukkitItemStack(item))
                ?.let(SpigotConversionUtil::fromBukkitItemStack)
        }.getOrNull()
    }

    // Cheap NBT check so only our icons pay for a Bukkit conversion.
    private fun isLumaGuildsIcon(item: PacketItemStack): Boolean {
        val data = item.getComponent(ComponentTypes.CUSTOM_DATA).orElse(null) ?: return false
        return data.getCompoundTagOrNull(BedrockIcons.PDC_ROOT)?.getTagOrNull(BedrockIcons.PDC_KEY) != null
    }

    private fun defaultPacketEventsReady(): Boolean {
        if (plugin.server.pluginManager.getPlugin("packetevents")?.isEnabled != true) return false
        return runCatching { PacketEvents.getAPI().isLoaded && PacketEvents.getAPI().isInitialized }.getOrDefault(false)
    }
}

private val glyphLookupDiagnostics = AtomicInteger(1)

/** Live Nexo bitmap identity, or null when the provider or optional glyph is unavailable. */
internal fun nexoGlyph(id: String): Component? {
    return runCatching {
        val provider = org.bukkit.Bukkit.getPluginManager().getPlugin("Nexo") ?: return null
        registeredNexoBitmap(provider, id)
    }.onFailure { failure ->
        if (glyphLookupDiagnostics.getAndSet(0) > 0) runCatching {
            org.bukkit.Bukkit.getLogger().warning("[LumaGuilds] Nexo bitmap lookup unavailable: " +
                (failure.cause ?: failure).javaClass.simpleName)
        }
    }.getOrNull()
}

/** Read the live provider's bitmap identity, without Kotlin default-argument ABI or hover styles.
 * Nexo's registered component can split its bitmap and trailing shift into separate text nodes.
 * Matching only the registered bitmap leaves the original shift intact and permits a zero-width
 * plate insertion. Missing optional IDs must not resolve to Nexo's fallback 'required' glyph.
 */
internal fun registeredNexoBitmap(provider: Any, id: String): Component? {
    val fonts = provider.javaClass.getMethod("fontManager").invoke(provider)
    val glyph = fonts.javaClass.getMethod("glyphFromID", String::class.java).invoke(fonts, id) ?: return null
    val unicodes = glyph.javaClass.getMethod("getUnicodes").invoke(glyph) as? List<*> ?: return null
    val unicode = unicodes.singleOrNull() as? String ?: return null
    if (unicode.codePointCount(0, unicode.length) != 1 || unicode.codePointAt(0) < 128) return null
    val font = glyph.javaClass.getMethod("getFont").invoke(glyph) as? net.kyori.adventure.key.Key ?: return null
    return Component.text(unicode).font(font)
        .color(net.kyori.adventure.text.format.NamedTextColor.WHITE)
        .decoration(net.kyori.adventure.text.format.TextDecoration.BOLD, false)
        .decoration(net.kyori.adventure.text.format.TextDecoration.ITALIC, false)
}
