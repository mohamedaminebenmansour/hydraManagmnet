package tn.hydra.subcontract;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.common.ExcelTable;
import tn.hydra.common.OncePerRead;
import tn.hydra.subcontract.OpeningQuery.Opening;
import tn.hydra.subcontract.SubcontractAccess.Header;
import tn.hydra.tax.TaxRates;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * T24 (spec §6 ST1, §8): the account of each subcontract, read again each time from the contract, the validated attachements, the linked documents
 * and the payments to the subcontractor. Nothing is stored (CS-1).
 */
@Service
public class AccountQuery {

    /**
     * One contract line with its validated cumul (ST4). quantity = the line + its avenants (ST13); amended = the sum moved by avenants;
     * addedBy = the number of the avenant that added the line (null: the contract itself). articleId, article: its article of the bordereau (T87), with its
     * name of today.
     */
    public record Line(UUID id, int position, String code, String designation, String unit, BigDecimal quantity, BigDecimal unitPrice,
                       BigDecimal amount, BigDecimal done, BigDecimal doneAmount, BigDecimal draft, boolean used, UUID contractId,
                       BigDecimal amended, Integer addedBy, UUID articleId, String article) {}

    /**
     * A payment to the subcontractor: PAID (posted, not cancelled), IN_PROGRESS (in its approval circuit), COVERED (inside the starting position, not
     * counted again, SD3), OPENING (the total already paid before HYDRA; no id) or GIVEN_BACK (he gave money back, below zero: T295, AR1).
     * T431 (FF4, FF5): mode and reference = how it was paid; withheld = the part of amount kept for the State, null when none.
     */
    public record Payment(UUID id, String number, LocalDate date, String label, BigDecimal amount, String state, String mode, String reference, BigDecimal withheld) {
        Payment(UUID id, String number, LocalDate date, String label, BigDecimal amount, String state) { this(id, number, date, label, amount, state, null, null, null); }
    }

    /** A row of the list « Sous-traitants ». */
    public record Row(UUID id, String reference, String title, UUID projectId, String projectName, UUID partyId, String partyName,
                      BigDecimal contractAmount, BigDecimal works, BigDecimal due, BigDecimal paid, BigDecimal left, String state,
                      boolean aboveCap, int toDecide, boolean draft) {}

    private final JdbcTemplate jdbc;
    private final SubcontractAccess access;
    private final OpeningQuery openings;
    private final TaxRates rates;

    public AccountQuery(JdbcTemplate jdbc, SubcontractAccess access, OpeningQuery openings, TaxRates rates) {
        this.rates = rates;
        this.jdbc = jdbc;
        this.access = access;
        this.openings = openings;
    }

    /** One contract with its calculated account. lastPaid: day of the last payment counted in it, null when nothing was paid; payers: who made these payments. */
    public record Standing(Header head, Account.Lines account, LocalDate lastPaid, Set<UUID> payers) {}

    /** Every contract this person sees, with its account: the one source of the list and of « Deux preuves » (DC4). */
    @Transactional(readOnly = true)
    public List<Standing> standings(AppUser me) {
        return OncePerRead.list(List.of("standings", me.getId()), () -> readStandings(me));
    }

    private List<Standing> readStandings(AppUser me) {
        List<Header> heads = access.headers(me, SubcontractAccess.READ);
        if (heads.isEmpty()) return List.of();
        Map<UUID, List<Line>> lines = new HashMap<>();
        for (Line l : lines(me, null)) lines.computeIfAbsent(l.contractId(), k -> new ArrayList<>()).add(l);
        Map<UUID, List<Account.Charge>> charges = new HashMap<>();
        jdbc.query(CHARGE_SQL + " order by c.created_at", rs -> {
            if (!rs.getBoolean(13)) charges.computeIfAbsent(rs.getObject(2, UUID.class), k -> new ArrayList<>())
                    .add(new Account.Charge(rs.getString(3), rs.getString(10), rs.getBigDecimal(9)));
        }, me.getOrgId());
        Map<UUID, Opening> starts = openings.all(me, null);
        starts.forEach((contract, o) -> charges.computeIfAbsent(contract, k -> new ArrayList<>()).addAll(o.charges()));
        Map<UUID, BigDecimal[]> paid = new HashMap<>();
        Map<UUID, LocalDate> last = new HashMap<>();
        Map<UUID, Set<UUID>> payers = new HashMap<>();
        jdbc.query("""
                select c.id, coalesce(sum(hydra_sub_counted(m.id, m.amount)) filter (where s.state = 'PAID'), 0),
                       coalesce(sum(hydra_sub_counted(m.id, m.amount)) filter (where s.state = 'IN_PROGRESS'), 0),
                       max(m.movement_date) filter (where s.state <> 'NONE'),
                       string_agg(distinct m.created_by::text, ',') filter (where s.state <> 'NONE')
                  from sub_contract c join cash_movement m on m.org_id = c.org_id and m.party_id = c.party_id and m.project_id = c.project_id
                  cross join lateral (select """ + STATE_SQL + """
                   as state) s
                 where c.org_id = ? and c.archived_at is null
                   and not (s.state = 'PAID' and """ + COVERED_SQL + """
                   ) group by c.id
                """, rs -> {
            paid.put(rs.getObject(1, UUID.class), new BigDecimal[] {rs.getBigDecimal(2), rs.getBigDecimal(3)});
            if (rs.getDate(4) != null) last.put(rs.getObject(1, UUID.class), rs.getDate(4).toLocalDate());
            if (rs.getString(5) != null) payers.put(rs.getObject(1, UUID.class), Arrays.stream(rs.getString(5).split(",")).map(UUID::fromString).collect(Collectors.toSet()));
        }, me.getOrgId());
        Map<UUID, BigDecimal> back = new HashMap<>();
        jdbc.query("""
                select c.id, sum(b.amount) from sub_contract c join money_given_back b on b.org_id = c.org_id and b.party_id = c.party_id and b.project_id = c.project_id and b.side = 'SUB'
                 where c.org_id = ? and c.archived_at is null and not hydra_sub_covered(c.id, b.day, b.known_at) group by c.id
                """, rs -> { back.put(rs.getObject(1, UUID.class), rs.getBigDecimal(2)); }, me.getOrgId());
        Map<UUID, Integer> handed = handed(me, null);
        Map<UUID, BigDecimal> vatLater = rates.vatLater(me.getOrgId(), null);
        Map<UUID, Account.Advance> advances = advances(me, null, null);
        return heads.stream().map(h -> {
            BigDecimal[] p = paid.getOrDefault(h.id(), new BigDecimal[] {BigDecimal.ZERO, BigDecimal.ZERO});
            BigDecimal before = (starts.containsKey(h.id()) ? starts.get(h.id()).paid() : BigDecimal.ZERO).subtract(back.getOrDefault(h.id(), BigDecimal.ZERO));
            Account.Lines a = Account.of(terms(h, vatLater), works(lines.getOrDefault(h.id(), List.of())), charges.getOrDefault(h.id(), List.of()), before.add(p[0]), p[1],
                    handed.getOrDefault(h.id(), 0), advances.getOrDefault(h.id(), Account.Advance.AT_ONCE));
            return new Standing(h, a, last.get(h.id()), payers.getOrDefault(h.id(), Set.of()));
        }).toList();
    }

    @Transactional(readOnly = true)
    public List<Row> list(AppUser me) {
        List<Standing> all = standings(me);
        if (all.isEmpty()) return List.of();
        Map<UUID, Boolean> drafts = new HashMap<>();
        jdbc.query("select contract_id from sub_attachment where org_id = ? and status = 'DRAFT' and archived_at is null",
                rs -> { drafts.put(rs.getObject(1, UUID.class), true); }, me.getOrgId());
        return all.stream().map(s -> {
            Header h = s.head();
            Account.Lines a = s.account();
            return new Row(h.id(), h.reference(), h.title(), h.projectId(), h.projectName(), h.partyId(), h.partyName(), a.contractAmount(),
                    a.worksTtc(), a.due(), a.paid().add(a.inCircuit()), a.left(), a.state(), a.aboveCap(), a.toDecideCount() + a.handed(),
                    drafts.containsKey(h.id()));
        }).toList();
    }

    /** « Exporter Excel » of the list: the rows of the page's filters (same rules as the screen), and a total line. */
    @Transactional(readOnly = true)
    public byte[] export(AppUser me, List<String> projectsAsked, List<String> partiesAsked, List<String> statesAsked, String q) {
        List<String> projects = given(projectsAsked), parties = given(partiesAsked), states = given(statesAsked);
        List<String> words = q == null ? List.of() : List.of(plain(q).split("\\s+")).stream().filter(w -> !w.isEmpty()).toList();
        List<Row> rows = list(me).stream().filter(r -> projects.isEmpty() || projects.contains(r.projectName()))
                .filter(r -> parties.isEmpty() || parties.contains(r.partyName())).filter(r -> states.isEmpty() || states.contains(r.state()))
                .filter(r -> words.stream().allMatch(w -> plain(r.reference() + " " + r.title() + " " + r.partyName() + " " + r.projectName()).contains(w)))
                .toList();
        List<Object[]> out = new ArrayList<>(rows.stream().map(r -> new Object[] {r.reference(), r.title(), r.partyName(), r.projectName(),
                r.contractAmount(), r.works(), r.due(), r.paid(), r.left(), SubcontractWords.state(r.state())}).toList());
        out.add(new Object[] {"Total", null, null, null, total(rows, Row::contractAmount), total(rows, Row::works), total(rows, Row::due),
                total(rows, Row::paid), total(rows, Row::left), null});
        return ExcelTable.write("Sous-traitants", new String[] {"Contrat", "Objet", "Sous-traitant", "Chantier", "Montant du contrat", "Travaux validés",
                "Dû", "Payé ou en circuit", "Reste à payer", "État"}, out);
    }

    /**
     * The account before a new payment, for whoever may read it: empty without a contract with this person on this chantier. replaces: the request it takes
     * the place of, not counted twice.
     */
    @Transactional(readOnly = true)
    public Optional<Account.Lines> beforePaying(AppUser me, UUID partyId, UUID projectId, UUID replaces) {
        if (partyId == null || projectId == null) return Optional.empty();
        return access.headers(me, SubcontractAccess.READ).stream().filter(h -> h.partyId().equals(partyId) && h.projectId().equals(projectId)).findFirst()
                .map(h -> account(me, h, payments(me, h).stream().filter(p -> p.id() == null || !p.id().equals(replaces)).toList(), replaces));
    }

    /** The account of one contract (ST1) and its parts. */
    Account.Lines account(AppUser me, Header h) {
        return account(me, h, payments(me, h), null);
    }

    private Account.Lines account(AppUser me, Header h, List<Payment> pays, UUID except) {
        Opening start = openings.of(me, h.id());
        List<Account.Charge> charges = new ArrayList<>(start == null ? List.of() : start.charges());
        charges(me, h.id()).stream().filter(c -> !c.cancelled()).forEach(c -> charges.add(new Account.Charge(c.source(), c.decision(), c.amount())));
        return Account.of(terms(h, rates.vatLater(me.getOrgId(), h.id())), works(lines(me, h.id())), charges, sum(pays, "PAID").add(sum(pays, "OPENING")).add(sum(pays, "GIVEN_BACK")), sum(pays, "IN_PROGRESS"), handed(me, h.id()).getOrDefault(h.id(), 0),
                advances(me, h.id(), except).getOrDefault(h.id(), Account.Advance.AT_ONCE));
    }

    /** AS5: the advance of each contract that is not repaid at once. contractId null: all; except: a payment being written, not counted. */
    private Map<UUID, Account.Advance> advances(AppUser me, UUID contractId, UUID except) {
        Map<UUID, Account.Advance> out = new HashMap<>();
        jdbc.query("""
                select c.id, v.given, v.open from sub_contract c cross join lateral hydra_sub_advance(c.id, ?) v
                 where c.org_id = ? and c.archived_at is null and c.advance_way <> 'ONCE' and v.number is null and (?::uuid is null or c.id = ?)
                """, rs -> { out.put(rs.getObject(1, UUID.class), new Account.Advance(rs.getBigDecimal(2), rs.getBigDecimal(3))); }, except, me.getOrgId(), contractId, contractId);
        return out;
    }

    /** ST14: per contract, the stock exits of its chantier given to its subcontractor and not linked to any contract yet. contractId null: all. */
    Map<UUID, Integer> handed(AppUser me, UUID contractId) {
        Map<UUID, Integer> out = new HashMap<>();
        jdbc.query("""
                select c.id, (select count(*) from sub_handed g
                               where g.org_id = c.org_id and g.party_id = c.party_id and g.project_id = c.project_id and not hydra_sub_covered(c.id, g.move_date, g.created_at)
                                 and not exists (select 1 from sub_charge x where x.stock_move_id = g.move_id and x.archived_at is null))
                           + (select count(*) from cash_movement m
                               where m.org_id = c.org_id and m.for_party_id = c.party_id and m.project_id = c.project_id and m.movement_type = 'OUT'
                                 and m.status = 'POSTED' and m.reverses_id is null
                                 and not hydra_sub_covered(c.id, m.movement_date, coalesce(m.posted_at, m.created_at))
                                 and not exists (select 1 from cash_movement r where r.reverses_id = m.id and r.status = 'POSTED')
                                 and not exists (select 1 from sub_charge x where x.movement_id = m.id and x.archived_at is null))
                           + (select count(*) from sub_lent_open s where s.org_id = c.org_id and s.contract_id = c.id)
                  from sub_contract c
                 where c.org_id = ? and c.archived_at is null and (?::uuid is null or c.id = ?)
                """, rs -> { if (rs.getInt(2) > 0) out.put(rs.getObject(1, UUID.class), rs.getInt(2)); }, me.getOrgId(), contractId, contractId);
        return out;
    }

    /** The contract lines, with the validated cumul and the quantity of the open draft. contractId null: every contract of the company. */
    List<Line> lines(AppUser me, UUID contractId) {
        return jdbc.query("""
                select l.id, l.position, l.code, l.designation, l.unit, l.quantity + coalesce(am.delta, 0), l.unit_price,
                       coalesce(sum(a.quantity) filter (where t.status = 'VALIDATED'), 0),
                       coalesce(sum(a.quantity) filter (where t.status = 'DRAFT'), 0),
                       bool_or(t.status = 'VALIDATED'), l.contract_id, coalesce(am.delta, 0), sa.number, l.article_id,
                       (select concat_ws(' — ', nullif(trim(b.article_no), ''), b.designation) from bordereau_line b join bordereau_version v on v.id = b.version_id
                         where b.org_id = l.org_id and b.article_id = l.article_id order by v.status = 'ACTIVE' desc, v.version_no desc limit 1)
                  from sub_contract_line l
                  left join sub_attachment_line a on a.contract_line_id = l.id
                  left join sub_attachment t on t.id = a.attachment_id and t.archived_at is null
                  left join lateral (select sum(d.quantity_delta) delta from sub_amendment_line d where d.contract_line_id = l.id) am on true
                  left join sub_amendment sa on sa.id = l.amendment_id
                 where l.org_id = ? and (?::uuid is null or l.contract_id = ?)
                 group by l.id, am.delta, sa.number order by l.contract_id, l.position
                """, (rs, n) -> {
            BigDecimal q = rs.getBigDecimal(6), price = rs.getBigDecimal(7), done = rs.getBigDecimal(8);
            return new Line(rs.getObject(1, UUID.class), rs.getInt(2), rs.getString(3), rs.getString(4), rs.getString(5), q, price,
                    Account.money(q.multiply(price)), done, Account.money(done.multiply(price)), rs.getBigDecimal(9), rs.getBoolean(10),
                    rs.getObject(11, UUID.class), rs.getBigDecimal(12), (Integer) rs.getObject(13), rs.getObject(14, UUID.class), rs.getString(15));
        }, me.getOrgId(), contractId, contractId);
    }

    /** A linked document (ST6). amount: stock and lent = quantity × price of the link; payment = its amount. cancelled: the payment was cancelled since.
     *  sheetNow: what the sheet of the day says today when it is no longer the quantity counted here, 0 = the sheet no longer says it (QA-10). */
    public record ChargeRow(UUID id, String source, UUID refId, LocalDate date, String label, String who, BigDecimal quantity, String unit,
                            BigDecimal unitPrice, BigDecimal amount, String decision, String note, boolean cancelled, String decidedBy, int version, BigDecimal sheetNow, String nature) {}

    /** Columns: id, contract, source, ref, date, label, who, quantity, amount, decision, note, unit price, cancelled, unit, decided by, version, sheet now, nature of the payment. */
    static final String CHARGE_SQL = """
            select c.id, c.contract_id, c.source, coalesce(c.stock_move_id, c.movement_id, c.lent_ref), coalesce(sm.move_date, m.movement_date, c.lent_day),
                   coalesce(i.name || case when hq.q < 0 then ' (rendu)' else '' end, c.lent_name, m.label, m.number, 'Paiement'), coalesce(t.name, mt.name, a.full_name),
                   coalesce(hq.q, c.quantity), case c.source when 'STOCK' then round(hq.q * c.unit_price, 3) when 'LENT' then coalesce(round(c.quantity * c.unit_price, 3), 0) when 'LATE' then c.unit_price else m.amount end, c.decision, c.note, c.unit_price,
                   c.source = 'STOCK' and hq.q = 0 or c.source = 'PAYMENT' and not (m.status = 'POSTED' and m.reverses_id is null
                                                 and not exists (select 1 from cash_movement r where r.reverses_id = m.id and r.status = 'POSTED')),
                   coalesce(sm.uom, i.uom, c.unit), coalesce(u.full_name, u.email), c.version,
                   case when c.source = 'LENT' and coalesce(sl.quantity, 0) <> c.quantity then coalesce(sl.quantity, 0) end, m.nature
              from sub_charge c
              left join stock_move sm on sm.id = c.stock_move_id left join lateral (select hydra_handed_qty(sm.id) as q offset 0) hq on true left join stock_item i on i.id = sm.item_id left join party t on t.id = sm.party_id
              left join cash_movement m on m.id = c.movement_id left join party mt on mt.id = m.party_id
              left join app_user u on u.id = c.decided_by left join app_user a on a.id = c.lent_author
              left join sub_lent sl on c.source = 'LENT' and sl.contract_id = c.contract_id and sl.ref = c.lent_ref
             where c.org_id = ? and c.archived_at is null
            """;

    List<ChargeRow> charges(AppUser me, UUID contractId) {
        return jdbc.query(CHARGE_SQL + " and c.contract_id = ? order by 5, c.created_at", (rs, n) -> new ChargeRow(rs.getObject(1, UUID.class),
                rs.getString(3), rs.getObject(4, UUID.class), SubcontractAccess.day(rs.getDate(5)), rs.getString(6), rs.getString(7), rs.getBigDecimal(8),
                rs.getString(14), rs.getBigDecimal(12), rs.getBigDecimal(9), rs.getString(10), rs.getString(11), rs.getBoolean(13), rs.getString(15),
                rs.getInt(16), rs.getBigDecimal(17), rs.getString(18)), me.getOrgId(), contractId);
    }

    /** Same rule as payment_allocation_state (V70): PAID = posted and not cancelled; IN_PROGRESS = draft in a running circuit. */
    static final String STATE_SQL = " " + """
            case when m.status = 'POSTED' and m.reverses_id is null and m.movement_type = 'OUT'
                       and not exists (select 1 from cash_movement r where r.reverses_id = m.id and r.status = 'POSTED') then 'PAID'
                 when m.status = 'DRAFT' and m.movement_type = 'OUT'
                       and exists (select 1 from process_instance i where i.id = m.process_instance_id and i.status = 'RUNNING') then 'IN_PROGRESS'
                 else 'NONE' end """;

    /** SD3: already in HYDRA when the starting position was saved, and dated up to its day: inside it. For a paid movement m of a contract c. */
    static final String COVERED_SQL = " hydra_sub_covered(c.id, m.movement_date, coalesce(m.posted_at, m.created_at))";

    /**
     * The payments of the account, the total paid before HYDRA first. Each counts with the tax withheld on it (T101, RS7): he is settled for the whole. The part
     * that paid an invoice of something else (« Autre chose », an order) is not his work and does not count (T155, FS5).
     */
    List<Payment> payments(AppUser me, Header h) {
        List<Payment> out = new ArrayList<>();
        Opening start = openings.of(me, h.id());
        if (start != null && start.paid().signum() > 0) {
            out.add(new Payment(null, null, start.asOf(), "Déjà payé avant HYDRA (situation de départ)", start.paid(), "OPENING"));
        }
        out.addAll(read(me, h, "case when s.state = 'PAID' and " + COVERED_SQL + " then 'COVERED' else s.state end"));
        List<Payment> back = back(me, h);
        if (!back.isEmpty()) {
            out.addAll(back);
            out.sort(java.util.Comparator.comparing(Payment::date));
        }
        return out;
    }

    /** Every payment HYDRA has, whatever the starting position says: PAID, IN_PROGRESS or GIVEN_BACK (SD4). */
    List<Payment> known(AppUser me, Header h) {
        List<Payment> out = new ArrayList<>(read(me, h, "s.state"));
        back(me, h).forEach(b -> out.add(new Payment(b.id(), b.number(), b.date(), b.label(), b.amount(), "GIVEN_BACK")));
        return out;
    }

    /** AR1: the money he gave back, as a minus. The same rows as hydra_sub_given_back. */
    private List<Payment> back(AppUser me, Header h) {
        return jdbc.query("""
                select b.id, b.number, b.day, coalesce(b.label, 'Argent rendu'), -b.amount, case when hydra_sub_covered(?, b.day, b.known_at) then 'COVERED' else 'GIVEN_BACK' end
                  from money_given_back b where b.side = 'SUB' and b.org_id = ? and b.party_id = ? and b.project_id = ? order by b.day, b.created_at
                """, (rs, n) -> new Payment(rs.getObject(1, UUID.class), rs.getString(2), rs.getDate(3).toLocalDate(), rs.getString(4), rs.getBigDecimal(5), rs.getString(6)),
                h.id(), me.getOrgId(), h.partyId(), h.projectId());
    }

    /** Money that really moved between him and us: paid to him, or given back by him. */
    static boolean moved(Payment p) {
        return "PAID".equals(p.state()) || "GIVEN_BACK".equals(p.state());
    }

    private List<Payment> read(AppUser me, Header h, String state) {
        return jdbc.query("""
                select m.id, m.number, m.movement_date, coalesce(m.label, 'Paiement')
                       || case when hydra_movement_withheld(m.id) > 0 then ' (dont retenue à la source ' || replace(hydra_movement_withheld(m.id)::text, '.', ',') || ')' else '' end,
                       hydra_sub_counted(m.id, m.amount), """ + state + "\n" + """
                       , coalesce(v.mode_label, case m.payment_mode when 'ESPECE' then 'Espèces' when 'CHEQUE' then 'Chèque' when 'VIREMENT' then 'Virement' when 'VERSEMENT' then 'Versement' when 'MANDAT' then 'Mandat' when 'AUTRE' then 'Autre' end),
                       nullif(trim(m.payment_ref), ''), nullif(hydra_movement_withheld(m.id), 0)
                  from cash_movement m join sub_contract c on c.id = ? left join payment_voucher v on v.movement_id = m.id cross join lateral (select """ + STATE_SQL + """
                   as state) s
                 where m.org_id = ? and m.party_id = ? and m.project_id = ? and s.state <> 'NONE' and hydra_sub_counted(m.id, m.amount) > 0
                 order by m.movement_date, m.created_at
                """, (rs, n) -> new Payment(rs.getObject(1, UUID.class), rs.getString(2), rs.getDate(3).toLocalDate(), rs.getString(4),
                rs.getBigDecimal(5), rs.getString(6), rs.getString(7), rs.getString(8), rs.getBigDecimal(9)),
                h.id(), me.getOrgId(), h.partyId(), h.projectId());
    }

    private static List<String> given(List<String> values) {
        return values == null ? List.of() : values.stream().filter(v -> v != null && !v.isBlank()).toList();
    }

    /** Same as `plain` of the screens: no accents, no capitals. */
    static String plain(String s) {
        return java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFD).replaceAll("\\p{M}", "").replaceAll("[’']", " ").toLowerCase(java.util.Locale.ROOT);
    }

    /** With the changes of legal rate (T85, TX6). */
    private static Account.Terms terms(Header h, Map<UUID, BigDecimal> vatLater) {
        return new Account.Terms("HT".equals(h.priceBasis()), h.vatRate(), h.retentionRate(), h.advanceCapRate(), h.receivedOn() != null,
                vatLater.getOrDefault(h.id(), BigDecimal.ZERO));
    }

    static Account.Terms terms(Header h) {
        return new Account.Terms("HT".equals(h.priceBasis()), h.vatRate(), h.retentionRate(), h.advanceCapRate(), h.receivedOn() != null);
    }

    static List<Account.Work> works(List<Line> lines) {
        return lines.stream().map(l -> new Account.Work(l.quantity(), l.unitPrice(), l.done())).toList();
    }

    private static BigDecimal sum(List<Payment> pays, String state) {
        return pays.stream().filter(p -> state.equals(p.state())).map(Payment::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private static BigDecimal total(List<Row> rows, java.util.function.Function<Row, BigDecimal> f) {
        return rows.stream().map(f).reduce(BigDecimal.ZERO, BigDecimal::add);
    }
}
