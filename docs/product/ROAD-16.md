# ROAD-16 — the money doors, the PC of the owner, a company that begins (02/01/2027)

> **The order of work from 02/01/2027.** Twenty steps that need no real person: the owner opens HYDRA on his PC, the weak points of the money are
> closed, and the money not yet tested is played. **No new module.** Steps 24 to 30 of ROAD-14 do not start. T397, T231 and T232 stay « todo ».
> The status is written here and in `TASKS.md` only.

## 1. The twenty steps
Each group is one branch, cut from the one before, one commit for each step, and one pull request (one more for the phone when it changes).
A group starts when the checks of the group before are green. Server before phone. The owner merges.

### Group A — `fix/money-doors`
| # | Task | What | Finished when | Status |
|---|---|---|---|---|
| 1 | T441 | HYDRA on the owner's PC: one zip built by GitHub, `DEMARRER.bat`, `ARRETER.bat`, `NOUVEL-ESSAI.bat`, Docker Desktop only | Unzip, double-click, the company of the test opens; what GitHub's Windows cannot prove is written | review |
| 2 | T442 | Work above the contract: said from the first unit; above the limit a second person confirms before it counts | Nowhere « à payer » before that; a signed avenant removes the question | review |
| 3 | T443 | The retention: PV number **and** its file, or the guarantee; the chef de projet asks, the gérant confirms | In « À faire » with the amount, the % done and the paper; taken back while nothing is paid | review |
| 4 | T444 | Diesel: « de notre dépôt » or « d'une station », asked once | The exit is prepared alone, confirmed by the storekeeper, never counted twice | review |
| 5 | T445 | Small faults: « Donné à un autre » in one act, the evidence of the tax line, « 825,500 » on the phone | Each has its test | review |

### Group B — `feature/cash-and-supplier-story`: test first, correct later
| # | Task | What | Finished when | Status |
|---|---|---|---|---|
| 6 | T446 | The site cash box, one month | The cash in the box = HYDRA, every day | review |
| 7 | T447 | The supplier, from the need to the bank | Every amount written by hand before equals the page; who sees the prices at each step | review |
| 8 | T448 | The client, from the site to the bank | The same | review |
| 9 | T449 | Thirty problems of these three stories | For each: nothing, warning, reason or block; the words; who can pass it; the history | review |
| 10 | T450 | The evidence of each line, the totals equal on page, PDF and Excel | The report, and `docs/product/CASH-FAULTS.md` | review |

### Group C — `fix/cash-repairs`: failing test first
| # | Task | What | Finished when | Status |
|---|---|---|---|---|
| 11 | T451 | Every wrong amount and every loss that passes without a word | Each fault of group B has its test | review |
| 12 | T452 | « Voir la preuve » on every line | 2 clicks at most | review |
| 13 | T453 | The payment page: the dangerous warning first, the others folded | One sentence each, with what to do | review |

### Group D — `feature/easy-to-begin`
| # | Task | What | Finished when | Status |
|---|---|---|---|---|
| 14 | T454 | An empty company to its first payment, alone, 3 people and 30 | Pages, clicks and words counted; one hour for the small one | review |
| 15 | T455 | What a company already has in Excel: suppliers, subcontractors and what was paid, stock, cash balance | Faults line by line before saving; one button takes an unused import back | review |
| 16 | T456 | Two companies from the same version, by settings only | What still needs a developer is listed; the three most useful corrected | review |
| 17 | T457 | `StockService`, `TicketService`, `PurchaseOrderService` under 800 lines | No behaviour and no test changes, one commit for each | review |

### Group E — `chore/second-hard-test`
| # | Task | What | Finished when | Status |
|---|---|---|---|---|
| 18 | T458 | Security, as a person who wants to enter | What fails is corrected; the faults are told to the owner only | review |
| 19 | T459 | A wrong amount found after a day, after the closing, after the payment | Corrected alone or not, in how many clicks; the three worst corrected | review |
| 20 | T460 | Everything played again, `TRY-BY-HAND.md` with the PC version | The result of each story, or « not played » | todo |

## 2. Rules of this road
- Invented people, amounts, numbers and companies only: the repository is public. Each expected amount is written by hand **before** the page is opened.
- A test is never changed or deleted to make it pass. An old test that a rule of step 2 or 3 makes wrong is named in the pull request, and the other steps go on.
- A new control warns on the first day; the gérant chooses more. **Exception asked by the owner: steps 2 and 3.**
- An old migration is never edited. Every money rule is exact and names itself. No AI inside HYDRA (D160).
- No password in a script: it is made at each run. An open security gap is told to the owner only, never written here.
- Withholding tax by payment or by invoice waits for the accountant: not chosen here.
- What was not played is written « not played ».
