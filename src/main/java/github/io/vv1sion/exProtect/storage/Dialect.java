package github.io.vv1sion.exProtect.storage;

public enum Dialect {

    SQLITE("SQLite") {
        @Override
        String upsert(String table) {
            return "INSERT INTO " + table + " (ref, name) VALUES (?, ?) ON CONFLICT(ref) DO UPDATE SET name = excluded.name";
        }

        @Override
        String caseInsensitive(String column) {
            return column + " COLLATE NOCASE";
        }

        @Override
        String purge(int chunk) {
            return "DELETE FROM ep_log WHERE id IN (SELECT id FROM ep_log WHERE time < ? LIMIT " + chunk + ")";
        }

        @Override
        String upsertImportPosition() {
            return "INSERT INTO ep_import (name, position) VALUES (?, ?) ON CONFLICT(name) DO UPDATE SET position = excluded.position";
        }
    },
    MYSQL("MySQL") {
        @Override
        String upsert(String table) {
            return "INSERT INTO " + table + " (ref, name) VALUES (?, ?) ON DUPLICATE KEY UPDATE name = VALUES(name)";
        }

        @Override
        String caseInsensitive(String column) {
            return column;
        }

        @Override
        String purge(int chunk) {
            return "DELETE FROM ep_log WHERE time < ? LIMIT " + chunk;
        }

        @Override
        String upsertImportPosition() {
            return "INSERT INTO ep_import (name, position) VALUES (?, ?) ON DUPLICATE KEY UPDATE position = VALUES(position)";
        }
    };

    private final String displayName;

    Dialect(String displayName) {
        this.displayName = displayName;
    }

    abstract String upsert(String table);

    abstract String caseInsensitive(String column);

    abstract String purge(int chunk);

    abstract String upsertImportPosition();

    public String displayName() {
        return displayName;
    }
}
