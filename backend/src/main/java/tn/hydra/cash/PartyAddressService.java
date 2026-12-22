package tn.hydra.cash;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.audit.EventLogService;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.exception.BadRequestException;

import java.util.UUID;

/** T35 S1 (docs/modules/sales/spec.md IF7): address, city, register number and tax id of a third party. The old values stay in the history. */
@Service
public class PartyAddressService {

    public record Address(String address, String city, String rne, String taxId) {}

    /** The form shows the four fields together, so an empty field empties it. */
    public record Request(String address, String city, String rne, String taxId) {}

    private final JdbcTemplate jdbc;
    private final PartyService parties;
    private final EventLogService audit;

    public PartyAddressService(JdbcTemplate jdbc, PartyService parties, EventLogService audit) {
        this.jdbc = jdbc;
        this.parties = parties;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public Address read(Authentication auth, UUID id) {
        return read(parties.get(auth, id));                                    // 404 for a party of another company
    }

    @Transactional
    public Address save(Authentication auth, UUID id, Request r) {
        PartyService.PartyResponse party = parties.get(auth, id);
        if (party.mergedInto() != null) {
            throw new BusinessRuleException("PARTY_MERGED", "Cette fiche a été fusionnée : complétez « " + party.mergedIntoName() + " ».");
        }
        String address = clean(r.address(), 250, "L'adresse"), city = clean(r.city(), 80, "La ville"), rne = clean(r.rne(), 40, "Le numéro RNE");
        // The tax id keeps its own rules (format, one record per tax id): PartyService checks and writes it.
        parties.update(auth, id, new PartyService.UpdatePartyRequest(null, null, null, null, r.taxId() == null ? "" : r.taxId()));
        jdbc.update("update party set address = ?, city = ?, rne = ?, updated_at = now() where id = ? and org_id = ?", address, city, rne, id, party.orgId());
        audit.log("PARTY_ADDRESS_CHANGED", "party", id, "{}");
        return read(parties.get(auth, id));
    }

    private Address read(PartyService.PartyResponse p) {
        return jdbc.queryForObject("select address, city, rne from party where id = ? and org_id = ?",
                (rs, i) -> new Address(rs.getString(1), rs.getString(2), rs.getString(3), p.taxId()), p.id(), p.orgId());
    }

    private static String clean(String raw, int max, String what) {
        if (raw == null || raw.isBlank()) return null;
        String s = raw.trim().replaceAll("\\s+", " ");
        if (s.length() > max) throw new BadRequestException("PARTY_ADDRESS_TOO_LONG", what + " dépasse " + max + " caractères.");
        return s;
    }
}
