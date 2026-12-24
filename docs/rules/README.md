# Rules — which ones apply to your work

One page to find the right rule. The rules themselves stay in the files below; this page never repeats their details.
Always: `AGENTS.md` §3 and `docs/AI-RULES.md`.

| You touch | Read | In one line |
|---|---|---|
| **Something that already exists** | `docs/core/WHERE-TO-CHANGE.md`, plan `docs/core/EASY-TO-CHANGE.md` | The file, the setting and the test of each rule; then `python tools/hydra/hydra.py also <files>` says what else to look at |
| **Architecture** (folders, modules) | `docs/plan-metier/22-REGLES-INGENIERIE.md` §2 (BE-01…04), `docs/core/MODULE-RULES.md` | One module = one package + one screen folder + one folder in `docs/modules/`. Inside, one sub-package per subject, short classes (D149) |
| **Backend** | `22` §2 (BE) | `…Controller` speaks HTTP, `…Service` writes, `…Query` reads, `…Rules` holds pure rules. One user action = one transaction. Check a permission, never a role |
| **Database** | `22` §3 (DB), `docs/core/DB-ROLES.md`, `docs/core/CHANGE-IMPACT.md` | Never edit an applied migration. Every table: `org_id`, isolation policy, history. Money `numeric(18,3)` |
| **Frontend** | `22` §4 (FE), `docs/core/FRONT-FOUNDATION.md`, then the plan `docs/core/FRONT-V2.md` (FV, waits for the owner) | OnPush + signals. Lists use `shared/list/`. A feature never imports another feature |
| **Design** | **`docs/core/DESIGN-PLAN.md` first (D266)**, then `docs/core/DESIGN-RULES.md`, `UX-RULES.md`, `VIEWS-RULES.md` (same folder), `22` §5 (DS) | French text; colour + icon + word; daily task = 1 click; table, filters, total, « Exporter Excel » |
| **Performance** | `22` §1 (PERF) | Pages on the server, no query in a loop, exports in a stream |
| **Who sees what** (roles, menu, routes, folders, session) | `docs/core/ACCESS-MATRIX.md`, `docs/product/ROLES-AND-ACCESS.md` | Same right on the menu, the page, the API, the rows and the files. Hiding is not protecting |
| **Money** | `docs/modules/cash/README.md`, `docs/modules/cash/QUI-FAIT-FOI.md`, `docs/plan-metier/39-ARGENT-LECONS.md` §9.3 | Posted money is never edited; balances are computed |

## File size (BE-04, FE-08)
Over 400 lines: warning, split if you can. Over 800: refused for a new file. A file already over the limit must not grow:
put new logic in a new class. **GitHub refuses the pull request otherwise** (inside the `frontend` check, for both sides). Not counted: tests,
migrations, documents. Check before pushing, after the commit: `python tools/size/size.py`. Never change the limits to pass.

## Colours in the screens (FV-06)
A screen uses `var(--hy-…)` and the `hydra-…` components, never a colour number. GitHub counts them: the total in `frontend/src/app/features/` may only go
down. Check before pushing, after the commit: `python tools/colors/colors.py` and `python tools/guards/guards.py`
(links between modules, SQL in controllers, PrimeNG pieces and fixed sizes: nothing new).

## Model to copy
- Backend: `backend/src/main/java/tn/hydra/cash/bank/`
- Screen with a list: `frontend/src/app/features/field/`
- Tests: `backend/src/test/java/tn/hydra/field/SiteEntryTest.java`

## Rules that exist but are not checked by a tool today
Module boundaries (BE-01), method length (BE-04), style rules marked « Lint », load tests (PERF-01, PERF-02). Respect them by hand.
What GitHub does check: backend tests (isolation, permission on every endpoint, history on every table), file size, the frontend build, that
`docs/core/IMPACT-MAP.md` is up to date, and that every page of the menu opens without error on a computer and a phone (`docs/core/SCREEN-TESTS.md`).
