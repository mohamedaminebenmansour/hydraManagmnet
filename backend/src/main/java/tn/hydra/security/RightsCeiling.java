package tn.hydra.security;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.user.AppUser;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

/**
 * Who manages people or roles without being the gérant stays inside their own rights: they give, change or enter nothing that
 * goes further than what they hold. The gérant (is_owner) has no ceiling. Read in the database, never in the session.
 */
@Component
public class RightsCeiling {

    private static final String MY_RIGHTS = "select p.permission_id from user_role m join role_permission p on p.role_id = m.role_id where m.user_id = ?";
    private static final String I_SEE_ALL = "exists (select 1 from user_role m join role a on a.id = m.role_id where m.user_id = ? and a.scope_type = 'ALL')";
    /** A role goes further than mine: a right I do not have, every chantier when I see only some, or the role of the gérant. */
    private static final String FURTHER = """
            select exists (select 1 from role r where r.id = ? and (
                exists (select 1 from role_permission rp where rp.role_id = r.id and rp.permission_id not in (%s))
                or (r.scope_type = 'ALL' and not %s)
                or (r.org_id is null and r.code = 'OWNER' and not exists (select 1 from user_role m where m.user_id = ? and m.role_id = r.id))))
            """.formatted(MY_RIGHTS, I_SEE_ALL);

    private final JdbcTemplate jdbc;

    public RightsCeiling(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    /** These roles, before they are given or copied. */
    public void roles(AppUser me, Collection<UUID> roles) {
        if (owner(me)) return;
        if (roles.stream().anyMatch(r -> further(me, r))) throw tooMuch();
    }

    /** These rights and this scope, before they are written in a role. */
    public void rights(AppUser me, Collection<String> permissions, boolean everyChantier) {
        if (owner(me)) return;
        List<String> mine = jdbc.queryForList(MY_RIGHTS, String.class, me.getId());
        boolean all = !everyChantier || Boolean.TRUE.equals(jdbc.queryForObject("select " + I_SEE_ALL, Boolean.class, me.getId()));
        if (!all || (permissions != null && !mine.containsAll(permissions))) throw tooMuch();
    }

    /** A role that is already there: not one I hold, and not one that goes further than mine. */
    public void changing(AppUser me, UUID role) {
        if (owner(me)) return;
        if (Boolean.TRUE.equals(jdbc.queryForObject("select exists (select 1 from user_role where user_id = ? and role_id = ?)", Boolean.class, me.getId(), role)))
            throw new BusinessRuleException("OWN_ROLE", "Vous avez ce rôle : le gérant peut le changer, pas vous.");
        roles(me, List.of(role));
    }

    /** An account, before its roles are changed or somebody can sign in with it. */
    public void person(AppUser me, UUID person) {
        if (owner(me)) return;
        List<UUID> held = jdbc.queryForList("select role_id from user_role where user_id = ?", UUID.class, person);
        if (held.stream().anyMatch(r -> further(me, r)))
            throw new BusinessRuleException("MORE_THAN_YOURS", "Cette personne a plus de droits que vous : demandez au gérant.");
    }

    private boolean further(AppUser me, UUID role) {
        return Boolean.TRUE.equals(jdbc.queryForObject(FURTHER, Boolean.class, role, me.getId(), me.getId(), me.getId()));
    }

    private static boolean owner(AppUser me) { return Boolean.TRUE.equals(me.getIsOwner()); }

    private static BusinessRuleException tooMuch() {
        return new BusinessRuleException("MORE_THAN_YOURS", "Vous ne pouvez pas donner plus de droits que les vôtres : demandez au gérant.");
    }
}
