package github.io.vv1sion.exProtect.snapshot;

import com.destroystokyo.paper.profile.ProfileProperty;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.block.Skull;

final class PlayerSkullProfiles implements SkullProfiles {

    @Override
    public boolean has(Skull skull) {
        return skull.getPlayerProfile() != null;
    }

    @Override
    public JsonObject write(Skull skull) {
        var profile = skull.getPlayerProfile();
        var json = new JsonObject();
        if (profile.getId() != null) {
            json.addProperty("id", profile.getId().toString());
        }
        if (profile.getName() != null && !profile.getName().isBlank()) {
            json.addProperty("name", profile.getName());
        }
        var properties = new JsonArray();
        for (var property : profile.getProperties()) {
            var entry = new JsonObject();
            entry.addProperty("name", property.getName());
            entry.addProperty("value", property.getValue());
            if (property.getSignature() != null) {
                entry.addProperty("signature", property.getSignature());
            }
            properties.add(entry);
        }
        json.add("properties", properties);
        return json;
    }

    @Override
    public void read(Skull skull, JsonObject json) {
        var id = json.has("id") ? UUID.fromString(json.get("id").getAsString()) : null;
        var name = json.has("name") ? json.get("name").getAsString() : null;
        var profile = Bukkit.createProfile(id == null && name == null ? UUID.randomUUID() : id, name);
        for (var element : json.getAsJsonArray("properties")) {
            var property = element.getAsJsonObject();
            profile.setProperty(new ProfileProperty(property.get("name").getAsString(), property.get("value").getAsString(),
                property.has("signature") ? property.get("signature").getAsString() : null));
        }
        skull.setPlayerProfile(profile);
    }
}
