# Spec — « Modifier » a draft order

> Written on the owner's words of 22/12/2026 (« do the 6 next step automatically and always as expert take best recommendation »): each choice is the recommended option.

## 1. Purpose
A draft order could not be changed on the screen: cancel and type again. « Corriger » on a confirmed order (D136) also makes a draft copy, which nobody could then correct.

## 2. Rules
- **MB1 — Same form as a new order**, filled in. « Modifier » on the page of a draft; « Corriger » opens it directly on the new copy.
- **MB2 — All or nothing.** Header and lines are saved in one request and one transaction. One wrong line: nothing changes.
- **MB3 — Nobody overwrites another person.** The form sends the state it read (`updatedAt`); if the draft changed since, the save is refused (`BC_CHANGED`).
- **MB4 — Only a draft.** Confirmed, waiting for a visa, cancelled: refused. A confirmation waits for a save in progress, so the visa threshold (D135, D138) counts the lines really there.
- **MB5 — The chantier does not change**: cancel and make another one. A supplier can be changed, not taken away.
- **MB6 — The history stays readable.** An unchanged line is not touched. Another article, or a price taken away, is a line removed and a line added.

## 3. API and tests
`PUT /api/purchase-orders/{id}/draft` (`PURCHASE_WRITE`), back `purchase/DraftOrderService`, front `features/stock/bc-form.component.ts` (route `/stock/commandes/:id/modifier`).
No migration. Tests: `purchase/DraftOrderTest`, `features/stock/order/order.spec.ts`.
