# Spec — the client money that is still to come (T65)

> Decision **D217** (`docs/plan-metier/39-ARGENT-LECONS.md` §9.3). Owner's go of 23/12/2026 (« always make the best recommendation »): each choice below is the recommended option, written here so it can be
> changed. Reads the life of a bill (`vie-du-decompte.md`, T88) and feeds « Prévision » (`docs/modules/cash/prevision-13-semaines.md`). Questions left: `52` J-04, U-04, N-03.

## 1. Purpose
The forecast knows every exit and almost no entry: the client bills were typed again by hand, at a date somebody hoped for. HYDRA already knows what is left on each bill and how many days this client really takes.
It puts the bills in the 13 weeks by itself, **and says plainly which money has no date**. The money kept by the client (retenue de garantie) and the money blocked for a caution come back only if somebody asks: they get a date too.

## 2. Rules
- **AA1 — What is expected.** On each market the person sees: what is left on the start advance and on every issued décompte (T88, CB4), when more than 1 TND. A draft counts nothing. A paid bill leaves by itself.
- **AA2 — The date, in this order.** (a) « Attendu le », said by a person. (b) Last filing + the real delay of this client (median, CB8). (c) Otherwise **« date inconnue »**. Never the delay of the contract, never a guess (`52` U-04).
- **AA3 — Why there is no date** is written on the line: « pas encore déposé », « renvoyé par le client », « délai de ce client inconnu », « avance pas encore reçue », « date passée ». Each says what to do.
- **AA4 — Money without a date is not in the weeks.** It is a list of its own, with its total, and the first sentences of the page say it. A forecast that counts it would hide a hole; one that hides it would lie.
- **AA5 — A date that has passed is no longer a date.** An exit in the past stays in week 1 (PV4) because it is still to pay. An entry in the past did not arrive: counting it this week, every week, would show money that is not there.
  It goes to the list without a date, « attendu le 12/12, pas reçu ».
- **AA6 — A bill sent back loses the date a person said before.** The new filing gives a new one.
- **AA7 — Counted once.** A receipt already entered with a later date is « déjà saisi »: it already pays the bill (CB4). A receipt of this client waiting for its visa is « en circuit »: its amount is taken off the oldest expected line.
  A line typed by hand on a chantier whose bills are now read is kept, and the page says « vérifiez que ce n'est pas compté deux fois »: HYDRA does not delete what a person typed.
- **AA8 — Retenue de garantie.** To recover = what the issued décomptes kept − what came back. Date: said by a person, else final acceptance + 4 months (décret 2014-1039, art. 111). No acceptance date = « date inconnue ».
- **AA9 — The retention that came back.** The person marks the receipt « c'est la retenue de garantie ». It then no longer pays the bills, and « Reste à encaisser » stays right. The whole receipt, or nothing. Never more than what was kept.
- **AA10 — Cautions.** A register per market: kind (provisoire, définitive, avance, retenue, autre), bank, amount, **money blocked** (0 for a bank guarantee that holds no money), date to recover, date recovered. Only the blocked money is an entry of the forecast.
  A caution without blocked money is still followed: it costs a commission until its « mainlevée ».
- **AA11 — Rights.** Seeing: `MARKET_READ`, with the chantier. Dates and cautions: `MARKET_WRITE` or `CASH_DRAFT`. Marking a receipt: `MARKET_ISSUE` or `CASH_DRAFT`. In the forecast: only the markets the person sees; without `MARKET_READ` the page says that the client bills are missing.

## 3. Example (test `MarketComingTest`)
Today is day 0. The client paid n°1 in 60 days (one bill measured). n°2, left 8 000, filed 20 days ago → expected in 40 days (week 6 or 7). n°3, left 5 000, not filed → without a date. Retention kept 3 000, final acceptance 100 days ago:
+ 4 months → in about 20 days. Caution définitive 6 000 with 1 500 blocked, to recover in 30 days → 1 500 in the forecast. The weeks receive 8 000 + 3 000 + 1 500; the list without a date shows 5 000.

## 4. Data (V110)
`mkt_expected_date` (market, décompte or null = the advance, date, note, who, cancelled) · `mkt_retention_back` (receipt marked) · `mkt_caution` · `mkt_market.final_acceptance_on`, `retention_on`. Company isolation and history on all.
Everything else is calculated each time (`market/ExpectedMoney`, pure). `cash_movement` is read, never written.

## 5. API and screens
`GET /api/markets/{id}/coming` · `PUT …/{id}/expected` `{billId, day, note}` (day null = back to the calculation) · `PUT …/{id}/retention` `{finalAcceptance, expectedOn}` · `PUT …/{id}/receipts/{movement}/retention` `{yes}` ·
`POST …/{id}/cautions`, `PUT /api/markets/cautions/{cid}`, `DELETE /api/markets/cautions/{cid}?version=`.
- Market page, new tab « À recevoir »: the advance and the bills still to come, each with its date or the reason there is none, and « Donner une date » (3 clicks from the market); the retention (kept, recovered, to
  recover, date); the cautions. Tab « Encaissements »: the panel of a receipt has « C'est la retenue de garantie ».
- « Prévision »: two sources more, « Décompte client » and « Retenue ou caution »; the block « Argent attendu, sans date » opens the market. Excel: a sheet « Sans date ».

## 6. Not in this step
A receipt that is partly the retention and partly a bill (enter two receipts). The end date of a bank guarantee as a reminder in the morning e-mail. The money the main contractor owes us (T26). Late interest (art. 103).
