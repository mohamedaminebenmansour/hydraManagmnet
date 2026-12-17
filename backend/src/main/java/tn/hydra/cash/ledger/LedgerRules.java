package tn.hydra.cash.ledger;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.common.numbering.DocumentNumbering;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * V1.1 (docs/modules/tresorerie.md T2, T4, T5): the rules applied when a movement is posted. Kept out of
 * {@code CashService} (BE-04), which calls them.
 */
@Component
public class LedgerRules {

    /** Default self-post limit when the company has no profile row (D139). */
    public static final BigDecimal DEFAULT_SELF_POST_LIMIT = new BigDecimal("1000.000");

    private final JdbcTemplate jdbc;
    private final DocumentNumbering numbering;

    public LedgerRules(JdbcTemplate jdbc, DocumentNumbering numbering) {
        this.jdbc = jdbc;
        this.numbering = numbering;
    }

    /** D141: control of a movement created from a bank line: NONE, REVIEW (default) or APPROVAL. */
    public String bankCreateControl(UUID orgId) {
        List<String> r = jdbc.queryForList(
                "select bank_create_control from company_profile where org_id = ?", String.class, orgId);
        return r.isEmpty() || r.get(0) == null ? "REVIEW" : r.get(0);
    }

    /** The company's limit above which the author cannot post their own movement. */
    public BigDecimal selfPostLimit(UUID orgId) {
        List<BigDecimal> r = jdbc.queryForList(
                "select cash_self_post_limit from company_profile where org_id = ?", BigDecimal.class, orgId);
        return r.isEmpty() || r.get(0) == null ? DEFAULT_SELF_POST_LIMIT : r.get(0);
    }

    /**
     * T4 (BR-X-07): the author posts their own movement only up to the limit. The owner may (the caller logs it).
     * @return true when the owner posted their own movement above the limit (to log as « ownPost »).
     */
    public boolean checkSelfPost(AppUser me, UUID createdBy, BigDecimal amount) {
        if (!me.getId().equals(createdBy)) return false;
        BigDecimal limit = selfPostLimit(me.getOrgId());
        if (amount.compareTo(limit) <= 0) return false;
        if (Boolean.TRUE.equals(me.getIsOwner())) return true;
        throw new BusinessRuleException("SELF_POST_LIMIT",
                "Au-delà de " + limit.stripTrailingZeros().toPlainString()
                        + " TND, une autre personne doit valider ce mouvement (vous l'avez saisi).");
    }

    /**
     * T2 (R3): a transfer to a pocket held by someone else stays « en transit » until that person confirms it.
     * A pocket without holder (bank, office box) receives at once.
     */
    public String statusOnPost(String movementType, UUID toPotId, UUID posterId) {
        if (!"TRANSFER".equals(movementType) || toPotId == null) return "POSTED";
        List<UUID> holder = jdbc.queryForList("select holder_id from cash_pot where id = ?", UUID.class, toPotId);
        UUID h = holder.isEmpty() ? null : holder.get(0);
        return h == null || h.equals(posterId) ? "POSTED" : "IN_TRANSIT";
    }

    /** The movement number « OP-2026-0001 », per company and year of the movement date (no gap, F8). */
    public String nextNumber(UUID orgId, LocalDate movementDate) {
        return numbering.next(orgId, "OP", movementDate.getYear());
    }
}
