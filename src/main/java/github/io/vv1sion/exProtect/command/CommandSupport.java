package github.io.vv1sion.exProtect.command;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.context.CommandContext;
import github.io.vv1sion.exProtect.ExProtect;
import github.io.vv1sion.exProtect.model.LookupFilter;
import github.io.vv1sion.exProtect.platform.PlatformAdapter;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Location;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;

final class CommandSupport {

    private CommandSupport() {
    }

    static LookupFilter parse(ExProtect plugin, CommandContext<CommandSourceStack> context, String input) {
        var config = plugin.getConfig();
        try {
            return LookupParser.parse(input, origin(context),
                config.getInt("lookup.default-radius", 10), config.getInt("lookup.max-radius", 100));
        } catch (LookupException e) {
            error(plugin, context.getSource().getSender(), e.key(), e.value());
            return null;
        }
    }

    static int error(ExProtect plugin, CommandSender sender, String key, String value) {
        sender.sendMessage(plugin.getLanguage().component(key, Placeholder.unparsed("value", value)));
        if (sender instanceof Player player) {
            PlatformAdapter.play(player, plugin.getConfig().getString("sounds.error", ""), 1f, 1f);
        }
        return Command.SINGLE_SUCCESS;
    }

    private static Location origin(CommandContext<CommandSourceStack> context) {
        return context.getSource().getExecutor() instanceof Entity entity ? entity.getLocation() : null;
    }
}
