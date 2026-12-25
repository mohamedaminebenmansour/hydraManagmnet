package tn.hydra.article;

import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import tn.hydra.market.MarketAccess;
import tn.hydra.project.BordereauService;
import tn.hydra.project.ClientPrices;
import tn.hydra.user.AppUser;

import java.util.UUID;

/** T158: GET /api/projects/{id}/quantities, the three quantities of the chantier beside its bordereau. Each column needs the right of its own page (TQ2). */
@RestController
@RequestMapping("/api/projects/{projectId}/quantities")
@PreAuthorize("hasAuthority('PERM_PROJECT_READ')")
public class QuantitiesController {

    private final BordereauService bordereau;
    private final MarketAccess people;
    private final QuantitiesQuery query;

    public QuantitiesController(BordereauService bordereau, MarketAccess people, QuantitiesQuery query) {
        this.bordereau = bordereau;
        this.people = people;
        this.query = query;
    }

    @GetMapping
    public QuantitiesQuery.Page page(@PathVariable UUID projectId, @RequestParam(required = false) UUID articleId, Authentication auth) {
        AppUser me = people.me(auth);
        return query.page(me, projectId, articleId, sight(me, projectId, auth));
    }

    @GetMapping("/export")
    public ResponseEntity<byte[]> export(@PathVariable UUID projectId, Authentication auth) {
        AppUser me = people.me(auth);
        return ResponseEntity.ok().header("Content-Disposition", "attachment; filename=\"quantites.xlsx\"")
                .contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")).body(query.export(me, projectId, sight(me, projectId, auth)));
    }

    private QuantitiesQuery.Sight sight(AppUser me, UUID projectId, Authentication auth) {
        bordereau.reader(auth, projectId);
        boolean contracts = may(me, projectId, "SUBCONTRACT_READ"), market = may(me, projectId, "MARKET_READ");
        boolean work = contracts || may(me, projectId, "SITE_DAY_READ") || may(me, projectId, "COST_READ");
        if (!work && !market) throw new AccessDeniedException("QUANTITIES");
        return new QuantitiesQuery.Sight(ClientPrices.seen(auth), work, contracts, market);
    }

    private boolean may(AppUser me, UUID projectId, String right) { return people.has(me, right) && people.sees(me, projectId, right); }
}
