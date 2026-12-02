package github.io.vv1sion.exProtect.rollback;

import github.io.vv1sion.exProtect.ExProtect;
import github.io.vv1sion.exProtect.gui.ConfirmGui;
import github.io.vv1sion.exProtect.model.Area;
import github.io.vv1sion.exProtect.model.LogEntry;
import github.io.vv1sion.exProtect.model.LookupFilter;
import github.io.vv1sion.exProtect.model.RadiusSuggestion;
import github.io.vv1sion.exProtect.platform.PlatformAdapter;
import github.io.vv1sion.exProtect.platform.Tasks;
import github.io.vv1sion.exProtect.text.RadiusHints;
import java.io.IOException;
import java.util.ArrayDeque;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import java.util.logging.Level;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

public final class RollbackService {

    private static final String CONSOLE = "console";

    private record Queued(CommandSender sender, Consumer<Boolean> task) {
    }

    private record Prepared(List<LogEntry> changes, LogEntry outside, boolean rollbackInstead) {
    }

    private final ExProtect plugin;
    private final AtomicBoolean running = new AtomicBoolean();
    private final Map<String, UndoEntry> undo = new ConcurrentHashMap<>();
    private final ArrayDeque<Queued> waiting = new ArrayDeque<>();
    private final PreviewService previews;
    private final UndoStore undoStore;

    public RollbackService(ExProtect plugin) throws IOException {
        this.plugin = plugin;
        this.previews = new PreviewService(plugin);
        this.undoStore = new UndoStore(plugin.getDataFolder().toPath().resolve("undo"), plugin.getLogger());
        undo.putAll(undoStore.load());
    }

    public void prepare(CommandSender sender, LookupFilter filter, boolean rollback) {
        var limit = Math.max(1, plugin.getConfig().getInt("rollback.max-changes", 250000));
        Tasks.async(plugin, () -> {
            plugin.getLogWriter().flushAll();
            var changes = plugin.getRepository().changes(filter, rollback, limit + 1);
            var area = filter.area();
            if (!changes.isEmpty()) {
                return new Prepared(changes, null, false);
            }
            if (area != null && !area.wholeWorld()) {
                var outside = plugin.getRepository().changes(filter.withArea(Area.wholeWorld(area.world())), rollback, 1);
                if (!outside.isEmpty()) {
                    return new Prepared(changes, outside.getFirst(), false);
                }
            }
            return new Prepared(changes, null, !rollback && !plugin.getRepository().changes(filter, true, 1).isEmpty());
        }).whenComplete((prepared, error) -> Tasks.on(plugin, sender, () -> {
            var language = plugin.getLanguage();
            if (error != null) {
                plugin.getLogger().log(Level.SEVERE, "Rollback query failed", error);
                sender.sendMessage(language.component("error.query-failed"));
                return;
            }
            var changes = prepared.changes();
            if (changes.isEmpty()) {
                if (prepared.outside() != null) {
                    sender.sendMessage(radiusHint(filter, prepared.outside(), rollback));
                } else if (prepared.rollbackInstead()) {
                    sender.sendMessage(suggestion("rollback.restore-instead", "/rollback " + filter.input().trim()));
                } else {
                    sender.sendMessage(language.component("rollback.nothing"));
                }
                return;
            }
            if (changes.size() > limit) {
                sender.sendMessage(language.component("rollback.too-many", Placeholder.unparsed("limit", String.valueOf(limit))));
                return;
            }
            if (sender instanceof Player player) {
                ConfirmGui.open(plugin, player, rollback, filter, changes);
            } else {
                apply(sender, changes, rollback);
            }
        }));
    }

    private Component radiusHint(LookupFilter filter, LogEntry outside, boolean rollback) {
        var suggestion = RadiusSuggestion.of(filter.area(), outside.x(), outside.y(), outside.z(),
            plugin.getConfig().getInt("lookup.max-radius", 100));
        var command = "/" + (rollback ? "rollback" : "restore") + " " + suggestion.apply(filter.input());
        return suggestion("rollback.nothing-nearby", command, RadiusHints.placeholders(suggestion));
    }

    private Component suggestion(String key, String command, TagResolver... placeholders) {
        var language = plugin.getLanguage();
        return language.component(key, placeholders)
            .hoverEvent(HoverEvent.showText(language.component("rollback.suggest-hover", Placeholder.unparsed("command", command))))
            .clickEvent(ClickEvent.suggestCommand(command));
    }

    public boolean isRunning() {
        return running.get();
    }

    public void apply(CommandSender sender, List<LogEntry> changes, boolean rollback) {
        schedule(sender, waited -> {
            if (!waited) {
                startClearing(sender, changes, rollback, null);
                return;
            }
            refresh(sender, changes, rollback);
        });
    }

    public void undo(CommandSender sender) {
        var key = keyOf(sender);
        var last = undo.get(key);
        if (last == null || last.ids().isEmpty()) {
            sender.sendMessage(plugin.getLanguage().component("undo.nothing"));
            return;
        }
        schedule(sender, waited -> beginUndo(sender, key));
    }

    private void schedule(CommandSender sender, Consumer<Boolean> task) {
        var position = 0;
        synchronized (waiting) {
            if (!running.compareAndSet(false, true)) {
                var limit = Math.max(0, plugin.getConfig().getInt("rollback.max-queue", 10));
                if (waiting.size() >= limit) {
                    sender.sendMessage(plugin.getLanguage().component("rollback.queue-full"));
                    return;
                }
                waiting.add(new Queued(sender, task));
                position = waiting.size();
            }
        }
        if (position == 0) {
            task.accept(false);
            return;
        }
        sender.sendMessage(plugin.getLanguage().component("rollback.queued", Placeholder.unparsed("position", String.valueOf(position))));
    }

    private void release() {
        Queued next;
        synchronized (waiting) {
            next = waiting.poll();
            if (next == null) {
                running.set(false);
                return;
            }
        }
        plugin.getServer().getGlobalRegionScheduler().execute(plugin, () -> next.task().accept(true));
    }

    private void refresh(CommandSender sender, List<LogEntry> changes, boolean rollback) {
        var ids = changes.stream().map(LogEntry::id).toList();
        Tasks.async(plugin, () -> plugin.getRepository().byIds(ids, rollback)).whenComplete((entries, error) -> {
            if (error != null) {
                plugin.getLogger().log(Level.WARNING, "Failed to refresh queued changes, applying the original selection", error);
                startClearing(sender, changes, rollback, null);
                return;
            }
            var current = entries.stream().filter(entry -> entry.rolledBack() == !rollback).toList();
            if (current.isEmpty()) {
                Tasks.on(plugin, sender, () -> sender.sendMessage(plugin.getLanguage().component("rollback.nothing")));
                release();
                return;
            }
            startClearing(sender, current, rollback, null);
        });
    }

    private void startClearing(CommandSender sender, List<LogEntry> changes, boolean rollback, String consumedKey) {
        var cleared = sender instanceof Player player ? previews.clear(player) : CompletableFuture.<Void>completedFuture(null);
        if (cleared.isDone()) {
            start(sender, changes, rollback, consumedKey);
            return;
        }
        cleared.whenComplete((ignored, error) -> {
            if (error != null) {
                plugin.getLogger().log(Level.WARNING, "Failed to clear the preview before applying changes", error);
            }
            plugin.getServer().getGlobalRegionScheduler().execute(plugin, () -> start(sender, changes, rollback, consumedKey));
        });
    }

    private void start(CommandSender sender, List<LogEntry> changes, boolean rollback, String consumedKey) {
        var language = plugin.getLanguage();
        var started = System.currentTimeMillis();
        sender.sendMessage(language.component(rollback ? "rollback.started" : "restore.started", count(changes.size())));
        var config = plugin.getConfig();
        var job = new RollbackJob(plugin, changes, rollback,
            config.getInt("rollback.chunks-per-tick", 8),
            config.getInt("rollback.entries-per-tick", 2000),
            result -> plugin.getServer().getGlobalRegionScheduler().execute(plugin, () -> finish(sender, rollback, started, result, consumedKey)));
        try {
            job.start();
        } catch (RuntimeException e) {
            plugin.getLogger().log(Level.SEVERE, "Rollback could not be started", e);
            sender.sendMessage(language.component("error.rollback-failed"));
            release();
        }
    }

    private void beginUndo(CommandSender sender, String key) {
        var language = plugin.getLanguage();
        var last = undo.remove(key);
        if (last == null || last.ids().isEmpty()) {
            sender.sendMessage(language.component("undo.nothing"));
            release();
            return;
        }
        var reverse = !last.rollback();
        Tasks.async(plugin, () -> plugin.getRepository().byIds(last.ids(), reverse))
            .whenComplete((entries, error) -> Tasks.on(plugin, sender, () -> {
                if (error != null) {
                    plugin.getLogger().log(Level.SEVERE, "Undo query failed", error);
                    undo.putIfAbsent(key, last);
                    sender.sendMessage(language.component("error.query-failed"));
                    release();
                    return;
                }
                var current = entries.stream().filter(entry -> entry.rolledBack() == !reverse).toList();
                if (current.isEmpty()) {
                    sender.sendMessage(language.component("undo.nothing"));
                    deleteStored(key);
                    release();
                    return;
                }
                startClearing(sender, current, reverse, key);
            }));
    }

    private void deleteStored(String key) {
        Tasks.async(plugin, () -> {
            undoStore.delete(key);
            return null;
        }).whenComplete((ignored, error) -> {
            if (error != null) {
                plugin.getLogger().log(Level.WARNING, "Failed to delete the stored undo history", error);
            }
        });
    }

    private void storeUndo(String key, UndoEntry entry) {
        Tasks.async(plugin, () -> {
            undoStore.save(key, entry);
            return null;
        }).whenComplete((ignored, error) -> {
            if (error != null) {
                plugin.getLogger().log(Level.SEVERE, "Failed to persist the undo history, it is only kept in memory", error);
            }
        });
    }

    public void preview(Player player, LookupFilter filter, List<LogEntry> changes, boolean rollback) {
        previews.show(player, filter, changes, rollback);
    }

    public void forget(Player player) {
        previews.discard(player);
    }

    private void finish(CommandSender sender, boolean rollback, long started, RollbackJob.Result result, String consumedKey) {
        if (!result.applied().isEmpty()) {
            var key = keyOf(sender);
            var entry = new UndoEntry(result.applied(), rollback);
            undo.put(key, entry);
            storeUndo(key, entry);
        } else if (consumedKey != null) {
            deleteStored(consumedKey);
        }
        release();
        unstuckPlayers(result.chunks());
        if (result.error() != null) {
            plugin.getLogger().log(Level.SEVERE, "Rollback finished with errors", result.error());
        }
        Tasks.on(plugin, sender, () -> report(sender, rollback, started, result));
    }

    private void report(CommandSender sender, boolean rollback, long started, RollbackJob.Result result) {
        var language = plugin.getLanguage();
        if (result.error() != null) {
            sender.sendMessage(language.component("error.rollback-failed"));
        }
        var seconds = Placeholder.unparsed("seconds", String.format("%.1f", (System.currentTimeMillis() - started) / 1000.0));
        sender.sendMessage(language.component(rollback ? "rollback.done" : "restore.done", count(result.applied().size()), seconds));
        if (result.skipped() > 0) {
            sender.sendMessage(language.component("rollback.skipped", count(result.skipped())));
        }
        if (!result.applied().isEmpty()) {
            sender.sendMessage(language.component("rollback.undo-hint"));
        }
        if (sender instanceof Player player) {
            PlatformAdapter.play(player, plugin.getConfig().getString("sounds.rollback-done", ""), 1f, 1f);
        }
    }

    private void unstuckPlayers(Set<ChunkKey> chunks) {
        for (var player : Bukkit.getOnlinePlayers()) {
            player.getScheduler().run(plugin, task -> {
                var location = player.getLocation();
                if (!chunks.contains(new ChunkKey(location.getWorld().getName(), location.getBlockX() >> 4, location.getBlockZ() >> 4))) {
                    return;
                }
                var feet = location.getBlock();
                if (!feet.isSolid() && !feet.getRelative(0, 1, 0).isSolid()) {
                    return;
                }
                var top = feet.getWorld().getHighestBlockAt(feet.getX(), feet.getZ());
                var current = player.getLocation();
                player.teleportAsync(new Location(feet.getWorld(), top.getX() + 0.5, top.getY() + 1, top.getZ() + 0.5,
                    current.getYaw(), current.getPitch()));
            }, null);
        }
    }

    private static String keyOf(CommandSender sender) {
        return sender instanceof Player player ? player.getUniqueId().toString() : CONSOLE + ":" + sender.getName();
    }

    static TagResolver count(int count) {
        return Placeholder.unparsed("count", String.valueOf(count));
    }
}
