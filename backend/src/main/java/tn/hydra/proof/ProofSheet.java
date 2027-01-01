package tn.hydra.proof;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.place.EntryPlaces;
import tn.hydra.place.EntryPlaces.Where;
import tn.hydra.proof.PaperProofs.Side;
import tn.hydra.ticket.TicketProblems;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/** T285, T288 (docs/modules/proof/README.md PV6, PV7): « Les preuves » of one paper: each entry with its day, its place, its photos, its problems. The caller has already asked the right to see the paper. No amount. */
@Component
public class ProofSheet {

    public record Problem(UUID id, String text, boolean open) {}

    /** back: the quantity of a corrected entry, taken back. changed: what a correction said after this paper. opens: this person may open the entry. */
    public record Proof(UUID entryId, LocalDate day, BigDecimal quantity, String who, String accepted, String place, boolean back, String changed, List<String> photos, boolean opens, List<Problem> problems) {}

    /** proved: of this paper. without: since the first paper that has a list, what was asked and that no entry proves; null when everything is proved. */
    public record Line(String label, String unit, BigDecimal quantity, BigDecimal proved, BigDecimal without, List<Proof> proofs) {}

    /** state: FIXED, NOT_YET (a draft), BEFORE (older than the lists) or OPENING. changed: entries corrected since. more: entries that are not sent. */
    public record Sheet(String state, List<Line> lines, int changed, int more) {}

    /** The paper that holds an entry, for the page of the entry. before: it holds the entry that this one corrects. */
    public record In(String kind, UUID id, int number, String party, boolean before) {}

    private record Row(String key, UUID line, UUID entry, BigDecimal quantity, boolean back, LocalDate day, String who, String accepted, BigDecimal now, boolean corrected, Integer takenIn) {}
    private record Paper(UUID owner, UUID project, int number, String status, boolean opening, boolean fixed) {}

    static final int MOST = 200, PHOTOS = 4;

    private final JdbcTemplate jdbc;
    private final EntryPlaces places;

    public ProofSheet(JdbcTemplate jdbc, EntryPlaces places) {
        this.jdbc = jdbc;
        this.places = places;
    }

    @Transactional(readOnly = true)
    public Sheet of(AppUser me, Side s, UUID id) { return of(me, s, id, null); }

    /** next (T366): what a draft would hold if it was validated now, for who signs it or decides. A fixed paper reads its own list. Null: not known, a draft then has no line. */
    @Transactional(readOnly = true)
    public Sheet of(AppUser me, Side s, UUID id, List<PaperProofs.Item> next) {
        Paper p = jdbc.query("select a." + s.owner + ", o.project_id, a.number, a.status, a.opening, a.proofs_at is not null from " + s.table + " a join " + (s == Side.SUB ? "sub_contract" : "mkt_market") + " o on o.id = a." + s.owner + " where a.org_id = ? and a.id = ?",
                (rs, i) -> new Paper(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getInt(3), rs.getString(4), rs.getBoolean(5), rs.getBoolean(6)), me.getOrgId(), id).getFirst();
        boolean draft = !p.fixed() && !p.opening() && "DRAFT".equals(p.status());
        if (!p.fixed() && (!draft || next == null)) return new Sheet(p.opening() ? "OPENING" : draft ? "NOT_YET" : "BEFORE", List.of(), 0, 0);
        List<Row> rows = draft ? rows(me, next) : rows(me, s, id);
        List<Row> sent = rows.stream().limit(MOST).toList();
        List<UUID> ids = sent.stream().map(Row::entry).distinct().toList();
        Map<UUID, Where> where = places.of(me, p.project(), ids);
        Map<UUID, List<TicketProblems.Problem>> troubles = may(me, p.project(), "TICKET_READ") ? places.problems(me, where) : Map.of();
        Map<UUID, List<String>> photos = may(me, p.project(), "SITE_DAY_READ") ? photos(me, ids) : Map.of();
        boolean opens = may(me, p.project(), "FIELD_CHECK");
        Map<String, BigDecimal> proved = new HashMap<>();
        rows.forEach(r -> proved.merge(at(r.line(), r.key()), r.quantity(), BigDecimal::add));
        Map<String, List<Proof>> proofs = new HashMap<>();
        for (Row r : sent) {
            Where w = where.get(r.entry());
            proofs.computeIfAbsent(at(r.line(), r.key()), k -> new ArrayList<>()).add(new Proof(r.entry(), r.day(), r.quantity(), r.who(), r.accepted(), w == null ? null : w.words(), r.back(), changed(s, r), photos.getOrDefault(r.entry(), List.of()), opens,
                    troubles.getOrDefault(r.entry(), List.of()).stream().limit(3).map(t -> new Problem(t.id(), t.title(), t.open())).toList()));
        }
        List<Line> lines = new ArrayList<>();
        Map<String, Asked> asked = lines(me, s, p, id);
        if (draft) next.forEach(i -> asked.putIfAbsent(at(i.line().id(), i.line().key()), new Asked(i.line().label(), i.line().unit(), BigDecimal.ZERO, null)));
        asked.forEach((key, l) -> {
            BigDecimal here = proved.getOrDefault(key, BigDecimal.ZERO), gap = l.without() == null ? null : draft ? l.without().subtract(here) : l.without();
            lines.add(new Line(l.label(), l.unit(), l.quantity(), here, gap == null || gap.signum() <= 0 ? null : gap, proofs.getOrDefault(key, List.of())));
        });
        return new Sheet(draft ? "NOT_YET" : "FIXED", lines, (int) rows.stream().filter(r -> !r.back() && r.corrected()).count(), rows.size() - sent.size());
    }

    /** The papers that hold this entry, or the entry it corrects, among those this person may read. */
    @Transactional(readOnly = true)
    public List<In> papersOf(AppUser me, UUID entry) {
        return jdbc.query("""
                select 'ATTACHMENT', a.id, a.number, t.name, p.entry_id <> e.id from site_entry e join paper_proof p on p.entry_id in (e.id, e.corrects_id) and not p.taken_back and p.released_at is null
                  join sub_attachment a on a.id = p.attachment_id join sub_contract c on c.id = a.contract_id left join party t on t.id = c.party_id
                 where e.org_id = ? and e.id = ? and hydra_has_permission(?, 'SUBCONTRACT_READ') and hydra_sees_project(c.project_id, ?, 'SUBCONTRACT_READ')
                union all
                select 'BILL', d.id, d.number, t.name, p.entry_id <> e.id from site_entry e join paper_proof p on p.entry_id in (e.id, e.corrects_id) and not p.taken_back and p.released_at is null
                  join mkt_decompte d on d.id = p.decompte_id join mkt_market m on m.id = d.market_id left join party t on t.id = m.party_id
                 where e.org_id = ? and e.id = ? and hydra_has_permission(?, 'MARKET_READ') and hydra_sees_project(m.project_id, ?, 'MARKET_READ')
                 order by 1, 5, 3
                """, (rs, i) -> new In(rs.getString(1), rs.getObject(2, UUID.class), rs.getInt(3), rs.getString(4), rs.getBoolean(5)), me.getOrgId(), entry, me.getId(), me.getId(), me.getOrgId(), entry, me.getId(), me.getId());
    }

    private List<Row> rows(AppUser me, Side s, UUID id) {
        return jdbc.query("select p.article_key, p.contract_line_id, p.entry_id, p.quantity, p.taken_back, (e.captured_at at time zone 'Africa/Tunis')::date, coalesce(u.full_name, u.email), coalesce(v.full_name, v.email),"
                + " n.done_quantity, n.id is not null, (select a.number from paper_proof b join " + s.table + " a on a.id = b." + s.column + " where b.entry_id = p.entry_id and b.taken_back and b.released_at is null)"
                + " from paper_proof p join site_entry e on e.id = p.entry_id join app_user u on u.id = e.author_id left join app_user v on v.id = e.decided_by"
                + " left join site_entry n on n.corrects_id = e.id and n.status = 'ACCEPTED' where p.org_id = ? and p." + s.column + " = ? order by e.captured_at, p.entry_id, p.taken_back",
                (rs, i) -> new Row(rs.getString(1), rs.getObject(2, UUID.class), rs.getObject(3, UUID.class), rs.getBigDecimal(4), rs.getBoolean(5), rs.getObject(6, LocalDate.class), rs.getString(7), rs.getString(8),
                        rs.getBigDecimal(9), rs.getBoolean(10), rs.getObject(11, Integer.class)), me.getOrgId(), id);
    }

    private List<Row> rows(AppUser me, List<PaperProofs.Item> next) {
        Map<UUID, String[]> people = new HashMap<>();
        jdbc.query("select e.id, coalesce(u.full_name, u.email), coalesce(v.full_name, v.email) from site_entry e join app_user u on u.id = e.author_id left join app_user v on v.id = e.decided_by where e.org_id = ? and e.id = any (?)",
                rs -> { people.put(rs.getObject(1, UUID.class), new String[] {rs.getString(2), rs.getString(3)}); }, me.getOrgId(), next.stream().map(PaperProofs.Item::entryId).toArray(UUID[]::new));
        return next.stream().map(i -> new Row(i.line().key(), i.line().id(), i.entryId(), i.quantity(), i.back(), i.day(), people.get(i.entryId())[0], people.get(i.entryId())[1], null, false, null)).toList();
    }

    private static String changed(Side s, Row r) {
        if (r.back() || !r.corrected()) return null;
        return (r.now() != null && r.now().signum() == 0 ? "Annulée depuis : ses " + PaperProofs.qty(r.quantity()) + " ne comptent plus. " : "Corrigée depuis : " + PaperProofs.qty(r.now()) + " au lieu de " + PaperProofs.qty(r.quantity()) + ". ") + (r.takenIn() == null ? "L'écart sera dit dans le prochain papier." : "Repris dans " + s.word + " n°" + r.takenIn() + ".");
    }

    private record Asked(String label, String unit, BigDecimal quantity, BigDecimal without) {}

    /** The lines of the paper, and those that only its proofs name. */
    private Map<String, Asked> lines(AppUser me, Side s, Paper p, UUID id) {
        String line = s == Side.SUB ? "contract_line_id" : "null::uuid", key = s == Side.SUB ? "null::text" : "article_key", table = s == Side.SUB ? "sub_attachment_line" : "mkt_decompte_line";
        String of = s == Side.SUB ? "p.contract_line_id" : "null::uuid", ofKey = s == Side.SUB ? "null::text" : "p.article_key";
        // The papers that have a list, up to this one: what they asked, what is proved.
        String sql = "with papers as (select id from " + s.table + " where org_id = ? and " + s.owner + " = ? and (id = ? or proofs_at is not null and archived_at is null and status = '" + s.done + "' and number < ?)),"
                + " asked as (select " + line + " as line, " + key + " as k, sum(quantity) as q, coalesce(sum(quantity) filter (where " + s.column + " = ?), 0) as here from " + table + " where " + s.column + " in (select id from papers) group by 1, 2),"
                + " proved as (select " + of + " as line, " + ofKey + " as k, sum(p.quantity) as q, bool_or(p." + s.column + " = ?) as here from paper_proof p where p." + s.column + " in (select id from papers) group by 1, 2)"
                + " select coalesce(a.line, v.line), coalesce(a.k, v.k), coalesce(a.here, 0), coalesce(a.q, 0) - coalesce(v.q, 0) from asked a full join proved v on coalesce(v.line::text, v.k) = coalesce(a.line::text, a.k)"
                + " where coalesce(a.here, 0) <> 0 or v.here";
        Map<String, Asked> out = new LinkedHashMap<>();
        record Found(UUID line, String key, BigDecimal here, BigDecimal gap) {}
        List<Found> found = jdbc.query(sql,
                (rs, i) -> new Found(rs.getObject(1, UUID.class), rs.getString(2), rs.getBigDecimal(3), rs.getBigDecimal(4)), me.getOrgId(), p.owner(), id, p.number(), id, id);
        Map<String, String[]> names = names(me, s, p);
        names.forEach((k, n) -> found.stream().filter(f -> k.equals(Objects.toString(f.line(), f.key()))).forEach(f -> out.put(at(f.line(), f.key()), new Asked(n[0], n[1], f.here(), f.gap().signum() > 0 ? f.gap() : null))));
        found.stream().filter(f -> !out.containsKey(at(f.line(), f.key()))).forEach(f -> out.put(at(f.line(), f.key()), new Asked("Article", "", f.here(), f.gap().signum() > 0 ? f.gap() : null)));
        return out;
    }

    private Map<String, String[]> names(AppUser me, Side s, Paper p) {
        Map<String, String[]> out = new LinkedHashMap<>();
        jdbc.query(s == Side.SUB ? "select id::text, designation, unit from sub_contract_line where org_id = ? and contract_id = ? order by position"
                        : "select k, designation, unit from (select distinct on (l.article_key) l.article_key as k, b.designation, coalesce(b.unit, b.unit_raw, '') as unit, b.sort_order from mkt_decompte_line l join mkt_decompte d on d.id = l.decompte_id"
                        + " join bordereau_line b on b.id = l.bordereau_line_id where l.org_id = ? and d.market_id = ? order by l.article_key, d.number desc) x order by sort_order",
                rs -> { out.put(rs.getString(1), new String[] {rs.getString(2), rs.getString(3)}); }, me.getOrgId(), p.owner());
        return out;
    }

    /** One name for a line: the line of the contract, or the article for a client. */
    private static String at(UUID line, String key) { return line == null ? key : line.toString(); }

    private Map<UUID, List<String>> photos(AppUser me, List<UUID> entries) {
        Map<UUID, List<String>> out = new HashMap<>();
        if (entries.isEmpty()) return out;
        jdbc.query("select e.id, m.id from site_entry e join site_media m on m.entry_id = coalesce(e.beside_id, e.id) join document_revision r on r.document_id = m.document_id and r.mime_type like 'image/%' where e.org_id = ? and e.id = any (?) order by m.created_at, m.id", rs -> {
            List<String> his = out.computeIfAbsent(rs.getObject(1, UUID.class), k -> new ArrayList<>());
            if (his.size() < PHOTOS) his.add("/api/site-days/photos/" + rs.getString(2));
        }, me.getOrgId(), entries.toArray(UUID[]::new));
        return out;
    }

    private boolean may(AppUser me, UUID site, String right) {
        return Boolean.TRUE.equals(jdbc.queryForObject("select hydra_sees_project(?, ?, ?) and hydra_has_permission(?, ?)", Boolean.class, site, me.getId(), right, me.getId(), right));
    }
}
