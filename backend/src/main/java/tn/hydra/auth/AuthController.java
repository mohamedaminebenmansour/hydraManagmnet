package tn.hydra.auth;

import org.springframework.security.access.prepost.PreAuthorize;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.web.bind.annotation.*;
import tn.hydra.audit.EventLogService;
import tn.hydra.cash.count.HeldMoney;
import tn.hydra.security.PasswordChangeRequiredFilter;
import tn.hydra.security.PasswordPolicy;
import tn.hydra.security.PermissionService;
import tn.hydra.security.SessionRules;
import tn.hydra.mail.MailService;
import tn.hydra.tenant.TenantContext;
import tn.hydra.user.AppUser;
import tn.hydra.user.AppUserRepository;

import java.time.Instant;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthenticationManager authManager;
    private final SecurityContextRepository contextRepository = new HttpSessionSecurityContextRepository();
    private final AppUserRepository users;
    private final PermissionService permissions;
    private final EventLogService audit;
    private final tn.hydra.user.UserService userService;
    private final LoginRateLimiter rateLimiter;
    private final JdbcTemplate jdbc;
    private final PasswordPolicy passwordPolicy;
    private final MailService mailService;
    private final HeldMoney held;

    public AuthController(AuthenticationManager authManager, AppUserRepository users,
                          PermissionService permissions, EventLogService audit,
                          tn.hydra.user.UserService userService, LoginRateLimiter rateLimiter,
                          JdbcTemplate jdbc, PasswordPolicy passwordPolicy, MailService mailService, HeldMoney held) {
        this.authManager = authManager;
        this.users = users;
        this.permissions = permissions;
        this.audit = audit;
        this.userService = userService;
        this.rateLimiter = rateLimiter;
        this.jdbc = jdbc;
        this.passwordPolicy = passwordPolicy;
        this.mailService = mailService;
        this.held = held;
    }

    public record LoginRequest(String email, String password) {}

    public record MeResponse(UUID id, String email, String fullName, boolean isOwner,
                             boolean mustChangePassword,
                             String phone, String jobTitle,
                             Instant lastLoginAt, Instant passwordChangedAt,
                             Set<String> permissions,
                             boolean holdsCashBox) {

        /** Old 6-arg shape kept for the LoginRateLimitDbTest which constructs MeResponse directly. */
        public MeResponse(UUID id, String email, String fullName, boolean isOwner,
                          boolean mustChangePassword, Set<String> permissions) {
            this(id, email, fullName, isOwner, mustChangePassword, null, null, null, null, permissions, false);
        }
    }

    @PostMapping("/login")
    public ResponseEntity<?> login(@RequestBody LoginRequest body,
                                   HttpServletRequest request, HttpServletResponse response) {
        // Brute-force guard: 5 failures per email / 20 per IP in 15 minutes → 429.
        String ip = request.getRemoteAddr(); // client IP (server.forward-headers-strategy=framework)
        if (rateLimiter.isBlocked(body.email(), ip)) {
            return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                    .body(Map.of("code", "TOO_MANY_ATTEMPTS",
                            "message", "Trop de tentatives. Réessayez dans 15 minutes."));
        }
        Authentication auth;
        try {
            auth = authManager.authenticate(
                    new UsernamePasswordAuthenticationToken(body.email(), body.password()));
        } catch (AuthenticationException e) {
            rateLimiter.recordFailure(body.email(), ip);
            audit.log("LOGIN_FAILURE", null, null, "{\"attemptedEmail\":\"" + body.email() + "\"}");
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of("code", "LOGIN_FAILED", "message", "Email ou mot de passe incorrect"));
        }
        rateLimiter.recordSuccess(body.email());
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(auth);
        SecurityContextHolder.setContext(context);
        SessionRules.renewNumber(request);
        contextRepository.saveContext(context, request, response);

        // F2: no company is known yet in this request (TenantContextFilter ran before login):
        // run the rest inside the user's company, found through hydra_login_lookup (SECURITY DEFINER).
        Map<String, Object> ids = jdbc.queryForMap(
                "select id, org_id from hydra_login_lookup(?)", body.email());
        MeResponse me = TenantContext.callAs((UUID) ids.get("org_id"), (UUID) ids.get("id"), () -> {
            // U1: set last_login_at = now(), first_login_at = now() if null
            AppUser u = users.findByEmail(body.email()).orElseThrow();
            jdbc.update("""
                    update app_user set last_login_at = now(),
                                        first_login_at = coalesce(first_login_at, now())
                    where id = ?
                    """, u.getId());

            // U1: store the must_change_password flag in the session so the filter doesn't hit the DB
            HttpSession session = request.getSession(false);
            if (session != null) {
                session.setAttribute(PasswordChangeRequiredFilter.SESSION_FLAG,
                        Boolean.TRUE.equals(u.getMustChangePassword()));
            }

            audit.log("LOGIN_SUCCESS", "app_user", null, "{\"email\":\"" + body.email() + "\"}");
            MeResponse answer = meResponse(body.email());
            if (session != null) SessionRules.started(session, answer.permissions());
            return answer;
        });
        return ResponseEntity.ok(me);
    }

    @PreAuthorize("isAuthenticated()")
    @GetMapping("/me")
    public ResponseEntity<?> me() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated() || auth instanceof AnonymousAuthenticationToken) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        return ResponseEntity.ok(meResponse(auth.getName()));
    }

    /** GET /api/auth/password-policy (public) — {minLength, maxLength, rules}. */
    @GetMapping("/password-policy")
    public ResponseEntity<?> passwordPolicy() {
        return ResponseEntity.ok(Map.of(
                "minLength", passwordPolicy.minLength(),
                "maxLength", passwordPolicy.maxLength(),
                "rules", passwordPolicy.rules()));
    }

    /** GET /api/auth/mail-status (public) — {enabled} so the login page knows what to show. */
    @GetMapping("/mail-status")
    public ResponseEntity<?> mailStatus() {
        return ResponseEntity.ok(Map.of("enabled", mailService.isEnabled()));
    }

    public record ChangePasswordRequest(String oldPassword, String newPassword) {}

    @PreAuthorize("isAuthenticated()")
    @PostMapping("/change-password")
    public ResponseEntity<?> changePassword(@RequestBody ChangePasswordRequest body,
                                            Authentication auth, HttpServletRequest request) {
        userService.changeMyPassword(auth, body.oldPassword(), body.newPassword());
        SessionRules.renewNumber(request);
        return ResponseEntity.ok().build();
    }

    @PreAuthorize("isAuthenticated()")
    @PostMapping("/logout")
    public ResponseEntity<?> logout(HttpServletRequest request) {
        audit.log("LOGOUT", null, null, null);
        SecurityContextHolder.clearContext();
        HttpSession session = request.getSession(false);
        if (session != null) session.invalidate();
        return ResponseEntity.ok().build();
    }

    private MeResponse meResponse(String email) {
        AppUser u = users.findByEmail(email).orElseThrow();
        Set<String> perms = Boolean.TRUE.equals(u.getIsOwner())
                ? permissions.allPermissions()
                : permissions.permissionsOf(u.getId());
        return new MeResponse(u.getId(), u.getEmail(), u.getFullName(),
                Boolean.TRUE.equals(u.getIsOwner()),
                Boolean.TRUE.equals(u.getMustChangePassword()),
                u.getPhone(), u.getJobTitle(),
                u.getLastLoginAt(), u.getPasswordChangedAt(),
                perms, held.holdsBox(u));
    }
}