# The update to the last version, proved (T416, T440, T460)

Read it before an update of a server that already holds data, or to play the proof again. Same method as `EVERYTHING-TOGETHER.md` (V166 to V176).

## V248 to V258, on 02/01/2027 (T460)
| What | Result |
|---|---|
| Database before | V248, filled by the server of that version: 16 invented companies made by the stories 30, 367, 371, 398, 39, 41, 42, 428 and the work above the contract. 275 tables, 105 with lines, 5,470 lines |
| After V258 | **No old line changed**: the same values, the same money in each company. `change_log`: its 2,477 old lines are the same, 1 new. `module_part`: one line more, the right to give a retention back (V249 to V258 are the migrations of ROAD-16) |
| Pages | The gérant of each of the 16 companies, each role and the phone of each chef de chantier: 42 lines, 0 fault |

## V244 to V248, on 02/01/2027 (T440)
| What | Result |
|---|---|
| Database before | V244, filled by the server of that version: « HYDRA Démo » with its money, and the companies of the stories 367, 371, 398, 39, 41, 42, 21 and 30. 274 tables, 144 with lines, 5,980 lines, 12 companies |
| After V248 | **No old line changed**: the same values, the same money in each company. `change_log`: its 2,632 old lines are the same, 2 new ones. `module_part`: two lines more, the two new controls of V245 |
| Pages | The gérant of each company and each role of the demo company: every page opens, 39 lines, 0 fault |

« before » and « after » are read in the same time zone (`PGTZ=Africa/Tunis`), or every date with an hour looks different.

## V228 to V244, on 01/01/2027
| What | Result |
|---|---|
| Database before | V228, filled by the server of that version: « HYDRA Démo » with its money, and 12 invented companies made by the stories 367, 371, 398, 39, 41, 42, 21 and 30. 257 tables, 153 with lines, 6,663 lines |
| After V244 | **0 difference**: each old line has the same values, the money of each company is the same |
| The journals | `change_log` is allowed to grow, never to change: its 3,002 old lines are the same, 43 new ones say what the migrations wrote |
| The check finds a fault | One date moved by one second in a copy: found |
| Pages | The gérant of each of the 13 companies opens every page, and the page of one real thing of each kind (115 to 143 pages for each); each of the 16 roles of the demo company opens every link of its menu; the phone of 12 chefs de chantier reads its four pages. No page fails |

« Need a thing that this company does not have »: a page about one machine is not opened in a company without a machine. Each kind exists in at least one company, except those that no story makes; the program prints how many.

**Found on the way:** with the limited user of the database, the office could not accept a stretch of a line. Corrected apart (T419, V244).

## How to do it again
1. Old server: `git worktree add /tmp/old <last commit with V228>`, build it, start it on an empty database with `SPRING_PROFILES_ACTIVE=demo` and `HYDRA_DEMO_MONEY=true`, play its stories.
2. Stop it. Copy the database (`createdb -T old copy`). `PGDATABASE=copy node e2e/stories/upgrade.mjs before`.
3. Start the server of today on the copy, then `PGDATABASE=copy node e2e/stories/upgrade.mjs after`.
4. `PGDATABASE=copy node e2e/stories/416-every-page.mjs` (about 15 minutes). It gives the people of the copy a password of its own: **always a copy, never the real database**.

On the real server the backup comes first: `docs/REAL-SERVER.md`.

## Not proved
The real data of the company, a database of many gigabytes, and the time that the update takes on it.
