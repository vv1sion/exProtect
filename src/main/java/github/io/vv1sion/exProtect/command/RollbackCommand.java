package github.io.vv1sion.exProtect.command;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.tree.LiteralCommandNode;
import github.io.vv1sion.exProtect.ExProtect;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;

public final class RollbackCommand {

    private final ExProtect plugin;
    private final boolean rollback;

    public RollbackCommand(ExProtect plugin, boolean rollback) {
        this.plugin = plugin;
        this.rollback = rollback;
    }

    public LiteralCommandNode<CommandSourceStack> node() {
        var name = rollback ? "rollback" : "restore";
        var permission = rollback ? "exprotect.rollback" : "exprotect.restore";
        return Commands.literal(name)
            .requires(source -> source.getSender().hasPermission(permission))
            .executes(context -> usage(context, name))
            .then(Commands.argument("filter", StringArgumentType.greedyString())
                .suggests(FilterSuggestions::suggest)
                .executes(context -> run(context, StringArgumentType.getString(context, "filter"))))
            .build();
    }

    private int usage(CommandContext<CommandSourceStack> context, String name) {
        context.getSource().getSender().sendMessage(plugin.getLanguage().component("rollback.usage", Placeholder.unparsed("command", name)));
        return Command.SINGLE_SUCCESS;
    }

    private int run(CommandContext<CommandSourceStack> context, String input) {
        var filter = CommandSupport.parse(plugin, context, input);
        if (filter == null) {
            return Command.SINGLE_SUCCESS;
        }
        var sender = context.getSource().getSender();
        if (filter.since() == 0) {
            return CommandSupport.error(plugin, sender, "error.time-required", input);
        }
        plugin.getRollbackService().prepare(sender, filter, rollback);
        return Command.SINGLE_SUCCESS;
    }
}
