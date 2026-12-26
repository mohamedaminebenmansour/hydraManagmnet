# Margin per price (T39, D310)

Road step 38. The dashboard already says the margin of a chantier (`docs/modules/cash/tableaux-de-bord.md` TB11). This page cuts it, price by price, to answer **one question: on which price do we lose money?**

**Example.** The trench is sold 18 a m³ and ST-1 digs it for 21. Before the work: « Acheté plus cher que vendu », 2 000 m³ in his contract, so 6 000 TND of loss (a forecast). After 500 m³ billed: sold 9 000, paid 10 500, « perd 1 500 ».

**Why.** A chantier that earns money can hide a price that loses some. Today it is seen at the end. The figures are already in HYDRA (bordereau, contracts, décomptes, expenses with their lot): **nobody types anything more**.

## Rules
| Rule | |
|---|---|
| **PX1** One line per price | Sold − subcontractors − what we buy ourselves = what is left, HT. The losses come first |
| **PX2** The same figure | The lines add up to the margin of the dashboard, to the millime: the same décomptes, the same costs, the same days (up to the last day billed, and after the starting position). The sum is rounded, not each line |
| **PX3** Before the work | The price of the client beside the price of the contract, HT with HT, same unit. Dearer: « Acheté plus cher que vendu », and the loss on the quantity of the contract with its avenants, always called « prévision ». With several contracts, the dearest is shown. A price that the client has not signed is not compared |
| **PX4** Said before the signature | The control `SUB_PRICE_RULE` (W-03) already spoke on the contract and at each attachement. It now speaks also when the contract is marked signed: after that, a price changes only by an avenant. Warn, ask a reason or block: the company chooses |
| **PX5** What has no price | Bought for a lot, for the whole chantier, or not said (« À imputer »): lines of their own, never shared between the prices by a formula. The page says their total, and that each price earns less in reality |
| **PX7** No cost is not a gain (T209) | A price sold with not one cost linked to it says « Aucun coût écrit », without a percentage, after the prices that earn. The page counts them. Its amount stays in the total: PX2 is not touched |
| **PX6** Who | `MARKET_READ` and `COST_READ`, both, on this chantier. Otherwise the chantier does not exist for the person |

## Screen
« Marge par prix », `/couts/marge?projectId=`. Two doors: the figure « Marge HT » of the dashboard of the chantier, and a button on « Coûts par lot ». Not in the menu. Filters: state, lot, words; total of the lines found; « Exporter Excel ».
A line opens the page of the price (contracts, work, expenses), or the expenses without a price.

## Limits, written on purpose
- **Only for a client who pays us directly.** When we work under a main contractor (T26), what he keeps for himself is between the client's price and ours. HYDRA does not know it, and does not guess. The page says « Valable quand le client nous paie directement ».
- Our own workers and machines have no cost per price here: only invoices and payments count, as in the margin of the dashboard.
- A pipe counts for the price written on its invoice, not for the price where it was laid.
- Work done and not billed yet is not sold: it is in « Dépenses après ce jour » or in « Dépensé, pas encore vendu ».

## Choices made
- No sharing of the common costs: a formula would give a figure that nobody can check.
- « Reste », not « bénéfice »: the office, the taxes and our teams are not in it.
- The page is one of the costs, not a new menu.

## Code
`market/SoldByArticle` (what was billed, by price), `cash/dashboard/ClientMargin.spent` (the same costs, cut), `PriceMargin`, `PriceMarginController` (`GET /api/projects/{id}/margin`, `/export`). `subcontract/ContractProofService.sign` (PX4). No table, no migration.
Front `features/costs/price-margin*.ts`. Tests: `PriceMarginTest`, `SignedContractTest`, `price-margin.spec.ts`; story `39-margin-per-price.mjs`.

## Not in the step
The case of the main contractor (T26). The cost of our teams and machines per price (T139). A margin foreseen for the whole chantier.

## Open questions
None new. T26 waits for a real contract with a main contractor.
