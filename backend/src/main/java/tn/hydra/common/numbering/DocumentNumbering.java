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

    /** Document type → default prefix. A company prefix screen comes later; the prefix is stored per series. */
    static final Map<String, String> PREFIXES = Map.of("BC", "BC", "OP", "OP", "PV", "PV", "BP", "BP", "RC", "RC");

    private final JdbcTemplate jdbc;

    public DocumentNumbering(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public String next(UUID orgId, String docType, int year) {
        String prefix = PREFIXES.get(docType);
        if (prefix == null) throw new IllegalArgumentException("Unknown document type: " + docType);
        Integer n = jdbc.queryForObject("select hydra_next_number(?, ?, ?, ?)", Integer.class,
                orgId, docType, year, prefix);
        if (n == null) throw new IllegalStateException("No number for " + docType);
        return format(prefix, year, n);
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
