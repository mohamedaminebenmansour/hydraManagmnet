package tn.hydra.project.article;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.audit.EventLogService;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.exception.BadRequestException;
import tn.hydra.project.BordereauLineWriter;
import tn.hydra.project.BordereauLineWriter.NewLine;
import tn.hydra.project.BordereauService;
import tn.hydra.project.article.ArticleHandQuery.Version;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * T91 (docs/modules/project/articles-a-la-main.md, D218): one article added, removed, priced or stopped by hand. The active version never changes: HYDRA prepares
 * a draft, and the person activates it. Only the stop acts at once, because it changes no quantity and no price.
 */
@Service
public class ArticleHandService {

    /** versionId null = the chantier has no bordereau yet. reason: FORGOTTEN, AMENDMENT, NEW_PRICE. */
    public record AddRequest(UUID versionId, List<String> section, List<Typed> lines, String reason, boolean provisional) {}

    public record Typed(String articleNo, String designation, String unit, BigDecimal quantity, BigDecimal unitPrice) {}

    public record LineRequest(UUID versionId, UUID lineId) {}

    public record PriceRequest(UUID versionId, UUID lineId, BigDecimal unitPrice, boolean provisional) {}

    /** The version that received the change. prepared: HYDRA has just made this draft. */
    public record Result(UUID versionId, String label, boolean prepared, List<UUID> lineIds) {}

    private record Line(UUID articleId, String name, String unit) {}

    private static final Set<String> REASONS = Set.of("FORGOTTEN", "AMENDMENT", "NEW_PRICE");
    private static final BigDecimal MAX = new BigDecimal("1000000000000");
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final ZoneId TUNIS = ZoneId.of("Africa/Tunis");

    private final JdbcTemplate jdbc;
    private final BordereauService bordereau;
    private final BordereauLineWriter writer;
    private final ArticleHandQuery query;
    private final EventLogService audit;

    public ArticleHandService(JdbcTemplate jdbc, BordereauService bordereau, BordereauLineWriter writer, ArticleHandQuery query, EventLogService audit) {
        this.jdbc = jdbc;
        this.bordereau = bordereau;
        this.writer = writer;
        this.query = query;
        this.audit = audit;
    }

    @Transactional
    public Result add(Authentication auth, UUID project, AddRequest r) {
        UUID org = bordereau.writer(auth, project);
        if (r == null || r.lines() == null || r.lines().isEmpty()) throw new BadRequestException("ARTICLE_EMPTY", "Écrivez au moins un article.");
        if (r.lines().size() > ArticlePaste.MAX) throw new BadRequestException("ARTICLE_TOO_MANY", ArticlePaste.MAX + " articles au plus en une fois. Pour un bordereau entier, importez le fichier Excel.");
        if (r.reason() == null || !REASONS.contains(r.reason())) throw new BadRequestException("ARTICLE_REASON", "Dites pourquoi vous ajoutez cet article.");
        List<String> section = r.section() == null ? List.of() : r.section().stream().filter(s -> s != null && !s.isBlank()).map(String::trim).toList();
        if (section.isEmpty() || section.stream().anyMatch(s -> s.length() > 200)) throw new BadRequestException("ARTICLE_SECTION", "Choisissez la série, ou écrivez le nom de la nouvelle (200 caractères au plus).");
        List<NewLine> lines = new ArrayList<>();
        for (Typed t : r.lines()) lines.add(check(section, t, r.provisional()));
        Target target = target(auth, org, project, r.versionId());
        List<UUID> ids = writer.insert(org, target.version().id(), section, lines, r.provisional(), r.reason());
        audit.log("BORDEREAU_ARTICLES_ADDED", "bordereau_version", target.version().id(), "{\"lines\":" + ids.size() + ",\"reason\":\"" + r.reason() + "\",\"provisional\":" + r.provisional() + "}");
        return new Result(target.version().id(), target.version().label(), target.prepared(), ids);
    }

    /** AM5: never an article that has a history. */
    @Transactional
    public Result remove(Authentication auth, UUID project, LineRequest r) {
        UUID org = bordereau.writer(auth, project);
        if (r == null) throw new BadRequestException("ARTICLE_EMPTY", "Choisissez un article.");
        Line line = line(org, project, r.versionId(), r.lineId());
        ArticleMatchQuery.Uses u = uses(org, line.articleId());
        if (u.used()) {
            throw new BusinessRuleException("ARTICLE_USED", "« " + line.name() + " » est déjà utilisé" + said(u, line.unit()) + " : le retirer effacerait son histoire. Arrêtez-le : tout reste compté, et rien de nouveau ne s'y ajoute.");
        }
        Target target = target(auth, org, project, r.versionId());
        writer.delete(org, target.version().id(), line.articleId());
        audit.log("BORDEREAU_ARTICLE_REMOVED", "bordereau_version", target.version().id(), "{\"article\":\"" + line.articleId() + "\"}");
        return new Result(target.version().id(), target.version().label(), target.prepared(), List.of());
    }

    /** AM4: the price the client signed, or a new provisional one. Bills already issued keep their price (MK11). */
    @Transactional
    public Result price(Authentication auth, UUID project, PriceRequest r) {
        UUID org = bordereau.writer(auth, project);
        if (r == null) throw new BadRequestException("ARTICLE_EMPTY", "Choisissez un article.");
        amount(r.unitPrice(), "Le prix");
        if (r.unitPrice() == null) throw new BadRequestException("ARTICLE_PRICE", "Écrivez le prix unitaire hors taxes.");
        Line line = line(org, project, r.versionId(), r.lineId());
        Target target = target(auth, org, project, r.versionId());
        List<UUID> ids = jdbc.queryForList("update bordereau_line set unit_price = ?, provisional = ? where org_id = ? and version_id = ? and article_id = ? returning id", UUID.class,
                r.unitPrice(), r.provisional(), org, target.version().id(), line.articleId());
        if (ids.isEmpty()) throw new BusinessRuleException("LINE_NOT_FOUND", "« " + line.name() + " » n'est plus dans le brouillon « " + target.version().label() + " » : ouvrez ce brouillon.");
        audit.log("BORDEREAU_ARTICLE_PRICED", "bordereau_line", ids.getFirst(), "{\"unitPrice\":\"" + r.unitPrice().toPlainString() + "\",\"provisional\":" + r.provisional() + "}");
        return new Result(target.version().id(), target.version().label(), target.prepared(), ids);
    }

    /** AM6: at once, in every version. reason null = work goes on again. */
    @Transactional
    public void stop(Authentication auth, UUID project, UUID article, String reason, boolean stop) {
        UUID org = bordereau.writer(auth, project);
        String why = reason == null ? "" : reason.trim();
        if (stop && (why.length() < 3 || why.length() > 300)) throw new BadRequestException("ARTICLE_STOP_REASON", "Dites pourquoi l'article est arrêté (3 à 300 caractères).");
        int n = stop
                ? jdbc.update("update project_article set stopped_at = now(), stopped_by = (select id from app_user where email = ? and org_id = ?), stop_reason = ? where id = ? and org_id = ? and project_id = ?",
                        auth.getName(), org, why, article, org, project)
                : jdbc.update("update project_article set stopped_at = null, stopped_by = null, stop_reason = null where id = ? and org_id = ? and project_id = ?", article, org, project);
        if (n == 0) throw new BadRequestException("ARTICLE_UNKNOWN", "Article inconnu : rechargez la page.");
        audit.log(stop ? "BORDEREAU_ARTICLE_STOPPED" : "BORDEREAU_ARTICLE_RESUMED", "project_article", article, "{}");
    }

    /** AM8: null = no alert. */
    @Transactional
    public void limit(Authentication auth, UUID project, BigDecimal percent) {
        UUID org = bordereau.writer(auth, project);
        if (percent != null && (percent.signum() < 0 || percent.compareTo(new BigDecimal("999")) > 0 || percent.stripTrailingZeros().scale() > 2)) {
            throw new BadRequestException("AMENDMENT_LIMIT", "Le seuil est un pourcentage de 0 à 999, avec deux décimales au plus.");
        }
        jdbc.update("update project set amendment_alert_rate = ? where id = ? and org_id = ?", percent, project, org);
        audit.log("BORDEREAU_LIMIT_CHANGED", "project", project, "{\"percent\":" + (percent == null ? "null" : percent.toPlainString()) + "}");
    }

    // ---- helpers ----

    private record Target(Version version, boolean prepared) {}

    /** AM1: a draft receives the change itself; for the active version, the newest draft after it, or a copy made now. Two people at the same moment share one draft. */
    private Target target(Authentication auth, UUID org, UUID project, UUID versionId) {
        jdbc.queryForObject("select id from project where id = ? and org_id = ? for update", UUID.class, project, org);
        if (versionId == null) {
            if (!query.versions(org, project).isEmpty()) throw new BusinessRuleException("VERSION_NOT_FOUND", "Ce chantier a maintenant un bordereau : rechargez la page.");
            return create(auth, org, project, "Bordereau saisi à la main");
        }
        Version v = query.version(org, project, versionId);
        if ("DRAFT".equals(v.status())) return new Target(v, false);
        if (!"ACTIVE".equals(v.status())) throw new BusinessRuleException("VERSION_ARCHIVED", "Cette version est archivée : elle ne change plus. Ouvrez la version active.");
        Version draft = query.draftOf(org, project, v);
        return draft != null ? new Target(draft, false) : create(auth, org, project, "Modification du " + LocalDate.now(TUNIS).format(DAY));
    }

    private Target create(Authentication auth, UUID org, UUID project, String label) {
        UUID id = bordereau.createVersion(auth, project, new BordereauService.CreateVersionRequest(label, null, null)).id();
        return new Target(query.version(org, project, id), true);
    }

    private static NewLine check(List<String> section, Typed t, boolean provisional) {
        String name = clean(t.designation());
        if (name == null || name.length() > 1000) throw new BadRequestException("ARTICLE_NAME", "Chaque article a un nom (1 000 caractères au plus).");
        String no = clean(t.articleNo()), unit = clean(t.unit());
        if (no != null && no.length() > 40) throw new BadRequestException("ARTICLE_NUMBER", "« " + name + " » : le numéro a 40 caractères au plus.");
        if (unit == null || unit.length() > 40) throw new BadRequestException("ARTICLE_UNIT", "« " + name + " » : écrivez l'unité (ml, m3, u, forfait…).");
        if (t.quantity() == null) throw new BadRequestException("ARTICLE_QUANTITY", "« " + name + " » : écrivez la quantité.");
        if (t.unitPrice() == null && !provisional) throw new BadRequestException("ARTICLE_PRICE", "« " + name + " » : écrivez le prix unitaire, ou choisissez « Prix provisoire ».");
        amount(t.quantity(), "« " + name + " » : la quantité");
        amount(t.unitPrice(), "« " + name + " » : le prix");
        return new NewLine(section, no, name, unit, t.quantity(), t.unitPrice());
    }

    private static void amount(BigDecimal n, String what) {
        if (n != null && (n.signum() < 0 || n.compareTo(MAX) >= 0 || n.stripTrailingZeros().scale() > 3)) {
            throw new BadRequestException("ARTICLE_AMOUNT", what + " est un nombre positif avec trois décimales au plus.");
        }
    }

    private Line line(UUID org, UUID project, UUID version, UUID id) {
        return jdbc.query("""
                select l.article_id, l.designation, coalesce(l.unit, l.unit_raw, '') from bordereau_line l join bordereau_version v on v.id = l.version_id
                 where l.id = ? and l.org_id = ? and l.version_id = ? and v.project_id = ? and l.article_id is not null
                """, (rs, n) -> new Line(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3)), id, org, version, project).stream().findFirst()
                .orElseThrow(() -> new BusinessRuleException("LINE_NOT_FOUND", "Article introuvable : rechargez la page."));
    }

    private ArticleMatchQuery.Uses uses(UUID org, UUID article) {
        return jdbc.queryForObject("select used, billed, laid, expenses, contracts from project_article_use where org_id = ? and article_id = ?",
                (rs, n) -> new ArticleMatchQuery.Uses(rs.getBoolean(1), rs.getBigDecimal(2), rs.getBigDecimal(3), rs.getInt(4), rs.getInt(5)), org, article);
    }

    private static String said(ArticleMatchQuery.Uses u, String unit) {
        List<String> out = new ArrayList<>();
        if (u.billed().signum() != 0) out.add(u.billed().stripTrailingZeros().toPlainString() + " " + unit + " décomptés");
        if (u.laid().signum() != 0) out.add(u.laid().stripTrailingZeros().toPlainString() + " " + unit + " acceptés sur le chantier");
        if (u.expenses() > 0) out.add(u.expenses() + (u.expenses() == 1 ? " dépense" : " dépenses"));
        if (u.contracts() > 0) out.add(u.contracts() + (u.contracts() == 1 ? " contrat de sous-traitance" : " contrats de sous-traitance"));
        return out.isEmpty() ? "" : " (" + String.join(", ", out) + ")";
    }

    private static String clean(String s) { return s == null || s.isBlank() ? null : s.trim().replaceAll("\\s+", " "); }
}
