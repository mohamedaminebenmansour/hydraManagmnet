package tn.hydra.auth.phone;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.AuthenticationException;
import org.springframework.stereotype.Service;
import tn.hydra.audit.EventLogService;
import tn.hydra.auth.LoginRateLimiter;
import tn.hydra.auth.second.SecondStepService;
import tn.hydra.tenant.TenantContext;
import tn.hydra.user.AppUser;
import tn.hydra.user.AppUserRepository;

import java.util.Map;
import java.util.UUID;

/**
 * T128 (TP1): a person signs in once on the phone, with the same password, the same code and the same limit of tries as on a
 * computer. No company is known yet: the work runs inside the company of the person, as in {@link tn.hydra.auth.SignIn}.
 */
@Service
public class PhoneSignIn {

    private static final int NAME = 80;

    /** code: the second step, when the person uses it. phoneName: what the office reads in the list of phones. */
    public record Request(String email, String password, String code, String phoneName) {}

    /** token: shown once; the phone keeps it in its own safe. */
    public record Answer(String token, UUID phoneId, UUID personId, String personName) {}

    private final AuthenticationManager passwords;
    private final AppUserRepository users;
    private final SecondStepService steps;
    private final LoginRateLimiter tries;
    private final PhoneTokens tokens;
    private final EventLogService audit;
    private final JdbcTemplate jdbc;

    public PhoneSignIn(AuthenticationManager passwords, AppUserRepository users, SecondStepService steps, LoginRateLimiter tries,
                       PhoneTokens tokens, EventLogService audit, JdbcTemplate jdbc) {
        this.passwords = passwords;
        this.users = users;
        this.steps = steps;
        this.tries = tries;
        this.tokens = tokens;
        this.audit = audit;
        this.jdbc = jdbc;
    }

    ResponseEntity<?> signIn(Request r, String ip) {
        if (blank(r.email()) || blank(r.password())) return refuse(HttpStatus.BAD_REQUEST, "SIGN_IN_EMPTY", "Entrez votre e-mail et votre mot de passe.");
        String email = r.email().trim();
        if (tries.isBlocked(email, ip)) return refuse(HttpStatus.TOO_MANY_REQUESTS, "TOO_MANY_ATTEMPTS", "Trop de tentatives. Réessayez dans 15 minutes.");
        try {
            passwords.authenticate(new UsernamePasswordAuthenticationToken(email, r.password()));
        } catch (AuthenticationException e) {
            tries.recordFailure(email, ip);
            return refuse(HttpStatus.UNAUTHORIZED, "LOGIN_FAILED", "E-mail ou mot de passe incorrect.");
        }
        Map<String, Object> ids = jdbc.queryForMap("select id, org_id from hydra_login_lookup(?)", email);
        return TenantContext.callAs((UUID) ids.get("org_id"), (UUID) ids.get("id"), () -> open(r, email, ip));
    }

    private ResponseEntity<?> open(Request r, String email, String ip) {
        AppUser u = users.findByEmail(email).orElseThrow();
        if (Boolean.TRUE.equals(u.getMustChangePassword())) {
            return refuse(HttpStatus.FORBIDDEN, "PASSWORD_CHANGE_REQUIRED", "Changez d'abord votre mot de passe dans HYDRA, sur un navigateur.");
        }
        if (steps.isOn(u.getId())) {
            if (blank(r.code())) return ResponseEntity.status(HttpStatus.ACCEPTED).body(Map.of("secondStep", true));
            if (!steps.accept(u.getId(), r.code())) {
                tries.recordFailure(email, ip);
                audit.log("SECOND_STEP_FAILURE", "app_user", u.getId(), null);
                return refuse(HttpStatus.UNAUTHORIZED, "WRONG_CODE", "Code incorrect ou déjà utilisé. Attendez le code suivant et réessayez.");
            }
        } else if (steps.required(u)) {
            return refuse(HttpStatus.FORBIDDEN, "SECOND_STEP_REQUIRED", "Votre entreprise demande la connexion en deux étapes. Activez-la dans HYDRA, sur un navigateur.");
        }
        tries.recordSuccess(email);
        UUID phone = UUID.randomUUID();
        String token = tokens.create(u, phone, name(r.phoneName()));
        audit.log("PHONE_SIGN_IN", "mobile_phone", phone, null);
        return ResponseEntity.ok(new Answer(token, phone, u.getId(), u.getFullName()));
    }

    private static String name(String typed) {
        if (blank(typed)) return "Téléphone";
        String name = typed.trim();
        return name.length() <= NAME ? name : name.substring(0, NAME);
    }

    private static boolean blank(String s) { return s == null || s.isBlank(); }

    private static ResponseEntity<?> refuse(HttpStatus status, String code, String message) {
        return ResponseEntity.status(status).body(Map.of("code", code, "message", message));
    }
}
