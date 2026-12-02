package github.io.vv1sion.exProtect.config;

import java.util.LinkedHashMap;
import java.util.Map;
import org.bukkit.configuration.ConfigurationSection;

public record MysqlSettings(
    String host,
    int port,
    String database,
    String username,
    String password,
    int poolSize,
    Map<String, String> properties
) {

    private static final String PATH = "storage.mysql.";

    public static MysqlSettings from(ConfigurationSection config) {
        var properties = new LinkedHashMap<String, String>();
        var section = config.getConfigurationSection(PATH + "properties");
        if (section != null) {
            for (var key : section.getKeys(false)) {
                properties.put(key, String.valueOf(section.get(key)));
            }
        }
        return new MysqlSettings(
            config.getString(PATH + "host", "localhost"),
            config.getInt(PATH + "port", 3306),
            config.getString(PATH + "database", "exprotect"),
            config.getString(PATH + "username", "exprotect"),
            config.getString(PATH + "password", ""),
            Math.max(2, config.getInt(PATH + "pool-size", 6)),
            Map.copyOf(properties)
        );
    }

    public String jdbcUrl() {
        return "jdbc:mysql://" + host + ":" + port + "/" + database;
    }
}
