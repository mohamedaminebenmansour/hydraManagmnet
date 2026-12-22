package tn.hydra.cash.movement;

import java.time.Instant;

/**
 * Small text helpers shared by the classes of this folder. Pure.
 */
public final class CashText {

    private CashText() { }

    public static String normalizeType(String type) {
        if (type == null) return "";
        return type.trim().toUpperCase();
    }

    public static String blankToNull(String s) {
        return (s == null || s.isBlank()) ? null : s.trim();
    }

    public static String jsonEscape(String s) {
        if (s == null) return "";
        return s.replace("\\", "\\\\").replace("\"", "\\\"");
    }

    public static Instant toInstant(Object value) {
        if (value == null) return null;
        if (value instanceof Instant i) return i;
        if (value instanceof java.sql.Timestamp ts) return ts.toInstant();
        return java.time.Instant.parse(value.toString());
    }
}
