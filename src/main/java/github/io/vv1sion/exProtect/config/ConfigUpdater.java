package github.io.vv1sion.exProtect.config;

import java.io.File;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

public final class ConfigUpdater {

    private ConfigUpdater() {
    }

    public static boolean update(JavaPlugin plugin, String fileName) {
        File file = new File(plugin.getDataFolder(), fileName);
        if (!file.exists()) {
            plugin.saveResource(fileName, false);
            return false;
        }

        YamlConfiguration defaults;
        try (InputStream in = plugin.getResource(fileName)) {
            if (in == null) {
                plugin.getLogger().warning("No default '" + fileName + "' found in jar, skipping config update.");
                return false;
            }
            defaults = YamlConfiguration.loadConfiguration(new InputStreamReader(in, StandardCharsets.UTF_8));
        } catch (Exception e) {
            plugin.getLogger().warning("Failed to read default '" + fileName + "' for config update: " + e.getMessage());
            return false;
        }

        YamlConfiguration user = YamlConfiguration.loadConfiguration(file);

        List<String> added = new ArrayList<>();
        for (String key : defaults.getKeys(true)) {
            if (defaults.isConfigurationSection(key)) {
                continue;
            }
            if (!user.contains(key)) {
                user.set(key, defaults.get(key));
                added.add(key);
            }
        }

        if (added.isEmpty()) {
            return false;
        }

        try {
            File backup = new File(plugin.getDataFolder(), fileName + ".bak");
            Files.copy(file.toPath(), backup.toPath(), StandardCopyOption.REPLACE_EXISTING);
            user.save(file);
            plugin.getLogger().info(
                "Updated '" + fileName + "': added " + added.size() + " missing key(s): "
                    + String.join(", ", added) + " (backup: " + backup.getName() + ")");
            return true;
        } catch (Exception e) {
            plugin.getLogger().warning("Failed to update '" + fileName + "': " + e.getMessage());
            return false;
        }
    }
}
