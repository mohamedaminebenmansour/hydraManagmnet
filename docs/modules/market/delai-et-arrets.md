# Spec — the contract card, its clock and the work stops (T94)

> Decision **D232** (`docs/plan-metier/39-ARGENT-LECONS.md` §9.3). Owner's go of 23/12/2026 (« make it flexible if something can change », « code only what you are sure of »). Comes from `docs/plan-metier/54` R-54-01 and
> R-54-02. Questions left, each with its default: `52` part V. Next steps: the letter register (T95), then the money to claim (R-54-12).

## 1. Purpose
Nobody can say today when a contract ends. The dates are in service orders, the lost days are in people's heads, and the penalty is discovered on the last bill. HYDRA answers three questions on one page: **when does it end, what does one day late cost,
which lost days did we forget to ask for**. The site says « stopped » in one minute with a photo; the office asks the client; only the client's paper moves the date.

## 2. Rules
- **DA1 — The end.** The delay starts the day of the start order, or the day after (a choice of the contract). End = start + delay − 1. In months: the same day of the later month, − 1.
- **DA2 — The papers make sense together.** One start, no stop before it, no restart without a stop. A paper is never corrected: it is cancelled with a reason and written again. A cancellation that breaks the series is refused, with the reason.
- **DA3 — Only a paper of the client moves the clock**: a service order (start, stop, restart) or an avenant (days added). A stop declared on site never does. Ongoing stop order: each day adds a day.
- **DA4 — The hope is said apart.** « Si le client accepte aussi les arrêts en attente : 29/01/2027 ». Days counted once, even when two stops overlap; days already given are not counted again.
- **DA5 — The penalty** = days late × rate (‰ per day) × amount, never above the cap (%). Amount = the one typed on the card, else the market excluding tax. Without an amount no penalty is shown. The day the cap is reached is shown: from there the client may terminate.
- **DA6 — Réception provisoire** stops the clock and the penalty. It is the date of « Fin de chantier », not a second one (FC8 of `fin-de-chantier.md`, V202). A day still to come stops nothing yet.
- **DA7 — Declaring a stop**: site, cause, first day, and if known the last day, the place, the rain or wind figure, a photo. Sent twice from a bad network, it is saved once (the phone gives the id).
  Two stops of one chantier on the same days are accepted (two places, two causes) and said on both: « Vérifiez que ce n'est pas un doublon ». The clock counts each day once (DA4).
- **DA8 — Then the office**: request made to the client (date, letter number, stamped paper), then accepted by a paper, or refused with the reason. The last step can be undone. A cause that gives no day (« à notre charge ») is kept, but nothing is asked.
- **DA9 — What is late.** To ask before: first day + n days. Answer awaited: request + n days. Both on the home page, with the missing proof: photo or journal, figure of the weather, stamped request.
- **DA10 — Nothing fixed in the code.** Days to ask, to answer, for reservations, the two alerts, the usual penalty and cap, the usual start, the causes and « a request without proof: warn or block » are settings of the company. They fill a new card.
  A saved card keeps its own figures: a contract does not change because a setting did.
- **RO1 — An order is read in time** (T349, D355). A service order waits on the home page of who writes the market until somebody writes reserves or says « Pas de réserves ». Both can be changed. Last day = received + the days of the card, else of the company.
  Once that day has passed nothing is asked: a reminder that comes too late helps nobody. An avenant is signed by both: it is not asked.
- **RO2 — In the last five days it comes first**, « À faire vite » (never « En retard »: the day has not passed).

## 3. What the law says, and what we did not find
Checked on 23/12/2026 on the text of decree 2014-1039: the delay changes only by avenant (art. 83); a delay caused by the public buyer can give an indemnity, on a costed request with proofs (art. 86); subcontracting needs the buyer's written
approval (art. 88, the `sub_approval` box of the card). Usual in the contracts we read: calendar days, 1 ‰ per day, cap 5 %, rain written in the journal de chantier.
**Not found in a sure source**: a general number of days to ask for a stop or to write reservations on a service order. 15 days is a setting, not a law: read the CCAP.

## 4. Example (tests `DelayClockTest`, `StopRulesTest`, `DelayTest`)
Delay 180 days, start order of 16/07/2026, starts the day after: 17/07/2026 → first end **12/01/2027**. Stop order of 14/09, restart of 20/09: 6 days → **18/01/2027**. An avenant gives 8 days → **26/01/2027**.
Amount 1 200 000, 1 ‰, cap 5 %: one day late costs 1 200, at most 60 000, reached after 50 days late, on 17/03/2027.

## 5. Data (V122)
`mkt_delay_setting` (one row per company) · `mkt_stop_cause` · `mkt_contract_card` (one per market) · `mkt_stop`, `mkt_stop_file` · `mkt_service_order`. Company isolation and history on all. The end, the days left and the penalty are
**never stored**: `DelayClock` (pure) calculates them each time. This module writes no money.

## 6. Rights, API and screens
Seeing the clock: `MARKET_READ` with the chantier. Card, papers, request, answer: `MARKET_WRITE`. Declaring a stop and adding a photo: `STOP_DECLARE` (Gérant, chef de projet, conducteur, chef de chantier, ingénieur). No amount is sent to who only has `STOP_DECLARE`.
`GET /api/markets/{id}/delay` · `PUT …/card` · `POST …/orders`, `…/orders/{oid}/cancel | reserves | file` · `/api/stops` (list, Excel, declare, edit, request, refuse, undo, cancel, files) · `/api/stops/settings`, `/api/stops/causes`.
- « Chantiers » → « Arrêts » (`/arrets`): the list, « Déclarer un arrêt » (2 clicks from the menu of the phone), « Règles » for who may change them.
- Market page, tab « Délai et arrêts » (`?onglet=delai`). List of markets: column « Délai ».
- Home: « Délai de marché : la fin approche ou est dépassée », « Arrêts de chantier à faire suivre au client », « Ordre de service à lire : réserves ou non » (`ORDER_RESERVES`, `mkt_service_order.no_reserve_at`, V202).

## 7. Not in this step
The rain read from a weather service. A daily sheet required every day. The indemnity of art. 86 and the other money to ask for (R-54-12). Several lots with different delays in one market. Offline declaration on the phone.
