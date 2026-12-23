package tn.hydra.purchase.tax;

import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * T93 (docs/modules/purchase/taxes-achat.md §6). HTTP only.
 *   GET    /api/purchase-taxes?on=                   the taxes an invoice of this day may carry
 *   GET    /api/purchase-taxes/all                   the list with every value
 *   POST   /api/purchase-taxes                       add a tax
 *   POST   /api/purchase-taxes/{id}/values           a new value with its first day
 *   DELETE /api/purchase-taxes/{id}/values/{value}   cancel a value
 *   POST   /api/purchase-taxes/{id}/stop?from=       no longer proposed from this day
 *   POST   /api/purchase-taxes/{id}/resume           proposed again
 *   POST   /api/purchase-taxes/{id}/withheld-on?yes=  is the withholding also calculated on it? (T100, RS5)
 */
@RestController
@RequestMapping("/api/purchase-taxes")
public class PurchaseTaxController {

    private static final String SETTINGS = "hasAuthority('PERM_ORG_SETTINGS')";

    private final PurchaseTaxService service;

    public PurchaseTaxController(PurchaseTaxService service) {
        this.service = service;
    }

    @GetMapping
    @PreAuthorize("hasAnyAuthority('PERM_INVOICE_WRITE', 'PERM_ORG_SETTINGS')")
    public List<PurchaseTaxes.InForce> on(@RequestParam(required = false) LocalDate on, Authentication auth) {
        return service.on(service.me(auth), on);
    }

    /** The rules that may be written on a third party (RS3). */
    @GetMapping("/withholdings")
    @PreAuthorize("hasAnyAuthority('PERM_PARTY_MANAGE', 'PERM_ORG_SETTINGS')")
    public List<PurchaseTaxes.InForce> withholdings(Authentication auth) {
        return service.withholdings(service.me(auth));
    }

    @GetMapping("/all")
    @PreAuthorize(SETTINGS)
    public List<PurchaseTaxService.Tax> all(Authentication auth) {
        return service.all(service.me(auth));
    }

    @PostMapping
    @PreAuthorize(SETTINGS)
    public Map<String, UUID> add(@RequestBody PurchaseTaxService.Added body, Authentication auth) {
        return Map.of("id", service.add(service.me(auth), body));
    }

    @PostMapping("/{id}/values")
    @PreAuthorize(SETTINGS)
    public Map<String, UUID> change(@PathVariable UUID id, @RequestBody PurchaseTaxService.Changed body, Authentication auth) {
        return Map.of("id", service.change(service.me(auth), id, body));
    }

    @DeleteMapping("/{id}/values/{value}")
    @PreAuthorize(SETTINGS)
    public ResponseEntity<Void> cancel(@PathVariable UUID id, @PathVariable UUID value, Authentication auth) {
        service.cancel(service.me(auth), id, value);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{id}/stop")
    @PreAuthorize(SETTINGS)
    public ResponseEntity<Void> stop(@PathVariable UUID id, @RequestParam(required = false) LocalDate from, Authentication auth) {
        service.stop(service.me(auth), id, from);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{id}/withheld-on")
    @PreAuthorize(SETTINGS)
    public ResponseEntity<Void> withheldOn(@PathVariable UUID id, @RequestParam boolean yes, Authentication auth) {
        service.withheldOn(service.me(auth), id, yes);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{id}/resume")
    @PreAuthorize(SETTINGS)
    public ResponseEntity<Void> resume(@PathVariable UUID id, Authentication auth) {
        service.resume(service.me(auth), id);
        return ResponseEntity.noContent().build();
    }
}
