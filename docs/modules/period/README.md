# Module « Clôtures, Valider le mois » (`period`)

> Start page of the module for every AI and every person. Keep it under 80 lines; details go in the documents of §4.

## 1. What it does
One page shows what blocks the month and what only needs attention; then the month is closed and locked.

## 2. Where the code is
| What | Where |
|---|---|
| Backend | `backend/src/main/java/tn/hydra/period/` |
| Screens | `frontend/src/app/features/periods/` |
| Pages | `/clotures`, `/clotures/:month` |
| API | `/api/periods` |
| Tables | `period_close` |
| Permissions | `CASH_READ`, `PERIOD_CLOSE`, `PERIOD_REOPEN` |
| Tests | `backend/src/test/java/tn/hydra/period/` |

## 3. Rules not to break
- The review page and the close read the same class, `MonthChecks`: add a control there.
- A missing lot or an unchecked site entry warns, it never blocks (D147, D148).
- Open gaps of « Deux preuves » warn, or block when the company chose it; the picture is taken at the close (`check/CheckMonth`, D181).
- Only the gérant re-opens a month, with a reason.

## 4. Read next, in this order
1. `docs/modules/tresorerie.md` T21–T22, D146
2. `docs/core/FOUNDATION-STEPS.md` F8 — D136

## 5. State and next step
Owner to decide: a month can be closed before it ends.
