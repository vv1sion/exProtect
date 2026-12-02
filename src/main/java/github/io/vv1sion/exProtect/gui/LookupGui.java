package github.io.vv1sion.exProtect.gui;

import github.io.vv1sion.exProtect.ExProtect;
import github.io.vv1sion.exProtect.model.Action;
import github.io.vv1sion.exProtect.model.LogEntry;
import github.io.vv1sion.exProtect.model.LookupFilter;
import github.io.vv1sion.exProtect.model.LookupPage;
import github.io.vv1sion.exProtect.model.RadiusSuggestion;
import github.io.vv1sion.exProtect.platform.PlatformAdapter;
import github.io.vv1sion.exProtect.platform.Tasks;
import github.io.vv1sion.exProtect.storage.LogRepository;
import github.io.vv1sion.exProtect.text.EntryText;
import github.io.vv1sion.exProtect.text.RadiusHints;
import java.sql.SQLException;
import java.util.logging.Level;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

public final class LookupGui {

    static final int PAGE_SIZE = 28;
    private static final int[] CONTENT_SLOTS = {
        10, 11, 12, 13, 14, 15, 16,
        19, 20, 21, 22, 23, 24, 25,
        28, 29, 30, 31, 32, 33, 34,
        37, 38, 39, 40, 41, 42, 43
    };
    private static final int INFO_SLOT = 4;
    private static final int EMPTY_SLOT = 22;
    private static final int PREVIOUS_SLOT = 48;
    private static final int CLOSE_SLOT = 49;
    private static final int NEXT_SLOT = 50;

    public record Result(LookupPage page, RadiusSuggestion widen) {
    }

    private LookupGui() {
    }

    public static void open(ExProtect plugin, Player viewer, LookupFilter filter, Component title, int page) {
        Tasks.async(plugin, () -> {
            var result = plugin.getRepository().page(filter, page, PAGE_SIZE);
            return new Result(result, result.entries().isEmpty() ? widen(plugin, filter) : null);
        }).whenComplete((result, error) -> Tasks.on(plugin, viewer, () -> {
                if (error != null) {
                    plugin.getLogger().log(Level.SEVERE, "Lookup query failed", error);
                    viewer.sendMessage(plugin.getLanguage().component("error.query-failed"));
                    PlatformAdapter.play(viewer, plugin.getConfig().getString("sounds.error", ""), 1f, 1f);
                    return;
                }
                if (PlatformAdapter.isBedrock(viewer)) {
                    BedrockLookupForm.send(plugin, viewer, filter, title, result);
                } else {
                    render(plugin, viewer, filter, title, result);
                }
            }));
    }

    public static RadiusSuggestion widen(ExProtect plugin, LookupFilter filter) throws SQLException {
        var outside = plugin.getRepository().latestOutside(filter);
        return outside == null ? null : RadiusSuggestion.of(filter.area(), outside.x(), outside.y(), outside.z(),
            plugin.getConfig().getInt("lookup.max-radius", 100));
    }

    static TagResolver info(LookupFilter filter, LookupPage page) {
        return TagResolver.resolver(
            GuiSupport.filter(filter),
            Placeholder.unparsed("total", total(page)),
            Placeholder.unparsed("page", String.valueOf(page.page() + 1)),
            Placeholder.unparsed("pages", String.valueOf(page.pages())));
    }

    public static String total(LookupPage page) {
        return page.total() >= LogRepository.COUNT_LIMIT ? page.total() + "+" : String.valueOf(page.total());
    }

    static void teleport(ExProtect plugin, Player viewer, LogEntry entry) {
        var world = Bukkit.getWorld(entry.world());
        if (world == null) {
            viewer.sendMessage(plugin.getLanguage().component("error.unknown-world", Placeholder.unparsed("value", entry.world())));
            return;
        }
        viewer.closeInventory();
        var eye = viewer.getLocation();
        viewer.teleportAsync(new Location(world, entry.x() + 0.5, entry.y() + 1, entry.z() + 0.5, eye.getYaw(), eye.getPitch()));
    }

    private static void render(ExProtect plugin, Player viewer, LookupFilter filter, Component title, Result result) {
        var page = result.page();
        var holder = new GuiHolder();
        var inventory = GuiSupport.create(holder, 54, title);
        GuiSupport.frame(inventory, false);
        inventory.setItem(INFO_SLOT, GuiSupport.item(plugin, Material.SPYGLASS, "gui.lookup.info", info(filter, page)));

        var teleport = viewer.hasPermission("exprotect.teleport");
        var entries = page.entries();
        if (entries.isEmpty() && result.widen() != null) {
            var widen = result.widen();
            inventory.setItem(EMPTY_SLOT, GuiSupport.item(plugin, Material.COMPASS, "gui.lookup.nearby", RadiusHints.placeholders(widen)));
            holder.onClick(EMPTY_SLOT, player -> open(plugin, player, widen.apply(filter), title, 0));
        } else if (entries.isEmpty()) {
            inventory.setItem(EMPTY_SLOT, GuiSupport.item(plugin, Material.STRUCTURE_VOID, "gui.lookup.empty"));
        }
        for (var i = 0; i < entries.size() && i < CONTENT_SLOTS.length; i++) {
            var entry = entries.get(i);
            inventory.setItem(CONTENT_SLOTS[i], icon(plugin, entry, teleport));
            if (teleport) {
                holder.onClick(CONTENT_SLOTS[i], player -> teleport(plugin, player, entry));
            }
        }

        if (page.hasPrevious()) {
            inventory.setItem(PREVIOUS_SLOT, GuiSupport.item(plugin, Material.ARROW, "gui.lookup.previous", info(filter, page)));
            holder.onClick(PREVIOUS_SLOT, player -> open(plugin, player, filter, title, page.page() - 1));
        }
        inventory.setItem(CLOSE_SLOT, GuiSupport.item(plugin, Material.BARRIER, "gui.close"));
        holder.onClick(CLOSE_SLOT, Player::closeInventory);
        if (page.hasNext()) {
            inventory.setItem(NEXT_SLOT, GuiSupport.item(plugin, Material.ARROW, "gui.lookup.next", info(filter, page)));
            holder.onClick(NEXT_SLOT, player -> open(plugin, player, filter, title, page.page() + 1));
        }
        GuiSupport.show(plugin, viewer, inventory);
    }

    private static ItemStack icon(ExProtect plugin, LogEntry entry, boolean teleport) {
        var language = plugin.getLanguage();
        var kind = entry.action().kind();
        var amount = kind == Action.Kind.CONTAINER || kind == Action.Kind.ITEM ? entry.amount() : 1;
        return GuiSupport.item(iconMaterial(entry), amount, EntryText.title(language, entry), EntryText.details(language, entry, teleport));
    }

    private static Material iconMaterial(LogEntry entry) {
        var fixed = switch (entry.action()) {
            case CHAT -> Material.WRITABLE_BOOK;
            case COMMAND -> Material.COMMAND_BLOCK;
            case JOIN -> Material.LIME_DYE;
            case QUIT -> Material.GRAY_DYE;
            default -> null;
        };
        if (fixed != null) {
            return fixed;
        }
        if (entry.action().isEntity()) {
            if (EntryText.entityType(entry.newData()) == EntityType.PLAYER) {
                return Material.PLAYER_HEAD;
            }
            var item = entry.newData() == null ? null : Material.matchMaterial(entry.newData());
            if (item != null && item.isItem()) {
                return item;
            }
            var egg = entry.newData() == null ? null : Material.matchMaterial(entry.newData() + "_spawn_egg");
            return egg != null ? egg : Material.BONE;
        }
        var material = EntryText.material(EntryText.targetRef(entry));
        if (material == null) {
            return Material.PAPER;
        }
        if (material.isItem() && !material.isAir()) {
            return material;
        }
        return switch (material) {
            case WATER -> Material.WATER_BUCKET;
            case LAVA -> Material.LAVA_BUCKET;
            case FIRE, SOUL_FIRE -> Material.FLINT_AND_STEEL;
            default -> Material.PAPER;
        };
    }
}
