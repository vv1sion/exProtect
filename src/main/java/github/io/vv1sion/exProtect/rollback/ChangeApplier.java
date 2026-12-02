package github.io.vv1sion.exProtect.rollback;

import github.io.vv1sion.exProtect.model.Action;
import github.io.vv1sion.exProtect.model.LogEntry;
import github.io.vv1sion.exProtect.snapshot.BlockMeta;
import github.io.vv1sion.exProtect.snapshot.EntityMeta;
import github.io.vv1sion.exProtect.snapshot.HolderRef;
import github.io.vv1sion.exProtect.snapshot.TileSnapshot;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Logger;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.block.Chest;
import org.bukkit.block.Container;
import org.bukkit.block.Sign;
import org.bukkit.block.data.BlockData;
import org.bukkit.inventory.ItemStack;

final class ChangeApplier {

    private final Logger logger;
    private final Map<String, BlockData> parsed = new ConcurrentHashMap<>();

    ChangeApplier(Logger logger) {
        this.logger = logger;
    }

    boolean apply(World world, LogEntry entry, boolean rollback) {
        try {
            return switch (entry.action().kind()) {
                case BLOCK -> applyBlock(world, entry, rollback);
                case CONTAINER -> applyContainer(world, entry, rollback);
                case ENTITY -> applyEntity(world, entry, rollback);
                default -> false;
            };
        } catch (IllegalArgumentException | IllegalStateException e) {
            logger.warning("Skipped log entry " + entry.id() + ": " + e.getMessage());
            return false;
        }
    }

    BlockData data(String ref) {
        return parsed.computeIfAbsent(ref, Bukkit::createBlockData);
    }

    private boolean applyBlock(World world, LogEntry entry, boolean rollback) {
        var block = world.getBlockAt(entry.x(), entry.y(), entry.z());
        var tile = BlockMeta.decode(entry.meta()).state(rollback);
        if (entry.action() == Action.SIGN) {
            if (tile == null || !(block.getState(false) instanceof Sign)) {
                return false;
            }
            TileSnapshot.apply(block, tile);
            return true;
        }
        var ref = rollback ? entry.oldData() : entry.newData();
        if (ref == null) {
            return false;
        }
        block.setBlockData(data(ref), false);
        TileSnapshot.apply(block, tile);
        return true;
    }

    private boolean applyContainer(World world, LogEntry entry, boolean rollback) {
        if (entry.item() == null) {
            return false;
        }
        var item = ItemStack.deserializeBytes(entry.item()).asQuantity(Math.max(1, entry.amount()));
        var putBack = (entry.action() == Action.CONTAINER_REMOVE) == rollback;
        var holder = HolderRef.decode(entry.meta());
        if (holder != null) {
            return holder.put(item, putBack);
        }
        var block = world.getBlockAt(entry.x(), entry.y(), entry.z());
        if (!(block.getState(false) instanceof Container container)) {
            return false;
        }
        var inventory = container instanceof Chest chest ? chest.getBlockInventory() : container.getInventory();
        var leftover = putBack ? inventory.addItem(item.clone()) : inventory.removeItem(item.clone());
        if (leftover.isEmpty()) {
            return true;
        }
        var missing = leftover.values().stream().mapToInt(ItemStack::getAmount).sum();
        var moved = item.getAmount() - missing;
        if (moved > 0) {
            var undo = item.asQuantity(moved);
            var restored = putBack ? inventory.removeItem(undo) : inventory.addItem(undo);
            if (!restored.isEmpty()) {
                logger.warning("Could not undo a partial container change at " + entry.x() + ", " + entry.y() + ", " + entry.z());
            }
        }
        return false;
    }

    private static boolean applyEntity(World world, LogEntry entry, boolean rollback) {
        var meta = EntityMeta.decode(entry.meta());
        if (meta == null) {
            return false;
        }
        var spawn = (entry.action() == Action.ENTITY_PLACE) != rollback;
        return spawn ? meta.spawn(world) : meta.remove();
    }
}
