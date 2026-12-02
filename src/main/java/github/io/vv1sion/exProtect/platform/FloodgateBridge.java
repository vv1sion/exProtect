package github.io.vv1sion.exProtect.platform;

import java.util.UUID;
import org.geysermc.cumulus.form.Form;
import org.geysermc.floodgate.api.FloodgateApi;

public final class FloodgateBridge {

    private FloodgateBridge() {
    }

    static boolean isBedrock(UUID id) {
        return FloodgateApi.getInstance().isFloodgatePlayer(id);
    }

    public static void send(UUID id, Form form) {
        FloodgateApi.getInstance().sendForm(id, form);
    }
}
