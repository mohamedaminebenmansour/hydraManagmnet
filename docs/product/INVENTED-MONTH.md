# One invented month (T199, 26/12/2026)

**Why.** Each part of HYDRA has its story. No story said that a whole month, with people who make mistakes, ends with the right figures. This one does: one company, two chantiers, eight roles, 1 November to 1 December 2026, from the first sign-in to « Valider le mois ».
Beside it, an office person writes the same money in an Excel, as today. The two must agree **to the millime**.

## Rules
| # | Rule |
|---|---|
| IM1 | Everything is invented: SOC-A, chantiers Alpha and Beta, ST Ali, ST Sami, two suppliers, one client. No real name, amount, RIB or paper. |
| IM2 | The clock really moves: server and database live on the day of the story (`clock.sh`, with libfaketime). Nothing is dated by hand in the database. |
| IM3 | The Excel is written with the figures of the **papers** (`wrote(…)` in the story). It never reads HYDRA. |
| IM4 | After each act on money, the balances of the bank and of the two boxes are compared with the Excel. |
| IM5 | At the end `month/compare.py` makes the .xlsx, reads it with `tools/controle/convert.py`, analyses it with `analyse.py`, and compares each account (in, out, balance), each chantier (spent, received) and each subcontractor (work, paid, left). One millime of difference = the script fails. The Java reader of HYDRA reads the same file (`ControleExcelDumpTest`): line by line it is identical to `convert.py`. |
| IM6 | A mistake is right when HYDRA refuses it, or says it **before** the harm, or lets a person correct it without losing the trace. |
| IM7 | A line marked `fault` is corrected in T200, with a test that failed first. The story keeps the line: it must become OK. |

## Play it again
Linux, PostgreSQL 16, Java 21, Node 22, Python 3 with `openpyxl`, and the package `faketime`. The server is the jar of `backend/target`, the pages are `frontend/dist`: build both first.
```
cd frontend
export PGHOST=127.0.0.1 PGPORT=5544 PGUSER=postgres PGPASSWORD=hydra PGDATABASE=hydra_month HYDRA_URL=http://localhost:3006 OUT=/tmp/month OWNER_PASSWORD=Essai-Premier-2026
e2e/stories/clock.sh start                       # a new empty database, on Sunday 1 November
node e2e/stories/199-invented-month.mjs          # about 3 minutes with the pictures, 1 without (SHOTS=no)
python3 e2e/stories/month/compare.py $OUT
e2e/stories/clock.sh stop
```
`UNTIL=12` stops after the 12th. `FROM=week3` starts from the copy kept at the beginning of that part.

## The month
| Day | What happens | Mistakes |
|---|---|---|
| 1 | First sign-in, the company, eight people, two chantiers, bordereaux, market, two contracts | wrong password; same person twice; same supplier with another spelling |
| 2 | Statement of October, starting balance, money to the two boxes | 1 450 in an envelope written 1 500 |
| 3–4 | A voice becomes a request, then an order of 120 ml | 1200 typed for 120; two people approve in the same second |
| 5–6 | Two deliveries | cement nobody ordered; first delivery on a chantier without a store; « Recevoir » twice; 120 on the paper, 110 there |
| 9 | Invoice of the pipes | 120 invoiced for 110; the same invoice twice |
| 10–11 | RIB, two payments | wrong last figure; the author validates; a false « our RIB has changed »; 59 559,500 for 5 955,950 |
| 12–13 | A cheque, tickets, a request while the chef de projet is away | cheque already written; 1 500 for 150; the same ticket twice; person absent |
| 16–20 | Work of the site, rain, two attachements | no network and three sendings; a voice twice; rain on the 28th for the 18th; 1 000 ml for 100; attachement twice; the author validates |
| 23–24 | Boxes counted, an invoice | 20 short; the holder decides alone; two people pay the same invoice |
| 25–27 | Décompte, subcontractors paid, the client pays | 1 000 ml for 100; the advance forgotten; 11 331,562 for 11 313,562 |
| 28 | A payment on the wrong chantier, reversed and written again | wrong chantier |
| 30 | Statement of November | a line already entered; closing on the 30th |
| 1 Dec | Totals of the Excel, « Valider le mois » | payment typed in a closed month; forgotten invoice of November; another chantier; another company |

All lines played, with the answer of HYDRA: `SCENARIOS-2.md`, story 199.

## Faults found, for T200
| # | Kind | Fault |
|---|---|---|
| F1 | wrong amount | « Comparer avec l'Excel »: a payment reversed because of the wrong chantier is counted in « entrées » **and** « sorties » of the account. The Excel is right and HYDRA shows two differences of 480,000 TND |
| F2 | wrong amount | A bank line proposes first the operation that was reversed; the good one then stays « non vue en banque » |
| F3 | wrong amount | A receipt of the client that is not the amount he owes is not said (11 331,562 for 11 313,562) |
| F4 | wrong amount | An attachement of 1 000 ml is validated when the contract has 500 and the site laid 100: only a warning, no reason |
| F5 | wrong amount | A décompte of 1 000 ml is issued when the site laid 100: only a warning, no reason |
| F6 | work stopped | The first delivery of a new chantier is refused: it has no store, and the chef de chantier cannot make one |
| F7 | tool | `analyse.py` stopped when one of its lists of alerts was empty. Corrected here (one line, no total changes) |
| F8 | not clear | « Nouvelle opération » from the bank proposes « Espèces » first, and then warns that there is too much cash |

## Not in this step
The phone app (its own story is 22 and 197), a second VAT rate, a loan, a partner, a full year. The Excel has no partner line: its two « STE » sheets are there, empty, because `analyse.py` takes its list of chantiers from them.
