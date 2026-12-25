package tn.hydra.dossier;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;

/** T159 (docs/modules/cash/dossier.md DO1): which records belong to the same story. Links only, no right: DossierQuery leaves out what a person may not see. */
@Component
class DossierLinks {

    enum Kind { PAYMENT, INVOICE, ORDER, DELIVERY, CONTRACT, ATTACHMENT, ENTRY }

    static final class Found {
        final Set<UUID> payments = new LinkedHashSet<>(), invoices = new LinkedHashSet<>(), orders = new LinkedHashSet<>(), deliveries = new LinkedHashSet<>(),
                contracts = new LinkedHashSet<>(), attachments = new LinkedHashSet<>(), entries = new LinkedHashSet<>();
    }

    private static final String ALIVE = " and m.status <> 'VOID' and m.reverses_id is null and not exists (select 1 from cash_movement r where r.reverses_id = m.id and r.status = 'POSTED')";

    private final JdbcTemplate jdbc;

    DossierLinks(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    Found of(UUID org, Kind kind, UUID id) {
        Found f = new Found();
        switch (kind) {
            case PAYMENT -> payment(org, f, id);
            case INVOICE -> f.invoices.add(id);
            case ORDER -> order(org, f, id);
            case DELIVERY -> {
                f.deliveries.add(id);
                add(f.orders, "select bc_id from bon_livraison where org_id = ? and id = any (?)", org, f.deliveries);
                add(f.invoices, "select id from facture where org_id = ? and bl_id = any (?) and status <> 'CANCELLED'", org, f.deliveries);
                if (f.invoices.isEmpty()) add(f.invoices, "select id from facture where org_id = ? and bc_id = any (?) and status <> 'CANCELLED'", org, f.orders);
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
                add(f.invoices, "select s.facture_id from facture_situation s join facture i on i.id = s.facture_id and i.status <> 'CANCELLED' where s.org_id = ? and s.attachment_id = any (?)", org, f.attachments);
            }
            case ENTRY -> {
                f.entries.add(id);
                add(f.invoices, "select facture_id from site_entry where org_id = ? and id = any (?)", org, f.entries);
                add(f.deliveries, "select bl_id from site_entry where org_id = ? and id = any (?)", org, f.entries);
                add(f.payments, "select movement_id from site_entry where org_id = ? and id = any (?)", org, f.entries);
                add(f.orders, "select bc_id from bon_livraison where org_id = ? and id = any (?)", org, f.deliveries);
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
        return f;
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

    private void order(UUID org, Found f, UUID id) {
        f.orders.add(id);
        add(f.invoices, "select id from facture where org_id = ? and bc_id = any (?) and status <> 'CANCELLED'", org, f.orders);
        add(f.payments, "select m.id from cash_movement m where m.org_id = ? and m.bc_id = any (?)" + ALIVE, org, f.orders);
    }

    private void add(Set<UUID> to, String sql, UUID org, Collection<UUID> from) {
        if (from.isEmpty()) return;
        jdbc.queryForList(sql, UUID.class, org, from.toArray(UUID[]::new)).stream().filter(java.util.Objects::nonNull).forEach(to::add);
    }
}
