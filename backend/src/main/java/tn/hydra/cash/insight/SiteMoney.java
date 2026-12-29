package tn.hydra.cash.insight;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * T30, rule TB4 (docs/modules/cash/tableaux-de-bord.md): what came in, what went out and what was advanced, read from the view
 * money_flow with the filter of « Où va l'argent ». So a dashboard, an alert and the tree always give the same amount.
 * in: entries of kind REAL. out: exits of kind REAL. advanced: exits − entries of the money that must come back. Transfers and internal money: none.
 */
@Component
public class SiteMoney {

    public record Sums(BigDecimal in, BigDecimal out, BigDecimal advanced) {
        public static final Sums ZERO = new Sums(BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO);

        /** Encaissé − payé (TB5): never called a profit. */
        public BigDecimal balance() { return in.subtract(out); }
    }

    /**
     * T57 (PS7): the money paid between two days, by what justifies it. Cancelled payments are in none of the three. count: payments without a source nor a reason.
     * percent: rounded down, so « 100 % » is really everything; null when nothing was paid.
     */
    public record Sources(BigDecimal sourced, BigDecimal explained, BigDecimal missing, long count) {
        public Integer percent() {
            BigDecimal all = sourced.add(explained).add(missing);
            return all.signum() <= 0 ? null : sourced.multiply(BigDecimal.valueOf(100)).divide(all, 0, RoundingMode.DOWN).intValue();
        }
    }

    private static final String SUMS = """
            coalesce(sum(f.amount) filter (where f.branch = 'IN' and f.grp = 'REAL'), 0),
            coalesce(sum(f.amount) filter (where f.branch = 'OUT' and f.grp = 'REAL'), 0),
            coalesce(sum(case f.branch when 'OUT' then f.amount else -f.amount end) filter (where f.grp = 'BACK'), 0)
            """;

    private final JdbcTemplate jdbc;

    public SiteMoney(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** The whole company, or what this person sees of it, between two days (both included; null = no limit). */
    public Sums total(AppUser me, LocalDate from, LocalDate to) {
        return total(me, null, from, to);
    }

    /** The same for one chantier (projectId null = all). */
    public Sums total(AppUser me, UUID projectId, LocalDate from, LocalDate to) {
        FlowFilter.Lines l = new FlowFilter(from, to, null, projectId, null, null, null).lines(me);
        return jdbc.queryForObject("select " + SUMS + l.sql(), (rs, i) -> sums(rs, 1), l.args());
    }

    /** The same lines as « Payé ce mois »: sourced + explained + missing is that amount, without the payments cancelled since. */
    public Sources sources(AppUser me, LocalDate from, LocalDate to) {
        FlowFilter.Lines l = new FlowFilter(from, to, "OUT", null, null, null, null).lines(me);
        return jdbc.queryForObject("""
                select coalesce(sum(f.amount) filter (where f.source not in ('NONE', 'REASON')), 0), coalesce(sum(f.amount) filter (where f.source = 'REASON'), 0),
                       coalesce(sum(f.amount) filter (where f.source = 'NONE'), 0), count(distinct f.movement_id) filter (where f.source = 'NONE')
                """ + l.sql(), (rs, i) -> new Sources(rs.getBigDecimal(1), rs.getBigDecimal(2), rs.getBigDecimal(3), rs.getLong(4)), l.args());
    }

    /** One line per chantier that has money, up to that day. */
    public Map<UUID, Sums> byProject(AppUser me, LocalDate to) {
        FlowFilter.Lines l = new FlowFilter(null, to, null, null, null, null, null).lines(me);
        Map<UUID, Sums> out = new HashMap<>();
        jdbc.query("select f.project_id, " + SUMS + l.sql() + " and f.project_id is not null group by f.project_id",
                rs -> { out.put(rs.getObject(1, UUID.class), sums(rs, 2)); }, l.args());
        return out;
    }

    /** One chantier, month by month, from its first operation up to that day, months without money included. */
    public Map<YearMonth, Sums> months(AppUser me, UUID projectId, LocalDate to) {
        FlowFilter.Lines l = new FlowFilter(null, to, null, projectId, null, null, null).lines(me);
        Map<YearMonth, Sums> found = new HashMap<>();
        jdbc.query("select to_char(f.movement_date, 'YYYY-MM'), " + SUMS + l.sql() + " group by 1",
                rs -> { found.put(YearMonth.parse(rs.getString(1)), sums(rs, 2)); }, l.args());
        Map<YearMonth, Sums> all = new LinkedHashMap<>();
        YearMonth last = YearMonth.from(to);
        YearMonth m = found.keySet().stream().min(YearMonth::compareTo).orElse(last);
        for (; !m.isAfter(last); m = m.plusMonths(1)) all.put(m, found.getOrDefault(m, Sums.ZERO));
        return all;
    }

    /**
     * T365, AV8: what must still come back to one chantier. A subcontractor with a contract there repays by his works: his part is the figure of his contract
     * (his advance still open, or what he has above his due), never the money given. advanced: the same chantier, everybody included.
     */
    public BigDecimal stillOut(AppUser me, UUID projectId, LocalDate to, BigDecimal advanced) {
        FlowFilter.Lines l = new FlowFilter(null, to, null, projectId, null, null, null).lines(me);
        BigDecimal given = jdbc.queryForObject("select coalesce(sum(case f.branch when 'OUT' then f.amount else -f.amount end), 0)" + l.sql()
                + " and f.money_kind = 'ADVANCE' and exists (select 1 from sub_contract s where s.org_id = f.org_id and s.project_id = f.project_id and s.party_id = f.party_id and s.archived_at is null)",
                BigDecimal.class, l.args());
        BigDecimal open = jdbc.queryForObject("""
                select coalesce(sum(greatest(-hydra_sub_left(s.id, null), 0) + coalesce((select v.open from hydra_sub_advance(s.id, null) v where v.number is null), 0)), 0)
                  from sub_contract s where s.org_id = ? and s.project_id = ? and s.archived_at is null
                """, BigDecimal.class, me.getOrgId(), projectId);
        return advanced.subtract(given).add(open);
    }

    private static Sums sums(ResultSet rs, int first) throws SQLException {
        return new Sums(rs.getBigDecimal(first), rs.getBigDecimal(first + 1), rs.getBigDecimal(first + 2));
    }
}
