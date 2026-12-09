package net.lumalyte.lg.interaction.menus.guild

import net.lumalyte.lg.domain.values.WarDeclarationBlock
import net.lumalyte.lg.infrastructure.i18n.plain
import net.lumalyte.lg.utils.inventoryframework.addPane

import net.lumalyte.lg.utils.NexoItemProvider
import net.badgersmc.nexus.i18n.LangService
import net.lumalyte.lg.utils.MenuTitleBuilder
import net.lumalyte.lg.infrastructure.i18n.gui
import net.lumalyte.lg.infrastructure.i18n.guiTitle

import com.github.stefvanschie.inventoryframework.gui.GuiItem
import com.github.stefvanschie.inventoryframework.gui.type.ChestGui
import net.lumalyte.lg.utils.inventoryframework.StaticPane
import net.lumalyte.lg.application.persistence.GuildRepository
import net.lumalyte.lg.application.services.BankService
import net.lumalyte.lg.application.services.ConfigService
import net.lumalyte.lg.application.services.GuildService
import net.lumalyte.lg.application.services.MemberService
import net.lumalyte.lg.application.services.WarService
import net.lumalyte.lg.domain.entities.Guild
import net.lumalyte.lg.domain.entities.GuildMode
import net.lumalyte.lg.domain.entities.ObjectiveType
import net.lumalyte.lg.domain.entities.RankPermission
import net.lumalyte.lg.domain.entities.War
import net.lumalyte.lg.domain.entities.WarObjective
import net.lumalyte.lg.interaction.listeners.ChatInputHandler
import net.lumalyte.lg.interaction.listeners.ChatInputListener
import net.lumalyte.lg.interaction.menus.Menu
import net.lumalyte.lg.interaction.menus.MenuNavigator
import net.lumalyte.lg.utils.deserializeToItemStack
import net.lumalyte.lg.utils.lore
import net.lumalyte.lg.utils.name
import org.bukkit.Material
import org.bukkit.Sound
import org.bukkit.entity.Player
import org.bukkit.event.inventory.ClickType
import org.bukkit.inventory.ItemStack
import net.kyori.adventure.text.Component
import net.lumalyte.lg.interaction.menus.MenuServices
import java.time.Duration
import java.util.*

class GuildWarDeclarationMenu(
    private val menuNavigator: MenuNavigator,
    private val player: Player,
    private var guild: Guild,
    private val services: MenuServices,
    private var targetGuild: Guild? = null
) : Menu, ChatInputHandler {

    private val warService: WarService by services.warService
    private val guildService: GuildService by services.guildService
    private val guildRepository: GuildRepository by services.guildRepository
    private val memberService: MemberService by services.memberService
    private val bankService: BankService by services.bankService
    private val configService: ConfigService by services.configService
    private val seasonalElo: net.lumalyte.lg.infrastructure.services.SeasonalEloCoordinator by services.seasonalEloCoordinator
    private val chatInputListener: ChatInputListener by services.chatInputListener
    private val menuFactory: net.lumalyte.lg.interaction.menus.MenuFactory by services.menuFactory
    private val lang: LangService by services.langService
    
    // War configuration state
    private var selectedDuration: Duration = Duration.ofDays(7) // Default 7 days
    private var objectiveBased = false
    private var selectedObjectives: MutableSet<WarObjective> = mutableSetOf()
    private var warTerms: String? = null
    private var inputMode: String? = null // Track what input mode we're in ("war_terms")
    private var wagerAmount: Int = 0 // War pot amount
    private var selectedRated: Boolean = false

    override fun open() {
        // Check permissions first
        if (!memberService.hasPermission(player.uniqueId, guild.id, RankPermission.DECLARE_WAR)) {
            player.sendMessage(lang.msg("menu.war_declaration.feedback.no_permission"))
            player.playSound(player.location, Sound.ENTITY_VILLAGER_NO, 1.0f, 1.0f)
            return
        }

        // Check if guild is in peaceful mode
        if (guild.mode == GuildMode.PEACEFUL) {
            player.sendMessage(lang.msg("menu.war_declaration.feedback.peaceful"))
            player.sendMessage(lang.msg("menu.war_declaration.feedback.switch_hostile"))
            player.playSound(player.location, Sound.ENTITY_VILLAGER_NO, 1.0f, 1.0f)
            return
        }

        val gui = ChestGui(6, MenuTitleBuilder.build(
            guild.guiTheme,
            6,
            lang.guiTitle("menu.war_declaration.title", "guild" to guild.name),
        ))
        val pane = StaticPane(0, 0, 9, 6)
        gui.setOnTopClick { guiEvent -> guiEvent.isCancelled = true }
        gui.setOnBottomClick { guiEvent ->
            if (guiEvent.click == ClickType.SHIFT_LEFT || guiEvent.click == ClickType.SHIFT_RIGHT) {
                guiEvent.isCancelled = true
            }
        }
        gui.addPane(pane)

        if (targetGuild == null) {
            // Show guild selection
            addGuildSelectionSection(pane)
        } else {
            // Show war configuration
            addWarConfigurationSection(pane)
        }

        // Navigation
        addBackButton(pane, 8, 5)

        gui.show(player)
    }

    private fun addGuildSelectionSection(pane: StaticPane) {
        // Title
        val titleItem = ItemStack.of(Material.DIAMOND_SWORD)
            .name(lang.gui("menu.war_declaration.item.select_target.name"))
            .lore(lang.gui("menu.war_declaration.item.select_target.lore.description"))
            .lore(lang.gui("menu.common.blank"))
            .lore(lang.gui("menu.war_declaration.item.select_target.lore.warning"))
        pane.addItem(GuiItem(titleItem), 4, 0)

        // Get all guilds except own guild
        val availableGuilds = guildRepository.getAll()
            .filter { it.id != guild.id }
            .filter { it.mode == GuildMode.HOSTILE }
            .filter { warService.getCurrentWarBetweenGuilds(guild.id, it.id)?.isActive != true }
            .sortedBy { it.name }

        // Display guilds (first 7 slots in row 2)
        availableGuilds.take(7).forEachIndexed { index, targetGuild ->
            val guildItem = createGuildSelectionItem(targetGuild)
            val guiItem = GuiItem(guildItem) {
                selectTargetGuild(targetGuild)
            }
            pane.addItem(guiItem, index + 1, 2)
        }

        // Show "More Guilds" if there are more than 7
        if (availableGuilds.size > 7) {
            val moreItem = ItemStack.of(Material.BOOK)
                .name(lang.gui("menu.war_declaration.item.more_guilds.name", "count" to availableGuilds.size - 7))
                .lore(lang.gui("menu.war_declaration.item.more_guilds.lore"))
            val guiItem = GuiItem(moreItem) {
                openGuildListMenu(availableGuilds)
            }
            pane.addItem(guiItem, 8, 2)
        }

        // Info section
        val infoItem = ItemStack.of(Material.KNOWLEDGE_BOOK)
            .name(lang.gui("menu.war_declaration.item.info.name"))
            .lore(lang.gui("menu.war_declaration.item.info.lore.duration"))
            .lore(lang.gui("menu.war_declaration.item.info.lore.objectives"))
            .lore(lang.gui("menu.war_declaration.item.info.lore.winners"))
            .lore(lang.gui("menu.war_declaration.item.info.lore.losers"))
            .lore(lang.gui("menu.common.blank"))
            .lore(lang.gui("menu.war_declaration.item.info.lore.warning"))
        pane.addItem(GuiItem(infoItem), 4, 4)
    }

    private fun createGuildSelectionItem(targetGuild: Guild): ItemStack {
        val memberCount = memberService.getGuildMembers(targetGuild.id).size
        val warHistory = warService.getWarHistory(targetGuild.id, 5)
        val winLossRatio = warService.getWinLossRatio(targetGuild.id)

        // Try to use guild banner, fallback to mode-appropriate material
        val defaultBanner = if (targetGuild.mode == GuildMode.HOSTILE) Material.RED_BANNER else Material.WHITE_BANNER
        val bannerItem = targetGuild.banner?.let { banner ->
            try {
                val deserialized = banner.deserializeToItemStack()
                deserialized?.clone() ?: ItemStack.of(defaultBanner)
            } catch (e: Exception) {
                // Menu operation - catching all exceptions to prevent UI failure
            // Menu operation - catching all exceptions to prevent UI failure
                // Fallback on any deserialization error
                ItemStack.of(defaultBanner)
            }
        } ?: ItemStack.of(defaultBanner)

        // Add guild mode indicator
        return bannerItem
            .name(if (targetGuild.mode == GuildMode.HOSTILE) {
                lang.gui("menu.war_declaration.item.guild.name.hostile", "guild" to targetGuild.name)
            } else {
                lang.gui("menu.war_declaration.item.guild.name.peaceful", "guild" to targetGuild.name)
            })
            .lore(lang.gui("menu.war_declaration.item.guild.lore.members", "count" to memberCount))
            .lore(lang.gui("menu.war_declaration.item.guild.lore.ratio", "ratio" to String.format("%.2f", winLossRatio)))
            .lore(lang.gui("menu.war_declaration.item.guild.lore.recent", "count" to warHistory.size))
            .lore(lang.gui("menu.common.blank"))
            .lore(if (targetGuild.mode == GuildMode.HOSTILE) {
                lang.gui("menu.war_declaration.item.guild.lore.mode.hostile")
            } else {
                lang.gui("menu.war_declaration.item.guild.lore.mode.peaceful")
            })
            .lore(lang.gui("menu.war_declaration.item.guild.lore.level", "level" to targetGuild.level))
            .lore(lang.gui("menu.common.blank"))
            .lore(if (targetGuild.mode == GuildMode.HOSTILE) {
                lang.gui("menu.war_declaration.item.guild.lore.declare")
            } else {
                lang.gui("menu.war_declaration.item.guild.lore.send")
            })
    }

    private fun addWarConfigurationSection(pane: StaticPane) {
        val target = targetGuild ?: return // Should never be null when this method is called
        
        // Target guild display
        val targetItem = ItemStack.of(Material.TARGET)
            .name(lang.gui("menu.war_declaration.item.target.name", "guild" to target.name))
            .lore(lang.gui("menu.war_declaration.item.target.lore.description"))
            .lore(lang.gui("menu.war_declaration.item.target.lore.members", "count" to memberService.getGuildMembers(target.id).size))
            .lore(lang.gui("menu.common.blank"))
            .lore(lang.gui("menu.war_declaration.item.target.lore.action"))
        val targetGuiItem = GuiItem(targetItem) {
            targetGuild = null
            open() // Return to guild selection
        }
        pane.addItem(targetGuiItem, 1, 0)

        // Duration selection
        addDurationSelection(pane)

        // Seasonal rating selection
        addRatedSelection(pane, target)
        
        // War wager selection
        addWarWagerSection(pane)

        // Objectives selection
        addObjectivesSelection(pane)

        // War terms
        addWarTermsSection(pane)

        // Declare war button
        addDeclareWarButton(pane)
    }

    private fun addDurationSelection(pane: StaticPane) {
        val kills = killTarget()
        val durationItem = ItemStack.of(Material.CLOCK)
            .name(lang.gui("menu.war_declaration.item.duration.name"))
            .lore(if (objectiveBased) lang.gui("war_duration.current_kills", "kills" to kills)
                else lang.gui("menu.war_declaration.item.duration.lore.current", "days" to selectedDuration.toDays()))
            .lore(lang.gui("menu.common.blank"))
            .lore(lang.gui("menu.war_declaration.item.duration.lore.available"))
        // Every choice is listed with the current one marked (approved #40 mockup).
        offeredDurations().forEach { option ->
            val label = lang.plain("war_duration.option_days", "days" to option.toDays(), "name" to durationName(option.toDays()))
            durationItem.lore(if (!objectiveBased && option == selectedDuration) lang.gui("war_duration.option_selected", "label" to label)
                else lang.gui("war_duration.option", "label" to label))
        }
        val killLabel = lang.plain("war_duration.until_kills", "kills" to kills)
        durationItem.lore(if (objectiveBased) lang.gui("war_duration.option_selected", "label" to killLabel)
            else lang.gui("war_duration.option", "label" to killLabel))
        durationItem
            .lore(lang.gui("menu.common.blank"))
            .lore(lang.gui("menu.war_declaration.item.duration.lore.action"))

        val guiItem = GuiItem(durationItem) {
            cycleDuration()
            open() // Refresh menu
        }
        pane.addItem(guiItem, 3, 1)
    }

    private fun addRatedSelection(pane: StaticPane, target: Guild) {
        val ownView = seasonalElo.view(guild.id)
        val targetView = seasonalElo.view(target.id)
        val available = ownView?.eligible == true &&
            targetView?.eligible == true &&
            ownView.chapterId == targetView.chapterId

        if (!available) selectedRated = false

        val item = when {
            !available -> ItemStack.of(Material.BARRIER)
                .name(lang.gui("menu.war_declaration.item.rated.name.unavailable"))
                .lore(lang.gui("menu.war_declaration.item.rated.lore.unavailable"))
                .lore(lang.gui("menu.war_declaration.item.rated.lore.requirements"))
            selectedRated -> ItemStack.of(Material.NETHER_STAR)
                .name(lang.gui("menu.war_declaration.item.rated.name.enabled"))
                .lore(lang.gui("menu.war_declaration.item.rated.lore.enabled"))
                .lore(lang.gui(
                    "menu.war_declaration.item.rated.lore.chapter",
                    "chapter" to ownView!!.chapterId,
                ))
                .lore(lang.gui("menu.war_declaration.item.rated.lore.toggle"))
            else -> ItemStack.of(Material.IRON_SWORD)
                .name(lang.gui("menu.war_declaration.item.rated.name.disabled"))
                .lore(lang.gui("menu.war_declaration.item.rated.lore.disabled"))
                .lore(lang.gui("menu.war_declaration.item.rated.lore.toggle"))
        }

        pane.addItem(GuiItem(item) {
            if (!available) {
                player.sendMessage(lang.msg("menu.war_declaration.feedback.rated_unavailable"))
                player.playSound(player.location, Sound.ENTITY_VILLAGER_NO, 1.0f, 1.0f)
                return@GuiItem
            }
            selectedRated = !selectedRated
            if (selectedRated) {
                player.sendMessage(lang.msg("menu.war_declaration.feedback.rated_enabled"))
            } else {
                player.sendMessage(lang.msg("menu.war_declaration.feedback.rated_disabled"))
            }
            open()
        }, 4, 1)
    }

    private fun addWarWagerSection(pane: StaticPane) {
        val guildBalance = bankService.getBalance(guild.id)
        val maxWager = guildBalance // No limits - high stakes gambling!

        // Main wager display
        val wagerItem = ItemStack.of(Material.GOLD_INGOT)
            .name(lang.gui("menu.war_declaration.item.wager.name"))
            .lore(lang.gui("menu.war_declaration.item.wager.lore.current", "amount" to wagerAmount))
            .lore(lang.gui("menu.war_declaration.item.wager.lore.bank", "amount" to guildBalance))
            .lore(lang.gui("menu.war_declaration.item.wager.lore.maximum", "amount" to maxWager))
            .lore(lang.gui("menu.common.blank"))
            .lore(lang.gui("menu.war_declaration.item.wager.lore.match"))
            .lore(lang.gui("menu.war_declaration.item.wager.lore.winner"))
            .lore(lang.gui("menu.common.blank"))
            if (wagerAmount > 0) {
                wagerItem.lore(lang.gui("menu.war_declaration.item.wager.lore.pot", "amount" to wagerAmount * 2))
            } else {
                wagerItem.lore(lang.gui("menu.war_declaration.item.wager.lore.none"))
            }
            wagerItem.lore(lang.gui("menu.common.blank"))
            wagerItem.lore(lang.gui("menu.war_declaration.item.wager.lore.action"))

        val guiItem = GuiItem(wagerItem) {
            cycleWagerAmount(maxWager)
            open() // Refresh menu
        }
        pane.addItem(guiItem, 5, 1)

        // Add wager buttons if there's available balance
        if (guildBalance > 0) {
            // Add 10% button
            val add10Percent = ItemStack.of(Material.GREEN_CONCRETE)
                .name(lang.gui("menu.war_declaration.item.wager_add.ten.name"))
                .lore(lang.gui("menu.war_declaration.item.wager_add.ten.lore"))
                .lore(lang.gui("menu.war_declaration.item.wager_add.amount", "amount" to guildBalance / 10))

            val add10GuiItem = GuiItem(add10Percent) {
                val amountToAdd = guildBalance / 10
                if (amountToAdd > 0 && wagerAmount + amountToAdd <= guildBalance) {
                    wagerAmount += amountToAdd
                    player.sendMessage(lang.msg("menu.war_declaration.feedback.wager_added", "amount" to amountToAdd))
                    player.playSound(player.location, Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1.0f, 1.0f)
                    open() // Refresh menu
                } else {
                    player.sendMessage(lang.msg("menu.war_declaration.feedback.insufficient_funds"))
                    player.playSound(player.location, Sound.ENTITY_VILLAGER_NO, 1.0f, 1.0f)
                }
            }
            pane.addItem(add10GuiItem, 5, 2)

            // Add 25% button
            val add25Percent = ItemStack.of(Material.BLUE_CONCRETE)
                .name(lang.gui("menu.war_declaration.item.wager_add.twenty_five.name"))
                .lore(lang.gui("menu.war_declaration.item.wager_add.twenty_five.lore"))
                .lore(lang.gui("menu.war_declaration.item.wager_add.amount", "amount" to guildBalance / 4))

            val add25GuiItem = GuiItem(add25Percent) {
                val amountToAdd = guildBalance / 4
                if (amountToAdd > 0 && wagerAmount + amountToAdd <= guildBalance) {
                    wagerAmount += amountToAdd
                    player.sendMessage(lang.msg("menu.war_declaration.feedback.wager_added", "amount" to amountToAdd))
                    player.playSound(player.location, Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1.0f, 1.0f)
                    open() // Refresh menu
                } else {
                    player.sendMessage(lang.msg("menu.war_declaration.feedback.insufficient_funds"))
                    player.playSound(player.location, Sound.ENTITY_VILLAGER_NO, 1.0f, 1.0f)
                }
            }
            pane.addItem(add25GuiItem, 6, 2)

            // Wager All button
            val wagerAllItem = ItemStack.of(Material.RED_CONCRETE)
                .name(lang.gui("menu.war_declaration.item.wager_all.name"))
                .lore(lang.gui("menu.war_declaration.item.wager_all.lore.description"))
                .lore(lang.gui("menu.war_declaration.item.wager_add.amount", "amount" to guildBalance))
                .lore(lang.gui("menu.common.blank"))
                .lore(lang.gui("menu.war_declaration.item.wager_all.lore.warning"))

            val wagerAllGuiItem = GuiItem(wagerAllItem) {
                if (guildBalance > 0) {
                    wagerAmount = guildBalance
                    player.sendMessage(lang.msg("menu.war_declaration.feedback.all_in", "amount" to guildBalance))
                    player.playSound(player.location, Sound.ENTITY_LIGHTNING_BOLT_THUNDER, 1.0f, 1.0f)
                    open() // Refresh menu
                } else {
                    player.sendMessage(lang.msg("menu.war_declaration.feedback.no_funds"))
                    player.playSound(player.location, Sound.ENTITY_VILLAGER_NO, 1.0f, 1.0f)
                }
            }
            pane.addItem(wagerAllGuiItem, 7, 2)

            // Wager Enemy Bank button (if enemy guild has funds)
            val enemyBalance = targetGuild?.let { bankService.getBalance(it.id) } ?: 0
            if (enemyBalance > 0) {
                val wagerEnemyItem = ItemStack.of(Material.PURPLE_CONCRETE)
                    .name(lang.gui("menu.war_declaration.item.match_enemy.name"))
                    .lore(lang.gui("menu.war_declaration.item.match_enemy.lore.description"))
                    .lore(lang.gui("menu.war_declaration.item.match_enemy.lore.bank", "amount" to enemyBalance))
                    .lore(lang.gui("menu.war_declaration.item.match_enemy.lore.wager", "amount" to enemyBalance))
                    .lore(lang.gui("menu.common.blank"))
                    .lore(lang.gui("menu.war_declaration.item.match_enemy.lore.warning"))

                val wagerEnemyGuiItem = GuiItem(wagerEnemyItem) {
                    if (enemyBalance > 0 && guildBalance >= enemyBalance) {
                        wagerAmount = enemyBalance
                        player.sendMessage(lang.msg("menu.war_declaration.feedback.matching_enemy", "amount" to enemyBalance))
                        player.playSound(player.location, Sound.ENTITY_LIGHTNING_BOLT_THUNDER, 1.0f, 1.0f)
                        open() // Refresh menu
                    } else if (enemyBalance > 0 && guildBalance < enemyBalance) {
                        player.sendMessage(lang.msg("menu.war_declaration.feedback.match_insufficient"))
                        player.sendMessage(lang.msg("menu.war_declaration.feedback.need_have", "need" to enemyBalance, "have" to guildBalance))
                        player.playSound(player.location, Sound.ENTITY_VILLAGER_NO, 1.0f, 1.0f)
                    } else {
                        player.sendMessage(lang.msg("menu.war_declaration.feedback.enemy_no_funds"))
                        player.playSound(player.location, Sound.ENTITY_VILLAGER_NO, 1.0f, 1.0f)
                    }
                }
                pane.addItem(wagerEnemyGuiItem, 7, 3)
            }

            // Remove wager button
            if (wagerAmount > 0) {
                val removeWager = ItemStack.of(Material.GRAY_CONCRETE)
                    .name(lang.gui("menu.war_declaration.item.remove_wager.name"))
                    .lore(lang.gui("menu.war_declaration.item.remove_wager.lore.description"))
                    .lore(lang.gui("menu.war_declaration.item.remove_wager.lore.current", "amount" to wagerAmount))

                val removeGuiItem = GuiItem(removeWager) {
                    val removedAmount = wagerAmount
                    wagerAmount = 0
                    player.sendMessage(lang.msg("menu.war_declaration.feedback.wager_removed", "amount" to removedAmount))
                    player.playSound(player.location, Sound.UI_BUTTON_CLICK, 1.0f, 1.0f)
                    open() // Refresh menu
                }
                pane.addItem(removeGuiItem, 8, 2)
            }
        }
    }

    private fun addObjectivesSelection(pane: StaticPane) {
        // Default to kill-based objective if none selected
        if (selectedObjectives.isEmpty()) {
            selectedObjectives.add(WarObjective(
                type = ObjectiveType.KILLS,
                targetValue = minOf(10, warService.getWarKillWinTarget()),
                description = lang.raw("menu.war_declaration.objective.default_description")
            ))
        }

        val objectivesItem = ItemStack.of(Material.DIAMOND_SWORD)
            .name(lang.gui("menu.war_declaration.item.objectives.name", "count" to selectedObjectives.size))
            .lore(lang.gui("menu.common.blank"))

        // List all selected objectives
        selectedObjectives.forEach { obj ->
            val icon = when (obj.type) {
                ObjectiveType.KILLS -> lang.raw("menu.war_declaration.objective.icon.kills")
                ObjectiveType.TIME_SURVIVAL -> lang.raw("menu.war_declaration.objective.icon.time")
                ObjectiveType.CLAIMS_CAPTURED -> lang.raw("menu.war_declaration.objective.icon.claims")
                else -> lang.raw("menu.war_declaration.objective.icon.other")
            }
            val typeName = when (obj.type) {
                ObjectiveType.KILLS -> lang.gui("menu.war_declaration.objective.type.kills")
                ObjectiveType.TIME_SURVIVAL -> lang.gui("menu.war_declaration.objective.type.time")
                ObjectiveType.CLAIMS_CAPTURED -> lang.gui("menu.war_declaration.objective.type.claims")
                else -> lang.gui("menu.war_declaration.objective.type.other")
            }
            objectivesItem.lore(lang.gui("menu.war_declaration.item.objectives.lore.row", "icon" to icon, "type" to typeName, "target" to obj.targetValue))
        }

        objectivesItem
            .lore(lang.gui("menu.common.blank"))
            .lore(lang.gui("menu.war_declaration.item.objectives.lore.description"))
            .lore(lang.gui("menu.common.blank"))
            .lore(lang.gui("menu.war_declaration.item.objectives.lore.action"))

        val guiItem = GuiItem(objectivesItem) {
            openObjectivesMenu()
        }
        pane.addItem(guiItem, 5, 1)
    }

    private fun addWarTermsSection(pane: StaticPane) {
        val termsItem = ItemStack.of(Material.WRITABLE_BOOK)
            .name(lang.gui("menu.war_declaration.item.terms.name"))
            .lore(if (warTerms != null) {
                lang.gui("menu.war_declaration.item.terms.lore.current", "terms" to warTerms)
            } else {
                lang.gui("menu.war_declaration.item.terms.lore.none")
            })
            .lore(lang.gui("menu.common.blank"))
            .lore(lang.gui("menu.war_declaration.item.terms.lore.description"))
            .lore(lang.gui("menu.war_declaration.item.terms.lore.reason"))
            .lore(lang.gui("menu.common.blank"))
            .lore(lang.gui("menu.war_declaration.item.terms.lore.action"))

        val guiItem = GuiItem(termsItem) {
            player.sendMessage(lang.msg("menu.war_declaration.feedback.terms_prompt"))
            inputMode = "war_terms"
            chatInputListener.startInputMode(player, this@GuildWarDeclarationMenu)
            player.closeInventory()
        }
        pane.addItem(guiItem, 7, 1)
    }

    private fun addDeclareWarButton(pane: StaticPane) {
        val target = targetGuild ?: return // Should never be null when this method is called
        
        // Check if war can be declared
        val canDeclare = warService.canGuildDeclareWar(guild.id)
        val hasActiveWar = warService.getCurrentWarBetweenGuilds(guild.id, target.id) != null

        val declareItem = if (canDeclare && !hasActiveWar) {
            ItemStack.of(Material.DIAMOND_SWORD)
                .name(lang.gui("menu.war_declaration.item.declare.name"))
                .lore(lang.gui("menu.war_declaration.item.declare.lore.target", "guild" to target.name))
                .lore(if (objectiveBased) lang.gui("war_duration.declare_kills", "kills" to killTarget()) else lang.gui("menu.war_declaration.item.declare.lore.duration", "days" to selectedDuration.toDays()))
                .lore(lang.gui("menu.war_declaration.item.declare.lore.objectives", "count" to selectedObjectives.size))
                .lore(if (wagerAmount > 0) {
                    lang.gui("menu.war_declaration.item.declare.lore.wager", "amount" to wagerAmount)
                } else {
                    lang.gui("menu.war_declaration.item.declare.lore.no_wager")
                })
                .also { item ->
                    item.lore(
                        if (selectedRated) {
                            lang.gui("menu.war_declaration.item.declare.lore.rated")
                        } else {
                            lang.gui("menu.war_declaration.item.declare.lore.unrated")
                        }
                    )
                }
                .lore(lang.gui("menu.common.blank"))
                .lore(lang.gui("menu.war_declaration.item.declare.lore.notify_1"))
                .lore(lang.gui("menu.war_declaration.item.declare.lore.notify_2"))
                .also { item ->
                    if (wagerAmount > 0) {
                        item.lore(lang.gui("menu.war_declaration.item.declare.lore.escrow"))
                    }
                }
                .lore(lang.gui("menu.common.blank"))
                .lore(lang.gui("menu.war_declaration.item.declare.lore.action"))
        } else {
            ItemStack.of(Material.BARRIER)
                .name(lang.gui("menu.war_declaration.item.cannot_declare.name"))
                .lore(when {
                    !canDeclare -> lang.gui("menu.war_declaration.item.cannot_declare.lore.guild_restricted")
                    hasActiveWar -> lang.gui("menu.war_declaration.item.cannot_declare.lore.active_war")
                    else -> lang.gui("menu.war_declaration.item.cannot_declare.lore.unknown")
                })
        }

        val guiItem = GuiItem(declareItem) {
            if (canDeclare && !hasActiveWar) {
                declareWar()
            } else {
                player.playSound(player.location, Sound.ENTITY_VILLAGER_NO, 1.0f, 1.0f)
            }
        }
        pane.addItem(guiItem, 4, 4)
    }

    private fun declareWar() {
        val target = targetGuild ?: return // Should never be null when this method is called

        try {
            // DUPLICATE PROTECTION: Check if war or declaration already exists
            val existingWar = warService.getCurrentWarBetweenGuilds(guild.id, target.id)
            if (existingWar != null) {
                player.sendMessage(lang.msg("menu.war_declaration.feedback.active_war", "guild" to target.name))
                player.sendMessage(lang.msg("menu.war_declaration.feedback.end_current_war"))
                player.playSound(player.location, Sound.ENTITY_VILLAGER_NO, 1.0f, 1.0f)
                return
            }

            // Check for pending declarations
            val existingDeclarations = warService.getPendingDeclarationsForGuild(target.id)
                .filter { it.declaringGuildId == guild.id }
            if (existingDeclarations.isNotEmpty()) {
                player.sendMessage(lang.msg("menu.war_declaration.feedback.pending", "guild" to target.name))
                player.sendMessage(lang.msg("menu.war_declaration.feedback.await_decision"))
                player.playSound(player.location, Sound.ENTITY_VILLAGER_NO, 1.0f, 1.0f)
                return
            }

            // REQ-239: say which cooldown or limit is in the way, and for how long.
            val block = warService.declarationBlock(guild.id, target.id)
            if (block != null) {
                player.sendMessage(blockMessage(block, target.name))
                player.playSound(player.location, Sound.ENTITY_VILLAGER_NO, 1.0f, 1.0f)
                return
            }

            // REQ-024: no auto-accept — every declaration goes through the
            // accept/decline flow. REQ-039: escrow is handled by the war service
            // (createWager deducts both guilds on acceptance); the menu no longer
            // moves bank funds itself.
            val declaration = if (objectiveBased) {
                warService.createObjectiveWarDeclaration(
                    guild.id, target.id, selectedObjectives, wagerAmount, warTerms, player.uniqueId, selectedRated,
                )
            } else {
                warService.createWarDeclaration(
                    guild.id, target.id, selectedDuration, selectedObjectives, wagerAmount, warTerms, player.uniqueId, selectedRated,
                )
            }

            if (declaration != null) {
                player.sendMessage(lang.msg("menu.war_declaration.feedback.sent", "guild" to target.name))
                player.sendMessage(if (declaration.objectiveBased) lang.msg("war_duration.objective") else lang.msg("menu.war_declaration.feedback.duration", "days" to declaration.proposedDuration.toDays()))
                if (declaration.isRated) {
                    player.sendMessage(lang.msg("menu.war_declaration.feedback.rated_created"))
                } else {
                    player.sendMessage(lang.msg("menu.war_declaration.feedback.unrated_created"))
                }
                if (selectedObjectives.isNotEmpty()) {
                    player.sendMessage(lang.msg("menu.war_declaration.feedback.objectives", "count" to selectedObjectives.size))
                }
                if (wagerAmount > 0) {
                    player.sendMessage(lang.msg("menu.war_declaration.feedback.wager_escrow", "amount" to wagerAmount))
                }
                player.sendMessage(lang.msg("menu.war_declaration.feedback.must_accept"))
                player.playSound(player.location, Sound.UI_BUTTON_CLICK, 1.0f, 1.0f)

                // Close menu and return to war management
                player.closeInventory()
                menuNavigator.returnTo(GuildWarManagementMenu::class.java) {
                    menuFactory.createGuildWarManagementMenu(menuNavigator, player, guild)
                }

                return
            } else {
                player.sendMessage(lang.msg("menu.war_declaration.feedback.send_failed"))
                player.playSound(player.location, Sound.ENTITY_VILLAGER_NO, 1.0f, 1.0f)
                return
            }
        } catch (e: Exception) {
            // Menu operation - catching all exceptions to prevent UI failure
            player.sendMessage(lang.msg("menu.war_declaration.feedback.error", "error" to (e.message ?: lang.raw("general.unknown"))))
            player.playSound(player.location, Sound.ENTITY_VILLAGER_NO, 1.0f, 1.0f)
        }
    }

    private fun blockMessage(block: WarDeclarationBlock, targetName: String): Component {
        val time = block.remaining(java.time.Instant.now())?.let(WarDeclarationBlock::format) ?: ""
        return when (block.reason) {
            WarDeclarationBlock.Reason.DECLARATION_COOLDOWN ->
                lang.msg("menu.war_declaration.feedback.blocked.declaration_cooldown", "time" to time)
            WarDeclarationBlock.Reason.OWN_FARMING_COOLDOWN ->
                lang.msg("menu.war_declaration.feedback.blocked.own_farming_cooldown", "time" to time)
            WarDeclarationBlock.Reason.TARGET_FARMING_COOLDOWN ->
                lang.msg("menu.war_declaration.feedback.blocked.target_farming_cooldown", "guild" to targetName, "time" to time)
            WarDeclarationBlock.Reason.OWN_WAR_LIMIT ->
                lang.msg("menu.war_declaration.feedback.blocked.own_war_limit")
            WarDeclarationBlock.Reason.TARGET_WAR_LIMIT ->
                lang.msg("menu.war_declaration.feedback.blocked.target_war_limit", "guild" to targetName)
        }
    }

    private fun selectTargetGuild(target: Guild) {
        targetGuild = target
        player.playSound(player.location, Sound.UI_BUTTON_CLICK, 1.0f, 1.0f)
        open() // Refresh to show configuration
    }

    /** REQ-231: the chosen kill objective, else the server default. */
    private fun killTarget(): Int = net.lumalyte.lg.domain.values.WarKillTargets.forWar(selectedObjectives, warService.getWarKillWinTarget())

    /** Lengths up to the server cap, so prod offers 3 and 7 days until `war_duration_hours` is raised. */
    private fun offeredDurations(): List<Duration> {
        val maxHours = configService.loadConfig().combat.warDurationHours.coerceAtLeast(1)
        return listOf(3L, 7L, 14L, 30L).map(Duration::ofDays).filter { it <= Duration.ofHours(maxHours.toLong()) }
    }

    private fun durationName(days: Long): String = when (days) {
        3L -> lang.plain("war_duration.names.quick")
        7L -> lang.plain("war_duration.names.standard")
        14L -> lang.plain("war_duration.names.extended")
        else -> lang.plain("war_duration.names.season")
    }

    private fun cycleDuration() {
        val maxHours = configService.loadConfig().combat.warDurationHours.coerceAtLeast(1)
        val durations = offeredDurations()
        if (objectiveBased) {
            objectiveBased = false
            selectedDuration = durations.firstOrNull() ?: Duration.ofHours(maxHours.toLong())
        } else {
            val next = durations.firstOrNull { it > selectedDuration }
            if (next == null) objectiveBased = true else selectedDuration = next
        }
        player.playSound(player.location, Sound.UI_BUTTON_CLICK, 1.0f, 1.0f)
    }

    private fun cycleWagerAmount(maxWager: Int) {
        // Cycle through wager amounts: 0, 10%, 25%, 50%, 75%, 100% of max - HIGH STAKES!
        val wagerOptions = listOf(0, maxWager / 10, maxWager / 4, maxWager / 2, (maxWager * 3) / 4, maxWager)
        val currentIndex = wagerOptions.indexOf(wagerAmount)
        val nextIndex = if (currentIndex == -1 || currentIndex >= wagerOptions.size - 1) 0 else currentIndex + 1
        wagerAmount = wagerOptions[nextIndex]
        player.playSound(player.location, Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1.0f, 1.0f)
    }

    private fun cycleKillTarget() {
        val killTargets = warService.killTargetOptions()
        val currentKills = selectedObjectives.firstOrNull()?.targetValue ?: killTargets.first()
        val currentIndex = killTargets.indexOf(currentKills)
        val nextIndex = if (currentIndex == -1 || currentIndex >= killTargets.size - 1) 0 else currentIndex + 1
        val newTarget = killTargets[nextIndex]
        
        // Update the objective
        selectedObjectives.clear()
        selectedObjectives.add(WarObjective(
            type = ObjectiveType.KILLS,
            targetValue = newTarget,
            description = "Kill $newTarget enemy players"
        ))
        
        player.playSound(player.location, Sound.UI_BUTTON_CLICK, 1.0f, 1.2f)
    }

    private fun openObjectivesMenu() {
        // Open the objectives selection menu
        val objectivesMenu = WarObjectivesSelectionMenu(
            menuNavigator,
            player,
            selectedObjectives,
            callback = { updatedObjectives ->
                // Callback: update the selected objectives
                selectedObjectives.clear()
                selectedObjectives.addAll(updatedObjectives)
            },
            services = services,
        )
        menuNavigator.openMenu(objectivesMenu)
    }

    private fun openGuildListMenu(guilds: List<Guild>) {
        // Open the guild selection menu
        val guildListMenu = WarGuildSelectionMenu(
            menuNavigator = menuNavigator,
            player = player,
            availableGuilds = guilds,
            callback = { selectedGuild ->
                // Callback: set the selected guild as target
                targetGuild = selectedGuild
            },
            services = services,
        )
        menuNavigator.openMenu(guildListMenu)
    }

    private fun addBackButton(pane: StaticPane, x: Int, y: Int) {
        val backItem = NexoItemProvider.getItemStackOrFallback("lg_back") { ItemStack.of(Material.ARROW) }
            .name(lang.gui("menu.war_declaration.item.back.name"))
            .lore(lang.gui("menu.war_declaration.item.back.lore"))

        val guiItem = GuiItem(backItem) {
            menuNavigator.returnTo(GuildWarManagementMenu::class.java) {
                menuFactory.createGuildWarManagementMenu(menuNavigator, player, guild)
            }
        }
        pane.addItem(guiItem, x, y)
    }

    override fun passData(data: Any?) {
        guild = data as? Guild ?: return
    }

    // ChatInputHandler implementation
    override fun onChatInput(player: Player, input: String) {
        if (inputMode == "war_terms") {
            if (input.lowercase() == "cancel") {
                player.sendMessage(lang.msg("menu.war_declaration.feedback.terms_cancelled"))
                inputMode = null
                open() // Reopen menu
                return
            }

            // Validate terms length
            if (input.length > 200) {
                player.sendMessage(lang.msg("menu.war_declaration.feedback.terms_too_long", "maximum" to 200))
                player.sendMessage(lang.msg("menu.war_declaration.feedback.terms_retry"))
                return
            }

            warTerms = input
            inputMode = null
            player.sendMessage(lang.msg("menu.war_declaration.feedback.terms_set", "terms" to input))
            open() // Reopen menu with updated terms
        }
    }

    override fun onCancel(player: Player) {
        if (inputMode == "war_terms") {
            player.sendMessage(lang.msg("menu.war_declaration.feedback.terms_cancelled"))
            inputMode = null
            open() // Reopen menu
        }
    }
}

