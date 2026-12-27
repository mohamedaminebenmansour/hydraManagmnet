package tn.hydra.config.demo;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.tenant.TenantContext;
import tn.hydra.user.UserService;

import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * DemoRolesScenario (T205): one person for each role that the first cast does not play. In that cast « Chef Chantier » is a « Conducteur de travaux »
 * and « Responsable Financier » a « Chef de projet », and older tests rely on it, so the real roles are other people.
 *
 * <p>Same switch as the money ({@code HYDRA_DEMO_MONEY}) and same password as the others. Idempotent.
 */
@Component
@Profile("demo")
public class DemoRolesScenario implements DemoScenario {

    private static final Logger log = LoggerFactory.getLogger(DemoRolesScenario.class);

    /** The robot « Écrans » signs in as each of them (frontend/e2e/screens.spec.ts). */
    record Person(String email, String name, String role) {}

    static final List<Person> PEOPLE = List.of(
            new Person("equipe.demo@demo.hydra.tn", "Chef d'équipe Démo", "TEAM_LEAD"),
            new Person("chantier.demo@demo.hydra.tn", "Chef de chantier Démo", "CHEF_CHANTIER"),
            new Person("magasin.demo@demo.hydra.tn", "Magasinier Démo", "MAGASIN"),
            new Person("mecanicien.demo@demo.hydra.tn", "Mécanicien Démo", "MECHANIC"),
            new Person("metreur.demo@demo.hydra.tn", "Métreur Démo", "METREUR"),
            new Person("achat.demo@demo.hydra.tn", "Acheteur Démo", "ACHAT"),
            new Person("argent.demo@demo.hydra.tn", "Finance Démo", "FINANCE"),
            new Person("direction.demo@demo.hydra.tn", "Direction Démo", "DIRECTION"),
            new Person("comptable.demo@demo.hydra.tn", "Comptable externe Démo", "COMPTABLE_EXT"));

    private final JdbcTemplate jdbc;
    private final UserService users;

    @Value("${HYDRA_DEMO_MONEY:false}")
    private boolean enabled;
    @Value("${HYDRA_DEMO_PASSWORD:}")
    private String password;

    public DemoRolesScenario(JdbcTemplate jdbc, UserService users) {
        this.jdbc = jdbc;
        this.users = users;
    }

    @Override public String key() { return "roles"; }

    @Override
    @Transactional
    public void apply(DemoContext ctx) {
        if (enabled) seed(ctx);
        else log.info("[DemoRolesScenario] HYDRA_DEMO_MONEY is not true, skipping");
    }

    /** Call it inside a transaction. */
    void seed(DemoContext ctx) {
        Authentication gerant = ctx.auth(DemoScenarioRunner.GERANT_EMAIL);
        Supplier<Integer> all = () -> (int) PEOPLE.stream().filter(p -> create(ctx, gerant, p)).count();
        log.info("[DemoRolesScenario] done — {} people", TenantContext.callAs(ctx.orgId(), DemoScenarioRunner.GERANT_ID, all));
    }

    private boolean create(DemoContext ctx, Authentication gerant, Person p) {
        Integer there = jdbc.queryForObject("select count(*) from app_user where email = ?", Integer.class, p.email());
        if (there != null && there > 0) return false;
        UUID id = users.createUser(gerant, p.name(), p.email(), password, List.of(p.role()), null).id();
        jdbc.update("update app_user set must_change_password = false where id = ?", id);   // ready to be used, as the first cast
        jdbc.update("insert into project_member (project_id, user_id, project_role, can_upload, created_by) values (?, ?, ?, true, ?) on conflict do nothing",
                ctx.projectId(), id, "COMPTABLE_EXT".equals(p.role()) ? "VIEWER" : "ENGINEER", DemoScenarioRunner.GERANT_ID);
        return true;
    }
}
