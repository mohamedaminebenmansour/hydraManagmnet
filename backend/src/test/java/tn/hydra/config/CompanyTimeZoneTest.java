package tn.hydra.config;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.TimeZone;

import static org.assertj.core.api.Assertions.assertThat;

/** D272: the application and its database say the same day as the company, whatever the hour of the server. */
@SpringBootTest
class CompanyTimeZoneTest {

    @Autowired private JdbcTemplate jdbc;

    @Test
    void theApplicationAndTheDatabase_liveOnTheDayOfTheCompany() {
        assertThat(TimeZone.getDefault().getID()).isEqualTo("Africa/Tunis");
        assertThat(jdbc.queryForObject("select current_setting('TimeZone')", String.class)).isEqualTo("Africa/Tunis");
    }
}
