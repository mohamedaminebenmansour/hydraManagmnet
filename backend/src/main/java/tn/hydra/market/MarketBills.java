package tn.hydra.market;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.market.BillLife.Kind;
import tn.hydra.market.MarketAccess.Header;
import tn.hydra.market.MarketQuery.DecompteRow;
import tn.hydra.market.claim.LateInterest;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.stream.Stream;

/** T88 (docs/modules/market/vie-du-decompte.md): the life of the bills of a market, read again each time from the dates, the receipts and what a person said. */
@Service
public class MarketBills {

    public record StepRow(UUID id, Kind kind, LocalDate day, String note, String by) {}

    /** id null: the start advance. daysToPay: last filing → paid, null when one of the two is unknown. next: the steps that may be said now, the usual one first. */
    public record Bill(UUID id, Integer number, boolean opening, LocalDate day, BigDecimal amount, BigDecimal paid, BigDecimal left, BillLife.State state,
                       LocalDate paidOn, Long daysToPay, List<StepRow> steps, List<Kind> next) {}

    /** number null: the advance. */
    public record PlaceRow(UUID billId, Integer number, BigDecimal amount) {}

    /** The bills one receipt pays. id null: the total before HYDRA. chosen: a person placed it. */
    public record ReceiptRow(UUID id, List<PlaceRow> places, BigDecimal unplaced, boolean chosen) {}

    public record Rights(boolean steps, boolean place) {}

    public record Life(List<Bill> bills, List<ReceiptRow> receipts, BigDecimal unplaced, BillLife.Delay delay, int acceptDays, int payDays, Rights rights) {}

    static final String FOLLOW = "CASH_DRAFT";

    private final JdbcTemplate jdbc;
    private final MarketAccess access;
    private final MarketQuery query;

    public MarketBills(JdbcTemplate jdbc, MarketAccess access, MarketQuery query) {
        this.jdbc = jdbc;
        this.access = access;
        this.query = query;
    }

    @Transactional(readOnly = true)
    public Life life(AppUser me, Header h) {
        int[] days = days(h.id());
        List<MarketQuery.Receipt> receipts = receipts(me, h);
        BillLife.Placed placed = placed(me, h, receipts);
        List<Bill> bills = bills(me, h, placed, days);
        return new Life(bills, rows(receipts, placed, bills), placed.unplaced(), delayOf(me, h.partyId()), days[0], days[1],
                new Rights(may(me, h, MarketAccess.WRITE), may(me, h, MarketAccess.ISSUE)));
    }

    /** CB8: the bills of this client on every market this person sees. */
    BillLife.Delay delayOf(AppUser me, UUID partyId) {
        List<Bill> all = new ArrayList<>();
        for (Header h : access.headers(me, MarketAccess.READ)) if (h.partyId().equals(partyId)) all.addAll(billsOf(me, h));
        return delay(all);
    }

    /** CB8, for the bills of one client. */
    static BillLife.Delay delay(List<Bill> bills) {
        List<BillLife.Paid> paid = new ArrayList<>();
        for (Bill b : bills) {
            if (b.id() == null || b.opening() || b.paidOn() == null || b.amount().signum() <= 0) continue;
            List<BillLife.Step> steps = steps(b.steps());
            paid.add(new BillLife.Paid(BillLife.dayOf(steps, Kind.FILED), BillLife.dayOf(steps, Kind.ACCEPTED), b.paidOn()));
        }
        return BillLife.delay(paid);
    }

    /** The advance and the issued décomptes of one market, with what is left on each. */
    List<Bill> billsOf(AppUser me, Header h) {
        return bills(me, h, placed(me, h, receipts(me, h)), days(h.id()));
    }

    /** R-54-12: an accepted bill whose payment has a last day. payments: what closed it, with the day. The starting position and the advance are not counted. */
    public record Owed(int number, LocalDate due, BigDecimal left, List<LateInterest.Payment> payments) {}

    public List<Owed> owed(AppUser me, Header h) {
        BillLife.Placed placed = placed(me, h, receipts(me, h));
        int[] days = days(h.id());
        List<Owed> out = new ArrayList<>();
        for (Bill b : bills(me, h, placed, days)) {
            if (b.id() == null || b.opening() || b.number() == null || b.amount().signum() <= 0) continue;
            List<BillLife.Step> steps = steps(b.steps());
            if (steps.isEmpty()) continue;
            if (steps.getLast().kind() != Kind.ACCEPTED && steps.getLast().kind() != Kind.SENT) continue;
            out.add(new Owed(b.number(), BillLife.dayOf(steps, Kind.ACCEPTED).plusDays(days[1]), b.paidOn() != null ? BigDecimal.ZERO : b.left(),
                    placed.places().stream().filter(p -> b.id().equals(p.debt())).map(p -> new LateInterest.Payment(p.day(), p.amount())).toList()));
        }
        return out;
    }

    /** CB10: this right, or the finance person who follows the payment, on this chantier. */
    public boolean may(AppUser me, Header h, String perm) {
        return mayEach(me, perm).test(h);
    }

    /** VI-6: the same answer for a list of papers, asked once per chantier and never once per paper. Made again for each request, never kept. */
    public Predicate<Header> mayEach(AppUser me, String perm) {
        List<String> held = Stream.of(perm, FOLLOW).filter(p -> access.has(me, p)).toList();
        Map<UUID, Boolean> known = new HashMap<>();
        return h -> known.computeIfAbsent(h.projectId(), project -> held.stream().anyMatch(p -> access.sees(me, project, p)));
    }

    /** T288: the money of the client that paid these bills, the oldest first, with the same placing as the page of the market. Nothing for a market that this person may not read. */
    @Transactional(readOnly = true)
    public List<UUID> receiptsOf(AppUser me, Collection<UUID> bills) {
        return placesOf(me, "m.id in (select d.market_id from mkt_decompte d where d.id = any (?))", bills).stream().filter(p -> p.debt() != null && bills.contains(p.debt())).map(BillLife.Place::receipt).distinct().toList();
    }

    /** T288: the bills that this money of the client paid. */
    @Transactional(readOnly = true)
    public List<UUID> billsPaidBy(AppUser me, UUID movement) {
        return placesOf(me, "m.project_id in (select c.project_id from cash_movement c where c.id = any (?) and c.movement_type = 'IN')", List.of(movement)).stream()
                .filter(p -> movement.equals(p.receipt()) && p.debt() != null).map(BillLife.Place::debt).distinct().toList();
    }

    private List<BillLife.Place> placesOf(AppUser me, String which, Collection<UUID> ids) {
        if (ids.isEmpty() || !access.has(me, MarketAccess.READ)) return List.of();
        List<BillLife.Place> out = new ArrayList<>();
        for (UUID market : jdbc.queryForList("select m.id from mkt_market m where m.org_id = ? and " + which, UUID.class, me.getOrgId(), ids.toArray(UUID[]::new))) {
            access.headers(me, MarketAccess.READ).stream().filter(h -> h.id().equals(market)).forEach(h -> placed(me, h, receipts(me, h)).places().stream().filter(p -> p.credit() == null && p.receipt() != null).forEach(out::add));
        }
        return out;
    }

    /** The money that counts and that we kept (not what the starting position already holds, not what was given back). */
    List<MarketQuery.Receipt> receipts(AppUser me, Header h) {
        return afterGivingBack(query.receipts(me, h).stream().filter(MarketQuery::counts).toList());
    }

    /** AR4: what was given back to the client pays no bill. It is taken off the last receipts of that day or before, then off the others. */
    static List<MarketQuery.Receipt> afterGivingBack(List<MarketQuery.Receipt> all) {
        if (all.stream().noneMatch(r -> r.amount().signum() < 0)) return all;
        List<MarketQuery.Receipt> in = new ArrayList<>(all.stream().filter(r -> r.amount().signum() > 0).toList());
        for (MarketQuery.Receipt back : all.stream().filter(r -> r.amount().signum() < 0).toList()) {
            BigDecimal rest = back.amount().negate();
            for (boolean later : new boolean[] {false, true}) {
                for (int i = in.size() - 1; i >= 0 && rest.signum() > 0; i--) {
                    MarketQuery.Receipt r = in.get(i);
                    if (r.date().isAfter(back.date()) != later) continue;
                    BigDecimal taken = rest.min(r.amount());
                    rest = rest.subtract(taken);
                    in.set(i, new MarketQuery.Receipt(r.id(), r.number(), r.date(), r.label(), r.amount().subtract(taken), r.state()));
                }
            }
        }
        return in.stream().filter(r -> r.amount().signum() > 0).toList();
    }

    BillLife.Placed placed(AppUser me, Header h, List<MarketQuery.Receipt> receipts) {
        List<BillLife.Debt> debts = new ArrayList<>();
        LocalDate first = h.signedOn() != null ? h.signedOn() : LocalDate.EPOCH;
        if (h.advanceAmount().signum() > 0) debts.add(new BillLife.Debt(null, first, h.advanceAmount()));
        for (DecompteRow d : query.decomptes(me, h.id())) {
            if (d.figures() != null) debts.add(new BillLife.Debt(d.id(), d.periodEnd(), d.figures().net()));
        }
        List<BillLife.Choice> choices = jdbc.query("select movement_id, decompte_id, amount from mkt_receipt_place where org_id = ? and market_id = ? order by created_at, id",
                (rs, n) -> new BillLife.Choice(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getBigDecimal(3)), me.getOrgId(), h.id());
        return BillLife.place(debts, receipts.stream().map(r -> new BillLife.Receipt(r.id(), r.date(), r.amount())).toList(), choices);
    }

    private List<Bill> bills(AppUser me, Header h, BillLife.Placed placed, int[] days) {
        Map<UUID, List<StepRow>> said = stepsOf(me, h.id());
        Map<UUID, DecompteRow> rows = new HashMap<>();
        for (DecompteRow d : query.decomptes(me, h.id())) rows.put(d.id(), d);
        LocalDate today = LocalDate.now(MarketAccess.TUNIS);
        List<Bill> out = new ArrayList<>();
        for (BillLife.Settled s : placed.debts()) {
            List<StepRow> steps = said.getOrDefault(s.id(), List.of());
            BillLife.State state = s.id() == null && s.paidOn() == null ? new BillLife.State(s.paid().signum() > 0 ? "PART_PAID" : "ADVANCE", null, null, 0)
                    : BillLife.state(steps(steps), s, days[0], days[1], today);
            DecompteRow d = rows.get(s.id());
            LocalDate filed = BillLife.dayOf(steps(steps), Kind.FILED);
            Long took = filed == null || s.paidOn() == null || s.paidOn().isBefore(filed) ? null : java.time.temporal.ChronoUnit.DAYS.between(filed, s.paidOn());
            out.add(new Bill(s.id(), d == null ? null : d.number(), d != null && d.opening(), d == null ? h.signedOn() : d.periodEnd(), s.amount(), s.paid(), s.left(),
                    state, s.paidOn(), took, steps, d == null ? List.of() : next(steps, s)));
        }
        return out;
    }

    /** T451: a bill paid in part also accepts the reason, once; it is taken back like any step. */
    private static List<Kind> next(List<StepRow> steps, BillLife.Settled s) {
        List<Kind> next = new ArrayList<>(BillLife.next(steps(steps)));
        if (s.paid().signum() > 0 && s.left().signum() > 0 && steps.stream().noneMatch(x -> x.kind() == Kind.SHORT)) next.add(Kind.SHORT);
        return next;
    }

    /** What this client still has to pay, paper by paper, the oldest first. name: « décompte n°1 ». */
    public record Waiting(UUID projectId, String projectName, String name, BigDecimal left) {}

    @Transactional(readOnly = true)
    public List<Waiting> waiting(AppUser me, UUID partyId) {
        List<Waiting> out = new ArrayList<>();
        for (Header h : access.headers(me, MarketAccess.READ)) {
            if (!h.partyId().equals(partyId)) continue;
            for (Bill b : billsOf(me, h)) if (b.left().signum() > 0) out.add(new Waiting(h.projectId(), h.projectName(), b.id() == null ? "avance de démarrage" : "décompte n°" + b.number(), b.left()));
        }
        return out;
    }

    private static List<ReceiptRow> rows(List<MarketQuery.Receipt> receipts, BillLife.Placed placed, List<Bill> bills) {
        Map<UUID, Integer> numbers = new HashMap<>();
        for (Bill b : bills) numbers.put(b.id(), b.number());
        return receipts.stream().map(r -> {
            List<BillLife.Place> mine = placed.places().stream().filter(p -> p.credit() == null && java.util.Objects.equals(p.receipt(), r.id())).toList();
            Map<UUID, BigDecimal> sums = new java.util.LinkedHashMap<>();
            for (BillLife.Place p : mine) sums.merge(p.debt(), p.amount(), BigDecimal::add);
            List<PlaceRow> places = sums.entrySet().stream().map(e -> new PlaceRow(e.getKey(), numbers.get(e.getKey()), e.getValue())).toList();
            BigDecimal used = places.stream().map(PlaceRow::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
            return new ReceiptRow(r.id(), places, Decompte.money(r.amount()).subtract(used), mine.stream().anyMatch(BillLife.Place::chosen));
        }).toList();
    }

    /** The steps of the bills of a market that were not cancelled, in the order they were said. */
    private Map<UUID, List<StepRow>> stepsOf(AppUser me, UUID marketId) {
        Map<UUID, List<StepRow>> out = new HashMap<>();
        jdbc.query("""
                select s.decompte_id, s.id, s.kind, s.on_date, s.note, coalesce(u.full_name, u.email)
                  from mkt_bill_step s join mkt_decompte d on d.id = s.decompte_id left join app_user u on u.id = s.created_by
                 where s.org_id = ? and d.market_id = ? and s.cancelled_at is null order by s.created_at, s.id
                """, rs -> {
            out.computeIfAbsent(rs.getObject(1, UUID.class), k -> new ArrayList<>()).add(new StepRow(rs.getObject(2, UUID.class), Kind.valueOf(rs.getString(3)),
                    rs.getDate(4).toLocalDate(), rs.getString(5), rs.getString(6)));
        }, me.getOrgId(), marketId);
        return out;
    }

    static List<BillLife.Step> steps(List<StepRow> rows) {
        return rows.stream().filter(s -> s.kind() != Kind.SHORT).map(s -> new BillLife.Step(s.kind(), s.day())).toList();
    }

    private int[] days(UUID marketId) {
        return jdbc.queryForObject("select accept_days, pay_days from mkt_market where id = ?", (rs, n) -> new int[] {rs.getInt(1), rs.getInt(2)}, marketId);
    }
}
