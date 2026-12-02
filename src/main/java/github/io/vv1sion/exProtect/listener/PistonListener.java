package github.io.vv1sion.exProtect.listener;

import github.io.vv1sion.exProtect.ExProtect;
import github.io.vv1sion.exProtect.model.Actor;
import github.io.vv1sion.exProtect.tracking.CauseTracker;
import java.util.LinkedHashMap;
import java.util.List;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Directional;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockPistonExtendEvent;
import org.bukkit.event.block.BlockPistonRetractEvent;

public final class PistonListener implements Listener {

    private static final Actor PISTON = Actor.source("piston");

    private final ExProtect plugin;

    public PistonListener(ExProtect plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onExtend(BlockPistonExtendEvent event) {
        log(event.getBlock(), event.getBlocks(), false);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onRetract(BlockPistonRetractEvent event) {
        log(event.getBlock(), event.getBlocks(), true);
    }

    private void log(Block piston, List<Block> moved, boolean retract) {
        var settings = plugin.getLoggingSettings();
        if (moved.isEmpty() || !settings.pistons() || !settings.logs(piston.getWorld())
            || !(piston.getBlockData() instanceof Directional directional)) {
            return;
        }
        BlockFace direction = retract ? directional.getFacing().getOppositeFace() : directional.getFacing();
        var after = new LinkedHashMap<Block, BlockData>();
        for (var block : moved) {
            after.putIfAbsent(block, BlockSupport.afterRemoval(block.getBlockData()));
        }
        for (var block : moved) {
            after.put(block.getRelative(direction), block.getBlockData());
        }
        for (var change : after.entrySet()) {
            var block = change.getKey();
            var before = block.getBlockData();
            if (!before.equals(change.getValue())) {
                BlockSupport.logChange(plugin, PISTON, block, before, change.getValue(), CauseTracker.PHYSICS_MILLIS);
            }
        }
    }
}
