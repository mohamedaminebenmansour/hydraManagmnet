package tn.hydra.purchase.quote;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import tn.hydra.exception.BadRequestException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.util.UUID;

/** Who may touch the quotes of a chantier, and the checks shared by a quote and a need. A chantier not seen is « introuvable »: nothing more is said. */
@Component
class QuoteAccess {

    static final String READ = "PURCHASE_READ", WRITE = "PURCHASE_WRITE";
    private static final BigDecimal MAX = new BigDecimal("1000000000");

    private final JdbcTemplate jdbc;

    QuoteAccess(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    boolean sees(AppUser me, UUID project, String permission) {
        return Boolean.TRUE.equals(jdbc.queryForObject("select exists (select 1 from project p where p.id = ? and p.org_id = ? and (? or hydra_sees_project(p.id, ?, ?)))", Boolean.class,
                project, me.getOrgId(), Boolean.TRUE.equals(me.getIsOwner()), me.getId(), permission));
    }

    void requireProject(AppUser me, UUID project) {
        if (project == null) throw new BadRequestException("QUOTE_PROJECT", "Choisissez le chantier.");
        if (!sees(me, project, WRITE)) throw new ResourceNotFoundException("PROJECT_NOT_FOUND", "Chantier introuvable.");
    }

    static String text(String s, int max, String what) {
        if (s == null || s.isBlank()) return null;
        String t = s.trim();
        if (t.length() > max) throw new BadRequestException("QUOTE_TEXT", what + " est trop long (" + max + " caractères au plus).");
        return t;
    }

    static String reason(String s) {
        String t = text(s, 300, "Le motif");
        if (t == null || t.length() < 3) throw new BadRequestException("REASON_REQUIRED", "Écrivez le motif en quelques mots.");
        return t;
    }

    static void number(BigDecimal n, int decimals, boolean zero, String what) {
        if (n == null) return;
        if (n.signum() < 0 || (!zero && n.signum() == 0) || n.stripTrailingZeros().scale() > decimals || n.compareTo(MAX) >= 0) {
            throw new BadRequestException("QUOTE_NUMBER", what + " : écrivez un nombre " + (zero ? "positif" : "plus grand que zéro") + ", avec " + decimals + " décimales au plus.");
        }
    }

    static void percent(BigDecimal n, String what) {
        number(n, 3, true, what);
        if (n != null && n.compareTo(new BigDecimal("100")) >= 0) throw new BadRequestException("QUOTE_NUMBER", what + " : écrivez moins de 100 %.");
    }
}
