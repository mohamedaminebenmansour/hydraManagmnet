package tn.hydra.audit;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import tn.hydra.common.ExcelTable;
import tn.hydra.timeline.JournalChanges;
import tn.hydra.user.AppUserRepository;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/** T222: the journal of the company, filtered, paged, counted and exported by the server. A day is a day of Tunisia. */
@Service
public class JournalQuery {

    private static final ZoneId TUNIS = ZoneId.of("Africa/Tunis");
    private static final int EXCEL = 20_000;

    public record Filter(UUID userId, LocalDate from, LocalDate to, String action, String entityType, String q) {}

    /** changes: before and after, in words (T345). closed: this person may not open the record. */
    public record Line(Long id, Instant createdAt, UUID userId, String userEmail, String userFullName, String action, String entityType, UUID entityId, String details, List<String> changes, boolean closed) {}

    public record Page(List<Line> items, long total, int page, int size) {}

    private final JdbcTemplate jdbc;

    private final AppUserRepository users;
    private final JournalChanges changes;

    public JournalQuery(JdbcTemplate jdbc, AppUserRepository users, JournalChanges changes) {
        this.changes = changes;
        this.jdbc = jdbc;
        this.users = users;
    }

    UUID org(Authentication auth) { return users.findByEmail(auth.getName()).orElseThrow().getOrgId(); }

    public Page page(UUID org, Filter f, int page, int size) {
        int p = Math.max(page, 0), s = Math.clamp(size, 1, 200);
        List<Object> args = new ArrayList<>();
        String where = where(org, f, args);
        return new Page(rows(where + " order by e.created_at desc, e.id desc limit " + s + " offset " + (long) p * s, args),
                jdbc.queryForObject("select count(*)" + where, Long.class, args.toArray()), p, s);
    }

    public byte[] excel(UUID org, Filter f) {
        List<Object> args = new ArrayList<>();
        String where = where(org, f, args);
        DateTimeFormatter hour = DateTimeFormatter.ofPattern("HH:mm").withZone(TUNIS);
        List<Object[]> rows = rows(where + " order by e.created_at desc, e.id desc limit " + EXCEL, args).stream()
                .map(e -> new Object[] {LocalDate.ofInstant(e.createdAt(), TUNIS), hour.format(e.createdAt()), e.userFullName() == null ? "HYDRA" : e.userFullName(), JournalWords.action(e.action()), JournalWords.entity(e.entityType()),
                        said(e)}).toList();
        return ExcelTable.write("Journal", new String[] {"Jour", "Heure", "Qui", "Action", "Sur quoi", "Détails"}, rows);
    }

    /** The same words as the screen: a line that has nothing to show says so. */
    private static String said(Line e) {
        List<String> all = new ArrayList<>(e.changes());
        String facts = JournalWords.details(e.details());
        if (!facts.isEmpty()) all.addFirst(facts);
        if (e.closed()) all.add("Le détail est réservé à qui ouvre la fiche");
        return all.isEmpty() ? "Rien de plus n'est noté" : String.join(" · ", all);
    }

    private List<Line> rows(String tail, List<Object> args) {
        List<AuditService.EventResponse> events = jdbc.query("select e.id, e.created_at, e.user_id, u.email, u.full_name, e.action, e.entity_type, e.entity_id, e.details::text" + tail,
                (rs, i) -> new AuditService.EventResponse(rs.getLong(1), rs.getTimestamp(2).toInstant(), rs.getObject(3, UUID.class), rs.getString(4), rs.getString(5), rs.getString(6), rs.getString(7),
                        rs.getObject(8, UUID.class), rs.getString(9)), args.toArray());
        Map<Long, JournalChanges.Seen> seen = changes.of(SecurityContextHolder.getContext().getAuthentication(), events.stream().map(e -> new JournalChanges.Act(e.id(), e.createdAt(), e.entityType(), e.entityId())).toList());
        return events.stream().map(e -> {
            JournalChanges.Seen s = seen.get(e.id());
            return new Line(e.id(), e.createdAt(), e.userId(), e.userEmail(), e.userFullName(), e.action(), e.entityType(), e.entityId(), e.details(), s == null ? List.of() : s.changes(), s != null && s.closed());
        }).toList();
    }

    private static String where(UUID org, Filter f, List<Object> args) {
        StringBuilder w = new StringBuilder(" from event_log e left join app_user u on u.id = e.user_id where e.org_id = ?");
        args.add(org);
        if (f.userId() != null) { w.append(" and e.user_id = ?"); args.add(f.userId()); }
        if (given(f.action())) { w.append(" and e.action = ?"); args.add(f.action().trim()); }
        if (given(f.entityType())) { w.append(" and e.entity_type = ?"); args.add(f.entityType().trim()); }
        if (f.from() != null) { w.append(" and e.created_at >= ?"); args.add(Timestamp.from(f.from().atStartOfDay(TUNIS).toInstant())); }
        if (f.to() != null) { w.append(" and e.created_at < ?"); args.add(Timestamp.from(f.to().plusDays(1).atStartOfDay(TUNIS).toInstant())); }
        if (given(f.q())) {
            List<String> said = JournalWords.actionsSaying(f.q());
            w.append(" and (lower(concat_ws(' ', u.full_name, e.details::text)) like ? or e.action = any(string_to_array(?, ',')))");
            args.add("%" + f.q().trim().toLowerCase(Locale.ROOT).replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%");
            args.add(String.join(",", said));
        }
        return w.toString();
    }

    private static boolean given(String s) { return s != null && !s.isBlank(); }
}
