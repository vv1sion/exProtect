package github.io.vv1sion.exProtect.storage;

import github.io.vv1sion.exProtect.model.Action;
import github.io.vv1sion.exProtect.model.Actor;
import github.io.vv1sion.exProtect.model.PendingEntry;
import java.nio.file.Path;
import java.util.logging.Logger;

public final class LogCrashLoopChild {

    private static final int ACK_INTERVAL = 50;
    private static final long ACK_DELAY_MILLIS = 0;
    private static final long FLUSH_INTERVAL_MILLIS = 25;

    private LogCrashLoopChild() {
    }

    public static void main(String[] arguments) throws Exception {
        var folder = Path.of(arguments[0]);
        var offset = Integer.parseInt(arguments[1]);
        var database = new SqliteDatabase(folder.resolve("data.db").toFile());
        var writer = new LogWriter(database, folder, Logger.getLogger("child"));
        writer.setBatchSize(37);
        var flusher = new Thread(() -> {
            while (true) {
                writer.flush();
                try {
                    Thread.sleep(FLUSH_INTERVAL_MILLIS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return;
                }
            }
        });
        flusher.setDaemon(true);
        flusher.start();
        var actor = new Actor("00000000-0000-0000-0000-000000000009", "Crash");
        for (var i = 0; ; i++) {
            writer.log(new PendingEntry(1_000L + i, actor, "world", offset + i, 64, 0, Action.BREAK, "minecraft:stone", "minecraft:air", 0, null, null));
            if (i % ACK_INTERVAL == ACK_INTERVAL - 1) {
                Thread.sleep(ACK_DELAY_MILLIS);
                System.out.println("ACK " + i);
                System.out.flush();
            }
        }
    }
}
