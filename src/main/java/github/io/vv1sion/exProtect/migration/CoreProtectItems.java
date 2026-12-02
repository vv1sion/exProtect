package github.io.vv1sion.exProtect.migration;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.ObjectInputFilter;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.bukkit.Material;
import org.bukkit.configuration.serialization.ConfigurationSerialization;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.util.io.BukkitObjectInputStream;

final class CoreProtectItems {

    private static final ObjectInputFilter FILTER = ObjectInputFilter.Config.createFilter(
        "maxdepth=32;maxrefs=100000;java.lang.*;java.util.*;org.bukkit.**;com.google.common.collect.**;!*");
    private static final Set<Object> LOCATION_KEYS = Set.of("slot", "facing");

    private CoreProtectItems() {
    }

    record Decoded(ItemStack item, boolean metaLost) {
    }

    static Decoded decode(String material, byte[] metadata) {
        var type = Material.matchMaterial(material);
        if (type == null || !type.isItem() || type.isAir()) {
            return null;
        }
        var item = ItemStack.of(type);
        if (metadata == null || metadata.length == 0) {
            return new Decoded(item, false);
        }
        List<?> groups;
        try {
            groups = groups(metadata);
        } catch (IOException | ClassNotFoundException | ClassCastException e) {
            return new Decoded(item, true);
        }
        var meta = serializedMeta(groups);
        var lost = hasUnsupportedParts(groups, meta != null);
        if (meta == null) {
            return new Decoded(item, lost);
        }
        try {
            var deserialized = (ItemMeta) ConfigurationSerialization.deserializeObject(meta, ConfigurationSerialization.getClassByAlias("ItemMeta"));
            if (deserialized == null || !item.setItemMeta(deserialized)) {
                return new Decoded(item, true);
            }
        } catch (IllegalArgumentException | ClassCastException e) {
            return new Decoded(item, true);
        }
        return new Decoded(item, lost);
    }

    private static List<?> groups(byte[] metadata) throws IOException, ClassNotFoundException {
        try (var input = new BukkitObjectInputStream(new ByteArrayInputStream(metadata))) {
            input.setObjectInputFilter(FILTER);
            return (List<?>) input.readObject();
        }
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> serializedMeta(List<?> groups) {
        if (!groups.isEmpty() && groups.getFirst() instanceof List<?> first && !first.isEmpty()
            && first.getFirst() instanceof Map<?, ?> map && map.containsKey("meta-type")) {
            return (Map<String, Object>) map;
        }
        return null;
    }

    private static boolean hasUnsupportedParts(List<?> groups, boolean skipMeta) {
        for (var i = 0; i < groups.size(); i++) {
            if (!(groups.get(i) instanceof List<?> group)) {
                return true;
            }
            for (var j = i == 0 && skipMeta ? 1 : 0; j < group.size(); j++) {
                if (!(group.get(j) instanceof Map<?, ?> part) || !LOCATION_KEYS.containsAll(part.keySet())) {
                    return true;
                }
            }
        }
        return false;
    }
}
