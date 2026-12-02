package github.io.vv1sion.exProtect.snapshot;

import com.destroystokyo.paper.profile.ProfileProperty;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import io.papermc.paper.datacomponent.item.ResolvableProfile;
import java.util.UUID;
import org.bukkit.block.Skull;

final class ResolvableSkullProfiles implements SkullProfiles {

    @Override
    public boolean has(Skull skull) {
        return skull.getProfile() != null;
    }

    @Override
    public JsonObject write(Skull skull) {
        var profile = skull.getProfile();
        var json = new JsonObject();
        if (profile.uuid() != null) {
            json.addProperty("id", profile.uuid().toString());
        }
        if (profile.name() != null) {
            json.addProperty("name", profile.name());
        }
        var properties = new JsonArray();
        for (var property : profile.properties()) {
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
        var profile = ResolvableProfile.resolvableProfile().uuid(id).name(name);
        for (var element : json.getAsJsonArray("properties")) {
            var property = element.getAsJsonObject();
            profile.addProperty(new ProfileProperty(property.get("name").getAsString(), property.get("value").getAsString(),
                property.has("signature") ? property.get("signature").getAsString() : null));
        }
        skull.setProfile(profile.build());
    }
}
