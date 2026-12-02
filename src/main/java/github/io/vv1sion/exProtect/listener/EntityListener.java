package github.io.vv1sion.exProtect.listener;

import github.io.vv1sion.exProtect.ExProtect;
import github.io.vv1sion.exProtect.model.Action;
import github.io.vv1sion.exProtect.model.Actor;
import github.io.vv1sion.exProtect.model.PendingEntry;
import github.io.vv1sion.exProtect.snapshot.EntityMeta;
import github.io.vv1sion.exProtect.snapshot.HolderRef;
import java.util.logging.Level;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Hanging;
import org.bukkit.entity.ItemFrame;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityPlaceEvent;
import org.bukkit.event.hanging.HangingBreakByEntityEvent;
import org.bukkit.event.hanging.HangingBreakEvent;
import org.bukkit.event.hanging.HangingPlaceEvent;
import org.bukkit.event.player.PlayerArmorStandManipulateEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;

public final class EntityListener implements Listener {

    private final ExProtect plugin;

    public EntityListener(ExProtect plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onHangingPlace(HangingPlaceEvent event) {
        if (event.getPlayer() != null) {
            logPlace(event.getPlayer(), event.getEntity());
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onEntityPlace(EntityPlaceEvent event) {
        if (event.getPlayer() != null) {
            logPlace(event.getPlayer(), event.getEntity());
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onHangingBreak(HangingBreakEvent event) {
        var hanging = event.getEntity();
        if (!logs(hanging)) {
            return;
        }
        var actor = breaker(event, hanging);
        if (actor != null) {
            log(actor, hanging, Action.ENTITY_BREAK, capture(hanging));
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onFrameInsert(PlayerInteractEntityEvent event) {
        if (!(event.getRightClicked() instanceof ItemFrame frame) || frame.isFixed() || !frame.getItem().isEmpty() || !logs(frame)) {
            return;
        }
        var item = event.getPlayer().getInventory().getItem(event.getHand());
        if (!item.isEmpty()) {
            plugin.getLogWriter().log(PendingEntry.item(Actor.of(event.getPlayer()), frame.getLocation(), Action.CONTAINER_ADD,
                item.asOne(), 1, HolderRef.frame(frame)));
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onFrameTake(EntityDamageByEntityEvent event) {
        if (!(event.getEntity() instanceof ItemFrame frame) || frame.isFixed() || frame.getItem().isEmpty() || !logs(frame)) {
            return;
        }
        var item = frame.getItem();
        plugin.getLogWriter().log(PendingEntry.item(Actor.responsible(event.getDamager()), frame.getLocation(), Action.CONTAINER_REMOVE,
            item.asOne(), item.getAmount(), HolderRef.frame(frame)));
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onArmorStand(PlayerArmorStandManipulateEvent event) {
        var stand = event.getRightClicked();
        if (!logs(stand)) {
            return;
        }
        var actor = Actor.of(event.getPlayer());
        var ref = HolderRef.armorStand(stand, event.getSlot());
        var writer = plugin.getLogWriter();
        if (!event.getPlayerItem().isEmpty()) {
            writer.log(PendingEntry.item(actor, stand.getLocation(), Action.CONTAINER_ADD,
                event.getPlayerItem().asOne(), event.getPlayerItem().getAmount(), ref));
        }
        if (!event.getArmorStandItem().isEmpty()) {
            writer.log(PendingEntry.item(actor, stand.getLocation(), Action.CONTAINER_REMOVE,
                event.getArmorStandItem().asOne(), event.getArmorStandItem().getAmount(), ref));
        }
    }

    private Actor breaker(HangingBreakEvent event, Hanging hanging) {
        if (event instanceof HangingBreakByEntityEvent byEntity && byEntity.getRemover() != null) {
            return Actor.responsible(byEntity.getRemover());
        }
        var tracker = plugin.getCauseTracker();
        var attached = hanging.getLocation().getBlock().getRelative(hanging.getAttachedFace());
        var actor = tracker.nearby(attached);
        if (actor == null) {
            actor = tracker.at(hanging.getLocation().getBlock());
        }
        if (actor == null && event.getCause() == HangingBreakEvent.RemoveCause.EXPLOSION) {
            actor = Actor.source("explosion");
        }
        return actor;
    }

    private void logPlace(Player player, Entity entity) {
        if (!logs(entity)) {
            return;
        }
        var actor = Actor.of(player);
        entity.getScheduler().run(plugin, task -> log(actor, entity, Action.ENTITY_PLACE, capture(entity)), null);
    }

    private void log(Actor actor, Entity entity, Action action, byte[] meta) {
        plugin.getLogWriter().log(PendingEntry.entity(actor, entity.getLocation(), action, entity.getType().getKey().toString(), meta));
    }

    private byte[] capture(Entity entity) {
        try {
            return EntityMeta.capture(entity);
        } catch (IllegalArgumentException | IllegalStateException e) {
            plugin.getLogger().log(Level.WARNING, "Could not serialize " + entity.getType().getKey() + " for rollback", e);
            return null;
        }
    }

    private boolean logs(Entity entity) {
        var settings = plugin.getLoggingSettings();
        return settings.entities() && settings.logs(entity.getWorld());
    }
}
