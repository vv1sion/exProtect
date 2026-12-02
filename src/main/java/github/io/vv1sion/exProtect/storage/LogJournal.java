package github.io.vv1sion.exProtect.storage;

import github.io.vv1sion.exProtect.model.PendingEntry;
import java.io.BufferedInputStream;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.locks.Condition;
import java.util.concurrent.locks.LockSupport;
import java.util.concurrent.locks.ReentrantLock;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.regex.Pattern;
import java.util.zip.CRC32;

final class LogJournal {

    static final long UNJOURNALED = -1;

    private static final String SUFFIX = ".jnl";
    private static final Pattern FILE_NAME = Pattern.compile("(\\d{1,19})-(\\d{1,9})\\.jnl");
    private static final int HEADER_BYTES = JournalFile.HEADER_BYTES;
    private static final int PART_BYTES = 4 * 1024 * 1024;
    private static final int SPARE_TARGET = 2;
    private static final int MAX_RECORD_BYTES = 256 * 1024 * 1024;
    private static final int BUFFER_BYTES = 64 * 1024;
    private static final int RECOVERY_CHUNK = 1000;
    private static final long ROTATE_INTERVAL_NANOS = 1_000_000_000L;
    private static final long SYNC_COALESCE_NANOS = 20_000_000L;
    private static final long RETRY_NANOS = 250_000_000L;
    private static final long WARNING_INTERVAL_MILLIS = 60_000;

    private enum Tail { CLEAN, TORN, CORRUPT }

    private record Encoded(int length, int checksum, byte[] body) {
    }

    interface Enqueue {
        void accept(PendingEntry entry, long segment);
    }

    interface SegmentSink {
        void accept(List<PendingEntry> entries) throws IOException;
    }

    private final Path directory;
    private final Path rejected;
    private final Logger logger;
    private final ReentrantLock lock = new ReentrantLock();
    private final Condition signal = lock.newCondition();
    private final Condition syncSignal = lock.newCondition();
    private final ReentrantLock cleanup = new ReentrantLock();
    private final TreeMap<Long, Long> outstanding = new TreeMap<>();
    private final Map<Long, List<JournalFile>> open = new HashMap<>();
    private final Set<JournalFile> dirty = Collections.newSetFromMap(new IdentityHashMap<>());
    private final ArrayDeque<JournalFile> spares = new ArrayDeque<>();
    private final List<Path> undeleted = new ArrayList<>();
    private final Thread maintainer;
    private final Thread syncer;
    private long current;
    private long sequence;
    private long nextFile;
    private long lastRotation = System.nanoTime();
    private int appended;
    private boolean running = true;
    private boolean syncNeeded;
    private volatile boolean syncFailed;
    private volatile long syncNanos = SYNC_COALESCE_NANOS;
    private boolean directorySyncUnsupported;
    private long lastWarning;

    LogJournal(Path directory, Path rejected, Logger logger, SegmentSink recovery) throws IOException {
        this.directory = directory;
        this.rejected = rejected;
        this.logger = logger;
        Files.createDirectories(directory);
        nextFile = recover(recovery);
        maintainer = new Thread(this::maintain, "exProtect-journal");
        maintainer.setDaemon(true);
        maintainer.start();
        syncer = new Thread(this::runSync, "exProtect-journal-sync");
        syncer.setDaemon(true);
        syncer.start();
    }

    void setSyncInterval(long millis) {
        syncNanos = Math.max(0, millis) * 1_000_000L;
    }

    void startSequence(long last) {
        lock.lock();
        try {
            sequence = Math.max(sequence, last);
        } finally {
            lock.unlock();
        }
    }

    long append(PendingEntry entry, Enqueue enqueue) {
        lock.lock();
        try {
            var sequenced = entry.withSequence(++sequence);
            var segment = current;
            if (!store(sequenced, segment)) {
                enqueue.accept(sequenced, UNJOURNALED);
                return UNJOURNALED;
            }
            outstanding.merge(segment, 1L, Long::sum);
            appended++;
            enqueue.accept(sequenced, segment);
            return segment;
        } finally {
            lock.unlock();
        }
    }

    private boolean store(PendingEntry entry, long segment) {
        try {
            var encoded = encode(entry);
            var files = open.computeIfAbsent(segment, key -> new ArrayList<>());
            var target = files.isEmpty() ? null : files.getLast();
            if (target == null || !target.fits(HEADER_BYTES + encoded.body().length)) {
                target = take(encoded.body().length);
                files.add(target);
            }
            target.write(encoded.length(), encoded.checksum(), encoded.body());
            if (syncNanos == 0) {
                target.force();
                return true;
            }
            dirty.add(target);
            if (!syncNeeded) {
                syncNeeded = true;
                syncSignal.signal();
            }
            return true;
        } catch (IOException | RuntimeException | InternalError e) {
            warn("Failed to journal a log entry, it is only kept in memory.", e);
            return false;
        }
    }

    private JournalFile take(int bodyLength) throws IOException {
        var needed = HEADER_BYTES + bodyLength;
        if (needed <= PART_BYTES) {
            var spare = spares.pollFirst();
            if (spare != null) {
                signal.signal();
                return spare;
            }
        }
        return JournalFile.create(fileOf(nextFile++), Math.max(PART_BYTES, needed));
    }

    private Path fileOf(long number) {
        return directory.resolve(String.format("%019d-%06d%s", number, 0, SUFFIX));
    }

    void sync() {
        syncDirty();
    }

    void settle(long segment, int count) {
        if (segment == UNJOURNALED || count <= 0) {
            return;
        }
        lock.lock();
        try {
            outstanding.merge(segment, (long) -count, Long::sum);
        } finally {
            lock.unlock();
        }
    }

    void rotate() {
        lock.lock();
        try {
            if (appended > 0) {
                current++;
                appended = 0;
                lastRotation = System.nanoTime();
            }
        } finally {
            lock.unlock();
        }
    }

    void rotateIfDue() {
        lock.lock();
        try {
            if (appended > 0 && System.nanoTime() - lastRotation >= ROTATE_INTERVAL_NANOS) {
                current++;
                appended = 0;
                lastRotation = System.nanoTime();
            }
        } finally {
            lock.unlock();
        }
    }

    void collect() {
        var discarded = new ArrayList<JournalFile>();
        lock.lock();
        try {
            var released = new HashSet<Long>();
            var sealed = outstanding.headMap(current, false).entrySet().iterator();
            while (sealed.hasNext()) {
                var segment = sealed.next();
                if (segment.getValue() <= 0) {
                    released.add(segment.getKey());
                    sealed.remove();
                }
            }
            for (var segment : released) {
                var files = open.remove(segment);
                if (files != null) {
                    files.forEach(dirty::remove);
                    discarded.addAll(files);
                }
            }
        } finally {
            lock.unlock();
        }
        cleanup.lock();
        try {
            for (var file : discarded) {
                discard(file);
            }
            retryDeletions();
        } finally {
            cleanup.unlock();
        }
    }

    void close() {
        lock.lock();
        try {
            running = false;
            signal.signalAll();
            syncSignal.signalAll();
        } finally {
            lock.unlock();
        }
        try {
            maintainer.join();
            syncer.join();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            logger.log(Level.WARNING, "Interrupted while waiting for the journal threads to stop.", e);
        }
        var kept = new ArrayList<JournalFile>();
        var unused = new ArrayList<JournalFile>();
        lock.lock();
        try {
            open.values().forEach(kept::addAll);
            unused.addAll(spares);
            spares.clear();
            open.clear();
            dirty.clear();
        } finally {
            lock.unlock();
        }
        cleanup.lock();
        try {
            for (var file : kept) {
                try {
                    file.force();
                } catch (UncheckedIOException | IllegalStateException e) {
                    warn("Failed to sync journal file " + file.path().getFileName() + " on close.", e);
                }
                closeQuietly(file);
            }
            for (var file : unused) {
                discard(file);
            }
        } finally {
            cleanup.unlock();
        }
    }

    private void maintain() {
        while (true) {
            long number;
            lock.lock();
            try {
                while (running && spares.size() >= SPARE_TARGET) {
                    signal.awaitUninterruptibly();
                }
                if (!running) {
                    return;
                }
                number = nextFile++;
            } finally {
                lock.unlock();
            }
            try {
                var file = JournalFile.create(fileOf(number), PART_BYTES);
                syncDirectory();
                lock.lock();
                try {
                    spares.addLast(file);
                } finally {
                    lock.unlock();
                }
            } catch (IOException | RuntimeException e) {
                warn("Failed to prepare a journal file, retrying.", e);
                LockSupport.parkNanos(RETRY_NANOS);
            }
        }
    }

    private void runSync() {
        while (awaitSync()) {
            LockSupport.parkNanos(syncFailed ? RETRY_NANOS : Math.max(syncNanos, 1_000_000L));
            syncDirty();
        }
        syncDirty();
    }

    private boolean awaitSync() {
        lock.lock();
        try {
            while (running && !syncNeeded) {
                syncSignal.awaitUninterruptibly();
            }
            return running;
        } finally {
            lock.unlock();
        }
    }

    private void syncDirty() {
        List<JournalFile> targets;
        lock.lock();
        try {
            syncNeeded = false;
            targets = new ArrayList<>(dirty);
            dirty.clear();
        } finally {
            lock.unlock();
        }
        var failed = new ArrayList<JournalFile>();
        for (var file : targets) {
            try {
                file.force();
            } catch (IllegalStateException e) {
                logger.log(Level.FINE, "Journal file " + file.path().getFileName() + " was discarded while syncing", e);
            } catch (UncheckedIOException e) {
                failed.add(file);
                warn("Failed to sync the journal, retrying.", e);
            }
        }
        syncFailed = !failed.isEmpty();
        if (syncFailed) {
            lock.lock();
            try {
                dirty.addAll(failed);
                syncNeeded = true;
            } finally {
                lock.unlock();
            }
        }
    }

    private void discard(JournalFile file) {
        closeQuietly(file);
        try {
            Files.deleteIfExists(file.path());
        } catch (IOException e) {
            undeleted.add(file.path());
            warn("Failed to delete journal file " + file.path() + ", it will be retried.", e);
        }
    }

    private void closeQuietly(JournalFile file) {
        try {
            file.close();
        } catch (IllegalStateException e) {
            logger.log(Level.FINE, "Journal file " + file.path().getFileName() + " was already closed", e);
        }
    }

    private void retryDeletions() {
        var iterator = undeleted.iterator();
        while (iterator.hasNext()) {
            var file = iterator.next();
            try {
                Files.deleteIfExists(file);
                iterator.remove();
            } catch (IOException e) {
                warn("Failed to delete journal file " + file + ", it will be replayed after a restart.", e);
            }
        }
    }

    private void syncDirectory() {
        if (directorySyncUnsupported) {
            return;
        }
        try (var channel = FileChannel.open(directory, StandardOpenOption.READ)) {
            channel.force(true);
        } catch (IOException | RuntimeException e) {
            directorySyncUnsupported = true;
            logger.log(Level.FINE, "Directory sync is not supported for " + directory, e);
        }
    }

    private void warn(String message, Throwable error) {
        var now = System.currentTimeMillis();
        if (lastWarning != 0 && now - lastWarning < WARNING_INTERVAL_MILLIS) {
            return;
        }
        lastWarning = now;
        logger.log(Level.SEVERE, message, error);
    }

    private static Encoded encode(PendingEntry entry) throws IOException {
        var payload = new ByteArrayOutputStream(256);
        try (var output = new DataOutputStream(payload)) {
            LogSpool.writeEntry(output, entry);
        }
        var body = payload.toByteArray();
        var checksum = new CRC32();
        checksum.update(body);
        return new Encoded(body.length, (int) checksum.getValue(), body);
    }

    private long recover(SegmentSink sink) throws IOException {
        var files = new ArrayList<Path>();
        var highest = 0L;
        try (var listing = Files.list(directory)) {
            for (var file : listing.toList()) {
                var matcher = FILE_NAME.matcher(file.getFileName().toString());
                if (matcher.matches()) {
                    files.add(file);
                    highest = Math.max(highest, Long.parseLong(matcher.group(1)));
                }
            }
        }
        files.sort(null);
        var entries = new ArrayList<PendingEntry>();
        var corrupt = new ArrayList<Path>();
        var torn = new ArrayList<Path>();
        for (var file : files) {
            var before = entries.size();
            var tail = replay(file, entries);
            if (tail == Tail.CORRUPT) {
                corrupt.add(file);
                logger.severe("Journal file " + file.getFileName() + " is corrupt after " + (entries.size() - before) + " valid entries.");
            } else if (tail == Tail.TORN) {
                torn.add(file);
            }
        }
        entries.sort(Comparator.comparingLong(PendingEntry::sequence));
        for (var from = 0; from < entries.size(); from += RECOVERY_CHUNK) {
            sink.accept(new ArrayList<>(entries.subList(from, Math.min(entries.size(), from + RECOVERY_CHUNK))));
        }
        for (var file : files) {
            if (corrupt.contains(file)) {
                Files.createDirectories(rejected);
                var target = rejected.resolve("journal-" + file.getFileName() + "-" + System.currentTimeMillis() + ".corrupt");
                Files.move(file, target);
                logger.severe("Kept a copy of the corrupt journal file at " + target + ".");
                continue;
            }
            if (torn.contains(file)) {
                logger.info("Journal file " + file.getFileName() + " ends with an incomplete record, ignored it.");
            }
            Files.delete(file);
        }
        if (!entries.isEmpty()) {
            logger.info("Recovered " + entries.size() + " log entries from the journal.");
        }
        return highest + 1;
    }

    private Tail replay(Path file, List<PendingEntry> entries) throws IOException {
        var tail = Tail.CLEAN;
        try (var input = new DataInputStream(new BufferedInputStream(Files.newInputStream(file), BUFFER_BYTES))) {
            var header = new byte[HEADER_BYTES];
            while (tail == Tail.CLEAN) {
                var read = input.readNBytes(header, 0, HEADER_BYTES);
                if (read == 0) {
                    break;
                }
                if (read < HEADER_BYTES) {
                    tail = Tail.TORN;
                    break;
                }
                var buffer = ByteBuffer.wrap(header);
                var length = buffer.getInt();
                var expected = buffer.getInt();
                if (length == 0 && expected == 0) {
                    break;
                }
                if (length <= 0 || length > MAX_RECORD_BYTES) {
                    tail = remainderIsBlank(input) ? Tail.TORN : Tail.CORRUPT;
                    break;
                }
                var payload = input.readNBytes(length);
                if (payload.length < length) {
                    tail = Tail.TORN;
                    break;
                }
                var checksum = new CRC32();
                checksum.update(payload);
                if ((int) checksum.getValue() != expected) {
                    tail = remainderIsBlank(input) ? Tail.TORN : Tail.CORRUPT;
                    break;
                }
                PendingEntry entry;
                try {
                    entry = LogSpool.readEntry(new DataInputStream(new ByteArrayInputStream(payload)));
                } catch (IOException | RuntimeException e) {
                    logger.log(Level.SEVERE, "Undecodable journal record in " + file.getFileName(), e);
                    tail = Tail.CORRUPT;
                    break;
                }
                entries.add(entry);
            }
        }
        return tail;
    }

    private static boolean remainderIsBlank(DataInputStream input) throws IOException {
        var buffer = new byte[BUFFER_BYTES];
        int read;
        while ((read = input.read(buffer)) != -1) {
            for (var i = 0; i < read; i++) {
                if (buffer[i] != 0) {
                    return false;
                }
            }
        }
        return true;
    }
}
