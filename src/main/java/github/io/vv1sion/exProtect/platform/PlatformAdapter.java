package github.io.vv1sion.exProtect.platform;

import org.bukkit.SoundCategory;
import org.bukkit.entity.Player;

public final class PlatformAdapter {

    private static boolean floodgateAvailable;

    private PlatformAdapter() {
    }

    public static void setFloodgateAvailable(boolean available) {
        floodgateAvailable = available;
    }

    public static boolean isBedrock(Player player) {
        return floodgateAvailable && FloodgateBridge.isBedrock(player.getUniqueId());
    }

    public static void play(Player player, String sound, float volume, float pitch) {
        if (sound == null || sound.isBlank()) {
            return;
        }
        player.playSound(player.getLocation(), sound, SoundCategory.MASTER, volume, pitch);
    }
}
