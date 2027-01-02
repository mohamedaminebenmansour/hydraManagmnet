# « Mise en route »: a company starts in one day (T157, D279)

**A good program that takes two weeks to start is not used.** One page, six lines in order, and the way to each thing that is missing. Réglages, first tab: `/mise-en-route`.

## Rules
| Rule | What HYDRA does | Where |
|---|---|---|
| ME-1 | Six lines: the company and its rates; the size and the people; accounts and boxes; the chantier and its bordereau; the contracts already running; the suppliers | `StartItem` |
| ME-2 | The state is read in the records (a profile, a role held, a balance, an active bordereau…). Nobody ticks « fait »; what is missing is named and linked | `CompanyStartQuery` |
| ME-3 | Two things only a person can say: « relus avec le comptable » for the rates, and « rien à reprendre » with a reason. Both are signed, dated and can be taken back. The company and the people cannot be passed over | `CompanyStartService`, `company_start_mark` |
| ME-4 | The balance of a bank comes from the first statement; before it, ME-11. « Reprendre le solde de départ » writes it once, one posted movement dated the day before, INTERNAL: no income, no cost. What HYDRA already holds before that day is not counted twice. It is taken back like any movement | `cash/bank/BankOpeningService` |
| ME-5 | One press on Petite, Moyenne or Structurée fills who decides of orders and requests (`docs/modules/process/circuit-par-taille.md`), who pays, and the controls; and says which roles nobody holds. A change made by hand on a control is kept; a circuit already written is replaced and the page says it before | `SizePlan` |
| ME-6 | No size blocks more than the first day, and none makes money leave alone | same |
| ME-7 | The home page shows « Mise en route : n sur 6 » to who may change the settings, until the six lines are answered or the person puts it away | `HomeQuery`, mark `PAGE` |
| ME-9 | The menu starts simple (T207, D312): in a place with more than five pages, the pages of the first weeks are the tabs and the others wait under « Plus ». No page, address or right changes, « Ctrl K » finds all. « Montrer toutes les pages », at the end of this page, opens the whole menu for the company, and it goes back | `core/modules/simple-menu.ts`, mark `MENU_ALL`, `simpleMenu` of `/api/auth/me` |
| ME-8 | The page reads and links. Each act stays in the page and the rules of its module | `start-words.ts` |
| ME-10 | The e-mail of the morning is proposed once (T346): « Oui, chaque matin » turns it on for the company at 07:00, « Pas maintenant » is kept too. Afterwards one line says « envoyé » or « pas envoyé » with the link to the settings. It is not a seventh line: « n sur 6 » does not wait for it | `notice/MorningOffer`, mark `MORNING` (V212) |
| ME-11 | On the first day there is no statement: the balance the bank shows today is written once, with the account (the gérant, `BANK_RECONCILE` and `CASH_GAP_DECIDE`). It is one posted INTERNAL movement, listed in « Soldes de départ » for a second look. The first statement that covers this day replaces it: the written one is reversed on its own day, so nothing counts twice. A statement that begins later keeps it | `BankOpeningService.type`, `replaceTyped` |
| ME-12 | The team is added in one table, typed or pasted from Excel (name, e-mail, role). Each line is created alone; one that is refused says why and stops none of the others. The passwords of the first time are shown once | `people-add.component.ts` |
| ME-13 | The six facts of the card are on the page itself; only the raison sociale is needed to begin | `card-start.component.ts` |
| ME-15 | « Vous avez déjà des listes Excel ? »: the five lists of `import-excel.md`, in the order they need each other, each one shown only to who may import it (T455) | `start.component.ts` `lists` |
| ME-14 | The line that opens first is one the first payment needs (size, people, account, chantier). What can wait says « Plus tard », and the page says when one can pay | `start-words.ts` `isLater` |

| | Petite | Moyenne | Structurée |
|---|---|---|---|
| Who pays | « Souple », the gérant above 1 000 TND | « Équilibrée »: finance up to 1 000, chef de projet up to 10 000, then the gérant | same |
| Roles to hold | gérant, finance, chef de chantier | + achats, chef de projet, magasinier | + direction, conducteur |
| Controls that ask a reason | none more than the first day | order written twice, payment made twice | 9 |

## The first day, counted (T454)
Played by `e2e/stories/454-the-first-day.mjs` from an empty company to a payment that left the bank. Estimated time, one fixed rule: 20 s for a new page, 4 s for a click, 3 s for a typed word. Looking for the papers and thinking are not in it.

| | Before | After |
|---|---|---|
| 3 people | 21 pages, 57 clicks, 39 words, 12.8 min | 8 pages, 23 clicks, 36 words, 6 min |
| 30 people | 29 pages, 167 clicks, 120 words, 26.8 min | 8 pages, 25 clicks, 30 words, 5.8 min |

Also cut: the chantier is created from its first step (« Créer maintenant »), the supplier from the payment itself, and the only account is already chosen.

## Short plan (as built)
- Data: V154 (`company_start_mark`), V181 (`MENU_ALL`). Back: `start/`, `/api/company-start` (GET; PUT `/size`; PUT and DELETE `/marks/{item}`), `POST /api/bank/accounts/{potId}/opening` and `/balance`.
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
