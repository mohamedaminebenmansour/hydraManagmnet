package tn.hydra.dossier;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** T159 (docs/modules/cash/dossier.md DO1): which records belong to the same story. Links only, no right: DossierQuery leaves out what a person may not see. */
@Component
class DossierLinks {

    enum Kind { PAYMENT, INVOICE, ORDER, DELIVERY, CONTRACT, ATTACHMENT, BILL, ENTRY, NEED, MESSAGE, LETTER }

    static final class Found {
        final Set<UUID> payments = new LinkedHashSet<>(), invoices = new LinkedHashSet<>(), orders = new LinkedHashSet<>(), deliveries = new LinkedHashSet<>(),
                contracts = new LinkedHashSet<>(), attachments = new LinkedHashSet<>(), bills = new LinkedHashSet<>(), entries = new LinkedHashSet<>(), needs = new LinkedHashSet<>(), messages = new LinkedHashSet<>(), letters = new LinkedHashSet<>();
    }

    private static final String ALIVE = " and m.status <> 'VOID' and m.reverses_id is null and not exists (select 1 from cash_movement r where r.reverses_id = m.id and r.status = 'POSTED')";

    private static final String SITUATION = "select s.facture_id from facture_situation s join facture i on i.id = s.facture_id and i.status <> 'CANCELLED' where s.org_id = ? and s.attachment_id = any (?)";
    /** T288: the paper of the subcontractor and the bill of the client that hold the same work of the site. */
    private static final String BY_THE_SAME_WORK = "select %s from paper_proof s join paper_proof c on c.entry_id = s.entry_id and c.decompte_id is not null and not c.taken_back and c.released_at is null"
            + " where s.org_id = ? and %s = any (?) and s.attachment_id is not null and not s.taken_back group by 1 order by min(s.created_at)";

    /** DO13: who took the same article from the store of this site since this delivery: the contract of that subcontractor. One store mixes the deliveries, so this is « the same article », never « this very pipe ». */
    private static final String WHO_TOOK_IT = "select distinct c.id from bon_livraison b join bon_livraison_line l on l.bon_livraison_id = b.id join stock_move m on m.org_id = b.org_id and m.item_id = l.item_id and m.project_id = b.project_id"
            + " and (m.move_type = 'OUT' or m.move_type = 'TRANSFER' and exists (select 1 from stock_location h where h.party_id = m.party_id and h.id in (m.to_location_id, m.from_location_id))) and m.reverses_id is null and m.move_date >= coalesce(b.delivered_on, b.received_at::date) and not exists (select 1 from stock_move r where r.reverses_id = m.id)"
            + " join sub_contract c on c.org_id = m.org_id and c.project_id = m.project_id and c.party_id = m.party_id and c.archived_at is null where b.org_id = ? and b.id = any (?) and b.status <> 'CANCELLED'";

    private final JdbcTemplate jdbc;

    DossierLinks(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    Found of(UUID org, Kind kind, UUID id) {
        Found f = new Found();
        switch (kind) {
            case PAYMENT -> payment(org, f, id);
            case INVOICE -> f.invoices.add(id);
            case ORDER -> { f.orders.add(id); orders(org, f); }
            case DELIVERY -> {
                f.deliveries.add(id);
                add(f.orders, "select bc_id from bon_livraison where org_id = ? and id = any (?)", org, f.deliveries);
                add(f.invoices, "select id from facture where org_id = ? and bl_id = any (?) and status <> 'CANCELLED'", org, f.deliveries);
                if (f.invoices.isEmpty()) add(f.invoices, "select id from facture where org_id = ? and bc_id = any (?) and status <> 'CANCELLED'", org, f.orders);
                add(f.contracts, WHO_TOOK_IT, org, f.deliveries);
            }
            case CONTRACT -> {
                f.contracts.add(id);
                add(f.attachments, "select id from sub_attachment where org_id = ? and contract_id = any (?) and archived_at is null", org, f.contracts);
                add(f.invoices, "select id from facture where org_id = ? and sub_contract_id = any (?) and status <> 'CANCELLED'", org, f.contracts);
                add(f.payments, "select m.id from sub_contract c join cash_movement m on m.org_id = c.org_id and m.project_id = c.project_id and m.party_id = c.party_id and m.movement_type = 'OUT'"
                        + " where c.org_id = ? and c.id = any (?)" + ALIVE, org, f.contracts);
            }
            case ATTACHMENT -> {
                f.attachments.add(id);
                add(f.contracts, "select contract_id from sub_attachment where org_id = ? and id = any (?)", org, f.attachments);
                add(f.invoices, SITUATION, org, f.attachments);
            }
            case ENTRY -> {
                f.entries.add(id);
                add(f.invoices, "select facture_id from site_entry where org_id = ? and id = any (?)", org, f.entries);
                add(f.deliveries, "select bl_id from site_entry where org_id = ? and id = any (?)", org, f.entries);
                add(f.payments, "select movement_id from site_entry where org_id = ? and id = any (?)", org, f.entries);
                add(f.orders, "select bc_id from bon_livraison where org_id = ? and id = any (?)", org, f.deliveries);
                add(f.attachments, "select attachment_id from paper_proof where org_id = ? and entry_id = any (?) and not taken_back and released_at is null order by created_at", org, f.entries);
                add(f.invoices, SITUATION, org, f.attachments);
                add(f.bills, "select decompte_id from paper_proof where org_id = ? and entry_id = any (?) and not taken_back and released_at is null order by created_at", org, f.entries);
            }
            case BILL -> { ofBills(org, f, List.of(id)); return f; }
            case LETTER -> f.letters.add(id);
            case NEED -> { f.needs.add(id); needs(org, f); }
            case MESSAGE -> {
                f.messages.add(id);
                add(f.needs, "select target_id from site_message_link where org_id = ? and message_id = any (?) and kind = 'NEED'", org, f.messages);
                needs(org, f);
            }
        }
        if (kind != Kind.PAYMENT) add(f.payments, "select a.movement_id from payment_allocation_state a join cash_movement m on m.id = a.movement_id where a.org_id = ? and a.state <> 'NONE' and a.facture_id = any (?)" + ALIVE, org, f.invoices);
        // What came before the invoices and the orders found: the same rule from every start.
        add(f.orders, "select bc_id from facture where org_id = ? and id = any (?)", org, f.invoices);
        add(f.deliveries, "select bl_id from facture where org_id = ? and id = any (?)", org, f.invoices);
        if (kind != Kind.DELIVERY) add(f.deliveries, "select id from bon_livraison where org_id = ? and bc_id = any (?) and status <> 'CANCELLED'", org, f.orders);
        add(f.attachments, "select attachment_id from facture_situation where org_id = ? and facture_id = any (?)", org, f.invoices);
        add(f.contracts, "select sub_contract_id from facture where org_id = ? and id = any (?)", org, f.invoices);
        add(f.entries, "select id from site_entry where org_id = ? and facture_id = any (?)", org, f.invoices);
        add(f.entries, "select id from site_entry where org_id = ? and bl_id = any (?)", org, f.deliveries);
        add(f.entries, "select id from site_entry where org_id = ? and movement_id = any (?)", org, f.payments);
        // T288: what the client is asked for the same work. A whole contract is on every bill: its own page says it.
        if (kind != Kind.CONTRACT) add(f.bills, BY_THE_SAME_WORK.formatted("c.decompte_id", "s.attachment_id"), org, f.attachments);
        // DO10: what the site asked, and the voice it was asked with.
        add(f.needs, "select request_id from site_request_act where org_id = ? and order_id = any (?)", org, f.orders);
        add(f.messages, "select message_id from site_message_link where org_id = ? and target_id = any (?)", org, f.needs);
        // T191 (RL3): the reminders written to the supplier or the subcontractor.
        add(f.letters, "select id from let_letter where org_id = ? and about_kind = 'SUPPLIER_ORDER' and about_id = any (?)", org, f.orders);
        add(f.letters, "select id from let_letter where org_id = ? and about_kind = 'SUB_CONTRACT' and about_id = any (?)", org, f.contracts);
        return f;
    }

    /** The bills, and the papers of the subcontractors for the same work. From a bill, or from the money of the client. */
    void ofBills(UUID org, Found f, List<UUID> bills) {
        f.bills.addAll(bills);
        add(f.attachments, BY_THE_SAME_WORK.formatted("s.attachment_id", "c.decompte_id"), org, f.bills);
        add(f.contracts, "select contract_id from sub_attachment where org_id = ? and id = any (?)", org, f.attachments);
    }

    private void needs(UUID org, Found f) {
        add(f.orders, "select a.order_id from site_request_act a join purchase_order o on o.id = a.order_id and o.status <> 'CANCELLED' where a.org_id = ? and a.request_id = any (?)", org, f.needs);
        orders(org, f);
    }

    private void payment(UUID org, Found f, UUID id) {
        f.payments.add(id);
        add(f.invoices, "select facture_id from payment_allocation where org_id = ? and movement_id = any (?)", org, f.payments);
        add(f.orders, "select bc_id from cash_movement where org_id = ? and id = any (?)", org, f.payments);
        if (!f.invoices.isEmpty() || !f.orders.isEmpty()) return;
        // Paid on the account of a subcontractor, without an invoice: his contract, and what was validated until that day.
        add(f.contracts, "select c.id from cash_movement m join sub_contract c on c.org_id = m.org_id and c.project_id = m.project_id and c.party_id in (m.party_id, m.for_party_id) and c.archived_at is null"
                + " where m.org_id = ? and m.id = any (?) and m.movement_type = 'OUT'", org, f.payments);
        add(f.attachments, "select a.id from cash_movement m join sub_contract c on c.org_id = m.org_id and c.project_id = m.project_id and c.party_id in (m.party_id, m.for_party_id) and c.archived_at is null"
                + " join sub_attachment a on a.contract_id = c.id and a.status = 'VALIDATED' and a.archived_at is null and a.period_end <= m.movement_date where m.org_id = ? and m.id = any (?) and m.movement_type = 'OUT'",
                org, f.payments);
    }

    private void orders(UUID org, Found f) {
        add(f.invoices, "select id from facture where org_id = ? and bc_id = any (?) and status <> 'CANCELLED'", org, f.orders);
        add(f.payments, "select m.id from cash_movement m where m.org_id = ? and m.bc_id = any (?)" + ALIVE, org, f.orders);
    }

    private void add(Set<UUID> to, String sql, UUID org, Collection<UUID> from) {
        if (from.isEmpty()) return;
        jdbc.queryForList(sql, UUID.class, org, from.toArray(UUID[]::new)).stream().filter(java.util.Objects::nonNull).forEach(to::add);
    }
}
