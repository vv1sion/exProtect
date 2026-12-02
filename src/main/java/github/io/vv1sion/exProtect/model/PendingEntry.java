package github.io.vv1sion.exProtect.model;

import java.nio.charset.StandardCharsets;
import org.bukkit.Location;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.inventory.ItemStack;

public record PendingEntry(
    long time,
    Actor actor,
    String world,
    int x,
    int y,
    int z,
    Action action,
    String oldData,
    String newData,
    int amount,
    byte[] item,
    byte[] meta,
    long sequence
) {

    public PendingEntry(long time, Actor actor, String world, int x, int y, int z, Action action,
                        String oldData, String newData, int amount, byte[] item, byte[] meta) {
        this(time, actor, world, x, y, z, action, oldData, newData, amount, item, meta, 0L);
    }

    public PendingEntry withSequence(long sequence) {
        return new PendingEntry(time, actor, world, x, y, z, action, oldData, newData, amount, item, meta, sequence);
    }

    public static PendingEntry block(Actor actor, Block block, Action action, BlockData oldData, BlockData newData) {
        return block(actor, block, action, oldData, newData, null);
    }

    public static PendingEntry block(Actor actor, Block block, Action action, BlockData oldData, BlockData newData, byte[] meta) {
        return new PendingEntry(System.currentTimeMillis(), actor, block.getWorld().getName(),
            block.getX(), block.getY(), block.getZ(), action, oldData.getAsString(), newData.getAsString(), 0, null, meta);
    }

    public static PendingEntry item(Actor actor, Location location, Action action, ItemStack single, int amount, byte[] meta) {
        return new PendingEntry(System.currentTimeMillis(), actor, location.getWorld().getName(),
            location.getBlockX(), location.getBlockY(), location.getBlockZ(), action,
            single.getType().getKey().toString(), null, amount, single.serializeAsBytes(), meta);
    }

    public static PendingEntry entity(Actor actor, Location location, Action action, String type, byte[] meta) {
        return new PendingEntry(System.currentTimeMillis(), actor, location.getWorld().getName(),
            location.getBlockX(), location.getBlockY(), location.getBlockZ(), action, null, type, 0, null, meta);
    }

    public static PendingEntry message(Actor actor, Location location, Action action, String text) {
        return new PendingEntry(System.currentTimeMillis(), actor, location.getWorld().getName(),
            location.getBlockX(), location.getBlockY(), location.getBlockZ(), action, null, null, 0, null,
            text.getBytes(StandardCharsets.UTF_8));
    }

    public static PendingEntry interact(Actor actor, Block block) {
        var data = block.getBlockData().getAsString();
        return new PendingEntry(System.currentTimeMillis(), actor, block.getWorld().getName(),
            block.getX(), block.getY(), block.getZ(), Action.INTERACT, data, data, 0, null, null);
    }
}
