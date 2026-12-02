package github.io.vv1sion.exProtect.config;

import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;
import org.bukkit.World;
import org.bukkit.configuration.file.FileConfiguration;

public record LoggingSettings(
    boolean blockBreak,
    boolean blockPlace,
    boolean physics,
    boolean buckets,
    boolean liquids,
    boolean explosions,
    boolean fire,
    boolean pistons,
    boolean signs,
    boolean entityChanges,
    boolean containers,
    boolean hoppers,
    boolean worldEdit,
    boolean entities,
    boolean kills,
    boolean items,
    boolean interactions,
    boolean chat,
    boolean commands,
    boolean sessions,
    Set<String> hiddenCommands,
    Set<String> disabledWorlds
) {

    public static LoggingSettings from(FileConfiguration config) {
        return new LoggingSettings(
            config.getBoolean("logging.block-break", true),
            config.getBoolean("logging.block-place", true),
            config.getBoolean("logging.physics", true),
            config.getBoolean("logging.buckets", true),
            config.getBoolean("logging.liquids", true),
            config.getBoolean("logging.explosions", true),
            config.getBoolean("logging.fire", true),
            config.getBoolean("logging.pistons", true),
            config.getBoolean("logging.signs", true),
            config.getBoolean("logging.entity-changes", true),
            config.getBoolean("logging.containers", true),
            config.getBoolean("logging.hoppers", true),
            config.getBoolean("logging.worldedit", true),
            config.getBoolean("logging.entities", true),
            config.getBoolean("logging.kills", true),
            config.getBoolean("logging.items", true),
            config.getBoolean("logging.interactions", true),
            config.getBoolean("logging.chat", true),
            config.getBoolean("logging.commands", true),
            config.getBoolean("logging.sessions", true),
            config.getStringList("logging.hidden-commands").stream()
                .map(command -> command.toLowerCase(Locale.ROOT).replaceFirst("^/", ""))
                .collect(Collectors.toUnmodifiableSet()),
            Set.copyOf(config.getStringList("logging.disabled-worlds"))
        );
    }

    public boolean logs(World world) {
        return !disabledWorlds.contains(world.getName());
    }

    public boolean hidesCommand(String label) {
        var name = label.toLowerCase(Locale.ROOT);
        var namespace = name.indexOf(':');
        return hiddenCommands.contains(name) || namespace >= 0 && hiddenCommands.contains(name.substring(namespace + 1));
    }
}
