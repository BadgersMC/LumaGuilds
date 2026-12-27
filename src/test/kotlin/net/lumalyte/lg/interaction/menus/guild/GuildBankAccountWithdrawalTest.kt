package net.lumalyte.lg.interaction.menus.guild

import net.lumalyte.lg.application.services.captureNotices
import io.mockk.*
import net.badgersmc.nexus.i18n.LangService
import net.kyori.adventure.text.Component
import net.lumalyte.lg.application.persistence.BankRepository
import net.lumalyte.lg.application.persistence.GuildGoldRepository
import net.lumalyte.lg.application.services.*
import net.lumalyte.lg.application.utilities.GoldBalanceButton
import net.lumalyte.lg.common.PluginKeys
import net.lumalyte.lg.config.MainConfig
import net.lumalyte.lg.domain.entities.*
import net.lumalyte.lg.domain.gold.*
import net.lumalyte.lg.infrastructure.persistence.guilds.GuildGoldRepositorySQL
import net.lumalyte.lg.infrastructure.persistence.storage.VirtualThreadSQLiteStorage
import net.lumalyte.lg.infrastructure.services.BankServiceBukkit
import net.lumalyte.lg.infrastructure.services.VaultPersonalEconomyAdapter
import net.lumalyte.lg.infrastructure.vault.VaultInventoryManager
import net.lumalyte.lg.interaction.menus.MenuFactory
import net.lumalyte.lg.interaction.menus.MenuNavigator
import net.milkbowl.vault.economy.Economy
import net.milkbowl.vault.economy.EconomyResponse
import io.papermc.paper.event.player.AsyncChatEvent
import net.lumalyte.lg.application.persistence.PlayerPartyPreferenceRepository
import net.lumalyte.lg.interaction.listeners.ChatInputHandler
import net.lumalyte.lg.interaction.listeners.PartyChatListener
import net.lumalyte.lg.interaction.listeners.PartyChatListenerDependencies
import org.bukkit.Material
import org.bukkit.event.inventory.ClickType
import org.bukkit.event.inventory.InventoryAction
import org.bukkit.event.inventory.InventoryClickEvent
import org.bukkit.event.inventory.InventoryType
import org.bukkit.inventory.ItemStack
import org.bukkit.plugin.java.JavaPlugin
import org.junit.jupiter.api.*
import org.junit.jupiter.api.io.TempDir
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.dsl.module
import org.mockbukkit.mockbukkit.MockBukkit
import org.mockbukkit.mockbukkit.ServerMock
import org.mockbukkit.mockbukkit.entity.PlayerMock
import java.nio.file.Path
import java.time.Instant
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.assertFalse

/** Real menu + bank facade + canonical service/SQLite, with only the external economy controlled. */
internal class GuildBankAccountWithdrawalTest {
    @Test fun bankNoticesOnlyFollowAppliedTransactions() {
        val notices = captureNotices {
            submitWithdrawal("1,000")
            assertEquals(0, balance)
            assertEquals(null, bank.withdraw(guildId, player.uniqueId, 5, "private"))
            enableWallet()
            val quote = requireNotNull(bank.quoteWalletDeposit(guildId, 40))
            bank.depositWallet(guildId, player.uniqueId, 40, quote, false)
            assertEquals(40, balance)
        }
        assertEquals(listOf("Withdrew 1000 gold.", "Deposited 40 gold."), notices.map { it.third })
        assertTrue(notices.all { it.first == guildId && it.second == "bank" })
    }

    @TempDir lateinit var directory: Path
    private lateinit var storage: VirtualThreadSQLiteStorage
    private lateinit var sql: GuildGoldRepositorySQL
    private lateinit var menu: GuildBankMenu
    private lateinit var bank: BankServiceBukkit
    private lateinit var manager: VaultInventoryManager
    private lateinit var economy: Economy
    private lateinit var player: PlayerMock
    private lateinit var server: ServerMock
    private lateinit var lang: LangService
    private lateinit var history: BankRepository
    private val guildId = UUID.randomUUID()
    private val legacyAudits = mutableListOf<BankAudit>()
    private var vaultAllowed = false
    private var personalGold = 0.0
    private var feeRate = 0.0
    private var depositFeeRate = 0.0
    private var rejectDebit = false
    private var rejectJournal = false
    private var rejectCompletion = false
    private var rejectRefund = false
    private var lastTransaction: UUID? = null
    private val balance get() = sql.getBalance(guildId)

    private lateinit var chat: net.lumalyte.lg.interaction.listeners.ChatInputListener

    @BeforeEach fun setup() {
        server = MockBukkit.mock()
        val plugin = MockBukkit.createMockPlugin("Vault")
        player = spyk(server.addPlayer())
        every { player.saveData() } just Runs // MockBukkit does not implement player-file writes.
        mockkStatic(JavaPlugin::class)
        every { JavaPlugin.getProvidingPlugin(any()) } returns plugin
        mockkObject(PluginKeys)
        every { PluginKeys.getPlugin() } returns plugin
        mockkObject(GoldBalanceButton)
        every { GoldBalanceButton.convertToItems(any()) } throws IllegalStateException("Physical delivery forbidden")
        storage = VirtualThreadSQLiteStorage(directory.toFile())
        sql = GuildGoldRepositorySQL(storage)
        seed(1_000)
        val repository = object : GuildGoldRepository by sql {
            override fun prepare(mutation: GuildGoldMutation): GuildGoldPreparation {
                if (rejectJournal) error("Journal unavailable")
                lastTransaction = mutation.transactionId
                return sql.prepare(mutation)
            }
            override fun applyExternalDebit(mutation: GuildGoldMutation, capacity: Long, periodStartEpochMs: Long): GuildGoldResult {
                if (rejectDebit) error("Debit write unavailable")
                return sql.applyExternalDebit(mutation, capacity, periodStartEpochMs)
            }
            override fun completeExternal(transactionId: UUID) =
                !rejectCompletion && sql.completeExternal(transactionId)
            override fun compensateDebit(originalTransactionId: UUID, compensation: GuildGoldMutation,
                capacity: Long, periodStartEpochMs: Long, details: String): GuildGoldResult =
                if (rejectRefund) GuildGoldResult.Failed(originalTransactionId, false)
                else sql.compensateDebit(originalTransactionId, compensation, capacity, periodStartEpochMs, details)
        }
        economy = mockk(relaxed = true)
        server.servicesManager.register(Economy::class.java, economy, plugin, org.bukkit.plugin.ServicePriority.Normal)
        every { economy.getBalance(player) } answers { personalGold }
        every { economy.depositPlayer(player, any<Double>()) } answers {
            assertTrue(org.bukkit.Bukkit.isPrimaryThread())
            personalGold += secondArg<Double>()
            EconomyResponse(secondArg(), personalGold, EconomyResponse.ResponseType.SUCCESS, null)
        }
        val physical = net.lumalyte.lg.infrastructure.services.BukkitPhysicalGoldAdapter(
            { player }, Material.RAW_GOLD, Material.RAW_GOLD_BLOCK, 9,
            net.lumalyte.lg.infrastructure.services.PhysicalGoldJournal(storage))
        val gold = GuildGoldService(repository,
            GuildGoldPolicyProvider { GuildGoldPolicy(1, 100_000, 1.0, 50_000, depositFeeRate, feeRate, 128, 15, 1_000_000, 50_000, false) },
            GuildGoldCapacityProvider { GuildGoldCapacity(1_000_000, 0) },
            authorization = object : net.lumalyte.lg.application.services.GuildGoldAuthorizationPort by
                net.lumalyte.lg.application.services.GuildGoldAuthorizationPort.AllowAll {
                override fun canDepositToVault(playerId: UUID, guildId: UUID) = vaultAllowed
            },
            personalEconomy = VaultPersonalEconomyAdapter({ economy }, { player }) { personalGold.toLong() },
            physicalGold = physical)
        manager = mockk(relaxed = true)
        every { manager.getGoldBalance(any()) } answers { balance }
        history = mockk(relaxed = true)
        every { history.getAuditForGuild(any(), any()) } answers { legacyAudits.toList() }
        val config = MainConfig().apply { bank.withdrawalFeePercent = 0.0 }
        val configService = mockk<ConfigService> { every { loadConfig() } answers {
            config.bank.withdrawalFeePercent = feeRate
            config.bank.maxWithdrawalFee = 15
            config
        } }
        GoldBalanceButton.initialize(plugin, configService)
        bank = BankServiceBukkit(history, mockk(relaxed = true), mockk(relaxed = true),
            mockk(relaxed = true), mockk(relaxed = true), configService,
            mockk(relaxed = true), mockk(relaxed = true), manager, goldService = gold)
        val members = mockk<MemberService>(relaxed = true)
        every { members.hasPermission(any(), any(), any()) } returns true
        lang = mockk {
            every { msg(any(), *anyVararg()) } returns Component.text("localized")
            every { raw(any()) } returns "localized"
        }
        val guild = Guild(guildId, "Payout test", createdAt = Instant.EPOCH)
        stopKoin()
        chat = net.lumalyte.lg.interaction.listeners.ChatInputListener(configService)
        startKoin { modules(module {
            single { chat }
            single { manager }; single { lang }; single { members }; single { physical }
            single<BankService> { bank }; single<GuildService> { mockk(relaxed = true) { every { getGuild(guildId) } returns guild } }
            single<MenuFactory> { mockk(relaxed = true) }
        }) }
        menu = GuildBankMenu(mockk<MenuNavigator>(relaxed = true), player,
            guild, services = javaALegacyMenuServices())
    }

    @AfterEach fun cleanup() {
        storage.connection.close()
        stopKoin()
        unmockkAll()
        MockBukkit.unmock()
    }

    @Suppress("DEPRECATION")
    private fun submitWithdrawal(line: String) {
        menu = spyk(menu)
        every { menu.open() } just Runs
        GuildBankMenu::class.java.getDeclaredMethod("openCustomAmountDialog", TransactionType::class.java)
            .apply { isAccessible = true }.invoke(menu, TransactionType.WITHDRAWAL)
        assertTrue(chat.isInInputMode(player))
        val event = org.bukkit.event.player.AsyncPlayerChatEvent(true, player, line, mutableSetOf())
        chat.onPlayerChatFallbackHighest(event)
        assertTrue(event.isCancelled)
        assertFalse(chat.isInInputMode(player))
        server.scheduler.performTicks(2)
        verify(exactly = 1) { menu.open() }
    }

    @Suppress("DEPRECATION")
    private fun queuedWithdrawal(): org.bukkit.event.player.AsyncPlayerChatEvent {
        menu = spyk(menu)
        every { menu.open() } just Runs
        GuildBankMenu::class.java.getDeclaredMethod("openCustomAmountDialog", TransactionType::class.java)
            .apply { isAccessible = true }.invoke(menu, TransactionType.WITHDRAWAL)
        val event = org.bukkit.event.player.AsyncPlayerChatEvent(true, player, "500", mutableSetOf<org.bukkit.entity.Player>(server.addPlayer()))
        chat.onPlayerChatFallbackLowest(event)
        assertTrue(event.isCancelled)
        return event
    }

    @Test fun replacementPromptDiscardsAlreadyQueuedWithdrawal() {
        queuedWithdrawal()
        val replacement = mockk<net.lumalyte.lg.interaction.listeners.ChatInputHandler>()
        chat.startInputMode(player, replacement)
        server.scheduler.performTicks(2)
        assertEquals(1_000, balance)
        assertEquals(0.0, personalGold)
        assertTrue(chat.stopInputMode(player, replacement))
        verify(exactly = 0) { menu.open() }
    }

    @Test fun legacyAndPaperDeliveryStayPrivateAndExecuteOnlyOnce() {
        val legacy = queuedWithdrawal()
        val paper = mockk<io.papermc.paper.event.player.AsyncChatEvent>(relaxed = true)
        every { paper.player } returns player
        every { paper.message() } returns Component.text("500")
        chat.onPlayerChat(paper)
        verify { paper.isCancelled = true }
        assertTrue(legacy.recipients.isEmpty())
        server.scheduler.performTicks(2)
        assertEquals(500, balance)
        assertEquals(500.0, personalGold)
        verify(exactly = 1) { menu.open() }
    }

    private fun paperReply(cancelled: Boolean = true): AsyncChatEvent {
        val message = Component.text("500")
        return AsyncChatEvent(
            true, player, mutableSetOf<net.kyori.adventure.audience.Audience>(player),
            io.papermc.paper.chat.ChatRenderer.defaultRenderer(), message, message,
            net.kyori.adventure.chat.SignedMessage.system("500", message),
        ).apply { isCancelled = cancelled }
    }

    @Test fun latePaperEventCannotPublishCompletedWithdrawalToParty() {
        val preferences = mockk<PlayerPartyPreferenceRepository>(relaxed = true)
        every { preferences.getByPlayerId(any()) } returns null
        val config = mockk<ConfigService>()
        every { config.loadConfig() } returns MainConfig().apply { partiesEnabled = true }
        val party = PartyChatListener(PartyChatListenerDependencies(
            lazy { mockk() }, lazy { preferences }, lazy { mockk() }, lazy { mockk() },
            lazy { mockk() }, lazy { config }, lazy { chat }, lazy { PluginKeys.getPlugin() }, lazy { lang },
        ))
        val legacy = queuedWithdrawal()
        server.scheduler.performTicks(2)
        assertEquals(500, balance)
        assertFalse(chat.ownsChat(player))
        val modern = paperReply()
        chat.onPlayerChat(modern)
        party.onPlayerChat(modern)
        verify(exactly = 0) { preferences.getByPlayerId(any()) }
        assertTrue(modern.isCancelled && modern.viewers().isEmpty())
        assertTrue(legacy.recipients.isEmpty())
        val ordinary = paperReply(cancelled = false)
        chat.onPlayerChat(ordinary)
        party.onPlayerChat(ordinary)
        val playerId = player.uniqueId
        verify(exactly = 1) { preferences.getByPlayerId(playerId) }
    }

    @Test fun delayedChatPhasesCannotSubmitToANewerPrompt() {
        val legacy = queuedWithdrawal()
        val replacement = mockk<ChatInputHandler>(relaxed = true)
        chat.startInputMode(player, replacement)
        chat.onPlayerChatFallbackHighest(legacy)
        chat.onPlayerChat(paperReply())
        server.scheduler.performTicks(2)
        verify(exactly = 0) { replacement.onChatInput(any(), any()) }
        assertTrue(chat.isInInputMode(player))
        assertEquals(1_000, balance)
        chat.onPlayerChat(paperReply(cancelled = false))
        server.scheduler.performTicks(2)
        verify(exactly = 1) { replacement.onChatInput(player, "500") }
    }

    private fun openOtherInventory(cancelled: Boolean = false) {
        val view = mockk<org.bukkit.inventory.InventoryView>()
        val top = server.createInventory(null, 9)
        every { view.topInventory } returns top
        every { view.player } returns player
        val event = org.bukkit.event.inventory.InventoryOpenEvent(view)
        event.isCancelled = cancelled
        server.pluginManager.callEvent(event)
    }

    @Test fun anotherInventoryRevokesQueuedBankInputWithoutReopening() {
        server.pluginManager.registerEvents(chat, PluginKeys.getPlugin())
        val legacy = queuedWithdrawal()
        openOtherInventory()
        server.scheduler.performTicks(2)
        assertEquals(1_000, balance)
        assertEquals(0.0, personalGold)
        assertTrue(legacy.isCancelled && legacy.recipients.isEmpty())
        assertFalse(chat.ownsChat(player))
        verify(exactly = 0) { menu.open() }
        verify { lang.msg("menu.bank.chat_input.cancelled") }
    }

    @Test fun deniedOpenAndUnrelatedPromptsAreUnaffected() {
        server.pluginManager.registerEvents(chat, PluginKeys.getPlugin())
        queuedWithdrawal()
        openOtherInventory(cancelled = true)
        server.scheduler.performTicks(2)
        assertEquals(500, balance)
        verify(exactly = 1) { menu.open() }
        val unrelated = mockk<ChatInputHandler>()
        chat.startInputMode(player, unrelated)
        openOtherInventory()
        assertTrue(chat.stopInputMode(player, unrelated))
    }

    @Test fun switchingGuildRevokesScheduledQuickDeposit() {
        player.inventory.addItem(ItemStack(Material.RAW_GOLD, 40))
        GuildBankMenu::class.java.getDeclaredMethod("handleQuickAction", Int::class.javaPrimitiveType,
            Boolean::class.javaPrimitiveType).apply { isAccessible = true }.invoke(menu, 40, true)
        menu.passData(Guild(UUID.randomUUID(), "Different", createdAt = Instant.EPOCH))
        server.scheduler.performTicks(3)
        assertEquals(40, player.inventory.storageContents.filterNotNull()
            .filter { it.type == Material.RAW_GOLD }.sumOf { it.amount })
        assertEquals(1_000, balance)
    }

    @Test fun switchingGuildRevokesPendingWithdrawalBeforeRebinding() {
        queuedWithdrawal()
        assertTrue(chat.ownsChat(player))
        menu.passData(Guild(UUID.randomUUID(), "Different", createdAt = Instant.EPOCH))
        assertFalse(chat.ownsChat(player))
        server.scheduler.performTicks(2)
        assertEquals(1_000, balance)
        verify(exactly = 0) { menu.open() }
    }

    @Suppress("DEPRECATION")
    @Test fun customDepositAndCancelReopenWithoutAccumulatingQuitListeners() {
        fun quitListeners() = org.bukkit.event.player.PlayerQuitEvent.getHandlerList()
            .registeredListeners.count { (it.listener as Any) === menu }
        // InventoryFramework's global Bukkit adapter is shared across MockBukkit servers.
        // Dispatch through the actual chest and pane so the test is independent of test order.
        val gui = GuildBankMenu::class.java.getDeclaredField("gui").apply { isAccessible = true }
            .get(menu) as com.github.stefvanschie.inventoryframework.gui.type.ChestGui
        fun reply(line: String, slot: Int = 15) {
            val click = InventoryClickEvent(player.openInventory, InventoryType.SlotType.CONTAINER, slot,
                ClickType.LEFT, InventoryAction.PICKUP_ALL)
            gui.click(click)
            assertTrue(click.isCancelled)
            assertTrue(chat.isInInputMode(player))
            val event = org.bukkit.event.player.AsyncPlayerChatEvent(true, player, line, mutableSetOf<org.bukkit.entity.Player>(player))
            chat.onPlayerChatFallbackLowest(event)
            assertTrue(event.isCancelled && event.recipients.isEmpty())
            server.scheduler.performTicks(2)
            assertFalse(chat.ownsChat(player))
            assertEquals(36, player.openInventory.topInventory.size)
        }
        player.inventory.addItem(ItemStack(Material.RAW_GOLD, 40))
        menu.open()
        val initial = quitListeners()
        reply("40")
        assertEquals(1_040, balance)
        assertEquals(initial, quitListeners())
        reply("cancel")
        reply("1,2")
        assertEquals(1_040, balance)
        reply("1_000", slot = 24)
        verify { lang.msg("menu.bank.chat_input.deposit_prompt") }
        verify { lang.msg("menu.bank.chat_input.withdraw_prompt") }
        verify { lang.msg("menu.bank.chat_input.numbers_only") }
        assertEquals(40, balance)
        assertEquals(1_000.0, personalGold)
        assertEquals(initial, quitListeners())
        player.closeInventory()
        assertEquals(0, quitListeners())
    }

    @Test fun customWithdrawalUsesAccountOnce() {
        submitWithdrawal("1,000")
        assertEquals(0, balance)
        assertEquals(1_000.0, personalGold)
    }

    @Test fun cancellingCustomWithdrawalLeavesBalancesUntouched() {
        submitWithdrawal("cancel")
        assertEquals(1_000, balance)
        assertEquals(0.0, personalGold)
    }

    @Test fun creditsFullInventoryAccount() {
        val contents = Array(36) { ItemStack(Material.STONE, 64) }
        player.inventory.storageContents = contents
        assertTrue(withdraw())
        assertEquals(0, balance)
        assertEquals(1_000.0, personalGold)
        assertEquals(contents.toList(), player.inventory.storageContents.toList())
        verify(exactly = 0) { GoldBalanceButton.convertToItems(any()) }
    }

    @Test fun physicalOnlyBankMenuOpensWithoutEconomyProvider() {
        server.servicesManager.unregisterAll(PluginKeys.getPlugin())
        val unavailableBank = BankServiceBukkit(history, mockk(relaxed = true), mockk(relaxed = true),
            mockk(relaxed = true), mockk(relaxed = true), mockk { every { loadConfig() } returns MainConfig() },
            mockk(relaxed = true), mockk(relaxed = true), manager,
            goldService = GuildGoldService(sql,
                GuildGoldPolicyProvider { GuildGoldPolicy(1, 100_000, 1.0, 50_000, 0.0, 0.0, 128, 15, 1_000_000, 50_000, false) },
                GuildGoldCapacityProvider { GuildGoldCapacity(1_000_000, 0) }))
        assertFalse(unavailableBank.isEconomyAvailable())
        io.mockk.clearMocks(lang, answers = false)
        org.koin.core.context.loadKoinModules(module { single<BankService> { unavailableBank } })
        menu = GuildBankMenu(mockk(relaxed = true), player, Guild(guildId, "Physical only", createdAt = Instant.EPOCH), services = javaALegacyMenuServices())
        menu.open()
        assertEquals(36, player.openInventory?.topInventory?.size, "Physical-only bank must open in the approved four-row shell")
        verify { lang.msg("menu.bank.personal_unavailable") }
        verify(exactly = 0) { lang.msg("menu.bank.unavailable.title") }
        assertFalse(withdraw())
        assertEquals(1_000, balance)
        assertEquals(0.0, personalGold)
    }

    private fun enableWallet() {
        personalGold = 4084.0
        every { economy.withdrawPlayer(player, any<Double>()) } answers {
            assertTrue(org.bukkit.Bukkit.isPrimaryThread())
            val charge = secondArg<Double>()
            assertTrue(charge <= personalGold)
            personalGold -= charge
            EconomyResponse(charge, personalGold, EconomyResponse.ResponseType.SUCCESS, null)
        }
    }

    @Test fun walletChargesOnceIncludingFeeAndNeverUsesInventory() {
        enableWallet()
        depositFeeRate = 0.1
        player.inventory.addItem(ItemStack(Material.RAW_GOLD, 17))
        val amount = bank.getMaxWalletDeposit(guildId, player.uniqueId).toInt()
        val cost = requireNotNull(bank.quoteWalletDeposit(guildId, amount))
        assertTrue(cost in 4083..4084 && amount < cost)
        assertTrue(requireNotNull(bank.quoteWalletDeposit(guildId, amount + 1)) > 4084)
        val wallet = WalletDepositMenu(bank, player, guildId, "Test", false)
        wallet.confirm(amount, cost)
        wallet.confirm(amount, cost)
        assertEquals(4084.0 - cost, personalGold)
        assertEquals(1000L + amount, balance.toLong())
        assertEquals(17, player.inventory.storageContents.filterNotNull().sumOf { it.amount })
    }

    @Test fun changedQuoteAndMissingVaultPermissionNeverDebitWallet() {
        enableWallet()
        val cost = requireNotNull(bank.quoteWalletDeposit(guildId, 100))
        depositFeeRate = 0.1
        assertTrue(bank.depositWallet(guildId, player.uniqueId, 100, cost, false) is net.lumalyte.lg.domain.gold.GuildGoldResult.Rejected)
        // The test service allows bank transfers but has no explicit vault permission.
        assertTrue(bank.depositWallet(guildId, player.uniqueId, 100, 110, true) is net.lumalyte.lg.domain.gold.GuildGoldResult.Rejected)
        assertEquals(4084.0, personalGold)
        assertEquals(1000, balance)
        verify(exactly = 0) { economy.withdrawPlayer(player, any<Double>()) }
    }

    @Test fun authorizedVaultWalletDepositCreditsSameBankWithNoPhysicalGold() {
        enableWallet()
        vaultAllowed = true
        menu.open()
        val wallet = WalletDepositMenu(bank, player, guildId, "Test", true)
        wallet.open()
        server.scheduler.performTicks(2)
        assertEquals(Material.GOLD_NUGGET, player.openInventory.topInventory.getItem(0)?.type)
        assertEquals(Material.ENDER_CHEST, player.openInventory.topInventory.getItem(16)?.type)
        wallet.confirm(250, 250)
        assertEquals(3834.0, personalGold)
        assertEquals(1250, balance)
        assertEquals(0, player.inventory.storageContents.filterNotNull().sumOf { it.amount })
    }

    @Test fun combinedBalanceCannotFundWalletDepositFromInventory() {
        enableWallet()
        personalGold = 10.0
        player.inventory.addItem(ItemStack(Material.RAW_GOLD, 50))
        every { economy.getBalance(player) } returns 60.0
        assertEquals(10L, bank.getMaxWalletDeposit(guildId, player.uniqueId))
        assertTrue(bank.depositWallet(guildId, player.uniqueId, 40, 40, false) is net.lumalyte.lg.domain.gold.GuildGoldResult.Rejected)
        verify(exactly = 0) { economy.withdrawPlayer(player, any<Double>()) }
        assertEquals(1000, balance)
    }

    @Test fun bankOffersVirtualGoldWhenInventoryIsEmpty() {
        personalGold = 4084.0
        menu.open()
        assertEquals(Material.ENDER_CHEST, player.openInventory.topInventory.getItem(14)?.type)
    }

    @Test fun switchingToWalletCannotCommitItemsAddedBeforeNextTick() {
        enableWallet()
        val deposit = GoldDepositMenu(PluginKeys.getPlugin() as JavaPlugin, player, guildId, "Test",
            manager, mockk(relaxed = true), services = javaALegacyMenuServices())
        deposit.open()
        val inventory = player.openInventory.topInventory
        val click = mockk<org.bukkit.event.inventory.InventoryClickEvent>(relaxed = true)
        every { click.whoClicked } returns player
        every { click.clickedInventory } returns inventory
        every { click.slot } returns 11
        every { click.isLeftClick } returns true
        every { click.isShiftClick } returns false
        deposit.onInventoryClick(click)
        verify { click.isCancelled = true }
        inventory.setItem(0, ItemStack(Material.RAW_GOLD, 40))
        server.scheduler.performTicks(2)
        assertEquals(1000, balance)
        assertEquals(inventory, player.openInventory.topInventory)
        assertEquals(40, inventory.getItem(0)?.amount)
        inventory.setItem(0, null)
        deposit.onInventoryClick(click)
        server.scheduler.performTicks(2)
        assertEquals(Material.BARRIER, player.openInventory.topInventory.getItem(18)?.type)
        player.closeInventory()
        assertEquals(1000, balance)
        verify(exactly = 0) { economy.withdrawPlayer(player, any<Double>()) }
    }

    @Test fun vaultOffersVirtualGoldWhenInventoryIsEmpty() {
        personalGold = 4084.0
        GoldDepositMenu(PluginKeys.getPlugin() as JavaPlugin, player, guildId, "Test",
            manager, mockk(relaxed = true), services = javaALegacyMenuServices()).open()
        assertEquals(Material.ENDER_CHEST, player.openInventory.topInventory.getItem(11)?.type)
    }

    @Test fun physicalDepositUsesCanonicalBalanceAndDoesNotMutateManager() {
        player.inventory.addItem(ItemStack(Material.RAW_GOLD, 40))
        val result = GuildBankMenu::class.java.getDeclaredMethod("handleDeposit", Int::class.javaPrimitiveType)
            .apply { isAccessible = true }.invoke(menu, 40) as Boolean
        assertTrue(result)
        assertEquals(1_040, balance)
        assertEquals(0, player.inventory.storageContents.filterNotNull().filter { it.type == Material.RAW_GOLD }.sumOf { it.amount })
    }

    @Test fun physicalWithdrawalMenuUsesCanonicalServiceAndDeliversItems() {
        val physicalMenu = GoldWithdrawMenu(PluginKeys.getPlugin() as JavaPlugin, player, guildId, "Test",
            manager, mockk(relaxed = true), services = javaALegacyMenuServices())
        GoldWithdrawMenu::class.java.getDeclaredMethod("confirmWithdrawal", Long::class.javaPrimitiveType)
            .apply { isAccessible = true }.invoke(physicalMenu, 18L)
        assertEquals(982, balance)
        assertEquals(2, player.inventory.storageContents.filterNotNull()
            .filter { it.type == Material.RAW_GOLD_BLOCK }.sumOf { it.amount })
        assertEquals(0.0, personalGold)
    }

    @Test fun physicalWithdrawalShowsCappedFeeBeforeAndAfterTransfer() {
        feeRate = 0.02
        val plain = net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText()
        every { lang.msg("menu.bank.feedback.withdraw_preview", *anyVararg()) } answers {
            Component.text((args[1] as Array<*>).joinToString())
        }
        val physicalMenu = GoldWithdrawMenu(PluginKeys.getPlugin() as JavaPlugin, player, guildId, "Test",
            manager, mockk(relaxed = true), services = javaALegacyMenuServices())
        physicalMenu.open()
        val lore = player.openInventory.topInventory.getItem(22)!!.itemMeta.lore()!!
        assertTrue(lore.any { plain.serialize(it).contains("985") && plain.serialize(it).contains("15") && plain.serialize(it).contains("1000") })
        GoldWithdrawMenu::class.java.getDeclaredMethod("confirmWithdrawal", Long::class.javaPrimitiveType)
            .apply { isAccessible = true }.invoke(physicalMenu, 985L)
        assertEquals(0, balance)
        verify { lang.msg("menu.bank.feedback.physical_withdraw_success", "amount" to 985L,
            "fee" to 15L, "total" to 1000L, "guild" to "Test") }
    }

    @Test fun vaultDepositAllMenuUsesCanonicalService() {
        player.inventory.addItem(ItemStack(Material.RAW_GOLD, 40))
        val depositMenu = GoldDepositMenu(PluginKeys.getPlugin() as JavaPlugin, player, guildId, "Test",
            manager, mockk(relaxed = true), services = javaALegacyMenuServices())
        GoldDepositMenu::class.java.getDeclaredMethod("depositAllGold")
            .apply { isAccessible = true }.invoke(depositMenu)
        assertEquals(1_040, balance)
        assertEquals(0, player.inventory.storageContents.filterNotNull().sumOf { it.amount })
    }

    @Test fun draggedDepositCreditsCanonicalBalanceOnClose() {
        val depositMenu = GoldDepositMenu(PluginKeys.getPlugin() as JavaPlugin, player, guildId, "Test",
            manager, mockk(relaxed = true), services = javaALegacyMenuServices())
        depositMenu.open()
        player.openInventory.topInventory.setItem(0, ItemStack(Material.RAW_GOLD, 40))
        player.closeInventory()
        assertEquals(1_040, balance)
        assertEquals(0, player.inventory.storageContents.filterNotNull().sumOf { it.amount })
    }

    @Test fun rejectedDraggedDepositReturnsItems() {
        legacyAudits += BankAudit(id = UUID.randomUUID(), guildId = guildId,
            actorId = player.uniqueId, action = AuditAction.PAYOUT_PENDING,
            transactionId = UUID.randomUUID(), details = "Pending")
        val depositMenu = GoldDepositMenu(PluginKeys.getPlugin() as JavaPlugin, player, guildId, "Test",
            manager, mockk(relaxed = true), services = javaALegacyMenuServices())
        depositMenu.open()
        player.openInventory.topInventory.setItem(0, ItemStack(Material.RAW_GOLD, 40))
        player.closeInventory()
        assertEquals(1_000, balance)
        assertEquals(40, player.inventory.storageContents.filterNotNull().sumOf { it.amount })
    }

    @Test fun disconnectReturnsDraggedItemsWithoutCrediting() {
        val depositMenu = GoldDepositMenu(PluginKeys.getPlugin() as JavaPlugin, player, guildId, "Test",
            manager, mockk(relaxed = true), services = javaALegacyMenuServices())
        depositMenu.open()
        player.openInventory.topInventory.setItem(0, ItemStack(Material.RAW_GOLD, 40))
        val quitting = player
        depositMenu.onPlayerQuit(mockk { every { getPlayer() } returns quitting })
        assertEquals(1_000, balance)
        assertEquals(40, player.inventory.storageContents.filterNotNull().sumOf { it.amount })
    }

    @Test fun vaultShiftDepositUsesCanonicalService() {
        player.inventory.addItem(ItemStack(Material.RAW_GOLD, 40))
        val listener = net.lumalyte.lg.interaction.listeners.VaultInventoryListener(
            PluginKeys.getPlugin() as JavaPlugin, manager, mockk(relaxed = true),
            net.lumalyte.lg.config.VaultConfig(), mockk(relaxed = true), mockk(relaxed = true), mockk(relaxed = true),
            mockk(relaxed = true),
            lang = lazy { org.koin.core.context.GlobalContext.get().get<net.badgersmc.nexus.i18n.LangService>() },
            bankService = lazy { org.koin.core.context.GlobalContext.get().get<net.lumalyte.lg.application.services.BankService>() },
            menuServices = { net.lumalyte.lg.interaction.testListenerVaultMenuServices() },
        )
        listener.javaClass.getDeclaredMethod("depositAllGold", org.bukkit.entity.Player::class.java,
            UUID::class.java, String::class.java).apply { isAccessible = true }.invoke(listener, player, guildId, "Test")
        assertEquals(1_040, balance)
        assertEquals(0, player.inventory.storageContents.filterNotNull().sumOf { it.amount })
        verify { lang.msg("menu.bank.feedback.deposit_success", "amount" to 40L) }
    }

    @Test fun canonicalSystemDebitRemainsAppliedWhenHistoryWriteThrows() {
        every { history.recordTransaction(any()) } throws IllegalStateException("History unavailable")
        val transaction = UUID.randomUUID()
        assertTrue(bank.deductFromGuildBank(transaction, guildId, 100, "System cost"))
        assertEquals(900, balance)
        assertTrue(bank.deductFromGuildBank(transaction, guildId, 100, "System cost"))
        assertEquals(900, balance)
        verify(atLeast = 1) { history.recordTransaction(any()) }
    }

    @Test fun rejectedPayoutRefundsGuild() {
        rejectPayout()
        assertFalse(withdraw())
        assertEquals(1_000, balance)
        assertEquals(0.0, personalGold)
    }

    @Test fun physicalDepositRejectionPreservesItems() {
        player.inventory.addItem(ItemStack(Material.RAW_GOLD, 40))
        val before = player.inventory.storageContents.map { it?.clone() }
        val result = bank.depositPhysical(PhysicalGoldRequest(
            UUID.randomUUID(), guildId, player.uniqueId, 100_001, "Over transaction limit"))
        assertTrue(result is GuildGoldResult.Rejected)
        assertEquals(1_000, balance)
        assertEquals(before, player.inventory.storageContents.toList())
    }

    @Test fun legacyPendingPayoutBlocksPhysicalDepositWithoutRemovingItems() {
        legacyAudits += BankAudit(id = UUID.randomUUID(), guildId = guildId,
            actorId = player.uniqueId, action = AuditAction.PAYOUT_PENDING,
            transactionId = UUID.randomUUID(), details = "Unresolved previous payout")
        player.inventory.addItem(ItemStack(Material.RAW_GOLD, 40))
        val result = bank.depositPhysical(PhysicalGoldRequest(
            UUID.randomUUID(), guildId, player.uniqueId, 40, "Blocked deposit"))
        assertTrue(result is GuildGoldResult.Failed && !result.compensationSucceeded)
        assertEquals(1_000, balance)
        assertEquals(40, player.inventory.storageContents.filterNotNull().sumOf { it.amount })
    }

    @Test fun rejectionRefundsFee() {
        feeRate = 0.02
        rejectPayout()
        quickWithdrawAll()
        assertEquals(1_000, balance)
        assertEquals(0.0, personalGold)
        assertEquals(GuildGoldOperationStatus.COMPENSATED, operationStatus())
    }

    @Test fun thrownPayoutRefundsGuild() {
        every { economy.depositPlayer(player, any<Double>()) } throws IllegalStateException("Before credit")
        assertFalse(withdraw())
        assertEquals(1_000, balance)
        assertEquals(0.0, personalGold)
        assertEquals(GuildGoldOperationStatus.COMPENSATED, operationStatus())
    }

    @Test fun balanceLookupFailureRejects() {
        every { economy.getBalance(player) } throws UnsupportedOperationException("Balance unavailable")
        assertEquals(BankWithdrawalResult.Rejected, bank.withdrawOutcome(guildId, player.uniqueId, 1_000))
        assertEquals(1_000, balance)
        verify(exactly = 0) { economy.depositPlayer(player, any<Double>()) }
    }

    @Test fun failedDebitWriteBlocksPayout() {
        rejectDebit = true
        assertFalse(withdraw())
        assertEquals(1_000, balance)
        verify(exactly = 0) { economy.depositPlayer(player, any<Double>()) }
        assertEquals(GuildGoldOperationStatus.PREPARED, operationStatus())
    }

    @Test fun journalPrecedesPayout() {
        every { economy.depositPlayer(player, any<Double>()) } answers {
            assertEquals(0, balance)
            assertEquals(GuildGoldOperationStatus.BALANCE_APPLIED, operationStatus())
            personalGold += secondArg<Double>()
            EconomyResponse(secondArg(), personalGold, EconomyResponse.ResponseType.SUCCESS, null)
        }
        assertTrue(withdraw())
        assertEquals(GuildGoldOperationStatus.APPLIED, operationStatus())
    }

    @Test fun legacyPendingOperationBlocksRetry() {
        val transactionId = UUID.randomUUID()
        legacyAudits += BankAudit(transactionId = transactionId, guildId = guildId,
            actorId = player.uniqueId, action = AuditAction.PAYOUT_PENDING, details = "Interrupted legacy payout")
        assertEquals(BankWithdrawalResult.Ambiguous(transactionId),
            bank.withdrawOutcome(guildId, player.uniqueId, 100))
        assertEquals(1_000, balance)
        verify(exactly = 0) { economy.depositPlayer(player, any<Double>()) }
    }

    @Test fun failedJournalPreventsDebit() {
        rejectJournal = true
        assertFalse(withdraw())
        assertEquals(1_000, balance)
        verify(exactly = 0) { economy.depositPlayer(player, any<Double>()) }
    }

    @Test fun failedCompletionRecordBlocksRetryWithoutSecondPayout() {
        rejectCompletion = true
        val first = bank.withdrawOutcome(guildId, player.uniqueId, 100)
        assertTrue(first is BankWithdrawalResult.Ambiguous)
        assertEquals(first, bank.withdrawOutcome(guildId, player.uniqueId, 100))
        assertEquals(900, balance)
        assertEquals(100.0, personalGold)
    }

    @Test fun confirmedRefundAllowsLaterWithdrawal() {
        rejectPayout()
        assertEquals(BankWithdrawalResult.Rejected, bank.withdrawOutcome(guildId, player.uniqueId, 100))
        every { economy.depositPlayer(player, any<Double>()) } answers {
            personalGold += secondArg<Double>()
            EconomyResponse(secondArg(), personalGold, EconomyResponse.ResponseType.SUCCESS, null)
        }
        assertTrue(bank.withdrawOutcome(guildId, player.uniqueId, 100) is BankWithdrawalResult.Completed)
        assertEquals(900, balance)
        assertEquals(100.0, personalGold)
    }

    @Test fun failedRefundWriteRequiresReview() {
        rejectRefund = true
        rejectPayout()
        assertFalse(withdraw())
        assertEquals(0, balance)
        verify { lang.msg("menu.bank.feedback.withdraw_pending", *anyVararg()) }
    }

    @Test fun activityAuditFailureDoesNotHideCompletedPayment() {
        every { history.recordTransaction(any()) } throws UnsupportedOperationException("History unavailable")
        assertTrue(withdraw())
        assertEquals(0, balance)
        assertEquals(1_000.0, personalGold)
    }

    @Test fun successOverlayUsesOneMinusSign() {
        assertTrue(withdraw())
        verify { lang.msg("menu.bank.overlay.success.amount", "amount" to "-1000") }
    }

    @Test fun quickActionCreditsLiveBalance() {
        seed(1_000)
        quickWithdrawAll()
        assertEquals(0, balance)
        assertEquals(2_000.0, personalGold)
    }

    @Test fun depositAllUsesPhysicalGoldIncludingFeeWithoutVaultProvider() {
        depositFeeRate = 0.1
        server.servicesManager.unregisterAll(PluginKeys.getPlugin())
        player.inventory.addItem(ItemStack(Material.RAW_GOLD, 44))
        GuildBankMenu::class.java.getDeclaredMethod("handleQuickAction", Int::class.javaPrimitiveType,
            Boolean::class.javaPrimitiveType).apply { isAccessible = true }.invoke(menu, -1, true)
        server.scheduler.performTicks(2)
        assertEquals(1_040, balance)
        assertEquals(0, player.inventory.storageContents.filterNotNull().sumOf { it.amount })
        assertEquals(0.0, personalGold)
    }

    @Test fun withdrawAllIncludesFees() {
        feeRate = 0.02
        quickWithdrawAll()
        assertEquals(0, balance)
        assertEquals(985.0, personalGold)
    }

    @Test fun creditedExceptionAvoidsRefund() {
        every { economy.depositPlayer(player, any<Double>()) } answers {
            personalGold += secondArg<Double>()
            error("After credit")
        }
        assertFalse(withdraw())
        assertEquals(0, balance)
        assertEquals(1_000.0, personalGold)
        assertEquals(GuildGoldOperationStatus.BALANCE_APPLIED, operationStatus())
        verify { lang.msg("menu.bank.feedback.withdraw_pending", *anyVararg()) }
        verify(exactly = 0) { lang.msg("menu.bank.overlay.error.retry", *anyVararg()) }
    }

    private fun seed(amount: Long) {
        sql.apply(GuildGoldMutation(UUID.randomUUID(), guildId, player.uniqueId,
            GuildGoldRoute.SYSTEM, GuildGoldDirection.CREDIT, amount, 0, "seed"), 1_000_000, null)
    }
    private fun operationStatus() = sql.findOperation(requireNotNull(lastTransaction))?.status
    private fun rejectPayout() {
        every { economy.depositPlayer(player, any<Double>()) } returns
            EconomyResponse(0.0, 0.0, EconomyResponse.ResponseType.FAILURE, "Rejected")
    }
    private fun withdraw(): Boolean = GuildBankMenu::class.java.getDeclaredMethod("handleWithdrawal",
        Int::class.javaPrimitiveType).apply { isAccessible = true }.invoke(menu, 1_000) as Boolean
    private fun quickWithdrawAll() {
        GuildBankMenu::class.java.getDeclaredMethod("handleQuickAction", Int::class.javaPrimitiveType,
            Boolean::class.javaPrimitiveType).apply { isAccessible = true }.invoke(menu, -1, false)
        server.scheduler.performTicks(2)
    }
}
