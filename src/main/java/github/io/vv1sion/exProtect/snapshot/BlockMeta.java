package github.io.vv1sion.exProtect.snapshot;

import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import java.nio.charset.StandardCharsets;

public record BlockMeta(JsonObject before, JsonObject after) {

    private static final BlockMeta EMPTY = new BlockMeta(null, null);

    public static byte[] encode(JsonObject before, JsonObject after) {
        if (before == null && after == null) {
            return null;
        }
        var json = new JsonObject();
        if (before != null) {
            json.add("old", before);
        }
        if (after != null) {
            json.add("new", after);
        }
        return json.toString().getBytes(StandardCharsets.UTF_8);
    }

    public static BlockMeta decode(byte[] bytes) {
        if (bytes == null) {
            return EMPTY;
        }
        try {
            var json = JsonParser.parseString(new String(bytes, StandardCharsets.UTF_8)).getAsJsonObject();
            return new BlockMeta(
                json.has("old") ? json.getAsJsonObject("old") : null,
                json.has("new") ? json.getAsJsonObject("new") : null);
        } catch (JsonParseException | IllegalStateException e) {
            return EMPTY;
        }
    }

    public JsonObject state(boolean rollback) {
        return rollback ? before : after;
    }
}
