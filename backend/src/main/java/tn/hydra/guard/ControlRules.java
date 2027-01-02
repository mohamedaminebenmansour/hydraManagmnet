package tn.hydra.guard;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.audit.EventLogService;
import tn.hydra.exception.BadRequestException;
import tn.hydra.user.AppUser;
import tn.hydra.user.AppUserRepository;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** CT1, CT2: what each company does with each check. Without a row, the value of the first day written in {@link Control}. */
@Service
public class ControlRules {

    public record Rule(Control control, Control.Mode mode, BigDecimal fromAmount, BigDecimal limit) {}

    /** One line of the settings screen. advice (T433): why a reason is better than a warning, null when it is already asked. useless (T385): how many times « Pas utile » was said in 90 days on the warning it makes. */
    public record Setting(Control code, Control.Group group, String label, String help, Control.Mode mode, BigDecimal fromAmount, String limitLabel, String limitUnit,
                          BigDecimal limit, boolean changed, boolean warnOnly, boolean neverBlocks, boolean maySecond, boolean hasAmount, int useless, String advice) {}

    /** CT4: somebody went on although a check had something to say. */
    public record Pass(UUID id, Control code, String label, String message, String reason, String by, OffsetDateTime at, String project) {}

    private static final BigDecimal MAX_AMOUNT = new BigDecimal("1000000000");
    private static final BigDecimal MAX_LIMIT = new BigDecimal("3650");

    private final JdbcTemplate jdbc;
    private final EventLogService audit;
    private final AppUserRepository users;

    public ControlRules(JdbcTemplate jdbc, EventLogService audit, AppUserRepository users) {
        this.jdbc = jdbc;
        this.audit = audit;
        this.users = users;
    }

    /** Who is asking. */
    AppUser me(Authentication auth) {
        return users.findByEmail(auth.getName()).orElseThrow(() -> new IllegalStateException("Unknown user"));
    }

    /** What applies now. T411 (modules.md MO5): a check that asks for something of a module that is off says nothing, or nobody could ever answer it. The setting stays. */
    public Map<Control, Rule> of(UUID orgId) {
        Map<Control, Rule> out = saved(orgId);
        jdbc.query("select distinct m.code from org_module o join module_part m on m.module = o.module and m.kind = 'CONTROL' where o.org_id = ? and not o.enabled", rs -> {
            out.computeIfPresent(Control.valueOf(rs.getString(1)), (c, r) -> new Rule(c, Control.Mode.OFF, r.fromAmount(), r.limit()));
        }, orgId);
        return out;
    }

    private Map<Control, Rule> saved(UUID orgId) {
        Map<Control, Rule> out = new EnumMap<>(Control.class);
        for (Control c : Control.values()) out.put(c, new Rule(c, c.mode, c.fromAmount, c.limit));
        jdbc.query("select code, mode, from_amount, limit_value from control_rule where org_id = ?", rs -> {
            String code = rs.getString(1);
            for (Control c : Control.values()) {      // a check that no longer exists is passed over
                if (c.name().equals(code)) {
                    out.put(c, new Rule(c, Control.Mode.valueOf(rs.getString(2)), rs.getBigDecimal(3), c.limitLabel == null ? null : rs.getBigDecimal(4) == null ? c.limit : rs.getBigDecimal(4)));
                }
            }
        }, orgId);
        return out;
    }

    public BigDecimal limit(UUID orgId, Control c) {
        return of(orgId).get(c).limit();
    }

    @Transactional(readOnly = true)
    public List<Setting> settings(AppUser me) {
        Map<Control, Rule> rules = saved(me.getOrgId());
        Map<String, Integer> useless = new HashMap<>();
        jdbc.query("select kind, count(*) from warning_word where org_id = ? and taken_back_at is null and said_at > now() - interval '90 days' group by kind", rs -> { useless.put(rs.getString(1), rs.getInt(2)); }, me.getOrgId());
        return Arrays.stream(Control.values()).map(c -> {
            Rule r = rules.get(c);
            boolean changed = r.mode() != c.mode || r.fromAmount().compareTo(c.fromAmount) != 0 || (c.limit != null && r.limit().compareTo(c.limit) != 0);
            return new Setting(c, c.group, c.label, c.help, r.mode(), r.fromAmount(), c.limitLabel, c.limitUnit, r.limit(), changed, c.warnOnly(), c.neverBlocks(), c.maySecond(), !Control.WITHOUT_AMOUNT.contains(c), useless.getOrDefault(c.name(), 0),
                    r.mode().compareTo(Control.Mode.REASON) >= 0 ? null : ControlSet.ADVICE.get(c));
        }).toList();
    }

    @Transactional
    public void change(AppUser me, Control c, Control.Mode mode, BigDecimal fromAmount, BigDecimal limit) {
        if (mode == null) throw new BadRequestException("CONTROL_MODE_INVALID", "Choisissez ce que HYDRA fait : rien, prévenir, demander un motif, demander une deuxième personne ou bloquer.");
        if (c.warnOnly() && mode != Control.Mode.OFF && mode != Control.Mode.WARN) {
            throw new BadRequestException("CONTROL_WARN_ONLY", "« " + c.label + " » : HYDRA prévient ou ne dit rien, il ne bloque jamais.");
        }
        if (c.neverBlocks() && mode == Control.Mode.BLOCK) throw new BadRequestException("CONTROL_NEVER_BLOCKS", "« " + c.label + " » : HYDRA prévient ou demande un motif, il ne bloque jamais.");
        if (mode == Control.Mode.SECOND && !c.maySecond()) throw new BadRequestException("CONTROL_NO_SECOND", "« " + c.label + " » : HYDRA ne sait pas attendre une deuxième personne ici.");
        BigDecimal from = fromAmount == null ? BigDecimal.ZERO : fromAmount;
        if (from.signum() < 0 || from.compareTo(MAX_AMOUNT) >= 0 || from.stripTrailingZeros().scale() > 3) {
            throw new BadRequestException("CONTROL_AMOUNT_INVALID", "Le montant de départ est positif ou nul, avec trois décimales au plus.");
        }
        if (c.limitLabel == null) limit = null;
        else if (limit == null) limit = c.limit;
        if (limit != null && (limit.signum() < 0 || limit.compareTo(MAX_LIMIT) > 0 || limit.stripTrailingZeros().scale() > 3)) {
            throw new BadRequestException("CONTROL_LIMIT_INVALID", "« " + c.limitLabel + " » est entre 0 et 3 650 " + c.limitUnit + ".");
        }
        Rule before = saved(me.getOrgId()).get(c);
        jdbc.update("""
                insert into control_rule (org_id, code, mode, from_amount, limit_value, updated_by) values (?, ?, ?, ?, ?, ?)
                on conflict (org_id, code) do update set mode = excluded.mode, from_amount = excluded.from_amount, limit_value = excluded.limit_value,
                       updated_by = excluded.updated_by, updated_at = now()
                """, me.getOrgId(), c.name(), mode.name(), from, limit, me.getId());
        audit.log("CONTROL_RULE_CHANGED", "organization", me.getOrgId(), "{\"code\":\"" + c + "\",\"mode\":[\"" + before.mode() + "\",\"" + mode + "\"]}");
    }

    @Transactional(readOnly = true)
    public List<Pass> passes(AppUser me, int page, int size) {
        return jdbc.query("""
                select k.id, k.code, k.message, k.reason, coalesce(u.full_name, u.email), k.passed_at, p.name
                  from control_pass k join app_user u on u.id = k.passed_by left join project p on p.id = k.project_id
                 where k.org_id = ? order by k.passed_at desc, k.id limit ? offset ?
                """, (rs, n) -> {
            String code = rs.getString(2);
            Control c = Arrays.stream(Control.values()).filter(x -> x.name().equals(code)).findFirst().orElse(null);
            return new Pass(rs.getObject(1, UUID.class), c, c == null ? code : c.label, rs.getString(3), rs.getString(4), rs.getString(5),
                    rs.getObject(6, OffsetDateTime.class), rs.getString(7));
        }, me.getOrgId(), size, page * size);
    }

    @Transactional(readOnly = true)
    public int passCount(AppUser me) {
        return jdbc.queryForObject("select count(*) from control_pass where org_id = ?", Integer.class, me.getOrgId());
    }
}
