package github.io.vv1sion.exProtect.worldedit;

import com.sk89q.worldedit.EditSession;
import com.sk89q.worldedit.WorldEdit;
import com.sk89q.worldedit.bukkit.BukkitAdapter;
import com.sk89q.worldedit.event.extent.EditSessionEvent;
import com.sk89q.worldedit.util.eventbus.Subscribe;
import github.io.vv1sion.exProtect.ExProtect;
import github.io.vv1sion.exProtect.model.Actor;

public final class WorldEditLogger {

    private static final String SOURCE = "worldedit";

    private final ExProtect plugin;
    private final CoverageReport coverage;
    private final boolean fawe;

    public WorldEditLogger(ExProtect plugin) {
        this.plugin = plugin;
        this.fawe = plugin.getServer().getPluginManager().isPluginEnabled("FastAsyncWorldEdit");
        this.coverage = new CoverageReport(plugin.getLogger());
    }

    public void register() {
        WorldEdit.getInstance().getEventBus().register(this);
    }

    public void unregister() {
        WorldEdit.getInstance().getEventBus().unregister(this);
    }

    @Subscribe
    public void onEditSession(EditSessionEvent event) {
        if (event.getStage() != EditSession.Stage.BEFORE_CHANGE || event.getWorld() == null) {
            return;
        }
        var settings = plugin.getLoggingSettings();
        if (!settings.worldEdit()) {
            return;
        }
        var world = BukkitAdapter.adapt(event.getWorld());
        if (world == null || !settings.logs(world)) {
            return;
        }
        var actor = actor(event);
        if (fawe && FaweAttachment.attach(event.getExtent(), plugin.getLogWriter(), world.getName(), actor, coverage, plugin.getLogger())) {
            return;
        }
        event.setExtent(new LoggingExtent(event.getExtent(), plugin.getLogWriter(), world.getName(), actor, coverage, plugin.getLogger()));
    }

    private static Actor actor(EditSessionEvent event) {
        var actor = event.getActor();
        if (actor != null && actor.isPlayer()) {
            return new Actor(actor.getUniqueId().toString(), actor.getName());
        }
        return Actor.source(SOURCE);
    }
}
