package tn.hydra.purchase.match;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * T23: the comparison itself, without database, so every case is a small test. Quantity: never more than received, all invoices
 * together. Price: more than the order by at most the percentage AND the amount of the company. Total: the amount to pay is the
 * sum of the lines, otherwise correct lines would hide a wrong total.
 */
final class Gaps {

    /** Rounding accepted between the lines and the total of the paper, in TND. */
    static final BigDecimal ROUNDING = new BigDecimal("5");

    /** soft: said, but nobody has to explain it. */
    public record Gap(String code, String text, boolean soft) {}

    /** here: quantity of this invoice on the same order line; before: on the other validated invoices. Null = not known. */
    public record Line(UUID id, String description, String uom, BigDecimal qty, BigDecimal unitPrice, BigDecimal amount, boolean linked,
                       String orderUom, BigDecimal ordered, BigDecimal received, BigDecimal here, BigDecimal before, BigDecimal orderPrice) {}

    private Gaps() {}

    static List<Gap> of(Line l, MatchRule.Rule rule) {
        List<Gap> out = new ArrayList<>();
        if (!l.linked()) return out;
        if (l.orderUom() != null && l.uom() != null && !same(l.orderUom(), l.uom())) {
            out.add(new Gap("UNIT", "Facturé en « " + l.uom().trim() + " », commandé en « " + l.orderUom().trim() + " » : quantités non comparables.", false));
            return out;
        }
        BigDecimal total = l.here().add(l.before());
        if (total.compareTo(l.received()) > 0) {
            String already = l.before().signum() > 0 ? " (dont " + qty(l.before()) + " sur d'autres factures)" : "";
            out.add(new Gap("QTY", "Facturé " + qty(total) + already + ", reçu " + qty(l.received()) + " : " + qty(total.subtract(l.received())) + " en trop.", false));
        }
        if (l.unitPrice() != null && l.orderPrice() != null && l.unitPrice().compareTo(l.orderPrice()) > 0) {
            BigDecimal over = l.unitPrice().subtract(l.orderPrice()).multiply(l.qty());
            BigDecimal pct = l.orderPrice().multiply(l.qty()).multiply(rule.pricePct()).divide(new BigDecimal("100"), 3, RoundingMode.HALF_UP);
            if (over.compareTo(pct.min(rule.priceMax())) > 0) {
                out.add(new Gap("PRICE", "Prix facturé " + tnd(l.unitPrice()) + ", prix commandé " + tnd(l.orderPrice()) + " : " + tnd(over) + " TND de plus.", false));
            }
        }
        return out;
    }

    /** The whole invoice. ht: the total written on the paper. orderValue: received at the price of the order, null when it cannot be known. */
    static List<Gap> whole(List<Line> lines, BigDecimal ht, boolean hasOrder, BigDecimal orderValue, BigDecimal otherInvoices) {
        List<Gap> out = new ArrayList<>();
        boolean allPriced = !lines.isEmpty() && lines.stream().allMatch(l -> l.amount() != null);
        if (allPriced && ht != null) {
            BigDecimal sum = lines.stream().map(Line::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
            if (ht.subtract(sum).abs().compareTo(ROUNDING) > 0) {
                out.add(new Gap("TOTAL", "Total HT " + tnd(ht) + ", somme des lignes " + tnd(sum) + " : " + tnd(ht.subtract(sum).abs()) + " TND d'écart.", false));
            }
        }
        if (!hasOrder || lines.stream().allMatch(Line::linked)) return out;
        if (orderValue == null || ht == null) {
            out.add(new Gap("NOT_COMPARED", "Une ligne n'est pas reliée à la commande : HYDRA ne peut pas la comparer.", true));
        } else if (otherInvoices.add(ht).subtract(orderValue).compareTo(ROUNDING) > 0) {
            out.add(new Gap("VALUE", "Facturé " + tnd(otherInvoices.add(ht)) + " TND HT sur cette commande, reçu pour " + tnd(orderValue) + " TND.", false));
        }
        return out;
    }

    private static boolean same(String a, String b) { return a.trim().equalsIgnoreCase(b.trim()); }

    static String qty(BigDecimal q) { return format(q, "#,##0.###"); }

    static String tnd(BigDecimal a) { return format(a, "#,##0.000"); }

    private static String format(BigDecimal n, String pattern) {
        DecimalFormatSymbols s = new DecimalFormatSymbols(Locale.FRANCE);
        s.setGroupingSeparator(' ');
        s.setDecimalSeparator(',');
        return new DecimalFormat(pattern, s).format(n);
    }
}
