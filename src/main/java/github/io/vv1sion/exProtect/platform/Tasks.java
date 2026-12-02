package github.io.vv1sion.exProtect.platform;

import io.papermc.paper.math.BlockPosition;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;
import org.bukkit.World;
import org.bukkit.block.data.BlockData;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Entity;
import org.bukkit.plugin.Plugin;

public final class Tasks {

    private Tasks() {
    }

    public static <T> CompletableFuture<T> async(Plugin plugin, Callable<T> work) {
        var future = new CompletableFuture<T>();
        plugin.getServer().getAsyncScheduler().runNow(plugin, task -> {
            try {
                future.complete(work.call());
            } catch (Exception e) {
                future.completeExceptionally(e);
            }
        });
        return future;
    }

    public static CompletableFuture<Void> onEntity(Plugin plugin, Entity entity, Runnable action) {
        if (plugin.getServer().isOwnedByCurrentRegion(entity)) {
            action.run();
            return CompletableFuture.completedFuture(null);
        }
        var future = new CompletableFuture<Void>();
        var scheduled = entity.getScheduler().run(plugin, task -> complete(future, action), () -> future.complete(null));
        if (scheduled == null) {
            future.complete(null);
        }
        return future;
    }

    public static CompletableFuture<Map<BlockPosition, BlockData>> blockData(Plugin plugin, World world, Collection<BlockPosition> positions) {
        var result = new ConcurrentHashMap<BlockPosition, BlockData>(positions.size());
        var pending = new ArrayList<CompletableFuture<Void>>();
        var chunks = positions.stream().collect(Collectors.groupingBy(position -> chunkKey(position.blockX() >> 4, position.blockZ() >> 4)));
        for (var group : chunks.values()) {
            var chunkX = group.getFirst().blockX() >> 4;
            var chunkZ = group.getFirst().blockZ() >> 4;
            Runnable read = () -> readBlocks(world, group, result);
            if (plugin.getServer().isOwnedByCurrentRegion(world, chunkX, chunkZ)) {
                read.run();
                continue;
            }
            var future = new CompletableFuture<Void>();
            plugin.getServer().getRegionScheduler().execute(plugin, world, chunkX, chunkZ, () -> complete(future, read));
            pending.add(future);
        }
        return CompletableFuture.allOf(pending.toArray(CompletableFuture[]::new)).thenApply(ignored -> result);
    }

    private static void readBlocks(World world, List<BlockPosition> positions, Map<BlockPosition, BlockData> target) {
        for (var position : positions) {
            target.put(position, world.getBlockData(position.blockX(), position.blockY(), position.blockZ()));
        }
    }

    private static void complete(CompletableFuture<Void> future, Runnable action) {
        try {
            action.run();
            future.complete(null);
        } catch (RuntimeException e) {
            future.completeExceptionally(e);
        }
    }

    private static long chunkKey(int x, int z) {
        return (long) x << 32 | z & 0xFFFFFFFFL;
    }

    public static void on(Plugin plugin, CommandSender sender, Runnable action) {
        if (sender instanceof Entity entity) {
            entity.getScheduler().run(plugin, task -> action.run(), null);
        } else {
            plugin.getServer().getGlobalRegionScheduler().execute(plugin, action);
        }
    }
}
