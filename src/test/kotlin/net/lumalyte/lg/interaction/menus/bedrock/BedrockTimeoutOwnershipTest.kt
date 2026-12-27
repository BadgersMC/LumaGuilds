package net.lumalyte.lg.interaction.menus.bedrock

import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlin.test.Test
import kotlin.test.assertSame

class BedrockTimeoutOwnershipTest {
    @Suppress("UNCHECKED_CAST")
    private val forms = BaseBedrockMenu::class.java.getDeclaredField("activeForms").apply {
        isAccessible = true
    }.get(null) as ConcurrentHashMap<String, FormTimeoutTask>
    private val id = UUID.randomUUID().toString()
    private val menu = mockk<BaseBedrockMenu>(relaxed = true)
    private val old = FormTimeoutTask(id, menu, 30, 1)
    private val next = mockk<FormTimeoutTask>(relaxed = true)

    @Test fun replacedTimeoutCannotCancelSuccessor() {
        forms[id] = next
        try {
            old.run()
            assertSame(next, forms[id])
            verify(exactly = 0) { next.cancel() }
        } finally {
            forms.remove(id)
        }
    }

    @Test fun timeoutNavigationCanRegisterANewForm() {
        forms[id] = old
        every { menu.getPlayerInstance().isOnline } returns true
        every { menu.getMenuNavigatorInstance().isNavigationCurrent(1) } returns true
        every { menu.getMenuNavigatorInstance().goBack() } answers { forms[id] = next }
        try {
            old.run()
            assertSame(next, forms[id])
            verify(exactly = 0) { next.cancel() }
        } finally {
            forms.remove(id)
        }
    }
}
