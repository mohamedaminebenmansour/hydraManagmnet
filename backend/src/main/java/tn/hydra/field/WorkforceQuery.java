package tn.hydra.field;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.common.ExcelTable;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Date;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * T170 (docs/modules/field/heures-par-metier.md HM1 to HM6): the sheets of one month added up by trade and by article. It only reads. A trade and a number, never the
 * name of a person (OM1); the driver is a trade like another, his machine is not here (OM4). Hours of a subcontractor's people have no cost for us (AS9).
 */
@Service
public class WorkforceQuery {

    public record Site(UUID id, String name) {}

    /** hours: ours, for our work. lent: ours, for a subcontractor. team: the people of the subcontractors. people: how many of ours on an ordinary day of work. */
    public record Trade(String name, BigDecimal people, BigDecimal hours, BigDecimal lent, BigDecimal team, BigDecimal amount, BigDecimal lentAmount) {}

    public record TradeHours(String name, BigDecimal people, BigDecimal hours, BigDecimal amount) {}

    /** articleId null = the whole chantier. quantity: accepted in the month, done by us. perDay and before: quantity for one day of our work, only on the days with a sheet, this month and the one before. */
    public record Work(UUID articleId, String label, String unit, List<TradeHours> trades, BigDecimal hours, long days, BigDecimal quantity, BigDecimal perDay, BigDecimal before,
                       BigDecimal hoursPerUnit, BigDecimal amount) {}

    /** amount and lentAmount: hours × the cost of an hour, null when not known or not to be seen. unpriced: hours without a cost. paid: « Main-d'œuvre » of « Coûts » in this month. */
    public record Totals(BigDecimal hours, BigDecimal lent, BigDecimal team, BigDecimal amount, BigDecimal lentAmount, BigDecimal unpriced, BigDecimal paid) {}

    public record Page(List<Site> sites, UUID projectId, String month, boolean seesCost, List<Trade> trades, List<Work> works, Totals totals) {}

    private static final String OURS = "OURS", LENT = "LENT", TEAM = "TEAM";

    /** level: 0 article and trade, 1 article, 2 trade, 3 everything. */
    private record Sum(int level, UUID article, String trade, String who, BigDecimal hours, BigDecimal amount, BigDecimal unpriced, BigDecimal personDays, long days) {}

    /** sameDays: laid on a day when a sheet says that we worked on it. Only this part is divided by our days and hours. */
    private record Laid(BigDecimal quantity, BigDecimal sameDays, String unit) {}

    private final JdbcTemplate jdbc;

    public WorkforceQuery(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** costReader: holds COST_READ; the chantier is checked here. projectId null: the chantier written last. */
    @Transactional(readOnly = true)
    public Page page(AppUser me, UUID projectId, LocalDate month, boolean costReader) {
        List<Site> sites = jdbc.query("""
                select p.id, p.name from project p join (select project_id, max(day) as last from site_day where org_id = ? group by project_id) d on d.project_id = p.id
                 where p.org_id = ? and hydra_sees_project(p.id, ?, 'SITE_DAY_READ') order by d.last desc, p.name
                """, (rs, i) -> new Site(rs.getObject(1, UUID.class), rs.getString(2)), me.getOrgId(), me.getOrgId(), me.getId());
        if (projectId != null && !Boolean.TRUE.equals(jdbc.queryForObject("select exists (select 1 from project p where p.id = ? and p.org_id = ? and hydra_sees_project(p.id, ?, 'SITE_DAY_READ'))",
                Boolean.class, projectId, me.getOrgId(), me.getId()))) throw new ResourceNotFoundException("PROJECT_NOT_FOUND", "Chantier introuvable.");
        UUID site = projectId != null ? projectId : sites.isEmpty() ? null : sites.getFirst().id();
        BigDecimal zero = BigDecimal.ZERO;
        if (site == null) return new Page(sites, null, month.toString().substring(0, 7), false, List.of(), List.of(), new Totals(zero, zero, zero, null, null, zero, null));
        boolean cost = costReader && Boolean.TRUE.equals(jdbc.queryForObject("select hydra_sees_project(?, ?, 'COST_READ')", Boolean.class, site, me.getId()));
        List<Sum> now = sums(me.getOrgId(), site, month, cost), before = sums(me.getOrgId(), site, month.minusMonths(1), false);
        return new Page(sites, site, month.toString().substring(0, 7), cost, trades(now), works(me.getOrgId(), site, month, now, before), totals(me.getOrgId(), site, month, now, cost));
    }

    private List<Sum> sums(UUID org, UUID project, LocalDate month, boolean cost) {
        return jdbc.query("""
                select grouping(x.article_id) * 1 + grouping(x.trade) * 2, x.article_id, x.trade, x.who, sum(x.hours),
                       case when count(*) filter (where x.rate is null) = 0 then sum(x.hours * x.rate) end, coalesce(sum(x.hours) filter (where x.rate is null), 0),
                       sum(x.people), count(distinct x.day)
                  from (select l.article_id, r.name as trade, d.day, l.quantity as people, l.quantity * l.hours as hours,
                               case when l.contract_id is not null then 'TEAM' when l.lent_contract_id is not null then 'LENT' else 'OURS' end as who,
                               case when l.contract_id is null then hydra_hour_cost(l.org_id, r.id, d.day) end as rate
                          from site_day_line l join site_day d on d.id = l.day_id join site_resource r on r.id = l.resource_id
                         where l.org_id = ? and d.project_id = ? and d.day >= ? and d.day < ? and r.kind = 'PEOPLE' and l.hours > 0) x
                 group by grouping sets ((x.article_id, x.trade, x.who), (x.article_id, x.who), (x.trade, x.who), (x.who))
                 order by sum(x.hours) desc, x.trade
                """, (rs, i) -> {
            int level = switch (rs.getInt(1)) { case 0 -> 0; case 2 -> 1; case 1 -> 2; default -> 3; };
            return new Sum(level, rs.getObject(2, UUID.class), rs.getString(3), rs.getString(4), rs.getBigDecimal(5), cost ? money(rs.getBigDecimal(6)) : null, rs.getBigDecimal(7),
                    rs.getBigDecimal(8), rs.getLong(9));
        }, org, project, Date.valueOf(month), Date.valueOf(month.plusMonths(1)));
    }

    private static List<Trade> trades(List<Sum> all) {
        return all.stream().filter(s -> s.level() == 2).map(Sum::trade).distinct().map(t -> {
            Sum ours = one(all, 2, null, t, OURS), lent = one(all, 2, null, t, LENT), team = one(all, 2, null, t, TEAM);
            return new Trade(t, people(ours), hours(ours), hours(lent), hours(team), ours == null ? null : ours.amount(), lent == null ? null : lent.amount());
        }).toList();
    }

    private List<Work> works(UUID org, UUID project, LocalDate month, List<Sum> now, List<Sum> before) {
        Map<UUID, Laid> laid = laid(org, project, month), laidBefore = laid(org, project, month.minusMonths(1));
        Map<UUID, String> names = new HashMap<>();
        jdbc.query("select article_key, article_label from bordereau_article where org_id = ? and project_id = ?", rs -> { names.put(UUID.fromString(rs.getString(1)), rs.getString(2)); }, org, project);
        List<Work> out = new ArrayList<>();
        for (Sum s : now) {
            if (s.level() != 1 || !OURS.equals(s.who())) continue;
            Laid q = laid.get(s.article()), old = laidBefore.get(s.article());
            Sum past = one(before, 1, s.article(), null, OURS);
            List<TradeHours> trades = now.stream().filter(x -> x.level() == 0 && OURS.equals(x.who()) && Objects.equals(x.article(), s.article()))
                    .map(x -> new TradeHours(x.trade(), people(x), x.hours(), x.amount())).toList();
            BigDecimal quantity = q == null ? null : q.quantity();
            BigDecimal then = old == null || past == null || q == null || !Objects.equals(old.unit(), q.unit()) ? null : per(old.sameDays(), BigDecimal.valueOf(past.days()));
            out.add(new Work(s.article(), s.article() == null ? "Tout le chantier, sans article" : names.getOrDefault(s.article(), "Article retiré du bordereau"), q == null ? null : q.unit(), trades,
                    s.hours(), s.days(), quantity, q == null ? null : per(q.sameDays(), BigDecimal.valueOf(s.days())), then, q == null ? null : per(s.hours(), q.sameDays()), s.amount()));
        }
        return out;
    }

    /** Accepted quantities that no subcontractor did. Two units on one article cannot be added: nothing is said. */
    private Map<UUID, Laid> laid(UUID org, UUID project, LocalDate month) {
        Map<UUID, Laid> out = new HashMap<>();
        jdbc.query("""
                select w.article_id, sum(w.done_quantity), min(w.done_uom), coalesce(sum(w.done_quantity) filter (where exists (
                         select 1 from site_day d join site_day_line l on l.day_id = d.id and l.article_id = w.article_id and l.contract_id is null and l.lent_contract_id is null and l.hours > 0
                                       join site_resource r on r.id = l.resource_id and r.kind = 'PEOPLE'
                          where d.org_id = w.org_id and d.project_id = w.project_id and d.day = (w.captured_at at time zone 'Africa/Tunis')::date)), 0)
                  from site_work_done w
                 where w.org_id = ? and w.project_id = ? and w.contract_id is null and w.article_id is not null
                   and (w.captured_at at time zone 'Africa/Tunis')::date >= ? and (w.captured_at at time zone 'Africa/Tunis')::date < ?
                 group by w.article_id having count(distinct lower(trim(w.done_uom))) = 1 and sum(w.done_quantity) > 0
                """, rs -> { out.put(rs.getObject(1, UUID.class), new Laid(rs.getBigDecimal(2), rs.getBigDecimal(4), rs.getString(3))); }, org, project, Date.valueOf(month), Date.valueOf(month.plusMonths(1)));
        return out;
    }

    private Totals totals(UUID org, UUID project, LocalDate month, List<Sum> all, boolean cost) {
        Sum ours = one(all, 3, null, null, OURS), lent = one(all, 3, null, null, LENT), team = one(all, 3, null, null, TEAM);
        BigDecimal unpriced = (ours == null ? BigDecimal.ZERO : ours.unpriced()).add(lent == null ? BigDecimal.ZERO : lent.unpriced());
        BigDecimal paid = !cost ? null : jdbc.queryForObject("""
                select coalesce(sum(cost), 0) from cost_part where org_id = ? and project_id = ? and nature = 'MAIN_OEUVRE' and doc_date >= ? and doc_date < ?
                """, BigDecimal.class, org, project, Date.valueOf(month), Date.valueOf(month.plusMonths(1)));
        return new Totals(hours(ours), hours(lent), hours(team), ours == null ? null : ours.amount(), lent == null ? null : lent.amount(), cost ? unpriced : BigDecimal.ZERO, money(paid));
    }

    public byte[] export(AppUser me, UUID projectId, LocalDate month, boolean costReader) {
        Page p = page(me, projectId, month, costReader);
        Map<String, ExcelTable.Table> sheets = new java.util.LinkedHashMap<>();
        sheets.put("Métiers", new ExcelTable.Table(new String[] {"Métier", "Personnes par jour", "Heures pour nous", "Heures prêtées", "Heures des sous-traitants", "Coût pour nous", "Coût prêté"},
                p.trades().stream().map(t -> new Object[] {t.name(), t.people(), t.hours(), t.lent(), t.team(), t.amount(), t.lentAmount()}).toList()));
        List<Object[]> rows = new ArrayList<>();
        for (Work w : p.works()) for (TradeHours t : w.trades()) rows.add(new Object[] {w.label(), t.name(), t.people(), t.hours(), t.amount(), w.quantity(), w.unit(), w.perDay(), w.before()});
        sheets.put("Articles", new ExcelTable.Table(new String[] {"Article", "Métier", "Personnes par jour", "Heures", "Coût", "Quantité de l'article", "Unité", "Par jour", "Par jour, mois d'avant"}, rows));
        return ExcelTable.write(sheets);
    }

    private static Sum one(List<Sum> all, int level, UUID article, String trade, String who) {
        return all.stream().filter(s -> s.level() == level && who.equals(s.who()) && (level > 1 || Objects.equals(s.article(), article)) && (trade == null || trade.equals(s.trade()))).findFirst().orElse(null);
    }

    private static BigDecimal hours(Sum s) { return s == null ? BigDecimal.ZERO : s.hours(); }

    private static BigDecimal people(Sum s) { return s == null ? null : s.personDays().divide(BigDecimal.valueOf(s.days()), 1, RoundingMode.HALF_UP); }

    private static BigDecimal per(BigDecimal part, BigDecimal whole) { return whole.signum() <= 0 || part.signum() <= 0 ? null : part.divide(whole, 2, RoundingMode.HALF_UP); }

    private static BigDecimal money(BigDecimal v) { return v == null ? null : v.setScale(3, RoundingMode.HALF_UP); }
}
