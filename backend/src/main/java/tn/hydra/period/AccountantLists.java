package tn.hydra.period;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import tn.hydra.cash.MoneyKind;
import tn.hydra.cash.PaymentMode;
import tn.hydra.common.ExcelTable.Table;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** T207 (docs/modules/period/mois-du-comptable.md): the lists of one month for the accountant. The same figures as the pages: nothing is computed another way (CP1). */
@Component
class AccountantLists {

    /** A paper of the month: document, its place in the file, its name, its key in the storage. */
    record Paper(UUID document, String folder, String name, String key) {}

    /** What leaves for the month, and where each paper will be. */
    record Asked(UUID org, LocalDate from, LocalDate to, Map<UUID, String> papers) {
        String paper(Object document) { return document == null ? "" : papers.getOrDefault((UUID) document, ""); }
    }

    /** An operation cancelled by another one, or that cancels one, is shown but asks for no paper. */
    private static final String ALIVE = "m.reverses_id is null and not exists (select 1 from cash_movement r where r.reverses_id = m.id and r.status = 'POSTED')";

    private final JdbcTemplate jdbc;

    AccountantLists(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    /** The last version of each paper joined to an invoice or an operation of the month. A paper used twice leaves once. */
    List<Paper> papers(UUID org, LocalDate from, LocalDate to) {
        return jdbc.query("""
                select distinct on (x.document_id) x.document_id, x.folder, concat_ws('_', x.on_date::text, x.number, x.party) as name, r.file_name, r.storage_key
                  from (select f.document_id, 1 as rank, 'achats' as folder, f.invoice_date as on_date, f.reference as number, y.name as party
                          from facture f left join party y on y.id = f.supplier_party_id where f.org_id = ? and f.status = 'VALIDATED' and f.invoice_date >= ? and f.invoice_date < ?
                        union all
                        select m.document_id, 2, 'operations', m.movement_date, m.number, y.name
                          from cash_movement m left join party y on y.id = m.party_id where m.org_id = ? and m.status in ('POSTED', 'IN_TRANSIT') and m.movement_date >= ? and m.movement_date < ?) x
                  join document d on d.id = x.document_id and d.deleted_at is null
                  join lateral (select v.file_name, v.storage_key from document_revision v where v.document_id = d.id order by v.created_at desc, v.id desc limit 1) r on true
                 order by x.document_id, x.rank
                """, (rs, i) -> new Paper(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3) + ending(rs.getString(4)), rs.getString(5)), org, from, to, org, from, to);
    }

    private static String ending(String file) {
        int dot = file == null ? -1 : file.lastIndexOf('.');
        return dot < 0 || file.length() - dot > 6 ? "" : file.substring(dot).toLowerCase(java.util.Locale.ROOT);
    }

    Table purchases(Asked a) {
        List<Object[]> rows = jdbc.query("""
                select f.invoice_date, f.reference, y.name, y.tax_id, p.name, f.amount_ht, f.amount_tva, f.amount_ttc - f.amount_ht - f.amount_tva,
                       f.amount_ttc, (select string_agg(t.name || ' : ' || to_char(t.amount, 'FM999999990.000'), ' ; ' order by t.sort_order) from facture_tax t where t.facture_id = f.id),
                       f.due_date, case when f.sub_contract_id is not null then 'Sous-traitant' else 'Fournisseur' end, f.document_id
                  from facture f left join party y on y.id = f.supplier_party_id left join project p on p.id = f.project_id
                 where f.org_id = ? and f.status = 'VALIDATED' and f.invoice_date >= ? and f.invoice_date < ? order by f.invoice_date, f.reference, f.id
                """, (rs, i) -> new Object[] {day(rs, 1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5), rs.getBigDecimal(6), rs.getBigDecimal(7), rs.getBigDecimal(8), rs.getBigDecimal(9),
                rs.getString(10), day(rs, 11), rs.getString(12), a.paper(rs.getObject(13, UUID.class))}, a.org(), a.from(), a.to());
        total(rows, 13, 5, 6, 7, 8);
        return new Table(new String[] {"Date", "N° facture", "Fournisseur", "Matricule fiscal", "Chantier", "HT", "TVA", "Autres taxes", "TTC", "Détail des taxes", "Échéance", "Genre", "Pièce"}, rows);
    }

    /** By name and rate, as the invoices say it. An invoice entered without its taxes is said apart, never guessed. */
    Table vat(Asked a) {
        List<Object[]> rows = jdbc.query("""
                select t.name, t.value, sum(t.base), sum(t.amount), count(distinct f.id) from facture f join facture_tax t on t.facture_id = f.id and t.family = 'VAT'
                 where f.org_id = ? and f.status = 'VALIDATED' and f.invoice_date >= ? and f.invoice_date < ? group by t.name, t.value
                 union all
                select 'Taxe non détaillée sur la facture', null, sum(f.amount_ht), sum(f.amount_tva), count(*) from facture f
                 where f.org_id = ? and f.status = 'VALIDATED' and f.invoice_date >= ? and f.invoice_date < ? and not exists (select 1 from facture_tax t where t.facture_id = f.id and t.family = 'VAT') having count(*) > 0
                 order by 1, 2
                """, (rs, i) -> new Object[] {rs.getString(1), rs.getBigDecimal(2), rs.getBigDecimal(3), rs.getBigDecimal(4), rs.getString(5)}, a.org(), a.from(), a.to(), a.org(), a.from(), a.to());
        total(rows, 5, 2, 3);
        return new Table(new String[] {"Taxe", "Taux", "Base", "Montant", "Factures"}, rows);
    }

    /** The day a situation was sent to the client decides its month. What was sent before HYDRA (« reprise ») is not a sale of this month. */
    Table sales(Asked a) {
        List<Object[]> rows = jdbc.query("""
                select (d.issued_at at time zone 'Africa/Tunis')::date, d.period_end, y.name, y.tax_id, k.reference, p.name, d.number::text, d.client_ref, d.period_ht, d.vat, d.period_ht + d.vat, d.retention, d.advance_repaid, d.rs, d.vat_withheld, d.net
                  from mkt_decompte d join mkt_market k on k.id = d.market_id left join party y on y.id = k.party_id left join project p on p.id = k.project_id
                 where d.org_id = ? and d.status = 'ISSUED' and d.archived_at is null and not d.opening and (d.issued_at at time zone 'Africa/Tunis')::date >= ? and (d.issued_at at time zone 'Africa/Tunis')::date < ? order by 1, 6, d.number
                """, (rs, i) -> new Object[] {day(rs, 1), day(rs, 2), rs.getString(3), rs.getString(4), rs.getString(5), rs.getString(6), rs.getString(7), rs.getString(8), rs.getBigDecimal(9), rs.getBigDecimal(10),
                rs.getBigDecimal(11), rs.getBigDecimal(12), rs.getBigDecimal(13), rs.getBigDecimal(14), rs.getBigDecimal(15), rs.getBigDecimal(16)}, a.org(), a.from(), a.to());
        total(rows, 16, 8, 9, 10, 11, 12, 13, 14, 15);
        return new Table(new String[] {"Envoyée le", "Travaux jusqu'au", "Client", "Matricule fiscal", "Marché", "Chantier", "Situation", "Réf. client", "HT de la période", "TVA", "TTC", "Retenue de garantie",
                "Avance remboursée", "Retenue à la source", "TVA retenue", "Net à recevoir"}, rows);
    }

    /** Each account: its balance at the start, every line, its balance at the end. */
    Table accounts(Asked a, boolean banks) {
        List<Object[]> rows = new ArrayList<>();
        String[] shown = {null};
        UUID[] open = {null};
        BigDecimal[] balance = {BigDecimal.ZERO};
        jdbc.query("""
                select c.name, c.id as pot, coalesce((select sum(l.signed_amount) from cash_pot_leg l where l.pot_id = c.id and l.movement_date < ?), 0) as start_balance, l.movement_date, m.number, m.label, y.name as party,
                       p.name as project, m.payment_mode, m.payment_ref, (select string_agg(distinct f.reference, ', ') from payment_allocation x join facture f on f.id = x.facture_id where x.movement_id = m.id) as invoices,
                       l.signed_amount, m.money_kind, m.document_id, m.status
                  from cash_pot c left join cash_pot_leg l on l.pot_id = c.id and l.movement_date >= ? and l.movement_date < ?
                  left join cash_movement m on m.id = l.movement_id left join party y on y.id = m.party_id left join project p on p.id = m.project_id
                 where c.org_id = ? and (c.type = 'BANK') = ? and (c.active or l.movement_id is not null or exists (select 1 from cash_pot_leg o where o.pot_id = c.id and o.movement_date < ?))
                 order by c.type, c.name, c.id, l.movement_date, m.created_at, m.id
                """, rs -> {
            if (!rs.getObject("pot", UUID.class).equals(open[0])) {
                if (open[0] != null) close(rows, shown[0], balance[0]);
                open[0] = rs.getObject("pot", UUID.class);
                shown[0] = rs.getString("name");
                balance[0] = rs.getBigDecimal("start_balance");
                rows.add(new Object[] {shown[0], a.from(), null, "Solde au début du mois", null, null, null, null, null, null, null, balance[0], null, null});
            }
            BigDecimal moved = rs.getBigDecimal("signed_amount");
            if (moved == null) return;
            balance[0] = balance[0].add(moved);
            String mode = rs.getString("payment_mode"), kind = rs.getString("money_kind");
            rows.add(new Object[] {shown[0], rs.getObject("movement_date", LocalDate.class), rs.getString("number"), rs.getString("label") + ("IN_TRANSIT".equals(rs.getString("status")) ? " (en route)" : ""), rs.getString("party"), rs.getString("project"),
                    mode == null ? "" : PaymentMode.valueOf(mode).label(), rs.getString("payment_ref"), rs.getString("invoices"), moved.signum() > 0 ? moved : null, moved.signum() < 0 ? moved.negate() : null, balance[0],
                    kind == null ? "" : MoneyKind.valueOf(kind).label(), a.paper(rs.getObject("document_id", UUID.class))});
        }, a.from(), a.from(), a.to(), a.org(), banks, a.from());
        if (open[0] != null) close(rows, shown[0], balance[0]);
        return new Table(new String[] {banks ? "Compte" : "Caisse", "Date", "N°", "Libellé", "Tiers", "Chantier", "Mode", "Référence", "Factures payées", "Entrée", "Sortie", "Solde", "Type d'argent", "Pièce"}, rows);
    }

    private static void close(List<Object[]> rows, String name, BigDecimal balance) {
        rows.add(new Object[] {name, null, null, "Solde à la fin du mois", null, null, null, null, null, null, null, balance, null, null});
    }

    /** What was left on each invoice on the last evening of the month, with what was paid until that day. */
    Table owed(Asked a) {
        List<Object[]> rows = jdbc.query("""
                select x.* from (
                select f.invoice_date, f.reference, y.name as party, y.tax_id, p.name as project, f.due_date, f.amount_ttc - f.withheld_amount as net,
                       coalesce((select sum(s.amount) from payment_allocation_state s join cash_movement m on m.id = s.movement_id where s.facture_id = f.id and s.state = 'PAID' and m.movement_date < ?), 0) as paid,
                       coalesce((select sum(w.amount) from payment_withholding_state w where w.facture_id = f.id and w.state = 'PAID' and w.movement_date < ?), 0) as tax, f.sub_contract_id is not null as sub
                  from facture f left join party y on y.id = f.supplier_party_id left join project p on p.id = f.project_id where f.org_id = ? and f.status = 'VALIDATED' and f.invoice_date < ?) x
                 where x.net - x.paid - x.tax > 0 order by x.party, x.invoice_date, x.reference
                """, (rs, i) -> new Object[] {rs.getString(3), rs.getString(4), day(rs, 1), rs.getString(2), rs.getString(5), day(rs, 6), rs.getBigDecimal(7), rs.getBigDecimal(8), rs.getBigDecimal(9),
                rs.getBigDecimal(7).subtract(rs.getBigDecimal(8)).subtract(rs.getBigDecimal(9)), rs.getBoolean(10) ? "Sous-traitant : ses avances et retenues sont dans son compte" : ""}, a.to(), a.to(), a.org(), a.to());
        total(rows, 11, 6, 7, 8, 9);
        return new Table(new String[] {"Fournisseur", "Matricule fiscal", "Date", "N° facture", "Chantier", "Échéance", "Net de la facture", "Payé", "Retenue à la source", "Reste", "Note"}, rows);
    }

    /** CP2: what the accountant will ask for, before he asks. The last column says who can answer. */
    Table missing(Asked a, List<String> lost) {
        List<Object[]> rows = new ArrayList<>(jdbc.query("""
                select 'Facture sans sa pièce' as what, f.invoice_date as on_date, f.reference, y.name as party, p.name as project, f.amount_ttc as amount, u.full_name
                  from facture f left join party y on y.id = f.supplier_party_id left join project p on p.id = f.project_id left join app_user u on u.id = f.created_by
                 where f.org_id = ? and f.status = 'VALIDATED' and f.document_id is null and f.invoice_date >= ? and f.invoice_date < ?
                 union all
                select 'Facture pas encore validée', f.invoice_date, f.reference, y.name, p.name, f.amount_ttc, u.full_name
                  from facture f left join party y on y.id = f.supplier_party_id left join project p on p.id = f.project_id left join app_user u on u.id = f.created_by
                 where f.org_id = ? and f.status = 'DRAFT' and f.invoice_date >= ? and f.invoice_date < ?
                 union all
                select 'Dépense sans pièce', m.movement_date, m.number, y.name, p.name, m.amount, u.full_name
                  from cash_movement m left join party y on y.id = m.party_id left join project p on p.id = m.project_id left join app_user u on u.id = m.created_by
                 where m.org_id = ? and m.status = 'POSTED' and m.movement_type = 'OUT' and m.document_id is null and m.movement_date >= ? and m.movement_date < ? and\s""" + ALIVE + """

                   and not exists (select 1 from payment_allocation x join facture f on f.id = x.facture_id and f.document_id is not null where x.movement_id = m.id)
                 union all
                select 'Opération pas encore validée', m.movement_date, m.number, y.name, p.name, m.amount, u.full_name
                  from cash_movement m left join party y on y.id = m.party_id left join project p on p.id = m.project_id left join app_user u on u.id = m.created_by
                 where m.org_id = ? and m.status = 'DRAFT' and m.movement_date >= ? and m.movement_date < ?
                 order by 1, 2, 3
                """, (rs, i) -> new Object[] {rs.getString(1), day(rs, 2), rs.getString(3), rs.getString(4), rs.getString(5), rs.getBigDecimal(6), rs.getString(7)},
                a.org(), a.from(), a.to(), a.org(), a.from(), a.to(), a.org(), a.from(), a.to(), a.org(), a.from(), a.to()));
        lost.forEach(name -> rows.add(new Object[] {"Pièce absente du stockage", null, name, null, null, null, null}));
        return new Table(new String[] {"Quoi", "Date", "N°", "Tiers", "Chantier", "Montant", "Demander à"}, rows);
    }

    /** CP5: what the accountant already has and that is no longer true, from the history nobody can change. A line that left the month is said too. */
    List<Object[]> changed(UUID org, LocalDate from, LocalDate to, Instant since) {
        return jdbc.query("""
                with c as (select l.table_name, l.row_id::uuid as id, bool_or(l.op = 'INSERT') as fresh, max(l.occurred_at) as at,
                                  min(coalesce(l.before ->> 'invoice_date', l.before ->> 'movement_date')) as was_on
                             from change_log l where l.org_id = ? and l.table_name in ('facture', 'cash_movement') and l.occurred_at > ?
                              and (l.op <> 'UPDATE' or l.after ?| array['status', 'reference', 'invoice_date', 'movement_date', 'amount_ht', 'amount_tva', 'amount_ttc', 'amount', 'received_amount', 'supplier_party_id', 'party_id', 'from_pot_id', 'to_pot_id'])
                            group by l.table_name, l.row_id)
                select 'Facture' as what, f.invoice_date as on_date, f.reference as number, y.name as party, f.amount_ttc as amount,
                       case when f.status = 'CANCELLED' then 'Annulée' when f.status = 'DRAFT' then 'Remise en attente' when f.invoice_date < ? or f.invoice_date >= ? then 'Changée de mois' when c.fresh then 'Ajoutée' else 'Changée ou validée' end as did, c.at
                  from c join facture f on f.id = c.id left join party y on y.id = f.supplier_party_id where c.table_name = 'facture' and (f.invoice_date >= ? and f.invoice_date < ? or c.was_on::date >= ? and c.was_on::date < ?)
                   and not (c.fresh and f.status <> 'VALIDATED')
                 union all
                select 'Opération', m.movement_date, m.number, y.name, m.amount, case when m.status = 'VOID' then 'Annulée' when m.movement_date < ? or m.movement_date >= ? then 'Changée de mois' when m.reverses_id is not null then 'Annule une autre' when c.fresh then 'Ajoutée' else 'Changée ou validée' end, c.at
                  from c join cash_movement m on m.id = c.id left join party y on y.id = m.party_id where c.table_name = 'cash_movement' and (m.movement_date >= ? and m.movement_date < ? or c.was_on::date >= ? and c.was_on::date < ?)
                   and m.status <> 'DRAFT' and not (c.fresh and m.status = 'VOID')
                 order by 1, 2, 3
                """.replace("l.after ?|", "l.after ??|"), (rs, i) -> new Object[] {rs.getString(1), day(rs, 2), rs.getString(3), rs.getString(4), rs.getBigDecimal(5), rs.getString(6)},
                org, java.sql.Timestamp.from(since), from, to, from, to, from, to, from, to, from, to, from, to);
    }

    static final String[] CHANGED = {"Quoi", "Date", "N°", "Tiers", "Montant", "Ce qui a changé"};

    private static LocalDate day(java.sql.ResultSet rs, int column) throws java.sql.SQLException { return rs.getObject(column, LocalDate.class); }

    private static void total(List<Object[]> rows, int width, int... columns) {
        Object[] sum = new Object[width];
        sum[0] = "Total";
        for (int c : columns) sum[c] = rows.stream().map(r -> (BigDecimal) r[c]).filter(java.util.Objects::nonNull).reduce(BigDecimal.ZERO, BigDecimal::add);
        rows.add(sum);
    }
}
