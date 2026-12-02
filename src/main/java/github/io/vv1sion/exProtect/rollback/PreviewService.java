package github.io.vv1sion.exProtect.rollback;

import github.io.vv1sion.exProtect.ExProtect;
import github.io.vv1sion.exProtect.gui.ConfirmGui;
import github.io.vv1sion.exProtect.model.Action;
import github.io.vv1sion.exProtect.model.LogEntry;
import github.io.vv1sion.exProtect.model.LookupFilter;
import github.io.vv1sion.exProtect.platform.PlatformAdapter;
import github.io.vv1sion.exProtect.platform.Tasks;
import io.papermc.paper.math.BlockPosition;
import io.papermc.paper.math.Position;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.logging.Level;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickCallback;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.Player;

final class PreviewService {

    private static final int RADIUS = 160;
    private static final ClickCallback.Options CALLBACK_OPTIONS = ClickCallback.Options.builder()
        .uses(1)
        .lifetime(Duration.ofMinutes(15))
        .build();

    private record Session(LookupFilter filter, List<LogEntry> changes, boolean rollback, World world, Map<BlockPosition, BlockData> fake) {
    }

    private final ExProtect plugin;
    private final Map<UUID, Session> sessions = new ConcurrentHashMap<>();

    PreviewService(ExProtect plugin) {
        this.plugin = plugin;
    }

    void show(Player player, LookupFilter filter, List<LogEntry> changes, boolean rollback) {
        clear(player).whenComplete((ignored, error) -> Tasks.onEntity(plugin, player, () -> display(player, filter, changes, rollback)));
    }

    private void display(Player player, LookupFilter filter, List<LogEntry> changes, boolean rollback) {
        var world = player.getWorld();
        var fake = finalStates(player, changes, rollback);
        var language = plugin.getLanguage();
        if (fake.isEmpty()) {
            player.sendMessage(language.component("preview.empty"));
            return;
        }
        player.sendMultiBlockChange(fake);
        sessions.put(player.getUniqueId(), new Session(filter, changes, rollback, world, fake));
        player.sendMessage(language.component("preview.shown",
            RollbackService.count(fake.size()),
            Placeholder.component("apply", button("preview.apply", viewer -> applyFromPreview(viewer))),
            Placeholder.component("menu", button("preview.menu", viewer -> backToMenu(viewer))),
            Placeholder.component("cancel", button("preview.cancel", viewer -> cancel(viewer)))));
        PlatformAdapter.play(player, plugin.getConfig().getString("sounds.preview", ""), 1f, 1f);
    }

    CompletableFuture<Void> clear(Player player) {
        var session = sessions.remove(player.getUniqueId());
        return session == null ? CompletableFuture.completedFuture(null) : revert(player, session);
    }

    void discard(Player player) {
        sessions.remove(player.getUniqueId());
    }

    private void applyFromPreview(Player player) {
        var session = sessions.remove(player.getUniqueId());
        if (session == null) {
            return;
        }
        if (!player.hasPermission(session.rollback() ? "exprotect.rollback" : "exprotect.restore")) {
            revert(player, session);
            PlatformAdapter.play(player, plugin.getConfig().getString("sounds.error", ""), 1f, 1f);
            player.sendMessage(plugin.getLanguage().component("error.no-permission"));
            return;
        }
        PlatformAdapter.play(player, plugin.getConfig().getString("sounds.confirm", ""), 1f, 1.2f);
        revert(player, session).whenComplete((ignored, error) ->
            Tasks.onEntity(plugin, player, () -> plugin.getRollbackService().apply(player, session.changes(), session.rollback())));
    }

    private void backToMenu(Player player) {
        var session = sessions.remove(player.getUniqueId());
        if (session == null) {
            return;
        }
        revert(player, session).whenComplete((ignored, error) ->
            Tasks.onEntity(plugin, player, () -> ConfirmGui.open(plugin, player, session.rollback(), session.filter(), session.changes())));
    }

    private void cancel(Player player) {
        var session = sessions.remove(player.getUniqueId());
        if (session == null) {
            return;
        }
        revert(player, session);
        PlatformAdapter.play(player, plugin.getConfig().getString("sounds.cancel", ""), 1f, 0.8f);
        player.sendMessage(plugin.getLanguage().component("rollback.cancelled"));
    }

    private Component button(String key, Consumer<Player> action) {
        return plugin.getLanguage().component(key).clickEvent(ClickEvent.callback(audience -> {
            if (audience instanceof Player player) {
                Tasks.on(plugin, player, () -> action.accept(player));
            }
        }, CALLBACK_OPTIONS));
    }

    private CompletableFuture<Void> revert(Player player, Session session) {
        if (!player.getWorld().equals(session.world())) {
            return CompletableFuture.completedFuture(null);
        }
        return Tasks.blockData(plugin, session.world(), session.fake().keySet())
            .thenCompose(real -> Tasks.onEntity(plugin, player, () -> player.sendMultiBlockChange(real)))
            .exceptionally(error -> {
                plugin.getLogger().log(Level.WARNING, "Could not restore previewed blocks for " + player.getName(), error);
                return null;
            });
    }

    private Map<BlockPosition, BlockData> finalStates(Player player, List<LogEntry> changes, boolean rollback) {
        var world = player.getWorld().getName();
        var origin = player.getLocation();
        var states = new HashMap<BlockPosition, BlockData>();
        var parsed = new HashMap<String, BlockData>();
        for (var entry : changes) {
            if (entry.action().kind() != Action.Kind.BLOCK || entry.action() == Action.SIGN || !entry.world().equals(world)
                || Math.abs(entry.x() - origin.getBlockX()) > RADIUS || Math.abs(entry.z() - origin.getBlockZ()) > RADIUS) {
                continue;
            }
            var ref = rollback ? entry.oldData() : entry.newData();
            if (ref == null) {
                continue;
            }
            try {
                states.put(Position.block(entry.x(), entry.y(), entry.z()), parsed.computeIfAbsent(ref, Bukkit::createBlockData));
            } catch (IllegalArgumentException e) {
                plugin.getLogger().fine("Skipped invalid block data in preview: " + ref);
            }
        }
        return states;
    }
}
