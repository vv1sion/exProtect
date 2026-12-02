package github.io.vv1sion.exProtect.storage;

import github.io.vv1sion.exProtect.config.MysqlSettings;
import java.io.File;
import java.sql.SQLException;
import java.util.Locale;
import org.bukkit.configuration.ConfigurationSection;

public sealed interface Database extends AutoCloseable permits SqliteDatabase, MysqlDatabase {

    static Database open(ConfigurationSection config, File dataFolder) throws SQLException {
        var type = config.getString("storage.type", "sqlite").toLowerCase(Locale.ROOT);
        return switch (type) {
            case "sqlite" -> new SqliteDatabase(new File(dataFolder, config.getString("storage.file", "data.db")));
            case "mysql", "mariadb" -> new MysqlDatabase(MysqlSettings.from(config));
            default -> throw new SQLException("Unknown storage type '" + type + "' - use sqlite or mysql.");
        };
    }

    Dialect dialect();

    long sizeBytes() throws SQLException;

    <T> T write(SqlFunction<T> work) throws SQLException;

    <T> T read(SqlFunction<T> work) throws SQLException;

    <T> T transaction(SqlFunction<T> work) throws SQLException;

    @Override
    void close() throws SQLException;
}
