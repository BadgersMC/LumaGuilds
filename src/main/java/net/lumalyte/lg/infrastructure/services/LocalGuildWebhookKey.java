package net.lumalyte.lg.infrastructure.services;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.PosixFileAttributes;
import java.nio.file.attribute.PosixFilePermissions;
import java.nio.file.attribute.PosixFilePermission;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.Set;
import java.util.function.BooleanSupplier;

/** Only for a single SQLite backend. Nothing from this file belongs in logs or configuration. */
public final class LocalGuildWebhookKey {
    private static final String KEY_DIR = "webhook-credentials";
    private static final String FILE_NAME = "key";
    private static final int RAW_KEY_BYTES = 32;
    private static final int ENCODED_KEY_BYTES = 44;
    private static final LinkOption NOFOLLOW = LinkOption.NOFOLLOW_LINKS;

    private LocalGuildWebhookKey() {}

    public static String loadOrCreate(Path dataDirectory, BooleanSupplier noStoredRoutes) throws IOException {
        var directory = checkedDirectory(dataDirectory);
        var file = directory.resolve(FILE_NAME);
        if (Files.notExists(file, NOFOLLOW)) {
            if (!noStoredRoutes.getAsBoolean()) throw new IOException("Missing key for existing routes");
            createKey(file);
        }
        return readKey(directory, file);
    }

    private static Path checkedDirectory(Path dataDirectory) throws IOException {
        var owner = Files.readAttributes(dataDirectory, PosixFileAttributes.class, NOFOLLOW);
        if (!owner.isDirectory() || owner.permissions().contains(PosixFilePermission.GROUP_WRITE)
                || owner.permissions().contains(PosixFilePermission.OTHERS_WRITE)) {
            throw new IOException("Expected a normal plugin data directory");
        }
        var directory = dataDirectory.resolve(KEY_DIR);
        var directoryMode = PosixFilePermissions.fromString("rwx------");
        try {
            Files.createDirectory(directory, PosixFilePermissions.asFileAttribute(directoryMode));
        } catch (FileAlreadyExistsException ignored) {
            // Inspect the existing directory without following links.
        }
        var dir = Files.readAttributes(directory, PosixFileAttributes.class, NOFOLLOW);
        if (!dir.isDirectory() || !dir.owner().equals(owner.owner()) || !dir.permissions().equals(directoryMode)) {
            throw new IOException("Key directory is not owner-only");
        }
        return directory;
    }

    private static void createKey(Path file) throws IOException {
        var keyMode = PosixFilePermissions.fromString("rw-------");
        var raw = new byte[RAW_KEY_BYTES];
        new SecureRandom().nextBytes(raw);
        var encoded = Base64.getEncoder().encode(raw);
        try (var out = FileChannel.open(file, Set.of(StandardOpenOption.CREATE_NEW,
                StandardOpenOption.WRITE, NOFOLLOW), PosixFilePermissions.asFileAttribute(keyMode))) {
            var data = ByteBuffer.wrap(encoded);
            while (data.hasRemaining()) out.write(data);
            out.force(true);
        } catch (FileAlreadyExistsException ignored) {
            // Another startup won creation; never overwrite it and recheck below.
        } finally {
            java.util.Arrays.fill(raw, (byte) 0);
            java.util.Arrays.fill(encoded, (byte) 0);
        }
    }

    private static String readKey(Path directory, Path file) throws IOException {
        var dir = Files.readAttributes(directory, PosixFileAttributes.class, NOFOLLOW);
        var keyMode = PosixFilePermissions.fromString("rw-------");
        var attr = Files.readAttributes(file, PosixFileAttributes.class, NOFOLLOW);
        if (!attr.isRegularFile() || !attr.owner().equals(dir.owner()) || !attr.permissions().equals(keyMode)) {
            throw new IOException("Key file is not owner-only");
        }
        if (attr.size() != ENCODED_KEY_BYTES) {
            throw new IOException("Key length is invalid");
        }
        try (var in = Files.newInputStream(file, NOFOLLOW)) {
            var encoded = in.readNBytes(ENCODED_KEY_BYTES + 1);
            byte[] decoded = null;
            try {
                if (encoded.length != ENCODED_KEY_BYTES) throw new IOException("Key length is invalid");
                decoded = Base64.getDecoder().decode(encoded);
                if (decoded.length != RAW_KEY_BYTES) throw new IOException("Invalid webhook key");
                return new String(encoded, StandardCharsets.US_ASCII);
            } catch (IllegalArgumentException invalid) {
                throw new IOException("Invalid webhook key");
            } finally {
                if (decoded != null) java.util.Arrays.fill(decoded, (byte) 0);
                java.util.Arrays.fill(encoded, (byte) 0);
            }
        }
    }
}
