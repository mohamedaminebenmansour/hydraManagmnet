# Module « Coûts par lot » (`cost`)

> Start page of the module for every AI and every person. Keep it under 80 lines; details go in the documents of §4.

## 1. What it does
Says where each expense belongs (lot, chantier, hors bordereau, Siège) and shows the cost of each lot.

## 2. Where the code is
| What | Where |
|---|---|
| Backend | `backend/src/main/java/tn/hydra/cost/` |
| Screens | `frontend/src/app/features/costs/` |
| Pages | `/couts`, `/couts/depenses`, `/couts/marge`, `/couts/a-la-fin` (T413, back in `cash/atend/`) |
| API | `/api/costs` |
| Tables | `cost_key` |
| Permissions | `COST_ASSIGN`, `COST_READ` |
| Tests | `backend/src/test/java/tn/hydra/cost/` |

## 3. Rules not to break
- It only classifies: no amount, status or balance changes.
- Each expense counts once (R4).
- A subcontractor costs his accepted work without VAT, never his payments (R11, D221). His rows open the contract: they have no `cost_key`.
- « Marché » is the selling price, never called a budget (R5).

## 4. Read next, in this order
1. `docs/modules/couts.md` — the full spec, rules R1–R10
2. `cout-a-la-fin.md`: the cost at the end, in four parts (T413)
3. `docs/plan-metier/46-IMPUTATION-PROJET-SOCIETE-ARTICLE.md`

## 5. State and next step
A real cost budget per lot: later (`12`, `40`).
