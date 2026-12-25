package tn.hydra.subcontract;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import tn.hydra.subcontract.ContractFacts.Fact;
import tn.hydra.subcontract.ContractFacts.Kind;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * T178 (docs/modules/subcontract/horloge-du-materiel.md): for a request made for a subcontractor, until which day we could bring the thing, and which day it came.
 * It reads the requests, the stock and the deliveries; it writes nothing. The only calculation of these days: the request, the contract and « À faire » read it.
 */
@Component
public class MaterialClock {

    /** HIS: he brings it. ASK: the contract does not say who. SILENT: no notice is written. WAITING, OVERDUE: not brought yet. BROUGHT: in time. LATE: brought after the last day. */
    public enum State { HIS, ASK, SILENT, WAITING, OVERDUE, BROUGHT, LATE }

    /**
     * asked: the day he spoke. arrived: the day HYDRA received it, when it is another one. due: our last day. brought: the day the whole quantity was there. late: days on us, 0 otherwise.
     * says: one or two sentences for any reader, never an amount.
     */
    public record Wait(UUID requestId, UUID contractId, String what, String askedBy, LocalDate asked, LocalDate arrived, LocalDate neededOn, Integer notice, LocalDate due, LocalDate brought,
                       long late, State state, String says) {
        /** The days on us. */
        LocalDate first() { return due.plusDays(1); }
    }

    private record Row(UUID id, UUID contractId, UUID projectId, String supplyRule, String kind, String what, UUID itemId, String itemName, BigDecimal quantity, String unit, String askedBy, LocalDate asked,
                       LocalDate arrived, LocalDate neededOn, LocalDate brought, BigDecimal got) {}

    private static final ZoneId TUNIS = ZoneId.of("Africa/Tunis");

    /** What came for a request, day by day: exits and sendings that stand, deliveries of its order, a promised day that has come, a word. day: the first day where the whole quantity is there. */
    private static final String ROWS = """
            select r.id, c.id, c.project_id, c.supply_rule, r.kind, r.what, r.item_id, i.name, r.quantity, r.unit, coalesce(u.full_name, u.email),
                   (least(r.captured_at, coalesce(m.said_at, r.captured_at)) at time zone 'Africa/Tunis')::date, (coalesce(m.created_at, r.created_at) at time zone 'Africa/Tunis')::date, r.needed_on, b.day, b.got
              from site_request r
              join sub_contract c on c.org_id = r.org_id and c.project_id = r.project_id and c.party_id = r.party_id and c.archived_at is null
              join sub_contract_check k on k.contract_id = c.id and k.signed_at is not null
              join app_user u on u.id = r.asked_by left join stock_item i on i.id = r.item_id
              left join lateral (select s.said_at, s.created_at from site_message_link l join site_message s on s.id = l.message_id where l.target_id = r.id and l.kind = 'NEED' order by s.said_at limit 1) m on true
              left join lateral (
                select min(y.day) filter (where r.quantity is null or r.item_id is null or y.so_far >= r.quantity) as day, max(y.so_far) as got
                  from (select x.day, sum(x.quantity) over (order by x.day rows between unbounded preceding and current row) as so_far
                          from (select v.move_date as day, coalesce(a.quantity, 0) as quantity from site_request_act a join stock_move v on v.id = a.move_id
                                 where a.request_id = r.id and a.kind in ('EXIT', 'TRANSFER') and not exists (select 1 from stock_move z where z.reverses_id = v.id)
                                union all
                                select coalesce(d.delivered_on, (d.received_at at time zone 'Africa/Tunis')::date, d.created_at::date), coalesce(sum(g.qty_received) filter (where g.item_id = r.item_id), 0)
                                  from site_request_act a join bon_livraison d on d.bc_id = a.order_id and d.status = 'POSTED' join bon_livraison_line g on g.bon_livraison_id = d.id
                                 where a.request_id = r.id and a.kind = 'ORDER' group by d.id having r.item_id is null or bool_or(g.item_id = r.item_id)
                                union all
                                select a.day, r.quantity from site_request_act a where a.request_id = r.id and a.kind = 'DAY' and a.day <= ?::date
                                union all
                                select (a.created_at at time zone 'Africa/Tunis')::date, r.quantity from site_request_act a where a.request_id = r.id and a.kind = 'WORD') x) y) b on true
             where r.org_id = ? and r.kind <> 'OTHER' and r.status not in ('REFUSED', 'CANCELLED')
            """;

    private final JdbcTemplate jdbc;
    private final ContractFacts facts;
    private final SupplyTerms terms;

    MaterialClock(JdbcTemplate jdbc, ContractFacts facts, SupplyTerms terms) {
        this.jdbc = jdbc;
        this.facts = facts;
        this.terms = terms;
    }

    /** Of these requests; one without a signed contract of a subcontractor is not in the answer. */
    public Map<UUID, Wait> of(UUID orgId, Collection<UUID> requests) {
        if (requests.isEmpty()) return Map.of();
        Map<UUID, Wait> out = new HashMap<>();
        for (Wait w : read(orgId, " and r.id = any (?)", (Object) requests.toArray(UUID[]::new))) out.put(w.requestId(), w);
        return out;
    }

    /** Of one contract, the last asked first. */
    List<Wait> ofContract(UUID orgId, UUID contractId) { return read(orgId, " and c.id = ? order by r.captured_at desc, r.id", contractId); }

    /** Brought late and nobody decided yet, for « À faire ». Only the contracts with a notice. */
    List<Wait> toDecide(UUID orgId, UUID userId, boolean owner) {
        return read(orgId, """
                 and b.day is not null and not exists (select 1 from sub_day_added n where n.request_id = r.id)
                 and exists (select 1 from sub_contract_fact f where f.contract_id = c.id and f.kind = 'NOTICE' and f.answer = 'VALUE')
                 and (? or hydra_sees_project(c.project_id, ?, 'SUBCONTRACT_VALIDATE')) order by b.day""", owner, userId).stream().filter(w -> w.state() == State.LATE).toList();
    }

    private List<Wait> read(UUID orgId, String more, Object... args) {
        LocalDate today = LocalDate.now(TUNIS);
        Object[] all = new Object[args.length + 2];
        all[0] = today.toString();
        all[1] = orgId;
        System.arraycopy(args, 0, all, 2, args.length);
        List<Row> rows = jdbc.query(ROWS + more, (rs, n) -> row(rs), all);
        if (rows.isEmpty()) return List.of();
        Map<UUID, List<Fact>> notices = facts.notices(orgId, rows.stream().map(Row::contractId).distinct().toArray(UUID[]::new));
        Map<UUID, SupplyTerms.Table> tables = new HashMap<>();
        return rows.stream().map(r -> {
            if (!tables.containsKey(r.contractId())) tables.put(r.contractId(), terms.of(orgId, r.contractId(), r.projectId()));
            Fact notice = ContractFacts.counting(notices.getOrDefault(r.contractId(), List.of()), r.asked()).get(Kind.NOTICE);
            return wait(r, who(r, tables.get(r.contractId())), notice == null ? null : notice.days(), today);
        }).toList();
    }

    /** MC1. */
    private static SupplyTerms.Who who(Row r, SupplyTerms.Table t) {
        if (t == null) return "ASK".equals(r.supplyRule()) ? SupplyTerms.Who.ASK : SupplyTerms.Who.DEDUCT;
        if ("MATERIAL".equals(r.kind())) return SupplyTerms.item(t, r.itemId(), r.itemName() == null ? r.what() : r.itemName(), r.unit()).who();
        return SupplyTerms.lent(t, r.kind(), r.what(), null).who();
    }

    private static Wait wait(Row r, SupplyTerms.Who who, Integer notice, LocalDate today) {
        String arrived = r.arrived().equals(r.asked()) ? "" : ", arrivé dans HYDRA le " + day(r.arrived());
        if (who == SupplyTerms.Who.HE) return made(r, null, null, 0, State.HIS, "Son contrat dit que c'est à lui de l'apporter : ses jours d'attente ne sont pas de notre côté.");
        if (who == SupplyTerms.Who.ASK) return made(r, notice, null, 0, State.ASK, "Son contrat ne dit pas qui l'apporte : aucun jour n'est compté.");
        if (notice == null) return made(r, null, null, 0, State.SILENT, "Son contrat ne dit pas combien de jours avant il doit demander : aucun jour n'est compté.");
        LocalDate byNotice = r.asked().plusDays(notice), due = r.neededOn() != null && r.neededOn().isAfter(byNotice) ? r.neededOn() : byNotice;
        long before = r.neededOn() == null ? notice : ChronoUnit.DAYS.between(r.asked(), r.neededOn());
        String soon = before >= notice ? "" : " Demandé " + (before <= 0 ? "pour le jour même" : FactWords.days((int) before) + " avant") + ", le contrat dit " + notice + " : l'attente jusqu'au " + day(due) + " n'est pas de notre côté.";
        String asked = "Demandé le " + day(r.asked()) + arrived + ".";
        if (r.brought() == null) {
            long over = ChronoUnit.DAYS.between(due, today);
            String part = r.got() != null && r.got().signum() > 0 && r.quantity() != null ? " Déjà apporté : " + number(r.got()) + " sur " + number(r.quantity()) + "." : "";
            return made(r, notice, due, 0, over > 0 ? State.OVERDUE : State.WAITING, "À apporter au plus tard le " + day(due) + (over > 0 ? " : " + FactWords.days((int) over) + " de retard de notre côté." : ".") + part + " " + asked + soon);
        }
        long late = Math.max(0, ChronoUnit.DAYS.between(due, r.brought()));
        return made(r, notice, due, late, late > 0 ? State.LATE : State.BROUGHT, "Apporté le " + day(r.brought()) + ", au plus tard le " + day(due) + " : "
                + (late > 0 ? FactWords.days((int) late) + " de retard de notre côté." : "à temps.") + " " + asked + soon);
    }

    private static Wait made(Row r, Integer notice, LocalDate due, long late, State state, String says) {
        String what = (r.quantity() == null ? "" : number(r.quantity()) + " " + (r.unit() == null ? "" : r.unit() + " ")) + (r.itemName() == null ? r.what() : r.itemName());
        return new Wait(r.id(), r.contractId(), what, r.askedBy(), r.asked(), r.arrived().equals(r.asked()) ? null : r.arrived(), r.neededOn(), notice, due, r.brought(), late, state, says);
    }

    private static Row row(ResultSet rs) throws SQLException {
        return new Row(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getObject(3, UUID.class), rs.getString(4), rs.getString(5), rs.getString(6), rs.getObject(7, UUID.class), rs.getString(8),
                rs.getBigDecimal(9), rs.getString(10), rs.getString(11), SubcontractAccess.day(rs.getDate(12)), SubcontractAccess.day(rs.getDate(13)), SubcontractAccess.day(rs.getDate(14)),
                SubcontractAccess.day(rs.getDate(15)), rs.getBigDecimal(16));
    }

    private static String day(LocalDate d) { return SubcontractWords.day(d); }

    static String number(BigDecimal q) { return q.signum() == 0 ? "0" : q.stripTrailingZeros().toPlainString().replace('.', ','); }
}
