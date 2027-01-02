package tn.hydra.machine;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.common.ExcelTable;
import tn.hydra.guard.Control;
import tn.hydra.guard.ControlRules;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;

/**
 * T41 (docs/modules/stock/donne-et-pose.md GL5 to GL9): the litres of a month against the hours, machine by machine, and the litres that left a store against the sheets. Litres only, never a price.
 */
@Service
public class FuelQuery {

    /**
     * machineId null: the litres that left the store of the chantier (hours null, litres = what left, expected = what the sheets say).
     * perHour, from: the reference: SAID (typed for this machine), MONTHS (its other months), null (nothing to compare with).
     * state: LEFT (more than expected), NO_HOURS (litres and no hour), LESS, NO_LITRES (hours and no litre), NO_REF, OK, TOLD (a person answered for this gap).
     */
    public record Row(UUID machineId, String machine, UUID projectId, String project, BigDecimal hours, BigDecimal litres, BigDecimal perHour, String from, BigDecimal expected, BigDecimal gap, String state,
                      UUID wordId, String reason, String by, OffsetDateTime at, boolean mayTell) {}

    /** open: how many wait for an answer. toExplain: their litres. For all the rows found, not only this page. */
    public record Page(List<Row> items, long total, int page, int size, LocalDate month, BigDecimal tolerance, long open, BigDecimal toExplain, BigDecimal hours, BigDecimal litres, List<MachineQuery.Site> sites) {}

    public record Filter(LocalDate month, UUID projectId, String state, String q) {}

    static final int OTHER_MONTHS = 6;

    /**
     * The lines of the sheets that are ours (contract_id null): the machines a subcontractor brings burn his own fuel. A machine we lend burns ours.
     * store_litres: without the sheets that say « d'une station » (T444): a station empties no store.
     * The other months of a machine: the six before, on every chantier, only the months that have hours and litres. Its values: args().
     */
    private static final String FOUND = """
            with s as (
              select l.resource_id, d.project_id, date_trunc('month', d.day)::date as month, round(sum(l.quantity * l.hours), 3) as hours, round(coalesce(sum(l.fuel_litres), 0), 3) as litres,
                     coalesce(sum(l.fuel_litres) filter (where d.fuel_from is distinct from 'STATION'), 0) as store_litres
                from site_day_line l join site_day d on d.id = l.day_id join site_resource r on r.id = l.resource_id and r.kind = 'MACHINE'
               where l.org_id = ? and l.contract_id is null and d.day >= ? and d.day < ? group by 1, 2, 3),
            old as (
              select x.resource_id, sum(x.litres) / sum(x.hours) as rate
                from (select resource_id, month, sum(hours) as hours, sum(litres) as litres from s where month < ? group by 1, 2 having sum(hours) > 0 and sum(litres) > 0) x group by 1),
            store as (
              select m.project_id, sum(m.qty) as litres
                from stock_move m join stock_item i on i.id = m.item_id join item_family f on f.id = i.family_id and f.fuel
               where m.org_id = ? and m.move_type in ('OUT', 'DIRECT_USE') and m.party_id is null and m.project_id is not null and m.move_date >= ? and m.move_date < ?
                 and lower(trim(m.uom)) in ('l', 'litre', 'litres') and m.reverses_id is null and not exists (select 1 from stock_move v where v.reverses_id = m.id)
               group by 1),
            line as (
              select s.resource_id, r.name as machine, s.project_id, s.hours, s.litres, coalesce(r.litres_per_hour, round(old.rate, 2)) as per_hour,
                     case when r.litres_per_hour is not null then 'SAID' when old.rate is not null then 'MONTHS' end as source, round(s.hours * coalesce(r.litres_per_hour, round(old.rate, 2)), 1) as expected
                from s join site_resource r on r.id = s.resource_id left join old on old.resource_id = s.resource_id where s.month = ? and (s.hours > 0 or s.litres > 0)
              union all
              select null, 'Sorti du dépôt', t.project_id, null, t.litres, null, null, coalesce((select sum(s.store_litres) from s where s.project_id = t.project_id and s.month = ?), 0) from store t),
            gap as (
              select line.*, case when hours = 0 then litres when litres = 0 or expected is null then null else litres - expected end as gap from line),
            told as (
              select distinct on (w.project_id, w.resource_id) w.* from fuel_word w where w.org_id = ? and w.month = ? order by w.project_id, w.resource_id, w.created_at desc, w.id),
            x as (
              select g.resource_id, g.machine, g.project_id, p.name as project, g.hours, g.litres, g.per_hour, g.source, g.expected, g.gap,
                     case when g.gap > 0 and (g.hours = 0 or g.gap > g.expected * ? / 100) then case when w.litres >= g.gap then 'TOLD' when g.hours = 0 then 'NO_HOURS' else 'LEFT' end
                          when g.litres = 0 then 'NO_LITRES' when g.expected is null then 'NO_REF' when g.resource_id is not null and g.gap < 0 and -g.gap > g.expected * ? / 100 then 'LESS' else 'OK' end as state,
                     w.id as word, w.reason, coalesce(u.full_name, u.email) as by_name, w.created_at
                from gap g join project p on p.id = g.project_id left join told w on w.project_id = g.project_id and w.resource_id is not distinct from g.resource_id left join app_user u on u.id = w.created_by)
            """;
    private static final String OPEN = "x.state in ('LEFT', 'NO_HOURS')";
    private static final String SORT = " order by array_position(array['LEFT', 'NO_HOURS', 'NO_REF', 'LESS', 'NO_LITRES', 'TOLD', 'OK'], x.state), x.gap desc nulls last, x.project, x.machine, x.resource_id";

    private final JdbcTemplate jdbc;
    private final ControlRules rules;

    public FuelQuery(JdbcTemplate jdbc, ControlRules rules) {
        this.jdbc = jdbc;
        this.rules = rules;
    }

    static LocalDate first(LocalDate month) { return (month == null ? LocalDate.now(Breakdowns.TUNIS) : month).withDayOfMonth(1); }

    @Transactional(readOnly = true)
    public Page page(AppUser me, Filter f, int page, int size) {
        int p = Math.max(page, 0), s = Math.clamp(size, 1, 200);
        LocalDate month = first(f.month());
        List<Object> args = args(me.getOrgId(), month);
        String where = where(me, f, args);
        record Sums(long n, long open, BigDecimal left, BigDecimal hours, BigDecimal litres) {}
        // hours and litres: of the sheets only. What left the store is the same fuel, counted at another door.
        Sums t = jdbc.queryForObject(FOUND + "select count(*), count(*) filter (where " + OPEN + "), coalesce(sum(x.gap) filter (where " + OPEN + "), 0), coalesce(sum(x.hours), 0), coalesce(sum(x.litres) filter (where x.resource_id is not null), 0) from x" + where,
                (rs, i) -> new Sums(rs.getLong(1), rs.getLong(2), rs.getBigDecimal(3), rs.getBigDecimal(4), rs.getBigDecimal(5)), args.toArray());
        List<MachineQuery.Site> sites = jdbc.query("select p.id, p.name from project p where p.org_id = ? and hydra_sees_project(p.id, ?, 'MACHINE_READ') order by p.status <> 'ACTIF', p.name",
                (rs, i) -> new MachineQuery.Site(rs.getObject(1, UUID.class), rs.getString(2)), me.getOrgId(), me.getId());
        return new Page(rows(me, f, month, " limit " + s + " offset " + (long) p * s), t.n(), p, s, month, rules.limit(me.getOrgId(), Control.FUEL_GAP), t.open(), t.left(), t.hours(), t.litres(), sites);
    }

    @Transactional(readOnly = true)
    public byte[] export(AppUser me, Filter f) {
        List<Object[]> rows = rows(me, f, first(f.month()), " limit 20000").stream().map(r -> new Object[] {r.project(), r.machine(), r.hours(), r.litres(), r.perHour(), source(r), r.expected(), r.gap(),
                word(r.state()), r.reason(), r.by()}).toList();
        return ExcelTable.write("Gasoil", new String[] {"Chantier", "Engin", "Heures", "Litres", "Litres par heure", "D'où vient ce chiffre", "Litres attendus", "Écart", "État", "Explication", "Par"}, rows);
    }

    /** For « Valider le mois »: the lines nobody answered for, on the whole company or on one chantier. */
    public record Open(long lines, BigDecimal litres) {}

    @Transactional(readOnly = true)
    public Open open(UUID org, LocalDate month, UUID project) {
        List<Object> args = args(org, first(month));
        args.add(project);
        args.add(project);
        return jdbc.queryForObject(FOUND + "select count(*), coalesce(sum(x.gap), 0) from x where " + OPEN + " and (?::uuid is null or x.project_id = ?::uuid)",
                (rs, i) -> new Open(rs.getLong(1), rs.getBigDecimal(2)), args.toArray());
    }

    /** One line, as it is now; null when there is none, or when this person does not see it. */
    Row one(AppUser me, UUID project, UUID machine, LocalDate month) {
        return rows(me, new Filter(month, project, null, null), month, "").stream().filter(r -> Objects.equals(r.machineId(), machine)).findFirst().orElse(null);
    }

    private List<Row> rows(AppUser me, Filter f, LocalDate month, String limit) {
        List<Object> args = args(me.getOrgId(), month);
        args.add(me.getId());
        String where = where(me, f, args);
        return jdbc.query(FOUND + "select x.*, hydra_sees_project(x.project_id, ?, 'STOCK_CONFIRM') from x" + where + SORT + limit,
                (rs, i) -> new Row(rs.getObject(1, UUID.class), rs.getString(2), rs.getObject(3, UUID.class), rs.getString(4), rs.getBigDecimal(5), rs.getBigDecimal(6), rs.getBigDecimal(7), rs.getString(8),
                        rs.getBigDecimal(9), rs.getBigDecimal(10), rs.getString(11), rs.getObject(12, UUID.class), rs.getString(13), rs.getString(14), rs.getObject(15, OffsetDateTime.class), rs.getBoolean(16)), args.toArray());
    }

    /** The values of FOUND, in their order. */
    private List<Object> args(UUID org, LocalDate first) {
        Date month = Date.valueOf(first), next = Date.valueOf(first.plusMonths(1));
        BigDecimal limit = rules.limit(org, Control.FUEL_GAP);
        return new ArrayList<>(List.of(org, Date.valueOf(first.minusMonths(OTHER_MONTHS)), next, month, org, month, next, month, month, org, month, limit, limit));
    }

    private static String where(AppUser me, Filter f, List<Object> args) {
        StringBuilder w = new StringBuilder(" where hydra_sees_project(x.project_id, ?, 'MACHINE_READ')");
        args.add(me.getId());
        if (f.projectId() != null) { w.append(" and x.project_id = ?"); args.add(f.projectId()); }
        if (f.state() != null && !f.state().isBlank()) { w.append(" and x.state = ?"); args.add(f.state()); }
        if (f.q() != null && !f.q().isBlank()) {
            w.append(" and lower(concat_ws(' ', x.machine, x.project)) like ?");
            args.add("%" + f.q().trim().toLowerCase(Locale.ROOT).replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%");
        }
        return w.toString();
    }

    private static String source(Row r) {
        return r.machineId() == null ? "Litres des fiches du jour, sans ceux d'une station" : "SAID".equals(r.from()) ? "Écrit pour cet engin" : "MONTHS".equals(r.from()) ? "Ses autres mois" : "";
    }

    static String word(String state) {
        return switch (state) {
            case "LEFT" -> "À expliquer";
            case "NO_HOURS" -> "Litres sans heures";
            case "LESS" -> "Moins que prévu";
            case "NO_LITRES" -> "Litres pas notés";
            case "NO_REF" -> "Pas encore de comparaison";
            case "TOLD" -> "Expliqué";
            default -> "Juste";
        };
    }
}
