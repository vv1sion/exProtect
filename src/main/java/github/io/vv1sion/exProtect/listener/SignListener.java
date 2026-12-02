package github.io.vv1sion.exProtect.listener;

import github.io.vv1sion.exProtect.ExProtect;
import github.io.vv1sion.exProtect.model.Action;
import github.io.vv1sion.exProtect.model.Actor;
import github.io.vv1sion.exProtect.model.PendingEntry;
import github.io.vv1sion.exProtect.snapshot.BlockMeta;
import github.io.vv1sion.exProtect.snapshot.TileSnapshot;
import org.bukkit.block.Sign;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.SignChangeEvent;

public final class SignListener implements Listener {

    private final ExProtect plugin;

    public SignListener(ExProtect plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onSignChange(SignChangeEvent event) {
        var block = event.getBlock();
        var settings = plugin.getLoggingSettings();
        if (!settings.signs() || !settings.logs(block.getWorld()) || !(block.getState() instanceof Sign sign)) {
            return;
        }
        var before = TileSnapshot.capture(sign);
        var after = TileSnapshot.signWith(sign, event.getSide(), event.lines());
        var data = block.getBlockData();
        plugin.getLogWriter().log(PendingEntry.block(Actor.of(event.getPlayer()), block, Action.SIGN, data, data, BlockMeta.encode(before, after)));
    }
}
