package github.io.vv1sion.exProtect.rollback;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.logging.Logger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class UndoStoreTest {

    @TempDir
    Path folder;

    @Test
    void roundTripSurvivesRestartAndDelete() throws Exception {
        var store = new UndoStore(folder, Logger.getLogger("test"));
        store.save("console:Server", new UndoEntry(List.of(1L, 5L, 9L), true));
        store.save("00000000-0000-0000-0000-000000000001", new UndoEntry(List.of(2L), false));

        var loaded = new UndoStore(folder, Logger.getLogger("test")).load();
        assertEquals(2, loaded.size());
        assertEquals(List.of(1L, 5L, 9L), loaded.get("console:Server").ids());
        assertTrue(loaded.get("console:Server").rollback());
        assertFalse(loaded.get("00000000-0000-0000-0000-000000000001").rollback());

        store.delete("console:Server");
        assertEquals(1, new UndoStore(folder, Logger.getLogger("test")).load().size());
    }

    @Test
    void corruptFileIsQuarantinedNotDropped() throws Exception {
        var store = new UndoStore(folder, Logger.getLogger("test"));
        store.save("console:Server", new UndoEntry(List.of(1L, 2L, 3L), true));
        Path file;
        try (var files = Files.list(folder)) {
            file = files.findFirst().orElseThrow();
        }
        var bytes = Files.readAllBytes(file);
        Files.write(file, java.util.Arrays.copyOf(bytes, bytes.length - 3));

        assertTrue(new UndoStore(folder, Logger.getLogger("test")).load().isEmpty());
        try (var files = Files.list(folder)) {
            assertTrue(files.anyMatch(path -> path.getFileName().toString().endsWith(".corrupt")));
        }
    }
}
