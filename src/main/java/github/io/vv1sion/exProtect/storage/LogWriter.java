package github.io.vv1sion.exProtect.storage;

import github.io.vv1sion.exProtect.model.PendingEntry;
import java.io.IOException;
import java.io.StreamCorruptedException;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Types;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.Deque;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedDeque;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.logging.Logger;

public final class LogWriter {

    private static final String INSERT = "INSERT INTO ep_log "
        + "(time, actor, world, x, y, z, action, old_data, new_data, amount, item, meta, rolled_back) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)";
    private static final int MAX_ATTEMPTS = 5;
    private static final int SPLIT_ATTEMPTS = 2;
    private static final long MAX_BACKOFF_MILLIS = 60_000;
    private static final long WARNING_INTERVAL_MILLIS = 60_000;
    private static final int VALIDATION_TIMEOUT_SECONDS = 2;
    private static final int BACKLOG_WARNING = 200_000;
    private static final BitSet NOT_ROLLED_BACK = new BitSet();
    private static final String PROGRESS_NAME = "journal";

    private final Database database;
    private final Logger logger;
    private final LogSpool spool;
    private final LogSpool rejected;
    private record Queued(PendingEntry entry, long segment) {
    }

    private final LogJournal journal;
    private final ConcurrentLinkedDeque<Queued> queue = new ConcurrentLinkedDeque<>();
    private final AtomicInteger queued = new AtomicInteger();
    private final ReentrantLock flushing = new ReentrantLock();
    private final IdCache actors;
    private final IdCache worlds;
    private final IdCache data;
    private final Deque<List<PendingEntry>> retry = new ArrayDeque<>();
    private long committed;
    private Long head;
    private int attempts;
    private long nextAttempt;
    private long lastBacklogWarning;
    private long lastSpoolWarning;
    private volatile int batchSize = 1000;
    private volatile int maxQueue = 500_000;
    private volatile Consumer<List<PendingEntry>> writtenListener = batch -> { };

    public LogWriter(Database database, Path directory, Logger logger) throws IOException {
        this.database = database;
        this.logger = logger;
        spool = new LogSpool(directory.resolve("spool"));
        rejected = new LogSpool(directory.resolve("rejected"));
        journal = new LogJournal(directory.resolve("journal"), rejected.directory(), logger, spool::append);
        committed = loadProgress(database);
        journal.startSequence(Math.max(committed, spool.highestSequence()));
        actors = new IdCache(database.dialect(), "ep_actor");
        worlds = new IdCache(database.dialect(), "ep_world");
        data = new IdCache(database.dialect(), "ep_data");
        if (!spool.isEmpty()) {
            logger.info(spool.entries() + " spooled log entries will be written to the database.");
        }
    }

    public void setBatchSize(int batchSize) {
        this.batchSize = Math.max(1, batchSize);
    }

    public void setJournalSyncMillis(long millis) {
        journal.setSyncInterval(millis);
    }

    public void setMaxQueue(int maxQueue) {
        this.maxQueue = Math.max(1, maxQueue);
    }

    public void onWritten(Consumer<List<PendingEntry>> listener) {
        this.writtenListener = listener;
    }

    public void log(PendingEntry entry) {
        journal.append(entry, (sequenced, segment) -> {
            queue.add(new Queued(sequenced, segment));
            queued.incrementAndGet();
        });
    }

    public long pending() {
        return queued.get() + spool.entries();
    }

    public void flush() {
        if (flushing.tryLock()) {
            try {
                if (System.currentTimeMillis() >= nextAttempt) {
                    drain();
                } else {
                    spillQueue();
                }
            } finally {
                flushing.unlock();
            }
        }
    }

    public void flushAll() {
        flushing.lock();
        try {
            drain();
        } finally {
            flushing.unlock();
        }
    }

    public int requeueRejected() {
        flushing.lock();
        try {
            var moved = 0;
            while (true) {
                var oldest = rejected.oldest();
                if (oldest == null) {
                    break;
                }
                try {
                    var entries = rejected.load(oldest);
                    for (var entry : entries) {
                        log(entry);
                    }
                    journal.sync();
                    rejected.remove(oldest);
                    moved += entries.size();
                } catch (StreamCorruptedException e) {
                    try {
                        rejected.quarantine(oldest, rejected.directory());
                        logger.log(Level.SEVERE, "Rejected segment " + oldest + " is corrupt, renamed it to .corrupt in " + rejected.directory() + ".", e);
                    } catch (IOException move) {
                        e.addSuppressed(move);
                        logger.log(Level.SEVERE, "Rejected segment " + oldest + " is corrupt and could not be moved aside.", e);
                        break;
                    }
                } catch (IOException e) {
                    logger.log(Level.SEVERE, "Failed to requeue rejected log entries, retrying later.", e);
                    break;
                }
            }
            if (moved > 0) {
                logger.info("Requeued " + moved + " previously rejected log entries.");
            }
            return moved;
        } finally {
            flushing.unlock();
        }
    }

    public void shutdown() {
        flushing.lock();
        try {
            drain();
            spillQueue();
            journal.rotate();
            journal.collect();
            journal.close();
        } finally {
            flushing.unlock();
        }
    }

    private void drain() {
        try {
            drainQueue();
        } finally {
            journal.collect();
        }
    }

    private void drainQueue() {
        warnOnBacklog();
        var spillFailed = false;
        while (true) {
            if (!spillFailed && queued.get() > maxQueue) {
                spillFailed = !spillQueue();
            }
            if (head != null || !spool.isEmpty()) {
                if (!writeHead()) {
                    return;
                }
                continue;
            }
            if (queue.isEmpty()) {
                return;
            }
            journal.rotateIfDue();
            var polled = poll();
            var batch = entriesOf(polled);
            List<PendingEntry> written;
            try {
                written = commit(batch);
            } catch (SQLException | RuntimeException e) {
                clearCaches();
                spill(polled);
                backOff(batch.size(), e);
                return;
            }
            settle(polled);
            journal.collect();
            succeeded();
            notifyWritten(written);
        }
    }

    private boolean spillQueue() {
        try {
            return spillPending();
        } finally {
            journal.collect();
        }
    }

    private boolean spillPending() {
        var remaining = queued.get();
        while (remaining > 0) {
            journal.rotateIfDue();
            var batch = poll();
            if (batch.isEmpty()) {
                return true;
            }
            remaining -= batch.size();
            if (!spill(batch)) {
                return false;
            }
        }
        return true;
    }

    private boolean spill(List<Queued> batch) {
        try {
            spool.append(entriesOf(batch));
            settle(batch);
            return true;
        } catch (IOException e) {
            for (var i = batch.size() - 1; i >= 0; i--) {
                queue.addFirst(batch.get(i));
            }
            queued.addAndGet(batch.size());
            warnSpoolFailure(batch.size(), e);
            return false;
        }
    }

    private void warnSpoolFailure(int size, IOException error) {
        var now = System.currentTimeMillis();
        if (lastSpoolWarning != 0 && now - lastSpoolWarning < WARNING_INTERVAL_MILLIS) {
            return;
        }
        lastSpoolWarning = now;
        logger.log(Level.SEVERE, "Failed to spool " + size + " log entries to " + spool.directory()
            + ", keeping them in memory. " + pending() + " entries are waiting.", error);
    }

    private boolean writeHead() {
        if (head == null && !loadHead()) {
            return false;
        }
        while (!retry.isEmpty()) {
            var batch = retry.peekFirst();
            List<PendingEntry> written;
            try {
                written = commit(batch);
            } catch (SQLException | RuntimeException e) {
                clearCaches();
                handleHeadFailure(batch, e);
                return false;
            }
            retry.pollFirst();
            succeeded();
            notifyWritten(written);
            if (!persistHead()) {
                return false;
            }
        }
        return head == null || persistHead();
    }

    private boolean loadHead() {
        var oldest = spool.oldest();
        if (oldest == null) {
            return true;
        }
        List<PendingEntry> entries;
        try {
            entries = spool.load(oldest);
        } catch (StreamCorruptedException e) {
            try {
                spool.quarantine(oldest, rejected.directory());
                logger.log(Level.SEVERE, "Spool segment " + oldest + " is corrupt, moved it to " + rejected.directory() + ".", e);
            } catch (IOException move) {
                e.addSuppressed(move);
                pause();
                logger.log(Level.SEVERE, "Spool segment " + oldest + " is corrupt and could not be moved aside.", e);
            }
            return false;
        } catch (IOException e) {
            pause();
            logger.log(Level.SEVERE, "Failed to read spool segment " + oldest + ", retrying.", e);
            return false;
        }
        head = oldest;
        retry.clear();
        var size = batchSize;
        for (var from = 0; from < entries.size(); from += size) {
            retry.addLast(List.copyOf(entries.subList(from, Math.min(entries.size(), from + size))));
        }
        return true;
    }

    private boolean persistHead() {
        if (retry.isEmpty()) {
            try {
                spool.remove(head);
            } catch (IOException e) {
                pause();
                logger.log(Level.SEVERE, "Failed to remove spool segment " + head + ", retrying.", e);
                return false;
            }
            head = null;
            return true;
        }
        try {
            spool.rewrite(head, flatten());
        } catch (IOException e) {
            logger.log(Level.WARNING, "Failed to update spool segment " + head
                + ", already written entries are skipped after a restart.", e);
        }
        return true;
    }

    private List<PendingEntry> flatten() {
        var remaining = new ArrayList<PendingEntry>();
        for (var batch : retry) {
            remaining.addAll(batch);
        }
        return remaining;
    }

    private void handleHeadFailure(List<PendingEntry> batch, Exception error) {
        var single = batch.size() == 1;
        if (attempts + 1 >= (single ? MAX_ATTEMPTS : SPLIT_ATTEMPTS) && reachable()) {
            attempts = 0;
            if (single) {
                reject(batch, error);
                return;
            }
            retry.pollFirst();
            var middle = batch.size() / 2;
            retry.addFirst(List.copyOf(batch.subList(middle, batch.size())));
            retry.addFirst(List.copyOf(batch.subList(0, middle)));
            nextAttempt = 0;
            logger.log(Level.WARNING, "The database rejected " + batch.size() + " log entries, splitting the batch to isolate the faulty entry.", error);
            return;
        }
        backOff(batch.size(), error);
    }

    private void reject(List<PendingEntry> batch, Exception error) {
        try {
            rejected.append(batch);
        } catch (IOException e) {
            error.addSuppressed(e);
            logger.log(Level.SEVERE, "Failed to move a rejected log entry to " + rejected.directory() + ", keeping it in the spool.", error);
            backOff(batch.size(), error);
            return;
        }
        retry.pollFirst();
        nextAttempt = 0;
        logger.log(Level.SEVERE, "The database keeps rejecting a log entry, moved it to " + rejected.directory() + ": " + batch.getFirst(), error);
        persistHead();
    }

    private void succeeded() {
        attempts = 0;
        nextAttempt = 0;
    }

    private long pause() {
        attempts++;
        var delay = Math.min(MAX_BACKOFF_MILLIS, 1000L << Math.min(attempts - 1, 6));
        nextAttempt = System.currentTimeMillis() + delay;
        return delay;
    }

    private void backOff(int size, Exception error) {
        var delay = pause();
        logger.log(Level.WARNING, "Failed to write " + size + " log entries (attempt " + attempts + "), retrying in "
            + delay / 1000 + "s. " + pending() + " entries are waiting.", error);
    }

    private boolean reachable() {
        try {
            return database.read(connection -> connection.isValid(VALIDATION_TIMEOUT_SECONDS));
        } catch (SQLException | RuntimeException e) {
            logger.log(Level.FINE, "Database is not reachable", e);
            return false;
        }
    }

    public void importBatch(List<PendingEntry> batch, BitSet rolledBack, String cursor, long position) throws SQLException {
        flushing.lock();
        try {
            database.transaction(connection -> {
                write(connection, batch, rolledBack);
                try (var statement = connection.prepareStatement(database.dialect().upsertImportPosition())) {
                    statement.setString(1, cursor);
                    statement.setLong(2, position);
                    statement.executeUpdate();
                }
                return null;
            });
        } catch (SQLException | RuntimeException e) {
            clearCaches();
            throw e;
        } finally {
            flushing.unlock();
        }
    }

    private static long loadProgress(Database database) throws IOException {
        try {
            return database.read(connection -> {
                try (var statement = connection.prepareStatement("SELECT position FROM ep_import WHERE name = ?")) {
                    statement.setString(1, PROGRESS_NAME);
                    try (var result = statement.executeQuery()) {
                        return result.next() ? result.getLong(1) : 0L;
                    }
                }
            });
        } catch (SQLException e) {
            throw new IOException("Failed to read the journal progress from the database", e);
        }
    }

    private List<PendingEntry> commit(List<PendingEntry> batch) throws SQLException {
        var fresh = new ArrayList<PendingEntry>(batch.size());
        var reached = committed;
        for (var entry : batch) {
            var sequence = entry.sequence();
            if (sequence > 0 && sequence <= committed) {
                continue;
            }
            fresh.add(entry);
            reached = Math.max(reached, sequence);
        }
        if (fresh.isEmpty()) {
            return fresh;
        }
        var target = reached;
        database.transaction(connection -> {
            write(connection, fresh, NOT_ROLLED_BACK);
            if (target > committed) {
                try (var statement = connection.prepareStatement(database.dialect().upsertImportPosition())) {
                    statement.setString(1, PROGRESS_NAME);
                    statement.setLong(2, target);
                    statement.executeUpdate();
                }
            }
            return null;
        });
        committed = target;
        return fresh;
    }

    private void notifyWritten(List<PendingEntry> batch) {
        if (batch.isEmpty()) {
            return;
        }
        try {
            writtenListener.accept(batch);
        } catch (RuntimeException e) {
            logger.log(Level.WARNING, "Failed to process " + batch.size() + " written log entries", e);
        }
    }

    private void clearCaches() {
        actors.clear();
        worlds.clear();
        data.clear();
    }

    private static List<PendingEntry> entriesOf(List<Queued> batch) {
        var entries = new ArrayList<PendingEntry>(batch.size());
        for (var queuedEntry : batch) {
            entries.add(queuedEntry.entry());
        }
        return entries;
    }

    private void settle(List<Queued> batch) {
        var index = 0;
        while (index < batch.size()) {
            var segment = batch.get(index).segment();
            var count = 0;
            while (index < batch.size() && batch.get(index).segment() == segment) {
                count++;
                index++;
            }
            journal.settle(segment, count);
        }
    }

    private List<Queued> poll() {
        var batch = new ArrayList<Queued>(Math.min(batchSize, Math.max(1, queued.get())));
        Queued entry;
        while (batch.size() < batchSize && (entry = queue.poll()) != null) {
            batch.add(entry);
            queued.decrementAndGet();
        }
        return batch;
    }

    private void warnOnBacklog() {
        var backlog = pending();
        var now = System.currentTimeMillis();
        if (backlog > BACKLOG_WARNING && now - lastBacklogWarning > WARNING_INTERVAL_MILLIS) {
            lastBacklogWarning = now;
            logger.warning(backlog + " log entries are waiting to be written - the database cannot keep up.");
        }
    }

    private Void write(Connection connection, List<PendingEntry> batch, BitSet rolledBack) throws SQLException {
        try (var statement = connection.prepareStatement(INSERT)) {
            for (var i = 0; i < batch.size(); i++) {
                var entry = batch.get(i);
                statement.setLong(1, entry.time());
                statement.setInt(2, actors.resolve(connection, entry.actor().ref(), entry.actor().name()));
                statement.setInt(3, worlds.resolve(connection, entry.world()));
                statement.setInt(4, entry.x());
                statement.setInt(5, entry.y());
                statement.setInt(6, entry.z());
                statement.setInt(7, entry.action().id());
                statement.setObject(8, data.resolve(connection, entry.oldData()), Types.INTEGER);
                statement.setObject(9, data.resolve(connection, entry.newData()), Types.INTEGER);
                statement.setInt(10, entry.amount());
                statement.setBytes(11, entry.item());
                statement.setBytes(12, entry.meta());
                statement.setInt(13, rolledBack.get(i) ? 1 : 0);
                statement.addBatch();
            }
            statement.executeBatch();
        }
        return null;
    }
}
