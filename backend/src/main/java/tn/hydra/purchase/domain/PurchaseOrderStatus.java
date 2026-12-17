package tn.hydra.purchase.domain;

/**
 * Bon de Commande lifecycle (Part 2.1).
 *
 * <pre>
 *   DRAFT     → confirm()  → CONFIRMED   (lines frozen)
 *   DRAFT     → confirm()  → PENDING_APPROVAL (F7: amount ≥ visa threshold) → visas → CONFIRMED,
 *                            refused → DRAFT, cancelled → CANCELLED
 *   DRAFT     → cancel()   → CANCELLED
 *   CONFIRMED → cancel()   → CANCELLED   (with reason)
 *   CONFIRMED → (CLOSED is set by BL reception — Part 2.2, not in 2.1)
 *   CANCELLED → terminal
 * </pre>
 */
public enum PurchaseOrderStatus {
    DRAFT,
    /** F7: « En visa » — waits for its visas (process_* engine). */
    PENDING_APPROVAL,
    CONFIRMED,
    CANCELLED,
    CLOSED
}
