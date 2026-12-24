package tn.hydra.purchase.quote;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The quotes of one need, on OUR quantities (docs/modules/purchase/devis.md DV6 to DV9, DV12, DV14). Pure Java: no database, no mark, no choice made for the
 * person. The best split is found by trying every group of suppliers, so it is exact.
 */
final class Comparison {

    record Need(UUID id, UUID itemId, String item, String unit, BigDecimal quantity) {}

    record OfferLine(UUID itemId, BigDecimal factor, BigDecimal quantity, BigDecimal unitPrice, BigDecimal discountPct) {}

    /** transportAmount: zero when included; null when nobody knows it. */
    record Offer(UUID id, UUID supplierId, String supplier, String number, LocalDate quotedOn, LocalDate validUntil, BigDecimal discountPct, BigDecimal transportAmount,
                 Integer deliveryDays, Integer paymentDays, List<OfferLine> lines) {}

    /** price: one of our units, net. shortOf: what the supplier offers when it is less than our quantity. cheapest: of all the quotes, for this material. */
    record Cell(UUID needId, BigDecimal price, BigDecimal cost, BigDecimal shortOf, boolean cheapest) {}

    /** total: goods and transport; without the transport while it is unknown. toLink: lines nobody linked to a material, or without a factor. best: complete, transport known, lowest total. */
    record Column(UUID quoteId, UUID supplierId, String supplier, String number, LocalDate quotedOn, LocalDate validUntil, boolean expired, Integer deliveryDays, LocalDate arrives,
                  boolean late, Integer paymentDays, List<Cell> cells, BigDecimal goods, BigDecimal transport, BigDecimal total, int missing, int toLink, boolean best) {}

    record Part(UUID quoteId, String supplier, List<String> items, BigDecimal goods, BigDecimal transport) {}

    /** saves: against the best single supplier; null when no supplier has everything. */
    record Split(List<Part> parts, BigDecimal total, BigDecimal saves) {}

    record Result(List<Column> columns, Split split) {}

    /** 2^12 groups at most; above it the split is not looked for. */
    private static final int MAX_SPLIT = 12;

    private Comparison() {}

    static Result of(List<Need> needs, List<Offer> offers, LocalDate neededOn, LocalDate today) {
        List<Map<UUID, Cell>> cells = offers.stream().map(o -> cells(needs, o)).toList();
        Map<UUID, BigDecimal> lowest = new LinkedHashMap<>();
        cells.forEach(m -> m.values().forEach(c -> lowest.merge(c.needId(), c.cost(), BigDecimal::min)));

        List<Column> columns = new ArrayList<>();
        for (int i = 0; i < offers.size(); i++) columns.add(column(offers.get(i), needs, cells.get(i), lowest, neededOn, today));
        BigDecimal best = columns.stream().filter(Comparison::rankable).map(Column::total).min(Comparator.naturalOrder()).orElse(null);
        List<Column> sorted = columns.stream().map(c -> best != null && rankable(c) && c.total().compareTo(best) == 0 ? best(c) : c)
                .sorted(Comparator.comparingInt(Column::missing).thenComparing(Column::total).thenComparing(Column::supplier)).toList();
        return new Result(sorted, split(needs, offers, cells, best));
    }

    /** DV8: a quote without everything, or with an unknown transport, is shown but is never « the cheapest ». */
    private static boolean rankable(Column c) { return c.missing() == 0 && c.transport() != null && !c.cells().isEmpty(); }

    private static Map<UUID, Cell> cells(List<Need> needs, Offer o) {
        Map<UUID, Cell> out = new LinkedHashMap<>();
        for (Need n : needs) {
            for (OfferLine l : o.lines()) {
                if (!n.itemId().equals(l.itemId()) || l.factor() == null || l.unitPrice() == null) continue;
                BigDecimal offered = l.quantity() == null ? null : l.quantity().multiply(l.factor());
                Cell c = new Cell(n.id(), QuoteRules.ourPrice(l.unitPrice(), l.discountPct(), o.discountPct(), l.factor()),
                        QuoteRules.cost(n.quantity(), l.unitPrice(), l.discountPct(), o.discountPct(), l.factor()),
                        offered != null && offered.compareTo(n.quantity()) < 0 ? offered.stripTrailingZeros() : null, false);
                out.merge(n.id(), c, (a, b) -> b.cost().compareTo(a.cost()) < 0 ? b : a);
            }
        }
        return out;
    }

    private static Column column(Offer o, List<Need> needs, Map<UUID, Cell> cells, Map<UUID, BigDecimal> lowest, LocalDate neededOn, LocalDate today) {
        List<Cell> shown = cells.values().stream().map(c -> new Cell(c.needId(), c.price(), c.cost(), c.shortOf(), c.cost().compareTo(lowest.get(c.needId())) == 0)).toList();
        BigDecimal goods = shown.stream().map(Cell::cost).reduce(BigDecimal.ZERO, BigDecimal::add);
        LocalDate arrives = o.deliveryDays() == null ? null : today.plusDays(o.deliveryDays());
        return new Column(o.id(), o.supplierId(), o.supplier(), o.number(), o.quotedOn(), o.validUntil(), o.validUntil() != null && o.validUntil().isBefore(today), o.deliveryDays(), arrives,
                arrives != null && neededOn != null && arrives.isAfter(neededOn), o.paymentDays(), shown, goods, o.transportAmount(),
                o.transportAmount() == null ? goods : goods.add(o.transportAmount()), needs.size() - shown.size(),
                (int) o.lines().stream().filter(l -> l.itemId() == null || l.factor() == null).count(), false);
    }

    private static Column best(Column c) {
        return new Column(c.quoteId(), c.supplierId(), c.supplier(), c.number(), c.quotedOn(), c.validUntil(), c.expired(), c.deliveryDays(), c.arrives(), c.late(), c.paymentDays(), c.cells(),
                c.goods(), c.transport(), c.total(), c.missing(), c.toLink(), true);
    }

    /** DV12: every group of at least two quotes with a known transport; each one brings its whole transport. Nothing when it saves nothing. */
    private static Split split(List<Need> needs, List<Offer> offers, List<Map<UUID, Cell>> cells, BigDecimal best) {
        List<Integer> known = new ArrayList<>();
        for (int i = 0; i < offers.size(); i++) if (offers.get(i).transportAmount() != null && !cells.get(i).isEmpty()) known.add(i);
        if (known.size() < 2 || known.size() > MAX_SPLIT) return null;
        BigDecimal lowest = best;
        int[] chosen = null;
        for (int group = 1; group < 1 << known.size(); group++) {
            if (Integer.bitCount(group) < 2) continue;
            int[] from = new int[needs.size()];
            BigDecimal total = BigDecimal.ZERO;
            for (int k = 0; k < known.size(); k++) if ((group >> k & 1) == 1) total = total.add(offers.get(known.get(k)).transportAmount());
            for (int n = 0; n < from.length && total != null; n++) {
                Cell low = null;
                for (int k = 0; k < known.size(); k++) {
                    Cell c = (group >> k & 1) == 1 ? cells.get(known.get(k)).get(needs.get(n).id()) : null;
                    if (c != null && (low == null || c.cost().compareTo(low.cost()) < 0)) { low = c; from[n] = known.get(k); }
                }
                total = low == null ? null : total.add(low.cost());
            }
            if (total != null && (lowest == null || total.compareTo(lowest) < 0)) { lowest = total; chosen = from; }
        }
        return chosen == null ? null : new Split(parts(needs, offers, cells, chosen), lowest, best == null ? null : best.subtract(lowest));
    }

    private static List<Part> parts(List<Need> needs, List<Offer> offers, List<Map<UUID, Cell>> cells, int[] from) {
        Map<Integer, List<Need>> by = new LinkedHashMap<>();
        for (int n = 0; n < from.length; n++) by.computeIfAbsent(from[n], x -> new ArrayList<>()).add(needs.get(n));
        return by.entrySet().stream().map(e -> new Part(offers.get(e.getKey()).id(), offers.get(e.getKey()).supplier(), e.getValue().stream().map(Need::item).toList(),
                e.getValue().stream().map(n -> cells.get(e.getKey()).get(n.id()).cost()).reduce(BigDecimal.ZERO, BigDecimal::add), offers.get(e.getKey()).transportAmount())).toList();
    }
}
