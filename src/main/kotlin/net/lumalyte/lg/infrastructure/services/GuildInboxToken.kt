package net.lumalyte.lg.infrastructure.services

import java.io.IOException
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path
import java.nio.file.attribute.PosixFileAttributes
import java.nio.file.attribute.PosixFilePermission.*

internal object GuildInboxToken {
    private const val MAX_BYTES = 4096

    private fun parse(raw: String): String? = raw.takeIf { it.length <= MAX_BYTES }
        ?.trim(' ', '\t', '\r', '\n')
        ?.takeIf { it.isNotEmpty() && it.all { c -> c in '!'..'~' } }

    fun read(root: Path, environment: String?): String? {
        // An explicit but invalid environment setting must never select a different bot.
        if (environment != null) return parse(environment)
        return try {
            val directory = Files.readAttributes(root, PosixFileAttributes::class.java, NOFOLLOW_LINKS)
            if (!directory.isDirectory || GROUP_WRITE in directory.permissions() ||
                OTHERS_WRITE in directory.permissions()) return null
            val path = root.resolve("guild-chat-bot.token")
            val attrs = Files.readAttributes(path, PosixFileAttributes::class.java, NOFOLLOW_LINKS)
            if (!attrs.isRegularFile || attrs.owner() != directory.owner() ||
                attrs.permissions() !in listOf(setOf(OWNER_READ), setOf(OWNER_READ, OWNER_WRITE)) ||
                attrs.size() !in 1L..MAX_BYTES.toLong()) return null
            Files.newInputStream(path, NOFOLLOW_LINKS).use { input ->
                val bytes = input.readNBytes(MAX_BYTES + 1)
                try {
                    if (bytes.size.toLong() != attrs.size()) null else parse(bytes.toString(Charsets.US_ASCII))
                } finally {
                    bytes.fill(0)
                }
            }
        } catch (_: IOException) {
            null
        } catch (_: UnsupportedOperationException) {
            // Without POSIX attributes require explicit environment configuration.
            null
        }
    }
}
