package tn.hydra.withholding;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.YearMonth;

/** T101 (docs/modules/cash/retenue-a-la-source.md): the calculation. Pure: every figure it uses is a setting of the company. */
public final class Withholding {

    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    private Withholding() {}

    /** RS5: what is settled now, without its share of the taxes that are out of the withholding. total: of the invoice. */
    public static BigDecimal base(BigDecimal settled, BigDecimal total, BigDecimal outside) {
        if (total == null || total.signum() <= 0 || outside == null || outside.signum() <= 0) return settled.setScale(3, RoundingMode.HALF_UP);
        return settled.multiply(total.subtract(outside).max(BigDecimal.ZERO)).divide(total, 3, RoundingMode.HALF_UP);
    }

    public static BigDecimal amount(BigDecimal base, BigDecimal rate) {
        return base.multiply(rate).divide(HUNDRED, 3, RoundingMode.HALF_UP);
    }

    /** RS5: the parts of an invoice add up to its tax. done: what the earlier parts kept with the same rule; the last part takes the rest. */
    public static BigDecimal rest(BigDecimal whole, BigDecimal done) {
        return whole.subtract(done).max(BigDecimal.ZERO);
    }

    /** RS10: the tax of a month is due the next month, on this day or on its last day. */
    public static LocalDate dueOn(YearMonth month, int day) {
        YearMonth next = month.plusMonths(1);
        return next.atDay(Math.min(day, next.lengthOfMonth()));
    }
}
