# Spec — One price per supplier and article (T37, lesson A9)

> Lesson: `docs/core/FIELD-LESSONS.md` A9. Decision **D172** (`39` §9.3). Written on the owner's words of 22/12/2026 (« make the 6 steps automatically and
> always take best action as expert »): each choice is the recommended option, written here so the owner can change it.

## 1. Purpose
The same sand, from the same supplier, was paid at two prices on the same days. Nobody saw it, because each order was read alone.

Found while building it: the form « Nouveau bon de commande » asked neither the supplier nor the price, although the server stores both. Without them the visa per supplier
(D138), the price check of an invoice (D157), « Reçu, pas encore facturé » and the cost of the chantier had nothing to work with for an order typed on the screen.

## 2. Rules
- **PF1 — The form asks them.** Supplier and unit price HT per line. A missing one is **said, never blocking**: a small company may order by phone first.
- **PF2 — Known price.** The price given by the same supplier, for the same article **and unit**, in a confirmed order or a validated invoice. In force on a day = the last
  one before or on this day; when there is none, the first one after. No price list to maintain: the documents are the list, their date is the validity date.
- **PF3 — Said, never applied alone.** Another price is shown with its document, its date and the gap in %; « Le même jour » when it is the same day. With no price typed,
  « Reprendre ce prix » copies it in one tap. A price that goes down is also said: it may be another quality.
- **PF4 — Who confirms sees it too.** The page of the order shows price, amount, total HT and the same warning. The total is « — » while one price is missing.
- **PF5 — Rights.** `PURCHASE_READ`; only prices of the chantiers the person sees. Another company: nothing.

## 3. Example
Order of 18 m3 at 49,000; the same supplier had 45,500 the same day (BC-2026-0031): « Le même jour, ce fournisseur avait un prix de 45,500 TND par m3 (…). Soit +7,7 %. »

## 4. Effect to know
An order now has an amount, so the visa from 5 000 TND (D135, D138) really starts for orders typed on the screen.

## 5. Not covered
A draft order still cannot be edited on the screen (cancel and enter again). A price agreed for a period without any order (contrat-cadre). Transport or quality inside
the same article: create two articles.
