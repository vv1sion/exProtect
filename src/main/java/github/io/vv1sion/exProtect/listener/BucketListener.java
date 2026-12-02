package github.io.vv1sion.exProtect.listener;

import github.io.vv1sion.exProtect.ExProtect;
import github.io.vv1sion.exProtect.model.Actor;
import github.io.vv1sion.exProtect.tracking.CauseTracker;
import org.bukkit.Material;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Waterlogged;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerBucketEmptyEvent;
import org.bukkit.event.player.PlayerBucketFillEvent;

public final class BucketListener implements Listener {

    private final ExProtect plugin;

    public BucketListener(ExProtect plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onEmpty(PlayerBucketEmptyEvent event) {
        var block = event.getBlock();
        var settings = plugin.getLoggingSettings();
        if (!settings.buckets() || !settings.logs(block.getWorld())) {
            return;
        }
        var oldData = block.getBlockData();
        var newData = filled(oldData, event.getBucket());
        if (newData != null) {
            BlockSupport.logChange(plugin, Actor.of(event.getPlayer()), block, oldData, newData, CauseTracker.LIQUID_MILLIS);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onFill(PlayerBucketFillEvent event) {
        var block = event.getBlock();
        var settings = plugin.getLoggingSettings();
        if (!settings.buckets() || !settings.logs(block.getWorld())) {
            return;
        }
        var oldData = block.getBlockData();
        BlockData newData = BlockSupport.AIR;
        if (oldData instanceof Waterlogged waterlogged && waterlogged.isWaterlogged()) {
            var drained = (Waterlogged) oldData.clone();
            drained.setWaterlogged(false);
            newData = drained;
        }
        BlockSupport.logChange(plugin, Actor.of(event.getPlayer()), block, oldData, newData, CauseTracker.PHYSICS_MILLIS);
    }

    private static BlockData filled(BlockData current, Material bucket) {
        var liquid = switch (bucket) {
            case LAVA_BUCKET -> Material.LAVA;
            case POWDER_SNOW_BUCKET -> Material.POWDER_SNOW;
            case BUCKET, MILK_BUCKET -> null;
            default -> Material.WATER;
        };
        if (liquid == null) {
            return null;
        }
        if (liquid == Material.WATER && current instanceof Waterlogged waterlogged && !waterlogged.isWaterlogged()) {
            var flooded = (Waterlogged) current.clone();
            flooded.setWaterlogged(true);
            return flooded;
        }
        return liquid.createBlockData();
    }
}
