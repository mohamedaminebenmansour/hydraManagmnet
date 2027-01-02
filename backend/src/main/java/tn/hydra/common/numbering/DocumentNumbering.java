package tn.hydra.common.numbering;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.UUID;

/**
 * F8 (doc 36 P11, EX-S9.4, D136): legal numbers per company × document type × year, e.g. {@code BC-2026-0001}.
 * <p>Call it <b>inside</b> the transaction that validates the document: {@code hydra_next_number} locks the counter
 * row until that transaction ends, so parallel validations wait their turn (no duplicate) and a rollback gives the
 * number back (no gap). Never call it for a draft.
 */
@Component
public class DocumentNumbering {

    /** Document type → prefix of the first day, stored per series. The look is chosen by the company ({@link NumberFormats}). */
    static final Map<String, String> PREFIXES = Map.of("BC", "BC", "OP", "OP", "PV", "PV", "BP", "BP", "RC", "RC");

    private final JdbcTemplate jdbc;
    private final NumberFormats formats;

    public DocumentNumbering(JdbcTemplate jdbc, NumberFormats formats) {
        this.jdbc = jdbc;
        this.formats = formats;
    }

    /** The number of a BC, written as the company chose (T103); the counter is the same whatever the look. */
    public String nextOrder(UUID orgId, UUID projectId, int year) {
        return formats.write(orgId, projectId, year, take(orgId, "BC", year));
    }

    public String next(UUID orgId, String docType, int year) {
        return formats.write(orgId, docType, year, take(orgId, docType, year));
    }

    private int take(UUID orgId, String docType, int year) {
        String prefix = PREFIXES.get(docType);
        if (prefix == null) throw new IllegalArgumentException("Unknown document type: " + docType);
        Integer n = jdbc.queryForObject("select hydra_next_number(?, ?, ?, ?)", Integer.class,
                orgId, docType, year, prefix);
        if (n == null) throw new IllegalStateException("No number for " + docType);
        return n;
    }

    /** T95: the next count of a series whose prefix and writing belong to the company (letters). Same rules: inside the transaction that numbers the paper. */
    public int take(UUID orgId, String docType, int year, String prefix) {
        Integer n = jdbc.queryForObject("select hydra_next_number(?, ?, ?, ?)", Integer.class, orgId, docType, year, prefix);
        if (n == null) throw new IllegalStateException("No number for " + docType);
        return n;
    }

    /** {@code BC-2026-0001}; past 9999 the counter simply gets longer. */
    public static String format(String prefix, int year, int n) {
        return prefix + "-" + year + "-" + String.format("%04d", n);
    }
}
