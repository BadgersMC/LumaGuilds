package net.lumalyte.lg.infrastructure.services

internal object GuildInboxAccess {
    const val CHAT = "lumaguilds.guild.chat"

    // Session identity matters even if the replacement has the same UUID.
    fun permits(admitted: Any?, current: Any?, banned: Boolean, muted: Boolean,
                online: Boolean?, offline: () -> Boolean?): Boolean {
        if (admitted !== current || banned || muted) return false
        if (current != null) return online == true
        return try {
            offline() == true
        } catch (_: Exception) {
            false
        } catch (_: LinkageError) {
            false
        }
    }
}
