package tn.hydra.purchase.match;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;
import tn.hydra.audit.EventLogService;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.guard.ControlGate;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * T23 (D157): an invoice compared with what was received and ordered, shown before the validation and asked again during it.
 * The caller has already checked that this person sees the chantier of the invoice.
 */
@Component
public class InvoiceMatch {

    public record Compared(Gaps.Line line, List<Gaps.Gap> gaps) {}

    /**
     * needs: NOTHING, REASON (a written reason), or BLOCKED (this person may not accept the gap).
     * reason, acceptedBy, acceptedAt: the gap that was accepted at the validation. points: the checks of the company (T124).
     */
    public record Match(String needs, List<Compared> lines, List<Gaps.Gap> gaps, String reason, String acceptedBy, Instant acceptedAt,
                        List<ControlGate.Point> points) {}

    private record Head(UUID orgId, UUID projectId, UUID supplierId, UUID bcId, BigDecimal ht, String reason, String by, Instant at, boolean forWork) {}

    private final JdbcTemplate jdbc;
    private final MatchRule rules;
    private final EventLogService audit;
    private final InvoiceMonth month;

    public InvoiceMatch(JdbcTemplate jdbc, MatchRule rules, EventLogService audit, InvoiceMonth month) {
        this.month = month;
        this.jdbc = jdbc;
        this.rules = rules;
        this.audit = audit;
    }

    public Match of(Authentication auth, AppUser me, UUID factureId) {
        Head f = jdbc.query("""
                select f.org_id, f.project_id, f.supplier_party_id, f.bc_id, coalesce(f.amount_ht, f.amount_ttc - f.amount_tva),
                       f.match_reason, coalesce(u.full_name, u.email), f.match_accepted_at, f.sub_contract_id is not null
                  from facture f left join app_user u on u.id = f.match_accepted_by where f.id = ? and f.org_id = ?
                """, (rs, i) -> new Head(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getObject(3, UUID.class), rs.getObject(4, UUID.class),
                rs.getBigDecimal(5), rs.getString(6), rs.getString(7), rs.getTimestamp(8) == null ? null : rs.getTimestamp(8).toInstant(), rs.getBoolean(9)),
                factureId, me.getOrgId()).stream().findFirst().orElseThrow(() -> new ResourceNotFoundException("FACTURE_NOT_FOUND", "Facture introuvable"));
        MatchRule.Rule rule = rules.of(f.orgId());
        List<Gaps.Line> lines = lines(factureId);
        Map<UUID, BigDecimal> waiting = undecided(factureId);
        List<Compared> compared = lines.stream().map(l -> new Compared(l, above(l, waiting, Gaps.of(l, rule)))).toList();

        BigDecimal value = null, others = BigDecimal.ZERO;
        if (f.bcId() != null) {
            value = jdbc.queryForObject("""
                    select case when count(*) filter (where unit_price is null and received > 0) = 0 then coalesce(sum(received * unit_price), 0) end
                      from purchase_line_state where bc_id = ? and org_id = ?
                    """, BigDecimal.class, f.bcId(), f.orgId());
            others = jdbc.queryForObject("""
                    select coalesce(sum(coalesce(amount_ht, amount_ttc - amount_tva)), 0) from facture where bc_id = ? and org_id = ? and status = 'VALIDATED' and id <> ?
                    """, BigDecimal.class, f.bcId(), f.orgId(), factureId);
        }
        boolean hasOrder = f.bcId() != null || lines.stream().anyMatch(Gaps.Line::linked);
        List<Gaps.Gap> whole = new ArrayList<>(Gaps.whole(lines, hasOrder ? f.ht() : null, f.bcId() != null, value, others));
        // A line already says « en trop » or « plus cher »: the total of the order would say it a second time.
        if (compared.stream().anyMatch(c -> c.gaps().stream().anyMatch(g -> !g.soft()))) whole.removeIf(g -> "VALUE".equals(g.code()));
        if (!hasOrder && !f.forWork()) {   // the invoice of a subcontractor is compared with his attachement (T155)
            // Nothing to compare with: the company rule asks why (WARN shows it, REASON asks a reason, BLOCK asks the gérant).
            whole.add(0, new Gaps.Gap("NO_ORDER", "Facture sans commande ni réception : HYDRA ne peut rien comparer.", false));
            forgottenOrder(f).forEach(whole::add);
        }
        return new Match(needs(auth, me, rule, compared, whole), compared, whole, f.reason(), f.by(), f.at(), month.before(me, factureId));
    }

    /** Called inside the validation, while the invoice is still a draft. Two invoices of the same order wait for each other. */
    public void accept(Authentication auth, AppUser me, UUID factureId, String reason) {
        jdbc.queryForList("""
                select id from purchase_order where id in (
                  select bc_id from facture where id = ? union select o.purchase_order_id from facture_line l
                    join purchase_order_line o on o.id = l.bc_line_id where l.facture_id = ?) order by id for no key update
                """, factureId, factureId);
        month.pass(me, factureId, reason);
        Match m = of(auth, me, factureId);
        List<Gaps.Gap> hard = hard(m.lines(), m.gaps());
        if (hard.isEmpty()) return;
        String all = hard.stream().map(Gaps.Gap::text).collect(Collectors.joining(" "));
        if ("BLOCKED".equals(m.needs())) {
            throw new BusinessRuleException("MATCH_BLOCKED", all + " Votre société demande l'accord du gérant pour valider cette facture.");
        }
        String why = reason == null ? "" : reason.trim();
        if ("REASON".equals(m.needs()) && why.length() < 5) {
            throw new BusinessRuleException("MATCH_REASON_REQUIRED", all + " Écrivez pourquoi la facture est quand même validée.");
        }
        jdbc.update("update facture set match_reason = ?, match_accepted_by = ?, match_accepted_at = now() where id = ? and org_id = ?",
                why.isEmpty() ? "Écart affiché, sans motif demandé" : why.substring(0, Math.min(why.length(), 500)), me.getId(), factureId, me.getOrgId());
        audit.log("STOCK_FACTURE_GAP_ACCEPTED", "facture", factureId,
                "{\"gaps\":\"" + hard.stream().map(Gaps.Gap::code).distinct().collect(Collectors.joining(",")) + "\"}");
    }

    private static List<Gaps.Gap> hard(List<Compared> lines, List<Gaps.Gap> whole) {
        List<Gaps.Gap> all = new ArrayList<>();
        lines.forEach(c -> c.gaps().stream().filter(g -> !g.soft())
                .forEach(g -> all.add(new Gaps.Gap(g.code(), c.line().description() + " : " + g.text(), false))));
        whole.stream().filter(g -> !g.soft()).forEach(all::add);
        return all;
    }

    private static String needs(Authentication auth, AppUser me, MatchRule.Rule rule, List<Compared> lines, List<Gaps.Gap> whole) {
        if (hard(lines, whole).isEmpty() || "WARN".equals(rule.mode())) return "NOTHING";
        boolean setsTheRules = Boolean.TRUE.equals(me.getIsOwner())
                || auth.getAuthorities().stream().anyMatch(a -> "PERM_ORG_SETTINGS".equals(a.getAuthority()));
        return "BLOCK".equals(rule.mode()) && !setsTheRules ? "BLOCKED" : "REASON";
    }

    /** T316: the invoice also asks for what came above the order, and the buyer has not said « Garder ». */
    private static List<Gaps.Gap> above(Gaps.Line l, Map<UUID, BigDecimal> waiting, List<Gaps.Gap> gaps) {
        BigDecimal undecided = waiting.get(l.id());
        if (undecided == null || l.here().add(l.before()).compareTo(l.received().subtract(undecided)) <= 0) return gaps;
        List<Gaps.Gap> all = new ArrayList<>(gaps);
        all.add(new Gaps.Gap("SURPLUS", Gaps.qty(undecided) + " livrés en trop : l'acheteur n'a pas encore dit s'il les garde.", false));
        return all;
    }

    private Map<UUID, BigDecimal> undecided(UUID factureId) {
        Map<UUID, BigDecimal> out = new HashMap<>();
        jdbc.query("""
                select l.id, s.undecided from facture_line l left join bon_livraison_line d on d.id = l.bl_line_id and d.org_id = l.org_id
                  join purchase_line_state s on s.bc_line_id = coalesce(l.bc_line_id, d.bc_line_id) and s.undecided > 0 where l.facture_id = ?
                """, rs -> { out.put(rs.getObject(1, UUID.class), rs.getBigDecimal(2)); }, factureId);
        return out;
    }

    private List<Gaps.Line> lines(UUID factureId) {
        return jdbc.query("""
                with mine as (
                  select l.*, coalesce(l.bc_line_id, d.bc_line_id) as order_line, d.qty_received as direct, d.uom as direct_uom,
                         coalesce(b.status = 'POSTED', false) as arrived
                    from facture_line l left join bon_livraison_line d on d.id = l.bl_line_id and d.org_id = l.org_id
                    left join bon_livraison b on b.id = d.bon_livraison_id where l.facture_id = ?)
                select m.id, m.description, m.uom, m.qty, m.unit_price, coalesce(m.line_ht, m.qty * m.unit_price) as amount,
                       s.bc_line_id is not null or m.bl_line_id is not null as linked, coalesce(s.uom, m.direct_uom) as order_uom, s.qty_ordered,
                       case when s.bc_line_id is not null then s.received when m.arrived then m.direct else 0 end as received,
                       sum(m.qty) over (partition by coalesce(m.order_line, m.bl_line_id, m.id)) as here,
                       (select coalesce(sum(x.qty), 0) from facture_line x join facture f on f.id = x.facture_id and f.status = 'VALIDATED'
                         where x.facture_id <> m.facture_id and (x.bc_line_id = m.order_line or m.order_line is null and x.bl_line_id = m.bl_line_id)) as before,
                       s.unit_price as order_price
                  from mine m left join purchase_line_state s on s.bc_line_id = m.order_line and s.org_id = m.org_id
                 order by m.created_at, m.id
                """, (rs, i) -> new Gaps.Line(rs.getObject("id", UUID.class), rs.getString("description"), rs.getString("uom"), rs.getBigDecimal("qty"),
                rs.getBigDecimal("unit_price"), rs.getBigDecimal("amount"), rs.getBoolean("linked"), rs.getString("order_uom"), rs.getBigDecimal("qty_ordered"),
                rs.getBigDecimal("received"), rs.getBigDecimal("here"), rs.getBigDecimal("before"), rs.getBigDecimal("order_price")), factureId);
    }

    /** The usual mistake: the invoice is entered alone although an order of the same supplier waits for its invoice. */
    private List<Gaps.Gap> forgottenOrder(Head f) {
        if (f.supplierId() == null) return List.of();
        return jdbc.queryForList("""
                select coalesce(po.number, po.reference, 'sans numéro') from purchase_order po
                 where po.org_id = ? and po.project_id = ? and po.supplier_party_id = ? and po.status::text = 'CONFIRMED'
                   and exists (select 1 from purchase_line_state s where s.bc_id = po.id and s.to_invoice > 0)
                 order by po.ordered_at limit 1
                """, String.class, f.orgId(), f.projectId(), f.supplierId()).stream()
                .map(n -> new Gaps.Gap("ORDER", "La commande " + n + " de ce fournisseur est reçue et pas encore facturée. Est-ce sa facture ?", true)).toList();
    }
}
