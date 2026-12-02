package github.io.vv1sion.exProtect.listener;

import github.io.vv1sion.exProtect.ExProtect;
import github.io.vv1sion.exProtect.gui.GuiHolder;
import github.io.vv1sion.exProtect.platform.PlatformAdapter;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;

public final class GuiListener implements Listener {

    private final ExProtect plugin;

    public GuiListener(ExProtect plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getInventory().getHolder(false) instanceof GuiHolder holder)) {
            return;
        }
        event.setCancelled(true);
        if (event.getClickedInventory() == event.getInventory()
            && event.getWhoClicked() instanceof Player player
            && holder.handle(event.getSlot(), player)) {
            PlatformAdapter.play(player, plugin.getConfig().getString("gui.click-sound", ""), 0.8f, 1f);
        }
    }

    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        if (event.getInventory().getHolder(false) instanceof GuiHolder) {
            event.setCancelled(true);
        }
    }
}
