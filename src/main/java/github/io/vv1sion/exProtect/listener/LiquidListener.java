package github.io.vv1sion.exProtect.listener;

import github.io.vv1sion.exProtect.ExProtect;
import github.io.vv1sion.exProtect.model.Actor;
import github.io.vv1sion.exProtect.tracking.CauseTracker;
import org.bukkit.Material;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Levelled;
import org.bukkit.block.data.Waterlogged;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockFormEvent;
import org.bukkit.event.block.BlockFromToEvent;
import org.bukkit.event.block.EntityBlockFormEvent;

public final class LiquidListener implements Listener {

    private static final int FALLING_LEVEL = 8;
    private static final int MAX_FLOW_LEVEL = 7;

    private final ExProtect plugin;

    public LiquidListener(ExProtect plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onFlow(BlockFromToEvent event) {
        var from = event.getBlock();
        var settings = plugin.getLoggingSettings();
        if (!settings.liquids() || !settings.logs(from.getWorld())) {
            return;
        }
        var liquid = liquidOf(from.getBlockData());
        if (liquid == null) {
            return;
        }
        var tracker = plugin.getCauseTracker();
        var actor = tracker.at(from);
        if (actor == null) {
            return;
        }
        var to = event.getToBlock();
        if (to.getType() == liquid) {
            tracker.mark(to, actor, CauseTracker.LIQUID_MILLIS);
            return;
        }
        BlockSupport.logChange(plugin, actor, to, to.getBlockData(), flowing(liquid, from.getBlockData(), event.getFace()), CauseTracker.LIQUID_MILLIS);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onForm(BlockFormEvent event) {
        var block = event.getBlock();
        var settings = plugin.getLoggingSettings();
        if (!settings.logs(block.getWorld())) {
            return;
        }
        Actor actor;
        if (event instanceof EntityBlockFormEvent entityForm) {
            if (!settings.entityChanges()) {
                return;
            }
            actor = Actor.responsible(entityForm.getEntity());
        } else {
            if (!settings.liquids()) {
                return;
            }
            actor = plugin.getCauseTracker().nearby(block);
        }
        if (actor != null) {
            BlockSupport.logChange(plugin, actor, block, block.getBlockData(), event.getNewState().getBlockData(), CauseTracker.PHYSICS_MILLIS);
        }
    }

    private static Material liquidOf(BlockData data) {
        var material = data.getMaterial();
        if (material == Material.WATER || material == Material.LAVA) {
            return material;
        }
        return data instanceof Waterlogged waterlogged && waterlogged.isWaterlogged() ? Material.WATER : null;
    }

    private static BlockData flowing(Material liquid, BlockData source, BlockFace face) {
        var data = liquid.createBlockData();
        if (data instanceof Levelled levelled) {
            var sourceLevel = source instanceof Levelled from ? from.getLevel() : 0;
            levelled.setLevel(face == BlockFace.DOWN ? FALLING_LEVEL : Math.min(MAX_FLOW_LEVEL, (sourceLevel % FALLING_LEVEL) + 1));
        }
        return data;
    }
}
