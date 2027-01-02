# Module « Socle technique » (`platform`)

> Start page of the module for every AI and every person. Keep it under 80 lines; details go in the documents of §4.

## 1. What it does
What every module uses: company isolation, history of every change, events, numbering, errors, emails, menu.

## 2. Where the code is
| What | Where |
|---|---|
| Backend | `backend/src/main/java/tn/hydra/tenant/`, `backend/src/main/java/tn/hydra/history/`, `backend/src/main/java/tn/hydra/timeline/`, `backend/src/main/java/tn/hydra/audit/`, `backend/src/main/java/tn/hydra/event/`, `backend/src/main/java/tn/hydra/mail/`, `backend/src/main/java/tn/hydra/notice/`, `backend/src/main/java/tn/hydra/config/`, `backend/src/main/java/tn/hydra/common/`, `backend/src/main/java/tn/hydra/exception/`, `backend/src/main/java/tn/hydra/health/`, `backend/src/main/java/tn/hydra/start/` |
| Screens | `frontend/src/app/features/audit/`, `frontend/src/app/features/events/`, `frontend/src/app/features/shell/`, `frontend/src/app/features/home/`, `frontend/src/app/features/start/` |
| Pages | `/`, `/audit`, `/evenements`, `/mise-en-route` |
| API | `/api/audit`, `/api/events`, `/api/history`, `/api/notices`, `/api/company-start` |
| Tables | `organization`, `change_log`, `event_log`, `domain_event`, `doc_number_series`, `notice_setting`, `notice_refusal`, `notice_sent`, `notice_reader`, `spring_session`, `spring_session_attributes`, `company_start_mark` |
| Permissions | `AUDIT_VIEW`, `USER_UPDATE`, `ORG_SETTINGS` |
| Tests | `backend/src/test/java/tn/hydra/tenant/`, `backend/src/test/java/tn/hydra/history/`, `backend/src/test/java/tn/hydra/timeline/`, `backend/src/test/java/tn/hydra/audit/`, `backend/src/test/java/tn/hydra/event/`, `backend/src/test/java/tn/hydra/config/`, `backend/src/test/java/tn/hydra/notice/`, `backend/src/test/java/tn/hydra/common/`, `backend/src/test/java/tn/hydra/start/` |

## 3. Rules not to break
- Every new table has `org_id`, a row-level-security policy and `select hydra_enable_history('t');`.
- A difference between two companies is a setting, never a copy of the code; what still needs a developer is listed (T456, `deux-entreprises.md`).
- An import only creates, after a person has seen every line; it uses the service of the form, never its own insert (T82, `import-excel.md`).
- A line table gives its parent (`hydra_enable_history('t', 'parent_id')`), and every column of a record has its French word, or « - », in `resources/timeline/words.txt` (T83, `historique.md`). A page of a record ends with `<hydra-history>`.
- A legal number comes from `common/numbering/DocumentNumbering`, inside the validation transaction.
- A list screen uses `shared/list/` (`hydra-filter-bar` + `hydra-grid`), never its own table.
- Every code written in `event_log` has French words in `features/audit/audit-words.ts` (T45); `AuditWordsTest` fails when a new one has none.
- A list that comes back empty because of its filters says how many lines exist without them (`outside` of `hydra-grid`, `outsideParams`).
- Work at a fixed hour goes through `notice/NoticeJob` and its line in `notice_sent`; never a second `@Scheduled` (T81, `mail-du-matin.md`). A new line of « À faire » has its words in `NoticeWords` too.
- A notice on the device (T184, D299, `prevenu.md`) leaves from `notice/push/PushClock`, never from the act itself; a new thing worth a notice is one `select` in `PushQuery` and its words in `PushRules`, without name, amount or chantier.
- A rate of the law (TVA, RS and retenue de TVA of the client) has a first day (T85, `tax/`, `taux-dates.md`): read it with `TaxRates.on`, never write 19 in the code. The taxes of a purchase are another list (T93, `docs/modules/purchase/taxes-achat.md`).
- What a company does before a bill, a subcontractor's work or an order is a setting (D229, `guard/`, `controles.md`): the module finds the facts and gives them to `ControlGate`; it never decides alone to warn or to block.
- Three warnings at most before a chantier stops: stock, fuel, machine without news (T385, `warning/`, `trois-alertes.md`). Each says why, « Pas utile » is counted.
- A new kind of balance typed at the start joins `opening/StartingBalanceQuery` and its page shows `<app-start-mark>` (D246, `soldes-de-depart.md`).
- What a new company must fill is read in the records, never ticked (T157, `start/`, `mise-en-route.md`). A new thing without which HYDRA does not work adds its need in `CompanyStartQuery` and its words in `start-words.ts`.
- Every page has a time and a weight that CI refuses to pass (T187, D296, `vitesse.md`): a right is asked once per chantier, a new PrimeNG piece has its line in `theme-parts.ts`, a long list has pages.
- Every address is tried by the wrong person (T188, D295, `mauvaise-personne.md`): a new `{part}` is said in `wrong-person/ids.txt`, a new door is read in `doors.txt`; an address with `{projectId}` passes by `SiteDoor`.
- An Excel somebody gives is opened by `common/ExcelFile` only, and a word of a CSV is written by `shared/csv-cell.ts` or `CashController.csv` (T188).
- The company can take everything away, and the support enters only by invitation (T201, D311, `partir-et-support.md`): a new table is written in `resources/takeout/lists.txt`, a new first word of address in `auth/support/SupportPlaces`; a session of the support only reads, whatever an address does.
- A menu entry comes from `features/<module>/<module>.manifest.ts`; its `tab` gives the place and the name (`FRONT-V2.md` §3).
- A new screen is built with `shared/ui/` and the tokens; see `/modeles` in development.

## 4. Read next, in this order
1. `docs/core/DB-ROLES.md`
2. `docs/core/FOUNDATION-STEPS.md` F1–F3, F6, F8
3. `docs/core/FRONT-V2.md`, `docs/core/FRONT-COMPONENTS.md`
4. `docs/core/FRONT-FOUNDATION.md`
5. `docs/REAL-SERVER.md` (real environment: install, backup, restore, alert)
6. `mise-en-route.md` (a company starts), `partir-et-support.md` (it leaves, or calls the support)

Spec not yet accepted: `plan.md` (page « Plan », tab of Accueil, T105).

## 5. State and next step
Angular and PrimeNG are on 21 since T11 (versions and licences: `docs/core/FRONT-V2.md` §6). File size is checked by GitHub (`tools/size/size.py`, T13); module boundaries are not yet.
The menu in six places, the shared components and the login are done (T18), the home page too (T19: `GET /api/home`, `backend/src/main/java/tn/hydra/home/`, tests `HomeTest` and `home.spec.ts`; rules in `docs/core/FRONT-V2.md` §4). Next: one form for all money (T21).

Files over 400 lines (18/12/2026). Do not make them longer: put new logic in a new class or component.

| File | Lines |
|---|---|
| `DemoDataRunner.java` | 699 |
