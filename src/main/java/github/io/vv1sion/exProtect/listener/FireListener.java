package github.io.vv1sion.exProtect.listener;

import github.io.vv1sion.exProtect.ExProtect;
import github.io.vv1sion.exProtect.model.Actor;
import github.io.vv1sion.exProtect.tracking.CauseTracker;
import org.bukkit.Material;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBurnEvent;
import org.bukkit.event.block.BlockIgniteEvent;

public final class FireListener implements Listener {

    private final ExProtect plugin;

    public FireListener(ExProtect plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onIgnite(BlockIgniteEvent event) {
        var block = event.getBlock();
        var settings = plugin.getLoggingSettings();
        if (!settings.fire() || !settings.logs(block.getWorld())) {
            return;
        }
        var actor = igniter(event);
        if (actor == null) {
            return;
        }
        if (block.getType().isAir()) {
            BlockSupport.logChange(plugin, actor, block, block.getBlockData(), Material.FIRE.createBlockData(), CauseTracker.FIRE_MILLIS);
        } else {
            plugin.getCauseTracker().mark(block, actor, CauseTracker.FIRE_MILLIS);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBurn(BlockBurnEvent event) {
        var block = event.getBlock();
        var settings = plugin.getLoggingSettings();
        if (!settings.fire() || !settings.logs(block.getWorld())) {
            return;
        }
        var tracker = plugin.getCauseTracker();
        var actor = event.getIgnitingBlock() != null ? tracker.nearby(event.getIgnitingBlock()) : null;
        if (actor == null) {
            actor = tracker.nearby(block);
        }
        BlockSupport.logRemoval(plugin, actor != null ? actor : Actor.source("fire"), block, BlockSupport.AIR, CauseTracker.FIRE_MILLIS);
    }

    private Actor igniter(BlockIgniteEvent event) {
        if (event.getPlayer() != null) {
            return Actor.of(event.getPlayer());
        }
        if (event.getIgnitingEntity() != null) {
            var actor = Actor.responsible(event.getIgnitingEntity());
            if (actor.isPlayer()) {
                return actor;
            }
        }
        return event.getIgnitingBlock() != null ? plugin.getCauseTracker().nearby(event.getIgnitingBlock()) : null;
    }
}
