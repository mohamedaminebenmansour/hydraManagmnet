package tn.hydra.place;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Date;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * T257 (docs/modules/place/ce-soir.md CS5): how many days the store of a chantier can still give, at the speed of the last three weeks. Said only when exits were written on three different days at least:
 * a rule on nothing would be a guess. The rule is a division, written on the page.
 */
@Service
public class StockDays {

    static final int WINDOW = 21, DAYS = 3;

    /** left: whole days, 0 = less than one day. perDay: what went out for the work in the window, for one day of the calendar. */
    public record Left(UUID itemId, String item, BigDecimal quantity, String unit, BigDecimal perDay, int left) {}

    private record Row(UUID site, Left left) {}

    private final JdbcTemplate jdbc;

    public StockDays(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Only what has less than this number of days, the shortest first. The person sees the stock of these chantiers. */
    Map<UUID, List<Left>> under(AppUser me, LocalDate today, int limit) {
        return jdbc.query("""
                select o.project_id, o.item_id, i.name, i.uom, o.out_qty, o.days, coalesce((select sum(b.balance_qty) from stock_balance b join stock_location l on l.id = b.location_id
                         where b.org_id = o.org_id and b.item_id = o.item_id and l.project_id = o.project_id and l.type = 'SITE' and l.active), 0) as here
                  from (select x.org_id, x.project_id, m.item_id, sum(m.qty) as out_qty, least(?, ?::date - min(x.exit_date) + 1) as days
                          from stock_exit x join stock_exit_line e on e.exit_id = x.id join stock_move m on m.id = e.move_id join stock_location f on f.id = x.location_id and f.type = 'SITE'
                         where x.org_id = ? and x.kind = 'WORK' and x.exit_date > ? and x.exit_date <= ? and not exists (select 1 from stock_move r where r.reverses_id = m.id)
                         group by x.org_id, x.project_id, m.item_id having count(distinct x.exit_date) >= ?) o
                  join stock_item i on i.id = o.item_id and i.active where hydra_sees_project(o.project_id, ?, 'STOCK_VIEW') and hydra_has_permission(?, 'STOCK_VIEW')
                """, (rs, n) -> {
            BigDecimal speed = rs.getBigDecimal(5).divide(BigDecimal.valueOf(rs.getInt(6)), 6, RoundingMode.HALF_UP), here = rs.getBigDecimal(7).max(BigDecimal.ZERO);
            return new Row(rs.getObject(1, UUID.class), new Left(rs.getObject(2, UUID.class), rs.getString(3), rs.getBigDecimal(7), rs.getString(4), speed.setScale(2, RoundingMode.HALF_UP),
                    speed.signum() <= 0 ? Integer.MAX_VALUE : here.divide(speed, 0, RoundingMode.DOWN).intValue()));
        }, WINDOW, Date.valueOf(today), me.getOrgId(), Date.valueOf(today.minusDays(WINDOW)), Date.valueOf(today), DAYS, me.getId(), me.getId())
                .stream().filter(r -> r.left().left() < limit).sorted((a, b) -> Integer.compare(a.left().left(), b.left().left()))
                .collect(Collectors.groupingBy(Row::site, Collectors.mapping(Row::left, Collectors.toList())));
    }
}
