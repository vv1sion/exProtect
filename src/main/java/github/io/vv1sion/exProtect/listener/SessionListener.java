package github.io.vv1sion.exProtect.listener;

import github.io.vv1sion.exProtect.ExProtect;
import github.io.vv1sion.exProtect.model.Action;
import github.io.vv1sion.exProtect.model.Actor;
import github.io.vv1sion.exProtect.model.PendingEntry;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;

public final class SessionListener implements Listener {

    private final ExProtect plugin;

    public SessionListener(ExProtect plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent event) {
        log(event.getPlayer(), Action.JOIN);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent event) {
        log(event.getPlayer(), Action.QUIT);
        plugin.getInspector().disable(event.getPlayer());
        plugin.getRollbackService().forget(event.getPlayer());
    }

    private void log(Player player, Action action) {
        var settings = plugin.getLoggingSettings();
        if (settings.sessions() && settings.logs(player.getWorld())) {
            plugin.getLogWriter().log(PendingEntry.message(Actor.of(player), player.getLocation(), action, ""));
        }
    }
}
