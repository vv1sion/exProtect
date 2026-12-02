package github.io.vv1sion.exProtect.text;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;

class TimeFormatTest {

    @Test
    void parsesCombinedUnits() {
        assertEquals(TimeUnit.DAYS.toMillis(1) + TimeUnit.HOURS.toMillis(12), TimeFormat.parseMillis("1d12h").orElseThrow());
        assertEquals(TimeUnit.MINUTES.toMillis(30), TimeFormat.parseMillis("30M").orElseThrow());
        assertEquals(TimeUnit.DAYS.toMillis(14), TimeFormat.parseMillis("2w").orElseThrow());
    }

    @Test
    void rejectsInvalidInput() {
        assertTrue(TimeFormat.parseMillis("").isEmpty());
        assertTrue(TimeFormat.parseMillis("1x").isEmpty());
        assertTrue(TimeFormat.parseMillis("h1").isEmpty());
        assertTrue(TimeFormat.parseMillis("0s").isEmpty());
        assertTrue(TimeFormat.parseMillis("99999999999999999999d").isEmpty());
    }

    @Test
    void formatsTwoLargestUnits() {
        assertEquals("0s", TimeFormat.duration(400));
        assertEquals("5m 3s", TimeFormat.duration(TimeUnit.SECONDS.toMillis(303)));
        assertEquals("1d 2h", TimeFormat.duration(TimeUnit.HOURS.toMillis(26) + TimeUnit.MINUTES.toMillis(5)));
    }
}
