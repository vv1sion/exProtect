package github.io.vv1sion.exProtect.command;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.tree.LiteralCommandNode;
import github.io.vv1sion.exProtect.ExProtect;
import github.io.vv1sion.exProtect.gui.LookupGui;
import github.io.vv1sion.exProtect.model.LookupFilter;
import github.io.vv1sion.exProtect.platform.Tasks;
import github.io.vv1sion.exProtect.text.EntryText;
import github.io.vv1sion.exProtect.text.RadiusHints;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import java.util.logging.Level;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

public final class LookupCommand {

    private static final int CONSOLE_LINES = 20;

    private final ExProtect plugin;

    public LookupCommand(ExProtect plugin) {
        this.plugin = plugin;
    }

    public LiteralCommandNode<CommandSourceStack> node() {
        return Commands.literal("lookup")
            .requires(source -> source.getSender().hasPermission("exprotect.lookup"))
            .executes(context -> run(context, ""))
            .then(Commands.argument("filter", StringArgumentType.greedyString())
                .suggests(FilterSuggestions::suggest)
                .executes(context -> run(context, StringArgumentType.getString(context, "filter"))))
            .build();
    }

    private int run(CommandContext<CommandSourceStack> context, String input) {
        var filter = CommandSupport.parse(plugin, context, input);
        if (filter == null) {
            return Command.SINGLE_SUCCESS;
        }
        var sender = context.getSource().getSender();
        if (sender instanceof Player player) {
            LookupGui.open(plugin, player, filter, plugin.getLanguage().component("gui.lookup.title"), 0);
        } else {
            print(sender, filter);
        }
        return Command.SINGLE_SUCCESS;
    }

    private void print(CommandSender sender, LookupFilter filter) {
        Tasks.async(plugin, () -> {
            var page = plugin.getRepository().page(filter, 0, CONSOLE_LINES);
            return new LookupGui.Result(page, page.entries().isEmpty() ? LookupGui.widen(plugin, filter) : null);
        }).whenComplete((result, error) -> Tasks.on(plugin, sender, () -> {
                var language = plugin.getLanguage();
                if (error != null) {
                    plugin.getLogger().log(Level.SEVERE, "Lookup query failed", error);
                    sender.sendMessage(language.component("error.query-failed"));
                    return;
                }
                var page = result.page();
                if (page.entries().isEmpty() && result.widen() != null) {
                    sender.sendMessage(language.component("lookup.nothing-nearby", RadiusHints.placeholders(result.widen()),
                        Placeholder.unparsed("command", "/lookup " + result.widen().apply(filter.input()))));
                    return;
                }
                if (page.entries().isEmpty()) {
                    sender.sendMessage(language.component("lookup.empty"));
                    return;
                }
                sender.sendMessage(language.component("lookup.header",
                    Placeholder.unparsed("shown", String.valueOf(page.entries().size())),
                    Placeholder.unparsed("total", LookupGui.total(page))));
                for (var entry : page.entries()) {
                    sender.sendMessage(language.component("lookup.line", TagResolver.resolver(
                        EntryText.position(entry),
                        Placeholder.component("entry", EntryText.title(language, entry)))));
                }
            }));
    }
}
