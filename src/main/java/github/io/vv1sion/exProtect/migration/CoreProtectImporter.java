package github.io.vv1sion.exProtect.migration;

import github.io.vv1sion.exProtect.model.Action;
import github.io.vv1sion.exProtect.model.Actor;
import github.io.vv1sion.exProtect.model.PendingEntry;
import github.io.vv1sion.exProtect.storage.LogRepository;
import github.io.vv1sion.exProtect.storage.LogWriter;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import java.util.regex.Pattern;
import org.bukkit.Bukkit;

public final class CoreProtectImporter {

    private static final int BATCH_SIZE = 5_000;
    private static final String CURSOR_PREFIX = "coreprotect:";
    private static final String AIR = "minecraft:air";
    private static final String PLAYER = "minecraft:player";
    private static final String LOCATION = "user, wid, x, y, z, time";
    private static final Pattern DIGITS = Pattern.compile("\\d{1,9}");

    private final LogWriter writer;
    private final LogRepository repository;
    private final File pluginsFolder;
    private final AtomicBoolean running = new AtomicBoolean();
    private volatile boolean cancelled;

    public CoreProtectImporter(LogWriter writer, LogRepository repository, File pluginsFolder) {
        this.writer = writer;
        this.repository = repository;
        this.pluginsFolder = pluginsFolder;
    }

    public record Progress(String source, String table, long imported) {
    }

    public record Result(String source, long imported, long skipped, long metaLost, boolean cancelled) {
    }

    @FunctionalInterface
    private interface RowMapper {

        Row map(ResultSet row) throws SQLException;
    }

    private record Row(PendingEntry entry, boolean rolledBack) {
    }

    private record Table(String name, String columns, RowMapper mapper) {
    }

    public boolean isRunning() {
        return running.get();
    }

    public void cancel() {
        cancelled = true;
    }

    public Result run(Consumer<Progress> progress) throws ImportException, SQLException {
        if (!running.compareAndSet(false, true)) {
            throw new ImportException("import.running", "");
        }
        cancelled = false;
        try (var source = CoreProtectSource.open(pluginsFolder)) {
            return new Run(source, progress).execute();
        } finally {
            running.set(false);
        }
    }

    private final class Run {

        private final CoreProtectSource source;
        private final Consumer<Progress> progress;
        private final Map<Integer, Actor> users = new HashMap<>();
        private final Map<Integer, String> worlds = new HashMap<>();
        private final Map<Integer, String> materials = new HashMap<>();
        private final Map<Integer, String> blockStates = new HashMap<>();
        private final Map<Integer, String> entities = new HashMap<>();
        private final Map<String, String> canonicalBlocks = new HashMap<>();
        private long imported;
        private long skipped;
        private long metaLost;

        private Run(CoreProtectSource source, Consumer<Progress> progress) {
            this.source = source;
            this.progress = progress;
        }

        private Result execute() throws ImportException, SQLException {
            if (!source.hasTable("block") || !source.hasTable("user") || !source.hasTable("world")) {
                throw new ImportException("import.not-found", source.description());
            }
            loadLookups();
            for (var table : tables()) {
                if (cancelled) {
                    break;
                }
                if (source.hasTable(table.name())) {
                    copy(table);
                }
            }
            return new Result(source.description(), imported, skipped, metaLost, cancelled);
        }

        private List<Table> tables() {
            return List.of(
                new Table("block", LOCATION + ", type, data, blockdata, action, rolled_back", this::block),
                new Table("container", LOCATION + ", type, amount, metadata, action, rolled_back", row -> item(row, "metadata")),
                new Table("item", LOCATION + ", type, amount, data, action, rolled_back", row -> item(row, "data")),
                new Table("chat", LOCATION + ", message", row -> message(row, Action.CHAT)),
                new Table("command", LOCATION + ", message", row -> message(row, Action.COMMAND)),
                new Table("session", LOCATION + ", action", this::session)
            );
        }

        private void loadLookups() throws SQLException {
            query("SELECT rowid, user, uuid FROM " + source.table("user"), row -> {
                var name = row.getString(2);
                if (name != null) {
                    var uuid = row.getString(3);
                    users.put(row.getInt(1), uuid == null || uuid.isBlank() ? new Actor(name, name) : new Actor(uuid, name));
                }
            });
            query("SELECT id, world FROM " + source.table("world"), row -> worlds.put(row.getInt(1), row.getString(2)));
            loadMap("material_map", "material", materials);
            loadMap("blockdata_map", "data", blockStates);
            loadMap("entity_map", "entity", entities);
        }

        private void loadMap(String table, String column, Map<Integer, String> target) throws SQLException {
            if (source.hasTable(table)) {
                query("SELECT id, " + column + " FROM " + source.table(table), row -> {
                    var value = row.getString(2);
                    if (value != null) {
                        target.put(row.getInt(1), value.trim().toLowerCase(Locale.ROOT));
                    }
                });
            }
        }

        private void query(String sql, RowConsumer consumer) throws SQLException {
            try (var statement = source.connection().createStatement(); var result = statement.executeQuery(sql)) {
                while (result.next()) {
                    consumer.accept(result);
                }
            }
        }

        private void copy(Table table) throws SQLException {
            var cursor = CURSOR_PREFIX + table.name();
            var position = repository.importPosition(cursor);
            var sql = "SELECT rowid, " + table.columns() + " FROM " + source.table(table.name())
                + " WHERE rowid > ? ORDER BY rowid LIMIT " + BATCH_SIZE;
            try (var statement = source.connection().prepareStatement(sql)) {
                while (!cancelled) {
                    var entries = new ArrayList<PendingEntry>(BATCH_SIZE);
                    var rolledBack = new BitSet();
                    var rows = 0;
                    var last = position;
                    statement.setLong(1, position);
                    try (var result = statement.executeQuery()) {
                        while (result.next()) {
                            rows++;
                            last = result.getLong(1);
                            var row = table.mapper().map(result);
                            if (row == null) {
                                skipped++;
                                continue;
                            }
                            if (row.rolledBack()) {
                                rolledBack.set(entries.size());
                            }
                            entries.add(row.entry());
                        }
                    }
                    if (rows == 0) {
                        return;
                    }
                    writer.importBatch(entries, rolledBack, cursor, last);
                    position = last;
                    imported += entries.size();
                    progress.accept(new Progress(source.description(), table.name(), imported));
                    if (rows < BATCH_SIZE) {
                        return;
                    }
                }
            }
        }

        private Row block(ResultSet row) throws SQLException {
            var action = row.getInt("action");
            if (action == 3) {
                return kill(row);
            }
            var block = blockData(row.getInt("type"), row.getBytes("blockdata"));
            if (block == null) {
                return null;
            }
            return switch (action) {
                case 0 -> entry(row, Action.BREAK, block, AIR, 0, null, null, rolledBack(row));
                case 1 -> entry(row, Action.PLACE, AIR, block, 0, null, null, rolledBack(row));
                case 2 -> entry(row, Action.INTERACT, block, block, 0, null, null, false);
                default -> null;
            };
        }

        private Row kill(ResultSet row) throws SQLException {
            var type = row.getInt("type");
            var entity = type == 0 ? PLAYER : entities.get(type);
            if (entity == null) {
                return null;
            }
            return entry(row, Action.KILL, null, entity.contains(":") ? entity : "minecraft:" + entity, 0, null, null,
                rolledBack(row));
        }

        private Row item(ResultSet row, String metadataColumn) throws SQLException {
            var action = switch (row.getInt("action")) {
                case 0 -> metadataColumn.equals("metadata") ? Action.CONTAINER_REMOVE : null;
                case 1 -> metadataColumn.equals("metadata") ? Action.CONTAINER_ADD : null;
                case 2 -> Action.DROP;
                case 3 -> Action.PICKUP;
                default -> null;
            };
            var material = materials.get(row.getInt("type"));
            if (action == null || material == null) {
                return null;
            }
            var decoded = CoreProtectItems.decode(material, row.getBytes(metadataColumn));
            if (decoded == null) {
                return null;
            }
            if (decoded.metaLost()) {
                metaLost++;
            }
            var item = decoded.item();
            return entry(row, action, item.getType().getKey().toString(), null, Math.max(1, row.getInt("amount")),
                item.serializeAsBytes(), null, rolledBack(row));
        }

        private Row message(ResultSet row, Action action) throws SQLException {
            var message = row.getString("message");
            if (message == null) {
                return null;
            }
            return entry(row, action, null, null, 0, null, message.getBytes(StandardCharsets.UTF_8), false);
        }

        private Row session(ResultSet row) throws SQLException {
            var action = switch (row.getInt("action")) {
                case 0 -> Action.QUIT;
                case 1 -> Action.JOIN;
                default -> null;
            };
            return action == null ? null : entry(row, action, null, null, 0, null, new byte[0], false);
        }

        private static boolean rolledBack(ResultSet row) throws SQLException {
            return row.getInt("rolled_back") == 1;
        }

        private Row entry(ResultSet row, Action action, String oldData, String newData, int amount, byte[] item, byte[] meta,
                          boolean rolledBack) throws SQLException {
            var actor = users.get(row.getInt("user"));
            var world = worlds.get(row.getInt("wid"));
            if (actor == null || world == null) {
                return null;
            }
            var entry = new PendingEntry(row.getLong("time") * 1000L, actor, world,
                row.getInt("x"), row.getInt("y"), row.getInt("z"), action, oldData, newData, amount, item, meta);
            return new Row(entry, rolledBack);
        }

        private String blockData(int type, byte[] states) {
            var material = materials.get(type);
            if (material == null) {
                return null;
            }
            var raw = material;
            if (states != null && states.length > 0) {
                var parts = new ArrayList<String>();
                for (var id : new String(states, StandardCharsets.UTF_8).split(",")) {
                    var trimmed = id.trim();
                    var state = DIGITS.matcher(trimmed).matches() ? blockStates.get(Integer.parseInt(trimmed)) : null;
                    if (state != null) {
                        parts.add(state);
                    }
                }
                if (!parts.isEmpty()) {
                    raw = material + "[" + String.join(",", parts) + "]";
                }
            }
            var canonical = canonicalBlocks.computeIfAbsent(raw, CoreProtectImporter::canonicalize);
            return canonical.isEmpty() ? null : canonical;
        }
    }

    @FunctionalInterface
    private interface RowConsumer {

        void accept(ResultSet row) throws SQLException;
    }

    private static String canonicalize(String blockData) {
        try {
            var data = Bukkit.createBlockData(blockData);
            return data.getMaterial().isAir() ? "" : data.getAsString();
        } catch (IllegalArgumentException e) {
            return "";
        }
    }
}
