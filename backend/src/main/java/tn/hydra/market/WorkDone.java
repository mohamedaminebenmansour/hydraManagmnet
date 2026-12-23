package tn.hydra.market;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * T86 (spec MK11): the billed quantities of one article, each part at the price of the day it was billed, oldest first.
 * A new bordereau version never changes the amount of work already billed. Pure calculation.
 */
final class WorkDone {

    /** line: the bordereau line that gave the price. */
    record Part(UUID line, BigDecimal price, BigDecimal quantity) {}

    private WorkDone() {}

    /** The parts after one more quantity. A negative one takes back the work at this price first, then the latest work; what is left stays negative. */
    static List<Part> add(List<Part> parts, UUID line, BigDecimal price, BigDecimal quantity) {
        List<Part> out = new ArrayList<>(parts);
        BigDecimal rest = quantity;
        if (rest.signum() < 0) {
            rest = takeBack(out, indexOf(out, price), rest);
            for (int i = out.size() - 1; i >= 0 && rest.signum() < 0; i--) rest = takeBack(out, i, rest);
        }
        int at = indexOf(out, price);
        if (rest.signum() != 0) {
            if (at < 0) out.add(new Part(line, price, rest));
            else out.set(at, new Part(out.get(at).line(), price, out.get(at).quantity().add(rest)));
        }
        out.removeIf(p -> p.quantity().signum() == 0);
        return List.copyOf(out);
    }

    static BigDecimal quantity(List<Part> parts) {
        return parts.stream().map(Part::quantity).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    static BigDecimal amount(List<Part> parts) {
        return Decompte.sum(parts.stream().map(p -> Decompte.money(p.quantity().multiply(p.price()))).toList());
    }

    /** The quantity billed at one price; 0 when none. */
    static BigDecimal at(List<Part> parts, BigDecimal price) {
        int i = indexOf(parts, price);
        return i < 0 ? BigDecimal.ZERO : parts.get(i).quantity();
    }

    static int indexOf(List<Part> parts, BigDecimal price) {
        for (int i = 0; i < parts.size(); i++) if (parts.get(i).price().compareTo(price) == 0) return i;
        return -1;
    }

    /** Takes what this part can give; returns what is left to take. */
    private static BigDecimal takeBack(List<Part> parts, int i, BigDecimal rest) {
        if (i < 0 || parts.get(i).quantity().signum() <= 0) return rest;
        Part p = parts.get(i);
        BigDecimal taken = p.quantity().min(rest.negate());
        parts.set(i, new Part(p.line(), p.price(), p.quantity().subtract(taken)));
        return rest.add(taken);
    }
}
