package com.donuttracker;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Parsing and formatting of money amounts such as 1,250,000 / 1.25M / 750k / -2B. */
public final class Money {
    private static final Pattern NUM = Pattern.compile(
            "([+-])?\\s*\\$?\\s*([0-9][0-9,]*(?:\\.[0-9]+)?)\\s*([kKmMbBtT])?(?![A-Za-z])");

    private Money() {}

    /** Finds the first number in the text. Returns null if there is none. */
    public static Long parse(String s) {
        if (s == null) return null;
        Matcher m = NUM.matcher(s);
        if (!m.find()) return null;
        try {
            double v = Double.parseDouble(m.group(2).replace(",", ""));
            String suffix = m.group(3);
            if (suffix != null) {
                switch (Character.toLowerCase(suffix.charAt(0))) {
                    case 'k' -> v *= 1_000d;
                    case 'm' -> v *= 1_000_000d;
                    case 'b' -> v *= 1_000_000_000d;
                    case 't' -> v *= 1_000_000_000_000d;
                    default -> { }
                }
            }
            long r = Math.round(v);
            return "-".equals(m.group(1)) ? -r : r;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** Parses the first number that appears after the keyword in the line. */
    public static Long parseAfter(String line, String keyword) {
        if (line == null || keyword == null || keyword.isEmpty()) return null;
        int i = line.toLowerCase(Locale.ROOT).indexOf(keyword.toLowerCase(Locale.ROOT));
        if (i < 0) return null;
        return parse(line.substring(i + keyword.length()));
    }

    /** 1250000 -> 1.25M */
    public static String compact(long v) {
        long a = Math.abs(v);
        String sign = v < 0 ? "-" : "";
        if (a >= 1_000_000_000_000L) return sign + trim(a / 1_000_000_000_000d) + "T";
        if (a >= 1_000_000_000L) return sign + trim(a / 1_000_000_000d) + "B";
        if (a >= 1_000_000L) return sign + trim(a / 1_000_000d) + "M";
        if (a >= 1_000L) return sign + trim(a / 1_000d) + "K";
        return sign + a;
    }

    /** +$1.25M / -$300K / $0 */
    public static String signed(long v) {
        String sign = v > 0 ? "+" : v < 0 ? "-" : "";
        return sign + "$" + compact(Math.abs(v));
    }

    /** +100M / -300K / 0 (no dollar sign) */
    public static String signedPlain(long v) {
        String sign = v > 0 ? "+" : v < 0 ? "-" : "";
        return sign + compact(Math.abs(v));
    }

    public static String plain(long v) {
        return (v < 0 ? "-$" : "$") + compact(Math.abs(v));
    }

    /** 01:02:03 */
    public static String clock(long ms) {
        long s = Math.max(0, ms / 1000);
        return String.format(Locale.ROOT, "%02d:%02d:%02d", s / 3600, (s % 3600) / 60, s % 60);
    }

    /** 1h 02m / 5m 03s / 12s */
    public static String duration(long ms) {
        long s = Math.max(0, ms / 1000);
        long h = s / 3600, m = (s % 3600) / 60, sec = s % 60;
        if (h > 0) return h + "h " + String.format(Locale.ROOT, "%02dm", m);
        if (m > 0) return m + "m " + String.format(Locale.ROOT, "%02ds", sec);
        return sec + "s";
    }

    public static int profitColor(long v) {
        return v > 0 ? 0x55FF55 : v < 0 ? 0xFF5555 : 0xFFFFFF;
    }

    private static String trim(double d) {
        String s = String.format(Locale.ROOT, "%.2f", d);
        if (s.contains(".")) {
            s = s.replaceAll("0+$", "").replaceAll("\\.$", "");
        }
        return s;
    }
}
