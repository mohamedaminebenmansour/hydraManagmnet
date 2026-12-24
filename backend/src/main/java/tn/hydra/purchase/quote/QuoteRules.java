package tn.hydra.purchase.quote;

import tn.hydra.common.WordMatch;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;

/** The arithmetic of a quote (docs/modules/purchase/devis.md DV3, DV6). Exact numbers, rounded once, to the millime. */
final class QuoteRules {

    record Amounts(BigDecimal quantity, BigDecimal unitPrice, BigDecimal discountPct, BigDecimal printedTotal) {}

    /** line: from 1; null for the total of the paper. */
    record Gap(Integer line, BigDecimal printed, BigDecimal calculated) {}

    private static final BigDecimal HUNDRED = new BigDecimal("100");
    private static final BigDecimal TOLERANCE = new BigDecimal("0.005");
    private static final BigDecimal HALF = new BigDecimal("0.0005");

    private QuoteRules() {}

    /** null while the quantity or the price is missing. */
    static BigDecimal lineTotal(BigDecimal quantity, BigDecimal unitPrice, BigDecimal discountPct) {
        return quantity == null || unitPrice == null ? null : quantity.multiply(unitPrice).multiply(kept(discountPct)).setScale(3, RoundingMode.HALF_UP);
    }

    /** Lines less the discount of the whole paper, without transport. null when one line has no amount: a partial total would look like the total. */
    static BigDecimal total(List<Amounts> lines, BigDecimal discountPct) {
        BigDecimal sum = BigDecimal.ZERO;
        for (Amounts l : lines) {
            BigDecimal t = lineTotal(l.quantity(), l.unitPrice(), l.discountPct());
            if (t == null) return null;
            sum = sum.add(t);
        }
        return lines.isEmpty() ? null : sum.multiply(kept(discountPct)).setScale(3, RoundingMode.HALF_UP);
    }

    /** DV3: what is printed and does not fall right. The printed total may hold the transport or not: both are accepted. */
    static List<Gap> gaps(List<Amounts> lines, BigDecimal discountPct, BigDecimal transport, BigDecimal printedTotal) {
        List<Gap> out = new ArrayList<>();
        for (int i = 0; i < lines.size(); i++) {
            Amounts l = lines.get(i);
            BigDecimal t = lineTotal(l.quantity(), l.unitPrice(), l.discountPct());
            if (t != null && l.printedTotal() != null && far(l.printedTotal(), t, slack(l))) out.add(new Gap(i + 1, l.printedTotal(), t));
        }
        BigDecimal total = total(lines, discountPct), slack = lines.stream().map(QuoteRules::slack).reduce(BigDecimal.ZERO, BigDecimal::add);
        if (total != null && printedTotal != null && far(printedTotal, total, slack) && (transport == null || far(printedTotal, total.add(transport), slack))) {
            out.add(new Gap(null, printedTotal, total));
        }
        return out;
    }

    /** DV6, DV7: what our quantity costs at this price. factor: our units in one unit of the supplier. */
    static BigDecimal cost(BigDecimal ourQuantity, BigDecimal unitPrice, BigDecimal lineDiscount, BigDecimal quoteDiscount, BigDecimal factor) {
        return ourQuantity.multiply(unitPrice).multiply(kept(lineDiscount)).multiply(kept(quoteDiscount)).divide(factor, 3, RoundingMode.HALF_UP);
    }

    /** The net price of one of our units, to be read by a person. The cost never starts from this rounded number. */
    static BigDecimal ourPrice(BigDecimal unitPrice, BigDecimal lineDiscount, BigDecimal quoteDiscount, BigDecimal factor) {
        return cost(BigDecimal.ONE, unitPrice, lineDiscount, quoteDiscount, factor);
    }

    /** « M³ », « m3 » and « m 3 » are one unit. Two words are never said to be the same unit: a person gives the factor once. */
    static String unitKey(String unit) {
        return unit == null ? "" : WordMatch.plain(unit.replace('²', '2').replace('³', '3')).replaceAll("[\\s.]+", "");
    }

    private static boolean far(BigDecimal a, BigDecimal b, BigDecimal slack) { return a.subtract(b).abs().compareTo(slack) > 0; }

    /** A supplier multiplies his hidden price and prints it rounded to the millime: half a millime per unit is not a mistake. */
    private static BigDecimal slack(Amounts l) { return l.quantity() == null ? TOLERANCE : TOLERANCE.max(l.quantity().add(BigDecimal.ONE).multiply(HALF)); }

    private static BigDecimal kept(BigDecimal pct) {
        return pct == null ? BigDecimal.ONE : HUNDRED.subtract(pct).movePointLeft(2);
    }
}
