package github.io.vv1sion.exProtect.listener;

import github.io.vv1sion.exProtect.ExProtect;
import github.io.vv1sion.exProtect.model.Action;
import github.io.vv1sion.exProtect.model.Actor;
import github.io.vv1sion.exProtect.model.PendingEntry;
import github.io.vv1sion.exProtect.snapshot.BlockMeta;
import github.io.vv1sion.exProtect.snapshot.TileSnapshot;
import java.util.List;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.Bisected;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Waterlogged;
import org.bukkit.block.data.type.Bed;
import org.bukkit.block.data.type.Stairs;
import org.bukkit.block.data.type.TrapDoor;

final class BlockSupport {

    static final BlockData AIR = Material.AIR.createBlockData();
    static final BlockData WATER = Material.WATER.createBlockData();

    private BlockSupport() {
    }

    static List<Block> companions(Block block) {
        var data = block.getBlockData();
        Block other = null;
        if (data instanceof Bed bed) {
            other = block.getRelative(bed.getPart() == Bed.Part.FOOT ? bed.getFacing() : bed.getFacing().getOppositeFace());
        } else if (data instanceof Bisected bisected && !(data instanceof Stairs) && !(data instanceof TrapDoor)) {
            other = block.getRelative(bisected.getHalf() == Bisected.Half.BOTTOM ? BlockFace.UP : BlockFace.DOWN);
        }
        return other != null && other.getType() == block.getType() ? List.of(other) : List.of();
    }

    static BlockData afterRemoval(BlockData data) {
        return data instanceof Waterlogged waterlogged && waterlogged.isWaterlogged() ? WATER : AIR;
    }

    static void logRemoval(ExProtect plugin, Actor actor, Block block, BlockData after, long trackMillis) {
        var tile = TileSnapshot.capture(block);
        plugin.getLogWriter().log(PendingEntry.block(actor, block, Action.BREAK, block.getBlockData(), after, BlockMeta.encode(tile, null)));
        plugin.getCauseTracker().mark(block, actor, trackMillis);
    }

    static void logChange(ExProtect plugin, Actor actor, Block block, BlockData before, BlockData after, long trackMillis) {
        var action = after.getMaterial().isAir() ? Action.BREAK : Action.PLACE;
        plugin.getLogWriter().log(PendingEntry.block(actor, block, action, before, after));
        plugin.getCauseTracker().mark(block, actor, trackMillis);
    }
}
