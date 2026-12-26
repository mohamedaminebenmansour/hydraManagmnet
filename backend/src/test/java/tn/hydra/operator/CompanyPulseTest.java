package tn.hydra.operator;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.env.MockEnvironment;
import tn.hydra.support.WebCompany;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** T206, SU1 to SU4. */
class CompanyPulseTest extends WebCompany {

    @Autowired private CompanyPulse pulse;
    @Autowired private Companies companies;

    private CompanyPulse.Line mine() { return pulse.read().stream().filter(l -> l.id().equals(org)).findFirst().orElseThrow(); }

    @Test
    void anActIsWhatAPersonSaved_andNothingOfTheirsIsShown() {
        long before = mine().acts();
        ok(post(gerant, "/api/parties", "{\"type\":\"SUPPLIER\",\"name\":\"Fournisseur Secret\"}"));
        ok(get(gerant, "/api/parties"));
        CompanyPulse.Line l = mine();
        assertThat(l.acts()).isEqualTo(before + 1);
        assertThat(l.came()).isEqualTo(1);
        assertThat(l.people()).isEqualTo(1);
        assertThat(l.lastDay()).isEqualTo(today);
        assertThat(l.why()).isEmpty();
        stranger();
        assertThat(mine().acts()).isEqualTo(before + 1);

        ByteArrayOutputStream screen = new ByteArrayOutputStream();
        assertThat(new OperatorCommand(new MockEnvironment(), companies, pulse, null).answer("companies", new PrintStream(screen, true, StandardCharsets.UTF_8))).isZero();
        assertThat(screen.toString(StandardCharsets.UTF_8)).contains("SOC-A").doesNotContain("Secret", "PRJ-A", gerantId.toString(), "500000", "500 000");
    }

    @Test
    void aSouciWithoutAnswer_andAnEndThatComes_areSaid_andTheCompanyIsFirst() {
        jdbc.update("insert into trouble (id, org_id, created_by, page, words, server) values (?, ?, ?, '/', 'x', 'test')", UUID.randomUUID(), org, gerantId);
        companies.plan(gerantId + "@hydra.test", "trial", today.plusDays(3).toString());
        CompanyPulse.Line l = mine();
        assertThat(l.why()).containsExactly("1 souci sans réponse", "se termine le " + today.plusDays(3));
        assertThat(pulse.read().stream().map(x -> x.why().isEmpty()).toList()).isSorted();
    }

    @Test
    void theReasonsToCall() {
        LocalDate t = LocalDate.of(2027, 2, 10), old = t.minusDays(60);
        assertThat(CompanyPulse.why("OPEN", old, t, null, 40, 60, 0, t)).isEmpty();
        assertThat(CompanyPulse.why("OPEN", old, t, null, 29, 60, 0, t)).containsExactly("deux fois moins de travail que la semaine d'avant");
        assertThat(CompanyPulse.why("OPEN", old, t, null, 1, 9, 0, t)).as("a small company has quiet weeks").isEmpty();
        assertThat(CompanyPulse.why("OPEN", old, t.minusDays(7), null, 0, 30, 0, t)).containsExactly("deux fois moins de travail que la semaine d'avant");
        assertThat(CompanyPulse.why("OPEN", old, t.minusDays(8), null, 0, 30, 0, t)).containsExactly("personne depuis le 2027-02-02");
        assertThat(CompanyPulse.why("OPEN", t.minusDays(2), null, null, 0, 0, 0, t)).isEmpty();
        assertThat(CompanyPulse.why("OPEN", t.minusDays(3), null, null, 0, 0, 0, t)).containsExactly("personne n'est jamais entré");
        assertThat(CompanyPulse.why("READ_ONLY", old, old, old, 0, 30, 2, t)).as("stopped by us").isEmpty();
    }
}
