package tn.hydra.auth;

import org.springframework.security.access.prepost.PreAuthorize;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.*;
import tn.hydra.audit.EventLogService;
import tn.hydra.common.JsonText;
import tn.hydra.security.PasswordPolicy;
import tn.hydra.security.SessionRules;
import tn.hydra.mail.MailService;
import tn.hydra.notice.push.PushController;
import tn.hydra.notice.push.PushService;

import java.time.Instant;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthenticationManager authManager;
    private final EventLogService audit;
    private final tn.hydra.user.UserService userService;
    private final LoginRateLimiter rateLimiter;
    private final PasswordPolicy passwordPolicy;
    private final MailService mailService;
    private final SignIn signIn;
    private final PushService push;

    public AuthController(AuthenticationManager authManager, EventLogService audit,
                          tn.hydra.user.UserService userService, LoginRateLimiter rateLimiter,
                          PasswordPolicy passwordPolicy, MailService mailService, SignIn signIn, PushService push) {
        this.push = push;
        this.authManager = authManager;
        this.audit = audit;
        this.userService = userService;
        this.rateLimiter = rateLimiter;
        this.passwordPolicy = passwordPolicy;
        this.mailService = mailService;
        this.signIn = signIn;
    }

    public record LoginRequest(String email, String password) {}

    public record MeResponse(UUID id, String email, String fullName, boolean isOwner,
                             boolean mustChangePassword,
                             String phone, String jobTitle,
                             Instant lastLoginAt, Instant passwordChangedAt,
                             Set<String> permissions,
                             boolean holdsCashBox,
                             boolean mustSetSecondStep,
                             tn.hydra.auth.support.SupportVisit support,
                             boolean simpleMenu,
                             Set<String> offModules) {

        /** Old 6-arg shape kept for the LoginRateLimitDbTest which constructs MeResponse directly. */
        public MeResponse(UUID id, String email, String fullName, boolean isOwner,
                          boolean mustChangePassword, Set<String> permissions) {
            this(id, email, fullName, isOwner, mustChangePassword, null, null, null, null, permissions, false, false, null, true, Set.of());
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
            audit.log("LOGIN_FAILURE", null, null, "{\"attemptedEmail\":\"" + JsonText.escape(body.email()) + "\"}");
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of("code", "LOGIN_FAILED", "message", "Email ou mot de passe incorrect"));
        }
        Integer deviceDays = signIn.needsCode(body.email(), request);
        if (deviceDays != null) return ResponseEntity.status(HttpStatus.ACCEPTED).body(Map.of("secondStep", true, "deviceDays", deviceDays));
        return ResponseEntity.ok(signIn.finish(auth, false, request, response));
    }

    /** remember: this device is not asked again, for the time chosen by the company. */
    public record CodeRequest(String code, boolean remember) {}

    /** T121: the second step, after a good password in the same session. */
    @PostMapping("/login/code")
    public ResponseEntity<?> loginCode(@RequestBody CodeRequest body, HttpServletRequest request, HttpServletResponse response) {
        return signIn.withCode(body, request, response);
    }

    @PreAuthorize("isAuthenticated()")
    @GetMapping("/me")
    public ResponseEntity<?> me(HttpServletRequest request) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated() || auth instanceof AnonymousAuthenticationToken) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        return ResponseEntity.ok(signIn.me(auth.getName(), request.getSession(false)));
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
    public ResponseEntity<?> logout(HttpServletRequest request, Authentication auth) {
        audit.log("LOGOUT", null, null, null);
        HttpSession session = request.getSession(false);
        if (session != null) push.signedOut(auth, (UUID) session.getAttribute(PushController.SESSION));     // T184: signed out, told nothing more
        SecurityContextHolder.clearContext();
        if (session != null) session.invalidate();
        return ResponseEntity.ok().build();
    }
}
