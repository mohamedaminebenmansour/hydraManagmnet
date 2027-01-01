# « Égal ou pas ? » (T412)

`/egal`, a button of « Marchés clients » and of « Sous-traitants ». For who reads them: `MARKET_READ` or `SUBCONTRACT_READ` on the chantier, each person for the half they may read, and the page says which half.
It answers one question at the end of the month: **does the chantier, the papers and the money say the same thing?** If not: which line, how much, and where to open it. It changes nothing and keeps nothing.

| Rule | |
|---|---|
| EG1 | Two things are weighed. **The work**: the quantities accepted on the chantier until the chosen day, beside the papers validated (attachements) or issued (décomptes) until that day. **The money**: what the papers ask, beside what is paid or received, **today** |
| EG2 | Not one gap is hidden: no tolerance, not one millime. Same unit only, never a conversion |
| EG3 | « Pas égal » = somebody must look: work accepted on no paper; more on the paper than on the chantier; work that nobody gave to a subcontractor; work in no line of the market; paid more than the papers; a payment to a subcontractor without a contract here; an amount tied to a contract that nobody decided |
| EG4 | « En attente » is normal and is **not** a difference: what is left to pay or to receive, a payment that waits for its approval, an advance not yet taken back, the retention. The page says how much |
| EG5 | « Pas comparé »: the chantier says nothing of a line that is on the papers, or two lines of the contract have the same article. Said, never counted as 0. Nothing different but something not compared = « Pas tout comparé », never « Égal » |
| EG6 | The line that makes the difference comes first, the largest amount before. The amount is the gap × the price of the contract, before tax |
| EG7 | The figures are those of the pages of the contracts (the same code). Entries still to verify are counted beside, with a link: they are not in the comparison |

**Example.** 126 m of pipe accepted, 126 m on the attachement n°1, and 10 m typed from memory on a second one: « Pas égal. Une ligne fait la différence : Conduite, ST-1 », − 10 m, − 1 185,000 TND HT. It is played in `mois-joue.md`.

Code: `draft/Scales` (pure), `draft/SiteEqual`, `draft/SiteEqualController` (`GET /api/month-equal`, `/export`), `market/MarketWeigh`, `subcontract/ContractWeigh`, `common/Weighed`. No table.
Screen: `features/draft/month-equal.component.ts`. Tests: `ScalesTest`, `SiteEqualTest`, `month-equal.spec.ts`, robot `frontend/e2e/stories/409-the-month.mjs`.
Not done: a line in « À faire » each month (« Papiers du mois » already leads to the work); the suppliers (their invoices have their own controls).
