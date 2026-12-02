package github.io.vv1sion.exProtect.worldedit;

import com.fastasyncworldedit.core.extent.PassthroughExtent;
import com.fastasyncworldedit.core.extent.processor.IBatchProcessorHolder;
import com.sk89q.worldedit.extent.AbstractDelegateExtent;
import com.sk89q.worldedit.extent.Extent;
import github.io.vv1sion.exProtect.model.Actor;
import github.io.vv1sion.exProtect.storage.LogWriter;
import java.util.logging.Logger;

final class FaweAttachment {

    private static final int MAX_DEPTH = 8;

    private FaweAttachment() {
    }

    static boolean attach(Extent extent, LogWriter writer, String world, Actor actor, CoverageReport coverage, Logger logger) {
        var current = extent;
        for (var depth = 0; current != null && depth < MAX_DEPTH; depth++) {
            if (current instanceof IBatchProcessorHolder holder) {
                holder.setProcessor(holder.getProcessor().join(new FaweBatchLogger(writer, world, actor, coverage, logger)));
                return true;
            }
            if (current instanceof PassthroughExtent passthrough) {
                current = passthrough.getExtent();
            } else if (current instanceof AbstractDelegateExtent delegate) {
                current = delegate.getExtent();
            } else {
                return false;
            }
        }
        return false;
    }
}
