package tn.hydra.cash.ledger;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * D354 (docs/modules/cash/compte-courant.md CC7): money sent to the current account of a partner or of a linked company. Up to the limit of the company, finance sends
 * it; above, only the gérant. The limit is compared with the total to this account: 30 days back and everything to come, so several small transfers are one.
 */
@Component
public class PartnerTransfers {

    /** Default when the company has no profile row, as in V200. */
    static final BigDecimal DEFAULT_LIMIT = new BigDecimal("5000.000");

    private final JdbcTemplate jdbc;

    public PartnerTransfers(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public BigDecimal limit(UUID orgId) {
        return jdbc.queryForList("select partner_transfer_limit from company_profile where org_id = ?", BigDecimal.class, orgId).stream().findFirst().orElse(DEFAULT_LIMIT);
    }

    /** At the moment the money leaves. Two transfers to the same account wait for each other, so the second one counts the first. */
    public void check(AppUser me, UUID toPot, BigDecimal amount) {
        if (toPot != null) jdbc.queryForList("select id from cash_pot where id = ? and org_id = ? and type = 'CURRENT' for update", toPot, me.getOrgId());
        String refusal = refusal(me, toPot, amount);
        if (refusal != null) throw new BusinessRuleException("PARTNER_TRANSFER_LIMIT", refusal);
    }

    /** Why this person does not send this money, or null. The form says it before the click. */
    public String refusal(AppUser me, UUID toPot, BigDecimal amount) {
        if (toPot == null || amount == null || Boolean.TRUE.equals(me.getIsOwner())
                || !Boolean.TRUE.equals(jdbc.queryForObject("select hydra_partner_above(?, ?, ?)", Boolean.class, me.getOrgId(), toPot, amount))) return null;
        return "Au-delà de " + limit(me.getOrgId()).stripTrailingZeros().toPlainString()
                + " TND en 30 jours vers le compte d'un associé ou d'une société liée, le gérant valide : l'opération reste en brouillon.";
    }
}
