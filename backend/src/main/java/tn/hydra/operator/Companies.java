package tn.hydra.operator;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.security.TemporaryPasswordGenerator;

import java.util.Locale;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * T204 (docs/modules/platform/entreprises-clientes.md): the companies of this server. Called by the first start and by the command `hydra company new`, never by an address: whoever
 * opens a company holds the server. It speaks to the database as its owner, because a company that does not exist yet has nobody to speak for it.
 */
@Service
public class Companies {

    /** password: shown once, asked to be changed at the first sign-in. */
    public record Opened(UUID company, UUID gerant, String email, String password) {}

    private static final Pattern EMAIL = Pattern.compile("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}");
    private static final int LONGEST = 120;

    private final JdbcTemplate jdbc;
    private final TransactionTemplate together;
    private final PasswordEncoder encoder;
    private final TemporaryPasswordGenerator passwords;

    public Companies(@Qualifier("system") JdbcTemplate jdbc, PasswordEncoder encoder, TemporaryPasswordGenerator passwords) {
        this.jdbc = jdbc;
        this.together = new TransactionTemplate(new DataSourceTransactionManager(jdbc.getDataSource()));
        this.encoder = encoder;
        this.passwords = passwords;
    }

    /** CO1 to CO5: a company, its gérant and its Siège, all or nothing. */
    public Opened open(String companyName, String gerantName, String gerantEmail) {
        String name = said(companyName, "le nom de l'entreprise"), person = said(gerantName, "le nom du gérant"), email = said(gerantEmail, "l'e-mail du gérant").toLowerCase(Locale.ROOT);
        if (!EMAIL.matcher(email).matches()) throw new BusinessRuleException("COMPANY_EMAIL", "Cet e-mail n'est pas écrit correctement : " + email);
        String password = passwords.generate();
        return together.execute(t -> {
            // Two commands typed at the same second wait for each other here: the second one then finds the first.
            jdbc.queryForList("select pg_advisory_xact_lock(hashtext('hydra company new'))");
            if (exists("select exists (select 1 from app_user where lower(email) = ?)", email)) {
                throw new BusinessRuleException("COMPANY_EMAIL_USED", "Cet e-mail a déjà un compte dans HYDRA : " + email + ". Une personne a un seul compte.");
            }
            if (exists("select exists (select 1 from organization where lower(btrim(name)) = lower(?))", name)) {
                throw new BusinessRuleException("COMPANY_NAME_USED", "Une entreprise porte déjà ce nom : " + name + ".");
            }
            return create(name, person, email, password, true);
        });
    }

    /** The company of the first start, with the e-mail and the password of the settings of the server. */
    public Opened first(String email, String password) {
        return together.execute(t -> create("Company", "Gérant", email, password, false));
    }

    private Opened create(String name, String person, String email, String password, boolean toChange) {
        UUID org = jdbc.queryForObject("insert into organization (name) values (?) returning id", UUID.class, name);
        UUID gerant = jdbc.queryForObject("""
                insert into app_user (org_id, email, password_hash, full_name, is_owner, is_active, must_change_password) values (?, ?, ?, ?, true, true, ?) returning id
                """, UUID.class, org, email, encoder.encode(password), person, toChange);
        jdbc.update("insert into user_role (user_id, role_id, assigned_by) select ?, id, ? from role where code = 'OWNER' and org_id is null", gerant, gerant);
        jdbc.queryForList("select hydra_ensure_head_office(?)", org);
        log(org, gerant, "ORG_BOOTSTRAPPED", "organization", org, "{}");
        jdbc.update("insert into event_log (org_id, user_id, action, entity_type, entity_id, details) values (?, ?, 'USER_CREATED', 'app_user', ?, jsonb_build_object('email', ?::text))", org, gerant, gerant, email);
        return new Opened(org, gerant, email, password);
    }

    private void log(UUID org, UUID who, String action, String type, UUID id, String details) {
        jdbc.update("insert into event_log (org_id, user_id, action, entity_type, entity_id, details) values (?, ?, ?, ?, ?, ?::jsonb)", org, who, action, type, id, details);
    }

    private boolean exists(String sql, String value) { return Boolean.TRUE.equals(jdbc.queryForObject(sql, Boolean.class, value)); }

    private static String said(String value, String what) {
        String v = value == null ? "" : value.strip().replaceAll("\\s+", " ");
        if (v.isEmpty()) throw new BusinessRuleException("COMPANY_MISSING", "Il manque " + what + ".");
        if (v.length() > LONGEST) throw new BusinessRuleException("COMPANY_TOO_LONG", "C'est trop long pour " + what + " : " + LONGEST + " signes au plus.");
        return v;
    }
}
