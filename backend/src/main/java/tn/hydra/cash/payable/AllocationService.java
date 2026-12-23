package tn.hydra.cash.payable;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.audit.EventLogService;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * V1.3 (R7, D143, docs/modules/tresorerie.md T12): which payment pays which invoice, and never more than what is left.
 * The invoice row is locked before the sum is read, so two payments prepared at the same moment cannot both pass.
 * Lock order everywhere: movement, then invoice, then cash box. {@code CashService} only calls these methods (BE-04).
 */
@Service
public class AllocationService {

    private final JdbcTemplate jdbc;
    private final EventLogService audit;

    public AllocationService(JdbcTemplate jdbc, EventLogService audit) {
        this.jdbc = jdbc;
        this.audit = audit;
    }

    /** A new payment (OUT, still a draft) for an invoice: the whole amount goes to it. */
    @Transactional
    public void allocateNew(AppUser me, UUID movementId, UUID factureId, UUID partyId, BigDecimal amount) {
        Map<String, Object> facture = lockPayable(me.getOrgId(), factureId);
        UUID supplier = (UUID) facture.get("supplier_party_id");
        checkSupplier(supplier, partyId);
        if (partyId == null && supplier != null) {
            jdbc.update("update cash_movement set party_id = ? where id = ? and org_id = ?",
                    supplier, movementId, me.getOrgId());
        }
        checkLeft(left(me.getOrgId(), factureId, movementId), amount);
        insert(me, factureId, movementId, amount);
    }

    /** An advance already paid (or being approved) without an invoice, linked once the invoice has arrived. */
    @Transactional
    public BigDecimal link(AppUser me, UUID movementId, UUID factureId) {
        List<Map<String, Object>> rows = jdbc.queryForList("""
                select m.movement_type, m.status, m.amount, m.party_id, m.project_id, m.reverses_id,
                       exists (select 1 from cash_movement r where r.reverses_id = m.id) as reversed,
                       exists (select 1 from process_instance i
                                where i.id = m.process_instance_id and i.status = 'RUNNING') as in_visa
                  from cash_movement m where m.id = ? and m.org_id = ? for update of m
                """, movementId, me.getOrgId());
        if (rows.isEmpty()) throw new ResourceNotFoundException("MOVEMENT_NOT_FOUND", "Paiement introuvable");
        Map<String, Object> m = rows.get(0);
        boolean live = "POSTED".equals(m.get("status"))
                || "DRAFT".equals(m.get("status")) && Boolean.TRUE.equals(m.get("in_visa"));
        if (!"OUT".equals(m.get("movement_type")) || !live || m.get("reverses_id") != null
                || Boolean.TRUE.equals(m.get("reversed"))) {
            throw new BusinessRuleException("PAYMENT_NOT_LINKABLE",
                    "Seul un paiement validé ou en cours de validation peut être lié à une facture.");
        }
        Map<String, Object> facture = lockPayable(me.getOrgId(), factureId);
        checkSupplier((UUID) facture.get("supplier_party_id"), (UUID) m.get("party_id"));
        if (m.get("project_id") != null && !m.get("project_id").equals(facture.get("project_id"))) {
            throw new BusinessRuleException("PAYMENT_FACTURE_PROJECT_MISMATCH",
                    "La facture et le paiement ne sont pas sur le même chantier.");
        }
        Integer already = jdbc.queryForObject(
                "select count(*) from payment_allocation where facture_id = ? and movement_id = ? and org_id = ?",
                Integer.class, factureId, movementId, me.getOrgId());
        if (already != null && already > 0) {
            throw new BusinessRuleException("PAYMENT_ALREADY_LINKED", "Ce paiement est déjà lié à cette facture.");
        }
        BigDecimal linked = jdbc.queryForObject(
                "select coalesce(sum(amount), 0) from payment_allocation where movement_id = ? and org_id = ?",
                BigDecimal.class, movementId, me.getOrgId());
        BigDecimal free = ((BigDecimal) m.get("amount")).subtract(linked);
        // RS7: the tax withheld on this payment settles the invoice too; it goes to the first invoice linked.
        BigDecimal withheld = jdbc.queryForObject("select coalesce(sum(amount), 0) from payment_withholding where movement_id = ? and org_id = ? and facture_id is null",
                BigDecimal.class, movementId, me.getOrgId());
        BigDecimal share = free.min(left(me.getOrgId(), factureId, movementId).subtract(withheld));
        if (share.signum() <= 0) {
            throw new BusinessRuleException("FACTURE_OVERPAID",
                    "Rien à lier : la facture est déjà payée ou le paiement est déjà entièrement lié.");
        }
        insert(me, factureId, movementId, share);
        if (withheld.signum() > 0) {
            jdbc.update("update payment_withholding set facture_id = ? where movement_id = ? and org_id = ? and facture_id is null", factureId, movementId, me.getOrgId());
        }
        audit.log("PAYMENT_LINKED_TO_FACTURE", "cash_movement", movementId,
                "{\"factureId\":\"" + factureId + "\",\"amount\":" + share + "}");
        return share;
    }

    /** Checked once the tax withheld is written (T101), and again when the money leaves: the invoice may have changed since the payment was prepared. */
    public void checkAtPosting(UUID orgId, UUID movementId) {
        List<Map<String, Object>> rows = jdbc.queryForList("""
                select a.facture_id, a.amount + coalesce(w.amount, 0) as amount, m.party_id from payment_allocation a
                  join cash_movement m on m.id = a.movement_id
                  left join payment_withholding w on w.movement_id = a.movement_id and w.facture_id = a.facture_id
                 where a.movement_id = ? and a.org_id = ? order by a.facture_id
                """, movementId, orgId);
        for (Map<String, Object> a : rows) {
            UUID factureId = (UUID) a.get("facture_id");
            Map<String, Object> facture = lockPayable(orgId, factureId);
            checkSupplier((UUID) facture.get("supplier_party_id"), (UUID) a.get("party_id"));
            checkLeft(left(orgId, factureId, movementId), (BigDecimal) a.get("amount"));
        }
    }

    /** What a visa is judging must not change under it: a payment in approval is refused first, then corrected. */
    public void refuseIfInVisa(UUID orgId, UUID movementId) {
        Boolean running = jdbc.queryForObject("""
                select exists (select 1 from cash_movement m join process_instance i on i.id = m.process_instance_id
                                where m.id = ? and m.org_id = ? and i.status = 'RUNNING')
                """, Boolean.class, movementId, orgId);
        if (Boolean.TRUE.equals(running)) {
            throw new BusinessRuleException("MOVEMENT_IN_VISA",
                    "Ce paiement est en cours de validation : faites-le refuser pour pouvoir le corriger.");
        }
    }

    /** A corrected draft: its invoice share follows the new amount (checked when it is posted). */
    public void followDraft(UUID orgId, UUID movementId, BigDecimal amount) {
        jdbc.update("update payment_allocation set amount = ? where movement_id = ? and org_id = ?",
                amount, movementId, orgId);
    }

    private Map<String, Object> lockPayable(UUID orgId, UUID factureId) {
        List<Map<String, Object>> rows = jdbc.queryForList("""
                select status, supplier_party_id, project_id, amount_ttc from facture
                 where id = ? and org_id = ? for no key update
                """, factureId, orgId);
        if (rows.isEmpty()) throw new ResourceNotFoundException("FACTURE_NOT_FOUND", "Facture introuvable");
        Map<String, Object> f = rows.get(0);
        if (!"VALIDATED".equals(f.get("status"))) {
            throw new BusinessRuleException("FACTURE_NOT_VALIDATED", "Seule une facture validée peut être payée.");
        }
        if (f.get("amount_ttc") == null) {
            throw new BusinessRuleException("FACTURE_AMOUNT_REQUIRED",
                    "Cette facture n'a pas de montant TTC : annulez-la et saisissez-la à nouveau.");
        }
        return f;
    }

    /** Net to pay minus every other payment, validated or in approval. */
    private BigDecimal left(UUID orgId, UUID factureId, UUID exceptMovement) {
        return jdbc.queryForObject("""
                select f.amount_ttc - f.withheld_amount
                       - coalesce((select sum(a.amount) from payment_allocation_state a
                                    where a.facture_id = f.id and a.state <> 'NONE' and a.movement_id <> ?), 0)
                       - coalesce((select sum(w.amount) from payment_withholding_state w
                                    where w.facture_id = f.id and w.state <> 'NONE' and w.movement_id <> ?), 0)
                  from facture f where f.id = ? and f.org_id = ?
                """, BigDecimal.class, exceptMovement, exceptMovement, factureId, orgId);
    }

    private static void checkLeft(BigDecimal left, BigDecimal amount) {
        if (amount.compareTo(left) > 0) {
            throw new BusinessRuleException("FACTURE_OVERPAID", left.signum() <= 0
                    ? "Cette facture est déjà entièrement payée ou en cours de paiement."
                    : "Le montant dépasse ce qui reste. Reste à payer : " + tnd(left) + " TND.");
        }
    }

    private static void checkSupplier(UUID supplier, UUID party) {
        if (supplier != null && party != null && !supplier.equals(party)) {
            throw new BusinessRuleException("PAYMENT_SUPPLIER_MISMATCH",
                    "Le bénéficiaire du paiement n'est pas le fournisseur de la facture.");
        }
    }

    private void insert(AppUser me, UUID factureId, UUID movementId, BigDecimal amount) {
        jdbc.update("""
                insert into payment_allocation (org_id, facture_id, movement_id, amount, created_by) values (?, ?, ?, ?, ?)
                """, me.getOrgId(), factureId, movementId, amount, me.getId());
    }

    static String tnd(BigDecimal amount) {
        DecimalFormatSymbols symbols = new DecimalFormatSymbols(Locale.FRANCE);
        symbols.setGroupingSeparator(' ');
        symbols.setDecimalSeparator(',');
        return new DecimalFormat("#,##0.000", symbols).format(amount);
    }
}
