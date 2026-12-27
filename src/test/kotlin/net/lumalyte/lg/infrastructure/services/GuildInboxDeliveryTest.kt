package net.lumalyte.lg.infrastructure.services

import java.util.UUID
import kotlin.test.*

class GuildInboxDeliveryTest {
    private val sender = UUID.randomUUID()
    private val first = UUID.randomUUID()
    private val second = UUID.randomUUID()
    private val audience = mutableListOf(first, second)
    private val allowed = audience.toMutableSet()
    private var forward: UUID? = sender
    private var reverse: String? = "linked"
    private var cacheUnavailable = false
    private var current = true
    private var eligible = true
    private val sent = mutableListOf<UUID>()

    private fun queue(afterSend: () -> Unit = {}) = GuildInboxDelivery(
        sender, "linked",
        { check(!cacheUnavailable); if (it == "linked") forward else null },
        { if (it == sender) reverse else null },
        { current }, { eligible }, { audience }, { it in allowed },
        { sent.add(it); afterSend() },
    )

    @Test fun relinkWhileQueuedDenies() {
        val task = queue()
        forward = UUID.randomUUID()
        task.run()
        assertTrue(sent.isEmpty())
    }
    @Test fun reverseLinkChangedWhileQueuedDenies() {
        val task = queue()
        reverse = "different"
        task.run()
        assertTrue(sent.isEmpty())
    }
    @Test fun cacheMissNeverDelivers() {
        val task = queue()
        forward = null
        task.run()
        assertTrue(sent.isEmpty())
    }
    @Test fun permissionOrProviderRevocationDropsTask() {
        val firstTask = queue()
        current = false
        firstTask.run()
        current = true
        val secondTask = queue()
        eligible = false
        secondTask.run()
        assertTrue(sent.isEmpty())
    }
    @Test fun repeatedCallbackAndDuplicateRosterSendOnce() {
        val task = queue()
        audience.add(first)
        task.run()
        task.run()
        assertEquals(listOf(first, second), sent)
    }
    @Test fun recipientAccessCheckedAtDelivery() {
        val task = queue()
        allowed.remove(first)
        task.run()
        assertEquals(listOf(second), sent)
    }
    @Test fun emptyAudienceDoesNotFallBack() {
        allowed.clear()
        queue().run()
        assertTrue(sent.isEmpty())
    }
    @Test fun invalidatedDuringFanoutStopsRemainingSends() {
        queue { current = false }.run()
        assertEquals(listOf(first), sent)
    }
    @Test fun rejectedTaskCannotBeReplayedAfterReauthorization() {
        val task = queue()
        eligible = false
        task.run()
        eligible = true
        task.run()
        assertTrue(sent.isEmpty())
    }
    @Test fun revokedPermissionWhileSendingStopsRemainingRecipients() {
        queue { eligible = false }.run()
        assertEquals(listOf(first), sent)
    }
    @Test fun providerFailureDoesNotEscapeSchedulerOrReplay() {
        val task = queue()
        cacheUnavailable = true
        task.run()
        cacheUnavailable = false
        task.run()
        assertTrue(sent.isEmpty())
    }
    @Test fun linkRevokedDuringFanoutStopsRemainingRecipients() {
        queue { reverse = null }.run()
        assertEquals(listOf(first), sent)
    }
}
