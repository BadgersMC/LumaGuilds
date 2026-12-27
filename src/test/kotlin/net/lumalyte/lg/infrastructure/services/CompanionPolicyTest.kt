package net.lumalyte.lg.infrastructure.services

import kotlin.test.*

class CompanionPolicyTest {
    @Test fun setupRequiresBothOwnersAndAdditionalRolePermission() {
        assertFalse(CompanionPolicy.canEdit(false, true, true, true))
        assertFalse(CompanionPolicy.canEdit(true, false, true, true))
        assertFalse(CompanionPolicy.canEdit(true, true, false, true))
        assertTrue(CompanionPolicy.canEdit(true, true, false, false))
        assertTrue(CompanionPolicy.canEdit(true, true, true, true))
    }

    @Test fun revokeFormerUnlinkedAndPromotedAccountsOnly() {
        val tracked = setOf("former" to "a", "unlinked" to "a", "changed" to "b", "same" to "c")
        assertEquals(tracked - ("same" to "c"), CompanionPolicy.stale(tracked, mapOf("changed" to "c", "same" to "c")))
        assertEquals(tracked, CompanionPolicy.stale(tracked, emptyMap()))
    }

    @Test fun refusesRepurposedOrUnmanageableRoles() {
        assertTrue(CompanionPolicy.cosmetic(0L, false, true))
        assertFalse(CompanionPolicy.cosmetic(8L, false, true))
        assertFalse(CompanionPolicy.cosmetic(0L, true, true))
        assertFalse(CompanionPolicy.cosmetic(0L, false, false))
    }

    @Test fun pagesAreBoundedAndNamesCannotMention() {
        assertEquals(0, CompanionPolicy.page(-5, 0))
        assertEquals(0, CompanionPolicy.page(1, 12))
        assertEquals(1, CompanionPolicy.page(Int.MAX_VALUE, 13))
        assertEquals("everyone", CompanionPolicy.label("@everyone\n**"))
    }
}
