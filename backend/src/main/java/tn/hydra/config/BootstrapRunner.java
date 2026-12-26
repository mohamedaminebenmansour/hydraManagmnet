package tn.hydra.config;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import tn.hydra.operator.Companies;

/** The first start of an empty server: one company and its gérant. The next companies: `hydra company new` (T204), the same code. */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)  // run before DemoDataRunner so the org + owner exist
public class BootstrapRunner implements CommandLineRunner {

    /** System (owner) connection: runs before any org exists. See docs/core/DB-ROLES.md. */
    private final JdbcTemplate jdbc;
    private final Companies companies;

    @Value("${app.owner.email}")    private String ownerEmail;
    @Value("${app.owner.password}") private String ownerPassword;

    public BootstrapRunner(@Qualifier("system") JdbcTemplate jdbc, Companies companies) {
        this.jdbc = jdbc;
        this.companies = companies;
    }

    @Override
    public void run(String... args) {
        Integer count = jdbc.queryForObject("select count(*) from app_user", Integer.class);
        if (count == null || count == 0) companies.first(ownerEmail, ownerPassword);
    }
}
