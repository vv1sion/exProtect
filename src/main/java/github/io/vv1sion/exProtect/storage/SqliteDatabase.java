package github.io.vv1sion.exProtect.storage;

import java.io.File;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.List;

final class SqliteDatabase implements Database {

    private static final List<String> SCHEMA = List.of(
        "CREATE TABLE IF NOT EXISTS ep_actor (id INTEGER PRIMARY KEY, ref TEXT NOT NULL UNIQUE, name TEXT NOT NULL)",
        "CREATE INDEX IF NOT EXISTS ep_actor_name ON ep_actor (name COLLATE NOCASE)",
        "CREATE TABLE IF NOT EXISTS ep_world (id INTEGER PRIMARY KEY, ref TEXT NOT NULL UNIQUE, name TEXT NOT NULL)",
        "CREATE TABLE IF NOT EXISTS ep_data (id INTEGER PRIMARY KEY, ref TEXT NOT NULL UNIQUE, name TEXT NOT NULL)",
        "CREATE TABLE IF NOT EXISTS ep_log ("
            + "id INTEGER PRIMARY KEY, time INTEGER NOT NULL, actor INTEGER NOT NULL, world INTEGER NOT NULL, "
            + "x INTEGER NOT NULL, y INTEGER NOT NULL, z INTEGER NOT NULL, action INTEGER NOT NULL, "
            + "old_data INTEGER, new_data INTEGER, amount INTEGER NOT NULL DEFAULT 0, item BLOB, "
            + "rolled_back INTEGER NOT NULL DEFAULT 0, meta BLOB)",
        "CREATE TABLE IF NOT EXISTS ep_import (name TEXT PRIMARY KEY, position INTEGER NOT NULL)"
    );
    private static final List<String> INDEXES = List.of(
        "CREATE INDEX IF NOT EXISTS ep_log_location ON ep_log (world, x, z, y)",
        "CREATE INDEX IF NOT EXISTS ep_log_actor ON ep_log (actor, time)",
        "CREATE INDEX IF NOT EXISTS ep_log_time ON ep_log (time)"
    );

    private final File file;
    private final Connection writer;
    private final Connection reader;

    SqliteDatabase(File file) throws SQLException {
        this.file = file;
        var parent = file.getParentFile();
        if (parent != null && !parent.isDirectory() && !parent.mkdirs()) {
            throw new SQLException("Could not create directory " + parent);
        }
        var url = "jdbc:sqlite:" + file.getAbsolutePath();
        writer = DriverManager.getConnection(url);
        try (var statement = writer.createStatement()) {
            statement.execute("PRAGMA journal_mode=WAL");
            statement.execute("PRAGMA synchronous=NORMAL");
            statement.execute("PRAGMA busy_timeout=10000");
            statement.execute("PRAGMA temp_store=MEMORY");
            statement.execute("PRAGMA cache_size=-32000");
            for (var sql : SCHEMA) {
                statement.execute(sql);
            }
            if (!hasColumn("ep_log", "meta")) {
                statement.execute("ALTER TABLE ep_log ADD COLUMN meta BLOB");
            }
            for (var sql : INDEXES) {
                statement.execute(sql);
            }
        }
        reader = DriverManager.getConnection(url);
        try (var statement = reader.createStatement()) {
            statement.execute("PRAGMA busy_timeout=10000");
            statement.execute("PRAGMA temp_store=MEMORY");
            statement.execute("PRAGMA cache_size=-32000");
        }
    }

    private boolean hasColumn(String table, String column) throws SQLException {
        try (var statement = writer.createStatement(); var result = statement.executeQuery("PRAGMA table_info(" + table + ")")) {
            while (result.next()) {
                if (column.equalsIgnoreCase(result.getString("name"))) {
                    return true;
                }
            }
        }
        return false;
    }

    @Override
    public Dialect dialect() {
        return Dialect.SQLITE;
    }

    @Override
    public long sizeBytes() {
        var wal = new File(file.getPath() + "-wal");
        return file.length() + (wal.isFile() ? wal.length() : 0);
    }

    @Override
    public <T> T write(SqlFunction<T> work) throws SQLException {
        synchronized (writer) {
            return work.apply(writer);
        }
    }

    @Override
    public <T> T read(SqlFunction<T> work) throws SQLException {
        synchronized (reader) {
            return work.apply(reader);
        }
    }

    @Override
    public <T> T transaction(SqlFunction<T> work) throws SQLException {
        return write(connection -> {
            connection.setAutoCommit(false);
            try {
                var result = work.apply(connection);
                connection.commit();
                return result;
            } catch (SQLException | RuntimeException e) {
                connection.rollback();
                throw e;
            } finally {
                connection.setAutoCommit(true);
            }
        });
    }

    @Override
    public void close() throws SQLException {
        try {
            reader.close();
        } finally {
            synchronized (writer) {
                try (var statement = writer.createStatement()) {
                    statement.execute("PRAGMA optimize");
                } finally {
                    writer.close();
                }
            }
        }
    }
}
