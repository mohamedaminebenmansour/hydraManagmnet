package tn.hydra.market;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.common.ExcelTable;
import tn.hydra.common.OncePerRead;
import tn.hydra.market.MarketAccess.Header;
import tn.hydra.market.delay.DelayClocks;
import tn.hydra.place.RockDue;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * T27 (spec §5 MK1–MK4, §7): the lines of a market (the active bordereau with its cumul), its décomptes, the money received from the client and the
 * account, read again each time. Only the figures of an issued décompte are stored (MK5).
 */
@Service
public class MarketQuery {

    /**
     * An article of the market: the active bordereau line, its validated cumul (issued décomptes) and the quantity of the open draft.
     * provisional: the client has not signed the price, so amount, its part of the market, is zero (T91).
     * parts: the cumul by price (MK11). gone: already billed, but no longer in the active bordereau (deleted or renamed).
     */
    public record Line(UUID bordereauLineId, String key, String articleNo, String designation, String unit, BigDecimal quantity, BigDecimal unitPrice,
                       BigDecimal amount, BigDecimal done, BigDecimal doneAmount, BigDecimal draft, List<WorkDone.Part> parts, boolean gone, boolean provisional) {}

    /** A décompte; figures is null for a draft (calculated by the preview). opening: the starting position (T55). */
    public record DecompteRow(UUID id, int number, String clientRef, LocalDate periodEnd, String status, String note, Decompte.Figures figures,
                              String issuedBy, int version, boolean opening) {}

    /**
     * Money in from the client on the chantier: COUNTED, COVERED (inside the starting position, not counted again, SD3) or OPENING (the total received
     * before HYDRA; no id). RETENTION: the retention coming back (T65), it pays no bill. GIVEN_BACK: money we gave back to him, below zero (T295, AR1).
     */
    public record Receipt(UUID id, String number, LocalDate date, String label, BigDecimal amount, String state) {}

    /** A row of the list « Marchés clients ». toCheck: the checks someone must act on (T40). delay: null without a contract card (T94). */
    public record Row(UUID id, String reference, UUID projectId, String projectName, UUID partyId, String partyName, BigDecimal marketHt,
                      BigDecimal worksHt, BigDecimal due, BigDecimal received, BigDecimal left, String state, boolean draft, int toCheck, DelayClocks.Line delay) {}

    /** The article key: its identity (T87, D210), so a new bordereau version (avenant) keeps the cumul of an article, even renamed. */
    static final String KEY_SQL = "bl.article_id::text";

    /** Same rule as the money module: posted, not a reversal, not reversed since. */
    private static final String RECEIVED_SQL = """
            m.movement_type = 'IN' and m.status = 'POSTED' and m.reverses_id is null
            and not exists (select 1 from cash_movement r where r.reverses_id = m.id and r.status = 'POSTED')
            """;

    private final JdbcTemplate jdbc;
    private final MarketAccess access;
    private final MarketOpeningQuery openings;
    private final DelayClocks delays;
    private final RockDue rocks;

    public MarketQuery(JdbcTemplate jdbc, MarketAccess access, MarketOpeningQuery openings, DelayClocks delays, RockDue rocks) {
        this.rocks = rocks;
        this.jdbc = jdbc;
        this.access = access;
        this.openings = openings;
        this.delays = delays;
    }

    @Transactional(readOnly = true)
    public List<Row> list(AppUser me) {
        Map<UUID, DelayClocks.Line> delay = delays.of(me.getOrgId(), LocalDate.now(MarketAccess.TUNIS));
        return access.headers(me, MarketAccess.READ).stream().map(h -> {
            List<Line> lines = lines(me, h);
            Decompte.Account a = account(me, h, lines);
            boolean draft = decomptes(me, h.id()).stream().anyMatch(d -> "DRAFT".equals(d.status()));
            return new Row(h.id(), h.reference(), h.projectId(), h.projectName(), h.partyId(), h.partyName(), a.marketHt(), a.worksHt(), a.due(),
                    a.received(), a.left(), a.state(), draft, MarketChecks.toDo(checks(me, h, lines, a)), delay.get(h.id()));
        }).toList();
    }

    /** « Exporter Excel » of the list: the rows of the page's filters, and a total line. */
    @Transactional(readOnly = true)
    public byte[] export(AppUser me, List<String> projectsAsked, List<String> partiesAsked, List<String> statesAsked, String q) {
        List<String> projects = given(projectsAsked), parties = given(partiesAsked), states = given(statesAsked);
        List<String> words = q == null ? List.of() : List.of(plain(q).split("\\s+")).stream().filter(w -> !w.isEmpty()).toList();
        List<Row> rows = list(me).stream().filter(r -> projects.isEmpty() || projects.contains(r.projectName()))
                .filter(r -> parties.isEmpty() || parties.contains(r.partyName())).filter(r -> states.isEmpty() || states.contains(r.state()))
                .filter(r -> words.stream().allMatch(w -> plain(r.reference() + " " + r.partyName() + " " + r.projectName()).contains(w))).toList();
        List<Object[]> out = new ArrayList<>(rows.stream().map(r -> new Object[] {r.reference(), r.projectName(), r.partyName(), r.marketHt(), r.worksHt(),
                r.due(), r.received(), r.left(), MarketWords.state(r.state()), r.delay() == null ? null : r.delay().text()}).toList());
        out.add(new Object[] {"Total", null, null, total(rows, Row::marketHt), total(rows, Row::worksHt), total(rows, Row::due), total(rows, Row::received),
                total(rows, Row::left), null, null});
        return ExcelTable.write("Marchés clients", new String[] {"Marché", "Chantier", "Client", "Marché HT", "Travaux cumulés HT", "Dû par le client",
                "Encaissé", "Reste à encaisser", "État", "Délai"}, out);
    }

    /** What the client was billed for one article: opening = the part of the starting position (T55). */
    public record ArticleBill(BigDecimal quantity, BigDecimal amountHt, BigDecimal opening) {}

    /** T115: the issued décomptes of the chantier for one article; null without a market this person sees. The same figures as the page of the market. */
    @Transactional(readOnly = true)
    public ArticleBill billedOf(AppUser me, UUID projectId, String articleKey) {
        List<Header> markets = access.headers(me, MarketAccess.READ).stream().filter(h -> h.projectId().equals(projectId)).toList();
        if (markets.isEmpty()) return null;
        BigDecimal quantity = BigDecimal.ZERO, amount = BigDecimal.ZERO, opening = BigDecimal.ZERO;
        for (Header h : markets) {
            for (Line l : lines(me, h)) {
                if (!l.key().equals(articleKey)) continue;
                quantity = quantity.add(l.done());
                amount = amount.add(l.doneAmount());
            }
            MarketOpeningQuery.Opening start = openings.of(me, h.id());
            if (start != null) opening = opening.add(quantities(start.id()).getOrDefault(articleKey, BigDecimal.ZERO));
        }
        return new ArticleBill(quantity, amount, opening);
    }

    /** T158: one market of the chantier, its articles, and what the site accepted for them (starting position included). write: may prepare a décompte. */
    public record Side(Header head, List<Line> lines, Map<String, BigDecimal> site, boolean write) {}

    /** T158 (docs/modules/project/quantites.md): the markets of the chantier this person sees, with the lines of their own page. */
    public List<Side> sides(AppUser me, UUID projectId) {
        boolean write = access.has(me, MarketAccess.WRITE) && access.sees(me, projectId, MarketAccess.WRITE);
        return access.headers(me, MarketAccess.READ).stream().filter(h -> h.projectId().equals(projectId)).map(h -> new Side(h, lines(me, h), site(me, h), write)).toList();
    }

    /** T94: the amount HT of the market, read by the delay and the money to claim. */
    public BigDecimal amountHt(AppUser me, Header h) {
        return lines(me, h).stream().map(Line::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    /** MK3: the account of one market. */
    Decompte.Account account(AppUser me, Header h, List<Line> lines) {
        return account(me, h, lines, receipts(me, h));
    }

    private Decompte.Account account(AppUser me, Header h, List<Line> lines, List<Receipt> receipts) {
        BigDecimal market = lines.stream().map(Line::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
        List<Decompte.Figures> issued = decomptes(me, h.id()).stream().filter(d -> d.figures() != null).map(DecompteRow::figures).toList();
        BigDecimal in = receipts.stream().filter(r -> counts(r)).map(Receipt::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
        return Decompte.account(market, h.advanceAmount(), issued, in);
    }

    /** T200: what this client still owes on this chantier, for who reads its market. Empty: no market of his there, or not for this person. */
    @Transactional(readOnly = true)
    public Optional<BigDecimal> left(AppUser me, UUID projectId, UUID partyId) {
        return access.headers(me, MarketAccess.READ).stream().filter(h -> h.projectId().equals(projectId) && h.partyId().equals(partyId))
                .map(h -> account(me, h, lines(me, h)).left()).reduce(BigDecimal::add);
    }

    /** T40 (MK8, MK9): the checks on what is already issued. */
    List<MarketChecks.Check> checks(AppUser me, Header h, List<Line> lines, Decompte.Account a) {
        return MarketChecks.with(MarketChecks.of(lines.stream().filter(l -> !l.gone()).map(l -> new MarketChecks.Cumul(l.key(), l.designation(), l.unit(),
                l.quantity(), l.done())).toList(), site(me, h), a.marketHt(), a.worksHt()), MarketChecks.versions(lines));
    }

    /** T40, home page: the markets this person may write and where a check asks for something. */
    @Transactional(readOnly = true)
    public List<UUID> toCheck(AppUser me) {
        return access.headers(me, MarketAccess.WRITE).stream().filter(h -> {
            List<Line> lines = lines(me, h);
            return MarketChecks.toDo(checks(me, h, lines, account(me, h, lines, List.of()))) > 0;      // the checks compare quantities and works, never the money received
        }).map(Header::id).toList();
    }

    /**
     * MK9: the quantities accepted on site (`site_work_done`), by article: the site and the market name it by the same identity (T87).
     * With a starting position (SD10): its quantity, plus what was accepted on site after its day.
     */
    Map<String, BigDecimal> site(AppUser me, Header h) {
        return site(me, h, null);
    }

    /** until: the last day of the period billed (T114); null = everything accepted. */
    Map<String, BigDecimal> site(AppUser me, Header h, LocalDate until) {
        Map<String, BigDecimal> out = new HashMap<>();
        MarketOpeningQuery.Opening start = openings.of(me, h.id());
        java.sql.Date day = start == null ? null : java.sql.Date.valueOf(start.asOf()), last = until == null ? null : java.sql.Date.valueOf(until);
        jdbc.query("""
                select w.article_key, sum(w.done_quantity) from site_work_done w
                 where w.org_id = ? and w.project_id = ? and w.article_key is not null
                   and (?::date is null or (w.captured_at at time zone 'Africa/Tunis')::date > ?::date)
                   and (?::date is null or (w.captured_at at time zone 'Africa/Tunis')::date <= ?::date)
                 group by w.article_key
                """, rs -> { out.put(rs.getString(1), rs.getBigDecimal(2)); }, me.getOrgId(), h.projectId(), day, day, last, last);
        Map<String, BigDecimal> opening = start == null ? Map.of() : quantities(start.id());
        if (!out.isEmpty()) opening.forEach((k, q) -> out.merge(k, q, BigDecimal::add));
        RockDue.Due rock = rock(me, h, until);
        if (rock.price() != null) {
            String key = rock.price().article().toString();
            out.remove(key);                                             // RP3: only the rock that the client accepted
            if (rock.rock() != null && (rock.rock().signum() > 0 || !out.isEmpty())) out.put(key, rock.rock().add(opening.getOrDefault(key, BigDecimal.ZERO)));
            if (rock.price().dig() != null) out.computeIfPresent(rock.price().dig().toString(), (k, q) -> rock.off() == null ? null : q.subtract(rock.off()));
        }
        return out;
    }

    /** T401: the rock that this market pays until this day, starting position left out. */
    RockDue.Due rock(AppUser me, Header h, LocalDate until) {
        MarketOpeningQuery.Opening start = openings.of(me, h.id());
        return OncePerRead.list(Arrays.asList("rock", me.getId(), h.id(), until), () -> List.of(rocks.of(me.getOrgId(), h.projectId(), RockDue.Side.CLIENT, h.id(), start == null ? null : start.asOf(), until))).getFirst();
    }

    /** One stored quantity of a décompte, with the bordereau line that gave its price that day. */
    record Billed(int number, boolean issued, String key, BigDecimal quantity, UUID line, int version, String articleNo, String designation, String unit, BigDecimal price) {}

    /** Every quantity of the décomptes of a market, the oldest first. */
    List<Billed> billed(AppUser me, UUID marketId) {
        return OncePerRead.list(List.of("billed", me.getId(), marketId), () -> readBilled(me, marketId));
    }

    private List<Billed> readBilled(AppUser me, UUID marketId) {
        return jdbc.query("""
                select d.number, d.status = 'ISSUED', l.article_key, l.quantity, bl.id, v.version_no, bl.article_no, bl.designation, coalesce(bl.unit, bl.unit_raw, ''),
                       bl.unit_price
                  from mkt_decompte_line l join mkt_decompte d on d.id = l.decompte_id and d.archived_at is null
                  join bordereau_line bl on bl.id = l.bordereau_line_id join bordereau_version v on v.id = bl.version_id
                 where l.org_id = ? and d.market_id = ? order by d.number, bl.sort_order, bl.id
                """, (rs, n) -> new Billed(rs.getInt(1), rs.getBoolean(2), rs.getString(3), rs.getBigDecimal(4), rs.getObject(5, UUID.class), rs.getInt(6),
                rs.getString(7), rs.getString(8), rs.getString(9), rs.getBigDecimal(10)), me.getOrgId(), marketId);
    }

    /** The articles of the active bordereau of the chantier, with the cumul of the issued décomptes and the open draft. */
    List<Line> lines(AppUser me, Header h) {
        return lines(me, h, null, billed(me, h.id()));
    }

    /**
     * The same for one version of the bordereau (null = the active one) and the quantities given. MK11: an article already billed that is not in this version
     * comes last, « gone », without a market quantity: a bill never forgets it.
     */
    List<Line> lines(AppUser me, Header h, Integer version, List<Billed> billed) {
        Map<String, List<WorkDone.Part>> done = new HashMap<>();
        Map<String, BigDecimal> draft = new HashMap<>();
        Map<String, Billed> last = new LinkedHashMap<>();
        for (Billed b : billed) {
            last.put(b.key(), b);
            if (b.issued()) done.put(b.key(), WorkDone.add(done.getOrDefault(b.key(), List.of()), b.line(), b.price(), b.quantity()));
            else draft.merge(b.key(), b.quantity(), BigDecimal::add);
        }
        Map<String, Line> byKey = new LinkedHashMap<>();
        jdbc.query("""
                select bl.id, """ + KEY_SQL + """
                       , bl.article_no, bl.designation, coalesce(bl.unit, bl.unit_raw, ''), bl.quantity, bl.unit_price, bl.provisional
                  from bordereau_line bl join bordereau_version v on v.id = bl.version_id
                 where v.org_id = ? and v.project_id = ? and case when ?::int is null then v.status = 'ACTIVE' else v.version_no = ?::int end
                   and bl.quantity is not null and bl.unit_price is not null
                 order by bl.sort_order, bl.id
                """, rs -> {
            String key = rs.getString(2);
            byKey.put(key, line(rs.getObject(1, UUID.class), key, rs.getString(3), rs.getString(4), rs.getString(5), rs.getBigDecimal(6), rs.getBigDecimal(7),
                    done.getOrDefault(key, List.of()), draft.get(key), false, rs.getBoolean(8)));
        }, me.getOrgId(), h.projectId(), version, version);
        List<Line> out = new ArrayList<>(byKey.values());
        last.forEach((key, b) -> {
            List<WorkDone.Part> parts = done.getOrDefault(key, List.of());
            if (!byKey.containsKey(key) && (!parts.isEmpty() || draft.containsKey(key))) {
                out.add(line(b.line(), key, b.articleNo(), b.designation(), b.unit(), BigDecimal.ZERO, b.price(), parts, draft.get(key), true, false));
            }
        });
        return out;
    }

    private static Line line(UUID id, String key, String articleNo, String designation, String unit, BigDecimal quantity, BigDecimal price,
                             List<WorkDone.Part> parts, BigDecimal draft, boolean gone, boolean provisional) {
        return new Line(id, key, articleNo, designation, unit, quantity, price, provisional ? BigDecimal.ZERO : Decompte.money(quantity.multiply(price)), WorkDone.quantity(parts),
                WorkDone.amount(parts), draft == null ? BigDecimal.ZERO : draft, parts, gone, provisional);
    }

    /** The décomptes of a market, in order; an issued one carries its frozen figures. */
    List<DecompteRow> decomptes(AppUser me, UUID marketId) {
        return OncePerRead.list(List.of("decomptes", me.getId(), marketId), () -> readDecomptes(me, marketId));
    }

    private List<DecompteRow> readDecomptes(AppUser me, UUID marketId) {
        return jdbc.query("""
                select d.id, d.number, d.client_ref, d.period_end, d.status, d.note, d.works_ht, d.previous_ht, d.period_ht, d.vat, d.retention,
                       d.advance_repaid, d.rs, d.vat_withheld, d.net, coalesce(u.full_name, u.email), d.version, d.opening
                  from mkt_decompte d left join app_user u on u.id = d.issued_by
                 where d.org_id = ? and d.market_id = ? and d.archived_at is null order by d.number
                """, (rs, n) -> {
            Decompte.Figures f = rs.getBigDecimal(15) == null ? null : new Decompte.Figures(rs.getBigDecimal(7), rs.getBigDecimal(8), rs.getBigDecimal(9),
                    rs.getBigDecimal(10), rs.getBigDecimal(9).add(rs.getBigDecimal(10)), rs.getBigDecimal(11), rs.getBigDecimal(12), rs.getBigDecimal(13),
                    rs.getBigDecimal(14), rs.getBigDecimal(15));
            return new DecompteRow(rs.getObject(1, UUID.class), rs.getInt(2), rs.getString(3), MarketAccess.day(rs.getDate(4)), rs.getString(5),
                    rs.getString(6), f, rs.getString(16), rs.getInt(17), rs.getBoolean(18));
        }, me.getOrgId(), marketId);
    }

    /** The quantities of one décompte, by article key. */
    Map<String, BigDecimal> quantities(UUID decompteId) {
        Map<String, BigDecimal> out = new HashMap<>();
        jdbc.query("select article_key, quantity from mkt_decompte_line where decompte_id = ?", rs -> { out.put(rs.getString(1), rs.getBigDecimal(2)); },
                decompteId);
        return out;
    }

    /** The money received, the total received before HYDRA first. */
    List<Receipt> receipts(AppUser me, Header h) {
        List<Receipt> out = new ArrayList<>();
        MarketOpeningQuery.Opening start = openings.of(me, h.id());
        if (start != null && start.received().signum() > 0) {
            out.add(new Receipt(null, null, start.asOf(), "Déjà encaissé avant HYDRA (situation de départ)", start.received(), "OPENING"));
        }
        out.addAll(known(me, h));
        return out;
    }

    /** It pays the advance and the bills: not inside the starting position, not the retention coming back (T65, AA9). */
    static boolean counts(Receipt r) {
        return !"COVERED".equals(r.state()) && !"RETENTION".equals(r.state());
    }

    /** Every receipt HYDRA has, whatever the starting position says of it, and the money given back as a minus (AR1). */
    List<Receipt> known(AppUser me, Header h) {
        return OncePerRead.list(List.of("receipts", me.getId(), h.id()), () -> readKnown(me, h));
    }

    private List<Receipt> readKnown(AppUser me, Header h) {
        List<Receipt> out = new ArrayList<>(jdbc.query("select m.id, m.number, m.movement_date, coalesce(m.label, 'Encaissement'), m.amount, "
                + "case when hydra_mkt_covered(?, m.movement_date, coalesce(m.posted_at, m.created_at)) then 'COVERED' when exists (select 1 from mkt_retention_back b where b.movement_id = m.id) then 'RETENTION' else 'COUNTED' end from cash_movement m "
                + "where m.org_id = ? and m.party_id = ? and m.project_id = ? and " + RECEIVED_SQL + " order by m.movement_date, m.created_at",
                (rs, n) -> new Receipt(rs.getObject(1, UUID.class), rs.getString(2), rs.getDate(3).toLocalDate(), rs.getString(4), rs.getBigDecimal(5),
                        rs.getString(6)), h.id(), me.getOrgId(), h.partyId(), h.projectId()));
        List<Receipt> back = jdbc.query("select b.id, b.number, b.day, coalesce(b.label, 'Argent rendu'), -b.amount, case when hydra_mkt_covered(?, b.day, b.known_at) then 'COVERED' else 'GIVEN_BACK' end "
                + "from money_given_back b where b.side = 'CLIENT' and b.org_id = ? and b.party_id = ? and b.project_id = ? order by b.day, b.created_at",
                (rs, n) -> new Receipt(rs.getObject(1, UUID.class), rs.getString(2), rs.getDate(3).toLocalDate(), rs.getString(4), rs.getBigDecimal(5), rs.getString(6)),
                h.id(), me.getOrgId(), h.partyId(), h.projectId());
        if (!back.isEmpty()) {
            out.addAll(back);
            out.sort(java.util.Comparator.comparing(Receipt::date));
        }
        return out;
    }

    private static List<String> given(List<String> values) {
        return values == null ? List.of() : values.stream().filter(v -> v != null && !v.isBlank()).toList();
    }

    /** Same as `plain` of the screens: no accents, no capitals. */
    static String plain(String s) {
        return java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFD).replaceAll("\\p{M}", "").replaceAll("[’']", " ").toLowerCase(java.util.Locale.ROOT);
    }

    private static BigDecimal total(List<Row> rows, java.util.function.Function<Row, BigDecimal> f) {
        return rows.stream().map(f).reduce(BigDecimal.ZERO, BigDecimal::add);
    }
}
