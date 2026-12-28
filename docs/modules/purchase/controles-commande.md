# Spec — checks before an order goes (T103)

> Decision **D231**. Rule R-54-11 of `docs/plan-metier/54-ETUDE-E-DOSSIER-COMPLET-PAR-ROLE.md`. What happens is a setting: `docs/modules/platform/controles.md`.

## 1. Rules
- **OC1 — The number.** Given by HYDRA when the order is confirmed (D136), never typed. Its look is a setting: `{ANNEE}` and `{NUMERO}` always, `{CHANTIER}` if wanted. One counter per company and year; an old number never changes.
- **OC2 — What is missing.** No supplier, a line without price, no approval circuit that covers this order (from 1 000 TND on the first day; the visa from 5 000 TND of D135 stays as it is).
- **OC2 b — A delivery day already gone** (T318): `ORDER_PAST_DATE`, said on the draft and in the question before « Confirmer », which repeats the supplier, the chantier and the total.
- **OC3 — Ordered twice.** Same chantier, same item, same quantity, in an order in visa, confirmed or closed, within 30 days (setting). The message names the other order.
- **OC4 — More than needed.** « Besoins du chantier »: how much of an item, as a quantity, or so much for one unit of an article of the bordereau (an avenant then changes the need by itself). Everything ordered + this order > need + accepted % → it is
  said. No need written = HYDRA says it cannot tell. Orders in another unit are not added.

## 2. Example (`OrderCheckTest`)
1,02 ml of pipe for 1 ml laid, 1 000 ml in the marché → need 1 020. 300 ordered, then 900 → « 1 200 commandés en tout, pour un besoin de 1 020 ».

## 3. Data and API
V121: `number_format`, `item_need`. `GET /api/purchase-orders/{id}/points`, `POST /api/purchase-orders/{id}/confirm` `{reason}`, `GET|POST|DELETE /api/item-needs` (`PURCHASE_WRITE`; reading the points: whoever may read the order).
Screen: page of the order.

## 4. Not done
Conversion of units; one need for a family of items; the need proposed by HYDRA (a person types it).
