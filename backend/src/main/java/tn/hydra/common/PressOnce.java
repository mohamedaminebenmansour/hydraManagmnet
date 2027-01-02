package tn.hydra.common;

import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * T439, one press makes one thing. The page writes the number of the press in a header (api.interceptor.ts) and sends the same one again when the answer was lost.
 * Called inside the transaction that makes the thing: refused, or made once with its number. Without the header (the phone app, an old page) nothing changes.
 * A writing that already has the number of its form (a payment, a count, an exit) does not need it: it gives back what was made.
 */
public final class PressOnce {

    public static final String HEADER = "X-Press";

    private PressOnce() {}

    public static void check(JdbcTemplate jdbc, UUID org, UUID person) {
        UUID press = press();
        if (press == null || saidInThisRequest()) return;
        // The second of two presses at the same moment waits here for the first one.
        if (jdbc.update("insert into press_key (org_id, client_key, created_by) values (?, ?, ?) on conflict do nothing", org, press, person) == 0) {
            throw new BusinessRuleException("ALREADY_SAVED", "C'est déjà enregistré : votre premier envoi est bien arrivé. Rechargez la page pour le voir.");
        }
        jdbc.update("delete from press_key where org_id = ? and created_at < now() - interval '7 days'", org);
    }

    /** T455: one press may make many things (an Excel of 200 suppliers). It is the same press, so only the first thing says it. */
    private static boolean saidInThisRequest() {
        var now = RequestContextHolder.currentRequestAttributes();
        if (now.getAttribute(HEADER, RequestAttributes.SCOPE_REQUEST) != null) return true;
        now.setAttribute(HEADER, true, RequestAttributes.SCOPE_REQUEST);
        return false;
    }

    private static UUID press() {
        if (!(RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes now)) return null;
        String said = now.getRequest().getHeader(HEADER);
        if (said == null || said.length() != 36) return null;
        try {
            return UUID.fromString(said);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
