package github.io.vv1sion.exProtect.command;

import github.io.vv1sion.exProtect.model.Action;
import github.io.vv1sion.exProtect.model.Area;
import github.io.vv1sion.exProtect.model.LookupFilter;
import github.io.vv1sion.exProtect.text.TimeFormat;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.EntityType;

public final class LookupParser {

    private LookupParser() {
    }

    public static LookupFilter parse(String input, Location origin, int defaultRadius, int maxRadius) throws LookupException {
        var trimmed = input.trim();
        var actors = new ArrayList<String>();
        var excludedActors = new ArrayList<String>();
        var actions = EnumSet.noneOf(Action.class);
        var targets = new ArrayList<String>();
        var excludedTargets = new ArrayList<String>();
        var since = 0L;
        Area area = null;
        var radiusGiven = false;
        for (var token : trimmed.split("\\s+")) {
            if (token.isEmpty()) {
                continue;
            }
            var colon = token.indexOf(':');
            if (colon <= 0 || colon == token.length() - 1) {
                throw new LookupException("error.unknown-param", token);
            }
            var value = token.substring(colon + 1);
            switch (token.substring(0, colon).toLowerCase(Locale.ROOT)) {
                case "u", "user" -> actors.addAll(split(value));
                case "t", "time" -> since = System.currentTimeMillis()
                    - TimeFormat.parseMillis(value).orElseThrow(() -> new LookupException("error.invalid-time", value));
                case "r", "radius" -> {
                    area = area(value, origin, maxRadius);
                    radiusGiven = true;
                }
                case "a", "action" -> {
                    for (var alias : split(value)) {
                        var matched = Action.byAlias(alias);
                        if (matched == null) {
                            throw new LookupException("error.invalid-action", alias);
                        }
                        actions.addAll(matched);
                    }
                }
                case "b", "block" -> {
                    for (var name : split(value)) {
                        var target = target(name);
                        if (target == null) {
                            throw new LookupException("error.invalid-block", name);
                        }
                        targets.add(target);
                    }
                }
                case "e", "exclude" -> {
                    for (var name : split(value)) {
                        var target = name.startsWith("#") ? null : target(name);
                        if (target != null) {
                            excludedTargets.add(target);
                        } else {
                            excludedActors.add(name);
                        }
                    }
                }
                default -> throw new LookupException("error.unknown-param", token);
            }
        }
        if (!radiusGiven && origin != null && actors.isEmpty()) {
            area = Area.around(origin, defaultRadius);
        }
        return new LookupFilter(trimmed, List.copyOf(actors), List.copyOf(excludedActors), since, area, Set.copyOf(actions),
            List.copyOf(targets), List.copyOf(excludedTargets));
    }

    private static String target(String name) {
        var material = Material.matchMaterial(name);
        if (material != null) {
            return material.getKey().toString();
        }
        var key = NamespacedKey.fromString(name.toLowerCase(Locale.ROOT));
        if (key == null) {
            return null;
        }
        for (var type : EntityType.values()) {
            if (type != EntityType.UNKNOWN && type.getKey().equals(key)) {
                return key.toString();
            }
        }
        return null;
    }

    private static Area area(String value, Location origin, int maxRadius) throws LookupException {
        if (value.equalsIgnoreCase("#global")) {
            return null;
        }
        if (value.startsWith("#") && !value.equalsIgnoreCase("#world")) {
            return Area.wholeWorld(value.substring(1));
        }
        if (origin == null) {
            throw new LookupException("error.console-radius", value);
        }
        if (value.equalsIgnoreCase("#world")) {
            return Area.wholeWorld(origin);
        }
        int radius;
        try {
            radius = Integer.parseInt(value);
        } catch (NumberFormatException e) {
            throw new LookupException("error.invalid-radius", value);
        }
        if (radius < 0) {
            throw new LookupException("error.invalid-radius", value);
        }
        if (radius > maxRadius) {
            throw new LookupException("error.radius-too-large", String.valueOf(maxRadius));
        }
        return Area.around(origin, radius);
    }

    private static List<String> split(String value) {
        return List.of(value.split(","));
    }
}
