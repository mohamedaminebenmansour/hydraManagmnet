package tn.hydra.market;

import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;
import java.util.UUID;

/** T65 (docs/modules/market/argent-attendu.md §5): the client money still to come: dates, retention, cautions. HTTP only. */
@RestController
@RequestMapping("/api/markets")
public class MarketComingController {

    private static final String SAY = "hasAuthority('PERM_MARKET_READ') and hasAnyAuthority('PERM_MARKET_WRITE', 'PERM_CASH_DRAFT')";
    private static final String MARK = "hasAuthority('PERM_MARKET_READ') and hasAnyAuthority('PERM_MARKET_ISSUE', 'PERM_CASH_DRAFT')";

    private final MarketAccess access;
    private final MarketComing coming;
    private final MarketComingService service;

    public MarketComingController(MarketAccess access, MarketComing coming, MarketComingService service) {
        this.access = access;
        this.coming = coming;
        this.service = service;
    }

    @GetMapping("/{id}/coming")
    @PreAuthorize("hasAuthority('PERM_MARKET_READ')")
    public MarketComing.Coming read(@PathVariable UUID id, Authentication auth) {
        return coming.read(access.me(auth), id);
    }

    @PutMapping("/{id}/expected")
    @PreAuthorize(SAY)
    public ResponseEntity<Void> expect(@PathVariable UUID id, @RequestBody MarketComingService.ExpectedRequest body, Authentication auth) {
        service.expect(access.me(auth), id, body);
        return ResponseEntity.noContent().build();
    }

    @PutMapping("/{id}/retention")
    @PreAuthorize(SAY)
    public ResponseEntity<Void> retention(@PathVariable UUID id, @RequestBody MarketComingService.RetentionRequest body, Authentication auth) {
        service.retention(access.me(auth), id, body);
        return ResponseEntity.noContent().build();
    }

    @PutMapping("/{id}/receipts/{movement}/retention")
    @PreAuthorize(MARK)
    public ResponseEntity<Void> mark(@PathVariable UUID id, @PathVariable UUID movement, @RequestBody MarketComingService.MarkRequest body, Authentication auth) {
        service.mark(access.me(auth), id, movement, body.yes());
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{id}/cautions")
    @PreAuthorize(SAY)
    public Map<String, UUID> addCaution(@PathVariable UUID id, @RequestBody MarketComingService.CautionRequest body, Authentication auth) {
        return Map.of("id", service.addCaution(access.me(auth), id, body));
    }

    @PutMapping("/cautions/{cid}")
    @PreAuthorize(SAY)
    public ResponseEntity<Void> changeCaution(@PathVariable UUID cid, @RequestBody MarketComingService.CautionRequest body, Authentication auth) {
        service.changeCaution(access.me(auth), cid, body);
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/cautions/{cid}")
    @PreAuthorize(SAY)
    public ResponseEntity<Void> removeCaution(@PathVariable UUID cid, @RequestParam int version, Authentication auth) {
        service.removeCaution(access.me(auth), cid, version);
        return ResponseEntity.noContent().build();
    }
}
