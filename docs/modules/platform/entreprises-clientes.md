# The companies of one server (T204 to T206, ROAD-3)

**Who sells HYDRA opens, stops and looks after several companies on one server.** Everything here is typed on the server by who holds it. **There is no page of super-administrator**: an address that opens any company is the first one somebody would attack.

## Open a company (T204)
```
hydra company new "<company>" "<gérant>" <e-mail>
```
It answers with a password shown once. The gérant signs in, chooses another password, and follows « Mise en route » (`mise-en-route.md`).

| Rule | What HYDRA does |
|---|---|
| CO1 | Only on the server, never by an address |
| CO2 | An e-mail that has an account anywhere on the server is refused with a sentence: one person, one account (several companies for one person: T213) |
| CO3 | All or nothing: the company, its gérant, its Siège, and two lines of its history |
| CO4 | The same command twice, even at the same second, opens one company |
| CO5 | The password is on the screen of who typed the command, in no log, and must be changed at the first sign-in |
| CO6 | A name already used by another company is refused: two « SOC-A » in one list is a mistake waiting |
| CO7 | **No unique rule crosses two companies** (T212). A test reads every unique rule of the database, tomorrow's too: it has the company in it, or the id of a record of one company, or its reason is written in `TwoCompaniesTest` (an e-mail, a code drawn at random, the counter of the documents) |
| CO8 | The same words and the same numbers in **every** table of two companies: the database refuses nothing |
| CO9 | One company stops, reads, leaves with its data and comes back. The other works and never knows. The backup brings both back (`deploy/real/test/prove-restore.sh`) |
| CO10 | **The size of the others changes nothing for you**: a large company is as fast with 40 small neighbours as alone (`vitesse.md` VI-10, V185). Found on 26/12/2026 because GitHub plays many companies in one database: alone, every test was green |

**As built**: `operator/Companies` (also used by the first start, `BootstrapRunner`), `operator/OperatorCommand` (HYDRA started for one command, `hydra.command`), `deploy/real/hydra` (`company`). No migration.
**Tests**: `operator/CompaniesTest`, `operator/TwoCompaniesTest` (CO7 to CO9); the real command in `deploy/real/test/prove-restore.sh`, on GitHub.

## Trial, subscription, end (T205)
```
hydra company plan <e-mail of the gérant> trial|active|stopped [yyyy-mm-dd]
```
| Rule | What HYDRA does |
|---|---|
| AB1 | Three kinds: `trial` (a last day, always), `active` (a last day, or none), `stopped` (now). A new company gets a trial of 30 days: `HYDRA_TRIAL_DAYS`. A company without a line has no end |
| AB2 | The gérant alone reads the days, in a band on every page from 14 days before, with who to call (`HYDRA_CONTACT`). The others are told only when nothing is saved any more, without a day |
| AB3 | After the last day, 7 days more as before |
| AB4 | Then **read-only**. Everything opens and is exported. One door before all addresses refuses writing, so an address added tomorrow is behind it by itself. Open on purpose: signing in and out, safety of the accounts, « Mes données », the support |
| AB5 | A phone gets « later » (503), not « refused »: it keeps what was said and sends it when the company comes back |
| AB6 | Nothing is deleted by a date, ever |
| AB7 | No price, no card, no bill in HYDRA |
| AB8 | The company cannot change its own plan: its connection only reads the line |
| AB9 | The clocks are quiet for a read-only company: no morning e-mail, no late step |

`warn_days` and `grace_days` are in the line of the company (14 and 7).

**As built**: V181 `company_plan`, `hydra_plan_state`, `hydra_company_writes` (the one place that says when); `operator/PlanDoor` (the door), `operator/CompanyPlan` (what `/api/auth/me` says), front `features/shell/plan-words.ts`. **Tests**: `operator/CompanyPlanTest` (each day, every writing address), `plan-words.spec.ts`.

## Who works, who is stopping (T206)
```
hydra companies
```
One line for each company, the ones to call first: state and end, people who came in 7 days, last day, acts of 7 days and of the 7 days before, « Un souci » without an answer, size of the files.

| Rule | What HYDRA does |
|---|---|
| SU1 | **Numbers only.** No chantier, supplier, person or amount of a customer. To see more, the gérant opens the door of the support (`partir-et-support.md`) |
| SU2 | « À appeler » says why: nobody ever came 3 days after the opening; nobody for 7 days; half less work than the week before (from 10 acts); a souci without an answer; the end is near |
| SU3 | An act = one press that saved something, by a person. What the clocks do alone does not count |
| SU4 | Typed on the server; nothing of it is on the internet, and nothing is sent anywhere |

**As built**: `operator/CompanyPulse`, no migration. **Tests**: `operator/CompanyPulseTest`.

## Not done
- No page to register alone on the internet: the first customers are opened by a person who speaks with them.
- The company is not deleted by a command: Y-15 waits for the lawyer.
