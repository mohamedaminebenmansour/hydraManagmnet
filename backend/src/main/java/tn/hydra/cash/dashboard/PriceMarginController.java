package tn.hydra.cash.dashboard;

import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import tn.hydra.market.MarketAccess;
import tn.hydra.user.AppUser;

import java.util.UUID;

/** T39: GET /api/projects/{id}/margin(/export), the margin price by price. MARKET_READ and COST_READ on this chantier (PX6). */
@RestController
@RequestMapping("/api/projects/{projectId}/margin")
@PreAuthorize("hasAuthority('PERM_MARKET_READ') and hasAuthority('PERM_COST_READ')")
public class PriceMarginController {

    private final MarketAccess people;
    private final PriceMargin margin;

    public PriceMarginController(MarketAccess people, PriceMargin margin) {
        this.people = people;
        this.margin = margin;
    }

    @GetMapping
    public PriceMargin.Page page(@PathVariable UUID projectId, @RequestParam(required = false) String status, @RequestParam(required = false) String lot, @RequestParam(required = false) String q,
                                 @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "50") int size, Authentication auth) {
        return margin.page(auth, me(auth, projectId), new PriceMargin.Filter(projectId, status, lot, q), page, size);
    }

    @GetMapping("/export")
    public ResponseEntity<byte[]> export(@PathVariable UUID projectId, @RequestParam(required = false) String status, @RequestParam(required = false) String lot, @RequestParam(required = false) String q,
                                         Authentication auth) {
        return ResponseEntity.ok().header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename("marge-par-prix.xlsx").build().toString())
                .contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .body(margin.export(auth, me(auth, projectId), new PriceMargin.Filter(projectId, status, lot, q)));
    }

    private AppUser me(Authentication auth, UUID projectId) {
        AppUser me = people.me(auth);
        margin.require(me, projectId);
        return me;
    }
}
