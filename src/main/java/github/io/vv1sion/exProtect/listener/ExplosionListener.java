package github.io.vv1sion.exProtect.listener;

import github.io.vv1sion.exProtect.ExProtect;
import github.io.vv1sion.exProtect.model.Actor;
import github.io.vv1sion.exProtect.tracking.CauseTracker;
import java.util.List;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.Entity;
import org.bukkit.entity.TNTPrimed;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.TNTPrimeEvent;
import org.bukkit.event.entity.EntityExplodeEvent;

public final class ExplosionListener implements Listener {

    private final ExProtect plugin;

    public ExplosionListener(ExProtect plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPrime(TNTPrimeEvent event) {
        var block = event.getBlock();
        Actor actor = null;
        if (event.getPrimingEntity() != null) {
            var responsible = Actor.responsible(event.getPrimingEntity());
            actor = responsible.isPlayer() ? responsible : null;
        }
        if (actor == null && event.getPrimingBlock() != null) {
            actor = plugin.getCauseTracker().nearby(event.getPrimingBlock());
        }
        if (actor == null) {
            return;
        }
        var settings = plugin.getLoggingSettings();
        if (settings.explosions() && block.getType() == Material.TNT && settings.logs(block.getWorld())) {
            BlockSupport.logRemoval(plugin, actor, block, BlockSupport.AIR, CauseTracker.TNT_MILLIS);
        } else {
            plugin.getCauseTracker().mark(block, actor, CauseTracker.TNT_MILLIS);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onEntityExplode(EntityExplodeEvent event) {
        log(actorOf(event.getEntity()), event.blockList());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBlockExplode(BlockExplodeEvent event) {
        var actor = plugin.getCauseTracker().nearby(event.getBlock());
        log(actor != null ? actor : Actor.source("explosion"), event.blockList());
    }

    private void log(Actor actor, List<Block> blocks) {
        var settings = plugin.getLoggingSettings();
        if (!settings.explosions() || blocks.isEmpty() || !settings.logs(blocks.getFirst().getWorld())) {
            return;
        }
        for (var block : blocks) {
            if (!block.getType().isAir()) {
                BlockSupport.logRemoval(plugin, actor, block, BlockSupport.afterRemoval(block.getBlockData()), CauseTracker.PHYSICS_MILLIS);
            }
        }
    }

    private Actor actorOf(Entity entity) {
        var actor = Actor.responsible(entity);
        if (!actor.isPlayer() && entity instanceof TNTPrimed tnt && tnt.getOrigin() != null) {
            var tracked = plugin.getCauseTracker().at(tnt.getOrigin().getBlock());
            if (tracked != null) {
                return tracked;
            }
        }
        return actor;
    }
}
