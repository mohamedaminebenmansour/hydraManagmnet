package tn.hydra.period;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import tn.hydra.common.NotedEntry;
import tn.hydra.cash.bank.BankLineQuery;
import tn.hydra.cash.bank.BankUnseenQuery;
import tn.hydra.cash.count.CashCountRules;
import tn.hydra.check.CheckMonth;
import tn.hydra.guard.Control;
import tn.hydra.guard.ControlGate.Found;
import tn.hydra.guard.ControlRules;
import tn.hydra.machine.FuelQuery;
import tn.hydra.purchase.delivery.DeliveryTruth;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * V1.6 (D146): what stops the close of a month, and what deserves a look. The page « Valider le mois » and the close
 * itself read the same list, so the page never says « ready » for a month that the close refuses.
 */
@Component
public class MonthChecks {

    /** level: BLOCK (the gérant may go on with a reason), REASON (who closes writes one, T42) or WARN. code also tells the screen where to fix it, and target the one record when there is only one. */
    public record Check(String code, String level, String message, long count, UUID target) {
        /** The sentence of « Deux preuves » keeps the words its test asks. */
        public Check { message = code.startsWith("PROOFS_") ? message : tn.hydra.common.Plural.say(message); }

        Check(String code, String level, String message, long count) { this(code, level, message, count, null); }
    }

    private final JdbcTemplate jdbc;
    private final CashCountRules counts;
    private final CheckMonth proofs;
    private final MonthCompare compare;
    private final ControlRules rules;
    private final FuelQuery fuel;

    public MonthChecks(JdbcTemplate jdbc, CashCountRules counts, CheckMonth proofs, MonthCompare compare, ControlRules rules, FuelQuery fuel) {
        this.fuel = fuel;
        this.rules = rules;
        this.compare = compare;
        this.proofs = proofs;
        this.jdbc = jdbc;
        this.counts = counts;
    }

    /** D220: closing a month closes the older ones too, so what one of them still has to settle blocks as well. */
    public List<Check> blocking(AppUser me, LocalDate month, UUID projectId) {
        List<Check> out = own(me, month, projectId);
        for (LocalDate older : stillOpenBefore(me.getOrgId(), month, projectId)) {
            List<Check> left = own(me, older, projectId);
            if (left.isEmpty()) continue;
            out.add(block("PREVIOUS_BLOCKED", PeriodCloseService.monthLabel(older) + " fermerait aussi, mais il lui reste un point à régler : "
                    + left.getFirst().message(), left.size()));
            break;                                                      // the oldest first, one at a time
        }
        return out;
    }

    private List<Check> own(AppUser me, LocalDate month, UUID projectId) {
        UUID orgId = me.getOrgId();
        List<Check> out = new ArrayList<>();
        LocalDate next = month.plusMonths(1);
        // D142 (`47` M5): money still in transit would change the closed month when it is received.
        long transit = count("""
                select count(*) from cash_movement m
                 where m.org_id = ? and m.status = 'IN_TRANSIT' and m.movement_date >= ? and m.movement_date < ?
                   and (?::uuid is null or hydra_cash_project(m.project_id, m.from_pot_id, m.to_pot_id) = ?::uuid)
                """, orgId, month, next, projectId, projectId);
        if (transit > 0) {
            out.add(block("TRANSIT_OPEN", "Envois d'argent de " + PeriodCloseService.monthLabel(month)
                    + " pas encore reçus : " + transit + ". Confirmez la réception ou annulez l'envoi avant de clôturer.", transit));
        }
        // V1.4 (D144): gaps to decide and boxes to count.
        for (CashCountRules.Problem p : counts.beforeClosing(orgId, month, projectId)) {
            out.add(block(p.code(), p.message(), p.count()));
        }
        // V1.2 (D140, `15` I6): the bank is the truth; a company month with unexplained bank lines stays open.
        if (projectId == null) {
            Object[] bank = jdbc.queryForObject("""
                    select count(*), coalesce(sum(l.amount), 0) from bank_line l
                      left join cash_movement m on m.id = l.movement_id
                     where l.org_id = ? and l.op_date >= ? and l.op_date < ?
                       and """ + BankLineQuery.UNEXPLAINED, (rs, i) -> new Object[] {rs.getLong(1), rs.getBigDecimal(2)}, orgId, month, next);
            long n = bank == null ? 0 : (Long) bank[0];
            if (n > 0) {
                out.add(block("BANK_UNEXPLAINED", n + " ligne(s) bancaire(s) de " + PeriodCloseService.monthLabel(month)
                        + " à expliquer (total " + tnd((BigDecimal) bank[1]) + " TND). Rapprochez avant de clôturer.", n));
            }
        }
        if (projectId == null) proofs(out, me, month, true);
        for (Soft f : soft(me, month, projectId)) if (f.mode() == Control.Mode.BLOCK) out.add(f.check());
        // D154: last, so the checks a person can solve come first.
        if (!next.isBefore(LocalDate.now().plusDays(1))) {
            out.add(block("MONTH_NOT_OVER", "Le mois de " + PeriodCloseService.monthLabel(month) + " n'est pas terminé. "
                    + "Clôturez-le à partir du " + String.format("%te/%<tm/%<tY", next) + ".", 1));
        }
        return out;
    }

    /** T42 (MB7, MB8): one of the lines whose weight the company chooses. */
    record Soft(Found found, Control.Mode mode, long count, UUID target) {
        Check check() { return new Check(found.control().name(), mode.name(), found.text(), count, target); }
    }

    /** T42 (docs/modules/period/ce-qui-manque.md MB7): what is not there yet for this month, with what the company does about it. Nothing is stored: it is read each time. */
    List<Soft> soft(AppUser me, LocalDate month, UUID projectId) {
        UUID orgId = me.getOrgId();
        LocalDate next = month.plusMonths(1);
        Map<Control, ControlRules.Rule> rules = this.rules.of(orgId);
        List<Soft> out = new ArrayList<>();
        soft(out, rules, Control.MONTH_DELIVERY, "livraison sans facture validée", "livraisons sans facture validée", """
                select count(*), case when count(*) = 1 then min(bl.id::text) end from bon_livraison bl
                 where bl.org_id = ? and coalesce(bl.delivered_on, (bl.received_at at time zone 'Africa/Tunis')::date) >= ? and coalesce(bl.delivered_on, (bl.received_at at time zone 'Africa/Tunis')::date) < ?
                   and (?::uuid is null or bl.project_id = ?::uuid) and\s""" + DeliveryTruth.TO_INVOICE, orgId, month, next, projectId, projectId);
        soft(out, rules, Control.MONTH_ATTACHMENT, "attachement de sous-traitant pas validé", "attachements de sous-traitants pas validés", """
                select count(*), case when count(distinct c.id) = 1 then min(c.id::text) end from sub_attachment a join sub_contract c on c.id = a.contract_id and c.archived_at is null
                 where a.org_id = ? and a.period_end >= ? and a.period_end < ? and a.status = 'DRAFT' and a.archived_at is null and (?::uuid is null or c.project_id = ?::uuid)
                """, orgId, month, next, projectId, projectId);
        soft(out, rules, Control.MONTH_MESSAGE, "message du chantier pas terminé", "messages du chantier pas terminés", """
                select count(*), case when count(*) = 1 then min(s.id::text) end from site_message s
                 where s.org_id = ? and (s.said_at at time zone 'Africa/Tunis')::date >= ? and (s.said_at at time zone 'Africa/Tunis')::date < ? and s.ended_at is null and (?::uuid is null or s.project_id = ?::uuid)
                """, orgId, month, next, projectId, projectId);
        int unnamed = projectId != null ? 0 : compare.open(orgId, month);       // T160: only for a company that types the totals of its Excel
        Control.Mode excel = rules.get(Control.MONTH_EXCEL).mode();
        if (unnamed > 0 && excel != Control.Mode.OFF) {
            out.add(new Soft(new Found(Control.MONTH_EXCEL, null, unnamed + (unnamed > 1 ? " écarts avec votre Excel n'ont pas de nom." : " écart avec votre Excel n'a pas de nom.")), excel, unnamed, null));
        }
        Control.Mode litres = rules.get(Control.FUEL_GAP).mode();
        if (litres != Control.Mode.OFF) {                                       // T41 (donne-et-pose.md GL9)
            FuelQuery.Open open = fuel.open(orgId, month, projectId);
            if (open.lines() > 0) out.add(new Soft(new Found(Control.FUEL_GAP, null, "Gasoil : " + open.litres().stripTrailingZeros().toPlainString().replace('.', ',') + " L à expliquer sur "
                    + open.lines() + (open.lines() > 1 ? " lignes" : " ligne") + " ce mois."), litres, open.lines(), null));
        }
        return out;
    }

    private void soft(List<Soft> out, Map<Control, ControlRules.Rule> rules, Control control, String one, String many, String sql, Object... args) {
        Control.Mode mode = rules.get(control).mode();
        if (mode == Control.Mode.OFF) return;
        jdbc.query(sql, rs -> {
            long n = rs.getLong(1);
            if (n > 0) out.add(new Soft(new Found(control, null, n + " " + (n == 1 ? one : many) + " ce mois."), mode, n, rs.getString(2) == null ? null : UUID.fromString(rs.getString(2))));
        }, args);
    }

    /** Never blocks: a small company closes its month with these, knowing it. */
    public List<Check> warnings(AppUser me, LocalDate month, UUID projectId) {
        UUID orgId = me.getOrgId();
        List<Check> out = new ArrayList<>();
        LocalDate next = month.plusMonths(1);
        money(out, "DRAFT_LEFT", " opération(s) en brouillon dans ce mois : après la clôture, plus de validation à cette date", """
                select count(*), coalesce(sum(m.amount), 0) from cash_movement m
                 where m.org_id = ? and m.movement_date >= ? and m.movement_date < ? and m.status = 'DRAFT'
                   and (?::uuid is null or hydra_cash_project(m.project_id, m.from_pot_id, m.to_pot_id) = ?::uuid)
                """, orgId, month, next, projectId);
        money(out, "NO_INVOICE", " paiement(s) de fournisseur sans facture", """
                select count(*), coalesce(sum(m.amount - a.linked), 0) from cash_movement m
                  join party py on py.id = m.party_id and py.type = 'SUPPLIER'
                 cross join lateral (select coalesce(sum(x.amount), 0) as linked
                                       from payment_allocation x where x.movement_id = m.id) a
                 where m.org_id = ? and m.movement_date >= ? and m.movement_date < ? and m.status = 'POSTED'
                   and m.movement_type = 'OUT' and m.money_kind = 'REAL' and m.reverses_id is null and m.amount > a.linked
                   and not exists (select 1 from cash_movement r where r.reverses_id = m.id)
                   and (?::uuid is null or hydra_cash_project(m.project_id, m.from_pot_id, m.to_pot_id) = ?::uuid)
                """, orgId, month, next, projectId);
        money(out, "NO_RIB", " virement(s) vers un tiers sans RIB validé", """
                select count(*), coalesce(sum(m.amount), 0) from cash_movement m
                 where m.org_id = ? and m.movement_date >= ? and m.movement_date < ? and m.status = 'POSTED'
                   and m.movement_type = 'OUT' and m.payment_mode = 'VIREMENT' and m.party_id is not null
                   and m.party_rib_id is null and m.reverses_id is null
                   and (?::uuid is null or hydra_cash_project(m.project_id, m.from_pot_id, m.to_pot_id) = ?::uuid)
                """, orgId, month, next, projectId);
        money(out, "INVOICE_DRAFT", " facture(s) du mois non validée(s)", """
                select count(*), coalesce(sum(f.amount_ttc), 0) from facture f
                 where f.org_id = ? and f.invoice_date >= ? and f.invoice_date < ? and f.status = 'DRAFT'
                   and (?::uuid is null or f.project_id = ?::uuid)
                """, orgId, month, next, projectId);
        // V1.8 (D148): what happened on site this month and is not in the books yet.
        money(out, "FIELD_TODO", " saisie(s) de terrain du mois à vérifier", """
                select count(*), coalesce(sum(e.amount), 0) from site_entry e
                 where e.org_id = ? and e.captured_at >= ? and e.captured_at < ? and """ + NotedEntry.waits("e") + """
                   and (?::uuid is null or e.project_id = ?::uuid)
                """, orgId, month, next, projectId);
        // V1.7 (D147): the money is right without it, the costs by lot are not.
        money(out, "COST_TODO", " dépense(s) du mois à imputer (chantier, lot ou nature)", """
                select count(distinct c.id), coalesce(sum(c.cost), 0) from cost_part c
                 where c.org_id = ? and c.doc_date >= ? and c.doc_date < ? and c.place = 'TODO' and c.cost > 0
                   and (?::uuid is null or c.project_id = ?::uuid)
                """, orgId, month, next, projectId);
        if (projectId == null) {
            // D154: « Payé » in HYDRA, absent from a statement that covers its date.
            Object[] unseen = jdbc.queryForObject("select count(*), coalesce(sum(abs(g.signed_amount)), 0)" + BankUnseenQuery.FROM
                    + " and g.movement_date >= ? and g.movement_date < ?",
                    (rs, i) -> new Object[] {rs.getLong(1), rs.getBigDecimal(2)}, orgId, month, next);
            if (unseen != null && (Long) unseen[0] > 0) {
                out.add(new Check("NOT_AT_BANK", "WARN", unseen[0] + " opération(s) non vue(s) en banque ("
                        + tnd((BigDecimal) unseen[1]) + " TND).", (Long) unseen[0]));
            }
            List<String> banks = jdbc.queryForList("""
                    select p.name from cash_pot p
                     where p.org_id = ? and p.type = 'BANK' and p.active and p.created_at < ?
                       and not exists (select 1 from bank_statement s where s.pot_id = p.id and s.last_date >= ?)
                     order by p.name
                    """, String.class, orgId, Date.valueOf(next), Date.valueOf(month));
            if (!banks.isEmpty()) {
                out.add(new Check("NO_STATEMENT", "WARN", "Aucun relevé bancaire importé pour ce mois : "
                        + String.join(", ", banks) + ".", banks.size()));
            }
            proofs(out, me, month, false);
        }
        for (Soft f : soft(me, month, projectId)) if (f.mode() != Control.Mode.BLOCK) out.add(f.check());
        List<LocalDate> older = stillOpenBefore(orgId, month, projectId);
        if (!older.isEmpty()) {
            boolean one = older.size() == 1;
            out.add(new Check("PREVIOUS_OPEN", "WARN", (one ? "Un mois plus ancien est encore ouvert : " : "Des mois plus anciens sont encore ouverts : ") + names(older)
                    + ". Clôturer " + PeriodCloseService.monthLabel(month) + (one ? " le fermera aussi." : " les fermera aussi."), older.size()));
        }
        return out;
    }

    /** The older months with money that no close covers yet, the oldest first. */
    private List<LocalDate> stillOpenBefore(UUID orgId, LocalDate month, UUID projectId) {
        return jdbc.query("""
                select x.month from (select date_trunc('month', m.movement_date)::date as month, hydra_cash_project(m.project_id, m.from_pot_id, m.to_pot_id) as project
                                       from cash_movement m where m.org_id = ? and m.status in ('POSTED', 'IN_TRANSIT') and m.movement_date < ? group by 1, 2) x
                 where (?::uuid is null or x.project = ?::uuid) and not hydra_month_closed(?, x.project, x.month)
                 group by x.month order by x.month
                """, (rs, i) -> rs.getDate(1).toLocalDate(), orgId, month, projectId, projectId, orgId);
    }

    /** « août 2026, octobre 2026 », at most six names. */
    private static String names(List<LocalDate> months) {
        String first = months.stream().limit(6).map(PeriodCloseService::monthLabel).collect(Collectors.joining(", "));
        return months.size() > 6 ? first + " et " + (months.size() - 6) + " autres" : first;
    }

    /** T38 S3 (DC7): gaps of « Deux preuves » still open. One message; a control this person may not see is counted, never named. */
    private void proofs(List<Check> out, AppUser me, LocalDate month, boolean blocking) {
        List<CheckMonth.Row> open = proofs.of(me, month).stream().filter(r -> r.open() > 0 && r.blocks() == blocking).toList();
        if (open.isEmpty()) return;
        long n = open.stream().mapToLong(CheckMonth.Row::open).sum();
        List<String> named = open.stream().filter(CheckMonth.Row::mine).map(r -> r.question() + " " + r.open() + " écart(s), " + tnd(r.gap()) + " TND").toList();
        out.add(new Check(blocking ? "PROOFS_BLOCK" : "PROOFS_OPEN", blocking ? "BLOCK" : "WARN", "Deux preuves : " + n + " écart(s) ouvert(s) ce mois. "
                + (named.isEmpty() ? "Demandez au gérant, vous ne voyez pas ce contrôle." : String.join(" · ", named) + ". Réglez-les, ou acceptez-les avec un motif."), n));
    }

    private void money(List<Check> out, String code, String text, String sql, UUID orgId, LocalDate from, LocalDate to,
                       UUID projectId) {
        Object[] r = jdbc.queryForObject(sql, (rs, i) -> new Object[] {rs.getLong(1), rs.getBigDecimal(2)},
                orgId, from, to, projectId, projectId);
        if (r != null && (Long) r[0] > 0) {
            BigDecimal sum = (BigDecimal) r[1];
            out.add(new Check(code, "WARN", r[0] + text + (sum.signum() == 0 ? "." : " (" + tnd(sum) + " TND)."), (Long) r[0]));
        }
    }

    private long count(String sql, Object... args) {
        Long n = jdbc.queryForObject(sql, Long.class, args);
        return n == null ? 0 : n;
    }

    private static Check block(String code, String message, long count) {
        return new Check(code, "BLOCK", message, count);
    }

    private static String tnd(BigDecimal amount) {
        return String.format(Locale.FRANCE, "%,.3f", amount);
    }
}
