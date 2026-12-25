package tn.hydra.cash.chain;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.user.AppUser;
import tn.hydra.user.AppUserRepository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * T71 (docs/modules/cash/chaine.md CH1 to CH6): the chain of one record, order → delivery → invoice → visa → payment → bank, and where the money of
 * a payment went. Reads only. A step this person may not open is absent: neither shown, nor said to be missing.
 */
@Service
public class ChainQuery {

    /**
     * code: ORDER, DELIVERY, INVOICE, TICKET, VISA, PAYMENT, RECEIVED, BANK. state: DONE, WAIT, REFUSED or NONE. count: how many when several.
     * ref: number of the last one. person: who did it, or who must act; role: when no person is named. id: what to open.
     */
    public record Step(String code, String state, int count, String ref, LocalDate date, String person, String role, BigDecimal amount, UUID id) {}

    /** code: FROM, TO, COST, ADVANCE, TAX, INVOICE_LEFT, NO_SOURCE. amount: signed for an account. waiting: only once it is approved, or received. */
    public record Effect(String code, String name, String nature, BigDecimal amount, boolean waiting, UUID id) {}

    public record Chain(List<Step> steps, List<Effect> went) {}

    private record Money(UUID id, String status, String type, String kind, String number, LocalDate date, BigDecimal amount, UUID bcId, String deliveries,
                         String partyType, boolean seen, boolean bank, LocalDate seenOn, String holder, UUID entry, String visa, String visaPerson,
                         String visaRole, LocalDate visaDate, UUID visaStep, boolean reversed) {}

    private final JdbcTemplate jdbc;
    private final AppUserRepository users;

    public ChainQuery(JdbcTemplate jdbc, AppUserRepository users) {
        this.jdbc = jdbc;
        this.users = users;
    }

    public Chain ofPayment(Authentication auth, UUID id) {
        AppUser me = me(auth);
        Money m = money(me, List.of(id)).stream().filter(Money::seen).findFirst().orElseThrow(ChainQuery::notFound);
        Set<UUID> invoices = ids("select facture_id from payment_allocation where movement_id = ? and org_id = ?", id, me.getOrgId());
        Set<UUID> orders = ordersOf(me, invoices);
        if (m.bcId() != null) orders.add(m.bcId());
        boolean purchase = "OUT".equals(m.type()) && ("SUPPLIER".equals(m.partyType()) || !invoices.isEmpty() || !orders.isEmpty());
        return new Chain(steps(auth, me, orders, invoices, m, m.deliveries(), purchase, true), went(me, m));
    }

    public Chain ofInvoice(Authentication auth, UUID id) {
        AppUser me = me(auth);
        requireSeen(me, "select project_id from facture where id = ? and org_id = ?", id, "INVOICE_READ");
        Set<UUID> payments = ids("select movement_id from payment_allocation_state where facture_id = ? and org_id = ? and state <> 'NONE'", id, me.getOrgId());
        return new Chain(steps(auth, me, ordersOf(me, Set.of(id)), Set.of(id), last(auth, me, payments), null, true, allSeen(auth, me, payments)), List.of());
    }

    public Chain ofOrder(Authentication auth, UUID id) {
        AppUser me = me(auth);
        requireSeen(me, "select project_id from purchase_order where id = ? and org_id = ?", id, "PURCHASE_READ");
        Set<UUID> invoices = ids("select id from facture where bc_id = ? and org_id = ? and status <> 'CANCELLED'", id, me.getOrgId());
        Set<UUID> payments = ids("""
                select m.id from cash_movement m where m.bc_id = ? and m.org_id = ? and m.status <> 'VOID' and m.reverses_id is null
                   and not exists (select 1 from cash_movement r where r.reverses_id = m.id and r.status = 'POSTED')
                """, id, me.getOrgId());
        if (!invoices.isEmpty()) {
            payments.addAll(jdbc.queryForList("select distinct movement_id from payment_allocation_state where org_id = ? and state <> 'NONE' and facture_id = any (?)",
                    UUID.class, me.getOrgId(), invoices.toArray(UUID[]::new)));
        }
        return new Chain(steps(auth, me, Set.of(id), invoices, last(auth, me, payments), null, true, allSeen(auth, me, payments)), List.of());
    }

    // ── steps ───────────────────────────────────────────────────────────────────────────────────────────────────

    /** paySeen: nothing is hidden about the payments, so « pas encore payé » is true. */
    private List<Step> steps(Authentication auth, AppUser me, Set<UUID> orders, Set<UUID> invoices, Money m, String deliveries, boolean purchase, boolean paySeen) {
        List<Step> out = new ArrayList<>();
        if (purchase) {
            if (can(auth, "PURCHASE_READ")) {
                papers(me, "ORDER", "PURCHASE_READ", orders, """
                        select id, project_id, coalesce(number, reference) as ref, ordered_at as day,
                               case status when 'PENDING_APPROVAL' then 'WAIT' when 'DRAFT' then 'WAIT' else 'DONE' end as state
                          from purchase_order where org_id = ? and id = any (?) and status <> 'CANCELLED'""", out);
            }
            if (deliveries != null) out.add(new Step("DELIVERY", "DONE", 1, deliveries, null, null, null, null, null));
            else if (can(auth, "STOCK_VIEW")) {
                Set<UUID> received = new HashSet<>();
                if (!orders.isEmpty()) received.addAll(jdbc.queryForList("select id from bon_livraison where org_id = ? and bc_id = any (?) and status = 'POSTED'",
                        UUID.class, me.getOrgId(), orders.toArray(UUID[]::new)));
                if (!invoices.isEmpty()) received.addAll(jdbc.queryForList("select bl_id from facture where org_id = ? and id = any (?) and bl_id is not null",
                        UUID.class, me.getOrgId(), invoices.toArray(UUID[]::new)));
                papers(me, "DELIVERY", "STOCK_VIEW", received, """
                        select id, project_id, reference as ref, coalesce(received_at, created_at)::date as day, 'DONE' as state
                          from bon_livraison where org_id = ? and id = any (?) and status = 'POSTED'""", out);
            }
            if (can(auth, "INVOICE_READ")) {
                papers(me, "INVOICE", "INVOICE_READ", invoices, """
                        select id, project_id, reference as ref, invoice_date as day, case status when 'DRAFT' then 'WAIT' else 'DONE' end as state
                          from facture where org_id = ? and id = any (?) and status <> 'CANCELLED'""", out);
            }
        }
        if (m == null) {
            if (paySeen) out.add(new Step("PAYMENT", "NONE", 0, null, null, null, null, null, null));
            return out;
        }
        if (m.entry() != null) out.add(new Step("TICKET", "DONE", 1, null, null, null, null, null, null));
        if (m.visa() != null) out.add(new Step("VISA", m.visa(), 1, null, m.visaDate(), m.visaPerson(), m.visaRole(), null, m.visaStep()));
        boolean paid = "POSTED".equals(m.status()) || "IN_TRANSIT".equals(m.status());
        out.add(new Step("PAYMENT", paid && !m.reversed() ? "DONE" : m.reversed() || "VOID".equals(m.status()) || "REFUSED".equals(m.visa()) ? "REFUSED" : "WAIT", 1, m.number(), paid ? m.date() : null,
                null, null, m.amount(), m.id()));
        if (m.holder() != null) out.add(new Step("RECEIVED", "IN_TRANSIT".equals(m.status()) ? "WAIT" : "DONE", 1, null, null, m.holder(), null, null, null));
        if (m.bank() && paid && (!m.reversed() || m.seenOn() != null)) out.add(new Step("BANK", m.seenOn() == null ? "WAIT" : "DONE", 1, null, m.seenOn(), null, null, null, null));
        return out;
    }

    /** One step for all the papers of a kind. None at all: NONE. Some, but none that this person may see: no step. */
    private void papers(AppUser me, String code, String right, Collection<UUID> ids, String sql, List<Step> out) {
        record Paper(UUID id, String ref, LocalDate day, String state, boolean seen) {}
        List<Paper> all = ids.isEmpty() ? List.of() : jdbc.query("select x.*, hydra_sees_project(x.project_id, ?, ?) as seen from (" + sql + ") x order by x.day desc, x.id",
                (rs, i) -> new Paper(rs.getObject("id", UUID.class), rs.getString("ref"), rs.getObject("day", LocalDate.class), rs.getString("state"), rs.getBoolean("seen")),
                me.getId(), right, me.getOrgId(), ids.toArray(UUID[]::new));
        List<Paper> seen = all.stream().filter(Paper::seen).toList();
        if (all.isEmpty()) out.add(new Step(code, "NONE", 0, null, null, null, null, null, null));
        else if (!seen.isEmpty()) {
            Paper last = seen.getFirst();
            out.add(new Step(code, seen.stream().anyMatch(p -> "WAIT".equals(p.state())) ? "WAIT" : "DONE", seen.size(), last.ref(), last.day(), null, null, null, last.id()));
        }
    }

    // ── where it went ───────────────────────────────────────────────────────────────────────────────────────────

    /** The accounts are those of the payment itself, which this person may open; their balance is never said here. */
    private List<Effect> went(AppUser me, Money m) {
        if ("VOID".equals(m.status())) return List.of();
        List<Effect> out = new ArrayList<>();
        boolean waiting = "DRAFT".equals(m.status());
        jdbc.query("""
                select f.id as from_id, f.name as from_name, t.id as to_id, t.name as to_name, j.name as site, m.nature, y.name as party, s.source, coalesce(m.received_amount, m.amount) as arrived,
                       hydra_movement_withheld(m.id) as withheld, exists (select 1 from withholding_settlement w where w.movement_id = m.id and w.cancelled_at is null) as to_state
                  from cash_movement m left join cash_pot f on f.id = m.from_pot_id left join cash_pot t on t.id = m.to_pot_id left join party y on y.id = m.party_id
                  left join payment_source s on s.movement_id = m.id
                  left join project j on j.id = hydra_cash_project(m.project_id, m.from_pot_id, m.to_pot_id)
                 where m.id = ? and m.org_id = ?
                """, rs -> {
            if (rs.getString("from_name") != null) out.add(new Effect("FROM", rs.getString("from_name"), null, m.amount().negate(), waiting, null));
            if (rs.getString("to_name") != null) out.add(new Effect("TO", rs.getString("to_name"), null, rs.getBigDecimal("arrived"), waiting || "IN_TRANSIT".equals(m.status()), null));
            if ("OUT".equals(m.type()) && "ADVANCE".equals(m.kind())) out.add(new Effect("ADVANCE", rs.getString("party"), null, m.amount(), waiting, null));
            else if ("OUT".equals(m.type()) && "REAL".equals(m.kind()) && rs.getString("site") != null && !rs.getBoolean("to_state")) {
                out.add(new Effect("COST", rs.getString("site"), rs.getString("nature"), m.amount().add(rs.getBigDecimal("withheld")), waiting, null));
            }
            if (rs.getBigDecimal("withheld").signum() > 0) out.add(new Effect("TAX", rs.getString("party"), null, rs.getBigDecimal("withheld"), waiting, null));
            if ("NONE".equals(rs.getString("source"))) out.add(new Effect("NO_SOURCE", null, null, null, false, m.id()));
        }, m.id(), me.getOrgId());
        jdbc.query("""
                select f.id, f.reference, b.left_to_pay from payment_allocation a join facture f on f.id = a.facture_id join facture_balance b on b.facture_id = f.id
                 where a.movement_id = ? and a.org_id = ? order by f.invoice_date
                """, rs -> {
            out.add(new Effect("INVOICE_LEFT", rs.getString(2), null, rs.getBigDecimal(3), false, rs.getObject(1, UUID.class)));
        }, m.id(), me.getOrgId());
        return out;
    }

    // ── data ────────────────────────────────────────────────────────────────────────────────────────────────────

    /** The payment to follow: the last one this person may see. The chantier alone is not enough: the right to read the money is asked too. */
    private Money last(Authentication auth, AppUser me, Set<UUID> payments) {
        return payments.isEmpty() || !can(auth, "CASH_READ") ? null : money(me, payments).stream().filter(Money::seen).findFirst().orElse(null);
    }

    /** True when nothing is hidden: « pas encore payé » is then the truth. */
    private boolean allSeen(Authentication auth, AppUser me, Set<UUID> payments) {
        return payments.isEmpty() || can(auth, "CASH_READ") && money(me, payments).stream().allMatch(Money::seen);
    }

    /** visa: DONE, WAIT (visaPerson, else visaRole, must act) or REFUSED; null when no approval was asked. */
    private List<Money> money(AppUser me, Collection<UUID> ids) {
        return jdbc.query("""
                select m.id, m.status, m.movement_type, coalesce(m.money_kind, 'REAL') as kind, m.number, m.movement_date, m.amount, m.bc_id,
                       array_to_string(m.delivery_refs, ', ') as deliveries, y.type as party_type,
                       hydra_sees_money(m.project_id, m.from_pot_id, m.to_pot_id, m.created_by, ?) as seen,
                       exists (select 1 from cash_pot p where p.id in (m.from_pot_id, m.to_pot_id) and p.type = 'BANK') as bank,
                       (select max(b.seen_on) from bank_seen b where b.movement_id = m.id) as seen_on,
                       case when m.movement_type = 'TRANSFER' then coalesce(h.full_name, h.email) end as holder,
                       (select e.id from site_entry e where e.movement_id = m.id limit 1) as entry,
                       case i.status when 'RUNNING' then 'WAIT' when 'COMPLETED' then 'DONE' when 'REJECTED' then 'REFUSED' end as visa,
                       coalesce(u.full_name, u.email) as visa_person, case when i.status = 'RUNNING' and u.id is null then v.assignee_role end as visa_role,
                       v.completed_at::date as visa_date, case when i.status = 'RUNNING' then v.id end as visa_step,
                       exists (select 1 from cash_movement r where r.reverses_id = m.id and r.org_id = m.org_id and r.status <> 'VOID') as reversed
                  from cash_movement m left join party y on y.id = m.party_id
                  left join cash_pot tp on tp.id = m.to_pot_id left join app_user h on h.id = tp.holder_id
                  left join lateral (select x.id, x.status from process_instance x where x.org_id = m.org_id and x.subject_type = 'CASH_MOVEMENT' and x.subject_id = m.id
                                      order by x.created_at desc limit 1) i on true
                  left join lateral (select s.id, s.assignee_role, s.completed_at, case when s.status = 'PENDING' then s.assignee_user_id else s.completed_by end as who
                                       from process_step_instance s
                                      where s.instance_id = i.id and (i.status <> 'RUNNING' or s.status = 'PENDING')
                                      order by s.step_key in ('DRAFT', 'POST', 'SERVICE'), s.step_order desc limit 1) v on true
                  left join app_user u on u.id = v.who
                 where m.org_id = ? and m.id = any (?) order by m.movement_date desc, m.created_at desc, m.id
                """, (rs, n) -> new Money(rs.getObject("id", UUID.class), rs.getString("status"), rs.getString("movement_type"), rs.getString("kind"), rs.getString("number"),
                rs.getObject("movement_date", LocalDate.class), rs.getBigDecimal("amount"), rs.getObject("bc_id", UUID.class), rs.getString("deliveries"),
                rs.getString("party_type"), rs.getBoolean("seen"), rs.getBoolean("bank"), rs.getObject("seen_on", LocalDate.class), rs.getString("holder"),
                rs.getObject("entry", UUID.class), rs.getString("visa"), rs.getString("visa_person"), rs.getString("visa_role"), rs.getObject("visa_date", LocalDate.class),
                rs.getObject("visa_step", UUID.class), rs.getBoolean("reversed")), me.getId(), me.getOrgId(), ids.toArray(UUID[]::new));
    }

    private Set<UUID> ordersOf(AppUser me, Set<UUID> invoices) {
        Set<UUID> out = new HashSet<>();
        if (!invoices.isEmpty()) out.addAll(jdbc.queryForList("select distinct bc_id from facture where org_id = ? and id = any (?) and bc_id is not null", UUID.class,
                me.getOrgId(), invoices.toArray(UUID[]::new)));
        return out;
    }

    private Set<UUID> ids(String sql, Object... args) {
        Set<UUID> out = new HashSet<>(jdbc.queryForList(sql, UUID.class, args));
        out.removeIf(Objects::isNull);
        return out;
    }

    private void requireSeen(AppUser me, String sql, UUID id, String right) {
        if (jdbc.queryForList("select 1 from (" + sql + ") x where hydra_sees_project(x.project_id, ?, ?)", id, me.getOrgId(), me.getId(), right).isEmpty()) throw notFound();
    }

    private static boolean can(Authentication auth, String permission) {
        return auth.getAuthorities().stream().anyMatch(a -> ("PERM_" + permission).equals(a.getAuthority()));
    }

    private AppUser me(Authentication auth) {
        return users.findByEmail(auth.getName()).orElseThrow(() -> new IllegalStateException("Unknown user"));
    }

    private static ResourceNotFoundException notFound() {
        return new ResourceNotFoundException("RECORD_NOT_FOUND", "Document introuvable");
    }
}
