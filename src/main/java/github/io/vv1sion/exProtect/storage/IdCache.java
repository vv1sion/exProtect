package github.io.vv1sion.exProtect.storage;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.HashMap;
import java.util.Map;

final class IdCache {

    private final String upsertSql;
    private final String selectSql;
    private final Map<String, Integer> ids = new HashMap<>();

    IdCache(Dialect dialect, String table) {
        upsertSql = dialect.upsert(table);
        selectSql = "SELECT id FROM " + table + " WHERE ref = ?";
    }

    Integer resolve(Connection connection, String ref, String name) throws SQLException {
        if (ref == null) {
            return null;
        }
        var cached = ids.get(ref);
        if (cached != null) {
            return cached;
        }
        try (var upsert = connection.prepareStatement(upsertSql)) {
            upsert.setString(1, ref);
            upsert.setString(2, name);
            upsert.executeUpdate();
        }
        try (var select = connection.prepareStatement(selectSql)) {
            select.setString(1, ref);
            try (var result = select.executeQuery()) {
                if (!result.next()) {
                    throw new SQLException("Could not resolve id for " + ref);
                }
                var id = result.getInt(1);
                ids.put(ref, id);
                return id;
            }
        }
    }

    Integer resolve(Connection connection, String ref) throws SQLException {
        return resolve(connection, ref, ref);
    }

    void clear() {
        ids.clear();
    }
}
