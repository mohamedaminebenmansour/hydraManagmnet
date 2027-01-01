package tn.hydra.place;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.common.PhotoProof;
import tn.hydra.exception.BadRequestException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.place.LineMath.Near;
import tn.hydra.place.LineMath.Point;
import tn.hydra.ticket.TicketProblems;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/** T273 (docs/modules/place/problemes.md PB11): all that happened on these metres of a line, from the first plan to the measure. It asks the tables that exist; it keeps nothing. No amount. */
@Service
public class PlaceStory {

    /** kind: SEEN, DEDUCED, MEASURE, PHOTO, PROBLEM, SOLVED, SPECIAL, READY. dayOnly: the hour is not known. link: the page of the thing. accuracy: metres, said by the phone. */
    public record Event(String kind, Instant at, boolean dayOnly, String title, String detail, String where, String who, String photo, String link, BigDecimal accuracy, String proof) {

        Event(String kind, Instant at, boolean dayOnly, String title, String detail, String where, String who, String photo, String link) { this(kind, at, dayOnly, title, detail, where, who, photo, link, null, null); }
    }

    /** left: older ones that are not sent. */
    public record Story(String line, String where, List<Event> events, int left) {}

    static final int MOST = 100;
    /** A photo is of this place when its position is this near to the line. */
    private static final int BESIDE = 40;

    private record Held(UUID project, String name) {}

    private final JdbcTemplate jdbc;
    private final PlaceAccess access;
    private final Lines lines;
    private final TicketProblems problems;

    public PlaceStory(JdbcTemplate jdbc, PlaceAccess access, Lines lines, TicketProblems problems) {
        this.jdbc = jdbc;
        this.access = access;
        this.lines = lines;
        this.problems = problems;
    }

    @Transactional(readOnly = true)
    public Story of(AppUser me, UUID line, BigDecimal from, BigDecimal to) {
        Held h = jdbc.query("select project_id, name from lin_line where id = ? and org_id = ? and archived_at is null", (rs, i) -> new Held(rs.getObject(1, UUID.class), rs.getString(2)), line, me.getOrgId()).stream().findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("LINE_NOT_FOUND", "Cette ligne n'existe plus : rechargez la page."));
        access.site(me, h.project());
        if (from == null || to == null || to.compareTo(from) < 0) throw new BadRequestException("LINE_WHERE", "Dites de quel point à quel point.");
        List<Point> points = lines.points(me.getOrgId(), h.project()).getOrDefault(line, List.of());
        List<Event> all = new ArrayList<>(steps(me, line, from, to, points));
        all.addAll(measures(me, line, from, to, points));
        all.addAll(specials(me, line, from, to, points));
        all.addAll(photos(me, h.project(), from, to, points));
        if (access.may(me, h.project(), "TICKET_READ")) all.addAll(problems(me, line, from, to, points));
        all.sort(Comparator.comparing(Event::at).reversed());
        return new Story(h.name(), Lines.stretch(points, from.doubleValue(), to.doubleValue()), all.stream().limit(MOST).toList(), Math.max(0, all.size() - MOST));
    }

    /** T277: the same for a piece of a structure: its steps, its problems, its difficult places. */
    @Transactional(readOnly = true)
    public Story ofPiece(AppUser me, UUID piece) {
        record Row(UUID project, String structure, String label) {}
        Row h = jdbc.query("select p.project_id, o.name, i.label from pce_piece i join pce_plan p on p.id = i.plan_id join ouvrage o on o.id = p.ouvrage_id where i.id = ? and i.org_id = ?",
                (rs, i) -> new Row(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3)), piece, me.getOrgId()).stream().findFirst().orElseThrow(() -> new ResourceNotFoundException("PIECE_NOT_FOUND", "Ce morceau n'existe plus : rechargez la page."));
        access.site(me, h.project());
        List<Event> all = new ArrayList<>(jdbc.query("""
                select s.step, s.done_on, s.created_at, s.why, coalesce(u.full_name, u.email), s.document_id, s.entry_id, m.id,""" + PhotoProof.columns("e", "s.document_id is not null", "coalesce(m.created_at, s.created_at)") + """
                  from pce_step s join app_user u on u.id = s.created_by left join site_entry e on e.id = s.entry_id
                  left join lateral (select x.id, x.created_at from site_media x join document_revision r on r.document_id = x.document_id and r.mime_type like 'image/%' where x.entry_id = e.id order by x.created_at limit 1) m on true
                 where s.org_id = ? and s.piece_id = ? and s.cancelled_at is null and s.id not in (select hydra_step_away(?))
                """, (rs, i) -> {
            boolean same = Lines.day(rs.getTimestamp(3)).equals(rs.getDate(2).toLocalDate());
            String word = Pieces.word(rs.getString(1)), entry = rs.getString(7), photo = PlacePhotos.url(rs.getObject(6, UUID.class), rs.getObject(8, UUID.class));
            return new Event("SEEN", same ? rs.getTimestamp(3).toInstant() : rs.getDate(2).toLocalDate().atTime(12, 0).atZone(PlaceAccess.TUNIS).toInstant(), !same, Character.toUpperCase(word.charAt(0)) + word.substring(1), rs.getString(4), h.label(),
                    rs.getString(5), photo, entry == null ? null : "/terrain/" + entry, null, photo == null ? null : PhotoProof.of(rs));
        }, me.getOrgId(), piece, me.getOrgId()));
        all.addAll(jdbc.query("select s.kind, s.created_at, s.note, coalesce(u.full_name, u.email) from lin_special s join app_user u on u.id = s.created_by where s.org_id = ? and s.piece_id = ? and s.archived_at is null",
                (rs, i) -> new Event("SPECIAL", rs.getTimestamp(2).toInstant(), false, rs.getString(1), rs.getString(3), h.label(), rs.getString(4), null, null, null, null), me.getOrgId(), piece));
        all.addAll(jdbc.query("select n.label, n.ready_at, s.kind, coalesce(u.full_name, u.email) from lin_special_need n join lin_special s on s.id = n.special_id join app_user u on u.id = n.ready_by where n.org_id = ? and s.piece_id = ? and s.archived_at is null and n.ready_at is not null",
                (rs, i) -> new Event("READY", rs.getTimestamp(2).toInstant(), false, rs.getString(1), rs.getString(3), h.label(), rs.getString(4), null, null, null, null), me.getOrgId(), piece));
        if (access.may(me, h.project(), "TICKET_READ")) problems.onPiece(me, piece).forEach(t -> tell(all, t, h.label()));
        all.sort(Comparator.comparing(Event::at).reversed());
        return new Story(h.structure(), h.label(), all.stream().limit(MOST).toList(), Math.max(0, all.size() - MOST));
    }

    private List<Event> steps(AppUser me, UUID line, BigDecimal from, BigDecimal to, List<Point> points) {
        return jdbc.query("""
                select s.step, s.seen_on, s.created_at, s.from_pk, s.to_pk, coalesce(u.full_name, u.email), s.document_id, s.accuracy_m, s.why, s.implied_by is not null, s.entry_id, m.id,""" + PhotoProof.columns("e", "s.document_id is not null", "coalesce(m.created_at, s.created_at)") + """
                  from lin_seen s join app_user u on u.id = s.created_by left join site_entry e on e.id = s.entry_id
                  left join lateral (select x.id, x.created_at from site_media x join document_revision r on r.document_id = x.document_id and r.mime_type like 'image/%' where x.entry_id = e.id order by x.created_at limit 1) m on true
                 where s.org_id = ? and s.line_id = ? and s.cancelled_at is null and s.to_pk > ? and s.from_pk < ? and s.id not in (select hydra_seen_away(?)) order by s.seen_on desc, s.created_at desc limit 200
                """, (rs, i) -> {
            Instant written = rs.getTimestamp(3).toInstant(), day = rs.getDate(2).toLocalDate().atTime(12, 0).atZone(PlaceAccess.TUNIS).toInstant();
            boolean same = Lines.day(rs.getTimestamp(3)).equals(rs.getDate(2).toLocalDate());
            String entry = rs.getString(11);
            String photo = PlacePhotos.url(rs.getObject(7, UUID.class), rs.getObject(12, UUID.class));
            return new Event(rs.getBoolean(10) ? "DEDUCED" : "SEEN", same ? written : day, !same, rs.getString(1), rs.getString(9), Lines.stretch(points, rs.getDouble(4), rs.getDouble(5)), rs.getString(6),
                    photo, entry == null ? null : "/terrain/" + entry, photo == null ? rs.getBigDecimal(8) : null, photo == null ? null : PhotoProof.of(rs));
        }, me.getOrgId(), line, from, to, me.getOrgId());
    }

    private List<Event> measures(AppUser me, UUID line, BigDecimal from, BigDecimal to, List<Point> points) {
        return jdbc.query("select m.step, e.captured_at, m.from_pk, m.to_pk, coalesce(u.full_name, u.email), e.id, k.id, coalesce(e.done_quantity, e.quantity), e.uom" + Lines.MEASURED + " and m.line_id = ? and m.to_pk > ? and m.from_pk < ? order by e.captured_at desc limit 200",
                (rs, i) -> new Event("MEASURE", rs.getTimestamp(2).toInstant(), false, rs.getString(1), plain(rs.getBigDecimal(8)) + " " + (rs.getString(9) == null ? "" : rs.getString(9)) + (rs.getString(7) != null ? ", accepté" : ", à vérifier"),
                        Lines.stretch(points, rs.getDouble(3), rs.getDouble(4)), rs.getString(5), null, "/terrain/" + rs.getString(6), null, null), me.getOrgId(), line, from, to);
    }

    private List<Event> specials(AppUser me, UUID line, BigDecimal from, BigDecimal to, List<Point> points) {
        List<Event> out = new ArrayList<>(jdbc.query("""
                select s.kind, s.created_at, s.note, s.from_pk, s.to_pk, coalesce(u.full_name, u.email) from lin_special s join app_user u on u.id = s.created_by where s.org_id = ? and s.line_id = ? and s.archived_at is null and s.to_pk >= ? and s.from_pk <= ? limit 100
                """, (rs, i) -> new Event("SPECIAL", rs.getTimestamp(2).toInstant(), false, rs.getString(1), rs.getString(3), Lines.stretch(points, rs.getDouble(4), rs.getDouble(5)), rs.getString(6), null, null, null, null), me.getOrgId(), line, from, to));
        out.addAll(jdbc.query("""
                select n.label, n.ready_at, s.kind, s.from_pk, s.to_pk, coalesce(u.full_name, u.email) from lin_special_need n join lin_special s on s.id = n.special_id join app_user u on u.id = n.ready_by
                 where n.org_id = ? and s.line_id = ? and s.archived_at is null and n.ready_at is not null and s.to_pk >= ? and s.from_pk <= ? limit 200
                """, (rs, i) -> new Event("READY", rs.getTimestamp(2).toInstant(), false, rs.getString(1), rs.getString(3), Lines.stretch(points, rs.getDouble(4), rs.getDouble(5)), rs.getString(6), null, null, null, null), me.getOrgId(), line, from, to));
        return out;
    }

    /** Photos of the phone taken beside these metres, and not already told by a step. */
    private List<Event> photos(AppUser me, UUID site, BigDecimal from, BigDecimal to, List<Point> points) {
        return jdbc.query("""
                select e.id, e.captured_at, e.lat, e.lng, e.accuracy_m, coalesce(e.article_label, e.note, ''), coalesce(u.full_name, u.email), m.id,""" + PhotoProof.entry("e", "m") + """
                  from site_entry e join app_user u on u.id = e.author_id
                  join lateral (select x.id, x.imported, x.created_at from site_media x join document_revision r on r.document_id = x.document_id and r.mime_type like 'image/%' where x.entry_id = e.id order by x.created_at limit 1) m on true
                 where e.org_id = ? and e.project_id = ? and e.kind = 'WORK' and e.status <> 'REFUSED' and e.lat is not null and not e.position_mocked and not exists (select 1 from lin_seen s where s.entry_id = e.id and s.cancelled_at is null)
                 order by e.captured_at desc limit 500
                """, (rs, i) -> {
            Near n = LineMath.near(points, rs.getDouble(3), rs.getDouble(4));
            if (n == null || n.away() > BESIDE || n.pk() < from.doubleValue() - 5 || n.pk() > to.doubleValue() + 5) return null;
            return new Event("PHOTO", rs.getTimestamp(2).toInstant(), false, rs.getString(6).isBlank() ? "Photo" : rs.getString(6), null, Lines.between(points, n.pk()), rs.getString(7), "/api/site-days/photos/" + rs.getString(8), "/terrain/" + rs.getString(1),
                    null, PhotoProof.of(rs));
        }, me.getOrgId(), site).stream().filter(java.util.Objects::nonNull).toList();
    }

    private List<Event> problems(AppUser me, UUID line, BigDecimal from, BigDecimal to, List<Point> points) {
        List<Event> out = new ArrayList<>();
        for (TicketProblems.Problem t : problems.on(me, line, from, to)) tell(out, t, Lines.stretch(points, t.from().doubleValue(), t.to().doubleValue()));
        return out;
    }

    private static void tell(List<Event> out, TicketProblems.Problem t, String where) {
        out.add(new Event("PROBLEM", t.happenedAt(), false, t.kind(), t.text(), where, t.who(), t.photo(), "/tickets/" + t.id()));
        if (t.solvedAt() != null) out.add(new Event("SOLVED", t.solvedAt(), false, t.kind(), t.solution(), where, t.forWhom() == null ? t.who() : t.forWhom(), null, "/tickets/" + t.id()));
    }

    private static String plain(BigDecimal n) { return n == null ? "" : n.stripTrailingZeros().toPlainString().replace('.', ','); }
}
