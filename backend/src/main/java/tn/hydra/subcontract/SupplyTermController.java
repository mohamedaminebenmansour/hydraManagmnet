package tn.hydra.subcontract;

import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import tn.hydra.user.AppUser;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * T165 (docs/modules/subcontract/qui-apporte-quoi.md).
 *   GET  /api/subcontracts/supply?contractId= | ?projectId= | nothing   the table of a contract, a chantier, the company
 *   PUT  the same place                                                 write it (contract SUBCONTRACT_WRITE, chantier SUBCONTRACT_VALIDATE, company ORG_SETTINGS)
 *   GET  /api/subcontracts/supply/said?projectId=&partyId=&items=       for a stock exit: what his contract says of these articles, without any amount
 */
@RestController
@RequestMapping("/api/subcontracts/supply")
public class SupplyTermController {

    /** who: HE, FREE, DEDUCT or ASK. */
    public record Said(UUID itemId, String who, String text) {}

    private final SupplyTermService service;
    private final SupplyTerms terms;
    private final SubcontractAccess access;

    public SupplyTermController(SupplyTermService service, SupplyTerms terms, SubcontractAccess access) {
        this.service = service;
        this.terms = terms;
        this.access = access;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('PERM_SUBCONTRACT_READ')")
    public SupplyTermService.Page page(@RequestParam(required = false) UUID contractId, @RequestParam(required = false) UUID projectId, Authentication auth) {
        return service.page(access.me(auth), new SupplyTermService.Place(contractId, projectId));
    }

    @PutMapping(params = "contractId")
    @PreAuthorize("hasAuthority('PERM_SUBCONTRACT_WRITE')")
    public ResponseEntity<Void> contract(@RequestParam UUID contractId, @RequestBody SupplyTermService.Change body, Authentication auth) {
        return save(auth, new SupplyTermService.Place(contractId, null), body);
    }

    @PutMapping(params = {"projectId", "!contractId"})
    @PreAuthorize("hasAuthority('PERM_SUBCONTRACT_VALIDATE')")
    public ResponseEntity<Void> site(@RequestParam UUID projectId, @RequestBody SupplyTermService.Change body, Authentication auth) {
        return save(auth, new SupplyTermService.Place(null, projectId), body);
    }

    @PutMapping(params = {"!projectId", "!contractId"})
    @PreAuthorize("hasAuthority('PERM_ORG_SETTINGS')")
    public ResponseEntity<Void> company(@RequestBody SupplyTermService.Change body, Authentication auth) {
        return save(auth, new SupplyTermService.Place(null, null), body);
    }

    @GetMapping("/said")
    @PreAuthorize("hasAnyAuthority('PERM_STOCK_MOVE', 'PERM_SUBCONTRACT_READ')")
    public List<Said> said(@RequestParam UUID projectId, @RequestParam UUID partyId, @RequestParam List<UUID> items, Authentication auth) {
        AppUser me = access.me(auth);
        List<Said> out = new ArrayList<>();
        if (!access.sees(me, projectId, "STOCK_MOVE") && !access.sees(me, projectId, SubcontractAccess.READ)) return out;
        for (UUID item : items.stream().distinct().limit(50).toList()) {
            SupplyTerms.Proposal p = terms.said(me.getOrgId(), projectId, partyId, item, null);
            if (p != null) out.add(new Said(item, p.who().name(), p.text()));
        }
        return out;
    }

    private ResponseEntity<Void> save(Authentication auth, SupplyTermService.Place place, SupplyTermService.Change body) {
        service.save(access.me(auth), place, body);
        return ResponseEntity.noContent().build();
    }
}
