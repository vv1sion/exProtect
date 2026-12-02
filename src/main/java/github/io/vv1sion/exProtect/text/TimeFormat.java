package github.io.vv1sion.exProtect.text;

import java.util.ArrayList;
import java.util.Locale;
import java.util.Map;
import java.util.OptionalLong;
import java.util.regex.Pattern;

public final class TimeFormat {

    private static final Pattern PART = Pattern.compile("(\\d+)([smhdw])");
    private static final Pattern FULL = Pattern.compile("(?:\\d+[smhdw])+");
    private static final long SECOND = 1000L;
    private static final long MINUTE = 60 * SECOND;
    private static final long HOUR = 60 * MINUTE;
    private static final long DAY = 24 * HOUR;
    private static final long WEEK = 7 * DAY;
    private static final Map<Character, Long> UNITS = Map.of('s', SECOND, 'm', MINUTE, 'h', HOUR, 'd', DAY, 'w', WEEK);
    private static final long[] STEPS = {WEEK, DAY, HOUR, MINUTE, SECOND};
    private static final String[] SUFFIXES = {"w", "d", "h", "m", "s"};

    private TimeFormat() {
    }

    public static OptionalLong parseMillis(String input) {
        var normalized = input.toLowerCase(Locale.ROOT);
        if (!FULL.matcher(normalized).matches()) {
            return OptionalLong.empty();
        }
        var total = 0L;
        var matcher = PART.matcher(normalized);
        while (matcher.find()) {
            try {
                total = Math.addExact(total, Math.multiplyExact(Long.parseLong(matcher.group(1)), UNITS.get(matcher.group(2).charAt(0))));
            } catch (ArithmeticException | NumberFormatException e) {
                return OptionalLong.empty();
            }
        }
        return total > 0 ? OptionalLong.of(total) : OptionalLong.empty();
    }

    public static String duration(long millis) {
        var remaining = Math.max(0, millis);
        var parts = new ArrayList<String>(2);
        for (var i = 0; i < STEPS.length && parts.size() < 2; i++) {
            if (remaining >= STEPS[i]) {
                parts.add(remaining / STEPS[i] + SUFFIXES[i]);
                remaining %= STEPS[i];
            }
        }
        return parts.isEmpty() ? "0s" : String.join(" ", parts);
    }
}
