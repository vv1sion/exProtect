package github.io.vv1sion.exProtect.storage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import github.io.vv1sion.exProtect.model.Action;
import github.io.vv1sion.exProtect.model.Actor;
import github.io.vv1sion.exProtect.model.LogEntry;
import github.io.vv1sion.exProtect.model.LookupFilter;
import github.io.vv1sion.exProtect.model.PendingEntry;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.SQLException;
import java.util.List;
import java.util.Set;
import java.util.logging.Logger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

abstract class LogRepositoryContract {

    private static final Actor STEVE = new Actor("00000000-0000-0000-0000-000000000001", "Steve");
    private static final Actor ALEX = new Actor("00000000-0000-0000-0000-000000000002", "Alex");

    @TempDir
    Path folder;

    private Database database;
    private LogWriter writer;
    private LogRepository repository;

    @BeforeEach
    void open() throws SQLException, IOException {
        database = open(folder);
        writer = new LogWriter(database, folder, Logger.getLogger("test"));
        repository = new LogRepository(database);
    }

    @AfterEach
    void close() throws SQLException {
        try {
            cleanUp(database);
        } finally {
            database.close();
        }
    }

    abstract Database open(Path folder) throws SQLException;

    void cleanUp(Database database) throws SQLException {
    }

    @Test
    void matchesActorsCaseInsensitively() throws SQLException {
        log(STEVE, 1_000, "minecraft:stone");
        log(ALEX, 2_000, "minecraft:stone");

        var page = repository.page(filter(List.of("steve"), List.of()), 0, 10);

        assertEquals(1, page.total());
        assertEquals("Steve", page.entries().getFirst().actor());
    }

    @Test
    void matchesTargetsWithStatesButTreatsUnderscoreLiterally() throws SQLException {
        log(STEVE, 1_000, "minecraft:diamond_ore");
        log(STEVE, 2_000, "minecraft:diamond_ore[lit=false]");
        log(STEVE, 3_000, "minecraft:diamondXore[lit=false]");

        var page = repository.page(filter(List.of(), List.of("minecraft:diamond_ore")), 0, 10);

        assertEquals(2, page.total());
        assertEquals(List.of(2_000L, 1_000L), page.entries().stream().map(LogEntry::time).toList());
    }

    @Test
    void purgesOnlyOlderEntries() throws SQLException {
        log(STEVE, 1_000, "minecraft:stone");
        log(STEVE, 2_000, "minecraft:stone");
        log(STEVE, 3_000, "minecraft:stone");

        assertEquals(2, repository.purge(2_500));
        assertEquals(1, repository.page(filter(List.of(), List.of()), 0, 10).total());
    }

    @Test
    void findsLatestPlacerBeforeTheGivenTime() throws SQLException {
        place(STEVE, 1_000, 5);
        place(ALEX, 2_000, 5);
        place(ALEX, 3_000, 6);

        assertEquals(STEVE, repository.lastPlacer("world", 5, 64, 0, 1_500));
        assertEquals(ALEX, repository.lastPlacer("world", 5, 64, 0, 2_500));
        assertNull(repository.lastPlacer("world", 6, 64, 0, 2_500));
        assertNull(repository.lastPlacer("other", 5, 64, 0, 5_000));
    }

    @Test
    void spillsEntriesBeyondTheQueueLimitWithoutLosingThem() throws SQLException {
        writer.setMaxQueue(2);
        for (var i = 0; i < 3; i++) {
            writer.log(new PendingEntry(i, STEVE, "world", 0, 64, 0, Action.BREAK, "minecraft:stone", "minecraft:air", 0, null, null));
        }

        writer.flushAll();

        assertEquals(0, writer.pending());
        assertEquals(3, repository.page(filter(List.of(), List.of()), 0, 10).total());
    }

    @Test
    void writesSpooledEntriesAfterARestart() throws SQLException, IOException {
        writer.log(new PendingEntry(1_000, STEVE, "world", 0, 64, 0, Action.BREAK, "minecraft:stone", "minecraft:air", 0, null, null));
        writer.log(new PendingEntry(2_000, ALEX, "world", 0, 64, 0, Action.BREAK, "minecraft:stone", "minecraft:air", 0, null, null));
        database.close();

        writer.shutdown();
        assertEquals(2, writer.pending());

        database = open(folder);
        writer = new LogWriter(database, folder, Logger.getLogger("test"));
        repository = new LogRepository(database);
        assertEquals(2, writer.pending());

        writer.flushAll();

        assertEquals(0, writer.pending());
        assertEquals(2, repository.page(filter(List.of(), List.of()), 0, 10).total());
    }

    @Test
    void isolatesARejectedEntryAndMovesItAsideWithoutLosingTheRest() throws SQLException, IOException {
        writer.log(new PendingEntry(1_000, STEVE, "world", 0, 64, 0, Action.BREAK, "minecraft:stone", "minecraft:air", 0, null, null));
        writer.log(new PendingEntry(2_000, STEVE, "world", 0, 64, 0, null, "minecraft:stone", "minecraft:air", 0, null, null));
        writer.log(new PendingEntry(3_000, STEVE, "world", 0, 64, 0, Action.BREAK, "minecraft:stone", "minecraft:air", 0, null, null));

        for (var i = 0; i < 20 && writer.pending() > 0; i++) {
            writer.flushAll();
        }

        assertEquals(0, writer.pending());
        assertEquals(2, repository.page(filter(List.of(), List.of()), 0, 10).total());
        try (var files = Files.list(folder.resolve("rejected"))) {
            assertEquals(1, files.filter(file -> file.getFileName().toString().endsWith(".seg")).count());
        }
    }

    private void place(Actor actor, long time, int x) {
        writer.log(new PendingEntry(time, actor, "world", x, 64, 0, Action.PLACE, "minecraft:air", "minecraft:stone", 0, null, null));
        writer.flushAll();
    }

    private void log(Actor actor, long time, String data) {
        writer.log(new PendingEntry(time, actor, "world", 0, 64, 0, Action.BREAK, data, "minecraft:air", 0, null, null));
        writer.flushAll();
    }

    private static LookupFilter filter(List<String> actors, List<String> targets) {
        return new LookupFilter("", actors, List.of(), 0, null, Set.of(), targets, List.of());
    }
}
