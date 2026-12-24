package tn.hydra.article;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.cost.CostQuery;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.market.MarketQuery;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Date;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * T115 (docs/modules/project/page-article.md PA1 to PA9): everything HYDRA knows of one article of a chantier, on one page: planned, laid, billed, spent,
 * hours, material. It only reads what the other pages wrote, so each figure is the one of its own page. A part this person may not see is null.
 */
@Service
public class ArticlePageQuery {

    /** What this person may see. work: what was done and by whom; hours: who worked how long (DP-23: never for somebody from outside). */
    public record Sight(boolean prices, boolean market, boolean cost, boolean contracts, boolean material, boolean work, boolean hours) {}

    public record Head(UUID projectId, String projectName, UUID articleId, String articleNo, String designation, String unit, String lot, BigDecimal quantity,
                       BigDecimal unitPrice, BigDecimal amount, boolean provisional, LocalDate stoppedOn, boolean inBordereau) {}

    public record Team(String name, BigDecimal quantity) {}

    /** waiting: said on site, not checked yet. teams: who did it; name null = our own team, or nobody said. */
    public record Laid(BigDecimal quantity, BigDecimal waiting, LocalDate first, LocalDate last, int days, List<Team> teams) {}

    public record Nature(String nature, String label, BigDecimal committed, BigDecimal cost, BigDecimal paid) {}

    public record Doc(String kind, String kindLabel, UUID id, String reference, LocalDate date, String party, String nature, BigDecimal percent, BigDecimal committed,
                      BigDecimal cost, BigDecimal paid) {}

    /** perUnit: the cost of one unit laid, null when nothing is laid. */
    public record Cost(BigDecimal committed, BigDecimal cost, BigDecimal paid, BigDecimal perUnit, List<Nature> natures, List<Doc> documents) {}

    /** amount: hours × the cost of an hour, null when it is not known or not to be seen.
     *  team: the subcontractor whose people or machine it was, null = ours. Their hour has no cost here: it is paid by the contract (FJ14). */
    public record Work(String kind, String name, BigDecimal hours, BigDecimal amount, String team, BigDecimal fuel) {}

    /** perUnit: hours of people for one unit laid, everybody's. teamHours: those of subcontractors, inside peopleHours. withoutCost: our names whose hour has no cost yet. */
    public record Time(BigDecimal peopleHours, BigDecimal machineHours, BigDecimal perUnit, int days, BigDecimal amount, long withoutCost, List<Work> works,
                       BigDecimal teamHours, BigDecimal fuel) {}

    public record Contract(UUID id, String party, String reference, BigDecimal quantity, BigDecimal done, String unit) {}

    /** needed: for the whole article; received: on the chantier, for every article that uses it. */
    public record Material(String name, String unit, BigDecimal perUnit, BigDecimal needed, BigDecimal received) {}

    /** billed − cost, both without tax. */
    public record Result(BigDecimal billed, BigDecimal cost, BigDecimal margin) {}

    /** T117: what left the stores for this article, cancelled exits left out. used: for the work. lost: said as a loss. */
    public record Exit(String name, String unit, BigDecimal used, BigDecimal lost) {}

    public record Page(Head head, Laid laid, MarketQuery.ArticleBill billed, Cost cost, Time time, List<Contract> contracts, List<Material> materials, Result result, List<Exit> exits) {}

    private final JdbcTemplate jdbc;
    private final MarketQuery markets;

    public ArticlePageQuery(JdbcTemplate jdbc, MarketQuery markets) {
        this.jdbc = jdbc;
        this.markets = markets;
    }

    /** The caller has checked that this person reads the chantier. */
    @Transactional(readOnly = true)
    public Page page(AppUser me, UUID projectId, UUID articleId, Sight sees) {
        UUID org = me.getOrgId();
        String key = articleId.toString();
        Head head = head(org, projectId, articleId, sees.prices());
        Laid laid = sees.work() || sees.cost() ? laid(org, projectId, articleId) : null;
        MarketQuery.ArticleBill billed = sees.market() ? markets.billedOf(me, projectId, key) : null;
        if (billed != null && !sees.prices()) billed = new MarketQuery.ArticleBill(billed.quantity(), null, billed.opening());
        Cost cost = sees.cost() ? cost(org, projectId, key, laid.quantity()) : null;
        Result result = billed == null || billed.amountHt() == null || cost == null ? null : new Result(billed.amountHt(), cost.cost(), billed.amountHt().subtract(cost.cost()));
        return new Page(head, laid, billed, cost, sees.hours() || sees.cost() ? time(org, projectId, articleId, laid.quantity(), sees.cost()) : null, sees.contracts() ? contracts(org, projectId, articleId) : null,
                sees.material() ? materials(org, projectId, articleId, head.quantity()) : null, result,
                sees.material() ? exits(org, projectId, articleId) : null);
    }

    private Head head(UUID org, UUID project, UUID article, boolean prices) {
        return jdbc.query("""
                select p.name, l.article_no, l.designation, coalesce(l.unit, l.unit_raw, ''),
                       (select b.lot from bordereau_article b where b.org_id = a.org_id and b.project_id = a.project_id and b.article_key = a.id::text limit 1),
                       l.quantity, l.unit_price, coalesce(l.provisional, false), (a.stopped_at at time zone 'Africa/Tunis')::date, l.status = 'ACTIVE'
                  from project_article a join project p on p.id = a.project_id
                  left join lateral (select x.*, v.status from bordereau_line x join bordereau_version v on v.id = x.version_id
                                      where x.org_id = a.org_id and x.article_id = a.id order by v.status = 'ACTIVE' desc, v.version_no desc limit 1) l on true
                 where a.id = ? and a.org_id = ? and a.project_id = ? and l.id is not null
                """, (rs, i) -> {
            BigDecimal quantity = rs.getBigDecimal(6), price = prices ? rs.getBigDecimal(7) : null;
            Date stopped = rs.getDate(9);
            return new Head(project, rs.getString(1), article, rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5), quantity, price,
                    quantity == null || price == null ? null : money(quantity.multiply(price)), rs.getBoolean(8), stopped == null ? null : stopped.toLocalDate(), rs.getBoolean(10));
        }, article, org, project).stream().findFirst().orElseThrow(() -> new ResourceNotFoundException("ARTICLE_NOT_FOUND", "Article introuvable sur ce chantier."));
    }

    private Laid laid(UUID org, UUID project, UUID article) {
        List<Team> teams = jdbc.query("""
                select t.name, sum(w.done_quantity) from site_work_done w left join sub_contract s on s.id = w.contract_id left join party t on t.id = s.party_id
                 where w.org_id = ? and w.project_id = ? and w.article_id = ? group by t.name order by t.name nulls first
                """, (rs, i) -> new Team(rs.getString(1), rs.getBigDecimal(2)), org, project, article);
        BigDecimal waiting = jdbc.queryForObject("""
                select coalesce(sum(quantity), 0) from site_entry where org_id = ? and project_id = ? and kind = 'WORK' and status = 'PENDING' and asked_article_id = ?
                """, BigDecimal.class, org, project, article);
        return jdbc.queryForObject("""
                select coalesce(sum(done_quantity), 0), min(captured_at at time zone 'Africa/Tunis')::date, max(captured_at at time zone 'Africa/Tunis')::date,
                       count(distinct (captured_at at time zone 'Africa/Tunis')::date)
                  from site_work_done where org_id = ? and project_id = ? and article_id = ?
                """, (rs, i) -> new Laid(rs.getBigDecimal(1), waiting, day(rs.getDate(2)), day(rs.getDate(3)), rs.getInt(4), teams), org, project, article);
    }

    /** The parts of « Coûts par lot » placed on this article. */
    private Cost cost(UUID org, UUID project, String key, BigDecimal laid) {
        List<Doc> documents = jdbc.query("""
                select c.kind, c.id, c.reference, c.doc_date, t.name, c.nature, c.percent, c.committed, c.cost, c.paid
                  from cost_part c left join party t on t.id = c.party_id
                 where c.org_id = ? and c.project_id = ? and c.article_key = ? order by c.doc_date desc, c.id
                """, (rs, i) -> new Doc(rs.getString(1), CostQuery.kindLabel(rs.getString(1)), rs.getObject(2, UUID.class), rs.getString(3), day(rs.getDate(4)), rs.getString(5),
                rs.getString(6), rs.getBigDecimal(7), money(rs.getBigDecimal(8)), money(rs.getBigDecimal(9)), money(rs.getBigDecimal(10))), org, project, key);
        List<Nature> natures = jdbc.query("""
                select nature, sum(committed), sum(cost), sum(paid) from cost_part where org_id = ? and project_id = ? and article_key = ?
                 group by nature order by sum(cost) desc, sum(committed) desc, nature
                """, (rs, i) -> new Nature(rs.getString(1), rs.getString(1) == null ? "Nature à dire" : CostQuery.natureLabel(rs.getString(1)), money(rs.getBigDecimal(2)),
                money(rs.getBigDecimal(3)), money(rs.getBigDecimal(4))), org, project, key);
        BigDecimal committed = natures.stream().map(Nature::committed).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal cost = natures.stream().map(Nature::cost).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal paid = natures.stream().map(Nature::paid).reduce(BigDecimal.ZERO, BigDecimal::add);
        return new Cost(committed, cost, paid, per(cost, laid, 3), natures, documents);
    }

    private Time time(UUID org, UUID project, UUID article, BigDecimal laid, boolean seesCost) {
        List<Work> works = jdbc.query("""
                select r.kind, r.name, sum(l.quantity * l.hours), case when bool_and(hydra_hour_cost(l.org_id, r.id, d.day) is not null) then sum(l.quantity * l.hours * hydra_hour_cost(l.org_id, r.id, d.day)) end,
                       t.name, sum(l.fuel_litres)
                  from site_day_line l join site_day d on d.id = l.day_id join site_resource r on r.id = l.resource_id
                  left join sub_contract c on c.id = l.contract_id left join party t on t.id = c.party_id
                 where l.org_id = ? and d.project_id = ? and l.article_id = ? and (l.hours > 0 or l.fuel_litres > 0)
                 group by r.id, r.kind, r.name, t.id, t.name order by r.kind desc, t.name nulls first, 3 desc, r.name
                """, (rs, i) -> new Work(rs.getString(1), rs.getString(2), rs.getBigDecimal(3), seesCost && rs.getString(5) == null ? money(rs.getBigDecimal(4)) : null, rs.getString(5),
                rs.getBigDecimal(6)), org, project, article);
        int days = jdbc.queryForObject("select count(distinct l.day_id) from site_day_line l join site_day d on d.id = l.day_id where l.org_id = ? and d.project_id = ? and l.article_id = ?",
                Integer.class, org, project, article);
        BigDecimal people = hours(works, "PEOPLE");
        List<BigDecimal> known = works.stream().map(Work::amount).filter(java.util.Objects::nonNull).toList();
        return new Time(people, hours(works, "MACHINE"), per(people, laid, 2), days, known.isEmpty() ? null : known.stream().reduce(BigDecimal.ZERO, BigDecimal::add),
                seesCost ? works.stream().filter(w -> w.team() == null && w.amount() == null).count() : 0, works,
                hours(works.stream().filter(w -> w.team() != null).toList(), "PEOPLE"),
                works.stream().map(Work::fuel).filter(java.util.Objects::nonNull).reduce(BigDecimal::add).orElse(null));
    }

    private List<Contract> contracts(UUID org, UUID project, UUID article) {
        return jdbc.query("""
                select c.id, t.name, c.reference, l.unit,
                       sum(l.quantity + coalesce((select sum(d.quantity_delta) from sub_amendment_line d where d.contract_line_id = l.id), 0)),
                       sum(coalesce((select sum(x.quantity) from sub_attachment_line x join sub_attachment a on a.id = x.attachment_id and a.archived_at is null and a.status = 'VALIDATED'
                                      where x.contract_line_id = l.id), 0))
                  from sub_contract_line l join sub_contract c on c.id = l.contract_id and c.archived_at is null join party t on t.id = c.party_id
                 where l.org_id = ? and c.project_id = ? and l.article_id = ? group by c.id, t.name, c.reference, l.unit order by t.name
                """, (rs, i) -> new Contract(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getBigDecimal(5), rs.getBigDecimal(6), rs.getString(4)), org, project, article);
    }

    private List<Material> materials(UUID org, UUID project, UUID article, BigDecimal planned) {
        return jdbc.query("""
                select i.name, i.uom, n.per_unit,
                       coalesce((select sum(r.qty_received) from bon_livraison_line r join bon_livraison b on b.id = r.bon_livraison_id and b.status = 'POSTED'
                                  where b.org_id = n.org_id and b.project_id = n.project_id and r.item_id = n.item_id and lower(trim(r.uom)) = lower(trim(i.uom))), 0)
                  from item_need n join stock_item i on i.id = n.item_id where n.org_id = ? and n.project_id = ? and n.article_id = ? order by i.name
                """, (rs, i) -> new Material(rs.getString(1), rs.getString(2), rs.getBigDecimal(3),
                planned == null ? null : rs.getBigDecimal(3).multiply(planned).setScale(3, RoundingMode.HALF_UP), rs.getBigDecimal(4)), org, project, article);
    }

    private List<Exit> exits(UUID org, UUID project, UUID article) {
        return jdbc.query("""
                select i.name, m.uom, coalesce(sum(m.qty) filter (where e.kind = 'WORK'), 0), coalesce(sum(m.qty) filter (where e.kind = 'LOSS'), 0)
                  from stock_exit e join stock_exit_line x on x.exit_id = e.id join stock_move m on m.id = x.move_id join stock_item i on i.id = m.item_id
                 where e.org_id = ? and e.project_id = ? and e.article_id = ? and not exists (select 1 from stock_move r where r.reverses_id = m.id)
                 group by i.id, i.name, m.uom order by i.name
                """, (rs, i) -> new Exit(rs.getString(1), rs.getString(2), rs.getBigDecimal(3), rs.getBigDecimal(4)), org, project, article);
    }

    private static BigDecimal hours(List<Work> works, String kind) {
        return works.stream().filter(w -> kind.equals(w.kind())).map(Work::hours).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    /** null when there is nothing to divide by: « 0 » would be a lie. */
    private static BigDecimal per(BigDecimal part, BigDecimal units, int scale) {
        return units == null || units.signum() <= 0 || part.signum() == 0 ? null : part.divide(units, scale, RoundingMode.HALF_UP);
    }

    private static BigDecimal money(BigDecimal v) { return v == null ? null : v.setScale(3, RoundingMode.HALF_UP); }

    private static LocalDate day(Date d) { return d == null ? null : d.toLocalDate(); }
}
