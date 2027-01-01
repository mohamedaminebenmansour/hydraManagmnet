package tn.hydra.config.demo;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import tn.hydra.modules.HydraModule;
import tn.hydra.modules.Modules;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/** T417: the company of the test by three people: small, full enough for the fifteen tasks, and new again for the next person. Each run takes numbers of its own, because nothing can be deleted. */
@SpringBootTest(properties = {"HYDRA_DEMO_PASSWORD=TestDemo2026x", "DB_URL=jdbc:postgresql://127.0.0.1:5432/hydra_test", "DB_USER=postgres", "DB_PASSWORD=hydra"})
@ActiveProfiles("demo")
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class DemoTestCompanyTest {

    @Autowired private JdbcTemplate jdbc;
    @Autowired private DemoTestCompany company;
    @Autowired private Modules modules;

    private final int number = ThreadLocalRandom.current().nextInt(1, 4999);

    @Test
    void aNewRound_isANewCompany_andTheOneBeforeIsClosedAndKept() {
        assertThat(company.start("")).isFalse();
        assertThat(company.start("demain")).as("a number only").isFalse();
        String one = "" + number, two = "" + (number + 5000);
        if (jdbc.queryForObject("select count(*) from organization where id in (?, ?)", Integer.class, DemoTestCompany.company(one), DemoTestCompany.company(two)) > 0) return;   // played by an older run on this computer
        assertThat(company.start(one)).isTrue();
        UUID first = DemoTestCompany.company(one), second = DemoTestCompany.company(two);
        List<String> morning = morning(first);
        assertThat(morning).as("one chantier, one subcontractor whose door is open, three people").contains("project 1", "sub_contract 1", "app_user 3", "sub_person 1", "party 1", "sub_door 1", "site_entry 5", "cash_movement 2");
        assertThat(jdbc.queryForObject("select string_agg(status || n, ' ' order by status) from (select status, count(*) n from site_entry where org_id = ? group by 1) x", String.class, first)).isEqualTo("ACCEPTED2 PENDING2 REFUSED1");
        assertThat(modules.off(first).modules()).isEqualTo(Stream.of(HydraModule.values()).filter(m -> !DemoTestData.KEPT.contains(m)).map(Enum::name).collect(Collectors.toSet()));
        assertThat(company.auth(DemoTestCompany.CHIEF).getAuthorities()).extracting(a -> a.getAuthority()).contains("PERM_FIELD_CREATE").doesNotContain("PERM_FIELD_CHECK");

        assertThat(company.start(one)).as("the server starts again: nothing changes").isFalse();
        assertThat(morning(first)).isEqualTo(morning);

        // Somebody did his test: one more entry. Then the next person.
        jdbc.update("insert into site_entry (id, org_id, project_id, kind, source, author_id, captured_at, note) select gen_random_uuid(), org_id, project_id, kind, source, author_id, now(), 'Dit pendant le test' from site_entry where org_id = ? limit 1", first);
        assertThat(company.start(two)).isTrue();
        assertThat(morning(second)).as("as new").isEqualTo(morning);
        assertThat(jdbc.queryForObject("select count(*) from site_entry where org_id = ?", Integer.class, first)).as("what the first person did is kept").isEqualTo(6);
        assertThat(jdbc.queryForObject("select count(*) from app_user where org_id = ? and is_active", Integer.class, first)).as("nobody enters the old one").isZero();
        assertThat(jdbc.queryForObject("select open from sub_door where org_id = ?", Boolean.class, first)).isFalse();
        assertThat(jdbc.queryForObject("select org_id from app_user where email = ?", UUID.class, DemoTestCompany.CHIEF)).isEqualTo(second);
        assertThat(company.start(one)).as("a number already played does not come back").isFalse();
        assertThat(jdbc.queryForObject("select org_id from app_user where email = ?", UUID.class, DemoTestCompany.CHIEF)).isEqualTo(second);
    }

    private List<String> morning(UUID org) {
        return Stream.of("project", "app_user", "party", "sub_contract", "sub_attachment", "sub_person", "sub_door", "sub_proposal", "site_entry", "lin_seen", "lin_check", "site_day", "stock_item", "cash_movement", "cash_pot", "org_module")
                .map(t -> t + " " + jdbc.queryForObject("select count(*) from " + t + " where org_id = ?", Integer.class, org)).toList();
    }
}
