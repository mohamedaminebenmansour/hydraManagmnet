package tn.hydra.user;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** T320: a page that is not in my rights names the gérants of my company, and nobody of another one. */
@SpringBootTest
@Transactional
class RightsGiversTest {

    @Autowired private RightsGivers givers;
    @Autowired private JdbcTemplate jdbc;

    private String person(UUID org, String name, boolean owner, boolean active, int awayDays) {
        String email = UUID.randomUUID() + "@hydra.test";
        jdbc.update("""
                insert into app_user (org_id, email, password_hash, full_name, is_owner, is_active, absent_until)
                values (?, ?, 'x', ?, ?, ?, case when ? > 0 then current_date + ? end)
                """, org, email, name, owner, active, awayDays, awayDays);
        return email;
    }

    @Test
    void theGerantsOfMyCompanyWhoIsAwayLast() {
        UUID mine = UUID.randomUUID(), other = UUID.randomUUID();
        jdbc.update("insert into organization (id, name) values (?, 'SOC-A'), (?, 'SOC-B')", mine, other);
        String me = person(mine, "Personne A", false, true, 0);
        person(mine, "Gérant A", true, true, 5);
        person(mine, "Gérant B", true, true, 0);
        person(mine, "Gérant parti", true, false, 0);
        person(mine, "Personne B", false, true, 0);
        person(other, "Gérant ailleurs", true, true, 0);
        assertThat(givers.names(new UsernamePasswordAuthenticationToken(me, "x"))).containsExactly("Gérant B", "Gérant A");
    }
}
