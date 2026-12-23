package tn.hydra.project.article;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.project.article.ArticleRules.Item;
import tn.hydra.project.article.ArticleRules.Proposal;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * T87 (docs/modules/project/identite-article.md AR3–AR6): the articles of one version of the bordereau against the others of the chantier: the lines that
 * brought a new article, the articles that are no longer there, and what HYDRA proposes. Read again each time, nothing is stored.
 */
@Service
public class ArticleMatchQuery {

    /** What is already recorded on an article: quantity billed to the client, quantity accepted on site, expenses, subcontracts. */
    public record Uses(boolean used, BigDecimal billed, BigDecimal laid, int expenses, int contracts) {}

    /**
     * A line whose article is new in this version, or that a person has answered. state: TO_CONFIRM (a proposal waits), NEW (nothing looks like it),
     * SEPARATE (« un autre article »), LINKED (« le même article »). was: the name of the linked article before.
     */
    public record NewLine(UUID lineId, UUID articleId, String section, String articleNo, String designation, String unit, BigDecimal quantity,
                          BigDecimal unitPrice, String state, String rule, boolean sure, List<UUID> proposed, String was) {}

    /** An article of the chantier that is not in this version. */
    public record Missing(UUID articleId, String section, String articleNo, String designation, String unit, BigDecimal quantity, BigDecimal unitPrice, Uses uses) {}

    /** toConfirm: the proposals without an answer; blocking: those about an article already used, which stop the activation (AR5). */
    public record Match(UUID versionId, String status, List<NewLine> lines, List<Missing> missing, int toConfirm, int blocking) {

        /** The same articles for a person who does not see the prices of the client. */
        Match withoutPrices() {
            return new Match(versionId, status,
                    lines.stream().map(l -> new NewLine(l.lineId, l.articleId, l.section, l.articleNo, l.designation, l.unit, l.quantity, null, l.state, l.rule, l.sure,
                            l.proposed, l.was)).toList(),
                    missing.stream().map(m -> new Missing(m.articleId, m.section, m.articleNo, m.designation, m.unit, m.quantity, null, m.uses)).toList(), toConfirm, blocking);
        }
    }

    /** An article of the active bordereau, for a list to choose from. */
    public record Choice(UUID id, String lot, String articleNo, String designation, String unit, BigDecimal quantity) {}

    /** elsewhere: the article is also in a version that was activated (another draft proves nothing); was: its name there. */
    private record Row(Item item, UUID articleId, String how, boolean elsewhere, String was) {}

    private final JdbcTemplate jdbc;

    public ArticleMatchQuery(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** The caller has checked that the person sees the chantier. */
    @Transactional(readOnly = true)
    public Match match(UUID org, UUID project, UUID version) {
        String status = jdbc.queryForList("select status from bordereau_version where id = ? and org_id = ? and project_id = ?", String.class, version, org, project)
                .stream().findFirst().orElseThrow(() -> new BusinessRuleException("VERSION_NOT_FOUND", "Version introuvable."));
        List<Row> rows = jdbc.query("""
                select l.id, array_to_string(l.section_path, ' / '), l.article_no, l.designation, coalesce(l.unit, l.unit_raw), l.quantity, l.unit_price,
                       l.article_id, l.article_rule, o.name is not null, o.name
                  from bordereau_line l
                  left join lateral (select concat_ws(' — ', nullif(trim(x.article_no), ''), x.designation) as name
                                       from bordereau_line x join bordereau_version v on v.id = x.version_id and v.status <> 'DRAFT'
                                      where x.org_id = l.org_id and x.article_id = l.article_id and x.version_id <> l.version_id
                                      order by v.version_no desc limit 1) o on true
                 where l.org_id = ? and l.version_id = ? and l.article_id is not null order by l.sort_order, l.id
                """, (rs, n) -> new Row(ITEM.mapRow(rs, n), rs.getObject(8, UUID.class), rs.getString(9), rs.getBoolean(10), rs.getString(11)), org, version);
        List<Missing> missing = missing(org, project, version);
        List<Item> open = rows.stream().filter(r -> !"SEPARATE".equals(r.how()) && !r.elsewhere()).map(Row::item).toList();
        Map<UUID, Proposal> proposals = ArticleRules.propose(open, missing.stream().map(ArticleMatchQuery::item).toList());
        Set<UUID> used = new HashSet<>(missing.stream().filter(m -> m.uses().used()).map(Missing::articleId).toList());

        List<NewLine> lines = new ArrayList<>();
        int blocking = 0;
        for (Row r : rows) {
            Item i = r.item();
            boolean linked = "CONFIRMED".equals(r.how()) && r.elsewhere();
            if (!linked && r.elsewhere()) continue;              // the same article as in another version: nothing to say
            Proposal p = proposals.get(i.id());
            if (p != null && p.articles().stream().anyMatch(used::contains)) blocking++;
            String state = linked ? "LINKED" : p != null ? "TO_CONFIRM" : "SEPARATE".equals(r.how()) ? "SEPARATE" : "NEW";
            lines.add(new NewLine(i.id(), r.articleId(), i.section(), i.articleNo(), i.designation(), i.unit(), i.quantity(), i.unitPrice(), state,
                    p == null ? null : p.rule().text, p != null && p.rule().sure && p.articles().size() == 1, p == null ? List.of() : p.articles(),
                    linked ? r.was() : null));
        }
        return new Match(version, status, lines, missing, proposals.size(), blocking);
    }

    /** The articles of the active version that this one no longer has, and every other article already used; each with its last line. */
    private List<Missing> missing(UUID org, UUID project, UUID version) {
        return jdbc.query("""
                select a.id, array_to_string(l.section_path, ' / '), l.article_no, l.designation, coalesce(l.unit, l.unit_raw), l.quantity, l.unit_price,
                       u.used, u.billed, u.laid, u.expenses, u.contracts
                  from project_article a join project_article_use u on u.article_id = a.id
                  join lateral (select x.*, v.status, v.version_no from bordereau_line x join bordereau_version v on v.id = x.version_id
                                 where x.org_id = a.org_id and x.article_id = a.id order by v.status = 'ACTIVE' desc, v.version_no desc limit 1) l on true
                 where a.org_id = ? and a.project_id = ? and (l.status = 'ACTIVE' or u.used)
                   and not exists (select 1 from bordereau_line x where x.version_id = ? and x.article_id = a.id)
                 order by l.version_no desc, l.sort_order
                """, (rs, n) -> {
            Item i = ITEM.mapRow(rs, n);
            return new Missing(i.id(), i.section(), i.articleNo(), i.designation(), i.unit(), i.quantity(), i.unitPrice(),
                    new Uses(rs.getBoolean(8), rs.getBigDecimal(9), rs.getBigDecimal(10), rs.getInt(11), rs.getInt(12)));
        }, org, project, version);
    }

    /** AR5: a version is not activated while the history of an article may be lost without anybody saying so. */
    public void requireAnswered(UUID org, UUID project, UUID version) {
        int waiting = match(org, project, version).blocking();
        if (waiting > 0) {
            throw new BusinessRuleException("ARTICLES_TO_CONFIRM", (waiting == 1 ? "1 article ressemble" : waiting + " articles ressemblent")
                    + " à un article déjà utilisé (décompte, chantier, dépense ou sous-traitant). Dites si c'est le même, dans « Articles à confirmer », puis activez.");
        }
    }

    /** AM7 (T91): the quantity of the market does not go below what the client was already billed. */
    public void requireAboveBilled(UUID org, UUID line, BigDecimal quantity) {
        if (quantity == null) return;
        List<String> below = jdbc.query("""
                select u.billed, l.designation, coalesce(l.unit, l.unit_raw, '') from bordereau_line l join project_article_use u on u.article_id = l.article_id
                 where l.id = ? and l.org_id = ? and u.billed > ? and ? < coalesce(l.quantity, 0)
                """, (rs, n) -> "« " + rs.getString(2) + " » : " + rs.getBigDecimal(1).stripTrailingZeros().toPlainString() + " " + rs.getString(3), line, org, quantity, quantity);
        if (!below.isEmpty()) {
            throw new BusinessRuleException("QUANTITY_BELOW_BILLED", below.getFirst()
                    + " sont déjà décomptés au client. La quantité ne descend pas en dessous : corrigez d'abord le décompte.");
        }
    }

    /** The articles to choose from; a stopped one is no longer offered (AM6). */
    @Transactional(readOnly = true)
    public List<Choice> choices(UUID org, UUID project) {
        return jdbc.query("""
                select b.article_key::uuid, b.lot, l.article_no, l.designation, coalesce(l.unit, l.unit_raw), l.quantity
                  from bordereau_article b join bordereau_line l on l.org_id = b.org_id and l.article_id = b.article_key::uuid
                  join bordereau_version v on v.id = l.version_id and v.status = 'ACTIVE'
                 where b.org_id = ? and b.project_id = ? and not b.stopped order by b.sort_order
                """, (rs, n) -> new Choice(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5), rs.getBigDecimal(6)),
                org, project);
    }

    private static final RowMapper<Item> ITEM = (rs, n) -> new Item(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4),
            rs.getString(5), rs.getBigDecimal(6), rs.getBigDecimal(7));

    private static Item item(Missing m) {
        return new Item(m.articleId(), m.section(), m.articleNo(), m.designation(), m.unit(), m.quantity(), m.unitPrice());
    }
}
