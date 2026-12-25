package tn.hydra.process;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import tn.hydra.exception.BadRequestException;
import tn.hydra.user.AppUser;
import tn.hydra.user.AppUserRepository;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/**
 * F7 (doc 36 NOT-B, FRONT-FOUNDATION « Mes actions »): what waits for me, as a server-side list.
 * <ul>
 *   <li>TODO = pending visas I may give (same rules as {@code ProcessService.listMyTasks}: assigned to me, or to my
 *       role on a chantier where I am a member, or as the substitute of an absent person; the owner sees all),
 *       <b>minus my own requests</b> (D135: nobody approves their own request).</li>
 *   <li>LATE = TODO past the step's {@code due_days}. DONE = steps I approved or refused.</li>
 * </ul>
 * An action disappears for everyone as soon as one person does it (NOT-D): it is read from the step status.
 */
@Service
public class MyActionsService {

    public enum Tab { TODO, LATE, DONE }

    public record Action(UUID stepInstanceId, UUID instanceId, UUID projectId, String projectName,
                         String subjectType, UUID subjectId, String subjectLabel, BigDecimal subjectAmount,
                         String templateName, String stepName, String stepStatus, String assigneeRole,
                         Instant startedAt, Instant completedAt, boolean late) {}

    public record ActionPage(List<Action> items, long total, int page, int size, long todo, long late, long done) {}

    static final Set<String> TYPES = Set.of("PURCHASE_ORDER", "CASH_MOVEMENT", "TICKET", "CASH_TRANSIT", "BANK_LINE", "BANK_REVIEW", "BANK_APPROVAL",
            "MONEY_CHECK", "MONEY_REQUEST", "CASH_COUNT", "CASH_SIGN", "CASH_GAP", "PARTY_RIB", "SITE_ENTRY", "SITE_REQUEST", "SITE_NEED", "NEED_WHY", "VOICE", "VOICE_REPLY", "CASH_TO_FIX", "ORDER_TO_FIX");

    private final JdbcTemplate jdbc;
    private final AppUserRepository users;

    public MyActionsService(JdbcTemplate jdbc, AppUserRepository users) {
        this.jdbc = jdbc;
        this.users = users;
    }

    public ActionPage list(Authentication auth, String tab, String q, String type, int page, int size) {
        return list(auth, tab, q, type, false, page, size);
    }

    /** others (T69): without the approvals shown with their buttons above the list ({@link DecisionQuery}). */
    public ActionPage list(Authentication auth, String tab, String q, String type, boolean others, int page, int size) {
        AppUser me = me(auth);
        Tab t = tab(tab);
        if (page < 0) page = 0;
        if (size <= 0 || size > 200) size = 50;

        List<Object> args = new ArrayList<>();
        String base = MyActionsSql.mine(me, args);
        StringBuilder filter = new StringBuilder(" where true");
        List<Object> fargs = new ArrayList<>();
        if (type != null && !type.isBlank()) {
            String ty = type.trim().toUpperCase(Locale.ROOT);
            if (!TYPES.contains(ty)) throw new BadRequestException("TYPE_UNKNOWN", "Type inconnu : " + type);
            filter.append(" and subject_type = ?");
            fargs.add(ty);
        }
        if (others) {
            filter.append(" and not (bucket = 'TODO' and subject_type = any (?))");
            fargs.add(DecisionQuery.TYPES.toArray(String[]::new));
        }
        if (q != null && !q.isBlank()) {
            filter.append(" and lower(coalesce(subject_label, '') || ' ' || project_name || ' ' || step_name) like ?");
            fargs.add("%" + q.trim().toLowerCase(Locale.ROOT)
                    .replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%");
        }

        List<Object> countArgs = new ArrayList<>(args);
        countArgs.addAll(fargs);
        long[] counts = jdbc.queryForObject(base + """
                select count(*) filter (where bucket = 'TODO'),
                       count(*) filter (where bucket = 'TODO' and late),
                       count(*) filter (where bucket = 'DONE')
                  from mine""" + filter,
                (rs, i) -> new long[] {rs.getLong(1), rs.getLong(2), rs.getLong(3)}, countArgs.toArray());
        if (counts == null) counts = new long[3];

        String tabCond = switch (t) {
            case TODO -> " and bucket = 'TODO'";
            case LATE -> " and bucket = 'TODO' and late";
            case DONE -> " and bucket = 'DONE'";
        };
        String order = t == Tab.DONE ? " order by completed_at desc nulls last" : " order by started_at asc nulls last";
        List<Object> pageArgs = new ArrayList<>(countArgs);
        pageArgs.add(size);
        pageArgs.add((long) page * size);
        List<Action> items = jdbc.query(base + " select * from mine" + filter + tabCond + order + ", step_instance_id"
                        + " limit ? offset ?",
                MyActionsService::action,
                pageArgs.toArray());

        long total = switch (t) {
            case TODO -> counts[0];
            case LATE -> counts[1];
            case DONE -> counts[2];
        };
        return new ActionPage(items, total, page, size, counts[0], counts[1], counts[2]);
    }

    /** The bell: number of actions waiting for me (TODO). */
    public long count(Authentication auth) {
        AppUser me = me(auth);
        List<Object> args = new ArrayList<>();
        Long n = jdbc.queryForObject(MyActionsSql.mine(me, args) + " select count(*) from mine where bucket = 'TODO'",
                Long.class, args.toArray());
        return n == null ? 0 : n;
    }

    /** One kind of action waiting for me: how many, how many late, since when; the ids only when there is a single one. */
    public record Group(String type, long count, long late, Instant oldest, UUID stepInstanceId, UUID instanceId, UUID subjectId) {}

    /** T19: the same actions as the bell, one line per kind, for the home page. */
    public List<Group> groups(Authentication auth) {
        List<Object> args = new ArrayList<>();
        return jdbc.query(MyActionsSql.mine(me(auth), args) + """
                select subject_type, count(*), count(*) filter (where late), min(started_at),
                       (array_agg(step_instance_id))[1], (array_agg(instance_id))[1], (array_agg(subject_id))[1]
                  from mine where bucket = 'TODO' group by subject_type
                """, (rs, i) -> {
                    boolean one = rs.getLong(2) == 1;
                    return new Group(rs.getString(1), rs.getLong(2), rs.getLong(3), instant(rs.getTimestamp(4)),
                            one ? rs.getObject(5, UUID.class) : null, one ? rs.getObject(6, UUID.class) : null,
                            one ? rs.getObject(7, UUID.class) : null);
                }, args.toArray());
    }

    /** T30 (TB7): the decisions waiting for me among these kinds, the largest amount first, then the oldest. */
    public List<Action> biggest(Authentication auth, List<String> types, int limit) {
        List<Object> args = new ArrayList<>();
        String base = MyActionsSql.mine(me(auth), args);
        args.add(types.toArray(String[]::new));
        args.add(limit);
        return jdbc.query(base + " select * from mine where bucket = 'TODO' and subject_type = any (?)"
                        + " order by subject_amount desc nulls last, started_at asc nulls last, step_instance_id limit ?",
                MyActionsService::action,
                args.toArray());
    }

    private static Action action(ResultSet rs, int i) throws SQLException {
        return new Action(rs.getObject("step_instance_id", UUID.class), rs.getObject("instance_id", UUID.class),
                rs.getObject("project_id", UUID.class), rs.getString("project_name"), rs.getString("subject_type"), rs.getObject("subject_id", UUID.class),
                rs.getString("subject_label"), rs.getBigDecimal("subject_amount"), rs.getString("template_name"), rs.getString("step_name"),
                rs.getString("step_status"), rs.getString("assignee_role"), instant(rs.getTimestamp("started_at")),
                instant(rs.getTimestamp("completed_at")), rs.getBoolean("late"));
    }

    private static Tab tab(String tab) {
        if (tab == null || tab.isBlank()) return Tab.TODO;
        try {
            return Tab.valueOf(tab.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new BadRequestException("TAB_UNKNOWN", "Onglet inconnu : " + tab);
        }
    }

    private static Instant instant(Timestamp t) {
        return t == null ? null : t.toInstant();
    }

    private AppUser me(Authentication auth) {
        return users.findByEmail(auth.getName())
                .orElseThrow(() -> new IllegalStateException("Unknown user: " + auth.getName()));
    }
}
