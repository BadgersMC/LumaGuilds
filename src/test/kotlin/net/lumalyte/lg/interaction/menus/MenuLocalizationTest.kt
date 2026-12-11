package net.lumalyte.lg.interaction.menus

import net.lumalyte.lg.infrastructure.i18n.LocaleSourceScanner
import org.junit.jupiter.api.Test
import java.io.File
import java.nio.file.Path
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class MenuLocalizationTest {
    private val sourceRoot = Path.of(System.getProperty("user.dir"))
        .resolve("src/main/kotlin/net/lumalyte/lg/interaction/menus")

    private val javaMenuRoots = listOf(
        sourceRoot.resolve("guild"),
        sourceRoot.resolve("bank"),
        sourceRoot.resolve("claim"),
        sourceRoot.resolve("common/ConfirmationMenu.kt"),
        sourceRoot.resolve("recruitment"),
        sourceRoot.resolve("vault"),
        sourceRoot.resolve("diplomacy"),
        sourceRoot.resolve("war"),
        sourceRoot.resolve("quest"),
        sourceRoot.resolve("progression"),
        sourceRoot.resolve("prestige"),
        sourceRoot.resolve("achievements"),
        sourceRoot.resolve("member"),
        sourceRoot.resolve("rank"),
        sourceRoot.resolve("home"),
        sourceRoot.resolve("leaderboard"),
    )

    /**
     * Bedrock forms live in the legacy `menus/bedrock` folder or in a `bedrock` subpackage of a feature
     * package (for example `menus/bank/history/bedrock`). Classification is by path segment so that
     * feature-nested Bedrock forms keep Bedrock rules and never leak into the Java inventory scans.
     */
    private fun isBedrockSource(path: Path): Boolean {
        val relative = sourceRoot.toAbsolutePath().normalize().relativize(path.toAbsolutePath().normalize())
        return relative.any { it.toString() == "bedrock" }
    }

    private fun menuSources(): List<File> = sourceRoot.toFile()
        .walkTopDown()
        .filter { it.isFile && it.extension == "kt" }
        .toList()

    @Test
    fun `feature nested menus stay inside the matching localization scans`() {
        val bedrockNames = menuSources().filter { isBedrockSource(it.toPath()) }.map { it.name }.toSet()
        val javaNames = menuSources().filterNot { isBedrockSource(it.toPath()) }.map { it.name }.toSet()
        val javaScanned = javaMenuRoots.flatMap { root ->
            root.toFile().walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()
        }.filterNot { isBedrockSource(it.toPath()) }.map { it.name }.toSet()

        val expectedBedrock = setOf(
            "BedrockGuildControlPanelMenu.kt",
            "BedrockGuildBankMenu.kt",
            "BedrockGuildBankTransactionHistoryMenu.kt",
            "BedrockGuildBankStatisticsMenu.kt",
            "BedrockGuildMemberContributionsMenu.kt",
            "BedrockGuildBankAutomationMenu.kt",
            "BedrockGuildBankBudgetMenu.kt",
            "BedrockGuildBankSecurityMenu.kt",
            "BedrockBankSettingsEditor.kt",
            "BedrockClaimCreationMenu.kt",
            "BedrockClaimFlagMenu.kt",
            "BedrockClaimIconMenu.kt",
            "BedrockClaimListMenu.kt",
            "BedrockClaimManagementMenu.kt",
            "BedrockClaimNamingMenu.kt",
            "BedrockClaimPermissionEditor.kt",
            "BedrockClaimPermissionLabels.kt",
            "BedrockClaimPlayerMenu.kt",
            "BedrockClaimPlayerPermissionsMenu.kt",
            "BedrockClaimTransferMenu.kt",
            "BedrockClaimTransferNamingMenu.kt",
            "BedrockClaimTrustMenu.kt",
            "BedrockClaimWidePermissionsMenu.kt",
            "BedrockEditToolController.kt",
            "BedrockEditToolMenu.kt",
            "BedrockGuildRecruitmentMenu.kt",
            "BedrockJoinRequirementsMenu.kt",
            "BedrockLfgBrowserMenu.kt",
            "BedrockGuildRelationBrowserMenu.kt",
            "BedrockGuildDiplomacyHistoryMenu.kt",
            "BedrockGuildRelationsMenu.kt",
            "BedrockGuildWarDeclarationMenu.kt",
            "BedrockGuildWarManagementMenu.kt",
            "BedrockPeaceAgreementMenu.kt",
            "BedrockGuildQuestsMenu.kt",
            "BedrockGuildQuestLeaderboardMenu.kt",
            "BedrockGuildProgressionInfoMenu.kt",
            "BedrockPrestigeConfirmationMenu.kt",
            "BedrockPrestigeSelectionMenu.kt",
            "BedrockPrestigeThemeMenu.kt",
            "BedrockGuildMemberManagementMenu.kt",
            "BedrockGuildMemberRankMenu.kt",
            "BedrockGuildMemberRankConfirmationMenu.kt",
            "BedrockGuildPromotionMenu.kt",
            "BedrockGuildRankListMenu.kt",
            "BedrockGuildRankManagementMenu.kt",
            "BedrockRankCreationMenu.kt",
            "BedrockRankEditMenu.kt",
            "BedrockGuildHomeMenu.kt",
            "BedrockHomeAccessMenu.kt",
            "BedrockAllyHomeAccessMenu.kt",
            "BedrockGuildLeaderboardMenu.kt",
        )
        val expectedJava = setOf(
            "GuildControlPanelMenu.kt",
            "GuildBankMenu.kt",
            "GuildBankWithdrawal.kt",
            "GuildBankTransactionHistoryMenu.kt",
            "GuildBankStatisticsMenu.kt",
            "GuildMemberContributionsMenu.kt",
            "GuildBankAutomationMenu.kt",
            "GuildBankBudgetMenu.kt",
            "GuildBankSecurityMenu.kt",
            "ClaimCreationMenu.kt",
            "ClaimNamingMenu.kt",
            "ClaimFlagMenu.kt",
            "ClaimIconMenu.kt",
            "ClaimListMenu.kt",
            "ClaimManagementMenu.kt",
            "ClaimWidePermissionsMenu.kt",
            "ClaimPlayerPermissionsMenu.kt",
            "ClaimPlayerMenu.kt",
            "ClaimPlayerSearchMenu.kt",
            "ClaimRenamingMenu.kt",
            "EditToolMenu.kt",
            "ClaimTransferMenu.kt",
            "ClaimTransferNamingMenu.kt",
            "ClaimTrustMenu.kt",
            "GoldDepositMenu.kt",
            "GoldWithdrawMenu.kt",
            "GuildRecruitmentMenu.kt",
            "RecruitmentDialogMenu.kt",
            "RecruitmentController.kt",
            "JoinRequirementsMenu.kt",
            "LfgBrowserMenu.kt",
            "AllianceRequestMenu.kt",
            "AlliesListMenu.kt",
            "GuildRelationBrowserMenu.kt",
            "EnemiesListMenu.kt",
            "EnemyDeclarationMenu.kt",
            "DiplomacyHistoryText.kt",
            "GuildDiplomacyHistoryMenu.kt",
            "GuildRelationsMenu.kt",
            "GuildRelationsOverviewMenu.kt",
            "IncomingRequestsMenu.kt",
            "OutgoingRequestsMenu.kt",
            "TruceRequestMenu.kt",
            "GuildWarAcceptanceMenu.kt",
            "GuildWarDeclarationMenu.kt",
            "WarGuildSelectionMenu.kt",
            "WarObjectivesSelectionMenu.kt",
            "GuildWarManagementMenu.kt",
            "PeaceAgreementMenu.kt",
            "GuildQuestsMenu.kt",
            "GuildQuestDialogPage.kt",
            "GuildQuestDetailMenu.kt",
            "GuildQuestLeaderboardMenu.kt",
            "GuildProgressionMenu.kt",
            "GuildPrestigeConfirmationMenu.kt",
            "GuildPrestigeThemeMenu.kt",
            "GuildAchievementsMenu.kt",
            "GuildMemberManagementMenu.kt",
            "MemberManagementSort.kt",
            "GuildMemberRankMenu.kt",
            "GuildMemberRankConfirmationMenu.kt",
            "GuildPromotionMenu.kt",
            "GuildRankListMenu.kt",
            "GuildRankManagementMenu.kt",
            "RankCreationMenu.kt",
            "RankEditMenu.kt",
            "PermissionCategoryMenu.kt",
            "RankPermissionCatalog.kt",
            "RankIconMaterial.kt",
            "GuildHomeMenu.kt",
            "AlliedHomesMenu.kt",
            "HomeAccessMenu.kt",
            "AllyHomeAccessMenu.kt",
            "AllyHomeVisitorMenu.kt",
            "GuildLeaderboardDialogMenu.kt",
            "GuildLeaderboardSnapshot.kt",
        )

        assertEquals(emptySet<String>(), expectedBedrock - bedrockNames, "Bedrock forms missing from Bedrock scans")
        assertEquals(emptySet<String>(), expectedJava - javaNames, "Java menus missing from Java scans")
        assertEquals(emptySet<String>(), expectedJava - javaScanned, "Java menus missing from hardcoded copy scan roots")
    }

    @Test
    fun `Java menu sources contain no hardcoded player visible copy`() {
        val candidates = javaMenuRoots
            .map(LocaleSourceScanner::scan)
            .flatMap { it.playerTextCandidates }
            .filterNot { isBedrockSource(it.file) }
            // Parties are an obsolete feature scheduled for source removal, not migration.
            .filterNot {
                val fileName = it.file.fileName.toString()
                fileName.contains("Party") || fileName == "GuildSelectionMenu.kt"
            }
            .map { "${it.file}:${it.line} ${it.source}" }

        assertEquals(emptyList<String>(), candidates, candidates.joinToString("\n"))
    }

    @Test
    fun `Guild emoji fallbacks remain MiniMessage until the outer template renders`() {
        val source = sourceRoot.resolve("guild/GuildEmojiMenu.kt").toFile().readText()

        assertFalse(
            source.contains("lang.legacy(\"menu.guild_emoji.current.not_set\")"),
            "Rendering current.not_set to legacy before injecting it into current.value introduces § codes into MiniMessage",
        )
        assertFalse(
            source.contains("lang.legacy(\"menu.guild_emoji.input.none\")"),
            "Rendering input.none to legacy before injecting it into input.current introduces § codes into MiniMessage",
        )
    }

    @Test
    fun `emoji selector uses the matching Nexo item with a paper fallback`() {
        val source = sourceRoot.resolve("guild/GuildEmojiMenu.kt").toFile().readText()

        kotlin.test.assertTrue(source.contains("NexoItemProvider.getItemStackOrFallback(\"lg_emoji_choice_${'$'}emojiName\")"))
        kotlin.test.assertTrue(source.contains("ItemStack.of(Material.PAPER)"))
    }

    @Test
    fun `current guild emoji uses its selected Nexo item in the display slot`() {
        val source = sourceRoot.resolve("guild/GuildEmojiMenu.kt").toFile().readText()

        kotlin.test.assertTrue(source.contains("currentEmoji?.let(nexoEmojiService::extractEmojiName)"))
        kotlin.test.assertTrue(source.contains("NexoItemProvider.getItemStackOrFallback(\"lg_emoji_choice_"))
    }

    @Test
    fun `chapter two rewards uses the Nexo reward icon`() {
        val source = sourceRoot.resolve("progression/overview/GuildProgressionMenu.kt").toFile().readText()

        kotlin.test.assertTrue(source.contains("NexoItemProvider.getItemStackOrFallback(\"lg_reward\")"))
        assertFalse(source.contains("val item = ItemStack.of(Material.DIAMOND).also"))
    }

    @Test
    fun `progression menu keeps nested progress values as Components`() {
        val source = sourceRoot.resolve("progression/overview/GuildProgressionMenu.kt").toFile().readText()

        assertFalse(source.contains("lang.legacy("))
        assertFalse(source.contains("setDisplayName("))
        assertFalse(source.contains("meta.lore ="))
    }

    @Test
    fun `relation and party menus keep nested localized values as Components`() {
        val menuPaths = listOf(
            "diplomacy/alliance/AlliesListMenu.kt",
            "diplomacy/enemy/EnemiesListMenu.kt",
            "guild/PartyModerationMenu.kt",
            "guild/PartyCreationMenu.kt",
        )

        val offenders = menuPaths.filter { relativePath ->
            sourceRoot.resolve(relativePath).toFile().readText().contains("lang.legacy(")
        }

        assertEquals(emptyList<String>(), offenders, "Menus still bypassing component GUI styling: $offenders")
    }

    @Test
    fun `description and home menus use component GUI localization`() {
        val menuPaths = listOf(
            "guild/DescriptionEditorMenu.kt",
            "home/access/HomeAccessMenu.kt",
        )

        val offenders = menuPaths.filter { relativePath ->
            sourceRoot.resolve(relativePath).toFile().readText().contains("lang.legacy(")
        }

        assertEquals(emptyList<String>(), offenders, "Menus still bypassing component GUI styling: $offenders")
    }

    @Test
    fun `banner menu uses component GUI localization`() {
        val source = sourceRoot.resolve("guild/GuildBannerMenu.kt").toFile().readText()

        assertFalse(source.contains("lang.legacy("))
    }

    @Test
    fun `small claim and confirmation menus use component GUI localization`() {
        val menuPaths = listOf(
            "common/ConfirmationMenu.kt",
            "claim/transfer/ClaimTransferMenu.kt",
            "claim/flags/ClaimFlagMenu.kt",
            "claim/icon/ClaimIconMenu.kt",
            "claim/rename/ClaimRenamingMenu.kt",
            "claim/creation/ClaimNamingMenu.kt",
            "claim/players/ClaimPlayerMenu.kt",
            "claim/players/ClaimPlayerSearchMenu.kt",
            "claim/permissions/claimwide/ClaimWidePermissionsMenu.kt",
            "claim/creation/ClaimCreationMenu.kt",
            "claim/trust/ClaimTrustMenu.kt",
            "claim/management/ClaimManagementMenu.kt",
            "claim/transfer/ClaimTransferNamingMenu.kt",
            "home/allyaccess/AllyHomeAccessMenu.kt",
            "guild/GuildDisbandConfirmationMenu.kt",
            "guild/GuildLeaveConfirmationMenu.kt",
            "guild/GuildInviteConfirmationMenu.kt",
            "guild/GuildKickConfirmationMenu.kt",
            "guild/GuildMemberListMenu.kt",
            "member/management/GuildMemberManagementMenu.kt",
            "member/rank/GuildMemberRankConfirmationMenu.kt",
            "rank/list/GuildRankListMenu.kt",
            "rank/management/GuildRankManagementMenu.kt",
            "claim/list/ClaimListMenu.kt",
        )

        val offenders = menuPaths.filter { relativePath ->
            sourceRoot.resolve(relativePath).toFile().readText().contains("lang.legacy(")
        }

        assertEquals(emptyList<String>(), offenders, "Menus still bypassing component GUI styling: $offenders")
    }

    @Test
    fun `all Java inventory menus use component GUI localization`() {
        val offenders = menuSources()
            .filterNot { isBedrockSource(it.toPath()) }
            .filter { it.readText().contains("lang.legacy(") }
            .map { it.relativeTo(sourceRoot.toFile()).invariantSeparatorsPath }
            .sorted()
            .toList()

        assertEquals(emptyList<String>(), offenders, "Java menus still bypassing component GUI styling: $offenders")
    }

    @Test
    fun `guild membership action menus use component GUI localization`() {
        val menuPaths = listOf(
            "guild/GuildKickMenu.kt",
            "member/promotion/GuildPromotionMenu.kt",
            "guild/GuildInviteMenu.kt",
        )
        val offenders = menuPaths.filter { sourceRoot.resolve(it).toFile().readText().contains("lang.legacy(") }

        assertEquals(emptyList<String>(), offenders, "Menus still bypassing component GUI styling: $offenders")
    }

    @Test
    fun `guild selection and alliance request menus use component GUI localization`() {
        val menuPaths = listOf(
            "guild/GuildSelectionMenu.kt",
            "diplomacy/alliance/AllianceRequestMenu.kt",
            "recruitment/lfg/LfgBrowserMenu.kt",
            "war/declaration/WarGuildSelectionMenu.kt",
        )
        val offenders = menuPaths.filter { sourceRoot.resolve(it).toFile().readText().contains("lang.legacy(") }

        assertEquals(emptyList<String>(), offenders, "Menus still bypassing component GUI styling: $offenders")
    }

    @Test
    fun `bank security menu uses component GUI localization`() {
        val source = sourceRoot.resolve("bank/settings/GuildBankSecurityMenu.kt").toFile().readText()

        assertFalse(source.contains("lang.legacy("))
    }

    @Test
    fun `bank automation and budget menus use component GUI localization`() {
        val menuPaths = listOf(
            "bank/settings/GuildBankAutomationMenu.kt",
            "bank/settings/GuildBankBudgetMenu.kt",
        )
        val offenders = menuPaths.filter { sourceRoot.resolve(it).toFile().readText().contains("lang.legacy(") }

        assertEquals(emptyList<String>(), offenders, "Menus still bypassing component GUI styling: $offenders")
    }

    @Test
    fun `bank transaction history uses component GUI localization`() {
        val source = sourceRoot.resolve("bank/history/GuildBankTransactionHistoryMenu.kt").toFile().readText()

        assertFalse(source.contains("lang.legacy("))
    }

    @Test
    fun `bank contribution and statistics menus use component GUI localization`() {
        val menuPaths = listOf(
            "bank/contributions/GuildMemberContributionsMenu.kt",
            "bank/statistics/GuildBankStatisticsMenu.kt",
        )
        val offenders = menuPaths.filter { sourceRoot.resolve(it).toFile().readText().contains("lang.legacy(") }

        assertEquals(emptyList<String>(), offenders, "Menus still bypassing component GUI styling: $offenders")
    }

    @Test
    fun `main bank menu uses component GUI localization`() {
        val source = sourceRoot.resolve("bank/account/GuildBankMenu.kt").toFile().readText()

        assertFalse(source.contains("lang.legacy("))
    }

    @Test
    fun `guild diplomacy request menus use component GUI localization`() {
        val menuPaths = listOf(
            "diplomacy/enemy/EnemyDeclarationMenu.kt",
            "diplomacy/requests/IncomingRequestsMenu.kt",
            "diplomacy/requests/OutgoingRequestsMenu.kt",
            "war/peace/PeaceAgreementMenu.kt",
            "diplomacy/truce/TruceRequestMenu.kt",
        )
        val offenders = menuPaths.filter { sourceRoot.resolve(it).toFile().readText().contains("lang.legacy(") }

        assertEquals(emptyList<String>(), offenders, "Menus still bypassing component GUI styling: $offenders")
    }

    @Test
    fun `guild war menus use component GUI localization`() {
        val menuPaths = listOf(
            "war/acceptance/GuildWarAcceptanceMenu.kt",
            "war/declaration/GuildWarDeclarationMenu.kt",
            "war/management/GuildWarManagementMenu.kt",
            "war/declaration/WarObjectivesSelectionMenu.kt",
        )
        val offenders = menuPaths.filter { sourceRoot.resolve(it).toFile().readText().contains("lang.legacy(") }

        assertEquals(emptyList<String>(), offenders, "Menus still bypassing component GUI styling: $offenders")
    }

    @Test
    fun `guild relation mode and strike menus use component GUI localization`() {
        val menuPaths = listOf(
            "diplomacy/relations/GuildRelationsMenu.kt",
            "guild/GuildStrikePenaltyMenu.kt",
            "guild/GuildStrikePenaltyConfirmMenu.kt",
        )
        val offenders = menuPaths.filter { sourceRoot.resolve(it).toFile().readText().contains("lang.legacy(") }

        assertEquals(emptyList<String>(), offenders, "Menus still bypassing component GUI styling: $offenders")
    }

    @Test
    fun `rank editor menus use component GUI localization`() {
        val menuPaths = listOf(
            "member/rank/GuildMemberRankMenu.kt",
            "rank/permissions/PermissionCategoryMenu.kt",
            "rank/creation/RankCreationMenu.kt",
            "rank/edit/RankEditMenu.kt",
        )
        val offenders = menuPaths.filter { sourceRoot.resolve(it).toFile().readText().contains("lang.legacy(") }

        assertEquals(emptyList<String>(), offenders, "Menus still bypassing component GUI styling: $offenders")
    }

    @Test
    fun `guild overview menus use component GUI localization`() {
        val menuPaths = listOf(
            "guild/GuildDashboard.kt",
            "home/overview/GuildHomeMenu.kt",
            "guild/GuildInfoMenu.kt",
            "guild/GuildStatisticsMenu.kt",
        )
        val offenders = menuPaths.filter { sourceRoot.resolve(it).toFile().readText().contains("lang.legacy(") }

        assertEquals(emptyList<String>(), offenders, "Menus still bypassing component GUI styling: $offenders")
    }

    @Test
    fun `guild party join and moderation menus use component GUI localization`() {
        val menuPaths = listOf(
            "guild/GuildPartyManagementMenu.kt",
            "recruitment/join/JoinRequirementsMenu.kt",
            "guild/PlayerModerationMenu.kt",
        )
        val offenders = menuPaths.filter { sourceRoot.resolve(it).toFile().readText().contains("lang.legacy(") }

        assertEquals(emptyList<String>(), offenders, "Menus still bypassing component GUI styling: $offenders")
    }

    @Test
    fun `tool and claim permission menus use component GUI localization`() {
        val menuPaths = listOf(
            "claim/tool/EditToolMenu.kt",
            "claim/permissions/player/ClaimPlayerPermissionsMenu.kt",
        )
        val offenders = menuPaths.filter { sourceRoot.resolve(it).toFile().readText().contains("lang.legacy(") }

        assertEquals(emptyList<String>(), offenders, "Menus still bypassing component GUI styling: $offenders")
    }

    @Test
    fun `guild settings and tag editor use component GUI localization`() {
        val menuPaths = listOf(
            "guild/GuildSettingsMenu.kt",
            "guild/TagEditorMenu.kt",
        )
        val offenders = menuPaths.filter { sourceRoot.resolve(it).toFile().readText().contains("lang.legacy(") }

        assertEquals(emptyList<String>(), offenders, "Menus still bypassing component GUI styling: $offenders")
    }

    @Test
    fun `Java inventory item builders do not bypass GUI styling with raw locale text`() {
        val offenders = menuSources()
            .filterNot { isBedrockSource(it.toPath()) }
            .flatMap { file ->
                file.readLines().mapIndexedNotNull { index, line ->
                    if (line.contains(".name(lang.raw(") || line.contains(".lore(lang.raw(")) {
                        "${file.relativeTo(sourceRoot.toFile()).invariantSeparatorsPath}:${index + 1}"
                    } else null
                }
            }
            .toList()

        assertEquals(emptyList<String>(), offenders, "Raw locale text bypasses GUI styling: $offenders")
    }

    @Test
    fun `Bedrock forms use the Bedrock GUI localization boundary`() {
        val bedrockSources = menuSources().filter { isBedrockSource(it.toPath()) }
        val legacyOffenders = bedrockSources
            .filter { it.readText().contains("lang.legacy(") }
            .map { it.relativeTo(sourceRoot.toFile()).invariantSeparatorsPath }
            .sorted()
        val rawDisplayOffenders = bedrockSources.flatMap { file ->
            file.readLines().mapIndexedNotNull { index, line ->
                if (line.contains("lang.raw(") && !line.contains("DateTimeFormatter.ofPattern")) {
                    "${file.relativeTo(sourceRoot.toFile()).invariantSeparatorsPath}:${index + 1}"
                } else null
            }
        }

        assertEquals(emptyList<String>(), legacyOffenders, "Bedrock forms still use legacy localization: $legacyOffenders")
        assertEquals(emptyList<String>(), rawDisplayOffenders, "Bedrock display text bypasses small-caps styling: $rawDisplayOffenders")
    }
}
