package tn.hydra.subcontract;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.place.RockDue;
import tn.hydra.subcontract.AccountQuery.Payment;
import tn.hydra.subcontract.OpeningQuery.Opening;
import tn.hydra.subcontract.SubcontractAccess.Header;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * T383 (docs/modules/subcontract/compte-du-sous-traitant.md CS9 to CS13): the account of a subcontractor as he reads it. The figures come from {@link AccountQuery}, the one calculation of the office: no total is made here.
 * What is left out is left out on purpose: a label typed by the office, who was paid in his place, what waits for a decision, and every note of the office.
 */
@Component
public class HisAccount {

    /** done: on a validated attachement; amount: done × his price. accepted: accepted on site, on no attachement yet. Null = nothing. */
    public record Work(UUID id, String designation, String unit, BigDecimal planned, BigDecimal done, BigDecimal price, BigDecimal amount, BigDecimal accepted) {}

    /** priced: his contract says a price for the rock. Metres of his trenches. */
    public record Rock(boolean priced, BigDecimal accepted, BigDecimal waiting, BigDecimal refused) {}

    /** One line of the account, in the order of the page of the office. sign: 1 or -1 in the calculation, 0 for a total. */
    public record Row(String code, BigDecimal amount, int sign) {}

    /** T431 (FF6): what he said of a line, and what the office answered. state: OPEN, KEPT or CORRECTED. */
    public record Said(String state, String reason, String answer) {}

    /**
     * What was taken from him. id: the line he may contest, null when it is inside the starting position. kind: STOCK, LENT, PAYMENT, LATE or BEFORE (before HYDRA).
     * what: the material or the machine; for a payment made for him its nature (« Location »), never who was paid. counted: false while he contests it, or when he was right: it is not in the total.
     */
    public record Taken(UUID id, String kind, LocalDate day, String what, BigDecimal quantity, String unit, BigDecimal price, BigDecimal amount, boolean counted, Said said) {}

    /** state: PAID, IN_PROGRESS, OPENING (before HYDRA) or GIVEN_BACK (below zero). withheld: the part of amount that we keep and pay to the State, null when none; received: the rest, what his bank shows (FF5), null when nothing is withheld. how: « Virement », « Chèque ». */
    public record Paid(UUID id, LocalDate day, BigDecimal amount, String state, BigDecimal withheld, BigDecimal received, String how, Said said) {}

    /** An attachement. state: VALIDATED, BEFORE (before HYDRA) or CHECKING, then without an amount: it counts nothing yet. */
    public record Paper(UUID id, int number, LocalDate day, String state, BigDecimal amount, Said said) {}

    /** What happens next, and who holds it: OFFICE, CLIENT or HIM. Never the name of a person. */
    public record Next(String code, String holder) {}

    public record Contract(UUID id, String reference, String title, String site, boolean pricesHt, Next next, List<Work> works, Rock rock, List<Paper> papers, List<Row> rows, BigDecimal left, List<Taken> taken, List<Paid> paid) {}

    private final JdbcTemplate jdbc;
    private final AccountQuery query;
    private final OpeningQuery openings;
    private final SiteWorkQuery site;
    private final ContractDetail detail;

    public HisAccount(JdbcTemplate jdbc, AccountQuery query, OpeningQuery openings, SiteWorkQuery site, ContractDetail detail) {
        this.jdbc = jdbc;
        this.query = query;
        this.openings = openings;
        this.site = site;
        this.detail = detail;
    }

    /** org and firm: those of his token, never of the request. */
    @Transactional(readOnly = true)
    public List<Contract> of(UUID org, UUID firm) {
        AppUser office = new AppUser();                      // these readings ask the company only; whose contracts is decided by the line below
        office.setOrgId(org);
        return jdbc.query(SubcontractAccess.HEADER_SQL + " and c.party_id = ? order by p.name, c.reference, c.id", (rs, i) -> SubcontractAccess.header(rs), org, true, null, SubcontractAccess.READ, firm)
                .stream().map(h -> contract(office, h)).toList();
    }

    private Contract contract(AppUser office, Header h) {
        List<AccountQuery.Line> lines = query.lines(office, h.id());
        LocalDate today = LocalDate.now(SubcontractAccess.TUNIS);
        Map<UUID, SiteWorkQuery.Site> onSite = site.of(office, h, lines, today);
        List<Work> works = lines.stream().map(l -> {
            return new Work(l.id(), l.designation(), l.unit(), l.quantity(), l.done(), l.unitPrice(), l.doneAmount(), SiteWorkQuery.more(onSite, l));
        }).toList();
        Map<UUID, Said> said = said(h.id());
        RockDue.Due rock = site.rock(office, h, today);
        Rock his = rock.metres().none() ? null : new Rock(rock.price() != null, rock.metres().accepted(), rock.metres().waiting(), rock.metres().refused());
        Account.Lines a = query.account(office, h);
        Opening start = openings.of(office, h.id());
        List<Paper> papers = detail.attachments(h.id(), lines).stream().map(p -> {
            boolean open = "DRAFT".equals(p.status());
            boolean before = start != null && start.id().equals(p.id());
            return new Paper(open || before ? null : p.id(), p.number(), p.periodEnd(), open ? "CHECKING" : before ? "BEFORE" : "VALIDATED", open ? null : p.periodAmount(), said.get(p.id()));
        }).toList();
        boolean ht = "HT".equals(h.priceBasis());
        return new Contract(h.id(), h.reference(), h.title(), h.projectName(), ht, next(a, works, papers, his), works, his, papers, rows(a, ht), a.left(), taken(start, office, h, said), paid(query.payments(office, h), said));
    }

    /** The one that is nearest to his money. */
    private static Next next(Account.Lines a, List<Work> works, List<Paper> papers, Rock rock) {
        if (a.inCircuit().signum() > 0) return new Next("PAYMENT", "OFFICE");
        if (papers.stream().anyMatch(p -> "CHECKING".equals(p.state()))) return new Next("CHECK_PAPER", "OFFICE");
        if (a.left().signum() > 0) return new Next("PAY", "OFFICE");
        if (works.stream().anyMatch(w -> w.accepted() != null)) return new Next("MAKE_PAPER", "OFFICE");
        if (rock != null && rock.priced() && rock.waiting().signum() > 0) return new Next("ROCK", "CLIENT");
        return new Next("WORK", "HIM");
    }

    /** The lines that make the total, for his phone and for the bon that pays him (FF15). */
    public static List<Row> rows(Account.Lines a, boolean ht) {
        List<Row> out = new ArrayList<>(List.of(new Row("WORKS", a.works(), 1)));
        if (ht) out.addAll(List.of(new Row("VAT", a.vat(), 1), new Row("WORKS_TTC", a.worksTtc(), 0)));
        add(out, "RETENTION", a.retention(), -1);
        add(out, "SUPPLIED", a.supplied(), -1);
        add(out, "PAID_FOR_HIM", a.paidForHim(), -1);
        add(out, "LATE", a.late(), -1);
        out.add(new Row("DUE", a.due(), 0));
        add(out, "PAID", a.paid(), -1);
        add(out, "IN_PROGRESS", a.inCircuit(), -1);
        add(out, "ADVANCE_OPEN", a.advanceOpen(), 1);
        out.add(new Row("LEFT", a.left(), 0));
        return out;
    }

    private static void add(List<Row> out, String code, BigDecimal amount, int sign) { if (amount.signum() != 0) out.add(new Row(code, amount, sign)); }

    /** The last word on each line: what he contested, by his phone or at the office. */
    private Map<UUID, Said> said(UUID contract) {
        Map<UUID, Said> out = new java.util.HashMap<>();
        jdbc.query("select coalesce(attachment_id, charge_id, movement_id), status, reason, answer from sub_dispute where contract_id = ? and kind <> 'OTHER' order by created_at", rs -> {
            out.put(rs.getObject(1, UUID.class), new Said(rs.getString(2), rs.getString(3), rs.getString(4)));
        }, contract);
        return out;
    }

    private List<Taken> taken(Opening start, AppUser office, Header h, Map<UUID, Said> said) {
        List<Taken> out = new ArrayList<>();
        if (start != null) start.charges().stream().filter(c -> "DEDUCT".equals(c.decision()) && c.amount().signum() != 0).forEach(c -> out.add(new Taken(null, "BEFORE", start.asOf(), null, null, null, null, c.amount(), true, null)));
        query.charges(office, h.id()).stream().filter(c -> !c.cancelled() && ("DEDUCT".equals(c.decision()) || answered(said.get(c.id()), c.decision()))).forEach(c -> {
            boolean thing = !"PAYMENT".equals(c.source()) && !"LATE".equals(c.source());
            out.add(new Taken(c.id(), c.source(), c.date(), thing ? c.label() : "PAYMENT".equals(c.source()) ? SubcontractWords.nature(c.nature()) : null, thing ? c.quantity() : null, thing ? c.unit() : null, thing ? c.unitPrice() : null,
                    c.amount(), "DEDUCT".equals(c.decision()), said.get(c.id())));
        });
        return out;
    }

    /** A line he contests waits (ASK), a line where he was right is given up (OFFERED): both stay on his phone, outside his total. Any other line not decided is not said (CS11). */
    private static boolean answered(Said s, String decision) { return s != null && ("OPEN".equals(s.state()) && "ASK".equals(decision) || "CORRECTED".equals(s.state()) && "OFFERED".equals(decision)); }

    /** What is already inside the starting position is not said twice. */
    private static List<Paid> paid(List<Payment> all, Map<UUID, Said> said) {
        return all.stream().filter(p -> !"COVERED".equals(p.state())).map(p -> new Paid(AccountQuery.moved(p) ? p.id() : null, p.date(), p.amount(), p.state(), p.withheld(), p.withheld() == null ? null : p.amount().subtract(p.withheld()), p.mode(), said.get(p.id()))).toList();
    }
}
