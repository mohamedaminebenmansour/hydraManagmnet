# ROAD-14 — finish the chain, then real people, then real money (01/01/2027)

> Steps 1 to 10, 12, 14, 15 and 17 to 23 are merged; **the order of work is now `ROAD-15.md`**.
> **The order of work once ROAD-13 parts 1 and 2 are merged** (one pull request, `feature/january-all-in-one`, then hydra_v0 PR 15). It takes the twenty steps of ROAD-13 that are left, in a better order, and adds ten. The status is written here only.
> Asked by the owner on 01/01/2027: one plan, seen by an architect, a designer, a Flutter, a Spring Boot and an Angular developer, and a business person.

## 1. What each expert says
| Expert | What is good | What is weak | So |
|---|---|---|---|
| **Business** | The chain from the photo to the money is rare, and it is what a small company pays for | No company uses HYDRA yet. Every month without a user makes the next idea a guess | Steps 1 to 10 finish the chain. Steps 11 to 16 are people, not functions |
| **Architecture** | One application, one database, one owner for each fact (the metres live in one table). Keep it: no second service | The server checks take 25 minutes for each pull request. Six classes are over 800 lines | Step 2. A large class is split only when a step must change it |
| **Spring Boot** | Rights asked on the server, each company apart, the same entry sent twice counts once | A test that depends on today's date turned red on 1 January. A refused entry may leave its rock on the map (read in the code, not played) | Step 1 |
| **Angular** | Shared pieces, one table, one look | 483 components: a small company sees modules that it will never open | Step 12. No new look before step 13 |
| **Design** | On site: a photo, a picture to press, a voice | Nobody who works on a site has touched it. Our count of touches is not a proof | Step 13, watched and timed |
| **Flutter** | Works without network; 269 tests; the same contract as the server | **Never tried on a real phone.** If it fails on site, nobody will be able to tell us why | Step 3, then step 11 |

**The order changed in one place.** ROAD-13 made the drafts of the month (T380) before the price of the rock (T401). The price comes first now, else the drafts are written twice.

## 2. The calendar
« Usable in two months » is about 24/02/2027. T232 needs one whole month beside the Excel. The first whole month is **February**: so the real phone, the three people and the owner's tasks of §6 are for **January**. If they are not done by 31/01, the month is March. Code cannot win this time back.

## 3. The thirty steps
**O** office (`hydraManagmnet`), **P** phone (`hydra_v0`); S, M, L. « New » = not in ROAD-13. The detail of T376 to T389 is in `ROAD-12.md`, of T401 to T405 in `ROAD-13.md`.

### Part 1 — finish the chain (steps 1 to 10, one session, no stop)
| # | Task | Where | What | Finished when | Status |
|---|---|---|---|---|---|
| 1 | T406 new | O, S | **Small repairs of parts 1 and 2.** An entry refused by the office takes its stretch and its rock away until it is corrected. The other tests that read the year of today pass on any day (`MachineTest` is repaired) | A test refuses the end of a rock and finds no metre left; the classes that use `getYear()` were read for 31/12, 01/01 and 29/02 | done, PR of `fix/solid-base`: V229, RC16. 80 tests of the 11 classes pass with the clock on 31/12 (11 h and midnight), 01/01 and 29/02/2028 |
| 2 | T407 new | O, M | **Faster checks**: the server tests in parts that run at the same time, the two slowest classes apart. One last job keeps the name `backend`, which the merge asks for | Same number of tests as before, none left out, and 12 minutes or less. A red part makes `backend` red | done, four equal parts, 2,136 tests before and after (+5 of T408); the time is read on GitHub |
| 3 | T408 new | P+O, M | **« État du téléphone »**: in « Moi », one button sends the version, the model, free space, rights given (camera, place, microphone), what waits and since when, the last failures. The office reads one line for each phone | A phone whose entries do not leave is seen at the office without calling. Never a photo, a text, a position or an amount in it | done, « Saisies bloquées » at the office; not on a real phone yet |
| 4 | T376 | O, M | Report of the day: page, PDF, Excel | What waits for its check is said apart | done, branch `feature/reports-and-quantities` |
| 5 | T377 | O, M | Report of the week and of the month. `SiteMonth` exists: extend it | The sum of the days equals the month | done, branch `feature/reports-and-quantities` |
| 6 | T378 | O, L | Trench quantities, with rock apart | The worked example gives 96,00 · 19,30 · 3,92 · 90,07 m³; no levels: metres only | done, branch `feature/reports-and-quantities` |
| 7 | T379 | O, M | One page to accept or correct a stretch | 2 presses for all its articles; who sent it does not accept it | done |
| 8 | T401 | O, M | **The price of the rock**, one for the client, one for the subcontractor (§4) | Never paid twice with the ordinary trench | done |
| 9 | T380 | O, L | The drafts of the month: attachement of each subcontractor, décompte of the client | Nothing issued alone, nothing billed twice, the missing things are listed | done |
| 10 | T409 new | O+P, M | **One month played in the real application**: photos, rock over two days, a refusal, a correction, acceptance, both papers, payment, in French and at 390 and 1440 px | Every amount equals the one counted by hand in the test, to the millime. Each screen is captured | done |

### Part 2 — real people, then a real month (steps 11 to 16)
| # | Task | Where | What | Finished when | Status |
|---|---|---|---|---|---|
| 11 | T397 | P, M | What the real phone found: the twelve things of `hydra_v0/docs/TEST-VERSION.md` | The twelve pass, or are written here | todo |
| 12 | T411 new | O+P, M | **Only what the company uses**: each module on or off by company (`docs/core/MODULE-RULES.md`, MOD-04). Off: out of the menu, of « À faire » and of the phone; its data stays | The first company sees at most the places it needs; on again, nothing is lost; the server refuses too | done |
| 13 | T231 | owner | Three people on a real phone, timed, without help | What each one could not do is written here, before any repair | todo |
| 14 | T412 new | O, S | **« Égal » or « pas égal »** each month for a chantier: accepted work, papers, money paid, retention, with the line that makes the difference | The played month of step 10 says « égal »; one wrong line is found and named | done |
| 15 | T410 new | O, S | **An ended paper is said when paying** its supplier or subcontractor: nothing, a warning, or a reason, as the company chooses | `dated_paper` and the payment checks are joined; the default is a warning | done |
| 16 | T232 | owner | **One real month beside the Excel** | The same totals. Each difference is written with its cause | todo |

### Part 3 — decide and be paid from the phone (steps 17 to 21)
| # | Task | Where | What | Finished when | Status |
|---|---|---|---|---|---|
| 17 | T382 | P, L | « Gestion » for the conducteur and the gérant | A decision in 2 touches, with network only | done |
| 18 | T381 | O, L | Account of a subcontractor, closed by default | For every address: « refused » or « his own » | done |
| 19 | T383 | O+P, M | « Mon travail, mon argent », with his rock | His total equals the page of the office, to the millime | done |
| 20 | T384 | O+P, M | He proposes his people, machines, problems | Nothing counts before our foreman confirms | done |
| 21 | T385 | O+P, M | Three warnings at most | « Pas utile » hides it and is counted | done |

### Part 4 — what the company learns (steps 22 to 30)
| # | Task | Where | What | Finished when | Status |
|---|---|---|---|---|---|
| 22 | T413 new | O, M | **Final cost in four parts**: spent, ordered and not invoiced, still to buy (said by a person once a month), extra works waiting. Signed orders enter the 13-week forecast | The four parts open their papers; the old rule of three stays beside for comparison | done |
| 23 | T402 | O, M | What the rock cost | What was not said is « pas dit », never 0 | done |
| 24 | T403 | O, M | The ground we met | « Rocher sur 18 % de 2 400 m dits, 600 m pas dits » | todo |
| 25 | T387 | O, M | Five filters | The number of the filter equals the list | todo |
| 26 | T386 | O, M | Before and after, the story of a place | No other page needed | todo |
| 27 | T388 | O, S | The profile | Read from the levels | todo |
| 28 | T404 | O, L | Help for an estimate | Few cases: the cases are listed, no percentage | todo |
| 29 | T405 | O, S | Estimated beside real | The next estimate can read it | todo |
| 30 | T389 | O+P, L | **One only, chosen by steps 13 and 16**: video of 30 s, the money of a metre (T280), the planning, or the recipes of the prices | At least two people asked for it | todo |

## 4. Rules of the price of the rock (step 8)
| Rule | |
|---|---|
| **RP1** | Two prices that never meet: the client pays us, we pay the subcontractor. Each is an article of its own contract |
| **RP2** | The office says for each contract: metre or m³, and **full price** (it replaces the ordinary trench) or **supplement** (it is added). Nothing said: HYDRA calculates nothing and says « pas de prix du rocher » |
| **RP3** | Only the **accepted** metres are proposed (RO2). m³ need a width and a depth from the plan, never invented |
| **RP4** | The person who measured and the person who writes the answer of the client are two. In a small company it may be one, with a reason that stays in the history: a setting |
| **RP5** | Once the rock is on an issued paper, its answer does not change. A difference goes into the next paper, as for every quantity (T287) |
| **RP6** | Rock refused by the client may still be owed to the subcontractor: said as a warning, decided by a person |

## 5. Stops
> **The owner lifts two of these stops for one piece of work (01/01/2027)**: « the owner plays the month after step 10 » and « no part 3 before step 13 ». Steps 1 to 10, 12, 14, 15 and 17 to 23 are coded one after the other. Steps 11, 13 and 16 are not lifted: they need a real phone, real people and a real month, and stay « todo ».

- **After step 10**: the owner plays the month. No part 3 before step 13.
- **Before step 16**: every owner task of §6 is done. No real amount, name or paper before.
- **After step 16**: parts 3 and 4 are ordered again with what the month showed.

## 6. What only the owner can do, in this order
| # | What | Why now |
|---|---|---|
| 1 | Write the address of the test server in GitHub (`HYDRA_TEST_URL`, `hydra_v0/docs/TEST-VERSION.md` §1) and install the app | On 01/01/2027 it was not there: no phone file is made without it. Step 11 waits for it |
| 2 | Find the three people of step 13 and their phones | Their free time is longer to find than the code is to write |
| 3 | O6 and O12: the written agreement and the lawyer | Can take weeks |
| 4 | O11, O9, O10: the server, then the repository private | Before a real name |
| 5 | R13-2, with the contract in the hand: rock by metre or m³, full price or supplement | Step 8 works without the answer; the month does not |

## 7. Decision
- **D365** — The chain is finished (steps 1 to 10), then people use it (11 to 16), then it grows. The price of the rock comes before the drafts of the month. Step 30 is one thing, chosen by users.

## 8. Rules for the session that codes
Those of ROAD-12 §7, unchanged. The server first, an older phone still sends, no money calculated on the phone. One account at a time on steps 7 to 9 (money).
