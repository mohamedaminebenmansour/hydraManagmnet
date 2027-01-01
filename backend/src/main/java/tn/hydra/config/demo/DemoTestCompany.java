package tn.hydra.config.demo;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
import tn.hydra.config.demo.DemoScenario.DemoContext;
import tn.hydra.project.ProjectService;
import tn.hydra.tenant.TenantContext;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

import static tn.hydra.config.demo.DemoActs.as;

/**
 * T417 (docs/DEMO.md « The company of the test »): the company of the test by three people (T231), small on purpose. {@code HYDRA_DEMO_TEST} is the number of the round.
 *
 * <p>A new number makes a new company, with the same people and the same passwords; the company of the round before is closed and kept, so that what a person did can still be read by who runs the test.
 * Nothing is deleted: HYDRA never deletes money or history, and a test must not be the first to do it. The same number again does nothing. Invented people and things only.
 */
@Component
@Profile("demo")
@Order(Ordered.LOWEST_PRECEDENCE)
public class DemoTestCompany implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(DemoTestCompany.class);

    static final String BOSS = "gerant.essai@demo.hydra.tn", OFFICE = "bureau.essai@demo.hydra.tn", CHIEF = "chef.essai@demo.hydra.tn";

    private record Person(String email, String name, String role, boolean owner, String onSite) {}

    private static final List<Person> PEOPLE = List.of(new Person(BOSS, "Gérant Essai", "OWNER", true, null), new Person(OFFICE, "Bureau Essai", "CHEF_PROJET", false, "MANAGER"),
            new Person(CHIEF, "Chef de chantier Essai", "CHEF_CHANTIER", false, "ENGINEER"));

    private record Known(UUID id, UUID org) {}

    private final JdbcTemplate jdbc;
    /** The row of a company and its first people are written before anybody can act in its name, as {@code BootstrapRunner} does. */
    private final JdbcTemplate system;
    private final PasswordEncoder encoder;
    private final ProjectService projects;
    private final DemoScenarioRunner people;
    private final DemoTestData data;
    private final TransactionTemplate whole;

    @Value("${HYDRA_DEMO_PASSWORD:}")
    private String password;
    @Value("${HYDRA_DEMO_TEST:}")
    private String round;

    public DemoTestCompany(JdbcTemplate jdbc, @Qualifier("system") JdbcTemplate system, PasswordEncoder encoder, ProjectService projects, DemoScenarioRunner people, DemoTestData data, TransactionTemplate whole) {
        this.jdbc = jdbc;
        this.system = system;
        this.encoder = encoder;
        this.projects = projects;
        this.people = people;
        this.data = data;
        this.whole = whole;
    }

    @Override
    public void run(String... args) {
        if (round == null || round.isBlank()) return;
        if (password == null || password.isBlank()) {
            log.warn("[DemoTestCompany] skipped: HYDRA_DEMO_PASSWORD is not set.");
            return;
        }
        start(round.trim());
    }

    /** The company of a round, always the same number for the same round. */
    static UUID company(String round) { return UUID.nameUUIDFromBytes(("hydra-essai-" + round).getBytes(StandardCharsets.UTF_8)); }

    /** True when a new company was made. Each company is written in its own name, and all at once or not at all. */
    boolean start(String number) {
        if (!number.matches("[1-9][0-9]{0,3}")) {
            log.warn("[DemoTestCompany] HYDRA_DEMO_TEST is a number: 1, then 2 for the next person.");
            return false;
        }
        UUID org = company(number), boss = person(org, BOSS);
        Known now = known();
        boolean his = now != null && now.org().equals(org);
        if (system.queryForObject("select count(*) from project where org_id = ?", Integer.class, org) > 0) {
            if (his) log.info("[DemoTestCompany] round {} is already there, nothing changes", number);
            else log.warn("[DemoTestCompany] round {} was played before and is closed: take the next number", number);
            return false;
        }
        if (now != null && !his) in(now.org(), now.id(), () -> whole.execute(t -> close(now.org())));
        people(org, number);
        in(org, boss, () -> whole.execute(t -> open(org)));
        log.info("[DemoTestCompany] round {} is ready: 1 chantier, 1 subcontractor, 3 people", number);
        return true;
    }

    private static UUID person(UUID org, String email) { return UUID.nameUUIDFromBytes((org + email).getBytes(StandardCharsets.UTF_8)); }

    private Known known() {
        return jdbc.query("select id, org_id from hydra_login_lookup(?)", (rs, i) -> new Known(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class)), BOSS).stream().findFirst().orElse(null);
    }

    /** Its addresses are free for the next company; its people, its phones and its subcontractor can no longer enter. All that they did stays. */
    private boolean close(UUID org) {
        for (String table : List.of("mobile_phone", "sub_phone")) jdbc.update("update " + table + " set revoked_at = now() where org_id = ? and revoked_at is null", org);
        jdbc.update("update sub_door set open = false, updated_at = now() where org_id = ?", org);
        jdbc.update("update app_user set is_active = false, email = left(id::text, 8) || '.' || email where org_id = ? and is_active", org);
        return true;
    }

    /** Done again when the server stopped in the middle: a company without its chantier is not ready. */
    private void people(UUID org, String number) {
        system.update("insert into organization (id, name) values (?, ?) on conflict (id) do nothing", org, "Entreprise Essai " + number);
        String hash = encoder.encode(password);
        for (Person p : PEOPLE) {
            UUID id = person(org, p.email());
            system.update("insert into app_user (id, org_id, email, password_hash, full_name, is_owner, is_active, must_change_password) values (?, ?, ?, ?, ?, ?, true, false) on conflict (id) do nothing",
                    id, org, p.email(), hash, p.name(), p.owner());
            system.update("insert into user_role (user_id, role_id, assigned_by) select ?, id, ? from role where code = ? and org_id is null on conflict do nothing", id, person(org, BOSS), p.role());
        }
    }

    private UUID open(UUID org) {
        LocalDate today = LocalDate.now(DemoTestData.TUNIS);
        DemoContext first = context(org, null, today);
        UUID project = as(first, BOSS, a -> {
            UUID id = projects.create(a, new ProjectService.CreateProjectRequest("Conduite d'eau Essai", "ESSAI-01", "Client Essai", "Route de la ferme", "Kairouan", today.minusMonths(1), today.plusMonths(5),
                    "AEP", "Chantier inventé pour le test", null, "TND", null, null)).id();
            for (Person p : PEOPLE) if (p.onSite() != null) projects.addMember(a, id, people.userIdByEmail(p.email()), p.onSite(), true);
            return id;
        });
        data.fill(context(org, project, today));
        return project;
    }

    private DemoContext context(UUID org, UUID project, LocalDate today) { return new DemoContext(org, project, today, people::authFor, people::userIdByEmail); }

    private static <T> T in(UUID org, UUID person, Supplier<T> act) { return TenantContext.callAs(org, person, act); }

    /** For a test that reads what a person sees. */
    Authentication auth(String email) { return people.authFor(email); }
}
