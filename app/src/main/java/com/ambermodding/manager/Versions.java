package com.ambermodding.manager;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Versions and version ranges with the loader's rules (AmberCore, docs/mod-json.md). */
final class Versions {
    private static final Pattern VERSION = Pattern.compile("(\\d{1,7})(?:\\.(\\d{1,7}))?(?:\\.(\\d{1,7}))?(?:[-+].*)?");
    private static final Pattern PART = Pattern.compile("(>=|<=|>|<|=|\\^|~)?(.*)");

    private Versions() {}

    /** "v1.2" -> "1.2". */
    static String plain(String v) {
        if (v == null) return null;
        v = v.trim();
        return v.startsWith("v") || v.startsWith("V") ? v.substring(1) : v;
    }

    /** {major, minor, patch, how many were written}, or null. */
    private static int[] parse(String v) {
        Matcher m = VERSION.matcher(v);
        if (!m.matches()) return null;
        int[] out = new int[4];
        for (int i = 0; i < 3 && m.group(i + 1) != null; i++) {
            out[i] = Integer.parseInt(m.group(i + 1));
            out[3] = i + 1;
        }
        return out;
    }

    static boolean valid(String v) { return parse(v) != null; }

    private static int compare(int[] a, int[] b) {
        for (int i = 0; i < 3; i++) if (a[i] != b[i]) return Integer.compare(a[i], b[i]);
        return 0;
    }

    /** a < b: negative. "1.10.0" > "1.9.2". An unreadable version is the oldest. */
    static int compare(String a, String b) {
        int[] x = parse(plain(a)), y = parse(plain(b));
        if (x == null || y == null) return Boolean.compare(x != null, y != null);
        return compare(x, y);
    }

    /** True if the version fits every part of a range like ">=1.2 <2". No range: anything fits. */
    static boolean satisfies(String version, String range) {
        if (range == null || range.trim().isEmpty()) return true;
        int[] v = parse(plain(version));
        if (v == null) return false;
        for (String part : range.trim().split("\\s+")) if (!fits(v, part)) return false;
        return true;
    }

    private static boolean fits(int[] v, String part) {
        if (part.equals("*") || part.equals("x")) return true;
        Matcher m = PART.matcher(part);
        if (!m.matches()) return false;
        int[] r = parse(m.group(2));
        if (r == null) return false;
        int order = compare(v, r);
        boolean major = v[0] == r[0], minor = major && v[1] == r[1];
        switch (m.group(1) == null ? "=" : m.group(1)) {
            case ">=": return order >= 0;
            case "<=": return order <= 0;
            case ">": return order > 0;
            case "<": return order < 0;
            case "^":
                if (order < 0) return false;
                if (r[0] > 0 || r[3] == 1) return major;
                return r[1] > 0 || r[3] == 2 ? minor : order == 0;
            case "~": return order >= 0 && (r[3] == 1 ? major : minor);
            default: return r[3] == 1 ? major : r[3] == 2 ? minor : order == 0;
        }
    }
}
