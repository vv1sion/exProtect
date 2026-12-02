package github.io.vv1sion.exProtect.text;

import java.util.Map;
import java.util.regex.Pattern;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;

public final class TextParser {

    private static final MiniMessage MM = MiniMessage.miniMessage();
    private static final Pattern LEGACY = Pattern.compile("[&§]([0-9a-fk-orA-FK-OR])");

    private static final Map<Character, String> TAGS = Map.ofEntries(
        Map.entry('0', "black"),         Map.entry('1', "dark_blue"),
        Map.entry('2', "dark_green"),    Map.entry('3', "dark_aqua"),
        Map.entry('4', "dark_red"),      Map.entry('5', "dark_purple"),
        Map.entry('6', "gold"),          Map.entry('7', "gray"),
        Map.entry('8', "dark_gray"),     Map.entry('9', "blue"),
        Map.entry('a', "green"),         Map.entry('b', "aqua"),
        Map.entry('c', "red"),           Map.entry('d', "light_purple"),
        Map.entry('e', "yellow"),        Map.entry('f', "white"),
        Map.entry('k', "obfuscated"),    Map.entry('l', "bold"),
        Map.entry('m', "strikethrough"), Map.entry('n', "underlined"),
        Map.entry('o', "italic"),        Map.entry('r', "reset")
    );

    private TextParser() {
    }

    public static String normalize(String input) {
        return LEGACY.matcher(input).replaceAll(m -> {
            String tag = TAGS.get(Character.toLowerCase(m.group(1).charAt(0)));
            return tag == null ? m.group() : "<" + tag + ">";
        });
    }

    public static Component parse(String normalized, TagResolver... placeholders) {
        return MM.deserialize(normalized, placeholders)
            .decorationIfAbsent(TextDecoration.ITALIC, TextDecoration.State.FALSE);
    }
}
