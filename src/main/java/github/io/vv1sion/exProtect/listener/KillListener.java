package github.io.vv1sion.exProtect.listener;

import github.io.vv1sion.exProtect.ExProtect;
import github.io.vv1sion.exProtect.model.Action;
import github.io.vv1sion.exProtect.model.Actor;
import github.io.vv1sion.exProtect.model.PendingEntry;
import github.io.vv1sion.exProtect.snapshot.EntityMeta;
import java.util.logging.Level;
import org.bukkit.entity.AbstractVillager;
import org.bukkit.entity.Allay;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Tameable;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDeathEvent;

public final class KillListener implements Listener {

    private final ExProtect plugin;

    public KillListener(ExProtect plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDeath(EntityDeathEvent event) {
        var victim = event.getEntity();
        var settings = plugin.getLoggingSettings();
        if (!settings.kills() || !settings.logs(victim.getWorld())) {
            return;
        }
        var actor = killer(event);
        var notable = notable(victim);
        if (actor == null && notable) {
            actor = Actor.source(event.getDamageSource().getDamageType().getKey().getKey());
        }
        if (actor == null || !actor.isPlayer() && !notable) {
            return;
        }
        plugin.getLogWriter().log(PendingEntry.entity(actor, victim.getLocation(), Action.KILL,
            victim.getType().getKey().toString(), capture(victim)));
    }

    private static Actor killer(EntityDeathEvent event) {
        var killer = event.getEntity().getKiller();
        if (killer != null) {
            return Actor.of(killer);
        }
        var causing = event.getDamageSource().getCausingEntity();
        if (causing != null) {
            return Actor.responsible(causing);
        }
        var direct = event.getDamageSource().getDirectEntity();
        return direct != null ? Actor.responsible(direct) : null;
    }

    private static boolean notable(LivingEntity victim) {
        return victim instanceof ArmorStand
            || victim instanceof AbstractVillager
            || victim instanceof Allay
            || victim instanceof Tameable tameable && tameable.isTamed()
            || victim.customName() != null;
    }

    private byte[] capture(LivingEntity victim) {
        try {
            return EntityMeta.capture(victim);
        } catch (IllegalArgumentException | IllegalStateException e) {
            plugin.getLogger().log(Level.WARNING, "Could not serialize " + victim.getType().getKey() + " for rollback", e);
            return null;
        }
    }
}
