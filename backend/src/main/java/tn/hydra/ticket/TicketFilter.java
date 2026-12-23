package tn.hydra.ticket;

import java.util.List;

/** What the status filter of the list of « Signalements » means in SQL. Two words are not a status: ACTIVE and FREE. */
final class TicketFilter {

    private TicketFilter() {}

    /** ACTIVE (T19): not closed, not cancelled. FREE (T111): reported by somebody, still to repair, and nobody has it. */
    static String status(String status, List<Object> args) {
        if (status == null || status.isBlank()) return "";
        return switch (status.trim()) {
            case "ACTIVE" -> " and t.status not in ('CLOSED','CANCELLED')";
            case "FREE" -> " and t.assigned_to is null and t.type in ('PROBLEME','RESERVE','DEMANDE') and t.status not in ('RESOLVED','CLOSED','CANCELLED')";
            default -> {
                args.add(status.trim());
                yield " and t.status = ?";
            }
        };
    }
}
