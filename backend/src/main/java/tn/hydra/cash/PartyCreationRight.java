package tn.hydra.cash;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;
import tn.hydra.user.AppUser;

import java.util.Set;

/**
 * T92 (docs/modules/cash/fournisseur-rapide.md FR2): who may create a supplier while ordering or entering an invoice. PARTY_MANAGE always; PURCHASE_WRITE and
 * INVOICE_WRITE unless the company said no (company_profile.buyers_create_party, ON at the start). It never opens the RIB: proposing and approving one keep their own rights.
 */
@Component
public class PartyCreationRight {

    private static final Set<String> BUYERS = Set.of("PERM_PURCHASE_WRITE", "PERM_INVOICE_WRITE");

    private final JdbcTemplate jdbc;

    public PartyCreationRight(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public boolean allowed(Authentication auth, AppUser me) {
        if (Boolean.TRUE.equals(me.getIsOwner()) || has(auth, "PERM_PARTY_MANAGE")) return true;
        return BUYERS.stream().anyMatch(p -> has(auth, p)) && Boolean.TRUE.equals(jdbc.queryForObject(
                "select not exists (select 1 from company_profile where org_id = ? and not buyers_create_party)", Boolean.class, me.getOrgId()));
    }

    public void require(Authentication auth, AppUser me) {
        if (!allowed(auth, me)) throw new AccessDeniedException("PARTY_MANAGE");
    }

    private static boolean has(Authentication auth, String authority) {
        return auth.getAuthorities().stream().anyMatch(a -> authority.equals(a.getAuthority()));
    }
}
