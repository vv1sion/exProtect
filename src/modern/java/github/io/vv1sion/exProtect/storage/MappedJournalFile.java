package github.io.vv1sion.exProtect.storage;

import java.io.IOException;
import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.VarHandle;
import java.nio.ByteOrder;
import java.nio.channels.FileChannel;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;

final class MappedJournalFile implements JournalFile {

    private static final ValueLayout.OfInt BIG_ENDIAN_INT = ValueLayout.JAVA_INT_UNALIGNED.withOrder(ByteOrder.BIG_ENDIAN);

    private final Path path;
    private final Arena arena;
    private final MemorySegment map;
    private int position;

    private MappedJournalFile(Path path, Arena arena, MemorySegment map) {
        this.path = path;
        this.arena = arena;
        this.map = map;
    }

    static MappedJournalFile create(Path path, int size) throws IOException {
        var arena = Arena.ofShared();
        try (var channel = FileChannel.open(path, StandardOpenOption.CREATE_NEW, StandardOpenOption.READ, StandardOpenOption.WRITE)) {
            return new MappedJournalFile(path, arena, channel.map(FileChannel.MapMode.READ_WRITE, 0, size, arena));
        } catch (IOException | RuntimeException e) {
            arena.close();
            throw e;
        }
    }

    @Override
    public Path path() {
        return path;
    }

    @Override
    public boolean fits(int recordLength) {
        return position + recordLength <= map.byteSize();
    }

    @Override
    public void write(int length, int checksum, byte[] body) {
        MemorySegment.copy(body, 0, map, ValueLayout.JAVA_BYTE, position + HEADER_BYTES, body.length);
        VarHandle.releaseFence();
        map.set(BIG_ENDIAN_INT, position + Integer.BYTES, checksum);
        map.set(BIG_ENDIAN_INT, position, length);
        position += HEADER_BYTES + body.length;
    }

    @Override
    public void force() {
        map.force();
    }

    @Override
    public void close() {
        arena.close();
    }
}
