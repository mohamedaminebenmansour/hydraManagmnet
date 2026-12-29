package tn.hydra.ticket;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** The types of a signalement for the screens: label, icon, colour, default delay, « après » photo, ordered categories, statuses. */
final class TicketCatalog {

    /**
     * T337: these two lead nowhere. A need is said in « J'ai besoin de… », where the store and the buyer see it; a visa asked nobody.
     * They leave the choice of a new signalement. The old ones stay readable, and the API still accepts them.
     */
    private static final Set<TicketType> NO_LONGER_OFFERED = Set.of(TicketType.DEMANDE, TicketType.VISA_DOCUMENT);

    private TicketCatalog() {}

    static List<TicketService.CatalogType> all(Map<String, String> problems) {
        return Arrays.stream(TicketType.values()).map(t -> {
            List<Map<String, String>> categories = new ArrayList<>();
            (t == TicketType.PROBLEME ? problems : t.categories()).forEach((code, label) -> categories.add(entry(code, label)));
            return new TicketService.CatalogType(t.name(), t.label(), t.icon(), t.colour(), t.defaultDays(), t.requiresAfterPhoto(),
                    categories, statusesFor(t), !NO_LONGER_OFFERED.contains(t));
        }).toList();
    }

    private static List<Map<String, String>> statusesFor(TicketType t) {
        List<TicketStatus> order = t == TicketType.VISA_DOCUMENT
                ? List.of(TicketStatus.DRAFT, TicketStatus.IN_REVIEW, TicketStatus.APPROVED, TicketStatus.IFC, TicketStatus.AS_BUILT)
                : List.of(TicketStatus.OPEN, TicketStatus.IN_PROGRESS, TicketStatus.RESOLVED, TicketStatus.CLOSED, TicketStatus.CANCELLED);
        return order.stream().map(s -> entry(s.name(), s.label())).toList();
    }

    private static Map<String, String> entry(String code, String label) {
        Map<String, String> m = new LinkedHashMap<>();
        m.put("code", code);
        m.put("label", label);
        return m;
    }
}
