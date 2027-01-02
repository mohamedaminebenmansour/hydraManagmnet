package tn.hydra.auth.phone;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.audit.EventLogService;
import tn.hydra.auth.second.SecondStepService;
import tn.hydra.auth.second.SecretBox;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.common.QrSquares;
import tn.hydra.security.RightsCeiling;
import tn.hydra.user.AppUser;
import tn.hydra.user.AppUserRepository;

import java.math.BigInteger;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * T142 (TP7 to TP10): the code that the office shows and a phone scans, or a person types. For people who have no e-mail or do
 * not write: no password to give, nothing to remember. One use, a few minutes, one at a time for each person.
 */
@Service
public class PhoneCodes {

    static final int MINUTES = 10;
    private static final int DIGITS = 8, HALF = DIGITS / 2, RANDOM_BYTES = 16, TRIES = 5;
    /** TP13: the first digit of the code of somebody who is not of the company, and of no other code. */
    public static final int OUTSIDE = 9;
    /** What the image holds, so that the app knows a HYDRA code from another one. */
    private static final String IMAGE = "HYDRA-";

    /** code: in two groups, as it is read aloud. rows: the squares of the image. */
    public record Shown(String personName, String code, List<String> rows, OffsetDateTime until) {}

    /** A good code: of whom, not yet used. */
    record Found(UUID id, UUID userId, UUID orgId, String email) {}

    private final JdbcTemplate jdbc;
    private final AppUserRepository users;
    private final SecondStepService steps;
    private final SecretBox box;
    private final EventLogService audit;
    private final RightsCeiling ceiling;

    public PhoneCodes(JdbcTemplate jdbc, AppUserRepository users, SecondStepService steps, SecretBox box, EventLogService audit, RightsCeiling ceiling) {
        this.jdbc = jdbc;
        this.users = users;
        this.steps = steps;
        this.box = box;
        this.audit = audit;
        this.ceiling = ceiling;
    }

    /** TP8: my own phone. The session already passed the password and the second step. */
    @Transactional
    public Shown forMe(Authentication auth) {
        AppUser me = me(auth);
        return make(me, me);
    }

    /** TP8: the phone of somebody of the company, never of the gérant. */
    @Transactional
    public Shown forPerson(Authentication auth, UUID person) {
        AppUser me = me(auth);
        AppUser target = users.findById(person).filter(u -> u.getOrgId().equals(me.getOrgId()) && Boolean.TRUE.equals(u.getIsActive()))
                .orElseThrow(() -> new BusinessRuleException("USER_NOT_FOUND", "Utilisateur introuvable"));
        if (target.getId().equals(me.getId())) throw new BusinessRuleException("SELF_ACTION", "Pour votre propre téléphone, utilisez « Mon compte ».");
        if (Boolean.TRUE.equals(target.getIsOwner())) throw new BusinessRuleException("OWNER_PROTECTED", "Le gérant connecte son téléphone depuis « Mon compte ».");
        ceiling.person(me, target.getId());     // this code signs in as the person
        if (steps.required(target) && !steps.isOn(target.getId())) {
            throw new BusinessRuleException("SECOND_STEP_REQUIRED", "Votre entreprise demande la connexion en deux étapes à cette personne. Elle doit d'abord l'activer dans HYDRA, sur un navigateur.");
        }
        return make(target, me);
    }

    private Shown make(AppUser person, AppUser by) {
        jdbc.update("update phone_code set used_at = now() where user_id = ? and used_at is null", person.getId());
        OffsetDateTime until = OffsetDateTime.now().plusMinutes(MINUTES);
        for (int i = 0; i < TRIES; i++) {
            UUID id = UUID.randomUUID();
            String code = digits();
            if (jdbc.update("""
                    insert into phone_code (id, org_id, user_id, code_hash, token_hash, made_by, expires_at) values (?, ?, ?, ?, ?, ?, ?)
                    on conflict (code_hash) do nothing
                    """, id, person.getOrgId(), person.getId(), print(code), account(id, person), by.getId(), until) == 0) continue;
            audit.log("PHONE_CODE", "app_user", person.getId(), null);
            return new Shown(person.getFullName(), code.substring(0, HALF) + " " + code.substring(HALF), QrSquares.of(IMAGE + code), until);
        }
        throw new IllegalStateException("No free code after " + TRIES + " tries");
    }

    /** Before the company is known. Spaces and the start of the image are accepted. */
    Optional<Found> find(String typed) {
        String code = typed.trim().toUpperCase().replace(IMAGE, "").replaceAll("\\s", "");
        if (!code.matches("\\d{" + DIGITS + "}")) return Optional.empty();
        return jdbc.query("select * from hydra_phone_code_lookup(?)", (rs, i) -> new Found(rs.getObject("id", UUID.class),
                rs.getObject("user_id", UUID.class), rs.getObject("org_id", UUID.class), rs.getString("email")), print(code)).stream().findFirst();
    }

    /** Is this code made by the person, and not by somebody else for them? Then the second step was already given. */
    boolean madeByThemselves(UUID code) {
        return Boolean.TRUE.equals(jdbc.queryForObject("select made_by = user_id from phone_code where id = ?", Boolean.class, code));
    }

    /** True once: two phones that send the same code together do not both enter. A password changed since stops it. */
    boolean use(UUID code, AppUser person) {
        return jdbc.update("update phone_code set used_at = now() where id = ? and token_hash = ? and used_at is null and expires_at > now()",
                code, account(code, person)) == 1;
    }

    /** TP13: never a 9 first. */
    private String digits() {
        String all = new BigInteger(1, box.random(RANDOM_BYTES)).mod(BigInteger.TEN.pow(DIGITS - 1).multiply(BigInteger.valueOf(OUTSIDE))).toString();
        return "0".repeat(DIGITS - all.length()) + all;
    }

    private String print(String code) { return box.print("phone-code|" + code); }

    private String account(UUID code, AppUser person) { return box.print(code + "|" + person.getPasswordHash()); }

    private AppUser me(Authentication auth) { return users.findByEmail(auth.getName()).orElseThrow(); }
}
