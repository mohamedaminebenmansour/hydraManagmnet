package tn.hydra.market.claim;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Comparator;
import java.util.List;

/** R-54-12 (AR4): simple interest on a bill paid after its last day. Pure. Each day counts the money still missing that day, at the rate of that day. */
public final class LateInterest {

    /** percent: per year. It counts from this day until the next rate. */
    public record Rate(LocalDate from, BigDecimal percent) {}

    /** Money that closed a part of the bill, and its day. */
    public record Payment(LocalDate day, BigDecimal amount) {}

    /** days: between the last day and the day the bill was closed, or today. amount null: no rate for one of these days, missing says the first one. */
    public record Read(long days, BigDecimal amount, LocalDate missing) {}

    private LateInterest() {}

    /** due: the last day to pay without interest. left: what is still owed today. */
    public static Read of(LocalDate due, List<Payment> payments, BigDecimal left, LocalDate today, List<Rate> rates, int yearDays) {
        List<Rate> dated = rates.stream().sorted(Comparator.comparing(Rate::from)).toList();
        BigDecimal sum = BigDecimal.ZERO;                                  // amount × percent × days
        LocalDate end = due, missing = null;
        List<Payment> parts = new java.util.ArrayList<>(payments);
        if (left.signum() > 0) parts.add(new Payment(today, left));
        for (Payment p : parts) {
            if (!p.day().isAfter(due) || p.amount().signum() <= 0) continue;
            if (p.day().isAfter(end)) end = p.day();
            LocalDate first = due.plusDays(1);
            if (dated.isEmpty() || dated.getFirst().from().isAfter(first)) { missing = first; continue; }
            for (int i = 0; i < dated.size(); i++) {
                LocalDate from = max(first, dated.get(i).from()), to = i + 1 < dated.size() ? min(p.day(), dated.get(i + 1).from().minusDays(1)) : p.day();
                long days = ChronoUnit.DAYS.between(from, to) + 1;
                if (days > 0) sum = sum.add(p.amount().multiply(dated.get(i).percent()).multiply(BigDecimal.valueOf(days)));
            }
        }
        long days = ChronoUnit.DAYS.between(due, end);
        return new Read(days, missing != null ? null : sum.divide(BigDecimal.valueOf(100L * yearDays), MathContext.DECIMAL64).setScale(3, RoundingMode.HALF_UP), missing);
    }

    private static LocalDate max(LocalDate a, LocalDate b) { return a.isAfter(b) ? a : b; }

    private static LocalDate min(LocalDate a, LocalDate b) { return a.isBefore(b) ? a : b; }
}
