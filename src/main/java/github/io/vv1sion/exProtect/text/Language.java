package github.io.vv1sion.exProtect.text;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import github.io.vv1sion.exProtect.ExProtect;
import github.io.vv1sion.exProtect.config.ConfigUpdater;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

public final class Language {

    private final ExProtect plugin;
    private final Map<String, String> templates = new HashMap<>();
    private final Map<String, List<String>> templateLists = new HashMap<>();
    private Component prefix = Component.empty();

    public Language(ExProtect plugin) {
        this.plugin = plugin;
        reload();
    }

    public void reload() {
        File file = new File(plugin.getDataFolder(), "language.yml");
        if (!file.exists()) {
            plugin.saveResource("language.yml", false);
        } else {
            ConfigUpdater.update(plugin, "language.yml");
        }

        templates.clear();
        templateLists.clear();
        flatten("", YamlConfiguration.loadConfiguration(file));

        String rawPrefix = templates.get("prefix");
        prefix = rawPrefix != null ? TextParser.parse(rawPrefix) : Component.empty();
    }

    private void flatten(String path, ConfigurationSection section) {
        for (String key : section.getKeys(false)) {
            String full = path.isEmpty() ? key : path + "." + key;
            if (section.isConfigurationSection(key)) {
                flatten(full, section.getConfigurationSection(key));
            } else if (section.isList(key)) {
                List<String> normalized = new ArrayList<>();
                for (String line : section.getStringList(key)) {
                    normalized.add(TextParser.normalize(line));
                }
                templateLists.put(full, normalized);
            } else {
                templates.put(full, TextParser.normalize(section.getString(key, "")));
            }
        }
    }

    public Component component(String key, TagResolver... placeholders) {
        String template = templates.get(key);
        if (template == null) {
            plugin.getLogger().warning("Missing language key: " + key);
            return TextParser.parse(TextParser.normalize("&cmissing key: " + key));
        }
        return TextParser.parse(template, withPrefix(placeholders));
    }

    public List<Component> componentList(String key, TagResolver... placeholders) {
        List<String> lines = templateLists.get(key);
        if (lines == null) {
            plugin.getLogger().warning("Missing language key: " + key);
            return List.of(TextParser.parse(TextParser.normalize("&cmissing key: " + key)));
        }
        TagResolver resolver = withPrefix(placeholders);
        List<Component> result = new ArrayList<>(lines.size());
        for (String line : lines) {
            result.add(TextParser.parse(line, resolver));
        }
        return result;
    }

    private TagResolver withPrefix(TagResolver[] placeholders) {
        TagResolver[] all = Arrays.copyOf(placeholders, placeholders.length + 1);
        all[placeholders.length] = Placeholder.component("prefix", prefix);
        return TagResolver.resolver(all);
    }
}
