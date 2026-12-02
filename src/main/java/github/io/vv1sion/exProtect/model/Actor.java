package github.io.vv1sion.exProtect.model;

import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.TNTPrimed;

public record Actor(String ref, String name) {

    public static Actor of(Player player) {
        return new Actor(player.getUniqueId().toString(), player.getName());
    }

    public static Actor source(String type) {
        var name = "#" + type;
        return new Actor(name, name);
    }

    public static Actor of(Entity entity) {
        if (entity instanceof Player player) {
            return of(player);
        }
        return source(entity.getType().getKey().getKey());
    }

    public static Actor responsible(Entity entity) {
        if (entity instanceof Projectile projectile && projectile.getShooter() instanceof Player shooter) {
            return of(shooter);
        }
        if (entity instanceof TNTPrimed tnt && tnt.getSource() instanceof Player igniter) {
            return of(igniter);
        }
        return of(entity);
    }

    public boolean isPlayer() {
        return !ref.startsWith("#");
    }
}
