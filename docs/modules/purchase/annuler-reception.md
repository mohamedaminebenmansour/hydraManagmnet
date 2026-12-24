# Spec — cancel a delivery typed wrong (T120)

> Decision **D248** (`docs/plan-metier/39-ARGENT-LECONS.md` §9.3). Found on 24/12/2026 by playing real mistakes: 100 m typed instead of 10, the valves received on the line of the pipes, kilos for metres.
> A received delivery could not be cancelled, although HYDRA itself said « annulez-le ».

## 1. Purpose
The storekeeper repairs a wrong delivery alone, in one action, without asking the office to touch the stock. Nothing is erased.

## 2. Rules
- **AR1 — The whole delivery, never a part.** A draft just stops. A received one gives its articles back with the opposite moves, dated today, and its order waits for them again. The right delivery is then typed; the same number may be used again.
- **AR2 — A reason** of 3 characters or more is asked for a received delivery. It is kept with the name and the time, and shown in the history.
- **AR3 — Refused when it would lie**: an article already left the stock (`BL_ALREADY_USED`: take back its exits first), the order is closed (`BL_ORDER_CLOSED`), the delivery is already cancelled.
- **AR4 — Already invoiced**: a control of the company, « Réception annulée après la facture » (`DELIVERY_INVOICED`), warns on the first day. The invoice does not change.
- **AR5 — One door.** Taking back alone the stock move of a delivery is refused (`MOVE_OF_DELIVERY`): the stock would lose the articles while the order would still say they are received.
- **AR6 — The line of an order says the article and the unit.** Another article (`BL_OTHER_ARTICLE`) or another unit (`BL_OTHER_UNIT`, capitals do not count) is refused. Something else was delivered: a line without order.

## 3. Data and API
V132: `bon_livraison.cancel_reason`, `cancelled_by`, `cancelled_at`. `POST /api/bons-livraison/{id}/cancel` {reason}, right `STOCK_MOVE`. Back `purchase/DeliveryCancel`, `DeliveryRules.sameArticle`, `stock/MoveByHand`. Screen `/stock/receptions/{id}`,
button « Annuler la réception » (2 clicks and the reason). Test `guard/RealMistakesTest`.

## 4. Not done
A credit note of the supplier (« avoir ») is a new invoice typed by hand; HYDRA does not propose it.
