# The money form beside the page, and « Où c'est allé » (T69)

| Rule | What | Where |
|---|---|---|
| OC1 | Every link to `/tresorerie/operations/new` clicked in HYDRA opens beside the page; no page has to know it. Opened directly, in a new tab or with « back », it is a whole page | guard `besideThePage` |
| OC2 | One form only (T31): the panel shows `app-operation-form`, never a copy | `money-panel.component.ts` |
| OC3 | After saving, the panel answers: what was saved, what to check, where it went. « Terminé » reads the page behind again | same |
| OC4 | The path: order, delivery, invoice, visa, movement, account, chantier. Read from what exists, nothing stored | `cash/operation/MoneyChain`, `GET /api/cash/movements/{id}/chain` |
| OC5 | A link the person has no right to open is a text. An operation he may not see is « introuvable » | `MoneyChainTest` |
| OC6 | A bank payment stays « en attente » until the bank file shows it (`bank_seen`) | same |

The strip `hydra-chain` (`shared/ui/chain.component.ts`) knows no money: an order or a contract may use it with its own steps.
No migration. Tests: `MoneyChainTest`, `money-panel.spec.ts`.
