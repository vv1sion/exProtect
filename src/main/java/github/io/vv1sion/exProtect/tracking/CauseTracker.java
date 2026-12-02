package github.io.vv1sion.exProtect.tracking;

import github.io.vv1sion.exProtect.model.Actor;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;

public final class CauseTracker {

    public static final long PHYSICS_MILLIS = 5_000;
    public static final long FIRE_MILLIS = 180_000;
    public static final long LIQUID_MILLIS = 900_000;
    public static final long TNT_MILLIS = 60_000;
    private static final long FALLING_MILLIS = 60_000;
    private static final BlockFace[] FACES = {
        BlockFace.DOWN, BlockFace.UP, BlockFace.NORTH, BlockFace.SOUTH, BlockFace.WEST, BlockFace.EAST
    };

    private record Cause(Actor actor, long expires) {
    }

    private record Position(UUID world, int x, int y, int z) {

        static Position of(Block block) {
            return new Position(block.getWorld().getUID(), block.getX(), block.getY(), block.getZ());
        }
    }

    private final Map<Position, Cause> causes = new ConcurrentHashMap<>();
    private final Map<UUID, Cause> entities = new ConcurrentHashMap<>();

    public void mark(Block block, Actor actor, long millis) {
        causes.put(Position.of(block), new Cause(actor, System.currentTimeMillis() + millis));
    }

    public Actor at(Block block) {
        return valid(causes.get(Position.of(block)));
    }

    public Actor nearby(Block block) {
        var actor = at(block);
        if (actor != null) {
            return actor;
        }
        for (var face : FACES) {
            actor = at(block.getRelative(face));
            if (actor != null) {
                return actor;
            }
        }
        return null;
    }

    public void markEntity(UUID entity, Actor actor) {
        entities.put(entity, new Cause(actor, System.currentTimeMillis() + FALLING_MILLIS));
    }

    public Actor takeEntity(UUID entity) {
        return valid(entities.remove(entity));
    }

    public void cleanup() {
        var now = System.currentTimeMillis();
        causes.values().removeIf(cause -> cause.expires() < now);
        entities.values().removeIf(cause -> cause.expires() < now);
    }

    public void clear() {
        causes.clear();
        entities.clear();
    }

    private static Actor valid(Cause cause) {
        return cause != null && cause.expires() >= System.currentTimeMillis() ? cause.actor() : null;
    }
}
