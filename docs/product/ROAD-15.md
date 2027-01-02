# ROAD-15 — prove, repair, simplify (01/01/2027)

> **The order of work from 01/01/2027.** Twenty steps that need no real person. We prove, repair and simplify: **no new module**.
> Steps 24 to 30 of ROAD-14 do not start. T397 (real phone), T231 (three people) and T232 (real month) stay « todo »: they need real people.
> The status is written here and in `TASKS.md` only.

## 1. The twenty steps
Each group is one branch, cut from the one before, and one pull request (one more for the phone when it changes). A group starts when the checks of the group before are green. Server before phone. The owner merges.

### Group A — `fix/proved-base`
| # | Task | What | Finished when | Status |
|---|---|---|---|---|
| 1 | T421 | `OneOfEach` writes chance rows in `module_part`, a table of HYDRA itself | The helper leaves the tables of HYDRA alone; the tests were run in another order | review |
| 2 | T422 | One clean update of `ws`, `tar`, `minimatch`, `glob`, with a complete lock file | `npm ci`, the build and the tests are green; the audit names none of the four | review |
| 3 | T423 | All the stories of `frontend/e2e/stories` with the limited user `hydra_app` | Each story played, or « not played » with the reason | review |
| 4 | T424 | The real server from zero in Docker, `docs/REAL-SERVER.md` word for word | Install, enter, save, update, stop in the middle of an update, restore; the guide says what really happens | review |
| 5 | T425 | The phone app on an Android emulator in GitHub Actions, with a real server | Photo, no network, closed, opened, sent: counted once. The pictures are kept. **Not a real phone: T397 stays todo** | review |

### Group B — `feature/finance-story`: test first, correct later
| # | Task | What | Finished when | Status |
|---|---|---|---|---|
| 6 | T426 | The visit: ST-1 asks for his account, office and phone side by side | Every amount written by hand before equals the page, to the millime | review |
| 7 | T427 | The evidence of each line and each payment, both ways | Paper or photo, clicks, who, when, what is missing | review |
| 8 | T428 | The bon de paiement three ways | By HYDRA, by hand, prepared then changed | review |
| 9 | T429 | Twenty-four problems | For each: what HYDRA says, who can pass, is it in the history | review |
| 10 | T430 | One pipe, from the order to the payment | Received = laid + returned + left + explained; eight places, one amount | review |

What was found, and where each thing is repaired: [FINANCE-FAULTS.md](FINANCE-FAULTS.md).

### Group C — `fix/finance-repairs`: a failing test first
| # | Task | What | Finished when | Status |
|---|---|---|---|---|
| 11 | T431 | Every wrong amount, lost evidence or payment that passes without a word | Each fault of group B has its test | review |
| 12 | T432 | The bon by hand is a choice of the company | Spec, its own paper and number, the same checks, the same place in « Le dossier » | review |
| 13 | T433 | Warn or block: three ready sets | The effect on the last 30 days is shown before saving; nothing changes alone | review |
| 14 | T434 | The evidence of a line in 2 clicks at most | None: the line says so | review |

### Group D — `feature/simple-screens`: less to read, less to press, no new look
| # | Task | What | Finished when | Status |
|---|---|---|---|---|
| 15 | T435 | One box for the phone code, 8 or 10 digits | One page | review |
| 16 | T436 | Accept a stretch: the right page at once, several simple ones together | Each photo seen; a difference stays apart | review |
| 17 | T437 | The ten most frequent tasks of each role, counted | The five worst corrected (`docs/product/TEN-TASKS.md`) | review |
| 18 | T438 | 360 px, text at 200 %, Arabic, keyboard only, grey in the sun | What was cut, hidden or not readable is corrected (`docs/core/SMALL-AND-LARGE.md`) | review |

### Group E — `chore/hard-test`
| # | Task | What | Finished when | Status |
|---|---|---|---|---|
| 19 | T439 | Try to break the money pages | Each fault has its failing test first (`docs/product/HARD-TEST.md`) | review |
| 20 | T440 | Play everything again, then rewrite `TRY-BY-HAND.md` | One hour for the owner, one picture for each page (`docs/core/UPDATE-PROOF.md`, §3) | review |

## 2. Rules of this road
- Invented people, amounts and papers only. Each expected amount is written by hand **before** the page is opened.
- A test is never changed or deleted to make it pass. An old migration is never edited. No AI inside HYDRA (D160).
- An open security gap is told to the owner only, never written here.
- What was not played is written « not played ».

## 3. Everything played again (T440, 02/01/2027)
On servers started as a real one, with the limited user of the database (`frontend/e2e/stories/run-all.sh`).
- **Green**: all the stories of the folder; the invented month day by day (96 lines), the month of a subcontractor (33), the night of the new year (12), 104,000 records (33), the hour of the owner (19 screens); the update V244 to V248; the restore and the server from zero in GitHub.
- **429 stays red on purpose for two problems**: the same paper number (one paper may pay several lines, D359) and « dinars ou millimes » (it may be a good amount, T338) warn, they do not ask a reason.
- **Found by playing again, and corrected**: « Fiches du jour » asked a part that was closed; two settings pages showed a piece of program code; « est-il fait ? » was asked twice; three internal codes had no French words.
- **Not played**: a real phone (T397), real people (T231), a real month (T232), the real data, a screen reader.
