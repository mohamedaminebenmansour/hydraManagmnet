package tn.hydra.cash.rib;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import tn.hydra.common.BusinessRuleException;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** V1.5 (D145): what to say before a bank transfer to a third party. A warning, unless the company requires a RIB. */
@Component
public class PartyRibRules {

    private static final String TRANSFER = "VIREMENT";

    private final JdbcTemplate jdbc;

    public PartyRibRules(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** At submission: refuse early what the database would refuse when the payment is posted. */
    public List<String> beforePayment(UUID orgId, UUID partyId, String paymentMode) {
        if (partyId == null || !TRANSFER.equals(paymentMode)) return List.of();
        List<String> warnings = warnings(orgId, partyId);
        if (active(orgId, partyId) == null && Boolean.TRUE.equals(jdbc.queryForObject(
                "select exists (select 1 from company_profile where org_id = ? and require_rib)", Boolean.class, orgId))) {
            throw new BusinessRuleException("RIB_REQUIRED",
                    "Ce tiers n'a pas de RIB validé. Ajoutez-le dans sa fiche et faites-le valider avant le virement.");
        }
        return warnings;
    }

    /** T69: the third parties for whom {@link #warnings} says something, for several payments at once. */
    public Set<UUID> toCheck(UUID orgId, Collection<UUID> parties) {
        return Set.copyOf(jdbc.queryForList("""
                select p.id from party p
                 where p.org_id = ? and p.id = any (?)
                   and (not exists (select 1 from party_rib r join cash_movement m on m.party_rib_id = r.id and m.status = 'POSTED'
                                     where r.org_id = p.org_id and r.party_id = p.id and r.status = 'ACTIVE')
                        or exists (select 1 from party_rib w where w.org_id = p.org_id and w.party_id = p.id and w.status = 'PROPOSED'))
                """, UUID.class, orgId, parties.toArray(UUID[]::new)));
    }

    UUID active(UUID orgId, UUID partyId) {
        return jdbc.queryForList("select id from party_rib where org_id = ? and party_id = ? and status = 'ACTIVE'",
                UUID.class, orgId, partyId).stream().findFirst().orElse(null);
    }

    List<String> warnings(UUID orgId, UUID partyId) {
        List<String> out = new ArrayList<>();
        UUID active = active(orgId, partyId);
        if (active == null) {
            out.add("Ce tiers n'a pas de RIB validé dans HYDRA : vérifiez le compte avant le virement.");
        } else {
            Boolean paid = jdbc.queryForObject(
                    "select exists (select 1 from cash_movement where party_rib_id = ? and status = 'POSTED')", Boolean.class, active);
            if (!Boolean.TRUE.equals(paid)) out.add("Premier virement vers ce RIB : vérifiez-le avec le tiers.");
        }
        Boolean waiting = jdbc.queryForObject(
                "select exists (select 1 from party_rib where org_id = ? and party_id = ? and status = 'PROPOSED')",
                Boolean.class, orgId, partyId);
        if (Boolean.TRUE.equals(waiting)) out.add("Un nouveau RIB attend une validation pour ce tiers.");
        return out;
    }
}
