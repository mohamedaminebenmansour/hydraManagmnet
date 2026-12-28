package tn.hydra.user;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;

import java.util.List;

/** T320: who to ask when a page is not in my rights: the gérants of my company, by name only. One who is away comes last. */
@Service
public class RightsGivers {

    private final JdbcTemplate jdbc;
    private final AppUserRepository accounts;

    public RightsGivers(JdbcTemplate jdbc, AppUserRepository accounts) {
        this.jdbc = jdbc;
        this.accounts = accounts;
    }

    public List<String> names(Authentication auth) {
        AppUser me = accounts.findByEmail(auth.getName()).orElseThrow();
        return jdbc.queryForList("""
                select full_name from app_user where org_id = ? and is_owner and is_active and id <> ?
                order by coalesce(absent_until >= current_date, false), full_name limit 3
                """, String.class, me.getOrgId(), me.getId());
    }
}
