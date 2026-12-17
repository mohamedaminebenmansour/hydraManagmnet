package tn.hydra.tenant;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import tn.hydra.auth.AuthController;
import tn.hydra.auth.PasswordResetController;
import tn.hydra.auth.PasswordTokenService;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.user.AppUserRepository;
import tn.hydra.user.UserService;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * F2: the app runs as hydra_app (no BYPASSRLS), Flyway and the system DataSource as the owner.
 * Proves the actions that run before any company is known still work, and that the app's own
 * connection only sees the current company. CI creates hydra_app with LOGIN and a random password
 * per run in HYDRA_APP_TEST_PASSWORD (ci.yml); without it (a developer PC), the class is skipped.
 */
@SpringBootTest(properties = {
        "spring.datasource.username=" + AppRoleFlowsTest.APP_USER,
        "spring.datasource.password=${HYDRA_APP_TEST_PASSWORD}",
        "spring.flyway.user=${DB_USER}",
        "spring.flyway.password=${DB_PASSWORD}"})
class AppRoleFlowsTest {

    static final String URL = "jdbc:postgresql://127.0.0.1:5432/hydra_test";
    static final String APP_USER = "hydra_app";

    @Autowired private JdbcTemplate app;                                    // hydra_app
    @Autowired @Qualifier("system") private JdbcTemplate owner;             // table owner
    @Autowired private PasswordEncoder encoder;
    @Autowired private AuthController auth;
    @Autowired private PasswordResetController reset;
    @Autowired private PasswordTokenService tokens;
    @Autowired private AppUserRepository users;
    @Autowired private UserService userService;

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

    @AfterEach
    void clearSecurity() {
        SecurityContextHolder.clearContext();
    }

    private record Company(UUID org, UUID user, String email, String password, UUID project) {}

    private Company company(String label) {
        UUID org = owner.queryForObject("insert into organization (name) values (?) returning id", UUID.class,
                "F2 " + label);
        String email = "f2." + label.toLowerCase() + "." + UUID.randomUUID() + "@hydra.test";
        String password = "Horizon-Barrage-" + UUID.randomUUID();
        UUID user = owner.queryForObject("""
                insert into app_user (org_id, email, password_hash, full_name, is_owner, is_active)
                values (?, ?, ?, 'Gérant F2', true, true) returning id
                """, UUID.class, org, email, encoder.encode(password));
        UUID project = owner.queryForObject(
                "insert into project (org_id, name, created_by) values (?, ?, ?) returning id",
                UUID.class, org, "Projet F2 " + label + " " + UUID.randomUUID(), user);
        return new Company(org, user, email, password, project);
    }

    private static MockHttpServletRequest request(String path) {
        MockHttpServletRequest r = new MockHttpServletRequest("POST", path);
        r.setRemoteAddr("203.0.113." + (1 + (int) (Math.random() * 250)));
        return r;
    }

    @Test
    void appConnection_isHydraApp_andSeesOnlyTheCurrentCompany() {
        Company a = company("A");
        Company b = company("B");
        assertThat(app.queryForObject("select current_user", String.class)).isEqualTo(APP_USER);

        List<UUID> seen = TenantContext.callAs(a.org(), a.user(), () -> app.queryForList(
                "select id from project where id in (?, ?)", UUID.class, a.project(), b.project()));
        assertThat(seen).containsExactly(a.project());

        assertThat(app.queryForList("select id from project where id in (?, ?)", UUID.class,
                a.project(), b.project())).as("no company set: nothing visible").isEmpty();
    }

    @Test
    void login_returnsPermissions_andWrongPasswordIsA401_withAuditRow() {
        Company a = company("Login");
        ResponseEntity<?> ok = auth.login(new AuthController.LoginRequest(a.email(), a.password()),
                request("/api/auth/login"), new MockHttpServletResponse());
        assertThat(ok.getStatusCode()).isEqualTo(HttpStatus.OK);
        AuthController.MeResponse me = (AuthController.MeResponse) ok.getBody();
        assertThat(me).isNotNull();
        assertThat(me.id()).isEqualTo(a.user());
        assertThat(me.permissions()).isNotEmpty();
        assertThat(owner.queryForObject("select last_login_at is not null from app_user where id = ?",
                Boolean.class, a.user())).isTrue();
        SecurityContextHolder.clearContext();

        ResponseEntity<?> ko = auth.login(new AuthController.LoginRequest(a.email(), "mauvais-mot-de-passe"),
                request("/api/auth/login"), new MockHttpServletResponse());
        assertThat(ko.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(owner.queryForObject("""
                select count(*) from event_log
                 where action = 'LOGIN_FAILURE' and org_id is null and details->>'attemptedEmail' = ?
                """, Integer.class, a.email())).isEqualTo(1);
    }

    @Test
    void forgotPassword_thenResetLink_thenLoginWithTheNewPassword() {
        Company a = company("Reset");
        ResponseEntity<?> forgot = reset.forgotPassword(
                new PasswordResetController.ForgotPasswordRequest(a.email()), request("/api/auth/forgot-password"));
        assertThat(forgot.getStatusCode()).isEqualTo(HttpStatus.OK);

        String token = tokens.inUserCompany(a.org(), a.user(),
                () -> tokens.create(users.findById(a.user()).orElseThrow(), "RESET", "203.0.113.9"));

        ResponseEntity<PasswordResetController.CheckResponse> check = reset.check(token, request("/check"));
        assertThat(check.getBody()).isNotNull();
        assertThat(check.getBody().valid()).isTrue();

        String newPassword = "Nouveau-Barrage-" + UUID.randomUUID();
        ResponseEntity<?> done = reset.resetPassword(
                new PasswordResetController.ResetPasswordRequest(token, newPassword), request("/api/auth/reset-password"));
        assertThat(done.getStatusCode()).isEqualTo(HttpStatus.OK);

        ResponseEntity<?> login = auth.login(new AuthController.LoginRequest(a.email(), newPassword),
                request("/api/auth/login"), new MockHttpServletResponse());
        assertThat(login.getStatusCode()).isEqualTo(HttpStatus.OK);
    }

    @Test
    void createUser_withAnEmailOfAnotherCompany_saysEmailExists() {
        Company a = company("Users");
        Company b = company("Other");
        var who = new UsernamePasswordAuthenticationToken(a.email(), null, List.of());
        assertThatThrownBy(() -> TenantContext.runAs(a.org(), a.user(), () ->
                userService.createUser(who, "Doublon", b.email(), "Mot-de-passe-long-123", List.of("ADMIN"), null)))
                .isInstanceOf(BusinessRuleException.class)
                .extracting(e -> ((BusinessRuleException) e).getCode())
                .isEqualTo("EMAIL_EXISTS");
    }
}
