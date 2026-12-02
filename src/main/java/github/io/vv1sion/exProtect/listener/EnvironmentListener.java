package github.io.vv1sion.exProtect.listener;

import github.io.vv1sion.exProtect.ExProtect;
import github.io.vv1sion.exProtect.model.Actor;
import github.io.vv1sion.exProtect.tracking.CauseTracker;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.FallingBlock;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityChangeBlockEvent;

public final class EnvironmentListener implements Listener {

    private final ExProtect plugin;

    public EnvironmentListener(ExProtect plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onEntityChange(EntityChangeBlockEvent event) {
        var block = event.getBlock();
        var settings = plugin.getLoggingSettings();
        if (!settings.logs(block.getWorld())) {
            return;
        }
        var newData = event.getBlockData();
        if (event.getEntity() instanceof FallingBlock falling) {
            if (settings.physics()) {
                onFalling(falling, block, newData);
            }
            return;
        }
        if (!settings.entityChanges()) {
            return;
        }
        var actor = Actor.responsible(event.getEntity());
        if (newData.getMaterial().isAir()) {
            BlockSupport.logRemoval(plugin, actor, block, newData, CauseTracker.PHYSICS_MILLIS);
        } else {
            BlockSupport.logChange(plugin, actor, block, block.getBlockData(), newData, CauseTracker.PHYSICS_MILLIS);
        }
    }

    private void onFalling(FallingBlock falling, Block block, BlockData newData) {
        var tracker = plugin.getCauseTracker();
        if (newData.getMaterial().isAir()) {
            var actor = tracker.nearby(block);
            if (actor != null) {
                BlockSupport.logChange(plugin, actor, block, block.getBlockData(), newData, CauseTracker.PHYSICS_MILLIS);
                tracker.markEntity(falling.getUniqueId(), actor);
            }
            return;
        }
        var actor = tracker.takeEntity(falling.getUniqueId());
        if (actor != null) {
            BlockSupport.logChange(plugin, actor, block, block.getBlockData(), newData, CauseTracker.PHYSICS_MILLIS);
        }
    }
}
