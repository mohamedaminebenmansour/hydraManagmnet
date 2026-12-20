# Module « Achats (BC, BL, factures) » (`purchase`)

> Start page of the module for every AI and every person. Keep it under 80 lines; details go in the documents of §4.

## 1. What it does
Purchase order (BC) → delivery (BL) → supplier invoice (facture), and their comparison. The screens live in `features/stock/` (files `bc-*`, `bl-*`, `facture-*`, `match-overview`).

## 2. Where the code is
| What | Where |
|---|---|
| Backend | `backend/src/main/java/tn/hydra/purchase/` |
| Screens | `frontend/src/app/features/stock/` |
| Pages | `/stock/commandes`, `/stock/receptions`, `/stock/factures`, `/stock/rapprochement` |
| API | `/api/bons-livraison`, `/api/factures`, `/api/purchase-orders` |
| Tables | `purchase_order`, `purchase_order_line`, `bon_livraison`, `bon_livraison_line`, `facture`, `facture_line` |
| Permissions | `INVOICE_READ`, `INVOICE_WRITE`, `PURCHASE_READ`, `PURCHASE_WRITE`; `STOCK_MOVE` (receives goods: orders to receive, without price) |
| Tests | `backend/src/test/java/tn/hydra/purchase/` |

## 3. Rules not to break
- A BC gets its number when it is confirmed, then it is frozen; correct with « Corriger » (D136).
- A BC needs a visa from 5 000 TND, counted per supplier and chantier over 30 days (D135, D138).
- Same supplier + same invoice number + same year is refused (D143).

## 4. Read next, in this order
1. `docs/core/FOUNDATION-STEPS.md` F7, F8 — D135, D136
2. `docs/modules/tresorerie.md` T6, T12–T14

## 5. State and next step
Automatic comparison of BC, BL and invoice: T23 (`docs/plan-metier/44` §5.3, `49` §3 and §10). Today the validation of an invoice does not
compare it with the delivery.

Files over 400 lines (18/12/2026). Do not make them longer: put new logic in a new class or component.

| File | Lines |
|---|---|
| `PurchaseOrderService.java` | 1054 |
| `BonLivraisonService.java` | 789 |
| `FactureService.java` | 663 |
