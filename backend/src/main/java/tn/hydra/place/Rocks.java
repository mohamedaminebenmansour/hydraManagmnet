package tn.hydra.place;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.audit.EventLogService;
import tn.hydra.common.PhotoProof;
import tn.hydra.exception.BadRequestException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.place.LineMath.Point;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * T398 (docs/modules/place/rocher.md RC1 to RC6): « le rocher commence ici », « le rocher finit ici », said at two moments, sometimes on two days. A mark is a place, never a quantity. When both are
 * said, the stretch is written by {@link LineWork} with its ground, like every other: it alone has metres. A beginning without an end has none, and stays open.
 */
@Service
public class Rocks {

    static final String BEGIN = "BEGIN", END = "END";

    /** A condition on the mark k: it stands, and its other side does not (not said, taken back, or refused by the office and not corrected: RC16). */
    static final String ALONE = " not hydra_entry_away(k.entry_id) and case k.side when 'END' then k.begin_id is null or exists (select 1 from lin_rock_mark b where b.id = k.begin_id and hydra_entry_away(b.entry_id))"
            + " else not exists (select 1 from lin_rock_mark x where x.begin_id = k.id and x.cancelled_at is null and not hydra_entry_away(x.entry_id)) end";

    /** side: BEGIN or END. names: the beginning that this end closes, when the phone knows it. found: the phone found the place on the line, the person confirmed it. */
    record Say(UUID entry, UUID site, UUID line, String side, BigDecimal pk, Instant at, UUID names, boolean found, BigDecimal accuracy) {}

    /** What the phone keeps: a rock begun and not ended, for all the persons of the chantier. day, not a duration: the page of the phone changes only when something is said. */
    public record Open(UUID id, UUID lineId, BigDecimal pk, String where, LocalDate day, String who) {}

    /** state: OPEN (begun, not ended) or ALONE (an end that finds no beginning, or several). */
    public record Mark(UUID id, UUID lineId, String line, String state, BigDecimal pk, String where, Instant at, String who, String photo, String proof, boolean mine) {}

    private record Row(UUID id, UUID line, String side, BigDecimal pk, Instant at, UUID begin, UUID seen, UUID names, UUID entry, UUID by) {}

    private final JdbcTemplate jdbc;
    private final PlaceAccess access;
    private final Lines lines;
    private final LineWork work;
    private final EventLogService audit;

    public Rocks(JdbcTemplate jdbc, PlaceAccess access, Lines lines, LineWork work, EventLogService audit) {
        this.jdbc = jdbc;
        this.access = access;
        this.lines = lines;
        this.work = work;
        this.audit = audit;
    }

    /** « Conduite 1 — Le rocher commence entre P4 et P5, à 12 m de P4 ». Refused here when the place is not on the line, before anything is written. */
    static String words(Lines.Line line, String side, BigDecimal pk) {
        if (!side.equals(BEGIN) && !side.equals(END)) throw new BadRequestException("ROCK_SIDE", "Dites si le rocher commence ou finit.");
        if (pk == null || pk.compareTo(line.from()) < 0 || pk.compareTo(line.to()) > 0) throw new BadRequestException("LINE_OUTSIDE", "Cet endroit n'est pas sur la ligne.");
        step(line);
        return line.name() + " — Le rocher " + (side.equals(BEGIN) ? "commence " : "finit ") + spot(line.points(), pk.doubleValue());
    }

    /** « à P4 », « entre P4 et P5, à 12 m de P4 ». */
    static String spot(List<Point> points, double pk) {
        Point before = points.stream().filter(p -> p.pk() <= pk + 0.5).reduce((a, b) -> b).orElse(null), after = points.stream().filter(p -> p.pk() > pk + 0.5).findFirst().orElse(null);
        long metres = before == null ? 0 : Math.round(pk - before.pk());
        if (before == null) return LineMath.pk(pk);
        if (metres < 1) return "à " + before.label();
        return (after == null ? "après " + before.label() : "entre " + before.label() + " et " + after.label()) + ", à " + metres + " m de " + before.label();
    }

    /** The step that opens the ground: the rock is seen there. */
    private static Lines.Step step(Lines.Line line) {
        return line.steps().stream().filter(Lines.Step::asksGround).findFirst().orElseThrow(() -> new BadRequestException("ROCK_STEP", "Aucune étape de tranchée sur cette ligne : ajoutez-la dans la liste des étapes."));
    }

    /** The entry is already written. corrects: the mark that this one replaces. */
    void say(Authentication auth, AppUser me, Say s, UUID corrects) {
        jdbc.queryForList("select 1 from lin_line where id = ? and org_id = ? for update", s.line(), me.getOrgId());                       // two phones at once: one after the other
        Row old = corrects == null ? null : row(me, corrects), partner = old == null ? null : old.side().equals(END) ? row(me, old.begin()) : endOf(me, old.id());
        if (old != null) remove(me, old);
        jdbc.update("insert into lin_rock_mark (id, org_id, project_id, line_id, side, pk, marked_at, entry_id, found, accuracy_m, names, created_by) values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)", s.entry(), me.getOrgId(), s.site(), s.line(), s.side(),
                LineMath.round(s.pk().doubleValue()), Timestamp.from(s.at()), s.entry(), s.found(), s.found() ? s.accuracy() : null, s.side().equals(END) ? s.names() : null, me.getId());
        audit.log("ROCK_MARKED", "lin_rock_mark", s.entry(), "{\"side\":\"" + s.side() + "\"}");
        Row mine = row(me, s.entry());
        boolean same = partner != null && old.side().equals(s.side()) && partner.line().equals(s.line());                                 // the other side of what is corrected stays its other side
        Row other = same ? partner : s.side().equals(END) ? beginOf(me, mine) : endFor(me, mine);
        if (other != null) close(auth, me, s.side().equals(BEGIN) ? mine : other, s.side().equals(BEGIN) ? other : mine);
    }

    /** From one mark to the other, whatever the direction of the work. */
    private void close(Authentication auth, AppUser me, Row begin, Row end) {
        BigDecimal from = begin.pk().min(end.pk()), to = begin.pk().max(end.pk());
        if (to.subtract(from).doubleValue() < 0.01) throw new BadRequestException("ROCK_SAME_PLACE", "Le rocher finit là où il commence : dites un autre endroit.");
        letGo(me, begin.id(), end.id());
        UUID site = jdbc.queryForObject("select project_id from lin_rock_mark where id = ?", UUID.class, end.id()), seen = UUID.randomUUID();
        Lines.Step step = step(lines.of(me, site, end.line()).getFirst());
        LocalDate day = LocalDate.ofInstant(end.at(), PlaceAccess.TUNIS), today = PlaceAccess.today();
        work.seen(auth, me, end.line(), new LineWork.Seen(seen, step.label(), from, to, day.isAfter(today) ? today : day, end.entry(), null, null, null, false, null, List.of(new Grounds.Ground(Grounds.ROCK, from, to))), null, PhoneWork.UNSAID);
        jdbc.update("update lin_rock_mark set begin_id = ?, seen_id = ? where id = ? and org_id = ?", begin.id(), seen, end.id(), me.getOrgId());
    }

    /** The one it names; else the only one open and said before. Several: HYDRA does not choose. */
    private Row beginOf(AppUser me, Row end) {
        List<Row> open = rows(me, "k.line_id = ? and k.side = 'BEGIN' and" + ALONE, end.line());
        if (end.names() != null) return open.stream().filter(b -> b.id().equals(end.names())).findFirst().orElse(null);
        List<Row> before = open.stream().filter(b -> !b.at().isAfter(end.at())).toList();
        return before.size() == 1 ? before.getFirst() : null;
    }

    /** An end that came first: it names this beginning, or it is the only one that names none. */
    private Row endFor(AppUser me, Row begin) {
        List<Row> alone = rows(me, "k.line_id = ? and k.side = 'END' and" + ALONE, begin.line());
        Row named = alone.stream().filter(e -> begin.id().equals(e.names())).findFirst().orElse(null);
        List<Row> after = alone.stream().filter(e -> e.names() == null && !e.at().isBefore(begin.at())).toList();
        return named != null ? named : after.size() == 1 ? after.getFirst() : null;
    }

    private Row endOf(AppUser me, UUID begin) { return rows(me, "k.begin_id = ?", begin).stream().findFirst().orElse(null); }

    private Row row(AppUser me, UUID id) { return id == null ? null : rows(me, "k.id = ?", id).stream().findFirst().orElse(null); }

    private List<Row> rows(AppUser me, String which, UUID id) {
        return jdbc.query("select k.id, k.line_id, k.side, k.pk, k.marked_at, k.begin_id, k.seen_id, case when hydra_entry_away(k.names) then null else k.names end, k.entry_id, k.created_by from lin_rock_mark k where k.org_id = ? and k.cancelled_at is null and (k.id = ? or not exists (select 1 from site_entry e where e.id = k.entry_id and e.status = 'REFUSED')) and " + which + " order by k.marked_at",
                (rs, i) -> new Row(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getBigDecimal(4), rs.getTimestamp(5).toInstant(), rs.getObject(6, UUID.class), rs.getObject(7, UUID.class), rs.getObject(8, UUID.class),
                        rs.getObject(9, UUID.class), rs.getObject(10, UUID.class)), me.getOrgId(), id, id);
    }

    /** RC16: an end that held a beginning, one of the two was refused, and another mark takes its place. */
    private void letGo(AppUser me, UUID begin, UUID end) {
        String held = " where org_id = ? and (begin_id = ? or id = ?) and begin_id is not null and cancelled_at is null";
        jdbc.queryForList("select seen_id from lin_rock_mark" + held, UUID.class, me.getOrgId(), begin, end).stream().filter(java.util.Objects::nonNull).forEach(seen -> work.takeBack(me, seen));
        jdbc.update("update lin_rock_mark set begin_id = null, seen_id = null" + held, me.getOrgId(), begin, end);
    }

    /** Its metres go with it; the other side stays, open or alone. */
    private void remove(AppUser me, Row mark) {
        Row end = mark.side().equals(END) ? mark : endOf(me, mark.id());
        if (end != null && end.seen() != null) work.takeBack(me, end.seen());
        if (end != null && !end.id().equals(mark.id())) jdbc.update("update lin_rock_mark set begin_id = null, seen_id = null, names = null where id = ? and org_id = ?", end.id(), me.getOrgId());
        jdbc.update("update lin_rock_mark set cancelled_by = ?, cancelled_at = now() where id = ? and org_id = ? and cancelled_at is null", me.getId(), mark.id(), me.getOrgId());
    }

    /** A mark corrected into something else: it is no longer there. */
    void replace(AppUser me, UUID entry) {
        Row old = row(me, entry);
        if (old != null) remove(me, old);
    }

    /** By who said it, or by who checks the chantier. Kept, crossed out. */
    @Transactional
    public void cancel(AppUser me, UUID id) {
        UUID site = jdbc.queryForList("select project_id from lin_rock_mark where id = ? and org_id = ? and cancelled_at is null and hydra_sees_project(project_id, ?, 'SITE_DAY_READ')", UUID.class, id, me.getOrgId(), me.getId()).stream().findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("ROCK_NOT_FOUND", "Ce rocher n'est plus là : rechargez la page."));
        Row mark = row(me, id);
        if (!mark.by().equals(me.getId()) && !access.may(me, site, PlaceAccess.PLAN)) throw new AccessDeniedException("Taken back by who said it, or by who checks the chantier");
        remove(me, mark);
        audit.log("ROCK_MARK_REMOVED", "lin_rock_mark", id, "{}");
    }

    /** The chantier is already checked. Begun and not ended, then the ends without a beginning. */
    List<Mark> marks(AppUser me, UUID site) {
        Map<UUID, List<Point>> points = lines.points(me.getOrgId(), site);
        return jdbc.query("""
                select k.id, k.line_id, l.name, k.side, k.pk, k.marked_at, coalesce(u.full_name, u.email), m.id, k.created_by = ?,""" + PhotoProof.entry("e", "m") + """
                  from lin_rock_mark k join lin_line l on l.id = k.line_id and l.archived_at is null join app_user u on u.id = k.created_by join site_entry e on e.id = k.entry_id
                  left join lateral (select x.id, x.imported, x.created_at from site_media x join document_revision r on r.document_id = x.document_id and r.mime_type like 'image/%' where x.entry_id = e.id order by x.created_at limit 1) m on true
                 where k.org_id = ? and k.project_id = ? and k.cancelled_at is null and """ + ALONE + """
                 order by k.side, k.marked_at
                """, (rs, i) -> {
            UUID line = rs.getObject(2, UUID.class), media = rs.getObject(8, UUID.class);
            return new Mark(rs.getObject(1, UUID.class), line, rs.getString(3), rs.getString(4).equals(BEGIN) ? "OPEN" : "ALONE", rs.getBigDecimal(5), spot(points.getOrDefault(line, List.of()), rs.getDouble(5)), rs.getTimestamp(6).toInstant(),
                    rs.getString(7), media == null ? null : "/api/site-days/photos/" + media, media == null ? null : PhotoProof.of(rs), rs.getBoolean(9));
        }, me.getId(), me.getOrgId(), site);
    }

    List<Open> open(AppUser me, UUID site) {
        return marks(me, site).stream().filter(m -> m.state().equals("OPEN")).map(m -> new Open(m.id(), m.lineId(), m.pk(), m.where(), LocalDate.ofInstant(m.at(), PlaceAccess.TUNIS), m.who())).toList();
    }
}
