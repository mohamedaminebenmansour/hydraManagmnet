# « À payer »: one list of what is due, the same total everywhere (T149, D275)

**One question, one figure: how much does the company owe?** Before, « À payer » listed invoices only, so the validated work of a subcontractor whose invoice had not come was written on their account and nowhere else.

## Rules
| Rule | What HYDRA does | Where |
|---|---|---|
| AP-1 | One view, `payable`, says what is owed (MP-05). « À payer », « Tiers », « Prévision », « Accueil » and the dashboard read it; none of them calculates | V150, `cash/payable/PayableQuery` |
| AP-2 | Two kinds of line: `INVOICE`, a validated invoice with something left; `SUBCONTRACT`, validated work whose invoice has not come | view `payable` |
| AP-3 | Never twice: an invoice joined to its work takes the place of the work. An invoice nobody has joined yet is taken off the line of its account until somebody answers | view `payable`, `hydra_sub_left` |
| AP-4 | What is not known is « — », never 0. Work without an invoice has no due date | `PayableQuery.Row` |
| AP-5 | A press on a line opens « Demander le paiement », filled. The panel opens « D'où vient ce chiffre »: the invoice, or the account (MP-06) | `pay-panel.component` |
| AP-6 | « Prévision » shows the same total in one sentence, and the part that falls after its 13 weeks | `Plan.toPay`, `toPayLater` |
| AP-7 | « On nous doit »: décomptes, advances, retentions and blocked cautions the clients have not paid or given back, what is late first. Same lines as « À recevoir » of each market | `market/MarketOwed`, `GET /api/markets/owed` |

- Rights: « On doit » `CASH_SUBMIT`, « On nous doit » `MARKET_READ`, each on the chantiers of the person.
- « Prévision » follows `CASH_READ`. A person whose two rights cover different chantiers sees two different totals: each is right for what the page shows.
- Work without an invoice enters « Prévision » 30 days after today, marked « échéance supposée ».

## Short plan (as built)
- Data: V150, one view. No new table, nothing stored twice.
- Back: `PayableQuery` is the one reader; `ForecastQuery` and `PartyListQuery` join the view.
- Front: `features/cash/payable/` (three tabs: « On doit », « On nous doit », « Payé sans facture »), `money-card`, `forecast`, « Tiers ».
- Touches: asking for a payment from the list, 2. From « Accueil » to the list, 1.
- Tests: `PayableTest` (four pages, one total, to the millime), `MarketComingTest.owedToUs_oneListForAllTheMarkets`, `SubInvoiceTest`, `payables.spec.ts`.

## Not done
- A press on a décompte whose date went by opens it on its market, where « Relancer » writes the letter (T191, `docs/modules/letter/relancer.md`). Any other line opens « Argent attendu », where the date is kept.
- Salaries, taxes and typed forecasts stay in « Prévision »: MONEY-PLAN puts invoices and subcontractors first.
