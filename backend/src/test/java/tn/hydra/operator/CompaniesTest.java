package tn.hydra.operator;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.mock.env.MockEnvironment;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.support.ServerTest;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** T204, CO1 to CO6: a second company in one command, from nothing to the first page of its gérant. */
@ExtendWith(OutputCaptureExtension.class)
class CompaniesTest extends ServerTest {

    @Autowired private Companies companies;
    @Autowired private CompanyPulse pulse;

    private static String email() { return "g-" + UUID.randomUUID() + "@hydra.test"; }

    private static String name() { return "SOC " + UUID.randomUUID(); }

    @Test
    void theGerant_signsIn_choosesAPassword_andFindsHisOwnEmptyCompany() {
        String first = signIn(company("SOC-A"));
        project("PRJ-A", id("select id from app_user where org_id = ?", org));
        Companies.Opened o = companies.open(name(), "  Gérant   B ", email());

        String session = signIn(o.email(), o.password());
        refused(get(session, "/api/projects"), 403, "PASSWORD_CHANGE_REQUIRED");
        ok(post(session, "/api/auth/change-password", "{\"oldPassword\":\"" + o.password() + "\",\"newPassword\":\"" + UUID.randomUUID() + "aA1\"}"));

        jdbc.update("update app_user set must_change_password = false, password_hash = (select password_hash from app_user where org_id = ? limit 1) where id = ?", org, o.gerant());
        String mine = signIn(o.email(), secret);
        assertThat(ok(get(mine, "/api/projects"))).doesNotContain("PRJ-A");
        assertThat(ok(get(mine, "/api/company-start"))).contains("COMPANY");
        assertThat(ok(get(mine, "/api/home"))).isNotEmpty();
        assertThat(ok(get(first, "/api/users"))).doesNotContain(o.email());
        assertThat(jdbc.queryForList("select full_name from app_user where id = ?", String.class, o.gerant())).containsExactly("Gérant B");
        assertThat(jdbc.queryForObject("select count(*) from project where org_id = ? and kind = 'SIEGE'", Integer.class, o.company())).isEqualTo(1);
        assertThat(jdbc.queryForList("select action from event_log where org_id = ?", String.class, o.company())).contains("ORG_BOOTSTRAPPED", "USER_CREATED");
    }

    @Test
    void whatIsWrong_isSaid_andLeavesNothingBehind() {
        String email = email(), name = name();
        companies.open(name, "G", email);
        int before = count();
        assertThatThrownBy(() -> companies.open(name(), "G", email.toUpperCase())).isInstanceOf(BusinessRuleException.class).hasMessageContaining("déjà un compte");
        assertThatThrownBy(() -> companies.open(" " + name.toLowerCase() + " ", "G", email())).hasMessageContaining("porte déjà ce nom");
        assertThatThrownBy(() -> companies.open(name(), " ", email())).hasMessageContaining("le nom du gérant");
        assertThatThrownBy(() -> companies.open(name(), "G", "pas-un-email")).hasMessageContaining("n'est pas écrit correctement");
        assertThatThrownBy(() -> companies.open("x".repeat(121), "G", email())).hasMessageContaining("trop long");
        assertThat(count()).isEqualTo(before);
    }

    @Test
    void theSameCommandTwice_atTheSameSecond_opensOneCompany() throws Exception {
        String email = email();
        int before = count();
        try (ExecutorService two = Executors.newFixedThreadPool(2)) {
            Callable<Boolean> open = () -> { try { companies.open(name(), "G", email); return true; } catch (BusinessRuleException e) { return false; } };
            List<Future<Boolean>> done = two.invokeAll(List.of(open, open));
            assertThat(List.of(done.get(0).get(), done.get(1).get())).containsExactlyInAnyOrder(true, false);
        }
        assertThat(count()).isEqualTo(before + 1);
    }

    @Test
    void theCommand_answersOnTheScreen_andThePasswordIsInNoLog(CapturedOutput log) {
        MockEnvironment said = new MockEnvironment().withProperty("hydra.company", name()).withProperty("hydra.gerant", "Gérant C").withProperty("hydra.email", email());
        ByteArrayOutputStream screen = new ByteArrayOutputStream();
        OperatorCommand command = new OperatorCommand(said, companies, pulse, null);
        assertThat(command.answer("company-new", new PrintStream(screen, true, StandardCharsets.UTF_8))).isZero();
        String text = screen.toString(StandardCharsets.UTF_8), password = text.replaceAll("(?s).*Mot de passe : (\\S+).*", "$1");
        assertThat(password).hasSizeGreaterThanOrEqualTo(12);
        assertThat(log.getAll()).doesNotContain(password);
        assertThat(command.answer("company-new", new PrintStream(screen, true, StandardCharsets.UTF_8))).isEqualTo(1);
        assertThat(screen.toString(StandardCharsets.UTF_8)).contains("STOP : Cet e-mail a déjà un compte");
        assertThat(command.answer("autre", new PrintStream(screen, true, StandardCharsets.UTF_8))).isEqualTo(1);
    }

    private int count() { return jdbc.queryForObject("select count(*) from organization", Integer.class); }
}
