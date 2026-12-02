package github.io.vv1sion.exProtect.worldedit;

import java.util.concurrent.atomic.AtomicLong;
import java.util.logging.Logger;

final class CoverageReport {

    private static final long INTERVAL_MILLIS = 60_000;

    private final Logger logger;
    private final AtomicLong blockData = new AtomicLong();
    private final AtomicLong entities = new AtomicLong();
    private final AtomicLong lastReport = new AtomicLong();

    CoverageReport(Logger logger) {
        this.logger = logger;
    }

    void blockData() {
        blockData.incrementAndGet();
        report();
    }

    void entity() {
        entities.incrementAndGet();
        report();
    }

    private void report() {
        var now = System.currentTimeMillis();
        var previous = lastReport.get();
        if (now - previous < INTERVAL_MILLIS || !lastReport.compareAndSet(previous, now)) {
            return;
        }
        var data = blockData.getAndSet(0);
        var spawned = entities.getAndSet(0);
        if (data > 0) {
            logger.warning(data + " WorldEdit changes only altered block entity data (items, text, ...) and could not be logged.");
        }
        if (spawned > 0) {
            logger.warning(spawned + " entities created by WorldEdit could not be logged.");
        }
    }
}
