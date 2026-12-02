package github.io.vv1sion.exProtect.migration;

import java.io.File;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.Locale;
import java.util.Properties;
import java.util.regex.Pattern;
import org.bukkit.configuration.file.YamlConfiguration;

final class CoreProtectSource implements AutoCloseable {

    private static final Pattern PREFIX = Pattern.compile("[A-Za-z0-9_]*");
    private static final String SQLITE_PREFIX = "co_";

    private final Connection connection;
    private final String prefix;
    private final String description;

    private CoreProtectSource(Connection connection, String prefix, String description) {
        this.connection = connection;
        this.prefix = prefix;
        this.description = description;
    }

    static CoreProtectSource open(File pluginsFolder) throws ImportException, SQLException {
        var folder = new File(pluginsFolder, "CoreProtect");
        var configFile = new File(folder, "config.yml");
        if (!configFile.isFile()) {
            throw new ImportException("import.not-found", configFile.getPath());
        }
        var config = YamlConfiguration.loadConfiguration(configFile);
        var type = config.getString("database-type", config.getBoolean("use-mysql") ? "mysql" : "sqlite").toLowerCase(Locale.ROOT);
        return switch (type) {
            case "sqlite" -> sqlite(folder, config);
            case "mysql" -> mysql(config);
            default -> throw new ImportException("import.unsupported-type", type);
        };
    }

    private static CoreProtectSource sqlite(File folder, YamlConfiguration config) throws ImportException, SQLException {
        var name = config.getString("sqlite-database", "").trim();
        var file = new File(folder, name.isEmpty() ? "database.db" : name);
        if (!file.isFile()) {
            throw new ImportException("import.not-found", file.getPath());
        }
        var connection = DriverManager.getConnection("jdbc:sqlite:" + file.getAbsolutePath());
        try (var statement = connection.createStatement()) {
            statement.execute("PRAGMA busy_timeout=10000");
        } catch (SQLException e) {
            connection.close();
            throw e;
        }
        return new CoreProtectSource(connection, SQLITE_PREFIX, file.getName());
    }

    private static CoreProtectSource mysql(YamlConfiguration config) throws ImportException, SQLException {
        var prefix = config.getString("table-prefix", SQLITE_PREFIX);
        if (!PREFIX.matcher(prefix).matches()) {
            throw new ImportException("import.invalid-prefix", prefix);
        }
        var host = config.getString("mysql-host", "127.0.0.1");
        var port = config.getInt("mysql-port", 3306);
        var database = config.getString("mysql-database", "database");
        var properties = new Properties();
        properties.setProperty("user", config.getString("mysql-username", "root"));
        properties.setProperty("password", config.getString("mysql-password", ""));
        properties.setProperty("useSSL", "false");
        properties.setProperty("allowPublicKeyRetrieval", "true");
        properties.setProperty("characterEncoding", "utf8");
        var url = "jdbc:mysql://" + host + ":" + port + "/" + database;
        return new CoreProtectSource(DriverManager.getConnection(url, properties), prefix, "MySQL " + host + ":" + port + "/" + database);
    }

    Connection connection() {
        return connection;
    }

    String table(String name) {
        return prefix + name;
    }

    boolean hasTable(String name) throws SQLException {
        var table = table(name);
        try (var tables = connection.getMetaData().getTables(connection.getCatalog(), null, table, new String[] {"TABLE"})) {
            while (tables.next()) {
                if (table.equalsIgnoreCase(tables.getString("TABLE_NAME"))) {
                    return true;
                }
            }
        }
        return false;
    }

    String description() {
        return description;
    }

    @Override
    public void close() throws SQLException {
        connection.close();
    }
}
