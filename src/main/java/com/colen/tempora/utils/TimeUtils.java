package com.colen.tempora.utils;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class TimeUtils {

    // E.g. 1hour, 2days, 1d etc
    public static long convertToSeconds(String timeDescription) {
        Matcher matcher = Pattern.compile("(\\d+)\\s*([a-zA-Z]+)")
            .matcher(timeDescription);
        if (!matcher.matches()) {
            throw new IllegalArgumentException("Invalid retention duration: " + timeDescription);
        }

        String raw = matcher.group(2)
            .toLowerCase(Locale.ROOT);

        // Map the abbreviation to the canonical unit
        String unit = UNIT_ALIASES.get(raw);

        if (unit == null) {
            throw new IllegalArgumentException("Unsupported retention unit: " + raw);
        }

        long unitSeconds = switch (unit) {
            case "second" -> 1L;
            case "minute" -> 60L;
            case "hour" -> 3_600L;
            case "day" -> 86_400L;
            case "week" -> 604_800L;
            case "month" -> 2_592_000L;
            case "year" -> 31_557_600L;
            case "decade" -> 315_576_000L;
            default -> throw new IllegalStateException("Unexpected value: " + unit);
        };

        // Anything longer is a typo and would overflow once turned into ms
        try {
            long seconds = Math.multiplyExact(Long.parseLong(matcher.group(1)), unitSeconds);
            if (seconds > MAX_SECONDS) throw new ArithmeticException();
            return seconds;
        } catch (NumberFormatException | ArithmeticException tooLong) {
            throw new IllegalArgumentException("Retention exceeds " + MAX_YEARS + " years");
        }
    }

    private static final int MAX_YEARS = 1000;
    private static final long MAX_SECONDS = MAX_YEARS * 31_557_600L;

    // Every unit alias
    private static final Map<String, String> UNIT_ALIASES = new HashMap<>();
    static {
        add("second", "s", "sec", "secs", "second", "seconds");
        add("minute", "m", "min", "mins", "minute", "minutes");
        add("hour", "h", "hr", "hrs", "hour", "hours");
        add("day", "d", "day", "days");
        add("week", "w", "wk", "wks", "week", "weeks");
        add("month", "mo", "month", "months");
        add("year", "y", "yr", "yrs", "year", "years");
        add("decade", "de", "decade", "decades");
    }

    private static void add(String canonical, String... aliases) {
        for (String alias : aliases) {
            UNIT_ALIASES.put(alias, canonical);
        }
    }

}
