package tn.hydra.market;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

/**
 * T27, rules MK1 and MK3 (docs/modules/market/spec.md §5): the figures of a client décompte and the account of a market. Pure: the same inputs always give
 * the same figures. Every amount is rounded to the millime, half up, at each line (like the spreadsheets the client checks against).
 */
public final class Decompte {

    /** The rates of a market. retentionOnHt: the guarantee is taken on the HT of the period instead of the TTC (K-03). */
    public record Terms(BigDecimal vatRate, BigDecimal retentionRate, boolean retentionOnHt, BigDecimal rsRate, BigDecimal vatWithholdingRate,
                        BigDecimal advanceAmount, BigDecimal advanceRecoveryRate) {}

    /** An article of the market: its cumul quantity (after this décompte) and its price. */
    public record Work(BigDecimal cumulQuantity, BigDecimal unitPrice) {}

    /** The lines A to J of MK1. */
    public record Figures(BigDecimal worksHt, BigDecimal previousHt, BigDecimal periodHt, BigDecimal vat, BigDecimal periodTtc, BigDecimal retention,
                          BigDecimal advanceRepaid, BigDecimal rs, BigDecimal vatWithheld, BigDecimal net) {}

    /** MK3: what the client owes, what came in, what is left; the memo lines are not subtracted. */
    public record Account(BigDecimal marketHt, BigDecimal worksHt, BigDecimal advance, BigDecimal netIssued, BigDecimal due, BigDecimal received,
                          BigDecimal left, BigDecimal retentionKept, BigDecimal taxesKept, String state) {}

    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    private Decompte() {}

    /**
     * MK1. previousHt: A of the previous issued décompte; advanceRepaidBefore: Σ G of the issued décomptes before this one.
     */
    public static Figures of(Terms t, List<Work> works, BigDecimal previousHt, BigDecimal advanceRepaidBefore) {
        BigDecimal a = sum(works.stream().map(w -> money(w.cumulQuantity().multiply(w.unitPrice()))).toList());
        BigDecimal b = money(previousHt);
        BigDecimal c = a.subtract(b);
        BigDecimal d = percent(c, t.vatRate());
        BigDecimal e = c.add(d);
        BigDecimal f = percent(t.retentionOnHt() ? c : e, t.retentionRate());
        BigDecimal open = money(t.advanceAmount()).subtract(money(advanceRepaidBefore)).max(BigDecimal.ZERO.setScale(3));
        BigDecimal g = percent(c, t.advanceRecoveryRate()).min(open).max(BigDecimal.ZERO.setScale(3));
        BigDecimal h = percent(e, t.rsRate());
        BigDecimal i = percent(d, t.vatWithholdingRate());
        return new Figures(a, b, c, d, e, f, g, h, i, e.subtract(f).subtract(g).subtract(h).subtract(i));
    }

    /** MK3, from the issued décomptes and the money received from the client on the chantier. */
    public static Account account(BigDecimal marketHt, BigDecimal advance, List<Figures> issued, BigDecimal received) {
        BigDecimal works = issued.isEmpty() ? BigDecimal.ZERO.setScale(3) : issued.get(issued.size() - 1).worksHt();
        BigDecimal net = sum(issued.stream().map(Figures::net).toList());
        BigDecimal due = money(advance).add(net);
        BigDecimal in = money(received);
        BigDecimal left = due.subtract(in);
        BigDecimal kept = sum(issued.stream().map(Figures::retention).toList());
        BigDecimal taxes = sum(issued.stream().map(f -> f.rs().add(f.vatWithheld())).toList());
        String state = left.signum() < 0 ? "RECEIVED_MORE" : left.signum() > 0 ? "TO_COLLECT" : "UP_TO_DATE";
        return new Account(money(marketHt), works, money(advance), net, due, in, left, kept, taxes, state);
    }

    static BigDecimal money(BigDecimal v) {
        return (v == null ? BigDecimal.ZERO : v).setScale(3, RoundingMode.HALF_UP);
    }

    static BigDecimal percent(BigDecimal base, BigDecimal rate) {
        return money(base.multiply(rate == null ? BigDecimal.ZERO : rate).divide(HUNDRED, 8, RoundingMode.HALF_UP));
    }

    static BigDecimal sum(List<BigDecimal> values) {
        return values.stream().map(Decompte::money).reduce(BigDecimal.ZERO.setScale(3), BigDecimal::add);
    }
}
