package net.lumalyte.lg.infrastructure.services

/** JDA can resume with the same session, server and channel objects. */
internal class GuildInboxConnection {
    @Volatile private var generation = Any()

    fun changed() {
        generation = Any()
    }

    fun capture(): () -> Boolean {
        val expected = generation
        return { generation === expected }
    }
}
