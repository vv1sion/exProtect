package github.io.vv1sion.exProtect.command;

import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import github.io.vv1sion.exProtect.model.Action;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Stream;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;

final class FilterSuggestions {

    private static final int MAX_SUGGESTIONS = 40;
    private static final List<String> KEYS = List.of("u:", "t:", "r:", "a:", "b:", "e:");

    private FilterSuggestions() {
    }

    static CompletableFuture<Suggestions> suggest(CommandContext<CommandSourceStack> context, SuggestionsBuilder builder) {
        var remaining = builder.getRemaining();
        var tokenStart = remaining.lastIndexOf(' ') + 1;
        var token = remaining.substring(tokenStart).toLowerCase(Locale.ROOT);
        var offset = builder.createOffset(builder.getStart() + tokenStart);
        candidates(token).stream()
            .filter(candidate -> candidate.toLowerCase(Locale.ROOT).startsWith(token))
            .limit(MAX_SUGGESTIONS)
            .forEach(offset::suggest);
        return offset.buildFuture();
    }

    private static List<String> candidates(String token) {
        var colon = token.indexOf(':');
        if (colon < 0) {
            return KEYS;
        }
        var prefix = token.substring(0, colon + 1);
        var values = switch (prefix) {
            case "u:" -> Bukkit.getOnlinePlayers().stream().map(Player::getName);
            case "t:" -> Stream.of("30m", "1h", "6h", "1d", "7d");
            case "r:" -> Stream.concat(Stream.of("5", "10", "25", "#world", "#global"),
                Bukkit.getWorlds().stream().map(world -> "#" + world.getName()));
            case "a:" -> Action.aliases().stream();
            case "b:" -> materials();
            case "e:" -> Stream.concat(Bukkit.getOnlinePlayers().stream().map(Player::getName), materials());
            default -> Stream.<String>empty();
        };
        return values.map(value -> prefix + value).toList();
    }

    private static Stream<String> materials() {
        return Arrays.stream(Material.values())
            .filter(material -> !material.isLegacy() && !material.isAir())
            .map(material -> material.getKey().getKey());
    }
}
