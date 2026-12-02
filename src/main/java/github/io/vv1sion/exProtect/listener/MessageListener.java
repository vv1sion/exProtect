package github.io.vv1sion.exProtect.listener;

import github.io.vv1sion.exProtect.ExProtect;
import github.io.vv1sion.exProtect.model.Action;
import github.io.vv1sion.exProtect.model.Actor;
import github.io.vv1sion.exProtect.model.PendingEntry;
import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;

public final class MessageListener implements Listener {

    private static final int MAX_LENGTH = 1024;

    private final ExProtect plugin;

    public MessageListener(ExProtect plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onChat(AsyncChatEvent event) {
        var player = event.getPlayer();
        var settings = plugin.getLoggingSettings();
        if (!settings.chat() || !settings.logs(player.getWorld())) {
            return;
        }
        var text = PlainTextComponentSerializer.plainText().serialize(event.originalMessage());
        plugin.getLogWriter().log(PendingEntry.message(Actor.of(player), player.getLocation(), Action.CHAT, truncate(text)));
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onCommand(PlayerCommandPreprocessEvent event) {
        var player = event.getPlayer();
        var settings = plugin.getLoggingSettings();
        if (!settings.commands() || !settings.logs(player.getWorld())) {
            return;
        }
        var message = event.getMessage();
        var space = message.indexOf(' ');
        var label = message.substring(1, space < 0 ? message.length() : space);
        if (settings.hidesCommand(label)) {
            return;
        }
        plugin.getLogWriter().log(PendingEntry.message(Actor.of(player), player.getLocation(), Action.COMMAND, truncate(message)));
    }

    private static String truncate(String text) {
        return text.length() <= MAX_LENGTH ? text : text.substring(0, MAX_LENGTH);
    }
}
