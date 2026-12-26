package tn.hydra.auth.support;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import tn.hydra.audit.EventLogService;
import tn.hydra.auth.LoginRateLimiter;
import tn.hydra.auth.SignIn;
import tn.hydra.common.JsonText;
import tn.hydra.security.HydraUserDetailsService;
import tn.hydra.security.SessionRules;
import tn.hydra.tenant.TenantContext;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** T201 (PS3): the support comes in with the code of the gérant and a name. No account, no password; the session reads and nothing else ({@link SupportDoor}). */
@RestController
public class SupportSignIn {

    public record Knock(String code, String name) { }

    private record Found(UUID access, UUID org, String email) { }

    private final JdbcTemplate jdbc;
    private final HydraUserDetailsService accounts;
    private final LoginRateLimiter limiter;
    private final EventLogService audit;
    private final SignIn signIn;

    SupportSignIn(JdbcTemplate jdbc, HydraUserDetailsService accounts, LoginRateLimiter limiter, EventLogService audit, SignIn signIn) {
        this.jdbc = jdbc;
        this.accounts = accounts;
        this.limiter = limiter;
        this.audit = audit;
        this.signIn = signIn;
    }

    @PostMapping("/api/support/sign-in")
    public ResponseEntity<?> enter(@RequestBody Knock body, HttpServletRequest request, HttpServletResponse response) {
        String ip = request.getRemoteAddr(), key = "support " + ip;
        if (limiter.isBlocked(key, ip)) return refuse(HttpStatus.TOO_MANY_REQUESTS, "TOO_MANY_ATTEMPTS", "Trop de tentatives. Réessayez dans 15 minutes.");
        String name = body.name() == null ? "" : body.name().strip();
        if (name.length() < 2 || name.length() > 80) return refuse(HttpStatus.BAD_REQUEST, "NAME_REQUIRED", "Écrivez votre nom : le gérant le verra.");
        List<Found> found = jdbc.query("select id, org_id, email from hydra_support_lookup(?)", (r, i) -> new Found(r.getObject(1, UUID.class), r.getObject(2, UUID.class), r.getString(3)),
                SupportAccess.print(body.code() == null ? "" : body.code()));
        if (found.isEmpty()) {
            limiter.recordFailure(key, ip);
            return refuse(HttpStatus.UNAUTHORIZED, "WRONG_CODE", "Ce code n'ouvre rien : il est mal écrit, terminé ou fermé. Demandez au gérant.");
        }
        Found f = found.getFirst();
        limiter.recordSuccess(key);
        UserDetails account = accounts.loadUserByUsername(f.email());
        Authentication auth = UsernamePasswordAuthenticationToken.authenticated(account, null, account.getAuthorities());
        // Whoever was signed in on this browser leaves first: nothing of that session stays in this one.
        if (request.getSession(false) instanceof HttpSession before) before.invalidate();
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(auth);
        SecurityContextHolder.setContext(context);
        HttpSession session = request.getSession(true);
        new HttpSessionSecurityContextRepository().saveContext(context, request, response);
        return TenantContext.callAs(f.org(), null, () -> {
            UUID support = jdbc.queryForObject("select id from app_user where org_id = ? and is_support", UUID.class, f.org());
            return TenantContext.callAs(f.org(), support, () -> {
                Map<String, Object> a = jdbc.queryForMap("select r.label, a.ends_at at time zone 'UTC' as ends from support_access a join role r on r.id = a.role_id where a.id = ? and a.org_id = ?", f.access(), f.org());
                OffsetDateTime until = ((java.sql.Timestamp) a.get("ends")).toLocalDateTime().atOffset(java.time.ZoneOffset.UTC);
                jdbc.update("update support_access set entered_at = coalesce(entered_at, now()), entered_by = case when entered_by is null then ? when position(? in entered_by) > 0 then entered_by else left(entered_by || ', ' || ?, 80) end where id = ? and org_id = ?",
                        name, name, name, f.access(), f.org());
                audit.logAs(f.org(), support, "SUPPORT_ENTERED", "support_access", f.access(), "{\"name\":\"" + JsonText.escape(name) + "\"}");
                session.setAttribute(SupportVisit.SESSION_KEY, new SupportVisit(f.access(), f.org(), until.toInstant(), (String) a.get("label")));
                var me = signIn.me(f.email(), session);
                SessionRules.started(session, me.permissions());
                return ResponseEntity.ok(me);
            });
        });
    }

    private static ResponseEntity<?> refuse(HttpStatus status, String code, String message) { return ResponseEntity.status(status).body(Map.of("code", code, "message", message)); }
}
