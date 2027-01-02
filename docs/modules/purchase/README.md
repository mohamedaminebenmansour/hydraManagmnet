# Module « Achats (BC, BL, factures) » (`purchase`)

> Start page of the module for every AI and every person. Keep it under 80 lines; details go in the documents of §4.

## 1. What it does
Purchase order (BC) → delivery (BL) → supplier invoice (facture), and their comparison. The screens live in `features/stock/` (files `bc-*`, `bl-*`, `facture-*`, `match-overview`).

## 2. Where the code is
| What | Where |
|---|---|
| Backend | `backend/src/main/java/tn/hydra/purchase/` |
| Screens | `frontend/src/app/features/stock/` |
| Pages | `/stock/commandes`, `/stock/receptions`, `/stock/factures`, `/stock/rapprochement`, `/stock/a-valoriser`, `/stock/devis`, `/stock/a-comparer`, `/stock/fournisseurs` (T247, `fournisseurs.md`) |
| API | `/api/bons-livraison`, `/api/factures`, `/api/purchase-orders`; comparison: `GET /api/factures/{id}/match`, `/to-invoice?bcId=`, `/month-check?projectId=&date=&ttc=` (T124), `GET|PUT /match-rule`, `GET /api/purchase-orders/match` and `/match/export` |
| Known prices (T37 A9) | `GET /api/purchase-orders/known-prices`; back `purchase/price/KnownPriceQuery`; front `features/stock/order/`; spec `prix-fournisseur.md` |
| Comparison (T23) | back `purchase/match/`: `Gaps` (pure rules), `InvoiceMatch` (asks and accepts), `InvoiceMonth` (date in a closed month, T124), `LineStateQuery` (list, Excel), `MatchRule` (rule of the company), `MatchAccess` (who may see an invoice or an order, out of the controller, BE-03). Front `features/stock/invoice/`. An invoice without order gets the gap `NO_ORDER` and follows the company rule (warn, reason, block); an excess is said once, on its line |
| Taxes (T93) | `/api/purchase-taxes`; back `purchase/tax/`; front `features/stock/invoice/invoice-taxes*`, settings in « Entreprise → Taux »; spec `taxes-achat.md` |
| « Modifier » a draft order | `PUT /api/purchase-orders/{id}/draft`; back `purchase/DraftOrderService`; front `bc-form.component.ts`; spec `modifier-brouillon.md` |
| À valoriser (T37 A8) | `GET /api/purchase-orders/to-price`, `/export`, `PUT /{lineId}`; back `purchase/price/`, front `features/stock/price/`; spec `a-valoriser.md` |
| Checks before « Confirmer » (T103) | back `purchase/OrderChecks`, `ItemNeeds`, look of the number `common/numbering/NumberFormats`; front `features/stock/order/order-checks*`, `item-needs*`; spec `controles-commande.md` |
| Agréments (T237) | `/api/material-approvals`; back `purchase/agreement/`; front `features/stock/agreement/`, page `/stock/agrements`; spec `agrements.md` |
| Delivery above the order (T316) | `/api/receptions/lines/{line}/surplus`, `/gone`; back `purchase/delivery/AboveOrder`, `SurplusDecision`; front `delivery-line`, `delivery-truth`; spec `livre-en-trop.md` |
| Credit note, « Avoir » (T451) | `POST /api/factures/{id}/credits`; back `purchase/CreditNotes`; front `features/stock/invoice/credit-note.component`; spec `avoirs.md` |
| Cancel a delivery (T120) | back `purchase/DeliveryCancel`, `stock/MoveByHand`; front `bl-detail.component.ts`; spec `annuler-reception.md` |
| Supplier quotes (T135) | `/api/quotes`, `/api/price-requests`; back `purchase/quote/`: `QuoteRules` (arithmetic), `Comparison` (cost of our quantity, cheapest split), `SupplierNames` (names taught once), `QuoteService`, `PriceRequestService`; front `features/stock/quote/`; spec `devis.md`. Step 1 only: no choice, no order made from a quote |
| Tables | `supplier_quote`, `supplier_quote_line`, `supplier_item_name`, `price_request`, `price_request_line` (V144), `item_need`, `purchase_order`, `purchase_order_line`, `bon_livraison`, `bon_livraison_line`, `facture`, `facture_line`, `facture_tax` (taxes of one invoice), `purchase_tax`, `purchase_tax_value` (list of the company); view `purchase_line_state` (V81, V205), `delivery_surplus` (V205); the view: ordered, received, invoiced, to invoice and state of each order line |
| Permissions | `INVOICE_READ`, `INVOICE_WRITE`, `PURCHASE_READ`, `PURCHASE_WRITE`; `STOCK_MOVE` (receives goods: orders to receive, without price) |
| Tests | `backend/src/test/java/tn/hydra/purchase/` |

## 3. Rules not to break
- « Créer la facture » from a photographed paper (`/stock/factures/new?paper=`, T148) is the same form and the same `FactureService.create`; the link and the decision belong to `field/PaperBecomes` (`docs/modules/field/papiers.md`).
- The price a supplier gave has one source: `KnownPriceQuery.PRICES`, with its order « in force on a day » (D183). Never a second query.
- An offered price (quote) is not a paid one: it never enters `KnownPriceQuery` nor « Prix connu » (DV15). A checked quote does not change; its correction replaces it (DV1).
- HYDRA links a supplier's name alone only when a person linked the same reference, words and unit before (DV4).
- Another price of the same supplier is said, never applied alone and never blocking (PF3).
- The same delivery note is not received twice: same supplier, same number, an article in common (`DeliveryRules`, D222).
- A received delivery is cancelled whole, with a reason, never by its stock move alone; the line of the order says the article and the unit (AR1 to AR6, D248).
- A BC gets its number when it is confirmed, then it is frozen; correct with « Corriger » (D136).
- A BC needs a visa from 5 000 TND, counted per supplier and chantier over 30 days (D135, D138).
- **An approval looks at the real amount** (D354, V200, `OrderPrices`, `OrderRealAmountTest`): `hydra_order_amount` is the ordered price, or the higher one known since from the delivery or the validated invoice. Never compute it elsewhere. An order with a line without a price takes the circuit of the largest amounts; 0 is a price. A price invoiced in another unit is not multiplied by the quantity ordered: only its amount counts (V201).
- **Le prix qui change** (D354): a price that comes later or goes up on a confirmed order is asked again by HYDRA, once, when the new total needs an approval. The order stays confirmed; its invoice is validated when the approval is given (`ORDER_PRICE_TO_APPROVE`). The difference the company accepts on an invoice (`MatchRule`) asks nobody. A refused price is not asked again until it changes; the gérant may ask it once more (T350). **Who made the order approves neither the order nor its new price**, whoever asked: a colleague of the same role does, else the gérant (`StepOpener`, `StepApproval`, `MyActionsSql`, `DecisionQuery` say the same).
- An invoice is compared with the delivery before validation (D157). One definition of the state of a line: the view `purchase_line_state`. Never compute it again in a query or a screen.
- A line of an invoice points to a line of its own order (`bc_line_id`); without this link there is nothing to compare.
- The price written on a delivery moves no stock, debt or cost (AV4). Never copy it from an order or an invoice.
- The total HT is typed from the paper, never filled by HYDRA.
- A tax rate of a purchase is never written in the code: read `PurchaseTaxes.on(org, day)`. The invoice keeps its copy, and its TVA and TTC are the sums made by `InvoiceTaxes` (T93, D225).
- Same supplier + same invoice number + same year is refused (D143).
- One truck enters once (D349): `DeliveryRules.hold` locks the reception, then `holdOrder` the order, always in this order. An order with a living reception is neither corrected nor cancelled. Test: `OneTruckOnceTest`.
- A withholding rule is a line of the same list (kind `WITHHOLDING`, T100). « Retenue de garantie » on the invoice is another thing: `docs/modules/cash/retenue-a-la-source.md`.

## 4. Read next, in this order
1. `docs/core/FOUNDATION-STEPS.md` F7, F8 — D135, D136
2. `docs/modules/tresorerie.md` T6, T12–T14

## 5. State and next step
T23 done: invoice, delivery and order compared before validation. Not covered: units to convert (said, not converted), and bills of
subcontractors (T24). A wrong invoice, draft, validated or paid, is replaced in one act by « Corriger » (T459, `corriger-une-facture.md`, CF1 to CF8).

Files over 400 lines (18/12/2026). Do not make them longer: put new logic in a new class or component.

| File | Lines |
|---|---|
| `PurchaseOrderService.java` (what changes an order) | 569 |
| `PurchaseOrderReads.java` (what one may read of it) | 339 |
| `BonLivraisonService.java` | 789 |
| `FactureService.java` | 673 |
