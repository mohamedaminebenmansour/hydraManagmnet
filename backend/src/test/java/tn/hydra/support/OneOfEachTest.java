package tn.hydra.support;

import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** T421: « one record in every table » turned ModuleTest red by chance, when it ran before it: it wrote rows in a table of HYDRA itself. */
class OneOfEachTest extends ServerTest {

    @Test
    void theTablesOfHydra_areLeftAlone_andThoseOfTheCompanyAreWritten() {
        UUID boss = company("SOC-A"), site = project("PRJ-A", boss);
        Set<String> hydra = OneOfEach.ofHydra(jdbc);
        assertThat(hydra).contains("module_part", "permission", "incompatible_role_pair").doesNotContain("role", "role_permission", "project_member", "cash_movement", "document_revision");
        Map<String, String> before = print(hydra);

        OneOfEach one = OneOfEach.in(jdbc, org, site, boss);

        assertThat(print(hydra)).isEqualTo(before);
        assertThat(one.ids()).containsKeys("cash_movement", "document", "sub_contract").doesNotContainKey("module_part");
    }

    private Map<String, String> print(Set<String> tables) {
        Map<String, String> out = new TreeMap<>();
        for (String t : tables) out.put(t, jdbc.queryForObject("select count(*) || ' ' || coalesce(md5(string_agg(x::text, '|' order by x::text)), '') from \"" + t + "\" x where '" + t + "' not like 'spring_session%'", String.class));
        return out;
    }
}
