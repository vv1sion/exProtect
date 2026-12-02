package github.io.vv1sion.exProtect.storage;

import static org.junit.jupiter.api.Assertions.assertEquals;

import github.io.vv1sion.exProtect.model.Action;
import github.io.vv1sion.exProtect.model.Actor;
import github.io.vv1sion.exProtect.model.PendingEntry;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.logging.Logger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class RejectedRequeueTest {

    @TempDir
    Path folder;

    @Test
    void rejectedEntriesReturnToTheDatabase() throws Exception {
        var actor = new Actor("00000000-0000-0000-0000-000000000001", "Steve");
        var rejected = new LogSpool(folder.resolve("rejected"));
        rejected.append(List.of(
            new PendingEntry(1L, actor, "world", 1, 64, 1, Action.BREAK, "minecraft:stone", "minecraft:air", 0, null, null),
            new PendingEntry(2L, actor, "world", 2, 64, 2, Action.PLACE, "minecraft:air", "minecraft:stone", 0, null, null)));

        var database = new SqliteDatabase(folder.resolve("data.db").toFile());
        var writer = new LogWriter(database, folder, Logger.getLogger("test"));
        assertEquals(2, writer.requeueRejected());
        writer.flushAll();
        writer.shutdown();

        var stored = database.read(connection -> {
            try (var statement = connection.createStatement(); var result = statement.executeQuery("SELECT COUNT(*) FROM ep_log")) {
                result.next();
                return result.getLong(1);
            }
        });
        database.close();
        assertEquals(2, stored);
        try (var files = Files.list(folder.resolve("rejected"))) {
            assertEquals(0, files.count());
        }
    }
}
