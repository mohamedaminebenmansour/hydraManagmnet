package tn.hydra.project;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import tn.hydra.common.BusinessRuleException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/** T305: what a chantier may not be. One French sentence for each mistake; the code tells the form beside which field it is written. */
final class SiteChecks {

    private SiteChecks() {}

    /** Before the chantier is written. Two creations of one company wait for each other, so the second one sees the first. */
    static void beforeCreate(JdbcTemplate jdbc, UUID org, UUID by, ProjectService.CreateProjectRequest b) {
        dates(b.startDate(), b.endDate());
        amount(b.contractValue());
        lock(jdbc, org);
        // The same person, the same name, less than a minute ago: a double click, or a send again after a cut. It is already done.
        if (!jdbc.queryForList("select id from project where org_id = ? and created_by = ? and lower(name) = lower(?) and created_at > now() - interval '1 minute' limit 1",
                UUID.class, org, by, b.name().trim()).isEmpty()) {
            throw new BusinessRuleException("SITE_JUST_CREATED", "Vous venez de créer un chantier avec ce nom : il est déjà dans la liste.");
        }
        code(jdbc, org, null, b.code());
    }

    /** seesPrice false: the amount sent is not kept, so it is not judged. */
    static void beforeUpdate(JdbcTemplate jdbc, UUID org, UUID id, ProjectService.UpdateProjectRequest b, boolean seesPrice) {
        dates(b.startDate(), b.endDate());
        if (seesPrice) amount(b.contractValue());
        lock(jdbc, org);
        code(jdbc, org, id, b.code());
    }

    /** T306: the state sent with the other fields follows the rule of the button « Rouvrir ». */
    static void mayOpenAgain(JdbcTemplate jdbc, Authentication auth, UUID id, String status) {
        if (!"ACTIF".equals(status) || auth.getAuthorities().stream().anyMatch(a -> "PERM_PROJECT_MANAGE".equals(a.getAuthority()))) return;
        if (!jdbc.queryForList("select id from project where id = ? and status = 'CLOTURE'", UUID.class, id).isEmpty()) {
            throw new BusinessRuleException("SITE_CLOSED", "Ce chantier est clôturé. Seul le gérant peut le rouvrir.");
        }
    }

    private static void dates(LocalDate start, LocalDate end) {
        if (start != null && end != null && end.isBefore(start)) {
            throw new BusinessRuleException("SITE_END_BEFORE_START", "La date de fin est avant la date de début.");
        }
    }

    private static void amount(BigDecimal value) {
        if (value != null && value.signum() < 0) throw new BusinessRuleException("SITE_AMOUNT_NEGATIVE", "La valeur du contrat ne peut pas être négative.");
    }

    /** The code begins the reference of each paper of the chantier. A code that was already double before T305 stays until somebody changes it. */
    private static void code(JdbcTemplate jdbc, UUID org, UUID id, String code) {
        if (code == null || code.isBlank()) return;
        if (!jdbc.queryForList("""
                select p.id from project p where p.org_id = ? and upper(trim(p.code)) = upper(?) and p.id is distinct from ?::uuid
                   and not exists (select 1 from project me where me.id = ?::uuid and upper(trim(me.code)) = upper(trim(p.code))) limit 1
                """, UUID.class, org, code.trim(), id, id).isEmpty()) {
            throw new BusinessRuleException("SITE_CODE_TAKEN", "Ce code est déjà celui d'un autre chantier. Choisissez-en un autre.");
        }
    }

    private static void lock(JdbcTemplate jdbc, UUID org) {
        jdbc.query("select pg_advisory_xact_lock(hashtextextended(?, 0))", rs -> null, "site:" + org);
    }
}
