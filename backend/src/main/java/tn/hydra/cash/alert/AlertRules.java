package tn.hydra.cash.alert;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.audit.EventLogService;
import tn.hydra.exception.BadRequestException;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** The limits of a company (T29): what it changed, else the defaults of {@link AlertKind}. */
@Component
public class AlertRules {

    /** threshold: days, or TND for CASH_LIMIT; null when the kind has none. userId: the person chosen, when still active. */
    public record Rule(AlertKind code, Boolean active, BigDecimal threshold, UUID userId, String userName) {
        int days() { return threshold.intValue(); }
    }

    public record Minimum(UUID potId, String name, BigDecimal amount) {}

    public record Rules(List<Rule> rules, List<Minimum> minimums) {}

    private final JdbcTemplate jdbc;
    private final EventLogService audit;

    public AlertRules(JdbcTemplate jdbc, EventLogService audit) {
        this.jdbc = jdbc;
        this.audit = audit;
    }

    Map<AlertKind, Rule> of(UUID orgId) {
        Map<AlertKind, Rule> rules = new EnumMap<>(AlertKind.class);
        for (AlertKind k : AlertKind.values()) rules.put(k, new Rule(k, true, k.limit, null, null));
        jdbc.query("""
                select s.code, s.active, s.threshold, u.id, coalesce(u.full_name, u.email) from money_alert_setting s
                  left join app_user u on u.id = s.user_id and coalesce(u.is_active, true)
                 where s.org_id = ? and s.pot_id is null
                """, rs -> {
            AlertKind k = AlertKind.valueOf(rs.getString(1));
            BigDecimal threshold = rs.getBigDecimal(3);
            rules.put(k, new Rule(k, rs.getBoolean(2), k.limit == null ? null : threshold == null ? k.limit : threshold.stripTrailingZeros(),
                    rs.getObject(4, UUID.class), rs.getString(5)));
        }, orgId);
        return rules;
    }

    /** T30 (TB8): payé − encaissé of a chantier above which it is an alert; null when the company switched it off. */
    public BigDecimal siteLimit(UUID orgId) {
        Rule r = of(orgId).get(AlertKind.SITE_CASH);
        return r.active() ? r.threshold() : null;
    }

    /** T25 (CB9): days after which an open advance is late; the default 30 when switched off, so the list still says « depuis ». */
    public int advanceDays(UUID orgId) {
        return of(orgId).get(AlertKind.ADVANCE).threshold().intValue();
    }

    /** The limit of cash on one invoice; null when the company switched this warning off. */
    public BigDecimal cashLimit(UUID orgId) {
        Rule r = of(orgId).get(AlertKind.CASH_LIMIT);
        return r.active() ? r.threshold() : null;
    }

    @Transactional(readOnly = true)
    public Rules read(UUID orgId) {
        return new Rules(new ArrayList<>(of(orgId).values()), jdbc.query("""
                select p.id, p.name, s.threshold from cash_pot p left join money_alert_setting s on s.pot_id = p.id and s.org_id = p.org_id and s.code = 'LOW'
                 where p.org_id = ? and p.type <> 'CURRENT' and p.active order by p.type = 'BANK' desc, p.name
                """, (rs, i) -> new Minimum(rs.getObject(1, UUID.class), rs.getString(2), rs.getBigDecimal(3)), orgId));
    }

    /** Replaces the settings. A person who could not see the alert is refused: nobody would be warned. */
    @Transactional
    public Rules change(AppUser me, Rules asked) {
        if (asked == null || asked.rules() == null || asked.minimums() == null) throw new BadRequestException("ALERT_RULES_INVALID", "Réglages incomplets.");
        UUID org = me.getOrgId();
        Set<AlertKind> seen = new HashSet<>();
        for (Rule r : asked.rules()) check(org, r, seen);
        jdbc.update("delete from money_alert_setting where org_id = ?", org);
        for (Rule r : asked.rules()) {
            jdbc.update("insert into money_alert_setting (org_id, code, active, threshold, user_id, created_by) values (?, ?, ?, ?, ?, ?)",
                    org, r.code().name(), !Boolean.FALSE.equals(r.active()), r.code().limit == null ? null : r.threshold(), r.userId(), me.getId());
        }
        Set<UUID> pots = new HashSet<>();
        for (Minimum m : asked.minimums()) {
            if (m.amount() == null) continue;
            if (m.amount().signum() < 0 || m.amount().precision() - m.amount().scale() > 12) throw new BadRequestException("ALERT_MINIMUM_INVALID", "Le minimum doit être un montant positif.");
            if (!pots.add(m.potId()) || jdbc.update("""
                    insert into money_alert_setting (org_id, code, pot_id, threshold, created_by)
                    select p.org_id, 'LOW', p.id, ?, ? from cash_pot p where p.id = ? and p.org_id = ? and p.type <> 'CURRENT'
                    """, m.amount(), me.getId(), m.potId(), org) == 0) throw new BadRequestException("ALERT_ACCOUNT_UNKNOWN", "Compte inconnu.");
        }
        audit.log("MONEY_ALERT_RULES_CHANGED", "organization", org, "{\"rules\":" + asked.rules().size() + ",\"minimums\":" + pots.size() + "}");
        return read(org);
    }

    private void check(UUID org, Rule r, Set<AlertKind> seen) {
        if (r.code() == null || !seen.add(r.code())) throw new BadRequestException("ALERT_RULES_INVALID", "Alerte inconnue, ou donnée deux fois.");
        if (r.code().inDays() && (r.threshold() == null || r.threshold().signum() <= 0 || r.threshold().compareTo(BigDecimal.valueOf(365)) > 0
                || r.threshold().stripTrailingZeros().scale() > 0)) {
            throw new BadRequestException("ALERT_DAYS_INVALID", "Le nombre de jours doit être entre 1 et 365.");
        }
        if (r.code().inTnd() && (r.threshold() == null || r.threshold().signum() <= 0 || r.threshold().compareTo(new BigDecimal("1000000")) > 0)) {
            throw new BadRequestException("ALERT_LIMIT_INVALID", "La limite doit être entre 1 et 1 000 000 TND.");
        }
        if (r.userId() != null && !Boolean.TRUE.equals(jdbc.queryForObject("""
                select exists (select 1 from app_user u where u.id = ? and u.org_id = ? and coalesce(u.is_active, true)
                                and hydra_has_permission(u.id, 'CASH_READ') and (not ? or hydra_has_permission(u.id, 'BANK_READ')))
                """, Boolean.class, r.userId(), org, r.code().bank))) {
            throw new BadRequestException("ALERT_PERSON_INVALID", "Cette personne n'a pas le droit de voir cet argent : choisissez-en une autre.");
        }
    }
}
