# Everything together on `main` (T198, 26/12/2026)

After the merge of the pull requests 282 to 285, the whole of `main` was checked once as one thing. This page says what, and how to do it again after a large merge.

| # | Check | How | Result |
|---|---|---|---|
| ET1 | Every server test, and no class runs zero test | `docs/core/TESTS-ON-A-PC.md` | 1,613 tests, 0 failure; one class passes over itself (`ControleExcelDumpTest`: a tool that needs an Excel; T199 plays it with an invented one) |
| ET2 | Every website test, the build and the tools (size, colors, guards, hydra, where, impact, speed) | `ci.yml` | 699 tests, all green |
| ET3 | A database that already holds data becomes the last one, and no line changes | `frontend/e2e/stories/upgrade.mjs` | V166 → V176: 208 tables, 3,010 lines, 8 companies, 0 difference |
| ET4 | Every page of the menu opens on that updated database, three people, computer and phone | `docs/core/SCREEN-TESTS.md` | passed |
| ET5 | Every story of `frontend/e2e/stories` played again from the start | below | 12 stories, 0 fault |
| ET6 | The sign-in and the home page on a cheap phone | `frontend/e2e/speed.spec.ts` | 2.2 s and 2.7 s (limit 3 s) |
| ET7 | The phone app, branch `claude/project-thread-3mh7yj` of `hydra_v0` (not merged yet) against this server | stories 22 and 197 | 137 tests; its real outbox sends to this server |

The same proof from V228 to V244, with every page opened: `UPDATE-PROOF.md` (T416).

**No fault of the product was found.** Two faults of the stories themselves were corrected: story 24 could only stop a server of one name (`STOP` now says how), and two stories started at the same second could not both prepare the database.

**Since T423 (01/01/2027) one command plays every story with the limited user of the database**: `frontend/e2e/stories/run-all.sh`, see `SCREEN-TESTS.md`. No right was missing in the 33 stories played on 01/01/2027; the two long ones with a clock are played at step 20 of ROAD-15. Four stories had a fault of their own and were corrected, never their assertion: 42 (read the page before it was open), 340 (made the market of a chantier a second time), 371 (looked for the price « 45 » inside random identifiers) and the clock of 199 and 409.

## Update an old database (ET3)
1. Take the last commit that has the old migration (`git worktree add <folder> <commit>`), build it, start it on an empty database with the demo company, play its stories 21 and 27: this is a company that already works.
2. Stop it, copy the database, then `PGDATABASE=<copy> node e2e/stories/upgrade.mjs before`.
3. Start the server of today on the copy: it applies the migrations. Then `… upgrade.mjs after`: each table must hold the same lines, with the same values in the columns that existed.

A migration that changes old lines on purpose will be said there: write why in the document of its step.
The check was itself checked: one date moved by a second in one order is found.

## What each story needs
| Story | Beside the server and the front |
|---|---|
| 21, 26, 27, 28 (two), 30, 31 | nothing |
| 22 | `RESTART`: a command that stops the server and starts it again; `HYDRA_V0`: folder of the phone app, with Flutter |
| 23 | server with `HYDRA_PUSH_KEY=essai HYDRA_PUSH_INSTEAD=http://127.0.0.1:9911/`; `RESTART`; about 10 minutes |
| 24 | `RESTART` and `STOP` |
| 25 | server started with `HYDRA_STORAGE_PERSISTENT=false`; `RESTART` (it reads `LASTS`); `FILES`: folder of the server |
| 197 | `HYDRA_STORAGE_PERSISTENT=true`, `FILES`, `HYDRA_V0`; about 9 minutes |

`CHROME=<path>` chooses the browser. Stories that do not restart the server can run side by side on one server; 26 measures time and runs alone.

## Not checked here
A real phone, Windows, the real server. The update was tried with 8 small companies, not with one year of a large one.
