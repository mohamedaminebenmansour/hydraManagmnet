package tn.hydra.cash;

import tn.hydra.history.Editions;

import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/** T35 S1: the address of a third party, as printed on the invoices issued to it. Same rights as the rest of its page. */
@RestController
@RequestMapping("/api/parties/{id}/address")
public class PartyAddressController {

    private final PartyAddressService svc;
    private final Editions editions;

    public PartyAddressController(PartyAddressService svc, Editions editions) {
        this.editions = editions;
        this.svc = svc;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('PERM_CASH_READ')")
    public ResponseEntity<PartyAddressService.Address> read(@PathVariable UUID id, Authentication auth) {
        return ResponseEntity.ok(editions.read(Editions.Kind.PARTY, id, () -> svc.read(auth, id)));
    }

    @PutMapping
    @PreAuthorize("hasAuthority('PERM_PARTY_MANAGE')")
    public ResponseEntity<PartyAddressService.Address> save(@PathVariable UUID id, @RequestBody PartyAddressService.Request req, Authentication auth) {
        return ResponseEntity.ok(editions.save(Editions.Kind.PARTY, id, () -> svc.save(auth, id, req)));
    }
}
