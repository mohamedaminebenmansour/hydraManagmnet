package tn.hydra.article;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tn.hydra.market.MarketAccess;
import tn.hydra.project.BordereauService;
import tn.hydra.project.ClientPrices;
import tn.hydra.user.AppUser;

import java.util.UUID;

/** T115: GET /api/projects/{id}/articles/{articleId}, the page of one article. Each part needs the right of its own page. */
@RestController
@RequestMapping("/api/projects/{projectId}/articles")
public class ArticlePageController {

    private final BordereauService bordereau;
    private final MarketAccess people;
    private final ArticlePageQuery query;
    private final PriceElsewhere elsewhere;

    public ArticlePageController(BordereauService bordereau, MarketAccess people, ArticlePageQuery query, PriceElsewhere elsewhere) {
        this.elsewhere = elsewhere;
        this.bordereau = bordereau;
        this.people = people;
        this.query = query;
    }

    @GetMapping("/{articleId}")
    @PreAuthorize("hasAuthority('PERM_PROJECT_READ')")
    public ArticlePageQuery.Page page(@PathVariable UUID projectId, @PathVariable UUID articleId, Authentication auth) {
        bordereau.reader(auth, projectId);
        AppUser me = people.me(auth);
        boolean contracts = may(me, projectId, "SUBCONTRACT_READ"), hours = may(me, projectId, "SITE_DAY_READ");
        return query.page(me, projectId, articleId, new ArticlePageQuery.Sight(ClientPrices.seen(auth), may(me, projectId, "MARKET_READ"), may(me, projectId, "COST_READ"),
                contracts, may(me, projectId, "STOCK_VIEW") || may(me, projectId, "PURCHASE_READ"), contracts || hours, hours));
    }

    /** T240 « Ce prix ailleurs ». */
    @GetMapping("/{articleId}/prices-elsewhere")
    @PreAuthorize("hasAuthority('PERM_PROJECT_READ')")
    public PriceElsewhere.Page elsewhere(@PathVariable UUID projectId, @PathVariable UUID articleId, Authentication auth) { return elsewhere.read(auth, projectId, articleId); }

    /** Holds the right, and sees this chantier with it. */
    private boolean may(AppUser me, UUID projectId, String right) {
        return people.has(me, right) && people.sees(me, projectId, right);
    }
}
