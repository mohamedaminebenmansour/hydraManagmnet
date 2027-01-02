package tn.hydra.process;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import tn.hydra.common.ExcelTable;
import tn.hydra.exception.BadRequestException;
import tn.hydra.user.AppUser;
import tn.hydra.user.AppUserRepository;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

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

    public record ActionPage(List<Action> items, long total, int page, int size, long todo, long late, long done, List<Family> families) {}

    /** T289: one word above the list, « Problèmes », « Voix », « Argent »: how many wait in this tab, and how many are late. */
    public record Family(String code, long count, long late) {}

    /** Every kind has one family; what is not named here is money. */
    private static final Map<String, List<String>> FAMILIES = new LinkedHashMap<>();
    static final String MONEY = "MONEY";
    static {
        FAMILIES.put("PROBLEM", List.of("PROBLEM", "TICKET"));
        FAMILIES.put("VOICE", List.of("VOICE", "VOICE_REPLY"));
        FAMILIES.put("NEED", List.of("SITE_REQUEST", "SITE_NEED", "NEED_WHY"));
        FAMILIES.put("ENTRY", List.of("SITE_ENTRY"));
        FAMILIES.put("ORDER", List.of("PURCHASE_ORDER", "ORDER_TO_FIX"));
    }

    static final Set<String> TYPES = Set.of("PURCHASE_ORDER", "CASH_MOVEMENT", "TICKET", "CASH_TRANSIT", "BANK_LINE", "BANK_REVIEW", "BANK_APPROVAL",
            "MONEY_CHECK", "MONEY_REQUEST", "CASH_COUNT", "CASH_SIGN", "CASH_GAP", "PARTY_RIB", "PAY_ACCOUNT", "SITE_ENTRY", "SITE_REQUEST", "SITE_NEED", "NEED_WHY", "VOICE", "VOICE_REPLY", "CASH_TO_FIX", "ORDER_TO_FIX", "PROBLEM", "ROLE_TO_NAME", "BILL_ISSUE", "BILL_FILE", "SUB_ATTACHMENT", "SUB_RETENTION");

    private static final ZoneId TUNIS = ZoneId.of("Africa/Tunis");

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
        return list(auth, new Filter(tab, q, type, null, others), page, size);
    }

    /** family: one word of {@link Family}; others: see above. */
    public record Filter(String tab, String q, String type, String family, boolean others) {}

    public ActionPage list(Authentication auth, Filter f, int page, int size) {
        AppUser me = me(auth);
        Tab t = tab(f.tab());
        if (page < 0) page = 0;
        if (size <= 0 || size > 200) size = 50;

        List<Object> args = new ArrayList<>();
        String base = MyActionsSql.mine(me, args);
        List<Object> fargs = new ArrayList<>();
        String filter = where(f, fargs);

        List<Object> countArgs = new ArrayList<>(args);
        countArgs.addAll(fargs);
        long[] counts = jdbc.queryForObject(base + """
                select count(*) filter (where bucket = 'TODO'),
                       count(*) filter (where bucket = 'TODO' and late),
                       count(*) filter (where bucket = 'DONE')
                  from mine""" + filter,
                (rs, i) -> new long[] {rs.getLong(1), rs.getLong(2), rs.getLong(3)}, countArgs.toArray());
        if (counts == null) counts = new long[3];

        List<Object> pageArgs = new ArrayList<>(countArgs);
        pageArgs.add(size);
        pageArgs.add((long) page * size);
        List<Action> items = jdbc.query(base + " select * from mine" + filter + in(t) + order(t)
                        + " limit ? offset ?",
                MyActionsService::action,
                pageArgs.toArray());

        long total = switch (t) {
            case TODO -> counts[0];
            case LATE -> counts[1];
            case DONE -> counts[2];
        };
        return new ActionPage(items, total, page, size, counts[0], counts[1], counts[2], families(me, f, t));
    }

    /** T289: the lines of the filter, the payments and the orders included. */
    public byte[] export(Authentication auth, Filter f) {
        Tab t = tab(f.tab());
        List<Object> args = new ArrayList<>();
        String base = MyActionsSql.mine(me(auth), args), filter = where(new Filter(f.tab(), f.q(), f.type(), f.family(), false), args);
        List<Object[]> rows = jdbc.query(base + " select * from mine" + filter + in(t) + order(t) + " limit 20000", MyActionsService::action, args.toArray()).stream()
                .map(a -> new Object[] {a.templateName(), a.stepName(), a.subjectLabel(), a.projectName(), a.subjectAmount(), day(a.startedAt()), day(a.completedAt()), a.late() ? "Oui" : ""}).toList();
        return ExcelTable.write("Mes actions", new String[] {"Type", "À faire", "Document", "Chantier", "Montant (TND)", "Depuis le", "Fait le", "En retard"}, rows);
    }

    private static String in(Tab t) {
        return switch (t) {
            case TODO -> " and bucket = 'TODO'";
            case LATE -> " and bucket = 'TODO' and late";
            case DONE -> " and bucket = 'DONE'";
        };
    }

    private static String order(Tab t) {
        return (t == Tab.DONE ? " order by completed_at desc nulls last" : " order by started_at asc nulls last") + ", step_instance_id";
    }

    private static String where(Filter f, List<Object> args) {
        StringBuilder w = new StringBuilder(" where true");
        if (f.type() != null && !f.type().isBlank()) {
            String type = f.type().trim().toUpperCase(Locale.ROOT);
            if (!TYPES.contains(type)) throw new BadRequestException("TYPE_UNKNOWN", "Type inconnu : " + f.type());
            w.append(" and subject_type = ?");
            args.add(type);
        }
        if (f.family() != null && !f.family().isBlank()) {
            String family = f.family().trim().toUpperCase(Locale.ROOT);
            if (!MONEY.equals(family) && !FAMILIES.containsKey(family)) throw new BadRequestException("FAMILY_UNKNOWN", "Famille inconnue : " + f.family());
            List<String> kinds = MONEY.equals(family) ? FAMILIES.values().stream().flatMap(List::stream).toList() : FAMILIES.get(family);
            w.append(MONEY.equals(family) ? " and not (subject_type = any (?))" : " and subject_type = any (?)");
            args.add(kinds.toArray(String[]::new));
        }
        if (f.others()) {
            w.append(" and not (bucket = 'TODO' and subject_type = any (?))");
            args.add(DecisionQuery.TYPES.toArray(String[]::new));
        }
        if (f.q() != null && !f.q().isBlank()) {
            w.append(" and lower(coalesce(subject_label, '') || ' ' || project_name || ' ' || step_name) like ?");
            args.add("%" + f.q().trim().toLowerCase(Locale.ROOT).replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%");
        }
        return w.toString();
    }

    /** The families of the tab and the search, whatever family or kind is chosen: the numbers do not move when one is pressed. Only those that have a line. */
    private List<Family> families(AppUser me, Filter f, Tab t) {
        List<Object> args = new ArrayList<>();
        Map<String, long[]> found = new HashMap<>();
        jdbc.query(MyActionsSql.mine(me, args) + " select subject_type, count(*), count(*) filter (where bucket = 'TODO' and late) from mine" + where(new Filter(null, f.q(), null, null, false), args) + in(t)
                + " group by subject_type", rs -> {
            String type = rs.getString(1);
            String family = FAMILIES.entrySet().stream().filter(e -> e.getValue().contains(type)).map(Map.Entry::getKey).findFirst().orElse(MONEY);
            long[] n = found.computeIfAbsent(family, k -> new long[2]);
            n[0] += rs.getLong(2);
            n[1] += rs.getLong(3);
        }, args.toArray());
        return Stream.concat(FAMILIES.keySet().stream(), Stream.of(MONEY)).filter(found::containsKey).map(k -> new Family(k, found.get(k)[0], found.get(k)[1])).toList();
    }

    private static LocalDate day(Instant at) {
        return at == null ? null : LocalDate.ofInstant(at, TUNIS);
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
