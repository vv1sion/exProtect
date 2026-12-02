package github.io.vv1sion.exProtect.rollback;

import github.io.vv1sion.exProtect.ExProtect;
import github.io.vv1sion.exProtect.model.LogEntry;
import github.io.vv1sion.exProtect.platform.Tasks;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.logging.Level;
import org.bukkit.Bukkit;
import org.bukkit.World;

final class RollbackJob {

    private static final int MARK_ATTEMPTS = 5;
    private static final long MARK_RETRY_MILLIS = 500;

    record Result(List<Long> applied, int skipped, Set<ChunkKey> chunks, Throwable error) {
    }

    private final ExProtect plugin;
    private final boolean rollback;
    private final int lanes;
    private final int entriesPerTick;
    private final Consumer<Result> onFinish;
    private final Iterator<Map.Entry<ChunkKey, List<LogEntry>>> chunks;
    private final ChangeApplier applier;
    private final List<Long> applied = Collections.synchronizedList(new ArrayList<>());
    private final List<CompletableFuture<Void>> writes = Collections.synchronizedList(new ArrayList<>());
    private final Set<ChunkKey> touched = ConcurrentHashMap.newKeySet();
    private final AtomicInteger skipped = new AtomicInteger();
    private final AtomicInteger activeLanes = new AtomicInteger();
    private volatile Throwable error;

    RollbackJob(ExProtect plugin, List<LogEntry> changes, boolean rollback, int lanes, int entriesPerTick, Consumer<Result> onFinish) {
        this.plugin = plugin;
        this.rollback = rollback;
        this.lanes = Math.max(1, lanes);
        this.entriesPerTick = Math.max(1, entriesPerTick);
        this.onFinish = onFinish;
        this.chunks = groupByChunk(changes).entrySet().iterator();
        this.applier = new ChangeApplier(plugin.getLogger());
    }

    void start() {
        activeLanes.set(lanes);
        for (var i = 0; i < lanes; i++) {
            next();
        }
    }

    private void next() {
        Map.Entry<ChunkKey, List<LogEntry>> group;
        synchronized (chunks) {
            group = chunks.hasNext() ? chunks.next() : null;
        }
        if (group == null) {
            laneDone();
            return;
        }
        var key = group.getKey();
        var entries = group.getValue();
        var world = Bukkit.getWorld(key.world());
        if (world == null) {
            skipped.addAndGet(entries.size());
            next();
            return;
        }
        world.getChunkAtAsync(key.x(), key.z()).whenComplete((chunk, failure) -> {
            if (failure != null) {
                plugin.getLogger().log(Level.WARNING, "Could not load chunk " + key + " for rollback", failure);
                skipped.addAndGet(entries.size());
                next();
                return;
            }
            world.addPluginChunkTicket(key.x(), key.z(), plugin);
            touched.add(key);
            process(world, key, entries, 0, new ArrayList<>());
        });
    }

    private void process(World world, ChunkKey key, List<LogEntry> entries, int offset, List<Long> chunkApplied) {
        plugin.getServer().getRegionScheduler().run(plugin, world, key.x(), key.z(), task -> {
            var end = Math.min(entries.size(), offset + entriesPerTick);
            try {
                for (var i = offset; i < end; i++) {
                    var entry = entries.get(i);
                    if (applier.apply(world, entry, rollback)) {
                        chunkApplied.add(entry.id());
                    } else {
                        skipped.incrementAndGet();
                    }
                }
            } catch (RuntimeException e) {
                plugin.getLogger().log(Level.SEVERE, "Rollback failed in chunk " + key, e);
                error = e;
                skipped.addAndGet(entries.size() - end);
                finishChunk(world, key, chunkApplied);
                return;
            }
            if (end < entries.size()) {
                plugin.getServer().getRegionScheduler().runDelayed(plugin, world, key.x(), key.z(),
                    later -> process(world, key, entries, end, chunkApplied), 1);
                return;
            }
            finishChunk(world, key, chunkApplied);
        });
    }

    private void finishChunk(World world, ChunkKey key, List<Long> chunkApplied) {
        world.removePluginChunkTicket(key.x(), key.z(), plugin);
        applied.addAll(chunkApplied);
        var ids = List.copyOf(chunkApplied);
        writes.add(Tasks.async(plugin, () -> {
            markWithRetry(ids);
            return null;
        }));
        plugin.getServer().getGlobalRegionScheduler().run(plugin, task -> next());
    }

    private void markWithRetry(List<Long> ids) throws SQLException, InterruptedException {
        for (var attempt = 1; ; attempt++) {
            try {
                plugin.getRepository().markRolledBack(ids, rollback);
                return;
            } catch (SQLException e) {
                if (attempt >= MARK_ATTEMPTS) {
                    throw e;
                }
                plugin.getLogger().log(Level.WARNING, "Failed to mark " + ids.size() + " entries, retrying (attempt " + attempt + ")", e);
                Thread.sleep(MARK_RETRY_MILLIS * attempt);
            }
        }
    }

    private void laneDone() {
        if (activeLanes.decrementAndGet() > 0) {
            return;
        }
        CompletableFuture<?>[] pending;
        synchronized (writes) {
            pending = writes.toArray(CompletableFuture[]::new);
        }
        CompletableFuture.allOf(pending).whenComplete((ignored, failure) -> {
            List<Long> ids;
            synchronized (applied) {
                ids = List.copyOf(applied);
            }
            onFinish.accept(new Result(ids, skipped.get(), Set.copyOf(touched), failure != null ? failure : error));
        });
    }

    private static Map<ChunkKey, List<LogEntry>> groupByChunk(List<LogEntry> changes) {
        var groups = new LinkedHashMap<ChunkKey, List<LogEntry>>();
        for (var entry : changes) {
            groups.computeIfAbsent(ChunkKey.of(entry), key -> new ArrayList<>()).add(entry);
        }
        return groups;
    }
}
