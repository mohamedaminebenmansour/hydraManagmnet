# Try to break the money pages (T439, ROAD-15 step 19)

Played on 02/01/2027 on a real server, a real database and a real browser, with invented people and amounts. What must happen was written before each act.
Stories: `frontend/e2e/stories/439-press-twice.mjs`, `439-break-the-money.mjs`, `439-new-year.mjs` (with `clock.sh`), `439-large-company.mjs`.

## What was tried
| Act | What HYDRA does | Result |
|---|---|---|
| A whole month, each saving sent two times at the same moment | One thing is made. The second sending is refused: « C'est déjà enregistré » | **Corrected** for an order and its line, a planned payment, a price request, an offer, a supplier, a line of a batch; the payments were already right |
| Two people pay the same invoice in full, together | One goes, the other is refused: « déjà entièrement payée ou en cours de paiement » | Right |
| One visa given and refused at the same moment | One of the two counts, the other person reads « déjà traitée par une autre personne » | Right |
| The last visas are given while the gérant cancels | Cancelled, or paid and the cancelling refused; never both | Right |
| A box holds 100, two people take 80 each | The second visa is refused, the box never goes under zero | Right |
| The network is cut after the sending, the person presses again | The page says it, one payment exists | Right |
| The payment page was opened yesterday | It said « Aujourd'hui » and **sent the day of yesterday**. Now the proposed day follows; a day chosen by the person never moves | **Corrected** (payment, invoice, order, batch) |
| A right removed, an account closed, while the page is open | Refused at once, nothing written | Right |
| The month is closed while a payment of this month is saved, or waits for its visa | Before the closing, or refused with the name of the month | Right |
| The night of the new year, 20 minutes after midnight in Tunis | The bon is BP-2027-0001; a payment of 31/12 written in January takes the next number of 2026; the account does not move; December + January = the two together | Right |
| December closed, then a payment of December cancelled | The correction is dated after, the closed month does not move | Right |
| A company with 104 000 records | « À payer » 5,0 s → 2,0 s, « Tiers » 4,9 → 1,8, dashboard 7,7 → 4,1, home 3,9 s, the other money pages under 3 s, a payment 0,1 s | **Corrected** |
| « Coûts par lot » with money taken back from a subcontractor | It said « dont 187 % à un article ». A share is now asked of all that is written, and stays under 100 % | **Corrected** |

## Rules for a new writing
1. **One press has one number.** The web page sends `X-Press`; the service that makes a thing without a key of its own calls `PressOnce.check(...)` first. Two equal orders made on purpose stay possible: they are two presses. The numbers are kept 7 days.
2. **A date proposed by HYDRA** is `dayOfNow()` (`shared/forms/day-of-now.ts`), never `signal(today)`: a page can stay open all night.
3. **What is owed** is the longest calculation of HYDRA. Read `payable` once for a page, with the totals beside the lines (`PayableQuery.soon`, `count(*) over ()`), never once for each figure.
4. A test that writes a date near today must hold on 1 January and on the first of a month: numbers start again, « this year » is short.

## What was not tried
A real phone (T397), two servers at the same time, a disk that is full, and more than 104 000 records.
