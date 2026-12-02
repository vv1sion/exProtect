package github.io.vv1sion.exProtect.model;

import java.util.List;
import java.util.Set;
import org.bukkit.Location;

public record LookupFilter(
    String input,
    List<String> actors,
    List<String> excludedActors,
    long since,
    Area area,
    Set<Action> actions,
    List<String> targets,
    List<String> excludedTargets
) {

    public static LookupFilter at(Location location) {
        return new LookupFilter("", List.of(), List.of(), 0, Area.around(location, 0), Set.of(), List.of(), List.of());
    }

    public LookupFilter withArea(Area replacement) {
        return new LookupFilter(input, actors, excludedActors, since, replacement, actions, targets, excludedTargets);
    }
}
