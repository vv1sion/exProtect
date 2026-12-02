package github.io.vv1sion.exProtect.command;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.tree.LiteralCommandNode;
import github.io.vv1sion.exProtect.ExProtect;
import github.io.vv1sion.exProtect.platform.PlatformAdapter;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import org.bukkit.entity.Player;

public final class InspectCommand {

    private final ExProtect plugin;

    public InspectCommand(ExProtect plugin) {
        this.plugin = plugin;
    }

    public LiteralCommandNode<CommandSourceStack> node() {
        return Commands.literal("inspect")
            .requires(source -> source.getSender().hasPermission("exprotect.inspect"))
            .executes(this::toggle)
            .build();
    }

    private int toggle(CommandContext<CommandSourceStack> context) {
        var language = plugin.getLanguage();
        if (!(context.getSource().getSender() instanceof Player player)) {
            context.getSource().getSender().sendMessage(language.component("error.player-only"));
            return Command.SINGLE_SUCCESS;
        }
        var config = plugin.getConfig();
        if (plugin.getInspector().toggle(player)) {
            player.sendMessage(language.component("inspector.enabled"));
            PlatformAdapter.play(player, config.getString("sounds.inspector-on", ""), 1f, 1.4f);
        } else {
            player.sendMessage(language.component("inspector.disabled"));
            PlatformAdapter.play(player, config.getString("sounds.inspector-off", ""), 1f, 0.8f);
        }
        return Command.SINGLE_SUCCESS;
    }
}
