package github.io.vv1sion.exProtect.listener;

import com.destroystokyo.paper.event.block.BlockDestroyEvent;
import github.io.vv1sion.exProtect.ExProtect;
import github.io.vv1sion.exProtect.model.Action;
import github.io.vv1sion.exProtect.model.Actor;
import github.io.vv1sion.exProtect.model.PendingEntry;
import github.io.vv1sion.exProtect.tracking.CauseTracker;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockMultiPlaceEvent;
import org.bukkit.event.block.BlockPlaceEvent;

public final class BlockListener implements Listener {

    private final ExProtect plugin;

    public BlockListener(ExProtect plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent event) {
        var settings = plugin.getLoggingSettings();
        var block = event.getBlock();
        if (!settings.blockBreak() || !settings.logs(block.getWorld())) {
            return;
        }
        var actor = Actor.of(event.getPlayer());
        for (var companion : BlockSupport.companions(block)) {
            BlockSupport.logRemoval(plugin, actor, companion, BlockSupport.afterRemoval(companion.getBlockData()), CauseTracker.PHYSICS_MILLIS);
        }
        BlockSupport.logRemoval(plugin, actor, block, BlockSupport.afterRemoval(block.getBlockData()), CauseTracker.PHYSICS_MILLIS);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent event) {
        var settings = plugin.getLoggingSettings();
        if (!settings.blockPlace() || !settings.logs(event.getBlock().getWorld())) {
            return;
        }
        var actor = Actor.of(event.getPlayer());
        var writer = plugin.getLogWriter();
        var tracker = plugin.getCauseTracker();
        if (event instanceof BlockMultiPlaceEvent multi) {
            for (var replaced : multi.getReplacedBlockStates()) {
                var block = replaced.getBlock();
                writer.log(PendingEntry.block(actor, block, Action.PLACE, replaced.getBlockData(), block.getBlockData()));
                tracker.mark(block, actor, CauseTracker.PHYSICS_MILLIS);
            }
            return;
        }
        var placed = event.getBlockPlaced();
        writer.log(PendingEntry.block(actor, placed, Action.PLACE, event.getBlockReplacedState().getBlockData(), placed.getBlockData()));
        tracker.mark(placed, actor, CauseTracker.PHYSICS_MILLIS);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDestroy(BlockDestroyEvent event) {
        var settings = plugin.getLoggingSettings();
        var block = event.getBlock();
        if (!settings.physics() || block.getType().isAir() || !settings.logs(block.getWorld())) {
            return;
        }
        var actor = plugin.getCauseTracker().nearby(block);
        if (actor != null) {
            BlockSupport.logRemoval(plugin, actor, block, event.getNewState(), CauseTracker.PHYSICS_MILLIS);
        }
    }
}
