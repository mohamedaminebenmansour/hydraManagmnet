# « Mise en route »: a company starts in one day (T157, D279)

**A good program that takes two weeks to start is not used.** One page, six lines in order, and the way to each thing that is missing. Réglages, first tab: `/mise-en-route`.

## Rules
| Rule | What HYDRA does | Where |
|---|---|---|
| ME-1 | Six lines: the company and its rates; the size and the people; accounts and boxes; the chantier and its bordereau; the contracts already running; the suppliers | `StartItem` |
| ME-2 | The state is read in the records (a profile, a role held, a balance, an active bordereau…). Nobody ticks « fait »; what is missing is named and linked | `CompanyStartQuery` |
| ME-3 | Two things only a person can say: « relus avec le comptable » for the rates, and « rien à reprendre » with a reason. Both are signed, dated and can be taken back. The company and the people cannot be passed over | `CompanyStartService`, `company_start_mark` |
| ME-4 | The balance of a bank is not typed: it comes from the first statement. « Reprendre le solde de départ » writes it once, one posted movement dated the day before, INTERNAL: no income, no cost. What HYDRA already holds before that day is not counted twice. It is taken back like any movement | `cash/bank/BankOpeningService` |
| ME-5 | One press on Petite, Moyenne or Structurée fills who decides of orders and requests (`docs/modules/process/circuit-par-taille.md`), who pays, and the controls; and says which roles nobody holds. A change made by hand on a control is kept; a circuit already written is replaced and the page says it before | `SizePlan` |
| ME-6 | No size blocks more than the first day, and none makes money leave alone | same |
| ME-7 | The home page shows « Mise en route : n sur 6 » to who may change the settings, until the six lines are answered or the person puts it away | `HomeQuery`, mark `PAGE` |
| ME-9 | The menu starts simple (T207, D312): in a place with more than five pages, the pages of the first weeks are the tabs and the others wait under « Plus ». No page, address or right changes, « Ctrl K » finds all. « Montrer toutes les pages », at the end of this page, opens the whole menu for the company, and it goes back | `core/modules/simple-menu.ts`, mark `MENU_ALL`, `simpleMenu` of `/api/auth/me` |
| ME-8 | The page reads and links. Each act stays in the page and the rules of its module | `start-words.ts` |
| ME-10 | The e-mail of the morning is proposed once (T346): « Oui, chaque matin » turns it on for the company at 07:00, « Pas maintenant » is kept too. Afterwards one line says « envoyé » or « pas envoyé » with the link to the settings. It is not a seventh line: « n sur 6 » does not wait for it | `notice/MorningOffer`, mark `MORNING` (V212) |

| | Petite | Moyenne | Structurée |
|---|---|---|---|
| Who pays | « Souple », the gérant above 1 000 TND | « Équilibrée »: finance up to 1 000, chef de projet up to 10 000, then the gérant | same |
| Roles to hold | gérant, finance, chef de chantier | + achats, chef de projet, magasinier | + direction, conducteur |
| Controls that ask a reason | none more than the first day | order written twice, payment made twice | 9 |

## Short plan (as built)
- Data: V154 (`company_start_mark`), V181 (`MENU_ALL`). Back: `start/`, `/api/company-start` (GET; PUT `/size`; PUT and DELETE `/marks/{item}`), `POST /api/bank/accounts/{potId}/opening`.
- Permissions: the page `ORG_SETTINGS`; the size also `PROCESS_ADMIN`; the balance of a bank `BANK_RECONCILE` and `CASH_GAP_DECIDE`.
- Front: `features/start/`. Corrected on the way: the roles offered for a person now come from the server, so « Magasinier », « Chef d'équipe » (T162), « Métreur » and the roles of the company can be given on the page « Personnes ».
- Tests: `start/CompanyStartTest` (a company from nothing to 6 of 6, the rights, two people at once, exact to the millime), `start.spec.ts`.

## An empty company, and one to learn
- **Empty**: start HYDRA without the `demo` profile, with `OWNER_EMAIL` and `OWNER_PASSWORD`. The first start creates one company and its gérant, who opens « Mise en route ».
- **To learn**: the `demo` profile and `HYDRA_DEMO_PASSWORD` (`docs/DEMO.md`). Every name and amount is invented.

## Backup and restore
Played by GitHub on an invented database each time a migration changes: `.github/workflows/real-server.yml`, job `restore`, `deploy/real/test/prove-restore.sh`. Nothing real was saved or restored: that waits for the server (`docs/REAL-SERVER.md`).

## Not done
- **« A person who never saw HYDRA starts an invented company in one day, watched »**: only a script played it (about 30 clicks). It needs the owner and a new person.
- No real data before O6, O9 and O12 of `TASKS.md`.
- The rates are those already in HYDRA; the page asks to read them with the accountant and confirms nothing itself.
