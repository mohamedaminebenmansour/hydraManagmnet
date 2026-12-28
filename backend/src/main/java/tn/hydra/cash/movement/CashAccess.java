package tn.hydra.cash.movement;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.stereotype.Service;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.user.AppUser;
import tn.hydra.user.AppUserRepository;

import java.util.Map;
import java.util.UUID;

/**
 * Who may see or write a movement of money (T14). One place for the four checks: permission, company, chantier, line.
 */
@Service
public class CashAccess {

    private final JdbcTemplate jdbc;
    private final AppUserRepository users;

    public CashAccess(JdbcTemplate jdbc, AppUserRepository users) {
        this.jdbc = jdbc;
        this.users = users;
    }

    public AppUser currentUser(Authentication auth) {
        return users.findByEmail(auth.getName())
                .orElseThrow(() -> new IllegalStateException("Unknown user: " + auth.getName()));
    }

    /** True if the caller holds the given PERM_ authority (or is_owner). */
    private boolean hasPermission(Authentication auth, String perm) {
        String authority = "PERM_" + perm;
        return auth.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .anyMatch(authority::equals);
    }

    /** Throw 403 BusinessRuleException if caller lacks the perm. */
    private void requirePermission(Authentication auth, String perm, String action) {
        if (!hasPermission(auth, perm)) {
            throw new BusinessRuleException("FORBIDDEN",
                    "Permission manquante: PERM_" + perm + " — action: " + action);
        }
    }

    /**
     * Require: is_owner OR has PERM_CASH_DRAFT permission.
     * (Project membership is enforced separately via requireProjectAccess.)
     */
    public void requireCanWrite(Authentication auth, AppUser me, UUID projectId, String action) {
        if (Boolean.TRUE.equals(me.getIsOwner())) return;
        requirePermission(auth, "CASH_DRAFT", action);
    }

    /**
     * Require: is_owner OR has PERM_CASH_POST for POST, PERM_CASH_VOID for VOID.
     * The caller disambiguates which perm to check (POST vs VOID are different actions).
     */
    public void requireCanPostOrVoid(Authentication auth, AppUser me, String perm) {
        if (Boolean.TRUE.equals(me.getIsOwner())) return;
        requirePermission(auth, perm, "post-or-void");
    }

    /** T16: one rule for every money line (V78); unknown to who may not see it. */
    public void requireMoneyVisible(AppUser me, Map<String, Object> m) {
        if (!Boolean.TRUE.equals(jdbc.queryForObject("select hydra_sees_money(?, ?, ?, ?, ?)", Boolean.class, m.get("project_id"),
                m.get("from_pot_id"), m.get("to_pot_id"), m.get("created_by"), me.getId()))) {
            throw new ResourceNotFoundException("MOVEMENT_NOT_FOUND", "Mouvement introuvable");
        }
    }

    /** D354: what an operation is written with. perm: the right of the act (CASH_DRAFT, CASH_SUBMIT, CASH_POST), asked on this very chantier. */
    public void requireUse(AppUser me, String perm, UUID projectId, UUID... pots) {
        if (projectId != null && !yes("select exists (select 1 from project p where p.id = ? and p.org_id = ? and hydra_sees_project(p.id, ?, ?))", projectId, me.getOrgId(), me.getId(), perm)) {
            throw new ResourceNotFoundException("PROJECT_NOT_FOUND", "Projet introuvable ou accès refusé");
        }
        for (UUID pot : pots) {
            // The box of a chantier, or the one I hold; an account of the company is offered by its name to who prepares a payment (T16).
            if (pot != null && !yes("""
                    select exists (select 1 from cash_pot c where c.id = ? and c.org_id = ?
                       and (c.holder_id = ? or case when c.type = 'PROJECT' then hydra_sees_project(c.project_id, ?, ?)
                                                    else hydra_has_permission(?, ?) or hydra_has_permission(?, 'BANK_READ') end))
                    """, pot, me.getOrgId(), me.getId(), me.getId(), perm, me.getId(), perm, me.getId())) {
                throw new ResourceNotFoundException("POT_NOT_FOUND", "Cette caisse n'est pas une des vôtres.");
            }
        }
    }

    private boolean yes(String sql, Object... args) { return Boolean.TRUE.equals(jdbc.queryForObject(sql, Boolean.class, args)); }

    /** Project member check — for project-scoped reads + writes on PROJECT pots. */
    public void requireProjectAccess(AppUser me, UUID projectId) {
        if (Boolean.TRUE.equals(me.getIsOwner())) return;
        if (projectId == null) return;
        Integer cnt = jdbc.queryForObject(
                "select case when hydra_sees_project(?, ?, 'CASH_READ') then 1 else 0 end",
                Integer.class, projectId, me.getId());
        if (cnt == null || cnt == 0) {
            throw new ResourceNotFoundException("PROJECT_NOT_FOUND",
                    "Projet introuvable ou accès refusé");
        }
    }
}
