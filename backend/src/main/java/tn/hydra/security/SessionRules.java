package tn.hydra.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.time.Duration;
import java.util.Collection;
import java.util.Set;

/**
 * T16 (SE-01, SE-02): a new session number at login; the end after 1 hour without activity for a person who holds a
 * money or administration right (12 hours for the others), and after 12 hours in all.
 */
public class SessionRules extends OncePerRequestFilter {

    static final Duration SENSITIVE_IDLE = Duration.ofHours(1);
    static final Duration IDLE = Duration.ofHours(12);
    static final Duration MAX_AGE = Duration.ofHours(12);
    /** Session attribute: the moment of the login (epoch milliseconds). */
    static final String LOGIN_AT = "HYDRA_LOGIN_AT";

    /** Rights that move money, open bank accounts or give rights to others. Reading alone is not in the list. */
    private static final Set<String> SENSITIVE = Set.of("CASH_DRAFT", "CASH_SUBMIT", "CASH_POST", "CASH_VOID", "CASH_POT_MANAGE",
            "CASH_GAP_DECIDE", "RIB_APPROVE", "BANK_READ", "BANK_RECONCILE", "PERIOD_CLOSE", "PERIOD_REOPEN", "INVOICE_WRITE",
            "USER_CREATE", "USER_UPDATE", "USER_DEACTIVATE", "ROLE_ASSIGN", "ROLE_MANAGE", "PROCESS_ADMIN", "PARTY_ADMIN", "ORG_SETTINGS");

    /** permissions: as PermissionService gives them, « PERM_X ». */
    public static boolean sensitive(Collection<String> permissions) {
        return permissions.stream().anyMatch(p -> SENSITIVE.contains(p.replaceFirst("^PERM_", "")));
    }

    /** A number known before the login must not open the account after it. */
    public static void renewNumber(HttpServletRequest request) {
        if (request.getSession(false) != null) request.changeSessionId();
    }

    public static void started(HttpSession session, Collection<String> permissions) {
        session.setAttribute(LOGIN_AT, System.currentTimeMillis());
        Duration idle = sensitive(permissions) ? SENSITIVE_IDLE : IDLE;
        session.setMaxInactiveInterval((int) idle.toSeconds());
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        HttpSession session = request.getSession(false);
        if (session != null && session.getAttribute(LOGIN_AT) instanceof Long at
                && System.currentTimeMillis() - at > MAX_AGE.toMillis()) {
            session.invalidate();
            SecurityContextHolder.clearContext();       // the next filters answer 401: sign in again
        }
        chain.doFilter(request, response);
    }
}
