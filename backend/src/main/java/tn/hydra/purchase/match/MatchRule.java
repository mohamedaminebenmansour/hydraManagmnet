package tn.hydra.purchase.match;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.audit.EventLogService;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.exception.BadRequestException;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/** T23: what the company does with an invoice that does not agree (WARN, REASON, BLOCK) and how much a price may exceed the order. */
@Component
public class MatchRule {

    public record Rule(String mode, BigDecimal pricePct, BigDecimal priceMax) {}

    static final Rule DEFAULT = new Rule("REASON", BigDecimal.ONE, new BigDecimal("50"));

    private final JdbcTemplate jdbc;
    private final EventLogService audit;

    public MatchRule(JdbcTemplate jdbc, EventLogService audit) {
        this.jdbc = jdbc;
        this.audit = audit;
    }

    public Rule of(UUID orgId) {
        return jdbc.query("select invoice_match_mode, invoice_price_pct, invoice_price_max from company_profile where org_id = ?",
                (rs, i) -> new Rule(rs.getString(1), rs.getBigDecimal(2), rs.getBigDecimal(3)), orgId).stream().findFirst().orElse(DEFAULT);
    }

    @Transactional
    public Rule change(UUID orgId, Rule r) {
        if (r == null || r.mode() == null || !List.of("WARN", "REASON", "BLOCK").contains(r.mode())) {
            throw new BadRequestException("MATCH_MODE_INVALID", "Choisissez ce que HYDRA fait en cas d'écart.");
        }
        if (r.pricePct() == null || r.pricePct().signum() < 0 || r.pricePct().compareTo(new BigDecimal("100")) > 0) {
            throw new BadRequestException("MATCH_PCT_INVALID", "Le pourcentage doit être entre 0 et 100.");
        }
        if (r.priceMax() == null || r.priceMax().signum() < 0 || r.priceMax().compareTo(new BigDecimal("100000")) > 0) {
            throw new BadRequestException("MATCH_MAX_INVALID", "Le montant par ligne doit être entre 0 et 100 000 TND.");
        }
        Rule before = of(orgId);
        if (jdbc.update("""
                update company_profile set invoice_match_mode = ?, invoice_price_pct = ?, invoice_price_max = ?, updated_at = now() where org_id = ?
                """, r.mode(), r.pricePct(), r.priceMax(), orgId) == 0) {
            throw new BusinessRuleException("COMPANY_PROFILE_MISSING", "Complétez d'abord la fiche Entreprise, puis réglez le contrôle des factures.");
        }
        audit.log("INVOICE_MATCH_RULE_CHANGED", "company_profile", orgId, "{\"mode\":[\"" + before.mode() + "\",\"" + r.mode() + "\"],\"pricePct\":["
                + before.pricePct() + "," + r.pricePct() + "],\"priceMax\":[" + before.priceMax() + "," + r.priceMax() + "]}");
        return of(orgId);
    }
}
