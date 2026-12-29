package tn.hydra.need;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import tn.hydra.purchase.ItemNeeds;
import tn.hydra.purchase.price.KnownPriceQuery;
import tn.hydra.subcontract.SupplyTerms;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * T164 (DM4): what HYDRA already knows of a request of material, said before anybody is asked: in stock here, elsewhere, already ordered, over the
 * need written for the chantier, and who supplies by contract. Facts of the database only; nothing is guessed, and no amount is ever said.
 */
@Service
public class SiteRequestAnswers {

    /** good: the answer is there; look: somebody must look at it. code: TWIN, HERE, ELSEWHERE, COMING, OVER_NEED, NEED_LEFT, CONTRACT. */
    public record Answer(String code, String tone, String text) {}

    public record Ask(UUID projectId, UUID itemId, BigDecimal quantity, UUID partyId, String kind) {}

    /** here, elsewhere: in the unit of the item. doubts: what sends the request one level higher. value: null without a known price. */
    record Facts(String unit, BigDecimal here, BigDecimal elsewhere, List<Answer> answers, List<String> doubts, BigDecimal value) {
        boolean coveredHere(BigDecimal quantity) { return quantity != null && here.compareTo(quantity) >= 0; }
    }

    private record Place(String name, UUID projectId, boolean central, boolean seen, BigDecimal quantity) {}

    private record Coming(BigDecimal quantity, LocalDate day) {}

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private final JdbcTemplate jdbc;
    private final ItemNeeds needs;
    private final KnownPriceQuery prices;
    private final SupplyTerms terms;

    public SiteRequestAnswers(JdbcTemplate jdbc, ItemNeeds needs, KnownPriceQuery prices, SupplyTerms terms) {
        this.terms = terms;
        this.jdbc = jdbc;
        this.needs = needs;
        this.prices = prices;
    }

    Facts facts(AppUser me, Ask a) {
        List<Answer> said = new ArrayList<>();
        List<String> doubts = new ArrayList<>();
        if (a.itemId() == null) {
            contract(me, a, said, doubts);
            return new Facts(null, BigDecimal.ZERO, BigDecimal.ZERO, said, doubts, null);
        }
        UUID org = me.getOrgId();
        String unit = jdbc.queryForObject("select uom from stock_item where id = ? and org_id = ?", String.class, a.itemId(), org);
        List<Place> places = jdbc.query("""
                select l.name, l.project_id, l.type = 'CENTRAL', l.type = 'CENTRAL' or hydra_sees_project(l.project_id, ?, 'STOCK_VIEW'), b.balance_qty
                  from stock_balance b join stock_location l on l.id = b.location_id and l.type <> 'HOLDER'
                 where b.org_id = ? and b.item_id = ? and l.active and b.balance_qty > 0 order by l.type <> 'CENTRAL', b.balance_qty desc
                """, (rs, i) -> new Place(rs.getString(1), rs.getObject(2, UUID.class), rs.getBoolean(3), rs.getBoolean(4), rs.getBigDecimal(5)), me.getId(), org, a.itemId());
        BigDecimal here = sum(places.stream().filter(p -> a.projectId().equals(p.projectId())).toList());
        List<Place> others = places.stream().filter(p -> !a.projectId().equals(p.projectId())).toList();
        BigDecimal elsewhere = sum(others);
        BigDecimal wanted = a.quantity();
        if (here.signum() > 0) {
            boolean enough = wanted == null || here.compareTo(wanted) >= 0;
            said.add(new Answer("HERE", enough ? "good" : "look", "Au dépôt du chantier : " + number(here) + " " + unit + (enough ? "." : ". Il en manque " + number(wanted.subtract(here)) + ".")));
        }
        // The name of another chantier is said only to a person who sees it.
        for (Place p : others.stream().filter(Place::seen).limit(3).toList()) said.add(new Answer("ELSEWHERE", "good", p.name() + " : " + number(p.quantity()) + " " + unit + "."));
        BigDecimal hidden = sum(others.stream().filter(p -> !p.seen()).toList());
        if (hidden.signum() > 0) said.add(new Answer("ELSEWHERE", "good", "Dans un autre dépôt de l'entreprise : " + number(hidden) + " " + unit + "."));
        coming(org, a, unit, said, doubts);
        need(org, a, unit, here, said, doubts);
        contract(me, a, said, doubts);
        BigDecimal price = prices.last(org, a.itemId(), unit).orElse(null);
        BigDecimal value = price == null || wanted == null ? null : price.multiply(wanted).setScale(3, RoundingMode.HALF_UP);
        return new Facts(unit, here, elsewhere, said, doubts, value);
    }

    /** T185: the same thing asked on this chantier in the last days and not served yet. Said while the form is open; it does not change the circuit. The name only to who may open that request. */
    List<Answer> twins(AppUser me, Ask a) {
        if (a.itemId() == null) return List.of();
        return jdbc.query("""
                select case when hydra_sees_request(r.id, ?) then 'par ' || coalesce(u.full_name, u.email) else 'sur ce chantier' end, r.created_at at time zone 'Africa/Tunis', r.quantity, r.unit
                  from site_request_now r join app_user u on u.id = r.asked_by where r.org_id = ? and r.project_id = ? and r.item_id = ? and r.state in ('DECIDE', 'SERVE')
                   and r.created_at > now() - make_interval(days => coalesce((select s.again_days from voice_setting s where s.org_id = r.org_id and s.project_id is null), 7))
                 order by r.created_at desc limit 2
                """, (rs, i) -> new Answer("TWIN", "look", "Déjà demandé " + rs.getString(1) + " le " + DAY.format(rs.getTimestamp(2).toLocalDateTime()) + " : " + number(rs.getBigDecimal(3)) + " " + rs.getString(4) + ", pas encore servi."),
                me.getId(), me.getOrgId(), a.projectId(), a.itemId());
    }

    /** Ordered for this chantier and not received yet. */
    private void coming(UUID org, Ask a, String unit, List<Answer> said, List<String> doubts) {
        Coming c = jdbc.queryForObject("""
                select coalesce(sum(greatest(l.qty_ordered - coalesce((select sum(r.qty_received) from bon_livraison_line r join bon_livraison b on b.id = r.bon_livraison_id and b.status = 'POSTED'
                                                                       where r.bc_line_id = l.id), 0), 0)), 0), min(o.expected_at)
                  from purchase_order_line l join purchase_order o on o.id = l.purchase_order_id
                 where o.org_id = ? and o.project_id = ? and l.item_id = ? and o.status in ('PENDING_APPROVAL', 'CONFIRMED') and lower(trim(l.uom)) = lower(trim(?))
                """, (rs, i) -> new Coming(rs.getBigDecimal(1), rs.getObject(2, LocalDate.class)), org, a.projectId(), a.itemId(), unit);
        if (c.quantity().signum() <= 0) return;
        said.add(new Answer("COMING", "look", "Déjà commandé pour ce chantier : " + number(c.quantity()) + " " + unit + (c.day() == null ? ", sans date de livraison." : ", prévu le " + DAY.format(c.day()) + ".")));
        if (a.quantity() != null && c.quantity().compareTo(a.quantity()) >= 0) doubts.add("La même quantité est déjà commandée pour ce chantier.");
    }

    /** The need typed for the chantier (T103). Nothing typed = nothing compared. */
    private void need(UUID org, Ask a, String unit, BigDecimal here, List<Answer> said, List<String> doubts) {
        BigDecimal need = needs.needs(org, a.projectId()).get(a.itemId());
        if (need == null || a.quantity() == null) return;
        BigDecimal used = jdbc.queryForObject("""
                select coalesce(sum(case when m.move_type in ('OUT', 'DIRECT_USE') and m.bl_line_id is null and f.type <> 'HOLDER' or t.type = 'HOLDER' and f.type is distinct from 'HOLDER' then m.qty
                                         when m.move_type = 'TRANSFER' and f.type = 'HOLDER' and t.type <> 'HOLDER' then -m.qty else 0 end), 0)
                  from stock_move m left join stock_location f on f.id = m.from_location_id left join stock_location t on t.id = m.to_location_id
                 where m.org_id = ? and m.project_id = ? and m.item_id = ?
                   and m.reverses_id is null and not exists (select 1 from stock_move r where r.reverses_id = m.id)
                """, BigDecimal.class, org, a.projectId(), a.itemId());
        // What the store holds was ordered before: only a new purchase adds to the orders.
        BigDecimal ordered = here.compareTo(a.quantity()) >= 0 ? BigDecimal.ZERO : needs.ordered(org, a.projectId(), null).getOrDefault(a.itemId(), BigDecimal.ZERO);
        BigDecimal left = need.subtract(used.max(ordered));
        if (a.quantity().compareTo(left) <= 0) {
            said.add(new Answer("NEED_LEFT", "good", "Dans le besoin prévu du chantier : il reste " + number(left) + " " + unit + " sur " + number(need) + "."));
            return;
        }
        String text = "Au-dessus du besoin prévu du chantier : il restait " + number(left.max(BigDecimal.ZERO)) + " " + unit + " sur " + number(need) + ".";
        said.add(new Answer("OVER_NEED", "look", text));
        doubts.add(text);
    }

    /** For a subcontractor: what his contract says of this thing (T165); without a table, its one rule for what we supply (ST7). Several contracts that differ: nobody chooses for them. */
    private void contract(AppUser me, Ask a, List<Answer> said, List<String> doubts) {
        if (a.partyId() == null) return;
        SupplyTerms.Proposal p = terms.said(me.getOrgId(), a.projectId(), a.partyId(), a.itemId(), "MACHINE".equals(a.kind()) ? SupplyTerms.Kind.MACHINE : null);
        if (p != null) {
            boolean his = p.who() == SupplyTerms.Who.HE;
            said.add(new Answer("CONTRACT", his || p.who() == SupplyTerms.Who.ASK ? "look" : "good", p.text()));
            if (his) doubts.add(p.text());
            return;
        }
        List<String> rules = jdbc.queryForList("select distinct supply_rule from sub_contract where org_id = ? and project_id = ? and party_id = ? and archived_at is null",
                String.class, me.getOrgId(), a.projectId(), a.partyId());
        String rule = rules.size() == 1 ? rules.getFirst() : "ASK";
        said.add(switch (rule) {
            case "OFFERED" -> new Answer("CONTRACT", "good", "Son contrat : nous le fournissons, sans déduction.");
            case "DEDUCT" -> new Answer("CONTRACT", "good", "Son contrat : ce que nous fournissons est déduit de son décompte.");
            default -> new Answer("CONTRACT", "look", "Son contrat ne dit pas qui fournit : à décider avant de donner.");
        });
    }

    private static BigDecimal sum(List<Place> places) { return places.stream().map(Place::quantity).reduce(BigDecimal.ZERO, BigDecimal::add); }

    /** « 1200,5 »: no group, a comma. */
    static String number(BigDecimal q) { return q == null || q.signum() == 0 ? "0" : q.stripTrailingZeros().toPlainString().replace('.', ','); }
}
