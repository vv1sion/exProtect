package github.io.vv1sion.exProtect.storage;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import github.io.vv1sion.exProtect.config.MysqlSettings;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

final class MysqlDatabase implements Database {

    private static final String TABLE_OPTIONS = " ENGINE=InnoDB DEFAULT CHARSET=utf8mb4";
    private static final List<String> SCHEMA = List.of(
        "CREATE TABLE IF NOT EXISTS ep_actor ("
            + "id INT AUTO_INCREMENT PRIMARY KEY, ref VARCHAR(255) COLLATE utf8mb4_bin NOT NULL, name VARCHAR(255) NOT NULL, "
            + "UNIQUE KEY ep_actor_ref (ref), KEY ep_actor_name (name))" + TABLE_OPTIONS,
        "CREATE TABLE IF NOT EXISTS ep_world ("
            + "id INT AUTO_INCREMENT PRIMARY KEY, ref VARCHAR(255) COLLATE utf8mb4_bin NOT NULL, name VARCHAR(255) NOT NULL, "
            + "UNIQUE KEY ep_world_ref (ref))" + TABLE_OPTIONS,
        "CREATE TABLE IF NOT EXISTS ep_data ("
            + "id INT AUTO_INCREMENT PRIMARY KEY, ref VARCHAR(768) COLLATE utf8mb4_bin NOT NULL, name VARCHAR(768) NOT NULL, "
            + "UNIQUE KEY ep_data_ref (ref))" + TABLE_OPTIONS,
        "CREATE TABLE IF NOT EXISTS ep_log ("
            + "id BIGINT AUTO_INCREMENT PRIMARY KEY, time BIGINT NOT NULL, actor INT NOT NULL, world INT NOT NULL, "
            + "x INT NOT NULL, y INT NOT NULL, z INT NOT NULL, action SMALLINT NOT NULL, "
            + "old_data INT NULL, new_data INT NULL, amount INT NOT NULL DEFAULT 0, item MEDIUMBLOB NULL, "
            + "rolled_back TINYINT NOT NULL DEFAULT 0, meta MEDIUMBLOB NULL, "
            + "KEY ep_log_location (world, x, z, y), KEY ep_log_actor (actor, time), KEY ep_log_time (time))" + TABLE_OPTIONS,
        "CREATE TABLE IF NOT EXISTS ep_import (name VARCHAR(128) NOT NULL PRIMARY KEY, position BIGINT NOT NULL)" + TABLE_OPTIONS
    );
    private static final String SIZE = "SELECT COALESCE(SUM(data_length + index_length), 0) FROM information_schema.tables "
        + "WHERE table_schema = DATABASE() AND table_name IN ('ep_actor', 'ep_world', 'ep_data', 'ep_log', 'ep_import')";
    private static final Map<String, String> DEFAULT_PROPERTIES = Map.of(
        "rewriteBatchedStatements", "true",
        "cachePrepStmts", "true",
        "prepStmtCacheSize", "250",
        "prepStmtCacheSqlLimit", "2048",
        "useUnicode", "true",
        "characterEncoding", "utf8"
    );

    private final HikariDataSource dataSource;

    MysqlDatabase(MysqlSettings settings) throws SQLException {
        var config = new HikariConfig();
        config.setPoolName("exProtect");
        config.setDriverClassName("com.mysql.cj.jdbc.Driver");
        config.setJdbcUrl(settings.jdbcUrl());
        config.setUsername(settings.username());
        config.setPassword(settings.password());
        config.setMaximumPoolSize(settings.poolSize());
        config.setConnectionTimeout(TimeUnit.SECONDS.toMillis(10));
        config.setKeepaliveTime(TimeUnit.MINUTES.toMillis(5));
        config.setMaxLifetime(TimeUnit.MINUTES.toMillis(30));
        DEFAULT_PROPERTIES.forEach(config::addDataSourceProperty);
        settings.properties().forEach(config::addDataSourceProperty);
        try {
            dataSource = new HikariDataSource(config);
        } catch (RuntimeException e) {
            throw new SQLException("Could not connect to " + settings.jdbcUrl() + ": " + e.getMessage(), e);
        }
        try {
            write(connection -> {
                try (var statement = connection.createStatement()) {
                    for (var sql : SCHEMA) {
                        statement.execute(sql);
                    }
                }
                return null;
            });
        } catch (SQLException | RuntimeException e) {
            dataSource.close();
            throw e;
        }
    }

    @Override
    public Dialect dialect() {
        return Dialect.MYSQL;
    }

    @Override
    public long sizeBytes() throws SQLException {
        return read(connection -> {
            try (var statement = connection.createStatement(); var result = statement.executeQuery(SIZE)) {
                return result.next() ? result.getLong(1) : 0L;
            }
        });
    }

    @Override
    public <T> T write(SqlFunction<T> work) throws SQLException {
        try (var connection = dataSource.getConnection()) {
            return work.apply(connection);
        }
    }

    @Override
    public <T> T read(SqlFunction<T> work) throws SQLException {
        return write(work);
    }

    @Override
    public <T> T transaction(SqlFunction<T> work) throws SQLException {
        try (var connection = dataSource.getConnection()) {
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
        }
    }

    @Override
    public void close() {
        dataSource.close();
    }
}
