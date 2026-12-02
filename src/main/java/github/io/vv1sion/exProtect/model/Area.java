package github.io.vv1sion.exProtect.model;

import org.bukkit.Location;

public record Area(String world, int x, int y, int z, int radius) {

    public static Area around(Location location, int radius) {
        return new Area(location.getWorld().getName(), location.getBlockX(), location.getBlockY(), location.getBlockZ(), radius);
    }

    public static Area wholeWorld(Location location) {
        return around(location, -1);
    }

    public static Area wholeWorld(String world) {
        return new Area(world, 0, 0, 0, -1);
    }

    public boolean wholeWorld() {
        return radius < 0;
    }
}
