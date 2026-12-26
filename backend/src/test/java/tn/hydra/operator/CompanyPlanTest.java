package tn.hydra.operator;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.support.WebCompany;

import java.time.LocalDate;
import java.util.List;
import java.util.TreeSet;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** T205, AB1 to AB9: how long a company writes, and that it always reads and always leaves with its data. */
class CompanyPlanTest extends WebCompany {

    @Autowired private Companies companies;
    @Autowired @Qualifier("requestMappingHandlerMapping") private RequestMappingHandlerMapping addresses;

    private String mail() { return gerantId + "@hydra.test"; }

    private String plan(String session) { return text(ok(get(session, "/api/auth/me")), "$.plan.state"); }

    private int party(String session) { return post(session, "/api/parties", "{\"type\":\"SUPPLIER\",\"name\":\"F " + UUID.randomUUID() + "\"}").statusCode(); }

    @Test
    void theDays_oneAfterTheOther() {
        String site = signIn(user("CHEF_CHANTIER", false));
        assertThat(get(gerant, "/api/auth/me").body()).contains("\"plan\":null");                    // before this step: no end
        assertThat(party(gerant)).isBetween(200, 201);

        for (Object[] c : new Object[][] {{15, null, true}, {14, "ENDING", true}, {0, "ENDING", true}, {-1, "GRACE", true}, {-7, "GRACE", true}, {-8, "READ_ONLY", false}}) {
            companies.plan(mail(), "trial", today.plusDays((int) c[0]).toString());
            String me = ok(get(gerant, "/api/auth/me"));
            if (c[1] == null) assertThat(me).contains("\"plan\":null"); else assertThat(text(me, "$.plan.state")).as("day " + c[0]).isEqualTo(c[1]);
            assertThat(party(gerant) < 300).as("writes on day " + c[0]).isEqualTo(c[2]);
            if (!"READ_ONLY".equals(c[1])) assertThat(ok(get(site, "/api/auth/me"))).as("the site is told nothing").contains("\"plan\":null");
        }
        assertThat(ok(get(site, "/api/auth/me"))).contains("READ_ONLY").doesNotContain(today.minusDays(8).toString());
    }

    @Test
    void readOnly_everythingIsRead_theDataLeaves_andItComesBack() {
        companies.plan(mail(), "stopped", null);
        assertThat(plan(gerant)).isEqualTo("READ_ONLY");
        for (String page : List.of("/api/home", "/api/parties", "/api/projects", "/api/cash/movements", "/api/company-start")) ok(get(gerant, page));
        refused(post(gerant, "/api/parties", "{}"), 403, "COMPANY_READ_ONLY");
        String phone = phoneOf(user("CHEF_CHANTIER", false));
        ok(app(phone, "GET", "/api/mobile/start", null));
        assertThat(app(phone, "POST", "/api/mobile/entries", "{\"entries\":[]}").statusCode()).as("a phone keeps what was said, and sends it again").isEqualTo(503);

        ok(post(gerant, "/api/company/takeout", "{\"id\":\"" + UUID.randomUUID() + "\",\"password\":\"" + secret + "\"}"));
        ok(post(gerant, "/api/auth/logout", "{}"));
        gerant = signIn(gerantId);

        companies.plan(mail(), "active", null);
        assertThat(party(gerant)).isBetween(200, 201);
    }

    /** AB4: a door, not a list. Every writing address of HYDRA is asked; the ones that stay open are written here by hand. */
    @Test
    void everyWritingAddress_isBehindTheDoor() {
        TreeSet<String> open = new TreeSet<>();
        addresses.getHandlerMethods().keySet().forEach(m -> {
            if (m.getMethodsCondition().getMethods().stream().allMatch(x -> x.name().equals("GET"))) return;
            m.getPatternValues().stream().filter(p -> p.startsWith("/api/") && PlanDoor.STAYS_OPEN.matcher(p).matches()).forEach(open::add);
        });
        assertThat(open).containsExactlyInAnyOrder("/api/auth/change-password", "/api/auth/forgot-password", "/api/auth/login", "/api/auth/login/code", "/api/auth/logout", "/api/auth/reset-password",
                "/api/me/second-step/codes", "/api/me/second-step/confirm", "/api/me/second-step/start", "/api/me/second-step/stop", "/api/me/sessions/revoke-others", "/api/second-step/people/{id}/reset",
                "/api/phones/{id}/stop", "/api/mobile/sign-out", "/api/users/{id}/deactivate", "/api/users/{id}/reset-password", "/api/users/{id}/send-reset-link",
                "/api/company/takeout", "/api/company/support", "/api/company/support/{id}/close", "/api/support/sign-in");
    }

    @Test
    void theOtherCompany_isNotTouched_andNobodyChangesItsOwnPlan() {
        String other = stranger();
        companies.plan(mail(), "stopped", null);
        assertThat(party(other)).isBetween(200, 201);
        for (String write : List.of("INSERT", "UPDATE", "DELETE")) {
            assertThat(jdbc.queryForObject("select has_table_privilege('hydra_app', 'company_plan', ?)", Boolean.class, write)).as(write).isFalse();
        }
    }

    @Test
    void whatIsTypedWrong_isSaid() {
        for (String[] c : new String[][] {{"nobody@hydra.test", "active", null, "Aucun gérant"}, {mail(), "vip", null, "trial, active ou stopped"}, {mail(), "trial", null, "dernier jour"}, {mail(), "active", "31/12/2027", "aaaa-mm-jj"}}) {
            assertThatThrownBy(() -> companies.plan(c[0], c[1], c[2])).isInstanceOf(BusinessRuleException.class).hasMessageContaining(c[3]);
        }
        Companies.Opened o = companies.open("SOC " + UUID.randomUUID(), "G", "g-" + UUID.randomUUID() + "@hydra.test");
        assertThat(jdbc.queryForObject("select ends_on from company_plan where org_id = ? and kind = 'TRIAL'", LocalDate.class, o.company())).isEqualTo(today.plusDays(30));
    }
}
