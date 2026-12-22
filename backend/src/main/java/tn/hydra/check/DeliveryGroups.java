package tn.hydra.check;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

/**
 * DOUBLE_PAY: one payment may pay several deliveries and one delivery may be paid in parts, so deliveries and payments that touch each other are
 * compared as one group. Counting the whole payment on each of its deliveries would invent a double. Pure: no database.
 */
final class DeliveryGroups {

    /** The part of one payment that names deliveries. keys: the numbers as hydra_bl_key writes them. */
    record Part(UUID movementId, String number, LocalDate date, boolean paid, BigDecimal amount, UUID partyId, String partyName, UUID projectId,
                String projectName, List<String> refs, List<String> keys, UUID author) {}

    /** A validated invoice of one delivery; net = what is to pay after withholding. */
    record Invoice(UUID id, String reference, LocalDate date, BigDecimal net, UUID partyId, String key) {}

    /** key: supplier and smallest delivery number, the same at each reading. */
    record Group(String key, UUID partyId, List<String> deliveries, List<Part> parts, List<Invoice> invoices, boolean everyDeliveryInvoiced) {

        /** DC2: one delivery without an invoice and the whole group has no amount to compare. */
        BigDecimal billed() {
            return everyDeliveryInvoiced ? invoices.stream().map(Invoice::net).reduce(BigDecimal.ZERO, BigDecimal::add) : null;
        }

        BigDecimal paid() {
            return parts.stream().map(Part::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
        }
    }

    private DeliveryGroups() {}

    static List<Group> of(Collection<Part> parts, Collection<Invoice> invoices) {
        Map<String, String> parent = new HashMap<>();
        for (Part p : parts) {
            for (String k : p.keys()) union(parent, node(p.partyId(), p.keys().getFirst()), node(p.partyId(), k));
        }
        Map<String, List<Part>> byRoot = new TreeMap<>();
        for (Part p : parts) {
            if (!p.keys().isEmpty()) byRoot.computeIfAbsent(find(parent, node(p.partyId(), p.keys().getFirst())), k -> new ArrayList<>()).add(p);
        }
        Map<String, List<Invoice>> billed = new HashMap<>();
        for (Invoice i : invoices) billed.computeIfAbsent(node(i.partyId(), i.key()), k -> new ArrayList<>()).add(i);
        return byRoot.values().stream().map(list -> group(list, billed)).toList();
    }

    private static Group group(List<Part> parts, Map<String, List<Invoice>> billed) {
        UUID party = parts.getFirst().partyId();
        Map<String, String> names = new TreeMap<>();
        for (Part p : parts) for (int i = 0; i < p.keys().size(); i++) names.putIfAbsent(p.keys().get(i), p.refs().get(i));
        List<Invoice> invoices = new ArrayList<>();
        boolean every = true;
        for (String k : names.keySet()) {
            List<Invoice> mine = billed.getOrDefault(node(party, k), List.of());
            invoices.addAll(mine);
            every &= !mine.isEmpty();
        }
        return new Group(node(party, names.keySet().iterator().next()), party, List.copyOf(names.values()), parts, invoices, every);
    }

    private static String node(UUID party, String key) { return party + ":" + key; }

    private static String find(Map<String, String> parent, String x) {
        String p = parent.getOrDefault(x, x);
        while (!p.equals(x)) { x = p; p = parent.getOrDefault(x, x); }
        return x;
    }

    private static void union(Map<String, String> parent, String x, String y) {
        String a = find(parent, x), b = find(parent, y);
        if (!a.equals(b)) parent.put(b, a);
    }
}
