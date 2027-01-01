package tn.hydra.field;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.exception.BadRequestException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.guard.CompanyLists;
import tn.hydra.guard.Control;
import tn.hydra.guard.ControlGate.Found;
import tn.hydra.guard.ControlRules;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Date;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * T360 (docs/modules/place/lignes.md LI8 to LI11, D363): the stretch owns the quantity. The sheet of the day, « Jusqu'où ? » and « Mesurer » say the same thing here, once:
 * a line, a step, from, to. What is already counted there, for the same article and whatever the day, is not counted again.
 */
@Component
public class WorkStretches {

    public record Stretch(UUID lineId, String step, BigDecimal fromPk, BigDecimal toPk) {}

    public record Point(String label, BigDecimal pk) {}

    /** What a form needs to say where. seen: what « Jusqu'où ? » said that day, to take in one press. */
    public record Line(UUID id, String name, List<Point> points, List<String> steps, List<Stretch> seen) {}

    /** Metres of this stretch already counted for an article. by: « Nom, le 12/12/2026 ». */
    public record Held(String articleKey, BigDecimal metres, String by) {}

    /** The place of an entry, in words, and what is already counted there. */
    public record Place(String words, BigDecimal metres, List<Held> held) {}

    private static final BigDecimal NOISE = new BigDecimal("0.5");

    /** A pipe follows the ground and a place is said by eye: 5 % and one metre more are not a question. */
    private static final BigDecimal LONGER = new BigDecimal("1.05");

    private final JdbcTemplate jdbc;
    private final CompanyLists lists;
    private final ControlRules rules;

    WorkStretches(JdbcTemplate jdbc, CompanyLists lists, ControlRules rules) {
        this.jdbc = jdbc;
        this.lists = lists;
        this.rules = rules;
    }

    // ---- Say where ----

    /** The lines of a chantier already checked. Empty: this chantier has none, nothing is asked. */
    List<Line> lines(AppUser me, UUID site, LocalDate day) {
        List<String> steps = lists.active(me.getOrgId(), CompanyLists.Kind.LINE_STEP).stream().map(CompanyLists.Item::label).toList();
        Map<UUID, Line> out = new LinkedHashMap<>();
        jdbc.query("select l.id, l.name, p.label, p.pk from lin_line l join lin_point p on p.line_id = l.id where l.org_id = ? and l.project_id = ? and l.archived_at is null order by l.name, l.id, p.position",
                rs -> { out.computeIfAbsent(rs.getObject(1, UUID.class), id -> line(id, rs, steps)).points().add(new Point(rs.getString(3), rs.getBigDecimal(4))); }, me.getOrgId(), site);
        if (out.isEmpty() || day == null) return List.copyOf(out.values());
        jdbc.query("""
                select s.line_id, s.step, s.from_pk, s.to_pk from lin_seen s where s.org_id = ? and s.project_id = ? and s.seen_on = ? and s.cancelled_at is null and s.implied_by is null and s.id not in (select hydra_seen_away(?)) order by s.created_at
                """, rs -> {
            Line l = out.get(rs.getObject(1, UUID.class));
            if (l != null) l.seen().add(new Stretch(l.id(), rs.getString(2), rs.getBigDecimal(3), rs.getBigDecimal(4)));
        }, me.getOrgId(), site, Date.valueOf(day), me.getOrgId());
        return List.copyOf(out.values());
    }

    private static Line line(UUID id, java.sql.ResultSet rs, List<String> steps) {
        try { return new Line(id, rs.getString(2), new ArrayList<>(), steps, new ArrayList<>()); } catch (java.sql.SQLException e) { throw new IllegalStateException(e); }
    }

    /** The place of an entry of this chantier. Sent twice = written once. */
    public void keep(AppUser me, UUID site, UUID entry, Stretch s) {
        if (s == null || s.lineId() == null || s.fromPk() == null || s.toPk() == null) throw new BadRequestException("LINE_WHERE", "Dites de quel point à quel point.");
        List<BigDecimal[]> ends = jdbc.query("select min(p.pk), max(p.pk) from lin_line l join lin_point p on p.line_id = l.id where l.id = ? and l.org_id = ? and l.project_id = ? and l.archived_at is null group by l.id",
                (rs, i) -> new BigDecimal[] {rs.getBigDecimal(1), rs.getBigDecimal(2)}, s.lineId(), me.getOrgId(), site);
        if (ends.isEmpty()) throw new ResourceNotFoundException("LINE_NOT_FOUND", "Cette ligne n'existe plus : rechargez la page.");
        if (lists.active(me.getOrgId(), CompanyLists.Kind.LINE_STEP).stream().noneMatch(x -> x.label().equals(s.step()))
                && jdbc.queryForList("select 1 from lin_seen where org_id = ? and line_id = ? and step = ? limit 1", me.getOrgId(), s.lineId(), s.step()).isEmpty()) {
            throw new BadRequestException("LINE_STEP", "Choisissez l'étape : tranchée, pose…");
        }
        BigDecimal from = s.fromPk().setScale(2, RoundingMode.HALF_UP), to = s.toPk().setScale(2, RoundingMode.HALF_UP);
        if (from.compareTo(ends.getFirst()[0]) < 0 || to.compareTo(ends.getFirst()[1]) > 0) throw new BadRequestException("LINE_OUTSIDE", "Cet endroit n'est pas sur la ligne.");
        if (to.compareTo(from) <= 0) throw new BadRequestException("LINE_BACKWARDS", "La fin doit être plus loin que le début.");
        jdbc.update("insert into lin_measure (entry_id, org_id, line_id, step, from_pk, to_pk) values (?, ?, ?, ?, ?, ?) on conflict (entry_id) do nothing", entry, me.getOrgId(), s.lineId(), s.step(), from, to);
    }

    /** T379: the office accepts from here to there, and the site had said another place. What the site said stays in lin_check. */
    public void move(AppUser me, UUID site, UUID entry, Stretch s) {
        keep(me, site, entry, s);
        jdbc.update("update lin_measure set from_pk = ?, to_pk = ? where entry_id = ? and org_id = ? and (from_pk <> ? or to_pk <> ?)", s.fromPk(), s.toPk(), entry, me.getOrgId(), s.fromPk(), s.toPk());
    }

    /** One at a time on a line: two people who accept the same metres at the same moment do not both pass. */
    public void lock(UUID line) { jdbc.query("select pg_advisory_xact_lock(hashtextextended(?, 0))", rs -> null, "lin_measure:" + line); }

    /** Its own place: on the sheet, measured, or said by « Jusqu'où ? » with this entry; else the place of what it corrects (T367). Null: nobody said where. */
    public Stretch of(UUID org, UUID entry) {
        return jdbc.query("""
                select m.line_id, m.step, m.from_pk, m.to_pk, case when m.entry_id = ? then 1 else 3 end as n from lin_measure m where m.org_id = ? and m.entry_id = hydra_entry_stretch(?)
                union all select * from (select s.line_id, s.step, s.from_pk, s.to_pk, 2 from lin_seen s where s.org_id = ? and (s.id = ? or s.entry_id = ?) and s.cancelled_at is null and s.implied_by is null
                                          order by s.created_at desc limit 1) x order by n limit 1
                """, (rs, i) -> new Stretch(rs.getObject(1, UUID.class), rs.getString(2), rs.getBigDecimal(3), rs.getBigDecimal(4)), entry, org, entry, org, entry, entry).stream().findFirst().orElse(null);
    }

    // ---- What is already there ----

    /** The rows that count or, with waiting, those that may count, on the same step of the same line; never the entries that this one corrects. */
    private static final String ROWS = """
            with recursive up as (select e.id, e.corrects_id from site_entry e where e.id = ? union all select e.id, e.corrects_id from up u join site_entry e on e.id = u.corrects_id),
            held as (select m.entry_id, numrange(m.from_pk, m.to_pk) as r, coalesce(x.article_key, x.asked_article_id::text) as article, x.captured_at, u.full_name
                       from lin_measure m join site_entry e on e.id = m.entry_id
                       join site_entry x on x.id = coalesce(hydra_entry_counts(m.entry_id), case when ? and e.status = 'PENDING' then e.id end) join app_user u on u.id = x.author_id
                      where m.org_id = ? and m.line_id = ? and m.step = ? and numrange(m.from_pk, m.to_pk) && numrange(?, ?) and hydra_entry_stretch(x.id) = m.entry_id
                        and x.id not in (select id from up)),
            total as (select h.article, (select sum(upper(z) - lower(z)) from unnest(range_agg(h.r) * multirange(numrange(?, ?))) z) as metres,
                             string_agg(distinct h.full_name || ', le ' || to_char(h.captured_at at time zone 'Africa/Tunis', 'DD/MM/YYYY'), ' ; ') as who from held h where h.article is not null group by h.article)
            select article, metres, who from total where metres >= 0.01 order by article
            """;

    List<Held> held(UUID org, UUID entry, Stretch s, boolean waiting) {
        return jdbc.query(ROWS, (rs, i) -> new Held(rs.getString(1), rs.getBigDecimal(2), rs.getString(3)), entry, waiting, org, s.lineId(), s.step(), s.fromPk(), s.toPk(), s.fromPk(), s.toPk());
    }

    /** Who said the metres already counted for this article (T379). */
    public String by(UUID org, UUID entry, Stretch s, String article) { return held(org, entry, s, false).stream().filter(h -> h.articleKey().equals(article)).map(Held::by).findFirst().orElse(null); }

    /** For who checks. Null: nobody said where. */
    Place place(UUID org, UUID entry) {
        Stretch s = of(org, entry);
        return s == null ? null : new Place(words(org, s), s.toPk().subtract(s.fromPk()), held(org, entry, s, false));
    }

    /** « 40 m sont déjà dits (Nom, le 12/12/2026) : ils ne compteront qu'une fois. » Null: all is new. */
    String said(UUID org, UUID entry, String article) {
        Stretch s = of(org, entry);
        return s == null || article == null ? null : held(org, entry, s, true).stream().filter(h -> h.articleKey().equals(article)).findFirst()
                .map(h -> SiteDayService.number(h.metres().setScale(0, RoundingMode.HALF_UP)) + " m sont déjà dits par " + h.by() + " : ils ne compteront qu'une fois.").orElse(null);
    }

    // ---- The decision ----

    /**
     * LI9: called in the transaction that accepts. The metres already counted for this article are taken out: nothing left, refused; a part left, not more than its share of what was said.
     * given: the place said by the person who checks, when the entry had none.
     */
    void count(AppUser me, UUID site, UUID entry, SiteEntryService.Work w, Stretch given) {
        Stretch s = of(me.getOrgId(), entry);
        if (s == null && given == null) return;
        lock(s == null ? given.lineId() : s.lineId());
        // the place it says itself is written with it; a correction that says none keeps the place of what it corrects
        if (jdbc.queryForObject("select hydra_entry_stretch(?) is null or exists (select 1 from lin_seen s where s.org_id = ? and (s.id = ? or s.entry_id = ?) and s.cancelled_at is null and s.implied_by is null)", Boolean.class, entry, me.getOrgId(), entry, entry)) {
            keep(me, site, entry, s == null ? given : s);
        }
        s = of(me.getOrgId(), entry);
        String article = w.articleKey() == null ? "" : w.articleKey().trim();
        Held h = held(me.getOrgId(), entry, s, false).stream().filter(x -> x.articleKey().equals(article)).findFirst().orElse(null);
        if (h == null) return;
        BigDecimal all = s.toPk().subtract(s.fromPk()), left = all.subtract(h.metres());
        if (left.compareTo(NOISE) < 0) throw new BusinessRuleException("STRETCH_COUNTED", "Ce morceau est déjà compté en entier (" + h.by() + ") : refusez cette saisie, un métrage ne se compte pas deux fois.");
        Map<String, Object> asked = jdbc.queryForMap("select quantity, coalesce(uom, '') as uom from site_entry where id = ?", entry);
        String unit = unit(me.getOrgId(), site, article, w.uom()), said = (String) asked.get("uom");
        boolean same = said.isBlank() || said.trim().equalsIgnoreCase(unit) || length(said) && length(unit);                 // 60 m said say nothing about 50 m³
        BigDecimal most = most(same ? (BigDecimal) asked.get("quantity") : null, all, left, length(unit));
        if (most != null && w.quantity().subtract(most).compareTo(new BigDecimal("0.05")) > 0) {
            throw new BusinessRuleException("STRETCH_PART", SiteDayService.number(h.metres()) + " m de ce morceau sont déjà comptés (" + h.by() + ") : il reste " + SiteDayService.number(left) + " m, donc " + SiteDayService.number(most) + " au plus.");
        }
    }

    /** The share that is new of the quantity said; in metres, never less than the metres that are left. Null: nothing was said and the unit is not a length. */
    static BigDecimal most(BigDecimal said, BigDecimal all, BigDecimal left, boolean metres) {
        if (said == null) return metres ? left : null;
        BigDecimal share = said.multiply(left).divide(all, 2, RoundingMode.HALF_UP);
        return metres ? share.max(left) : share;
    }

    /** « ML », « ml », « m », « mètre linéaire »: a length. */
    public static boolean length(String unit) { return unit != null && unit.trim().toLowerCase(java.util.Locale.ROOT).matches("m\\.?l?\\.?|m[eè]tres?( lin[eé]aires?)?"); }

    private String unit(UUID org, UUID site, String article, String said) {
        return jdbc.queryForList("select min(unit) from bordereau_article where org_id = ? and project_id = ? and article_key = ?", String.class, org, site, article).stream().filter(java.util.Objects::nonNull).findFirst().orElse(said);
    }

    /** LI10: metres that say where, beside a quantity of the same article that does not: nobody can tell if it is the same work. */
    List<Found> unplaced(AppUser me, UUID entry, SiteEntryService.Work w) {
        if (w.articleKey() == null || w.articleKey().isBlank()) return List.of();
        boolean placed = w.stretch() != null || of(me.getOrgId(), entry) != null;
        int days = rules.limit(me.getOrgId(), Control.SITE_PLACE).intValue();
        return jdbc.query("""
                select sum(d.done_quantity), min(d.done_uom), string_agg(distinct to_char(d.captured_at at time zone 'Africa/Tunis', 'DD/MM/YYYY'), ', ')
                  from site_entry e join site_work_done d on d.org_id = e.org_id and d.project_id = e.project_id and d.article_key = ? and d.entry_id is distinct from e.corrects_id
                   and abs(extract(epoch from d.captured_at - e.captured_at)) <= ? * 86400.0
                 where e.id = ? and e.org_id = ? and exists (select 1 from lin_line l where l.org_id = e.org_id and l.project_id = e.project_id and l.archived_at is null)
                   and (hydra_entry_stretch(d.entry_id) is null) = ? having sum(d.done_quantity) > 0
                """, (rs, i) -> new Found(Control.SITE_PLACE, null, placed
                ? SiteDayService.number(rs.getBigDecimal(1)) + " " + rs.getString(2) + " du même article sont déjà acceptés sans dire où (" + rs.getString(3) + "). Si c'est le même travail, annulez d'abord cette quantité."
                : SiteDayService.number(rs.getBigDecimal(1)) + " " + rs.getString(2) + " du même article sont déjà comptés sur une ligne (" + rs.getString(3) + "). Dites où est ce travail."),
                w.articleKey().trim(), days, entry, me.getOrgId(), placed);
    }

    /** LI15: the same article already counted on these metres under another step, or more metres than the place has: asked, because it is nearly always a mistake paid twice. */
    List<Found> strange(AppUser me, UUID entry, SiteEntryService.Work w) {
        Stretch own = of(me.getOrgId(), entry), s = own == null ? w.stretch() : own;
        if (s == null || s.lineId() == null || s.step() == null || s.fromPk() == null || s.toPk() == null || s.toPk().compareTo(s.fromPk()) <= 0) return List.of();   // a place that is not one is refused by keep
        List<Found> out = new ArrayList<>(jdbc.query("""
                with recursive up as (select e.id, e.corrects_id from site_entry e where e.id = ? union all select e.id, e.corrects_id from up u join site_entry e on e.id = u.corrects_id)
                select m.step, sum(least(m.to_pk, ?) - greatest(m.from_pk, ?)), string_agg(distinct u.full_name || ', le ' || to_char(x.captured_at at time zone 'Africa/Tunis', 'DD/MM/YYYY'), ' ; ')
                  from lin_measure m join site_entry x on x.id = hydra_entry_counts(m.entry_id) join app_user u on u.id = x.author_id
                 where m.org_id = ? and m.line_id = ? and m.step <> ? and x.article_key = ? and m.from_pk < ? and m.to_pk > ? and hydra_entry_stretch(x.id) = m.entry_id and x.id not in (select id from up)
                 group by m.step having sum(least(m.to_pk, ?) - greatest(m.from_pk, ?)) >= ? order by m.step
                """, (rs, i) -> new Found(Control.SITE_PLACE, null, SiteDayService.number(rs.getBigDecimal(2)) + " m du même article sont déjà comptés ici, à l'étape « " + rs.getString(1) + " » (" + rs.getString(3)
                        + "). Un article se compte une seule fois au même endroit : corrigez l'étape, ou dites pourquoi c'est un autre travail."),
                entry, s.toPk(), s.fromPk(), me.getOrgId(), s.lineId(), s.step(), w.articleKey().trim(), s.toPk(), s.fromPk(), s.toPk(), s.fromPk(), NOISE));
        BigDecimal all = s.toPk().subtract(s.fromPk());
        if (length(unit(me.getOrgId(), projectOf(entry), w.articleKey().trim(), w.uom())) && w.quantity().compareTo(all.multiply(LONGER).add(BigDecimal.ONE)) > 0) {
            out.add(new Found(Control.SITE_PLACE, null, SiteDayService.number(w.quantity()) + " m sont dits sur un endroit de " + SiteDayService.number(all) + " m. Corrigez la quantité ou l'endroit, ou dites pourquoi."));
        }
        return out;
    }

    private UUID projectOf(UUID entry) { return jdbc.queryForObject("select project_id from site_entry where id = ?", UUID.class, entry); }

    // ---- Words ----

    private String words(UUID org, Stretch s) {
        String name = jdbc.queryForObject("select name from lin_line where id = ? and org_id = ?", String.class, s.lineId(), org);
        List<Point> points = jdbc.query("select label, pk from lin_point where line_id = ? and org_id = ? order by position", (rs, i) -> new Point(rs.getString(1), rs.getBigDecimal(2)), s.lineId(), org);
        return name + " — " + s.step() + " : de " + at(points, s.fromPk()) + " à " + at(points, s.toPk());
    }

    private static String at(List<Point> points, BigDecimal pk) {
        Point before = points.stream().filter(p -> p.pk().compareTo(pk.add(NOISE)) <= 0).reduce((a, b) -> b).orElse(points.getFirst());
        long more = Math.round(pk.subtract(before.pk()).doubleValue());
        return more == 0 ? before.label() : before.label() + " + " + more + " m";
    }
}
