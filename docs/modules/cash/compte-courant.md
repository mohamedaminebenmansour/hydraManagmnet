# Spec — Paid by a partner or by a sister company (T37, lesson A12)

> Lesson: `docs/core/FIELD-LESSONS.md` A12. Decision **D180** (`39` §9.3). Written on the owner's words of 22/12/2026 (« do the 6 next step automatically and always
> as expert take best recommendation »): each choice is the recommended option, written here so the owner can change it.

## 1. Purpose
Payments were made from a partner's personal account, and from one company for another company's cost. Typed as « our bank », the bank is wrong. Not typed, the chantier looks
cheaper than it is and the partner is never paid back.

## 2. What was refused
- **A label on the payment** (« argent de l'associé », already in the list of money types): it books no debt and leaves no balance (`QUI-FAIT-FOI.md`).
- **A second ledger for debts**: two truths. A current account is a pocket of the same ledger, so number, approval, bon, lock and reversal already work.

## 3. Rules
- **CC1 — A current account is a pocket whose balance is a debt.** Negative: the company owes. Positive: the company is owed. For a partner or for a sister company.
- **CC2 — Paying from it is a normal payment**: same approval, same bon, a real cost of the chantier. « Not enough money » is never said: there is no money in it.
- **CC3 — Giving it back is a transfer** from the bank to it: the debt goes down and the cost is not counted twice. A partner who lends money: a transfer the other way.
- **CC4 — It is never our cash.** Banks, boxes, « argent disponible », forecast, low-balance alerts and counts ignore it. The dashboard says the debt on its own line; « Où va
  l'argent » says it beside the accounts, and its control law still gives zero.
- **CC5 — A partner who would owe the company is a warning**, with « vérifiez avec votre comptable »: the tax and legal treatment is the accountant's (open question K-17). If the bank
  did pay it, it must be written, so it is not refused.
- **CC6 — Who**: created with `CASH_POT_MANAGE`; its balance needs `BANK_READ`, like a bank. Who prepares a payment sees its name only.
- **CC7 — A large transfer to a current account is sent by the gérant** (D354, `cash/ledger/PartnerTransfers`): above the limit of the company, 5 000 TND at the start, changed in « Règles de la
  trésorerie ». The limit is compared with the total to this account: 30 days back and everything to come. Below it, nothing changes. A reversal follows the same rule. The gérant finds the draft in « Mes actions ».
- Not here: sharing profit with partners (a decision of the assembly, not a cost), and the mirror entry in the sister company's own HYDRA.

## 4. Data, API, tests
V97: `cash_pot.type` CURRENT, `cash_pot.current_of` (ASSOCIATE, COMPANY). `POST /api/cash/pots/current`. Code: `cash/ledger/CurrentAccounts`,
`features/cash/current-account-dialog.component`. V200: `company_profile.partner_transfer_limit`, function `hydra_partner_above`. Tests: `cash/ledger/CurrentAccountTest`, `PartnerTransferTest`, `current-account-dialog.spec.ts`.

Click budget: finance, paid by a partner: the same as any payment, one account to choose.
