package github.io.vv1sion.exProtect.storage;

import github.io.vv1sion.exProtect.model.Action;
import github.io.vv1sion.exProtect.model.Actor;
import github.io.vv1sion.exProtect.model.Area;
import github.io.vv1sion.exProtect.model.LogEntry;
import github.io.vv1sion.exProtect.model.LookupFilter;
import github.io.vv1sion.exProtect.model.LookupPage;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

public final class LogRepository {

    public static final int COUNT_LIMIT = 100_000;

    private static final String COLUMNS = "SELECT l.id, l.time, a.name, w.ref, l.x, l.y, l.z, l.action, "
        + "od.ref, nd.ref, l.amount, l.item, l.meta, l.rolled_back";
    private static final List<Action> ROLLBACKABLE = Arrays.stream(Action.values()).filter(Action::rollbackable).toList();
    private static final String ENTITY_ACTIONS = Arrays.stream(Action.values())
        .filter(Action::isEntity)
        .map(action -> String.valueOf(action.id()))
        .reduce((left, right) -> left + ", " + right)
        .orElseThrow();
    private static final int ID_CHUNK = 500;
    private static final int PURGE_CHUNK = 20_000;
    private static final String LAST_PLACER = "SELECT a.ref, a.name FROM ep_log l"
        + " JOIN ep_actor a ON a.id = l.actor JOIN ep_world w ON w.id = l.world"
        + " WHERE w.ref = ? AND l.x = ? AND l.z = ? AND l.y = ? AND l.action = " + Action.PLACE.id()
        + " AND l.rolled_back = 0 AND l.time <= ? ORDER BY l.time DESC, l.id DESC LIMIT 1";

    private final Database database;

    public LogRepository(Database database) {
        this.database = database;
    }

    public LookupPage page(LookupFilter filter, int page, int pageSize) throws SQLException {
        var query = LogQuery.of(filter, database.dialect());
        return database.read(connection -> {
            int total;
            var countSql = "SELECT COUNT(*) FROM (SELECT 1" + LogQuery.FROM + query.where() + " LIMIT " + COUNT_LIMIT + ") AS counted";
            try (var statement = connection.prepareStatement(countSql)) {
                query.bind(statement);
                try (var result = statement.executeQuery()) {
                    total = result.next() ? result.getInt(1) : 0;
                }
            }
            var sql = COLUMNS + LogQuery.FROM + query.where() + " ORDER BY l.time DESC, l.id DESC LIMIT ? OFFSET ?";
            try (var statement = connection.prepareStatement(sql)) {
                var index = query.bind(statement);
                statement.setInt(index + 1, pageSize);
                statement.setInt(index + 2, page * pageSize);
                return new LookupPage(total, page, pageSize, list(statement));
            }
        });
    }

    public LogEntry latestOutside(LookupFilter filter) throws SQLException {
        var area = filter.area();
        if (area == null || area.wholeWorld()) {
            return null;
        }
        var query = LogQuery.of(filter.withArea(Area.wholeWorld(area.world())), database.dialect());
        var sql = COLUMNS + LogQuery.FROM + query.where() + " ORDER BY l.time DESC, l.id DESC LIMIT 1";
        return database.read(connection -> {
            try (var statement = connection.prepareStatement(sql)) {
                query.bind(statement);
                var entries = list(statement);
                return entries.isEmpty() ? null : entries.getFirst();
            }
        });
    }

    public List<LogEntry> changes(LookupFilter filter, boolean rollback, int limit) throws SQLException {
        var query = LogQuery.of(filter, database.dialect())
            .actions(ROLLBACKABLE)
            .and("l.rolled_back = ?", rollback ? 0 : 1)
            .and("(l.action NOT IN (" + ENTITY_ACTIONS + ") OR l.meta IS NOT NULL)");
        var order = rollback ? "DESC" : "ASC";
        var sql = COLUMNS + LogQuery.FROM + query.where() + " ORDER BY l.time " + order + ", l.id " + order + " LIMIT ?";
        return database.read(connection -> {
            try (var statement = connection.prepareStatement(sql)) {
                var index = query.bind(statement);
                statement.setInt(index + 1, limit);
                return list(statement);
            }
        });
    }

    public List<LogEntry> byIds(List<Long> ids, boolean newestFirst) throws SQLException {
        var entries = new ArrayList<LogEntry>(ids.size());
        database.read(connection -> {
            for (var from = 0; from < ids.size(); from += ID_CHUNK) {
                var chunk = ids.subList(from, Math.min(ids.size(), from + ID_CHUNK));
                var sql = COLUMNS + LogQuery.FROM + " WHERE l.id IN (" + LogQuery.placeholders(chunk.size()) + ")";
                try (var statement = connection.prepareStatement(sql)) {
                    for (var i = 0; i < chunk.size(); i++) {
                        statement.setLong(i + 1, chunk.get(i));
                    }
                    entries.addAll(list(statement));
                }
            }
            return null;
        });
        Comparator<LogEntry> order = Comparator.comparingLong(LogEntry::time).thenComparingLong(LogEntry::id);
        entries.sort(newestFirst ? order.reversed() : order);
        return entries;
    }

    public void markRolledBack(List<Long> ids, boolean rolledBack) throws SQLException {
        if (ids.isEmpty()) {
            return;
        }
        database.transaction(connection -> {
            try (var statement = connection.prepareStatement("UPDATE ep_log SET rolled_back = ? WHERE id = ?")) {
                for (var id : ids) {
                    statement.setInt(1, rolledBack ? 1 : 0);
                    statement.setLong(2, id);
                    statement.addBatch();
                }
                statement.executeBatch();
            }
            return null;
        });
    }

    public long purge(long before) throws SQLException {
        var total = 0L;
        while (true) {
            int removed = database.write(connection -> {
                try (var statement = connection.prepareStatement(database.dialect().purge(PURGE_CHUNK))) {
                    statement.setLong(1, before);
                    return statement.executeUpdate();
                }
            });
            total += removed;
            if (removed < PURGE_CHUNK) {
                return total;
            }
        }
    }

    public long purge(LookupFilter filter, long before) throws SQLException {
        var query = LogQuery.of(filter, database.dialect()).and("l.time < ?", before);
        var select = "SELECT l.id" + LogQuery.FROM + query.where() + " ORDER BY l.id LIMIT " + PURGE_CHUNK;
        var total = 0L;
        while (true) {
            int removed = database.write(connection -> {
                var ids = new ArrayList<Long>();
                try (var statement = connection.prepareStatement(select)) {
                    query.bind(statement);
                    try (var result = statement.executeQuery()) {
                        while (result.next()) {
                            ids.add(result.getLong(1));
                        }
                    }
                }
                for (var from = 0; from < ids.size(); from += ID_CHUNK) {
                    var chunk = ids.subList(from, Math.min(ids.size(), from + ID_CHUNK));
                    try (var statement = connection.prepareStatement("DELETE FROM ep_log WHERE id IN (" + LogQuery.placeholders(chunk.size()) + ")")) {
                        for (var i = 0; i < chunk.size(); i++) {
                            statement.setLong(i + 1, chunk.get(i));
                        }
                        statement.executeUpdate();
                    }
                }
                return ids.size();
            });
            total += removed;
            if (removed < PURGE_CHUNK) {
                return total;
            }
        }
    }

    public long approximateCount() throws SQLException {
        return database.read(connection -> {
            try (var statement = connection.createStatement();
                 var result = statement.executeQuery("SELECT COALESCE(MAX(id) - MIN(id) + 1, 0) FROM ep_log")) {
                return result.next() ? result.getLong(1) : 0L;
            }
        });
    }

    public Actor lastPlacer(String world, int x, int y, int z, long before) throws SQLException {
        return database.read(connection -> {
            try (var statement = connection.prepareStatement(LAST_PLACER)) {
                statement.setString(1, world);
                statement.setInt(2, x);
                statement.setInt(3, z);
                statement.setInt(4, y);
                statement.setLong(5, before);
                try (var result = statement.executeQuery()) {
                    return result.next() ? new Actor(result.getString(1), result.getString(2)) : null;
                }
            }
        });
    }

    public long importPosition(String name) throws SQLException {
        return database.read(connection -> {
            try (var statement = connection.prepareStatement("SELECT position FROM ep_import WHERE name = ?")) {
                statement.setString(1, name);
                try (var result = statement.executeQuery()) {
                    return result.next() ? result.getLong(1) : 0L;
                }
            }
        });
    }

    private static List<LogEntry> list(PreparedStatement statement) throws SQLException {
        var entries = new ArrayList<LogEntry>();
        try (var result = statement.executeQuery()) {
            while (result.next()) {
                entries.add(map(result));
            }
        }
        return entries;
    }

    private static LogEntry map(ResultSet result) throws SQLException {
        return new LogEntry(
            result.getLong(1),
            result.getLong(2),
            result.getString(3),
            result.getString(4),
            result.getInt(5),
            result.getInt(6),
            result.getInt(7),
            Action.byId(result.getInt(8)),
            result.getString(9),
            result.getString(10),
            result.getInt(11),
            result.getBytes(12),
            result.getBytes(13),
            result.getInt(14) == 1
        );
    }
}
