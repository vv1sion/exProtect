package github.io.vv1sion.exProtect.gui;

import github.io.vv1sion.exProtect.ExProtect;
import github.io.vv1sion.exProtect.model.LogEntry;
import github.io.vv1sion.exProtect.model.LookupFilter;
import github.io.vv1sion.exProtect.platform.PlatformAdapter;
import java.util.List;
import org.bukkit.Material;
import org.bukkit.entity.Player;

public final class ConfirmGui {

    private static final int ACCEPT_SLOT = 10;
    private static final int SUMMARY_SLOT = 12;
    private static final int PREVIEW_SLOT = 14;
    private static final int CANCEL_SLOT = 16;

    private ConfirmGui() {
    }

    public static void open(ExProtect plugin, Player viewer, boolean rollback, LookupFilter filter, List<LogEntry> changes) {
        if (PlatformAdapter.isBedrock(viewer)) {
            BedrockConfirmForm.send(plugin, viewer, rollback, filter, changes);
            return;
        }
        var language = plugin.getLanguage();
        var holder = new GuiHolder();
        var title = rollback ? language.component("gui.confirm.rollback-title") : language.component("gui.confirm.restore-title");
        var inventory = GuiSupport.create(holder, 27, title);
        GuiSupport.frame(inventory, true);
        var summary = GuiSupport.summary(filter, changes);
        inventory.setItem(SUMMARY_SLOT, GuiSupport.item(plugin, rollback ? Material.RECOVERY_COMPASS : Material.CLOCK, "gui.confirm.summary", summary));
        inventory.setItem(ACCEPT_SLOT, GuiSupport.item(plugin, Material.LIME_CONCRETE, "gui.confirm.accept", summary));
        inventory.setItem(PREVIEW_SLOT, GuiSupport.item(plugin, Material.ENDER_EYE, "gui.confirm.preview", summary));
        inventory.setItem(CANCEL_SLOT, GuiSupport.item(plugin, Material.RED_CONCRETE, "gui.confirm.cancel"));
        holder.onClick(ACCEPT_SLOT, player -> accept(plugin, player, rollback, changes));
        holder.onClick(PREVIEW_SLOT, player -> {
            player.closeInventory();
            plugin.getRollbackService().preview(player, filter, changes, rollback);
        });
        holder.onClick(CANCEL_SLOT, player -> cancel(plugin, player));
        GuiSupport.show(plugin, viewer, inventory);
    }

    static void accept(ExProtect plugin, Player player, boolean rollback, List<LogEntry> changes) {
        player.closeInventory();
        PlatformAdapter.play(player, plugin.getConfig().getString("sounds.confirm", ""), 1f, 1.2f);
        plugin.getRollbackService().apply(player, changes, rollback);
    }

    static void cancel(ExProtect plugin, Player player) {
        player.closeInventory();
        PlatformAdapter.play(player, plugin.getConfig().getString("sounds.cancel", ""), 1f, 0.8f);
        player.sendMessage(plugin.getLanguage().component("rollback.cancelled"));
    }
}
