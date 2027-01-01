package tn.hydra.warning;

import com.fasterxml.jackson.annotation.JsonInclude;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.field.SiteEntryQuery;
import tn.hydra.guard.Control;
import tn.hydra.guard.ControlGate.Found;
import tn.hydra.guard.ControlRules;
import tn.hydra.machine.FuelQuery;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/** T385 (docs/modules/platform/trois-alertes.md WA1 to WA9): what will stop a chantier soon. Three at most, each with the facts it is made from. Plain rules on what people wrote, nothing guessed. */
@Service
public class WarningQuery {

    /**
     * subjectId: the article or the machine. mark: the fact it is made from; it goes back with « Pas utile ». reason: in French, for the page of the office; the phone writes its own from the figures.
     * STOCK_LOW: left and perDay in unit, over days. FUEL_GAP: litres against expected, in the month of since. MACHINE_SILENT: days since the last sheet, since.
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Warning(Control kind, UUID projectId, String site, UUID subjectId, String what, String mark, String reason, BigDecimal left, BigDecimal perDay, String unit, BigDecimal litres, BigDecimal expected, Integer days,
                          LocalDate since) {}

    /** more: how many wait behind these three. */
    public record Page(List<Warning> items, int more) {}

    static final int MOST = 3;
    private static final int ASKED = 20;
    private static final ZoneId TUNIS = ZoneId.of("Africa/Tunis");

    /**
     * WA3: what left the store of a chantier in 30 days, on three different days at least, the last one less than two weeks ago. A give to a subcontractor leaves the store too. Taken back = never left.
     * Not said when somebody already asked for it or when an order is still to come.
     */
    private static final String STOCK = """
            with mine as materialized (select p.id, p.name from project p where p.org_id = ? and p.status = 'ACTIF' and p.kind = 'CHANTIER' and hydra_sees_project(p.id, ?, 'STOCK_VIEW')),
            store as materialized (select l.id, mine.id as project_id, mine.name from stock_location l join mine on mine.id = l.project_id where l.org_id = ? and l.type = 'SITE' and l.active),
            used as (
              select s.project_id, s.name, m.item_id, sum(m.qty) as qty, count(distinct m.move_date) as times, greatest(?::date - min(m.move_date) + 1, 7) as days, max(m.move_date) as last
                from store s join stock_move m on m.from_location_id = s.id left join stock_location t on t.id = m.to_location_id
               where (m.move_type in ('OUT', 'DIRECT_USE') or m.move_type = 'TRANSFER' and t.type = 'HOLDER') and m.move_date > ?::date - 30 and m.move_date <= ?::date
                 and m.reverses_id is null and not exists (select 1 from stock_move v where v.reverses_id = m.id)
               group by 1, 2, 3 having count(distinct m.move_date) >= 3 and max(m.move_date) > ?::date - 14),
            level as (
              select u.*, coalesce((select sum(b.balance_qty) from stock_balance b join store s on s.id = b.location_id where b.item_id = u.item_id and s.project_id = u.project_id), 0) as left_now,
                     (select max(m.move_date) from stock_move m join store s on s.id = m.to_location_id where m.item_id = u.item_id and s.project_id = u.project_id) as came
                from used u)
            select l.project_id, l.name, l.item_id, i.name, i.uom, greatest(l.left_now, 0), round(l.qty / l.days, 2), l.days, floor(greatest(l.left_now, 0) * l.days / l.qty)::int as lasts, coalesce(l.came, l.last)
              from level l join stock_item i on i.id = l.item_id
             where greatest(l.left_now, 0) * l.days < ? * l.qty
               and not exists (select 1 from site_request_now r where r.org_id = i.org_id and r.project_id = l.project_id and r.item_id = l.item_id and r.state in ('DECIDE', 'SERVE'))
               and not exists (select 1 from purchase_order o join purchase_order_line w on w.purchase_order_id = o.id where o.org_id = i.org_id and o.project_id = l.project_id and w.item_id = l.item_id
                                  and o.status::text in ('PENDING_APPROVAL', 'CONFIRMED') and hydra_line_received(w.id) < w.qty_ordered)
             order by lasts, l.name, i.name, l.item_id limit ?
            """;

    /** WA5: a machine of ours, on a sheet in 60 days, and its last chantier wrote two other days since. Stopped and declared: « Engins » says it already. */
    private static final String MACHINE = """
            with last as materialized (
              select distinct on (l.resource_id) l.resource_id, d.project_id, d.day from site_day_line l join site_day d on d.id = l.day_id
               where l.org_id = ? and l.contract_id is null and d.day > ?::date - 60 and d.day <= ?::date order by l.resource_id, d.day desc, d.id)
            select p.id, p.name, r.id, r.name, last.day, ?::date - last.day
              from last join site_resource r on r.id = last.resource_id and r.kind = 'MACHINE' and r.archived_at is null join project p on p.id = last.project_id and p.status = 'ACTIF'
             where ?::date - last.day >= ? and hydra_sees_project(p.id, ?, 'MACHINE_READ')
               and (select count(distinct d.day) from site_day d where d.project_id = p.id and d.day > last.day) >= 2
               and not exists (select 1 from machine_breakdown b where b.resource_id = r.id and b.repaired_on is null)
             order by last.day, r.name, r.id limit ?
            """;

    private final JdbcTemplate jdbc;
    private final SiteEntryQuery people;
    private final ControlRules rules;
    private final FuelQuery fuel;

    public WarningQuery(JdbcTemplate jdbc, SiteEntryQuery people, ControlRules rules, FuelQuery fuel) {
        this.jdbc = jdbc;
        this.people = people;
        this.rules = rules;
        this.fuel = fuel;
    }

    @Transactional(readOnly = true)
    public Page page(Authentication auth) {
        AppUser me = people.me(auth);
        LocalDate today = LocalDate.now(TUNIS);
        Map<Control, ControlRules.Rule> rule = rules.of(me.getOrgId());
        Set<String> hidden = hidden(me);
        List<List<Warning>> kinds = new ArrayList<>();
        if (on(rule, Control.STOCK_LOW) && may(auth, "STOCK_VIEW")) kinds.add(stock(me, today, rule.get(Control.STOCK_LOW).limit()));
        if (on(rule, Control.FUEL_GAP) && may(auth, "MACHINE_READ")) kinds.add(fuel(me, today));
        if (on(rule, Control.MACHINE_SILENT) && may(auth, "MACHINE_READ")) kinds.add(silent(me, today, rule.get(Control.MACHINE_SILENT).limit()));
        return three(kinds.stream().map(k -> k.stream().filter(w -> !hidden.contains(key(w.kind(), w.projectId(), w.subjectId(), w.mark()))).toList()).toList());
    }

    /** WA1: the first of each kind, then the second of each: one kind never hides the others. */
    static Page three(List<List<Warning>> kinds) {
        List<Warning> out = new ArrayList<>();
        int all = kinds.stream().mapToInt(List::size).sum();
        for (int turn = 0; out.size() < Math.min(MOST, all); turn++) {
            for (List<Warning> k : kinds) if (turn < k.size() && out.size() < MOST) out.add(k.get(turn));
        }
        return new Page(out, all - out.size());
    }

    private List<Warning> stock(AppUser me, LocalDate today, BigDecimal days) {
        UUID org = me.getOrgId();
        return jdbc.query(STOCK, (rs, i) -> {
            BigDecimal left = rs.getBigDecimal(6), perDay = rs.getBigDecimal(7);
            int lasts = rs.getInt(9);
            String unit = rs.getString(5), rest = left.signum() == 0 ? "Il n'en reste plus" : "Reste " + text(left) + " " + unit + (lasts == 0 ? " : moins d'un jour" : lasts == 1 ? " : un jour environ" : " : " + lasts + " jours environ");
            Found f = new Found(Control.STOCK_LOW, null, rest + ". Il en sort " + text(perDay) + " " + unit + " par jour depuis " + rs.getInt(8) + " jours.");
            return new Warning(f.control(), rs.getObject(1, UUID.class), rs.getString(2), rs.getObject(3, UUID.class), rs.getString(4), rs.getObject(10, LocalDate.class).toString(), f.text(), left, perDay, unit, null, null, lasts, null);
        }, org, me.getId(), org, today, today, today, today, days, ASKED);
    }

    /** WA4: the rule, the tolerance and the answers of « Gasoil »: nothing is calculated a second time. The first week of a month still says the month before. */
    private List<Warning> fuel(AppUser me, LocalDate today) {
        List<Warning> out = new ArrayList<>();
        for (LocalDate month = today.withDayOfMonth(1); out.isEmpty() && (month.getMonth() == today.getMonth() || today.getDayOfMonth() <= 7 && month.equals(today.withDayOfMonth(1).minusMonths(1))); month = month.minusMonths(1)) {
            LocalDate of = month;
            fuel.page(me, new FuelQuery.Filter(of, null, "LEFT", null), 0, ASKED).items().stream().filter(r -> r.machineId() != null).forEach(r -> {
                Found f = new Found(Control.FUEL_GAP, null, text(r.litres()) + " L pour " + text(r.hours()) + " h : d'habitude " + text(r.expected()) + " L.");
                out.add(new Warning(f.control(), r.projectId(), r.project(), r.machineId(), r.machine(), of.toString(), f.text(), null, null, null, r.litres(), r.expected(), null, of));
            });
        }
        return out;
    }

    private List<Warning> silent(AppUser me, LocalDate today, BigDecimal days) {
        return jdbc.query(MACHINE, (rs, i) -> {
            LocalDate last = rs.getObject(5, LocalDate.class);
            Found f = new Found(Control.MACHINE_SILENT, null, "Sur aucune fiche depuis " + rs.getInt(6) + " jours, et le chantier en a écrit d'autres. Dernière fois le " + String.format("%02d/%02d", last.getDayOfMonth(), last.getMonthValue()) + ".");
            return new Warning(f.control(), rs.getObject(1, UUID.class), rs.getString(2), rs.getObject(3, UUID.class), rs.getString(4), last.toString(), f.text(), null, null, null, null, null, rs.getInt(6), last);
        }, me.getOrgId(), today, today, today, today, days, me.getId(), ASKED);
    }

    private Set<String> hidden(AppUser me) {
        return new HashSet<>(jdbc.query("select kind, project_id, subject_id, mark from warning_word where org_id = ? and person_id = ? and taken_back_at is null and said_at > now() - interval '120 days'",
                (rs, i) -> key(Control.valueOf(rs.getString(1)), rs.getObject(2, UUID.class), rs.getObject(3, UUID.class), rs.getString(4)), me.getOrgId(), me.getId()));
    }

    static String key(Control kind, UUID project, UUID subject, String mark) { return kind + "|" + project + "|" + subject + "|" + mark; }

    private static boolean on(Map<Control, ControlRules.Rule> rules, Control c) { return Objects.requireNonNull(rules.get(c)).mode() != Control.Mode.OFF; }

    private static boolean may(Authentication auth, String right) { return auth.getAuthorities().stream().anyMatch(a -> ("PERM_" + right).equals(a.getAuthority())); }

    private static String text(BigDecimal v) { return v.stripTrailingZeros().toPlainString().replace('.', ','); }
}
