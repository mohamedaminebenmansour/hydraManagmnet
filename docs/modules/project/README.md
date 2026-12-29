# Module « Chantiers, bordereau, ouvrages » (`project`)

> Start page of the module for every AI and every person. Keep it under 80 lines; details go in the documents of §4.

## 1. What it does
Chantiers and their team, the price schedule (bordereau) imported from Excel, the structures (ouvrages). The company itself has one permanent « Siège » (`project.kind`).

## 2. Where the code is
| What | Where |
|---|---|
| Backend | `backend/src/main/java/tn/hydra/project/` |
| Screens | `frontend/src/app/features/projects/` |
| Pages | `/projects`, `/projects/:id`, `/projects/:id/articles/:articleId` (T115, back `article/`) |
| API | `/api/projects` |
| Tables | `project`, `project_member`, `bordereau_version`, `bordereau_line`, `project_article`, `ouvrage` |
| Permissions | `CLIENT_PRICE_READ`, `DOCUMENT_READ`, `PROJECT_ASSIGN`, `PROJECT_MANAGE`, `PROJECT_READ`, `PROJECT_WRITE`, `TICKET_ASSIGN`, `TICKET_WRITE` |
| Tests | `backend/src/test/java/tn/hydra/project/` |

## 3. Rules not to break
- Who sees a chantier = SQL `hydra_sees_project(project, user, permission)`, nowhere else (D133).
- An article is `project_article`, never its number or its name (T87, `identite-article.md`). To join two modules on an article, use `article_id`; never compare words.
- A list that offers articles skips `bordereau_article.stopped`; a sum of the market uses its `amount`, empty for a provisional price (T91).
- A price of the client leaves the server only through `ClientPrices` (`CLIENT_PRICE_READ`, T110). A new answer that carries one asks this class.
- The bordereau Excel file is kept as one document, one revision per import.
- A closed chantier takes no new work and the database refuses it (`hydra_site_takes`, V211); a chantier is deleted only when it is empty. A new table with `project_id` needs a line in `SiteEndQuery.WRITTEN` and a choice: new work or not (T306, `fin-de-chantier.md`).
- What a chantier may not be (end before start, code of another chantier, negative amount, sent twice) is refused in `SiteChecks`; the form writes the sentence beside the field (`REFUSED` in `site-form.component.ts`, T305). A date is typed in `hydra-date-input`: `(unreadable)` stops the step.
- A number is typed in `hydra-money-input` or `hydra-number-input`, never in `p-inputnumber` without decimals: it dropped the comma, 350000,5 became 3 500 005 (T333).

## 4. Read next, in this order
00. `REVUE-2026-12-27.md` — review of the base (chantier, folders, people): what to keep, what is wrong, next five steps (T300 to T311)
0. `page-du-chantier.md` — what the page of a chantier shows, and to whom (T72)
0a. `fin-de-chantier.md` — close, open again, delete (T306), FC1–FC6
0b. `identite-article.md` — one identity for the article, who says two names are the same (T87)
0d. `articles-a-la-main.md` — one article added, removed, priced or stopped by hand (T91)
0e. `page-article.md` — everything of one article on one page (T115)
0f. `quantites.md` — bordereau, done, due, billed side by side (T158), TQ1–TQ9, D291
0c. `dossier-de-depart.md` — what is still missing on a new chantier, for who may complete it (T62)
1. `docs/BORDEREAU-ANALYSIS.md` — structure and import rules
2. `docs/plan-metier/40-BORDEREAU-VERS-ESTIMATION-PAR-ARTICLE.md` — later phase

## 5. State and next step
Task T10 checks documents `40`–`42` against the current scope.

Files over 400 lines (18/12/2026). Do not make them longer: put new logic in a new class or component.

| File | Lines |
|---|---|
| `BordereauImportService.java` | 835 |
| `BordereauSheetReader.java` | 241 |
| `ProjectService.java` | 706 |
| `BordereauService.java` | 667 |
| `OuvrageService.java` | 644 |
| `bordereau-tab.component.ts` | 496 |
| `project-rules-tab.component.ts` | 431 |
