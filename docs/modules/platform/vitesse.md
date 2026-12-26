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
| VI-8 | One page asks the same heavy question once: `common/AskedOnce` shares the answer inside **one page that is read, for one person**, and it dies with the page. So VI-5 holds: the next opening adds everything again. A request that writes, and a clock, always ask | `AskedOnceTest`; used by the subcontract account, the money and the costs of the chantiers, the forecast, « On doit » |
| VI-9 | In a view, what is needed for each line is read once for all the lines, then joined; never a function or a sub-query over a whole list for each line (V184: the costs, 1.4 s → 0.35 with 9,000 invoices) | `YearsOfWorkTest` |
| VI-10 | **The size of the neighbours changes nothing.** The wall between companies is written `org_id = hydra_current_org()`, never `(select hydra_current_org())`: with `select`, PostgreSQL does not know which company asks and plans for the average one. And a question is planned with its own values each time (`prepareThreshold = 0`, `DataSourceConfig`): asked often, it got one plan « for anybody ». The large company of the tests always has 40 small neighbours (V185) | `SpeedTest`, `YearsOfWorkTest`, `TenantIsolationTest` |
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
| « Machines » (milliseconds) | 1 069 on GitHub | under 216 on the computer of the owner | The right asked for each line of each daily sheet |

| « Accueil » of the finance, large company **with 40 small companies on the same server** (T212) | 168 | 3,5 | The database did not know which company asks, and planned for the average one (VI-10); then the right to see a chantier asked for each cost (VI-6) |
| « Doublons » of the tiers (GitHub, large company) | 2,3 | under 1,8 | The uses of each record counted table by table: now one question per table for all the records |
| « Payé sans facture » of the finance (GitHub) | 2,6 | under 1,8 | The right asked for each payment (VI-6) |
| « On doit », the same | 7,1 | under 2 | The same; and all that is owed added again for each chantier |

**Written « once », asked for each line.** `project_id in (select … hydra_sees_project …)` looks like once per chantier, and PostgreSQL may ask it for each line. Write
`in (with mine as materialized (select …) select id from mine)`: `CostQuery`, `PayableQuery`, `PartyListQuery`, `ForecastQuery`, `FactureQuery`.
**The price of VI-10**: 0.3 microsecond for each line read, about half a second on the home page after three years of a very large company, nothing for the others.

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
- A company with several years of work: measured and made faster on 26/12/2026, see below. « Accueil » and the dashboard still take about 2 seconds.

## Measured again after the ten steps of 26/12/2026 (T202)
The large company, one user at a time, `SpeedTest` alone on the computer: green. The slowest: the whole company in one download (T201) 3.5 s for 6.5 MB; « Accueil » of the finance 1.2 s; the dashboard 0.9 s; every other page under 1 s.
On a cheap phone with slow 4G: sign-in 2.2 s, « Accueil » 2.7 s (limit 3 s). Not measured: the real server, a real phone.
When three test runs share the computer, `SpeedTest` can fail on a page nobody touched: run it alone before looking for a cause.

## After three years of work (T211, 26/12/2026)
`YearsOfWorkTest`: the same large company with 10,000 invoices and 20,000 payments over three years, read by the gérant and the finance.
**The copied company was too kind**: all its invoices were drafts and its payments all alike, so the costs were free to count. `speed/lived.sql` validates the invoices, joins a third to an order and some to a subcontractor,
pays most of them, in part or whole, and gives each payment a nature. Two slow things appeared only then. A measure on copies of one record proves little: look at what the data holds first.

Seconds, computer of the owner, one person at a time. « Before »: the code of the morning, on the kinder company.

| Page | Before | After | Why it was slow |
|---|---|---|---|
| « Accueil » of the finance | 8.0 | 2.5 | The account of the subcontractors asked 3 times (0.8 each), the vouchers and the costs built whole to be counted, the forecast calculated twice |
| Example of a notice | 7.9 | 2.5 | The same |
| « Où va l'argent », Excel | 6.2 | 2.1 | The Excel kept whole in memory: now written as it goes (`ExcelTable`) |
| Dashboard, its Excel, the PDF of Monday | 3.5 | 1.9 to 2.1 | The costs read twice, the forecast twice, « on doit » three times |
| « À vérifier » (payments) | 2.8 | under 1 | The right asked for each payment (VI-6) |
| Vouchers, Excel | 2.4 | under 1 | The same |
| Payments with details | 2.0 | 1.0 | The same |

**The same answers.** 248 answers of the money pages, four roles, asked one after the other to the old and the new code on the same lifelike company: 0 different (an Excel is compared cell by cell, a PDF by its size). The view of the costs (V184): 12,706 lines before and after, 0 different. The account of the subcontractors: 21 contracts, 0 different.

**Its limits are wider** than those of `SpeedTest` (2 s a page, 3.5 s for what reads the whole company, 16 s for the whole company in one download): what remains is the addition of 20,000 payments at each opening. They go down, never up.
**When 2 seconds is too long**: the honest next step is a total kept for each *closed* month (a closed month cannot change). It breaks VI-5 as written, so the owner decides (Y-16); not needed before a company has about 20,000 payments.

**An Excel must stay ordinary.** The writer line by line marks each file « very large » (ZIP64), and several programs, HYDRA's own import first, then refuse it. `ExcelTable` writes ordinary files (`Zip64Mode.AsNeeded`), and `ExcelFile` now
reads the marked ones too: a bank or an accounting program may send one (`ExcelFileTest`).

`YearsOfWorkTest` alone on the computer of the owner, 5 minutes: green. « Accueil » of the finance 3.0 s, dashboard 1.8, the Excel of the money 2.3, the whole company in one download 12.0 (16.8 MB); every simple page under 2 s.
`SpeedTest` became faster too: « Accueil » 0.8 s (1.2 before), dashboard 0.4 (0.9 before).
