package github.io.vv1sion.exProtect.storage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import github.io.vv1sion.exProtect.model.Action;
import github.io.vv1sion.exProtect.model.Actor;
import github.io.vv1sion.exProtect.model.PendingEntry;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Logger;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class LogJournalTest {

    private static final Actor STEVE = new Actor("00000000-0000-0000-0000-000000000001", "Steve");

    @TempDir
    Path folder;

    @Test
    void killedProcessLosesNoJournaledEntries() throws Exception {
        var java = ProcessHandle.current().info().command().orElseThrow();
        var child = new ProcessBuilder(java, "-cp", System.getProperty("java.class.path"),
            LogJournalCrashChild.class.getName(), folder.toString(), "2500")
            .redirectErrorStream(true)
            .start();
        try (var output = new BufferedReader(new InputStreamReader(child.getInputStream()))) {
            String line;
            do {
                line = output.readLine();
            } while (line != null && !line.equals("READY"));
            assertEquals("READY", line);
        }
        child.destroyForcibly().waitFor();
        assertEquals(0, count(folder), "nothing was flushed to the database before the kill");

        var database = new SqliteDatabase(folder.resolve("data.db").toFile());
        var writer = new LogWriter(database, folder, Logger.getLogger("test"));
        writer.flushAll();
        writer.shutdown();
        database.close();
        assertEquals(2500, count(folder));
        try (var files = Files.list(folder.resolve("journal"))) {
            assertEquals(0, files.count());
        }
    }

    @Test
    void truncatedTailKeepsValidPrefix() throws Exception {
        var spool = new LogSpool(folder.resolve("spool"));
        var journalFolder = folder.resolve("journal");
        var first = new LogJournal(journalFolder, folder.resolve("rejected"), Logger.getLogger("test"), spool::append);
        for (var i = 0; i < 10; i++) {
            first.append(entry(i), (sequenced, segment) -> { });
        }
        first.close();
        var file = onlyFile(journalFolder);
        var bytes = Files.readAllBytes(file);
        var used = usedLength(bytes);
        java.util.Arrays.fill(bytes, used - 5, used, (byte) 0);
        Files.write(file, bytes);

        var second = new LogJournal(journalFolder, folder.resolve("rejected"), Logger.getLogger("test"), spool::append);
        second.close();
        assertEquals(9, spool.entries());
        try (var files = Files.list(journalFolder)) {
            assertEquals(0, files.count());
        }
    }

    @Test
    void corruptMiddleKeepsPrefixAndQuarantinesFile() throws Exception {
        var spool = new LogSpool(folder.resolve("spool"));
        var journalFolder = folder.resolve("journal");
        var first = new LogJournal(journalFolder, folder.resolve("rejected"), Logger.getLogger("test"), spool::append);
        for (var i = 0; i < 10; i++) {
            first.append(entry(i), (sequenced, segment) -> { });
        }
        first.close();
        var file = onlyFile(journalFolder);
        var bytes = Files.readAllBytes(file);
        bytes[usedLength(bytes) / 2] ^= 0x55;
        Files.write(file, bytes);

        var second = new LogJournal(journalFolder, folder.resolve("rejected"), Logger.getLogger("test"), spool::append);
        second.close();
        assertTrue(spool.entries() > 0 && spool.entries() < 10);
        try (var files = Files.list(folder.resolve("rejected"))) {
            assertEquals(1, files.count());
        }
    }

    @Test
    void settledSegmentsAreDeleted() throws Exception {
        var spool = new LogSpool(folder.resolve("spool"));
        var journalFolder = folder.resolve("journal");
        var journal = new LogJournal(journalFolder, folder.resolve("rejected"), Logger.getLogger("test"), spool::append);
        var segments = new ArrayList<Long>();
        for (var i = 0; i < 5; i++) {
            journal.append(entry(i), (sequenced, segment) -> segments.add(segment));
        }
        journal.rotate();
        journal.append(entry(99), (sequenced, segment) -> segments.add(segment));
        Thread.sleep(200);
        journal.collect();
        assertEquals(2, usedFiles(journalFolder));
        journal.settle(segments.getFirst(), 5);
        journal.collect();
        assertEquals(1, usedFiles(journalFolder));
        journal.close();
    }

    @Test
    void replayedJournalAfterCommitDoesNotDuplicateEntries() throws Exception {
        var database = new SqliteDatabase(folder.resolve("data.db").toFile());
        var writer = new LogWriter(database, folder, Logger.getLogger("test"));
        for (var i = 0; i < 50; i++) {
            writer.log(entry(i));
        }
        Thread.sleep(300);
        var snapshot = new java.util.HashMap<String, byte[]>();
        for (var file : filesIn(folder.resolve("journal"))) {
            snapshot.put(file.getFileName().toString(), Files.readAllBytes(file));
        }
        assertTrue(!snapshot.isEmpty());
        writer.flushAll();
        writer.shutdown();
        database.close();
        assertEquals(50, count(folder));
        for (var file : snapshot.entrySet()) {
            Files.write(folder.resolve("journal").resolve(file.getKey()), file.getValue());
        }

        database = new SqliteDatabase(folder.resolve("data.db").toFile());
        writer = new LogWriter(database, folder, Logger.getLogger("test"));
        for (var i = 50; i < 60; i++) {
            writer.log(entry(i));
        }
        writer.flushAll();
        writer.shutdown();
        database.close();

        assertEquals(60, count(folder));
    }

    @Test
    void replayedJournalWithoutCommitIsWrittenExactlyOnce() throws Exception {
        var database = new SqliteDatabase(folder.resolve("data.db").toFile());
        var writer = new LogWriter(database, folder, Logger.getLogger("test"));
        for (var i = 0; i < 50; i++) {
            writer.log(entry(i));
        }
        Thread.sleep(300);
        var snapshot = new java.util.HashMap<String, byte[]>();
        for (var file : filesIn(folder.resolve("journal"))) {
            snapshot.put(file.getFileName().toString(), Files.readAllBytes(file));
        }
        writer.shutdown();
        database.close();
        for (var file : snapshot.entrySet()) {
            Files.write(folder.resolve("journal").resolve(file.getKey()), file.getValue());
        }

        database = new SqliteDatabase(folder.resolve("data.db").toFile());
        writer = new LogWriter(database, folder, Logger.getLogger("test"));
        writer.flushAll();
        writer.shutdown();
        database.close();

        assertEquals(50, count(folder));
    }

    @Test
    void strictSyncJournalsEveryEntryBeforeReturning() throws Exception {
        var spool = new LogSpool(folder.resolve("spool"));
        var journalFolder = folder.resolve("journal");
        var first = new LogJournal(journalFolder, folder.resolve("rejected"), Logger.getLogger("test"), spool::append);
        first.setSyncInterval(0);
        for (var i = 0; i < 20; i++) {
            assertTrue(first.append(entry(i), (sequenced, segment) -> { }) != LogJournal.UNJOURNALED);
        }
        first.close();

        var second = new LogJournal(journalFolder, folder.resolve("rejected"), Logger.getLogger("test"), spool::append);
        second.close();
        assertEquals(20, spool.entries());
    }

    private static PendingEntry entry(int index) {
        return new PendingEntry(1_000L + index, STEVE, "world", index, 64, 0, Action.BREAK, "minecraft:stone", "minecraft:air", 0, null, null);
    }

    private static int usedLength(byte[] bytes) {
        var buffer = java.nio.ByteBuffer.wrap(bytes);
        var position = 0;
        while (position + 8 <= bytes.length && buffer.getInt(position) != 0) {
            position += 8 + buffer.getInt(position);
        }
        return position;
    }

    private static int usedFiles(Path directory) throws IOException {
        var used = 0;
        for (var file : filesIn(directory)) {
            if (usedLength(Files.readAllBytes(file)) > 0) {
                used++;
            }
        }
        return used;
    }

    private static Path onlyFile(Path directory) throws IOException {
        var files = filesIn(directory);
        assertEquals(1, files.size());
        return files.getFirst();
    }

    private static List<Path> filesIn(Path directory) throws IOException {
        try (Stream<Path> files = Files.list(directory)) {
            return files.toList();
        }
    }

    private static long count(Path folder) throws SQLException {
        var database = new SqliteDatabase(folder.resolve("data.db").toFile());
        try {
            return database.read(connection -> {
                try (var statement = connection.createStatement(); var result = statement.executeQuery("SELECT COUNT(*) FROM ep_log")) {
                    result.next();
                    return result.getLong(1);
                }
            });
        } finally {
            database.close();
        }
    }
}
