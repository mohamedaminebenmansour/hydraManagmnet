package tn.hydra.process;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.common.ExcelTable;
import tn.hydra.exception.BadRequestException;
import tn.hydra.user.AppUser;
import tn.hydra.user.AppUserRepository;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.sql.Array;
import java.sql.Date;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Stream;

/**
 * T60 (D196, docs/modules/process/qui-bloque.md) « Qui bloque quoi »: every item that waits in the company, and who must act.
 * Read-only. The items and the people come from {@link MyActionsSql}, so an item leaves this page and « Mes actions » together.
 */
@Service
public class BlockersQuery {

    /** NOBODY: no active person may act. YOU: the gérant who reads. PERSON: one name. SHARED: several people, counted once. */
    public enum Kind { NOBODY, YOU, PERSON, SHARED }

    /** role: the role of the approvals, or the absence. amount: sum of the items that have one, null when none has. */
    public record Group(String key, Kind kind, String name, String note, long count, long late, Instant oldest, BigDecimal amount) {}

    public record GroupPage(List<Group> items, long total, int page, int size, long waiting, long late, long nobody, BigDecimal amount) {}

    /** why: for an item that nobody may do, the reason. */
    public record Item(String who, UUID stepInstanceId, UUID instanceId, UUID projectId, String projectName, String subjectType, UUID subjectId,
                       String subjectLabel, BigDecimal subjectAmount, String stepName, Instant startedAt, boolean late, String why) {}

    public record ItemPage(Group group, List<Item> items, long total, int page, int size) {}

    /** state: LATE, or STUCK = late or nobody can act. */
    public record Filter(UUID projectId, String type, String state, String q) {}

    /** For the home page: late or without anybody; how many are late; how many have nobody. */
    public record Stuck(long count, long late, long nobody, Instant oldest) {}

    static final String NOBODY = "NOBODY";
    private static final String BOX_LEFT = "BOX_LEFT";
    private static final ZoneId TUNIS = ZoneId.of("Africa/Tunis");
    /** Work given by a right: the gérant may always do it, so the gérant is named only when no other person can. */
    private static final List<String> BY_RIGHT = List.of("BANK_LINE", "BANK_REVIEW", "BANK_APPROVAL", "MONEY_CHECK", "MONEY_REQUEST", "CASH_GAP", "PARTY_RIB", "PAY_ACCOUNT", "SITE_ENTRY", "SITE_NEED", "VOICE", "PROBLEM", "ROLE_TO_NAME", "BILL_ISSUE", "BILL_FILE", "SUB_ATTACHMENT");

    private record Person(UUID id, String name, LocalDate absentUntil) {
        boolean absent() { return absentUntil != null; }
    }

    /** One item with the people who may act on it. */
    private record Waiting(Item item, String role, List<Person> people) {}

    private final JdbcTemplate jdbc;
    private final AppUserRepository users;

    public BlockersQuery(JdbcTemplate jdbc, AppUserRepository users) {
        this.jdbc = jdbc;
        this.users = users;
    }

    @Transactional(readOnly = true)
    public GroupPage groups(Authentication auth, Filter f, int page, int size) {
        AppUser me = gerant(auth);
        List<Waiting> all = read(me, f);
        List<Group> groups = groups(me, all);
        return new GroupPage(slice(groups, page, size), groups.size(), Math.max(page, 0), size(size), all.size(),
                all.stream().filter(w -> w.item().late()).count(), all.stream().filter(w -> w.people().isEmpty()).count(), amount(all));
    }

    @Transactional(readOnly = true)
    public ItemPage items(Authentication auth, String who, Filter f, int page, int size) {
        AppUser me = gerant(auth);
        List<Waiting> mine = read(me, f).stream().filter(w -> key(w.people()).equals(who)).toList();
        return new ItemPage(mine.isEmpty() ? null : groups(me, mine).getFirst(),
                slice(mine.stream().map(Waiting::item).toList(), page, size), mine.size(), Math.max(page, 0), size(size));
    }

    @Transactional(readOnly = true)
    public byte[] export(Authentication auth, String who, Filter f) {
        AppUser me = gerant(auth);
        List<Waiting> all = read(me, f).stream().filter(w -> who == null || who.isBlank() || key(w.people()).equals(who)).toList();
        Map<String, ExcelTable.Table> sheets = new LinkedHashMap<>();
        sheets.put("Qui bloque quoi", new ExcelTable.Table(new String[] {"Qui", "Rôle ou absence", "En attente", "En retard", "Le plus ancien", "Argent concerné (TND)"},
                groups(me, all).stream().map(g -> new Object[] {g.name(), g.note(), g.count(), g.late(), day(g.oldest()), g.amount()}).toList()));
        sheets.put("Éléments", new ExcelTable.Table(new String[] {"Qui", "À faire", "Document", "Chantier", "Montant (TND)", "Depuis le", "En retard", "Raison"},
                all.stream().map(Waiting::item).map(i -> new Object[] {i.who(), i.stepName(), i.subjectLabel(), i.projectName(), i.subjectAmount(),
                        day(i.startedAt()), i.late() ? "Oui" : "Non", i.why()}).toList()));
        return ExcelTable.write(sheets);
    }

    /** Null for anybody but the gérant: the line is not on their home page. */
    @Transactional(readOnly = true)
    public Stuck stuck(AppUser me) {
        if (!Boolean.TRUE.equals(me.getIsOwner())) return null;
        List<Waiting> all = read(me, new Filter(null, null, "STUCK", null));
        return new Stuck(all.size(), all.stream().filter(w -> w.item().late()).count(),
                all.stream().filter(w -> w.people().isEmpty()).count(), oldest(all));
    }

    // ── the items ───────────────────────────────────────────────────────────────────────────────────────────────

    /** Every item of the filter, the longest wait first. */
    private List<Waiting> read(AppUser me, Filter f) {
        String type = upper(f.type());
        if (type != null && !type.equals(BOX_LEFT) && !MyActionsService.TYPES.contains(type)) {
            throw new BadRequestException("TYPE_UNKNOWN", "Type inconnu : " + f.type());
        }
        String state = upper(f.state());
        if (state != null && !List.of("LATE", "STUCK").contains(state)) throw new BadRequestException("STATE_UNKNOWN", "État inconnu : " + f.state());
        String q = f.q() == null || f.q().isBlank() ? null : f.q().trim().toLowerCase(Locale.FRENCH);

        List<Waiting> found = new ArrayList<>(left(me));
        List<UUID> leftBoxes = found.stream().map(w -> w.item().subjectId()).toList();
        for (Waiting w : company(me, people(me))) {
            // The box of someone who left is one item (« à confier »), not also a count that nobody makes.
            if (!(w.people().isEmpty() && "CASH_COUNT".equals(w.item().subjectType()) && leftBoxes.contains(w.item().subjectId()))) found.add(w);
        }
        return found.stream()
                .filter(w -> type == null || type.equals(w.item().subjectType()))
                .filter(w -> f.projectId() == null || f.projectId().equals(w.item().projectId()))
                .filter(w -> state == null || w.item().late() || state.equals("STUCK") && w.people().isEmpty())
                .filter(w -> q == null || Stream.of(w.item().who(), w.item().subjectLabel(), w.item().projectName(), w.item().stepName())
                        .filter(Objects::nonNull).anyMatch(t -> t.toLowerCase(Locale.FRENCH).contains(q)))
                .sorted(Comparator.comparing((Waiting w) -> w.item().startedAt(), Comparator.nullsLast(Comparator.naturalOrder()))
                        .thenComparing(w -> w.item().stepInstanceId()))
                .toList();
    }

    /** For each item (type and id), the active people who may act. */
    private Map<String, List<Person>> people(AppUser me) {
        List<Object> args = new ArrayList<>();
        Map<UUID, Person> known = new HashMap<>();
        jdbc.query("select id, full_name, case when absent_until >= current_date then absent_until end from app_user where org_id = ? and is_active", rs -> {
            Date until = rs.getDate(3);
            known.put(rs.getObject(1, UUID.class), new Person(rs.getObject(1, UUID.class), rs.getString(2), until == null ? null : until.toLocalDate()));
        }, me.getOrgId());
        Map<String, List<Person>> out = new HashMap<>();
        jdbc.query(MyActionsSql.each(me, args) + """
                select subject_type, step_instance_id, array_agg(distinct person_id) from mine where bucket = 'TODO' group by 1, 2
                """, rs -> {
            out.put(rs.getString(1) + rs.getObject(2), mustAct(rs.getString(1), ids(rs.getArray(3)).stream().map(known::get).filter(Objects::nonNull).toList(), me));
        }, args.toArray());
        return out;
    }

    /**
     * Who is asked, among the people who may act: the present ones when there are some (so the substitute, not the person away),
     * then, for work given by a right, a colleague before the gérant.
     */
    private static List<Person> mustAct(String type, List<Person> may, AppUser me) {
        List<Person> here = may.stream().filter(p -> !p.absent()).toList();
        List<Person> asked = here.isEmpty() ? may : here;
        if (BY_RIGHT.contains(type) && asked.size() > 1) asked = asked.stream().filter(p -> !p.id().equals(me.getId())).toList();
        return asked.stream().sorted(Comparator.comparing(Person::name).thenComparing(Person::id)).toList();
    }

    private List<Waiting> company(AppUser me, Map<String, List<Person>> people) {
        List<Object> args = new ArrayList<>();
        return jdbc.query(MyActionsSql.company(me, args) + """
                select m.*, au.full_name as assignee, coalesce(au.is_active, false) as assignee_active,
                       pi.created_by is not null and hydra_holds_role(m.project_id, pi.created_by, m.assignee_role) as requester_has_role,
                       (select r.label from role r where r.code = m.assignee_role and (r.org_id is null or r.org_id = me.org_id)
                         order by r.org_id nulls last limit 1) as role_label,
                       (select c.handover_to from cash_count c where m.subject_type = 'CASH_SIGN' and c.id = m.step_instance_id) as next_holder
                  from me cross join mine m
                  left join process_step_instance psi on psi.id = m.step_instance_id and m.instance_id is not null
                  left join app_user au on au.id = psi.assignee_user_id
                  left join process_instance pi on pi.id = m.instance_id
                 where m.bucket = 'TODO'
                """, (rs, i) -> {
            List<Person> asked = people.getOrDefault(rs.getString("subject_type") + rs.getObject("step_instance_id"), List.of());
            UUID next = rs.getObject("next_holder", UUID.class);          // a handover has two signatures: the one who gives the box first
            if (asked.size() > 1 && next != null) asked = asked.stream().filter(p -> !p.id().equals(next)).toList();
            String role = rs.getString("role_label");
            return new Waiting(item(rs, name(asked, me), asked.isEmpty() ? why(rs, role) : null), role, asked);
        }, args.toArray());
    }

    /** T37 A11: a box whose holder has no account any more (same rule as {@code HeldMoney.leftBoxes}). Nobody counts it until it has a new holder. */
    private List<Waiting> left(AppUser me) {
        return jdbc.query("""
                select b.id, b.name, b.project_id, coalesce(p.name, 'Bureau'), u.full_name
                  from cash_pot b join app_user u on u.id = b.holder_id and u.is_active = false left join project p on p.id = b.project_id
                 where b.org_id = ? and b.active
                """, (rs, i) -> new Waiting(new Item(name(List.of(), me), rs.getObject(1, UUID.class), null, rs.getObject(3, UUID.class), rs.getString(4),
                BOX_LEFT, rs.getObject(1, UUID.class), rs.getString(2), null, "Caisse à confier à quelqu'un d'autre", null, false,
                rs.getString(5) + " n'a plus de compte"), null, List.of()), me.getOrgId());
    }

    private static Item item(ResultSet rs, String who, String why) throws SQLException {
        return new Item(who, rs.getObject("step_instance_id", UUID.class), rs.getObject("instance_id", UUID.class), rs.getObject("project_id", UUID.class),
                rs.getString("project_name"), rs.getString("subject_type"), rs.getObject("subject_id", UUID.class),
                rs.getString("subject_label") == null ? rs.getString("template_name") : rs.getString("subject_label"), rs.getBigDecimal("subject_amount"),
                rs.getString("step_name"), rs.getTimestamp("started_at") == null ? null : rs.getTimestamp("started_at").toInstant(), rs.getBoolean("late"), why);
    }

    private static String why(ResultSet rs, String role) throws SQLException {
        String assignee = rs.getString("assignee");
        if (assignee != null) {
            return rs.getBoolean("assignee_active") ? assignee + " a fait la demande et ne peut pas la valider"
                    : assignee + " n'a plus de compte et n'a pas de remplaçant";
        }
        if (rs.getObject("instance_id") != null) {
            String named = role == null ? "ce rôle" : "le rôle « " + role + " »";
            return rs.getBoolean("requester_has_role") ? "Seul le demandeur a " + named + " sur ce chantier" : "Personne n'a " + named + " sur ce chantier";
        }
        return switch (rs.getString("subject_type")) {
            case "CASH_TRANSIT", "CASH_COUNT", "CASH_SIGN" -> "La caisse n'a pas de responsable avec un compte actif";
            case "CASH_TO_FIX", "ORDER_TO_FIX", "NEED_WHY", "VOICE_REPLY" -> "Le demandeur n'a plus de compte";
            default -> "Il faut une deuxième personne avec ce droit";
        };
    }

    // ── the people ──────────────────────────────────────────────────────────────────────────────────────────────

    /** « Personne ne peut agir » first, then the longest wait. */
    private static List<Group> groups(AppUser me, List<Waiting> all) {
        Map<String, List<Waiting>> byWho = new LinkedHashMap<>();
        for (Waiting w : all) byWho.computeIfAbsent(key(w.people()), k -> new ArrayList<>()).add(w);
        return byWho.entrySet().stream().map(e -> group(e.getKey(), e.getValue(), me))
                .sorted(Comparator.comparing((Group g) -> g.kind() != Kind.NOBODY)
                        .thenComparing(Group::oldest, Comparator.nullsLast(Comparator.naturalOrder())).thenComparing(Group::name)).toList();
    }

    private static Group group(String key, List<Waiting> items, AppUser me) {
        List<Person> people = items.getFirst().people();
        Kind kind = people.isEmpty() ? Kind.NOBODY : people.size() > 1 ? Kind.SHARED
                : people.getFirst().id().equals(me.getId()) ? Kind.YOU : Kind.PERSON;
        return new Group(key, kind, name(people, me), note(kind, people, items), items.size(), items.stream().filter(w -> w.item().late()).count(),
                oldest(items), amount(items));
    }

    /** The same people are the same line, whatever the kind of work. */
    private static String key(List<Person> people) {
        if (people.isEmpty()) return NOBODY;
        if (people.size() == 1) return people.getFirst().id().toString();
        String ids = String.join(" ", people.stream().map(p -> p.id().toString()).sorted().toList());
        return UUID.nameUUIDFromBytes(ids.getBytes(StandardCharsets.UTF_8)).toString();
    }

    private static String name(List<Person> people, AppUser me) {
        if (people.isEmpty()) return "Personne ne peut agir";
        List<String> names = people.stream().map(p -> p.id().equals(me.getId()) ? "vous" : p.name()).toList();
        int n = names.size();
        String text = n == 1 ? names.getFirst()
                : n <= 3 ? String.join(", ", names.subList(0, n - 1)) + " ou " + names.getLast()
                : names.get(0) + ", " + names.get(1) + " ou " + (n - 2) + " autres";
        return text.startsWith("vous") ? "V" + text.substring(1) : text;
    }

    private static String note(Kind kind, List<Person> people, List<Waiting> items) {
        if (kind == Kind.NOBODY) return "À débloquer : donner le rôle ou nommer quelqu'un";
        List<Person> away = people.stream().filter(Person::absent).toList();
        if (!away.isEmpty()) {
            LocalDate back = away.stream().map(Person::absentUntil).min(Comparator.naturalOrder()).orElseThrow();
            return "Absent jusqu'au " + String.format("%02d/%02d/%d", back.getDayOfMonth(), back.getMonthValue(), back.getYear());
        }
        List<String> roles = items.stream().map(Waiting::role).filter(Objects::nonNull).distinct().sorted().toList();
        return roles.isEmpty() ? null : String.join(", ", roles);
    }

    private static BigDecimal amount(Collection<Waiting> items) {
        return items.stream().map(w -> w.item().subjectAmount()).filter(Objects::nonNull).map(BigDecimal::abs).reduce(BigDecimal::add).orElse(null);
    }

    private static Instant oldest(Collection<Waiting> items) {
        return items.stream().map(w -> w.item().startedAt()).filter(Objects::nonNull).min(Comparator.naturalOrder()).orElse(null);
    }

    // ── small things ────────────────────────────────────────────────────────────────────────────────────────────

    /** The page names colleagues and their delays: for the gérant only, whatever the rights of the role. */
    private AppUser gerant(Authentication auth) {
        AppUser me = users.findByEmail(auth.getName()).orElseThrow(() -> new IllegalStateException("Unknown user: " + auth.getName()));
        if (!Boolean.TRUE.equals(me.getIsOwner())) throw new AccessDeniedException("Page réservée au gérant.");
        return me;
    }

    private static <T> List<T> slice(List<T> rows, int page, int size) {
        return rows.stream().skip((long) Math.max(page, 0) * size(size)).limit(size(size)).toList();
    }

    private static int size(int size) { return size <= 0 || size > 200 ? 50 : size; }

    private static List<UUID> ids(Array a) throws SQLException { return List.of((UUID[]) a.getArray()); }

    private static String upper(String s) { return s == null || s.isBlank() ? null : s.trim().toUpperCase(Locale.ROOT); }

    private static LocalDate day(Instant t) { return t == null ? null : LocalDate.ofInstant(t, TUNIS); }
}
