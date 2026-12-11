package net.lumalyte.lg.interaction.menus.bedrock

import org.junit.jupiter.api.Test
import java.io.File
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class BedrockSeason2ParityContractTest {
    private val bedrockRoot = File("src/main/kotlin/net/lumalyte/lg/interaction/menus/bedrock")
    private val bankRoot = File("src/main/kotlin/net/lumalyte/lg/interaction/menus/bank")
    private val menusRoot = File("src/main/kotlin/net/lumalyte/lg/interaction/menus")

    @Test
    fun `control panel exposes every Season 2 dashboard domain`() {
        val source = File(bedrockRoot, "BedrockGuildControlPanelMenu.kt").readText()
        listOf(
            "members", "information", "ranks", "quests", "bank",
            "settings", "progression", "relations", "wars", "statistics"
        ).forEach { key ->
            assertTrue(source.contains("bedrock.control_panel.button.$key"), "missing Bedrock dashboard domain: $key")
        }
        assertTrue(source.contains("createGuildQuestsMenu"))
    }

    @Test
    fun `confirmation flows never route into Java guild menus`() {
        listOf(
            File(bedrockRoot, "BedrockGuildInviteConfirmationMenu.kt"),
            File(bedrockRoot, "BedrockGuildKickConfirmationMenu.kt"),
            File(menusRoot, "member/rank/bedrock/BedrockGuildMemberRankConfirmationMenu.kt"),
            File(bedrockRoot, "BedrockGuildDisbandConfirmationMenu.kt"),
            File(bedrockRoot, "BedrockGuildLeaveConfirmationMenu.kt"),
        ).forEach { file ->
            val name = file.name
            val source = file.readText()
            assertFalse(
                source.contains("interaction.menus.guild."),
                "$name directly depends on a Java guild menu"
            )
            assertFalse(
                source.contains("Class.forName(\"net.lumalyte.lg.interaction.menus.guild."),
                "$name reflectively opens a Java guild menu"
            )
        }
    }

    @Test
    fun `multi step navigation persists and restores form state`() {
        val source = File(bedrockRoot, "BedrockMenuNavigator.kt").readText()
        assertTrue(source.contains("currentMenu.getCurrentFormState()"))
        assertTrue(source.contains("FormStateManager.saveState"))
        assertTrue(source.contains("FormStateManager.restoreState"))
        assertTrue(source.contains("passData"))
    }

    @Test
    fun `physical bank deposits use the canonical physical route`() {
        val source = File(bankRoot, "account/bedrock/BedrockGuildBankMenu.kt").readText()
        assertTrue(source.contains("physicalCurrencyService.isPhysicalCurrencyEnabled()"))
        assertTrue(source.contains("bankService.depositPhysical("))
        assertTrue(source.contains("bankService.deposit(guild.id, player.uniqueId, depositAmount)"))
    }

    @Test
    fun `mutable bank settings and rank forms use shared Bedrock authorization`() {
        listOf(
            File(bankRoot, "account/bedrock/BedrockGuildBankMenu.kt"),
            File(bankRoot, "settings/bedrock/BedrockGuildBankAutomationMenu.kt"),
            File(bankRoot, "settings/bedrock/BedrockGuildBankBudgetMenu.kt"),
            File(bankRoot, "settings/bedrock/BedrockGuildBankSecurityMenu.kt"),
            File(bedrockRoot, "BedrockGuildSettingsMenu.kt"),
            File(menusRoot, "rank/management/bedrock/BedrockGuildRankManagementMenu.kt"),
        ).forEach { file ->
            val name = file.name
            val source = file.readText()
            assertTrue(
                source.contains("BedrockGuildAuthorization"),
                "$name must use the shared Bedrock authorization guard"
            )
        }
    }
}