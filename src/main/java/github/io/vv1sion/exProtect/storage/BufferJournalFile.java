package github.io.vv1sion.exProtect.storage;

import java.io.IOException;
import java.lang.invoke.VarHandle;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.nio.ByteBuffer;
import java.nio.MappedByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;

final class BufferJournalFile implements JournalFile {

    private static final Object UNSAFE;
    private static final Method INVOKE_CLEANER;

    static {
        try {
            var unsafeClass = Class.forName("sun.misc.Unsafe");
            var instance = unsafeClass.getDeclaredField("theUnsafe");
            instance.setAccessible(true);
            UNSAFE = instance.get(null);
            INVOKE_CLEANER = unsafeClass.getMethod("invokeCleaner", ByteBuffer.class);
        } catch (ReflectiveOperationException e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    private final Path path;
    private final int capacity;
    private MappedByteBuffer map;
    private int position;

    private BufferJournalFile(Path path, MappedByteBuffer map) {
        this.path = path;
        this.capacity = map.capacity();
        this.map = map;
    }

    static BufferJournalFile create(Path path, int size) throws IOException {
        try (var channel = FileChannel.open(path, StandardOpenOption.CREATE_NEW, StandardOpenOption.READ, StandardOpenOption.WRITE)) {
            return new BufferJournalFile(path, channel.map(FileChannel.MapMode.READ_WRITE, 0, size));
        }
    }

    @Override
    public Path path() {
        return path;
    }

    @Override
    public synchronized boolean fits(int recordLength) {
        return position + recordLength <= capacity;
    }

    @Override
    public synchronized void write(int length, int checksum, byte[] body) {
        var target = open();
        target.put(position + HEADER_BYTES, body, 0, body.length);
        VarHandle.releaseFence();
        target.putInt(position + Integer.BYTES, checksum);
        target.putInt(position, length);
        position += HEADER_BYTES + body.length;
    }

    @Override
    public synchronized void force() {
        open().force();
    }

    @Override
    public synchronized void close() {
        var target = open();
        map = null;
        try {
            INVOKE_CLEANER.invoke(UNSAFE, target);
        } catch (IllegalAccessException | InvocationTargetException e) {
            throw new IllegalStateException("Failed to unmap journal file " + path, e);
        }
    }

    private MappedByteBuffer open() {
        if (map == null) {
            throw new IllegalStateException("Journal file " + path + " is closed");
        }
        return map;
    }
}
