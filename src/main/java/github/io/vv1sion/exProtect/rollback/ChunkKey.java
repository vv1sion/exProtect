package github.io.vv1sion.exProtect.rollback;

import github.io.vv1sion.exProtect.model.LogEntry;

record ChunkKey(String world, int x, int z) {

    static ChunkKey of(LogEntry entry) {
        return new ChunkKey(entry.world(), entry.x() >> 4, entry.z() >> 4);
    }
}
