package github.io.vv1sion.exProtect;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class ResourceKeysTest {

    private static final Path SOURCES = Path.of("src/main/java");
    private static final Path RESOURCES = Path.of("src/main/resources");
    private static final Pattern LANGUAGE_KEY = Pattern.compile(
        "(?:(?<!Placeholder\\.)component\\(|componentList\\(|LookupException\\(|error\\(plugin, \\w+, )\\s*\"([^\"]+)\"");
    private static final Pattern CONFIG_KEY = Pattern.compile("getConfig\\(\\)\\s*\\.get(?:String|StringList|Int|Long|Double|Boolean)\\(\\s*\"([^\"]+)\"");

    private static String allSources;
    private static YamlConfiguration language;
    private static YamlConfiguration config;

    @BeforeAll
    static void load() throws IOException {
        StringBuilder builder = new StringBuilder();
        try (Stream<Path> files = Files.walk(SOURCES)) {
            for (Path file : files.filter(path -> path.toString().endsWith(".java")).toList()) {
                builder.append(Files.readString(file, StandardCharsets.UTF_8)).append('\n');
            }
        }
        allSources = builder.toString();
        language = read("language.yml");
        config = read("config.yml");
    }

    @Test
    void everyLanguageKeyUsedInCodeExists() {
        List<String> missing = missingKeys(LANGUAGE_KEY, language);

        assertTrue(missing.isEmpty(), "Missing in language.yml: " + missing);
    }

    @Test
    void everyConfigKeyUsedInCodeExists() {
        List<String> missing = missingKeys(CONFIG_KEY, config);

        assertTrue(missing.isEmpty(), "Missing in config.yml: " + missing);
    }

    private static List<String> missingKeys(Pattern pattern, YamlConfiguration yaml) {
        List<String> missing = new ArrayList<>();
        Matcher matcher = pattern.matcher(allSources);
        while (matcher.find()) {
            String key = matcher.group(1);
            if (!yaml.contains(key) && !missing.contains(key)) {
                missing.add(key);
            }
        }
        return missing;
    }

    private static YamlConfiguration read(String name) throws IOException {
        try (Reader reader = Files.newBufferedReader(RESOURCES.resolve(name), StandardCharsets.UTF_8)) {
            return YamlConfiguration.loadConfiguration(reader);
        }
    }
}
