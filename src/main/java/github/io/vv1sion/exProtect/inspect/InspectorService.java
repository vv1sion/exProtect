package github.io.vv1sion.exProtect.inspect;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.bukkit.entity.Player;

public final class InspectorService {

    private static final long COOLDOWN_MILLIS = 250;

    private final Set<UUID> active = ConcurrentHashMap.newKeySet();
    private final Map<UUID, Long> lastUse = new ConcurrentHashMap<>();

    public boolean toggle(Player player) {
        if (active.remove(player.getUniqueId())) {
            return false;
        }
        active.add(player.getUniqueId());
        return true;
    }

    public boolean isActive(Player player) {
        return active.contains(player.getUniqueId());
    }

    public boolean tryUse(Player player) {
        var now = System.currentTimeMillis();
        var last = lastUse.put(player.getUniqueId(), now);
        return last == null || now - last >= COOLDOWN_MILLIS;
    }

    public void disable(Player player) {
        active.remove(player.getUniqueId());
        lastUse.remove(player.getUniqueId());
    }
}
