package tn.hydra.operator;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import tn.hydra.tenant.TenantContext;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** T205: the plan of the company of this call, as its people may know it. Only the gérant knows the days; the others learn only that nothing is written any more (AB2). */
@Service
public class CompanyPlan {

    /** state: ENDING, GRACE, READ_ONLY. trial, last, readOnlyFrom, contact: null for everybody but the gérant. */
    public record Shown(String state, Boolean trial, LocalDate last, LocalDate readOnlyFrom, String contact) {}

    private final JdbcTemplate jdbc;
    private final String contact;

    public CompanyPlan(JdbcTemplate jdbc, @Value("${hydra.contact:}") String contact) {
        this.jdbc = jdbc;
        this.contact = contact.isBlank() ? null : contact.strip();
    }

    /** Null: nothing to say. */
    public Shown shown(UUID org, boolean gerant) {
        List<Shown> found = jdbc.query("select hydra_plan_state(p) as state, kind = 'TRIAL' as trial, ends_on, ends_on + grace_days + 1 as shut from company_plan p where org_id = ?",
                (rs, i) -> new Shown(rs.getString("state"), rs.getBoolean("trial"), rs.getObject("ends_on", LocalDate.class), rs.getObject("shut", LocalDate.class), contact), org);
        if (found.isEmpty() || found.getFirst().state().equals("OPEN")) return null;
        Shown s = found.getFirst();
        if (gerant) return s;
        return s.state().equals("READ_ONLY") ? new Shown(s.state(), null, null, null, null) : null;
    }

    /** True without a company: signing in and what comes before it. */
    public boolean writes() {
        UUID org = TenantContext.orgId();
        return org == null || Boolean.TRUE.equals(jdbc.queryForObject("select hydra_company_writes(?)", Boolean.class, org));
    }
}
