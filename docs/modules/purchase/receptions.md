# Spec — the list « Réceptions » (T74)

> Decision **D204** (`docs/plan-metier/39-ARGENT-LECONS.md` §9.3). Design study of December 2026, step 6 (« Achats »). The owner delegated the choices: each one is the
> recommended option, written here so the owner can change it.

## 1. Purpose
Who receives opens the page to do one thing: receive what arrived. It now begins with what should have arrived; one press opens the form filled from the order. Under it, the
receptions already made. **The old page was always empty**: it read the answer of the server as a list, but the server sends a page of a list.

## 2. Rules
- **RC1 — « À recevoir »**: confirmed orders planned today or before and not fully received (D155), the oldest first, five at most, on the chantiers where this person receives
  (`STOCK_MOVE`). The same orders as on the home page. Who only reads the stock does not see this block.
- **RC2 — One filter for the page, the numbers and the Excel file.** Search on the number, the order, the supplier, the chantier, the place. The number of each state ignores the state.
- **RC3 — The date is the day of the delivery**; for a draft without one, the day it was written.
- **RC4 — No price.** Who receives does not always read the orders.

## 3. API and tests
`GET /api/receptions`, `/api/receptions/export` (`STOCK_VIEW`), `/api/receptions/expected` (`STOCK_MOVE`). No table, no new right, no migration. Tests: `ReceptionListTest`, `receptions.spec.ts`.

## 4. The form « Nouvelle réception » (T127, D254)
- **RC5** — Only the orders with something still to come are offered (`GET /api/receptions/orders?projectId=`). One chantier, one order, one place: already chosen.
- **RC6** — The quantity proposed is **what is left**, never the whole order again (`GET /api/receptions/left?orderId=`, both `STOCK_MOVE`, no price). More than what is left is asked once before it is sent (T316, [`livre-en-trop.md`](livre-en-trop.md)); without that word the server refuses it.
- **RC7** — « Recevoir » creates and posts in one press and one transaction (`POST /api/receptions`, multipart `delivery` + `paper`). « Garder en brouillon » is for who must count again. The form has its own id: sent twice after a cut, it is one delivery.
- **RC8** — No order: the form sends to « Photo d'une livraison », the office does the reception. The storekeeper (`STOCK_ADMIN`) opens this form from « Accueil », also without the right to read the orders.

### The true delivery (T143, D285, V160)
- **RC9** — Each line has three numbers: **on the paper** (`on_paper`), **counted**, **refused** with its reason. `qty_received` stays the quantity **accepted** (counted less refused): the stock, the cap of the order and the comparison with the invoice read it as before. « Compté » left empty means « conforme ». Old deliveries have no `on_paper`: nobody said it, so no gap is claimed.
- **RC10** — A family can be « à compter à chaque livraison » (`item_family.to_count`, changed in the settings of the families; ticked by default for tubes, valves, meters, lengths of steel). Then the number must be typed; the server refuses `DELIVERY_COUNT`.
- **RC11** — « Livré où ? »: a store, or straight « Chez ST-A » (a place of type `HOLDER`, made at the first use, never shown as a store). One truck can be divided line by line (`bon_livraison_share`); the rest goes to the place of the delivery. A cancellation gives back every place.
- **RC12** — Signed by our team, or by the subcontractor alone. In the second case the delivery is « à confirmer » by one of ours (`STOCK_CONFIRM`), who is not the person who typed it when somebody else can do it. Before that, the invoice needs a reason (`DELIVERY_TO_CONFIRM`; a company can also make it block).
- **RC13** — Paper more than accepted: « à réclamer au fournisseur », on the home page and in the list of who buys, until « C'est réclamé » with what was asked. HYDRA sends nothing by itself.
- **RC14** — Two dates: the day of the delivery (the stock moves on this day) and the moment it was typed.

Tests: `ReceptionListTest`, `TrueDeliveryTest`, `bl-form.spec.ts`, `bl-detail.spec.ts`.

## 5. Not in this step
The page of one reception has the look of the site pages (T131): it says when it cannot be loaded, and asks before a draft is given up. More than ordered: written once counted, then the buyer decides ([`livre-en-trop.md`](livre-en-trop.md)). The signature drawn on the phone waits: the photo of the signed paper replaces it.
