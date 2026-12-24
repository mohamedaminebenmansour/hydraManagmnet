package tn.hydra.project.article;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tn.hydra.audit.EventLogService;
import tn.hydra.exception.BadRequestException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.field.WorkPictures;
import tn.hydra.project.BordereauService;

import java.util.UUID;

/** T140 (docs/modules/field/images-telephone.md, IM3): GET, PUT /api/projects/{id}/articles/{articleId}/picture, how the phone shows one article. */
@RestController
@RequestMapping("/api/projects/{projectId}/articles/{articleId}/picture")
public class ArticlePicture {

    /** chosen: by the company, null = the rule decides; byRule: what the words of the name give. */
    public record Shown(String chosen, String byRule) {}

    public record Choice(String picture) {}

    private final Store store;

    public ArticlePicture(Store store) { this.store = store; }

    @GetMapping
    @PreAuthorize("hasAuthority('PERM_PROJECT_READ')")
    public Shown read(@PathVariable UUID projectId, @PathVariable UUID articleId, Authentication auth) { return store.read(auth, projectId, articleId); }

    @PutMapping
    @PreAuthorize("hasAuthority('PERM_PROJECT_WRITE')")
    public Shown choose(@PathVariable UUID projectId, @PathVariable UUID articleId, @RequestBody Choice body, Authentication auth) {
        return store.choose(auth, projectId, articleId, body.picture());
    }

    @Service
    static class Store {

        private final JdbcTemplate jdbc;
        private final BordereauService bordereau;
        private final EventLogService audit;

        Store(JdbcTemplate jdbc, BordereauService bordereau, EventLogService audit) {
            this.jdbc = jdbc;
            this.bordereau = bordereau;
            this.audit = audit;
        }

        @Transactional(readOnly = true)
        Shown read(Authentication auth, UUID project, UUID article) { return shown(bordereau.reader(auth, project), project, article); }

        @Transactional
        Shown choose(Authentication auth, UUID project, UUID article, String picture) {
            UUID org = bordereau.writer(auth, project);
            if (picture != null && !WorkPictures.WORKS.contains(picture)) throw new BadRequestException("PICTURE_UNKNOWN", "Choisissez une image de la liste.");
            jdbc.update("update project_article set picture = ? where id = ? and org_id = ? and project_id = ?", picture, article, org, project);
            Shown now = shown(org, project, article);
            audit.log("ARTICLE_PICTURE_CHOSEN", "project_article", article, "{}");
            return now;
        }

        /** The same words as the list of the phone (MobileStart): the active bordereau. */
        private Shown shown(UUID org, UUID project, UUID article) {
            return jdbc.query("""
                    select a.picture, min(b.article_label), min(b.lot) from project_article a
                      left join bordereau_article b on b.org_id = a.org_id and b.project_id = a.project_id and b.article_key = a.id::text
                     where a.id = ? and a.org_id = ? and a.project_id = ? group by a.id
                    """, (rs, i) -> new Shown(rs.getString(1), WorkPictures.work(rs.getString(2), rs.getString(3))), article, org, project)
                    .stream().findFirst().orElseThrow(() -> new ResourceNotFoundException("ARTICLE_NOT_FOUND", "Article introuvable sur ce chantier."));
        }
    }
}
