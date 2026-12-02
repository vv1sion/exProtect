package github.io.vv1sion.exProtect.gui;

import github.io.vv1sion.exProtect.ExProtect;
import github.io.vv1sion.exProtect.model.LogEntry;
import github.io.vv1sion.exProtect.model.LookupFilter;
import github.io.vv1sion.exProtect.platform.PlatformAdapter;
import java.util.List;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;

final class GuiSupport {

    private GuiSupport() {
    }

    static Inventory create(GuiHolder holder, int size, Component title) {
        var inventory = Bukkit.createInventory(holder, size, title);
        holder.setInventory(inventory);
        return inventory;
    }

    static void frame(Inventory inventory, boolean fillInner) {
        var border = pane(Material.BLACK_STAINED_GLASS_PANE);
        var inner = pane(Material.GRAY_STAINED_GLASS_PANE);
        var rows = inventory.getSize() / 9;
        for (var slot = 0; slot < inventory.getSize(); slot++) {
            var row = slot / 9;
            var column = slot % 9;
            var edge = row == 0 || row == rows - 1 || column == 0 || column == 8;
            if (edge) {
                inventory.setItem(slot, border);
            } else if (fillInner) {
                inventory.setItem(slot, inner);
            }
        }
    }

    static ItemStack item(ExProtect plugin, Material material, String languageKey, TagResolver... resolvers) {
        var language = plugin.getLanguage();
        return item(material, 1, language.component(languageKey + ".name", resolvers), language.componentList(languageKey + ".lore", resolvers));
    }

    static ItemStack item(Material material, int amount, Component name, List<Component> lore) {
        var item = new ItemStack(material, Math.max(1, Math.min(amount, material.getMaxStackSize())));
        item.editMeta(meta -> {
            meta.displayName(name);
            meta.lore(lore);
            meta.addItemFlags(ItemFlag.values());
        });
        return item;
    }

    static TagResolver filter(LookupFilter filter) {
        return Placeholder.unparsed("filter", filter.input().isBlank() ? "-" : filter.input());
    }

    static TagResolver summary(LookupFilter filter, List<LogEntry> changes) {
        var containers = changes.stream().filter(entry -> entry.action().isContainer()).count();
        var entities = changes.stream().filter(entry -> entry.action().isEntity()).count();
        return TagResolver.resolver(
            filter(filter),
            Placeholder.unparsed("total", String.valueOf(changes.size())),
            Placeholder.unparsed("blocks", String.valueOf(changes.size() - containers - entities)),
            Placeholder.unparsed("containers", String.valueOf(containers)),
            Placeholder.unparsed("entities", String.valueOf(entities)));
    }

    static void show(ExProtect plugin, Player viewer, Inventory inventory) {
        var alreadyInGui = viewer.getOpenInventory().getTopInventory().getHolder(false) instanceof GuiHolder;
        viewer.openInventory(inventory);
        if (!alreadyInGui) {
            PlatformAdapter.play(viewer, plugin.getConfig().getString("gui.open-sound", ""), 0.6f, 1.2f);
        }
    }

    private static ItemStack pane(Material material) {
        var pane = new ItemStack(material);
        pane.editMeta(meta -> meta.setHideTooltip(true));
        return pane;
    }
}
