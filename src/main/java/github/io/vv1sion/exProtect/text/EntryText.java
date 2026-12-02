package github.io.vv1sion.exProtect.text;

import github.io.vv1sion.exProtect.model.Action;
import github.io.vv1sion.exProtect.model.LogEntry;
import github.io.vv1sion.exProtect.snapshot.BlockMeta;
import github.io.vv1sion.exProtect.snapshot.TileSnapshot;
import io.papermc.paper.registry.RegistryAccess;
import io.papermc.paper.registry.RegistryKey;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.EntityType;

public final class EntryText {

    private static final int TITLE_MESSAGE_LENGTH = 40;
    private static final int LORE_LINE_LENGTH = 40;

    private EntryText() {
    }

    public static Component title(Language language, LogEntry entry) {
        return language.component("entry." + entry.action().key(),
            Placeholder.unparsed("actor", entry.actor()),
            Placeholder.component("target", target(entry)),
            Placeholder.unparsed("amount", String.valueOf(entry.amount())),
            Placeholder.unparsed("message", shorten(message(entry))));
    }

    public static List<Component> details(Language language, LogEntry entry, boolean teleportHint) {
        var lines = new ArrayList<Component>();
        var kind = entry.action().kind();
        if (kind == Action.Kind.MESSAGE && message(entry).length() > TITLE_MESSAGE_LENGTH) {
            for (var part : wrap(message(entry))) {
                lines.add(language.component("entry.message-line", Placeholder.unparsed("text", part)));
            }
        }
        if (entry.action() == Action.SIGN) {
            for (var line : TileSnapshot.signLines(BlockMeta.decode(entry.meta()).after())) {
                lines.add(language.component("entry.sign-line", Placeholder.component("text", line)));
            }
        }
        lines.addAll(language.componentList("entry.lore", position(entry)));
        if (entry.rolledBack()) {
            lines.add(language.component("entry.rolled-back"));
        }
        if (teleportHint) {
            lines.add(language.component("entry.teleport"));
        }
        return lines;
    }

    public static TagResolver position(LogEntry entry) {
        return TagResolver.resolver(
            Placeholder.unparsed("time", TimeFormat.duration(System.currentTimeMillis() - entry.time())),
            Placeholder.unparsed("world", entry.world()),
            Placeholder.unparsed("x", String.valueOf(entry.x())),
            Placeholder.unparsed("y", String.valueOf(entry.y())),
            Placeholder.unparsed("z", String.valueOf(entry.z())));
    }

    public static String targetRef(LogEntry entry) {
        return switch (entry.action()) {
            case PLACE, KILL, ENTITY_PLACE, ENTITY_BREAK -> entry.newData();
            default -> entry.oldData();
        };
    }

    public static String message(LogEntry entry) {
        return entry.action().kind() == Action.Kind.MESSAGE && entry.meta() != null
            ? new String(entry.meta(), StandardCharsets.UTF_8)
            : "";
    }

    public static Material material(String ref) {
        if (ref == null) {
            return null;
        }
        var bracket = ref.indexOf('[');
        return Material.matchMaterial(bracket < 0 ? ref : ref.substring(0, bracket));
    }

    public static EntityType entityType(String ref) {
        var key = ref == null ? null : NamespacedKey.fromString(ref);
        return key == null ? null : RegistryAccess.registryAccess().getRegistry(RegistryKey.ENTITY_TYPE).get(key);
    }

    private static Component target(LogEntry entry) {
        var ref = targetRef(entry);
        if (entry.action().isEntity()) {
            var type = entityType(ref);
            return type != null ? Component.translatable(type) : Component.text(String.valueOf(ref));
        }
        if (ref == null) {
            return Component.empty();
        }
        var material = material(ref);
        return material != null ? Component.translatable(material) : Component.text(ref);
    }

    private static String shorten(String text) {
        return text.length() <= TITLE_MESSAGE_LENGTH ? text : text.substring(0, TITLE_MESSAGE_LENGTH - 1) + "…";
    }

    private static List<String> wrap(String text) {
        var parts = new ArrayList<String>();
        var line = new StringBuilder();
        for (var word : text.split(" ")) {
            if (!line.isEmpty() && line.length() + word.length() + 1 > LORE_LINE_LENGTH) {
                parts.add(line.toString());
                line.setLength(0);
            }
            if (!line.isEmpty()) {
                line.append(' ');
            }
            line.append(word);
        }
        if (!line.isEmpty()) {
            parts.add(line.toString());
        }
        return parts;
    }
}
