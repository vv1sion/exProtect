package github.io.vv1sion.exProtect.listener;

import github.io.vv1sion.exProtect.ExProtect;
import github.io.vv1sion.exProtect.gui.LookupGui;
import github.io.vv1sion.exProtect.model.LookupFilter;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.block.Block;
import org.bukkit.block.Container;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;

public final class InspectorListener implements Listener {

    private final ExProtect plugin;

    public InspectorListener(ExProtect plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onInteract(PlayerInteractEvent event) {
        var player = event.getPlayer();
        var clicked = event.getClickedBlock();
        var action = event.getAction();
        var clickedBlock = action == Action.LEFT_CLICK_BLOCK || action == Action.RIGHT_CLICK_BLOCK;
        if (clicked == null || !clickedBlock || event.getHand() != EquipmentSlot.HAND || !plugin.getInspector().isActive(player)) {
            return;
        }
        event.setUseInteractedBlock(Event.Result.DENY);
        event.setUseItemInHand(Event.Result.DENY);
        var target = action == Action.RIGHT_CLICK_BLOCK && !(clicked.getState(false) instanceof Container)
            ? clicked.getRelative(event.getBlockFace())
            : clicked;
        inspect(player, target);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onInteractEntity(PlayerInteractEntityEvent event) {
        var player = event.getPlayer();
        if (event.getHand() != EquipmentSlot.HAND || !plugin.getInspector().isActive(player)) {
            return;
        }
        event.setCancelled(true);
        inspect(player, event.getRightClicked().getLocation().getBlock());
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent event) {
        if (plugin.getInspector().isActive(event.getPlayer())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent event) {
        if (plugin.getInspector().isActive(event.getPlayer())) {
            event.setCancelled(true);
        }
    }

    private void inspect(Player player, Block target) {
        if (!plugin.getInspector().tryUse(player)) {
            return;
        }
        LookupGui.open(plugin, player, LookupFilter.at(target.getLocation()), title(target), 0);
    }

    private Component title(Block block) {
        return plugin.getLanguage().component("gui.inspect.title",
            Placeholder.unparsed("x", String.valueOf(block.getX())),
            Placeholder.unparsed("y", String.valueOf(block.getY())),
            Placeholder.unparsed("z", String.valueOf(block.getZ())));
    }
}
