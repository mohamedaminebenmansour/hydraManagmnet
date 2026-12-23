package tn.hydra.purchase;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.exception.BadRequestException;
import tn.hydra.exception.ResourceNotFoundException;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * « Modifier » a draft order (docs/modules/purchase/modifier-brouillon.md): the whole paper is saved at once, or nothing is. Each change goes
 * through {@link PurchaseOrderService}, so the rights, the open month and the history are the same as for one change.
 */
@Service
public class DraftOrderService {

    /** id: null for a new line. A line of the order that is not in the list is removed. */
    public record Line(UUID id, UUID itemId, BigDecimal qtyOrdered, String uom, BigDecimal unitPrice) {}

    /** updatedAt: the state the person read; another one now is refused. */
    public record Draft(Instant updatedAt, String reference, UUID supplierPartyId, LocalDate orderedAt, LocalDate expectedAt, String notes, List<Line> lines) {}

    private final PurchaseOrderService orders;
    private final JdbcTemplate jdbc;
    private final OrderChecks checks;

    public DraftOrderService(PurchaseOrderService orders, JdbcTemplate jdbc, OrderChecks checks) {
        this.checks = checks;
        this.orders = orders;
        this.jdbc = jdbc;
    }

    @Transactional
    public PurchaseOrderService.BcResponse save(Authentication auth, UUID id, Draft d) {
        check(d);
        lock(id);
        PurchaseOrderService.BcResponse now = orders.detail(auth, id);
        if (!"DRAFT".equals(now.status())) {
            throw new BusinessRuleException("BC_NOT_DRAFT", "Ce bon n'est plus un brouillon : il ne se modifie plus. S'il est confirmé, utilisez « Corriger ».");
        }
        if (!now.updatedAt().equals(d.updatedAt())) {
            throw new BusinessRuleException("BC_CHANGED", "Quelqu'un a modifié ce brouillon pendant que vous l'aviez ouvert : rouvrez-le avant d'enregistrer.");
        }
        if (d.supplierPartyId() == null && now.supplierPartyId() != null) throw new BadRequestException("BC_SUPPLIER_REQUIRED", "Choisissez le fournisseur.");
        orders.update(auth, id, new PurchaseOrderService.UpdateBcRequest(text(d.reference()), d.supplierPartyId(), d.orderedAt(), d.expectedAt(), text(d.notes()), null));

        Map<UUID, PurchaseOrderService.BcLineResponse> known = now.lines().stream()
                .collect(Collectors.toMap(PurchaseOrderService.BcLineResponse::id, Function.identity()));
        Set<UUID> kept = new HashSet<>();
        for (Line l : d.lines()) {
            PurchaseOrderService.BcLineResponse old = l.id() == null ? null : known.get(l.id());
            if (l.id() != null && (old == null || !kept.add(l.id()))) throw new BusinessRuleException("BC_LINE_MISMATCH", "Une ligne n'appartient pas à ce bon : rouvrez-le.");
            if (old == null) add(auth, id, l, null);
            else change(auth, id, old, l);
        }
        for (UUID line : known.keySet()) if (!kept.contains(line)) orders.removeLine(auth, id, line);
        return orders.detail(auth, id);
    }

    /** Waits for a draft being saved, so that the visa threshold is counted on the lines that are really there. reason: asked by a control of the company (T103). */
    @Transactional
    public PurchaseOrderService.BcResponse confirm(Authentication auth, UUID id, String reason) {
        lock(id);
        PurchaseOrderService.BcResponse done = orders.confirm(auth, id);            // the rights first: a stranger learns nothing about the supplier
        if (done.supplierPartyId() != null) OrderSupplier.check(jdbc, done.supplierPartyId(), done.orgId());
        checks.pass(auth, done, reason);
        return done;
    }

    private void change(Authentication auth, UUID order, PurchaseOrderService.BcLineResponse old, Line l) {
        boolean sameItem = old.itemId().equals(l.itemId()), samePrice = same(old.unitPrice(), l.unitPrice());
        boolean sameUnit = l.uom() == null || l.uom().isBlank() || l.uom().trim().equals(old.uom());
        if (sameItem && samePrice && sameUnit && same(old.qtyOrdered(), l.qtyOrdered())) return;
        if (sameItem && (samePrice || l.unitPrice() != null)) {
            orders.updateLine(auth, order, old.id(), new PurchaseOrderService.UpdateLineRequest(l.qtyOrdered(), sameUnit ? null : l.uom().trim(), l.unitPrice(), null));
            return;
        }
        // Another article, or a price taken away: it is another line, and the history says so. A note about the old article goes with it.
        orders.removeLine(auth, order, old.id());
        add(auth, order, l, sameItem ? old.notes() : null);
    }

    private void add(Authentication auth, UUID order, Line l, String notes) {
        String unit = l.uom() != null && !l.uom().isBlank() ? l.uom().trim() : jdbc.queryForList("""
                select i.uom from stock_item i join purchase_order o on o.org_id = i.org_id where i.id = ? and o.id = ?
                """, String.class, l.itemId(), order).stream().findFirst().orElseThrow(() -> new ResourceNotFoundException("BC_LINE_ITEM_NOT_FOUND", "Article introuvable."));
        orders.addLine(auth, order, new PurchaseOrderService.AddLineRequest(l.itemId(), l.qtyOrdered(), unit, l.unitPrice(), notes));
    }

    private void lock(UUID id) {
        jdbc.queryForList("select id from purchase_order where id = ? for update", UUID.class, id);      // the rights are checked by the call that follows
    }

    private static void check(Draft d) {
        if (d.orderedAt() == null) throw new BadRequestException("BC_DATE_REQUIRED", "Indiquez la date de commande.");
        if (d.lines() == null || d.lines().isEmpty()) throw new BadRequestException("BC_NO_LINES", "Gardez au moins une ligne, ou annulez le brouillon.");
        for (Line l : d.lines()) {
            if (l.itemId() == null) throw new BadRequestException("BC_LINE_ITEM_REQUIRED", "Une ligne n'a pas d'article.");
            if (l.qtyOrdered() == null || l.qtyOrdered().signum() <= 0) throw new BadRequestException("BC_LINE_QTY_INVALID", "Une ligne n'a pas de quantité.");
            if (l.unitPrice() != null && l.unitPrice().signum() < 0) throw new BadRequestException("BC_LINE_PRICE_INVALID", "Un prix ne peut pas être négatif.");
        }
    }

    /** PATCH reads null as « not changed »: an emptied box is sent as an empty text. */
    private static String text(String s) { return s == null ? "" : s.trim(); }

    private static boolean same(BigDecimal a, BigDecimal b) { return a == null || b == null ? a == b : a.compareTo(b) == 0; }
}
