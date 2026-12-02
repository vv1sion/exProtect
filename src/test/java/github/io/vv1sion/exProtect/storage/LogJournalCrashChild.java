package github.io.vv1sion.exProtect.storage;

import github.io.vv1sion.exProtect.model.Action;
import github.io.vv1sion.exProtect.model.Actor;
import github.io.vv1sion.exProtect.model.PendingEntry;
import java.nio.file.Path;
import java.util.logging.Logger;

public final class LogJournalCrashChild {

    private LogJournalCrashChild() {
    }

    public static void main(String[] arguments) throws Exception {
        var folder = Path.of(arguments[0]);
        var count = Integer.parseInt(arguments[1]);
        var database = new SqliteDatabase(folder.resolve("data.db").toFile());
        var writer = new LogWriter(database, folder, Logger.getLogger("child"));
        var actor = new Actor("00000000-0000-0000-0000-000000000009", "Crash");
        for (var i = 0; i < count; i++) {
            writer.log(new PendingEntry(1_000L + i, actor, "world", i, 64, 0, Action.BREAK, "minecraft:stone", "minecraft:air", 0, null, null));
        }
        Thread.sleep(500);
        System.out.println("READY");
        System.out.flush();
        Thread.sleep(Long.MAX_VALUE);
    }
}
