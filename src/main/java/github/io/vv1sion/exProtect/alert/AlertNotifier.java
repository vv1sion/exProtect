package github.io.vv1sion.exProtect.alert;

import com.google.gson.JsonObject;
import github.io.vv1sion.exProtect.ExProtect;
import github.io.vv1sion.exProtect.platform.PlatformAdapter;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.logging.Level;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;

public final class AlertNotifier {

    private static final String PERMISSION = "exprotect.alerts";
    private static final Duration TIMEOUT = Duration.ofSeconds(10);

    private final ExProtect plugin;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(TIMEOUT).build();

    public AlertNotifier(ExProtect plugin) {
        this.plugin = plugin;
    }

    public void send(GriefAlert alert) {
        var language = plugin.getLanguage();
        var placeholders = placeholders(alert);
        var lookup = "/lookup u:" + alert.actor().name() + " t:30m";
        var message = language.component(alert.rule().languageKey(), placeholders)
            .hoverEvent(HoverEvent.showText(language.component("alerts.hover", placeholders)))
            .clickEvent(ClickEvent.runCommand(lookup));
        var sound = plugin.getConfig().getString("sounds.alert", "");
        for (var player : plugin.getServer().getOnlinePlayers()) {
            player.getScheduler().run(plugin, task -> {
                if (player.hasPermission(PERMISSION)) {
                    player.sendMessage(message);
                    PlatformAdapter.play(player, sound, 1f, 1f);
                }
            }, null);
        }
        plugin.getServer().getGlobalRegionScheduler().execute(plugin, () -> plugin.getServer().getConsoleSender().sendMessage(message));
        discord(PlainTextComponentSerializer.plainText().serialize(language.component("alerts.discord", placeholders)));
    }

    private static TagResolver placeholders(GriefAlert alert) {
        return TagResolver.resolver(
            Placeholder.unparsed("player", alert.actor().name()),
            Placeholder.unparsed("count", String.valueOf(alert.count())),
            Placeholder.unparsed("owners", String.join(", ", alert.owners())),
            Placeholder.unparsed("world", alert.world()),
            Placeholder.unparsed("x", String.valueOf(alert.x())),
            Placeholder.unparsed("y", String.valueOf(alert.y())),
            Placeholder.unparsed("z", String.valueOf(alert.z())));
    }

    private void discord(String text) {
        var url = plugin.getAlertSettings().discordWebhook();
        if (url.isEmpty()) {
            return;
        }
        URI uri;
        try {
            uri = URI.create(url);
        } catch (IllegalArgumentException e) {
            plugin.getLogger().warning("Invalid alerts.discord-webhook URL: " + e.getMessage());
            return;
        }
        if (!"https".equalsIgnoreCase(uri.getScheme())) {
            plugin.getLogger().warning("alerts.discord-webhook must be an https URL.");
            return;
        }
        var body = new JsonObject();
        body.addProperty("content", text);
        var request = HttpRequest.newBuilder(uri)
            .timeout(TIMEOUT)
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(body.toString()))
            .build();
        http.sendAsync(request, HttpResponse.BodyHandlers.discarding()).whenComplete((response, error) -> {
            if (error != null) {
                plugin.getLogger().log(Level.WARNING, "Failed to send grief alert to Discord", error);
            } else if (response.statusCode() >= 300) {
                plugin.getLogger().warning("Discord rejected the grief alert with HTTP " + response.statusCode());
            }
        });
    }
}
