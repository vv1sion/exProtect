package github.io.vv1sion.exProtect.worldedit;

import com.sk89q.worldedit.WorldEditException;
import org.bukkit.Bukkit;
import com.sk89q.worldedit.bukkit.BukkitAdapter;
import com.sk89q.worldedit.extent.AbstractDelegateExtent;
import com.sk89q.worldedit.entity.BaseEntity;
import com.sk89q.worldedit.entity.Entity;
import com.sk89q.worldedit.extent.Extent;
import com.sk89q.worldedit.math.BlockVector3;
import com.sk89q.worldedit.util.Location;
import com.sk89q.worldedit.world.block.BaseBlock;
import com.sk89q.worldedit.world.block.BlockStateHolder;
import github.io.vv1sion.exProtect.model.Action;
import github.io.vv1sion.exProtect.model.Actor;
import github.io.vv1sion.exProtect.model.PendingEntry;
import github.io.vv1sion.exProtect.snapshot.EntityMeta;
import github.io.vv1sion.exProtect.storage.LogWriter;
import java.util.logging.Logger;

final class LoggingExtent extends AbstractDelegateExtent {

    private final LogWriter writer;
    private final String world;
    private final Actor actor;
    private final CoverageReport coverage;
    private final Logger logger;

    LoggingExtent(Extent extent, LogWriter writer, String world, Actor actor, CoverageReport coverage, Logger logger) {
        super(extent);
        this.logger = logger;
        this.writer = writer;
        this.world = world;
        this.actor = actor;
        this.coverage = coverage;
    }

    @Override
    public <T extends BlockStateHolder<T>> boolean setBlock(BlockVector3 position, T block) throws WorldEditException {
        BaseBlock before = getExtent().getFullBlock(position);
        var previous = before.toImmutableState();
        var changed = super.setBlock(position, block);
        if (changed && previous.equalsFuzzy(block) && block instanceof BaseBlock base && base.hasNbtData()) {
            coverage.blockData();
        }
        if (changed && !previous.equalsFuzzy(block)) {
            var oldData = BukkitAdapter.adapt(previous);
            var newData = BukkitAdapter.adapt(block.toImmutableState());
            var action = newData.getMaterial().isAir() ? Action.BREAK : Action.PLACE;
            writer.log(new PendingEntry(System.currentTimeMillis(), actor, world,
                position.x(), position.y(), position.z(), action,
                oldData.getAsString(), newData.getAsString(), 0, null, before.hasNbtData() ? TileNbt.meta(before.getNbtData(), logger) : null));
        }
        return changed;
    }

    @Override
    public Entity createEntity(Location location, BaseEntity entity) {
        var known = nearby(location, entity).stream().map(org.bukkit.entity.Entity::getUniqueId).collect(java.util.stream.Collectors.toSet());
        var created = super.createEntity(location, entity);
        if (created == null) {
            return null;
        }
        var spawned = nearby(location, entity).stream()
            .filter(candidate -> !known.contains(candidate.getUniqueId()))
            .findFirst()
            .orElse(null);
        if (spawned == null) {
            coverage.entity();
            return created;
        }
        writer.log(PendingEntry.entity(actor, spawned.getLocation(), Action.ENTITY_PLACE,
            spawned.getType().getKey().toString(), EntityMeta.capture(spawned)));
        return created;
    }

    private java.util.Collection<org.bukkit.entity.Entity> nearby(Location location, BaseEntity entity) {
        var bukkitWorld = Bukkit.getWorld(world);
        if (bukkitWorld == null || entity.getType() == null) {
            return java.util.List.of();
        }
        var type = entity.getType().id();
        var center = new org.bukkit.Location(bukkitWorld, location.getX(), location.getY(), location.getZ());
        return bukkitWorld.getNearbyEntities(center, 1, 1, 1, candidate -> candidate.getType().getKey().toString().equals(type));
    }
}
