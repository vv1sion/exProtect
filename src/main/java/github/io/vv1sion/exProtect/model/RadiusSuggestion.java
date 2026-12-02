package github.io.vv1sion.exProtect.model;

import java.util.ArrayList;
import java.util.Locale;

public record RadiusSuggestion(int radius, int distance, Area area, String token) {

    private static final int STEP = 5;

    public static RadiusSuggestion of(Area current, int x, int y, int z, int maxRadius) {
        var distance = Math.max(Math.abs(x - current.x()), Math.max(Math.abs(y - current.y()), Math.abs(z - current.z())));
        if (distance > maxRadius) {
            return new RadiusSuggestion(current.radius(), distance, Area.wholeWorld(current.world()), "r:#" + current.world());
        }
        var radius = Math.min(maxRadius, (distance + STEP - 1) / STEP * STEP);
        return new RadiusSuggestion(current.radius(), distance,
            new Area(current.world(), current.x(), current.y(), current.z(), radius), "r:" + radius);
    }

    public String apply(String input) {
        var tokens = new ArrayList<String>();
        for (var token : input.trim().split("\\s+")) {
            var lower = token.toLowerCase(Locale.ROOT);
            if (!token.isEmpty() && !lower.startsWith("r:") && !lower.startsWith("radius:")) {
                tokens.add(token);
            }
        }
        tokens.add(token);
        return String.join(" ", tokens);
    }

    public LookupFilter apply(LookupFilter filter) {
        return new LookupFilter(apply(filter.input()), filter.actors(), filter.excludedActors(), filter.since(), area,
            filter.actions(), filter.targets(), filter.excludedTargets());
    }
}
