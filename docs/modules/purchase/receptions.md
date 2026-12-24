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
- **RC6** — The quantity proposed is **what is left**, never the whole order again (`GET /api/receptions/left?orderId=`, both `STOCK_MOVE`, no price). More than what is left is said before it is sent; the server refuses it too.
- **RC7** — « Recevoir » creates and posts in one press. « Garder en brouillon » is for who must count again. If the second step is refused, the draft stays and the reason is said.
- **RC8** — No order: the form sends to « Photo d'une livraison », the office does the reception. The storekeeper (`STOCK_ADMIN`) opens this form from « Accueil », also without the right to read the orders.

Tests: `ReceptionListTest`, `bl-form.spec.ts`.

## 5. Not in this step
The page of one reception has the look of the site pages (T129): it says when it cannot be loaded, and asks before a draft is given up. A reception sent again after a cut can leave one unused draft: it changes no stock, abandon it.
