package github.io.vv1sion.exProtect.listener;

import github.io.vv1sion.exProtect.ExProtect;
import github.io.vv1sion.exProtect.model.Action;
import github.io.vv1sion.exProtect.model.Actor;
import github.io.vv1sion.exProtect.model.PendingEntry;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.Entity;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryMoveItemEvent;
import org.bukkit.inventory.BlockInventoryHolder;
import org.bukkit.inventory.DoubleChestInventory;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

public final class HopperListener implements Listener {

    private record Key(Actor actor, String world, int x, int y, int z, Action action, ItemStack item) {
    }

    private final ExProtect plugin;
    private final Map<Key, PendingEntry> transfers = new ConcurrentHashMap<>();

    public HopperListener(ExProtect plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onMove(InventoryMoveItemEvent event) {
        var settings = plugin.getLoggingSettings();
        if (!settings.hoppers()) {
            return;
        }
        var push = event.getInitiator() == event.getSource();
        var container = push ? event.getDestination() : event.getSource();
        var action = push ? Action.CONTAINER_ADD : Action.CONTAINER_REMOVE;
        var item = event.getItem();
        if (item.isEmpty()) {
            return;
        }
        var location = locate(container, item, push);
        if (location == null || location.getBlock().getType() == Material.HOPPER || !settings.logs(location.getWorld())) {
            return;
        }
        var actor = initiator(event.getInitiator());
        if (actor == null) {
            return;
        }
        var single = item.asOne();
        var entry = PendingEntry.item(actor, location, action, single, item.getAmount(), null);
        var key = new Key(actor, entry.world(), entry.x(), entry.y(), entry.z(), action, single);
        transfers.merge(key, entry, HopperListener::combine);
    }

    public void drain() {
        var writer = plugin.getLogWriter();
        for (var key : transfers.keySet()) {
            var entry = transfers.remove(key);
            if (entry != null) {
                writer.log(entry);
            }
        }
    }

    private static PendingEntry combine(PendingEntry first, PendingEntry next) {
        return new PendingEntry(first.time(), first.actor(), first.world(), first.x(), first.y(), first.z(), first.action(),
            first.oldData(), first.newData(), first.amount() + next.amount(), first.item(), first.meta());
    }

    private static Actor initiator(Inventory inventory) {
        var holder = inventory.getHolder(false);
        if (holder instanceof BlockInventoryHolder block) {
            return Actor.source(block.getBlock().getType().getKey().getKey());
        }
        if (holder instanceof Entity entity) {
            return Actor.of(entity);
        }
        return null;
    }

    private static Location locate(Inventory inventory, ItemStack item, boolean receiving) {
        if (!(inventory instanceof DoubleChestInventory doubleChest)) {
            return location(inventory);
        }
        var left = doubleChest.getLeftSide();
        var right = doubleChest.getRightSide();
        var chosen = receiving ? (accepts(left, item) || !accepts(right, item) ? left : right)
            : (left.containsAtLeast(item, 1) || !right.containsAtLeast(item, 1) ? left : right);
        var location = location(chosen);
        return location != null ? location : location(left);
    }

    private static boolean accepts(Inventory inventory, ItemStack item) {
        for (var slot : inventory.getStorageContents()) {
            if (slot == null || slot.isEmpty() || slot.isSimilar(item) && slot.getAmount() < slot.getMaxStackSize()) {
                return true;
            }
        }
        return false;
    }

    private static Location location(Inventory inventory) {
        return inventory != null && inventory.getHolder(false) instanceof BlockInventoryHolder holder
            ? holder.getBlock().getLocation()
            : null;
    }
}
