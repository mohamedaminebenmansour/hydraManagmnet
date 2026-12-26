package tn.hydra.ticket;

import tn.hydra.user.AppUser;

import java.util.List;

/** What the filters of the list of « Signalements » mean in SQL. The number of a button and the list it opens read the same words here. Three words are not a status: ACTIVE, FREE and VERIFY. */
final class TicketFilter {

    static final String LATE = "t.due_at is not null and t.due_at < current_date and t.status not in ('CLOSED','CANCELLED','AS_BUILT')";
    /** What is finished comes last (T203), then late first, then the nearest day. */
    static final String ORDER = " order by (t.status in ('CLOSED','CANCELLED','AS_BUILT')), (" + LATE + ") desc, t.due_at asc nulls last, t.created_at desc";

    private TicketFilter() {}

    /** ACTIVE (T19): not closed, not cancelled. FREE (T111): reported by somebody, still to repair, and nobody has it. VERIFY (T203): done, and this person may close it. */
    static String status(String status, List<Object> args, AppUser me) {
        if (status == null || status.isBlank()) return "";
        return switch (status.trim()) {
            case "ACTIVE" -> " and t.status not in ('CLOSED','CANCELLED')";
            case "FREE" -> " and t.assigned_to is null and t.type in ('PROBLEME','RESERVE','DEMANDE') and t.status not in ('RESOLVED','CLOSED','CANCELLED')";
            case "VERIFY" -> verify(args, me);
            default -> {
                args.add(status.trim());
                yield " and t.status = ?";
            }
        };
    }

    /** RESOLVED and closable by this person (creator, owner, or project manager), except a RESERVE they resolved themselves (maker-checker). */
    private static String verify(List<Object> args, AppUser me) {
        String done = " and t.status = 'RESOLVED' and (t.type <> 'RESERVE' or t.resolved_by is null or t.resolved_by <> ?)";
        args.add(me.getId());
        if (Boolean.TRUE.equals(me.getIsOwner())) return done;
        args.add(me.getId());
        args.add(me.getId());
        return done + " and (t.created_by = ? or exists (select 1 from project_member pm where pm.project_id = t.project_id and pm.user_id = ? and pm.project_role in ('ADMIN','MANAGER')))";
    }
}
