package net.lumalyte.lg.infrastructure.services

import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermissions
import kotlin.test.*

class GuildInboxTokenTest {
    private fun token(root: Path): Path {
        assumeTrue(Files.getFileStore(root).supportsFileAttributeView("posix"))
        Files.setPosixFilePermissions(root, PosixFilePermissions.fromString("rwx------"))
        val path = Files.writeString(root.resolve("guild-chat-bot.token"), "fixture-token\n")
        return Files.setPosixFilePermissions(path, PosixFilePermissions.fromString("rw-------"))
    }
    @Test fun environmentTakesPriorityAndRejectsMalformedInput() {
        val root = Path.of("unused")
        assertEquals("fake", GuildInboxToken.read(root, " fake "))
        for (bad in listOf(" ", "a\nb", "a\u0000b", "B".repeat(4097), "Bot fake"))
            assertNull(GuildInboxToken.read(root, bad))
    }
    @Test fun ownerOnlyFileIsAccepted(@TempDir root: Path) {
        token(root)
        assertEquals("fixture-token", GuildInboxToken.read(root, null))
    }
    @Test fun sharedFileIsRejected(@TempDir root: Path) {
        Files.setPosixFilePermissions(token(root), PosixFilePermissions.fromString("rw-r-----"))
        assertNull(GuildInboxToken.read(root, null))
    }
    @Test fun sharedWritableDirectoryIsRejected(@TempDir root: Path) {
        token(root)
        Files.setPosixFilePermissions(root, PosixFilePermissions.fromString("rwxrwx---"))
        assertNull(GuildInboxToken.read(root, null))
    }
    @Test fun symbolicLinkIsRejected(@TempDir root: Path) {
        val path = token(root)
        val other = Files.move(path, root.resolve("fixture"))
        Files.createSymbolicLink(path, other)
        assertNull(GuildInboxToken.read(root, null))
    }
    @Test fun oversizedOrMultilineFileIsRejected(@TempDir root: Path) {
        val path = token(root)
        for (bad in listOf("B".repeat(4097), "a\nb", "a\u0000b")) {
            Files.writeString(path, bad)
            assertNull(GuildInboxToken.read(root, null))
        }
    }
}
