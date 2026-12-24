# Spec — the list « Tiers » (T75)

> Decision **D205** (`docs/plan-metier/39-ARGENT-LECONS.md` §9.3). Design study of December 2026, step 6 (« Argent »): the first value of this page is what we owe. The owner
> delegated the choices: each one is the recommended option, written here so the owner can change it.

## 1. Rules
- **TI1 — One amount.** « Factures à payer » = what is left on the validated invoices of the party (`facture_balance`), the same lines as « À payer ». The total of the list and the
  total of « À payer » are equal (`PartyListTest`). « Ses factures à payer » on the party opens those lines.
- **TI2 — The right of « À payer »** (`CASH_SUBMIT`), on the chantiers this person sees. Without it the columns, the filter and the order by debt are absent: nothing says who we owe.
- **TI3 — The most first**, then by name. « En retard » when the first due date is passed. The total is the total of the filtered lines, not of the page.
- **TI4 — No second record of the same company (CEN-05)**: « Nouveau tiers » looks for it first, as before; creating anyway needs a reason, and the same tax number is refused.
- **TI5 — The page of a third party shows the side that exists** (T126), decided by the server (`PartyMoneyQuery`: `receives`, `pays`). A client contract (`mkt_market`, not
  archived) or a validated receipt: « Total encaissé », number, last date and « Encaisser ». A supplier, a subcontractor or somebody we paid: « Total payé » and « Payer ce tiers », as
  before. Both: both. Nothing known: as a supplier. A cancelled operation and its reversal count on no side; only the money and the contracts this person sees.

Example: ST-1 has an invoice of 1 000 due 5 days ago, one of 500 due in 20 days, and a draft of 9 000. The list says 1 500,000, « En retard ».

## 2. What it does not say
What a subcontractor is owed by his contract is on « Sous-traitants » (`left`, his attachments): adding the two could count the same work twice. The page counts invoices only, and its
label says so.

## 3. API and tests
`GET /api/parties/list`, `/api/parties/list/export` (`CASH_READ`). No table, no new right, no migration. Tests: `cash/payable/PartyListTest`, `parties.spec.ts`.
TI5: `GET /api/parties/{id}/cash-summary` (`CASH_READ`), tests `cash/PartyMoneyTest`, `party-detail.spec.ts`.
