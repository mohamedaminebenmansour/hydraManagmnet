package tn.hydra.ticket;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.audit.EventLogService;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.common.ExcelTable;
import tn.hydra.exception.BadRequestException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.ticket.TicketService.TicketResponse;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

/** T267 to T270 (docs/modules/place/problemes.md): the problems, their time, their numbers and what solved them. A problem is a ticket: the visibility and the acts are those of {@link TicketService}. */
@Service
public class TicketProblems {

    /** Where, already checked: metres of a line, a piece of a structure, or nothing. lat, lng: null when nobody knows. */
    public record At(UUID lineId, String step, BigDecimal fromPk, BigDecimal toPk, UUID pieceId, BigDecimal lat, BigDecimal lng) {}

    /** id is made by the sender: sent twice = one problem. */
    public record Write(UUID id, UUID projectId, String kind, String text, At at, UUID partyId, Instant happenedAt, UUID assignedToId, boolean urgent) {}

    /** cost null: nobody wrote it, or this person does not see it (seesCost). hours: from « it happened » to « solved », or until now. piece: « Réservoir — Voile 3 ». */
    public record Problem(UUID id, String title, String text, String kind, UUID projectId, String project, UUID lineId, String line, String step, BigDecimal from, BigDecimal to, UUID pieceId, String piece, String party, String status, boolean open, boolean urgent, Instant happenedAt,
                          Instant saidAt, Instant solvedAt, long hours, String solution, BigDecimal lostHours, BigDecimal cost, String who, String forWhom, boolean mine, int photos, String photo, boolean maySolve, boolean mayGive) {}

    /** Who may have a problem; who gives it says one of them. */
    public record Give(UUID personId) {}

    /** usualHours: the middle of the durations, null under three solved (PB8). cost null: this person sees none. */
    public record Count(String kind, int all, int open, int solved, Long usualHours, BigDecimal lostHours, BigDecimal cost) {}

    public record Page(List<Problem> items, long total, int page, int size, List<Count> counts, boolean seesCost) {}

    /** months 0: everything. state: OPEN, DONE or null. */
    public record Filter(UUID projectId, String state, String kind, UUID lineId, UUID pieceId, int months) {}

    private static final int SIZE = 20;
    /** PB3: a problem that came by another door has its own word, or, before T344, the word of its category. */
    private static final String KIND = "coalesce(x.kind, t.category_word, case t.category " + TicketType.PROBLEME.categories().entrySet().stream()
            .map(e -> "when '" + e.getKey() + "' then '" + e.getValue().replace("'", "''") + "'").collect(Collectors.joining(" ")) + " else 'Autre' end)";
    private static final String OPEN = "t.status not in ('RESOLVED', 'CLOSED')", HAPPENED = "coalesce(x.happened_at, t.created_at)", SOLVED = "case when " + OPEN + " then null else coalesce(x.solved_at, t.resolved_at, t.closed_at) end";
    private static final String FROM = " from ticket t join project p on p.id = t.project_id left join plc_problem x on x.ticket_id = t.id where t.org_id = ? and t.type = 'PROBLEME' and t.status <> 'CANCELLED'";

    private final JdbcTemplate jdbc;
    private final TicketService tickets;
    private final TicketAccess access;
    private final EventLogService audit;

    public TicketProblems(JdbcTemplate jdbc, TicketService tickets, EventLogService audit) {
        this.access = new TicketAccess(jdbc);
        this.audit = audit;
        this.jdbc = jdbc;
        this.tickets = tickets;
    }

    /** False: it was already there. */
    @Transactional
    public boolean say(Authentication auth, AppUser me, Write w) {
        List<Map<String, Object>> sent = jdbc.queryForList("select t.created_by from ticket t where t.id = ?", w.id());
        if (!sent.isEmpty()) {
            if (me.getId().equals(sent.getFirst().get("created_by"))) return false;
            throw gone();
        }
        String title = w.kind() + (w.text() == null ? "" : " : " + w.text().lines().findFirst().orElse(""));
        tickets.create(auth, w.id(), title.length() > 120 ? title.substring(0, 119) + "…" : title, w.text(), w.projectId(), w.assignedToId(), w.urgent() ? "HIGH" : "MEDIUM", null, null, null, "PROBLEME", w.kind(), null, null, null, null, false);
        place(me, w);
        return true;
    }

    /** The place of a problem whose ticket exists: the phone writes the ticket by its own door. Only id, projectId, kind, at, partyId and happenedAt are read. */
    @Transactional
    public void place(AppUser me, Write w) {
        jdbc.update("""
                insert into plc_problem (ticket_id, org_id, project_id, kind, line_id, step, from_pk, to_pk, piece_id, party_id, happened_at, created_by) values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, w.id(), me.getOrgId(), w.projectId(), w.kind(), w.at().lineId(), w.at().step(), w.at().fromPk(), w.at().toPk(), w.at().pieceId(), w.partyId(), Timestamp.from(w.happenedAt()), me.getId());
        if (w.at().lat() != null) jdbc.update("insert into ticket_spot (ticket_id, org_id, project_id, lat, lng, created_by) values (?, ?, ?, ?, ?, ?)", w.id(), me.getOrgId(), w.projectId(), w.at().lat(), w.at().lng(), me.getId());
    }

    /** The problem, seen by this person, or « introuvable ». */
    @Transactional(readOnly = true)
    public TicketResponse held(Authentication auth, UUID id) {
        TicketResponse t = tickets.get(auth, id);
        if (t == null || !"PROBLEME".equals(t.type()) || t.projectId() == null || "CANCELLED".equals(t.status())) throw gone();
        return t;
    }

    /** PB10: who may have this problem, for who may give it. */
    @Transactional(readOnly = true)
    public List<TicketAccess.Taker> takers(Authentication auth, AppUser me, UUID id) {
        TicketResponse t = held(auth, id);
        requireGives(me, t);
        return access.takers(me, t.projectId());
    }

    @Transactional
    public void give(Authentication auth, AppUser me, UUID id, UUID person) {
        TicketResponse t = held(auth, id);
        requireGives(me, t);
        if ("RESOLVED".equals(t.status())) throw new BusinessRuleException("TICKET_OVER", "Ce problème est réglé : il ne se confie plus.");
        String name = access.requireTaker(me, t.projectId(), t.status(), person);
        if (person.equals(t.assignedToId())) return;
        jdbc.update("update ticket set assigned_to = ?, updated_at = now() where id = ? and org_id = ?", person, id, me.getOrgId());
        tickets.insertComment(me.getOrgId(), id, me.getId(), "SYSTEM", "Confié à " + name, null, null);
        audit.log("TICKET_UPDATED", "ticket", id, null);
    }

    private void requireGives(AppUser me, TicketResponse t) {
        Map<String, Object> row = new java.util.HashMap<>();
        row.put("created_by", t.createdById());
        row.put("project_id", t.projectId());
        if (!tickets.canCreatorOwnerOrManager(me, row) && !access.checks(me, t.projectId())) throw new org.springframework.security.access.AccessDeniedException("A problem is given by who said it or who checks the chantier");
    }

    /** PB10: the ticket says who may. The numbers of a problem already solved may be completed: then only they change. */
    @Transactional
    public void solve(Authentication auth, AppUser me, TicketResponse t, String solution, Instant at, BigDecimal lostHours, BigDecimal cost) {
        boolean first = !List.of("RESOLVED", "CLOSED").contains(t.status());
        if (first) tickets.resolve(auth, t.id(), solution);
        jdbc.update("""
                insert into plc_problem (ticket_id, org_id, project_id, kind, happened_at, created_by) select t.id, t.org_id, t.project_id, %s, t.created_at, t.created_by
                  from ticket t left join plc_problem x on x.ticket_id = t.id where t.id = ? and t.org_id = ? on conflict (ticket_id) do nothing
                """.formatted(KIND), t.id(), me.getOrgId());
        if (first) {
            Instant happened = jdbc.queryForObject("select happened_at from plc_problem where ticket_id = ? and org_id = ?", Timestamp.class, t.id(), me.getOrgId()).toInstant();
            Instant solved = at == null ? Instant.now() : at;
            if (solved.isAfter(Instant.now().plusSeconds(300))) throw new BadRequestException("PROBLEM_WHEN", "Cette heure n'est pas encore arrivée.");
            if (solved.isBefore(happened)) throw new BadRequestException("PROBLEM_WHEN", "Le problème ne peut pas être réglé avant d'être arrivé.");
            jdbc.update("update plc_problem set solved_at = ? where ticket_id = ? and org_id = ?", Timestamp.from(solved), t.id(), me.getOrgId());
        }
        if (lostHours != null || cost != null) {
            jdbc.update("update plc_problem set lost_hours = coalesce(?::numeric, lost_hours), cost = coalesce(?::numeric, cost), counted_by = ? where ticket_id = ? and org_id = ?", lostHours, cost, me.getId(), t.id(), me.getOrgId());
        }
    }

    @Transactional(readOnly = true)
    public Page page(AppUser me, Filter f, int page) { return page(me, f, page, SIZE); }

    private Page page(AppUser me, Filter f, int page, int size) {
        Where all = where(me, new Filter(f.projectId(), null, null, f.lineId(), f.pieceId(), f.months())), one = where(me, f);
        int n = Math.max(0, page);
        Long total = jdbc.queryForObject("select count(*)" + one.sql(), Long.class, one.args());
        return new Page(read(me, SELECT + one.sql() + " order by (" + OPEN + ") desc, " + HAPPENED + " desc, t.id limit ? offset ?", args(me, one, size, n * size)), total == null ? 0 : total, n, size, counts(me, all), sees(me, f.projectId()));
    }

    /** PB9: solved, same kind, this chantier first, then the newest. */
    @Transactional(readOnly = true)
    public List<Problem> before(AppUser me, UUID site, String kind) {
        Where w = where(me, new Filter(null, "DONE", kind, null, null, 0));
        return read(me, SELECT + w.sql() + " and length(coalesce(t.resolution_note, '')) > 0 order by (t.project_id = ?) desc, " + HAPPENED + " desc limit 3", args(me, w, site));
    }

    /** On these metres of a line, the newest first. */
    @Transactional(readOnly = true)
    public List<Problem> on(AppUser me, UUID line, BigDecimal from, BigDecimal to) {
        Where w = where(me, new Filter(null, null, null, line, null, 0));
        return read(me, SELECT + w.sql() + " and x.to_pk >= ? and x.from_pk <= ? order by " + HAPPENED + " desc limit 50", args(me, w, from, to));
    }

    /** On this piece, the newest first. */
    @Transactional(readOnly = true)
    public List<Problem> onPiece(AppUser me, UUID piece) {
        Where w = where(me, new Filter(null, null, null, null, piece, 0));
        return read(me, SELECT + w.sql() + " order by " + HAPPENED + " desc limit 50", args(me, w));
    }

    /** How many are open on each piece of this chantier. */
    @Transactional(readOnly = true)
    public Map<UUID, Integer> stuck(AppUser me, UUID site) {
        Where w = where(me, new Filter(site, "OPEN", null, null, null, 0));
        Map<UUID, Integer> out = new LinkedHashMap<>();
        jdbc.query("select x.piece_id, count(*)" + w.sql() + " and x.piece_id is not null group by x.piece_id", rs -> { out.put(rs.getObject(1, UUID.class), rs.getInt(2)); }, w.args());
        return out;
    }

    /** For the phone: what is open here, then what was solved, on this chantier. */
    @Transactional(readOnly = true)
    public List<Problem> last(AppUser me, UUID site, boolean open, int most) {
        Where w = where(me, new Filter(site, open ? "OPEN" : "DONE", null, null, null, 0));
        return read(me, SELECT + w.sql() + (open ? "" : " and length(coalesce(t.resolution_note, '')) > 0") + " order by " + HAPPENED + " desc, t.id limit ?", args(me, w, most));
    }

    /** T269: the sheet has every line of the filter, never more than the person sees. */
    @Transactional(readOnly = true)
    public byte[] excel(AppUser me, Filter f) {
        ZoneId tunis = ZoneId.of("Africa/Tunis");
        Page p = page(me, f, 0, 5000);
        Map<String, ExcelTable.Table> sheets = new LinkedHashMap<>();
        sheets.put("Problèmes", new ExcelTable.Table(new String[] {"Sorte", "Problème", "Chantier", "Ligne", "Depuis (m)", "Jusqu'à (m)", "Morceau d'ouvrage", "Qui est concerné", "État", "Arrivé le", "Réglé le", "Durée (h)", "Heures perdues", "Coût estimé", "Ce qui a réglé", "Dit par"},
                p.items().stream().map(t -> new Object[] {t.kind(), t.title(), t.project(), t.line(), t.from(), t.to(), t.piece(), t.party(), t.open() ? "Ouvert" : "Réglé", t.happenedAt().atZone(tunis).toLocalDate(),
                        t.solvedAt() == null ? null : t.solvedAt().atZone(tunis).toLocalDate(), t.hours(), t.lostHours(), t.cost(), t.solution(), t.who()}).toList()));
        sheets.put("Par sorte", new ExcelTable.Table(new String[] {"Sorte", "Nombre", "Ouverts", "Réglés", "Durée habituelle (h)", "Heures perdues", "Coût estimé"},
                p.counts().stream().map(c -> new Object[] {c.kind(), c.all(), c.open(), c.solved(), c.usualHours(), c.lostHours(), c.cost()}).toList()));
        return ExcelTable.write(sheets);
    }

    // ---- Help ----

    private record Where(String sql, Object[] args) {}

    private Where where(AppUser me, Filter f) {
        List<Object> args = new ArrayList<>(List.of(me.getOrgId()));
        StringBuilder sql = new StringBuilder(FROM);
        if (f.projectId() != null) { sql.append(" and t.project_id = ?"); args.add(f.projectId()); }
        if ("OPEN".equals(f.state())) sql.append(" and ").append(OPEN);
        if ("DONE".equals(f.state())) sql.append(" and not (").append(OPEN).append(")");
        if (f.kind() != null && !f.kind().isBlank()) { sql.append(" and ").append(KIND).append(" = ?"); args.add(f.kind()); }
        if (f.lineId() != null) { sql.append(" and x.line_id = ?"); args.add(f.lineId()); }
        if (f.pieceId() != null) { sql.append(" and x.piece_id = ?"); args.add(f.pieceId()); }
        if (f.months() > 0) { sql.append(" and ").append(HAPPENED).append(" > now() - make_interval(months => ?)"); args.add(f.months()); }
        String seen = tickets.readVisibilityFragment(me, args);
        return new Where(sql.append(seen == null ? "" : seen).toString(), args.toArray());
    }

    /** PB6: the estimate is seen by who sees the costs of the chantier, or wrote it. Two arguments: the person, twice, then who counted. */
    private static final String COST = "case when hydra_has_permission(?, 'COST_READ') and hydra_sees_project(t.project_id, ?, 'COST_READ') or x.counted_by = ? then x.cost end";

    private static final String SELECT = "select t.id, t.title, t.description, " + KIND + " as kind, t.project_id, p.name, x.line_id, (select l.name from lin_line l where l.id = x.line_id) as line, x.step, x.from_pk, x.to_pk, x.piece_id, "
            + "(select o.name || ' — ' || i.label from pce_piece i join pce_plan g on g.id = i.plan_id join ouvrage o on o.id = g.ouvrage_id where i.id = x.piece_id) as piece, "
            + "(select y.name from party y where y.id = x.party_id) as party, t.status, " + OPEN + " as open, t.priority = 'HIGH' as urgent, " + HAPPENED + " as happened, t.created_at, " + SOLVED + " as solved, t.resolution_note, x.lost_hours, "
            + COST + " as cost, (select coalesce(u.full_name, u.email) from app_user u where u.id = t.created_by) as who, (select coalesce(u.full_name, u.email) from app_user u where u.id = t.assigned_to) as for_whom, t.created_by = ? as mine, "
            + "t.assigned_to is null as nobody, ? in (select t.assigned_to union all select z.user_id from ticket_told z where z.ticket_id = t.id) as for_me, (select count(*) from ticket_attachment a where a.ticket_id = t.id and a.phase not in ('VOICE', 'DELIVERABLE')) as photos, " + TicketPhotoService.FIRST + " as photo";

    private static final RowMapper<Problem> ROW = (rs, i) -> {
        Instant happened = rs.getTimestamp("happened").toInstant(), solved = rs.getTimestamp("solved") == null ? null : rs.getTimestamp("solved").toInstant();
        return new Problem(rs.getObject("id", UUID.class), rs.getString("title"), rs.getString("description"), rs.getString("kind"), rs.getObject("project_id", UUID.class), rs.getString("name"), rs.getObject("line_id", UUID.class), rs.getString("line"),
                rs.getString("step"), rs.getBigDecimal("from_pk"), rs.getBigDecimal("to_pk"), rs.getObject("piece_id", UUID.class), rs.getString("piece"), rs.getString("party"), rs.getString("status"), rs.getBoolean("open"), rs.getBoolean("urgent"), happened, rs.getTimestamp("created_at").toInstant(), solved,
                Math.max(0, java.time.Duration.between(happened, solved == null ? Instant.now() : solved).toHours()), rs.getBoolean("open") ? null : rs.getString("resolution_note"), rs.getBigDecimal("lost_hours"), rs.getBigDecimal("cost"),
                rs.getString("who"), rs.getString("for_whom"), rs.getBoolean("mine"), rs.getInt("photos"), TicketPhotoService.url(rs.getObject("id", UUID.class), rs.getObject("photo", UUID.class)),
                rs.getBoolean("open") && (rs.getBoolean("for_me") || rs.getBoolean("nobody") && rs.getBoolean("mine")), rs.getBoolean("open") && rs.getBoolean("mine"));
    };

    /** What this person checks, asked once for each chantier of the page. */
    private List<Problem> read(AppUser me, String sql, Object[] args) {
        Map<UUID, Boolean> checks = new java.util.HashMap<>();
        return jdbc.query(sql, ROW, args).stream().map(p -> !p.open() || !checks.computeIfAbsent(p.projectId(), s -> access.checks(me, s)) ? p
                : new Problem(p.id(), p.title(), p.text(), p.kind(), p.projectId(), p.project(), p.lineId(), p.line(), p.step(), p.from(), p.to(), p.pieceId(), p.piece(), p.party(), p.status(), true, p.urgent(), p.happenedAt(), p.saidAt(), p.solvedAt(), p.hours(),
                        p.solution(), p.lostHours(), p.cost(), p.who(), p.forWhom(), p.mine(), p.photos(), p.photo(), true, true)).toList();
    }

    private static Object[] args(AppUser me, Where w, Object... more) {
        List<Object> all = new ArrayList<>(List.of(me.getId(), me.getId(), me.getId(), me.getId(), me.getId()));
        all.addAll(List.of(w.args()));
        all.addAll(List.of(more));
        return all.toArray();
    }

    private List<Count> counts(AppUser me, Where w) {
        List<Object> args = new ArrayList<>(List.of(me.getId(), me.getId(), me.getId()));
        args.addAll(List.of(w.args()));
        return jdbc.query("select kind, count(*), count(*) filter (where solved is null), count(solved), percentile_cont(0.5) within group (order by extract(epoch from solved - happened) / 3600) filter (where solved is not null), sum(lost_hours), sum(cost) from ("
                        + "select " + KIND + " as kind, " + HAPPENED + " as happened, " + SOLVED + " as solved, x.lost_hours, " + COST + " as cost" + w.sql() + ") q group by kind order by sum(lost_hours) desc nulls last, count(*) desc, kind limit 40",
                (rs, i) -> new Count(rs.getString(1), rs.getInt(2), rs.getInt(3), rs.getInt(4), rs.getInt(4) < 3 ? null : Math.round(rs.getDouble(5)), rs.getBigDecimal(6), rs.getBigDecimal(7)), args.toArray());
    }

    private boolean sees(AppUser me, UUID site) {
        return Boolean.TRUE.equals(jdbc.queryForObject("select hydra_has_permission(?, 'COST_READ') and (?::uuid is null or hydra_sees_project(?::uuid, ?, 'COST_READ'))", Boolean.class, me.getId(), site, site, me.getId()));
    }

    private static ResourceNotFoundException gone() { return new ResourceNotFoundException("PROBLEM_NOT_FOUND", "Problème introuvable."); }
}
