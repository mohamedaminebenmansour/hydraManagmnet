package tn.hydra.purchase;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.guard.Control;
import tn.hydra.guard.ControlGate;
import tn.hydra.guard.ControlGate.Found;
import tn.hydra.guard.ControlRules;
import tn.hydra.purchase.PurchaseOrderService.BcLineResponse;
import tn.hydra.purchase.PurchaseOrderService.BcResponse;
import tn.hydra.purchase.agreement.MaterialApprovals;
import tn.hydra.purchase.repository.PurchaseOrderRepository;
import tn.hydra.user.AppUser;
import tn.hydra.user.AppUserRepository;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Date;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/** T103 (docs/modules/purchase/controles-commande.md OC2 to OC4): what an order lacks, or repeats, before it goes. Facts only; the settings decide (tn.hydra.guard). */
@Service
public class OrderChecks {

    /** The need of the chantier beside one article of this order; need null: nobody wrote it. */
    public record Need(String item, String unit, BigDecimal need, BigDecimal before, BigDecimal here) {}

    public record Answer(List<ControlGate.Point> points, List<Need> needs) {}

    private static final ZoneId TUNIS = ZoneId.of("Africa/Tunis");
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private final JdbcTemplate jdbc;
    private final PurchaseOrderService orders;
    private final PurchaseOrderRepository repository;
    private final PurchaseOrderApproval approval;
    private final ItemNeeds needs;
    private final ControlGate gate;
    private final ControlRules rules;
    private final AppUserRepository users;
    private final MaterialApprovals approvals;

    public OrderChecks(JdbcTemplate jdbc, PurchaseOrderService orders, PurchaseOrderRepository repository, PurchaseOrderApproval approval, ItemNeeds needs, ControlGate gate,
                       ControlRules rules, AppUserRepository users, MaterialApprovals approvals) {
        this.approvals = approvals;
        this.jdbc = jdbc;
        this.orders = orders;
        this.repository = repository;
        this.approval = approval;
        this.needs = needs;
        this.gate = gate;
        this.rules = rules;
        this.users = users;
    }

    /** Shown on the draft, before « Confirmer ». The rights are those of the order itself. */
    @Transactional(readOnly = true)
    public Answer look(Authentication auth, UUID id) {
        BcResponse bc = orders.detail(auth, id);
        if (!"DRAFT".equals(bc.status())) return new Answer(List.of(), List.of());
        List<Need> rows = needsOf(bc);
        return new Answer(gate.points(bc.orgId(), found(bc, rows)), rows);
    }

    /** At the confirmation, inside its transaction: a refusal gives the number back. */
    void pass(Authentication auth, BcResponse bc, String reason) {
        AppUser me = users.findByEmail(auth.getName()).orElseThrow(() -> new IllegalStateException("Unknown user"));
        gate.pass(me, "purchase_order", bc.id(), bc.projectId(), found(bc, needsOf(bc)), reason);
    }

    private List<Found> found(BcResponse bc, List<Need> rows) {
        List<Found> out = new ArrayList<>();
        BigDecimal total = bc.lines().stream().filter(l -> l.unitPrice() != null).map(l -> l.qtyOrdered().multiply(l.unitPrice())).reduce(BigDecimal.ZERO, BigDecimal::add)
                .setScale(3, RoundingMode.HALF_UP);
        List<String> free = bc.lines().stream().filter(l -> l.unitPrice() == null).map(BcLineResponse::itemName).toList();
        // The total of an order with a line without price is not known: the « from » amount then does not hide anything.
        BigDecimal known = free.isEmpty() ? total : null;
        if (bc.supplierPartyId() == null) out.add(new Found(Control.ORDER_SUPPLIER, known, "Aucun fournisseur n'est choisi."));
        if (!free.isEmpty()) out.add(new Found(Control.ORDER_PRICE, null, "Sans prix : " + names(free) + "."));
        if (bc.expectedAt() != null && bc.expectedAt().isBefore(LocalDate.now(TUNIS))) out.add(new Found(Control.ORDER_PAST_DATE, null,
                "La livraison prévue le " + DAY.format(bc.expectedAt()) + " est déjà passée. Est-ce la bonne date ?"));
        repository.findByIdAndOrgId(bc.id(), bc.orgId()).filter(po -> !approval.covered(po)).ifPresent(po ->
                out.add(new Found(Control.ORDER_APPROVER, total, "Aucun circuit de visa ne couvre cette commande : elle part sans qu'une autre personne la voie.")));
        duplicates(bc).forEach((other, items) -> out.add(new Found(Control.ORDER_DUPLICATE, null, "Déjà commandé, même quantité, dans " + other + " : " + names(items) + ".")));
        Map<UUID, String> open = approvals.notAccepted(bc.orgId(), bc.projectId(), bc.lines().stream().map(BcLineResponse::itemId).toList());
        if (!open.isEmpty()) {
            out.add(new Found(Control.ORDER_NOT_AGREED, known, "Le client n'a pas accepté : " + names(bc.lines().stream().filter(l -> open.containsKey(l.itemId()))
                    .map(l -> l.itemName() + " (" + open.get(l.itemId()) + ")").toList()) + "."));
        }
        BigDecimal accepted = rules.limit(bc.orgId(), Control.ORDER_OVER_MARKET);
        for (Need n : rows) {
            if (n.need() == null) continue;
            BigDecimal all = n.before().add(n.here()), most = n.need().multiply(BigDecimal.valueOf(100).add(accepted)).divide(BigDecimal.valueOf(100), 4, RoundingMode.HALF_UP);
            if (all.compareTo(most) > 0) {
                out.add(new Found(Control.ORDER_OVER_MARKET, null, "« " + n.item() + " » : " + qty(all) + " " + n.unit() + " commandés en tout, pour un besoin de " + qty(n.need()) + " "
                        + n.unit() + " (" + qty(n.before()) + " déjà commandés)."));
            }
        }
        return out;
    }

    /** The other orders of the chantier with the same quantity of the same item, close in time: their name, then the items. */
    private Map<String, List<String>> duplicates(BcResponse bc) {
        int days = rules.limit(bc.orgId(), Control.ORDER_DUPLICATE).setScale(0, RoundingMode.DOWN).intValue();
        Map<String, List<String>> out = new LinkedHashMap<>();
        jdbc.query("""
                select distinct coalesce(p.number, 'une commande en visa') || ' du ' || to_char(p.ordered_at, 'DD/MM/YYYY'), i.name, p.ordered_at
                  from purchase_order_line mine join purchase_order_line l on l.item_id = mine.item_id and l.qty_ordered = mine.qty_ordered and lower(trim(l.uom)) = lower(trim(mine.uom))
                  join purchase_order p on p.id = l.purchase_order_id join stock_item i on i.id = l.item_id
                 where mine.purchase_order_id = ? and p.org_id = ? and p.project_id = ? and p.id <> mine.purchase_order_id and p.status in ('PENDING_APPROVAL', 'CONFIRMED', 'CLOSED')
                   and p.ordered_at between ?::date - ? and ?::date + ?
                 order by p.ordered_at desc, 2
                """, rs -> { out.computeIfAbsent(rs.getString(1), k -> new ArrayList<>()).add(rs.getString(2)); },
                bc.id(), bc.orgId(), bc.projectId(), Date.valueOf(bc.orderedAt()), days, Date.valueOf(bc.orderedAt()), days);
        return out;
    }

    private List<Need> needsOf(BcResponse bc) {
        Map<UUID, BigDecimal> need = needs.needs(bc.orgId(), bc.projectId()), before = needs.ordered(bc.orgId(), bc.projectId(), bc.id());
        Map<UUID, BigDecimal> here = new LinkedHashMap<>();
        jdbc.query("""
                select l.item_id, l.qty_ordered from purchase_order_line l join stock_item i on i.id = l.item_id
                 where l.purchase_order_id = ? and l.org_id = ? and lower(trim(l.uom)) = lower(trim(i.uom)) order by i.name
                """, rs -> { here.merge(rs.getObject(1, UUID.class), rs.getBigDecimal(2), BigDecimal::add); }, bc.id(), bc.orgId());
        List<Need> out = new ArrayList<>();
        here.forEach((item, q) -> {
            BcLineResponse l = bc.lines().stream().filter(x -> x.itemId().equals(item)).findFirst().orElseThrow();
            out.add(new Need(l.itemName(), l.uom(), need.get(item), before.getOrDefault(item, BigDecimal.ZERO), q));
        });
        return out;
    }

    private static String names(List<String> items) {
        List<String> first = items.stream().distinct().limit(3).toList();
        long more = items.stream().distinct().count() - first.size();
        return String.join(", ", first) + (more > 0 ? " et " + more + (more > 1 ? " autres" : " autre") : "");
    }

    private static String qty(BigDecimal v) {
        return new DecimalFormat("#,##0.####", DecimalFormatSymbols.getInstance(Locale.FRANCE)).format(v).replace('\u202f', ' ').replace('\u00a0', ' ');
    }
}
