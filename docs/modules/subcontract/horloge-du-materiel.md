# Spec: the clock of material, who waits for whom (T178, step 31)

> Decision **D302**, V174. Study: `docs/product/voice-and-contracts-2026-12/4-CONTRACTS.md` §6. Before it: `contrat-faits.md` (T177), `qui-apporte-quoi.md` (T165), `docs/modules/field/besoin.md` (T164).

## 1. Purpose
« You were late. — No, you were. » Neither side has a proof, so the one who shouts wins. HYDRA already has the message, the notice of the contract, the delivery and the sheets of the day.
It puts them on one line: asked on this day, the contract gives until that day, brought on this day.

## 2. Rules
- **MC1 — Who brings.** Only a thing that **we** bring by the contract (« Qui apporte quoi », else its one rule). « C'est à lui » and « à décider »: it is said, and no day is counted.
- **MC2 — The clock starts when he spoke**, not when somebody listened: `said_at` of the oldest message the request comes from, else the hour of the request. When HYDRA received it another day, both days are shown.
- **MC3 — The last day.** The day asked + the notice of the contract (T177, the answer that counts on that day), or the day he wants it if that is later. Not signed, or no notice written: no last day, and it is said.
- **MC4 — Asked too late.** « Demandé 2 jours avant, le contrat dit 10 ». We still help him; until the last day of MC3 the wait is not on our side.
- **MC5 — Brought.** The day the whole quantity is there: exit, sending to the chantier or delivery of the order; for a machine or people, the day promised; else the day of the word. A part brought: « 2 sur 3 ». An exit taken back or a
  delivery cancelled counts no more.
- **MC6 — Days on us** = from the day after the last day to the day brought, both included. Example of the study: last day 15 March, brought 19 March = 4 days.
- **MC7 — Proposed, never added alone.** On the tab « Contrat », the person who validates the work sees the sheets of these days (how many people, stopped or at work) and says yes, a part of the days, or no with a reason.
  Yes = the end of the contract moves (`sub_day_added`, cause « Notre retard »). One decision for one request; it may be changed like any other (T177).
- **MC8 — A day counts once**: two waits, or a wait and a stop for rain, on the same day move the end by one day. The proposal says how many of its days are already counted.
- **MC9 — Idle workers.** When his contract says they are paid: « 20 journées d'ouvrier à l'arrêt, à décider », from the sheets, **never an amount**: no price is written.
- **MC10 — Everybody reads the same day.** The request shows « À apporter au plus tard le 15/03 », red after it, to the storekeeper, the buyer, the chantier and the office. Nobody has one more thing to type.

## 3. Choices made without the owner (D302)
« au plus tard le », not « avant le »: the 15th itself is still in time. Calendar days (Y-07). The day a truck brings the thing to the store of the chantier is the day it is brought, even if he takes it later.
Days are proposed only when the thing is there: before that, nobody knows how many. A sheet that says nothing of him says « pas sur la feuille », not « à l'arrêt ».

## 4. Screens and touches
Tab « Contrat », « Qui attend qui »: one line per request, last first; « Ajouter 4 jours » is one touch, the two days may be changed before. « À faire »: « Jours à ajouter à décider ». Request: one line under « où elle en est ».
Site: 0 touch more.

## 5. Data and API
V174: `sub_day_added.request_id` (unique) and `idle_people`. `GET /api/subcontracts/{id}/waits` (`SUBCONTRACT_READ`), `POST …/waits/{request}/decide` (`SUBCONTRACT_VALIDATE`). `NeedRow.clock` on `/api/site-requests`.

## 6. Tests
`MaterialClockTest`: the example of §6 to the day, the other way, the thing he brings, two waits on one day, rain, a part, an exit taken back, two people at once, another company. Story `frontend/e2e/stories/31-material-clock.mjs`.

## 7. Open
Y-07 (calendar or working days), Y-09 (a lawyer). Y-10: does a message of a Friday evening start its clock on Friday, or on the next working day? Today: Friday.
