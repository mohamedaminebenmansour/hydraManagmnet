package tn.hydra.period;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import tn.hydra.cash.bank.BankLineQuery;
import tn.hydra.cash.bank.BankUnseenQuery;
import tn.hydra.cash.count.CashCountRules;
import tn.hydra.check.CheckMonth;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * V1.6 (D146): what stops the close of a month, and what deserves a look. The page « Valider le mois » and the close
 * itself read the same list, so the page never says « ready » for a month that the close refuses.
 */
@Component
public class MonthChecks {

    /** level: BLOCK (the gérant may go on with a reason) or WARN. code also tells the screen where to fix it. */
    public record Check(String code, String level, String message, long count) {}

    private final JdbcTemplate jdbc;
    private final CashCountRules counts;
    private final CheckMonth proofs;
    private final MonthCompare compare;

    public MonthChecks(JdbcTemplate jdbc, CashCountRules counts, CheckMonth proofs, MonthCompare compare) {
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
            out.add(block("TRANSIT_OPEN", transit + " envoi(s) d'argent de " + PeriodCloseService.monthLabel(month)
                    + " ne sont pas encore reçus. Confirmez la réception ou annulez l'envoi avant de clôturer.", transit));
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
                        + " restent à expliquer (total " + tnd((BigDecimal) bank[1]) + " TND). Rapprochez-les avant de clôturer.", n));
            }
        }
        if (projectId == null) proofs(out, me, month, true);
        // D154: last, so the checks a person can solve come first.
        if (!next.isBefore(LocalDate.now().plusDays(1))) {
            out.add(block("MONTH_NOT_OVER", "Le mois de " + PeriodCloseService.monthLabel(month) + " n'est pas terminé. "
                    + "Clôturez-le à partir du " + String.format("%te/%<tm/%<tY", next) + ".", 1));
        }
        return out;
    }

    /** Never blocks: a small company closes its month with these, knowing it. */
    public List<Check> warnings(AppUser me, LocalDate month, UUID projectId) {
        UUID orgId = me.getOrgId();
        List<Check> out = new ArrayList<>();
        LocalDate next = month.plusMonths(1);
        money(out, "DRAFT_LEFT", " opération(s) en brouillon dans ce mois : elles ne pourront plus être validées à cette date", """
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
                 where e.org_id = ? and e.captured_at >= ? and e.captured_at < ? and e.status = 'PENDING'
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
            int unnamed = compare.open(orgId, month);                          // T160: only for a company that types the totals of its Excel
            if (unnamed > 0) out.add(new Check("EXCEL_GAP", "WARN", unnamed + (unnamed > 1 ? " écarts avec votre Excel n'ont pas de nom." : " écart avec votre Excel n'a pas de nom."), unnamed));
        }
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
