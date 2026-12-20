package tn.hydra.purchase;

import tn.hydra.common.BusinessRuleException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.purchase.PurchaseOrderService.BcLineResponse;
import tn.hydra.purchase.PurchaseOrderService.BcResponse;
import tn.hydra.user.AppUser;

import java.util.List;
import java.util.Set;

/**
 * T16 (AC-03, D151): what a person without PURCHASE_READ gets of an order. Who receives goods (STOCK_MOVE, e.g. the
 * chef de chantier) sees the orders to receive: never a draft, never a price. The server leaves the amounts out.
 */
final class PurchaseOrderAccess {

    private static final Set<String> TO_RECEIVE = Set.of("CONFIRMED", "CLOSED");

    private PurchaseOrderAccess() {}

    /** SQL rule of the list for a person who is not the owner; one parameter, the user id. */
    static String receiveOnly(boolean reads, AppUser me, boolean receives) {
        if (reads || Boolean.TRUE.equals(me.getIsOwner())) {
            return " and hydra_sees_project(po.project_id, ?, 'PURCHASE_READ') ";
        }
        if (!receives) throw new BusinessRuleException("FORBIDDEN", "Permission manquante: PERM_PURCHASE_READ");
        return " and po.status = 'CONFIRMED' and hydra_sees_project(po.project_id, ?, 'STOCK_MOVE') ";
    }

    static BcResponse forReader(BcResponse r, boolean prices) {
        if (prices) return r;
        if (!TO_RECEIVE.contains(r.status())) throw new ResourceNotFoundException("BC_NOT_FOUND", "Bon de commande introuvable");
        List<BcLineResponse> lines = r.lines() == null ? null : r.lines().stream()
                .map(l -> new BcLineResponse(l.id(), l.purchaseOrderId(), l.itemId(), l.itemName(), l.qtyOrdered(), l.uom(),
                        null, null, l.createdBy(), l.createdAt())).toList();
        return new BcResponse(r.id(), r.orgId(), r.projectId(), r.projectName(), r.supplierPartyId(), r.supplierName(),
                r.status(), r.reference(), r.orderedAt(), r.expectedAt(), null, null, r.createdBy(), r.createdAt(),
                r.updatedAt(), r.lineCount(), lines, r.number(), r.replacesId(), r.replacesNumber(), r.replacedById(),
                r.replacedByNumber(), null);
    }
}
