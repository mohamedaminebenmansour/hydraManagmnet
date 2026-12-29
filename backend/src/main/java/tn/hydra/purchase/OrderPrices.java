package tn.hydra.purchase;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.audit.EventLogService;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.purchase.domain.PurchaseOrder;
import tn.hydra.purchase.domain.PurchaseOrderStatus;
import tn.hydra.purchase.match.MatchRule;
import tn.hydra.purchase.repository.PurchaseOrderRepository;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

/**
 * D354 (docs/modules/purchase/README.md, « Le prix qui change »): a confirmed order whose price comes later, on its delivery or on its invoice, or goes up. If the new amount
 * needs an approval, the approval is asked again, by HYDRA, through the circuits of the orders. The order stays confirmed; the invoice waits.
 */
@Service
public class OrderPrices {

    /** The invoice waits for this approval. The caller asks it once the refusal is rolled back ({@link #ask}). */
    public static final class ToApprove extends BusinessRuleException {
        private final UUID order;
        private final BigDecimal amount;

        ToApprove(UUID order, BigDecimal amount, String message) {
            super("ORDER_PRICE_TO_APPROVE", message);
            this.order = order;
            this.amount = amount;
        }

        public UUID order() { return order; }

        public BigDecimal amount() { return amount; }
    }

    private final JdbcTemplate jdbc;
    private final PurchaseOrderRepository orders;
    private final PurchaseOrderApproval approval;
    private final MatchRule accepted;
    private final EventLogService audit;

    public OrderPrices(JdbcTemplate jdbc, PurchaseOrderRepository orders, PurchaseOrderApproval approval, MatchRule accepted, EventLogService audit) {
        this.jdbc = jdbc;
        this.orders = orders;
        this.approval = approval;
        this.accepted = accepted;
        this.audit = audit;
    }

    /** A delivery line received its price: the approval is asked in the same transaction. A delivery without an order has nothing to compare. */
    @Transactional
    public void priced(Authentication auth, AppUser me, UUID deliveryLine) {
        jdbc.queryForList("select o.purchase_order_id from bon_livraison_line d join purchase_order_line o on o.id = d.bc_line_id where d.id = ? and d.org_id = ?", UUID.class, deliveryLine, me.getOrgId())
                .forEach(order -> ask(auth, me, order, approval.amount(me.getOrgId(), order), "PURCHASE_WRITE"));
    }

    /** Called inside the validation, once the invoice counts: it is refused while the amount it gives to its order is not approved. */
    void accept(AppUser me, UUID facture) {
        for (UUID id : jdbc.queryForList("""
                select bc_id from facture where id = ? and org_id = ? and bc_id is not null
                union select o.purchase_order_id from facture_line l left join bon_livraison_line d on d.id = l.bl_line_id join purchase_order_line o on o.id = coalesce(l.bc_line_id, d.bc_line_id)
                 where l.facture_id = ? and l.org_id = ? order by 1
                """, UUID.class, facture, me.getOrgId(), facture, me.getOrgId())) {
            PurchaseOrder po = orders.findByIdAndOrgId(id, me.getOrgId()).orElseThrow();
            approval.lockCumul(po);
            BigDecimal now = approval.amount(me.getOrgId(), id), before = approved(me.getOrgId(), id);
            if (needed(po, now, before).isEmpty()) continue;
            String name = jdbc.queryForObject("select coalesce(number, reference, 'sans numéro') from purchase_order where id = ?", String.class, id);
            String no = refused(me, id, now);
            if (no != null) throw new ToApprove(id, now, "Avec cette facture, la commande " + name + " coûte " + tnd(now) + " TND HT. " + no
                    + " Corrigez le prix de la facture avec le fournisseur, ou le gérant peut demander ce prix encore une fois.");
            throw new ToApprove(id, now, "Avec cette facture, la commande " + name + " coûte " + tnd(now) + " TND HT ; " + tnd(before)
                    + " TND sont approuvés. L'approbation du nouveau prix est demandée : validez la facture quand elle est donnée.");
        }
    }

    /** After {@link ToApprove}: the invoice is a draft again, and HYDRA asks. */
    @Transactional
    public void ask(Authentication auth, AppUser me, UUID order, BigDecimal amount) { ask(auth, me, order, amount, "INVOICE_WRITE"); }

    private void ask(Authentication auth, AppUser me, UUID order, BigDecimal amount, String permission) {
        jdbc.queryForList("select id from purchase_order where id = ? and org_id = ? for no key update", order, me.getOrgId());
        PurchaseOrder po = orders.findByIdAndOrgId(order, me.getOrgId()).orElseThrow();
        approval.lockCumul(po);
        BigDecimal before = approved(me.getOrgId(), order);
        Optional<UUID> rule = needed(po, amount, before);
        if (rule.isEmpty() || refused(me, order, amount) != null) return;
        List<BigDecimal> waiting = jdbc.queryForList("select coalesce(asked_amount, 0) from process_instance where org_id = ? and subject_type = ? and subject_id = ? and status = 'RUNNING'",
                BigDecimal.class, me.getOrgId(), PurchaseOrderApproval.SUBJECT, order);
        if (waiting.stream().anyMatch(w -> w.compareTo(amount) >= 0)) return;                    // asked once
        if (!waiting.isEmpty()) approval.withdraw(me.getOrgId(), order, me.getId(), "Le prix a encore monté : une nouvelle demande la remplace");
        approval.start(auth, po, rule.get(), amount, permission);
        audit.log("STOCK_BC_PRICE_TO_APPROVE", "purchase_order", order, "{\"approved\":" + before + ",\"amount\":" + amount + "}");
    }

    /** T350: this price was refused already, by whom and why; it is not asked again until it changes. Null: not refused, or the gérant asks. */
    private String refused(AppUser me, UUID order, BigDecimal amount) {
        if (Boolean.TRUE.equals(me.getIsOwner())) return null;
        return jdbc.queryForList("""
                select 'Ce prix a été refusé' || coalesce(' par ' || coalesce(u.full_name, u.email), '') || ' le ' || to_char(coalesce(s.completed_at, i.updated_at) at time zone 'Africa/Tunis', 'DD/MM/YYYY')
                       || coalesce(' : « ' || nullif(btrim(s.comment), '') || ' »', '') || '.'
                  from process_instance i
                  left join lateral (select x.completed_by, x.completed_at, x.comment from process_step_instance x where x.instance_id = i.id and x.status = 'REJECTED' order by x.completed_at desc limit 1) s on true
                  left join app_user u on u.id = s.completed_by
                 where i.org_id = ? and i.subject_type = ? and i.subject_id = ? and i.status = 'REJECTED' and i.asked_amount = ?
                 order by i.updated_at desc limit 1
                """, String.class, me.getOrgId(), PurchaseOrderApproval.SUBJECT, order, amount).stream().findFirst().orElse(null);
    }

    /** The circuit to ask, or empty: not a confirmed order, not more than approved (the difference the company accepts on an invoice is not a new price), or an amount nobody has to approve. */
    private Optional<UUID> needed(PurchaseOrder po, BigDecimal now, BigDecimal before) {
        if (po.getStatus() != PurchaseOrderStatus.CONFIRMED && po.getStatus() != PurchaseOrderStatus.CLOSED) return Optional.empty();
        MatchRule.Rule r = accepted.of(po.getOrgId());
        BigDecimal small = before.multiply(r.pricePct()).movePointLeft(2).min(r.priceMax());
        return now.compareTo(before.add(small)) <= 0 ? Optional.empty() : approval.rule(po, now, false);
    }

    /** What was ordered with a price, or the highest amount an approval was given for. */
    private BigDecimal approved(UUID org, UUID order) {
        return jdbc.queryForObject("""
                select greatest((select coalesce(sum(l.qty_ordered * coalesce(l.unit_price, 0)), 0) from purchase_order_line l where l.purchase_order_id = ? and l.org_id = ?),
                                (select coalesce(max(i.asked_amount), 0) from process_instance i where i.org_id = ? and i.subject_type = ? and i.subject_id = ? and i.status = 'COMPLETED'))
                """, BigDecimal.class, order, org, org, PurchaseOrderApproval.SUBJECT, order);
    }

    private static String tnd(BigDecimal amount) {
        DecimalFormatSymbols s = new DecimalFormatSymbols(Locale.FRANCE);
        s.setGroupingSeparator(' ');
        s.setDecimalSeparator(',');
        return new DecimalFormat("#,##0.000", s).format(amount);
    }
}
