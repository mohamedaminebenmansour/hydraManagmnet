package tn.hydra.check;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.audit.EventLogService;
import tn.hydra.exception.BadRequestException;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** The settings of a company (spec §8.4): what it changed, else the defaults of each control. */
@Component
class CheckRules {

    /** limit: null when the control has none. userId: the responsible person when still active; null = who validates payments (CASH_POST). blocksMonth: an open gap stops the close (DC7); absent = unchanged. */
    record Rule(String code, String question, Boolean active, BigDecimal limit, String limitWords, UUID userId, String userName, Boolean blocksMonth) {}

    private static final BigDecimal MOST = new BigDecimal("1000000");

    private final List<Check> checks;
    private final JdbcTemplate jdbc;
    private final EventLogService audit;

    CheckRules(List<Check> checks, JdbcTemplate jdbc, EventLogService audit) {
        this.checks = checks;
        this.jdbc = jdbc;
        this.audit = audit;
    }

    /** Code → rule, for every control. */
    Map<String, Rule> of(UUID org) {
        Map<String, Rule> rules = new HashMap<>();
        for (Check c : checks) rules.put(c.code(), new Rule(c.code(), c.question(), true, c.defaultLimit(), c.limitWords(), null, null, false));
        jdbc.query("""
                select s.code, s.active, s.limit_tnd, u.id, coalesce(u.full_name, u.email), s.blocks_month from check_setting s
                  left join app_user u on u.id = s.user_id and coalesce(u.is_active, true) where s.org_id = ?
                """, rs -> {
            Rule d = rules.get(rs.getString(1));
            if (d == null) return;                                       // a control that no longer exists
            BigDecimal limit = d.limit() == null || rs.getBigDecimal(3) == null ? d.limit() : rs.getBigDecimal(3);
            rules.put(d.code(), new Rule(d.code(), d.question(), rs.getBoolean(2), limit, d.limitWords(), rs.getObject(4, UUID.class), rs.getString(5), rs.getBoolean(6)));
        }, org);
        return rules;
    }

    /** In the order of the page. */
    @Transactional(readOnly = true)
    public List<Rule> read(UUID org) {
        Map<String, Rule> rules = of(org);
        return checks.stream().map(c -> rules.get(c.code())).toList();
    }

    @Transactional
    public List<Rule> change(AppUser me, List<Rule> asked) {
        UUID org = me.getOrgId();
        Map<String, Rule> known = of(org);
        Set<String> seen = new HashSet<>();
        if (asked == null || asked.isEmpty()) throw new BadRequestException("CHECK_RULES_INVALID", "Réglages incomplets.");
        for (Rule r : asked) {
            Rule k = r.code() == null ? null : known.get(r.code());
            if (k == null || !seen.add(r.code())) throw new BadRequestException("CHECK_RULES_INVALID", "Contrôle inconnu, ou donné deux fois.");
            // Switched off, an emptied limit is not an error: the default comes back with the control.
            boolean off = Boolean.FALSE.equals(r.active()) && r.limit() == null;
            if (k.limit() != null && !off && (r.limit() == null || r.limit().signum() <= 0 || r.limit().compareTo(MOST) > 0 || r.limit().stripTrailingZeros().scale() > 3)) {
                throw new BadRequestException("CHECK_LIMIT_INVALID", "La limite doit être entre 1 millime et 1 000 000 TND.");
            }
            String right = checks.stream().filter(c -> c.code().equals(r.code())).findFirst().orElseThrow().permission();
            if (r.userId() != null && !Boolean.TRUE.equals(jdbc.queryForObject("""
                    select exists (select 1 from app_user u where u.id = ? and u.org_id = ? and coalesce(u.is_active, true)
                                    and hydra_has_permission(u.id, 'CASH_READ') and hydra_has_permission(u.id, ?))
                    """, Boolean.class, r.userId(), org, right))) {
                throw new BadRequestException("CHECK_PERSON_INVALID", "Cette personne n'a pas le droit de voir ce contrôle : choisissez-en une autre.");
            }
        }
        for (Rule r : asked) {
            jdbc.update("""
                    insert into check_setting (org_id, code, active, limit_tnd, user_id, created_by, blocks_month) values (?, ?, ?, ?, ?, ?, ?)
                    on conflict (org_id, code) do update set active = excluded.active, limit_tnd = excluded.limit_tnd, user_id = excluded.user_id, blocks_month = excluded.blocks_month
                    """, org, r.code(), !Boolean.FALSE.equals(r.active()), known.get(r.code()).limit() == null ? null : r.limit(), r.userId(), me.getId(),
                    r.blocksMonth() == null ? known.get(r.code()).blocksMonth() : r.blocksMonth());
        }
        audit.log("CHECK_RULES_CHANGED", "organization", org, "{\"rules\":" + asked.size() + "}");
        return read(org);
    }
}
