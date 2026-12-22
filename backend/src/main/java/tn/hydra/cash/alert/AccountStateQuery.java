package tn.hydra.cash.alert;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;
import tn.hydra.cash.bank.BankLineQuery;
import tn.hydra.cash.count.BalanceVisibility;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.sql.Date;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** The state of each bank account and cash box this person sees (T29). Every figure is calculated; nothing is stored. */
@Component
public class AccountStateQuery {

    /**
     * AL7, on the day of the statement. total = hydra − statement = unseen + lines + rest.
     * unseen: in HYDRA, not at the bank. lines: at the bank, not in HYDRA. rest: without explanation.
     */
    public record Gap(BigDecimal hydra, BigDecimal total, BigDecimal unseen, BigDecimal lines, BigDecimal rest) {}

    /**
     * countFirst: this person must count the box before reading it (D154), so its amounts are absent.
     * lastCheck: the last statement of a bank, the last count of a box. openGap: counted differences nobody decided yet.
     */
    public record Account(UUID id, String name, String type, String bankName, UUID holderId, String holderName, BigDecimal balance, boolean countFirst,
                          BigDecimal minimum, LocalDate lastCheck, BigDecimal statementBalance, Gap gap, long toExplain, BigDecimal openGap,
                          Integer countEveryDays, LocalDate firstUse) {
        boolean bank() { return "BANK".equals(type); }
    }

    private static final String SQL = """
            select p.id, p.name, p.type, p.bank_name, h.id as holder_id, coalesce(h.full_name, h.email) as holder_name,
                   coalesce(g.balance, 0) as balance, g.first_use, s.threshold as minimum, b.last_date, b.closing_balance,
                   coalesce(d.hydra, 0) as hydra, coalesce(d.unseen, 0) as unseen, coalesce(n.lines, 0) as lines, coalesce(n.to_explain, 0) as to_explain,
                   (select max(c.counted_at)::date from cash_count c where c.pot_id = p.id and c.status = 'COUNTED') as counted_on,
                   (select sum(x.amount) from cash_gap x where x.pot_id = p.id and x.status = 'OPEN') as open_gap, p.count_every_days
              from cash_pot p
              left join app_user h on h.id = p.holder_id and coalesce(h.is_active, true)
              left join money_alert_setting s on s.org_id = p.org_id and s.pot_id = p.id and s.code = 'LOW'
              left join lateral (select sum(l.signed_amount) as balance, min(l.movement_date) as first_use from cash_pot_leg l
                                  where l.org_id = p.org_id and l.pot_id = p.id) g on true
              left join lateral (select x.last_date, x.closing_balance, (select min(y.first_date) from bank_statement y where y.pot_id = p.id) as first_day
                                   from bank_statement x where x.org_id = p.org_id and x.pot_id = p.id and x.last_date is not null
                                  order by x.last_date desc, x.imported_at desc limit 1) b on p.type = 'BANK'
              -- Seen at the bank before its date in HYDRA: counted with the opposite sign, the bank already has it.
              left join lateral (select sum(l.signed_amount) filter (where l.movement_date <= b.last_date) as hydra,
                                        sum(case when l.movement_date <= b.last_date and l.movement_date >= b.first_day and v.seen_on is null then l.signed_amount
                                                 when l.movement_date > b.last_date and v.seen_on <= b.last_date then -l.signed_amount end) as unseen
                                   from cash_pot_leg l
                                   left join lateral (select min(z.seen_on) as seen_on from bank_seen z where z.movement_id = l.movement_id and z.pot_id = p.id) v on true
                                  where l.org_id = p.org_id and l.pot_id = p.id) d on b.last_date is not null
              left join lateral (select -sum(l.amount) as lines, count(*) as to_explain
                                   from bank_line l left join cash_movement m on m.id = l.movement_id
                                  where l.org_id = p.org_id and l.pot_id = p.id and l.op_date <= b.last_date and """ + BankLineQuery.UNEXPLAINED + """
                                ) n on b.last_date is not null
             where p.org_id = ? and p.type <> 'CURRENT' and p.active and (? or hydra_sees_pot(p.id, ?))
             order by p.type = 'BANK' desc, p.type = 'COMPANY' desc, p.name
            """;

    private final JdbcTemplate jdbc;
    private final BalanceVisibility visibility;

    public AccountStateQuery(JdbcTemplate jdbc, BalanceVisibility visibility) {
        this.jdbc = jdbc;
        this.visibility = visibility;
    }

    List<Account> list(Authentication auth, AppUser me) {
        boolean hides = visibility.hidesOne(auth);       // one question for all, then box by box only when there is one
        return jdbc.query(SQL, (rs, i) -> account(rs, auth, hides), me.getOrgId(), Boolean.TRUE.equals(me.getIsOwner()), me.getId());
    }

    private Account account(ResultSet rs, Authentication auth, boolean hides) throws SQLException {
        UUID id = rs.getObject("id", UUID.class);
        boolean bank = "BANK".equals(rs.getString("type"));
        boolean hidden = !bank && hides && visibility.hidden(auth, id);
        BigDecimal statement = rs.getBigDecimal("closing_balance");
        return new Account(id, rs.getString("name"), rs.getString("type"), rs.getString("bank_name"), rs.getObject("holder_id", UUID.class), rs.getString("holder_name"),
                hidden ? null : rs.getBigDecimal("balance"), hidden, rs.getBigDecimal("minimum"), day(rs.getDate(bank ? "last_date" : "counted_on")), statement,
                statement == null ? null : gap(rs.getBigDecimal("hydra"), statement, rs.getBigDecimal("unseen"), rs.getBigDecimal("lines")),
                rs.getLong("to_explain"), hidden ? null : rs.getBigDecimal("open_gap"), rs.getObject("count_every_days", Integer.class), day(rs.getDate("first_use")));
    }

    static Gap gap(BigDecimal hydra, BigDecimal statement, BigDecimal unseen, BigDecimal lines) {
        BigDecimal total = hydra.subtract(statement);
        return new Gap(hydra, total, unseen, lines, total.subtract(unseen).subtract(lines));
    }

    private static LocalDate day(Date d) {
        return d == null ? null : d.toLocalDate();
    }
}
