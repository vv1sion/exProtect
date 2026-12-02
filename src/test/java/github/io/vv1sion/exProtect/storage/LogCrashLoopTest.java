package github.io.vv1sion.exProtect.storage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.Random;
import java.util.logging.Logger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class LogCrashLoopTest {

    private static final int ROUNDS = 10;
    private static final int OFFSET = 1_000_000;

    @TempDir
    Path folder;

    @Test
    void repeatedKillsNeitherLoseNorDuplicateAcknowledgedEntries() throws Exception {
        var random = new Random(42);
        var acknowledged = new int[ROUNDS];
        for (var round = 0; round < ROUNDS; round++) {
            acknowledged[round] = runAndKill(round * OFFSET, 2 + random.nextInt(60));
            trace.add("r" + round + " ack=" + acknowledged[round] + " " + snapshot());
            assertTrue(acknowledged[round] >= 0, "round " + round + " never acknowledged an entry");
        }

        var database = new SqliteDatabase(folder.resolve("data.db").toFile());
        var writer = new LogWriter(database, folder, Logger.getLogger("test"));
        writer.flushAll();
        writer.shutdown();
        var perPosition = new HashMap<Integer, Integer>();
        database.read(connection -> {
            try (var statement = connection.createStatement();
                 var result = statement.executeQuery("SELECT x, COUNT(*) FROM ep_log GROUP BY x")) {
                while (result.next()) {
                    perPosition.put(result.getInt(1), result.getInt(2));
                }
            }
            return null;
        });
        database.close();

        for (Map.Entry<Integer, Integer> row : perPosition.entrySet()) {
            assertEquals(1, row.getValue(), "entry " + row.getKey() + " was written " + row.getValue() + " times");
        }
        for (var round = 0; round < ROUNDS; round++) {
            var missing = new java.util.ArrayList<Integer>();
            for (var i = 0; i <= acknowledged[round]; i++) {
                if (!perPosition.containsKey(round * OFFSET + i)) {
                    missing.add(i);
                }
            }
            assertTrue(missing.isEmpty(), "round " + round + " acked up to " + acknowledged[round] + " missing " + missing
                + " rejected=" + java.util.Arrays.toString(folder.resolve("rejected").toFile().list())
                + " trace=" + trace + " diagnostics=" + diagnostics.stream().filter(line -> !line.isBlank() && !line.startsWith("SLF4J") && !line.startsWith("WARNING: A restricted") && !line.startsWith("WARNING: java.lang") && !line.startsWith("WARNING: Use") && !line.startsWith("WARNING: Restricted")).limit(10).toList() + " journal=" + java.util.Arrays.toString(folder.resolve("journal").toFile().list()));
        }
    }

    private final java.util.List<String> trace = new java.util.ArrayList<>();

    private String snapshot() throws Exception {
        var sizes = new java.util.ArrayList<String>();
        for (var name : new String[] {"journal", "spool", "rejected"}) {
            var files = folder.resolve(name).toFile().listFiles();
            var total = 0L;
            var count = 0;
            if (files != null) {
                for (var file : files) {
                    total += file.length();
                    count++;
                }
            }
            sizes.add(name + "=" + count + "f/" + total + "b");
        }
        var database = new SqliteDatabase(folder.resolve("data.db").toFile());
        try {
            var progress = database.read(connection -> {
                try (var statement = connection.createStatement();
                     var result = statement.executeQuery("SELECT (SELECT COUNT(*) FROM ep_log), (SELECT COALESCE(MAX(position), -1) FROM ep_import WHERE name = 'journal')")) {
                    result.next();
                    return result.getLong(1) + " rows, progress " + result.getLong(2);
                }
            });
            sizes.add(progress);
        } finally {
            database.close();
        }
        return sizes.toString();
    }

    private final java.util.List<String> diagnostics = new java.util.ArrayList<>();

    private int runAndKill(int offset, int acknowledgements) throws Exception {
        var java = ProcessHandle.current().info().command().orElseThrow();
        var child = new ProcessBuilder(java, "-cp", System.getProperty("java.class.path"),
            LogCrashLoopChild.class.getName(), folder.toString(), String.valueOf(offset))
            .redirectErrorStream(true)
            .start();
        var last = -1;
        try (var output = new BufferedReader(new InputStreamReader(child.getInputStream()))) {
            var seen = 0;
            String line;
            while (seen < acknowledgements && (line = output.readLine()) != null) {
                if (line.startsWith("ACK ")) {
                    last = Integer.parseInt(line.substring(4));
                    seen++;
                } else {
                    diagnostics.add(line);
                }
            }
        } finally {
            child.destroyForcibly().waitFor();
        }
        return last;
    }
}
