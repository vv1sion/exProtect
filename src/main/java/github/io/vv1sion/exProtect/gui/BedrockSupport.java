package github.io.vv1sion.exProtect.gui;

import github.io.vv1sion.exProtect.ExProtect;
import github.io.vv1sion.exProtect.platform.FloodgateBridge;
import github.io.vv1sion.exProtect.platform.PlatformAdapter;
import java.util.List;
import java.util.stream.Collectors;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.entity.Player;
import org.geysermc.cumulus.form.Form;

final class BedrockSupport {

    private static final LegacyComponentSerializer LEGACY = LegacyComponentSerializer.legacySection();

    private BedrockSupport() {
    }

    static String text(Component component) {
        return LEGACY.serialize(component);
    }

    static String text(List<Component> components) {
        return components.stream().map(LEGACY::serialize).collect(Collectors.joining("\n"));
    }

    static void send(ExProtect plugin, Player viewer, Form form) {
        FloodgateBridge.send(viewer.getUniqueId(), form);
        PlatformAdapter.play(viewer, plugin.getConfig().getString("gui.open-sound", ""), 0.6f, 1.2f);
    }

    static void onPlayerThread(ExProtect plugin, Player viewer, Runnable action) {
        viewer.getScheduler().run(plugin, task -> {
            PlatformAdapter.play(viewer, plugin.getConfig().getString("gui.click-sound", ""), 0.8f, 1f);
            action.run();
        }, null);
    }
}
