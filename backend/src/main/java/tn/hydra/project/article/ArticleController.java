package tn.hydra.project.article;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tn.hydra.project.BordereauService;
import tn.hydra.project.ClientPrices;
import tn.hydra.project.article.ArticleMatchQuery.Choice;
import tn.hydra.project.article.ArticleMatchQuery.Match;

import java.util.List;
import java.util.UUID;

/**
 * T87: the identity of the articles of a chantier.
 *   GET /api/projects/{id}/bordereau/articles                         the articles of the active bordereau, to choose one
 *   GET /api/projects/{id}/bordereau/versions/{v}/articles            what is new, what is gone, what HYDRA proposes
 *   PUT /api/projects/{id}/bordereau/versions/{v}/articles            the answers of the person, then the same page again
 */
@RestController
@RequestMapping("/api/projects/{projectId}/bordereau")
public class ArticleController {

    private final BordereauService bordereau;
    private final ArticleMatchQuery query;
    private final ArticleMatchService service;

    public ArticleController(BordereauService bordereau, ArticleMatchQuery query, ArticleMatchService service) {
        this.bordereau = bordereau;
        this.query = query;
        this.service = service;
    }

    @GetMapping("/articles")
    @PreAuthorize("hasAuthority('PERM_PROJECT_READ')")
    public List<Choice> choices(@PathVariable UUID projectId, Authentication auth) {
        return query.choices(bordereau.reader(auth, projectId), projectId);
    }

    @GetMapping("/versions/{versionId}/articles")
    @PreAuthorize("hasAuthority('PERM_PROJECT_READ')")
    public Match match(@PathVariable UUID projectId, @PathVariable UUID versionId, Authentication auth) {
        Match match = query.match(bordereau.reader(auth, projectId), projectId, versionId);
        return ClientPrices.seen(auth) ? match : match.withoutPrices();
    }

    @PutMapping("/versions/{versionId}/articles")
    @PreAuthorize("hasAuthority('PERM_PROJECT_WRITE')")
    public Match answer(@PathVariable UUID projectId, @PathVariable UUID versionId, @RequestBody List<ArticleMatchService.Answer> answers, Authentication auth) {
        UUID org = bordereau.writer(auth, projectId);
        service.answer(org, projectId, versionId, answers);
        return query.match(org, projectId, versionId);
    }
}
