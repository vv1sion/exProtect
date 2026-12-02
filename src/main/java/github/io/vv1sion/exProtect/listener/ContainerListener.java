package github.io.vv1sion.exProtect.listener;

import github.io.vv1sion.exProtect.ExProtect;
import github.io.vv1sion.exProtect.model.Action;
import github.io.vv1sion.exProtect.model.Actor;
import github.io.vv1sion.exProtect.model.PendingEntry;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.bukkit.Location;
import org.bukkit.entity.HumanEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.BlockInventoryHolder;
import org.bukkit.inventory.DoubleChestInventory;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

public final class ContainerListener implements Listener {

    private record Part(Location location, Inventory inventory) {
    }

    private final ExProtect plugin;
    private final Set<UUID> pending = ConcurrentHashMap.newKeySet();

    public ContainerListener(ExProtect plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onClick(InventoryClickEvent event) {
        track(event.getWhoClicked(), event.getView().getTopInventory());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDrag(InventoryDragEvent event) {
        track(event.getWhoClicked(), event.getView().getTopInventory());
    }

    private void track(HumanEntity who, Inventory top) {
        var settings = plugin.getLoggingSettings();
        if (!settings.containers() || !(who instanceof Player player)) {
            return;
        }
        var parts = parts(top);
        if (parts.isEmpty() || !settings.logs(parts.getFirst().location().getWorld()) || !pending.add(player.getUniqueId())) {
            return;
        }
        var before = parts.stream().map(part -> count(part.inventory().getContents())).toList();
        player.getScheduler().run(plugin, task -> {
            pending.remove(player.getUniqueId());
            var actor = Actor.of(player);
            for (var i = 0; i < parts.size(); i++) {
                log(actor, parts.get(i).location(), before.get(i), count(parts.get(i).inventory().getContents()));
            }
        }, () -> pending.remove(player.getUniqueId()));
    }

    private void log(Actor actor, Location location, Map<ItemStack, Integer> before, Map<ItemStack, Integer> after) {
        var items = new HashSet<>(before.keySet());
        items.addAll(after.keySet());
        var writer = plugin.getLogWriter();
        for (var item : items) {
            var delta = after.getOrDefault(item, 0) - before.getOrDefault(item, 0);
            if (delta != 0) {
                var action = delta > 0 ? Action.CONTAINER_ADD : Action.CONTAINER_REMOVE;
                writer.log(PendingEntry.item(actor, location, action, item, Math.abs(delta), null));
            }
        }
    }

    private static List<Part> parts(Inventory inventory) {
        var parts = new ArrayList<Part>(2);
        if (inventory instanceof DoubleChestInventory doubleChest) {
            addPart(parts, doubleChest.getLeftSide());
            addPart(parts, doubleChest.getRightSide());
        } else {
            addPart(parts, inventory);
        }
        return parts;
    }

    private static void addPart(List<Part> parts, Inventory inventory) {
        if (inventory != null && inventory.getHolder(false) instanceof BlockInventoryHolder holder) {
            parts.add(new Part(holder.getBlock().getLocation(), inventory));
        }
    }

    static Map<ItemStack, Integer> count(ItemStack[] items) {
        var counts = new HashMap<ItemStack, Integer>();
        for (var item : items) {
            if (item != null && !item.isEmpty()) {
                counts.merge(item.asOne(), item.getAmount(), Integer::sum);
            }
        }
        return counts;
    }
}
