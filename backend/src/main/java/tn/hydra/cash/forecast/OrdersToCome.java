package tn.hydra.cash.forecast;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import tn.hydra.tax.TaxRates;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.UUID;

/** T413 (PV12 of docs/modules/cash/prevision-13-semaines.md): the signed orders whose invoice has not come, TTC, and the day their money should leave. It only reads. */
@Service
public class OrdersToCome {

    /** rule: how the day and the TVA were found. */
    record Order(UUID id, String reference, String supplier, String project, BigDecimal ttc, LocalDate day, String rule) {}

    private final JdbcTemplate jdbc;
    private final TaxRates rates;

    public OrdersToCome(JdbcTemplate jdbc, TaxRates rates) {
        this.jdbc = jdbc;
        this.rates = rates;
    }

    List<Order> of(AppUser me, LocalDate today) {
        BigDecimal general = rates.general(me.getOrgId(), today).get(TaxRates.Kind.VAT);
        return jdbc.query("""
                select o.id, coalesce(o.reference, 'sans numéro'), t.name, p.name, o.to_invoice, o.ahead, o.expected_at, t.usual_tva, t.payment_days, coalesce(t.payment_end_of_month, false)
                  from order_left o join project p on p.id = o.project_id left join party t on t.id = o.party_id
                 where o.org_id = ? and o.left_ht > 0 and (? or hydra_sees_project(o.project_id, ?, 'CASH_READ'))
                """, (rs, n) -> {
            BigDecimal vat = rs.getBigDecimal(8) == null ? general : rs.getBigDecimal(8);
            LocalDate expected = rs.getObject(7, LocalDate.class);
            Integer days = rs.getObject(9, Integer.class);
            return new Order(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4), ttc(rs.getBigDecimal(5), vat, rs.getBigDecimal(6)),
                    payDay(expected, days, rs.getBoolean(10), today), "TVA de " + vat.stripTrailingZeros().toPlainString().replace('.', ',') + " % comptée");
        }, me.getOrgId(), Boolean.TRUE.equals(me.getIsOwner()), me.getId()).stream().filter(o -> o.ttc().signum() > 0).toList();
    }

    /** What was paid before the invoice was paid with its TVA. */
    static BigDecimal ttc(BigDecimal toInvoice, BigDecimal vat, BigDecimal ahead) {
        return toInvoice.multiply(vat.add(BigDecimal.valueOf(100))).divide(BigDecimal.valueOf(100), 3, RoundingMode.HALF_UP).subtract(ahead).setScale(3, RoundingMode.HALF_UP).max(BigDecimal.ZERO);
    }

    /** The delivery expected (today when it is passed or not written), then the delay of the supplier. */
    static LocalDate payDay(LocalDate expected, Integer days, boolean endOfMonth, LocalDate today) {
        LocalDate from = expected == null || expected.isBefore(today) ? today : expected;
        LocalDate day = from.plusDays(days == null ? ForecastQuery.ASSUMED_DAYS : days);
        return days != null && endOfMonth ? YearMonth.from(day).atEndOfMonth() : day;
    }
}
