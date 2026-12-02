package github.io.vv1sion.exProtect.worldedit;

import com.fastasyncworldedit.core.extent.processor.ProcessorScope;
import com.fastasyncworldedit.core.queue.IBatchProcessor;
import com.fastasyncworldedit.core.queue.IChunk;
import com.fastasyncworldedit.core.queue.IChunkGet;
import com.fastasyncworldedit.core.queue.IChunkSet;
import com.sk89q.jnbt.CompoundTag;
import com.sk89q.jnbt.DoubleTag;
import com.sk89q.jnbt.NBTOutputStream;
import com.sk89q.worldedit.bukkit.BukkitAdapter;
import com.sk89q.worldedit.extent.Extent;
import com.sk89q.worldedit.world.block.BlockState;
import com.sk89q.worldedit.world.block.BlockTypesCache;
import github.io.vv1sion.exProtect.model.Action;
import github.io.vv1sion.exProtect.model.Actor;
import github.io.vv1sion.exProtect.model.PendingEntry;
import github.io.vv1sion.exProtect.snapshot.EntityMeta;
import github.io.vv1sion.exProtect.storage.LogWriter;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.UUID;
import java.util.logging.Level;
import java.util.zip.GZIPOutputStream;
import java.util.logging.Logger;

final class FaweBatchLogger implements IBatchProcessor {

    private static final int SECTION_HEIGHT = 16;
    private static final int SECTION_BLOCKS = SECTION_HEIGHT * SECTION_HEIGHT * SECTION_HEIGHT;

    private final LogWriter writer;
    private final String world;
    private final Actor actor;
    private final CoverageReport coverage;
    private final Logger logger;

    FaweBatchLogger(LogWriter writer, String world, Actor actor, CoverageReport coverage, Logger logger) {
        this.logger = logger;
        this.writer = writer;
        this.world = world;
        this.actor = actor;
        this.coverage = coverage;
    }

    @Override
    public IChunkSet processSet(IChunk chunk, IChunkGet get, IChunkSet set) {
        var baseX = chunk.getX() << 4;
        var baseZ = chunk.getZ() << 4;
        var now = System.currentTimeMillis();
        var logged = 0;
        for (var layer = set.getMinSectionPosition(); layer <= set.getMaxSectionPosition(); layer++) {
            var blocks = set.loadIfPresent(layer);
            if (blocks == null) {
                continue;
            }
            var baseY = layer << 4;
            for (var index = 0; index < SECTION_BLOCKS; index++) {
                var ordinal = blocks[index];
                if (ordinal == BlockTypesCache.ReservedIDs.__RESERVED__) {
                    continue;
                }
                var localX = index & 15;
                var localZ = (index >> 4) & 15;
                var y = baseY + (index >> 8);
                var previous = get.getBlock(localX, y, localZ);
                var next = BlockState.getFromOrdinal(ordinal);
                if (previous.equalsFuzzy(next)) {
                    continue;
                }
                var oldData = BukkitAdapter.adapt(previous);
                var newData = BukkitAdapter.adapt(next);
                writer.log(new PendingEntry(now, actor, world, baseX + localX, y, baseZ + localZ,
                    newData.getMaterial().isAir() ? Action.BREAK : Action.PLACE,
                    oldData.getAsString(), newData.getAsString(), 0, null, TileNbt.meta(get.getTile(localX, y, localZ), logger)));
                logged++;
            }
        }
        if (logged == 0 && !set.tiles().isEmpty()) {
            coverage.blockData();
        }
        for (var entity : set.getEntities()) {
            if (!logEntity(entity, now)) {
                coverage.entity();
            }
        }
        return set;
    }

    private boolean logEntity(CompoundTag entity, long now) {
        var type = entity.getString("id");
        var uuid = entity.getIntArray("UUID");
        var position = entity.getList("Pos", DoubleTag.class);
        if (type.isEmpty() || uuid.length != 4 || position.size() != 3) {
            return false;
        }
        var data = new ByteArrayOutputStream();
        try (var output = new NBTOutputStream(new GZIPOutputStream(data))) {
            output.writeNamedTag("", entity);
        } catch (IOException e) {
            logger.log(Level.WARNING, "Failed to capture a spawned entity", e);
            return false;
        }
        var id = new UUID((long) uuid[0] << 32 | uuid[1] & 0xFFFFFFFFL, (long) uuid[2] << 32 | uuid[3] & 0xFFFFFFFFL);
        writer.log(new PendingEntry(now, actor, world,
            (int) Math.floor(position.get(0).getValue()), (int) Math.floor(position.get(1).getValue()), (int) Math.floor(position.get(2).getValue()),
            Action.ENTITY_PLACE, null, type, 0, null, EntityMeta.encode(id, data.toByteArray())));
        return true;
    }

    @Override
    public Extent construct(Extent child) {
        return child;
    }

    @Override
    public ProcessorScope getScope() {
        return ProcessorScope.READING_SET_BLOCKS;
    }
}
