package tn.hydra.tax;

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

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * T85 (docs/modules/platform/taux-dates.md §5). HTTP only.
 *   GET    /api/tax-rates                         the rates in force and every rate recorded
 *   GET    /api/tax-rates/current                 the rates a new market or contract starts with
 *   GET    /api/tax-rates/targets?kind=&from=&rate=  the running markets and contracts it would touch
 *   POST   /api/tax-rates                         record it, for the ones ticked
 *   DELETE /api/tax-rates/{id}                    cancel it, while no paper used it
 */
@RestController
@RequestMapping("/api/tax-rates")
public class TaxRateController {

    private static final String SETTINGS = "hasAuthority('PERM_ORG_SETTINGS')";

    private final TaxRateService service;

    public TaxRateController(TaxRateService service) {
        this.service = service;
    }

    @GetMapping
    @PreAuthorize(SETTINGS)
    public TaxRateService.Page page(Authentication auth) {
        return service.page(service.me(auth));
    }

    @GetMapping("/current")
    @PreAuthorize("hasAnyAuthority('PERM_MARKET_WRITE', 'PERM_SUBCONTRACT_WRITE', 'PERM_ORG_SETTINGS')")
    public List<TaxRateService.Now> current(Authentication auth) {
        return service.current(service.me(auth));
    }

    @GetMapping("/targets")
    @PreAuthorize(SETTINGS)
    public List<TaxRateService.Target> targets(@RequestParam TaxRates.Kind kind, @RequestParam LocalDate from, @RequestParam(required = false) BigDecimal rate, Authentication auth) {
        return service.targets(service.me(auth), kind, from, rate);
    }

    @PostMapping
    @PreAuthorize(SETTINGS)
    public Map<String, UUID> save(@RequestBody TaxRateService.Request body, Authentication auth) {
        return Map.of("id", service.save(service.me(auth), body));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize(SETTINGS)
    public ResponseEntity<Void> cancel(@PathVariable UUID id, Authentication auth) {
        service.cancel(service.me(auth), id);
        return ResponseEntity.noContent().build();
    }
}
