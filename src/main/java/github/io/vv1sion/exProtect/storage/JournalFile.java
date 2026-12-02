package github.io.vv1sion.exProtect.storage;

import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.nio.file.Path;

interface JournalFile {

    int HEADER_BYTES = 8;
    int FOREIGN_MEMORY_JAVA_VERSION = 22;
    String FOREIGN_MEMORY_IMPLEMENTATION = "github.io.vv1sion.exProtect.storage.MappedJournalFile";

    static JournalFile create(Path path, int size) throws IOException {
        if (Runtime.version().feature() < FOREIGN_MEMORY_JAVA_VERSION) {
            return BufferJournalFile.create(path, size);
        }
        try {
            var factory = Class.forName(FOREIGN_MEMORY_IMPLEMENTATION).getDeclaredMethod("create", Path.class, int.class);
            factory.setAccessible(true);
            return (JournalFile) factory.invoke(null, path, size);
        } catch (InvocationTargetException e) {
            if (e.getCause() instanceof IOException io) {
                throw io;
            }
            if (e.getCause() instanceof RuntimeException runtime) {
                throw runtime;
            }
            throw new IllegalStateException("Failed to create journal file " + path, e.getCause());
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Journal implementation " + FOREIGN_MEMORY_IMPLEMENTATION + " is unavailable", e);
        }
    }

    Path path();

    boolean fits(int recordLength);

    void write(int length, int checksum, byte[] body);

    void force();

    void close();
}
