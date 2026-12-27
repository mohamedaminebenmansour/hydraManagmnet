package tn.hydra.place;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.audit.EventLogService;
import tn.hydra.exception.BadRequestException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.place.LineMath.Span;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.stream.Collectors;

/** T271 (docs/modules/place/suite.md SQ9, SQ10): a difficult place planned on a line, what must be ready there, and when the work arrives. The warning is a division, never a guess. */
@Service
public class SpecialPlaces {

    /** id is made by the sender: sent twice = one. toPk null: one point. On a piece, fromPk and toPk stay null. */
    public record Write(UUID id, String kind, BigDecimal fromPk, BigDecimal toPk, String note, List<String> needs) {}

    public record Need(UUID id, String label, boolean ready, String who) {}

    /** state: FAR, SOON (inside the warning), THERE (the work is on it or beside it). metres, days: until the work arrives; null = nothing to divide. perDay: the speed used. On a piece: lineId, from, to and the numbers are null. */
    public record Special(UUID id, UUID lineId, UUID pieceId, String kind, BigDecimal from, BigDecimal to, String where, String note, List<Need> needs, int ready, String state, Long metres, Integer days, Long perDay, boolean mine) {
        boolean warns() { return !state.equals("FAR") && ready < needs.size(); }
    }

    record Limits(int days, int metres) {}

    private record PieceRow(UUID id, UUID piece, String kind, String note, boolean mine) {}

    private record Row(UUID id, UUID line, String kind, BigDecimal from, BigDecimal to, String note, boolean mine) {}

    private final JdbcTemplate jdbc;
    private final PlaceAccess access;
    private final EventLogService audit;

    public SpecialPlaces(JdbcTemplate jdbc, PlaceAccess access, EventLogService audit) {
        this.jdbc = jdbc;
        this.access = access;
        this.audit = audit;
    }

    /** The chantier is already checked. A place that the work has passed, all ready, stays: it is the memory of the line. */
    List<Special> of(AppUser me, UUID site, List<Lines.Line> lines, List<Pieces.Structure> structures, Limits limits) {
        Map<UUID, List<Need>> needs = new TreeMap<>();
        jdbc.query("""
                select n.special_id, n.id, n.label, n.ready_at is not null, coalesce(u.full_name, u.email) from lin_special_need n join lin_special s on s.id = n.special_id left join app_user u on u.id = n.ready_by
                 where n.org_id = ? and s.project_id = ? and s.archived_at is null order by n.special_id, n.position
                """, rs -> { needs.computeIfAbsent(rs.getObject(1, UUID.class), k -> new ArrayList<>()).add(new Need(rs.getObject(2, UUID.class), rs.getString(3), rs.getBoolean(4), rs.getString(5))); }, me.getOrgId(), site);
        Map<UUID, Lines.Line> by = lines.stream().collect(Collectors.toMap(Lines.Line::id, l -> l));
        LocalDate today = PlaceAccess.today();
        List<Special> out = new ArrayList<>(jdbc.query("select id, line_id, kind, from_pk, to_pk, note, created_by = ? from lin_special where org_id = ? and project_id = ? and archived_at is null and line_id is not null order by line_id, from_pk",
                (rs, i) -> new Row(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getBigDecimal(4), rs.getBigDecimal(5), rs.getString(6), rs.getBoolean(7)), me.getId(), me.getOrgId(), site)
                .stream().filter(r -> by.containsKey(r.line())).map(r -> arrive(r, by.get(r.line()), needs.getOrDefault(r.id(), List.of()), limits, today)).toList());
        jdbc.query("select id, piece_id, kind, note, created_by = ? from lin_special where org_id = ? and project_id = ? and archived_at is null and piece_id is not null order by created_at",
                (rs, i) -> new PieceRow(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getString(4), rs.getBoolean(5)), me.getId(), me.getOrgId(), site).forEach(r -> {
            for (Pieces.Structure s : structures) for (Pieces.Piece p : s.pieces()) if (p.id().equals(r.piece())) {
                List<Need> its = needs.getOrDefault(r.id(), List.of());
                out.add(new Special(r.id(), null, p.id(), r.kind(), null, null, s.name() + " — " + p.label(), r.note(), its, (int) its.stream().filter(Need::ready).count(), arrival(s.pieces(), p), null, null, null, r.mine()));
            }
        });
        return out;
    }

    /** SQ11: a structure has levels, not metres. The work is there when a step is said; it comes when the level just under has started, and at once for the lowest level. */
    static String arrival(List<Pieces.Piece> all, Pieces.Piece p) {
        if (!p.steps().isEmpty()) return "THERE";
        int under = all.stream().mapToInt(Pieces.Piece::level).filter(l -> l < p.level()).max().orElse(-1);
        return under < 0 || all.stream().anyMatch(x -> x.level() == under && !x.steps().isEmpty()) ? "SOON" : "FAR";
    }

    private static Special arrive(Row r, Lines.Line line, List<Need> needs, Limits limits, LocalDate today) {
        List<Lines.Part> first = line.steps().isEmpty() ? List.of() : line.steps().getFirst().parts();
        Arrival a = arrival(first, new Span(r.from().doubleValue(), r.to().doubleValue()), limits, today);
        return new Special(r.id(), line.id(), null, r.kind(), r.from(), r.to(), Lines.stretch(line.points(), r.from().doubleValue(), r.to().doubleValue()), r.note(), needs, (int) needs.stream().filter(Need::ready).count(), a.state(), a.metres(),
                a.days(), a.perDay(), r.mine());
    }

    record Arrival(String state, Long metres, Integer days, Long perDay) {}

    /** SQ10. Speed: the metres added in fourteen days, for one day with work; two days at least. */
    static Arrival arrival(List<Lines.Part> first, Span place, Limits limits, LocalDate today) {
        Double away = LineMath.toReach(Lines.spans(first, p -> true), place);
        if (away == null) return new Arrival("FAR", null, null, null);
        LocalDate since = today.minusDays(14);
        long worked = first.stream().map(Lines.Part::day).filter(d -> d.isAfter(since)).distinct().count();
        double done = LineMath.added(Lines.spans(first, p -> !p.day().isAfter(since)), Lines.spans(first, p -> p.day().isAfter(since)));
        double perDay = worked < 2 ? 0 : done / worked;
        Integer days = perDay < 1 ? null : (int) Math.min(9999, Math.floor(away / perDay));
        String state = away < 1 ? "THERE" : days == null ? away <= limits.metres() ? "SOON" : "FAR" : days <= limits.days() ? "SOON" : "FAR";
        return new Arrival(state, Math.round(away), days, days == null ? null : Math.round(perDay));
    }

    @Transactional
    public void plan(AppUser me, UUID line, Write w) {
        if (w == null || w.id() == null || w.fromPk() == null) throw new BadRequestException("LINE_WHERE", "Dites où est cet endroit.");
        UUID site = site(me, line);
        access.require(me, site, PlaceAccess.PLAN);
        BigDecimal to = w.toPk() == null ? w.fromPk() : w.toPk();
        BigDecimal[] ends = jdbc.queryForObject("select min(pk), max(pk) from lin_point where line_id = ? and org_id = ?", (rs, i) -> new BigDecimal[] {rs.getBigDecimal(1), rs.getBigDecimal(2)}, line, me.getOrgId());
        if (ends[0] == null || w.fromPk().compareTo(ends[0]) < 0 || to.compareTo(ends[1]) > 0) throw new BadRequestException("LINE_OUTSIDE", "Cet endroit n'est pas sur la ligne.");
        if (to.compareTo(w.fromPk()) < 0) throw new BadRequestException("LINE_BACKWARDS", "La fin doit être après le début.");
        write(me, site, line, null, w, to);
    }

    /** T277: water under a slab, a wall against a road: said on the piece, before its work starts. */
    @Transactional
    public void planPiece(AppUser me, UUID piece, Write w) {
        if (w == null || w.id() == null) throw new BadRequestException("LINE_WHERE", "Dites où est cet endroit.");
        UUID site = jdbc.queryForList("select p.project_id from pce_piece i join pce_plan p on p.id = i.plan_id where i.id = ? and i.org_id = ?", UUID.class, piece, me.getOrgId()).stream().findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("PIECE_NOT_FOUND", "Ce morceau n'existe plus : rechargez la page."));
        access.require(me, site, PlaceAccess.PLAN);
        write(me, site, null, piece, w, null);
    }

    private void write(AppUser me, UUID site, UUID line, UUID piece, Write w, BigDecimal to) {
        String kind = PlaceAccess.words(w.kind(), 80), note = PlaceAccess.words(w.note(), 300);
        if (kind == null) throw new BadRequestException("SPECIAL_KIND", "Choisissez ce qui rend cet endroit difficile.");
        LinkedHashSet<String> needs = new LinkedHashSet<>();
        for (String n : w.needs() == null ? List.<String>of() : w.needs()) if (PlaceAccess.words(n, 120) != null && n.trim().length() > 1) needs.add(PlaceAccess.words(n, 120));
        if (needs.isEmpty()) throw new BadRequestException("SPECIAL_NEEDS", "Écrivez au moins une chose à préparer : sans elle, HYDRA n'aurait rien à rappeler.");
        if (needs.size() > 12) throw new BadRequestException("SPECIAL_NEEDS", "Douze choses à préparer au plus.");
        if (jdbc.update("insert into lin_special (id, org_id, project_id, line_id, piece_id, kind, from_pk, to_pk, note, created_by) values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?) on conflict (id) do nothing",
                w.id(), me.getOrgId(), site, line, piece, kind, line == null ? null : w.fromPk(), to, note, me.getId()) == 0) {
            held(me, w.id());                                                               // sent twice, or the id of somebody else
            return;
        }
        int i = 0;
        for (String n : needs) jdbc.update("insert into lin_special_need (org_id, special_id, position, label) values (?, ?, ?, ?)", me.getOrgId(), w.id(), i++, n);
        audit.log("SPECIAL_PLANNED", "lin_special", w.id(), "{}");
    }

    @Transactional
    public void remove(AppUser me, UUID id) {
        access.require(me, held(me, id), PlaceAccess.PLAN);
        jdbc.update("update lin_special set archived_at = now(), archived_by = ? where id = ? and org_id = ? and archived_at is null", me.getId(), id, me.getOrgId());
        audit.log("SPECIAL_REMOVED", "lin_special", id, "{}");
    }

    /** Ticked by who made it ready; taken back the same way. */
    @Transactional
    public void ready(AppUser me, UUID need, boolean ready) {
        UUID site = jdbc.queryForList("select s.project_id from lin_special_need n join lin_special s on s.id = n.special_id where n.id = ? and n.org_id = ? and s.archived_at is null", UUID.class, need, me.getOrgId())
                .stream().findFirst().orElseThrow(SpecialPlaces::gone);
        access.site(me, site);
        if (!access.may(me, site, PlaceAccess.SAY) && !access.may(me, site, PlaceAccess.PLAN)) throw new AccessDeniedException("Ticked by who works on the chantier");
        jdbc.update("update lin_special_need set ready_at = case when ? then coalesce(ready_at, now()) end, ready_by = case when ? then coalesce(ready_by, ?::uuid) end where id = ? and org_id = ?", ready, ready, me.getId(), need, me.getOrgId());
        audit.log("SPECIAL_READY", "lin_special_need", need, "{\"ready\":" + ready + "}");
    }

    private UUID site(AppUser me, UUID line) {
        return access.site(me, jdbc.queryForList("select project_id from lin_line where id = ? and org_id = ? and archived_at is null", UUID.class, line, me.getOrgId()).stream().findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("LINE_NOT_FOUND", "Cette ligne n'existe plus : rechargez la page.")));
    }

    private UUID held(AppUser me, UUID id) {
        return access.site(me, jdbc.queryForList("select project_id from lin_special where id = ? and org_id = ? and archived_at is null", UUID.class, id, me.getOrgId()).stream().findFirst().orElseThrow(SpecialPlaces::gone));
    }

    private static ResourceNotFoundException gone() { return new ResourceNotFoundException("SPECIAL_NOT_FOUND", "Cet endroit n'est plus sur la ligne : rechargez la page."); }

    static int days(LocalDate from, LocalDate to) { return (int) Math.max(0, ChronoUnit.DAYS.between(from, to)); }
}
