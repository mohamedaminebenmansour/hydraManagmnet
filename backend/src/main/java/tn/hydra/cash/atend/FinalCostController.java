package tn.hydra.cash.atend;

import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tn.hydra.market.MarketAccess;

import java.util.UUID;

/** T413: the cost of a chantier at its end, in four parts (docs/modules/cost/cout-a-la-fin.md, QP9). */
@RestController
@RequestMapping("/api/projects/{projectId}/final-cost")
@PreAuthorize("hasAuthority('PERM_COST_READ') and hasAuthority('PERM_MARKET_READ') and hasAuthority('PERM_CLIENT_PRICE_READ')")
public class FinalCostController {

    private final MarketAccess people;
    private final FinalCost cost;

    public FinalCostController(MarketAccess people, FinalCost cost) {
        this.people = people;
        this.cost = cost;
    }

    @GetMapping
    public FinalCost.Page page(@PathVariable UUID projectId, Authentication auth) { return cost.page(auth, people.me(auth), projectId); }

    @GetMapping("/export")
    public ResponseEntity<byte[]> export(@PathVariable UUID projectId, Authentication auth) {
        return ResponseEntity.ok().header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename("cout-a-la-fin.xlsx").build().toString())
                .contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")).body(cost.export(auth, people.me(auth), projectId));
    }

    @PostMapping("/word")
    @PreAuthorize("hasAuthority('PERM_COST_READ') and hasAuthority('PERM_MARKET_READ') and hasAuthority('PERM_CLIENT_PRICE_READ') and hasAuthority('PERM_COST_ASSIGN')")
    public FinalCost.Page say(@PathVariable UUID projectId, @RequestBody FinalCost.Word word, Authentication auth) { return cost.say(auth, people.me(auth), projectId, word); }
}
