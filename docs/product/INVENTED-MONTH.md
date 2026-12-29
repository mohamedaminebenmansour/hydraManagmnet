# One invented month (T199, played again with T42, T191, T179, T41, T39 and T201 in T202, 26/12/2026)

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
| IM8 | What the company takes away (T201) is added up by hand at the end: the operations of « 4 Argent.xlsx » give the same three balances. An envelope counts for « Montant reçu ». |
| IM7 | A line marked `fault` was corrected in T200, with a test that failed first. The story keeps the line: it must be OK. |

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
| 2, afternoon | The contract of ST Ali before the work: five things are missing; the answers; the text in French and Arabic, « Projet » (T42, T179) | the text made before the answers: 17 blanks |
| 3–4 | A voice becomes a request, then an order of 120 ml | 1200 typed for 120; two people approve in the same second |
| 5–6 | Two deliveries | cement nobody ordered; first delivery on a chantier without a store; « Recevoir » twice; 120 on the paper, 110 there |
| 9 | Invoice of the pipes | 120 invoiced for 110; the same invoice twice |
| 10–11 | RIB, two payments; « Accueil » says that ST Ali starts in 5 days; the contract is signed, its scan added, the answers about money read | wrong last figure; the author validates; a false « our RIB has changed »; 59 559,500 for 5 955,950; the scan of the contract forgotten |
| 12–13 | A cheque, tickets, a request while the chef de projet is away | cheque already written; 1 500 for 150; the same ticket twice; person absent |
| 16–20 | 110 ml of pipes given to ST Ali; work of the site, rain, two attachements; 10 ml « à expliquer », brought back; 100 L of fuel explained; « Relancer » for the 10 ml that never came (T41, T191) | no network and three sendings; a voice twice; rain on the 28th for the 18th; 1 000 ml for 100; attachement twice; the author validates; 1 100 ml given for 110; 260 L for 8 hours; the letter made twice |
| 23–24 | Boxes counted, an invoice | 20 short; the holder decides alone; two people pay the same invoice |
| 25–27 | Décompte, subcontractors paid, the client pays | 1 000 ml for 100; the advance forgotten; 11 331,562 for 11 313,562 |
| 28 | A payment on the wrong chantier, reversed and written again | wrong chantier |
| 28, afternoon | 45 bags for an order of 40, the buyer keeps them; the price of the sand comes after its delivery; the acceptance of Alpha and 10 m3 dug after it; the client is given back 201,130; ST Sami gives back 120 of his advance (T351) | 45 for 40; a bill after the acceptance; the client pays twice |
| 30 | Statement of November | a line already entered; closing on the 30th |
| 1 Dec | What is missing, totals of the Excel, « Valider le mois »; margin of each price of Alpha, 3 671,500 as on the dashboard (T39); the company takes its data away; the support reads for two hours, and is out at 13:05 because the clock moved (T201) | payment typed in a closed month; forgotten invoice of November; another chantier; another company; wrong password; finance wants the data; the support tries to write |

All lines played, with the answer of HYDRA: `SCENARIOS-2.md`, story 199.

## Faults found, and their correction (T200, D305)
Order: wrong amount, work stopped, too many presses, not clear. One fault, one test: `scenario/MonthFaultsTest`, and `operation.spec.ts` for F8. Each test failed before the correction.

| # | Kind | Fault | Correction |
|---|---|---|---|
| F1 | wrong amount | « Comparer avec l'Excel » and « Valider le mois »: a payment reversed because of the wrong chantier was counted in « entrées » **and** « sorties ». The Excel was right; HYDRA showed two differences of 480,000 TND | An operation and its reversal of the same month are left out of both (`ReversedPair`). A transfer that the bank sent back stays: it really moved |
| F2 | wrong amount | A bank line proposed first the operation that was reversed; the good one stayed « non vue en banque » | Only an operation still true is linked alone; it is also the first one proposed |
| F3 | wrong amount | Money of the client that is not what he owes was not said (11 331,562 for 11 313,562) | « Ce client doit 11 313,562 TND sur ce chantier : vous écrivez 18,000 TND de plus. » Never stopped: the bank is right |
| F4 | wrong amount | An attachement of 1 000 ml validated when the contract has 500 and the site laid 100: only a warning | Two controls ask a reason above 20 %: `SUB_OVER`, `SUB_ABOVE_SITE` |
| F5 | wrong amount | A décompte of 1 000 ml issued when the site laid 100: only a warning | `BILL_ABOVE_SITE` asks a reason above 20 % |
| F6 | work stopped | The first delivery of a new chantier was refused: it had no store, and who receives cannot make one | The first delivery makes « Dépôt <chantier> ». It is chosen already: one press less. Also for « Envoyer au chantier » and for a delivery typed from a photo |
| F7 | tool | `analyse.py` stopped when one of its lists of alerts was empty | One line, no total changes (T199) |
| F8 | not clear | « Nouvelle opération » from the bank proposed « Espèces » first, then warned that there is too much cash | From the bank « Virement » is proposed, from a box « Espèces ». The usual way of this supplier still comes first |

**Looked at, not faults**: « Livraison attendue, en retard » stays after a delivery of 110 on 120: 10 are still to come, or the order is closed by hand. The invoice of a delivery without order asks a reason: there is nothing to compare it with.

## Played again with the six steps after it (T202)
83 lines, 46 mistakes, no fault; 22 totals of 22 equal to `analyse.py`: the 19 of T199, and the three balances added up from the data taken away.

| # | Kind | What was found | Correction |
|---|---|---|---|
| F9 | not clear | Who adds up « Opérations » in the data taken away finds 50,000 TND too much in the box of Beta: the envelope of 1 500 arrived with 1 450. The sheet has « Montant reçu », nobody said to use it | `LISEZ-MOI.txt` says how to find a balance (`TakeoutTest`) |

**Looked at, not a fault**: the text of a contract stays « Projet » with its scan until somebody marks it signed; and « Accueil » keeps its line until the answers about money are read beside the scan (CF4). The month did it wrong first, and HYDRA was right.

## Played again with the rules of ROAD-10 and ROAD-11 (T351, 28/12/2026)
96 lines, 50 mistakes, no fault; 22 totals of 22 equal to `analyse.py`. First played as it was, before the new lines: 83 lines, no fault. Then, on the 28th in the afternoon:

| What | Hand calculation | HYDRA |
|---|---|---|
| 45 bags for an order of 40 (T316), sand without a price until the supplier says 38,500 | 45 × 14,200 + 5 × 38,500 = 831,500 HT, 989,485 TTC | the invoice is accepted without a reason, 75 bags entered this month |
| 10 m3 after the acceptance of the 27th (T349) | 200 HT, 238 TTC, less 23,800 kept, 3,570 and 9,500 withheld = 201,130 | refused without a reason, then the client owes 201,130 |
| The client pays it twice, one is given back (T295) | 0 | −201,130, then 0; the cost of Alpha does not move |
| ST Sami takes 300, gives 120 back (T295) | paid 906,066 + 180, left −180 | the same |

**A limit of the Excel, not of HYDRA.** `convert.py` reads every entry in the box of a chantier as money sent by the office. When ST Sami gave his 120 to the box of Beta, HYDRA said « received 120 » and the Excel 0. In the story he pays at the bank.
In real life, compare this line by hand.

`clock.sh` takes another clock library with `CLOCK_LIB`, for a machine without the package `faketime`.

## Not in this step
The phone app (its own story is 22 and 197), a second VAT rate, a loan, a partner, a full year. The Excel has no partner line: its two « STE » sheets are there, empty, because `analyse.py` takes its list of chantiers from them.
