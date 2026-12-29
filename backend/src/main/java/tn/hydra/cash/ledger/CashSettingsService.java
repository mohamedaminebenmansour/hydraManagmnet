package tn.hydra.cash.ledger;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.audit.EventLogService;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.exception.BadRequestException;
import tn.hydra.user.AppUser;
import tn.hydra.user.AppUserRepository;

import java.math.BigDecimal;
import java.util.Locale;
import java.util.Set;

/**
 * D141: the money rules a company chooses, so a one-person company and a company with several treasurers both
 * work normally. selfPostLimit: above it, another person posts (V1.1, default 1 000 TND). bankCreateControl: how a
 * movement created from a bank line above that limit is controlled (NONE, REVIEW default, APPROVAL). Read with
 * CASH_READ, changed with ORG_SETTINGS (the gérant); every change is logged with the old and new values.
 */
@Service
public class CashSettingsService {

    /** gapTolerance (D144): a count gap up to this amount is written off at once; null on update = unchanged. */
    /** requireRib (D145): a bank transfer needs an approved RIB; null on update = unchanged. */
    /** partnerTransferLimit (D354): above this total of 30 days, only the gérant sends money to the account of a partner; null on update = unchanged. */
    /** smallGapTotal (T350): total of 30 days of the small missing amounts accepted without a decision; null on update = unchanged. */
    /** buyersCreateParty (D219): who orders or enters invoices may create a supplier; null on update = unchanged. */
    public record CashSettings(BigDecimal selfPostLimit, String bankCreateControl, BigDecimal gapTolerance, Boolean requireRib, Boolean buyersCreateParty, BigDecimal partnerTransferLimit, BigDecimal smallGapTotal) {
        @com.fasterxml.jackson.annotation.JsonCreator
        public CashSettings {}

        public CashSettings(BigDecimal selfPostLimit, String bankCreateControl) {
            this(selfPostLimit, bankCreateControl, null, null, null, null, null);
        }

        public CashSettings(BigDecimal selfPostLimit, String bankCreateControl, BigDecimal gapTolerance) {
            this(selfPostLimit, bankCreateControl, gapTolerance, null, null, null, null);
        }
    }

    static final Set<String> CONTROLS = Set.of("NONE", "REVIEW", "APPROVAL");

    private final JdbcTemplate jdbc;
    private final AppUserRepository users;
    private final LedgerRules rules;
    private final EventLogService audit;
    private final PartnerTransfers partners;

    public CashSettingsService(JdbcTemplate jdbc, AppUserRepository users, LedgerRules rules, EventLogService audit, PartnerTransfers partners) {
        this.partners = partners;
        this.jdbc = jdbc;
        this.users = users;
        this.rules = rules;
        this.audit = audit;
    }

    public CashSettings get(Authentication auth) {
        AppUser me = me(auth);
        return new CashSettings(rules.selfPostLimit(me.getOrgId()), rules.bankCreateControl(me.getOrgId()),
                rules.gapTolerance(me.getOrgId()), jdbc.queryForObject(
                        "select exists (select 1 from company_profile where org_id = ? and require_rib)", Boolean.class, me.getOrgId()),
                jdbc.queryForObject("select not exists (select 1 from company_profile where org_id = ? and not buyers_create_party)", Boolean.class, me.getOrgId()),
                partners.limit(me.getOrgId()), rules.smallGapTotal(me.getOrgId()));
    }

    @Transactional
    public CashSettings update(Authentication auth, CashSettings req) {
        AppUser me = me(auth);
        if (req == null || req.selfPostLimit() == null || req.bankCreateControl() == null) {
            throw new BadRequestException("SETTINGS_REQUIRED", "Indiquez le seuil et le contrôle des lignes bancaires.");
        }
        BigDecimal limit = req.selfPostLimit();
        if (limit.signum() < 0 || limit.compareTo(new BigDecimal("100000000")) > 0) {
            throw new BadRequestException("LIMIT_INVALID", "Le seuil doit être entre 0 et 100 000 000 TND.");
        }
        String control = req.bankCreateControl().trim().toUpperCase(Locale.ROOT);
        if (!CONTROLS.contains(control)) {
            throw new BadRequestException("CONTROL_INVALID", "Contrôle inconnu : " + req.bankCreateControl());
        }
        CashSettings before = get(auth);
        BigDecimal tolerance = req.gapTolerance() == null ? before.gapTolerance() : req.gapTolerance();
        if (tolerance.signum() < 0 || tolerance.compareTo(new BigDecimal("1000")) > 0) {
            throw new BadRequestException("TOLERANCE_INVALID", "La tolérance d'écart de caisse doit être entre 0 et 1 000 TND.");
        }
        boolean requireRib = req.requireRib() == null ? before.requireRib() : req.requireRib();
        boolean buyers = req.buyersCreateParty() == null ? before.buyersCreateParty() : req.buyersCreateParty();
        BigDecimal partner = req.partnerTransferLimit() == null ? before.partnerTransferLimit() : req.partnerTransferLimit();
        if (partner.signum() < 0 || partner.compareTo(new BigDecimal("100000000")) > 0) {
            throw new BadRequestException("LIMIT_INVALID", "Le montant vers le compte d'un associé doit être entre 0 et 100 000 000 TND.");
        }
        // A total smaller than one accepted gap would say two different things: it follows the gap.
        BigDecimal small = (req.smallGapTotal() == null ? before.smallGapTotal() : req.smallGapTotal()).max(tolerance);
        if (small.compareTo(new BigDecimal("100000000")) > 0) throw new BadRequestException("LIMIT_INVALID", "Le total des petits manques doit être entre 0 et 100 000 000 TND.");
        int n = jdbc.update("""
                update company_profile set cash_self_post_limit = ?, bank_create_control = ?, cash_gap_tolerance = ?,
                       require_rib = ?, buyers_create_party = ?, partner_transfer_limit = ?, cash_small_gap_total = ?, updated_at = now()
                 where org_id = ?
                """, limit, control, tolerance, requireRib, buyers, partner, small, me.getOrgId());
        if (n == 0) {
            throw new BusinessRuleException("COMPANY_PROFILE_MISSING",
                    "Complétez d'abord la fiche Entreprise, puis réglez les règles de trésorerie.");
        }
        audit.log("CASH_SETTINGS_CHANGED", "company_profile", me.getOrgId(),
                "{\"selfPostLimit\":[" + before.selfPostLimit() + "," + limit + "],\"bankCreateControl\":[\""
                        + before.bankCreateControl() + "\",\"" + control + "\"],\"gapTolerance\":[" + before.gapTolerance()
                        + "," + tolerance + "],\"requireRib\":[" + before.requireRib() + "," + requireRib
                        + "],\"buyersCreateParty\":[" + before.buyersCreateParty() + "," + buyers + "],\"partnerTransferLimit\":[" + before.partnerTransferLimit() + "," + partner + "],\"smallGapTotal\":[" + before.smallGapTotal() + "," + small + "]}");
        return new CashSettings(limit, control, tolerance, requireRib, buyers, partner, small);
    }

    private AppUser me(Authentication auth) {
        return users.findByEmail(auth.getName())
                .orElseThrow(() -> new IllegalStateException("Unknown user: " + auth.getName()));
    }
}
