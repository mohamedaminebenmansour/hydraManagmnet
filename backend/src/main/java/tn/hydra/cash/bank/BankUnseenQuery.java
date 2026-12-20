package tn.hydra.cash.bank;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import tn.hydra.common.ExcelTable;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * D154: « Payé » in HYDRA is not « seen at the bank ». The operations of a bank account that its imported statements
 * should show and do not: between the first and the last statement date, reversed pairs left out. Read only.
 */
@Service
public class BankUnseenQuery {

    public record Filter(UUID potId, LocalDate from, LocalDate to, String q) {}

    public record Row(UUID movementId, String number, LocalDate movementDate, String label, String partyName,
                      String potName, BigDecimal amount, int ageDays) {}

    public record Page(List<Row> items, long total, BigDecimal totalAmount, int page, int size) {}

    /** One bank account of a movement. seenOn: date at the bank, null when no statement shows it yet. */
    public record Seen(String potName, LocalDate seenOn) {}

    /** Shared with the checks of the month, so both always count the same operations. Parameters: org. */
    public static final String FROM = """
             from cash_pot_leg g
             join cash_pot p on p.id = g.pot_id and p.type = 'BANK'
             join cash_movement m on m.id = g.movement_id and m.reverses_id is null
             join (select pot_id, min(first_date) as first_day, max(last_date) as last_day
                     from bank_statement group by pot_id) s on s.pot_id = p.id
             left join party y on y.id = m.party_id
            where g.org_id = ? and g.movement_date between s.first_day and s.last_day
              and not exists (select 1 from bank_seen b where b.movement_id = m.id and b.pot_id = p.id)
              and not exists (select 1 from cash_movement r where r.reverses_id = m.id and r.status = 'POSTED')
            """;

    private static final String SELECT = """
            select m.id, m.number, m.movement_date, m.label, y.name as party_name, p.name as pot_name, g.signed_amount,
                   current_date - m.movement_date as age
            """;

    private final JdbcTemplate jdbc;
    private final BankImportService imports;

    public BankUnseenQuery(JdbcTemplate jdbc, BankImportService imports) {
        this.jdbc = jdbc;
        this.imports = imports;
    }

    public Page list(Authentication auth, Filter f, int page, int size) {
        if (page < 0) page = 0;
        if (size <= 0 || size > 200) size = 50;
        List<Object> args = new ArrayList<>();
        String where = where(imports.me(auth), f, args);
        Object[] t = jdbc.queryForObject("select count(*), coalesce(sum(g.signed_amount), 0)" + where,
                (rs, i) -> new Object[] {rs.getLong(1), rs.getBigDecimal(2)}, args.toArray());
        args.add(size);
        args.add((long) page * size);
        return new Page(rows(where + " order by m.movement_date, m.id limit ? offset ?", args), (Long) t[0],
                (BigDecimal) t[1], page, size);
    }

    public byte[] export(Authentication auth, Filter f) {
        List<Object> args = new ArrayList<>();
        String where = where(imports.me(auth), f, args);
        return ExcelTable.write("Non vues en banque",
                new String[] {"Date", "N°", "Compte", "Tiers", "Libellé", "Montant", "Ancienneté (jours)"},
                rows(where + " order by m.movement_date, m.id limit 20000", args).stream().map(r -> new Object[] {
                        r.movementDate(), r.number(), r.potName(), r.partyName(), r.label(), r.amount(),
                        r.ageDays()}).toList());
    }

    /** The bank accounts a movement goes through; empty for cash only, or when I may not see the movement. */
    public List<Seen> seen(Authentication auth, UUID movementId) {
        AppUser me = imports.me(auth);
        return jdbc.query("""
                select p.name, b.seen_on
                  from cash_movement m
                  join cash_pot_leg g on g.movement_id = m.id
                  join cash_pot p on p.id = g.pot_id and p.type = 'BANK'
                  left join bank_seen b on b.movement_id = m.id and b.pot_id = p.id
                 where m.id = ? and m.org_id = ?
                   and (? or hydra_sees_money(m.project_id, m.from_pot_id, m.to_pot_id, m.created_by, ?))
                 order by g.side
                """, (rs, i) -> new Seen(rs.getString(1), day(rs.getDate(2))), movementId, me.getOrgId(),
                Boolean.TRUE.equals(me.getIsOwner()), me.getId());
    }

    private List<Row> rows(String tail, List<Object> args) {
        return jdbc.query(SELECT + tail, (rs, i) -> new Row(rs.getObject(1, UUID.class), rs.getString(2),
                rs.getDate(3).toLocalDate(), rs.getString(4), rs.getString(5), rs.getString(6), rs.getBigDecimal(7),
                rs.getInt(8)), args.toArray());
    }

    private static String where(AppUser me, Filter f, List<Object> args) {
        StringBuilder w = new StringBuilder(FROM);
        args.add(me.getOrgId());
        if (f == null) return w.toString();
        if (f.potId() != null) { w.append(" and p.id = ?"); args.add(f.potId()); }
        if (f.from() != null) { w.append(" and m.movement_date >= ?"); args.add(Date.valueOf(f.from())); }
        if (f.to() != null) { w.append(" and m.movement_date <= ?"); args.add(Date.valueOf(f.to())); }
        if (f.q() != null && !f.q().isBlank()) {
            w.append(" and lower(concat_ws(' ', m.number, m.label, y.name)) like ?");
            args.add("%" + f.q().trim().toLowerCase(Locale.ROOT)
                    .replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%");
        }
        return w.toString();
    }

    private static LocalDate day(Date d) {
        return d == null ? null : d.toLocalDate();
    }
}
