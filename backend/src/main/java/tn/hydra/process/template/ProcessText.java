package tn.hydra.process.template;

import java.sql.Timestamp;
import java.time.Instant;

/**
 * Small helpers shared by the classes of the workflow. Pure.
 */
public final class ProcessText {

    private ProcessText() { }

    public static Instant toInstant(Timestamp ts) {
        return ts == null ? null : ts.toInstant();
    }

    public static String jsonEscape(String s) {
        if (s == null) return "";
        return s.replace("\\", "\\\\").replace("\"", "\\\"");
    }
}
