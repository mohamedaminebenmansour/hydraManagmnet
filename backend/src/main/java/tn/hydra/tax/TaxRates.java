package tn.hydra.tax;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** T85 (docs/modules/platform/taux-dates.md): the legal rate of a market or a contract on a day. The columns of the record are the rates of its start. */
@Component
public class TaxRates {

    /** first: what HYDRA used before this module; the accountant has not confirmed them (52, H-15 and K-02). max: the bound of the database. */
    public enum Kind {
        VAT("TVA", "19", 30), CLIENT_RS("Retenue à la source", "1.5", 15), CLIENT_VAT("Retenue de TVA", "25", 100);

        public final String label;
        final BigDecimal first;
        final int max;

        Kind(String label, String first, int max) {
            this.label = label;
            this.first = new BigDecimal(first);
            this.max = max;
        }
    }

    /** From this day, this rate. */
    public record Change(Kind kind, BigDecimal rate, LocalDate from) {}

    private final JdbcTemplate jdbc;

    public TaxRates(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** The changes of one market or one contract, the oldest first. */
    public List<Change> of(UUID org, UUID recordId) {
        return jdbc.query("""
                select r.kind, r.rate, u.valid_from from tax_rate_use u join tax_rate r on r.id = u.tax_rate_id
                 where u.org_id = ? and r.cancelled_at is null and (u.market_id = ? or u.contract_id = ?) order by u.valid_from, r.created_at
                """, (rs, n) -> new Change(Kind.valueOf(rs.getString(1)), rs.getBigDecimal(2), rs.getDate(3).toLocalDate()), org, recordId, recordId);
    }

    /** TX5: the rate in force on this day; start: the rate the record began with. */
    public static BigDecimal on(List<Change> changes, Kind kind, LocalDate day, BigDecimal start) {
        return changes.stream().filter(c -> c.kind() == kind && !c.from().isAfter(day)).map(Change::rate).reduce(start, (a, b) -> b);
    }

    /** TX4: the general rates of the company on this day, for a new market or contract. */
    public Map<Kind, BigDecimal> general(UUID org, LocalDate day) {
        Map<Kind, BigDecimal> out = new EnumMap<>(Kind.class);
        for (Kind k : Kind.values()) out.put(k, k.first);
        jdbc.query("select kind, rate from tax_rate where org_id = ? and general and cancelled_at is null and valid_from <= ? order by valid_from, created_at",
                rs -> { out.put(Kind.valueOf(rs.getString(1)), rs.getBigDecimal(2)); }, org, java.sql.Date.valueOf(day));
        return out;
    }

    /**
     * TX6: what the changes of rate add to (or take from) the TVA of a subcontract at its first rate: for each change, the works validated since its day × the difference
     * between the two rates. contractId null: every contract of the company.
     */
    public Map<UUID, BigDecimal> vatLater(UUID org, UUID contractId) {
        Map<UUID, BigDecimal> out = new HashMap<>();
        jdbc.query("""
                with step as (
                  select u.contract_id, u.valid_from, r.rate - lag(r.rate, 1, c.vat_rate) over (partition by u.contract_id order by u.valid_from, r.created_at) as more
                    from tax_rate_use u join tax_rate r on r.id = u.tax_rate_id and r.cancelled_at is null and r.kind = 'VAT'
                    join sub_contract c on c.id = u.contract_id and c.price_basis = 'HT'
                   where u.org_id = ? and (?::uuid is null or u.contract_id = ?))
                select s.contract_id, sum(round(w.works * s.more / 100, 3))
                  from step s cross join lateral (
                    select coalesce(sum(x.amount), 0) as works from (
                      select round(sum(al.quantity) * l.unit_price, 3) as amount
                        from sub_attachment a join sub_attachment_line al on al.attachment_id = a.id join sub_contract_line l on l.id = al.contract_line_id
                       where a.contract_id = s.contract_id and a.status = 'VALIDATED' and a.archived_at is null and a.period_end >= s.valid_from
                       group by l.id) x) w
                 group by s.contract_id
                """, rs -> { out.put(rs.getObject(1, UUID.class), rs.getBigDecimal(2)); }, org, contractId, contractId);
        return out;
    }
}
