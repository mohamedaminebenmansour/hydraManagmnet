package tn.hydra.place;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import tn.hydra.audit.EventLogService;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.exception.BadRequestException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.field.SiteEntryIntake;
import tn.hydra.field.SiteEntryService.NewEntry;
import tn.hydra.field.WorkStretches;
import tn.hydra.place.LineMath.Near;
import tn.hydra.place.LineMath.Point;
import tn.hydra.place.LineMath.Span;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** T252, T253, T254 (docs/modules/place/lignes.md): the plan of a line, « on est arrivé ici », and the real measure, which becomes an entry of the site to check. */
@Service
public class LineWork {

    /** id is made by the sender: sent twice = one line. version null = new. text: the points pasted; null = only the name changes. */
    public record Write(UUID id, UUID projectId, String name, String text, Integer version) {}

    /** fromPk null: where this step stopped last time. entryId: the photo of an entry already sent. lat, lng: where the person stands. withBefore: write also the work that must have been done before (SQ3). why: of a jump, or of a cover without test (SQ5, SQ7). grounds: earth, rock and sand of this stretch, only where the ground is opened (T369). */
    public record Seen(UUID id, String step, BigDecimal fromPk, BigDecimal toPk, LocalDate day, UUID entryId, BigDecimal lat, BigDecimal lng, BigDecimal accuracyM, Boolean withBefore, String why,
                       List<Grounds.Ground> grounds) {}

    public record Measure(UUID id, String step, BigDecimal fromPk, BigDecimal toPk, UUID articleId, BigDecimal quantity, String note) {}

    /** A place proposed, never written alone. away: metres from the line. words: « entre P12 et P13 ». point: the nearest point, for who speaks in points. */
    public record Proposal(UUID entryId, Instant at, String photo, String note, BigDecimal pk, long away, BigDecimal accuracy, String words) {}

    private record Held(UUID project, String name, int version, List<Point> points) {
        double from() { return points.getFirst().pk(); }
        double to() { return points.getLast().pk(); }
    }

    private final JdbcTemplate jdbc;
    private final PlaceAccess access;
    private final Lines lines;
    private final PlacePhotos photos;
    private final SiteEntryIntake entries;
    private final WorkStretches stretches;
    private final EventLogService audit;
    private final Grounds grounds;
    private final RockPieces rocks;

    public LineWork(JdbcTemplate jdbc, PlaceAccess access, Lines lines, PlacePhotos photos, SiteEntryIntake entries, WorkStretches stretches, EventLogService audit, Grounds grounds, RockPieces rocks) {
        this.rocks = rocks;
        this.grounds = grounds;
        this.stretches = stretches;
        this.jdbc = jdbc;
        this.access = access;
        this.lines = lines;
        this.photos = photos;
        this.entries = entries;
        this.audit = audit;
    }

    // ---- The plan ----

    @Transactional
    public void save(AppUser me, Write w) {
        if (w == null || w.id() == null || w.projectId() == null) throw new BadRequestException("PROJECT_REQUIRED", "Choisissez le chantier.");
        access.require(me, w.projectId(), PlaceAccess.PLAN);
        String name = PlaceAccess.words(w.name(), 80);
        if (name == null) throw new BadRequestException("LINE_NAME", "Donnez un nom à la ligne : T1, conduite de la route…");
        PointsText.Read read = w.text() == null ? null : PointsText.read(w.text());
        if (read != null && !read.problems().isEmpty()) throw new BadRequestException("LINE_POINTS", read.problems().getFirst());
        try {
            if (w.version() == null) {
                if (read == null) throw new BadRequestException("POINTS_EMPTY", "Collez les points : un par ligne.");
                if (jdbc.update("insert into lin_line (id, org_id, project_id, name, created_by) values (?, ?, ?, ?, ?) on conflict (id) do nothing", w.id(), me.getOrgId(), w.projectId(), name, me.getId()) == 0) {
                    held(me, w.id());                                                                       // sent twice, or the id of somebody else
                    return;
                }
            } else {
                Held h = held(me, w.id());
                if (!h.project().equals(w.projectId())) throw gone();
                if (jdbc.update("update lin_line set name = ?, updated_by = ?, updated_at = now(), version = version + 1 where id = ? and org_id = ? and version = ?", name, me.getId(), w.id(), me.getOrgId(), w.version()) == 0) {
                    throw new BusinessRuleException("LINE_CHANGED", "Quelqu'un vient de changer cette ligne : rechargez la page.");
                }
                if (read != null) stays(me, w.id(), h, read.points());
            }
        } catch (DuplicateKeyException e) {
            throw new BusinessRuleException("LINE_NAME_TAKEN", "Une ligne « " + name + " » existe déjà sur ce chantier.");
        }
        if (read != null) write(me, w.id(), read.points(), read.levels());
        audit.log("LINE_PLANNED", "lin_line", w.id(), "{}");
    }

    /** LI7: what was said stays where it was said. A line that is used may get new points at its end and positions, nothing else. */
    private void stays(AppUser me, UUID line, Held h, List<Point> next) {
        Integer used = jdbc.queryForObject("select (select count(*) from lin_seen where line_id = ? and org_id = ? and cancelled_at is null) + (select count(*) from lin_measure where line_id = ? and org_id = ?)",
                Integer.class, line, me.getOrgId(), line, me.getOrgId());
        if (used == null || used == 0) return;
        for (int i = 0; i < h.points().size(); i++) {
            Point old = h.points().get(i), now = i < next.size() ? next.get(i) : null;
            if (now == null || !now.label().equals(old.label()) || Math.abs(now.pk() - old.pk()) > 0.005) {
                throw new BusinessRuleException("LINE_USED", "Du travail est déjà noté sur cette ligne : le point « " + old.label() + " » ne peut plus bouger. Ajoutez des points à la fin, ou créez une autre ligne.");
            }
        }
    }

    /** LI14: a text that says no level keeps the levels already known; an empty column takes them off. */
    private void write(AppUser me, UUID line, List<Point> said, boolean levels) {
        List<Point> old = held(me, line).points();
        List<Point> points = levels ? said : said.stream().map(p -> old.stream().filter(o -> o.label().equals(p.label()) && Math.abs(o.pk() - p.pk()) < 0.005).findFirst().map(p::withLevels).orElse(p)).toList();
        int same = 0;                                                                                      // only what changed is written: the history stays readable
        while (same < old.size() && same < points.size() && old.get(same).equals(points.get(same))) same++;
        jdbc.update("delete from lin_point where line_id = ? and org_id = ? and position >= ?", line, me.getOrgId(), same);
        List<Object[]> rows = new ArrayList<>();
        for (int i = same; i < points.size(); i++) rows.add(new Object[] {line, me.getOrgId(), i, points.get(i).label(), points.get(i).pk(), points.get(i).lat(), points.get(i).lng(),
                points.get(i).ground(), points.get(i).pipe(), points.get(i).depth(), points.get(i).diameter()});
        jdbc.batchUpdate("insert into lin_point (line_id, org_id, position, label, pk, lat, lng, ground_level, pipe_level, depth, diameter_mm) values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)", rows);
    }

    @Transactional
    public void archive(AppUser me, UUID line) {
        Held h = held(me, line);
        access.require(me, h.project(), PlaceAccess.PLAN);
        jdbc.update("update lin_line set archived_at = now(), updated_by = ?, updated_at = now(), version = version + 1 where id = ? and org_id = ? and archived_at is null", me.getId(), line, me.getOrgId());
        audit.log("LINE_ARCHIVED", "lin_line", line, "{}");
    }

    // ---- « On est arrivé ici » ----

    /** Returns the metres that this adds, « environ ». */
    @Transactional
    public BigDecimal seen(Authentication auth, AppUser me, UUID line, Seen s, MultipartFile photo) { return seen(auth, me, line, s, photo, null); }

    /** unsaid: the reason written when one is missing and the person cannot be asked any more: it was said without network (HL5). Null: the reason is asked. */
    BigDecimal seen(Authentication auth, AppUser me, UUID line, Seen s, MultipartFile photo, String unsaid) {
        if (s == null || s.id() == null || s.toPk() == null) throw new BadRequestException("LINE_WHERE", "Dites jusqu'où le travail est arrivé.");
        Held h = held(me, line);
        access.require(me, h.project(), PlaceAccess.SAY);
        if (!jdbc.queryForList("select 1 from lin_seen where id = ? and org_id = ? and line_id = ? and created_by = ?", s.id(), me.getOrgId(), line, me.getId()).isEmpty()) return BigDecimal.ZERO;
        Lines.Line whole = lines.of(me, h.project(), line).getFirst();
        Lines.Step step = step(whole, s.step());
        LocalDate day = PlaceAccess.day(s.day());
        BigDecimal from = s.fromPk() == null ? step.next() : s.fromPk();
        Span span = span(h, from, s.toPk());
        if (s.entryId() != null && jdbc.queryForList("select 1 from site_entry where id = ? and org_id = ? and project_id = ? and kind = 'WORK' and status <> 'REFUSED'", s.entryId(), me.getOrgId(), h.project()).isEmpty()) {
            throw new BadRequestException("ENTRY_NOT_FOUND", "Cette photo n'est pas sur ce chantier.");
        }
        StepOrder.Look look = StepOrder.look(whole, step, span, rule(me), rocks.toMeasure(me.getOrgId(), h.project(), line));
        String why = PlaceAccess.words(s.why(), 300);
        if (look.covers() && look.rule().equals("REASON") && why == null) why = unsaid;
        if (look.covers() && look.rule().equals("REASON") && why == null) throw new BusinessRuleException("COVER_REASON", "Avant de couvrir, dites pourquoi il manque un essai ou une photo.");
        if (!look.rock().isEmpty() && why == null) why = unsaid;
        if (!look.rock().isEmpty() && why == null) throw new BusinessRuleException("ROCK_NOT_MEASURED", "Il y a du rocher ici, " + look.rock().getFirst().where() + ", et personne ne l'a mesuré. Dites pourquoi vous le couvrez.");
        boolean placed = s.lat() != null && s.lng() != null && s.lat().abs().doubleValue() <= 90 && s.lng().abs().doubleValue() <= 180;
        UUID document = photos.keep(auth, h.project(), h.name() + " — " + step.label() + ", jusqu'à " + Lines.between(h.points(), span.to()).replaceFirst("^à ", ""), photo);
        jdbc.update("""
                insert into lin_seen (id, org_id, project_id, line_id, step, from_pk, to_pk, seen_on, document_id, entry_id, lat, lng, accuracy_m, created_by, why) values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, s.id(), me.getOrgId(), h.project(), line, step.label(), LineMath.round(span.from()), LineMath.round(span.to()), Date.valueOf(day), document, s.entryId(), placed ? s.lat() : null, placed ? s.lng() : null,
                placed && s.accuracyM() != null && s.accuracyM().signum() >= 0 && s.accuracyM().doubleValue() < 1_000_000 ? s.accuracyM() : null, me.getId(), why);
        if (step.asksGround()) grounds.keep(me.getOrgId(), s.id(), span, s.grounds());
        if (Boolean.TRUE.equals(s.withBefore())) deduce(me, h.project(), whole, step, span, s.id(), day);
        audit.log("LINE_SEEN", "lin_seen", s.id(), "{}");
        return LineMath.round(LineMath.added(step.parts().stream().filter(p -> p.state().equals("SEEN")).map(p -> new Span(p.from().doubleValue(), p.to().doubleValue())).toList(), List.of(span)));
    }

    /** SQ3: the work that must have been done for this one, only on the metres that nobody said. Never a test (SQ4). */
    private void deduce(AppUser me, UUID project, Lines.Line line, Lines.Step step, Span span, UUID from, LocalDate day) {
        for (Lines.Step before : StepOrder.deduced(line, step)) {
            for (Span m : LineMath.minus(span, StepOrder.all(before))) {
                jdbc.update("insert into lin_seen (id, org_id, project_id, line_id, step, from_pk, to_pk, seen_on, implied_by, created_by) values (gen_random_uuid(), ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                        me.getOrgId(), project, line.id(), before.label(), LineMath.round(m.from()), LineMath.round(m.to()), Date.valueOf(day), from, me.getId());
            }
        }
    }

    /** What follows from « done from here to there », before anything is written. */
    @Transactional(readOnly = true)
    public StepOrder.Look ahead(AppUser me, UUID line, String label, BigDecimal from, BigDecimal to) {
        Held h = held(me, line);
        if (to == null) throw new BadRequestException("LINE_WHERE", "Dites jusqu'où le travail est arrivé.");
        Lines.Line whole = lines.of(me, h.project(), line).getFirst();
        Lines.Step step = step(whole, label);
        return StepOrder.look(whole, step, span(h, from == null ? step.next() : from, to), rule(me), rocks.toMeasure(me.getOrgId(), h.project(), line));
    }

    private String rule(AppUser me) { return jdbc.queryForList("select cover_rule from place_setting where org_id = ?", String.class, me.getOrgId()).stream().findFirst().orElse("WARN"); }

    /** Who said it, or who checks the chantier. Kept, crossed out. */
    /** Said by this person and not taken back. */
    boolean said(AppUser me, UUID id) { return !jdbc.queryForList("select 1 from lin_seen where id = ? and org_id = ? and created_by = ? and cancelled_at is null", id, me.getOrgId(), me.getId()).isEmpty(); }

    @Transactional
    public void cancel(AppUser me, UUID id) {
        record Mine(UUID project, boolean mine) {}
        Mine m = jdbc.query("select project_id, created_by = ? from lin_seen where id = ? and org_id = ? and cancelled_at is null and hydra_sees_project(project_id, ?, 'SITE_DAY_READ')",
                (rs, i) -> new Mine(rs.getObject(1, UUID.class), rs.getBoolean(2)), me.getId(), id, me.getOrgId(), me.getId()).stream().findFirst().orElseThrow(LineWork::gone);
        if (!m.mine() && !access.may(me, m.project(), PlaceAccess.PLAN)) throw new AccessDeniedException("Taken back by who said it, or by who checks the chantier");
        if (!jdbc.queryForList("select 1 from lin_ground where seen_id = ? and org_id = ? and accepted", id, me.getOrgId()).isEmpty()) throw RockPieces.signed();
        RockDue.free(jdbc, me.getOrgId(), id);
        takeBack(me, id);
    }

    /** The right is already checked. */
    void takeBack(AppUser me, UUID id) {
        jdbc.update("update lin_seen set cancelled_at = now(), cancelled_by = ? where (id = ? or implied_by = ?) and org_id = ? and cancelled_at is null", me.getId(), id, id, me.getOrgId());
        audit.log("LINE_SEEN_CANCELLED", "lin_seen", id, "{}");
    }

    /** Where the person stands, or where the last photos were taken: only a proposal. A position said false by the phone is left out. */
    @Transactional(readOnly = true)
    public List<Proposal> near(AppUser me, UUID line, Double lat, Double lng) {
        Held h = held(me, line);
        if (lat != null && lng != null) {
            Near n = LineMath.near(h.points(), lat, lng);
            return n == null ? List.of() : List.of(proposal(h, null, Instant.now(), null, null, n, null));
        }
        return jdbc.query("""
                select e.id, e.captured_at, e.lat, e.lng, e.accuracy_m, coalesce(e.article_label, e.note, ''), (select m.id from site_media m join document_revision r on r.document_id = m.document_id and r.mime_type like 'image/%'
                         where m.entry_id = e.id order by m.created_at limit 1) as media
                  from site_entry e where e.org_id = ? and e.project_id = ? and e.kind = 'WORK' and e.status <> 'REFUSED' and e.lat is not null and not e.position_mocked and e.captured_at > now() - interval '7 days'
                   and not exists (select 1 from lin_seen s where s.entry_id = e.id and s.cancelled_at is null) order by e.captured_at desc limit 12
                """, (rs, i) -> {
            Near n = LineMath.near(h.points(), rs.getDouble(3), rs.getDouble(4));
            UUID media = rs.getObject(7, UUID.class);
            return n == null || media == null ? null : proposal(h, rs.getObject(1, UUID.class), rs.getTimestamp(2).toInstant(), "/api/site-days/photos/" + media, rs.getString(6), n, rs.getBigDecimal(5));
        }, me.getOrgId(), h.project()).stream().filter(p -> p != null && p.away() <= 200).toList();
    }

    private static Proposal proposal(Held h, UUID entry, Instant at, String photo, String note, Near n, BigDecimal accuracy) {
        return new Proposal(entry, at, photo, note, LineMath.round(n.pk()), Math.round(n.away()), accuracy, Lines.between(h.points(), n.pk()));
    }

    // ---- The real measure ----

    /**
     * LI6: the quantity that a person measured, on a part of the line. It is written as an entry of the site, « à vérifier », by the only door that exists: what is seen never becomes a quantity alone.
     */
    @Transactional
    public UUID measure(Authentication auth, AppUser me, UUID line, Measure m) {
        if (m == null || m.id() == null || m.fromPk() == null || m.toPk() == null) throw new BadRequestException("LINE_WHERE", "Dites de quel point à quel point.");
        if (m.quantity() == null || m.quantity().signum() <= 0) throw new BadRequestException("MEASURE_QUANTITY", "Écrivez la quantité mesurée.");
        if (m.articleId() == null) throw new BadRequestException("ARTICLE_REQUIRED", "Choisissez l'article du bordereau.");
        Held h = held(me, line);
        access.require(me, h.project(), PlaceAccess.SAY);
        if (!jdbc.queryForList("select 1 from lin_measure m join site_entry e on e.id = m.entry_id where m.entry_id = ? and m.org_id = ? and m.line_id = ? and e.author_id = ?", m.id(), me.getOrgId(), line, me.getId()).isEmpty()) return m.id();
        stretches.lock(line);
        Lines.Step step = step(lines.of(me, h.project(), line).getFirst(), m.step());
        Span span = span(h, m.fromPk(), m.toPk());
        double twice = LineMath.common(step.parts().stream().filter(p -> !p.state().equals("SEEN")).map(p -> new Span(p.from().doubleValue(), p.to().doubleValue())).toList(), span);
        if (twice >= 0.01) throw new BusinessRuleException("MEASURE_TWICE", Math.max(1, Math.round(twice)) + " m sont déjà mesurés entre ces deux points : un métrage ne se compte pas deux fois.");
        String unit = jdbc.queryForList("select min(unit) from bordereau_article where org_id = ? and project_id = ? and article_key = ? group by article_key", String.class, me.getOrgId(), h.project(), m.articleId().toString())
                .stream().findFirst().orElse(null);
        String note = "Mesuré sur « " + h.name() + " » : " + step.label() + ", de " + LineMath.pk(span.from()) + " à " + LineMath.pk(span.to()) + "." + (PlaceAccess.words(m.note(), 300) == null ? "" : " " + PlaceAccess.words(m.note(), 300));
        entries.create(auth, new NewEntry(m.id(), h.project(), "WORK", Instant.now(), null, note, null, null, m.quantity(), unit, null, null, m.articleId()), List.of());
        stretches.keep(me, h.project(), m.id(), new WorkStretches.Stretch(line, step.label(), LineMath.round(span.from()), LineMath.round(span.to())));
        return m.id();
    }

    // ---- Help ----

    private Held held(AppUser me, UUID line) {
        record Row(UUID project, String name, int version) {}
        Row r = jdbc.query("select project_id, name, version from lin_line where id = ? and org_id = ? and archived_at is null and hydra_sees_project(project_id, ?, 'SITE_DAY_READ')",
                (rs, i) -> new Row(rs.getObject(1, UUID.class), rs.getString(2), rs.getInt(3)), line, me.getOrgId(), me.getId()).stream().findFirst().orElseThrow(LineWork::gone);
        return new Held(r.project(), r.name(), r.version(), lines.points(me.getOrgId(), r.project()).getOrDefault(line, List.of()));
    }

    private static Lines.Step step(Lines.Line line, String label) {
        return line.steps().stream().filter(s -> s.label().equals(label)).findFirst().orElseThrow(() -> new BadRequestException("LINE_STEP", "Choisissez l'étape : tranchée, pose…"));
    }

    private static Span span(Held h, BigDecimal from, BigDecimal to) {
        double a = from.doubleValue(), b = to.doubleValue();
        if (a < h.from() - 0.01 || b > h.to() + 0.01) throw new BadRequestException("LINE_OUTSIDE", "Cet endroit n'est pas sur la ligne.");
        if (b - a < 0.01) throw new BadRequestException("LINE_BACKWARDS", "La fin doit être plus loin que le début. Pour un autre morceau, changez « depuis ».");
        return new Span(a, b);
    }

    private static ResourceNotFoundException gone() { return new ResourceNotFoundException("LINE_NOT_FOUND", "Cette ligne n'existe plus : rechargez la page."); }
}
