package github.io.vv1sion.exProtect.snapshot;

import io.papermc.paper.entity.EntitySerializationFlag;
import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;

public record EntityMeta(UUID id, byte[] data) {

    private static final int ID_BYTES = 16;

    @SuppressWarnings("deprecation")
    public static byte[] capture(Entity entity) {
        if (entity instanceof Player) {
            return null;
        }
        return encode(entity.getUniqueId(), Bukkit.getUnsafe().serializeEntity(entity, EntitySerializationFlag.FORCE, EntitySerializationFlag.MISC));
    }

    public static byte[] encode(UUID id, byte[] data) {
        return ByteBuffer.allocate(ID_BYTES + data.length)
            .putLong(id.getMostSignificantBits())
            .putLong(id.getLeastSignificantBits())
            .put(data)
            .array();
    }

    public static EntityMeta decode(byte[] bytes) {
        if (bytes == null || bytes.length <= ID_BYTES) {
            return null;
        }
        var buffer = ByteBuffer.wrap(bytes);
        var id = new UUID(buffer.getLong(), buffer.getLong());
        return new EntityMeta(id, Arrays.copyOfRange(bytes, ID_BYTES, bytes.length));
    }

    @SuppressWarnings("deprecation")
    public boolean spawn(World world) {
        if (Bukkit.getEntity(id) != null) {
            return false;
        }
        var entity = Bukkit.getUnsafe().deserializeEntity(data, world, true, false);
        if (!entity.spawnAt(entity.getLocation())) {
            return false;
        }
        if (entity instanceof LivingEntity living) {
            var maxHealth = living.getAttribute(Attribute.MAX_HEALTH);
            living.setHealth(maxHealth != null ? maxHealth.getValue() : 1);
            living.setFireTicks(0);
            living.setNoDamageTicks(20);
        }
        return true;
    }

    public boolean remove() {
        var entity = Bukkit.getEntity(id);
        if (entity == null || entity instanceof Player) {
            return false;
        }
        entity.remove();
        return true;
    }
}
