package github.io.vv1sion.exProtect.snapshot;

import com.google.gson.JsonObject;
import org.bukkit.block.Skull;

interface SkullProfiles {

    String RESOLVABLE_IMPLEMENTATION = "github.io.vv1sion.exProtect.snapshot.ResolvableSkullProfiles";

    static SkullProfiles detect() {
        try {
            Skull.class.getMethod("getProfile");
        } catch (NoSuchMethodException e) {
            return new PlayerSkullProfiles();
        }
        try {
            var constructor = Class.forName(RESOLVABLE_IMPLEMENTATION).getDeclaredConstructor();
            constructor.setAccessible(true);
            return (SkullProfiles) constructor.newInstance();
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Skull profile implementation " + RESOLVABLE_IMPLEMENTATION + " is unavailable", e);
        }
    }

    boolean has(Skull skull);

    JsonObject write(Skull skull);

    void read(Skull skull, JsonObject json);
}
