package tn.hydra.project.article;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tn.hydra.project.BordereauService;
import tn.hydra.project.ClientPrices;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/**
 * T91: the articles changed by hand.
 *   GET  /api/projects/{id}/bordereau/versions/{v}/hand          series, marks of the lines, change of the market
 *   POST /api/projects/{id}/bordereau/hand/read                  lines pasted from Excel, read but not saved
 *   POST /api/projects/{id}/bordereau/hand/add | remove | price  the change goes in a draft, which the answer names
 *   POST /api/projects/{id}/bordereau/articles/{a}/stop | resume
 *   PUT  /api/projects/{id}/bordereau/limit                      from which change an avenant is needed
 */
@RestController
@RequestMapping("/api/projects/{projectId}/bordereau")
public class ArticleHandController {

    public record Text(String text) {}

    public record Reason(String reason) {}

    public record Limit(BigDecimal percent) {}

    private final BordereauService bordereau;
    private final ArticleHandQuery query;
    private final ArticleHandService service;

    public ArticleHandController(BordereauService bordereau, ArticleHandQuery query, ArticleHandService service) {
        this.bordereau = bordereau;
        this.query = query;
        this.service = service;
    }

    @GetMapping("/versions/{versionId}/hand")
    @PreAuthorize("hasAuthority('PERM_PROJECT_READ')")
    public ArticleHandQuery.Page page(@PathVariable UUID projectId, @PathVariable UUID versionId, Authentication auth) {
        ArticleHandQuery.Page page = query.page(bordereau.reader(auth, projectId), projectId, versionId);
        return ClientPrices.seen(auth) ? page : page.withoutAmounts();
    }

    @PostMapping("/hand/read")
    @PreAuthorize("hasAuthority('PERM_PROJECT_WRITE')")
    public List<ArticlePaste.Row> read(@PathVariable UUID projectId, @RequestBody Text body, Authentication auth) {
        bordereau.writer(auth, projectId);
        return ArticlePaste.read(body.text());
    }

    @PostMapping("/hand/add")
    @PreAuthorize("hasAuthority('PERM_PROJECT_WRITE')")
    public ArticleHandService.Result add(@PathVariable UUID projectId, @RequestBody ArticleHandService.AddRequest body, Authentication auth) {
        return service.add(auth, projectId, body);
    }

    @PostMapping("/hand/remove")
    @PreAuthorize("hasAuthority('PERM_PROJECT_WRITE')")
    public ArticleHandService.Result remove(@PathVariable UUID projectId, @RequestBody ArticleHandService.LineRequest body, Authentication auth) {
        return service.remove(auth, projectId, body);
    }

    @PostMapping("/hand/price")
    @PreAuthorize("hasAuthority('PERM_PROJECT_WRITE')")
    public ArticleHandService.Result price(@PathVariable UUID projectId, @RequestBody ArticleHandService.PriceRequest body, Authentication auth) {
        return service.price(auth, projectId, body);
    }

    @PostMapping("/articles/{articleId}/stop")
    @PreAuthorize("hasAuthority('PERM_PROJECT_WRITE')")
    public void stop(@PathVariable UUID projectId, @PathVariable UUID articleId, @RequestBody Reason body, Authentication auth) {
        service.stop(auth, projectId, articleId, body.reason(), true);
    }

    @PostMapping("/articles/{articleId}/resume")
    @PreAuthorize("hasAuthority('PERM_PROJECT_WRITE')")
    public void resume(@PathVariable UUID projectId, @PathVariable UUID articleId, Authentication auth) {
        service.stop(auth, projectId, articleId, null, false);
    }

    @PutMapping("/limit")
    @PreAuthorize("hasAuthority('PERM_PROJECT_WRITE')")
    public void limit(@PathVariable UUID projectId, @RequestBody Limit body, Authentication auth) {
        service.limit(auth, projectId, body.percent());
    }
}
