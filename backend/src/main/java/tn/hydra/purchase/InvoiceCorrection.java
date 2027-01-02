package tn.hydra.purchase;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.audit.EventLogService;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.exception.BadRequestException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.user.AppUser;
import tn.hydra.user.AppUserRepository;

import java.math.BigDecimal;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * T459 (docs/modules/purchase/corriger-une-facture.md): a wrong invoice, found after a day, after the closing or after the payment, is corrected in one act.
 * The right invoice is a new draft with the same paper; the old one is cancelled and stays readable; the money already paid follows, to the millime.
 */
@Service
public class InvoiceCorrection {

    /** invoice: the whole right invoice, as « Nouvelle facture » sends it. */
    public record Request(String reason, FactureService.CreateFactureRequest invoice) {}

    private record Share(UUID movement, BigDecimal paid, BigDecimal withheld) {}

    private final JdbcTemplate jdbc;
    private final AppUserRepository users;
    private final FactureService invoices;
    private final EventLogService audit;

    public InvoiceCorrection(JdbcTemplate jdbc, AppUserRepository users, FactureService invoices, EventLogService audit) {
        this.jdbc = jdbc;
        this.users = users;
        this.invoices = invoices;
        this.audit = audit;
    }

    @Transactional
    public UUID correct(Authentication auth, UUID old, Request r) {
        AppUser me = users.findByEmail(auth.getName()).orElseThrow();
        FactureService.FactureResponse was = invoices.detail(auth, old);
        if (r == null || r.invoice() == null) throw new BadRequestException("CORRECTION_EMPTY", "Écrivez la facture juste.");
        String reason = r.reason() == null ? "" : r.reason().trim();
        if (reason.length() < 3 || reason.length() > 300) throw new BadRequestException("CORRECTION_REASON", "Écrivez ce qui était faux.");
        Map<String, Object> f = jdbc.queryForList("select status, sub_contract_id, credit_of, document_id from facture where id = ? and org_id = ? for no key update", old, me.getOrgId())
                .stream().findFirst().orElseThrow(() -> new ResourceNotFoundException("FACTURE_NOT_FOUND", "Facture introuvable"));
        if ("CANCELLED".equals(f.get("status"))) throw new BusinessRuleException("FACTURE_CANCELLED", "Cette facture est déjà annulée ou corrigée.");
        if (f.get("credit_of") != null) throw new BusinessRuleException("CORRECT_CREDIT", "C'est un avoir : annulez-le, puis écrivez-le à nouveau depuis sa facture.");
        if (!was.credits().isEmpty()) throw new BusinessRuleException("FACTURE_HAS_CREDIT", "L'avoir " + was.credits().getFirst().reference() + " diminue cette facture : annulez-le d'abord.");
        if (!jdbc.queryForList("select 1 from payment_allocation_state where facture_id = ? and org_id = ? and state = 'IN_PROGRESS'", old, me.getOrgId()).isEmpty()) {
            throw new BusinessRuleException("FACTURE_PAYMENT_WAITS", "Un paiement de cette facture attend sa validation : faites-le refuser, ou attendez-le, puis corrigez la facture.");
        }
        List<Share> shares = jdbc.query("""
                select a.movement_id, a.amount, coalesce(w.amount, 0) from payment_allocation_state a join cash_movement m on m.id = a.movement_id
                  left join payment_withholding w on w.movement_id = a.movement_id and w.facture_id = a.facture_id
                 where a.facture_id = ? and a.org_id = ? and a.state = 'PAID' order by m.movement_date, m.created_at, m.id
                """, (rs, i) -> new Share(rs.getObject(1, UUID.class), rs.getBigDecimal(2), rs.getBigDecimal(3)), old, me.getOrgId());
        if (!shares.isEmpty() && f.get("sub_contract_id") != null) {
            throw new BusinessRuleException("CORRECT_SUBCONTRACT", "Cette facture est réglée par le compte du sous-traitant : corrigez son attachement, ou contre-passez d'abord le paiement.");
        }
        if (!shares.isEmpty() && was.supplierPartyId() != null && !was.supplierPartyId().equals(r.invoice().supplierPartyId())) {
            throw new BusinessRuleException("CORRECT_SUPPLIER", "L'argent est parti chez " + was.supplierName() + " : pour un autre fournisseur, contre-passez d'abord le paiement.");
        }

        FactureService.FactureResponse right = invoices.create(auth, r.invoice(), old, reason);
        BigDecimal free = follow(me, old, right, shares);
        List<UUID> papers = jdbc.queryForList("select id from site_entry where facture_id = ? and org_id = ? and status = 'ACCEPTED'", UUID.class, old, me.getOrgId());
        jdbc.update("update facture set status = 'CANCELLED', updated_at = now() where id = ?", old);
        // The paper, who handed it in, the chantier it is charged to and its machine: nobody does this work twice.
        jdbc.update("update facture set document_id = coalesce(document_id, ?) where id = ?", f.get("document_id"), right.id());
        for (UUID p : papers) jdbc.update("update site_entry set status = 'ACCEPTED', decided_by = ?, decided_at = now(), facture_id = ? where id = ? and status = 'PENDING'", me.getId(), right.id(), p);
        if (java.util.Objects.equals(was.projectId(), right.projectId())) {
            jdbc.update("""
                    insert into cost_key (org_id, facture_id, project_id, place, lot, article_key, article_label, nature, percent, created_by)
                    select org_id, ?, project_id, place, lot, article_key, article_label, nature, percent, ? from cost_key k
                     where facture_id = ? and org_id = ? and not exists (select 1 from cost_key n where n.facture_id = ?)
                    """, right.id(), me.getId(), old, me.getOrgId(), right.id());
        }
        jdbc.update("insert into machine_paper (org_id, resource_id, facture_id, what, hours, from_day, to_day, created_by) select org_id, resource_id, ?, what, hours, from_day, to_day, ? from machine_paper where facture_id = ? and org_id = ? and amount is null",
                right.id(), me.getId(), old, me.getOrgId());
        audit.log("STOCK_FACTURE_CORRECTED", "facture", right.id(), "{\"oldId\":\"" + old + "\",\"before\":" + was.amountTtc() + ",\"after\":" + right.amountTtc() + ",\"paid\":" + !shares.isEmpty() + ",\"withoutInvoice\":" + free + "}");
        return right.id();
    }

    /** CF4, CF5: what was paid settles the right invoice, the oldest payment first. What it does not need is returned: this money is then paid without an invoice. */
    private BigDecimal follow(AppUser me, UUID old, FactureService.FactureResponse right, List<Share> shares) {
        BigDecimal left = (right.amountTtc() == null ? BigDecimal.ZERO : right.amountTtc()).subtract(right.withheldAmount() == null ? BigDecimal.ZERO : right.withheldAmount()), free = BigDecimal.ZERO;
        for (Share s : shares) {
            BigDecimal share = s.paid().min(left.subtract(s.withheld()));
            if (share.signum() <= 0 && s.withheld().signum() > 0) {
                throw new BusinessRuleException("CORRECT_WITHHELD", "La retenue à la source gardée sur un paiement (" + tnd(s.withheld()) + " TND) ne tient plus dans la facture juste : contre-passez d'abord ce paiement.");
            }
            if (share.signum() <= 0) jdbc.update("delete from payment_allocation where facture_id = ? and movement_id = ? and org_id = ?", old, s.movement(), me.getOrgId());
            else {
                jdbc.update("update payment_allocation set facture_id = ?, amount = ? where facture_id = ? and movement_id = ? and org_id = ?", right.id(), share, old, s.movement(), me.getOrgId());
                if (s.withheld().signum() > 0) jdbc.update("update payment_withholding set facture_id = ? where facture_id = ? and movement_id = ? and org_id = ?", right.id(), old, s.movement(), me.getOrgId());
                left = left.subtract(share).subtract(s.withheld());
            }
            free = free.add(s.paid().subtract(share.max(BigDecimal.ZERO)));
        }
        return free;
    }

    private static String tnd(BigDecimal v) {
        DecimalFormatSymbols s = new DecimalFormatSymbols(Locale.FRANCE);
        s.setGroupingSeparator('\u00a0');
        return new DecimalFormat("#,##0.000", s).format(v);
    }
}
