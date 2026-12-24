package tn.hydra.auth.second;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.WriterException;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.audit.EventLogService;
import tn.hydra.auth.PasswordResetController;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.mail.MailService;
import tn.hydra.security.PermissionService;
import tn.hydra.security.SessionRevoker;
import tn.hydra.security.SessionRules;
import tn.hydra.user.AppUser;
import tn.hydra.user.AppUserRepository;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.OptionalLong;
import java.util.UUID;

/** T121 (DE1 to DE9): the second step of one person: turn it on, check a code, the codes on paper, the known devices. */
@Service
public class SecondStepService {

    /** required: the company asks it of this person. deviceDays: 0 = the code is asked every time. */
    public record State(boolean on, OffsetDateTime since, int codesLeft, boolean required, int deviceDays) {}

    /** rows: the squares of the QR image, one text of 0 and 1 per line. address: opens the application on the phone itself. */
    public record Start(String secret, String address, List<String> rows) {}

    public record Codes(List<String> codes) {}

    static final int CODES = 8;
    private static final int SECRET_BYTES = 20, CODE_BYTES = 7, CODE_LETTERS = 10, DEVICE_BYTES = 32;

    private final JdbcTemplate jdbc;
    private final AppUserRepository users;
    private final PasswordEncoder encoder;
    private final PermissionService permissions;
    private final SecretBox box;
    private final SessionRevoker sessions;
    private final EventLogService audit;
    private final MailService mail;
    private final Clock clock = Clock.systemUTC();

    public SecondStepService(JdbcTemplate jdbc, AppUserRepository users, PasswordEncoder encoder, PermissionService permissions, SecretBox box, SessionRevoker sessions, EventLogService audit, MailService mail) {
        this.jdbc = jdbc;
        this.users = users;
        this.encoder = encoder;
        this.permissions = permissions;
        this.box = box;
        this.sessions = sessions;
        this.audit = audit;
        this.mail = mail;
    }

    public State state(Authentication auth) {
        AppUser me = me(auth);
        List<OffsetDateTime> since = jdbc.queryForList("select confirmed_at from second_step where user_id = ? and confirmed_at is not null", OffsetDateTime.class, me.getId());
        int left = jdbc.queryForObject("select count(*) from second_step_code where user_id = ? and used_at is null", Integer.class, me.getId());
        return new State(!since.isEmpty(), since.isEmpty() ? null : since.getFirst(), left, required(me), deviceDays(me));
    }

    /** DE2: the password again, so an open session left on a desk is not enough. */
    @Transactional
    public Start start(Authentication auth, String password) {
        AppUser me = me(auth);
        if (isOn(me.getId())) throw new BusinessRuleException("SECOND_STEP_ON", "La connexion en deux étapes est déjà active. Arrêtez-la avant de changer de téléphone.");
        if (password == null || !encoder.matches(password, me.getPasswordHash())) throw new BusinessRuleException("WRONG_PASSWORD", "Mot de passe incorrect.");
        byte[] secret = box.random(SECRET_BYTES);
        jdbc.update("""
                insert into second_step (org_id, user_id, secret_box) values (?, ?, ?)
                on conflict (user_id) do update set secret_box = excluded.secret_box, last_step = 0, created_at = now()
                """, me.getOrgId(), me.getId(), box.close(secret, me.getId().toString()));
        String letters = Totp.letters(secret), address = Totp.address(me.getEmail(), letters);
        return new Start(letters, address, squares(address));
    }

    /** DE3: it is on only after a first good code, so nobody is locked out by a phone that did not read the image. */
    @Transactional
    public Codes confirm(Authentication auth, String code) {
        AppUser me = me(auth);
        if (isOn(me.getId())) throw new BusinessRuleException("SECOND_STEP_ON", "La connexion en deux étapes est déjà active.");
        if (!phoneCode(me.getId(), code)) throw wrong();
        jdbc.update("update second_step set confirmed_at = now() where user_id = ?", me.getId());
        audit.log("SECOND_STEP_ON", "app_user", me.getId(), null);
        return newCodes(me);
    }

    /** New codes on paper; the old ones stop working. */
    @Transactional
    public Codes renew(Authentication auth, String code) {
        AppUser me = me(auth);
        if (!isOn(me.getId()) || !accept(me.getId(), code)) throw wrong();
        audit.log("SECOND_STEP_CODES", "app_user", me.getId(), null);
        return newCodes(me);
    }

    /** A new phone: stop, then start again. Not possible to stop for good when the company asks it: the next sign-in asks to start again. */
    @Transactional
    public void stop(Authentication auth, String code) {
        AppUser me = me(auth);
        if (!isOn(me.getId()) || !accept(me.getId(), code)) throw wrong();
        clear(me);
        audit.log("SECOND_STEP_OFF", "app_user", me.getId(), null);
        tell(me);
    }

    /** DE7: the phone and the paper are lost. The person is signed out everywhere and starts again with the password. */
    @Transactional
    public void reset(Authentication auth, UUID user) {
        AppUser me = me(auth);
        AppUser target = users.findById(user).filter(u -> u.getOrgId().equals(me.getOrgId())).orElseThrow(() -> new BusinessRuleException("USER_NOT_FOUND", "Utilisateur introuvable"));
        if (target.getId().equals(me.getId())) throw new BusinessRuleException("SELF_ACTION", "Pour votre propre compte, utilisez « Mon compte ».");
        if (Boolean.TRUE.equals(target.getIsOwner())) throw new BusinessRuleException("OWNER_PROTECTED", "Le compte gérant ne peut pas être modifié");
        if (!isOn(target.getId())) throw new BusinessRuleException("SECOND_STEP_NOT_ON", "Cette personne n'a pas activé la connexion en deux étapes.");
        clear(target);
        stopPhones(target, me);
        sessions.revokeAllFor(target.getEmail());
        audit.log("SECOND_STEP_RESET", "app_user", target.getId(), null);
        tell(target);
    }

    // ---- at the sign-in, inside the company of the person ----

    public boolean isOn(UUID user) {
        return Boolean.TRUE.equals(jdbc.queryForObject("select exists (select 1 from second_step where user_id = ? and confirmed_at is not null)", Boolean.class, user));
    }

    /** DE5: the code of the phone, or one of the paper. Each works once. */
    @Transactional
    public boolean accept(UUID user, String typed) {
        if (phoneCode(user, typed)) return true;
        String paper = typed == null ? "" : typed.toUpperCase(Locale.ROOT).replaceAll("[^A-Z2-7]", "");
        if (paper.length() != CODE_LETTERS || jdbc.update("update second_step_code set used_at = now() where user_id = ? and code_hash = ? and used_at is null", user, box.print(paper)) == 0) return false;
        audit.log("SECOND_STEP_PAPER", "app_user", user, null);
        return true;
    }

    /** The print holds the password too: a new password forgets every device. */
    public boolean knows(AppUser user, String device) {
        return device != null && Boolean.TRUE.equals(jdbc.queryForObject("select exists (select 1 from known_device where user_id = ? and token_hash = ? and expires_at > now())", Boolean.class, user.getId(), print(user, device)));
    }

    /** DE6: the text of the cookie, or null when the company asks the code every time. */
    @Transactional
    public String remember(AppUser user) {
        int days = deviceDays(user);
        if (days == 0) return null;
        String device = Totp.letters(box.random(DEVICE_BYTES));
        jdbc.update("delete from known_device where user_id = ? and expires_at < now()", user.getId());
        jdbc.update("insert into known_device (org_id, user_id, token_hash, expires_at) values (?, ?, ?, now() + make_interval(days => ?))", user.getOrgId(), user.getId(), print(user, device), days);
        return device;
    }

    /** « Déconnecter mes autres appareils »: a lost computer must ask the code again, and the site app must sign in again. */
    @Transactional
    public void forgetDevices(Authentication auth) {
        AppUser me = me(auth);
        jdbc.update("delete from known_device where user_id = ?", me.getId());
        stopPhones(me, me);
    }

    /** The phones where this person uses the site app (V136, D255). */
    private void stopPhones(AppUser person, AppUser by) {
        jdbc.update("update mobile_phone set revoked_at = now(), revoked_by = ? where user_id = ? and revoked_at is null", by.getId(), person.getId());
    }

    private String print(AppUser user, String device) { return box.print(device + "|" + user.getPasswordHash()); }

    public int deviceDays(AppUser user) {
        return jdbc.queryForList("select device_days from second_step_setting where org_id = ?", Integer.class, user.getOrgId()).stream().findFirst().orElse(30);
    }

    /** DE1: does the company ask it of this person? */
    public boolean required(AppUser user) {
        String who = jdbc.queryForList("select who from second_step_setting where org_id = ?", String.class, user.getOrgId()).stream().findFirst().orElse("NOBODY");
        return "ALL".equals(who) || "SENSITIVE".equals(who) && (Boolean.TRUE.equals(user.getIsOwner()) || SessionRules.sensitive(permissions.permissionsOf(user.getId())));
    }

    // ---- inside ----

    private boolean phoneCode(UUID user, String typed) {
        String code = typed == null ? "" : typed.replaceAll("\\s", "");
        if (!code.matches("\\d{6}")) return false;
        List<String> secret = jdbc.queryForList("select secret_box from second_step where user_id = ?", String.class, user);
        if (secret.isEmpty()) return false;
        OptionalLong step = Totp.match(box.open(secret.getFirst(), user.toString()), code, clock.instant().getEpochSecond());
        return step.isPresent() && jdbc.update("update second_step set last_step = ? where user_id = ? and last_step < ?", step.getAsLong(), user, step.getAsLong()) == 1;
    }

    private Codes newCodes(AppUser me) {
        jdbc.update("delete from second_step_code where user_id = ?", me.getId());
        List<String> codes = new ArrayList<>();
        for (int i = 0; i < CODES; i++) {
            String c = Totp.letters(box.random(CODE_BYTES)).substring(0, CODE_LETTERS);
            jdbc.update("insert into second_step_code (org_id, user_id, code_hash) values (?, ?, ?)", me.getOrgId(), me.getId(), box.print(c));
            codes.add(c.substring(0, CODE_LETTERS / 2) + "-" + c.substring(CODE_LETTERS / 2));
        }
        return new Codes(codes);
    }

    private void clear(AppUser user) {
        for (String table : List.of("second_step_code", "known_device", "second_step")) jdbc.update("delete from " + table + " where user_id = ?", user.getId());
    }

    private void tell(AppUser user) {
        if (!mail.isEnabled()) return;
        mail.sendAfterCommit(user.getEmail(), "Votre connexion HYDRA en deux étapes a été arrêtée",
                PasswordResetController.loadTemplate("templates/mail/second-step-off.html").replace("{{dateTime}}",
                        ZonedDateTime.now(ZoneId.of("Africa/Tunis")).format(DateTimeFormatter.ofPattern("dd/MM/yyyy à HH:mm"))));
    }

    private static BusinessRuleException wrong() {
        return new BusinessRuleException("WRONG_CODE", "Code incorrect ou déjà utilisé. Attendez le code suivant. Si l'erreur continue, vérifiez que l'heure du téléphone est automatique.");
    }

    private static List<String> squares(String text) {
        try {
            BitMatrix m = new QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 1, 1, Map.of(EncodeHintType.MARGIN, 2));
            List<String> rows = new ArrayList<>();
            for (int y = 0; y < m.getHeight(); y++) {
                StringBuilder row = new StringBuilder();
                for (int x = 0; x < m.getWidth(); x++) row.append(m.get(x, y) ? '1' : '0');
                rows.add(row.toString());
            }
            return rows;
        } catch (WriterException e) {
            throw new IllegalStateException(e);
        }
    }

    private AppUser me(Authentication auth) { return users.findByEmail(auth.getName()).orElseThrow(); }
}
