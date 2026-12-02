package github.io.vv1sion.exProtect.worldedit;

import com.google.gson.JsonObject;
import com.sk89q.jnbt.CompoundTag;
import com.sk89q.jnbt.NBTInputStream;
import com.sk89q.jnbt.NBTOutputStream;
import com.sk89q.worldedit.WorldEditException;
import com.sk89q.worldedit.bukkit.BukkitAdapter;
import com.sk89q.worldedit.math.BlockVector3;
import com.sk89q.worldedit.util.SideEffectSet;
import github.io.vv1sion.exProtect.snapshot.BlockMeta;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Base64;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;
import org.bukkit.block.Block;

public final class TileNbt {

    private TileNbt() {
    }

    static byte[] meta(CompoundTag tile, Logger logger) {
        if (tile == null) {
            return null;
        }
        var bytes = new ByteArrayOutputStream();
        try (var output = new NBTOutputStream(new GZIPOutputStream(bytes))) {
            output.writeNamedTag("", tile);
        } catch (IOException e) {
            logger.log(Level.WARNING, "Failed to capture the block entity data of a replaced block", e);
            return null;
        }
        var json = new JsonObject();
        json.addProperty("nbt", Base64.getEncoder().encodeToString(bytes.toByteArray()));
        return BlockMeta.encode(json, null);
    }

    public static void restore(Block block, String encoded, Logger logger) {
        CompoundTag tag;
        try (var input = new NBTInputStream(new GZIPInputStream(new ByteArrayInputStream(Base64.getDecoder().decode(encoded))))) {
            tag = (CompoundTag) input.readNamedTag().getTag();
        } catch (IOException | IllegalArgumentException e) {
            logger.log(Level.WARNING, "Failed to read the stored block entity data at " + block.getLocation(), e);
            return;
        }
        try {
            var state = BukkitAdapter.adapt(block.getBlockData());
            BukkitAdapter.adapt(block.getWorld()).setBlock(
                BlockVector3.at(block.getX(), block.getY(), block.getZ()), state.toBaseBlock(tag), SideEffectSet.none());
        } catch (WorldEditException e) {
            logger.log(Level.WARNING, "Failed to restore the block entity data at " + block.getLocation(), e);
        }
    }
}
