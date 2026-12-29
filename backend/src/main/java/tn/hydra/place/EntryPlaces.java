package tn.hydra.place;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import tn.hydra.place.LineMath.Point;
import tn.hydra.ticket.TicketProblems;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** T288 (docs/modules/proof/README.md PV7): where the work of an entry is, in the words of the site: « Conduite A : de R1 à R2 », « Réservoir — Voile 3 ». Read by the papers that ask for money. No right here: the caller asks first. */
@Component
public class EntryPlaces {

    /** Metres of a line, a piece, or words only: a work without a plan. */
    public record Where(String words, UUID lineId, BigDecimal from, BigDecimal to, UUID pieceId) {}

    private record Row(UUID entry, UUID line, String name, BigDecimal from, BigDecimal to) {}

    private final JdbcTemplate jdbc;
    private final Lines lines;
    private final TicketProblems problems;

    public EntryPlaces(JdbcTemplate jdbc, Lines lines, TicketProblems problems) {
        this.jdbc = jdbc;
        this.lines = lines;
        this.problems = problems;
    }

    /** Measured first (a correction without a place has the place of what it corrects), then seen: one place for an entry. Absent: nobody said where. */
    public Map<UUID, Where> of(AppUser me, UUID site, Collection<UUID> entries) {
        Map<UUID, Where> out = new HashMap<>();
        if (entries.isEmpty()) return out;
        UUID[] ids = entries.toArray(UUID[]::new);
        Map<UUID, List<Point>> points = lines.points(me.getOrgId(), site);
        for (String sql : List.of("select x.id, m.line_id, l.name, m.from_pk, m.to_pk from lin_measure m join lin_line l on l.id = m.line_id, site_entry x where m.org_id = ? and x.id = any (?) and x.org_id = m.org_id and m.entry_id = hydra_entry_stretch(x.id)",
                "select s.entry_id, s.line_id, l.name, min(s.from_pk), max(s.to_pk) from lin_seen s join lin_line l on l.id = s.line_id where s.org_id = ? and s.entry_id = any (?) and s.cancelled_at is null and s.implied_by is null group by s.entry_id, s.line_id, l.name")) {
            jdbc.query(sql, (rs, i) -> new Row(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getBigDecimal(4), rs.getBigDecimal(5)), me.getOrgId(), ids)
                    .forEach(r -> out.putIfAbsent(r.entry(), new Where(r.name() + " : " + Lines.stretch(points.getOrDefault(r.line(), List.of()), r.from().doubleValue(), r.to().doubleValue()), r.line(), r.from(), r.to(), null)));
        }
        jdbc.query("select s.entry_id, i.id, o.name || ' — ' || i.label from pce_step s join pce_piece i on i.id = s.piece_id join pce_plan g on g.id = i.plan_id join ouvrage o on o.id = g.ouvrage_id where s.org_id = ? and s.entry_id = any (?) and s.cancelled_at is null",
                rs -> { out.putIfAbsent(rs.getObject(1, UUID.class), new Where(rs.getString(3), null, null, null, rs.getObject(2, UUID.class))); }, me.getOrgId(), ids);
        jdbc.query("select w.entry_id, coalesce(o.name || ' — ', '') || w.step from wrk_step w left join ouvrage o on o.id = w.ouvrage_id where w.org_id = ? and w.entry_id = any (?)",
                rs -> { out.putIfAbsent(rs.getObject(1, UUID.class), new Where(rs.getString(2), null, null, null, null)); }, me.getOrgId(), ids);
        return out;
    }

    /** The problems of these places that this person sees, by entry. */
    public Map<UUID, List<TicketProblems.Problem>> problems(AppUser me, Map<UUID, Where> places) {
        Map<UUID, List<TicketProblems.Problem>> onLine = new HashMap<>(), onPiece = new HashMap<>(), out = new HashMap<>();
        places.forEach((entry, w) -> {
            if (w.pieceId() == null && w.lineId() == null) return;                    // said without a plan (T395)
            List<TicketProblems.Problem> found = w.pieceId() != null ? onPiece.computeIfAbsent(w.pieceId(), p -> problems.onPiece(me, p))
                    : onLine.computeIfAbsent(w.lineId(), l -> problems.on(me, l, BigDecimal.ZERO, new BigDecimal("99999999"))).stream().filter(t -> t.to().compareTo(w.from()) > 0 && t.from().compareTo(w.to()) < 0).toList();
            if (!found.isEmpty()) out.put(entry, found);
        });
        return out;
    }
}
