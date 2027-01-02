package tn.hydra.ticket;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import tn.hydra.audit.EventLogService;
import tn.hydra.event.DomainEventService;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.security.FolderAccessService;
import tn.hydra.user.AppUser;
import tn.hydra.user.AppUserRepository;
import tn.hydra.ticket.TicketService.CatalogType;
import tn.hydra.ticket.TicketService.TicketResponse;
import tn.hydra.ticket.TicketService.TicketSearchItem;
import tn.hydra.ticket.TicketService.TicketSearchPage;
import tn.hydra.ticket.TicketService.TicketSummary;
import tn.hydra.ticket.TicketService.TimelineEntry;

import java.time.Instant;
import java.time.LocalDate;
import java.util.*;

/**
 * What a person may read of the tickets: the list, one ticket, the search, the numbers, its papers and its story, with the
 * one visibility rule (A4). What changes a ticket is in {@link TicketService}, which extends this class: one door for both.
 */
abstract class TicketReads {

    static final Set<String> PRIORITIES = Set.of("LOW", "MEDIUM", "HIGH");
    static final Set<String> TERMINAL_NO_OVERDUE = Set.of("CLOSED", "CANCELLED", "AS_BUILT");

    final JdbcTemplate jdbc;
    final AppUserRepository users;
    final EventLogService audit;
    final TicketAccess access;
    final ProblemKinds kinds;

    TicketReads(JdbcTemplate jdbc, AppUserRepository users, EventLogService audit) {
        this.jdbc = jdbc; this.users = users; this.audit = audit; this.access = new TicketAccess(jdbc); this.kinds = new ProblemKinds(new tn.hydra.guard.CompanyLists(jdbc, audit));
    }

    /** Field-injected so the 3-arg constructor (used by the mock TicketServiceTest) stays unchanged. */
    @Autowired(required = false)
    DomainEventService domainEvents;
    @Autowired(required = false)
    FolderAccessService folders;

    static final String SELECT_SQL = """
            select t.id, t.title, t.description, t.status, t.priority,
                   t.project_id, p.name as project_name,
                   t.assigned_to, au.full_name as assigned_to_name,
                   t.start_at, t.due_at,
                   t.created_at, t.created_by, cu.full_name as created_by_name,
                   t.resolved_at, t.resolved_by,
                   t.document_id, t.process_instance_id,
                   t.type, t.category, t.category_word, t.origin, t.location_text,
                   t.ouvrage_id, o.name as ouvrage_name,
                   t.responsible_party_id, rp.name as responsible_party_name,
                   t.resolution_note, t.closed_at, t.closed_by, t.is_private
            from ticket t
            left join project p on p.id = t.project_id
            left join app_user au on au.id = t.assigned_to
            left join app_user cu on cu.id = t.created_by
            left join ouvrage o on o.id = t.ouvrage_id
            left join party rp on rp.id = t.responsible_party_id
            """;

    // ══════════════════ 1. LIST WITH FILTERS ══════════════════

    /** Original 6-arg list (kept for backward compatibility; delegates with no type filter). */
    public List<TicketResponse> list(Authentication auth, UUID projectId, UUID assignedTo,
                                     String status, String priority, Boolean mine) {
        return list(auth, projectId, assignedTo, status, priority, mine, null);
    }

    public List<TicketResponse> list(Authentication auth, UUID projectId, UUID assignedTo,
                                     String status, String priority, Boolean mine, String type) {
        AppUser me = users.findByEmail(auth.getName()).orElseThrow();

        StringBuilder sql = new StringBuilder(SELECT_SQL).append(" where t.org_id = ?");
        List<Object> args = new ArrayList<>();
        args.add(me.getOrgId());

        if (projectId != null) { sql.append(" and t.project_id = ?"); args.add(projectId); }
        if (assignedTo != null) { sql.append(" and t.assigned_to = ?"); args.add(assignedTo); }
        if (status != null && !status.isBlank()) { sql.append(" and t.status = ?"); args.add(status.trim()); }
        if (priority != null && !priority.isBlank()) { sql.append(" and t.priority = ?"); args.add(priority.trim()); }
        if (type != null && !type.isBlank()) { sql.append(" and t.type = ?"); args.add(type.trim()); }
        if (Boolean.TRUE.equals(mine)) { sql.append(" and t.assigned_to = ?"); args.add(me.getId()); }
        // Central visibility rule (A4): one SQL fragment, never copied.
        String vis = readVisibilityFragment(me, args);
        if (vis != null) sql.append(vis);
        sql.append(" order by t.created_at desc");

        return jdbc.queryForList(sql.toString(), args.toArray()).stream()
                .map(TicketReads::toResponse).toList();
    }

    // ══════════════════ 2. GET ONE (null → 404) ══════════════════

    public TicketResponse get(Authentication auth, UUID id) {
        AppUser me = users.findByEmail(auth.getName()).orElseThrow();
        List<Map<String, Object>> rows = jdbc.queryForList(
                SELECT_SQL + " where t.id = ? and t.org_id = ?", id, me.getOrgId());
        if (rows.isEmpty()) return null;
        // Central visibility rule (A4): not readable -> null (controller maps to 404).
        Map<String, Object> row = rows.get(0);
        if (!canRead(me, row)) return null;
        return toResponse(row);
    }

    // ══════════════════ 6. LINKED DOCUMENTS ══════════════════

    /** Documents linked to this ticket (via document.ticket_id). */
    public List<Map<String, Object>> documentsOf(Authentication auth, UUID ticketId) {
        AppUser me = users.findByEmail(auth.getName()).orElseThrow();
        requireTicket(me, ticketId);
        return jdbc.queryForList("""
                select d.id, d.reference, d.title, d.doc_type, d.current_rev, d.status,
                       d.created_at, d.created_by, u.full_name as created_by_name
                from document d
                left join app_user u on u.id = d.created_by
                where d.ticket_id = ? and d.org_id = ? and d.deleted_at is null
                order by d.reference
                """, ticketId, me.getOrgId());
    }

    // ══════════════════ 7. CATALOG (labels for the UI) ══════════════════

    /** {@link TicketCatalog}. The frontend reads labels only from here. */
    public List<CatalogType> catalog() { return TicketCatalog.all(kinds.choices(tn.hydra.tenant.TenantContext.orgId())); }

    // ══════════════════ 8. SEARCH ══════════════════

    /** Same columns as SELECT_SQL plus a per-ticket photo_count (for the search result items). */
    static final String SEARCH_SELECT_SQL = SELECT_SQL.replace(
            "t.resolution_note, t.closed_at, t.closed_by",
            "t.resolution_note, t.closed_at, t.closed_by,\n"
                    + "                   (select count(*) from ticket_attachment ta where ta.ticket_id = t.id) as photo_count");

    /**
     * Paginated search. {@code mine} = assigned to me, or status RESOLVED and I am the creator. {@code status} = one status, or
     * ACTIVE, FREE or VERIFY ({@link TicketFilter}). {@code overdue} = due_at before today and status not in
     * CLOSED/CANCELLED/AS_BUILT. {@code q} = case-insensitive in title and location_text. Order: finished last, overdue first, then
     * due_at ascending, then created_at descending. {@code GET /api/tickets} (the old list) is left untouched.
     */
    public TicketSearchPage search(Authentication auth, UUID projectId, String type, String status,
                                   Boolean mine, Boolean overdue, String q, int page, int size) {
        AppUser me = users.findByEmail(auth.getName()).orElseThrow();
        int sz = Math.min(Math.max(size <= 0 ? 20 : size, 1), 50);
        int pg = Math.max(page, 0);

        StringBuilder where = new StringBuilder(" where t.org_id = ?");
        List<Object> args = new ArrayList<>();
        args.add(me.getOrgId());
        if (projectId != null) { where.append(" and t.project_id = ?"); args.add(projectId); }
        if (type != null && !type.isBlank()) { where.append(" and t.type = ?"); args.add(type.trim()); }
        where.append(TicketFilter.status(status, args, me));
        if (Boolean.TRUE.equals(mine)) {
            where.append(" and (t.assigned_to = ? or (t.status = 'RESOLVED' and t.created_by = ?))");
            args.add(me.getId()); args.add(me.getId());
        }
        if (Boolean.TRUE.equals(overdue)) {
            where.append(" and ").append(TicketFilter.LATE);
        }
        if (q != null && !q.isBlank()) {
            where.append(" and (lower(t.title) like lower(?) or lower(coalesce(t.location_text,'')) like lower(?))");
            String pat = "%" + q.trim() + "%";
            args.add(pat); args.add(pat);
        }
        // Central visibility rule (A4): one SQL fragment, never copied.
        String vis = readVisibilityFragment(me, args);
        if (vis != null) where.append(vis);

        Long total = jdbc.queryForObject("select count(*) from ticket t" + where, Long.class, args.toArray());
        List<Object> pageArgs = new ArrayList<>(args);
        pageArgs.add(sz);
        pageArgs.add(pg * sz);
        List<TicketSearchItem> items = jdbc.queryForList(
                SEARCH_SELECT_SQL + where + TicketFilter.ORDER + " limit ? offset ?",
                pageArgs.toArray()).stream().map(TicketReads::toSearchItem).toList();
        return new TicketSearchPage(items, total == null ? 0 : total, pg, sz);
    }

    // ══════════════════ 9. SUMMARY ══════════════════

    /**
     * Counts of not-closed, not-cancelled tickets. {@code projectId} optional =
     * all my projects (owner = all org projects; otherwise projects I'm a member
     * of). {@code toVerify} = RESOLVED tickets I may close (creator, or owner —
     * project-manager rule comes in T3).
     */
    public TicketSummary summary(Authentication auth, UUID projectId) {
        AppUser me = users.findByEmail(auth.getName()).orElseThrow();
        String scope = " where t.org_id = ? and t.status not in ('CLOSED','CANCELLED')";
        List<Object> scopeArgs = new ArrayList<>();
        scopeArgs.add(me.getOrgId());
        if (projectId != null) {
            scope += " and t.project_id = ?";
            scopeArgs.add(projectId);
        }
        // Central visibility rule (A4): one SQL fragment, never copied.
        String vis = readVisibilityFragment(me, scopeArgs);
        if (vis != null) scope += vis;

        long mineCount = count(scope + " and (t.assigned_to = ? or (t.status = 'RESOLVED' and t.created_by = ?))", append(append(scopeArgs, me.getId()), me.getId()));
        long overdueCount = count(scope + " and t.due_at is not null and t.due_at < current_date and t.status <> 'AS_BUILT'", scopeArgs);
        long toVerify = countAs("VERIFY", scope, scopeArgs, me), free = countAs("FREE", scope, scopeArgs, me);
        long openCount = count(scope + " and t.status = 'OPEN'", scopeArgs);
        long inProgressCount = count(scope + " and t.status = 'IN_PROGRESS'", scopeArgs);
        Map<String, Long> byType = new LinkedHashMap<>();
        for (TicketType tt : TicketType.values())
            byType.put(tt.name(), count(scope + " and t.type = ?", append(scopeArgs, tt.name())));
        return new TicketSummary(mineCount, overdueCount, toVerify, free, openCount, inProgressCount, byType);
    }

    /** The number of a filter: the same words as the list it opens. */
    long countAs(String filter, String scope, List<Object> scopeArgs, AppUser me) {
        List<Object> args = new ArrayList<>(scopeArgs);
        return count(scope + TicketFilter.status(filter, args, me), args);
    }

    long count(String whereClause, List<Object> args) {
        Long n = jdbc.queryForObject("select count(*) from ticket t" + whereClause, Long.class, args.toArray());
        return n == null ? 0 : n;
    }

    static List<Object> append(List<Object> base, Object extra) {
        List<Object> out = new ArrayList<>(base);
        out.add(extra);
        return out;
    }

    static TicketSearchItem toSearchItem(Map<String, Object> r) {
        Object pc = r.get("photo_count");
        return new TicketSearchItem(toResponse(r), pc == null ? 0 : ((Number) pc).longValue());
    }

    public List<TimelineEntry> timeline(Authentication auth, UUID id) {
        AppUser me = users.findByEmail(auth.getName()).orElseThrow();
        requireTicket(me, id);
        return jdbc.queryForList("""
                select tc.id, tc.kind, tc.body, tc.author_id, u.full_name as author_name,
                       (select r.code from user_role ur join role r on r.id = ur.role_id
                         where ur.user_id = tc.author_id order by r.code limit 1) as author_role,
                       tc.from_status, tc.to_status, tc.created_at
                from ticket_comment tc
                left join app_user u on u.id = tc.author_id
                where tc.ticket_id = ? and tc.org_id = ?
                order by tc.created_at, tc.id
                """, id, me.getOrgId()).stream().map(TicketReads::toTimelineEntry).toList();
    }

    // ── A4: central visibility rule (one Java method + one SQL fragment) ──

    /**
     * Central readability predicate (A4). A user can read a ticket if he is the
     * owner, the creator or the assignee; otherwise:
     * <ul>
     *   <li>TACHE private OR TACHE without project → creator/assignee only (already checked above → false).</li>
     *   <li>any ticket WITH a project → member of that project.</li>
     *   <li>non-TACHE WITHOUT a project → org-wide (today's rule; true).</li>
     * </ul>
     * Used by {@link #get}, {@link #requireReadAccess} and indirectly by
     * {@link #readVisibilityFragment} for list/search/summary.
     */
    boolean canRead(AppUser me, Map<String, Object> t) { return access.canRead(me, t); }

    /**
     * Central visibility SQL fragment (A4). Encodes the same predicate as
     * {@link #canRead}: owner sees all (returns null); otherwise creator OR
     * assignee OR (not-restricted-TACHE AND (no-project OR my-project)). Binds
     * the caller's id and accessible project ids into {@code args}.
     */
    String readVisibilityFragment(AppUser me, List<Object> args) {
        if (Boolean.TRUE.equals(me.getIsOwner())) return null;
        Set<UUID> accessible = new HashSet<>(jdbc.queryForList(
                "select p.id from project p where hydra_sees_project(p.id, ?, 'TICKET_READ')", UUID.class, me.getId()));
        StringBuilder sb = new StringBuilder(" and (t.created_by = ? or t.assigned_to = ?");
        args.add(me.getId()); args.add(me.getId());
        sb.append(" or (not (t.type = 'TACHE' and (t.is_private or t.project_id is null))");
        sb.append(" and (t.project_id is null");
        if (!accessible.isEmpty()) {
            sb.append(" or t.project_id in (");
            StringJoiner sj = new StringJoiner(",");
            for (UUID pid : accessible) { sj.add("?"); args.add(pid); }
            sb.append(sj).append(")");
        }
        sb.append(")))");
        return sb.toString();
    }

    /** Reusable project-access check: owner or project_member. Package-private so TicketPhotoService can call it. */
    void requireProjectAccess(AppUser me, UUID projectId) {
        if (projectId != null && !access.seesChantier(me, projectId))
            throw new AccessDeniedException("Accès non autorisé à ce projet");
    }

    /** Reusable read-access check (A4): throws AccessDeniedException when not readable. */
    void requireReadAccess(AppUser me, Map<String, Object> t) {
        if (!canRead(me, t))
            throw new AccessDeniedException("Accès non autorisé à ce signalement");
    }

    static TimelineEntry toTimelineEntry(Map<String, Object> r) {
        String from = (String) r.get("from_status");
        String to = (String) r.get("to_status");
        return new TimelineEntry(
                (UUID) r.get("id"),
                (String) r.get("kind"),
                (String) r.get("body"),
                (UUID) r.get("author_id"),
                (String) r.get("author_name"),
                (String) r.get("author_role"),
                from,
                to,
                from == null ? null : TicketStatus.from(from).label(),
                to == null ? null : TicketStatus.from(to).label(),
                toInstant(r.get("created_at")));
    }

    // ══════════════════ VALIDATION HELPERS ══════════════════

    /** Same-org ticket row or ResourceNotFoundException(TICKET_NOT_FOUND → 404 JSON). */
    Map<String, Object> requireTicket(AppUser me, UUID id) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "select id, title, status, type, project_id, assigned_to, created_by, resolved_by, is_private from ticket where id = ? and org_id = ?",
                id, me.getOrgId());
        if (rows.isEmpty())
            throw new ResourceNotFoundException("TICKET_NOT_FOUND", "Ticket introuvable");
        requireReadAccess(me, rows.get(0)); // who cannot read it cannot change it either
        return rows.get(0);
    }

    /** Re-read after this user's own write (already checked by requireTicket/requireProject): no membership check. */
    TicketResponse reload(UUID id, UUID orgId) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                SELECT_SQL + " where t.id = ? and t.org_id = ?", id, orgId);
        if (rows.isEmpty())
            throw new ResourceNotFoundException("TICKET_NOT_FOUND", "Ticket introuvable");
        return toResponse(rows.get(0));
    }

    // ══════════════════ HELPERS ══════════════════

    static TicketResponse toResponse(Map<String, Object> r) {
        String status = (String) r.get("status");
        String type = (String) r.get("type");
        TicketType tt = TicketType.from(type);
        TicketStatus ts = TicketStatus.from(status);
        String category = (String) r.get("category");
        LocalDate due = toLocalDate(r.get("due_at"));
        boolean overdue = due != null && due.isBefore(LocalDate.now())
                && !TERMINAL_NO_OVERDUE.contains(status);
        return new TicketResponse(
                (UUID) r.get("id"),
                (String) r.get("title"),
                (String) r.get("description"),
                status,
                (String) r.get("priority"),
                (UUID) r.get("project_id"),
                (String) r.get("project_name"),
                (UUID) r.get("assigned_to"),
                (String) r.get("assigned_to_name"),
                toLocalDate(r.get("start_at")),
                due,
                toInstant(r.get("created_at")),
                (UUID) r.get("created_by"),
                (String) r.get("created_by_name"),
                toInstant(r.get("resolved_at")),
                (UUID) r.get("resolved_by"),
                (UUID) r.get("document_id"),
                (UUID) r.get("process_instance_id"),
                type,
                tt.label(),
                category,
                r.get("category_word") instanceof String word ? word : tt.categoryLabel(category),
                (String) r.get("origin"),
                (String) r.get("location_text"),
                (UUID) r.get("ouvrage_id"),
                (String) r.get("ouvrage_name"),
                (UUID) r.get("responsible_party_id"),
                (String) r.get("responsible_party_name"),
                ts.label(),
                overdue,
                Boolean.TRUE.equals(r.get("is_private")));
    }

    static LocalDate toLocalDate(Object v) {
        if (v == null) return null;
        if (v instanceof LocalDate ld) return ld;
        if (v instanceof java.sql.Date d) return d.toLocalDate();
        if (v instanceof java.time.LocalDateTime ldt) return ldt.toLocalDate();
        if (v instanceof String s && !s.isBlank()) return LocalDate.parse(s.substring(0, 10));
        return null;
    }

    static Instant toInstant(Object v) {
        if (v instanceof Instant i) return i;
        if (v instanceof java.sql.Timestamp ts) return ts.toInstant();
        return null;
    }

    static boolean isBlank(String s) { return s == null || s.isBlank(); }

    static String jsonEscape(String s) {
        if (s == null) return "";
        return s.replace("\\", "\\\\").replace("\"", "\\\"");
    }
}
