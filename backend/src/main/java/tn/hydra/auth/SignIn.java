package tn.hydra.auth;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.stereotype.Service;
import tn.hydra.audit.EventLogService;
import tn.hydra.auth.AuthController.CodeRequest;
import tn.hydra.auth.AuthController.MeResponse;
import tn.hydra.auth.second.SecondStepService;
import tn.hydra.auth.support.SupportVisit;
import tn.hydra.cash.count.HeldMoney;
import tn.hydra.security.HydraUserDetailsService;
import tn.hydra.security.PasswordChangeRequiredFilter;
import tn.hydra.security.PermissionService;
import tn.hydra.modules.HydraModule;
import tn.hydra.modules.Modules;
import tn.hydra.security.SessionRules;
import tn.hydra.tenant.TenantContext;
import tn.hydra.user.AppUser;
import tn.hydra.user.AppUserRepository;

import java.io.Serializable;
import java.time.Duration;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * The end of a sign-in: straight after the password, or after the code of the phone (T121, D250).
 * No company is known yet in these requests (TenantContextFilter ran before): the work runs inside the company
 * of the person, found through hydra_login_lookup (SECURITY DEFINER, F2).
 */
@Service
public class SignIn {

    static final Duration TIME_FOR_CODE = Duration.ofMinutes(5);
    static final String PENDING = "HYDRA_SECOND_STEP";
    static final String DEVICE_COOKIE = "HYDRA_DEVICE";

    /** The password was good at this moment. password: a print of it, so a password changed since then asks again. */
    record Pending(String email, long at, int password) implements Serializable {}

    private final SecurityContextRepository contexts = new HttpSessionSecurityContextRepository();
    private final AppUserRepository users;
    private final HydraUserDetailsService accounts;
    private final PermissionService permissions;
    private final SecondStepService steps;
    private final LoginRateLimiter rateLimiter;
    private final EventLogService audit;
    private final JdbcTemplate jdbc;
    private final HeldMoney held;
    private final Modules modules;
    private final boolean httpsOnly;

    public SignIn(AppUserRepository users, HydraUserDetailsService accounts, PermissionService permissions, SecondStepService steps,
                  LoginRateLimiter rateLimiter, EventLogService audit, JdbcTemplate jdbc, HeldMoney held, Modules modules,
                  @Value("${server.servlet.session.cookie.secure:true}") boolean httpsOnly) {
        this.users = users;
        this.accounts = accounts;
        this.permissions = permissions;
        this.steps = steps;
        this.rateLimiter = rateLimiter;
        this.audit = audit;
        this.jdbc = jdbc;
        this.held = held;
        this.modules = modules;
        this.httpsOnly = httpsOnly;
    }

    /** After a good password: null = no code needed. Else the session waits for the code and opens nothing before; the days this device can be known. */
    Integer needsCode(String email, HttpServletRequest request) {
        return inCompanyOf(email, () -> {
            AppUser u = users.findByEmail(email).orElseThrow();
            if (!steps.isOn(u.getId()) || steps.knows(u, device(request))) return null;
            request.getSession().setAttribute(PENDING, new Pending(email, System.currentTimeMillis(), u.getPasswordHash().hashCode()));
            return steps.deviceDays(u);
        });
    }

    ResponseEntity<?> withCode(CodeRequest body, HttpServletRequest request, HttpServletResponse response) {
        HttpSession session = request.getSession(false);
        if (session == null || !(session.getAttribute(PENDING) instanceof Pending p) || System.currentTimeMillis() - p.at() > TIME_FOR_CODE.toMillis()) return again();
        String ip = request.getRemoteAddr();
        if (rateLimiter.isBlocked(p.email(), ip)) return refuse(HttpStatus.TOO_MANY_REQUESTS, "TOO_MANY_ATTEMPTS", "Trop de tentatives. Réessayez dans 15 minutes.");
        UserDetails account = accounts.loadUserByUsername(p.email());
        if (!account.isEnabled() || account.getPassword().hashCode() != p.password()) return again();
        boolean good = inCompanyOf(p.email(), () -> {
            UUID id = users.findByEmail(p.email()).orElseThrow().getId();
            if (steps.accept(id, body.code())) return true;
            audit.log("SECOND_STEP_FAILURE", "app_user", id, null);
            return false;
        });
        if (!good) {
            rateLimiter.recordFailure(p.email(), ip);
            return refuse(HttpStatus.UNAUTHORIZED, "WRONG_CODE", "Code incorrect ou déjà utilisé. Attendez le code suivant et réessayez.");
        }
        session.removeAttribute(PENDING);
        Authentication auth = UsernamePasswordAuthenticationToken.authenticated(account, null, account.getAuthorities());
        return ResponseEntity.ok(finish(auth, body.remember(), request, response));
    }

    MeResponse finish(Authentication auth, boolean remember, HttpServletRequest request, HttpServletResponse response) {
        String email = auth.getName();
        rateLimiter.recordSuccess(email);
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(auth);
        SecurityContextHolder.setContext(context);
        SessionRules.renewNumber(request);
        contexts.saveContext(context, request, response);
        return inCompanyOf(email, () -> {
            AppUser u = users.findByEmail(email).orElseThrow();
            jdbc.update("""
                    update app_user set last_login_at = now(),
                                        first_login_at = coalesce(first_login_at, now())
                    where id = ?
                    """, u.getId());
            // The two duties before anything else are kept in the session, so the filter does not ask the database each time (U1, T121).
            HttpSession session = request.getSession(false);
            if (session != null) {
                session.setAttribute(PasswordChangeRequiredFilter.SESSION_FLAG, Boolean.TRUE.equals(u.getMustChangePassword()));
                session.setAttribute(PasswordChangeRequiredFilter.SECOND_STEP_FLAG, !steps.isOn(u.getId()) && steps.required(u));
            }
            if (remember) remember(u, response);
            audit.log("LOGIN_SUCCESS", "app_user", null, "{\"email\":\"" + email + "\"}");
            MeResponse answer = me(email, session);
            if (session != null) SessionRules.started(session, answer.permissions());
            return answer;
        });
    }

    /** support: this session is the one of the support, and until when (T201). */
    public MeResponse me(String email, HttpSession session) {
        AppUser u = users.findByEmail(email).orElseThrow();
        boolean owner = Boolean.TRUE.equals(u.getIsOwner());
        Set<String> perms = owner ? permissions.allPermissions() : permissions.permissionsOf(u.getId());
        Modules.Off off = modules.off(u.getOrgId());        // T411
        perms.removeAll(off.authorities());
        return new MeResponse(u.getId(), u.getEmail(), u.getFullName(), owner, Boolean.TRUE.equals(u.getMustChangePassword()),
                u.getPhone(), u.getJobTitle(), u.getLastLoginAt(), u.getPasswordChangedAt(), perms, held.holdsBox(u) && !off.modules().contains(HydraModule.CASH.name()),
                session != null && Boolean.TRUE.equals(session.getAttribute(PasswordChangeRequiredFilter.SECOND_STEP_FLAG)),
                session != null && session.getAttribute(SupportVisit.SESSION_KEY) instanceof SupportVisit v ? v : null,
                jdbc.queryForList("select 1 from company_start_mark where org_id = ? and item = 'MENU_ALL'", Integer.class, u.getOrgId()).isEmpty(), off.modules());
    }

    private void remember(AppUser u, HttpServletResponse response) {
        String device = steps.remember(u);
        if (device == null) return;
        response.addHeader(HttpHeaders.SET_COOKIE, ResponseCookie.from(DEVICE_COOKIE, device).httpOnly(true).secure(httpsOnly).sameSite("Lax")
                .path("/api/auth").maxAge(Duration.ofDays(steps.deviceDays(u))).build().toString());
    }

    private static String device(HttpServletRequest request) {
        if (request.getCookies() == null) return null;
        for (Cookie c : request.getCookies()) if (DEVICE_COOKIE.equals(c.getName())) return c.getValue();
        return null;
    }

    private <T> T inCompanyOf(String email, Supplier<T> work) {
        Map<String, Object> ids = jdbc.queryForMap("select id, org_id from hydra_login_lookup(?)", email);
        return TenantContext.callAs((UUID) ids.get("org_id"), (UUID) ids.get("id"), work::get);
    }

    private static ResponseEntity<?> again() {
        return refuse(HttpStatus.UNAUTHORIZED, "SIGN_IN_AGAIN", "Le délai est passé. Entrez à nouveau votre mot de passe.");
    }

    private static ResponseEntity<?> refuse(HttpStatus status, String code, String message) {
        return ResponseEntity.status(status).body(Map.of("code", code, "message", message));
    }
}
