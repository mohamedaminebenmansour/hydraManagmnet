package tn.hydra.purchase;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.process.MyActionsService;
import tn.hydra.process.ProcessService;
import tn.hydra.security.HydraUserDetailsService;
import tn.hydra.tenant.TenantContext;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * F7 (D135), end-of-pillar test of doc 36 P4: « un BC dépasse le seuil → seul le viseur reçoit l'action ; il vise ;
 * l'action disparaît pour tous ». BC from 5 000 TND: visa chef de projet, then Direction; below: confirmed directly.
 * Nobody approves their own request; the owner may, and it is recorded. Runs as hydra_app (CI only).
 */
@SpringBootTest(properties = {
        "spring.datasource.username=" + BcApprovalTest.APP_USER,
        "spring.datasource.password=${HYDRA_APP_TEST_PASSWORD}",
        "spring.flyway.user=${DB_USER}",
        "spring.flyway.password=${DB_PASSWORD}"})
class BcApprovalTest {

    static final String URL = "jdbc:postgresql://127.0.0.1:5432/hydra_test";
    static final String APP_USER = "hydra_app";

    @Autowired @Qualifier("system") private JdbcTemplate owner;   // table owner, for the set-up
    @Autowired private HydraUserDetailsService logins;
    @Autowired private PurchaseOrderService bcs;
    @Autowired private ProcessService processes;
    @Autowired private MyActionsService actions;

    @BeforeAll
    static void appRoleCanLogIn() {
        String password = System.getenv("HYDRA_APP_TEST_PASSWORD");
        assumeTrue(password != null && !password.isBlank() && System.getenv("DB_PASSWORD") != null,
                "HYDRA_APP_TEST_PASSWORD / DB_PASSWORD not set (CI only): skipped");
        boolean ok;
        try (Connection c = DriverManager.getConnection(URL, APP_USER, password)) {
            ok = c.isValid(2);
        } catch (SQLException e) {
            ok = false;
        }
        assumeTrue(ok, "hydra_app cannot log in on this database (created by CI only): skipped");
    }

    private record Person(UUID id, String email) {}

    private UUID org;
    private UUID projectA;
    private UUID item;
    private Person gerant;
    private Person acheteur;
    private Person chefProjet;
    private Person direction;

    @BeforeEach
    void company() {
        org = owner.queryForObject("insert into organization (name) values (?) returning id", UUID.class,
                "F7 SOC-A " + UUID.randomUUID());
        gerant = person(null, true);
        projectA = project("PRJ-A");
        acheteur = person("ACHAT", false, projectA);
        chefProjet = person("CHEF_PROJET", false, projectA);
        direction = person("DIRECTION", false, projectA);
        item = owner.queryForObject("insert into stock_item (org_id, name, uom, created_by) values (?, 'Ciment', 'sac', ?) returning id",
                UUID.class, org, gerant.id());
    }

    @AfterEach
    void clear() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void bcAboveThresholdNeedsTwoVisasThenActionDisappearsForEveryone() {
        UUID bc = draftBc(acheteur, projectA, "8000");

        var res = as(acheteur, auth -> bcs.confirm(auth, bc));
        assertThat(res.status()).isEqualTo("PENDING_APPROVAL");
        assertThat(status(bc)).isEqualTo("PENDING_APPROVAL");

        // Only the viser gets the action: chef de projet yes; Direction not yet; the requester never.
        assertThat(todo(chefProjet)).contains(bc);
        assertThat(todo(direction)).doesNotContain(bc);
        assertThat(todo(acheteur)).doesNotContain(bc);
        assertThat(as(chefProjet, actions::count)).isGreaterThanOrEqualTo(1L);

        approvePending(chefProjet, bc);
        assertThat(status(bc)).isEqualTo("PENDING_APPROVAL");
        assertThat(todo(chefProjet)).doesNotContain(bc);
        assertThat(done(chefProjet)).contains(bc);
        assertThat(todo(direction)).contains(bc);

        approvePending(direction, bc);
        assertThat(status(bc)).isEqualTo("CONFIRMED");
        for (Person p : List.of(gerant, acheteur, chefProjet, direction)) {
            assertThat(todo(p)).as("action gone for %s", p.email()).doesNotContain(bc);
        }
        assertThat(audit(bc, "STOCK_BC_APPROVED")).isEqualTo(1);
    }

    @Test
    void bcBelowThresholdIsConfirmedDirectly() {
        UUID bc = draftBc(acheteur, projectA, "1000");
        var res = as(acheteur, auth -> bcs.confirm(auth, bc));
        assertThat(res.status()).isEqualTo("CONFIRMED");
        assertThat(owner.queryForObject(
                "select count(*) from process_instance where subject_type = 'PURCHASE_ORDER' and subject_id = ?",
                Integer.class, bc)).isZero();
    }

    @Test
    void refusalSendsBcBackToDraftWithItsReason() {
        UUID bc = draftBc(acheteur, projectA, "6000");
        as(acheteur, auth -> bcs.confirm(auth, bc));
        UUID[] ids = pendingStep(bc);
        as(chefProjet, auth -> processes.rejectStep(auth, ids[0], ids[1],
                new ProcessService.RejectStepRequest("Prix trop élevé")));
        assertThat(status(bc)).isEqualTo("DRAFT");
        assertThat(audit(bc, "STOCK_BC_REJECTED")).isEqualTo(1);
        assertThat(todo(direction)).doesNotContain(bc);
    }

    @Test
    void cancellingABcEnVisaStopsItsVisa() {
        UUID bc = draftBc(acheteur, projectA, "6000");
        as(acheteur, auth -> bcs.confirm(auth, bc));
        as(acheteur, auth -> bcs.cancel(auth, bc, new PurchaseOrderService.CancelRequest("Plus besoin")));
        assertThat(status(bc)).isEqualTo("CANCELLED");
        assertThat(todo(chefProjet)).doesNotContain(bc);
    }

    @Test
    void nobodyApprovesTheirOwnRequestButTheOwnerMayAndItIsRecorded() {
        // A chantier where the buyer is also the only chef de projet.
        UUID projectB = project("PRJ-B");
        Person both = person("ACHAT", false, projectB);
        owner.update("insert into user_role (user_id, role_id) select ?, r.id from role r where r.org_id is null and r.code = 'CHEF_PROJET'",
                both.id());
        UUID bc = draftBc(both, projectB, "7000");
        as(both, auth -> bcs.confirm(auth, bc));
        assertThat(todo(both)).doesNotContain(bc);
        UUID[] ids = pendingStep(bc);
        assertThatThrownBy(() -> as(both, auth -> processes.completeStep(auth, ids[0], ids[1],
                new ProcessService.CompleteStepRequest("ok", List.of()))))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("propre demande");

        // The gérant confirms his own BC and approves it himself: allowed, recorded.
        UUID own = draftBc(gerant, projectA, "9000");
        as(gerant, auth -> bcs.confirm(auth, own));
        UUID[] mine = pendingStep(own);
        as(gerant, auth -> processes.completeStep(auth, mine[0], mine[1],
                new ProcessService.CompleteStepRequest("ok", List.of())));
        assertThat(owner.queryForObject("""
                select count(*) from event_log
                 where action = 'STEP_OWNER_OVERRIDE' and entity_id = ? and details::text like '%ownRequest%'
                """, Integer.class, mine[1])).isEqualTo(1);
    }

    // ── helpers ────────────────────────────────────────────────────────────────────────────

    private UUID project(String name) {
        return owner.queryForObject("insert into project (org_id, name, created_by) values (?, ?, ?) returning id",
                UUID.class, org, name + " " + UUID.randomUUID(), gerant.id());
    }

    private Person person(String role, boolean isOwner, UUID... memberOf) {
        String email = "f7." + (role == null ? "owner" : role.toLowerCase()) + "." + UUID.randomUUID() + "@hydra.test";
        UUID id = owner.queryForObject("""
                insert into app_user (org_id, email, password_hash, full_name, is_owner, is_active)
                values (?, ?, 'x', ?, ?, true) returning id
                """, UUID.class, org, email, "Personne " + role, isOwner);
        if (role != null) {
            owner.update("insert into user_role (user_id, role_id) select ?, r.id from role r where r.org_id is null and r.code = ?",
                    id, role);
        }
        for (UUID p : memberOf) {
            owner.update("insert into project_member (project_id, user_id, project_role) values (?, ?, 'ENGINEER')", p, id);
        }
        return new Person(id, email);
    }

    /** A DRAFT BC of one line: 1 × amount. */
    private UUID draftBc(Person by, UUID project, String amount) {
        UUID bc = owner.queryForObject("""
                insert into purchase_order (org_id, project_id, reference, created_by) values (?, ?, ?, ?) returning id
                """, UUID.class, org, project, "BC-" + UUID.randomUUID().toString().substring(0, 8), by.id());
        owner.update("""
                insert into purchase_order_line (org_id, purchase_order_id, item_id, qty_ordered, uom, unit_price, created_by)
                values (?, ?, ?, 1, 'sac', ?, ?)
                """, org, bc, item, new BigDecimal(amount), by.id());
        return bc;
    }

    private String status(UUID bc) {
        return owner.queryForObject("select status from purchase_order where id = ?", String.class, bc);
    }

    private int audit(UUID bc, String action) {
        Integer n = owner.queryForObject("select count(*) from event_log where action = ? and entity_id = ?",
                Integer.class, action, bc);
        return n == null ? 0 : n;
    }

    /** {instanceId, stepInstanceId} of the pending step of the BC's running visa. */
    private UUID[] pendingStep(UUID bc) {
        Map<String, Object> r = owner.queryForMap("""
                select pi.id as instance_id, psi.id as step_id
                  from process_instance pi join process_step_instance psi on psi.instance_id = pi.id
                 where pi.subject_type = 'PURCHASE_ORDER' and pi.subject_id = ? and pi.status = 'RUNNING'
                   and psi.status = 'PENDING'
                """, bc);
        return new UUID[] {(UUID) r.get("instance_id"), (UUID) r.get("step_id")};
    }

    private void approvePending(Person p, UUID bc) {
        UUID[] ids = pendingStep(bc);
        as(p, auth -> processes.completeStep(auth, ids[0], ids[1], new ProcessService.CompleteStepRequest("Visé", List.of())));
    }

    private List<UUID> todo(Person p) {
        return as(p, auth -> actions.list(auth, "TODO", null, "PURCHASE_ORDER", 0, 200))
                .items().stream().map(MyActionsService.Action::subjectId).toList();
    }

    private List<UUID> done(Person p) {
        return as(p, auth -> actions.list(auth, "DONE", null, "PURCHASE_ORDER", 0, 200))
                .items().stream().map(MyActionsService.Action::subjectId).toList();
    }

    private <T> T as(Person p, java.util.function.Function<Authentication, T> call) {
        UserDetails login = logins.loadUserByUsername(p.email());
        Authentication auth = new UsernamePasswordAuthenticationToken(p.email(), null, login.getAuthorities());
        SecurityContextHolder.getContext().setAuthentication(auth);
        try {
            Supplier<T> s = () -> call.apply(auth);
            return TenantContext.callAs(org, p.id(), s);
        } finally {
            SecurityContextHolder.clearContext();
        }
    }
}
