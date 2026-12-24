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
import tn.hydra.auth.PasswordResetController;
import tn.hydra.auth.second.SecondStepService;
import tn.hydra.mail.MailService;
import tn.hydra.tenant.TenantContext;
import tn.hydra.user.AppUser;
import tn.hydra.user.AppUserRepository;

import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Map;
import java.util.UUID;

/**
 * T128 (TP1): a person signs in once on the phone, with the same password, the same code and the same limit of tries as on a
 * computer, or T142 with the code shown by the office. No company is known yet: the work runs inside the company of the person, as in {@link tn.hydra.auth.SignIn}.
 */
@Service
public class PhoneSignIn {

    private static final int NAME = 80;
    /** The wrong codes of the office are counted together for one address: no person is known. */
    private static final String CODE_TRIES = "phone-code ";

    /** code: the second step, when the person uses it. phoneCode: the code of the office, in place of e-mail and password.
     *  phoneName: what the office reads in the list of phones. */
    public record Request(String email, String password, String phoneCode, String code, String phoneName) {}

    /** token: shown once; the phone keeps it in its own safe. */
    public record Answer(String token, UUID phoneId, UUID personId, String personName) {}

    private final AuthenticationManager passwords;
    private final AppUserRepository users;
    private final SecondStepService steps;
    private final LoginRateLimiter tries;
    private final PhoneTokens tokens;
    private final PhoneCodes codes;
    private final MailService mail;
    private final EventLogService audit;
    private final JdbcTemplate jdbc;

    public PhoneSignIn(AuthenticationManager passwords, AppUserRepository users, SecondStepService steps, LoginRateLimiter tries,
                       PhoneTokens tokens, PhoneCodes codes, MailService mail, EventLogService audit, JdbcTemplate jdbc) {
        this.passwords = passwords;
        this.users = users;
        this.steps = steps;
        this.tries = tries;
        this.tokens = tokens;
        this.codes = codes;
        this.mail = mail;
        this.audit = audit;
        this.jdbc = jdbc;
    }

    ResponseEntity<?> signIn(Request r, String ip) {
        if (!blank(r.phoneCode())) return withCode(r, ip);
        if (blank(r.email()) || blank(r.password())) return refuse(HttpStatus.BAD_REQUEST, "SIGN_IN_EMPTY", "Entrez votre e-mail et votre mot de passe.");
        String email = r.email().trim();
        if (tries.isBlocked(email, ip)) return tooMany();
        try {
            passwords.authenticate(new UsernamePasswordAuthenticationToken(email, r.password()));
        } catch (AuthenticationException e) {
            tries.recordFailure(email, ip);
            return refuse(HttpStatus.UNAUTHORIZED, "LOGIN_FAILED", "E-mail ou mot de passe incorrect.");
        }
        Map<String, Object> ids = jdbc.queryForMap("select id, org_id from hydra_login_lookup(?)", email);
        return TenantContext.callAs((UUID) ids.get("org_id"), (UUID) ids.get("id"), () -> open(r, email, ip));
    }

    /** TP7: the image or the digits of the office. */
    private ResponseEntity<?> withCode(Request r, String ip) {
        String together = CODE_TRIES + ip;
        if (tries.isBlocked(together, ip)) return tooMany();
        PhoneCodes.Found found = codes.find(r.phoneCode()).orElse(null);
        if (found == null) {
            tries.recordFailure(together, ip);
            return badCode();
        }
        if (tries.isBlocked(found.email(), ip)) return tooMany();
        return TenantContext.callAs(found.orgId(), found.userId(), () -> openWithCode(r, found, ip));
    }

    private ResponseEntity<?> openWithCode(Request r, PhoneCodes.Found found, String ip) {
        AppUser u = users.findByEmail(found.email()).orElseThrow();
        boolean own = codes.madeByThemselves(found.id());
        if (!own) {
            ResponseEntity<?> no = secondStep(r, u, found.email(), ip);
            if (no != null) return no;
        }
        if (!codes.use(found.id(), u)) return badCode();
        ResponseEntity<?> in = enter(r, u);
        if (!own) tell(u);
        return in;
    }

    private ResponseEntity<?> open(Request r, String email, String ip) {
        AppUser u = users.findByEmail(email).orElseThrow();
        if (Boolean.TRUE.equals(u.getMustChangePassword())) {
            return refuse(HttpStatus.FORBIDDEN, "PASSWORD_CHANGE_REQUIRED", "Changez d'abord votre mot de passe dans HYDRA, sur un navigateur.");
        }
        ResponseEntity<?> no = secondStep(r, u, email, ip);
        if (no != null) return no;
        tries.recordSuccess(email);
        return enter(r, u);
    }

    /** Null: nothing more is asked. */
    private ResponseEntity<?> secondStep(Request r, AppUser u, String email, String ip) {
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
        return null;
    }

    private ResponseEntity<?> enter(Request r, AppUser u) {
        UUID phone = UUID.randomUUID();
        String token = tokens.create(u, phone, name(r.phoneName()));
        audit.log("PHONE_SIGN_IN", "mobile_phone", phone, null);
        return ResponseEntity.ok(new Answer(token, phone, u.getId(), u.getFullName()));
    }

    /** TP9: a phone connected by somebody else is never a secret for the person. */
    private void tell(AppUser u) {
        if (!mail.isEnabled()) return;
        mail.sendAfterCommit(u.getEmail(), "Un téléphone est connecté à votre compte HYDRA",
                PasswordResetController.loadTemplate("templates/mail/phone-connected.html").replace("{{dateTime}}",
                        ZonedDateTime.now(ZoneId.of("Africa/Tunis")).format(DateTimeFormatter.ofPattern("dd/MM/yyyy à HH:mm"))));
    }

    private static ResponseEntity<?> tooMany() {
        return refuse(HttpStatus.TOO_MANY_REQUESTS, "TOO_MANY_ATTEMPTS", "Trop de tentatives. Réessayez dans 15 minutes.");
    }

    private static ResponseEntity<?> badCode() {
        return refuse(HttpStatus.UNAUTHORIZED, "WRONG_PHONE_CODE", "Ce code n'est plus bon. Demandez un nouveau code au bureau.");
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
