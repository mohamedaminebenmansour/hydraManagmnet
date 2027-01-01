package tn.hydra.place;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import tn.hydra.audit.EventLogService;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.common.PhotoProof;
import tn.hydra.exception.BadRequestException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.guard.CompanyLists.Nature;
import tn.hydra.guard.Control;
import tn.hydra.guard.ControlGate;
import tn.hydra.guard.ControlGate.Found;
import tn.hydra.place.LineMath.Point;
import tn.hydra.place.LineMath.Span;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * T399, T400 (docs/modules/place/rocher.md RC8 to RC16): the rock of a chantier piece by piece, each in one state. The site says, the office measures, the agent of the client accepts or refuses: three
 * persons, never mixed. The same metres are in one piece only. The page, the map, the profile and the printed page read this list. No amount.
 */
@Service
public class RockPieces {

    static final String SAID = "SAID", MEASURED = "MEASURED", ACCEPTED = "ACCEPTED", REFUSED = "REFUSED";

    /** what: « Début », « Fin » or null. proof: the sentence of the photo. */
    public record Photo(String url, String what, String proof) {}

    /**
     * id: of this piece as it is now; it changes when the piece does. seenId: what to answer or to take back when it is measured. said: the metres that the site had said there, null when nobody had.
     * covered: the pipe or the backfill is said over it, and the client has not signed. why: the reason written when it was covered.
     */
    public record Piece(String id, UUID seenId, UUID lineId, String line, String state, BigDecimal from, BigDecimal to, BigDecimal metres, String where, BigDecimal said, String saidBy, LocalDate saidOn, String measuredBy, LocalDate measuredOn,
                        String agent, LocalDate answeredOn, String reason, String paper, boolean covered, String why, List<Photo> photos) {}

    /** piece: the one that this measure answers; null = rock that nobody had said. day null = today. */
    public record Measure(UUID id, UUID lineId, String piece, BigDecimal from, BigDecimal to, LocalDate day) {}

    /** ids: the measured pieces of the page that came back signed. agent: who answered for the client. self: why the same person measured and writes the answer, when the company asks it (RP4). */
    public record Answer(UUID projectId, List<UUID> ids, Boolean accepted, String agent, String reason, String self) {}

    /** One piece before its names and its photos. */
    record Cut(Row row, Span span) {}

    record Row(UUID site, UUID line, UUID seen, String step, Grounds.Ground ground, boolean measured, Span over, Boolean accepted, LocalDate day, String who, String agent, LocalDate answeredOn, String reason, UUID paper) {
        String state() { return !measured ? SAID : accepted == null ? MEASURED : accepted ? ACCEPTED : REFUSED; }
        /** What this row speaks about: its metres, and those that it answers. */
        Span about() { return over == null ? span() : new Span(Math.min(over.from(), span().from()), Math.max(over.to(), span().to())); }
        Span span() { return new Span(ground.from().doubleValue(), ground.to().doubleValue()); }
    }

    private final JdbcTemplate jdbc;
    private final PlaceAccess access;
    private final Lines lines;
    private final PlacePhotos photos;
    private final EventLogService audit;
    private final ControlGate gate;

    public RockPieces(JdbcTemplate jdbc, PlaceAccess access, Lines lines, PlacePhotos photos, EventLogService audit, ControlGate gate) {
        this.gate = gate;
        this.jdbc = jdbc;
        this.access = access;
        this.lines = lines;
        this.photos = photos;
        this.audit = audit;
    }

    // ---- Read ----

    /** In the order in which each word goes over the one before (RC5, RC9): the day, then what was marked at its two ends, then what was measured. site null: all the chantiers of the company. */
    List<Row> rows(UUID org, UUID site) {
        return jdbc.query("""
                select s.project_id, s.line_id, s.id, s.step, g.kind, g.from_pk, g.to_pk, g.measured, g.over_from, g.over_to, g.accepted, s.seen_on, coalesce(u.full_name, u.email), g.agent, (g.answered_at at time zone 'Africa/Tunis')::date, g.reason, g.paper_id
                  from lin_ground g join lin_seen s on s.id = g.seen_id join lin_line l on l.id = s.line_id and l.archived_at is null join app_user u on u.id = s.created_by
                 where g.org_id = ? and (?::uuid is null or s.project_id = ?) and s.cancelled_at is null and s.id not in (select hydra_seen_away(?)) and g.kind <> 'SAND' order by g.measured,""" + Grounds.MARKED_LAST + ", s.seen_on, s.created_at, s.id, g.from_pk",
                (rs, i) -> new Row(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getObject(3, UUID.class), rs.getString(4), new Grounds.Ground(rs.getString(5), rs.getBigDecimal(6), rs.getBigDecimal(7)), rs.getBoolean(8),
                        rs.getObject(9) == null ? null : new Span(rs.getDouble(9), rs.getDouble(10)), (Boolean) rs.getObject(11), rs.getDate(12).toLocalDate(), rs.getString(13), rs.getString(14),
                        rs.getDate(15) == null ? null : rs.getDate(15).toLocalDate(), rs.getString(16), rs.getObject(17, UUID.class)), org, site, site, org);
    }

    /** The rock of one line, from its start: the last word wins, so no metre is in two pieces. */
    static List<Cut> cuts(List<Row> ofOneLine) {
        List<Cut> out = new ArrayList<>();
        for (Row r : ofOneLine) {
            List<Cut> left = new ArrayList<>();
            for (Cut c : out) {
                List<Span> away = r.over() == null || c.row().measured() ? List.of(r.span()) : List.of(r.span(), r.over());
                LineMath.minus(c.span(), away).forEach(s -> left.add(new Cut(c.row(), s)));
            }
            if (r.ground().kind().equals(Grounds.ROCK)) left.add(new Cut(r, r.span()));
            out = left;
        }
        out.sort(Comparator.comparingDouble(c -> c.span().from()));
        List<Cut> joined = new ArrayList<>();                                          // the fifths of one day that touch are one piece
        for (Cut c : out) {
            Cut last = joined.isEmpty() ? null : joined.getLast();
            if (last != null && last.row().seen().equals(c.row().seen()) && c.span().from() - last.span().to() < 0.01) joined.set(joined.size() - 1, new Cut(last.row(), new Span(last.span().from(), c.span().to())));
            else joined.add(c);
        }
        return joined;
    }

    /** What the site said and nobody measured, on one line: before the pipe hides it (RC14). */
    List<Span> toMeasure(UUID org, UUID site, UUID line) {
        return cuts(rows(org, site).stream().filter(r -> r.line().equals(line)).toList()).stream().filter(c -> !c.row().measured()).map(Cut::span).toList();
    }

    /** The chantier is already checked. drawn: its lines, already read. */
    List<Piece> of(AppUser me, UUID site, List<Lines.Line> drawn) {
        List<Row> rows = rows(me.getOrgId(), site);
        if (rows.stream().noneMatch(r -> r.ground().kind().equals(Grounds.ROCK))) return List.of();
        Map<UUID, List<Photo>> shown = photos(me, site);
        Map<UUID, List<Row>> byLine = rows.stream().collect(Collectors.groupingBy(Row::line));
        return drawn.stream().flatMap(l -> cuts(byLine.getOrDefault(l.id(), List.of())).stream().map(c -> piece(l, c, byLine.get(l.id()), shown))).toList();
    }

    private static Piece piece(Lines.Line l, Cut c, List<Row> all, Map<UUID, List<Photo>> shown) {
        Row r = c.row();
        Span about = r.measured() ? r.about() : c.span();
        List<Row> said = all.stream().filter(x -> !x.measured() && x.ground().kind().equals(Grounds.ROCK) && common(x.span(), about) >= 0.01).toList();
        String who = said.stream().map(Row::who).distinct().collect(Collectors.joining(", "));
        double metres = LineMath.length(said.stream().map(x -> new Span(Math.max(x.span().from(), about.from()), Math.min(x.span().to(), about.to()))).toList());
        List<Photo> seen = new ArrayList<>(shown.getOrDefault(r.measured() ? r.seen() : null, List.of()));
        said.stream().map(Row::seen).distinct().forEach(id -> seen.addAll(shown.getOrDefault(id, List.of())));
        List<Lines.Part> over = r.state().equals(ACCEPTED) ? List.of() : over(l, c.span());
        return new Piece(r.seen() + ":" + LineMath.round(c.span().from()).toPlainString(), r.measured() ? r.seen() : null, l.id(), l.name(), r.state(), LineMath.round(c.span().from()), LineMath.round(c.span().to()), LineMath.round(c.span().to() - c.span().from()),
                Lines.stretch(l.points(), c.span().from(), c.span().to()), said.isEmpty() ? null : LineMath.round(metres), who.isEmpty() ? null : who, said.stream().map(Row::day).max(LocalDate::compareTo).orElse(null),
                r.measured() ? r.who() : null, r.measured() ? r.day() : null, r.agent(), r.answeredOn(), r.reason(), PlacePhotos.url(r.paper()), !over.isEmpty(), over.stream().map(Lines.Part::why).filter(java.util.Objects::nonNull).findFirst().orElse(null),
                seen.stream().limit(8).toList());
    }

    /** The work said after the trench on these metres: the pipe, the backfill. A test hides nothing. */
    private static List<Lines.Part> over(Lines.Line l, Span rock) {
        return l.steps().stream().filter(s -> hides(l, s)).flatMap(s -> s.parts().stream()).filter(p -> common(new Span(p.from().doubleValue(), p.to().doubleValue()), rock) >= 0.01).toList();
    }

    /** After the step that opens the ground, and not a test. */
    static boolean hides(Lines.Line l, Lines.Step step) {
        int dug = -1;
        for (int i = 0; i < l.steps().size(); i++) if (l.steps().get(i).asksGround()) { dug = i; break; }
        return dug >= 0 && !step.asksGround() && step.nature() != Nature.PROOF && l.steps().indexOf(step) > dug;
    }

    private static double common(Span a, Span b) { return Math.min(a.to(), b.to()) - Math.max(a.from(), b.from()); }

    /** By what was said of the line: its own photo, the one of its entry, and the one of the beginning when the rock was marked at its two ends. */
    private Map<UUID, List<Photo>> photos(AppUser me, UUID site) {
        record Shown(UUID seen, Photo photo) {}
        return jdbc.query("""
                select x.seen_id, s.document_id, m.id, x.what,""" + PhotoProof.columns("e", "s.document_id is not null and x.what is distinct from 'Début'", "coalesce(m.created_at, s.created_at)") + """
                  from (select s.id as seen_id, s.entry_id, case when k.id is null then null else 'Fin' end as what from lin_seen s left join lin_rock_mark k on k.seen_id = s.id and k.cancelled_at is null where s.org_id = ? and s.project_id = ?
                        union all select k.seen_id, b.entry_id, 'Début' from lin_rock_mark k join lin_rock_mark b on b.id = k.begin_id where k.org_id = ? and k.project_id = ? and k.seen_id is not null and k.cancelled_at is null) x
                  join lin_seen s on s.id = x.seen_id and s.cancelled_at is null left join site_entry e on e.id = x.entry_id
                  left join lateral (select y.id, y.created_at from site_media y join document_revision r on r.document_id = y.document_id and r.mime_type like 'image/%' where y.entry_id = e.id order by y.created_at limit 3) m on true
                 where (m.id is not null or s.document_id is not null) and exists (select 1 from lin_ground g where g.seen_id = s.id and g.kind = 'ROCK') order by x.what is distinct from 'Début', m.created_at
                """, (rs, i) -> new Shown(rs.getObject(1, UUID.class), new Photo(PlacePhotos.url(rs.getObject(2, UUID.class), rs.getObject(3, UUID.class)), rs.getString(4), PhotoProof.of(rs))),
                me.getOrgId(), site, me.getOrgId(), site).stream().collect(Collectors.groupingBy(Shown::seen, Collectors.mapping(Shown::photo, Collectors.toList())));
    }

    // ---- Write ----

    /** RC9: the office measures between two places of the plan. The metres go under « Tranchée » like every ground; what the site said stays, and is no longer counted there. */
    @Transactional
    public void measure(AppUser me, Measure m) {
        if (m == null || m.id() == null || m.lineId() == null || m.from() == null || m.to() == null) throw new BadRequestException("LINE_WHERE", "Dites où le rocher commence et où il finit.");
        UUID site = jdbc.queryForList("select project_id from lin_line where id = ? and org_id = ? and archived_at is null and hydra_sees_project(project_id, ?, 'SITE_DAY_READ') for update", UUID.class, m.lineId(), me.getOrgId(), me.getId())
                .stream().findFirst().orElseThrow(() -> new ResourceNotFoundException("LINE_NOT_FOUND", "Cette ligne n'existe plus : rechargez la page."));
        access.require(me, site, PlaceAccess.PLAN);
        if (!jdbc.queryForList("select 1 from lin_seen where id = ? and line_id = ? and created_by = ?", m.id(), m.lineId(), me.getId()).isEmpty()) return;                        // sent twice
        Lines.Line line = lines.of(me, site, m.lineId()).getFirst();
        Span span = new Span(m.from().doubleValue(), m.to().doubleValue());
        if (span.from() < line.from().doubleValue() - 0.01 || span.to() > line.to().doubleValue() + 0.01) throw new BadRequestException("LINE_OUTSIDE", "Cet endroit n'est pas sur la ligne.");
        if (span.to() - span.from() < 0.01) throw new BadRequestException("LINE_BACKWARDS", "Le rocher finit après son début, dans le sens de la ligne.");
        List<Cut> now = cuts(rows(me.getOrgId(), site).stream().filter(r -> r.line().equals(m.lineId())).toList());
        Cut answers = m.piece() == null ? null : now.stream().filter(c -> m.piece().equals(c.row().seen() + ":" + LineMath.round(c.span().from()).toPlainString())).findFirst()
                .orElseThrow(() -> new BusinessRuleException("ROCK_CHANGED", "Ce rocher vient de changer : rechargez la page."));
        if (answers != null && answers.row().measured()) RockDue.free(jdbc, me.getOrgId(), answers.row().seen());
        if (answers != null && answers.row().state().equals(ACCEPTED)) throw signed();
        for (Cut c : now) {
            if (c.row().measured() && c != answers && common(c.span(), span) >= 0.01) throw new BusinessRuleException("ROCK_TWICE", "Du rocher est déjà mesuré ici, " + Lines.stretch(line.points(), c.span().from(), c.span().to()) + " : il ne se compte pas deux fois.");
        }
        Span over = answers == null ? null : answers.row().measured() ? answers.row().over() : answers.span();
        if (answers != null && answers.row().measured()) takeBack(me, answers.row().seen());
        String step = line.steps().stream().filter(Lines.Step::asksGround).findFirst().map(Lines.Step::label).orElseThrow(() -> new BadRequestException("ROCK_STEP", "Aucune étape de tranchée sur cette ligne : ajoutez-la dans la liste des étapes."));
        try {
            jdbc.update("insert into lin_seen (id, org_id, project_id, line_id, step, from_pk, to_pk, seen_on, created_by) values (?, ?, ?, ?, ?, ?, ?, ?, ?)", m.id(), me.getOrgId(), site, m.lineId(), step, LineMath.round(span.from()), LineMath.round(span.to()),
                    Date.valueOf(PlaceAccess.day(m.day())), me.getId());
        } catch (DuplicateKeyException e) {
            throw new BusinessRuleException("ROCK_CHANGED", "Ce rocher vient de changer : rechargez la page.");
        }
        jdbc.update("insert into lin_ground (org_id, seen_id, kind, from_pk, to_pk, measured, over_from, over_to) values (?, ?, 'ROCK', ?, ?, true, ?, ?)", me.getOrgId(), m.id(), LineMath.round(span.from()), LineMath.round(span.to()),
                over == null ? null : LineMath.round(over.from()), over == null ? null : LineMath.round(over.to()));
        audit.log("ROCK_MEASURED", "lin_ground", m.id(), "{}");
    }

    private void takeBack(AppUser me, UUID seen) { jdbc.update("update lin_seen set cancelled_at = now(), cancelled_by = ? where id = ? and org_id = ? and cancelled_at is null", me.getId(), seen, me.getOrgId()); }

    static BusinessRuleException signed() { return new BusinessRuleException("ROCK_SIGNED", "Le client a accepté ce rocher : il ne change plus. Écrivez d'abord sa nouvelle réponse."); }

    /** RP4: who measured and who writes the answer are two. The gérant may, as for his own entries (T350). */
    private List<Found> own(AppUser me, List<UUID> ids) {
        if (Boolean.TRUE.equals(me.getIsOwner()) || ids.stream().allMatch(id -> jdbc.queryForList("select 1 from lin_seen where id = ? and org_id = ? and created_by = ?", id, me.getOrgId(), me.getId()).isEmpty())) return List.of();
        return List.of(new Found(Control.ROCK_SELF, null, "Vous avez mesuré ce rocher : une autre personne écrit la réponse du client, ou le gérant."));
    }

    /** RC10: what the agent of the client wrote on the page. The same page answers several pieces. paper: its photo, signed. */
    @Transactional
    public void answer(Authentication auth, AppUser me, Answer a, MultipartFile paper) {
        if (a == null || a.projectId() == null || a.ids() == null || a.ids().isEmpty() || a.ids().size() > 200 || a.accepted() == null) throw new BadRequestException("ROCK_ANSWER", "Choisissez le rocher, puis « accepté » ou « refusé ».");
        access.require(me, a.projectId(), PlaceAccess.PLAN);
        String agent = PlaceAccess.words(a.agent(), 120), reason = PlaceAccess.words(a.reason(), 300);
        if (agent == null) throw new BadRequestException("ROCK_AGENT", "Écrivez le nom de la personne qui a signé pour le client.");
        if (!a.accepted() && reason == null) throw new BadRequestException("ROCK_REASON", "Écrivez pourquoi le client refuse.");
        List<UUID> known = a.ids().stream().distinct().filter(id -> !jdbc.queryForList("select 1 from lin_ground g join lin_seen s on s.id = g.seen_id where g.seen_id = ? and g.org_id = ? and g.measured and s.project_id = ? and s.cancelled_at is null for update of g",
                id, me.getOrgId(), a.projectId()).isEmpty()).toList();
        if (known.size() != a.ids().stream().distinct().count()) throw new ResourceNotFoundException("ROCK_NOT_FOUND", "Ce rocher n'est plus là : rechargez la page.");
        known.forEach(id -> RockDue.free(jdbc, me.getOrgId(), id));
        gate.pass(me, "lin_ground", known.getFirst(), a.projectId(), own(me, known), a.self());
        UUID document = photos.keep(auth, a.projectId(), "Rocher, constat signé par " + agent, paper);
        for (UUID id : known) {
            jdbc.update("update lin_ground set accepted = ?, agent = ?, reason = ?, paper_id = coalesce(?, paper_id), answered_by = ?, answered_at = now() where seen_id = ? and org_id = ? and measured", a.accepted(), agent, reason, document, me.getId(), id, me.getOrgId());
            audit.log("ROCK_ANSWERED", "lin_ground", id, "{\"accepted\":" + a.accepted() + "}");
        }
    }
}
