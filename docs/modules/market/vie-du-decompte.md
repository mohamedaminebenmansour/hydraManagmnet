# Spec — the life of a client bill (T88)

> Decision **D213** (`docs/plan-metier/39-ARGENT-LECONS.md` §9.3). Owner's go of 23/12/2026 (« always make the best recommendation »): each choice below is the recommended option, written here so it can
> be changed. Asked in `docs/product/planning-2026-12-22/10-HOW-IT-WORKS-TOGETHER.md` step 3. Questions left: `52` J-04 and U-04.

## 1. Purpose
An issued décompte is not money. It is filed, sometimes sent back, accepted, sent for payment, and one day paid. Today HYDRA knows « issued » and a total received: nobody can say **which** bill is late, **where**
it is stuck, or **how many days** this client really takes. This step answers the three, and gives the forecast (T65) a delay that was measured, not guessed.

## 2. The words
| State | Meaning | Who says it |
|---|---|---|
| À déposer | issued, no filing date | — |
| Déposé | filed with the client | a person, with the date |
| Renvoyé | the client gave it back, with a reason; it must be filed again | a person |
| Accepté | the client agreed with it | a person |
| Envoyé au paiement | the order to pay left (public client: ordonnateur → comptable). Optional | a person |
| Payé en partie, Payé | calculated from the money placed on it (CB4) | HYDRA |

## 3. Rules
- **CB1 — A step is a date.** Only on an issued décompte (or the starting position). Not in the future, not before the end of its period, not before the step before it. A step may be typed late, with its real date.
- **CB2 — The order**: filed → (sent back → filed again)* → accepted → sent for payment. « Renvoyé » needs a reason. A mistake is **cancelled**, never erased: only the last step, and the history keeps it.
- **CB3 — Steps change no figure.** The décompte stays frozen (MK5): a correction asked by the client is made on the next décompte.
- **CB4 — Money received goes to the oldest debt first**: the start advance, then the décomptes by number. Each receipt in the order of its date. HYDRA calculates it again each time; nothing is stored.
  « Payé » = what is left is 1 TND or less (a rounding of the bank); what is left stays shown.
- **CB5 — A person may say otherwise.** For one receipt: which bills, how much on each (the client writes it on his transfer). Their choice comes first; what they leave goes to the oldest debt. It never exceeds the receipt nor
  what the bill is worth. « Revenir au calcul automatique » in one click. A receipt cancelled in the money module takes its places away with it.
- **CB6 — A negative bill** (a correction) is money for the others: it is placed like a receipt, on the oldest debt.
- **CB7 — Nothing is lost**: money placed + money not placed = money received; what is left on the bills and the advance − money not placed = « Reste à encaisser » (MK3), to the millime. Tested on random cases.
- **CB8 — The real delay of a client** = days between the **last filing** and the day the bill was fully paid. Median of the last five bills paid that have a filing date, on all the markets of this client that the person sees.
  A median, because one bill forgotten for a year must not decide. The number of bills is always written beside it. **No paid bill with a date = « délai inconnu »**, never a guess (`52` U-04).
  The starting position is not counted: it is the sum of many bills. Also: filing → acceptance and acceptance → payment, so the slowest step is visible (J-04).
- **CB9 — Late is said, not blocked.** Two delays per market, which a person can change at any moment: answer of the client (8 days), payment after acceptance (45 days). Defaults: décret 2014-1039 art. 101 and 103
  (30 days for the order + 15 for the accountant); a reform is announced for 2027, and a private client has his contract. « Accepté » is late 8 days after the filing; the payment is late 45 days after the acceptance.
- **CB10 — Rights.** Seeing: `MARKET_READ`. Steps and delays: `MARKET_WRITE` or `CASH_DRAFT` (finance follows the payment). Placing money: `MARKET_ISSUE` or `CASH_DRAFT`. Always with the chantier.
- **CB12 — The client paid less (T451).** When he pays less than what is left, HYDRA says how much is missing on which décompte before the entry, and the reason is kept as a step `SHORT` (penalty, error, tax:
  a note is required). It changes no figure and no state: what is missing stays owed until a décompte corrects it.
- **CB11 — A bill that waits for us is said (T314).** « À émettre »: a draft with quantities, for who may issue. « À déposer »: issued and never handed in, or sent back by the client, for who may write its steps (CB10).
  Home page and « Mes actions » give the same number, late after 7 days. Not asked when the money came (1 TND or less is left), nor when a later bill is already with the client. Only place: `hydra_bill_waits` (V210).

## 4. Example (test `BillLifeTest`)
Advance 2 500; n°1 net 8 150,850 filed 05/03; n°2 net 14 490,400 filed 04/04. Receipts: 2 500 on 10/01, 8 000 on 20/04, 5 000 on 15/05.
Advance paid by the first. The second leaves 150,850 on n°1. The third closes n°1 on 15/05 (71 days) and puts 4 849,150 on n°2: left 9 641,250 = « Reste à encaisser ».

## 5. Data (V107)
`mkt_bill_step` (décompte, kind `FILED`/`RETURNED`/`ACCEPTED`/`SENT`/`SHORT`, date, note, who, cancelled) · `mkt_receipt_place` (receipt, décompte or null = the advance, amount): only what a person said ·
`mkt_market.accept_days`, `pay_days`. Company isolation and history on both. `cash_movement` is read, never written.

## 6. API and screen
`GET /api/markets/{id}` carries it all (`life`), so the page reads one state of the market. `POST /api/markets/decomptes/{did}/steps` · `DELETE /api/markets/steps/{sid}` · `PUT /api/markets/{id}/receipts/{movement}/places` (empty list = automatic) · `PUT /api/markets/{id}/delays`.
- Market page, tab « Décomptes »: each bill with its state, what is left, and how late. The bill picked shows its chain of dates and **one** button, the next step (date = today): 2 clicks. The other steps are under it.
- Tab « Encaissements »: under each receipt, the bills it pays. A click opens the panel to change it.
- Tab « Compte »: « Ce client paie en 62 jours après le dépôt (médiane de 4 décomptes payés) », or « délai inconnu » and what is missing.

## 7. Not in this step
The forecast (T65). A line on the home page and in the morning e-mail for a late bill: after T81 is merged. The paper of the filing (stamped copy) goes in the documents of the chantier. Interest for late payment (art. 103).
