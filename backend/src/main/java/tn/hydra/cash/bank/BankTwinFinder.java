package tn.hydra.cash.bank;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * T133 (D154, wider): the money of this bank line may be written in HYDRA in a way {@link BankGroupFinder} cannot link: long ago, on
 * another account, or with another amount. Two rules, among the operations no statement has shown: the cheque number read in the words
 * of the bank, whatever the account, the amount and the date; or the same amount, on any bank account, up to a year before the line.
 * Only a suggestion: a person decides.
 */
@Component
public class BankTwinFinder {

    static final int DAYS_BEFORE = 365;
    static final int DAYS_AFTER = 31;
    private static final int MAX = 5;

    /** sameCheque: found by its number. canLink: same account and same amount, « Rapprocher » is enough; else the operation is corrected first. */
    public record Twin(UUID movementId, String number, LocalDate movementDate, String label, BigDecimal amount, String partyName,
                       String potName, boolean sameCheque, boolean sameAccount, boolean sameAmount, boolean canLink) {}

    private final JdbcTemplate jdbc;

    public BankTwinFinder(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<Twin> find(UUID org, UUID lineId) {
        return jdbc.query("""
                select * from (
                  select m.id, m.number, m.movement_date, m.label, g.signed_amount, y.name as party, p.name as pot,
                         m.payment_mode = 'CHEQUE' and upper(l.label) ~ 'CH[EÈè]?Q' and exists (
                           select 1 from regexp_matches(l.label, '[0-9]{3,}', 'g') t(n)
                            where ltrim(t.n[1], '0') <> '' and ltrim(t.n[1], '0') = ltrim(regexp_replace(m.payment_ref, '[^0-9]', '', 'g'), '0')) as cheque,
                         g.pot_id = l.pot_id as same_account, g.signed_amount = l.amount as same_amount,
                         m.movement_date between l.op_date - ? and l.op_date + ? as near, abs(m.movement_date - l.op_date) as days
                    from bank_line l
                    join cash_pot_leg g on g.org_id = l.org_id and sign(g.signed_amount) = sign(l.amount) and g.status in ('POSTED', 'IN_TRANSIT')
                    join cash_pot p on p.id = g.pot_id and p.type = 'BANK'
                    join cash_movement m on m.id = g.movement_id and m.reverses_id is null
                    left join party y on y.id = m.party_id
                   where l.org_id = ? and l.id = ?
                     and not exists (select 1 from bank_seen b where b.movement_id = m.id and b.pot_id = g.pot_id)
                     and not exists (select 1 from cash_movement r where r.reverses_id = m.id and r.status = 'POSTED')) x
                 where cheque or (same_amount and near)
                 order by cheque is true desc, same_account desc, days, movement_date, id
                 limit ?
                """, (rs, i) -> new Twin(rs.getObject(1, UUID.class), rs.getString(2), rs.getDate(3).toLocalDate(), rs.getString(4), rs.getBigDecimal(5),
                        rs.getString(6), rs.getString(7), rs.getBoolean(8), rs.getBoolean(9), rs.getBoolean(10), rs.getBoolean(9) && rs.getBoolean(10)),
                DAYS_BEFORE, DAYS_AFTER, org, lineId, MAX);
    }
}
