package tn.hydra.check;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.user.AppUser;
import tn.hydra.user.AppUserRepository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * T38 S3 (docs/modules/check/spec.md DC7): « Deux preuves » and the close of a month. Before the close the lines are calculated like on the
 * page; at the close the counts are written once and never move.
 */
@Service
public class CheckMonth {

    /** lines: every line looked at. gap: total of the open gaps. blocks: this company does not close over it. mine: this person may see the control. */
    public record Row(String code, String question, int lines, int open, int accepted, BigDecimal gap, boolean blocks, boolean mine) {}

    private final CheckQuery checks;
    private final CheckRules rules;
    private final JdbcTemplate jdbc;
    private final AppUserRepository users;

    public CheckMonth(CheckQuery checks, CheckRules rules, JdbcTemplate jdbc, AppUserRepository users) {
        this.checks = checks;
        this.rules = rules;
        this.jdbc = jdbc;
        this.users = users;
    }

    /**
     * The controls of a month, on all the money of the company: a gap in a chantier this person does not see must not be missed. The screen
     * gives no amount and no name for a control that is not « mine ».
     */
    @Transactional(readOnly = true)
    public List<Row> of(AppUser me, LocalDate month) {
        Map<String, CheckRules.Rule> settings = rules.of(me.getOrgId());
        AppUser all = eyes(me);
        return checks.active(settings).stream().map(c -> {
            CheckRules.Rule rule = settings.get(c.code());
            List<Check.Line> lines = checks.decided(all, c, rule).stream().filter(l -> in(l, month)).toList();
            return new Row(c.code(), c.question(), lines.size(), CheckQuery.count(lines, Check.GAP), CheckQuery.count(lines, Check.ACCEPTED),
                    CheckQuery.total(lines), Boolean.TRUE.equals(rule.blocksMonth()), checks.may(me, c, settings) && seesAll(me));
        }).toList();
    }

    /** Called by the close itself, in its transaction. */
    @Transactional
    public void take(AppUser me, UUID close, LocalDate month) {
        for (Row r : of(me, month)) {
            jdbc.update("insert into check_month (org_id, close_id, month, code, question, lines, open, accepted, total_gap) values (?, ?, ?, ?, ?, ?, ?, ?, ?)",
                    me.getOrgId(), close, month, r.code(), r.question(), r.lines(), r.open(), r.accepted(), r.gap());
        }
    }

    /** The picture of a closed month; empty for a month closed before this existed, or for who does not see all the money. */
    @Transactional(readOnly = true)
    public List<Row> taken(AppUser me, LocalDate month) {
        if (!seesAll(me)) return List.of();
        Map<String, CheckRules.Rule> settings = rules.of(me.getOrgId());
        return jdbc.query("""
                select m.code, m.question, m.lines, m.open, m.accepted, m.total_gap from check_month m
                  join period_close c on c.id = m.close_id and c.reopened_at is null
                 where m.org_id = ? and m.month = ? order by m.open > 0 desc, m.question
                """, (rs, i) -> new Row(rs.getString(1), rs.getString(2), rs.getInt(3), rs.getInt(4), rs.getInt(5), rs.getBigDecimal(6), false, true),
                me.getOrgId(), month).stream().filter(r -> checks.mayRead(me, r.code(), settings)).toList();
    }

    /** A line belongs to the month of its last payment (DC8). Without a date it is a situation of today: it counts until it is settled. */
    private static boolean in(Check.Line l, LocalDate month) {
        return l.since() == null || !l.since().isBefore(month) && l.since().isBefore(month.plusMonths(1));
    }

    private AppUser eyes(AppUser me) {
        if (Boolean.TRUE.equals(me.getIsOwner())) return me;
        return jdbc.queryForList("select id from app_user where org_id = ? and is_owner and coalesce(is_active, true) order by created_at limit 1", UUID.class, me.getOrgId())
                .stream().findFirst().flatMap(users::findById).orElse(me);
    }

    private boolean seesAll(AppUser me) {
        return Boolean.TRUE.equals(me.getIsOwner()) || Boolean.TRUE.equals(jdbc.queryForObject("""
                select hydra_has_permission(?, 'BANK_READ') and not exists (select 1 from project p where p.org_id = ? and not hydra_sees_project(p.id, ?, 'CASH_READ'))
                """, Boolean.class, me.getId(), me.getOrgId(), me.getId()));
    }
}
