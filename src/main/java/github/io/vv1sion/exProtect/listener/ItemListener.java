package github.io.vv1sion.exProtect.listener;

import github.io.vv1sion.exProtect.ExProtect;
import github.io.vv1sion.exProtect.model.Action;
import github.io.vv1sion.exProtect.model.Actor;
import github.io.vv1sion.exProtect.model.PendingEntry;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.player.PlayerDropItemEvent;

public final class ItemListener implements Listener {

    private final ExProtect plugin;

    public ItemListener(ExProtect plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDrop(PlayerDropItemEvent event) {
        var settings = plugin.getLoggingSettings();
        var drop = event.getItemDrop();
        if (settings.items() && settings.logs(drop.getWorld())) {
            var item = drop.getItemStack();
            plugin.getLogWriter().log(PendingEntry.item(Actor.of(event.getPlayer()), drop.getLocation(), Action.DROP, item.asOne(), item.getAmount(), null));
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPickup(EntityPickupItemEvent event) {
        var settings = plugin.getLoggingSettings();
        var drop = event.getItem();
        if (event.getEntity() instanceof Player player && settings.items() && settings.logs(drop.getWorld())) {
            var item = drop.getItemStack();
            var amount = item.getAmount() - event.getRemaining();
            if (amount > 0) {
                plugin.getLogWriter().log(PendingEntry.item(Actor.of(player), drop.getLocation(), Action.PICKUP, item.asOne(), amount, null));
            }
        }
    }
}
