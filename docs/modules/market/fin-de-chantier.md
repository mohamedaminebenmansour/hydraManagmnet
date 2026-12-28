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
| FC8 | **One date** (T349, D355): `mkt_market.provisional_acceptance_on` is the only place of the réception provisoire. The contract card shows it and changes it with the same rules (`MarketClosing.provisional`); it stops the clock and the penalty (DA6). Never add it to another table |
| FC9 | A décompte that adds works while its period ends after the réception provisoire asks a reason (`BILL_AFTER_ACCEPTANCE`, `docs/modules/platform/controles.md`). It is not blocked: a last bill is normal |

API: `GET` and `PUT /api/markets/{id}/closing`. Table: `mkt_market.provisional_acceptance_on`, `warranty_months` (V186). Audit: `MARKET_ACCEPTANCE_SAID`. Code: `market/MarketClosing.java`, `features/market/closing.component.ts`. Tests: `MarketComingTest`, `DelayTest.oneDateOfAcceptance`, `MarketTest.worksAfterTheAcceptance_askWhy`, `closing.spec.ts`.
