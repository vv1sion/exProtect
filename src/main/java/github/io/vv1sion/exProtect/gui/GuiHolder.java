package github.io.vv1sion.exProtect.gui;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Consumer;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;

public final class GuiHolder implements InventoryHolder {

    private final Map<Integer, Consumer<Player>> actions = new HashMap<>();
    private Inventory inventory;

    void setInventory(Inventory inventory) {
        this.inventory = inventory;
    }

    void onClick(int slot, Consumer<Player> action) {
        actions.put(slot, action);
    }

    public boolean handle(int slot, Player player) {
        var action = actions.get(slot);
        if (action == null) {
            return false;
        }
        action.accept(player);
        return true;
    }

    @Override
    public Inventory getInventory() {
        return inventory;
    }
}
