package github.io.vv1sion.exProtect.config;

import java.util.concurrent.TimeUnit;
import org.bukkit.configuration.file.FileConfiguration;

public record AlertSettings(
    boolean enabled,
    long windowMillis,
    long cooldownMillis,
    int foreignBlocks,
    int foreignContainerItems,
    String discordWebhook
) {

    public static AlertSettings from(FileConfiguration config) {
        return new AlertSettings(
            config.getBoolean("alerts.enabled", true),
            TimeUnit.SECONDS.toMillis(Math.max(5, config.getLong("alerts.window-seconds", 60))),
            TimeUnit.SECONDS.toMillis(Math.max(0, config.getLong("alerts.cooldown-seconds", 120))),
            Math.max(0, config.getInt("alerts.foreign-blocks", 20)),
            Math.max(0, config.getInt("alerts.foreign-container-items", 64)),
            config.getString("alerts.discord-webhook", "").trim()
        );
    }
}
