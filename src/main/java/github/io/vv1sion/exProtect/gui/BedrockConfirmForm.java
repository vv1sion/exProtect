package github.io.vv1sion.exProtect.gui;

import github.io.vv1sion.exProtect.ExProtect;
import github.io.vv1sion.exProtect.model.LogEntry;
import github.io.vv1sion.exProtect.model.LookupFilter;
import java.util.List;
import org.bukkit.entity.Player;
import org.geysermc.cumulus.form.ModalForm;

final class BedrockConfirmForm {

    private BedrockConfirmForm() {
    }

    static void send(ExProtect plugin, Player viewer, boolean rollback, LookupFilter filter, List<LogEntry> changes) {
        var language = plugin.getLanguage();
        var summary = GuiSupport.summary(filter, changes);
        var title = rollback ? language.component("gui.confirm.rollback-title") : language.component("gui.confirm.restore-title");
        var form = ModalForm.builder()
            .title(BedrockSupport.text(title))
            .content(BedrockSupport.text(language.componentList("gui.confirm.summary.lore", summary)))
            .button1(BedrockSupport.text(language.component("gui.confirm.accept.name", summary)))
            .button2(BedrockSupport.text(language.component("gui.confirm.cancel.name")))
            .validResultHandler(response -> BedrockSupport.onPlayerThread(plugin, viewer, response.clickedFirst()
                ? () -> ConfirmGui.accept(plugin, viewer, rollback, changes)
                : () -> ConfirmGui.cancel(plugin, viewer)))
            .build();
        BedrockSupport.send(plugin, viewer, form);
    }
}
