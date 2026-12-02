package github.io.vv1sion.exProtect.listener;

import github.io.vv1sion.exProtect.ExProtect;
import github.io.vv1sion.exProtect.model.Actor;
import github.io.vv1sion.exProtect.model.PendingEntry;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.block.Block;
import org.bukkit.block.Container;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;

public final class InteractListener implements Listener {

    private static final long REPEAT_MILLIS = 1000;
    private static final Set<Material> SWITCHES = EnumSet.of(Material.LEVER, Material.REPEATER, Material.COMPARATOR,
        Material.NOTE_BLOCK, Material.DAYLIGHT_DETECTOR, Material.JUKEBOX, Material.CAKE, Material.RESPAWN_ANCHOR,
        Material.LECTERN, Material.BELL, Material.CRAFTER);

    private record LastClick(Block block, long time) {
    }

    private final ExProtect plugin;
    private final Map<UUID, LastClick> lastClicks = new ConcurrentHashMap<>();

    public InteractListener(ExProtect plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onInteract(PlayerInteractEvent event) {
        var block = event.getClickedBlock();
        var settings = plugin.getLoggingSettings();
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK || event.getHand() != EquipmentSlot.HAND || block == null
            || event.useInteractedBlock() == Event.Result.DENY || !settings.interactions()
            || !tracked(block) || !settings.logs(block.getWorld())) {
            return;
        }
        var player = event.getPlayer();
        if (player.isSneaking() && !event.getPlayer().getInventory().getItemInMainHand().isEmpty()) {
            return;
        }
        var now = System.currentTimeMillis();
        var last = lastClicks.put(player.getUniqueId(), new LastClick(block, now));
        if (last != null && last.block().equals(block) && now - last.time() < REPEAT_MILLIS) {
            return;
        }
        plugin.getLogWriter().log(PendingEntry.interact(Actor.of(player), block));
    }

    private static boolean tracked(Block block) {
        var type = block.getType();
        return Tag.DOORS.isTagged(type) || Tag.TRAPDOORS.isTagged(type) || Tag.FENCE_GATES.isTagged(type)
            || Tag.BUTTONS.isTagged(type) || Tag.BEDS.isTagged(type) || Tag.ANVIL.isTagged(type)
            || SWITCHES.contains(type) || block.getState(false) instanceof Container;
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        lastClicks.remove(event.getPlayer().getUniqueId());
    }
}
