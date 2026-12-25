# Spec — One form in a panel, « Où c'est allé », and the chain (T71)

> Decision **D201** (`docs/plan-metier/39-ARGENT-LECONS.md` §9.3). Design study of December 2026: `1-COMPONENTS.md` §11, `4-ONE-TRUTH.md` gaps 1 to 3. The owner delegated the
> choices: each one is the recommended option, written here so the owner can change it.

## 1. Purpose
The money form opened as a page from most places, and the person lost the list. After sending, nobody said where the money went, so it was checked a second time. And each page showed
a part of the way from the order to the bank.

## 2. Rules
- **CH1 — One form, above any page.** Every link to `/tresorerie/operations/new` opens the panel (`inPanel` on the route). Opened directly, in another tab or from an e-mail, it stays a page. Never a
  second form (T21). « Opération » is at the top for who has `CASH_DRAFT`; on a phone it is a tile of the home page.
- **CH2 — « Où c'est allé ».** After sending: each account with its sign, the chantier that takes the cost, what the invoice still owes, a missing document. In the future while it waits.
  Never a balance. If this read fails, the payment is still said as sent.
- **CH3 — The page behind reads its figures again** when the panel closes after money was written, except a page with typing not sent.
- **CH4 — The chain**: Commande → Livraison → Facture → Validation → Paiement → Banque, on an order, an invoice and an operation. One request (`ChainQuery`). A missing step is grey, with a word. The step that
  waits is orange and names the person, or the role when nobody is named.
- **CH5 — Rights, step by step.** A step that the person may not open is **absent**: neither shown nor said to be missing. For money the right `CASH_READ` is asked besides the chantier.
- **CH6 — Reads only.** The chain has no table: it is calculated from the links that exist.

## 3. API and tests
`GET /api/chain/payments/{id}` (`CASH_READ` or `CASH_DRAFT`), `/invoices/{id}` (`INVOICE_READ`), `/orders/{id}` (`PURCHASE_READ`). No table, no new right, no migration.
Tests: `cash/chain/ChainTest`, `chain.spec.ts`, `shell-operation.spec.ts`.

## 4. Not in this step
The chain on a reception, a site ticket and a contract: done by « Le dossier » (`dossier.md`, T159). A panel that does not block the list (design study §8).
