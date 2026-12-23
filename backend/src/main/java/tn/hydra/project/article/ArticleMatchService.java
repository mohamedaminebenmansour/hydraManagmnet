package tn.hydra.project.article;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.audit.EventLogService;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.exception.BadRequestException;

import java.util.List;
import java.util.UUID;

/**
 * T87 (docs/modules/project/identite-article.md AR4, AR6): the answer of a person. « Le même article »: the line takes the article that already has the
 * history. « Un autre article »: it keeps, or takes, its own. The records of the other modules never move.
 */
@Service
public class ArticleMatchService {

    /** articleId null = « un autre article ». */
    public record Answer(UUID lineId, UUID articleId) {}

    private record Line(UUID articleId, String designation, String unit, String status, boolean elsewhere, boolean used) {}

    private final JdbcTemplate jdbc;
    private final EventLogService audit;

    public ArticleMatchService(JdbcTemplate jdbc, EventLogService audit) {
        this.jdbc = jdbc;
        this.audit = audit;
    }

    /** The caller has checked that the person may change the bordereau. All the answers, or none. */
    @Transactional
    public void answer(UUID org, UUID project, UUID version, List<Answer> answers) {
        if (answers == null || answers.isEmpty()) throw new BadRequestException("ARTICLE_ANSWER_EMPTY", "Choisissez une réponse.");
        // Two people answering at the same moment: the second sees what the first decided.
        if (jdbc.queryForList("select id from bordereau_version where id = ? and org_id = ? and project_id = ? for update", UUID.class, version, org, project).isEmpty()) {
            throw new BusinessRuleException("VERSION_NOT_FOUND", "Version introuvable.");
        }
        int same = 0;
        for (Answer a : answers) {
            Line line = line(org, version, a.lineId());
            if (a.articleId() == null) separate(org, project, a.lineId(), line);
            else if (!a.articleId().equals(line.articleId())) link(org, project, version, a, line);
            if (a.articleId() != null) same++;
        }
        audit.log("BORDEREAU_ARTICLES_ANSWERED", "bordereau_version", version, "{\"same\":" + same + ",\"other\":" + (answers.size() - same) + "}");
    }

    private void link(UUID org, UUID project, UUID version, Answer a, Line line) {
        List<String> unit = jdbc.query("""
                select coalesce(l.unit, l.unit_raw, '') from project_article p join bordereau_line l on l.org_id = p.org_id and l.article_id = p.id
                  join bordereau_version v on v.id = l.version_id
                 where p.id = ? and p.org_id = ? and p.project_id = ? order by v.version_no desc limit 1
                """, (rs, n) -> rs.getString(1), a.articleId(), org, project);
        if (unit.isEmpty()) throw new BadRequestException("ARTICLE_UNKNOWN", "Article inconnu : rechargez la page.");
        if (!ArticleRules.unitsAgree(line.unit(), unit.getFirst())) {
            throw new BusinessRuleException("ARTICLE_UNIT_DIFFERENT", "« " + line.designation() + " » est en " + line.unit() + ", l'ancien article en " + unit.getFirst()
                    + " : leurs quantités ne s'ajoutent pas. Corrigez l'unité, ou gardez deux articles.");
        }
        if (Boolean.TRUE.equals(jdbc.queryForObject("select exists (select 1 from bordereau_line where version_id = ? and article_id = ?)", Boolean.class, version, a.articleId()))) {
            throw new BusinessRuleException("ARTICLE_ALREADY_THERE", "Une autre ligne de cette version est déjà cet article : dites d'abord que c'est un autre article.");
        }
        if (line.used() && !line.elsewhere()) {
            throw new BusinessRuleException("ARTICLE_USED", "« " + line.designation() + " » est déjà utilisé (décompte, chantier, dépense ou sous-traitant) : "
                    + "le relier maintenant couperait son histoire en deux.");
        }
        set(a.lineId(), a.articleId(), "CONFIRMED");
    }

    private void separate(UUID org, UUID project, UUID lineId, Line line) {
        if (!line.elsewhere()) {
            set(lineId, line.articleId(), "SEPARATE");
            return;
        }
        if ("ACTIVE".equals(line.status()) && line.used()) {
            throw new BusinessRuleException("ARTICLE_USED", "« " + line.designation() + " » est déjà utilisé avec son histoire : il ne se sépare plus dans une version active.");
        }
        set(lineId, jdbc.queryForObject("insert into project_article (org_id, project_id) values (?, ?) returning id", UUID.class, org, project), "SEPARATE");
    }

    private void set(UUID lineId, UUID articleId, String how) {
        jdbc.update("update bordereau_line set article_id = ?, article_rule = ? where id = ?", articleId, how, lineId);
    }

    private Line line(UUID org, UUID version, UUID id) {
        Line line = jdbc.query("""
                select l.article_id, l.designation, coalesce(l.unit, l.unit_raw), v.status, u.used,
                       exists (select 1 from bordereau_line x where x.org_id = l.org_id and x.article_id = l.article_id and x.id <> l.id)
                  from bordereau_line l join bordereau_version v on v.id = l.version_id join project_article_use u on u.article_id = l.article_id
                 where l.id = ? and l.org_id = ? and l.version_id = ?
                """, (rs, n) -> new Line(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4), rs.getBoolean(6), rs.getBoolean(5)),
                id, org, version).stream().findFirst().orElseThrow(() -> new BusinessRuleException("LINE_NOT_FOUND", "Ligne introuvable : rechargez la page."));
        if ("ARCHIVED".equals(line.status())) throw new BusinessRuleException("VERSION_ARCHIVED", "Cette version est archivée : elle ne change plus.");
        return line;
    }
}
