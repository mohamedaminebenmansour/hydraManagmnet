# Fast on a cheap phone, and kept fast (T187, D296)

**A page that makes somebody wait is a page somebody stops opening.** The limits below are read by GitHub at each change: a slower page is refused, like a wrong amount.

## Rules
| Rule | What | Where |
|---|---|---|
| VI-1 | The first download weighs at most 495 kB. The limit goes down when the weight goes down, never up | `frontend/angular.json` |
| VI-2 | The sign-in and the home page open in 3 seconds on a phone with slow 4G (1.6 Mbit/s, 150 ms) and a processor 4 times slower, nothing kept from a visit before | `frontend/e2e/speed.spec.ts` |
| VI-3 | With a large company, each address that reads answers in 1 second; the home page, the dashboard, a PDF and an Excel of everything in 2 seconds; the whole company in one download (T201) in 8 seconds; for the gérant, a chef de chantier, a chef de projet and the finance | `SpeedTest` |
| VI-4 | A list has pages: no answer over 200 kB, except those named in the test with their reason, and the Excel | `SpeedTest` |
| VI-5 | **No amount is kept aside to go faster.** A wrong fast amount is worse than a slow right one | – |
| VI-6 | A right (`hydra_sees_…`, `hydra_…_turn`) is asked once per chantier, never once per line, when the lines can be thousands. The list of the chantiers is written `with once as materialized (…)`: with a simple sub-query, PostgreSQL reads it again for each line as soon as its statistics are old, and « Demandes du chantier » went from 0,3 to 15 seconds. The same for a heavy view joined to the chantiers: made once (`materialized`), then joined (« Dépenses », 35 seconds → 0,05) | `MyActionsSql`, `ExtraQuery`, `CostQuery` |
| VI-7 | A page that draws a PrimeNG piece brings its colours: `drawn(...)` in `app.routes.ts`, one line in `core/theme-parts.ts` | `tools/speed/speed.py` |

## The large company
`backend/src/test/resources/speed/big-company.sql` copies every record of a company with its links: the work a thousand times, the chantiers 20 times, the articles 1,500 times,
the dates going back one day each. In `SpeedTest` the company has one record in every table first (`OneOfEach`), so a table made tomorrow is in it. About 90,000 records.
**It is harder than life**: every request, voice and stop of it is still waiting. It works on any test database: `select * from big_company('<company>', 250, 5, 60)`.

To find what is slow: `auto_explain` (`log_min_duration`, `log_analyze`) on the test database, then read the plan of the longest question.

## What was found, and corrected
Seconds on the test machine, large company. The amounts and the rights did not change: see « Choices ».

| Page | Before | After | Why it was slow |
|---|---|---|---|
| « Accueil » and the count « À faire » of a chef de chantier | 70 | 0,6 | « Whose turn is it » asked for every request and every message, then for every person of the company |
| « À payer », « Tiers », the dashboard (T439, V248) | 4,0, 3,9, 6,7 | 0,9, 0,9, 3,0 | The rest of each contract was calculated three times in `payable`, and `payable` was read once for the totals, once for the lines and once for each figure |
| « Demandes du chantier » | 15,8 | 0,2 | The names of who must serve, looked for again for each request |
| « À vérifier » (« Terrain ») | 1,6 | 0,2 | The right to check, asked line by line |
| « Travaux en plus », « Essais » | 1,3 to 1,9 | 0,2 to 0,5 | The planner thought that a right costs nothing, and asked it 22 times per line |
| « Où va l'argent », Excel | 7,3 | 0,9 | PostgreSQL compiled each question (JIT, 4 s), and read the settings for each movement |
| Summary of the money | 4,4 | 0,1 | The same |
| « Tableau de bord » | 2,2 | 1,0 | The cost read once per chantier instead of once |
| Operations of an account, 1.7 MB | – | 100 lines | Everything came at each opening |
| First download | 679 kB | 484 kB | The colours of 90 PrimeNG pieces that HYDRA does not have |
| « Accueil » on a cheap phone | 7,5 | 2,9 | Files that ask for files that ask for files: now named together in the first page |
| « Accueil » and the count « À faire » of the finance (26/12/2026) | 3,0 | 1,0 | « May this person write » asked for each claim of « Argent à réclamer »: 3 questions × 1,000 |
| « Argent à réclamer », its Excel | 1,9 and 2,1 | 0,1 and 0,2 | The same |
| « Tableau de bord », its Excel, the PDF of Monday | 1,4 | 0,9 | The cost read once per chantier; the right to see money asked for each payment |
| « Marge par prix », « Chantiers » | 0,9 to 1,1 (four people at once) | 0,3 to 0,5 | The same |
| « Accueil » of the gérant and its morning message (29/12/2026) | 2,0 | 1,8 | The accounts of the subcontractors and the décomptes read up to four times by the same page (now `common/OncePerRead`); the article searched for entries that name none |
| « Accueil » on a cheap phone (29/12/2026) | 3,1 on GitHub | see the job `screens` | The cards at the side brought 41 files before the first view; those that stay silent until their answer comes load just after it (`@defer`), 34 files now. `polyfills` runs first and was asked for last |
| « Accueil » of the gérant (01/01/2027) | 1,9, and 2,2 on GitHub | 1,6 | Each stop of work looked for the other stops of the same days, which « Accueil » does not show; whole pages were read to show a count (`count(...)` beside `list(...)`); the right on a dated paper asked once per paper |
| « Accueil » of the finance, of a chef de projet (01/01/2027) | 1,3 | 1,0 and 0,8 | The same |
| « Machines » (milliseconds) | 1 069 on GitHub | under 216 on the computer of the owner | The right asked for each line of each daily sheet |

**And one that was not speed.** When the network is cut, the page of an account or of a tiers said « Aucune opération ». It now says that the operations could not be read, with « Réessayer »;
and « Voir les suivantes » keeps the lines already there.

**The questions of rights** (`hydra_sees_…`, `hydra_has_permission`, `hydra_…_turn`) were written in SQL: PostgreSQL plans them again at each call. V167 puts the same text in PL/pgSQL, which keeps
the plan: 3 to 5 times faster. A new one is written in PL/pgSQL with `cost 1000`.

**A right for a list (26/12/2026).** For money: `cash/ledger/MoneySight` (one payment alone: `hydra_sees_money`). For the papers of a client market: `MarketBills.mayEach`. They ask the same rule, once per
chantier, account or author; nothing is kept after the request. `MoneySightTest` compares both forms for eight roles and the gérant on every payment that can exist.
**A slow page without a slow question**: count the questions (`log_min_duration_statement = 0`). « Argent à réclamer » asked 6,000 short ones.

## Choices
- **No drawing before the data, no « skeleton »**: the pages say « Chargement… » as before.
- The rights were compared before and after on the same database: 5,908 answers of six rules, for every person of the company, 0 different. The amounts: the tests of the modules, and the story below, which adds every operation by hand.
- The list of operations of an account and of a tiers comes 100 at a time, with « Voir les suivantes ». The Excel still holds everything. A payment made meanwhile by somebody never shows a line twice.
- The files of the frame and of the home page are asked at low priority while the person signs in: they are used in the next second.
- 26/12/2026: 156 answers of the money pages (four roles) compared before and after on the large company: the same amounts and the same rights. An Excel or a PDF is compared by its size.

**The limit of time of the tests on GitHub** (`ci.yml`, `backend`): 35 minutes, 20 before. The tests take 11 minutes there, 20 when GitHub lends a slow computer (the same tests 1.6 times longer, seen twice on 26/12/2026). It
stops a run that hangs; the limits of the pages are the ones above and did not move.

## Not done
- The browser keeps no data between two visits (no offline work in the browser: decision of 24/12/2026).
- Not measured on a real cheap phone, nor on the real server: its processor and its disk decide too. To measure there: the same `speed.spec.ts` with `E2E_BASE_URL`.
- A company with several years of work (more than about 3,000 payments): the dashboard then reads all the money at each opening. To look at when a company has 10,000 payments.

## Measured again after the ten steps of 26/12/2026 (T202)
The large company, one user at a time, `SpeedTest` alone on the computer: green. The slowest: the whole company in one download (T201) 3.5 s for 6.5 MB; « Accueil » of the finance 1.2 s; the dashboard 0.9 s; every other page under 1 s.
On a cheap phone with slow 4G: sign-in 2.2 s, « Accueil » 2.7 s (limit 3 s). Not measured: the real server, a real phone.
When three test runs share the computer, `SpeedTest` can fail on a page nobody touched: run it alone before looking for a cause.

## Measured again after ROAD-11 (28/12/2026)
`SpeedTest` was red: « À valoriser » took 2.5 s and « Accueil » 2.1 s, because the surplus of a delivery (T316) was asked line by line. Corrected: a list joins `delivery_surplus`; a function that reads one line is for one record, never for a whole list. Green again: « À valoriser » under 0.8 s, « Accueil » of the gérant 1.6 s with another run on the same computer.
On a cheap phone GitHub was red too: « Accueil » 3.2 s. The home page brought the page of an order (T343) before anybody pressed « Voir »; now 2.9 s on the same computer as the version before, 2.85 s. A window of the home page is
a component of its own, behind `@defer`; what is only used behind `@defer` must be our own file: `NgTemplateOutlet` there brought all of `@angular/common` (40 kB) into the first download.
