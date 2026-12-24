package tn.hydra.purchase.quote;

import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import tn.hydra.purchase.match.MatchAccess;
import tn.hydra.user.AppUser;

import java.util.List;
import java.util.UUID;

/** T135 « À comparer »: what needs a price, and its quotes side by side (docs/modules/purchase/devis.md). HTTP only. */
@RestController
@RequestMapping("/api/price-requests")
public class PriceRequestController {

    private static final String READ = "hasAuthority('PERM_PURCHASE_READ')";
    private static final String WRITE = "hasAuthority('PERM_PURCHASE_WRITE')";

    public record Version(Integer version) {}

    private final MatchAccess access;
    private final PriceRequestQuery query;
    private final PriceRequestService service;

    public PriceRequestController(MatchAccess access, PriceRequestQuery query, PriceRequestService service) {
        this.access = access;
        this.query = query;
        this.service = service;
    }

    @GetMapping
    @PreAuthorize(READ)
    public PriceRequestQuery.Page list(@RequestParam(required = false) List<UUID> projectId, @RequestParam(required = false) List<String> status, @RequestParam(required = false) String q,
                                       @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "50") int size, Authentication auth) {
        return query.page(access.me(auth), new PriceRequestQuery.Filter(projectId, status, q), page, size);
    }

    @GetMapping("/export")
    @PreAuthorize(READ)
    public ResponseEntity<byte[]> export(@RequestParam(required = false) List<UUID> projectId, @RequestParam(required = false) List<String> status, @RequestParam(required = false) String q, Authentication auth) {
        return QuoteController.sheet("besoins.xlsx", query.export(access.me(auth), new PriceRequestQuery.Filter(projectId, status, q)));
    }

    @GetMapping("/{id}")
    @PreAuthorize(READ)
    public PriceRequestQuery.Compared one(@PathVariable UUID id, Authentication auth) { return query.compare(access.me(auth), id); }

    @GetMapping("/{id}/export")
    @PreAuthorize(READ)
    public ResponseEntity<byte[]> exportOne(@PathVariable UUID id, Authentication auth) { return QuoteController.sheet("comparaison.xlsx", query.exportComparison(access.me(auth), id)); }

    @PostMapping
    @PreAuthorize(WRITE)
    public PriceRequestQuery.Compared create(@RequestBody PriceRequestService.Need body, Authentication auth) {
        AppUser me = access.me(auth);
        return query.compare(me, service.create(me, body));
    }

    @PutMapping("/{id}")
    @PreAuthorize(WRITE)
    public PriceRequestQuery.Compared save(@PathVariable UUID id, @RequestBody PriceRequestService.Need body, Authentication auth) {
        service.save(access.me(auth), id, body);
        return one(id, auth);
    }

    @PostMapping("/{id}/cancel")
    @PreAuthorize(WRITE)
    public PriceRequestQuery.Compared cancel(@PathVariable UUID id, @RequestBody Version body, Authentication auth) {
        service.cancel(access.me(auth), id, body.version());
        return one(id, auth);
    }
}
