package github.io.vv1sion.exProtect.rollback;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.StreamCorruptedException;
import java.nio.channels.Channels;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Base64;
import java.util.Map;
import java.util.logging.Level;
import java.util.logging.Logger;

final class UndoStore {

    private static final int MAGIC = 0x45505530;
    private static final String SUFFIX = ".undo";
    private static final String CORRUPT_SUFFIX = ".corrupt";
    private static final int BUFFER_BYTES = 64 * 1024;
    private static final int MAX_IDS = 50_000_000;

    private final Path directory;
    private final Logger logger;

    UndoStore(Path directory, Logger logger) throws IOException {
        this.directory = directory;
        this.logger = logger;
        Files.createDirectories(directory);
    }

    synchronized Map<String, UndoEntry> load() throws IOException {
        var loaded = new HashMap<String, UndoEntry>();
        try (var files = Files.list(directory)) {
            for (var file : files.toList()) {
                var name = file.getFileName().toString();
                if (name.endsWith(SUFFIX + ".tmp")) {
                    Files.delete(file);
                    continue;
                }
                if (!name.endsWith(SUFFIX)) {
                    continue;
                }
                try {
                    var key = read(file, loaded);
                    logger.fine("Loaded undo history for " + key);
                } catch (StreamCorruptedException e) {
                    var target = file.resolveSibling(name + "." + System.currentTimeMillis() + CORRUPT_SUFFIX);
                    Files.move(file, target);
                    logger.log(Level.SEVERE, "Undo history " + name + " is corrupt, moved it to " + target + ".", e);
                }
            }
        }
        return loaded;
    }

    synchronized void save(String key, UndoEntry entry) throws IOException {
        var target = fileOf(key);
        var temporary = target.resolveSibling(target.getFileName() + ".tmp");
        try {
            try (var channel = FileChannel.open(temporary,
                StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE)) {
                var output = new DataOutputStream(new BufferedOutputStream(Channels.newOutputStream(channel), BUFFER_BYTES));
                output.writeInt(MAGIC);
                var keyBytes = key.getBytes(StandardCharsets.UTF_8);
                output.writeInt(keyBytes.length);
                output.write(keyBytes);
                output.writeBoolean(entry.rollback());
                output.writeInt(entry.ids().size());
                for (var id : entry.ids()) {
                    output.writeLong(id);
                }
                output.flush();
                channel.force(true);
            }
            Files.move(temporary, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            try {
                Files.deleteIfExists(temporary);
            } catch (IOException cleanup) {
                e.addSuppressed(cleanup);
            }
            throw e;
        }
    }

    synchronized void delete(String key) throws IOException {
        Files.deleteIfExists(fileOf(key));
    }

    private Path fileOf(String key) {
        var name = Base64.getUrlEncoder().withoutPadding().encodeToString(key.getBytes(StandardCharsets.UTF_8));
        return directory.resolve(name + SUFFIX);
    }

    private static String read(Path file, Map<String, UndoEntry> into) throws IOException {
        try (var input = new DataInputStream(new BufferedInputStream(Files.newInputStream(file), BUFFER_BYTES))) {
            if (input.readInt() != MAGIC) {
                throw new StreamCorruptedException("Invalid undo header in " + file);
            }
            var keyLength = input.readInt();
            if (keyLength < 0 || keyLength > 1024) {
                throw new StreamCorruptedException("Invalid key length " + keyLength + " in " + file);
            }
            var key = new String(input.readNBytes(keyLength), StandardCharsets.UTF_8);
            var rollback = input.readBoolean();
            var count = input.readInt();
            if (count < 0 || count > MAX_IDS) {
                throw new StreamCorruptedException("Invalid id count " + count + " in " + file);
            }
            var ids = new ArrayList<Long>(Math.min(count, 4096));
            for (var i = 0; i < count; i++) {
                ids.add(input.readLong());
            }
            if (input.read() != -1) {
                throw new StreamCorruptedException("Trailing data in " + file);
            }
            into.put(key, new UndoEntry(List.copyOf(ids), rollback));
            return key;
        } catch (EOFException e) {
            var corrupted = new StreamCorruptedException("Truncated undo file " + file);
            corrupted.initCause(e);
            throw corrupted;
        }
    }
}
