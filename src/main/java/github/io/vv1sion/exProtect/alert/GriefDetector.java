package github.io.vv1sion.exProtect.alert;

import github.io.vv1sion.exProtect.ExProtect;
import github.io.vv1sion.exProtect.model.Action;
import github.io.vv1sion.exProtect.model.Actor;
import github.io.vv1sion.exProtect.model.PendingEntry;
import java.sql.SQLException;
import java.util.ArrayDeque;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.stream.Collectors;

public final class GriefDetector implements Consumer<List<PendingEntry>> {

    private static final long CLEANUP_MILLIS = 60_000;
    private static final int MAX_LISTED_OWNERS = 3;

    private record Key(String actor, GriefAlert.Rule rule) {
    }

    private record Hit(long time, int weight, String owner) {
    }

    private static final class Window {

        private final ArrayDeque<Hit> hits = new ArrayDeque<>();
        private int total;
        private long lastAlert;
        private PendingEntry last;

        private void add(Hit hit, PendingEntry entry) {
            hits.addLast(hit);
            total += hit.weight();
            last = entry;
        }

        private void prune(long now, long window) {
            while (!hits.isEmpty() && now - hits.peekFirst().time() > window) {
                total -= hits.removeFirst().weight();
            }
        }

        private void reset() {
            hits.clear();
            total = 0;
        }
    }

    private final ExProtect plugin;
    private final AlertNotifier notifier;
    private final Map<Key, Window> windows = new HashMap<>();
    private long lastCleanup;

    public GriefDetector(ExProtect plugin, AlertNotifier notifier) {
        this.plugin = plugin;
        this.notifier = notifier;
    }

    @Override
    public void accept(List<PendingEntry> batch) {
        var settings = plugin.getAlertSettings();
        if (!settings.enabled()) {
            return;
        }
        var now = System.currentTimeMillis();
        cleanup(now, settings.windowMillis(), Math.max(settings.windowMillis(), settings.cooldownMillis()));
        for (var entry : batch) {
            var rule = rule(entry);
            if (rule == null) {
                continue;
            }
            var threshold = rule == GriefAlert.Rule.FOREIGN_BLOCKS ? settings.foreignBlocks() : settings.foreignContainerItems();
            if (threshold <= 0 || isExempt(entry.actor())) {
                continue;
            }
            Actor owner;
            try {
                owner = plugin.getRepository().lastPlacer(entry.world(), entry.x(), entry.y(), entry.z(), entry.time());
            } catch (SQLException e) {
                plugin.getLogger().log(Level.WARNING, "Grief check failed, skipping the rest of this batch", e);
                return;
            }
            if (owner == null || !owner.isPlayer() || owner.ref().equals(entry.actor().ref())) {
                continue;
            }
            var window = windows.computeIfAbsent(new Key(entry.actor().ref(), rule), key -> new Window());
            window.prune(now, settings.windowMillis());
            window.add(new Hit(entry.time(), rule == GriefAlert.Rule.FOREIGN_BLOCKS ? 1 : entry.amount(), owner.name()), entry);
            if (window.total >= threshold && now - window.lastAlert >= settings.cooldownMillis()) {
                window.lastAlert = now;
                notifier.send(alert(rule, entry.actor(), window));
                window.reset();
            }
        }
    }

    private static GriefAlert.Rule rule(PendingEntry entry) {
        if (!entry.actor().isPlayer()) {
            return null;
        }
        return switch (entry.action()) {
            case BREAK -> GriefAlert.Rule.FOREIGN_BLOCKS;
            case CONTAINER_REMOVE -> GriefAlert.Rule.FOREIGN_CONTAINERS;
            default -> null;
        };
    }

    private boolean isExempt(Actor actor) {
        try {
            var player = plugin.getServer().getPlayer(UUID.fromString(actor.ref()));
            return player != null && player.hasPermission("exprotect.alerts.exempt");
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    private static GriefAlert alert(GriefAlert.Rule rule, Actor actor, Window window) {
        var owners = new LinkedHashSet<String>();
        for (var hit : window.hits) {
            owners.add(hit.owner());
        }
        var listed = owners.stream().limit(MAX_LISTED_OWNERS).collect(Collectors.toCollection(LinkedHashSet::new));
        var last = window.last;
        return new GriefAlert(rule, actor, window.total, Collections.unmodifiableSet(listed), last.world(), last.x(), last.y(), last.z());
    }

    private void cleanup(long now, long window, long retention) {
        if (now - lastCleanup < CLEANUP_MILLIS) {
            return;
        }
        lastCleanup = now;
        windows.values().removeIf(value -> {
            value.prune(now, window);
            return value.hits.isEmpty() && now - value.lastAlert > retention;
        });
    }
}
