package github.io.vv1sion.exProtect.gui;

import github.io.vv1sion.exProtect.ExProtect;
import github.io.vv1sion.exProtect.model.LookupFilter;
import github.io.vv1sion.exProtect.text.EntryText;
import github.io.vv1sion.exProtect.text.RadiusHints;
import java.util.ArrayList;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;
import org.geysermc.cumulus.form.SimpleForm;

final class BedrockLookupForm {

    private BedrockLookupForm() {
    }

    static void send(ExProtect plugin, Player viewer, LookupFilter filter, Component title, LookupGui.Result result) {
        var page = result.page();
        var widen = result.widen();
        var language = plugin.getLanguage();
        var info = LookupGui.info(filter, page);
        var content = BedrockSupport.text(language.componentList("gui.lookup.info.lore", info));
        if (page.entries().isEmpty() && widen != null) {
            content += "\n\n" + BedrockSupport.text(language.componentList("gui.lookup.nearby.lore", RadiusHints.placeholders(widen)));
        } else if (page.entries().isEmpty()) {
            content += "\n\n" + BedrockSupport.text(language.component("gui.lookup.empty.name"));
        }
        var form = SimpleForm.builder().title(BedrockSupport.text(title)).content(content);
        var actions = new ArrayList<Runnable>();
        if (page.entries().isEmpty() && widen != null) {
            form.button(BedrockSupport.text(language.component("gui.lookup.nearby.name", RadiusHints.placeholders(widen))));
            actions.add(() -> LookupGui.open(plugin, viewer, widen.apply(filter), title, 0));
        }
        var teleport = viewer.hasPermission("exprotect.teleport");
        for (var entry : page.entries()) {
            var details = EntryText.details(language, entry, false);
            form.button(BedrockSupport.text(EntryText.title(language, entry)) + "\n" + BedrockSupport.text(details.getFirst()));
            actions.add(teleport
                ? () -> LookupGui.teleport(plugin, viewer, entry)
                : () -> LookupGui.open(plugin, viewer, filter, title, page.page()));
        }
        if (page.hasPrevious()) {
            form.button(BedrockSupport.text(language.component("gui.lookup.previous.name", info)));
            actions.add(() -> LookupGui.open(plugin, viewer, filter, title, page.page() - 1));
        }
        if (page.hasNext()) {
            form.button(BedrockSupport.text(language.component("gui.lookup.next.name", info)));
            actions.add(() -> LookupGui.open(plugin, viewer, filter, title, page.page() + 1));
        }
        form.button(BedrockSupport.text(language.component("gui.close.name")));
        actions.add(() -> { });
        form.validResultHandler(response -> BedrockSupport.onPlayerThread(plugin, viewer, actions.get(response.clickedButtonId())));
        BedrockSupport.send(plugin, viewer, form.build());
    }
}
