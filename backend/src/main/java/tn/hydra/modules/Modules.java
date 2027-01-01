package tn.hydra.modules;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.audit.EventLogService;
import tn.hydra.exception.BadRequestException;
import tn.hydra.user.AppUser;
import tn.hydra.user.AppUserRepository;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** T411 (modules.md MO1 to MO8): which modules this company uses. No row means on. */
@Service
public class Modules {

    /** What is off now: the modules, and the authorities that go with them. */
    public record Off(Set<String> modules, Set<String> authorities) {
        static final Off NOTHING = new Off(Set.of(), Set.of());
        public boolean any() { return !modules.isEmpty(); }
    }

    /** waits: how many lines of « À faire » of the company belong to this module, counted only while it is on. */
    public record Line(String code, String label, String holds, String loses, boolean enabled, int waits, String changedBy, Instant changedAt) {}

    private record Row(boolean enabled, String by, Instant at) {}

    private final JdbcTemplate jdbc;
    private final EventLogService audit;
    private final AppUserRepository users;

    public Modules(JdbcTemplate jdbc, EventLogService audit, AppUserRepository users) {
        this.users = users;
        this.jdbc = jdbc;
        this.audit = audit;
    }

    AppUser me(Authentication auth) { return users.findByEmail(auth.getName()).orElseThrow(); }

    /** Asked at each call of the server, so a change is true at once for everybody: nothing is kept in memory. */
    public Off off(UUID org) {
        Set<String> modules = new HashSet<>(), rights = new HashSet<>();
        jdbc.query("select o.module, m.code from org_module o left join module_part m on m.module = o.module and m.kind = 'RIGHT' where o.org_id = ? and not o.enabled", rs -> {
            modules.add(rs.getString(1));
            if (rs.getString(2) != null) rights.add("PERM_" + rs.getString(2));
        }, org);
        return modules.isEmpty() ? Off.NOTHING : new Off(modules, rights);
    }

    public boolean isOff(UUID org, HydraModule module) { return off(org).modules().contains(module.name()); }

    /** True when this authority went away with a module, and not from the roles of the person. */
    public boolean takes(UUID org, String authority) { return authority != null && off(org).authorities().contains(authority); }

    @Transactional(readOnly = true)
    public List<Line> lines(UUID org, Map<String, Integer> waiting) {
        Map<String, Row> rows = new HashMap<>();
        jdbc.query("select o.module, o.enabled, u.full_name, o.changed_at from org_module o join app_user u on u.id = o.changed_by where o.org_id = ?",
                rs -> { rows.put(rs.getString(1), new Row(rs.getBoolean(2), rs.getString(3), rs.getTimestamp(4).toInstant())); }, org);
        Map<String, Integer> waits = new HashMap<>();
        jdbc.query("select module, code from module_part where kind = 'ACTION'", rs -> { waits.merge(rs.getString(1), waiting.getOrDefault(rs.getString(2), 0), Integer::sum); });
        List<Line> out = new ArrayList<>();
        for (HydraModule m : HydraModule.values()) {
            Row r = rows.get(m.name());
            boolean on = r == null || r.enabled();
            out.add(new Line(m.name(), m.label, m.holds, m.loses, on, on ? waits.getOrDefault(m.name(), 0) : 0, r == null ? null : r.by(), r == null ? null : r.at()));
        }
        return out;
    }

    /** MO3: nothing is deleted, nothing is stopped: on again, all is where it was. */
    @Transactional
    public void turn(UUID org, UUID person, String code, boolean on) {
        if (Arrays.stream(HydraModule.values()).noneMatch(m -> m.name().equals(code))) throw new BadRequestException("MODULE_UNKNOWN", "Cette partie de HYDRA n'existe pas.");
        int changed = on ? jdbc.update("update org_module set enabled = true, changed_by = ?, changed_at = now() where org_id = ? and module = ? and not enabled", person, org, code)
                : jdbc.update("""
                insert into org_module (org_id, module, enabled, changed_by) values (?, ?, false, ?)
                on conflict (org_id, module) do update set enabled = false, changed_by = excluded.changed_by, changed_at = now() where org_module.enabled
                """, org, code, person);
        if (changed > 0) audit.log(on ? "MODULE_ON" : "MODULE_OFF", "org_module", org, "{\"module\":\"" + code + "\"}");
    }
}
