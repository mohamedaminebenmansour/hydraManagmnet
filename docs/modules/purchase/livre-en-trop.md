# Rules: a delivery above the order (T316)

> Decision **D358**, migration **V205**. Task: `docs/product/REVIEW-DAILY-WORK-2026-12-27.md`. Before, 630 tubes for an order of 600 were refused: the storekeeper typed 600 and the
> stock was false from the first day.

- **SU1 — Nobody is stopped at the truck.** More than the order is asked once: « C'est 30 ML de plus que la commande », then « Oui, c'est bien compté » (`above` in the body). Without this word
  the server still answers `BL_OVER_RECEIVE`: a wrong key looks the same as a full truck. The office says the same word when it accepts the photo of a delivery (`reception.above`).
- **SU2 — All of it enters the stock the same day.** The part above the order is one row of `delivery_surplus`, on the line of the delivery. If another delivery of the order is cancelled, the
  order needs it after all: the surplus is smaller, or nothing (`delivery_surplus_now`).
- **SU3 — The buyer decides** (`PURCHASE_WRITE`, on the chantiers they see), from « Accueil », the list of receptions or the page of the delivery: « Garder » or « Rendre au fournisseur ».
- **SU4 — « Garder »**: the order counts these goods too, at its own price, in its amount, its approval and the committed cost (`hydra_order_amount`, `cost_document`). If the company wants an
  approval for the new amount, HYDRA asks it (D354). The paper of the order does not change.
- **SU5 — « Rendre »**: the stock goes down only when who keeps it says « C'est reparti » (`STOCK_MOVE`). What a subcontractor holds goes back to our store first, so nothing stays on his account.
- **SU6 — A decision can change** until the goods left. All is in the « Historique » of the delivery. A cancelled delivery takes back its surplus too.
- **SU7 — Not decided, not to pay.** « Rapprochement » says « Livré en trop, à décider »; an invoice that asks for it needs a reason (the rule of the company, T23). Given back, it no longer counts as received.

API: `POST /api/receptions/lines/{line}/surplus` `{decision: KEEP | RETURN, reason?}`, `POST /api/receptions/lines/{line}/gone`. Code: `AboveOrder`, `SurplusDecision`. Tests: `AboveOrderTest`, `bl-form.spec.ts`.

Not here: a draft kept before another delivery filled the order is still refused when it is received; type it again.
