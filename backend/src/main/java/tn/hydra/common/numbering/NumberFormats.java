package tn.hydra.common.numbering;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.exception.BadRequestException;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

/**
 * T103 (docs/modules/purchase/controles-commande.md OC1): the look of the BC number is a setting. {ANNEE} and {NUMERO} are always there: the counter
 * stays one per company and year, so two orders never have the same number whatever the look.
 */
@Component
public class NumberFormats {

    /** pattern: what the company chose; example: the next number would look like this. */
    public record Look(String pattern, String example, List<String> choices) {}

    static final String FIRST_DAY = "BC-{ANNEE}-{NUMERO}";
    private static final List<String> CHOICES = List.of(FIRST_DAY, "BC-{CHANTIER}-{ANNEE}-{NUMERO}", "{ANNEE}/{CHANTIER}/BC/{NUMERO}");

    private final JdbcTemplate jdbc;

    public NumberFormats(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    String pattern(UUID orgId) {
        return jdbc.queryForList("select pattern from number_format where org_id = ? and doc_type = 'BC'", String.class, orgId).stream().findFirst().orElse(FIRST_DAY);
    }

    /** The number of an order of this chantier. A chantier without a code gives « SITE ». */
    String write(UUID orgId, UUID projectId, int year, int n) {
        String pattern = pattern(orgId);
        String site = !pattern.contains("{CHANTIER}") ? "" : jdbc.queryForList("select code from project where id = ? and org_id = ? and code is not null", String.class, projectId, orgId)
                .stream().map(String::trim).filter(c -> !c.isEmpty()).findFirst().orElse("SITE");
        return fill(pattern, site, year, n);
    }

    @Transactional(readOnly = true)
    public Look look(UUID orgId) {
        String pattern = pattern(orgId);
        return new Look(pattern, fill(pattern, "PRJ-A", LocalDate.now(ZoneId.of("Africa/Tunis")).getYear(), 1), CHOICES);
    }

    @Transactional
    public void change(UUID orgId, UUID userId, String pattern) {
        String p = pattern == null ? "" : pattern.trim();
        String words = p.replace("{ANNEE}", "").replace("{NUMERO}", "").replace("{CHANTIER}", "");
        if (p.length() > 60 || !p.contains("{ANNEE}") || !p.contains("{NUMERO}") || !words.matches("[A-Za-z0-9/._-]*")) {
            throw new BadRequestException("NUMBER_PATTERN_INVALID", "Le modèle garde {ANNEE} et {NUMERO}, avec des lettres, des chiffres et - / . _ autour, 60 caractères au plus.");
        }
        jdbc.update("""
                insert into number_format (org_id, doc_type, pattern, updated_by) values (?, 'BC', ?, ?)
                on conflict (org_id, doc_type) do update set pattern = excluded.pattern, updated_by = excluded.updated_by, updated_at = now()
                """, orgId, p, userId);
    }

    private static String fill(String pattern, String site, int year, int n) {
        return pattern.replace("{CHANTIER}", site).replace("{ANNEE}", String.valueOf(year)).replace("{NUMERO}", String.format("%04d", n));
    }
}
