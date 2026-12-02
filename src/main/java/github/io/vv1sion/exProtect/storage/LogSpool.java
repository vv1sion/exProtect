package github.io.vv1sion.exProtect.storage;

import github.io.vv1sion.exProtect.model.Action;
import github.io.vv1sion.exProtect.model.Actor;
import github.io.vv1sion.exProtect.model.PendingEntry;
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
import java.util.List;
import java.util.TreeMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.regex.Pattern;

final class LogSpool {

    private static final int MAGIC = 0x45505332;
    private static final int LEGACY_MAGIC = 0x45505331;
    private static final String SUFFIX = ".seg";
    private static final String TEMPORARY_SUFFIX = SUFFIX + ".tmp";
    private static final Pattern SEQUENCE = Pattern.compile("\\d{1,19}");
    private static final int MAX_FIELD_BYTES = 64 * 1024 * 1024;
    private static final int BUFFER_BYTES = 64 * 1024;
    private static final int MAX_INITIAL_CAPACITY = 4096;

    private final Path directory;
    private final TreeMap<Long, Integer> segments = new TreeMap<>();
    private final AtomicLong entries = new AtomicLong();
    private long nextSequence;
    private long highest;

    LogSpool(Path directory) throws IOException {
        this.directory = directory;
        Files.createDirectories(directory);
        recoverTemporaryFiles();
        for (var file : list()) {
            var sequence = sequenceOf(file, SUFFIX);
            if (sequence != null) {
                var header = readHeader(file);
                segments.put(sequence, header.count());
                entries.addAndGet(header.count());
                highest = Math.max(highest, header.highest());
            }
        }
        nextSequence = segments.isEmpty() ? 0 : segments.lastKey() + 1;
    }

    Path directory() {
        return directory;
    }

    long highestSequence() {
        return highest;
    }

    boolean isEmpty() {
        return segments.isEmpty();
    }

    long entries() {
        return entries.get();
    }

    Long oldest() {
        return segments.isEmpty() ? null : segments.firstKey();
    }

    void append(List<PendingEntry> batch) throws IOException {
        if (batch.isEmpty()) {
            return;
        }
        var sequence = Math.max(nextSequence, System.currentTimeMillis() * 1000);
        write(fileOf(sequence), batch);
        raiseHighest(batch);
        nextSequence = sequence + 1;
        segments.put(sequence, batch.size());
        entries.addAndGet(batch.size());
    }

    List<PendingEntry> load(long sequence) throws IOException {
        return read(fileOf(sequence));
    }

    void rewrite(long sequence, List<PendingEntry> remaining) throws IOException {
        if (remaining.isEmpty()) {
            remove(sequence);
            return;
        }
        write(fileOf(sequence), remaining);
        raiseHighest(remaining);
        var previous = segments.put(sequence, remaining.size());
        entries.addAndGet(remaining.size() - (previous == null ? 0 : previous));
    }

    void remove(long sequence) throws IOException {
        Files.deleteIfExists(fileOf(sequence));
        forget(sequence);
    }

    void forget(long sequence) {
        var previous = segments.remove(sequence);
        if (previous != null) {
            entries.addAndGet(-previous);
        }
    }

    void quarantine(long sequence, Path target) throws IOException {
        Files.createDirectories(target);
        Files.move(fileOf(sequence), target.resolve(sequence + "-" + System.currentTimeMillis() + ".corrupt"));
        forget(sequence);
    }

    private Path fileOf(long sequence) {
        return directory.resolve(String.format("%019d", sequence) + SUFFIX);
    }

    private List<Path> list() throws IOException {
        try (var files = Files.list(directory)) {
            return files.toList();
        }
    }

    private void recoverTemporaryFiles() throws IOException {
        for (var file : list()) {
            var sequence = sequenceOf(file, TEMPORARY_SUFFIX);
            if (sequence == null) {
                continue;
            }
            try {
                read(file);
            } catch (StreamCorruptedException e) {
                Files.delete(file);
                continue;
            }
            Files.move(file, fileOf(sequence), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private static Long sequenceOf(Path file, String suffix) {
        var name = file.getFileName().toString();
        if (!name.endsWith(suffix)) {
            return null;
        }
        var digits = name.substring(0, name.length() - suffix.length());
        if (!SEQUENCE.matcher(digits).matches()) {
            return null;
        }
        var sequence = Long.parseUnsignedLong(digits);
        return sequence < 0 ? null : sequence;
    }

    private void raiseHighest(List<PendingEntry> batch) {
        highest = Math.max(highest, highestOf(batch));
    }

    private static long highestOf(List<PendingEntry> batch) {
        var result = 0L;
        for (var entry : batch) {
            result = Math.max(result, entry.sequence());
        }
        return result;
    }

    private record Header(int count, long highest) {
    }

    private static Header readHeader(Path file) throws IOException {
        try (var input = new DataInputStream(new BufferedInputStream(Files.newInputStream(file)))) {
            var magic = input.readInt();
            if (magic == LEGACY_MAGIC) {
                return new Header(Math.max(0, input.readInt()), 0L);
            }
            if (magic != MAGIC) {
                return new Header(0, 0L);
            }
            return new Header(Math.max(0, input.readInt()), input.readLong());
        } catch (EOFException e) {
            return new Header(0, 0L);
        }
    }

    private static void write(Path target, List<PendingEntry> batch) throws IOException {
        var temporary = target.resolveSibling(target.getFileName() + ".tmp");
        try {
            try (var channel = FileChannel.open(temporary,
                StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE)) {
                var output = new DataOutputStream(new BufferedOutputStream(Channels.newOutputStream(channel), BUFFER_BYTES));
                output.writeInt(MAGIC);
                output.writeInt(batch.size());
                output.writeLong(highestOf(batch));
                for (var entry : batch) {
                    writeEntry(output, entry);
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

    private static List<PendingEntry> read(Path file) throws IOException {
        try (var input = new DataInputStream(new BufferedInputStream(Files.newInputStream(file), BUFFER_BYTES))) {
            var magic = input.readInt();
            if (magic != MAGIC && magic != LEGACY_MAGIC) {
                throw new StreamCorruptedException("Invalid spool segment header in " + file);
            }
            var sequenced = magic == MAGIC;
            var count = input.readInt();
            if (sequenced) {
                input.readLong();
            }
            if (count < 0) {
                throw new StreamCorruptedException("Invalid entry count " + count + " in " + file);
            }
            var batch = new ArrayList<PendingEntry>(Math.min(count, MAX_INITIAL_CAPACITY));
            for (var i = 0; i < count; i++) {
                batch.add(readEntry(input, sequenced));
            }
            if (input.read() != -1) {
                throw new StreamCorruptedException("Trailing data in " + file);
            }
            return batch;
        } catch (EOFException | IllegalArgumentException e) {
            var corrupted = new StreamCorruptedException("Truncated or invalid spool segment " + file);
            corrupted.initCause(e);
            throw corrupted;
        }
    }

    static void writeEntry(DataOutputStream output, PendingEntry entry) throws IOException {
        output.writeLong(entry.sequence());
        output.writeLong(entry.time());
        var actor = entry.actor();
        output.writeBoolean(actor != null);
        if (actor != null) {
            writeString(output, actor.ref());
            writeString(output, actor.name());
        }
        writeString(output, entry.world());
        output.writeInt(entry.x());
        output.writeInt(entry.y());
        output.writeInt(entry.z());
        output.writeInt(entry.action() == null ? -1 : entry.action().id());
        writeString(output, entry.oldData());
        writeString(output, entry.newData());
        output.writeInt(entry.amount());
        writeBytes(output, entry.item());
        writeBytes(output, entry.meta());
    }

    static PendingEntry readEntry(DataInputStream input) throws IOException {
        return readEntry(input, true);
    }

    private static PendingEntry readEntry(DataInputStream input, boolean sequenced) throws IOException {
        var sequence = sequenced ? input.readLong() : 0L;
        var time = input.readLong();
        var actor = input.readBoolean() ? new Actor(readString(input), readString(input)) : null;
        var world = readString(input);
        var x = input.readInt();
        var y = input.readInt();
        var z = input.readInt();
        var actionId = input.readInt();
        var action = actionId == -1 ? null : Action.byId(actionId);
        var oldData = readString(input);
        var newData = readString(input);
        var amount = input.readInt();
        var item = readBytes(input);
        var meta = readBytes(input);
        return new PendingEntry(time, actor, world, x, y, z, action, oldData, newData, amount, item, meta, sequence);
    }

    private static void writeString(DataOutputStream output, String value) throws IOException {
        writeBytes(output, value == null ? null : value.getBytes(StandardCharsets.UTF_8));
    }

    private static String readString(DataInputStream input) throws IOException {
        var bytes = readBytes(input);
        return bytes == null ? null : new String(bytes, StandardCharsets.UTF_8);
    }

    private static void writeBytes(DataOutputStream output, byte[] value) throws IOException {
        if (value == null) {
            output.writeInt(-1);
            return;
        }
        output.writeInt(value.length);
        output.write(value);
    }

    private static byte[] readBytes(DataInputStream input) throws IOException {
        var length = input.readInt();
        if (length == -1) {
            return null;
        }
        if (length < 0 || length > MAX_FIELD_BYTES) {
            throw new StreamCorruptedException("Invalid field length " + length);
        }
        var bytes = new byte[length];
        input.readFully(bytes);
        return bytes;
    }
}
