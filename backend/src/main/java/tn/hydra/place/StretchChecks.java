package tn.hydra.place;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.exception.BadRequestException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.field.SiteEntryQuery;
import tn.hydra.field.SiteEntryService;
import tn.hydra.field.WorkStretches;
import tn.hydra.guard.Control;
import tn.hydra.guard.ControlGate;
import tn.hydra.guard.ControlGate.Found;
import tn.hydra.guard.ControlRules;
import tn.hydra.place.LineMath.Point;
import tn.hydra.place.LineMath.Span;
import tn.hydra.place.StretchMath.Measure;
import tn.hydra.place.TrenchMath.Result;
import tn.hydra.place.TrenchSettings.Sizes;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;

/** T379 (docs/modules/line/verifier.md): what a stretch said by the site gives in each article, before the decision. Writes nothing; {@link StretchDecision} decides with the same numbers. */
@Service
public class StretchChecks {

    static final String OURS = "OURS";

    /** article, quantity, uom: what the site wrote, when it did. rock: metres. mine: sent by who reads. */
    public record Waiting(UUID entryId, UUID lineId, String line, String step, String where, BigDecimal metres, String article, BigDecimal quantity, String uom, Instant at, String who, String photo, boolean mine, boolean correction) {}

    public record Done(UUID entryId, String line, String step, String where, BigDecimal metres, BigDecimal said, String by, Instant at, String team, List<Counted> articles, String reason) {}

    /** counts: false when it was cancelled or corrected since. */
    public record Counted(UUID entryId, String label, BigDecimal said, BigDecimal planned, BigDecimal quantity, String unit, boolean counts) {}

    public record Page(List<Waiting> waiting, List<Done> done, boolean mayCheck) {}

    /** quantity null: the one proposed. */
    public record Line(UUID articleId, Measure measure, BigDecimal quantity) {}

    /** All null: what HYDRA proposes. team: OURS, the id of the subcontract, or null when nobody said it yet. lines null: the articles of the last time. */
    public record Ask(BigDecimal fromPk, BigDecimal toPk, String team, List<Line> lines, String reason) {}

    /** said: by the site. planned: from the plan, for the metres that are new. held: metres already counted for this article, by whom. outside: not in the contract of this team, so counted for our own team. */
    public record Row(UUID articleId, String label, String unit, Measure measure, BigDecimal said, BigDecimal planned, String formula, BigDecimal quantity, BigDecimal held, String heldBy, boolean full, boolean outside) {}

    public record Rock(BigDecimal metres, BigDecimal volume, List<String> where) {}

    public record Team(String id, String name) {}

    public record Choice(UUID id, String label, String unit) {}

    public record Kind(Measure key, String label) {}

    /** teamAgain: the one of the last time on this step of this line, shown as such. */
    public record Stretch(UUID entryId, UUID projectId, UUID lineId, String line, String step, String where, List<Point> points, BigDecimal saidFrom, BigDecimal saidTo, BigDecimal fromPk, BigDecimal toPk, BigDecimal metres,
                          Instant at, String who, String note, List<String> photos, List<Row> rows, Rock rock, List<String> missing, String team, boolean teamAgain, boolean teamAsked, List<Team> teams, List<Choice> articles, List<Kind> kinds,
                          List<ControlGate.Point> controls, UUID next) {}

    /** What the decision needs, calculated once. */
    record Read(Stretch stretch, UUID site, List<Found> found, Sizes sizes, Result whole, UUID contract) {}

    private record Entry(UUID id, UUID site, String status, UUID corrects, UUID article, BigDecimal quantity, String uom, String note, Instant at, String who) {}

    private record Last(UUID contract, List<Line> lines) {}

    private final JdbcTemplate jdbc;
    private final PlaceAccess access;
    private final Lines lines;
    private final Trenches trenches;
    private final TrenchSettings sizes;
    private final WorkStretches stretches;
    private final SiteEntryQuery entries;
    private final SiteEntryService decisions;
    private final ControlGate gate;
    private final ControlRules rules;

    public StretchChecks(JdbcTemplate jdbc, PlaceAccess access, Lines lines, Trenches trenches, TrenchSettings sizes, WorkStretches stretches, SiteEntryQuery entries, SiteEntryService decisions, ControlGate gate, ControlRules rules) {
        this.jdbc = jdbc;
        this.access = access;
        this.lines = lines;
        this.trenches = trenches;
        this.sizes = sizes;
        this.stretches = stretches;
        this.entries = entries;
        this.decisions = decisions;
        this.gate = gate;
        this.rules = rules;
    }

    /** An entry of the site with a stretch of a line. The marks of the rock have their own page (RC8). */
    private static final String PLACED = """
             from site_entry e join app_user u on u.id = e.author_id
             join lateral (select m.line_id, m.step, m.from_pk, m.to_pk, 1 as n from lin_measure m where m.entry_id = hydra_entry_stretch(e.id)
                           union all select * from (select s.line_id, s.step, s.from_pk, s.to_pk, 2 from lin_seen s where s.org_id = e.org_id and (s.id = e.id or s.entry_id = e.id) and s.cancelled_at is null and s.implied_by is null order by s.created_at desc limit 1) z
                           order by n limit 1) p on true
             join lin_line l on l.id = p.line_id and l.archived_at is null
             where e.org_id = ? and e.project_id = ? and e.kind = 'WORK' and e.status = 'PENDING' and not exists (select 1 from lin_rock_mark k where k.entry_id = e.id)
            """;

    // ---- The list ----

    @Transactional(readOnly = true)
    public Page page(AppUser me, UUID projectId) {
        UUID site = access.site(me, projectId);
        Map<UUID, List<Point>> points = lines.points(me.getOrgId(), site);
        List<Waiting> waiting = jdbc.query("""
                select e.id, p.line_id, l.name, p.step, p.from_pk, p.to_pk, (select min(b.article_label) from bordereau_article b where b.org_id = e.org_id and b.project_id = e.project_id and b.article_key = e.asked_article_id::text), e.quantity, e.uom,
                       e.captured_at, coalesce(u.full_name, u.email), e.author_id = ?, e.corrects_id is not null,
                       (select m.id from site_media m join document_revision r on r.document_id = m.document_id and r.mime_type like 'image/%' where m.entry_id = e.id order by m.created_at limit 1)
                """ + PLACED + " order by e.captured_at, e.id limit 200", (rs, i) -> new Waiting(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getString(4),
                Lines.stretch(points.getOrDefault(rs.getObject(2, UUID.class), List.of()), rs.getDouble(5), rs.getDouble(6)), rs.getBigDecimal(6).subtract(rs.getBigDecimal(5)), rs.getString(7), rs.getBigDecimal(8), rs.getString(9),
                rs.getTimestamp(10).toInstant(), rs.getString(11), rs.getObject(14) == null ? null : "/api/site-days/photos/" + rs.getString(14), rs.getBoolean(12), rs.getBoolean(13)), me.getId(), me.getOrgId(), site);
        return new Page(waiting, done(me, site, points), access.may(me, site, PlaceAccess.PLAN));
    }

    private List<Done> done(AppUser me, UUID site, Map<UUID, List<Point>> points) {
        Map<UUID, List<Counted>> articles = new LinkedHashMap<>();
        jdbc.query("""
                select a.check_id, a.entry_id, x.article_label, a.said, a.planned, a.quantity, a.unit, hydra_entry_counts(a.entry_id) is not distinct from a.entry_id from lin_check_article a join lin_check c on c.id = a.check_id join site_entry x on x.id = a.entry_id
                 where c.id in (select z.id from lin_check z where z.org_id = ? and z.project_id = ? order by z.decided_at desc limit 20) order by a.entry_id <> c.entry_id, x.article_label
                """, rs -> { articles.computeIfAbsent(rs.getObject(1, UUID.class), k -> new ArrayList<>()).add(new Counted(rs.getObject(2, UUID.class), rs.getString(3), rs.getBigDecimal(4), rs.getBigDecimal(5), rs.getBigDecimal(6), rs.getString(7), rs.getBoolean(8))); }, me.getOrgId(), site);
        return jdbc.query("""
                select c.id, c.entry_id, c.line_id, l.name, c.step, c.from_pk, c.to_pk, c.said_to - c.said_from, coalesce(u.full_name, u.email), c.decided_at, t.name, c.reason from lin_check c join lin_line l on l.id = c.line_id join app_user u on u.id = c.decided_by
                  left join sub_contract s on s.id = c.contract_id left join party t on t.id = s.party_id where c.org_id = ? and c.project_id = ? order by c.decided_at desc limit 20
                """, (rs, i) -> new Done(rs.getObject(2, UUID.class), rs.getString(4), rs.getString(5), Lines.stretch(points.getOrDefault(rs.getObject(3, UUID.class), List.of()), rs.getDouble(6), rs.getDouble(7)), rs.getBigDecimal(7).subtract(rs.getBigDecimal(6)),
                rs.getBigDecimal(8), rs.getString(9), rs.getTimestamp(10).toInstant(), rs.getString(11), articles.getOrDefault(rs.getObject(1, UUID.class), List.of()), rs.getString(12)), me.getOrgId(), site);
    }

    // ---- One stretch ----

    @Transactional(readOnly = true)
    public Stretch look(AppUser me, Authentication auth, UUID entry, Ask ask) { return read(me, auth, entry, ask == null ? new Ask(null, null, null, null, null) : ask).stretch(); }

    Read read(AppUser me, Authentication auth, UUID id, Ask ask) {
        Entry e = entry(me, id);
        SiteEntryQuery.Options options = entries.options(me, id);                                  // refuses who may not check this entry
        if (!"PENDING".equals(e.status())) throw new BusinessRuleException("ENTRY_DECIDED", "Ce morceau a déjà été vérifié.");
        WorkStretches.Stretch said = stretches.of(me.getOrgId(), id);
        if (said == null) throw new ResourceNotFoundException("STRETCH_NOT_FOUND", "Cette saisie ne dit pas d'endroit sur une ligne.");
        Lines.Line line = lines.of(me, e.site(), said.lineId()).stream().findFirst().orElseThrow(() -> new ResourceNotFoundException("LINE_NOT_FOUND", "Cette ligne n'existe plus."));
        BigDecimal from = ask.fromPk() == null ? said.fromPk() : ask.fromPk().setScale(2, RoundingMode.HALF_UP), to = ask.toPk() == null ? said.toPk() : ask.toPk().setScale(2, RoundingMode.HALF_UP);
        if (from.compareTo(to) >= 0 || from.compareTo(line.from()) < 0 || to.compareTo(line.to()) > 0) throw new BadRequestException("LINE_WHERE", "La fin doit être plus loin que le début, sur la ligne.");
        List<String> rock = jdbc.queryForList("select r.article_id::text from lin_rock_price r join project_article a on a.id = r.article_id where r.org_id = ? and a.project_id = ?", String.class, me.getOrgId(), e.site());      // RP3: it has its own door
        Map<String, SiteEntryQuery.Article> articles = options.articles().stream().filter(a -> !rock.contains(a.key())).collect(Collectors.toMap(SiteEntryQuery.Article::key, a -> a, (a, b) -> a, LinkedHashMap::new));
        Last last = last(me, line.id(), e.site(), said.step());
        boolean ground = line.steps().stream().anyMatch(s -> s.asksGround() && s.label().equals(said.step()));
        List<Line> wanted = ask.lines() != null ? ask.lines() : usual(e, last, ground, articles);
        if (wanted.stream().map(Line::articleId).distinct().count() < wanted.size()) throw new BadRequestException("ARTICLE_TWICE", "Un article est deux fois dans la liste.");

        List<SiteEntryQuery.Contract> able = options.contracts().stream().filter(c -> wanted.stream().anyMatch(w -> c.articles().contains(String.valueOf(w.articleId())))).toList();
        UUID again = last != null && last.contract() != null && able.stream().anyMatch(c -> c.id().equals(last.contract())) ? last.contract() : options.corrected() == null ? null : options.corrected().contractId();
        String team = ask.team() != null ? ask.team() : able.isEmpty() ? OURS : again != null ? again.toString() : last != null && last.contract() == null ? OURS : null;
        SiteEntryQuery.Contract contract = team == null || OURS.equals(team) ? null : options.contracts().stream().filter(c -> c.id().toString().equals(team)).findFirst()
                .orElseThrow(() -> new BadRequestException("CONTRACT_UNKNOWN", "Ce sous-traitant n'a pas de contrat sur ce chantier."));

        Sizes used = sizes.sizes(me.getOrgId(), contract == null ? null : contract.id());
        Span place = new Span(from.doubleValue(), to.doubleValue());
        Result whole = trenches.read(me, e.site(), line, List.of(place), used);
        boolean moved = from.compareTo(said.fromPk()) != 0 || to.compareTo(said.toPk()) != 0;
        List<Row> rows = new ArrayList<>();
        for (Line w : wanted) {
            SiteEntryQuery.Article a = articles.get(String.valueOf(w.articleId()));
            if (a == null) throw new BadRequestException("ARTICLE_UNKNOWN", "Cet article n'est pas dans le bordereau actif du chantier, ou il est arrêté.");
            rows.add(row(me, e, line, said, place, moved, used, whole, w, a, contract));
        }
        List<Found> found = apart(me, said, from, to, rows);
        List<ControlGate.Point> points = new ArrayList<>(gate.points(me.getOrgId(), found));
        for (Row r : rows) if (r.quantity() != null && !r.full()) decisions.check(auth, id, accept(r, contract, ask.reason())).stream().filter(p -> points.stream().noneMatch(x -> x.text().equals(p.text()))).forEach(points::add);
        List<String> photos = jdbc.queryForList("select m.id::text from site_media m join document_revision r on r.document_id = m.document_id and r.mime_type like 'image/%' where m.entry_id = ? and m.org_id = ? order by m.created_at, m.id", String.class, id, me.getOrgId())
                .stream().map(m -> "/api/site-days/photos/" + m).toList();
        Stretch out = new Stretch(id, e.site(), line.id(), line.name(), said.step(), Lines.stretch(line.points(), from.doubleValue(), to.doubleValue()), line.points(), said.fromPk(), said.toPk(), from, to, to.subtract(from), e.at(), e.who(), e.note(), photos, rows,
                rock(line, whole), rows.stream().anyMatch(r -> StretchMath.cube(r.unit())) ? whole.missing() : List.of(), team, ask.team() == null && team != null && !able.isEmpty(), !able.isEmpty(), teams(able),
                articles.values().stream().map(a -> new Choice(UUID.fromString(a.key()), a.label(), a.unit())).toList(), java.util.stream.Stream.of(Measure.values()).map(m -> new Kind(m, m.label)).toList(), points, next(me, e));
        return new Read(out, e.site(), found, used, whole, contract == null ? null : contract.id());
    }

    private Entry entry(AppUser me, UUID id) {
        return jdbc.query("select e.project_id, e.status, e.corrects_id, e.asked_article_id, e.quantity, e.uom, e.note, e.captured_at, coalesce(u.full_name, u.email) from site_entry e join app_user u on u.id = e.author_id where e.id = ? and e.org_id = ? and e.kind = 'WORK' and hydra_sees_project(e.project_id, ?, 'SITE_DAY_READ')",
                (rs, i) -> new Entry(id, rs.getObject(1, UUID.class), rs.getString(2), rs.getObject(3, UUID.class), rs.getObject(4, UUID.class), rs.getBigDecimal(5), rs.getString(6), rs.getString(7), rs.getTimestamp(8).toInstant(), rs.getString(9)), id, me.getOrgId(), me.getId())
                .stream().findFirst().orElseThrow(() -> new ResourceNotFoundException("ENTRY_NOT_FOUND", "Saisie introuvable."));
    }

    /** VF3: the articles of the last time on this step of this line; else of another line of this chantier, without the pipe: another line may have another diameter. */
    private Last last(AppUser me, UUID line, UUID site, String step) {
        record Of(UUID id, UUID line, UUID contract) {}
        Of c = jdbc.query("select id, line_id, contract_id from lin_check where org_id = ? and project_id = ? and step = ? order by line_id = ? desc, decided_at desc limit 1",
                (rs, i) -> new Of(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getObject(3, UUID.class)), me.getOrgId(), site, step, line).stream().findFirst().orElse(null);
        if (c == null) return null;
        List<Line> all = jdbc.query("select article_id, measure from lin_check_article where check_id = ? order by measure", (rs, i) -> new Line(rs.getObject(1, UUID.class), Measure.valueOf(rs.getString(2)), null), c.id());
        return c.line().equals(line) ? new Last(c.contract(), all) : new Last(c.contract(), all.stream().filter(l -> l.measure() != Measure.PIPE).toList());
    }

    private static List<Line> usual(Entry e, Last last, boolean ground, Map<String, SiteEntryQuery.Article> articles) {
        List<Line> out = new ArrayList<>(last == null ? List.of() : last.lines().stream().filter(l -> articles.containsKey(l.articleId().toString())).toList());
        if (e.article() != null && articles.containsKey(e.article().toString()) && out.stream().noneMatch(l -> l.articleId().equals(e.article()))) out.addFirst(new Line(e.article(), ground ? Measure.TRENCH : Measure.PIPE, null));
        return out;
    }

    private Row row(AppUser me, Entry e, Lines.Line line, WorkStretches.Stretch said, Span place, boolean moved, Sizes used, Result whole, Line w, SiteEntryQuery.Article a, SiteEntryQuery.Contract contract) {
        Measure m = w.measure() == null ? Measure.PIPE : w.measure();
        List<Span> counted = counted(me, e.id(), said, a.key());
        List<Span> left = LineMath.minus(place, counted);
        double held = place.to() - place.from() - LineMath.length(left);
        boolean full = LineMath.length(left) < 0.5;
        Result r = held < 0.01 ? whole : trenches.read(me, e.site(), line, left, used);
        BigDecimal planned = full ? null : StretchMath.quantity(r, m, a.unit()), his = e.article() != null && e.article().toString().equals(a.key()) && same(e.uom(), a.unit()) ? e.quantity() : null;
        BigDecimal proposed = full ? null : his != null && !moved && held < 0.01 ? his : planned != null ? planned : his == null ? null
                : his.multiply(BigDecimal.valueOf(LineMath.length(left))).divide(said.toPk().subtract(said.fromPk()), 2, RoundingMode.HALF_UP);
        if (proposed != null && proposed.signum() == 0) proposed = null;
        return new Row(w.articleId(), a.label(), a.unit(), m, his, planned, full ? null : StretchMath.formula(r, m, a.unit(), used), w.quantity() != null ? w.quantity() : proposed, held < 0.01 ? null : LineMath.round(held),
                held < 0.01 ? null : stretches.by(me.getOrgId(), e.id(), new WorkStretches.Stretch(said.lineId(), said.step(), LineMath.round(place.from()), LineMath.round(place.to())), a.key()), full, contract != null && !contract.articles().contains(a.key()));
    }

    /** Where this article already counts on this step; never what this entry corrects. */
    private List<Span> counted(AppUser me, UUID entry, WorkStretches.Stretch s, String article) {
        return jdbc.query("""
                with recursive up as (select e.id, e.corrects_id from site_entry e where e.id = ? union all select e.id, e.corrects_id from up u join site_entry e on e.id = u.corrects_id),
                     old as (select id from up union select a.entry_id from lin_check c join lin_check_article a on a.check_id = c.id where c.entry_id in (select id from up))
                select m.from_pk, m.to_pk from lin_measure m join site_entry x on x.id = hydra_entry_counts(m.entry_id) where m.org_id = ? and m.line_id = ? and m.step = ? and x.article_key = ? and hydra_entry_stretch(x.id) = m.entry_id and x.id not in (select id from old)
                """, (rs, i) -> new Span(rs.getDouble(1), rs.getDouble(2)), entry, me.getOrgId(), s.lineId(), s.step(), article);
    }

    /** Nothing said about the unit: the unit of the article. */
    private static boolean same(String said, String unit) { return said == null || said.isBlank() || said.trim().equalsIgnoreCase(unit) || WorkStretches.length(said) && WorkStretches.length(unit) || StretchMath.cube(said) && StretchMath.cube(unit); }

    /** VF6: the accepted figure is far from the one of the site, or from the plan: a reason, kept with both. */
    private List<Found> apart(AppUser me, WorkStretches.Stretch said, BigDecimal from, BigDecimal to, List<Row> rows) {
        BigDecimal limit = rules.limit(me.getOrgId(), Control.SITE_STRETCH), his = said.toPk().subtract(said.fromPk()), kept = to.subtract(from);
        List<Found> out = new ArrayList<>();
        if (StretchMath.apart(kept, his, limit)) out.add(new Found(Control.SITE_STRETCH, null, "Le chantier a dit " + metres(his) + " m, vous acceptez " + metres(kept) + " m."));
        for (Row r : rows) {
            if (r.quantity() == null || r.full()) continue;
            if (r.held() == null && StretchMath.apart(r.quantity(), r.said(), limit)) out.add(new Found(Control.SITE_STRETCH, null, "« " + r.label() + " » : le chantier a dit " + metres(r.said()) + " " + r.unit() + ", vous acceptez " + metres(r.quantity()) + "."));
            else if (StretchMath.apart(r.quantity(), r.planned(), limit)) out.add(new Found(Control.SITE_STRETCH, null, "« " + r.label() + " » : le plan donne " + metres(r.planned()) + " " + r.unit() + ", vous acceptez " + metres(r.quantity()) + "."));
        }
        return out;
    }

    static SiteEntryService.Accept accept(Row r, SiteEntryQuery.Contract contract, String reason) { return accept(r, contract == null ? null : contract.id(), reason); }

    static SiteEntryService.Accept accept(Row r, UUID contract, String reason) {
        return new SiteEntryService.Accept(null, null, new SiteEntryService.Work(r.articleId().toString(), r.quantity(), r.unit(), r.outside() ? null : contract), null, reason);
    }

    private static Rock rock(Lines.Line line, Result r) {
        if (r.rock().metres().signum() == 0) return null;
        return new Rock(r.rock().metres(), Trenches.volume(r.rock().volume()), LineMath.union(r.pieces().stream().filter(TrenchMath.Piece::rock).map(p -> new Span(p.from().doubleValue(), p.to().doubleValue())).toList()).stream()
                .map(s -> Lines.stretch(line.points(), s.from(), s.to())).toList());
    }

    private static List<Team> teams(List<SiteEntryQuery.Contract> able) {
        if (able.isEmpty()) return List.of();
        List<Team> out = new ArrayList<>(List.of(new Team(OURS, "Notre équipe")));
        able.forEach(c -> out.add(new Team(c.id().toString(), c.label())));
        return out;
    }

    /** The next one that waits on this chantier and that this person did not send. */
    private UUID next(AppUser me, Entry e) {
        List<UUID> all = jdbc.queryForList("select e.id" + PLACED + " and e.id <> ? and e.author_id <> ? order by e.captured_at, e.id limit 200", UUID.class, me.getOrgId(), e.site(), e.id(), me.getId());
        return all.stream().filter(Objects::nonNull).findFirst().orElse(null);
    }

    private static String metres(BigDecimal v) { return v.stripTrailingZeros().toPlainString().replace('.', ','); }
}
