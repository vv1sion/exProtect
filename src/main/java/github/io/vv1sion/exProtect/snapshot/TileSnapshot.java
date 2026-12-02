package github.io.vv1sion.exProtect.snapshot;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import github.io.vv1sion.exProtect.worldedit.TileNbt;
import io.papermc.paper.block.TileStateInventoryHolder;
import io.papermc.paper.registry.RegistryAccess;
import io.papermc.paper.registry.RegistryKey;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.gson.GsonComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.DyeColor;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.block.Banner;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.block.CreatureSpawner;
import org.bukkit.block.Sign;
import org.bukkit.block.Skull;
import org.bukkit.block.TileState;
import org.bukkit.block.banner.Pattern;
import org.bukkit.block.banner.PatternType;
import org.bukkit.block.sign.Side;
import org.bukkit.block.sign.SignSide;
import org.bukkit.inventory.ItemStack;

public final class TileSnapshot {

    private static final GsonComponentSerializer COMPONENTS = GsonComponentSerializer.gson();
    private static final Registry<PatternType> BANNER_PATTERNS = RegistryAccess.registryAccess().getRegistry(RegistryKey.BANNER_PATTERN);
    private static final SkullProfiles SKULL_PROFILES = SkullProfiles.detect();

    private TileSnapshot() {
    }

    public static JsonObject capture(Block block) {
        if (!(block.getState(false) instanceof TileState)) {
            return null;
        }
        return capture(block.getState());
    }

    public static JsonObject capture(BlockState state) {
        var json = new JsonObject();
        if (state instanceof TileStateInventoryHolder holder) {
            var contents = holder.getSnapshotInventory().getContents();
            if (Arrays.stream(contents).anyMatch(item -> item != null && !item.isEmpty())) {
                json.addProperty("items", Base64.getEncoder().encodeToString(ItemStack.serializeItemsAsBytes(nonNull(contents))));
            }
        }
        if (state instanceof Sign sign) {
            json.add("sign", sign(sign, null, null));
        }
        if (state instanceof Banner banner && banner.numberOfPatterns() > 0) {
            var patterns = new JsonArray();
            for (var pattern : banner.getPatterns()) {
                var entry = new JsonObject();
                entry.addProperty("color", pattern.getColor().name());
                entry.addProperty("type", BANNER_PATTERNS.getKeyOrThrow(pattern.getPattern()).toString());
                patterns.add(entry);
            }
            json.add("banner", patterns);
        }
        if (state instanceof Skull skull && SKULL_PROFILES.has(skull)) {
            json.add("skull", SKULL_PROFILES.write(skull));
        }
        if (state instanceof CreatureSpawner spawner && spawner.getSpawnedType() != null) {
            json.addProperty("spawner", Registry.ENTITY_TYPE.getKeyOrThrow(spawner.getSpawnedType()).toString());
        }
        return json.isEmpty() ? null : json;
    }

    public static JsonObject signWith(Sign sign, Side side, List<Component> lines) {
        var json = new JsonObject();
        json.add("sign", sign(sign, side, lines));
        return json;
    }

    public static List<Component> signLines(JsonObject tile) {
        if (tile == null || !tile.has("sign")) {
            return List.of();
        }
        var lines = new ArrayList<Component>();
        var sign = tile.getAsJsonObject("sign");
        for (var side : List.of("front", "back")) {
            if (sign.has(side)) {
                for (var line : sign.getAsJsonObject(side).getAsJsonArray("lines")) {
                    var component = COMPONENTS.deserialize(line.getAsString());
                    if (!Component.empty().equals(component)) {
                        lines.add(component);
                    }
                }
            }
        }
        return lines;
    }

    public static void apply(Block block, JsonObject tile) {
        if (tile == null) {
            return;
        }
        if (tile.has("nbt") && Bukkit.getPluginManager().isPluginEnabled("WorldEdit") || tile.has("nbt") && Bukkit.getPluginManager().isPluginEnabled("FastAsyncWorldEdit")) {
            TileNbt.restore(block, tile.get("nbt").getAsString(), Bukkit.getLogger());
        }
        var state = block.getState();
        if (tile.has("items") && state instanceof TileStateInventoryHolder holder) {
            var inventory = holder.getSnapshotInventory();
            var items = ItemStack.deserializeItemsFromBytes(Base64.getDecoder().decode(tile.get("items").getAsString()));
            inventory.setContents(Arrays.copyOf(items, inventory.getSize()));
        }
        if (tile.has("sign") && state instanceof Sign sign) {
            var json = tile.getAsJsonObject("sign");
            sign.setWaxed(json.has("waxed") && json.get("waxed").getAsBoolean());
            applySide(sign.getSide(Side.FRONT), json.getAsJsonObject("front"));
            applySide(sign.getSide(Side.BACK), json.getAsJsonObject("back"));
        }
        if (tile.has("banner") && state instanceof Banner banner) {
            var patterns = new ArrayList<Pattern>();
            for (var element : tile.getAsJsonArray("banner")) {
                var entry = element.getAsJsonObject();
                var type = BANNER_PATTERNS.get(NamespacedKey.fromString(entry.get("type").getAsString()));
                if (type != null) {
                    patterns.add(new Pattern(DyeColor.valueOf(entry.get("color").getAsString()), type));
                }
            }
            banner.setPatterns(patterns);
        }
        if (tile.has("skull") && state instanceof Skull skull) {
            SKULL_PROFILES.read(skull, tile.getAsJsonObject("skull"));
        }
        if (tile.has("spawner") && state instanceof CreatureSpawner spawner) {
            spawner.setSpawnedType(Registry.ENTITY_TYPE.get(NamespacedKey.fromString(tile.get("spawner").getAsString())));
        }
        state.update(true, false);
    }

    private static JsonObject sign(Sign sign, Side replacedSide, List<Component> replacedLines) {
        var json = new JsonObject();
        json.addProperty("waxed", sign.isWaxed());
        for (var side : Side.values()) {
            var lines = side == replacedSide ? replacedLines : sign.getSide(side).lines();
            json.add(side.name().toLowerCase(Locale.ROOT), side(sign.getSide(side), lines));
        }
        return json;
    }

    private static JsonObject side(SignSide side, List<Component> lines) {
        var json = new JsonObject();
        var array = new JsonArray();
        for (var line : lines) {
            array.add(COMPONENTS.serialize(line == null ? Component.empty() : line));
        }
        json.add("lines", array);
        json.addProperty("glowing", side.isGlowingText());
        if (side.getColor() != null) {
            json.addProperty("color", side.getColor().name());
        }
        return json;
    }

    private static void applySide(SignSide side, JsonObject json) {
        if (json == null) {
            return;
        }
        var lines = json.getAsJsonArray("lines");
        for (var i = 0; i < 4; i++) {
            side.line(i, i < lines.size() ? COMPONENTS.deserialize(lines.get(i).getAsString()) : Component.empty());
        }
        side.setGlowingText(json.has("glowing") && json.get("glowing").getAsBoolean());
        if (json.has("color")) {
            side.setColor(DyeColor.valueOf(json.get("color").getAsString()));
        }
    }

    private static ItemStack[] nonNull(ItemStack[] contents) {
        var copy = new ItemStack[contents.length];
        for (var i = 0; i < contents.length; i++) {
            copy[i] = contents[i] == null ? ItemStack.empty() : contents[i];
        }
        return copy;
    }
}
