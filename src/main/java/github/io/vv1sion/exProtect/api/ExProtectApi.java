package github.io.vv1sion.exProtect.api;

import github.io.vv1sion.exProtect.ExProtect;
import github.io.vv1sion.exProtect.model.Action;
import github.io.vv1sion.exProtect.model.Actor;
import github.io.vv1sion.exProtect.model.LogEntry;
import github.io.vv1sion.exProtect.model.LookupFilter;
import github.io.vv1sion.exProtect.model.LookupPage;
import github.io.vv1sion.exProtect.model.PendingEntry;
import github.io.vv1sion.exProtect.platform.Tasks;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.logging.Level;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;

public final class ExProtectApi implements Consumer<List<PendingEntry>> {

    public static final int VERSION = 1;

    private record Subscription(Plugin owner, Consumer<List<PendingEntry>> listener) {
    }

    private final ExProtect plugin;
    private final List<Subscription> subscriptions = new CopyOnWriteArrayList<>();

    public ExProtectApi(ExProtect plugin) {
        this.plugin = plugin;
    }

    public int version() {
        return VERSION;
    }

    public CompletableFuture<LookupPage> lookup(LookupFilter filter, int page, int pageSize) {
        Objects.requireNonNull(filter, "filter");
        if (page < 0 || pageSize <= 0) {
            throw new IllegalArgumentException("page must be >= 0 and pageSize > 0");
        }
        return Tasks.async(plugin, () -> plugin.getRepository().page(filter, page, pageSize));
    }

    public CompletableFuture<List<LogEntry>> history(Location location, int limit) {
        return lookup(LookupFilter.at(location), 0, limit).thenApply(LookupPage::entries);
    }

    public boolean logPlacement(Actor actor, Block block, BlockData oldData, BlockData newData) {
        return log(block.getLocation(), () -> PendingEntry.block(actor, block, Action.PLACE, oldData, newData));
    }

    public boolean logRemoval(Actor actor, Block block, BlockData oldData) {
        return log(block.getLocation(), () -> PendingEntry.block(actor, block, Action.BREAK, oldData, Material.AIR.createBlockData()));
    }

    public boolean logContainer(Actor actor, Location location, ItemStack item, boolean added) {
        if (item == null || item.isEmpty()) {
            return false;
        }
        var action = added ? Action.CONTAINER_ADD : Action.CONTAINER_REMOVE;
        return log(location, () -> PendingEntry.item(actor, location, action, item.asOne(), item.getAmount(), null));
    }

    public void subscribe(Plugin owner, Consumer<List<PendingEntry>> listener) {
        subscriptions.add(new Subscription(Objects.requireNonNull(owner, "owner"), Objects.requireNonNull(listener, "listener")));
    }

    public void unsubscribe(Plugin owner) {
        subscriptions.removeIf(subscription -> subscription.owner().equals(owner));
    }

    @Override
    public void accept(List<PendingEntry> batch) {
        var view = List.copyOf(batch);
        for (var subscription : subscriptions) {
            if (!subscription.owner().isEnabled()) {
                subscriptions.remove(subscription);
                continue;
            }
            try {
                subscription.listener().accept(view);
            } catch (RuntimeException e) {
                plugin.getLogger().log(Level.WARNING, "Log listener of " + subscription.owner().getName() + " failed", e);
            }
        }
    }

    private boolean log(Location location, Supplier<PendingEntry> entry) {
        Objects.requireNonNull(location, "location");
        if (location.getWorld() == null || !plugin.getLoggingSettings().logs(location.getWorld())) {
            return false;
        }
        plugin.getLogWriter().log(entry.get());
        return true;
    }
}
