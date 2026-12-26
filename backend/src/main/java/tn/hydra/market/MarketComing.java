package tn.hydra.market;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.market.BillLife.Kind;
import tn.hydra.market.ExpectedMoney.Expected;
import tn.hydra.market.ExpectedMoney.Said;
import tn.hydra.market.ExpectedMoney.When;
import tn.hydra.market.MarketAccess.Header;
import tn.hydra.market.MarketBills.Bill;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** T65 (docs/modules/market/argent-attendu.md): the client money still to come, of one market (its page) or of all those a person sees (« Prévision »). It only reads. */
@Service
public class MarketComing {

    /** kept: by the issued décomptes; back: the receipts marked (AA9). */
    public record Retention(BigDecimal kept, BigDecimal back, BigDecimal left, LocalDate finalAcceptance, LocalDate expectedOn, When when) {}

    public record Caution(UUID id, String kind, String bank, String reference, BigDecimal amount, BigDecimal blocked, LocalDate issuedOn, LocalDate expectedOn, LocalDate releasedOn,
                          String note, int version, When when) {}

    /** bills: the advance and the bills with something left, dated or not. */
    public record Coming(List<Expected> bills, Retention retention, List<Caution> cautions, boolean canSay, boolean canMark) {}

    private final JdbcTemplate jdbc;
    private final MarketAccess access;
    private final MarketBills bills;
    private final MarketQuery query;

    public MarketComing(JdbcTemplate jdbc, MarketAccess access, MarketBills bills, MarketQuery query) {
        this.jdbc = jdbc;
        this.access = access;
        this.bills = bills;
        this.query = query;
    }

    @Transactional(readOnly = true)
    public Coming read(AppUser me, UUID marketId) {
        Header h = access.header(me, marketId, MarketAccess.READ);
        LocalDate today = LocalDate.now(MarketAccess.TUNIS);
        return new Coming(expected(me, h, bills.billsOf(me, h), bills.delayOf(me, h.partyId()), today), retention(me, h, today), cautions(me, h, today),
                bills.may(me, h, MarketAccess.WRITE), bills.may(me, h, MarketAccess.ISSUE));
    }

    /** False: this person sees no client market at all, and the forecast must say so (AA11). */
    public boolean seesMarkets(AppUser me) {
        return access.has(me, MarketAccess.READ);
    }

    /** Everything still to come on the markets this person sees. */
    @Transactional(readOnly = true)
    public List<Expected> all(AppUser me, LocalDate today) {
        Map<Header, List<Bill>> markets = new LinkedHashMap<>();
        Map<UUID, List<Bill>> clients = new HashMap<>();
        for (Header h : access.headers(me, MarketAccess.READ)) {
            List<Bill> of = bills.billsOf(me, h);
            markets.put(h, of);
            clients.computeIfAbsent(h.partyId(), k -> new ArrayList<>()).addAll(of);
        }
        List<Expected> out = new ArrayList<>();
        markets.forEach((h, of) -> {
            out.addAll(ExpectedMoney.less(expected(me, h, of, MarketBills.delay(clients.get(h.partyId())), today), inCircuit(me, h)));
            Retention r = retention(me, h, today);
            if (r.left().compareTo(BillLife.ROUNDING) > 0) out.add(new Expected(h.id(), h.projectId(), ExpectedMoney.Kind.RETENTION, null, "Retenue de garantie", who(h), r.left(), r.when()));
            for (Caution c : cautions(me, h, today)) {
                if (c.releasedOn() == null && c.blocked().signum() > 0) {
                    out.add(new Expected(h.id(), h.projectId(), ExpectedMoney.Kind.CAUTION, c.id(), MarketWords.caution(c.kind()) + " : argent bloqué", who(h), c.blocked(), c.when()));
                }
            }
        });
        return out;
    }

    /** One issued décompte, without any amount: paidOn null = not paid; expected null = nobody knows when. */
    public record ClientDay(int number, LocalDate periodEnd, LocalDate paidOn, LocalDate expected) {}

    /** T177 (contrat-faits.md CF11): when the client paid, or should pay, the décomptes of these chantiers, oldest first. The same answer for everybody: a day of payment does not depend on who reads. */
    @Transactional(readOnly = true)
    public Map<UUID, List<ClientDay>> clientDays(AppUser me, java.util.Set<UUID> projects, LocalDate today) {
        List<Header> all = projects.isEmpty() ? List.of() : access.ofCompany(me.getOrgId());
        java.util.Set<UUID> clients = all.stream().filter(h -> projects.contains(h.projectId())).map(Header::partyId).collect(java.util.stream.Collectors.toSet());
        Map<Header, List<Bill>> markets = new LinkedHashMap<>();
        Map<UUID, List<Bill>> of = new HashMap<>();
        for (Header h : all) {
            if (!clients.contains(h.partyId())) continue;
            List<Bill> mine = bills.billsOf(me, h);
            of.computeIfAbsent(h.partyId(), k -> new ArrayList<>()).addAll(mine);
            if (projects.contains(h.projectId())) markets.put(h, mine);
        }
        Map<UUID, List<ClientDay>> out = new HashMap<>();
        markets.forEach((h, mine) -> {
            Map<UUID, LocalDate> when = new HashMap<>();
            for (Expected e : expected(me, h, mine, MarketBills.delay(of.get(h.partyId())), today)) when.put(e.refId(), e.when().date());
            for (Bill b : mine) if (b.id() != null && b.number() != null) out.computeIfAbsent(h.projectId(), k -> new ArrayList<>()).add(new ClientDay(b.number(), b.day(), b.paidOn(), when.get(b.id())));
        });
        out.values().forEach(l -> l.sort(java.util.Comparator.comparing(ClientDay::periodEnd).thenComparing(ClientDay::number)));
        return out;
    }

    /** AA1. */
    private List<Expected> expected(AppUser me, Header h, List<Bill> of, BillLife.Delay delay, LocalDate today) {
        Map<UUID, Said> said = new HashMap<>();
        // AA6: a bill sent back after a person gave a date has no date any more
        jdbc.query("""
                select e.decompte_id, e.expected_on, e.note, coalesce(u.full_name, u.email) from mkt_expected_date e left join app_user u on u.id = e.created_by
                 where e.org_id = ? and e.market_id = ? and e.cancelled_at is null and not exists (select 1 from mkt_bill_step s
                       where s.decompte_id = e.decompte_id and s.kind = 'RETURNED' and s.cancelled_at is null and s.created_at > e.created_at)
                """, rs -> { said.put(rs.getObject(1, UUID.class), new Said(rs.getDate(2).toLocalDate(), rs.getString(3), rs.getString(4))); }, me.getOrgId(), h.id());
        List<Expected> out = new ArrayList<>();
        for (Bill b : of) {
            if (b.left().compareTo(BillLife.ROUNDING) <= 0) continue;
            List<BillLife.Step> steps = MarketBills.steps(b.steps());
            boolean returned = !steps.isEmpty() && steps.getLast().kind() == Kind.RETURNED;
            boolean advance = b.id() == null;
            out.add(new Expected(h.id(), h.projectId(), advance ? ExpectedMoney.Kind.ADVANCE : ExpectedMoney.Kind.BILL, b.id(), advance ? "Avance de démarrage" : "Décompte n°" + b.number(),
                    who(h), b.left(), ExpectedMoney.bill(advance, said.get(b.id()), returned, BillLife.dayOf(steps, Kind.FILED), delay, today)));
        }
        return out;
    }

    private Retention retention(AppUser me, Header h, LocalDate today) {
        LocalDate[] days = jdbc.queryForObject("select final_acceptance_on, retention_on from mkt_market where id = ? and org_id = ?",
                (rs, n) -> new LocalDate[] {MarketAccess.day(rs.getDate(1)), MarketAccess.day(rs.getDate(2))}, h.id(), me.getOrgId());
        BigDecimal kept = query.decomptes(me, h.id()).stream().filter(d -> d.figures() != null).map(d -> d.figures().retention()).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal back = query.known(me, h).stream().filter(r -> "RETENTION".equals(r.state())).map(MarketQuery.Receipt::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
        return new Retention(kept, back, kept.subtract(back), days[0], days[1], ExpectedMoney.retention(days[1], days[0], today));
    }

    private List<Caution> cautions(AppUser me, Header h, LocalDate today) {
        return jdbc.query("""
                select id, kind, bank, reference, amount, blocked, issued_on, expected_on, released_on, note, version from mkt_caution
                 where org_id = ? and market_id = ? and archived_at is null order by released_on nulls first, expected_on nulls first, created_at
                """, (rs, n) -> new Caution(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4), rs.getBigDecimal(5), rs.getBigDecimal(6), MarketAccess.day(rs.getDate(7)),
                MarketAccess.day(rs.getDate(8)), MarketAccess.day(rs.getDate(9)), rs.getString(10), rs.getInt(11), ExpectedMoney.caution(MarketAccess.day(rs.getDate(8)), today)), me.getOrgId(), h.id());
    }

    /** AA7: receipts of this client on this chantier waiting for their visa. */
    private BigDecimal inCircuit(AppUser me, Header h) {
        return jdbc.queryForObject("""
                select coalesce(sum(m.amount), 0) from cash_movement m join process_instance i on i.id = m.process_instance_id and i.status = 'RUNNING'
                 where m.org_id = ? and m.status = 'DRAFT' and m.movement_type = 'IN' and m.party_id = ? and m.project_id = ?
                """, BigDecimal.class, me.getOrgId(), h.partyId(), h.projectId());
    }

    private static String who(Header h) {
        return h.partyName() + " · " + h.projectName();
    }
}
