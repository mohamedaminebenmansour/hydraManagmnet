package tn.hydra.common.numbering;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.exception.BadRequestException;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * T103 (docs/modules/purchase/controles-commande.md OC1), T456: the look of a number is a setting, one for each paper. {ANNEE} and {NUMERO} are always there: the counter
 * stays one per company, paper and year, so two papers never have the same number whatever the look. The chantier is written on an order only: the others may have none.
 */
@Component
public class NumberFormats {

    /** pattern: what the company chose; example: the next number would look like this. label: the paper. */
    public record Look(String type, String label, String pattern, String example, List<String> choices) {}

    /** The papers, in the order of the page. Their code is the prefix of the first day. */
    private static final Map<String, String> PAPERS = papers();

    private static Map<String, String> papers() {
        Map<String, String> m = new java.util.LinkedHashMap<>();
        m.put("BC", "Bon de commande");
        m.put("BP", "Bon pour paiement");
        m.put("OP", "Opération de caisse ou de banque");
        m.put("RC", "Relevé de caisse");
        m.put("PV", "Comptage de caisse");
        return m;
    }

    private final JdbcTemplate jdbc;

    public NumberFormats(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    private static String firstDay(String type) { return type + "-{ANNEE}-{NUMERO}"; }

    private String pattern(UUID orgId, String type) {
        return jdbc.queryForList("select pattern from number_format where org_id = ? and doc_type = ?", String.class, orgId, type).stream().findFirst().orElse(firstDay(type));
    }

    /** The number of an order of this chantier. A chantier without a code gives « SITE ». */
    String write(UUID orgId, UUID projectId, int year, int n) {
        String pattern = pattern(orgId, "BC");
        String site = !pattern.contains("{CHANTIER}") ? "" : jdbc.queryForList("select code from project where id = ? and org_id = ? and code is not null", String.class, projectId, orgId)
                .stream().map(String::trim).filter(c -> !c.isEmpty()).findFirst().orElse("SITE");
        return fill(pattern, site, year, n);
    }

    String write(UUID orgId, String type, int year, int n) { return fill(pattern(orgId, type), "", year, n); }

    @Transactional(readOnly = true)
    public Look look(UUID orgId) { return look(orgId, "BC"); }

    private Look look(UUID orgId, String type) {
        String pattern = pattern(orgId, type), first = firstDay(type);
        return new Look(type, PAPERS.get(type), pattern, fill(pattern, "PRJ-A", LocalDate.now(ZoneId.of("Africa/Tunis")).getYear(), 1),
                type.equals("BC") ? List.of(first, "BC-{CHANTIER}-{ANNEE}-{NUMERO}", "{ANNEE}/{CHANTIER}/BC/{NUMERO}") : List.of(first, type + "/{ANNEE}/{NUMERO}", "{NUMERO}/{ANNEE}"));
    }

    @Transactional(readOnly = true)
    public List<Look> looks(UUID orgId) { return PAPERS.keySet().stream().map(t -> look(orgId, t)).toList(); }

    @Transactional
    public Look change(UUID orgId, UUID userId, String type, String pattern) {
        if (!PAPERS.containsKey(type)) throw new BadRequestException("NUMBER_PATTERN_INVALID", "Papier inconnu.");
        String p = pattern == null ? "" : pattern.trim();
        String words = p.replace("{ANNEE}", "").replace("{NUMERO}", "").replace("{CHANTIER}", "");
        if (p.length() > 60 || !p.contains("{ANNEE}") || !p.contains("{NUMERO}") || !words.matches("[A-Za-z0-9/._-]*")) {
            throw new BadRequestException("NUMBER_PATTERN_INVALID", "Le modèle garde {ANNEE} et {NUMERO}, avec des lettres, des chiffres et - / . _ autour, 60 caractères au plus.");
        }
        if (p.contains("{CHANTIER}") && !type.equals("BC")) throw new BadRequestException("NUMBER_PATTERN_INVALID", "{CHANTIER} est seulement pour un bon de commande : ce papier n'a pas toujours un chantier.");
        jdbc.update("""
                insert into number_format (org_id, doc_type, pattern, updated_by) values (?, ?, ?, ?)
                on conflict (org_id, doc_type) do update set pattern = excluded.pattern, updated_by = excluded.updated_by, updated_at = now()
                """, orgId, type, p, userId);
        return look(orgId, type);
    }

    private static String fill(String pattern, String site, int year, int n) {
        return pattern.replace("{CHANTIER}", site).replace("{ANNEE}", String.valueOf(year)).replace("{NUMERO}", String.format("%04d", n));
    }
}
