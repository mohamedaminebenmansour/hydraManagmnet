package tn.hydra.purchase;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;
import tn.hydra.audit.EventLogService;
import tn.hydra.process.ApprovalRuleService;
import tn.hydra.process.ProcessService;
import tn.hydra.process.ProcessSubjectHandler;
import tn.hydra.process.RuleMatcher;
import tn.hydra.purchase.domain.PurchaseOrder;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * F7 (doc 36 P10, D135): the visa of a purchase order (BC), on the shared {@code process_*} engine.
 * <ul>
 *   <li>{@link #submit}: on « Confirmer », the BC amount (Σ quantity × unit price) is matched against the
 *       {@code PURCHASE_ORDER} rules. No rule (below 5 000 TND by default) → the caller confirms directly.
 *       A rule → the visa starts and the BC waits in PENDING_APPROVAL (« En visa »).</li>
 *   <li>{@link #onApproved}: last visa given → CONFIRMED. {@link #onRejected}: refused → back to DRAFT, the
 *       reason stays in the visa history.</li>
 *   <li>{@link #withdraw}: the BC is cancelled while waiting → its visa stops.</li>
 * </ul>
 * V1.0 (D138, owner research 17/12/2026): the amount compared with the threshold is the <b>30-day total</b> of the
 * same supplier on the same chantier ({@link #cumulative}), so splitting a purchase into small BCs does not
 * avoid the visa.
 * D354: an order without a price takes the circuit of the largest amounts; a price that comes later or goes up is asked again ({@link OrderPrices}).
 * The engine is looked up lazily: it calls this class back when a visa ends.
 */
@Component
public class PurchaseOrderApproval implements ProcessSubjectHandler {

    public static final String SUBJECT = "PURCHASE_ORDER";

    private final JdbcTemplate jdbc;
    private final ApprovalRuleService rules;
    private final ObjectProvider<ProcessService> processes;
    private final EventLogService audit;
    private final tn.hydra.common.numbering.DocumentNumbering numbering;

    public PurchaseOrderApproval(JdbcTemplate jdbc, ApprovalRuleService rules,
                                 ObjectProvider<ProcessService> processes, EventLogService audit,
                                 tn.hydra.common.numbering.DocumentNumbering numbering) {
        this.numbering = numbering;
        this.jdbc = jdbc;
        this.rules = rules;
        this.processes = processes;
        this.audit = audit;
    }

    @Override
    public String subjectType() {
        return SUBJECT;
    }

    /** D354: the price of a line is not known, so the amount may be any amount: the circuit of the largest ones. */
    static final BigDecimal UNKNOWN = new BigDecimal("999999999999.000");

    /** Real amount of a BC (V200): ordered, or more when its delivery or its invoice says so. A line without any price counts 0. */
    public BigDecimal amount(UUID orgId, UUID bcId) {
        return jdbc.queryForList("select hydra_order_amount(id) from purchase_order where id = ? and org_id = ?", BigDecimal.class, bcId, orgId).stream().findFirst().orElse(BigDecimal.ZERO);
    }

    /** A line was ordered without a price. 0 is a price: free of charge. */
    private boolean unpriced(UUID orgId, UUID bcId) {
        return Boolean.TRUE.equals(jdbc.queryForObject("select exists (select 1 from purchase_order_line where purchase_order_id = ? and org_id = ? and unit_price is null)", Boolean.class, bcId, orgId));
    }

    /** Days looked back for the cumulative threshold (D138). */
    public static final int CUMUL_DAYS = 30;

    /**
     * D138: this BC + the other BCs of the same supplier and chantier dated within {@value #CUMUL_DAYS} days before or
     * after this BC's date (so a back-dated BC counts too, `47` M4) that are waiting for a visa, confirmed or closed. A BC without supplier counts alone.
     */
    public BigDecimal cumulative(PurchaseOrder po) {
        return cumulative(po.getOrgId(), po.getId(), po.getProjectId(), po.getSupplierPartyId(), po.getOrderedAt());
    }

    private BigDecimal cumulative(UUID org, UUID id, UUID project, UUID supplier, LocalDate orderedAt) { return cumulative(amount(org, id), org, id, project, supplier, orderedAt); }

    private BigDecimal cumulative(BigDecimal own, UUID org, UUID id, UUID project, UUID supplier, LocalDate orderedAt) {
        if (supplier == null) return own;
        BigDecimal others = jdbc.queryForObject("""
                select coalesce(sum(hydra_order_amount(p.id)), 0) from purchase_order p
                 where p.org_id = ? and p.project_id = ? and p.supplier_party_id = ? and p.id <> ?
                   and p.status in ('PENDING_APPROVAL', 'CONFIRMED', 'CLOSED')
                   and p.ordered_at between ?::date - ? and ?::date + ?
                """, BigDecimal.class, org, project, supplier, id, orderedAt, CUMUL_DAYS, orderedAt, CUMUL_DAYS);
        return others == null ? own : own.add(others);
    }

    /** T163: the level that decides is chosen with the same total as the circuit itself. */
    @Override
    public BigDecimal decidedAmount(UUID subjectId, UUID orgId) {
        BigDecimal asked = jdbc.queryForList("select asked_amount from process_instance where org_id = ? and subject_type = ? and subject_id = ? and status = 'RUNNING'",
                BigDecimal.class, orgId, SUBJECT, subjectId).stream().filter(java.util.Objects::nonNull).findFirst().orElse(null);
        if (asked == null && unpriced(orgId, subjectId)) return UNKNOWN;
        return jdbc.query("select project_id, supplier_party_id, ordered_at from purchase_order where id = ? and org_id = ?",
                (rs, i) -> cumulative(asked == null ? amount(orgId, subjectId) : asked, orgId, subjectId, rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getObject(3, LocalDate.class)),
                subjectId, orgId).stream().findFirst().orElse(null);
    }

    /** What the checks said at the confirmation, accepted with a warning or a reason. */
    @Override
    public List<String> doubts(UUID subjectId, UUID orgId, OffsetDateTime since) {
        return jdbc.queryForList("select distinct message from control_pass where org_id = ? and subject_type = 'purchase_order' and subject_id = ? and passed_at >= ? order by message",
                String.class, orgId, subjectId, since);
    }

    /**
     * `47` C: two BCs of the same supplier and chantier confirmed at the same moment wait for each other, so the
     * second one sees the first in its total. Released at the end of the transaction.
     */
    void lockCumul(PurchaseOrder po) {
        if (po.getSupplierPartyId() == null) return;
        jdbc.queryForList("select pg_advisory_xact_lock(hashtextextended(?, 0))::text",
                "bc-cumul|" + po.getOrgId() + "|" + po.getProjectId() + "|" + po.getSupplierPartyId());
    }

    /** T103: a visa rule of the company covers this order, so somebody else sees it before it goes. */
    public boolean covered(PurchaseOrder po) {
        return rule(po, amount(po.getOrgId(), po.getId()), unpriced(po.getOrgId(), po.getId())).isPresent();
    }

    /** The circuit of this order if it costs this much, with the others of its 30 days. unknown: its price is not known, so the longest circuit first. */
    Optional<UUID> rule(PurchaseOrder po, BigDecimal own, boolean unknown) {
        BigDecimal total = cumulative(own, po.getOrgId(), po.getId(), po.getProjectId(), po.getSupplierPartyId(), po.getOrderedAt());
        Optional<UUID> longest = unknown ? rules.findRule(po.getOrgId(), SUBJECT, new RuleMatcher.PaymentFacts(po.getProjectId(), UNKNOWN, null, null)) : Optional.empty();
        return longest.isPresent() ? longest : rules.findRule(po.getOrgId(), SUBJECT, new RuleMatcher.PaymentFacts(po.getProjectId(), total, null, null));
    }

    /** permission: the right of who asks, on the chantier. amount null: not known. */
    void start(Authentication auth, PurchaseOrder po, UUID rule, BigDecimal amount, String permission) {
        processes.getObject().startByTemplateId(auth, po.getProjectId(), rule, SUBJECT, po.getId(), permission, amount);
    }

    /** @return true if a visa was started (the BC must go to PENDING_APPROVAL), false to confirm directly. */
    public boolean submit(Authentication auth, PurchaseOrder po) {
        BigDecimal amount = amount(po.getOrgId(), po.getId());
        lockCumul(po);
        BigDecimal cumulative = cumulative(po);
        boolean unknown = unpriced(po.getOrgId(), po.getId());
        Optional<UUID> rule = rule(po, amount, unknown);
        if (rule.isEmpty()) return false;
        start(auth, po, rule.get(), unknown ? null : amount, "PURCHASE_WRITE");
        audit.log("STOCK_BC_SUBMITTED", "purchase_order", po.getId(),
                "{\"amount\":" + amount + ",\"cumulative\":" + cumulative + (unknown ? ",\"withoutPrice\":true" : "")
                        + ",\"templateId\":\"" + rule.get() + "\"}");
        return true;
    }

    @Override
    public void onApproved(UUID subjectId, UUID orgId, UUID approvedBy) {
        // F8 (D136): the legal number is given now, inside the last visa's transaction.
        java.util.List<String> found = jdbc.query(
                "select project_id, ordered_at from purchase_order where id = ? and org_id = ? and status = 'PENDING_APPROVAL' for update",
                (rs, i) -> numbering.nextOrder(orgId, rs.getObject(1, UUID.class), rs.getDate(2).toLocalDate().getYear()), subjectId, orgId);
        if (found.isEmpty()) {              // confirmed already: this was its new price (OrderPrices)
            audit.log("STOCK_BC_PRICE_APPROVED", "purchase_order", subjectId, "{\"approvedBy\":\"" + approvedBy + "\"}");
            return;
        }
        String number = found.getFirst();
        int n = jdbc.update("""
                update purchase_order set status = 'CONFIRMED', number = ?, updated_at = now()
                 where id = ? and org_id = ? and status = 'PENDING_APPROVAL'
                """, number, subjectId, orgId);
        if (n > 0) {
            audit.log("STOCK_BC_APPROVED", "purchase_order", subjectId,
                    "{\"approvedBy\":\"" + approvedBy + "\",\"number\":\"" + number + "\"}");
        }
    }

    @Override
    public void onRejected(UUID subjectId, UUID orgId, UUID rejectedBy, String reason) {
        int n = jdbc.update("""
                update purchase_order set status = 'DRAFT', updated_at = now()
                 where id = ? and org_id = ? and status = 'PENDING_APPROVAL'
                """, subjectId, orgId);
        if (n > 0) {
            audit.log("STOCK_BC_REJECTED", "purchase_order", subjectId,
                    "{\"rejectedBy\":\"" + rejectedBy + "\",\"reason\":" + json(reason) + "}");
        } else {                            // the new price of a confirmed order: the order stays, its invoice keeps waiting
            audit.log("STOCK_BC_PRICE_REJECTED", "purchase_order", subjectId,
                    "{\"rejectedBy\":\"" + rejectedBy + "\",\"reason\":" + json(reason) + "}");
        }
    }

    /** The BC is cancelled while « En visa »: stop its visa (pending steps skipped, instance cancelled). */
    public void withdraw(UUID orgId, UUID bcId, UUID userId) { withdraw(orgId, bcId, userId, "Bon de commande annulé"); }

    void withdraw(UUID orgId, UUID bcId, UUID userId, String why) {
        jdbc.update("""
                update process_step_instance set status = 'SKIPPED', completed_by = ?, completed_at = now(),
                       comment = ?
                 where status = 'PENDING' and instance_id in (
                       select id from process_instance
                        where org_id = ? and subject_type = ? and subject_id = ? and status = 'RUNNING')
                """, userId, why, orgId, SUBJECT, bcId);
        int n = jdbc.update("""
                update process_instance set status = 'CANCELLED', updated_at = now()
                 where org_id = ? and subject_type = ? and subject_id = ? and status = 'RUNNING'
                """, orgId, SUBJECT, bcId);
        if (n > 0) {
            audit.log("STOCK_BC_VISA_WITHDRAWN", "purchase_order", bcId, "{\"by\":\"" + userId + "\"}");
        }
    }

    private static String json(String s) {
        if (s == null) return "null";
        StringBuilder b = new StringBuilder("\"");
        for (char c : s.toCharArray()) {
            switch (c) {
                case '"' -> b.append("\\\"");
                case '\\' -> b.append("\\\\");
                case '\n' -> b.append("\\n");
                case '\r' -> b.append("\\r");
                case '\t' -> b.append("\\t");
                default -> { if (c < 0x20) b.append(String.format("\\u%04x", (int) c)); else b.append(c); }
            }
        }
        return b.append('"').toString();
    }
}
