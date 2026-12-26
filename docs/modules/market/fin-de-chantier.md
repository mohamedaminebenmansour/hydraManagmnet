# Fin de chantier (T236, D316)

**Who and why.** The gérant, the finance and the chef de projet: the last 10 % of a market is lost because nobody holds the list. One tab « Fin de chantier » on `/marches/:id`.

| Rule | What |
|---|---|
| FC1 | Eight steps in their order: essais, réception provisoire, PV, réserves, décomptes payés, réception définitive, retenue, cautions. Each says « Fait », « À faire » or « Attend » (nothing to do before a day) |
| FC2 | Nothing is typed twice: tests come from Essais, réserves from Signalements, money from « À recevoir », the PV from the documents of the chantier (type PV de réception) |
| FC3 | Three facts are said by a person: réception provisoire, délai de garantie in months, réception définitive (the same date as « À recevoir »). HYDRA gives no legal delay for the guarantee |
| FC4 | Réception définitive becomes « À faire » the day provisoire + délai is passed |
| FC5 | « Encore dehors » = what is issued and unpaid + the retention left + the money blocked by cautions |
| FC6 | Reading: `MARKET_READ`. Dates: the rights of « À recevoir » (`MARKET_WRITE` or `CASH_DRAFT` on this market). The réserves are shown only with `TICKET_READ` |
| FC7 | Without a date, réception provisoire is « Attend » until 90 % of the market is billed, then « À faire ». The part billed is written |

API: `GET` and `PUT /api/markets/{id}/closing`. Table: `mkt_market.provisional_acceptance_on`, `warranty_months` (V186). Audit: `MARKET_ACCEPTANCE_SAID`. Code: `market/MarketClosing.java`, `features/market/closing.component.ts`. Tests: `MarketComingTest`, `closing.spec.ts`.
